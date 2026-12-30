package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * What just changed in the stats of the chao on a card. New points stand in green and lost ones in dark red, and after a moment
 * they turn into the color of the card. Several changes in a row count as one.
 */
class StatChange {
    private class Change(val from: StatValue, val at: Long)
    private var chao: Chao? = null
    private val changes = HashMap<ChaoStat, Change>()

    /** [now] is in milliseconds, here and below. */
    fun update(chao: Chao, now: Long) {
        val before = this.chao
        this.chao = chao
        if (before?.id != chao.id) { changes.clear(); return }
        for ((stat, value) in chao.stats) {
            val old = before.stats.getValue(stat)
            if (old.points == value.points && total(old) == total(value)) continue
            changes[stat] = Change(changes[stat]?.takeIf { now - it.at < STAYS }?.from ?: old, now)
        }
    }

    /** Whether something still has its own color, so that the card has to be drawn again. */
    fun busy(now: Long) = changes.values.any { now - it.at < STAYS + FADES }

    /** The points that [stat] won or lost, while they show, or 0. */
    fun points(stat: ChaoStat, now: Long): Int {
        val change = changes[stat]?.takeIf { now - it.at < STAYS + FADES } ?: return 0
        return chao!!.stats.getValue(stat).points - change.from.points
    }

    /** Ten squares for the way to the next level, from [left] to [right], with [color] for what the chao has. */
    fun squares(c: Canvas, paint: Paint, stat: ChaoStat, now: Long, left: Float, right: Float, y: Float, half: Float, gap: Float, color: Int) {
        val value = chao?.stats?.get(stat) ?: return
        val change = changes[stat]?.takeIf { now - it.at < STAYS + FADES }
        val has = value.progress.toFloat()
        // Where it was, on this level's squares.
        val was = if (change == null) has else (total(change.from) - value.level * 100f).coerceIn(0f, 100f)
        val fade = if (change == null) 1f else ((now - change.at - STAYS) / FADES.toFloat()).coerceIn(0f, 1f)
        val part = (right - left + gap) / 10
        fun fill(from: Float, to: Float, with: Int) {
            paint.color = with
            for (n in 0 until 10) {
                val a = (from / 10 - n).coerceIn(0f, 1f)
                val b = (to / 10 - n).coerceIn(0f, 1f)
                val x = left + n * part
                if (b > a) c.drawRect(x + a * (part - gap), y - half, x + b * (part - gap), y + half, paint)
            }
        }
        fill(0f, 100f, Ui.card)
        fill(0f, minOf(was, has), color)
        if (has > was) fill(was, has, Ui.mix(MORE, color, fade)) else fill(has, was, Ui.mix(LESS, Ui.card, fade))
    }

    companion object {
        const val STAYS = 1600L
        const val FADES = 700L
        val MORE = Color.rgb(70, 225, 95)
        val LESS = Color.rgb(165, 20, 30)
        /** The same red for letters, which need more light. */
        val LESS_TEXT = Color.rgb(235, 80, 80)
        private fun total(v: StatValue) = v.level * 100 + v.progress

        /** The words for a change of [points]. */
        fun says(points: Int) = if (points > 0) "+$points" else "\u2212${-points}"
    }
}
