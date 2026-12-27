package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path

/**
 * A picture in the app's own style: flat, cut from straight edges, with a shadow that leans like the menus.
 *
 * All numbers are places from -100 to 100 around the middle, x then y, and y goes down. With [leans] all of it leans too.
 */
class Sketch(private val leans: Boolean = false, make: Sketch.() -> Unit) {
    private class Layer(val color: Int, val path: Path)

    private val layers = ArrayList<Layer>()
    /** Every solid part, for the edge around the whole animal. */
    private val outline = Path()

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
    /** Like [mark], but the shadow falls on it. */
    fun tint(color: Long, vararg at: Int) = shaded(color.toInt(), shape(at, 1))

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
        if (leans) transform(LEAN)
    }
    private fun whole(half: IntArray): Path {
        val points = half.toList().chunked(2)
        return shape((points + points.reversed().map { (x, y) -> listOf(-x, y) }).flatten().toIntArray(), 1)
    }

    fun draw(c: Canvas, x: Float, y: Float, size: Float) {
        c.save()
        c.translate(x, y)
        // Leaves room for the edge.
        c.scale(size / 212, size / 212)
        // A light edge and a dark one, so dark things show on the dark slots too.
        edge.color = Color.WHITE; edge.strokeWidth = 20f; c.drawPath(outline, edge)
        edge.color = Ui.background; edge.strokeWidth = 9f; c.drawPath(outline, edge)
        for (layer in layers) { fill.color = layer.color; c.drawPath(layer.path, fill) }
        c.restore()
    }

    companion object {
        const val INK = 0xFF11111C
        const val WHITE = 0xFFFFFFFF
        private val SHADOW = Path().apply { moveTo(14 + 200 * Slab.SLANT, -200f); lineTo(400f, -200f); lineTo(400f, 200f); lineTo(14 - 200 * Slab.SLANT, 200f); close() }
        private val LEAN = Matrix().apply { setSkew(-Slab.SLANT, 0f) }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.MITER; strokeMiter = 2f }
    }
}
