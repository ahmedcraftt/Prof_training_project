package amm.cssurvival.mapgen

import com.jme3.asset.DesktopAssetManager
import java.io.File
import java.util.Properties
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.system.exitProcess
import kotlin.system.measureTimeMillis

/**
 * Map generator: turns an OpenStreetMap export into game-ready city tiles.
 *
 *   ./gradlew :mapgen:run                                  (uses mapgen/config/alex.properties)
 *   ./gradlew :mapgen:run --args="mapgen/config/other.properties"
 *
 * Paths in the config file are relative to the project root.
 *
 * Author: Abdelrahman Samy - https://abdelrahmansamy.com
 */
fun main(args: Array<String>) {
    Logger.getLogger("com.jme3").level = Level.WARNING
    val configFile = File(args.firstOrNull() ?: "mapgen/config/alex.properties")
    if (!configFile.exists()) {
        System.err.println("Config not found: ${configFile.absolutePath}")
        exitProcess(1)
    }
    val config = loadConfig(configFile)
    if (!config.osmFile.exists()) {
        System.err.println("OSM file not found: ${config.osmFile.absolutePath}")
        System.err.println("Export one from https://overpass-turbo.eu (Export -> raw OSM data) and set 'osm=' in $configFile")
        exitProcess(1)
    }
    val ms = measureTimeMillis {
        CityGenerator(config, DesktopAssetManager(true)).run()
    }
    println("Done in ${ms / 1000.0}s. Map data (c) OpenStreetMap contributors (ODbL): credit it in the game.")
}

private fun loadConfig(file: File): GeneratorConfig {
    val p = Properties()
    file.reader(Charsets.UTF_8).use { p.load(it) }
    fun req(key: String) = p.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() } ?: error("Missing '$key' in $file")
    val origin = req("origin").split(',').map { it.trim().toDouble() }
    val places = p.stringPropertyNames()
        .filter { it.startsWith("place.") }
        .sorted()
        .associate { it.removePrefix("place.") to p.getProperty(it).trim() }
    return GeneratorConfig(
        osmFile = File(req("osm")),
        name = req("name"),
        originLat = origin[0],
        originLon = origin[1],
        tileSize = p.getProperty("tileSize", "250").trim().toFloat(),
        outputDir = File(p.getProperty("output", "game/src/main/resources").trim()),
        places = places,
        buildings = p.getProperty("buildings", "true").trim().toBoolean()
    )
}
