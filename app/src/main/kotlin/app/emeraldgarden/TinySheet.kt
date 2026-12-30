package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.cos

/**
 * The page with the numbers of the Tiny Chao Garden, drawn as finely as the screen can. [says] is what the game's own page says
 * at this moment, in the order of tiny_says in gba/tiny_view.h.
 */
class TinySheet(private val says: IntArray) {
    private val name = line(0)
    private val kind = line(7)
    /** Whether every letter is one that this can write. */
    val readable get() = name != null && kind != null

    fun isOf(other: IntArray) = says.contentEquals(other)

    /** One of the two lines at the top, or null. The sign before the second one is no letter. */
    private fun line(from: Int): String? = (from until from + 7).map { letter(says[it]) ?: if (says[it] in SIGNS) ' ' else return null }.joinToString("").trim()

    private fun letter(tile: Int): Char? = when (val c = tile - LETTERS) {
        in 32..126 -> c.toChar()
        127 -> ' '
        in 128..191 -> when (c) { 128 + 0x17 -> '\u00BF'; 128 + 0x37 -> '\u00A1'; else -> (c + 0x40).toChar() }
        // From the small a to wa.
        in 192..270 -> (0x30A1 + c - 192).toChar()
        else -> if (tile == PAPER) ' ' else null
    }

    /** [turn] is how far the ring has spun, from 0 to 1. */
    fun draw(c: Canvas, w: Float, h: Float, turn: Float = 0f) {
        val u = unit(w, h)
        val left = left(w, h)
        val right = w - left - CELL * u
        c.drawColor(PAPER_COLOR)
        border(c, w, h, u)
        // What a taller screen has left over goes between the lines.
        val more = maxOf(0f, h - 120 * u)
        text(c, "Tiny Chao Garden", w / 2, 12.5f * u + more * 0.08f, 11 * u, INK, Paint.Align.CENTER, w - 14 * u)
        text(c, "Chao Stats", w / 2, 22 * u + more * 0.12f, 8 * u, INK, Paint.Align.CENTER, w - 14 * u)
        val head = 32.5f * u + more * 0.25f
        val sign = (7 until 14).any { says[it] in SIGNS }
        text(c, name.orEmpty(), left, head, 10 * u, INK, most = CELL * u)
        if (sign) drop(c, right + 3.4f * u, head, u * 0.8f, says[14])
        text(c, kind.orEmpty(), right + if (sign) 9 * u else 0f, head, 9 * u, INK, most = (CELL - if (sign) 9 else 0) * u)
        val top = 39 * u + more * 0.35f
        val row = 14 * u + more * 0.12f
        NAMES.forEachIndexed { i, label ->
            val x = if (i < 4) left else right
            val y = top + i % 4 * row
            text(c, label, x, y + 3.1f * u, 8.2f * u, INK, most = 38 * u)
            if (i >= 2) {
                text(c, "${says[15 + i - 2]}", x + CELL * u, y + 3.1f * u, 8.2f * u, INK, Paint.Align.RIGHT, 12 * u)
                text(c, "LV", x + 43.5f * u, y + 3.8f * u, 5.6f * u, INK, Paint.Align.RIGHT, 10 * u)
            }
            beads(c, x, y + 8.6f * u, u, 21 + i * 10)
        }
        // The ring is as tall as the number beside it.
        val y = h - 14 * u
        ring(c, right + 3.8f * u, y, u, turn)
        text(c, "\u00D7", right + 10 * u, y, 8 * u, INK, most = 9 * u)
        text(c, "%,d".format(says[20]), right + CELL * u, y, 10.5f * u, INK, Paint.Align.RIGHT, 36 * u)
    }

    /** Small boxes along all four sides, as far apart as fits, with one in each corner. */
    private fun border(c: Canvas, w: Float, h: Float, u: Float) {
        val size = 2 * u
        val at = 2 * u
        for (x in dots(at, w - at, 4 * u)) for (y in listOf(at, h - at - size)) c.drawRect(x, y, x + size, y + size, fill(DOTS))
        for (y in dots(at, h - at, 4 * u).drop(1).dropLast(1)) for (x in listOf(at, w - at - size)) c.drawRect(x, y, x + size, y + size, fill(DOTS))
    }

