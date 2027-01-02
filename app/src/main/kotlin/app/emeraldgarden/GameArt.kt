package app.emeraldgarden

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What the app says and draws for each game. [names] are what the art services call it, and [logo] is the name in two lines. */
enum class GameInfo(val title: String, val system: String, val year: Int, val logo: Pair<String, String>, val names: List<String>) {
    SONIC1("Sonic 1", "Genesis", 1991, "SONIC" to "1", listOf("Sonic the Hedgehog")),
    SONIC2("Sonic 2", "Genesis", 1992, "SONIC" to "2", listOf("Sonic the Hedgehog 2")),
    CD("Sonic CD", "Sega CD", 1993, "SONIC" to "CD", listOf("Sonic CD", "Sonic the Hedgehog CD")),
    SONIC3("Sonic 3", "Genesis", 1994, "SONIC" to "3", listOf("Sonic the Hedgehog 3")),
    KNUCKLES("Sonic & Knuckles", "Genesis", 1994, "SONIC &" to "KNUCKLES", listOf("Sonic & Knuckles")),
    SONIC3K("Sonic 3 & Knuckles", "Genesis", 1994, "SONIC 3 &" to "KNUCKLES", listOf("Sonic 3 & Knuckles", "Sonic the Hedgehog 3 & Knuckles")),
    KNUCKLES2("Knuckles in Sonic 2", "Genesis", 1994, "KNUCKLES IN" to "SONIC 2", listOf("Knuckles in Sonic 2", "Knuckles the Echidna in Sonic the Hedgehog 2", "Sonic 2 & Knuckles")),
    ADVANCE("Sonic Advance", "Game Boy Advance", 2001, "SONIC" to "ADVANCE", listOf("Sonic Advance")),
    ADVANCE2("Sonic Advance 2", "Game Boy Advance", 2002, "SONIC" to "ADVANCE 2", listOf("Sonic Advance 2")),
    ADVANCE3("Sonic Advance 3", "Game Boy Advance", 2004, "SONIC" to "ADVANCE 3", listOf("Sonic Advance 3")),
    ADVENTURE2("Sonic Adventure 2", "GameCube", 2002, "SONIC" to "ADVENTURE 2", listOf("Sonic Adventure 2: Battle", "Sonic Adventure 2 Battle"));

    companion object { fun of(title: String) = entries.first { it.title == title } }
}

/**
 * The square picture of a game: our own patterns, like those behind the menus, in the colors of the game's box, with its name in one
 * style for all. The box itself takes its place once the player had it fetched ([Covers]). Gray without the game.
 */
class GameArt(private val info: GameInfo) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { typeface = Ui.heavy; textAlign = Paint.Align.CENTER; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val round = RectF()
    private var gray = false
    var cover: Bitmap? = null
    /** How wide the box is for its height. Most are alike, and then their cards are too. */
    val shape get() = cover?.let { it.width.toFloat() / it.height }?.let { if (it in 0.69f..0.81f) BOX else it.coerceIn(0.6f, 1.1f) }

    /** Fills [box]. */
    fun draw(c: Canvas, box: RectF, here: Boolean) {
        gray = !here
        val w = box.width()
        val h = box.height()
        val u = maxOf(w, h)
        val cover = cover
        if (cover == null) {
            c.save()
            c.clipRect(box)
            c.translate(box.left + (w - u) / 2, box.top + (h - u) / 2)
            pattern(c, u)
            c.restore()
            return logo(c, box)
        }
        // It fills the card, whose shape is that of the box ([shape]). What little may be over is cut off.
        val fit = maxOf(w / cover.width, h / cover.height)
        round.set(box.centerX() - cover.width * fit / 2, box.centerY() - cover.height * fit / 2, box.centerX() + cover.width * fit / 2, box.centerY() + cover.height * fit / 2)
        words.color = Color.WHITE
        c.save()
        c.clipRect(box)
        c.drawBitmap(cover, null, round, words)
        c.restore()
        if (!here) { paint.color = Color.argb(150, 30, 31, 46); c.drawRect(box, paint) }
    }

    private fun logo(c: Canvas, box: RectF) {
        val u = box.width()
        val (one, two) = info.logo
        val a = fit(one, u * 0.84f, u * 0.2f)
        val b = fit(two, u * 0.84f, if (two.length <= 2) u * 0.46f else u * 0.27f)
        // Capitals are about 0.71 of the size of their letters.
        val space = u * 0.055f
        val top = box.centerY() - (a * CAP + space + b * CAP) / 2
        line(c, one, box.centerX(), top + a * CAP, a, if (gray) Color.rgb(176, 178, 192) else Color.WHITE)
        line(c, two, box.centerX(), top + a * CAP + space + b * CAP, b, if (gray) Color.rgb(140, 142, 158) else Ui.accent)
    }

