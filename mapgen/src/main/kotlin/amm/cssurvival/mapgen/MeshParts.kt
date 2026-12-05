package amm.cssurvival.mapgen

import com.jme3.math.ColorRGBA
import com.jme3.math.Vector3f
import com.jme3.scene.Mesh
import com.jme3.scene.VertexBuffer
import com.jme3.util.BufferUtils
import kotlin.math.cos
import kotlin.math.sin

/**
 * Collects triangles for one mesh (one material) of one tile. Faces are flat-shaded (roads and boxy
 * buildings look right that way), and a quad's two triangles share its 4 vertices.
 * Winding is fixed automatically from the normal you pass, so callers never have to think about
 * clockwise vs counter-clockwise.
 */
class MeshAccumulator(private val withColors: Boolean = false) {
    private val pos = FloatList()
    private val nrm = FloatList()
    private val uv = FloatList()
    private val col = FloatList()
    private val idx = IntList()

    val isEmpty: Boolean get() = idx.size == 0
    val triangleCount: Int get() = idx.size / 3
    private val vertexCount: Int get() = pos.size / 3

    fun tri(
        a: Vector3f, b: Vector3f, c: Vector3f, normal: Vector3f,
        uvs: FloatArray = ZERO_UV, color: ColorRGBA = ColorRGBA.White
    ) {
        val face = b.subtract(a).crossLocal(c.subtract(a))
        if (face.lengthSquared() < 1e-10f) return                 // degenerate
        val base = vertexCount
        vertex(a, normal, uvs[0], uvs[1], color)
        vertex(b, normal, uvs[2], uvs[3], color)
        vertex(c, normal, uvs[4], uvs[5], color)
        if (face.dot(normal) >= 0f) idx.add(base, base + 1, base + 2) else idx.add(base, base + 2, base + 1)
    }

    /** Planar quad a-b-c-d (in order around its edge), [uvs] = 4 (u, v) pairs. */
    fun quad(
        a: Vector3f, b: Vector3f, c: Vector3f, d: Vector3f, normal: Vector3f,
        uvs: FloatArray = ZERO_UV, color: ColorRGBA = ColorRGBA.White
    ) {
        val face = b.subtract(a).crossLocal(c.subtract(a))
        if (face.lengthSquared() < 1e-10f) return
        val base = vertexCount
        vertex(a, normal, uvs[0], uvs[1], color)
        vertex(b, normal, uvs[2], uvs[3], color)
        vertex(c, normal, uvs[4], uvs[5], color)
        vertex(d, normal, uvs[6], uvs[7], color)
        if (face.dot(normal) >= 0f) {
            idx.add(base, base + 1, base + 2); idx.add(base, base + 2, base + 3)
        } else {
            idx.add(base, base + 2, base + 1); idx.add(base, base + 3, base + 2)
        }
    }

    private fun vertex(p: Vector3f, n: Vector3f, u: Float, v: Float, c: ColorRGBA) {
        pos.add(p.x); pos.add(p.y); pos.add(p.z)
        nrm.add(n.x); nrm.add(n.y); nrm.add(n.z)
        uv.add(u); uv.add(v)
        if (withColors) { col.add(c.r); col.add(c.g); col.add(c.b); col.add(c.a) }
    }

    fun toMesh(): Mesh {
        val mesh = Mesh()
        mesh.setBuffer(VertexBuffer.Type.Position, 3, BufferUtils.createFloatBuffer(*pos.toArray()))
        mesh.setBuffer(VertexBuffer.Type.Normal, 3, BufferUtils.createFloatBuffer(*nrm.toArray()))
        mesh.setBuffer(VertexBuffer.Type.TexCoord, 2, BufferUtils.createFloatBuffer(*uv.toArray()))
        if (withColors) mesh.setBuffer(VertexBuffer.Type.Color, 4, BufferUtils.createFloatBuffer(*col.toArray()))
        mesh.setBuffer(VertexBuffer.Type.Index, 3, BufferUtils.createIntBuffer(*idx.toArray()))
        mesh.updateBound()
        mesh.updateCounts()
        return mesh
    }

