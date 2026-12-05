package amm.cssurvival.mapgen

import amm.cssurvival.game.city.CityFiles
import amm.cssurvival.game.city.CityManifest
import amm.cssurvival.game.city.CityPlace
import amm.cssurvival.game.city.CityTile
import amm.cssurvival.game.city.GeoProjection
import amm.cssurvival.game.city.RoadNetwork
import com.jme3.asset.AssetManager
import com.jme3.asset.TextureKey
import com.jme3.asset.plugins.FileLocator
import com.jme3.texture.Texture
import com.jme3.export.binary.BinaryExporter
import com.jme3.material.Material
import com.jme3.math.ColorRGBA
import com.jme3.math.Vector3f
import com.jme3.scene.Geometry
import com.jme3.scene.Node
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Settings for one generated city, usually read from mapgen/config/<city>.properties. */
class GeneratorConfig(
    val osmFile: File,
    val name: String,
    val originLat: Double,
    val originLon: Double,
    val tileSize: Float,
    val outputDir: File,                 // the game's resources folder
    val places: Map<String, String>,     // name -> "lat,lon" or "name:<text to search in OSM names>"
    val buildings: Boolean
)

/** Everything that ends up in one tile file, split by material. */
private class TileParts {
    val asphalt = MeshAccumulator()
    val pavement = MeshAccumulator()
    val markings = MeshAccumulator()
    val facades = MeshAccumulator(withColors = true)      // upper floors: windows texture, tinted per building
    val shops = MeshAccumulator(withColors = true)        // street-level floor: shop-front texture
    val roofs = MeshAccumulator(withColors = true)
    val isEmpty get() = asphalt.isEmpty && pavement.isEmpty && markings.isEmpty && facades.isEmpty && shops.isEmpty && roofs.isEmpty
}

class CityGenerator(private val config: GeneratorConfig, private val assets: AssetManager) {

    private val projection = GeoProjection(config.originLat, config.originLon)
    private val tiles = HashMap<Pair<Int, Int>, TileParts>()

    private var minX = Float.MAX_VALUE
    private var minZ = Float.MAX_VALUE
    private var maxX = -Float.MAX_VALUE
    private var maxZ = -Float.MAX_VALUE

    fun run() {
        log("Reading ${config.osmFile} ...")
        val osm = OsmReader.read(config.osmFile)
        log("  ${osm.nodeCount} nodes, ${osm.ways.size} ways")

        val roads = osm.ways.mapNotNull { RoadRules.classify(it) }
        log("  ${roads.size} drivable road ways")
        require(roads.isNotEmpty()) { "No drivable roads in ${config.osmFile}. Did the export include highway=* ways?" }

        val graph = GraphBuilder.build(osm, roads, projection)
        log("  road graph: ${graph.data.nodeX.size} nodes, ${graph.data.edges.size} edges")

        roads.forEach { addRoadSurface(osm, it) }
        addJunctions(graph)
        graph.data.edges.forEachIndexed { i, e -> if (graph.edgeRoads[i].centreLine) addCentreLine(e.points, graph.edgeRoads[i].level) }

        var buildingCount = 0
        if (config.buildings) {
            osm.ways.forEach { way -> if (addBuilding(osm, way)) buildingCount++ }
            log("  $buildingCount buildings")
        }

        val places = resolvePlaces(osm, graph)
        writeOutput(graph, places)
    }

    // ================================================================== roads

