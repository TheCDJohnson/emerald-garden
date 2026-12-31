package app.emeraldgarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ButtonsAndOrderTest {
    @Test fun buttonsGoByTheirLetters() {
        val a = 96; val b = 97; val x = 99; val y = 100
        assertTrue(Pad.of(null).usual && Pad.of("1,2").usual && Pad.of("NINTENDO:96,96,99,100").usual)
        // Below, right, left, above.
        assertEquals(listOf(a, b, x, y), (0..3).map { at -> listOf(a, b, x, y).first { Pad.of(PadLayout.XBOX).place(it) == at } })
        val nintendo = Pad.of(PadLayout.NINTENDO)
        assertEquals(listOf(b, a, y, x), (0..3).map { at -> listOf(a, b, x, y).first { nintendo.place(it) == at } })
        assertEquals(nintendo.toString(), Pad.of(nintendo.toString()).toString())
        // One with A at the right that sends B there.
        val other = Pad(PadLayout.NINTENDO, listOf(b, a, y, x))
        assertEquals("it stands at the right", 1, other.place(b))
        assertEquals("and is an A", a, other.fix(android.view.KeyEvent(0, b)).keyCode)
        assertTrue(!other.usual && Pad.of(other.toString()).letter(b) == 0)
        assertFalse("a shoulder button", Pad.isRound(102))
    }

    /** Every level is somewhere in the order, bosses have their mark, and the last one leads back to the first. */
    @Test fun levelsInOrder() {
        for (file in File("../profiles").listFiles()!!.filter { it.readText().contains("\"acts\"") }) {
            // Some look into the cartridge for what they need.
            val p = listOf(null, KnucklesTest.fakeRom(), KnucklesTest.fakeRom() + Sonic3Test.fakeRom()).firstNotNullOf { rom -> runCatching { Profile(file.readText(), rom) }.getOrNull() }
            for (runner in Runner.entries) {
                val all = p.inOrder(runner)
                assertTrue("${p.title} $runner", all.isNotEmpty())
                var at = all.first()
                for (act in all) { assertEquals(act, at); at = p.after(at, runner) }
                assertEquals("around", all.first(), at)
            }
            assertTrue("${p.title} has bosses", p.acts.any { it.boss } && p.acts.any { !it.boss })
        }
    }
}
