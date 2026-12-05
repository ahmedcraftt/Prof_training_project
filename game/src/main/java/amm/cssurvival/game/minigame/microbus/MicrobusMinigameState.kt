package amm.cssurvival.game.minigame.microbus

import amm.cssurvival.game.minigame.MinigameResult
import amm.cssurvival.game.ui.MiniScreen
import amm.cssurvival.game.world.VehicleCatalog
import amm.cssurvival.game.world.VehicleModel
import amm.cssurvival.game.world.VehicleTemplate
import com.jme3.anim.AnimComposer
import com.jme3.app.Application
import com.jme3.app.SimpleApplication
import com.jme3.app.state.BaseAppState
import com.jme3.font.BitmapFont
import com.jme3.font.BitmapText
import com.jme3.input.KeyInput
import com.jme3.input.MouseInput
import com.jme3.input.controls.ActionListener
import com.jme3.input.controls.KeyTrigger
import com.jme3.input.controls.MouseButtonTrigger
import com.jme3.light.AmbientLight
import com.jme3.light.DirectionalLight
import com.jme3.material.Material
import com.jme3.material.RenderState
import com.jme3.math.ColorRGBA
import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Vector3f
import com.jme3.renderer.Camera
import com.jme3.renderer.ViewPort
import com.jme3.renderer.queue.RenderQueue
import com.jme3.scene.Geometry
import com.jme3.scene.Node
import com.jme3.scene.Spatial
import com.jme3.scene.control.BillboardControl
import com.jme3.scene.shape.Box
import kotlin.math.exp
import kotlin.math.max
import kotlin.random.Random

private const val CLICK = "bus_click"
private const val YES = "bus_yes"
private const val NO = "bus_no"
private val KEY_NAMES = (1..4).map { "bus_k$it" }
private val KEY_CODES = intArrayOf(KeyInput.KEY_1, KeyInput.KEY_2, KeyInput.KEY_3, KeyInput.KEY_4)

// ---------------------------------------------------------------------------------------------
// Street layout, in metres. The road runs along X. You stand on the pavement at +Z looking at the
// road (-Z). Traffic drives on the right like in Egypt, so buses go left -> right (+X) with their
// passenger side facing you.
// ---------------------------------------------------------------------------------------------
private const val ROAD_NEAR_EDGE = 4.0f              // z where the pavement starts
private const val ROAD_FAR_EDGE = -3.6f
private const val CURB_HEIGHT = 0.15f
private val LANE_Z = floatArrayOf(2.0f, -1.6f)       // [near lane, far lane], same as Bus.lane
private val EYE = Vector3f(0f, CURB_HEIGHT + 1.65f, 6.5f)
private val LOOK_AT = Vector3f(0f, 0.9f, 0f)
private const val FIELD_OF_VIEW = 65f

/** How far from the bus side you stop when boarding, and the line the seat thief runs along. */
private const val BOARDING_STEP = 1.5f
private const val THIEF_STEP = 0.5f
private const val FINISH_SECONDS = 1.6f

/** Hail window (HAIL_START..HAIL_END of the bus progress) maps onto x = -HAIL_HALF_WIDTH..+HAIL_HALF_WIDTH. */
private const val HAIL_HALF_WIDTH = 4.5f
private const val DESPAWN_X = 30f

private fun progressToX(progress: Float): Float {
    val window = HAIL_END - HAIL_START
    return -HAIL_HALF_WIDTH + (progress - HAIL_START) / window * (2f * HAIL_HALF_WIDTH)
}

