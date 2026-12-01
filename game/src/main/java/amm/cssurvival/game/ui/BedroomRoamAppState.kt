package amm.cssurvival.game.ui

import amm.cssurvival.game.state.PlayerStats
import com.jme3.app.Application
import com.jme3.app.SimpleApplication
import com.jme3.app.state.BaseAppState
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

class BedroomRoamAppState(
    private val stats: PlayerStats,
    private val onSelectPoi: (BedroomPoi) -> Unit
) : BaseAppState() {

    private lateinit var app: SimpleApplication
    private val roomNode = Node("BedroomScene")
    private val hudNode = Node("BedroomHud")
    private val poiGeometries = mutableMapOf<Geometry, BedroomPoi>()
    private lateinit var hudText: BitmapText
    private lateinit var promptText: BitmapText
    private var hoveredGeom: Geometry? = null
    private var inputRegistered = false

    private val actionListener = ActionListener { name, isPressed, _ ->
        if (!isPressed || !isEnabled) return@ActionListener
        when (name) {
            "poi_click" -> pickPoiAt(app.inputManager.cursorPosition)?.let { onSelectPoi(it) }
            "poi_1" -> onSelectPoi(BedroomPoi.LAPTOP)
            "poi_2" -> onSelectPoi(BedroomPoi.CLOSET)
            "poi_3" -> onSelectPoi(BedroomPoi.NOTEBOOK)
            "poi_4" -> onSelectPoi(BedroomPoi.DOOR)
        }
    }

    override fun initialize(application: Application) {
        app = application as SimpleApplication
        app.flyByCamera?.isEnabled = false
        app.inputManager.isCursorVisible = true

        app.viewPort.backgroundColor = ColorRGBA(0.11f, 0.12f, 0.18f, 1f)
        app.camera.location = Vector3f(0f, 1.6f, 3f)
        app.camera.lookAt(Vector3f(0f, 1.6f, 0f), Vector3f.UNIT_Y)

        buildBedroomPois()
        buildHud(app.assetManager.loadFont("Interface/Fonts/Default.fnt"))
        setupInput()

        app.rootNode.attachChild(roomNode)
        app.guiNode.attachChild(hudNode)

        app.inputManager.isCursorVisible = true
        applyVisibility(isEnabled)
    }

    private fun buildBedroomPois() {
        createPoi("Laptop", Vector3f(-3.2f, 1.0f, 0.5f), Vector3f(1.1f, 0.25f, 0.8f), ColorRGBA.Cyan, BedroomPoi.LAPTOP)
        createPoi("Closet", Vector3f(-1.1f, 1.2f, -1.8f), Vector3f(1.2f, 1.4f, 0.7f), ColorRGBA.Orange, BedroomPoi.CLOSET)
        createPoi("Notebook", Vector3f(1.2f, 0.8f, 1.0f), Vector3f(0.8f, 0.15f, 1.0f), ColorRGBA.Yellow, BedroomPoi.NOTEBOOK)
        createPoi("Door", Vector3f(3.4f, 1.3f, -1.2f), Vector3f(0.5f, 1.5f, 1.2f), ColorRGBA.Green, BedroomPoi.DOOR)
    }

    private fun createPoi(
        name: String,
        pos: Vector3f,
        halfExtents: Vector3f,
        color: ColorRGBA,
        poi: BedroomPoi
    ) {
        val mat = Material(app.assetManager, "Common/MatDefs/Misc/Unshaded.j3md").apply {
            setColor("Color", color)
        }
        val geom = Geometry(name, Box(halfExtents.x, halfExtents.y, halfExtents.z)).apply {
            material = mat
            localTranslation = pos
        }
        roomNode.attachChild(geom)
        poiGeometries[geom] = poi
    }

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
            text = "Click or tap Laptop, Closet, Notebook, or Door (or press 1-4)"
        }
        hudNode.attachChild(hudText)
        hudNode.attachChild(promptText)
        refreshHud()
    }

    private fun refreshHud() {
        if (!::hudText.isInitialized) return
        hudText.text = "Time: ${stats.formattedTime()}  |  Composure: ${stats.composure}%  |  Project Quality: ${stats.projectQuality}%"
    }

    private fun applyVisibility(visible: Boolean) {
        val hint = if (visible) Spatial.CullHint.Inherit else Spatial.CullHint.Always
        roomNode.cullHint = hint
        hudNode.cullHint = hint
    }

    private fun pickPoiAt(cursor: Vector2f): BedroomPoi? {
        val near = app.camera.getWorldCoordinates(cursor, 0f)
        val far = app.camera.getWorldCoordinates(cursor, 1f)
        val dir = far.subtract(near).normalizeLocal()
        val ray = Ray(near, dir)

        val results = CollisionResults()
        roomNode.collideWith(ray, results)
        for (i in 0 until results.size()) {
            val hitGeom = results.getCollision(i).geometry
            poiGeometries[hitGeom]?.let { return it }
        }
        return null
    }

    private fun updateHover() {
        val hit = pickPoiAt(app.inputManager.cursorPosition)?.let { poi ->
            poiGeometries.entries.firstOrNull { it.value == poi }?.key
        }
        if (hit != hoveredGeom) {
            hoveredGeom?.localScale = Vector3f.UNIT_XYZ
            hit?.localScale = Vector3f(1.1f, 1.1f, 1.1f)
            hoveredGeom = hit
            if (::promptText.isInitialized) {
                promptText.text = hit?.let { poiGeometries[it]?.label }
                    ?: "Click or tap Laptop, Closet, Notebook, or Door (or press 1-4)"
            }
        }
    }

    private fun setupInput() {
        val input = app.inputManager
        input.addMapping("poi_click", MouseButtonTrigger(MouseInput.BUTTON_LEFT))
        input.addMapping("poi_1", KeyTrigger(KeyInput.KEY_1))
        input.addMapping("poi_2", KeyTrigger(KeyInput.KEY_2))
        input.addMapping("poi_3", KeyTrigger(KeyInput.KEY_3))
        input.addMapping("poi_4", KeyTrigger(KeyInput.KEY_4))

        input.addListener(actionListener, "poi_click", "poi_1", "poi_2", "poi_3", "poi_4")
        inputRegistered = true
    }

    override fun update(tpf: Float) {
        updateHover()
        refreshHud()
    }

    override fun cleanup(application: Application) {
        roomNode.removeFromParent()
        hudNode.removeFromParent()
        if (inputRegistered) {
            app.inputManager.removeListener(actionListener)
            app.inputManager.deleteMapping("poi_click")
            app.inputManager.deleteMapping("poi_1")
            app.inputManager.deleteMapping("poi_2")
            app.inputManager.deleteMapping("poi_3")
            app.inputManager.deleteMapping("poi_4")
            inputRegistered = false
        }
    }

    override fun onEnable() {
        applyVisibility(true)
        refreshHud()
    }

    override fun onDisable() {
        applyVisibility(false)
    }
}