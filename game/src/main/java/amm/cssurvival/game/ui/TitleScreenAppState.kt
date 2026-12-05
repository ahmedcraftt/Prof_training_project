package amm.cssurvival.game.ui

import com.jme3.app.Application
import com.jme3.app.SimpleApplication
import com.jme3.app.state.BaseAppState
import com.jme3.input.KeyInput
import com.jme3.input.MouseInput
import com.jme3.input.controls.ActionListener
import com.jme3.input.controls.KeyTrigger
import com.jme3.input.controls.MouseButtonTrigger
import com.jme3.material.Material
import com.jme3.material.RenderState
import com.jme3.math.ColorRGBA
import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Vector2f
import com.jme3.math.Vector3f
import com.jme3.scene.Geometry
import com.jme3.scene.Node
import com.jme3.scene.Spatial
import com.jme3.scene.shape.Quad
import com.jme3.ui.Picture
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val ART = "Interface/Title"
private const val UP = "title_up"
private const val DOWN = "title_down"
private const val GO = "title_go"
private const val CLICK = "title_click"

// Design canvas 1280 x 720, origin top-left (like MiniScreen); scaled to the window height.
private const val LOGO_X = 640f
private const val LOGO_Y = 290f
private const val LOGO_W = 760f
private const val LOGO_ASPECT = 941f / 1672f

/**
 * Camera over the room while the title shows: high up near the door, looking across at the bed, so the
 * sleeper sprawled on it sits to the right of the logo and the messy floor shows around the buttons.
 * Override with -Dtitle.eye=x,y,z / -Dtitle.target=x,y,z (and -Dtitle.noUi=true to hide the UI).
 */
private val CAMERA_EYE = Vector3f(0.4f, 2.0f, -2.0f)
private val CAMERA_TARGET = Vector3f(1.5f, 0.6f, 0.2f)

/**
 * Start screen of "مشروع Last Lecture", in comic style.
 *
 * Only the logo and the START / QUIT buttons are drawn; nothing else sits on top. Behind them you see the real 3D
 * bedroom, the player asleep in a messy room, the phone about to ring, with the camera drifting slowly.
 *
 * Art: tools/title/make_title_assets.py (Bangers font, OFL). Logo: Interface/Title/logo.png.
 * Author: Abdelrahman Samy - https://abdelrahmansamy.com
 */
class TitleScreenAppState(private val onStart: () -> Unit) : BaseAppState() {

    private class Button(val node: Node, val normal: Picture, val hover: Picture, val w: Float, val h: Float, val phase: Float)

    private lateinit var app: SimpleApplication
    private val root = Node("Title screen")
    private lateinit var logo: Picture
    private lateinit var fade: Geometry

    private val buttons = ArrayList<Button>()
    private var selected = 0
    private var time = 0f
    private var leaving = -1f
    private var pressedPop = 0f

    private val unit: Float get() = app.camera.height / 720f
    private val offsetX: Float get() = (app.camera.width - 1280f * unit) / 2f
    private fun gx(x: Float) = offsetX + x * unit
    private fun gy(y: Float) = app.camera.height - y * unit

    private val listener = ActionListener { name, pressed, _ ->
        if (!pressed || !isEnabled || leaving >= 0f) return@ActionListener
        when (name) {
            UP -> selected = (selected + buttons.size - 1) % buttons.size
            DOWN -> selected = (selected + 1) % buttons.size
            GO -> activate(selected)
            CLICK -> buttonUnderCursor()?.let { activate(it) }
        }
    }

    // ================================================================== lifecycle

    override fun initialize(application: Application) {
        app = application as SimpleApplication

        logo = picture("$ART/logo.png")
        root.attachChild(logo)

        addButton("start", 300f, 90f)
        addButton("quit", 220f, 75f)

        fade = Geometry("Fade", Quad(1f, 1f)).apply {
            material = flat(ColorRGBA(0f, 0f, 0f, 0f))
            cullHint = Spatial.CullHint.Always
        }
        root.attachChild(fade)

        val input = app.inputManager
        input.addMapping(UP, KeyTrigger(KeyInput.KEY_UP))
        input.addMapping(DOWN, KeyTrigger(KeyInput.KEY_DOWN))
        input.addMapping(GO, KeyTrigger(KeyInput.KEY_RETURN), KeyTrigger(KeyInput.KEY_SPACE))
        input.addMapping(CLICK, MouseButtonTrigger(MouseInput.BUTTON_LEFT))
        input.addListener(listener, UP, DOWN, GO, CLICK)
    }

    override fun onEnable() {
        app.guiNode.attachChild(root)
        app.inputManager.isCursorVisible = true
        // -Dtitle.noUi=true hides the logo and buttons: handy for framing the room shot.
        if (java.lang.Boolean.getBoolean("title.noUi")) root.cullHint = Spatial.CullHint.Always
    }

    override fun onDisable() {
        root.removeFromParent()
    }

    override fun cleanup(application: Application) {
        val input = app.inputManager
        input.removeListener(listener)
        listOf(UP, DOWN, GO, CLICK).forEach { if (input.hasMapping(it)) input.deleteMapping(it) }
        root.removeFromParent()
        app.viewPort.isEnabled = true
    }

