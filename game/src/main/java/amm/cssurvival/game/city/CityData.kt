package amm.cssurvival.game.city

import com.jme3.asset.AssetKey
import com.jme3.asset.AssetManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.cos

/*
 * The files the map generator (:mapgen) writes and the game reads. Both sides use the code in this
 * file, so the format can never drift apart.
 *
 *   Scenes/<city>/city.json    manifest: origin, tile list, named places, attribution
 *   Scenes/<city>/roads.json   road graph: junctions (nodes) and road pieces between them (edges)
 *   Scenes/<city>/tile_X_Z.j3o meshes of one tile (roads, pavements, markings, buildings, ground)
 *
 * World units are metres. X = east, Z = south (so north is -Z, as usual in jME), Y = up.
 */

/** Converts latitude/longitude to metres around a fixed origin. Accurate enough for one city. */
class GeoProjection(val originLat: Double, val originLon: Double) {
    private val metresPerDegLon = 111_320.0 * cos(Math.toRadians(originLat))

    fun x(lon: Double): Float = ((lon - originLon) * metresPerDegLon).toFloat()
    fun z(lat: Double): Float = (-(lat - originLat) * METRES_PER_DEG_LAT).toFloat()

    fun lat(z: Float): Double = originLat - z / METRES_PER_DEG_LAT
    fun lon(x: Float): Double = originLon + x / metresPerDegLon

    private companion object {
        const val METRES_PER_DEG_LAT = 110_540.0
    }
}

data class CityTile(val tx: Int, val tz: Int, val asset: String)

data class CityPlace(val name: String, val kind: String, val x: Float, val z: Float, val node: Int)

data class CityManifest(
    val name: String,
    val originLat: Double,
    val originLon: Double,
    val tileSize: Float,
    val minX: Float, val minZ: Float, val maxX: Float, val maxZ: Float,
    val tiles: List<CityTile>,
    val places: List<CityPlace>,
    val roadsAsset: String,
    val attribution: String
) {
    fun place(name: String): CityPlace? = places.firstOrNull { it.name.equals(name, ignoreCase = true) }
}

/**
 * One drivable piece of road between two junctions.
 * [points] is a flat x,z,x,z... polyline that starts at node [a] and ends at node [b].
 * [oneway] means it may only be driven from a to b.
 */
class RoadEdge(
    val a: Int,
    val b: Int,
    val name: String,
    val type: String,
    val width: Float,
    val lanes: Int,
    val oneway: Boolean,
    val speedKmh: Float,
    val points: FloatArray
) {
    val pointCount: Int get() = points.size / 2
}

class RoadGraphData(val nodeX: FloatArray, val nodeZ: FloatArray, val edges: List<RoadEdge>)

object CityFiles {
    const val FORMAT_VERSION = 1
    const val ATTRIBUTION = "Map data (c) OpenStreetMap contributors, ODbL"

    private val json = Json { prettyPrint = false }

    // ------------------------------------------------------------------ manifest

