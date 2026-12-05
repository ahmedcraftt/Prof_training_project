package amm.cssurvival.game.city

import amm.cssurvival.game.minigame.MinigameResult
import amm.cssurvival.game.ui.MiniScreen
import amm.cssurvival.game.world.VehicleCatalog
import amm.cssurvival.game.world.VehicleTemplate
import com.jme3.app.Application
import com.jme3.app.SimpleApplication
import com.jme3.app.state.BaseAppState
import com.jme3.font.BitmapText
import com.jme3.input.KeyInput
import com.jme3.input.controls.ActionListener
import com.jme3.input.controls.KeyTrigger
import com.jme3.light.AmbientLight
import com.jme3.light.DirectionalLight
import com.jme3.material.Material
import com.jme3.math.ColorRGBA
import com.jme3.math.Vector3f
import com.jme3.renderer.Camera
import com.jme3.renderer.ViewPort
import com.jme3.scene.Geometry
import com.jme3.scene.Mesh
import com.jme3.scene.Node
import com.jme3.scene.VertexBuffer
import com.jme3.scene.shape.Box
import com.jme3.util.BufferUtils
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

private const val SKIP = "ride_skip"
private const val FAST = "ride_fast"
private const val VIEW = "ride_view"

private const val FAST_FORWARD = 5f
private const val TRAFFIC_COUNT = 12
private const val TRAFFIC_SPAWN_MIN = 60f
private const val TRAFFIC_SPAWN_MAX = 320f
private const val TRAFFIC_DESPAWN = 480f
/** Game-clock speed of the trip: Alexandria traffic averages roughly this, whatever we show. */
private const val TRIP_KMH_FOR_CLOCK = 25f

private val SKY = ColorRGBA(0.64f, 0.77f, 0.92f, 1f)
private val GROUND = ColorRGBA(0.40f, 0.38f, 0.34f, 1f)
private val PANEL = ColorRGBA(0.05f, 0.06f, 0.10f, 0.6f)
private val WHITE = ColorRGBA(0.95f, 0.95f, 0.98f, 1f)
private val DIM = ColorRGBA(0.78f, 0.82f, 0.92f, 1f)
private val YELLOW = ColorRGBA(1f, 0.85f, 0.35f, 1f)

/**
 * Scene 2.5: riding the microbus through the generated city (made by :mapgen from OpenStreetMap)
 * from the place called "home" to the place called "campus". You watch; F fast-forwards, V switches
 * between the chase camera and a window seat, ENTER skips the ride.
 *
 * Like the microbus minigame it renders in its own ViewPort, so the bedroom scene is left alone.
 * If the city has not been generated, [isAvailable] is false and the game flow skips this scene.
 */