    private fun addRoadSurface(osm: OsmData, road: RoadInfo) {
        val ids = road.way.nodeIds.filter { osm.has(it) }
        val raw = FloatArray(ids.size * 2)
        ids.forEachIndexed { k, id ->
            raw[k * 2] = projection.x(osm.lon(id))
            raw[k * 2 + 1] = projection.z(osm.lat(id))
        }
        val pts = GraphBuilder.dedupe(raw)
        val n = pts.size / 2
        if (n < 2) return
        val xs = FloatArray(n) { pts[it * 2] }
        val zs = FloatArray(n) { pts[it * 2 + 1] }
        xs.indices.forEach { grow(xs[it], zs[it]) }

        val along = FloatArray(n)
        for (i in 1 until n) along[i] = along[i - 1] + hypot(xs[i] - xs[i - 1], zs[i] - zs[i - 1])
        val rights = Array(n) { RoadNetwork.miterRight(xs, zs, it) }

        // Cut the ribbon into runs of consecutive segments that fall in the same tile.
        var runStart = 0
        var runTile = tileOf((xs[0] + xs[1]) / 2f, (zs[0] + zs[1]) / 2f)
        for (k in 1 until n - 1) {
            val t = tileOf((xs[k] + xs[k + 1]) / 2f, (zs[k] + zs[k + 1]) / 2f)
            if (t != runTile) {
                ribbonRun(tile(runTile), xs, zs, along, rights, runStart, k, road)
                runStart = k
                runTile = t
            }
        }
        ribbonRun(tile(runTile), xs, zs, along, rights, runStart, n - 1, road)
    }

    private fun ribbonRun(
        parts: TileParts, xs: FloatArray, zs: FloatArray, along: FloatArray,
        rights: Array<Pair<Float, Float>>, from: Int, to: Int, road: RoadInfo
    ) {
        val half = road.width / 2f
        val pavementHalf = half + PAVEMENT_WIDTH
        for (i in from until to) {
            val j = i + 1
            strip(parts.asphalt, xs, zs, rights, i, j, half, road.level, Textures.ASPHALT_SCALE)
            if (road.hasPavement) strip(parts.pavement, xs, zs, rights, i, j, pavementHalf, PAVEMENT_LEVEL, Textures.PAVEMENT_SCALE)
        }
    }

    /**
     * One quad of a ribbon between vertices i and j, [half] metres to each side of the centre line.
     * Texture coordinates are taken straight from world x/z, so the asphalt never stretches on bends
     * and pieces from different roads and tiles line up seamlessly.
     */
    private fun strip(
        out: MeshAccumulator, xs: FloatArray, zs: FloatArray, rights: Array<Pair<Float, Float>>,
        i: Int, j: Int, half: Float, y: Float, uvScale: Float
    ) {
        val (rix, riz) = rights[i]
        val (rjx, rjz) = rights[j]
        val li = Vector3f(xs[i] - rix * half, y, zs[i] - riz * half)
        val ri = Vector3f(xs[i] + rix * half, y, zs[i] + riz * half)
        val lj = Vector3f(xs[j] - rjx * half, y, zs[j] - rjz * half)
        val rj = Vector3f(xs[j] + rjx * half, y, zs[j] + rjz * half)
        fun uv(p: Vector3f) = floatArrayOf(p.x / uvScale, p.z / uvScale)
        out.quad(li, ri, rj, lj, MeshAccumulator.UP, uv(li) + uv(ri) + uv(rj) + uv(lj))
    }

    /** Where two or more roads meet, a flat disc hides the overlapping ribbon ends. */
    private fun addJunctions(graph: BuiltGraph) {
        val g = graph.data
        val incident = IntArray(g.nodeX.size)
        val widest = FloatArray(g.nodeX.size)
        val pavement = BooleanArray(g.nodeX.size)
        g.edges.forEachIndexed { i, e ->
            for (node in intArrayOf(e.a, e.b)) {
                incident[node]++
                widest[node] = max(widest[node], e.width)
                if (graph.edgeRoads[i].hasPavement) pavement[node] = true
            }
        }
        for (node in g.nodeX.indices) {
            if (incident[node] < 2) continue
            val x = g.nodeX[node]
            val z = g.nodeZ[node]
            val parts = tile(tileOf(x, z))
            val radius = widest[node] / 2f * 1.02f
            Shapes.disc(parts.asphalt, x, z, radius, JUNCTION_LEVEL, Textures.ASPHALT_SCALE)
            if (pavement[node]) Shapes.disc(parts.pavement, x, z, radius + PAVEMENT_WIDTH, PAVEMENT_LEVEL + 0.001f, Textures.PAVEMENT_SCALE)
        }
    }

