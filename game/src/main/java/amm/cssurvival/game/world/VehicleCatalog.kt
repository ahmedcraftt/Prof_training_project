package amm.cssurvival.game.world

import com.jme3.asset.AssetManager
import com.jme3.bounding.BoundingBox
import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Vector3f
import com.jme3.scene.Node

/**
 * The vehicle models in the game, and how to stand each one up: rotated so its nose points along +X,
 * scaled to real size, wheels on y = 0, centred on the origin.
 */
class VehicleModel(
    val path: String,
    val yaw: Float,
    val scale: Float,
    /** Where the passenger door is, from the vehicle centre (+ = towards the nose). */
    val doorOffsetX: Float,
    /** Node carrying the door animation and the clip name, if the model has one. */
    val doorNode: String? = null,
    val doorClip: String? = null
)

/** A ready-to-clone vehicle: [node] holds the prepared model; sizes are in metres. */
class VehicleTemplate(val model: VehicleModel, val node: Node, val length: Float, val width: Float, val height: Float) {
    /** A new vehicle sharing meshes and textures with the template. */
    fun spawn(name: String): Node = Node(name).apply { attachChild(node.clone(false)) }
}

object VehicleCatalog {

    /** Toyota Hiace (Port Said livery): modelled 1 unit long with the nose at -X. */
    val HIACE = VehicleModel("Models/microbus_hiace.glb", FastMath.PI, 4.7f, doorOffsetX = 0.6f)

    /** VW Crafter: real size, nose at +Z. Has a working sliding side door. */
    val CRAFTER = VehicleModel(
        "Models/microbus_crafter.glb", FastMath.HALF_PI, 1f, doorOffsetX = 1.0f,
        doorNode = "SideRightDoorAction", doorClip = "Sliding side door"
    )

    val MICROBUSES = listOf(HIACE, CRAFTER)

    fun load(assets: AssetManager, model: VehicleModel): VehicleTemplate {
        val spatial = assets.loadModel(model.path)
        spatial.localRotation = Quaternion().fromAngleAxis(model.yaw, Vector3f.UNIT_Y)
        spatial.setLocalScale(model.scale)
        val holder = Node(model.path)
        holder.attachChild(spatial)
        holder.updateGeometricState()
        val bounds = holder.worldBound as BoundingBox
        val c = bounds.center
        spatial.localTranslation = Vector3f(-c.x, -(c.y - bounds.yExtent), -c.z)
        return VehicleTemplate(model, holder, bounds.xExtent * 2f, bounds.zExtent * 2f, bounds.yExtent * 2f)
    }
}
