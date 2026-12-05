package amm.cssurvival.game.city

import java.util.PriorityQueue
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One step of a route: drive [edge] from its a-end to its b-end ([forward]) or the other way. */
data class RouteStep(val edge: Int, val forward: Boolean)

/** A driveable path: the steps, and the polyline a vehicle follows (already offset into its lane). */
class Route(val steps: List<RouteStep>, val path: Path)

/**
 * A polyline with distances along it, so a vehicle can ask "where am I after s metres?".
 * [stepAt] tells which route step (and so which street) a distance belongs to.
 */
class Path(val xs: FloatArray, val zs: FloatArray, val stepOfPoint: IntArray) {
    val cumulative = FloatArray(xs.size)
    val length: Float

    init {
        for (i in 1 until xs.size) {
            cumulative[i] = cumulative[i - 1] + hypot(xs[i] - xs[i - 1], zs[i] - zs[i - 1])
        }
        length = if (xs.isEmpty()) 0f else cumulative.last()
    }

    /** Index of the segment containing distance [s] (binary search). */
    fun segmentAt(s: Float): Int {
        var lo = 0
        var hi = xs.size - 2
        if (hi < 0) return 0
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (cumulative[mid] <= s) lo = mid else hi = mid - 1
        }
        return lo
    }

    fun x(s: Float): Float = interpolate(s, xs)
    fun z(s: Float): Float = interpolate(s, zs)
    fun stepAt(s: Float): Int = stepOfPoint[segmentAt(s.coerceIn(0f, length))]

    private fun interpolate(s: Float, values: FloatArray): Float {
        if (values.size == 1) return values[0]
        val d = s.coerceIn(0f, length)
        val i = segmentAt(d)
        val segLen = cumulative[i + 1] - cumulative[i]
        val t = if (segLen < 1e-4f) 0f else (d - cumulative[i]) / segLen
        return values[i] + (values[i + 1] - values[i]) * t
    }
}

/**
 * The road graph at run time: who connects to whom (respecting one-way streets), A* routing and
 * turning a route into a lane-correct polyline. Pure Kotlin, no jME, so it can be unit-tested.
 */
class RoadNetwork(val data: RoadGraphData) {

    val nodeCount: Int get() = data.nodeX.size
    val edges: List<RoadEdge> get() = data.edges

    /** For every node, the steps you can take out of it. */
    private val outgoing: Array<MutableList<RouteStep>> = Array(nodeCount) { mutableListOf() }
    private val maxSpeedMs: Float

    init {
        data.edges.forEachIndexed { i, e ->
            outgoing[e.a].add(RouteStep(i, forward = true))
            if (!e.oneway) outgoing[e.b].add(RouteStep(i, forward = false))
        }
        maxSpeedMs = max(1f, data.edges.maxOfOrNull { it.speedKmh } ?: 50f) / 3.6f
    }

    fun nodeX(n: Int) = data.nodeX[n]
    fun nodeZ(n: Int) = data.nodeZ[n]

    fun outgoingSteps(node: Int): List<RouteStep> = outgoing[node]

    fun endNode(step: RouteStep): Int = data.edges[step.edge].let { if (step.forward) it.b else it.a }

    fun edgeLength(e: RoadEdge): Float {
        var length = 0f
        for (i in 1 until e.pointCount) {
            length += hypot(e.points[i * 2] - e.points[i * 2 - 2], e.points[i * 2 + 1] - e.points[i * 2 - 1])
        }
        return length
    }

    private val edgeLengths = FloatArray(data.edges.size) { edgeLength(data.edges[it]) }