    private fun fit(text: String, wide: Float, most: Float): Float { words.textSize = 100f; return minOf(most, 100f * wide / words.measureText(text)) }

    /** With a dark rim and a hard shadow, like the titles of the levels. */
    private fun line(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int) {
        words.textSize = size
        words.style = Paint.Style.STROKE
        words.strokeWidth = size * 0.17f
        words.color = Ui.background
        c.drawText(text, x, y, words)
        c.drawText(text, x + size * 0.05f, y + size * 0.06f, words)
        words.style = Paint.Style.FILL
        words.color = color
        c.drawText(text, x, y, words)
    }

    private fun tone(color: Int) = if (!gray) color else (Color.red(color) * 30 + Color.green(color) * 59 + Color.blue(color) * 11).div(100).let { g -> Ui.mix(Color.rgb(g, g, g), Ui.card, 0.6f) }

    // ---- the patterns, on a square of size u ----

    private fun pattern(c: Canvas, u: Float) = when (info) {
        // Black grid, a teal sea under a blue sky, and hills in orange checks with green tops.
        GameInfo.SONIC1 -> {
            stripes(c, u, 0xFF2FA9E0)
            fill(c, 0f, u * 0.52f, u, u, 0xFF0E8FA6)
            for (i in 0..3) fill(c, u * (0.08f + i * 0.27f), u * (0.57f + i % 2 * 0.05f), u * (0.24f + i * 0.27f), u * (0.585f + i % 2 * 0.05f), 0xFF7BE0E6)
            hill(c, u, 0.16f, 0.98f, 0.36f); hill(c, u, 0.86f, 1.02f, 0.44f)
            grid(c, u, 0.13f)
        }
        // Blue with yellow and orange, a black side with teeth, and the red dots of the first box.
        GameInfo.SONIC2 -> {
            stripes(c, u, 0xFF2660D8)
            gear(c, u, 0.94f, 0.9f, 0.42f, 0xFFF59A1C)
            teeth(c, u, 0.24f, 0xFF15151C)
            for (i in 0..8) fill(c, u * 0.09f, u * (0.06f + i * 0.105f), u * 0.14f, u * (0.11f + i * 0.105f), if (i % 3 == 1) 0xFFE8303C else 0xFFFFD21A)
            for (i in 0..3) disc(c, u * (0.42f + i * 0.075f), u * (0.13f - i * 0.02f), u * 0.018f, 0xFFE8303C)
            tilted(c, u * 0.86f, u * 0.14f, u * 0.09f, 0xFFFFD21A)
        }
        // A pale blue frame around dark red space, stars, and the burst in yellow and green.
        GameInfo.CD -> {
            stripes(c, u, 0xFF7FC4EE)
            fill(c, u * 0.07f, u * 0.07f, u * 0.93f, u * 0.93f, 0xFF4A0F1E)
            c.save(); c.clipRect(u * 0.07f, u * 0.07f, u * 0.93f, u * 0.93f)
            rays(c, u * 0.5f, u * 0.5f, u, 16, 0xFF74182A)
            rings(c, u * 0.5f, u * 0.5f, u * 0.4f, 0xFF2E9E54)
            star(c, u * 0.5f, u * 0.5f, u * 0.33f, u * 0.2f, 12, 0xFFFFCC1E)
            for (i in 0 until 14) tilted(c, u * (0.12f + i * 37 % 77 / 100f), u * (0.12f + i * 53 % 79 / 100f), u * (0.008f + i % 3 * 0.005f), 0xFFFFFFFF)
            c.restore()
        }
        // Sky and jungle, a yellow sun, and the red stripe at the side.
        GameInfo.SONIC3 -> {
            stripes(c, u, 0xFF46B4F0)
            disc(c, u * 0.76f, u * 0.25f, u * 0.17f, 0xFFFFD83A)
            jungle(c, u)
            fill(c, 0f, 0f, u * 0.13f, u, 0xFFD8202E)
            fill(c, u * 0.13f, 0f, u * 0.15f, u, 0xFFFFFFFF)
        }
        // Black, with red light from the middle and a ring in blue and yellow.
        GameInfo.KNUCKLES -> night(c, u)
        // The left of the one and the right of the other.
        GameInfo.SONIC3K -> {
            stripes(c, u, 0xFF46B4F0)
            jungle(c, u)
            c.save()
            path.rewind(); path.moveTo(u * 0.62f, 0f); path.lineTo(u, 0f); path.lineTo(u, u); path.lineTo(u * 0.38f, u); path.close()
            c.clipPath(path)
            night(c, u)
            c.restore()
            pen.color = tone(0xFFFFD83A.toInt()); pen.strokeWidth = u * 0.022f
            c.drawLine(u * 0.62f, 0f, u * 0.38f, u, pen)
        }
        // His red over the black side, the teeth and the yellow of Sonic 2.
        GameInfo.KNUCKLES2 -> {
            stripes(c, u, 0xFFD42334)
            gear(c, u, 0.94f, 0.9f, 0.42f, 0xFF8E1220)
            teeth(c, u, 0.24f, 0xFF15151C)
            for (i in 0..8) fill(c, u * 0.09f, u * (0.06f + i * 0.105f), u * 0.14f, u * (0.11f + i * 0.105f), if (i % 3 == 1) 0xFF3D7BE8 else 0xFFFFD21A)
            tilted(c, u * 0.86f, u * 0.14f, u * 0.09f, 0xFFFFD21A)
        }
        GameInfo.ADVANCE -> advance(c, u, 0xFFBFE6FA, 0xFFF4FBFF, 0xFF5B3FA8, 0xFFE23240)
        GameInfo.ADVANCE2 -> advance(c, u, 0xFFA9D62A, 0xFFD9EE58, 0xFFF08A1C, 0xFFE02C36)
        GameInfo.ADVANCE3 -> advance(c, u, 0xFFF29A1E, 0xFFFFC94A, 0xFF1E3576, 0xFF2EA24C)
        // Blue against black and red, with the burst in between.
        GameInfo.ADVENTURE2 -> {
            stripes(c, u, 0xFF2A66D9)
            c.save()
            path.rewind(); path.moveTo(u * 0.64f, 0f); path.lineTo(u, 0f); path.lineTo(u, u); path.lineTo(u * 0.36f, u); path.close()
            c.clipPath(path)
            stripes(c, u, 0xFF17121C)
            rays(c, u * 0.5f, u * 0.5f, u, 14, 0xFFA01626)
            c.restore()
            star(c, u * 0.5f, u * 0.5f, u * 0.34f, u * 0.2f, 12, 0xFFFFCC1E)
        }
    }

