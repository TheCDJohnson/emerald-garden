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
enum class Hero(val id: String, val title: String, color: Long, val likes: String, private val sign: String) {
    SONIC("sonic", "Sonic", 0xFF2470E4, "Hero", "bolt"),
    AMY("amy", "Amy", 0xFFE0508C, "Hero", "mallet"),
    KNUCKLES("knuckles", "Knuckles", 0xFFD8472C, "Hero", "mountain"),
    TIKAL("tikal", "Tikal", 0xFFC87A2C, "Hero", "sun"),
    TAILS("tails", "Tails", 0xFFE0A818, "Hero", "propeller"),
    SHADOW("shadow", "Shadow", 0xFFA82430, "Dark", "flame"),
    METAL("metal sonic", "Metal Sonic", 0xFF5C48B0, "Dark", "gear"),
    ROUGE("rouge", "Rouge", 0xFF9038A8, "Dark", "gem"),
    CHAOS("chaos", "Chaos", 0xFF2C98B4, "Dark", "drop"),
    EGGMAN("eggman", "Eggman", 0xFFB83020, "Dark", "wrench");

    val color = color.toInt()
    /** A badge of our own, not a face. */
    val badge get() = Picture.of("badge:$sign")!!

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SONIC }
}

/** A character's badge and name to tap, in a white frame that turns red for the chosen one. */
@SuppressLint("ViewConstructor")
class Portrait(context: Context, val hero: Hero, onClick: () -> Unit) : View(context), Leaning {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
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
        hero.badge.draw(c, x, (bottom - band) * 0.53f, minOf(right * 0.8f, (bottom - band) * 0.82f))
        paint.color = Ui.background
        c.drawRect(0f, bottom - band, right, bottom, paint)
        words.textSize = band * 0.62f
        val room = right - 14 * d
        val wide = words.measureText(hero.title)
        if (wide > room) words.textSize *= room / wide
        c.drawText(hero.title, x, bottom - band * 0.5f - 1.5f * d - (words.ascent() + words.descent()) / 2, words)
        c.restore()
    }
}
