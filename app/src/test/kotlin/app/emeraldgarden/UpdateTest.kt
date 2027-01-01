package app.emeraldgarden

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {
    private val bytes = ByteArray(200_000) { (it * 31).toByte() }
    private val sum = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun json(tag: String = "v0.46", file: String = "$SOURCE/releases/download/$tag/emerald-garden.apk", name: String = "emerald-garden.apk") =
        """{"tag_name":"$tag","html_url":"$SOURCE/releases/tag/$tag","assets":[{"name":"notes.txt","size":3,"browser_download_url":"x"},
           {"name":"$name","size":${bytes.size},"digest":"sha256:$sum","browser_download_url":"$file"}]}"""

    @Test fun readsWhatGitHubSays() {
        val r = Release.of(json())!!
        assertEquals(Release("0.4.6", "$SOURCE/releases/tag/v0.46", "$SOURCE/releases/download/v0.46/emerald-garden.apk", bytes.size.toLong(), sum), r)
        assertNull("no APK", Release.of(json(name = "source.zip")))
        assertNull("from somewhere else", Release.of(json(file = "https://example.com/emerald-garden.apk")))
        assertNull("no version", Release.of(json(tag = "latest")))
    }

    @Test fun takesTheNameWithOtherCapitals() {
        assertEquals("0.4.6", Release.of(json().replace("/emerald-garden/", "/Emerald-garden/"))!!.version)
    }

    /** The real thing: EG_LATEST is GitHub's answer in a file, and EG_APK the file it speaks of. */
    @Test fun theRealRelease() {
        val answer = System.getenv("EG_LATEST"); org.junit.Assume.assumeTrue(answer != null)
        val r = Release.of(File(answer).readText())!!
        assertTrue(r.newerThan("0.44"))
        val folder = Files.createTempDirectory("update").toFile()
        assertEquals(r.size, r.download(folder, { File(System.getenv("EG_APK")).inputStream() }).length())
        folder.deleteRecursively()
        println("found ${r.version}")
    }

    @Test fun knowsWhichVersionIsNewer() {
        fun newer(a: String, b: String) = Release.of(json(tag = a))!!.newerThan(b)
        assertTrue(newer("v0.46", "0.45")); assertTrue(newer("v1.0", "0.99")); assertTrue(newer("v0.45.1", "0.45"))
        assertFalse(newer("v0.45", "0.45")); assertFalse(newer("v0.44", "0.45")); assertFalse(newer("v1.0", "1.0.0"))
        // The tags go on as before, for the apps that know no other way.
        for ((tag, installed) in listOf("v0.92" to "0.91", "v0.92" to "0.9.1", "v0.93" to "0.9.2", "v0.910" to "0.9.9", "v0.911" to "0.9.10", "v0.9.3" to "0.9.2", "v1.0" to "0.9.12")) assertTrue("$tag after $installed", newer(tag, installed))
        assertFalse(newer("v0.92", "0.9.2")); assertFalse(newer("v0.99", "0.9.10")); assertFalse(newer("v0.91", "0.9.2"))
        assertEquals(listOf("0.9.2", "0.9.10", "0.9.3", "1.0"), listOf("v0.92", "v0.910", "v0.9.3", "v1.0").map { Release.of(json(tag = it))!!.version })
    }

    @Test fun keepsOnlyTheRightFile() {
        val folder = Files.createTempDirectory("update").toFile()
        val r = Release.of(json())!!
        val steps = ArrayList<Int>()
        var asked = 0
        val good = { _: String -> asked++; bytes.inputStream() }
        for (bad in listOf(bytes.copyOf(100), bytes.copyOf().also { it[5]++ }, bytes + 1)) assertThrows(IOException::class.java) { r.download(folder, { bad.inputStream() }) }
        assertEquals(emptyList<File>(), folder.listFiles()!!.toList())
        assertArrayEquals(bytes, r.download(folder, good) { steps += it }.readBytes())
        assertEquals(100, steps.last())
        r.download(folder, good)
        assertEquals("what is there already does not come twice", 1, asked)
        folder.deleteRecursively()
    }
}
