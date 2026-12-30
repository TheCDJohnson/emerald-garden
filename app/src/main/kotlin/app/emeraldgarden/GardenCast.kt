package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View

/**
 * The characters on the character page, in its order. [likes] is which way chao grow with them, by the game's own rule.
 */
enum class Hero(val id: String, val title: String, color: Long, val likes: String) {
    SONIC("sonic", "Sonic", 0xFF2470E4, "Hero"),
    AMY("amy", "Amy", 0xFFE0508C, "Hero"),
    KNUCKLES("knuckles", "Knuckles", 0xFFD8472C, "Hero"),
    TIKAL("tikal", "Tikal", 0xFFC87A2C, "Hero"),
    TAILS("tails", "Tails", 0xFFE0A818, "Hero"),
    SHADOW("shadow", "Shadow", 0xFFA82430, "Dark"),
    METAL("metal sonic", "Metal Sonic", 0xFF5C48B0, "Dark"),
    ROUGE("rouge", "Rouge", 0xFF9038A8, "Dark"),
    CHAOS("chaos", "Chaos", 0xFF2C98B4, "Dark"),
    EGGMAN("eggman", "Eggman", 0xFFB83020, "Dark");

    val color = color.toInt()
    val letter get() = title.take(1)

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SONIC }
}

/** A character's first letter and name to tap, in a white frame that turns red for the chosen one. */
@SuppressLint("ViewConstructor")
class Portrait(context: Context, val hero: Hero, onClick: () -> Unit) : View(context), Leaning {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-black", Typeface.NORMAL); strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    var chosen = false
        set(value) { field = value; isSelected = value; Ui.paint(this, if (value) Ui.red else Color.WHITE); invalidate() }

    init {
        chosen = false
        contentDescription = hero.title
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    override fun onDraw(c: Canvas) {
        val right = width - 3 * d
        val bottom = height - 3 * d
        val tile = { gap: Float -> path.lean(gap + gap * Slab.SLANT, gap, right - gap - gap * Slab.SLANT, bottom - gap, (bottom - 2 * gap) * Slab.SLANT) }
        if (chosen) { paint.color = Color.WHITE; c.drawPath(tile(3 * d), paint) }
        paint.color = hero.color
        c.drawPath(tile(if (chosen) 5 * d else 3 * d), paint)
        c.save()
        c.clipPath(path)
        // Rays from below, as on a poster.
        paint.color = Ui.mix(hero.color, Color.WHITE, 0.2f)
        val x = right / 2
        for (i in -2..2) {
            path.rewind(); path.moveTo(x, bottom); path.lineTo(x + (i * 0.62f - 0.14f) * height, -d); path.lineTo(x + (i * 0.62f + 0.14f) * height, -d); path.close()
            c.drawPath(path, paint)
        }
        val band = bottom * 0.25f
// White like the pictures, on an edge in a dark shade of the background.
        big.textSize = (bottom - band) * 0.98f
        val base = (bottom - band) * 0.53f + big.textSize * CAPITAL / 2
        big.strokeWidth = big.textSize * 0.13f
        big.style = Paint.Style.STROKE; big.color = Ui.mix(hero.color, Color.BLACK, 0.45f)
        c.drawText(hero.letter, x, base, big)
        big.style = Paint.Style.FILL; big.color = Color.WHITE
        c.drawText(hero.letter, x, base, big)
        paint.color = Ui.background
        c.drawRect(0f, bottom - band, right, bottom, paint)
        words.textSize = band * 0.62f
        val room = right - 14 * d
        val wide = words.measureText(hero.title)
        if (wide > room) words.textSize *= room / wide
        c.drawText(hero.title, x, bottom - band * 0.5f - 1.5f * d - (words.ascent() + words.descent()) / 2, words)
        c.restore()
    }

    /** How tall a capital is, as a part of the size of its letters. */
    private companion object { const val CAPITAL = 0.71f }
}
