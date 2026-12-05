package amm.cssurvival.game.world

import com.jme3.asset.AssetManager
import com.jme3.font.BitmapText
import com.jme3.material.Material
import com.jme3.math.ColorRGBA
import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Vector3f
import com.jme3.renderer.queue.RenderQueue
import com.jme3.scene.Geometry
import com.jme3.scene.Node
import com.jme3.scene.Spatial
import com.jme3.scene.control.BillboardControl
import kotlin.math.max
import kotlin.math.sin

/**
 * The player, fast asleep before the alarm: sprawled on his back across the bed, blanket kicked
 * down over his legs, phone glowing on the pillow next to him, and "Z z z" drifting up.
 *
 * The body is [PLAYER_MODEL], a placeholder character until the real player model exists. It is a
 * static (unrigged) T-pose mesh, so lying flat on the bed it reads as a starfish sleeper.
 * [update] animates the breathing, the Zs and the phone. Hidden by the game once you wake up and
 * the camera becomes your eyes.
 *
 * Author: Abdelrahman Samy - https://abdelrahmansamy.com
 */
class Sleeper(assets: AssetManager) {

    companion object {
        /** Placeholder player model: standing along +Y, facing +Z, feet at y = 0. Swap for the real one later. */
        const val PLAYER_MODEL = "Models/player_placeholder.glb"

        /** Model height in its own units, and how tall the player should be in metres. */
        private const val MODEL_HEIGHT = 18.31f
        private const val PLAYER_HEIGHT = 1.75f

        /** Back of the body (model z) and the hip height (model y): the pivot the body tilts around. */
        private const val MODEL_BACK_Z = -1.86f
        private const val MODEL_HIP_Y = 9.5f

        /** How far the upper body is raised onto the pillows, in radians (the legs sink into the blanket). */
        private const val PROP_UP = 0.22f
    }

    val node = Node("Sleeping player")
    private val p = Props(assets)

    private val body: Spatial
    private val blanket: Geometry
    private val blanketRadiusY = 0.14f
    private val phoneScreen: Geometry
    private val phoneScreenMaterial: Material
    private val phone = Node("Phone")
    private val zs = ArrayList<BitmapText>()
    private var time = 0f

    // Bed (bed.glb): mattress x -0.85..0.85, z -1.0..0.9, top 0.555; two pillows at x +-0.3, z 0.35..0.85, top ~0.79.
    private val mattressTop = 0.555f
    private val hipZ = 0.03f
    private val bodyScale = PLAYER_HEIGHT / MODEL_HEIGHT

    /** Where the head ends up (for the Zs), and the phone on the right-hand pillow. */
    private val headCentre = Vector3f(0f, 0.90f, 0.72f)
    private val phoneSpot = Vector3f(0.40f, 0.80f, 0.76f)

    init {
        // Lay the model on its back: its +Y (head) goes to the bed's +Z (pillow end) and its +Z (front)
        // faces up, i.e. -90 degrees about X then 180 about Y. Model y -> world z, model z -> world y.
        body = assets.loadModel(PLAYER_MODEL)
        body.name = "Player (placeholder)"
        body.localRotation = Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y)
            .mult(Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X))
        body.setLocalScale(bodyScale)
        // Put the back of the hips at the pivot's origin...
        body.localTranslation = Vector3f(0f, -MODEL_BACK_Z * bodyScale, -MODEL_HIP_Y * bodyScale)
        // ...and the pivot on the mattress, tilted so the shoulders and head rest up on the pillows.
        val pivot = Node("Hips")
        pivot.localTranslation = Vector3f(0f, mattressTop, hipZ)
        pivot.localRotation = Quaternion().fromAngleAxis(-PROP_UP, Vector3f.UNIT_X)
        pivot.attachChild(body)
        node.attachChild(pivot)

        // Plaid blanket kicked down over the legs (the lump breathes).
        blanket = p.blob(
            "Blanket", Vector3f(0.02f, 0.58f, -0.50f), Vector3f(0.52f, blanketRadiusY, 0.56f),
            p.textured("Textures/Room/blanket.png", repeat = true), 0.06f, segments = 14
        )
        node.attachChild(blanket)

        // Phone on the pillow next to the head (the alarm is about to go off).
        phone.attachChild(p.block("Phone body", Vector3f(0f, 0f, 0f), Vector3f(0.075f, 0.012f, 0.15f), p.lit(ColorRGBA(0.08f, 0.08f, 0.1f, 1f))))
        phoneScreenMaterial = p.glow(ColorRGBA(0.55f, 0.8f, 1f, 1f))
        phoneScreen = p.card("Phone screen", Vector3f(0f, 0.0065f, 0f), 0.066f, 0.135f, phoneScreenMaterial)
        phone.attachChild(phoneScreen)
        phone.localTranslation = phoneSpot
        phone.localRotation = Quaternion().fromAngles(0.12f, 0.5f, 0f)
        node.attachChild(phone)

        // Z z z, floating up from the head.
        val font = assets.loadFont("Interface/Fonts/Default.fnt")
        repeat(3) {
            val z = BitmapText(font)
            z.text = "Z"
            z.setSize(0.16f)
            z.setColor(ColorRGBA(1f, 1f, 1f, 1f))
            z.queueBucket = RenderQueue.Bucket.Transparent
            val holder = Node("Z holder")
            holder.attachChild(z)
            z.setLocalTranslation(-z.lineWidth / 2f, z.lineHeight / 2f, 0f)
            holder.addControl(BillboardControl())
            node.attachChild(holder)
            zs.add(z)
        }
        update(0f)
    }

    fun update(tpf: Float) {
        time += tpf

        // Slow breathing: the blanket rises and the chest swells a touch.
        val breath = sin(time * 1.7f)
        blanket.setLocalScale(0.52f, blanketRadiusY * (1f + 0.07f * breath), 0.56f)
        body.setLocalScale(bodyScale, bodyScale, bodyScale * (1f + 0.025f * breath))

        // Each Z rises for 3 s, drifting sideways, growing and fading, one after another.
        zs.forEachIndexed { i, z ->
            val t = ((time + i) % 3f) / 3f
            val holder = z.parent
            holder.localTranslation = headCentre.add(-0.10f - t * 0.35f + sin(t * 6f + i) * 0.05f, 0.25f + t * 0.75f, -0.05f)
            holder.setLocalScale(0.6f + t * 0.9f)
            z.setColor(ColorRGBA(1f, 1f, 1f, max(0f, 1f - t) * 0.95f))
        }

        // Phone: glows softly, and every few seconds lights up and buzzes (it knows what time it is).
        val cycle = time % 4f
        val ringing = cycle > 3f
        val glow = if (ringing) 0.75f + 0.25f * sin(time * 40f) else 0.45f + 0.1f * sin(time * 2f)
        phoneScreenMaterial.setColor("Color", ColorRGBA(0.55f * glow + 0.3f, 0.8f * glow + 0.15f, glow, 1f))
        val buzz = if (ringing) sin(time * 90f) * 0.006f else 0f
        phone.localTranslation = phoneSpot.add(buzz, 0f, -buzz)
    }
}
