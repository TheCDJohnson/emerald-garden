package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path

/**
 * The animals, drawn here in the app's own style: flat, cut from straight edges, with a shadow that leans like the menus.
 * The colors and marks are the ones to know each animal by in the garden. Nothing here comes from the game's files.
 *
 * All numbers are places from -100 to 100 around the middle, x then y, and y goes down.
 */
object AnimalArt {
    private class Layer(val color: Int, val path: Path)

    private class Sketch(make: Sketch.() -> Unit) {
        val layers = ArrayList<Layer>()
        /** Every solid part, for the edge around the whole animal. */
        val outline = Path()

        init { make() }

        /** A solid part. The side away from the light is darker. */
        fun part(color: Long, vararg at: Int) = solid(color.toInt(), shape(at, 1))
        /** The same part on the left and on the right. The numbers are for the right one. */
        fun parts(color: Long, vararg at: Int) { solid(color.toInt(), shape(at, -1)); solid(color.toInt(), shape(at, 1)) }
        /** A solid part with two equal halves, from the top to the bottom of the right one. */
        fun block(color: Long, vararg half: Int) = solid(color.toInt(), whole(half))
        /** Color on top of a part. It does not count for the edge. */
        fun mark(color: Long, vararg at: Int) { layers += Layer(color.toInt(), shape(at, 1)) }
        fun marks(color: Long, vararg at: Int) { layers += Layer(color.toInt(), shape(at, -1)); layers += Layer(color.toInt(), shape(at, 1)) }
        fun patch(color: Long, vararg half: Int) = shaded(color.toInt(), whole(half))

        /** Large eyes with a colored ring, [w] wide and [h] high from their middle. [slant] lowers the inner corner. */
        fun eyes(color: Long, x: Int, y: Int, w: Int, h: Int, slant: Int = 0) {
            fun ring(c: Long, much: Float) {
                val a = (w * much).toInt(); val b = (h * much).toInt()
                marks(c, x - a, y - b / 2 + slant, x - a / 2, y - b + slant / 2, x + a / 2, y - b, x + a, y - b / 2, x + a, y + b / 2, x + a / 2, y + b, x - a / 2, y + b, x - a, y + b / 2)
            }
            ring(INK, 1f); ring(color, 0.76f); ring(INK, 0.42f)
            // The light comes from the same side for both.
            for (at in listOf(-x, x)) mark(WHITE, at - w / 2, y - h * 6 / 10, at + w / 8, y - h * 6 / 10, at, y - h / 12, at - w * 5 / 8, y - h / 12)
        }

        private fun solid(color: Int, path: Path) { outline.addPath(path); shaded(color, path) }
        private fun shaded(color: Int, path: Path) {
            layers += Layer(color, path)
            val dark = Path().apply { op(path, SHADOW, Path.Op.INTERSECT) }
            layers += Layer(Ui.mix(color, Ui.background, 0.2f), dark)
        }
        private fun shape(at: IntArray, side: Int) = Path().apply {
            for (i in at.indices step 2) if (i == 0) moveTo(at[0].toFloat() * side, at[1].toFloat()) else lineTo(at[i].toFloat() * side, at[i + 1].toFloat())
            close()
        }
        private fun whole(half: IntArray): Path {
            val points = half.toList().chunked(2)
            return shape((points + points.reversed().map { (x, y) -> listOf(-x, y) }).flatten().toIntArray(), 1)
        }
    }

    private const val INK = 0xFF11111C
    private const val WHITE = 0xFFFFFFFF
    private val SHADOW = Path().apply { moveTo(14 + 200 * Slab.SLANT, -200f); lineTo(400f, -200f); lineTo(400f, 200f); lineTo(14 - 200 * Slab.SLANT, 200f); close() }

