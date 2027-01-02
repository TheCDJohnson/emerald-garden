package app.emeraldgarden

import android.content.Context
import app.emeraldgarden.haul.moveTo
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONObject

/**
 * A level left in the middle, for a player who takes the levels of a game in order. One per game. [said] is what the app
 * knows about the level, and [state] is the state of the core.
 */
class Kept(val said: JSONObject, val state: ByteArray) {
    /** The key of the act. */
    val act: String = said.getString("act")
    /** What the core ran with. A state does not fit any other. */
    val wide get() = said.getBoolean("wide")
    val fast get() = said.getBoolean("fast")

    fun write(c: Context, game: String) {
        val file = file(c, game)
        val fresh = File(file.path + ".new")
        FileOutputStream(fresh).use { out ->
            val zip = GZIPOutputStream(out, 1 shl 16)
            DataOutputStream(zip).run { val text = said.toString().toByteArray(); writeInt(text.size); write(text); write(state); flush() }
            zip.finish()
            out.fd.sync()
        }
        check(fresh.moveTo(file)) { "Could not save the level." }
    }

    companion object {
        /** Goes up when a state of an older version of the app does not fit any more: another core, or other changes to a game. */
        const val VERSION = 1

        /** Android removes it with the app. It has parts of the game in it, so it is never in a backup. */
        private fun file(c: Context, game: String) = File(c.noBackupFilesDir, "level-$game.state")

        /** Null when there is none that fits [game]. */
        fun read(c: Context, game: Game): Kept? = runCatching {
            open(c, game).use { Kept(said(it), it.readBytes()) }.takeIf { fits(c, it.said, game) }
        }.getOrNull()

        /** What is known about the level, without the state. */
        fun peek(c: Context, game: Game): JSONObject? = runCatching {
            open(c, game).use(::said).takeIf { fits(c, it, game) }
        }.getOrNull()

        fun drop(c: Context, game: String) { file(c, game).delete(); console(c, game).delete() }

        /** The state of a game that Dolphin plays, in a file of its own. */
        fun console(c: Context, game: String) = File(c.noBackupFilesDir, "level-$game.console")

        private fun open(c: Context, game: Game) = DataInputStream(GZIPInputStream(file(c, game.profile.game).inputStream().buffered()))
        private fun said(from: DataInputStream) = JSONObject(String(ByteArray(from.readInt()).also(from::readFully)))
        private fun fits(c: Context, said: JSONObject, game: Game) = said.getInt("version") == VERSION && said.getString("profile") == game.profile.id && said.getInt("size") == game.rom.bytes.size &&
            game.profile.acts.any { it.key == said.getString("act") } && (!game.profile.onSa2b || console(c, game.profile.game).exists() && said.getString("stamp") == App.stageStamp(c, said.getBoolean("wide")))
    }
}
