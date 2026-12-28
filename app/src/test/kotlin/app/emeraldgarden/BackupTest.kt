package app.emeraldgarden

import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the player made comes back from a backup, and a wrong file changes nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val scratch get() = app.cacheDir
    private val save = ByteArray(SaveFile.GCI_HEADER + SaveFile.BLOCK) { (it * 7).toByte() }
    private val name = "8P-GSNE-SONIC2B__ALF.gci"

    private fun fill() {
        App.journal(app).actCleared("sonic1:0:0", listOf(Item(ItemType.ANIMAL, "rabbit")), 152, Item(ItemType.FRUIT, "heart fruit"))
        GardenFiles(app).replaceCard(mapOf(name to save))
        App.prefs(app).edit().putString("disc", "content://disc").putString("discName", "game.rvz").putString("rate", "120").putBoolean("wide", false).commit()
        app.getSharedPreferences("garden", 0).edit().putInt("a", 3).putLong("b", 4L).putFloat("c", 0.1f).putString("d", "x:y").commit()
    }

    private fun wipe() {
        File(app.filesDir, "journal.json").delete()
        File(app.filesDir, "garden").deleteRecursively()
        for (p in listOf("setup", "garden", "game")) app.getSharedPreferences(p, 0).edit().clear().commit()
    }

    private fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { z -> files.forEach { (n, s) -> z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() } } }.toByteArray()
    private fun said(b: ByteArray) = assertThrows(IllegalArgumentException::class.java) { Backup.read(b.inputStream(), scratch) }.message!!

    @Test fun bringsEverythingBackButTheGames() {
        fill()
        File(app.noBackupFilesDir, "game-sonic1.md").writeText("a game")
        val made = Backup.of(app, "0.37")
        val bytes = ByteArrayOutputStream().also(made::write).toByteArray()
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("game-sonic1"))
        val mark = GardenFiles(app).mark()
        wipe()
        assertEquals(0, App.journal(app).emblems)
        val read = Backup.read(bytes.inputStream(), scratch)
        assertEquals(made, read)
        read.restore(app)
        val journal = App.journal(app)
        assertEquals(listOf("rabbit"), journal.pending.map { it.name })
        assertEquals(listOf(152, 1, 1), listOf(journal.rings, journal.emblems, journal.special.size))
        assertEquals(setOf("sonic1:0:0"), journal.cleared)
        assertEquals(mark, GardenFiles(app).mark())
        assertArrayEquals(save, GardenFiles(app).cardFiles().single().readBytes())
        assertEquals("120", App.rate(app))
        assertEquals(false, App.wide(app))
        assertNull("only the old app may read the disc", App.disc(app))
        assertEquals(mapOf("a" to 3, "b" to 4L, "c" to 0.1f, "d" to "x:y"), app.getSharedPreferences("garden", 0).all)
    }

    @Test fun keepsWhatItReplaces() {
        fill()
        val made = Backup.of(app, "0.37")
        App.journal(app).actCleared("sonic1:0:1", emptyList(), 10, null)
        GardenFiles(app).replaceCard(mapOf(name to save.reversedArray()))
        made.restore(app)
        assertEquals(1, App.journal(app).emblems)
        assertEquals("the disc chosen here stays", "content://disc", App.disc(app).toString())
        assertTrue(File(app.filesDir, "journal-before-restore.json").readText().contains("sonic1:0:1"))
        assertTrue(File(app.filesDir, "garden").listFiles()!!.any { it.name.startsWith("card-") && File(it, name).readBytes().contentEquals(save.reversedArray()) })
    }

    @Test fun backsUpAnEmptyApp() {
        val bytes = ByteArrayOutputStream().also(Backup.of(app, "0.37")::write).toByteArray()
        fill()
        Backup.read(bytes.inputStream(), scratch).restore(app)
        assertEquals(0, App.journal(app).emblems)
        assertEquals("a backup without chao takes none away", 1, GardenFiles(app).cardFiles().size)
    }

    @Test fun refusesWhatIsNotABackup() {
        val about = "emerald-garden.json" to """{"format":1}"""
        val journal = "journal.json" to """{"pending":[],"attempts":{}}"""
        val wrong = "This is not a backup from Emerald Garden."
        for (b in listOf(ByteArray(0), "hello".toByteArray(), zip("a.txt" to "a"), zip(journal), zip(about))) assertEquals(wrong, said(b))
        assertEquals("This backup is damaged.", said(zip(about, "journal.json" to "{")))
        assertEquals("This backup is damaged.", said(zip(about, journal, "settings/setup.json" to "no")))
        assertTrue(said(zip("emerald-garden.json" to """{"format":2}""", journal)).contains("newer version"))
        fill()
        // A name that leaves the folder is not taken.
        Backup.read(zip(about, journal, "card/../../evil.gci" to "x", "card/sub/evil.gci" to "x").inputStream(), scratch).restore(app)
        assertTrue(app.filesDir.parentFile!!.walk().none { it.name == "evil.gci" })
        assertEquals(name, GardenFiles(app).cardFiles().single().name)
    }

    @Test fun aFreshInstallStartsWithTheBestPicture() {
        App.prefs(app).edit().clear().commit()
        assertEquals("120", App.rate(app))
        assertEquals(null, App.wide(app))
        assertEquals("on (blur soft, depth off, shadows on, light on)", App.stage(app).toString())
    }
}
