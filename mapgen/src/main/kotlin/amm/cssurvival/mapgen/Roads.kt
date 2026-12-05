package amm.cssurvival.mapgen

import amm.cssurvival.game.city.GeoProjection
import amm.cssurvival.game.city.RoadEdge
import amm.cssurvival.game.city.RoadGraphData
import kotlin.math.hypot

/** What the generator needs to know about one OSM road way, with defaults filled in. */
class RoadInfo(
    val way: OsmWay,
    val type: String,
    val name: String,
    val width: Float,
    val lanes: Int,
    val oneway: Int,          // 0 = two-way, 1 = forward only, -1 = backward only
    val speedKmh: Float,
    val level: Float,         // small height above ground, so bigger roads draw on top of smaller ones
    val hasPavement: Boolean,
    val centreLine: Boolean
)

object RoadRules {

    /** Road types that cars drive on. Footpaths, steps, cycleways etc. are left out for now. */
    private val DRIVABLE = setOf(
        "motorway", "trunk", "primary", "secondary", "tertiary",
        "motorway_link", "trunk_link", "primary_link", "secondary_link", "tertiary_link",
        "unclassified", "residential", "living_street", "service", "road"
    )

    fun classify(way: OsmWay): RoadInfo? {
        val highway = way.tags["highway"] ?: return null
        if (highway !in DRIVABLE) return null
        if (way.tags["area"] == "yes") return null
        if (way.nodeIds.size < 2) return null
        val type = highway.removeSuffix("_link")

        val lanes = way.tags["lanes"]?.toIntOrNull()?.coerceIn(1, 10) ?: 0
        // OSM in Egypt rarely has widths or lane counts, so most roads use the per-type defaults.
        val width = way.tags["width"]?.let { parseMetres(it) }
            ?: if (lanes > 0) lanes * 3.3f else defaultWidth(type)

        val junction = way.tags["junction"]
        val onewayTag = way.tags["oneway"]
        val oneway = when {
            onewayTag == "-1" -> -1
            onewayTag == "yes" || onewayTag == "true" || onewayTag == "1" -> 1
            onewayTag == "no" -> 0
            junction == "roundabout" || junction == "circular" || type == "motorway" -> 1
            else -> 0
        }

        val speed = way.tags["maxspeed"]?.let { parseSpeed(it) } ?: defaultSpeed(type)
        val name = way.tags["name:en"] ?: way.tags["name"] ?: ""

        return RoadInfo(
            way = way,
            type = type,
            name = name,
            width = width.coerceIn(2.5f, 40f),
            lanes = lanes,
            oneway = oneway,
            speedKmh = speed,
            level = levelOf(type),
            hasPavement = type != "service" && type != "motorway",
            centreLine = oneway == 0 && width >= 7f && type in setOf("trunk", "primary", "secondary", "tertiary")
        )
    }

    fun defaultWidth(type: String): Float = when (type) {
        "motorway" -> 14f
        "trunk" -> 14f
        "primary" -> 12f
        "secondary" -> 9f
        "tertiary" -> 7.5f
        "unclassified", "residential", "road" -> 6.5f
        "living_street" -> 5f
        else -> 4f            // service
    }

    fun defaultSpeed(type: String): Float = when (type) {
        "motorway" -> 90f
        "trunk" -> 70f
        "primary" -> 60f
        "secondary" -> 50f
        "tertiary" -> 40f
        "unclassified", "residential", "road" -> 30f
        "living_street" -> 15f
        else -> 20f
    }

    /** Main roads sit slightly higher than side streets, so where ribbons overlap the main road wins. */
    fun levelOf(type: String): Float = when (type) {
        "motorway", "trunk" -> 0.060f
        "primary" -> 0.056f
        "secondary" -> 0.052f
        "tertiary" -> 0.048f
        "unclassified", "residential", "road", "living_street" -> 0.044f
        else -> 0.040f
    }

    private fun parseMetres(v: String): Float? = v.trim().removeSuffix("m").trim().replace(',', '.').toFloatOrNull()

    private fun parseSpeed(v: String): Float? {
        val t = v.trim().lowercase()
        val number = t.takeWhile { it.isDigit() || it == '.' }.toFloatOrNull() ?: return null
        return if ("mph" in t) number * 1.609f else number
    }
}

