package app.emeraldgarden

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * The emblem: a yellow disc with wings, a drop with a ball over it, and a red ribbon with room for a number. Drawn pixel
 * by pixel at a small size and shown large.
 */
object EmblemPixels {
    const val WIDTH = 72
    const val HEIGHT = 52
    /** The height of the ribbon's middle, as a share of the whole. */
    const val RIBBON = 40f / HEIGHT

    private const val YELLOW = 0xFFFFE81A.toInt()
    private const val GOLD = 0xFFE0B000.toInt()
    private const val WING = 0xFFC9BE72.toInt()
    private const val WING_EDGE = 0xFF94874A.toInt()
    private const val NAVY = 0xFF1C3354.toInt()
    private const val BLUE = 0xFF8FD8FA.toInt()
    private const val BLUE_LIGHT = 0xFFD8F4FF.toInt()
    private const val BLUE_DARK = 0xFF5BAEE4.toInt()
    private const val BALL = 0xFFFFC83A.toInt()
    private const val BALL_LIGHT = 0xFFFFF0A0.toInt()
    private const val RED = 0xFFE3141B.toInt()
    private const val RED_DARK = 0xFF9E0F16.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    fun all() = IntArray(WIDTH * HEIGHT) { at(it % WIDTH, it / WIDTH) }

    private fun at(px: Int, py: Int): Int {
        // Everything is the same on both sides but the light. dx is the distance from the middle.
        val x = px + 0.5f - WIDTH / 2f
        val dx = abs(x)
        val y = py + 1.5f
        return ribbon(dx, y) ?: ball(x, y) ?: drop(x, dx, y) ?: disc(dx, y) ?: wing(dx, y) ?: 0
    }

    /** The front of the ribbon is a band that hangs a little lower at its ends. The tails are behind it. */
    private fun ribbon(dx: Float, y: Float): Int? {
        val sag = (dx * dx / 250).toInt()
        val top = 34 + sag
        val bottom = 48 + sag
        if (dx < 25 && y > top && y < bottom) return when {
            dx > 24 || y < top + 1 || y > bottom - 1 -> RED_DARK
            y < top + 2 || y > bottom - 2 -> WHITE
            else -> RED
        }
        if (dx > 19 && dx < 34 && y > 40 && y < 53) {
            if (dx < 25) return if (y > bottom && y < 53 - (25 - dx) * 0.6f) RED_DARK else null
            // A notch in the end.
            if (dx > 34 - (6.5f - abs(y - 46.5f))) return null
            return when {
                y < 41 || y > 52 || dx > 33 - (6.5f - abs(y - 46.5f)) -> RED_DARK
                y < 42 || y > 51 -> WHITE
                else -> RED
            }
        }
        return null
    }

    private fun ball(x: Float, y: Float): Int? {
        val d = hypot(x, y - 6.5f)
        return if (d > 4) null else if (d > 3) NAVY else if (x < 0 && y < 6.5f) BALL_LIGHT else BALL
    }

    /** How wide the drop is at [y], to one side. */
    private fun dropAt(y: Float): Float {
        if (y < 11 || y > 33) return 0f
        if (y >= 23) return 11 * sqrt(1 - (y - 23) * (y - 23) / 100.5f)
        val t = (y - 11) / 12
        return 0.8f + 10.2f * t * t * (3 - 2 * t) * (0.55f + 0.45f * t).coerceAtMost(1f) / (0.55f + 0.45f * t).coerceAtLeast(0.01f)
    }

    private fun drop(x: Float, dx: Float, y: Float): Int? {
        val w = dropAt(y)
        if (dx > w) return null
        val inside = dx < w - 1 && dx < dropAt(y - 1) && dx < dropAt(y + 1)
        return when {
            !inside -> NAVY
            x > w - 4 || y > 30 -> BLUE_DARK
            x < 2.5f - w && y < 24 -> BLUE_LIGHT
            else -> BLUE
        }
    }

    private fun disc(dx: Float, y: Float): Int? {
        val d = hypot(dx, y - 25)
        return if (d > 24.5f) null else if (d > 23.5f) GOLD else YELLOW
    }

    /** Three feathers, each shorter than the one above. */
    private fun wing(dx: Float, y: Float): Int? {
        for (i in 0..2) {
            val far = 35.5f - i * 1.5f
            val middle = 7.5f + i * 6.5f - (dx - 24) * 0.22f + 1.5f
            val half = 3.6f
            if (dx > far || abs(y - middle) > half) continue
            // Round at the tip.
            if (dx > far - 2 && abs(y - middle) > half - 1.4f) continue
            return if (dx > far - 1 || abs(y - middle) > half - 1 || dx > far - 2 && abs(y - middle) > half - 2.4f) WING_EDGE else WING
        }
        return null
    }
}