class CityRideAppState(
    private val manifestPath: String = "Scenes/alex/city.json",
    private val onFinished: (MinigameResult) -> Unit
) : BaseAppState() {

    private enum class CameraMode { CHASE, WINDOW }

    private lateinit var app: SimpleApplication
    private lateinit var screen: MiniScreen
    private lateinit var camera3d: Camera
    private lateinit var view: ViewPort
    private val world = Node("City ride")
    private lateinit var ground: Geometry

    // Loaded on the first ride (big files: no need to pay for them if the player never gets here).
    private var manifest: CityManifest? = null
    private var network: RoadNetwork? = null
    private var streamer: CityStreamer? = null
    private val templates = ArrayList<VehicleTemplate>()

    private var bus: Vehicle? = null
    private var busTemplate: VehicleTemplate? = null
    private val traffic = ArrayList<Vehicle>()
    private val trafficNode = Node("Traffic")
    private val rng = Random.Default

    private var fastHeld = false
    private var cameraMode = CameraMode.CHASE
    private var finishing = -1f
    private var skipped = false
    private var routeLength = 0f
    private var hudTimer = 0f
    private var lastWidth = -1
    private var lastHeight = -1

    private var streetText: BitmapText? = null
    private var distanceText: BitmapText? = null
    private var miniMap: Node? = null
    private var miniDot: Geometry? = null
    private var mapTransform: FloatArray? = null     // [left px, top px, scale px/m, minX, minZ]
    private var fade: Geometry? = null

    private val listener = ActionListener { name, pressed, _ ->
        if (!isEnabled) return@ActionListener
        when (name) {
            FAST -> fastHeld = pressed
            SKIP -> if (pressed && finishing < 0f) { skipped = true; finishing = 0.8f }
            VIEW -> if (pressed) cameraMode = if (cameraMode == CameraMode.CHASE) CameraMode.WINDOW else CameraMode.CHASE
        }
    }

    /** True when the city files exist (run :mapgen to make them). */
    fun isAvailable(): Boolean = ::app.isInitialized && CityFiles.exists(app.assetManager, manifestPath)

    // ================================================================== lifecycle

    override fun initialize(application: Application) {
        app = application as SimpleApplication
        val font = app.assetManager.loadFont("Interface/Fonts/Default.fnt")
        screen = MiniScreen(app.guiNode, app.assetManager, font, app.camera)
        screen.setVisible(false)

        camera3d = app.camera.clone()
        camera3d.setFrustumPerspective(65f, camera3d.width.toFloat() / camera3d.height, 0.1f, 900f)
        view = app.renderManager.createMainView("CityRideView", camera3d)
        view.setClearFlags(true, true, true)
        view.backgroundColor = SKY
        view.attachScene(world)
        view.isEnabled = false

        world.addLight(AmbientLight(ColorRGBA.White.mult(0.75f)))
        world.addLight(DirectionalLight(Vector3f(-0.4f, -1f, -0.55f).normalizeLocal(), ColorRGBA.White.mult(1.5f)))
        ground = Geometry("Ground", Box(1200f, 0.01f, 1200f)).apply {
            material = Material(app.assetManager, "Common/MatDefs/Light/Lighting.j3md").apply {
                setBoolean("UseMaterialColors", true)
                setColor("Diffuse", GROUND)
                setColor("Ambient", GROUND.mult(0.8f))
            }
        }
        world.attachChild(ground)
        world.attachChild(trafficNode)

        val input = app.inputManager
        input.addMapping(SKIP, KeyTrigger(KeyInput.KEY_RETURN))
        input.addMapping(FAST, KeyTrigger(KeyInput.KEY_F))
        input.addMapping(VIEW, KeyTrigger(KeyInput.KEY_V))
        input.addListener(listener, SKIP, FAST, VIEW)
    }

    /** Starts a ride from "home" to "campus". Returns false (and does nothing) if no route exists. */
    fun begin(): Boolean {
        loadCity()
        val m = manifest ?: return false
        val net = network ?: return false

        val route = planRoute(m, net) ?: return false
        routeLength = route.path.length

        clearVehicles()
        val template = templates[rng.nextInt(templates.size)]
        busTemplate = template
        val busNode = template.spawn("My microbus")
        trafficNode.attachChild(busNode)
        bus = Vehicle(busNode, route).also { it.place() }

        streamer?.preload(route.path.x(0f), route.path.z(0f))
        repeat(TRAFFIC_COUNT) { spawnTraffic() }

        finishing = -1f
        skipped = false
        fastHeld = false
        cameraMode = CameraMode.CHASE
        builtHud = false
        placeCamera(1f)
        isEnabled = true
        return true
    }

    private fun loadCity() {
        if (manifest != null) return
        val assets = app.assetManager
        val m = CityFiles.readManifest(CityFiles.readText(assets, manifestPath))
        manifest = m
        network = RoadNetwork(CityFiles.readRoads(CityFiles.readText(assets, m.roadsAsset)))
        streamer = CityStreamer(assets, m, loadRadius = 450f, unloadRadius = 600f).also { world.attachChild(it.root) }
        VehicleCatalog.MICROBUSES.forEach { templates.add(VehicleCatalog.load(assets, it)) }
    }

    /** home -> campus, falling back to nearby junctions (and finally to the two ends of the map). */
    private fun planRoute(m: CityManifest, net: RoadNetwork): Route? {
        val home = m.place("home")
        val campus = m.place("campus")
        val starts = candidates(net, home?.x, home?.z)
        val ends = candidates(net, campus?.x, campus?.z, fallbackFar = true)
        for (s in starts) for (e in ends) {
            net.findRoute(s, e)?.let { return it }
        }
        return null
    }

    private fun candidates(net: RoadNetwork, x: Float?, z: Float?, fallbackFar: Boolean = false): List<Int> {
        val nodes = (0 until net.nodeCount).filter { net.outgoingSteps(it).isNotEmpty() || !fallbackFar }
        if (x == null || z == null) {
            // No place configured: use the node furthest east (or west) as a sensible default.
            return nodes.sortedBy { if (fallbackFar) -net.nodeX(it) else net.nodeX(it) }.take(5)
        }
        return nodes.sortedBy { hypot(net.nodeX(it) - x, net.nodeZ(it) - z) }.take(5)
    }

    override fun update(tpf: Float) {
        val me = bus ?: return
        val net = network ?: return
        screen.tick(tpf)

        if (app.camera.width != lastWidth || app.camera.height != lastHeight) {
            lastWidth = app.camera.width
            lastHeight = app.camera.height
            camera3d.resize(lastWidth, lastHeight, true)
            camera3d.setFrustumPerspective(65f, lastWidth.toFloat() / lastHeight, 0.1f, 900f)
            builtHud = false
        }
        if (!builtHud) buildHud(me)

        // Fast-forward = simulate more time per frame (in small steps), so speeds stay real and the
        // bus is back at normal speed the moment F is released.
        val steps = if (fastHeld) FAST_FORWARD.toInt() else 1
        repeat(steps) {
            val all = traffic + me
            for (v in all) {
                v.gapAhead = Vehicle.gapAhead(v, all)
                v.update(tpf, net)
            }
            updateTraffic()
        }

        streamer?.update(me.x, me.z)
        ground.setLocalTranslation(me.x, -0.03f, me.z)
        placeCamera(tpf)

        hudTimer -= tpf
        if (hudTimer <= 0f) {
            hudTimer = 0.25f
            refreshHud(me, net)
        }
        moveMiniMapDot(me)

        if (finishing < 0f && me.finished) finishing = 1.2f
        if (finishing >= 0f) {
            finishing -= tpf
            fadeOut(1f - (finishing / 1.2f).coerceIn(0f, 1f))
            if (finishing < 0f) finish()
        }

        world.updateLogicalState(tpf)
        world.updateGeometricState()
    }

    private fun finish() {
        val minutes = max(3, (routeLength / 1000f / TRIP_KMH_FOR_CLOCK * 60f).roundToInt())
        val km = "%.1f".format(routeLength / 1000f)
        val result = if (skipped) {
            MinigameResult(minutes, 0, 0, "ARRIVED AT CAMPUS", "You dozed off against the window for $km km.")
        } else {
            MinigameResult(minutes, 2, 0, "ARRIVED AT CAMPUS", "$km km of Alexandria through the window. The sea breeze helps.")
        }
        bus = null
        clearVehicles()
        streamer?.clear()
        onFinished(result)
    }

    override fun cleanup(application: Application) {
        app.inputManager.removeListener(listener)
        listOf(SKIP, FAST, VIEW).forEach { if (app.inputManager.hasMapping(it)) app.inputManager.deleteMapping(it) }
        screen.dispose()
        app.renderManager.removeMainView(view)
        app.viewPort.isEnabled = true
    }

    override fun onEnable() {
        if (!::screen.isInitialized) return
        screen.setVisible(true)
        view.isEnabled = true
        app.viewPort.isEnabled = false
    }

    override fun onDisable() {
        if (!::screen.isInitialized) return
        screen.setVisible(false)
        view.isEnabled = false
        app.viewPort.isEnabled = true
        fastHeld = false
    }

    // ================================================================== traffic

    private fun spawnTraffic() {
        val net = network ?: return
        val me = bus ?: return
        repeat(20) {
            val start = rng.nextInt(net.nodeCount)
            val d = hypot(net.nodeX(start) - me.x, net.nodeZ(start) - me.z)
            if (d < TRAFFIC_SPAWN_MIN || d > TRAFFIC_SPAWN_MAX) return@repeat
            val route = randomRouteFrom(net, start) ?: return@repeat
            val node = templates[rng.nextInt(templates.size)].spawn("Traffic")
            trafficNode.attachChild(node)
            val v = Vehicle(node, route)
            v.cruise = 0.8f + rng.nextFloat() * 0.3f           // some drive slower than others
            v.place()
            traffic.add(v)
            return
        }
    }

    private fun randomRouteFrom(net: RoadNetwork, start: Int): Route? {
        repeat(6) {
            val end = rng.nextInt(net.nodeCount)
            if (end != start) net.findRoute(start, end)?.let { if (it.path.length > 80f) return it }
        }
        return null
    }

    private fun updateTraffic() {
        val net = network ?: return
        val me = bus ?: return
        val iterator = traffic.iterator()
        while (iterator.hasNext()) {
            val v = iterator.next()
            val far = hypot(v.x - me.x, v.z - me.z) > TRAFFIC_DESPAWN
            if (v.finished && !far) {
                val last = v.route.steps.lastOrNull()?.let { net.endNode(it) }
                val next = last?.let { randomRouteFrom(net, it) }
                if (next != null) { v.restart(next); continue }
            }
            if (far || v.finished) {
                v.node.removeFromParent()
                iterator.remove()
            }
        }
        if (traffic.size < TRAFFIC_COUNT) spawnTraffic()
    }

    private fun clearVehicles() {
        trafficNode.detachAllChildren()
        traffic.clear()
    }

    // ================================================================== camera

    private fun placeCamera(tpf: Float) {
        val me = bus ?: return
        val hx = me.headingX
        val hz = me.headingZ
        val pos = Vector3f(me.x, 0f, me.z)
        when (cameraMode) {
            CameraMode.CHASE -> {
                val eye = pos.add(-hx * 9f, 3.8f, -hz * 9f)
                val look = pos.add(hx * 10f, 1.4f, hz * 10f)
                val blend = 1f - exp(-9f * tpf)
                camera3d.location = camera3d.location.clone().interpolateLocal(eye, blend)
                camera3d.lookAt(look, Vector3f.UNIT_Y)
            }
            CameraMode.WINDOW -> {
                // Front passenger seat (right-hand side), looking out through the windscreen.
                val forward = (busTemplate?.length ?: 5f) / 2f - 1.35f
                val rx = -hz
                val rz = hx
                val eye = pos.add(hx * forward + rx * 0.45f, 1.65f, hz * forward + rz * 0.45f)
                camera3d.location = eye
                camera3d.lookAt(eye.add(hx * 10f + rx * 1.5f, -0.6f, hz * 10f + rz * 1.5f), Vector3f.UNIT_Y)
            }
        }
    }

    // ================================================================== HUD

    private var builtHud = false

    private fun buildHud(me: Vehicle) {
        builtHud = true
        screen.clear()
        screen.overlay.detachAllChildren()
        fade = null
        screen.panel(24f, 14f, 560f, 150f, PANEL, 1f)
        screen.text("MICROBUS RIDE  >  CAMPUS", 40f, 22f, 30f, YELLOW)
        streetText = screen.text("", 40f, 64f, 26f, WHITE, wrap = 530f)
        distanceText = screen.text("", 40f, 104f, 22f, DIM)
        screen.panel(24f, 666f, 760f, 40f, PANEL, 1f)
        screen.text("F: fast-forward     V: change view     ENTER: skip the ride", 40f, 674f, 22f, WHITE)
        screen.text(manifest?.attribution ?: "", 900f, 690f, 14f, DIM)
        buildMiniMap(me)
    }

    private fun refreshHud(me: Vehicle, net: RoadNetwork) {
        val step = me.currentStep()
        val raw = step?.let { net.edges[it.edge].name } ?: ""
        // The default bitmap font has no Arabic glyphs: show ASCII names only (OSM name:en when present).
        val street = if (raw.isNotEmpty() && raw.all { it.code < 128 }) raw else "an unnamed street"
        streetText?.text = "On $street"
        val left = max(0f, routeLength - me.distance)
        val speedKmh = me.speed * 3.6f
        distanceText?.text = "%.1f km to go   |   %d km/h%s".format(
            left / 1000f, speedKmh.roundToInt(), if (fastHeld) "   >> x${FAST_FORWARD.toInt()}" else ""
        )
    }

    /** North-up map of the whole road network in the top-right corner, the route in yellow. */
    private fun buildMiniMap(me: Vehicle) {
        val m = manifest ?: return
        val net = network ?: return
        val box = 250f
        val left = screen.gx(1280f - box - 24f)
        val top = screen.gy(14f)
        val sizePx = box * screen.unit
        val spanX = max(1f, m.maxX - m.minX)
        val spanZ = max(1f, m.maxZ - m.minZ)
        val scale = (sizePx - 16f) / max(spanX, spanZ)
        mapTransform = floatArrayOf(left + 8f, top - 8f, scale, m.minX, m.minZ)

        val node = Node("Mini map")
        val bg = screen.quad(sizePx, sizePx, PANEL)
        bg.setLocalTranslation(left, top - sizePx, 0f)
        node.attachChild(bg)

        val roads = ArrayList<Float>()
        net.edges.forEach { e ->
            for (i in 0 until e.pointCount - 1) {
                mapPoint(e.points[i * 2], e.points[i * 2 + 1], roads)
                mapPoint(e.points[i * 2 + 2], e.points[i * 2 + 3], roads)
            }
        }
        node.attachChild(lines("Map roads", roads, ColorRGBA(0.75f, 0.75f, 0.8f, 0.9f), 1f))

        val path = me.route.path
        val routeLines = ArrayList<Float>()
        for (i in 0 until path.xs.size - 1) {
            mapPoint(path.xs[i], path.zs[i], routeLines)
            mapPoint(path.xs[i + 1], path.zs[i + 1], routeLines)
        }
        node.attachChild(lines("Map route", routeLines, YELLOW, 3f))

        miniDot = screen.quad(9f, 9f, ColorRGBA(1f, 0.25f, 0.2f, 1f))
        node.attachChild(miniDot)
        screen.overlay.attachChild(node)
        miniMap = node
        moveMiniMapDot(me)
    }

    private fun mapPoint(x: Float, z: Float, out: MutableList<Float>) {
        val t = mapTransform ?: return
        out.add(t[0] + (x - t[3]) * t[2]); out.add(t[1] - (z - t[4]) * t[2]); out.add(1f)
    }

    private fun lines(name: String, coords: List<Float>, color: ColorRGBA, width: Float): Geometry {
        val mesh = Mesh()
        mesh.mode = Mesh.Mode.Lines
        mesh.setBuffer(VertexBuffer.Type.Position, 3, BufferUtils.createFloatBuffer(*coords.toFloatArray()))
        mesh.setBuffer(VertexBuffer.Type.Index, 2, BufferUtils.createIntBuffer(*IntArray(coords.size / 3) { it }))
        mesh.updateBound()
        return Geometry(name, mesh).apply {
            material = Material(app.assetManager, "Common/MatDefs/Misc/Unshaded.j3md").apply {
                setColor("Color", color)
                additionalRenderState.lineWidth = width
            }
        }
    }

    private fun moveMiniMapDot(me: Vehicle) {
        val t = mapTransform ?: return
        miniDot?.setLocalTranslation(t[0] + (me.x - t[3]) * t[2] - 4.5f, t[1] - (me.z - t[4]) * t[2] - 4.5f, 3f)
    }

    private fun fadeOut(amount: Float) {
        val f = fade ?: screen.quad(1f, 1f, ColorRGBA(0f, 0f, 0f, 0f)).also {
            it.setLocalTranslation(0f, 0f, 10f)
            screen.overlay.attachChild(it)
            fade = it
        }
        f.setLocalScale(app.camera.width.toFloat(), app.camera.height.toFloat(), 1f)
        f.material.setColor("Color", ColorRGBA(0f, 0f, 0f, amount * 0.9f))
    }
}
