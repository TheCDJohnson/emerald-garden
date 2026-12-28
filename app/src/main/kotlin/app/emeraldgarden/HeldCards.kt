package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View

/** What shows over the game on a device with one screen while Sonic holds a chao: its stats at the left, its life at the right. */
class HeldCards(context: Context) {
    private val focus = ChaoFocus()
    val stats = HeldStats(context)
    val life = HeldLife(context)
    private var shown = false

    init { for (v in listOf(stats, life)) v.visibility = View.GONE }

    /** [holding] is what the game's own box says, which comes and goes a little after the chao is picked up and put down. */
    fun show(news: ChaoList?, holding: Boolean) {
        if (news != null) focus.update(news)
        val chao = focus.current?.takeIf { holding && news != null && focus.holding }
        if (chao != null) {
            stats.show(chao, ChaoStat.entries.associateWith(focus::gained))
            chao.life?.let { life.show(it, if (it.left == null || it.left == 0) "" else "About ${Life.time(it.left * news!!.minutes)} left") }
        }
        if ((chao != null) == shown) return
        shown = chao != null
        slide(stats, shown, -1)
        slide(life, shown && chao?.life != null, 1)
    }

    /** Both come in together, each from its own side. */
    private fun slide(v: View, on: Boolean, side: Int) {
        v.animate().cancel()
        val away = side * v.width * 0.35f
        if (!Ui.moving || v.width == 0) { v.alpha = 1f; v.translationX = 0f; v.visibility = if (on) View.VISIBLE else View.GONE; return }
        if (on) {
            if (v.visibility != View.VISIBLE) { v.alpha = 0f; v.translationX = away }
            v.visibility = View.VISIBLE
            v.animate().alpha(1f).translationX(0f).setDuration(IN_MS).withEndAction(null).start()
        } else if (v.visibility == View.VISIBLE) v.animate().alpha(0f).translationX(away).setDuration(OUT_MS).withEndAction { v.visibility = View.GONE }.start()
    }

    private companion object { const val IN_MS = 140L; const val OUT_MS = 160L }
}

/** A slanted card that draws in its own units, [WIDE] by [HIGH], at whatever size it gets. */
@SuppressLint("ViewConstructor")
abstract class HeldCard(context: Context, private val edge: Int) : View(context), Leaning {
    protected val text = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val bar = Paint(Paint.ANTI_ALIAS_FLAG)

    init { Ui.paint(this, Ui.background, edge); isFocusable = false }

    protected abstract fun card(c: Canvas)

    override fun onDraw(c: Canvas) {
        c.save()
        c.scale(width / WIDE, height / HIGH)
        card(c)
        c.restore()
    }

    /** Draws one line around [y], moved along the slant. It has [ROOM] from 0 to the right. */
    protected fun line(c: Canvas, y: Float, draw: (Float) -> Unit) {
        c.save()
        c.translate(PAD + (HIGH - y) * Slab.SLANT, 0f)
        draw(y)
        c.restore()
    }

    protected fun say(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int = Ui.ink, bold: Boolean = true, right: Boolean = false, most: Float = ROOM): Float {
        text.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        text.textSize = size
        val long = text.measureText(s)
        if (long > most) text.textSize = size * most / long
        text.color = color
        text.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
        c.drawText(s, x, y - (text.ascent() + text.descent()) / 2, text)
        return minOf(long, most)
    }

    protected fun gauge(c: Canvas, left: Float, right: Float, y: Float, part: Float, color: Int) {
        val h = 3.5f
        bar.color = Ui.card
        c.drawRoundRect(left, y - h, right, y + h, h, h, bar)
        bar.color = color
        if (part > 0.01f) c.drawRoundRect(left, y - h, left + maxOf(2 * h, (right - left) * part.coerceAtMost(1f)), y + h, h, h, bar)
    }

    companion object {
        const val WIDE = 240f
        const val HIGH = 244f
        private const val PAD = 11f
        const val ROOM = WIDE - HIGH * Slab.SLANT - 2 * PAD - 2
    }
}

class HeldStats(context: Context) : HeldCard(context, Ui.accent) {
    private var chao: Chao? = null
    private var gained = emptyMap<ChaoStat, Int>()

    fun show(chao: Chao, gained: Map<ChaoStat, Int>) {
        if (chao == this.chao && gained == this.gained) return
        this.chao = chao; this.gained = gained
        contentDescription = "${chao.name}. " + chao.stats.entries.joinToString { (stat, v) -> "${stat.label} level ${v.level}, ${v.points} points, grade ${v.letter}" }
        invalidate()
    }