    /** Dashed white centre line on two-way main roads, kept clear of junctions. */
    private fun addCentreLine(points: FloatArray, level: Float) {
        val n = points.size / 2
        val xs = FloatArray(n) { points[it * 2] }
        val zs = FloatArray(n) { points[it * 2 + 1] }
        val cum = FloatArray(n)
        for (i in 1 until n) cum[i] = cum[i - 1] + hypot(xs[i] - xs[i - 1], zs[i] - zs[i - 1])
        val total = cum.last()
        fun at(s: Float): Pair<Float, Float> {
            var i = 0
            while (i < n - 2 && cum[i + 1] < s) i++
            val seg = cum[i + 1] - cum[i]
            val t = if (seg < 1e-4f) 0f else ((s - cum[i]) / seg).coerceIn(0f, 1f)
            return xs[i] + (xs[i + 1] - xs[i]) * t to zs[i] + (zs[i + 1] - zs[i]) * t
        }
        var s = JUNCTION_CLEARANCE
        while (s + DASH_LENGTH < total - JUNCTION_CLEARANCE) {
            val (ax, az) = at(s)
            val (bx, bz) = at(s + DASH_LENGTH)
            val dx = bx - ax
            val dz = bz - az
            val len = hypot(dx, dz)
            if (len > 0.1f) {
                val rx = -dz / len * DASH_WIDTH / 2f
                val rz = dx / len * DASH_WIDTH / 2f
                val y = level + 0.006f
                tile(tileOf(ax, az)).markings.quad(
                    Vector3f(ax - rx, y, az - rz), Vector3f(ax + rx, y, az + rz),
                    Vector3f(bx + rx, y, bz + rz), Vector3f(bx - rx, y, bz - rz), MeshAccumulator.UP
                )
            }
            s += DASH_PERIOD
        }
    }

    // ================================================================== buildings

    private fun addBuilding(osm: OsmData, way: OsmWay): Boolean {
        val tag = way.tags["building"] ?: return false
        if (tag == "no" || !way.isClosed) return false
        val ids = way.nodeIds.dropLast(1).filter { osm.has(it) }
        if (ids.size < 3) return false
        val xs = FloatArray(ids.size) { projection.x(osm.lon(ids[it])) }
        val zs = FloatArray(ids.size) { projection.z(osm.lat(ids[it])) }
        val area = Shapes.signedArea(xs, zs)
        if (abs(area) < 8f) return false

        val height = buildingHeight(way, tag)
        val floors = max(1, (height / FLOOR_HEIGHT).roundToInt())
        val h = floors * FLOOR_HEIGHT
        val seed = (way.id xor (way.id ushr 17)).toInt()
        val wall = WALL_COLORS[Math.floorMod(seed, WALL_COLORS.size)]
        val shop = SHOP_TINTS[Math.floorMod(seed / 7, SHOP_TINTS.size)]

        val cx = xs.average().toFloat()
        val cz = zs.average().toFloat()
        val parts = tile(tileOf(cx, cz))
        xs.indices.forEach { grow(xs[it], zs[it]) }

        // One textured quad per wall side for the shop floor and one for all upper floors. Texture
        // repeats are rounded to whole window bays and floors so windows never get cut in half.
        for (i in xs.indices) {
            val j = (i + 1) % xs.size
            val dx = xs[j] - xs[i]
            val dz = zs[j] - zs[i]
            val len = hypot(dx, dz)
            if (len < 0.05f) continue
            // Right of the edge direction is (-dz, dx); it points inside the footprint when the signed
            // area is positive, so the outward normal is its opposite then.
            val side = if (area > 0f) 1f else -1f
            val normal = Vector3f(dz / len * side, 0f, -dx / len * side)
            val narrow = len < 2.4f
            // Narrow sides only show the plain wall at the texture's edge.
            val shopBays = if (narrow) 0.05f else max(1, (len / Textures.SHOP_BAY_WIDTH).roundToInt()).toFloat()
            val facadeBays = if (narrow) 0.15f else max(1, (len / Textures.FACADE_BAY_WIDTH).roundToInt()).toFloat()
            wall(parts.shops, xs, zs, i, j, 0f, FLOOR_HEIGHT, normal, shopBays, 1f, shop)
            if (floors > 1) wall(parts.facades, xs, zs, i, j, FLOOR_HEIGHT, h, normal, facadeBays, (floors - 1).toFloat(), wall)
        }

        // Flat roof.
        for (t in Shapes.triangulate(xs, zs)) {
            val a = Vector3f(xs[t[0]], h, zs[t[0]])
            val b = Vector3f(xs[t[1]], h, zs[t[1]])
            val c = Vector3f(xs[t[2]], h, zs[t[2]])
            val sc = Textures.ROOF_SCALE
            parts.roofs.tri(
                a, b, c, MeshAccumulator.UP,
                floatArrayOf(a.x / sc, a.z / sc, b.x / sc, b.z / sc, c.x / sc, c.z / sc), ROOF_COLOR
            )
        }
        return true
    }

