package amm.cssurvival.game.world

import com.jme3.asset.AssetManager
import com.jme3.material.Material
import com.jme3.material.RenderState
import com.jme3.math.ColorRGBA
import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Vector3f
import com.jme3.renderer.queue.RenderQueue
import com.jme3.scene.Geometry
import com.jme3.scene.shape.Box
import com.jme3.scene.shape.Cylinder
import com.jme3.scene.shape.Quad
import com.jme3.scene.shape.Sphere
import com.jme3.texture.Texture

/**
 * Small helpers to build props out of simple shapes (boxes, blobs, cans, flat cards). Used for the
 * furniture, the mess on the floor and the sleeping student. Everything is lit, so it sits in the
 * room's light like the imported models do.
 */
class Props(private val assets: AssetManager) {

    private val materials = HashMap<ColorRGBA, Material>()

    /** A lit, coloured material (shared per colour). */
    fun lit(color: ColorRGBA): Material = materials.getOrPut(color) {
        Material(assets, "Common/MatDefs/Light/Lighting.j3md").apply {
            setBoolean("UseMaterialColors", true)
            setColor("Diffuse", color)
            setColor("Ambient", color.mult(0.65f))
        }
    }

    /** A lit material showing a texture (posters, papers, the blanket...). */
    fun textured(path: String, alpha: Boolean = false, repeat: Boolean = false): Material =
        Material(assets, "Common/MatDefs/Light/Lighting.j3md").apply {
            val tex = assets.loadTexture(path)
            if (repeat) tex.setWrap(Texture.WrapMode.Repeat)
            setTexture("DiffuseMap", tex)
            setBoolean("UseMaterialColors", true)
            setColor("Diffuse", ColorRGBA.White)
            setColor("Ambient", ColorRGBA(0.7f, 0.7f, 0.7f, 1f))
            if (alpha) {
                additionalRenderState.blendMode = RenderState.BlendMode.Alpha
                setFloat("AlphaDiscardThreshold", 0.4f)
            }
        }

    /** Glows on its own (phone screen, LEDs): unaffected by lights. */
    fun glow(color: ColorRGBA): Material =
        Material(assets, "Common/MatDefs/Misc/Unshaded.j3md").apply { setColor("Color", color) }

    fun box(name: String, min: Vector3f, max: Vector3f, material: Material): Geometry {
        val half = max.subtract(min).multLocal(0.5f)
        return Geometry(name, Box(half.x, half.y, half.z)).apply {
            localTranslation = min.add(half)
            setMaterial(material)
        }
    }

    /** Box by centre and full size, optionally turned around the vertical axis. */
    fun block(name: String, centre: Vector3f, size: Vector3f, material: Material, yaw: Float = 0f): Geometry =
        Geometry(name, Box(size.x / 2f, size.y / 2f, size.z / 2f)).apply {
            localTranslation = centre
            localRotation = Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y)
            setMaterial(material)
        }

    /**
     * A squashed sphere: clothes piles, the blanket lump, the backpack... Few segments on purpose so
     * it looks crumpled rather than perfectly round.
     */
    fun blob(name: String, centre: Vector3f, radii: Vector3f, material: Material, yaw: Float = 0f, segments: Int = 10): Geometry =
        Geometry(name, Sphere(segments, segments + 2, 1f)).apply {
            localTranslation = centre
            localScale = radii
            localRotation = Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y)
            setMaterial(material)
        }

    /** Cylinder standing upright (cans, mugs, the bin); [rotation] tips it over. */
    fun can(name: String, base: Vector3f, radius: Float, height: Float, material: Material, rotation: Quaternion? = null): Geometry {
        val geometry = Geometry(name, Cylinder(2, 14, radius, height, true))
        geometry.setMaterial(material)
        // Cylinder runs along Z: stand it up so it runs along Y.
        val upright = Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X)
        geometry.localRotation = if (rotation != null) rotation.mult(upright) else upright
        val centreOffset = (rotation ?: Quaternion.IDENTITY).mult(Vector3f(0f, height / 2f, 0f))
        geometry.localTranslation = base.add(centreOffset)
        return geometry
    }

    /** A flat card lying on a surface (papers, the pizza box lid art...), facing up, centred at [centre]. */
    fun card(name: String, centre: Vector3f, width: Float, depth: Float, material: Material, yaw: Float = 0f, tilt: Float = 0f): Geometry {
        val geometry = Geometry(name, Quad(width, depth))
        geometry.setMaterial(material)
        // Quad lies in XY; turn it flat (normal +Y), then spin it on the floor.
        val flat = Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X)
        val spin = Quaternion().fromAngles(tilt, yaw, 0f)
        geometry.localRotation = spin.mult(flat)
        geometry.localTranslation = centre.add(spin.mult(Vector3f(-width / 2f, 0f, depth / 2f)))
        return geometry
    }

    /** An upright card on a wall (posters, sticky notes). [normal] points into the room. */
    fun poster(name: String, centre: Vector3f, width: Float, height: Float, material: Material, normal: Vector3f, roll: Float = 0f): Geometry {
        val geometry = Geometry(name, Quad(width, height))
        geometry.setMaterial(material)
        if (material.additionalRenderState.blendMode == RenderState.BlendMode.Alpha) geometry.queueBucket = RenderQueue.Bucket.Transparent
        val look = Quaternion()
        look.lookAt(normal, Vector3f.UNIT_Y)        // the card faces +Z before rotating
        val rot = look.mult(Quaternion().fromAngleAxis(roll, Vector3f.UNIT_Z))
        geometry.localRotation = rot
        geometry.localTranslation = centre.add(rot.mult(Vector3f(-width / 2f, -height / 2f, 0f)))
        return geometry
    }
}