private val SKY = ColorRGBA(0.62f, 0.75f, 0.90f, 1f)
private val ASPHALT = ColorRGBA(0.16f, 0.16f, 0.18f, 1f)
private val PAVEMENT = ColorRGBA(0.62f, 0.60f, 0.56f, 1f)
private val CURB = ColorRGBA(0.85f, 0.85f, 0.82f, 1f)
private val LINE = ColorRGBA(0.92f, 0.92f, 0.85f, 1f)
private val HAIL_PAINT = ColorRGBA(1f, 0.85f, 0.2f, 0.10f)
private val HAIL_EDGE = ColorRGBA(1f, 0.82f, 0.15f, 1f)
private val POLE = ColorRGBA(0.35f, 0.37f, 0.40f, 1f)
private val SIGN_BLUE = ColorRGBA(0.12f, 0.32f, 0.62f, 1f)
private val BUILDING_COLORS = listOf(
    ColorRGBA(0.86f, 0.80f, 0.68f, 1f), ColorRGBA(0.78f, 0.70f, 0.60f, 1f),
    ColorRGBA(0.70f, 0.74f, 0.76f, 1f), ColorRGBA(0.88f, 0.86f, 0.80f, 1f),
    ColorRGBA(0.74f, 0.62f, 0.52f, 1f)
)
private val SHIRTS = listOf(
    ColorRGBA(0.75f, 0.2f, 0.2f, 1f), ColorRGBA(0.2f, 0.45f, 0.3f, 1f), ColorRGBA(0.55f, 0.5f, 0.2f, 1f)
)
private val SKIN_3D = ColorRGBA(0.80f, 0.60f, 0.45f, 1f)
private val TROUSERS = ColorRGBA(0.15f, 0.17f, 0.25f, 1f)

// HUD colours
private val PANEL = ColorRGBA(0.05f, 0.06f, 0.10f, 0.55f)
private val WHITE = ColorRGBA(0.95f, 0.95f, 0.98f, 1f)
private val DIM = ColorRGBA(0.80f, 0.83f, 0.92f, 1f)
private val YELLOW = ColorRGBA(1f, 0.85f, 0.35f, 1f)
private val SKIN = ColorRGBA(0.93f, 0.74f, 0.58f, 1f)
private val TIMER_BAR = ColorRGBA(1f, 0.55f, 0.25f, 1f)

/**
 * The microbus minigame in 3D: hail the right bus with the right sign, answer the driver, beat the
 * seat thief. Game rules live in [MicrobusGame]; this state only draws them.
 *
 * The street is rendered in its own ViewPort with its own camera, so the bedroom scene and the main
 * camera are left untouched while you are outside. The HUD (signs, messages) stays a 2D overlay.
 *
 * Call [begin] to start a run; [onFinished] fires once with the result.
 */
