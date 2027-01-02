package app.emeraldgarden

import app.emeraldgarden.haul.HaulConfig
import app.emeraldgarden.haul.Journal
import kotlin.random.Random

/**
 * Chooses what to play, from the acts of all games the player added. The very first playthrough always begins with a fixed
 * act. After that it is a knockout: a random act that is still on the list, and clearing it takes it off. Once the list is
 * empty all acts are back.
 */
object LevelPicker {
    /** The acts still to do, when the ones in [done] are off the list. */
    fun left(acts: List<Act>, done: Set<String>): List<Act> = acts.filter { it.random && it.key !in done }

    /** The next level for somebody who takes what comes. When they have done them all, the list starts over. */
    fun choose(pool: List<Act>, games: List<Game>, journal: Journal, config: HaulConfig, skipped: List<String>): Act {
        if (left(pool, journal.knockedOut).isEmpty()) journal.newRound(pool.map { it.key })
        return next(pool, games.first().profile.firstAct, journal.lastCleared != null, journal.knockedOut, journal.recent, config.levelsBeforeRepeat, skipped)
    }

    /**
     * A random act that is not in [done]. Among those it is none of the last [apart] in [recent], which has the latest
     * last, and none of [skipped], the ones the player just turned down. If that leaves nothing, only the last of
     * [skipped] stays out, and then the oldest of [recent] come back first, and at the very end the last of [skipped] too.
     */
    fun next(acts: List<Act>, first: Act, firstLevelDone: Boolean, done: Set<String>, recent: List<String>, apart: Int, skipped: List<String> = emptyList(), random: Random = Random): Act {
        if (!firstLevelDone) return first
        val list = left(acts, done).ifEmpty { left(acts, emptySet()) }
        val played = recent.takeLast(apart)
        val without = listOf(played + skipped) + (0..played.size).map { played.drop(it) + skipped.takeLast(1) } + listOf(emptyList())
        return without.map { out -> list.filter { it.key !in out } }.first { it.isNotEmpty() }.random(random)
    }
}
