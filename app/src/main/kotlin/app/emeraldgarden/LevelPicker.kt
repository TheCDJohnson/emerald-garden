package app.emeraldgarden

import kotlin.random.Random

/** Chooses what to play. The very first playthrough always begins with the profile's first act, and every level after it is random. */
object LevelPicker {
    /**
     * A random act that is none of the last [apart] in [recent], which has the latest last, and none of [skipped], the
     * ones the player just turned down. If that leaves nothing, only the last of [skipped] stays out, and then the
     * oldest of [recent] come back first.
     */
    fun next(profile: Profile, firstLevelDone: Boolean, recent: List<String>, apart: Int, skipped: List<String> = emptyList(), random: Random = Random): Act {
        if (!firstLevelDone) return profile.firstAct
        val played = recent.takeLast(apart)
        val without = listOf(played + skipped) + (0..played.size).map { played.drop(it) + skipped.takeLast(1) }
        return without.map { out -> profile.acts.filter { it.random && it.key !in out } }.first { it.isNotEmpty() }.random(random)
    }
}
