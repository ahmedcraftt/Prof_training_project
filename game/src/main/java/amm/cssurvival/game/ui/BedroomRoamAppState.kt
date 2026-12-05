package amm.cssurvival.game.ui

import amm.cssurvival.game.Cssurvival
import amm.cssurvival.game.state.PlayerStats
import amm.cssurvival.game.world.WorldCollision
import com.jme3.app.Application
import com.jme3.app.state.BaseAppState
import com.jme3.bounding.BoundingBox
import com.jme3.collision.CollisionResults
import com.jme3.font.BitmapFont
import com.jme3.font.BitmapText
import com.jme3.input.KeyInput
import com.jme3.input.MouseInput
import com.jme3.input.controls.ActionListener
import com.jme3.input.controls.KeyTrigger
import com.jme3.input.controls.MouseButtonTrigger
import com.jme3.material.Material
import com.jme3.math.ColorRGBA
import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Ray
import com.jme3.math.Vector2f
import com.jme3.math.Vector3f
import com.jme3.scene.Geometry
import com.jme3.scene.Node
import com.jme3.scene.Spatial
import com.jme3.scene.shape.Box

enum class BedroomPoi(val id: String, val label: String) {
    LAPTOP("poi_laptop", "Laptop: Fix Project"),
    CLOSET("poi_closet", "Closet: Pick Clothes"),
    NOTEBOOK("poi_notebook", "Notebook: Unfinished Assignment"),
    DOOR("poi_door", "Door: Head to Microbus")
}

/** How close (metres from your eyes) you must be to use something. */
private const val REACH = 3.0f
private const val DEFAULT_PROMPT = "Walk up to the Laptop, Closet, Notebook or Door and click / press E (or keys 1-4)"

private val HOVER_SCALE = Vector3f(1.08f, 1.08f, 1.08f)

