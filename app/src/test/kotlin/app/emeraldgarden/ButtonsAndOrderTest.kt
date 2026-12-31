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
    @Test fun buttonsGoByWhereTheyStand() {
        assertTrue(Pad.of(null).usual && Pad.of("1,2").usual && Pad.of("96,96,99,100").usual)
        val swapped = Pad().swapped(0, 1)
        assertTrue(swapped.swapsAB && !swapped.swapsXY && !swapped.usual)
        assertEquals("the right one sends A there", 1, swapped.place(96))
        assertEquals(swapped.toString(), Pad.of(swapped.toString()).toString())
        assertTrue(swapped.swapped(0, 1).usual)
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