    override fun card(c: Canvas) {
        val now = chao ?: return
        line(c, 20f) { y -> say(c, now.name.ifEmpty { "No name yet" }, 0f, y, 18f, Ui.accent) }
        ChaoStat.entries.forEachIndexed { i, stat ->
            val v = now.stats.getValue(stat)
            val top = 47f + i * 40.5f
            line(c, top) { y ->
                ItemArt.stat(c, stat, 6f, y, 13f)
                say(c, stat.label, 17f, y, 13f)
                val more = gained[stat] ?: 0
                val plus = if (more > 0) say(c, "+$more", ROOM, y, 11f, Ui.accent, right = true) + 4 else 0f
                say(c, "%,d".format(v.points), ROOM - plus, y, 12f, Ui.dim, bold = false, right = true)
            }
            line(c, top + 16) { y ->
                say(c, "Lv ${v.level}", 0f, y, 12f, Ui.ink)
                gauge(c, 38f, ROOM - 16, y, (v.level + v.progress / 100f) / 99f, ItemArt.color(stat))
                say(c, v.letter, ROOM, y, 12f, Ui.dim, right = true)
            }
        }
    }
}

class HeldLife(context: Context) : HeldCard(context, Ui.safe) {
    private var life: Life? = null
    private var time = ""

    fun show(life: Life, time: String) {
        if (life == this.life && time == this.time) return
        this.life = life; this.time = time
        contentDescription = "${stage(life)}. $time. Happiness ${life.happiness}, belly ${(life.belly * 100).toInt()}%, energy ${(life.energy * 100).toInt()}%, health ${(life.health * 100).toInt()}%. ${life.formName}"
        invalidate()
    }

    private fun stage(life: Life) = when {
        life.stage == Stages.FOREVER -> "Chaos chao"
        life.left == 0 -> if (life.stage == Stages.CHILD) "Ready to evolve" else "Ready for its cocoon"
        else -> "${if (life.stage == Stages.CHILD) "Child" else "Adult"}, ${(life.progress * 100).toInt()}%"
    }

    override fun card(c: Canvas) {
        val now = life ?: return
        val child = now.stage == Stages.CHILD
        line(c, 20f) { y -> say(c, stage(now), 0f, y, 18f, Ui.accent) }
        line(c, 38f) { y -> gauge(c, 0f, ROOM, y, now.progress, if (child) Ui.accent else Ui.safe) }
        line(c, 53f) { y -> say(c, if (now.stage == Stages.FOREVER) "Lives forever" else if (now.left == 0) "When it stands still" else time, 0f, y, 12f, Ui.dim, bold = false) }
        listOf(
            Triple("Happiness", (now.happiness + 100) / 200f, Color.rgb(255, 120, 170)), Triple("Belly", now.belly, Color.rgb(255, 160, 60)),
            Triple("Energy", now.energy, Ui.accent), Triple("Health", now.health, Ui.safe),
        ).forEachIndexed { i, (name, part, color) -> line(c, 77f + i * 22) { y -> say(c, name, 0f, y, 13f); gauge(c, 72f, ROOM, y, part.coerceIn(0f, 1f), color) } }
        line(c, 167f) { y ->
            say(c, "Dark", 0f, y, 12f, LifeView.SHADE)
            say(c, "Hero", ROOM, y, 12f, LifeView.SKY, right = true)
            val left = 36f
            val right = ROOM - 36
            val center = (left + right) / 2
            val at = center + (right - left) / 2 * now.side.coerceIn(-1f, 1f)
            gauge(c, left, right, y, 0f, 0)
            bar.color = if (now.side < 0) LifeView.SHADE else LifeView.SKY
            c.drawRect(minOf(center, at), y - 3.5f, maxOf(center, at), y + 3.5f, bar)
            bar.color = Ui.ink
            c.drawCircle(at.coerceIn(left + 4, right - 4), y, 5.5f, bar)
        }
        line(c, 190f) { y -> say(c, if (child) "Would evolve into" else "Type", 0f, y, 12f, Ui.dim, bold = false) }
        line(c, 206f) { y -> say(c, now.formName, 0f, y, 14f) }
        line(c, 226f) { y -> say(c, "Age ${now.years}, reborn ${now.rebirths}x", 0f, y, 12f, Ui.dim, bold = false) }
    }
}
