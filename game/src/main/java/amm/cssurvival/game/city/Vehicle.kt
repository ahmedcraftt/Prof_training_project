package amm.cssurvival.game.city

import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Vector3f
import com.jme3.scene.Node
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Something that drives along a [Route]: speeds up and slows down smoothly, brakes for bends and
 * for whatever is in front of it, and turns its model to face the road.
 *
 * Models are expected to point their nose along +X (that is how VehicleCatalog prepares them).
 */
class Vehicle(val node: Node, var route: Route) {

    /** Metres travelled along the current route. */
    var distance = 0f
    /** Current speed in m/s. */
    var speed = 0f
    /** Multiplies every speed limit (fast-forward). */
    var speedFactor = 1f
    /** This driver's own pace: 1 = drives at the limit, 0.8 = a calmer driver. */
    var cruise = 1f
    /** Set from outside each frame: 0 = free road, otherwise the gap (m) to the vehicle in front. */
    var gapAhead = Float.MAX_VALUE

    val finished: Boolean get() = distance >= route.path.length - 0.5f
    val x: Float get() = route.path.x(distance)
    val z: Float get() = route.path.z(distance)

    /** Unit vector the vehicle is facing (from the road a few metres ahead). */
    val headingX: Float get() = heading().first
    val headingZ: Float get() = heading().second

    fun currentStep(): RouteStep? = route.steps.getOrNull(route.path.stepAt(distance))

    fun restart(newRoute: Route) {
        route = newRoute
        distance = 0f
    }

    fun update(tpf: Float, network: RoadNetwork) {
        val target = targetSpeed(network) * speedFactor * cruise
        val accel = if (target > speed) ACCELERATION * speedFactor else BRAKING * speedFactor
        speed = if (target > speed) min(target, speed + accel * tpf) else max(target, speed - accel * tpf)
        distance = min(route.path.length, distance + speed * tpf)
        place()
    }

    /** Puts the model at its position on the road, facing along it. */
    fun place() {
        val (hx, hz) = heading()
        node.localTranslation = Vector3f(x, 0f, z)
        // Rotating +X by angle a around Y gives (cos a, 0, -sin a).
        node.localRotation = Quaternion().fromAngleAxis(atan2(-hz, hx), Vector3f.UNIT_Y)
    }

    private fun heading(): Pair<Float, Float> {
        val path = route.path
        val behind = max(0f, distance - 1.5f)
        val ahead = min(path.length, distance + 2.5f)
        val dx = path.x(ahead) - path.x(behind)
        val dz = path.z(ahead) - path.z(behind)
        val len = hypot(dx, dz)
        return if (len < 1e-4f) 1f to 0f else dx / len to dz / len
    }

    private fun targetSpeed(network: RoadNetwork): Float {
        val path = route.path
        if (finished) return 0f
        val step = currentStep() ?: return 0f
        var limit = network.edges[step.edge].speedKmh / 3.6f

        // Slow down for bends: compare the direction now with the direction ~20 m ahead.
        val turn = bendAngle(path, distance, 20f)
        if (turn > 0.35f) limit = min(limit, max(MIN_CORNER_SPEED, limit * (1f - turn / FastMath.PI) * 0.8f))

        // Ease into the final stop.
        val left = path.length - distance
        if (left < 25f) limit = min(limit, max(1.5f, left * 0.5f))

        // Keep a gap to the vehicle in front.
        if (gapAhead < SAFE_GAP) limit = if (gapAhead < STOP_GAP) 0f else min(limit, (gapAhead - STOP_GAP) * 0.8f)
        return limit
    }

    private fun bendAngle(path: Path, at: Float, lookAhead: Float): Float {
        fun dirAt(s: Float): Pair<Float, Float> {
            val a = max(0f, s - 2f)
            val b = min(path.length, s + 2f)
            val dx = path.x(b) - path.x(a)
            val dz = path.z(b) - path.z(a)
            val len = hypot(dx, dz)
            return if (len < 1e-4f) 1f to 0f else dx / len to dz / len
        }
        val (ax, az) = dirAt(at)
        val (bx, bz) = dirAt(min(path.length, at + lookAhead))
        return acos((ax * bx + az * bz).coerceIn(-1f, 1f))
    }

    companion object {
        const val ACCELERATION = 2.5f     // m/s^2
        const val BRAKING = 6f
        const val MIN_CORNER_SPEED = 4f
        const val SAFE_GAP = 14f
        const val STOP_GAP = 6.5f

        /**
         * Distance from [me] to the nearest of [others] that is ahead of it, roughly in its lane and
         * going the same way (a simple car-following rule; crossing traffic is ignored for now).
         */
        fun gapAhead(me: Vehicle, others: Collection<Vehicle>): Float {
            val hx = me.headingX
            val hz = me.headingZ
            var best = Float.MAX_VALUE
            for (o in others) {
                if (o === me) continue
                val dx = o.x - me.x
                val dz = o.z - me.z
                val along = dx * hx + dz * hz
                if (along <= 0f || along > SAFE_GAP + 6f) continue
                val side = abs(-dx * hz + dz * hx)
                if (side > 1.8f) continue
                if (o.headingX * hx + o.headingZ * hz < 0.3f) continue
                best = min(best, along)
            }
            return best
        }
    }
}