    private fun wall(
        out: MeshAccumulator, xs: FloatArray, zs: FloatArray, i: Int, j: Int,
        y0: Float, y1: Float, normal: Vector3f, uRepeats: Float, vRepeats: Float, color: ColorRGBA
    ) {
        out.quad(
            Vector3f(xs[i], y0, zs[i]), Vector3f(xs[j], y0, zs[j]),
            Vector3f(xs[j], y1, zs[j]), Vector3f(xs[i], y1, zs[i]),
            normal, floatArrayOf(0f, 0f, uRepeats, 0f, uRepeats, vRepeats, 0f, vRepeats), color
        )
    }

    private fun buildingHeight(way: OsmWay, tag: String): Float {
        way.tags["height"]?.trim()?.removeSuffix("m")?.trim()?.toFloatOrNull()?.let { return it.coerceIn(3f, 200f) }
        way.tags["building:levels"]?.toFloatOrNull()?.let { return it * FLOOR_HEIGHT }
        val small = tag in setOf("house", "garage", "garages", "shed", "kiosk", "hut", "roof", "carport", "service")
        // Alexandria is mostly 4-10 storey apartment blocks. Pick a stable "random" height per building.
        val r = Math.floorMod((way.id * 2654435761L).toInt(), 1000) / 1000f
        return if (small) FLOOR_HEIGHT * (1 + (r * 2).toInt()) else FLOOR_HEIGHT * (4 + (r * 7).toInt())
    }

    // ================================================================== places

    private fun resolvePlaces(osm: OsmData, graph: BuiltGraph): List<CityPlace> {
        val g = graph.data
        fun snap(x: Float, z: Float): Int {
            var best = -1
            var bestD = Float.MAX_VALUE
            for (n in g.nodeX.indices) {
                if (graph.component[n] != graph.largestComponent) continue
                val d = (g.nodeX[n] - x).let { it * it } + (g.nodeZ[n] - z).let { it * it }
                if (d < bestD) { bestD = d; best = n }
            }
            return best
        }

        val named = namedFeatures(osm)
        val places = ArrayList<CityPlace>()

        for ((name, spec) in config.places) {
            val position: Pair<Float, Float>? = if (spec.startsWith("name:")) {
                val text = spec.removePrefix("name:").trim()
                named.firstOrNull { it.first.contains(text, ignoreCase = true) }?.let { it.third to it.fourth }
                    .also { if (it == null) log("  WARNING: place '$name': no OSM feature named like '$text'") }
            } else {
                val parts = spec.split(',').map { it.trim().toDouble() }
                projection.x(parts[1]) to projection.z(parts[0])
            }
            if (position != null) places.add(CityPlace(name, "config", position.first, position.second, snap(position.first, position.second)))
        }

        // Also keep useful named landmarks from OSM (stations, universities...), for later scenes.
        named.filter { it.second.isNotEmpty() }.take(MAX_AUTO_PLACES).forEach { (label, kind, x, z) ->
            places.add(CityPlace(label, kind, x, z, snap(x, z)))
        }
        places.filter { it.kind == "config" }.forEach { log("  place '${it.name}' -> graph node ${it.node}") }
        return places
    }

