package app.emeraldgarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatChangeTest {
    private fun chao(points: Int, id: String = "a") = Chao(id, "Momo", false, 1, ChaoStat.entries.associateWith { if (it == ChaoStat.RUN) StatValue(points / 100, points % 100, points, 1) else StatValue(1, 0, 0, 0) })

    @Test fun showsForAMoment() {
        val c = StatChange()
        c.update(chao(120), 0); assertFalse("the first look is no change", c.busy(0))
        c.update(chao(150), 1000); assertTrue(c.busy(1000)); assertEquals(30, c.points(ChaoStat.RUN, 1000)); assertEquals(0, c.points(ChaoStat.SWIM, 1000))
        // The next bite counts with the last one, and starts the time again.
        c.update(chao(170), 2000); assertEquals(50, c.points(ChaoStat.RUN, 2000))
        val end = 2000 + StatChange.STAYS + StatChange.FADES
        assertTrue(c.busy(end - 1)); assertFalse(c.busy(end)); assertEquals(0, c.points(ChaoStat.RUN, end))
        c.update(chao(140), end + 1); assertEquals(-30, c.points(ChaoStat.RUN, end + 1)); assertEquals("\u221230", StatChange.says(-30))
        c.update(chao(500, "b"), end + 2); assertFalse("another chao is no change", c.busy(end + 2))
    }
}
