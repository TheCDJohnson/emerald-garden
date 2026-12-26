package app.emeraldgarden.haul

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** Marks that change whenever the game writes its garden save or its main save. */
data class CardMark(val garden: String, val main: String)

/**
 * What the app must not forget: items and rings on their way to the garden, and what checkpoints kept in acts not finished yet.
 *
 * Items and rings leave the journal only after SA2B has saved them. Each change is on the disk before the call
 * returns, and a crash leaves either the old file or the new one.
 */
class Journal(private val file: File) {
    private data class State(
        val pending: List<Item> = emptyList(), val rings: Int = 0, val attempts: Map<String, Snapshot> = emptyMap(),
        val visit: Visit? = null, val lastCleared: String? = null,
    )
    private class Visit(val count: Int, val rings: Int, val card: CardMark)

    /** Items waiting for the garden, oldest first. */
    val pending: List<Item> get() = read().pending
    /** Rings waiting to join the total in SA2B, which its black market takes as money. */
    val rings: Int get() = read().rings
    /** A garden visit began and nobody noted how it ended. */
    val visiting: Boolean get() = read().visit != null

    /** The act cleared last, or null when nobody has cleared one yet. */
    val lastCleared: String? get() = read().lastCleared

    /** What checkpoints kept the last time this act was left unfinished. */
    fun attempt(act: String): Snapshot = read().attempts[act] ?: Snapshot.EMPTY

    fun saveAttempt(act: String, snapshot: Snapshot) = change { it.copy(attempts = it.attempts + (act to snapshot)) }

    fun actCleared(act: String, items: List<Item>, rings: Int) =
        change { it.copy(pending = it.pending + items, rings = it.rings + rings, attempts = it.attempts - act, lastCleared = act) }

    /** The game is about to get the [count] oldest items and [rings] rings. [card] describes the memory card as it is now. */
    fun visitStarted(count: Int, rings: Int, card: CardMark) =
        change { it.copy(visit = Visit(minOf(count, it.pending.size), minOf(rings, it.rings), card)) }

    /**
     * The visit is over. The game keeps items and rings in two saves and writes them one after the other. Each was
     * delivered if its save has changed since the handover, except for the [left] newest items, which Sonic still
     * carried. After a crash, call this before the next visit.
     */
    fun visitEnded(card: CardMark, left: Int = 0) {
        val visit = read().visit ?: return
        val items = if (card.garden != visit.card.garden) (visit.count - left).coerceAtLeast(0) else 0
        val rings = if (card.main != visit.card.main) visit.rings else 0
        change { it.copy(pending = it.pending.drop(items), rings = it.rings - rings, visit = null) }
    }

    private fun read(): State {
        if (!file.exists()) return State()
        val root = JSONObject(file.readText())
        val attempts = root.getJSONObject("attempts")
        return State(
            root.getJSONArray("pending").strings().map(Item::parse),
            // The rings are missing in a journal from version 0.5 or older.
            root.optInt("rings"),
            attempts.keys().asSequence().toList().associateWith { Snapshot.fromJson(attempts.getJSONObject(it)) },
            root.optJSONObject("visit")?.let { Visit(it.getInt("count"), it.optInt("rings"), CardMark(it.getString("card"), it.optString("mainCard"))) },
            root.optString("lastCleared").ifEmpty { null },
        )
    }

    @Synchronized private fun change(edit: (State) -> State) {
        val s = edit(read())
        val root = JSONObject()
            .put("pending", JSONArray(s.pending.map(Item::toString)))
            .put("rings", s.rings)
            .put("attempts", JSONObject(s.attempts.mapValues { it.value.toJson() }))
        s.visit?.let { root.put("visit", JSONObject().put("count", it.count).put("rings", it.rings).put("card", it.card.garden).put("mainCard", it.card.main)) }
        s.lastCleared?.let { root.put("lastCleared", it) }
        val fresh = File(file.path + ".new")
        FileOutputStream(fresh).use { it.write(root.toString().toByteArray()); it.fd.sync() }
        check(fresh.renameTo(file)) { "Could not save the journal." }
    }
}
