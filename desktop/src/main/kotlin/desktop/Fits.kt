package desktop

import android.content.Context
import app.emeraldgarden.App
import app.emeraldgarden.Disc
import app.emeraldgarden.GardenActivity
import app.emeraldgarden.GardenProfile
import app.emeraldgarden.Part
import app.emeraldgarden.SaveFile
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Whether the app can use a file, by what is in it. The same rules as when the player has chosen it. */
internal object Fits {
    private val seen = HashMap<String, Boolean>()
    private var disc: String? = null

    /** On a thread of its own: this reads the file. */
    @Synchronized fun fits(c: Context, file: File, part: Part?): Boolean {
        // Only in the cloud so far. Looking would fetch all of it, so the player decides.
        if (away(file)) return true
        return seen.getOrPut("$part ${file.length()} ${file.lastModified()} ${file.path}") {
            try {
                when (part) {
                    Part.GAMES -> App.knows(c, file)
                    Part.DISC -> file.inputStream().buffered().use { Disc.problem(it, file.name, id(c)) } == null
                    Part.SAVE -> file.length() <= SaveFile.MAX_SIZE && SaveFile.problem(listOf(SaveFile(file.name, file.readBytes())), id(c)) == null
                    Part.BACKUP -> java.util.zip.ZipFile(file).use { it.getEntry(app.emeraldgarden.Backup.ABOUT) != null }
                    null -> true
                }
            } catch (_: IOException) { false }
        }
    }

    private fun id(c: Context) = disc ?: GardenProfile(App.asset(c.assets, GardenActivity.PROFILE)).discId.also { disc = it }

    /** Windows marks files that a cloud drive has not fetched: offline, or to be fetched when somebody reads them. */
    private fun away(file: File) = try { (Files.getAttribute(file.toPath(), "dos:attributes") as Int) and 0x401000 != 0 } catch (_: Exception) { false }
}