    private fun night(c: Canvas, u: Float) {
        stripes(c, u, 0xFF17121C)
        rays(c, u * 0.5f, u * 0.5f, u, 14, 0xFF8C1420)
        rings(c, u * 0.5f, u * 0.5f, u * 0.38f, 0xFF2F62D8)
        rings(c, u * 0.5f, u * 0.5f, u * 0.29f, 0xFFF6B81C)
    }

    private fun jungle(c: Canvas, u: Float) {
        for (row in 0..2) for (i in -1..6) {
            val x = u * (i * 0.2f + row % 2 * 0.1f)
            val y = u * (0.56f + row * 0.15f)
            path.rewind(); path.moveTo(x, u); path.lineTo(x, y + u * 0.09f); path.lineTo(x + u * 0.1f, y); path.lineTo(x + u * 0.2f, y + u * 0.09f); path.lineTo(x + u * 0.2f, u); path.close()
            paint.color = tone(listOf(0xFF1F9A4A, 0xFF157A3C, 0xFF0D5A30)[row].toInt())
            c.drawPath(path, paint)
        }
        for (i in 0..4) tilted(c, u * (0.12f + i * 0.2f), u * (0.86f + i % 2 * 0.06f), u * 0.025f, 0xFFA8E04A)
    }

    /** Large checks, a corner in a third color, and two rings that cut each other. */
    private fun advance(c: Canvas, u: Float, one: Long, two: Long, corner: Long, ring: Long) {
        checks(c, 0f, 0f, u, u, u / 6, one, two)
        path.rewind(); path.moveTo(u, u * 0.42f); path.lineTo(u, u); path.lineTo(u * 0.42f, u); path.close()
        paint.color = tone(corner.toInt()); c.drawPath(path, paint)
        path.rewind(); path.moveTo(0f, 0f); path.lineTo(u * 0.34f, 0f); path.lineTo(0f, u * 0.34f); path.close()
        c.drawPath(path, paint)
        rings(c, u * 0.88f, u * 0.88f, u * 0.4f, ring)
        rings(c, u * 0.88f, u * 0.88f, u * 0.26f, 0xFFE8EDF6)
    }