    private fun dots(from: Float, to: Float, step: Float): List<Float> {
        val long = to - from - step / 2
        val n = maxOf(1, Math.round(long / step))
        return (0..n).map { from + long * it / n }
    }

    private fun beads(c: Canvas, x: Float, y: Float, u: Float, first: Int) {
        val part = CELL * u / 10
        val high = 4.4f * u
        for (i in 0 until 10) {
            val a = x + i * part
            val b = a + part - 0.5f * u
            c.drawRoundRect(a, y, b, y + high, 1.2f * u, 1.2f * u, fill(BEAD_EDGE))
            val color = says[first + i] or 0xFF000000.toInt()
            c.drawRoundRect(a + 0.7f * u, y + 0.7f * u, b - 0.7f * u, y + high - 0.7f * u, 0.7f * u, 0.7f * u, fill(Ui.mix(color, BEAD_EDGE, 0.35f)))
            c.drawRoundRect(a + 0.7f * u, y + 0.7f * u, b - 0.7f * u, y + high * 0.6f, 0.7f * u, 0.7f * u, fill(color))
        }
    }

    /** [turn] is how far it has spun, from 0 to 1. */
    private fun ring(c: Canvas, x: Float, y: Float, u: Float, turn: Float) {
        c.save()
        c.translate(x, y)
        c.scale(maxOf(0.22f, abs(cos(turn * Math.PI)).toFloat()), 1f)
        paint.style = Paint.Style.STROKE
        for ((wide, color, r) in listOf(Triple(2.5f, INK, 2.6f), Triple(1.7f, GOLD_DARK, 2.6f), Triple(0.9f, GOLD, 2.7f))) { paint.strokeWidth = wide * u; paint.color = color; c.drawCircle(0f, 0f, r * u, paint) }
        paint.style = Paint.Style.FILL
        c.restore()
    }

    /** A drop in the color that the game gives its sign for the kind of chao. */
    private fun drop(c: Canvas, x: Float, y: Float, u: Float, color: Int) {
        val shape = android.graphics.Path().apply {
            moveTo(x, y - 5 * u)
            cubicTo(x + u, y - 1.5f * u, x + 4.5f * u, y - u, x + 4.5f * u, y + 2 * u)
            cubicTo(x + 4.5f * u, y + 5.5f * u, x - 4.5f * u, y + 5.5f * u, x - 4.5f * u, y + 2 * u)
            cubicTo(x - 4.5f * u, y - u, x - u, y - 1.5f * u, x, y - 5 * u)
            close()
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.4f * u; paint.strokeJoin = Paint.Join.ROUND; paint.color = INK
        c.drawPath(shape, paint)
        c.drawPath(shape, fill(color or 0xFF000000.toInt()))
    }

    private fun fill(color: Int) = paint.apply { style = Paint.Style.FILL; this.color = color }

    /** [y] is the middle of the capitals. */
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT, most: Float) {
        letters.textSize = size
        val long = letters.measureText(s)
        if (long > most) letters.textSize = size * most / long
        letters.color = color
        letters.textAlign = align
        c.drawText(s, x, y + letters.textSize * 0.355f, letters)
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }

    companion object {
        const val SIZE = 14 + 1 + 5 + 1 + 70
        private const val LETTERS = 0x28F
        private const val PAPER = 0xE1
        private val SIGNS = 0x117..0x119
        private const val CELL = 56
        private val NAMES = listOf("Mood", "Belly", "Swim", "Fly", "Run", "Power", "Stamina")
        private val PAPER_COLOR = Color.rgb(247, 239, 189)
        private val DOTS = Color.rgb(255, 156, 107)
        private val INK = Color.rgb(0, 16, 82)
        private val BEAD_EDGE = Color.rgb(45, 72, 120)
        private val GOLD = Color.rgb(255, 214, 70)
        private val GOLD_DARK = Color.rgb(214, 140, 0)

        /** One dot of the game's page on a screen of this size. */
        fun unit(w: Float, h: Float) = minOf(w / 138, h / 120)
        /** Where the left column begins. */
        fun left(w: Float, h: Float) = unit(w, h).let { u -> 5 * u + (w - 10 * u - 2 * CELL * u) / 3 }
    }
}
