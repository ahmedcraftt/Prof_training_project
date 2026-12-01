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
import kotlin.math.min

private val TITLE_COLOR = ColorRGBA(1f, 0.82f, 0.3f, 1f)
private val BODY_COLOR = ColorRGBA(0.93f, 0.93f, 0.96f, 1f)
private val FOOTER_COLOR = ColorRGBA(0.6f, 0.66f, 0.85f, 1f)

fun hexColor(hex: String): ColorRGBA {
    val v = hex.removePrefix("#").toLong(16).toInt()
    return ColorRGBA(
        ((v shr 16) and 0xFF) / 255f,
        ((v shr 8) and 0xFF) / 255f,
        (v and 0xFF) / 255f,
        1f
    )
}

private fun makeText(font: BitmapFont, text: String, size: Float, color: ColorRGBA): BitmapText {
    val bitmapText = BitmapText(font)
    bitmapText.setSize(size)
    bitmapText.setColor(color)
    bitmapText.setText(text)
    return bitmapText
}

/** A flat clickable rectangle with a left-aligned label. Coordinates are guiNode pixels (origin bottom-left). */
class UiButton(
    assets: AssetManager,
    font: BitmapFont,
    label: String,
    private val bx: Float,
    private val by: Float,
    private val bw: Float,
    private val bh: Float,
    textSize: Float
) : Node("button") {

    private val normal = ColorRGBA(0.14f, 0.15f, 0.26f, 0.95f)
    private val hover = ColorRGBA(0.30f, 0.33f, 0.58f, 1f)
    private val material = Material(assets, "Common/MatDefs/Misc/Unshaded.j3md")
    private var hovered = false

    init {
        material.setColor("Color", normal)
        material.additionalRenderState.blendMode = RenderState.BlendMode.Alpha
        val background = Geometry("background", Quad(bw, bh))
        background.setMaterial(material)
        attachChild(background)

        val text = makeText(font, label, textSize, ColorRGBA.White)
        text.setLocalTranslation(24f, (bh + text.lineHeight) / 2f, 1f)
        attachChild(text)

        setLocalTranslation(bx, by, 0f)
    }

    fun contains(p: Vector2f) = p.x >= bx && p.x <= bx + bw && p.y >= by && p.y <= by + bh

    fun setHovered(on: Boolean) {
        if (on == hovered) return
        hovered = on
        material.setColor("Color", if (on) hover else normal)
    }
}

class DialogView(
    parent: Node,
    private val assets: AssetManager,
    private val font: BitmapFont,
    private val camera: Camera
) {
    private class Page(
        val title: String,
        val body: String,
        val options: List<String>,
        val onPick: (Int) -> Unit
    )

    private val root = Node("dialog")
    private val buttons = mutableListOf<UiButton>()
    private var footer: BitmapText? = null
    private var footerText = ""
    private var page: Page? = null

    init {
        parent.attachChild(root)
    }

    fun show(title: String, body: String, options: List<String>, onPick: (Int) -> Unit) {
        page = Page(title, body, options, onPick)
        build()
    }

    fun setVisible(visible: Boolean) {
        root.cullHint = if (visible) Spatial.CullHint.Inherit else Spatial.CullHint.Always
    }

    fun relayout() = build()

    fun setFooter(text: String) {
        val f = footer ?: return
        if (text == footerText) return
        footerText = text
        f.setText(text)
    }

    fun click(cursor: Vector2f) {
        val index = buttons.indexOfFirst { it.contains(cursor) }
        if (index >= 0) pick(index)
    }

    fun pick(index: Int) {
        if (index in buttons.indices) page?.onPick?.invoke(index)
    }

    fun hover(cursor: Vector2f) {
        buttons.forEach { it.setHovered(it.contains(cursor)) }
    }

    private fun build() {
        val p = page ?: return
        root.detachAllChildren()
        buttons.clear()
        footer = null
        footerText = ""

        val w = camera.width.toFloat()
        val h = camera.height.toFloat()
        val u = h / 720f
        val margin = w * 0.08f
        val contentWidth = w - margin * 2f

        val title = makeText(font, p.title, 44f * u, TITLE_COLOR)
        title.setLocalTranslation(margin, h - 50f * u, 1f)
        root.attachChild(title)

        val body = makeText(font, p.body, 28f * u, BODY_COLOR)
        body.setBox(Rectangle(0f, 0f, contentWidth, h * 0.45f))
        body.setLocalTranslation(margin, h - 130f * u, 1f)
        root.attachChild(body)

        val buttonWidth = min(contentWidth, 520f * u)
        val buttonHeight = 56f * u
        val gap = 16f * u
        val bottom = 50f * u

        p.options.forEachIndexed { i, option ->
            val y = bottom + (p.options.size - 1 - i) * (buttonHeight + gap)
            val button = UiButton(assets, font, option, margin, y, buttonWidth, buttonHeight, 28f * u)
            buttons.add(button)
            root.attachChild(button)
        }

        if (p.options.isEmpty()) {
            val bitmapText = makeText(font, "", 30f * u, FOOTER_COLOR)
            bitmapText.setLocalTranslation(margin, 140f * u, 1f)
            root.attachChild(bitmapText)
            footer = bitmapText
        }
    }
}