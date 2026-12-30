package app.emeraldgarden

import android.content.Context
import android.content.SharedPreferences
import app.emeraldgarden.haul.Journal
import app.emeraldgarden.haul.moveTo
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONException
import org.json.JSONObject

/**
 * Everything the player made, in one ZIP file: their progress, the saves of both gardens and the settings. It brings them to another
 * device, or to a copy of the app with another id, which Android treats as another app.
 *
 * It holds no game: neither the Sonic games nor the disc, only the note that they have to be added again.
 */
class Backup private constructor(private val files: Map<String, ByteArray>) {
    private val card get() = files.filterKeys { it.startsWith(CARD) }.mapKeys { it.key.removePrefix(CARD) }
    private val journal get() = files.getValue(JOURNAL)

    /** Puts it in place of what the app has. That moves aside and stays on the device. */
    fun restore(c: Context) {
        val settings = SETTINGS.associateWith { name -> files["$PREFS$name.json"]?.let { JSONObject(String(it)) } }
        if (card.isNotEmpty()) GardenFiles(c).replaceCard(card)
        files[TinyCartridge.SAVE]?.let { bytes ->
            val at = TinyCartridge.save(c)
            if (at.exists()) at.copyTo(File(c.filesDir, "tiny-garden-before-restore.sav"), overwrite = true)
            val whole = File(c.filesDir, "${TinyCartridge.SAVE}.restored")
            FileOutputStream(whole).use { it.write(bytes); it.fd.sync() }
            check(whole.moveTo(at)) { "Could not store the tiny garden." }
        }
        val now = File(c.filesDir, JOURNAL)
        if (now.exists()) now.copyTo(File(c.filesDir, "journal-before-restore.json"), overwrite = true)
        val fresh = File(c.filesDir, "$JOURNAL.restored")
        FileOutputStream(fresh).use { it.write(journal); it.fd.sync() }
        check(fresh.moveTo(now)) { "Could not store the progress." }
        settings.forEach { (name, json) -> if (json != null) put(prefs(c, name), json) }
    }

    private fun put(prefs: SharedPreferences, json: JSONObject) = prefs.edit().apply {
        for (key in json.keys()) if (key !in HERE_ONLY) {
            // The type stands in front of the value, because JSON would mix up the kinds of numbers.
            val (type, value) = json.getString(key).let { it.substringBefore(':') to it.substringAfter(':') }
            when (type) {
                "b" -> putBoolean(key, value.toBoolean())
                "i" -> putInt(key, value.toInt())
                "l" -> putLong(key, value.toLong())
                "f" -> putFloat(key, value.toFloat())
                "s" -> putString(key, value)
            }
        }
    }.commit().let { check(it) { "Could not store the settings." } }

    fun write(to: OutputStream) = ZipOutputStream(to).use { zip ->
        files.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
    }

    override fun equals(other: Any?) = other is Backup && files.keys == other.files.keys && files.all { (name, bytes) -> bytes.contentEquals(other.files[name]) }
    override fun hashCode() = files.keys.hashCode()

    companion object {
        private const val ABOUT = "emerald-garden.json"
        private const val JOURNAL = "journal.json"
        private const val CARD = "card/"
        private const val PREFS = "settings/"
        private const val FORMAT = 1
        private val SETTINGS = listOf("setup", "game", "garden")
        /** Android lets only this copy of the app read the disc the player chose. */
        private val HERE_ONLY = setOf("disc", "discName")
        private val CARD_FILE = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]{0,80}\\.(gci|raw)")
        private const val MOST = 80 shl 20
        private const val WRONG = "This is not a backup from Emerald Garden."

        private fun prefs(c: Context, name: String) = if (name == "setup") App.prefs(c) else c.getSharedPreferences(name, Context.MODE_PRIVATE)

        /** What the app has now. No level or garden visit may be running. */
        fun of(c: Context, version: String): Backup {
            val files = LinkedHashMap<String, ByteArray>()
            files[ABOUT] = JSONObject().put("format", FORMAT).put("app", version).toString().toByteArray()
            files[JOURNAL] = File(c.filesDir, JOURNAL).takeIf { it.exists() }?.readBytes() ?: """{"pending":[],"attempts":{}}""".toByteArray()
            GardenFiles(c).cardFiles().forEach { files[CARD + it.name] = it.readBytes() }
            TinyCartridge.save(c).takeIf { it.length() > 0 }?.let { files[TinyCartridge.SAVE] = it.readBytes() }
            for (name in SETTINGS) files["$PREFS$name.json"] = JSONObject().apply {
                prefs(c, name).all.forEach { (key, value) ->
                    if (key in HERE_ONLY) return@forEach
                    val type = when (value) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"; else -> return@forEach }
                    put(key, "$type:$value")
                }
            }.toString().toByteArray()
            return Backup(files)
        }

        /** Reads and checks all of it before anything changes. Throws [IllegalArgumentException] with a reason. [scratch] is a folder for a moment. */
        fun read(from: InputStream, scratch: File): Backup {
            val files = LinkedHashMap<String, ByteArray>()
            var size = 0
            try {
                ZipInputStream(from).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val name = entry.name
                        val known = name == ABOUT || name == JOURNAL || name == TinyCartridge.SAVE || SETTINGS.any { name == "$PREFS$it.json" } || (name.startsWith(CARD) && CARD_FILE.matches(name.removePrefix(CARD)))
                        val out = ByteArrayOutputStream()
                        val chunk = ByteArray(65536)
                        while (true) {
                            val n = zip.read(chunk)
                            if (n < 0) break
                            size += n
                            require(size <= MOST) { WRONG }
                            if (known) out.write(chunk, 0, n)
                        }
                        if (known) files[name] = out.toByteArray()
                    }
                }
                val about = JSONObject(String(requireNotNull(files[ABOUT]) { WRONG }))
                require(about.getInt("format") <= FORMAT) { "This backup is from a newer version of the app. Update the app first." }
                SETTINGS.forEach { name -> files["$PREFS$name.json"]?.let { JSONObject(String(it)) } }
                val journal = File(scratch, "journal-check.json")
                try {
                    journal.writeBytes(requireNotNull(files[JOURNAL]) { WRONG })
                    Journal(journal).pending
                } finally { journal.delete() }
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: Exception) {
                if (e is JSONException || e is java.io.IOException) throw IllegalArgumentException(if (files.containsKey(ABOUT)) "This backup is damaged." else WRONG)
                throw e
            }
            return Backup(files)
        }
    }
}
