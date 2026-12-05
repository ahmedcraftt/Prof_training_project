package amm.cssurvival.game.ui

import amm.cssurvival.game.world.Props
import amm.cssurvival.game.world.WorldCollision
import com.jme3.asset.AssetManager
import com.jme3.bounding.BoundingBox
import com.jme3.material.Material
import com.jme3.math.ColorRGBA
import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Vector3f
import com.jme3.scene.Geometry
import com.jme3.scene.Node
import com.jme3.scene.Spatial
import com.jme3.scene.shape.Box

/**
 * The bedroom's furniture and the things you can use (laptop, closet, notebook, door).
 *
 * Built once when the game starts, so the room is complete behind the start screen too. The
 * bedroom state uses [poiRoots] / [poiOf] for aiming at things.
 */
class BedroomFurniture(private val assets: AssetManager, private val world: WorldCollision) {

    companion object {
        const val POI_KEY = "poi"
        const val DESK_TOP = 0.75f
        val DESK_MIN = Vector3f(-3.83f, 0f, -0.30f)      // against the west wall (x = -3.9)
        val DESK_MAX = Vector3f(-3.03f, DESK_TOP, 1.30f)
        const val MATTRESS_TOP = 0.555f                  // measured from bed.glb
        const val NORTH_WALL_Z = -3.98f

        private const val LAPTOP_MODEL = "Models/macbook-pro-14-space-black.glb"
        private const val NOTEBOOK_MODEL = "Models/notebook.glb"
        private const val DOOR_MODEL = "Models/door_wooden_old_-9mb.glb"
        private val WOOD = ColorRGBA(0.36f, 0.23f, 0.13f, 1f)
    }

    val node = Node("Bedroom furniture")
    val poiRoots = mutableMapOf<BedroomPoi, Node>()
    private val props = Props(assets)
    private val propHalfExtents = mutableMapOf<Node, Vector3f>()

    init {
        buildDesk()

        // Laptop open on the desk, screen facing into the room (+x).
        val laptop = loadProp(LAPTOP_MODEL, "Laptop", scale = 1f)
        laptop.localTranslation = Vector3f(-3.40f, DESK_TOP, 0.50f)
        laptop.localRotation = Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_Y)
        registerPoi(laptop, BedroomPoi.LAPTOP)

        // Assignment notebook lying on the bed. The model is pocket-sized, so it is scaled up to A4.
        val notebook = loadProp(NOTEBOOK_MODEL, "Notebook", scale = 1.6f)
        notebook.localTranslation = Vector3f(0.30f, MATTRESS_TOP, -0.55f)
        notebook.localRotation = Quaternion().fromAngleAxis(0.35f, Vector3f.UNIT_Y)
        registerPoi(notebook, BedroomPoi.NOTEBOOK)

        // Closet: still a placeholder box (no model yet), against the north wall.
        val closetMin = Vector3f(-2.7f, 0f, -3.88f)
        val closetMax = Vector3f(-0.9f, 2.2f, -3.28f)
        registerPoi(placeholderBox("Closet", closetMin, closetMax, ColorRGBA.Orange), BedroomPoi.CLOSET)
        world.add(WorldCollision.box("Closet collider", closetMin, closetMax))

        // Front door on the north wall, right of the closet (the east wall has a hole in the room model).
        // The file holds a closed and an open copy in centimetres: keep the closed one, scale to metres.
        val door = loadProp(DOOR_MODEL, "Door", scale = 0.01f) { model ->
            listOf("01_1", "CINEMA_4D_Editor").forEach { name -> findChild(model, name)?.removeFromParent() }
        }
        door.localTranslation = Vector3f(2.0f, 0f, NORTH_WALL_Z + 0.05f)
        registerPoi(door, BedroomPoi.DOOR)
        val half = propHalfExtents.getValue(door)
        val at = door.localTranslation
        world.add(WorldCollision.box("Door collider", Vector3f(at.x - half.x, 0f, at.z - half.z), Vector3f(at.x + half.x, half.y * 2f, at.z + half.z)))
    }

    /** Which point of interest a picked geometry belongs to (walks up to the prop's root). */
    fun poiOf(geometry: Spatial?): BedroomPoi? {
        var s: Spatial? = geometry
        while (s != null) {
            s.getUserData<String>(POI_KEY)?.let { return BedroomPoi.valueOf(it) }
            s = s.parent
        }
        return null
    }

    private fun buildDesk() {
        val desk = Node("Desk")
        val top = 0.04f
        val leg = 0.05f
        val wood = props.lit(WOOD)
        desk.attachChild(props.box("Desk top", Vector3f(DESK_MIN.x, DESK_TOP - top, DESK_MIN.z), DESK_MAX, wood))
        for (x in floatArrayOf(DESK_MIN.x + 0.03f, DESK_MAX.x - 0.03f - leg)) {
            for (z in floatArrayOf(DESK_MIN.z + 0.03f, DESK_MAX.z - 0.03f - leg)) {
                desk.attachChild(props.box("Desk leg", Vector3f(x, 0f, z), Vector3f(x + leg, DESK_TOP - top, z + leg), wood))
            }
        }
        node.attachChild(desk)
        // One solid block: you cannot walk under the desk, and the laptop on it is out of the way.
        world.add(WorldCollision.box("Desk collider", DESK_MIN, DESK_MAX))
    }

    /**
     * Loads a model, centres it on its footprint so its base sits at the node's origin, and wraps it
     * in a Node that also holds an invisible, slightly padded pick box (small props are hard to aim at).
     */
    private fun loadProp(path: String, name: String, scale: Float, prepare: (Spatial) -> Unit = {}): Node {
        val model = assets.loadModel(path)
        prepare(model)
        model.setLocalScale(scale)
        model.updateGeometricState()
        val bounds = model.worldBound as BoundingBox
        val center = bounds.center
        model.localTranslation = Vector3f(-center.x, -(center.y - bounds.yExtent), -center.z)

        val root = Node(name)
        root.attachChild(model)

        val pad = 0.06f
        val pickBox = Geometry("$name pick box", Box(bounds.xExtent + pad, bounds.yExtent + pad, bounds.zExtent + pad))
        pickBox.localTranslation = Vector3f(0f, bounds.yExtent, 0f)
        pickBox.material = unshaded(ColorRGBA(1f, 1f, 1f, 0f))
        pickBox.cullHint = Spatial.CullHint.Always   // never drawn, still hit by rays
        root.attachChild(pickBox)

        node.attachChild(root)
        propHalfExtents[root] = Vector3f(bounds.xExtent, bounds.yExtent, bounds.zExtent)
        return root
    }

    private fun findChild(root: Spatial, name: String): Spatial? {
        var found: Spatial? = null
        root.depthFirstTraversal { if (found == null && it.name == name) found = it }
        return found
    }

    private fun placeholderBox(name: String, min: Vector3f, max: Vector3f, color: ColorRGBA): Node {
        val root = Node(name)
        root.attachChild(props.box(name, min, max, unshaded(color)))
        node.attachChild(root)
        return root
    }

    private fun unshaded(color: ColorRGBA) =
        Material(assets, "Common/MatDefs/Misc/Unshaded.j3md").apply { setColor("Color", color) }

    private fun registerPoi(root: Node, poi: BedroomPoi) {
        root.setUserData(POI_KEY, poi.name)
        poiRoots[poi] = root
    }
}