    /** Named OSM features: (name, kind or "" if not a landmark type, x, z). */
    private fun namedFeatures(osm: OsmData): List<Quad4> {
        val out = ArrayList<Quad4>()
        fun kindOf(tags: Map<String, String>): String =
            LANDMARK_KEYS.firstNotNullOfOrNull { (k, values) -> tags[k]?.takeIf { it in values }?.let { "$k=$it" } } ?: ""
        osm.taggedNodes.forEach { n ->
            val name = n.tags["name:en"] ?: n.tags["name"] ?: return@forEach
            out.add(Quad4(name, kindOf(n.tags), projection.x(n.lon), projection.z(n.lat)))
        }
        osm.ways.forEach { w ->
            val name = w.tags["name:en"] ?: w.tags["name"] ?: return@forEach
            if (w.tags.containsKey("highway")) return@forEach
            val ids = w.nodeIds.filter { osm.has(it) }
            if (ids.isEmpty()) return@forEach
            val x = ids.map { projection.x(osm.lon(it)) }.average().toFloat()
            val z = ids.map { projection.z(osm.lat(it)) }.average().toFloat()
            out.add(Quad4(name, kindOf(w.tags), x, z))
        }
        return out
    }

    private data class Quad4(val first: String, val second: String, val third: Float, val fourth: Float)

    // ================================================================== output

    private fun writeOutput(graph: BuiltGraph, places: List<CityPlace>) {
        val sceneDir = File(config.outputDir, "Scenes/${config.name}")
        sceneDir.mkdirs()
        sceneDir.listFiles { f -> f.name.startsWith("tile_") && f.name.endsWith(".j3o") }?.forEach { it.delete() }

        Textures.writeAll(config.outputDir)
        assets.registerLocator(config.outputDir.absolutePath, FileLocator::class.java)
        val materials = Materials(assets)
        val written = ArrayList<CityTile>()
        var triangles = 0L
        for ((coord, parts) in tiles) {
            if (parts.isEmpty) continue
            val (tx, tz) = coord
            val node = Node("tile_${tx}_$tz")
            fun add(name: String, acc: MeshAccumulator, material: Material) {
                if (acc.isEmpty) return
                triangles += acc.triangleCount
                node.attachChild(Geometry(name, acc.toMesh()).apply { setMaterial(material) })
            }
            add("Pavement", parts.pavement, materials.pavement)
            add("Asphalt", parts.asphalt, materials.asphalt)
            add("Markings", parts.markings, materials.markings)
            add("Facades", parts.facades, materials.facades)
            add("Shops", parts.shops, materials.shops)
            add("Roofs", parts.roofs, materials.roofs)
            val asset = "Scenes/${config.name}/tile_${tx}_$tz.j3o"
            BinaryExporter.getInstance().save(node, File(config.outputDir, asset))
            written.add(CityTile(tx, tz, asset))
        }
        log("  wrote ${written.size} tiles ($triangles triangles) to $sceneDir")

        val roadsAsset = "Scenes/${config.name}/roads.json"
        File(config.outputDir, roadsAsset).writeText(CityFiles.writeRoads(graph.data))

        val manifest = CityManifest(
            name = config.name,
            originLat = config.originLat, originLon = config.originLon,
            tileSize = config.tileSize,
            minX = minX, minZ = minZ, maxX = maxX, maxZ = maxZ,
            tiles = written.sortedWith(compareBy({ it.tz }, { it.tx })),
            places = places,
            roadsAsset = roadsAsset,
            attribution = CityFiles.ATTRIBUTION
        )
        File(sceneDir, "city.json").writeText(CityFiles.writeManifest(manifest))
        log("  wrote ${sceneDir}/city.json and roads.json")
    }

