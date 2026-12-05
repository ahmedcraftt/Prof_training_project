package amm.cssurvival.game.city

import com.jme3.asset.AssetManager
import com.jme3.asset.ModelKey
import com.jme3.scene.Node
import com.jme3.scene.Spatial
import kotlin.math.floor

/**
 * Keeps only the tiles around a focus point loaded. A whole corridor like Sidi Gaber -> Abu Qir is
 * far too big to keep in memory (and to draw) at once.
 *
 * Tiles closer than [loadRadius] are loaded (at most [loadsPerFrame] per frame, nearest first, so
 * driving never stalls on a burst of loads); tiles further than [unloadRadius] are dropped and
 * removed from the asset cache.
 */
class CityStreamer(
    private val assets: AssetManager,
    private val manifest: CityManifest,
    val root: Node = Node("City tiles"),
    var loadRadius: Float = 550f,
    var unloadRadius: Float = 700f,
    private val loadsPerFrame: Int = 1
) {
    private val byCoord = manifest.tiles.associateBy { it.tx to it.tz }
    private val loaded = HashMap<CityTile, Spatial>()

    val loadedCount: Int get() = loaded.size

    fun update(focusX: Float, focusZ: Float) {
        // Drop far tiles.
        val iterator = loaded.entries.iterator()
        while (iterator.hasNext()) {
            val (tile, spatial) = iterator.next()
            if (distanceToTile(tile, focusX, focusZ) > unloadRadius) {
                spatial.removeFromParent()
                assets.deleteFromCache(ModelKey(tile.asset))
                iterator.remove()
            }
        }

        // Load the nearest missing tiles.
        val size = manifest.tileSize
        val reach = (loadRadius / size).toInt() + 1
        val cx = floor(focusX / size).toInt()
        val cz = floor(focusZ / size).toInt()
        val wanted = ArrayList<Pair<CityTile, Float>>()
        for (tz in cz - reach..cz + reach) {
            for (tx in cx - reach..cx + reach) {
                val tile = byCoord[tx to tz] ?: continue
                if (tile in loaded) continue
                val d = distanceToTile(tile, focusX, focusZ)
                if (d <= loadRadius) wanted.add(tile to d)
            }
        }
        wanted.sortBy { it.second }
        for ((tile, _) in wanted.take(loadsPerFrame)) {
            val spatial = assets.loadModel(ModelKey(tile.asset))
            root.attachChild(spatial)
            loaded[tile] = spatial
        }
    }

    /** Loads everything within [loadRadius] right away (used before the first frame of a scene). */
    fun preload(focusX: Float, focusZ: Float) {
        repeat(manifest.tiles.size) {
            val before = loaded.size
            update(focusX, focusZ)
            if (loaded.size == before) return
        }
    }

    fun clear() {
        loaded.forEach { (tile, spatial) ->
            spatial.removeFromParent()
            assets.deleteFromCache(ModelKey(tile.asset))
        }
        loaded.clear()
    }

    private fun distanceToTile(tile: CityTile, x: Float, z: Float): Float {
        val size = manifest.tileSize
        val minX = tile.tx * size
        val minZ = tile.tz * size
        val dx = maxOf(minX - x, 0f, x - (minX + size))
        val dz = maxOf(minZ - z, 0f, z - (minZ + size))
        return kotlin.math.sqrt(dx * dx + dz * dz)
    }
}