    fun nearestNode(x: Float, z: Float, connectedOnly: Boolean = true): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        for (n in 0 until nodeCount) {
            if (connectedOnly && outgoing[n].isEmpty()) continue
            val dx = data.nodeX[n] - x
            val dz = data.nodeZ[n] - z
            val d = dx * dx + dz * dz
            if (d < bestD) { bestD = d; best = n }
        }
        return best
    }

    /**
     * Fastest route by travel time (A*). Returns null when [to] cannot be reached from [from]
     * (for example only through a one-way street in the wrong direction).
     */
    fun findRoute(from: Int, to: Int, laneOffset: Boolean = true): Route? {
        if (from < 0 || to < 0) return null
        if (from == to) return null
        val cost = FloatArray(nodeCount) { Float.MAX_VALUE }
        val cameBy = arrayOfNulls<RouteStep>(nodeCount)
        val cameFrom = IntArray(nodeCount) { -1 }
        val open = PriorityQueue<Pair<Int, Float>>(compareBy { it.second })
        cost[from] = 0f
        open.add(from to heuristic(from, to))

        while (open.isNotEmpty()) {
            val (node, priority) = open.poll()
            if (node == to) break
            if (priority - heuristic(node, to) > cost[node] + 1e-3f) continue   // stale queue entry
            for (step in outgoing[node]) {
                val e = data.edges[step.edge]
                val next = if (step.forward) e.b else e.a
                val seconds = edgeLengths[step.edge] / (max(e.speedKmh, 5f) / 3.6f)
                val c = cost[node] + seconds
                if (c < cost[next]) {
                    cost[next] = c
                    cameBy[next] = step
                    cameFrom[next] = node
                    open.add(next to c + heuristic(next, to))
                }
            }
        }
        if (cameBy[to] == null) return null

        val steps = ArrayList<RouteStep>()
        var n = to
        while (n != from) {
            steps.add(cameBy[n]!!)
            n = cameFrom[n]
        }
        steps.reverse()
        return Route(steps, buildPath(steps, laneOffset))
    }

    private fun heuristic(a: Int, b: Int): Float =
        hypot(data.nodeX[a] - data.nodeX[b], data.nodeZ[a] - data.nodeZ[b]) / maxSpeedMs

    /**
     * Joins the edges of a route into one polyline. With [laneOffset], two-way roads are driven on
     * the right-hand half (Egypt drives on the right); one-way roads use the middle.
     */
    fun buildPath(steps: List<RouteStep>, laneOffset: Boolean): Path {
        val xs = ArrayList<Float>()
        val zs = ArrayList<Float>()
        val stepIndex = ArrayList<Int>()
        steps.forEachIndexed { si, step ->
            val e = data.edges[step.edge]
            val count = e.pointCount
            val px = FloatArray(count) { i -> e.points[(if (step.forward) i else count - 1 - i) * 2] }
            val pz = FloatArray(count) { i -> e.points[(if (step.forward) i else count - 1 - i) * 2 + 1] }
            val offset = if (laneOffset && !e.oneway) min(e.width / 4f, 2.2f) else 0f
            val (ox, oz) = offsetPolyline(px, pz, offset)
            for (i in 0 until count) {
                if (xs.isNotEmpty() && i == 0) {
                    // Skip the join point when it duplicates the previous edge's last point.
                    val dx = ox[0] - xs.last()
                    val dz = oz[0] - zs.last()
                    if (dx * dx + dz * dz < 0.01f) continue
                }
                xs.add(ox[i]); zs.add(oz[i]); stepIndex.add(si)
            }
        }
        return Path(xs.toFloatArray(), zs.toFloatArray(), stepIndex.toIntArray())
    }

    companion object {
        /** Shifts a polyline sideways by [offset] metres to the right of its direction of travel. */
        fun offsetPolyline(xs: FloatArray, zs: FloatArray, offset: Float): Pair<FloatArray, FloatArray> {
            val n = xs.size
            if (offset == 0f || n < 2) return xs.copyOf() to zs.copyOf()
            val ox = FloatArray(n)
            val oz = FloatArray(n)
            for (i in 0 until n) {
                val (rx, rz) = miterRight(xs, zs, i)
                ox[i] = xs[i] + rx * offset
                oz[i] = zs[i] + rz * offset
            }
            return ox to oz
        }

        /**
         * Unit "right-hand side" vector at vertex [i], averaged over the two segments that meet there
         * and lengthened at bends (miter) so offset lines keep their width. Capped for sharp turns.
         * Right of travel direction (dx, dz) is (-dz, dx) in jME's X-east / Z-south ground plane.
         */
        fun miterRight(xs: FloatArray, zs: FloatArray, i: Int): Pair<Float, Float> {
            val n = xs.size
            val (ax, az) = if (i > 0) dir(xs, zs, i - 1, i) else dir(xs, zs, i, i + 1)
            val (bx, bz) = if (i < n - 1) dir(xs, zs, i, i + 1) else dir(xs, zs, i - 1, i)
            val r1x = -az; val r1z = ax
            val r2x = -bz; val r2z = bx
            var mx = r1x + r2x
            var mz = r1z + r2z
            val len = sqrt(mx * mx + mz * mz)
            if (len < 1e-4f) return r2x to r2z   // U-turn: no sensible miter
            mx /= len; mz /= len
            val scale = 1f / max(0.5f, mx * r2x + mz * r2z)
            return mx * scale to mz * scale
        }

        private fun dir(xs: FloatArray, zs: FloatArray, from: Int, to: Int): Pair<Float, Float> {
            val dx = xs[to] - xs[from]
            val dz = zs[to] - zs[from]
            val len = sqrt(dx * dx + dz * dz)
            return if (len < 1e-5f) 1f to 0f else dx / len to dz / len
        }
    }
}
