package app.emeraldgarden

import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.SpecialItems
import kotlin.math.pow
import kotlin.random.Random

/**
 * The spinning of the special item machine. The prize is already in the journal, so this only shows it: the reel runs
 * past [strip] and stops on its last item. Times are in milliseconds, from any one clock.
 */
class Reel(val prize: Item, val rarity: String?, others: List<Item>, private val start: Long) {
    val strip: List<Item> = others + prize

    /** The place on the strip that is in the middle of the window. */
    fun position(now: Long): Float {
        val t = ((now - start).toFloat() / SPIN_MS).coerceIn(0f, 1f)
        return (strip.size - 1) * (1 - (1 - t).pow(3))
    }
    fun done(now: Long) = now - start >= SPIN_MS
    /** 0 to 1 in the short time after the stop, for a flash. */
    fun afterglow(now: Long) = ((now - start - SPIN_MS).toFloat() / GLOW_MS).coerceIn(0f, 1f)

    companion object {
        const val SPIN_MS = 3500L
        const val GLOW_MS = 600L
        private const val PASSING = 30

        fun of(prize: Item, items: SpecialItems, start: Long, random: Random = Random): Reel {
            val passing = ArrayList<Item>()
            // Every kind passes by about equally often, whatever its chance, and never the same thing twice in a row.
            val kinds = items.all.groupBy { it.type }.values.toList()
            while (passing.size < PASSING) {
                val next = kinds.random(random).random(random)
                if (next != passing.lastOrNull() && (passing.size < PASSING - 1 || next != prize)) passing += next
            }
            return Reel(prize, items.rarity(prize), passing, start)
        }
    }
}
