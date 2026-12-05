package amm.cssurvival.game.world

import com.jme3.asset.AssetManager
import com.jme3.math.ColorRGBA
import com.jme3.math.FastMath
import com.jme3.math.Quaternion
import com.jme3.math.Vector3f
import com.jme3.scene.Node
import kotlin.random.Random

/**
 * The mess. A student who spent the night fixing a project does not tidy up: clothes on the floor,
 * crumpled drafts around a knocked-over bin, cans, an old pizza box, failed exam sheets, posters and
 * sticky notes over the desk, the chair pulled out with a hoodie on it.
 *
 * Everything is placed by hand around the furniture (fixed seed for the scatter, so the room looks
 * the same every time). Low clutter can be walked over; the chair is solid.
 *
 * Room reference (metres): walls at x = +-3.9 and z = +-3.98, bed x +-0.88 / z -1.05..0.95,
 * desk x -3.83..-3.03 / z -0.3..1.3 (top at 0.75), closet on the north wall left, door right.
 */
class BedroomMess(assets: AssetManager, world: WorldCollision) {

    val node = Node("Bedroom mess")
    private val p = Props(assets)
    private val rnd = Random(2026)

    private val jeans = p.lit(ColorRGBA(0.20f, 0.30f, 0.52f, 1f))
    private val hoodieRed = p.lit(ColorRGBA(0.70f, 0.14f, 0.14f, 1f))
    private val shirtWhite = p.lit(ColorRGBA(0.88f, 0.88f, 0.86f, 1f))
    private val shirtGreen = p.lit(ColorRGBA(0.25f, 0.50f, 0.30f, 1f))
    private val greyCloth = p.lit(ColorRGBA(0.42f, 0.42f, 0.45f, 1f))
    private val black = p.lit(ColorRGBA(0.10f, 0.10f, 0.12f, 1f))
    private val paper = p.lit(ColorRGBA(0.93f, 0.92f, 0.88f, 1f))
    private val cardboard = p.lit(ColorRGBA(0.70f, 0.55f, 0.36f, 1f))
    private val metal = p.lit(ColorRGBA(0.55f, 0.57f, 0.60f, 1f))
    private val canRed = p.lit(ColorRGBA(0.80f, 0.10f, 0.12f, 1f))
    private val canBlue = p.lit(ColorRGBA(0.15f, 0.35f, 0.75f, 1f))
    private val wood = p.lit(ColorRGBA(0.30f, 0.20f, 0.12f, 1f))
    private val backpack = p.lit(ColorRGBA(0.18f, 0.32f, 0.22f, 1f))

    init {
        clothes()
        paperBallsAndBin()
        sheets()
        pizza()
        cans()
        books()
        chair(world)
        backpackByTheDoor()
        wallStuff()
        eastWall(assets)
    }

    private fun clothes() {
        // (centre x, centre z, radii x/y/z, material, yaw)
        val piles = listOf(
            Triple(Vector3f(1.55f, 0f, 1.65f), Vector3f(0.38f, 0.07f, 0.22f), jeans) to 0.4f,
            Triple(Vector3f(-1.65f, 0f, 2.05f), Vector3f(0.32f, 0.10f, 0.28f), hoodieRed) to -0.7f,
            Triple(Vector3f(2.65f, 0f, -0.95f), Vector3f(0.30f, 0.05f, 0.24f), shirtWhite) to 1.1f,
            Triple(Vector3f(-0.65f, 0f, -2.55f), Vector3f(0.36f, 0.06f, 0.20f), greyCloth) to 0.2f,
            Triple(Vector3f(1.05f, 0f, -1.75f), Vector3f(0.10f, 0.035f, 0.07f), black) to 0.9f,      // a sock
            Triple(Vector3f(1.20f, 0f, -1.62f), Vector3f(0.10f, 0.035f, 0.07f), black) to -0.3f,     // its friend
            Triple(Vector3f(-2.15f, 0f, -0.55f), Vector3f(0.28f, 0.06f, 0.22f), shirtGreen) to 2.0f,
            Triple(Vector3f(0.45f, 0.53f, -0.85f), Vector3f(0.30f, 0.07f, 0.20f), jeans) to -0.5f    // on the bed
        )
        piles.forEachIndexed { i, (spec, yaw) ->
            val (pos, radii, material) = spec
            node.attachChild(p.blob("Clothes $i", pos.add(0f, radii.y * 0.7f, 0f), radii, material, yaw, segments = 7))
        }
    }

