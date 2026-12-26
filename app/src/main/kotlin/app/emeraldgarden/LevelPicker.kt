package app.emeraldgarden

import kotlin.random.Random

/** Chooses what to play. The very first playthrough always begins with the profile's first act, and every level after it is random. */
object LevelPicker {
    fun next(profile: Profile, firstLevelDone: Boolean, last: String?, random: Random = Random): Act =
        if (!firstLevelDone) profile.firstAct else profile.acts.filter { it.key != last }.random(random)
}
