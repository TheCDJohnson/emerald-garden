package app.emeraldgarden.haul

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** Marks that change whenever the game writes its garden save or its main save. */
data class CardMark(val garden: String, val main: String)

/**
 * What the app must not forget: items and rings on their way to the garden, the emblems, and what checkpoints kept in
 * acts not finished yet.
 *
 * Items and rings leave the journal only after SA2B has saved them. Each change is on the disk before the call
 * returns, and a crash leaves either the old file or the new one.
 */
class Journal(private val file: File, private val maxRings: Int = 99_999, private val maxEmblems: Int = 250) {
    private data class State(
        val pending: List<Item> = emptyList(), val rings: Int = 0, val attempts: Map<String, Snapshot> = emptyMap(),
        val visit: Visit? = null, val lastCleared: String? = null, val special: List<Item> = emptyList(), val emblems: Int = 0,
        val bank: Int = 0, val recent: List<String> = emptyList(), val cleared: Set<String> = emptySet(),
        val knockedOut: Set<String> = emptySet(), val tinyJoined: Boolean = false,
    )
    private class Visit(val count: Int, val rings: Int, val card: CardMark, val special: List<Item>, val back: List<Item> = emptyList())

    /** Items waiting for the garden, oldest first. */
    val pending: List<Item> get() = read().pending
    /**
     * Rings waiting to join the total in SA2B, which its black market takes as money. Below 0 when the player spent some of
     * that total in the tiny garden. The next visit takes them out.
     */
    val rings: Int get() = read().rings
    /** All rings the player can spend, anywhere: SA2B's total when its save was last written, and those still waiting. */
    val ringTotal: Int get() = read().let { (it.bank + it.rings).coerceIn(0, maxRings) }
    /** Whether the rings that were in the tiny garden before the app shared them are part of the total. */
    val tinyJoined: Boolean get() = read().tinyJoined
    /** Fruit, seeds, hats and eggs waiting for the garden, oldest first. */
    val special: List<Item> get() = read().special
    /** How many emblems the player has. They stay in the app. */
    val emblems: Int get() = read().emblems
    /** A garden visit began and nobody noted how it ended. */
    val visiting: Boolean get() = read().visit != null

    /** The act cleared last, or null when nobody has cleared one yet. */
    val lastCleared: String? get() = read().lastCleared

    /** Every act cleared at least once. */
    val cleared: Set<String> get() = read().cleared

    /** The acts cleared since the random list last began anew. */
    val knockedOut: Set<String> get() = read().knockedOut
    /** Puts [acts] back on the random list. */
    fun newRound(acts: Collection<String>) = change { it.copy(knockedOut = it.knockedOut - acts.toSet()) }

    /** The acts played, the latest last, each once. */
    val recent: List<String> get() = read().recent

    fun levelStarted(act: String) = change { it.copy(recent = (it.recent - act + act).takeLast(RECENT)) }
    /** The player did not want [act] and hardly played it, so it does not count. */
    fun levelSkipped(act: String) = change { it.copy(recent = it.recent - act) }

    /** What checkpoints kept the last time this act was left unfinished. */
    fun attempt(act: String): Snapshot = read().attempts[act] ?: Snapshot.EMPTY

    fun saveAttempt(act: String, snapshot: Snapshot) = change { it.copy(attempts = it.attempts + (act to snapshot)) }

    /** Every cleared act gives an emblem. [won] is what the machine gave. */
    fun actCleared(act: String, items: List<Item>, rings: Int, won: Item? = null) = change {
        it.copy(
            pending = it.pending + items, rings = minOf(maxRings, it.rings + rings), attempts = it.attempts - act, lastCleared = act, cleared = it.cleared + act,
            knockedOut = it.knockedOut + act,
            special = it.special + listOfNotNull(won), emblems = minOf(maxEmblems, it.emblems + 1),
        )
    }

    /**
     * The player won or, below 0, spent [change] rings in the tiny garden. The first call brings the ones that were there before.
     * During a visit SA2B gets them right away, so they count as handed over like the others.
     */
    fun tinyRings(change: Int) = change {
        val visit = it.visit
        if (visit != null) it.copy(rings = it.rings + change, tinyJoined = true, visit = Visit(visit.count, visit.rings + change, visit.card, visit.special, visit.back))
        else it.copy(rings = ((it.bank + it.rings).coerceIn(0, maxRings) + change).coerceIn(0, maxRings) - it.bank, tinyJoined = true)
    }

    /** A visit begins, and the game is about to get [rings] rings. [card] describes the memory card as it is now. */
    fun ringsHandedOver(rings: Int, card: CardMark) = change { it.copy(visit = Visit(0, minOf(rings, it.rings), card, emptyList())) }

