package app.emeraldgarden.haul

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * What the app must not forget: items on their way to the garden, and what checkpoints kept in acts not finished yet.
 *
 * Items leave the journal only after SA2B has saved a garden that holds them. Each change is on the disk before the call
 * returns, and a crash leaves either the old file or the new one.
 */
class Journal(private val file: File) {
    private class State(val pending: List<Item>, val attempts: Map<String, Snapshot>, val visit: Visit?, val lastCleared: String?)
    private class Visit(val count: Int, val card: String)

    /** Items waiting for the garden, oldest first. */
    val pending: List<Item> get() = read().pending
    /** A garden visit began and nobody noted how it ended. */
    val visiting: Boolean get() = read().visit != null

    /** The act cleared last, or null when nobody has cleared one yet. */
    val lastCleared: String? get() = read().lastCleared

    /** What checkpoints kept the last time this act was left unfinished. */
    fun attempt(act: String): Snapshot = read().attempts[act] ?: Snapshot.EMPTY

    fun saveAttempt(act: String, snapshot: Snapshot) = change { State(it.pending, it.attempts + (act to snapshot), it.visit, it.lastCleared) }

    fun actCleared(act: String, items: List<Item>) = change { State(it.pending + items, it.attempts - act, it.visit, act) }

    /** Sonic is about to get the [count] oldest items. [card] describes the memory card as it is now. */
    fun visitStarted(count: Int, card: String) = change { State(it.pending, it.attempts, Visit(minOf(count, it.pending.size), card), it.lastCleared) }

    /**
     * The visit is over. The items were delivered if the memory card has changed since they were handed over, except for
     * the [left] newest ones, which Sonic still carried. After a crash, call this before the next visit.
     */
    fun visitEnded(card: String, left: Int = 0) {
        val visit = read().visit ?: return
        val delivered = if (card != visit.card) (visit.count - left).coerceAtLeast(0) else 0
        change { State(it.pending.drop(delivered), it.attempts, null, it.lastCleared) }
    }

    private fun read(): State {
        if (!file.exists()) return State(emptyList(), emptyMap(), null, null)
        val root = JSONObject(file.readText())
        val attempts = root.getJSONObject("attempts")
        return State(
            root.getJSONArray("pending").strings().map(Item::parse),
            attempts.keys().asSequence().toList().associateWith { Snapshot.fromJson(attempts.getJSONObject(it)) },
            root.optJSONObject("visit")?.let { Visit(it.getInt("count"), it.getString("card")) },
            root.optString("lastCleared").ifEmpty { null },
        )
    }

    @Synchronized private fun change(edit: (State) -> State) {
        val s = edit(read())
        val root = JSONObject()
            .put("pending", JSONArray(s.pending.map(Item::toString)))
            .put("attempts", JSONObject(s.attempts.mapValues { it.value.toJson() }))
        s.visit?.let { root.put("visit", JSONObject().put("count", it.count).put("card", it.card)) }
        s.lastCleared?.let { root.put("lastCleared", it) }
        val fresh = File(file.path + ".new")
        FileOutputStream(fresh).use { it.write(root.toString().toByteArray()); it.fd.sync() }
        check(fresh.renameTo(file)) { "Could not save the journal." }
    }
}
