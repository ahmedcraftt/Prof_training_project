package amm.cssurvival.mapgen

import java.io.File
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants

/** A way from the .osm file: an ordered list of node ids plus its tags. */
class OsmWay(val id: Long, val nodeIds: LongArray, val tags: Map<String, String>) {
    val isClosed: Boolean get() = nodeIds.size > 3 && nodeIds.first() == nodeIds.last()
}

/** A node that carries tags (most nodes are bare points and are not kept as objects). */
class OsmTaggedNode(val id: Long, val lat: Double, val lon: Double, val tags: Map<String, String>)

/**
 * Everything read from one .osm XML file. Node coordinates are kept in plain arrays because a city
 * extract easily holds millions of nodes.
 */
class OsmData(
    private val index: HashMap<Long, Int>,
    private val lats: DoubleArray,
    private val lons: DoubleArray,
    val ways: List<OsmWay>,
    val taggedNodes: List<OsmTaggedNode>
) {
    val nodeCount: Int get() = index.size

    fun has(id: Long) = id in index
    fun lat(id: Long) = lats[index.getValue(id)]
    fun lon(id: Long) = lons[index.getValue(id)]
}

/**
 * Streaming (StAX) reader for OSM XML as exported by overpass-turbo ("raw OSM data"), the
 * openstreetmap.org Export button, or osmium. Streaming keeps memory low on big files.
 */
object OsmReader {

    fun read(file: File): OsmData {
        val index = HashMap<Long, Int>()
        var lats = DoubleArray(1 shl 16)
        var lons = DoubleArray(1 shl 16)
        val ways = ArrayList<OsmWay>()
        val tagged = ArrayList<OsmTaggedNode>()

        var wayId = -1L
        var wayRefs = LongArrayBuilder()
        var nodeId = -1L
        var nodeLat = 0.0
        var nodeLon = 0.0
        var tags = HashMap<String, String>()
        var inWay = false
        var inNode = false

        val reader = XMLInputFactory.newInstance().createXMLStreamReader(file.inputStream().buffered(1 shl 16), "UTF-8")
        try {
            while (reader.hasNext()) {
                when (reader.next()) {
                    XMLStreamConstants.START_ELEMENT -> when (reader.localName) {
                        "node" -> {
                            nodeId = reader.getAttributeValue(null, "id").toLong()
                            nodeLat = reader.getAttributeValue(null, "lat").toDouble()
                            nodeLon = reader.getAttributeValue(null, "lon").toDouble()
                            val i = index.size
                            if (i == lats.size) {
                                lats = lats.copyOf(i * 2)
                                lons = lons.copyOf(i * 2)
                            }
                            lats[i] = nodeLat
                            lons[i] = nodeLon
                            index[nodeId] = i
                            inNode = true
                            tags = HashMap()
                        }
                        "way" -> {
                            wayId = reader.getAttributeValue(null, "id").toLong()
                            wayRefs = LongArrayBuilder()
                            tags = HashMap()
                            inWay = true
                        }
                        "nd" -> if (inWay) wayRefs.add(reader.getAttributeValue(null, "ref").toLong())
                        "tag" -> if (inWay || inNode) {
                            tags[reader.getAttributeValue(null, "k")] = reader.getAttributeValue(null, "v")
                        }
                    }
                    XMLStreamConstants.END_ELEMENT -> when (reader.localName) {
                        "node" -> {
                            if (tags.isNotEmpty()) tagged.add(OsmTaggedNode(nodeId, nodeLat, nodeLon, tags))
                            inNode = false
                        }
                        "way" -> {
                            ways.add(OsmWay(wayId, wayRefs.toArray(), tags))
                            inWay = false
                        }
                    }
                }
            }
        } finally {
            reader.close()
        }
        return OsmData(index, lats, lons, ways, tagged)
    }

    private class LongArrayBuilder {
        private var data = LongArray(16)
        private var size = 0
        fun add(v: Long) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }
        fun toArray(): LongArray = data.copyOf(size)
    }
}
