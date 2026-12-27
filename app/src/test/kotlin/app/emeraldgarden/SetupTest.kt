package app.emeraldgarden

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the app says about the files a player chooses, and that it keeps their choices. The files here hold nothing but the few bytes the app looks at. */
class SetupTest {
    private fun disc(id: String) = ByteArray(0x9000).also { b -> id.toByteArray().copyInto(b); bytes(0xC2, 0x33, 0x9F, 0x3D).copyInto(b, 0x1C) }
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }
    private fun at(size: Int, start: ByteArray, place: Int, id: String) = ByteArray(size).also { start.copyInto(it); id.toByteArray().copyInto(it, place) }
    private fun little(n: Long, size: Int) = ByteArray(size) { (n shr (8 * it)).toByte() }

    private fun gcz(id: String, blocks: Int, packed: Boolean): ByteArray {
        val block = disc(id).copyOf(0x4000)
        val data = if (!packed) block else ByteArrayOutputStream().also { out -> Deflater().run { setInput(block); finish(); val b = ByteArray(0x8000); while (!finished()) out.write(b, 0, deflate(b)) } }.toByteArray()
        val first = if (packed) 0L else Long.MIN_VALUE
        return bytes(1, 0xC0, 0x0B, 0xB1) + little(0, 20) + little(0x4000, 4) + little(blocks.toLong(), 4) + little(first, 8) + ByteArray(blocks * 12 - 8) + data
    }

    private fun problem(b: ByteArray) = Disc.problem(b.inputStream(), "game", "GSNE8P")

    @Test fun findsTheGameInEveryKindOfDiscFile() {
        assertNull(problem(disc("GSNE8P")))
        assertNull(problem(at(0x200, "RVZ\u0001".toByteArray(), 0x58, "GSNE8P")))
        assertNull(problem(at(0x9000, "CISO".toByteArray(), 0x8000, "GSNE8P")))
        for (packed in listOf(true, false)) for (blocks in listOf(1, 2700, 2731, 90_000)) assertNull("$blocks $packed", problem(gcz("GSNE8P", blocks, packed)))
    }

    @Test fun saysWhatIsWrongWithADisc() {
        assertTrue(problem(disc("GSNP8P"))!!.startsWith("This is SA2B, but from another region"))
        assertTrue(problem(disc("GXSE8P"))!!.startsWith("This is another game (GXSE8P)"))
        assertTrue(problem("PK\u0003\u0004".toByteArray())!!.contains("is packed"))
        for (b in listOf(ByteArray(0), ByteArray(100), ByteArray(0x9000), "CISO".toByteArray(), gcz("GSNE8P", 90_000, true).copyOf(5000), gcz("GSNE8P", 1, true).copyOf(50)))
            assertTrue(problem(b)!!.contains("not a GameCube disc"))
    }

    @Test fun saysWhatIsWrongWithAGame() {
        fun said(b: ByteArray) = assertThrows(IllegalArgumentException::class.java) { Rom.read(b.inputStream()) }.message!!
        assertTrue(said(bytes(0x37, 0x7A, 0xBC, 0xAF, 0, 0)).contains("7z or RAR"))
        assertTrue(said(ByteArray(0x4200).also { it[8] = 0xAA.toByte(); it[9] = 0xBB.toByte() }).contains(".smd"))
        assertTrue(said(ByteArray(0x4200)).contains("not a plain Genesis game"))
    }

    @Test fun keepsTheLook() {
        val s = Stage(true, 2, 0, false, true)
        assertEquals(s, Stage.of(s.save()))
        for (odd in listOf(null, "", "true,3,0,true,true", "true,1", "yes,1,1,true,true")) assertEquals(Stage(), Stage.of(odd))
        assertEquals("on (blur strong, depth off, shadows off, light on)", s.toString())
    }
}