    fun writeManifest(m: CityManifest): String = json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("version", FORMAT_VERSION)
        put("name", m.name)
        put("originLat", m.originLat)
        put("originLon", m.originLon)
        put("tileSize", m.tileSize)
        put("bounds", buildJsonArray { listOf(m.minX, m.minZ, m.maxX, m.maxZ).forEach { add(JsonPrimitive(it)) } })
        put("roads", m.roadsAsset)
        put("attribution", m.attribution)
        put("tiles", buildJsonArray {
            m.tiles.forEach { t -> add(buildJsonObject { put("x", t.tx); put("z", t.tz); put("asset", t.asset) }) }
        })
        put("places", buildJsonArray {
            m.places.forEach { p ->
                add(buildJsonObject {
                    put("name", p.name); put("kind", p.kind); put("x", p.x); put("z", p.z); put("node", p.node)
                })
            }
        })
    })

    fun readManifest(text: String): CityManifest {
        val o = json.parseToJsonElement(text).jsonObject
        val version = o.getValue("version").jsonPrimitive.int
        require(version == FORMAT_VERSION) { "city.json format $version, expected $FORMAT_VERSION: run :mapgen again" }
        val b = o.getValue("bounds").jsonArray.map { it.jsonPrimitive.float }
        return CityManifest(
            name = o.str("name"),
            originLat = o.getValue("originLat").jsonPrimitive.double,
            originLon = o.getValue("originLon").jsonPrimitive.double,
            tileSize = o.getValue("tileSize").jsonPrimitive.float,
            minX = b[0], minZ = b[1], maxX = b[2], maxZ = b[3],
            tiles = o.getValue("tiles").jsonArray.map {
                val t = it.jsonObject
                CityTile(t.getValue("x").jsonPrimitive.int, t.getValue("z").jsonPrimitive.int, t.str("asset"))
            },
            places = o.getValue("places").jsonArray.map {
                val p = it.jsonObject
                CityPlace(
                    p.str("name"), p.str("kind"),
                    p.getValue("x").jsonPrimitive.float, p.getValue("z").jsonPrimitive.float,
                    p.getValue("node").jsonPrimitive.int
                )
            },
            roadsAsset = o.str("roads"),
            attribution = o.str("attribution")
        )
    }

    // ------------------------------------------------------------------ road graph

    fun writeRoads(g: RoadGraphData): String = json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("version", FORMAT_VERSION)
        put("nodes", buildJsonArray {
            for (i in g.nodeX.indices) { add(JsonPrimitive(round2(g.nodeX[i]))); add(JsonPrimitive(round2(g.nodeZ[i]))) }
        })
        put("edges", buildJsonArray {
            g.edges.forEach { e ->
                add(buildJsonObject {
                    put("a", e.a); put("b", e.b)
                    if (e.name.isNotEmpty()) put("name", e.name)
                    put("type", e.type); put("w", e.width); put("lanes", e.lanes)
                    if (e.oneway) put("oneway", 1)
                    put("kmh", e.speedKmh)
                    put("pts", JsonArray(e.points.map { JsonPrimitive(round2(it)) }))
                })
            }
        })
    })

    fun readRoads(text: String): RoadGraphData {
        val o = json.parseToJsonElement(text).jsonObject
        val flat = o.getValue("nodes").jsonArray
        val n = flat.size / 2
        val xs = FloatArray(n) { flat[it * 2].jsonPrimitive.float }
        val zs = FloatArray(n) { flat[it * 2 + 1].jsonPrimitive.float }
        val edges = o.getValue("edges").jsonArray.map {
            val e = it.jsonObject
            val pts = e.getValue("pts").jsonArray
            RoadEdge(
                a = e.getValue("a").jsonPrimitive.int,
                b = e.getValue("b").jsonPrimitive.int,
                name = (e["name"] as? JsonPrimitive)?.content ?: "",
                type = e.str("type"),
                width = e.getValue("w").jsonPrimitive.float,
                lanes = e.getValue("lanes").jsonPrimitive.int,
                oneway = (e["oneway"] as? JsonPrimitive)?.int == 1,
                speedKmh = e.getValue("kmh").jsonPrimitive.float,
                points = FloatArray(pts.size) { i -> pts[i].jsonPrimitive.float }
            )
        }
        return RoadGraphData(xs, zs, edges)
    }

    // ------------------------------------------------------------------ loading in the game

    /** Reads a text asset (city.json, roads.json) through the AssetManager, so it works on Android too. */
    fun readText(assets: AssetManager, path: String): String {
        val info = assets.locateAsset(AssetKey<Any>(path)) ?: error("City file not found: $path")
        return info.openStream().bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    fun exists(assets: AssetManager, path: String): Boolean = assets.locateAsset(AssetKey<Any>(path)) != null

    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
    private fun round2(v: Float) = Math.round(v * 100f) / 100f
}