    private fun fill(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Long) { paint.color = tone(color.toInt()); c.drawRect(l, t, r, b, paint) }
    private fun disc(c: Canvas, x: Float, y: Float, r: Float, color: Long) { paint.color = tone(color.toInt()); c.drawCircle(x, y, r, paint) }
    private fun tilted(c: Canvas, x: Float, y: Float, r: Float, color: Long) {
        path.rewind(); path.moveTo(x, y - r); path.lineTo(x + r, y); path.lineTo(x, y + r); path.lineTo(x - r, y); path.close()
        paint.color = tone(color.toInt()); c.drawPath(path, paint)
    }

    /** The upright stripes of the menus. */
    private fun stripes(c: Canvas, u: Float, color: Long) {
        fill(c, 0f, 0f, u, u, color)
        paint.color = Ui.mix(tone(color.toInt()), Color.WHITE, 0.11f)
        for (i in 0..3) c.drawRect(u * (i * 0.25f + 0.125f), 0f, u * (i * 0.25f + 0.25f), u, paint)
    }

    private fun checks(c: Canvas, l: Float, t: Float, r: Float, b: Float, size: Float, one: Long, two: Long) {
        fill(c, l, t, r, b, one)
        paint.color = tone(two.toInt())
        var row = 0
        while (t + row * size < b) { var i = row % 2; while (l + i * size < r) { c.drawRect(l + i * size, t + row * size, minOf(r, l + (i + 1) * size), minOf(b, t + (row + 1) * size), paint); i += 2 }; row++ }
    }

    private fun hill(c: Canvas, u: Float, x: Float, y: Float, r: Float) {
        disc(c, u * x, u * y, u * (r + 0.045f), 0xFF2FB24A)
        c.save()
        path.rewind(); path.addCircle(u * x, u * y, u * r, Path.Direction.CW)
        c.clipPath(path)
        checks(c, u * (x - r), u * (y - r), u * (x + r), u, u * 0.075f, 0xFFE98A2B, 0xFFA8501A)
        c.restore()
    }

    /** The black grid of the first boxes, along the top. */
    private fun grid(c: Canvas, u: Float, high: Float) {
        fill(c, 0f, 0f, u, u * high, 0xFF14141A)
        paint.color = tone(0xFF43434F.toInt())
        for (i in 1..15) c.drawRect(u * i / 16, 0f, u * i / 16 + u * 0.004f, u * high, paint)
        for (i in 1..2) c.drawRect(0f, u * high * i / 2 - u * 0.004f, u, u * high * i / 2, paint)
    }

    private fun teeth(c: Canvas, u: Float, wide: Float, color: Long) {
        path.rewind(); path.moveTo(0f, 0f); path.lineTo(u * wide, 0f)
        for (i in 0 until 12) { path.lineTo(u * (wide + 0.05f), u * (i + 0.5f) / 12); path.lineTo(u * wide, u * (i + 1) / 12) }
        path.lineTo(0f, u); path.close()
        paint.color = tone(color.toInt()); c.drawPath(path, paint)
    }

    /** The broken ring behind the menus, with a thin one in it. */
    private fun gear(c: Canvas, u: Float, x: Float, y: Float, r: Float, color: Long) {
        pen.color = tone(color.toInt())
        pen.strokeWidth = u * r * 0.2f
        round.set(u * (x - r), u * (y - r), u * (x + r), u * (y + r))
        for (i in 0 until 8) c.drawArc(round, i * 45f, 31f, false, pen)
        rings(c, u * x, u * y, u * r * 0.7f, color)
    }

    private fun rings(c: Canvas, x: Float, y: Float, r: Float, color: Long) {
        pen.color = tone(color.toInt())
        pen.strokeWidth = r * 0.12f
        round.set(x - r, y - r, x + r, y + r)
        for (i in 0 until 3) c.drawArc(round, 20 + i * 120f, 92f, false, pen)
    }

    private fun rays(c: Canvas, x: Float, y: Float, r: Float, count: Int, color: Long) {
        paint.color = tone(color.toInt())
        for (i in 0 until count) {
            val a = 2 * PI * i / count
            val b = a + PI / count
            path.rewind(); path.moveTo(x, y); path.lineTo(x + r * cos(a).toFloat(), y + r * sin(a).toFloat()); path.lineTo(x + r * cos(b).toFloat(), y + r * sin(b).toFloat()); path.close()
            c.drawPath(path, paint)
        }
    }

    private fun star(c: Canvas, x: Float, y: Float, far: Float, near: Float, points: Int, color: Long) {
        path.rewind()
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) far else near
            val a = PI * i / points
            val px = x + r * sin(a).toFloat(); val py = y - r * cos(a).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        paint.color = tone(color.toInt()); c.drawPath(path, paint)
    }

    companion object { private const val CAP = 0.72f; const val BOX = 0.75f }
}