    /**
     * Later in the visit the game is about to get the [count] oldest items and these [special] items. The game may have
     * saved the garden since the rings, for example for a chao left at the kindergarten. That save does not hold the
     * items, so they go by the garden save in [card], as it is now, and the rings still by the main save from before.
     * The items [back] were on the garden floor and made room. They wait again once the game has saved the garden without them.
     */
    fun itemsHandedOver(count: Int, card: CardMark, special: List<Item> = emptyList(), back: List<Item> = emptyList()) = change {
        val before = it.visit
        it.copy(visit = Visit(minOf(count, it.pending.size), before?.rings ?: 0, CardMark(card.garden, (before?.card ?: card).main), special, back))
    }

    /**
     * The visit is over. The game keeps items and rings in two saves and writes them one after the other. Each was
     * delivered if its save has changed since the handover, except for the [left] newest items, which Sonic still
     * carried. Special items the game has not dropped yet are in its own save, so they count as delivered too. After a
     * crash, call this before the next visit. [total] is the game's ring total, when it is known.
     */
    fun visitEnded(card: CardMark, left: Int = 0, total: Int? = null) {
        val visit = read().visit ?: return
        val gardenSaved = card.garden != visit.card.garden
        val items = if (gardenSaved) (visit.count - left).coerceAtLeast(0) else 0
        val mainSaved = card.main != visit.card.main
        val rings = if (mainSaved) visit.rings else 0
        change {
            val special = it.special.toMutableList()
            if (gardenSaved) visit.special.forEach(special::remove)
            it.copy(pending = it.pending.drop(items) + if (gardenSaved) visit.back else emptyList(), rings = it.rings - rings, special = special, visit = null,
                bank = (if (mainSaved && total != null) total else it.bank + rings).coerceIn(0, maxRings))
        }
    }

    private fun read(): State {
        if (!file.exists()) return State()
        val root = JSONObject(file.readText())
        val attempts = root.getJSONObject("attempts")
        // Missing in a journal from version 0.14 or older. It knew only the last act cleared and which ones were played, so give those the benefit of the doubt.
        val cleared = root.optJSONArray("cleared")?.strings()?.toSet() ?: root.optString("lastCleared").ifEmpty { null }
            ?.let { last -> root.optJSONArray("recent")?.strings().orEmpty().filter { !attempts.has(it) }.toSet() + last }.orEmpty()
        return State(
            root.getJSONArray("pending").strings().map(Item::parse),
            // The rings are missing in a journal from version 0.5 or older.
            root.optInt("rings"),
            attempts.keys().asSequence().toList().associateWith { Snapshot.fromJson(attempts.getJSONObject(it)) },
            root.optJSONObject("visit")?.let { Visit(it.getInt("count"), it.optInt("rings"), CardMark(it.getString("card"), it.optString("mainCard")), it.items("special"), it.items("back")) },
            root.optString("lastCleared").ifEmpty { null },
            // These two are missing in a journal from version 0.6 or older.
            root.items("special"), root.optInt("emblems"),
            // These two are missing in a journal from version 0.8 or older.
            root.optInt("bank"),
            root.optJSONArray("recent")?.strings() ?: listOfNotNull(root.optString("lastCleared").ifEmpty { null }),
            cleared,
            // Missing in a journal from version 0.18 or older. What was cleared by then is off the list already.
            root.optJSONArray("knockedOut")?.strings()?.toSet() ?: cleared,
            // Missing in a journal from version 0.81 or older.
            root.optBoolean("tinyJoined"),
        )
    }

    private fun JSONObject.items(key: String) = optJSONArray(key)?.strings().orEmpty().map(Item::parse)

    @Synchronized private fun change(edit: (State) -> State) {
        val s = edit(read())
        val root = JSONObject()
            .put("pending", JSONArray(s.pending.map(Item::toString)))
            .put("rings", s.rings)
            .put("special", JSONArray(s.special.map(Item::toString)))
            .put("emblems", s.emblems)
            .put("bank", s.bank)
            .put("tinyJoined", s.tinyJoined)
            .put("recent", JSONArray(s.recent))
            .put("cleared", JSONArray(s.cleared.toList()))
            .put("knockedOut", JSONArray(s.knockedOut.toList()))
            .put("attempts", JSONObject(s.attempts.mapValues { it.value.toJson() }))
        s.visit?.let { root.put("visit", JSONObject().put("count", it.count).put("rings", it.rings).put("card", it.card.garden).put("mainCard", it.card.main)
            .put("special", JSONArray(it.special.map(Item::toString))).put("back", JSONArray(it.back.map(Item::toString)))) }
        s.lastCleared?.let { root.put("lastCleared", it) }
        val fresh = File(file.path + ".new")
        FileOutputStream(fresh).use { it.write(root.toString().toByteArray()); it.fd.sync() }
        check(fresh.moveTo(file)) { "Could not save the journal." }
    }

    private companion object {
        /** More than is needed to keep levels from coming back, so a skipped one leaves enough of the others. */
        const val RECENT = 30
    }
}