    private val animals: Map<String, Sketch> by lazy {
        mapOf(
            "penguin" to Sketch {
                parts(0xFFF08228, 8, 80, 44, 80, 56, 96, 6, 96)
                parts(0xFF2C6CF0, 62, 0, 98, 44, 88, 56, 58, 42)
                block(0xFF2233DC, 30, -84, 62, -58, 78, -8, 70, 52, 40, 88)
                patch(0xFF7CDDF0, 24, 14, 46, 32, 42, 64, 22, 80)
                parts(0xFFD8E04A, 12, -46, 34, -66, 48, -98, 54, -76, 80, -82, 64, -58, 40, -44)
                eyes(0xFFE03A3A, 32, -22, 22, 24)
                block(0xFFF08228, 6, -16, 20, 0, 0, 18)
            },
            "seal" to Sketch {
                parts(0xFFB4ECF4, 60, 40, 98, 66, 88, 90, 50, 74)
                block(0xFF84D4F2, 34, -82, 72, -52, 88, 4, 76, 54, 40, 78)
                patch(0xFFECECF8, 20, 14, 62, 26, 76, 54, 40, 78)
                marks(0xFF3FA4C8, 34, -58, 48, -62, 54, -48, 40, -42)
                marks(0xFF3FA4C8, 62, -34, 72, -28, 72, -14, 62, -18)
                mark(0xFF3FA4C8, -8, -70, 8, -74, 14, -58, -4, -52)
                eyes(0xFFD42848, 44, 4, 25, 27)
                block(0xFF28348C, 15, 24, 15, 34, 0, 46)
                marks(0xFF7088A8, 24, 46, 66, 38, 66, 42, 24, 51)
                marks(0xFF7088A8, 24, 56, 62, 60, 60, 64, 24, 61)
            },
            "otter" to Sketch {
                parts(0xFF8CC81E, 48, -78, 74, -88, 92, -68, 84, -42, 60, -40)
                marks(0xFFF4EC7C, 62, -72, 74, -76, 82, -64, 76, -52, 64, -52)
                block(0xFFA4E428, 0, -92, 52, -70, 80, -16, 72, 30, 48, 62, 30, 80)
                patch(0xFFFFFBE0, 0, 2, 30, 10, 62, 26, 48, 62, 30, 80)
                eyes(0xFF3C50D8, 40, -18, 23, 26)
                block(0xFF84502C, 17, 10, 15, 24, 0, 34)
                marks(INK, 0, 34, 3, 34, 3, 46, 20, 54, 18, 59, 0, 51)
                marks(0xFFFFFBE0, 50, 36, 94, 28, 94, 33, 50, 44)
                marks(0xFFFFFBE0, 48, 50, 90, 54, 89, 59, 46, 57)
            },
            "rabbit" to Sketch {
                parts(0xFFF08CB0, 8, -28, 20, -72, 54, -100, 62, -96, 58, -60, 38, -20)
                marks(0xFFB8285C, 26, -68, 52, -92, 50, -62, 32, -30, 22, -32)
                block(0xFFF7A6C4, 32, -34, 62, -10, 70, 28, 54, 66, 26, 84)
                patch(0xFFFFF2F6, 12, 34, 44, 46, 46, 68, 26, 84)
                eyes(0xFFE0284C, 36, 20, 24, 27)
                block(0xFF7C2C3C, 11, 46, 9, 54, 0, 62)
            },
            "cheetah" to Sketch {
                parts(0xFFF6CC1C, 34, -62, 74, -88, 82, -34)
                marks(0xFFA85C14, 52, -62, 69, -74, 73, -46)
                block(0xFFFFDC28, 40, -72, 76, -40, 84, 14, 62, 60, 30, 80)
                patch(0xFFFFF6D0, 12, 24, 44, 42, 46, 66, 30, 80)
                mark(0xFFA85C14, -8, -62, 8, -64, 12, -48, -4, -44)
                marks(0xFFA85C14, 24, -58, 38, -56, 38, -42, 26, -42)
                marks(0xFFA85C14, 50, -44, 64, -38, 62, -26, 50, -30)
                marks(0xFFA85C14, 66, 22, 78, 18, 72, 36, 62, 40)
                mark(0xFFA85C14, -4, -36, 8, -38, 6, -24, -6, -22)
                eyes(0xFF1E9C5C, 40, 0, 24, 25, 6)
                block(0xFF6A3418, 16, 26, 14, 38, 0, 48)
                marks(INK, 0, 48, 3, 48, 3, 56, 20, 64, 18, 69, 0, 61)
            },
            "warthog" to Sketch {
                parts(0xFF8C3C14, 44, -64, 82, -86, 86, -36)
                block(0xFFB4501C, 36, -76, 74, -44, 88, 16, 70, 60, 36, 82)
                block(0xFF64260E, 6, -98, 20, -70, 14, -28, 0, -14)
                marks(0xFF7C3010, 28, -72, 40, -72, 60, -38, 50, -38)
                patch(0xFFF0C48C, 24, 14, 50, 34, 52, 66, 36, 82)
                eyes(0xFF3C9C38, 46, -6, 24, 25)
                block(0xFF8C3C14, 26, 26, 32, 46, 20, 58)
                marks(INK, 8, 36, 18, 36, 17, 48, 9, 48)
                parts(WHITE, 34, 66, 48, 58, 66, 28, 62, 66, 46, 78)
            },
            "bear" to Sketch {
                parts(0xFF6C38B8, 40, -66, 56, -90, 80, -86, 90, -62, 74, -38)
                marks(0xFFB088D8, 58, -66, 66, -76, 76, -72, 78, -60, 70, -52)
                block(0xFF7C44CC, 38, -78, 76, -44, 86, 16, 62, 64, 28, 82)
                patch(0xFFF0E8F4, 16, 12, 38, 28, 40, 58, 22, 74)
                eyes(0xFFA85C28, 46, -10, 24, 27)
                block(0xFF5C2814, 19, 14, 17, 28, 0, 40)
                marks(INK, 0, 40, 3, 40, 3, 50, 20, 60, 18, 65, 0, 56)
            },
            "tiger" to Sketch {
                parts(0xFF3C2010, 32, -64, 74, -90, 86, -30)
                marks(0xFFF8D888, 50, -62, 69, -75, 75, -42)
                block(0xFFF09A28, 40, -72, 78, -38, 88, 20, 62, 62, 30, 80)
                patch(0xFFFFF0C8, 14, 22, 58, 36, 62, 62, 30, 80)
                block(0xFF3C2010, 6, -72, 8, -50, 0, -30)
                marks(0xFF3C2010, 18, -72, 32, -72, 24, -44)
                marks(0xFF3C2010, 82, -10, 87, 10, 66, 12)
                marks(0xFF3C2010, 86, 24, 80, 38, 62, 34)
                marks(0xFF3C2010, 73, 47, 65, 58, 50, 50)
                eyes(0xFF3450C8, 40, 0, 24, 25, 6)
                block(0xFF6A3418, 16, 26, 14, 36, 0, 46)
                marks(INK, 0, 46, 3, 46, 3, 54, 20, 62, 18, 67, 0, 59)
            },
            "gorilla" to Sketch {
                parts(0xFF3428A0, 62, -12, 82, -16, 88, 12, 70, 20)
                block(0xFF3C30B4, 0, -98, 34, -84, 66, -40, 76, 20, 64, 62, 30, 84)
                mark(0xFF5C50D8, -30, -72, 4, -88, -2, -70, -36, -54)
                patch(0xFFB4C8DC, 12, -28, 48, -34, 54, -4, 40, 14, 56, 42, 46, 66, 24, 76)
                marks(0xFF241C70, 4, -20, 50, -38, 52, -24, 8, -4)
                eyes(0xFFF0A040, 29, -2, 16, 13, 6)
                marks(0xFF46587C, 4, 22, 16, 20, 18, 34, 6, 34)
                marks(INK, 0, 48, 28, 52, 38, 60, 34, 63, 26, 58, 0, 54)
            },
            "peacock" to Sketch {
                parts(0xFF20B458, 30, 10, 50, -34, 92, -52, 98, -14, 84, 34, 44, 52)
                marks(0xFFF07C20, 60, -34, 82, -42, 94, -26, 86, -8, 64, -10)
                marks(0xFF7CECF8, 68, -29, 80, -33, 86, -24, 81, -15, 69, -16)
                marks(0xFFF07C20, 56, 6, 76, 2, 84, 14, 74, 28, 56, 26)
                marks(0xFF7CECF8, 62, 11, 73, 9, 76, 15, 70, 22, 62, 21)
                parts(0xFF20A458, 6, -64, 18, -84, 14, -96, 28, -98, 34, -86, 24, -78, 14, -60)
                block(0xFF20A458, 7, -98, 10, -84, 4, -56)
                block(0xFF2470D0, 24, -66, 50, -44, 56, 0, 44, 32, 46, 78, 24, 92)
                patch(0xFF70E4D0, 20, 36, 40, 46, 42, 74, 24, 92)
                eyes(0xFFC82848, 30, -14, 20, 23)
                block(0xFFF8D040, 8, 0, 18, 14, 0, 38)
            },
            "parrot" to Sketch {
                parts(0xFF2C64D8, 60, 14, 88, 36, 92, 88, 62, 66)
                marks(0xFFF8C830, 76, 44, 88, 52, 90, 78, 78, 66)
                parts(0xFFF8C830, 4, -70, 18, -94, 32, -90, 22, -66)
                block(0xFFFFDC50, 8, -100, 8, -66)
                block(0xFFE8401C, 30, -76, 60, -50, 72, 8, 68, 66, 38, 86)
                marks(0xFFFFE488, 12, -26, 44, -46, 62, -24, 60, 8, 36, 22, 14, 8)
                eyes(0xFF1E9C5C, 38, -12, 20, 22, 6)
                block(0xFFC4D0E4, 8, -24, 20, -4, 16, 22, 0, 30)
                block(0xFF343C54, 14, 22, 0, 52)
            },
            "condor" to Sketch {
                parts(0xFF5C2C84, 46, 32, 94, 30, 88, 80, 48, 94)
                block(0xFFDCB4EC, 40, 8, 78, 24, 62, 42, 72, 66, 48, 60, 40, 88, 22, 66, 0, 98)
                block(0xFFF4C04C, 30, -86, 60, -54, 66, 0, 46, 32, 22, 44)
                patch(0xFFDC4458, 30, -86, 60, -54, 62, -34, 26, -38, 10, -22)
                eyes(0xFFA85420, 40, -10, 21, 21, 10)
                block(0xFF747494, 10, -20, 22, 0, 16, 26, 0, 52)
                mark(0xFFA4A4C4, -8, -16, 2, -16, -4, 14, -14, 14)
            },
            "skunk" to Sketch {
                part(0xFF44202C, 38, 40, 60, -20, 52, -72, 74, -96, 98, -80, 98, -20, 82, 44)
                part(0xFFF4F0EC, 52, -72, 74, -96, 98, -80, 98, -44, 78, -56, 66, -40)
                parts(0xFF44202C, 34, -44, 56, -58, 66, -30)
                block(0xFF54283A, 34, -58, 64, -28, 72, 22, 50, 62, 24, 80)
                patch(0xFFF4F0EC, 18, -58, 24, -20, 12, 20, 22, 48, 14, 80)
                eyes(0xFF22A07C, 38, 4, 23, 26)
                block(INK, 15, 38, 13, 50, 0, 60)
            },
            "sheep" to Sketch {
                parts(0xFF464654, 40, -6, 66, 14, 80, 34, 66, 46, 42, 28)
                block(0xFF5C5C6E, 30, -56, 54, -34, 58, 14, 40, 62, 20, 86)
                // Horns that curl round to a pale tip in front.
                parts(0xFFEC4C6C, 34, -60, 50, -82, 78, -80, 98, -54, 98, -18, 78, 6, 54, 0, 46, -22, 40, -36)
                marks(0xFF9C2444, 50, -48, 66, -56, 78, -44, 78, -26, 66, -16, 58, -24, 68, -30, 68, -40, 62, -44, 52, -36)
                marks(0xFFFFA8B8, 56, -80, 66, -81, 66, -62, 58, -62)
                marks(0xFFFFA8B8, 90, -64, 97, -54, 82, -44, 79, -50)
                marks(0xFFFFA8B8, 98, -26, 98, -18, 90, -8, 80, -22, 82, -28)
                marks(0xFFE8E4EC, 78, 6, 54, 0, 46, -22, 58, -14, 68, -8)
                block(0xFFF4ECE0, 0, -96, 16, -98, 24, -86, 40, -86, 44, -70, 38, -56, 26, -58, 18, -42, 6, -50, 0, -44)
                eyes(0xFFE0A41C, 29, 12, 20, 23)
                block(0xFFF090A0, 13, 50, 11, 60, 0, 70)
            },
            "raccoon" to Sketch {
                parts(0xFF2C54B4, 34, -66, 76, -94, 84, -36)
                marks(0xFFB4D0F8, 54, -64, 70, -76, 74, -50)
                block(0xFF4C8CF0, 0, -88, 42, -72, 78, -34, 86, 18, 60, 60, 28, 80)
                patch(0xFFF0F4FC, 12, -20, 50, -46, 78, -28, 86, 18, 60, 60, 28, 80)
                marks(0xFF2C54B4, 10, -2, 34, -32, 66, -28, 78, 2, 66, 28, 36, 32)
                eyes(0xFFE09028, 42, 0, 23, 25)
                block(0xFF6A3418, 16, 26, 14, 38, 0, 48)
                marks(INK, 0, 48, 3, 48, 3, 56, 20, 62, 18, 67, 0, 61)
            },
        )
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.MITER; strokeMiter = 2f }

    val names get() = animals.keys

    fun draw(c: Canvas, name: String, x: Float, y: Float, size: Float) {
        val animal = animals[name] ?: return
        c.save()
        c.translate(x, y)
        // Leaves room for the edge.
        c.scale(size / 212, size / 212)
        // A light edge and a dark one, so dark animals show on the dark slots too.
        edge.color = Color.WHITE; edge.strokeWidth = 20f; c.drawPath(animal.outline, edge)
        edge.color = Ui.background; edge.strokeWidth = 9f; c.drawPath(animal.outline, edge)
        for (layer in animal.layers) { fill.color = layer.color; c.drawPath(layer.path, fill) }
        c.restore()
    }
}