class MicrobusMinigameState(
    private val onFinished: (MinigameResult) -> Unit
) : BaseAppState() {

    private class BusView(val busId: Int, val node: Node, val model: VehicleModel, val template: VehicleTemplate, val sign: Node) {
        var lastX = 0f
        var speed = 0f
        var departing = false
        var doorOpened = false
    }

    private lateinit var app: SimpleApplication
    private lateinit var screen: MiniScreen
    private lateinit var font: BitmapFont

    private val world = Node("MicrobusStreet")
    private val traffic = Node("Traffic")
    private lateinit var camera3d: Camera
    private lateinit var view: ViewPort
    private val templates = mutableMapOf<VehicleModel, VehicleTemplate>()

    private var game: MicrobusGame? = null
    private val busViews = mutableMapOf<Int, BusView>()
    private val busModelRng = Random.Default
    private lateinit var thief: Node
    private var thiefActive = false

    private var builtPhase: Phase? = null
    private var builtStage: Stage? = null
    private var messageText: BitmapText? = null
    private var shownMessage = ""
    private var timerBar: Geometry? = null
    private var fadeQuad: Geometry? = null
    private var finishDelay = -1f
    private var lastWidth = -1
    private var lastHeight = -1

    private val camTarget = Vector3f(EYE)
    private val lookTarget = Vector3f(LOOK_AT)
    private val lookCurrent = Vector3f(LOOK_AT)

    private val listener = ActionListener { name, pressed, _ ->
        if (pressed && isEnabled) {
            if (name == CLICK) {
                screen.click(app.inputManager.cursorPosition)
            } else if (name == YES) {
                if (game?.phase == Phase.ASKING) screen.pick(0)
            } else if (name == NO) {
                if (game?.phase == Phase.ASKING) screen.pick(1)
            } else if (name.startsWith("bus_k")) {
                screen.pick(name.removePrefix("bus_k").toInt() - 1)
            }
        }
    }

    // ================================================================== lifecycle

    override fun initialize(application: Application) {
        app = application as SimpleApplication
        font = app.assetManager.loadFont("Interface/Fonts/Default.fnt")
        screen = MiniScreen(app.guiNode, app.assetManager, font, app.camera)
        screen.setVisible(false)

        camera3d = app.camera.clone()
        camera3d.setFrustumPerspective(FIELD_OF_VIEW, camera3d.width.toFloat() / camera3d.height, 0.05f, 300f)
        view = app.renderManager.createMainView("MicrobusStreetView", camera3d)
        view.setClearFlags(true, true, true)
        view.backgroundColor = SKY
        view.attachScene(world)
        view.isEnabled = false

        buildStreet()
        VehicleCatalog.MICROBUSES.forEach { templates[it] = VehicleCatalog.load(app.assetManager, it) }
        thief = person("Seat thief", ColorRGBA(0.85f, 0.45f, 0.1f, 1f))
        world.attachChild(traffic)

        val input = app.inputManager
        input.addMapping(CLICK, MouseButtonTrigger(MouseInput.BUTTON_LEFT))
        input.addMapping(YES, KeyTrigger(KeyInput.KEY_Y))
        input.addMapping(NO, KeyTrigger(KeyInput.KEY_N))
        KEY_NAMES.forEachIndexed { i, name -> input.addMapping(name, KeyTrigger(KEY_CODES[i])) }
        input.addListener(listener, *(listOf(CLICK, YES, NO) + KEY_NAMES).toTypedArray())
    }

    /** Starts a fresh run. */
    fun begin() {
        game = MicrobusGame()
        clearTraffic()
        finishDelay = -1f
        builtPhase = null
        builtStage = null
        thiefActive = false
        thief.removeFromParent()
        fadeQuad?.removeFromParent()
        fadeQuad = null
        camTarget.set(EYE)
        lookTarget.set(LOOK_AT)
        lookCurrent.set(LOOK_AT)
        camera3d.location = EYE
        camera3d.lookAt(LOOK_AT, Vector3f.UNIT_Y)
        screen.lockInput(0.3f)
        isEnabled = true
    }

    override fun update(tpf: Float) {
        val g = game
        screen.tick(tpf)

        if (app.camera.width != lastWidth || app.camera.height != lastHeight) {
            lastWidth = app.camera.width
            lastHeight = app.camera.height
            camera3d.resize(lastWidth, lastHeight, true)
            camera3d.setFrustumPerspective(FIELD_OF_VIEW, lastWidth.toFloat() / lastHeight, 0.05f, 300f)
            builtPhase = null
        }
        screen.hover(app.inputManager.cursorPosition)

        if (g != null) {
            if (finishDelay >= 0f) {
                finishDelay -= tpf
                fadeOut(1f - (finishDelay / FINISH_SECONDS).coerceIn(0f, 1f))
                if (finishDelay < 0f) {
                    game = null
                    onFinished(g.result())
                }
            } else {
                g.update(tpf)
                if (g.phase != builtPhase || g.stage != builtStage) buildHud(g)
                syncHud(g)
                if (g.phase == Phase.DONE) finishDelay = FINISH_SECONDS
            }
            syncBuses(g, tpf)
            updateThief(g, tpf)
            updateCamera(g, tpf)
        }

        // This scene is not under rootNode, so it has to be updated by hand.
        world.updateLogicalState(tpf)
        world.updateGeometricState()
    }

    override fun cleanup(application: Application) {
        val input = app.inputManager
        input.removeListener(listener)
        (listOf(CLICK, YES, NO) + KEY_NAMES).forEach { if (input.hasMapping(it)) input.deleteMapping(it) }
        screen.dispose()
        app.renderManager.removeMainView(view)
        app.viewPort.isEnabled = true
    }

    override fun onEnable() {
        if (!::screen.isInitialized) return
        screen.setVisible(true)
        view.isEnabled = true
        app.viewPort.isEnabled = false   // no need to draw the bedroom behind the street
    }

    override fun onDisable() {
        if (!::screen.isInitialized) return
        screen.setVisible(false)
        view.isEnabled = false
        app.viewPort.isEnabled = true
    }

    // ================================================================== the street (built once)

    private fun buildStreet() {
        world.addLight(AmbientLight(ColorRGBA.White.mult(0.7f)))
        world.addLight(DirectionalLight(Vector3f(-0.4f, -1f, -0.55f).normalizeLocal(), ColorRGBA.White.mult(1.6f)))

        // Road and pavements, long enough to hide their ends.
        world.attachChild(box("Road", Vector3f(-80f, -0.05f, ROAD_FAR_EDGE), Vector3f(80f, 0f, ROAD_NEAR_EDGE), ASPHALT))
        world.attachChild(box("Pavement", Vector3f(-80f, 0f, ROAD_NEAR_EDGE), Vector3f(80f, CURB_HEIGHT, 14f), PAVEMENT))
        world.attachChild(box("Curb", Vector3f(-80f, 0f, ROAD_NEAR_EDGE), Vector3f(80f, CURB_HEIGHT + 0.01f, ROAD_NEAR_EDGE + 0.25f), CURB))
        world.attachChild(box("Far pavement", Vector3f(-80f, 0f, -8f), Vector3f(80f, CURB_HEIGHT, ROAD_FAR_EDGE), PAVEMENT))

        // Dashed line between the two lanes.
        val laneSplit = (LANE_Z[0] + LANE_Z[1]) / 2f
        var x = -80f
        while (x < 80f) {
            world.attachChild(box("Lane dash", Vector3f(x, 0f, laneSplit - 0.06f), Vector3f(x + 2.5f, 0.005f, laneSplit + 0.06f), LINE))
            x += 5f
        }

        // The stretch of road where a driver will actually stop for you: a light tint, painted edges
        // and a label on the asphalt.
        val zone = box(
            "Hail zone",
            Vector3f(-HAIL_HALF_WIDTH, 0f, ROAD_FAR_EDGE + 0.2f), Vector3f(HAIL_HALF_WIDTH, 0.006f, ROAD_NEAR_EDGE - 0.1f),
            HAIL_PAINT, lit = false
        )
        zone.material.additionalRenderState.blendMode = RenderState.BlendMode.Alpha
        zone.queueBucket = RenderQueue.Bucket.Transparent
        world.attachChild(zone)
        for (edge in floatArrayOf(-HAIL_HALF_WIDTH, HAIL_HALF_WIDTH - 0.25f)) {
            world.attachChild(box("Hail zone edge", Vector3f(edge, 0f, ROAD_FAR_EDGE + 0.2f), Vector3f(edge + 0.25f, 0.009f, ROAD_NEAR_EDGE - 0.1f), HAIL_EDGE))
        }
        val zoneLabel = worldText("HAIL ZONE", 0.7f, HAIL_EDGE)
        zoneLabel.localRotation = Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X)
        // Lying flat, the text's top edge is at the given z and it extends towards +z.
        zoneLabel.setLocalTranslation(-zoneLabel.lineWidth / 2f, 0.012f, ROAD_NEAR_EDGE - 0.35f - zoneLabel.lineHeight)
        world.attachChild(zoneLabel)

        // Bus stop pole with a sign, next to you.
        val poleX = 4.6f
        world.attachChild(box("Stop pole", Vector3f(poleX, CURB_HEIGHT, 4.5f), Vector3f(poleX + 0.08f, 2.9f, 4.58f), POLE))
        world.attachChild(box("Stop sign", Vector3f(poleX - 0.36f, 2.3f, 4.56f), Vector3f(poleX + 0.44f, 2.9f, 4.6f), SIGN_BLUE))
        val stopLabel = worldText("MICROBUS", 0.16f, ColorRGBA.White)
        stopLabel.setLocalTranslation(poleX + 0.04f - stopLabel.lineWidth / 2f, 2.7f, 4.62f)
        world.attachChild(stopLabel)

        // A row of Alexandria-ish apartment blocks across the street.
        val rng = Random(7)
        x = -70f
        while (x < 70f) {
            val width = 6f + rng.nextFloat() * 6f
            val height = 9f + rng.nextFloat() * 14f
            val depth = 8f + rng.nextFloat() * 4f
            val color = BUILDING_COLORS[rng.nextInt(BUILDING_COLORS.size)]
            world.attachChild(box("Building", Vector3f(x, 0f, -8.5f - depth), Vector3f(x + width - 0.4f, height, -8.5f), color))
            addWindows(x, x + width - 0.4f, height, -8.49f)
            x += width
        }

        // A couple of people waiting with you (just for company).
        listOf(Vector3f(-2.4f, CURB_HEIGHT, 5.2f), Vector3f(3.1f, CURB_HEIGHT, 5.6f)).forEachIndexed { i, p ->
            val person = person("Waiting person $i", SHIRTS[i % SHIRTS.size])
            person.localTranslation = p
            world.attachChild(person)
        }
    }

    private fun addWindows(x0: Float, x1: Float, height: Float, z: Float) {
        val glass = ColorRGBA(0.25f, 0.32f, 0.40f, 1f)
        var y = 3f
        while (y < height - 1.5f) {
            var x = x0 + 0.8f
            while (x < x1 - 1.2f) {
                world.attachChild(box("Window", Vector3f(x, y, z), Vector3f(x + 1.0f, y + 1.3f, z + 0.02f), glass))
                x += 2.0f
            }
            y += 3f
        }
    }

    /** A very simple standing figure (legs, body, head) whose feet are at the node origin. */
    private fun person(name: String, shirt: ColorRGBA): Node {
        val node = Node(name)
        node.attachChild(box("Legs", Vector3f(-0.18f, 0f, -0.12f), Vector3f(0.18f, 0.85f, 0.12f), TROUSERS))
        node.attachChild(box("Body", Vector3f(-0.24f, 0.85f, -0.15f), Vector3f(0.24f, 1.5f, 0.15f), shirt))
        node.attachChild(box("Head", Vector3f(-0.12f, 1.52f, -0.12f), Vector3f(0.12f, 1.78f, 0.12f), SKIN_3D))
        return node
    }

    private fun box(name: String, min: Vector3f, max: Vector3f, color: ColorRGBA, lit: Boolean = true): Geometry {
        val half = max.subtract(min).multLocal(0.5f)
        val geometry = Geometry(name, Box(half.x, half.y, half.z))
        geometry.localTranslation = min.add(half)
        geometry.material = if (lit) {
            Material(app.assetManager, "Common/MatDefs/Light/Lighting.j3md").apply {
                setBoolean("UseMaterialColors", true)
                setColor("Diffuse", color)
                setColor("Ambient", color.mult(0.7f))
            }
        } else {
            Material(app.assetManager, "Common/MatDefs/Misc/Unshaded.j3md").apply { setColor("Color", color) }
        }
        return geometry
    }

    /** Text placed in the 3D world (size in metres). Its origin is the top-left corner. */
    private fun worldText(text: String, size: Float, color: ColorRGBA): BitmapText {
        val t = BitmapText(font)
        t.setSize(size)
        t.setColor(color)
        t.setText(text)
        t.queueBucket = RenderQueue.Bucket.Transparent
        return t
    }

    // ================================================================== buses

    private fun createBusView(bus: Bus): BusView {
        val model = VehicleCatalog.MICROBUSES[busModelRng.nextInt(VehicleCatalog.MICROBUSES.size)]
        val template = templates.getValue(model)
        val node = template.spawn("bus-${bus.id}")      // shares meshes and textures with the template

        // Route sign floating over the roof, always turned to face you.
        val sign = Node("Route sign")
        val label = worldText(bus.route.title.uppercase(), 0.42f, ColorRGBA(0.08f, 0.08f, 0.1f, 1f))
        val pad = 0.14f
        val back = box(
            "Sign board",
            Vector3f(-label.lineWidth / 2f - pad, -label.lineHeight / 2f - pad, -0.01f),
            Vector3f(label.lineWidth / 2f + pad, label.lineHeight / 2f + pad, 0f),
            ColorRGBA(1f, 0.92f, 0.45f, 1f), lit = false
        )
        label.setLocalTranslation(-label.lineWidth / 2f, label.lineHeight / 2f, 0.01f)
        sign.attachChild(back)
        sign.attachChild(label)
        sign.addControl(BillboardControl())
        sign.localTranslation = Vector3f(0f, template.height + 0.55f, 0f)
        node.attachChild(sign)

        traffic.attachChild(node)
        val view = BusView(bus.id, node, model, template, sign)
        view.lastX = progressToX(bus.progress)
        return view
    }

    private fun clearTraffic() {
        traffic.detachAllChildren()
        busViews.clear()
    }

    private fun syncBuses(g: MicrobusGame, tpf: Float) {
        val alive = g.buses.associateBy { it.id }

        for (bus in g.buses) {
            val view = busViews.getOrPut(bus.id) { createBusView(bus) }
            val x = progressToX(bus.progress)
            if (tpf > 0f) view.speed = (x - view.lastX) / tpf
            view.lastX = x
            view.node.localTranslation = Vector3f(x, 0f, LANE_Z[bus.lane])
        }

        // Buses the rules are done with (ignored you, drove off after a wrong answer...) do not just
        // vanish: they pull away down the road and are removed once out of sight.
        val iterator = busViews.values.iterator()
        while (iterator.hasNext()) {
            val view = iterator.next()
            if (view.busId in alive) continue
            view.departing = true
            view.speed = max(view.speed, 2f) + 5f * tpf
            view.lastX += view.speed * tpf
            view.node.localTranslation = view.node.localTranslation.clone().setX(view.lastX)
            if (view.lastX > DESPAWN_X) {
                view.node.removeFromParent()
                iterator.remove()
            }
        }

        // Open the sliding door of the bus you are getting on, and hide its route sign: up close it
        // would fill the whole screen.
        val stopped = stoppedBus(g) ?: return
        if (g.phase == Phase.BOARDING || g.phase == Phase.DONE) {
            stopped.sign.cullHint = Spatial.CullHint.Always
            if (!stopped.doorOpened) {
                stopped.doorOpened = true
                openDoor(stopped)
            }
        }
    }

    private fun stoppedBus(g: MicrobusGame): BusView? {
        if (g.phase != Phase.ASKING && g.phase != Phase.BOARDING && g.phase != Phase.DONE) return null
        val bus = g.buses.firstOrNull() ?: return null
        return busViews[bus.id]
    }

    private fun openDoor(view: BusView) {
        val nodeName = view.model.doorNode ?: return
        val clip = view.model.doorClip ?: return
        val doorNode = findNode(view.node, nodeName) ?: return
        val composer = doorNode.getControl(AnimComposer::class.java) ?: return
        composer.setCurrentAction(clip, AnimComposer.DEFAULT_LAYER, false)
    }

    private fun findNode(root: Spatial, name: String): Spatial? {
        var found: Spatial? = null
        root.depthFirstTraversal { if (found == null && it.name == name) found = it }
        return found
    }

    /** Where you stand to step into [view]: by its passenger door, on the pavement side. */
    private fun doorPoint(view: BusView, step: Float): Vector3f {
        val pos = view.node.localTranslation
        return Vector3f(pos.x + view.model.doorOffsetX, CURB_HEIGHT + 1.6f, pos.z + view.template.width / 2f + step)
    }

    // ================================================================== thief + camera

    private fun updateThief(g: MicrobusGame, tpf: Float) {
        val bus = stoppedBus(g)
        if (g.thiefIncoming && bus != null && !thiefActive) {
            // Comes running from behind the bus, between you and the bus, so you see him cut in.
            thiefActive = true
            val lane = doorPoint(bus, THIEF_STEP)
            thief.localTranslation = Vector3f(lane.x - 5f, CURB_HEIGHT, lane.z)
            thief.localRotation = Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_Y)
            world.attachChild(thief)
        }
        if (!thiefActive) return

        if (bus != null && g.phase == Phase.BOARDING) {
            // Get to the door right as the boarding timer runs out.
            val door = doorPoint(bus, 0.15f).setY(CURB_HEIGHT)
            val pos = thief.localTranslation
            val left = door.subtract(pos)
            val distance = left.length()
            val time = max(g.boardingTimeLeft, 0.05f)
            if (distance > 0.05f) {
                thief.localTranslation = pos.add(left.normalizeLocal().multLocal(minOf(distance, distance / time * tpf)))
            }
        } else {
            // The thief is on the bus now (or the moment passed): gone.
            thiefActive = false
            thief.removeFromParent()
        }
    }

    private fun updateCamera(g: MicrobusGame, tpf: Float) {
        val bus = stoppedBus(g)
        when {
            bus != null && (g.phase == Phase.BOARDING || g.phase == Phase.DONE) -> {
                // Walk up to the door, looking in (and a little back, where a thief would come from).
                camTarget.set(doorPoint(bus, BOARDING_STEP))
                val inside = if (g.phase == Phase.DONE) -0.6f else 0f
                lookTarget.set(bus.node.localTranslation.add(bus.model.doorOffsetX - 0.6f, 1.1f, inside))
            }
            bus != null && g.phase == Phase.ASKING -> {
                camTarget.set(EYE)
                lookTarget.set(bus.node.localTranslation.add(bus.model.doorOffsetX + 1.2f, 1.4f, 0f)) // the driver
            }
            else -> {
                camTarget.set(EYE)
                lookTarget.set(LOOK_AT)
            }
        }
        val blend = 1f - exp(-3.5f * tpf)
        camera3d.location = camera3d.location.clone().interpolateLocal(camTarget, blend)
        lookCurrent.interpolateLocal(lookTarget, blend)
        camera3d.lookAt(lookCurrent, Vector3f.UNIT_Y)
    }

    // ================================================================== HUD (2D overlay)

    private fun buildHud(g: MicrobusGame) {
        builtPhase = g.phase
        builtStage = g.stage
        shownMessage = ""
        timerBar = null

        screen.clear()

        screen.panel(24f, 14f, 680f, 196f, PANEL, 1f)
        screen.text("MICROBUS STOP", 40f, 22f, 32f, YELLOW)
        screen.text("Going to: ${g.target.title.uppercase()}", 40f, 64f, 28f, WHITE)
        messageText = screen.text("", 40f, 104f, 24f, WHITE, wrap = 650f)
        screen.text(g.stage.label, 40f, 180f, 18f, DIM)

        if (g.stage.showLegend) {
            screen.panel(714f, 8f, 552f, 104f, PANEL, 1f)
            Destination.values().forEachIndexed { i, d ->
                val x = 728f + i * 135f
                drawGesture(d.gesture, x + 20f, 12f, 56f)
                screen.text(d.title, x, 74f, 16f, WHITE)
            }
        }

        when (g.phase) {
            Phase.WAITING -> {
                Gesture.values().forEachIndexed { i, gesture ->
                    val x = 40f + i * 305f
                    screen.button("${i + 1}", x, 612f, 285f, 84f, 32f) { game?.gesture(gesture) }
                    drawGesture(gesture, x + 120f, 618f, 72f)
                }
            }
            Phase.ASKING -> {
                val q = g.question
                screen.panel(40f, 520f, 1200f, 76f, PANEL, 1f)
                if (q != null) screen.text("Driver: \"${q.phrase}\"", 60f, 536f, 36f, YELLOW)
                screen.button("1. YES  (Y)", 40f, 620f, 590f, 76f, 32f) { game?.answer(true) }
                screen.button("2. NO  (N)", 650f, 620f, 590f, 76f, 32f) { game?.answer(false) }
                timerBar = screen.panel(40f, 604f, 1200f, 10f, TIMER_BAR, 3f)
            }
            Phase.BOARDING, Phase.DONE -> Unit
        }
    }

    /** Fades the screen to black while you squeeze into the bus. */
    private fun fadeOut(amount: Float) {
        val fade = fadeQuad ?: screen.quad(1f, 1f, ColorRGBA(0f, 0f, 0f, 0f)).also {
            it.setLocalTranslation(0f, 0f, 10f)
            screen.overlay.attachChild(it)
            fadeQuad = it
        }
        fade.setLocalScale(app.camera.width.toFloat(), app.camera.height.toFloat(), 1f)
        fade.material.setColor("Color", ColorRGBA(0f, 0f, 0f, amount * 0.85f))
    }

    private fun drawGesture(gesture: Gesture, x: Float, y: Float, size: Float) {
        val s = size / 100f
        gesture.rects.forEach { r ->
            screen.panel(x + r[0] * s, y + r[1] * s, r[2] * s, r[3] * s, SKIN, 3f)
        }
    }

    private fun syncHud(g: MicrobusGame) {
        if (g.message != shownMessage) {
            shownMessage = g.message
            messageText?.text = g.message
        }
        val bar = timerBar
        if (bar != null && g.answerTotal > 0f) {
            val frac = (g.answerTimeLeft / g.answerTotal).coerceIn(0f, 1f)
            bar.setLocalScale(1200f * screen.unit * frac, 10f * screen.unit, 1f)
        }
    }
}