    override fun update(tpf: Float) {
        time += tpf
        val w = app.camera.width.toFloat()
        val h = app.camera.height.toFloat()

        updateCamera()

        // The logo: the one thing that stays exactly where it is.
        val lw = LOGO_W * unit
        val lh = lw * LOGO_ASPECT
        logo.setWidth(lw)
        logo.setHeight(lh)
        logo.setLocalTranslation(gx(LOGO_X) - lw / 2f, gy(LOGO_Y) - lh / 2f, 5f)

        updateButtons(tpf)

        if (leaving >= 0f) {
            leaving -= tpf
            fade.cullHint = Spatial.CullHint.Inherit
            fade.setLocalScale(w, h, 1f)
            fade.setLocalTranslation(0f, 0f, 20f)
            fade.material.setColor("Color", ColorRGBA(0f, 0f, 0f, (1f - leaving / 0.55f).coerceIn(0f, 1f)))
            if (leaving < 0f) {
                app.stateManager.detach(this)
                onStart()
            }
        }
    }

    // ================================================================== camera

    private val eye = parseVector(System.getProperty("title.eye")) ?: CAMERA_EYE
    private val target = parseVector(System.getProperty("title.target")) ?: CAMERA_TARGET

    /** Slow drift and gentle bob around the room view; the logo stays put on top. */
    private fun updateCamera() {
        val cam = app.camera
        val sway = Vector3f(sin(time * 0.18f) * 0.15f, sin(time * 0.27f) * 0.05f, cos(time * 0.18f) * 0.1f)
        cam.location = eye.add(sway)
        cam.lookAt(target.add(sin(time * 0.23f) * 0.08f, 0f, 0f), Vector3f.UNIT_Y)
    }

    private fun parseVector(text: String?): Vector3f? {
        val parts = text?.split(',')?.mapNotNull { it.trim().toFloatOrNull() } ?: return null
        return if (parts.size == 3) Vector3f(parts[0], parts[1], parts[2]) else null
    }

    // ================================================================== buttons

    private fun addButton(name: String, w: Float, h: Float) {
        val node = Node(name)
        val normal = picture("$ART/$name.png")
        val hover = picture("$ART/${name}_hover.png").apply { cullHint = Spatial.CullHint.Always }
        node.attachChild(normal)
        node.attachChild(hover)
        root.attachChild(node)
        buttons.add(Button(node, normal, hover, w, h, buttons.size * 1.7f))
    }

    private fun buttonCentre(i: Int): Vector2f = if (i == 0) Vector2f(640f, 588f) else Vector2f(640f, 672f)

    private fun updateButtons(tpf: Float) {
        buttonUnderCursor()?.let { if (leaving < 0f) selected = it }
        if (pressedPop > 0f) pressedPop = max(0f, pressedPop - tpf)
        buttons.forEachIndexed { i, b ->
            val active = i == selected
            val pop = if (active && pressedPop > 0f) 0.25f * sin(pressedPop / 0.3f * FastMath.PI) else 0f
            val scale = (if (active) 1.12f else 1f) + 0.03f * sin(time * 3f + b.phase) + pop
            val w = b.w * unit * scale
            val h = b.h * unit * scale
            for (p in listOf(b.normal, b.hover)) {
                p.setWidth(w)
                p.setHeight(h)
                p.setLocalTranslation(-w / 2f, -h / 2f, 0f)
            }
            b.normal.cullHint = if (active) Spatial.CullHint.Always else Spatial.CullHint.Inherit
            b.hover.cullHint = if (active) Spatial.CullHint.Inherit else Spatial.CullHint.Always
            val c = buttonCentre(i)
            b.node.setLocalTranslation(gx(c.x), gy(c.y), 7f)
            b.node.localRotation = Quaternion().fromAngleAxis(0.045f * sin(time * 2.1f + b.phase), Vector3f.UNIT_Z)
        }
    }

    private fun buttonUnderCursor(): Int? {
        if (!::app.isInitialized) return null
        val cursor = app.inputManager.cursorPosition
        buttons.indices.forEach { i ->
            val c = buttonCentre(i)
            val b = buttons[i]
            val halfW = b.w * unit / 2f
            val halfH = b.h * unit / 2f
            if (cursor.x in gx(c.x) - halfW..gx(c.x) + halfW && cursor.y in gy(c.y) - halfH..gy(c.y) + halfH) return i
        }
        return null
    }

    private fun activate(i: Int) {
        selected = i
        pressedPop = 0.3f
        if (i == 0) {
            leaving = 0.55f
        } else {
            app.stop()
        }
    }

    // ================================================================== helpers

    private fun picture(path: String): Picture = Picture(path).apply {
        setImage(app.assetManager, path, true)
    }

    private fun flat(color: ColorRGBA) = Material(app.assetManager, "Common/MatDefs/Misc/Unshaded.j3md").apply {
        setColor("Color", color)
        additionalRenderState.blendMode = RenderState.BlendMode.Alpha
    }
}