    private fun paperBallsAndBin() {
        // Bin knocked over next to the desk, drafts spilling out towards the room.
        val tipped = Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_Z)
            .mult(Quaternion().fromAngleAxis(0.4f, Vector3f.UNIT_X))
        node.attachChild(p.can("Bin", Vector3f(-2.55f, 0.16f, -0.85f), 0.15f, 0.34f, metal, tipped))
        repeat(16) { i ->
            val nearBin = i < 8
            val x = if (nearBin) -2.45f + rnd.nextFloat() * 0.9f else -2.9f + rnd.nextFloat() * 2.0f
            val z = if (nearBin) -1.1f + rnd.nextFloat() * 0.6f else -1.4f + rnd.nextFloat() * 3.6f
            if (x > -1.0f && z in -1.2f..1.1f) return@repeat            // not under the bed
            val r = 0.04f + rnd.nextFloat() * 0.035f
            node.attachChild(p.blob("Paper ball $i", Vector3f(x, r * 0.85f, z), Vector3f(r, r * 0.9f, r * 1.1f), paper, rnd.nextFloat() * 6f, segments = 5))
        }
    }

    private fun sheets() {
        val sheets = (0..3).map { p.textured("Textures/Room/sheet_$it.png") }
        // Floor between the desk and the bed.
        repeat(11) { i ->
            val x = -2.8f + rnd.nextFloat() * 1.7f
            val z = -1.4f + rnd.nextFloat() * 3.4f
            node.attachChild(p.card("Sheet $i", Vector3f(x, 0.004f + i * 0.0006f, z), 0.21f, 0.297f, sheets[i % 4], rnd.nextFloat() * 6.28f))
        }
        // A few on the desk, around the laptop.
        listOf(Vector3f(-3.55f, 0.752f, -0.05f), Vector3f(-3.25f, 0.753f, 1.05f), Vector3f(-3.5f, 0.754f, 1.1f)).forEachIndexed { i, pos ->
            node.attachChild(p.card("Desk sheet $i", pos, 0.21f, 0.297f, sheets[(i + 1) % 4], 1.2f + i * 0.7f))
        }
        // A sheet half under the bed, one on the bed.
        node.attachChild(p.card("Sheet under bed", Vector3f(0.95f, 0.004f, 0.05f), 0.21f, 0.297f, sheets[0], 2.3f))
        node.attachChild(p.card("Sheet on bed", Vector3f(0.45f, 0.62f, -0.35f), 0.21f, 0.297f, sheets[2], 0.7f, tilt = 0.05f))
    }

    private fun pizza() {
        val at = Vector3f(1.85f, 0f, 0.65f)
        node.attachChild(p.block("Pizza box", at.add(0f, 0.025f, 0f), Vector3f(0.42f, 0.05f, 0.42f), cardboard, 0.3f))
        node.attachChild(p.card("Pizza lid", at.add(0.38f, 0.003f, 0.42f), 0.42f, 0.42f, p.textured("Textures/Room/pizza_lid.png"), 0.95f))
        // Last two crusts nobody wanted.
        node.attachChild(p.blob("Crust", at.add(-0.05f, 0.065f, 0.02f), Vector3f(0.09f, 0.02f, 0.03f), p.lit(ColorRGBA(0.80f, 0.55f, 0.25f, 1f)), 0.6f, 6))
        node.attachChild(p.blob("Crust", at.add(0.08f, 0.065f, -0.07f), Vector3f(0.08f, 0.02f, 0.03f), p.lit(ColorRGBA(0.80f, 0.55f, 0.25f, 1f)), -0.4f, 6))
    }

    private fun cans() {
        node.attachChild(p.can("Can", Vector3f(-3.15f, 0.75f, 1.18f), 0.033f, 0.12f, canRed))
        node.attachChild(p.can("Can", Vector3f(-3.62f, 0.75f, -0.18f), 0.033f, 0.12f, canBlue))
        node.attachChild(p.can("Mug", Vector3f(-3.62f, 0.75f, 1.12f), 0.045f, 0.10f, shirtWhite))
        val lying = Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_X)
        node.attachChild(p.can("Can", Vector3f(1.25f, 0.033f, 0.15f), 0.033f, 0.12f, canRed, Quaternion().fromAngleAxis(0.8f, Vector3f.UNIT_Y).mult(lying)))
        node.attachChild(p.can("Can", Vector3f(-0.35f, 0.033f, 1.6f), 0.033f, 0.12f, canBlue, Quaternion().fromAngleAxis(-0.5f, Vector3f.UNIT_Y).mult(lying)))
        node.attachChild(p.can("Can", Vector3f(-2.35f, 0.033f, 1.45f), 0.033f, 0.12f, canRed, Quaternion().fromAngleAxis(2.1f, Vector3f.UNIT_Y).mult(lying)))
    }

    private fun books() {
        val colours = listOf(
            ColorRGBA(0.70f, 0.15f, 0.15f, 1f), ColorRGBA(0.15f, 0.25f, 0.55f, 1f),
            ColorRGBA(0.85f, 0.70f, 0.20f, 1f), ColorRGBA(0.20f, 0.45f, 0.30f, 1f), ColorRGBA(0.35f, 0.20f, 0.45f, 1f)
        )
        var y = 0f
        colours.forEachIndexed { i, c ->
            val h = 0.045f + (i % 2) * 0.015f
            node.attachChild(p.block("Book", Vector3f(1.3f + (i % 3) * 0.02f, y + h / 2f, 1.3f - i * 0.015f), Vector3f(0.24f, h, 0.32f), p.lit(c), i * 0.25f - 0.4f))
            y += h
        }
        // One fell off the pile.
        node.attachChild(p.block("Book", Vector3f(1.62f, 0.02f, 1.05f), Vector3f(0.24f, 0.04f, 0.32f), p.lit(colours[1]), 1.3f))
    }

    private fun chair(world: WorldCollision) {
        val chair = Node("Chair")
        val seatY = 0.46f
        chair.attachChild(p.block("Seat", Vector3f(0f, seatY, 0f), Vector3f(0.46f, 0.05f, 0.46f), wood))
        chair.attachChild(p.block("Back", Vector3f(-0.21f, seatY + 0.30f, 0f), Vector3f(0.05f, 0.55f, 0.44f), wood))
        for (x in floatArrayOf(-0.19f, 0.19f)) for (z in floatArrayOf(-0.19f, 0.19f)) {
            chair.attachChild(p.block("Leg", Vector3f(x, seatY / 2f, z), Vector3f(0.04f, seatY, 0.04f), wood))
        }
        // Hoodie thrown over the back.
        chair.attachChild(p.blob("Hoodie", Vector3f(-0.19f, seatY + 0.5f, 0f), Vector3f(0.13f, 0.18f, 0.25f), hoodieRed, segments = 7))
        // Pulled out from the desk and turned towards the room, like someone just got up.
        chair.localTranslation = Vector3f(-2.6f, 0f, 0.55f)
        chair.localRotation = Quaternion().fromAngleAxis(0.5f, Vector3f.UNIT_Y)
        node.attachChild(chair)
        world.add(WorldCollision.box("Chair collider", Vector3f(-2.92f, 0f, 0.23f), Vector3f(-2.28f, 1.0f, 0.87f)))
    }

    private fun backpackByTheDoor() {
        node.attachChild(p.blob("Backpack", Vector3f(3.15f, 0.26f, -3.45f), Vector3f(0.20f, 0.26f, 0.14f), backpack, 0.3f, 9))
        node.attachChild(p.blob("Backpack pocket", Vector3f(3.12f, 0.18f, -3.30f), Vector3f(0.14f, 0.12f, 0.06f), backpack, 0.3f, 7))
    }

    /** East wall: a window onto the morning sea (the Corniche), curtains half open, the exam calendar. */
    private fun eastWall(assets: AssetManager) {
        val east = Vector3f(-1f, 0f, 0f)          // the east wall faces west, into the room
        val x = 3.885f
        val view = com.jme3.material.Material(assets, "Common/MatDefs/Misc/Unshaded.j3md").apply {
            setTexture("ColorMap", assets.loadTexture("Textures/Room/window_view.png"))
        }
        node.attachChild(p.poster("Window view", Vector3f(x, 1.95f, -1.4f), 1.5f, 1.23f, view, east))
        val frame = p.lit(ColorRGBA(0.92f, 0.92f, 0.90f, 1f))
        node.attachChild(p.box("Window frame top", Vector3f(x - 0.05f, 2.56f, -2.2f), Vector3f(x, 2.66f, -0.6f), frame))
        node.attachChild(p.box("Window frame bottom", Vector3f(x - 0.12f, 1.24f, -2.25f), Vector3f(x, 1.34f, -0.55f), frame))
        node.attachChild(p.box("Window frame left", Vector3f(x - 0.05f, 1.3f, -2.2f), Vector3f(x, 2.6f, -2.1f), frame))
        node.attachChild(p.box("Window frame right", Vector3f(x - 0.05f, 1.3f, -0.7f), Vector3f(x, 2.6f, -0.6f), frame))
        node.attachChild(p.box("Window bar", Vector3f(x - 0.04f, 1.3f, -1.43f), Vector3f(x, 2.6f, -1.37f), frame))
        val curtain = p.lit(ColorRGBA(0.75f, 0.18f, 0.16f, 1f))
        node.attachChild(p.blob("Curtain", Vector3f(x - 0.1f, 1.85f, -2.35f), Vector3f(0.08f, 0.95f, 0.26f), curtain, segments = 8))
        node.attachChild(p.blob("Curtain", Vector3f(x - 0.1f, 1.85f, -0.42f), Vector3f(0.08f, 0.95f, 0.22f), curtain, segments = 8))
        node.attachChild(p.box("Curtain rail", Vector3f(x - 0.16f, 2.78f, -2.7f), Vector3f(x - 0.12f, 2.82f, -0.1f), p.lit(ColorRGBA(0.2f, 0.2f, 0.22f, 1f))))
        node.attachChild(p.poster("Calendar", Vector3f(x, 1.6f, 0.75f), 0.5f, 0.62f, p.textured("Textures/Room/calendar.png"), east, 0.03f))
    }

    private fun wallStuff() {
        val west = Vector3f(1f, 0f, 0f)      // the west wall faces east, into the room
        val north = Vector3f(0f, 0f, 1f)
        node.attachChild(p.poster("Poster 404", Vector3f(-3.895f, 1.75f, -0.05f), 0.58f, 0.80f, p.textured("Textures/Room/poster_0.png"), west, -0.04f))
        node.attachChild(p.poster("Poster works on my machine", Vector3f(-3.895f, 1.85f, 1.05f), 0.58f, 0.80f, p.textured("Textures/Room/poster_1.png"), west, 0.05f))
        node.attachChild(p.poster("Poster git push", Vector3f(0.25f, 1.75f, -3.975f), 0.58f, 0.80f, p.textured("Textures/Room/poster_2.png"), north, 0.03f))
        // Sticky notes around the laptop, slightly crooked.
        val notes = listOf(
            Vector3f(-3.89f, 1.12f, 0.15f), Vector3f(-3.89f, 1.25f, 0.42f), Vector3f(-3.89f, 1.10f, 0.72f),
            Vector3f(-3.89f, 1.30f, 0.95f), Vector3f(-3.89f, 1.05f, 1.18f)
        )
        notes.forEachIndexed { i, pos ->
            node.attachChild(p.poster("Sticky $i", pos, 0.11f, 0.11f, p.textured("Textures/Room/sticky_${i % 4}.png"), west, (rnd.nextFloat() - 0.5f) * 0.5f))
        }
    }
}
