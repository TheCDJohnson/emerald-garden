package app.emeraldgarden

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GardenGraphicsTest {
    private val profile = GardenProfile(File("../profiles/sa2b-gamecube-usa.json").readText())

    @Test fun `each preset keeps its own changes`() {
        val mine = GardenGraphics().with(Preset.HIGH).let { it.with(it.look.copy(resolution = 4)) }.with(Preset.MEDIUM).let { it.with(it.look.copy(blur = Blur.STRONG)) }
        val back = GardenGraphics.of(mine.save())
        assertEquals(mine, back)
        assertEquals(Look(2, Smoothing.FXAA, 2, Blur.STRONG), back.look)
        assertEquals(4, back.with(Preset.HIGH).look.resolution)
        assertEquals(Preset.HIGH.own, back.with(Preset.HIGH).reset().look)
        assertFalse(back.with(Preset.LOW).custom)
        assertFalse(back.with(Preset.MEDIUM.own).custom)
    }

    @Test fun `it starts at medium with a soft depth of field, also after nonsense`() {
        for (saved in listOf(null, "", "ULTRA", "MEDIUM=9,OFF,1,OFF", "MEDIUM;MEDIUM=1,OFF")) assertEquals(saved, Look(2, Smoothing.FXAA, 2, Blur.SOFT), GardenGraphics.of(saved).look)
    }

    private fun focus(eye: List<Float>, player: Int = 0x81000000.toInt()): Float {
        val words = HashMap<Int, Int>()
        words[profile.camera.player] = player
        listOf(10f, 20f, 30f).forEachIndexed { i, v -> words[player + profile.camera.position + 4 * i] = v.toRawBits() }
        eye.forEachIndexed { i, v -> words[profile.scene.eye + 4 * i] = v.toRawBits() }
        return GardenFocus(profile, object : GameMemory {
            override fun u8(address: Int) = 0
            override fun u16(address: Int) = 0
            override fun i32(address: Int) = words[address] ?: 0
            override fun write(address: Int, value: Int, size: Int) = false
            override fun find(from: Int, to: Int, first: Int, second: Int) = 0
        }).distance()
    }

    @Test fun `the player stays sharp, and nothing is blurred without them`() {
        assertEquals(50f, focus(listOf(10f, 50f, 70f)), 0.001f)
        assertEquals(0f, focus(listOf(10f, 50f, 70f), 0), 0f)
        assertEquals(0f, focus(listOf(Float.NaN, 0f, 0f)), 0f)
        assertEquals(0f, focus(listOf(1e9f, 0f, 0f)), 0f)
    }
}