/** The road graph plus, for every graph edge, where it came from (needed for drawing markings). */
class BuiltGraph(val data: RoadGraphData, val edgeRoads: List<RoadInfo>, val component: IntArray, val largestComponent: Int)

object GraphBuilder {

    /**
     * Turns road ways into a graph: junctions (and dead ends) become nodes, and every way is cut at
     * its junctions into edges. One-way ways tagged -1 are flipped so every one-way edge runs a -> b.
     */
    fun build(osm: OsmData, roads: List<RoadInfo>, projection: GeoProjection): BuiltGraph {
        // How many road ways use each OSM node: 2+ means a junction.
        val usage = HashMap<Long, Int>()
        roads.forEach { r ->
            r.way.nodeIds.distinct().forEach { id -> if (osm.has(id)) usage[id] = (usage[id] ?: 0) + 1 }
        }

        val graphIndex = HashMap<Long, Int>()
        val xs = ArrayList<Float>()
        val zs = ArrayList<Float>()
        fun graphNode(id: Long): Int = graphIndex.getOrPut(id) {
            xs.add(projection.x(osm.lon(id)))
            zs.add(projection.z(osm.lat(id)))
            xs.size - 1
        }

        val edges = ArrayList<RoadEdge>()
        val edgeRoads = ArrayList<RoadInfo>()
        for (road in roads) {
            val ids = road.way.nodeIds.filter { osm.has(it) }
            if (ids.size < 2) continue
            var start = 0
            for (i in 1 until ids.size) {
                val isLast = i == ids.size - 1
                val isJunction = (usage[ids[i]] ?: 0) >= 2
                // A closed way's start node is also a cut point (it joins the loop to itself).
                val isLoopStart = ids[i] == ids[0] && i != 0
                if (!isLast && !isJunction && !isLoopStart) continue

                val piece = ids.subList(start, i + 1)
                val pts = FloatArray(piece.size * 2)
                piece.forEachIndexed { k, id ->
                    pts[k * 2] = projection.x(osm.lon(id))
                    pts[k * 2 + 1] = projection.z(osm.lat(id))
                }
                var a = graphNode(piece.first())
                var b = graphNode(piece.last())
                var points = dedupe(pts)
                if (road.oneway == -1) {
                    points = reversed(points)
                    val t = a; a = b; b = t
                }
                if (points.size >= 4 && length(points) > 0.5f) {
                    edges.add(
                        RoadEdge(a, b, road.name, road.type, road.width, road.lanes, road.oneway != 0, road.speedKmh, points)
                    )
                    edgeRoads.add(road)
                }
                start = i
            }
        }

        val data = RoadGraphData(xs.toFloatArray(), zs.toFloatArray(), edges)
        val (component, largest) = components(data)
        return BuiltGraph(data, edgeRoads, component, largest)
    }

    /** Connected pieces of the network (ignoring direction). Places are snapped to the biggest one. */
    private fun components(g: RoadGraphData): Pair<IntArray, Int> {
        val n = g.nodeX.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) { val next = parent[c]; parent[c] = r; c = next }
            return r
        }
        g.edges.forEach { e -> parent[find(e.a)] = find(e.b) }
        val component = IntArray(n) { find(it) }
        val sizes = HashMap<Int, Int>()
        component.forEach { sizes[it] = (sizes[it] ?: 0) + 1 }
        val largest = sizes.maxByOrNull { it.value }?.key ?: -1
        return component to largest
    }

    fun dedupe(pts: FloatArray): FloatArray {
        val out = ArrayList<Float>()
        for (i in 0 until pts.size / 2) {
            val x = pts[i * 2]
            val z = pts[i * 2 + 1]
            if (out.size >= 2 && hypot(x - out[out.size - 2], z - out[out.size - 1]) < 0.05f) continue
            out.add(x); out.add(z)
        }
        return out.toFloatArray()
    }

    private fun reversed(pts: FloatArray): FloatArray {
        val n = pts.size / 2
        return FloatArray(pts.size) { i -> pts[(n - 1 - i / 2) * 2 + (i % 2)] }
    }

    fun length(pts: FloatArray): Float {
        var l = 0f
        for (i in 1 until pts.size / 2) l += hypot(pts[i * 2] - pts[i * 2 - 2], pts[i * 2 + 1] - pts[i * 2 - 1])
        return l
    }
}
