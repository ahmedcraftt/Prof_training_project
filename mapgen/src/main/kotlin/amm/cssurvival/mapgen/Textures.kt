package amm.cssurvival.mapgen

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.random.Random

/**
 * The few tiling textures the generated city uses, drawn by code so the project needs no art for
 * them. They are mostly light grey on purpose: buildings tint them with a per-building colour, and
 * roads tint them through the material colour.
 *
 * Swap any PNG for a real texture later (same name and size, tiling): the tiles do not change.
 */
object Textures {
    const val FOLDER = "Textures/City"
    const val FACADE = "$FOLDER/facade.png"          // one floor x one window bay
    const val SHOPFRONT = "$FOLDER/shopfront.png"    // street-level shops
    const val ASPHALT = "$FOLDER/asphalt.png"
    const val PAVEMENT = "$FOLDER/pavement.png"
    const val ROOF = "$FOLDER/roof.png"

    /** Metres covered by one repeat of each texture. */
    const val FACADE_BAY_WIDTH = 3.2f
    const val SHOP_BAY_WIDTH = 4.5f
    const val ASPHALT_SCALE = 6f
    const val PAVEMENT_SCALE = 2f
    const val ROOF_SCALE = 4f

    fun writeAll(resources: File) {
        val dir = File(resources, FOLDER)
        dir.mkdirs()
        write(facade(), File(resources, FACADE))
        write(shopfront(), File(resources, SHOPFRONT))
        write(noise(256, 118, 14, 1), File(resources, ASPHALT))
        write(pavement(), File(resources, PAVEMENT))
        write(noise(128, 205, 10, 3), File(resources, ROOF))
    }

    private fun write(img: BufferedImage, file: File) {
        ImageIO.write(img, "png", file)
    }

    /** Light wall with one window (frame, glass, sill), seen as one floor of one bay. Top of image = top of floor. */
    private fun facade(): BufferedImage {
        val s = 128
        val img = BufferedImage(s, s, BufferedImage.TYPE_INT_RGB)
        val rnd = Random(11)
        for (y in 0 until s) for (x in 0 until s) img.setRGB(x, y, grey(232 + rnd.nextInt(-6, 7)))
        fill(img, 26, 30, 102, 98, Color(236, 236, 230))          // window frame
        fill(img, 32, 36, 96, 92, Color(58, 72, 88))              // glass
        fill(img, 63, 36, 65, 92, Color(200, 200, 196))           // mullion
        for (y in 36 until 92) for (x in 32 until 96) {           // a soft reflection
            if ((x - y) in 10..22) img.setRGB(x, y, Color(78, 94, 112).rgb)
        }
        fill(img, 22, 98, 106, 104, Color(196, 194, 188))         // sill
        fill(img, 0, 122, s, s, Color(214, 212, 206))             // floor line
        return img
    }

    /** Shop front: sign band, glass with frame, a shutter on one side. */
    private fun shopfront(): BufferedImage {
        val s = 128
        val img = BufferedImage(s, s, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until s) for (x in 0 until s) img.setRGB(x, y, grey(210))
        fill(img, 0, 0, s, 26, Color(238, 232, 214))              // sign band
        fill(img, 6, 32, 122, 128, Color(150, 150, 150))          // frame
        fill(img, 10, 36, 76, 128, Color(48, 58, 66))             // glass
        for (y in 36 until 128 step 6) fill(img, 80, y, 118, y + 3, Color(176, 176, 176))   // shutter slats
        return img
    }

    private fun pavement(): BufferedImage {
        val s = 128
        val img = BufferedImage(s, s, BufferedImage.TYPE_INT_RGB)
        val rnd = Random(5)
        for (y in 0 until s) for (x in 0 until s) {
            val joint = x % 32 < 2 || y % 32 < 2
            img.setRGB(x, y, grey(if (joint) 150 else 212 + rnd.nextInt(-8, 9)))
        }
        return img
    }

    private fun noise(size: Int, base: Int, amount: Int, seed: Int): BufferedImage {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
        val rnd = Random(seed)
        for (y in 0 until size) for (x in 0 until size) img.setRGB(x, y, grey(base + rnd.nextInt(-amount, amount + 1)))
        return img
    }

    private fun grey(v: Int): Int {
        val c = v.coerceIn(0, 255)
        return Color(c, c, c).rgb
    }

    private fun fill(img: BufferedImage, x0: Int, y0: Int, x1: Int, y1: Int, c: Color) {
        for (y in maxOf(0, y0) until minOf(img.height, y1)) for (x in maxOf(0, x0) until minOf(img.width, x1)) img.setRGB(x, y, c.rgb)
    }
}