    private class Materials(assets: AssetManager) {
        val asphalt = textured(assets, Textures.ASPHALT, ColorRGBA(0.42f, 0.42f, 0.45f, 1f), vertexColors = false)
        val pavement = textured(assets, Textures.PAVEMENT, ColorRGBA(0.80f, 0.78f, 0.73f, 1f), vertexColors = false)
        val markings = Material(assets, "Common/MatDefs/Light/Lighting.j3md").apply {
            setBoolean("UseMaterialColors", true)
            setColor("Diffuse", ColorRGBA(0.92f, 0.92f, 0.88f, 1f))
            setColor("Ambient", ColorRGBA(0.75f, 0.75f, 0.72f, 1f))
        }
        val facades = textured(assets, Textures.FACADE, ColorRGBA.White, vertexColors = true)
        val shops = textured(assets, Textures.SHOPFRONT, ColorRGBA.White, vertexColors = true)
        val roofs = textured(assets, Textures.ROOF, ColorRGBA.White, vertexColors = true)

        private fun textured(assets: AssetManager, texture: String, tint: ColorRGBA, vertexColors: Boolean): Material {
            val key = TextureKey(texture, true).apply { isGenerateMips = true }
            val tex = assets.loadTexture(key).apply {
                setWrap(Texture.WrapMode.Repeat)
                anisotropicFilter = 4
            }
            return Material(assets, "Common/MatDefs/Light/Lighting.j3md").apply {
                setTexture("DiffuseMap", tex)
                setBoolean("UseMaterialColors", true)
                setColor("Diffuse", tint)
                setColor("Ambient", tint.mult(0.75f))
                if (vertexColors) setBoolean("UseVertexColor", true)
            }
        }
    }

    // ================================================================== helpers

    private fun tileOf(x: Float, z: Float): Pair<Int, Int> =
        floor(x / config.tileSize).toInt() to floor(z / config.tileSize).toInt()

    private fun tile(coord: Pair<Int, Int>): TileParts = tiles.getOrPut(coord) { TileParts() }

    private fun grow(x: Float, z: Float) {
        if (x < minX) minX = x
        if (z < minZ) minZ = z
        if (x > maxX) maxX = x
        if (z > maxZ) maxZ = z
    }

    private fun log(msg: String) = println(msg)

    private companion object {
        const val PAVEMENT_WIDTH = 2.4f
        const val PAVEMENT_LEVEL = 0.02f
        const val JUNCTION_LEVEL = 0.075f
        const val JUNCTION_CLEARANCE = 9f
        const val DASH_LENGTH = 3.5f
        const val DASH_PERIOD = 9f
        const val DASH_WIDTH = 0.15f
        const val FLOOR_HEIGHT = 3.2f
        const val MAX_AUTO_PLACES = 300

        val ROOF_COLOR = ColorRGBA(0.78f, 0.76f, 0.72f, 1f)
        val WALL_COLORS = listOf(
            ColorRGBA(0.86f, 0.80f, 0.68f, 1f), ColorRGBA(0.80f, 0.72f, 0.62f, 1f),
            ColorRGBA(0.74f, 0.76f, 0.76f, 1f), ColorRGBA(0.90f, 0.88f, 0.82f, 1f),
            ColorRGBA(0.76f, 0.64f, 0.54f, 1f), ColorRGBA(0.84f, 0.78f, 0.74f, 1f)
        )
        /** Light tints over the shop-front texture, so neighbouring shops differ a little. */
        val SHOP_TINTS = listOf(
            ColorRGBA(1f, 0.96f, 0.88f, 1f), ColorRGBA(0.88f, 0.95f, 1f, 1f),
            ColorRGBA(1f, 0.88f, 0.86f, 1f), ColorRGBA(0.95f, 0.95f, 0.95f, 1f), ColorRGBA(0.9f, 1f, 0.9f, 1f)
        )
        val LANDMARK_KEYS = listOf(
            "railway" to setOf("station", "halt", "tram_stop"),
            "amenity" to setOf("university", "college", "school", "hospital", "bus_station", "place_of_worship", "marketplace"),
            "tourism" to setOf("attraction", "museum", "hotel"),
            "leisure" to setOf("park", "stadium"),
            "place" to setOf("suburb", "neighbourhood", "quarter")
        )
    }
}