class BedroomRoamAppState(
    private val stats: PlayerStats,
    private val onSelectPoi: (BedroomPoi) -> Unit
) : BaseAppState() {

    private lateinit var app: Cssurvival
    private lateinit var world: WorldCollision

    /** The room's furniture is built by the game at start-up (see BedroomFurniture). */
    private lateinit var furniture: BedroomFurniture
    private val hudNode = Node("BedroomHud")
    private val poiRoots get() = furniture.poiRoots

    private lateinit var hudText: BitmapText
    private lateinit var promptText: BitmapText
    private lateinit var crosshair: BitmapText
    private var inputLock = 0f
    private var hovered: BedroomPoi? = null
    private var inputRegistered = false

    private val actionListener = ActionListener { name, isPressed, _ ->
        if (!isPressed || !isEnabled || inputLock > 0f) return@ActionListener
        when (name) {
            "poi_click", "poi_use" -> pickPoiAt(aimPoint())?.let { onSelectPoi(it) }
            "poi_1" -> onSelectPoi(BedroomPoi.LAPTOP)
            "poi_2" -> onSelectPoi(BedroomPoi.CLOSET)
            "poi_3" -> onSelectPoi(BedroomPoi.NOTEBOOK)
            "poi_4" -> onSelectPoi(BedroomPoi.DOOR)
        }
    }

    override fun initialize(application: Application) {
        app = application as Cssurvival
        world = app.worldCollision
        furniture = app.furniture
        app.viewPort.backgroundColor = ColorRGBA(0.11f, 0.12f, 0.18f, 1f)

        buildHud(app.assetManager.loadFont("Interface/Fonts/Default.fnt"))
        setupInput()

        app.guiNode.attachChild(hudNode)
        applyVisibility(isEnabled)
    }

    // ------------------------------------------------------------------ picking

    /** Mouse position when the cursor is free, screen centre (the crosshair) while looking around. */
    private fun aimPoint(): Vector2f =
        if (app.inputManager.isCursorVisible) app.inputManager.cursorPosition
        else Vector2f(app.camera.width / 2f, app.camera.height / 2f)

    /** The point of interest under [cursor], if it is within reach and nothing solid is in the way. */
    private fun pickPoiAt(cursor: Vector2f): BedroomPoi? {
        val near = app.camera.getWorldCoordinates(cursor, 0f)
        val far = app.camera.getWorldCoordinates(cursor, 1f)
        val dir = far.subtract(near).normalizeLocal()

        val results = CollisionResults()
        furniture.node.collideWith(Ray(near, dir).apply { limit = REACH }, results)

        for (i in 0 until results.size()) {
            val hit = results.getCollision(i)
            if (hit.distance > REACH) break
            val poi = furniture.poiOf(hit.geometry) ?: continue
            // A wall or the bed between you and the prop blocks it. The prop's own collider sits
            // exactly where the prop is, so allow a little slack.
            val blocker = world.raycast(near, dir, hit.distance)
            if (blocker != null && blocker.distance < hit.distance - 0.15f && !isOwnCollider(blocker.point, poi)) {
                return null
            }
            return poi
        }
        return null
    }

    private fun isOwnCollider(point: Vector3f, poi: BedroomPoi): Boolean {
        val root = poiRoots[poi] ?: return false
        val bounds = root.worldBound as? BoundingBox ?: return false
        return bounds.intersects(point)
    }

    private fun updateHover() {
        val poi = pickPoiAt(aimPoint())
        if (poi == hovered) return
        hovered?.let { poiRoots[it]?.localScale = Vector3f.UNIT_XYZ }
        poi?.let { poiRoots[it]?.localScale = HOVER_SCALE }
        hovered = poi
        promptText.text = poi?.let { "[E / Click]  ${it.label}" } ?: DEFAULT_PROMPT
    }

    private fun clearHover() {
        hovered?.let { poiRoots[it]?.localScale = Vector3f.UNIT_XYZ }
        hovered = null
        if (::promptText.isInitialized) promptText.text = DEFAULT_PROMPT
    }

    // ------------------------------------------------------------------ HUD + input

    private fun buildHud(font: BitmapFont) {
        val h = app.camera.height.toFloat()
        hudText = BitmapText(font).apply {
            setSize(22f)
            color = ColorRGBA.White
            setLocalTranslation(24f, h - 24f, 1f)
        }
        promptText = BitmapText(font).apply {
            setSize(22f)
            color = ColorRGBA(1f, 0.85f, 0.35f, 1f)
            setLocalTranslation(24f, 54f, 1f)
            text = DEFAULT_PROMPT
        }
        crosshair = BitmapText(font).apply {
            setSize(28f)
            color = ColorRGBA.White
            text = "+"
            setLocalTranslation(app.camera.width / 2f - 8f, h / 2f + 12f, 1f)
        }
        hudNode.attachChild(crosshair)
        hudNode.attachChild(hudText)
        hudNode.attachChild(promptText)
        refreshHud()
    }

    private fun refreshHud() {
        if (!::hudText.isInitialized) return
        hudText.text = "Time: ${stats.formattedTime()}  |  Composure: ${stats.composure}%  |  Project Quality: ${stats.projectQuality}%"
    }

    private fun applyVisibility(visible: Boolean) {
        hudNode.cullHint = if (visible) Spatial.CullHint.Inherit else Spatial.CullHint.Always
    }

    private fun setupInput() {
        val input = app.inputManager
        input.addMapping("poi_click", MouseButtonTrigger(MouseInput.BUTTON_LEFT))
        input.addMapping("poi_1", KeyTrigger(KeyInput.KEY_1))
        input.addMapping("poi_2", KeyTrigger(KeyInput.KEY_2))
        input.addMapping("poi_3", KeyTrigger(KeyInput.KEY_3))
        input.addMapping("poi_4", KeyTrigger(KeyInput.KEY_4))
        input.addMapping("poi_use", KeyTrigger(KeyInput.KEY_E))

        input.addListener(actionListener, "poi_click", "poi_use", "poi_1", "poi_2", "poi_3", "poi_4")
        inputRegistered = true
    }

    override fun update(tpf: Float) {
        if (inputLock > 0f) inputLock -= tpf
        crosshair.cullHint = if (app.inputManager.isCursorVisible) Spatial.CullHint.Always else Spatial.CullHint.Inherit
        updateHover()
        refreshHud()
    }

    override fun cleanup(application: Application) {
        hudNode.removeFromParent()
        if (inputRegistered) {
            app.inputManager.removeListener(actionListener)
            listOf("poi_click", "poi_1", "poi_2", "poi_3", "poi_4", "poi_use").forEach {
                app.inputManager.deleteMapping(it)
            }
            inputRegistered = false
        }
    }

    override fun onEnable() {
        applyVisibility(true)
        refreshHud()
        inputLock = 0.3f   // the click that brought us here must not also hit a point of interest
    }

    override fun onDisable() {
        applyVisibility(false)
        clearHover()
    }
}