    private class FloatList {
        private var data = FloatArray(1024)
        var size = 0
            private set
        fun add(v: Float) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }
        fun toArray(): FloatArray = data.copyOf(size)
    }

    private class IntList {
        private var data = IntArray(1024)
        var size = 0
            private set
        fun add(a: Int, b: Int, c: Int) {
            if (size + 3 > data.size) data = data.copyOf(data.size * 2)
            data[size++] = a; data[size++] = b; data[size++] = c
        }
        fun toArray(): IntArray = data.copyOf(size)
    }

    companion object {
        val UP = Vector3f(0f, 1f, 0f)
        private val ZERO_UV = FloatArray(8)
    }
}

/** Geometry helpers that do not depend on tiles. */
object Shapes {

    /** Flat filled circle (used to cover the messy overlap where roads meet). UVs are world-planar. */
    fun disc(out: MeshAccumulator, cx: Float, cz: Float, radius: Float, y: Float, uvScale: Float, segments: Int = 20) {
        val centre = Vector3f(cx, y, cz)
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * 2f * Math.PI.toFloat()
            val a1 = ((i + 1).toFloat() / segments) * 2f * Math.PI.toFloat()
            val p0 = Vector3f(cx + cos(a0) * radius, y, cz + sin(a0) * radius)
            val p1 = Vector3f(cx + cos(a1) * radius, y, cz + sin(a1) * radius)
            out.tri(
                centre, p0, p1, MeshAccumulator.UP,
                floatArrayOf(cx / uvScale, cz / uvScale, p0.x / uvScale, p0.z / uvScale, p1.x / uvScale, p1.z / uvScale)
            )
        }
    }

    /** Signed area of a polygon in the ground plane (x, z). */
    fun signedArea(xs: FloatArray, zs: FloatArray): Float {
        var a = 0f
        for (i in xs.indices) {
            val j = (i + 1) % xs.size
            a += xs[i] * zs[j] - xs[j] * zs[i]
        }
        return a / 2f
    }

    /**
     * Ear-clipping triangulation of a simple polygon (building roofs). Returns index triples.
     * Falls back to a fan if the polygon is self-intersecting and clipping gets stuck.
     */
    fun triangulate(xs: FloatArray, zs: FloatArray): List<IntArray> {
        val n = xs.size
        if (n < 3) return emptyList()
        val sign = if (signedArea(xs, zs) > 0f) 1f else -1f
        val remaining = (0 until n).toMutableList()
        val result = ArrayList<IntArray>()
        var guard = 0
        while (remaining.size > 3 && guard < n * n) {
            guard++
            var clipped = false
            for (k in remaining.indices) {
                val i0 = remaining[(k - 1 + remaining.size) % remaining.size]
                val i1 = remaining[k]
                val i2 = remaining[(k + 1) % remaining.size]
                val cross = (xs[i1] - xs[i0]) * (zs[i2] - zs[i0]) - (zs[i1] - zs[i0]) * (xs[i2] - xs[i0])
                if (cross * sign <= 1e-6f) continue                    // reflex corner, not an ear
                var inside = false
                for (other in remaining) {
                    if (other == i0 || other == i1 || other == i2) continue
                    if (pointInTriangle(xs[other], zs[other], xs[i0], zs[i0], xs[i1], zs[i1], xs[i2], zs[i2])) {
                        inside = true; break
                    }
                }
                if (inside) continue
                result.add(intArrayOf(i0, i1, i2))
                remaining.removeAt(k)
                clipped = true
                break
            }
            if (!clipped) break
        }
        if (remaining.size == 3) {
            result.add(intArrayOf(remaining[0], remaining[1], remaining[2]))
        } else if (remaining.size > 3) {
            for (k in 1 until remaining.size - 1) result.add(intArrayOf(remaining[0], remaining[k], remaining[k + 1]))
        }
        return result
    }

    private fun pointInTriangle(px: Float, pz: Float, ax: Float, az: Float, bx: Float, bz: Float, cx: Float, cz: Float): Boolean {
        val d1 = (px - bx) * (az - bz) - (ax - bx) * (pz - bz)
        val d2 = (px - cx) * (bz - cz) - (bx - cx) * (pz - cz)
        val d3 = (px - ax) * (cz - az) - (cx - ax) * (pz - az)
        val hasNeg = d1 < 0 || d2 < 0 || d3 < 0
        val hasPos = d1 > 0 || d2 > 0 || d3 > 0
        return !(hasNeg && hasPos)
    }
}
