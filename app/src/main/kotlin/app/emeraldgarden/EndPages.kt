package app.emeraldgarden

import android.content.Context
import app.emeraldgarden.haul.Journal

/** The pages after a level, which the 2D games and the stages of SA2B share. */
object EndPages {
    /** [last] is the game when this was the last of its levels for a player who takes them in order. */
    fun cleared(c: Context, act: Act, count: Int, rings: Int, emblem: Boolean, journal: Journal, reel: Reel, last: String?, garden: () -> Unit, next: () -> Unit, home: () -> Unit): EndPage {
        val waiting = journal.pending.size
        val allRings = journal.rings
        val onward = (if (last != null) "Start over" else "Next level") to next
        val found = "You got " + listOfNotNull(App.haul(count, rings).ifEmpty { null }, if (emblem) "an emblem for clearing it" else null).joinToString(", and ").ifEmpty { "nothing this time" } + "." +
            (if (last != null) " That was the last level of $last!" else "") + if (act.boss) " After a boss, eggs come up more often." else ""
        return if (App.disc(c) == null)
            EndPage("${act.name} cleared", "$found To take it all to the garden, add your SA2B disc on the home screen. Everything waits for you.", listOf(onward, "Home screen" to home), reel = reel)
        else EndPage("${act.name} cleared", found + if (waiting > count || allRings > rings) " With the levels before: ${App.haul(waiting, allRings)}." else "",
            listOf("Go to the Chao Garden" to garden, onward, "Home screen" to home), countdown = true, reel = reel)
    }

    fun over(s: LevelStatus, choices: List<Pair<String, () -> Unit>>) =
        EndPage("Game over", if (s.slots.isEmpty()) "No items were safe." else "The items from your last checkpoint are safe for your next try at this act.", choices)
}
