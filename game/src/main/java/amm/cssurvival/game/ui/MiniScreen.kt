package amm.cssurvival.game.ui

import com.jme3.asset.AssetManager
import com.jme3.font.BitmapFont
import com.jme3.font.BitmapText
import com.jme3.font.Rectangle
import com.jme3.material.Material
import com.jme3.material.RenderState
import com.jme3.math.ColorRGBA
import com.jme3.math.Vector2f
import com.jme3.renderer.Camera
import com.jme3.scene.Geometry
import com.jme3.scene.Node
import com.jme3.scene.Spatial
import com.jme3.scene.shape.Quad

/**
 * Tiny 2D "screen" for minigames, built on guiNode.
 *
 * You lay things out in DESIGN units: a 1280x720 canvas with the origin at the TOP-LEFT (y grows
 * downward). The canvas is scaled to the window height and centred horizontally, so it survives
 * resizing and different phone aspect ratios.
 *
 * - [layer] is wiped by [clear] and rebuilt whenever the layout changes (panels, text, buttons).
 * - [overlay] is never wiped by [clear]: use it for things that move every frame (buses...).
 *
 * z-order inside the gui bucket: backdrop 0, panels 1..1.9, buttons 2 (label 3), text 4, overlay as you set it.
 */
class MiniScreen(
    parent: Node,
    private val assets: AssetManager,
    private val font: BitmapFont,
    private val camera: Camera
) {
    private class Target(val button: UiButton, val numbered: Boolean, val action: () -> Unit)

    val root = Node("mini-screen")
    private val layer = Node("mini-layer")
    val overlay = Node("mini-overlay")
    private val targets = mutableListOf<Target>()
    private var lockLeft = 0f

    /** Pixels per design unit. */
    val unit: Float get() = camera.height / 720f
    private val offsetX: Float get() = (camera.width - 1280f * unit) / 2f

    init {
        root.attachChild(layer)
        root.attachChild(overlay)
        parent.attachChild(root)
    }

    /** Design x -> gui pixel x. */
    fun gx(designX: Float): Float = offsetX + designX * unit

    /** Design y (top-left origin) -> gui pixel y. */
    fun gy(designY: Float): Float = camera.height - designY * unit

    fun setVisible(visible: Boolean) {
        root.cullHint = if (visible) Spatial.CullHint.Inherit else Spatial.CullHint.Always
    }

    fun dispose() {
        root.removeFromParent()
    }

    /** Ignore clicks/keys for a moment. Stops the click that opened a screen from also hitting its buttons. */
    fun lockInput(seconds: Float) {
        lockLeft = seconds
    }

    fun tick(dt: Float) {
        if (lockLeft > 0f) lockLeft -= dt
    }

    fun clear() {
        layer.detachAllChildren()
        targets.clear()
    }

    /** A flat quad sized in PIXELS, not attached anywhere. Resize later with setLocalScale(w, h, 1). */
    fun quad(widthPx: Float, heightPx: Float, color: ColorRGBA): Geometry {
        val mat = Material(assets, "Common/MatDefs/Misc/Unshaded.j3md")
        mat.setColor("Color", color)
        mat.additionalRenderState.blendMode = RenderState.BlendMode.Alpha
        val geo = Geometry("quad", Quad(1f, 1f))
        geo.material = mat
        geo.setLocalScale(widthPx, heightPx, 1f)
        return geo
    }

    /** BitmapText sized in PIXELS, not attached anywhere. Its origin is its top-left corner. */
    fun newText(str: String, sizePx: Float, color: ColorRGBA): BitmapText {
        val t = BitmapText(font)
        t.setSize(sizePx)
        t.setColor(color)
        t.setText(str)
        return t
    }

    fun backdrop(color: ColorRGBA) {
        val geo = quad(camera.width.toFloat(), camera.height.toFloat(), color)
        geo.setLocalTranslation(0f, 0f, 0f)
        layer.attachChild(geo)
    }

    /** Rectangle in design units. */
    fun panel(x: Float, y: Float, w: Float, h: Float, color: ColorRGBA, z: Float = 1f): Geometry {
        val geo = quad(w * unit, h * unit, color)
        geo.setLocalTranslation(gx(x), gy(y + h), z)
        layer.attachChild(geo)
        return geo
    }

    /** Text in design units; [size] is a design-unit font size, [wrap] a design-unit width (0 = no wrapping). */
    fun text(str: String, x: Float, y: Float, size: Float, color: ColorRGBA, wrap: Float = 0f): BitmapText {
        val t = newText(str, size * unit, color)
        if (wrap > 0f) t.setBox(Rectangle(0f, 0f, wrap * unit, camera.height.toFloat()))
        t.setLocalTranslation(gx(x), gy(y), 4f)
        layer.attachChild(t)
        return t
    }

    /**
     * Clickable button in design units. [numbered] buttons can also be triggered with the keyboard
     * through [pick] (0 = first numbered button in creation order).
     */
    fun button(
        label: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        size: Float = 26f,
        numbered: Boolean = true,
        action: () -> Unit
    ): UiButton {
        val px = gx(x)
        val py = gy(y + h)
        val b = UiButton(assets, font, label, px, py, w * unit, h * unit, size * unit)
        b.setLocalTranslation(px, py, 2f)
        layer.attachChild(b)
        targets.add(Target(b, numbered, action))
        return b
    }

    fun click(cursor: Vector2f) {
        if (lockLeft > 0f) return
        val t = targets.firstOrNull { it.button.contains(cursor) } ?: return
        t.action()
    }

    fun pick(index: Int) {
        if (lockLeft > 0f) return
        val t = targets.filter { it.numbered }.getOrNull(index) ?: return
        t.action()
    }

    fun hover(cursor: Vector2f) {
        targets.forEach { it.button.setHovered(it.button.contains(cursor)) }
    }
}
