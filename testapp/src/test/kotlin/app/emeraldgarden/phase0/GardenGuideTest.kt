package app.emeraldgarden.phase0

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A stand-in for the game that follows the menu and stage logic described in docs/phase0/2-garden-entry.md. It proves
 * the guide's own logic, not that the addresses are right.
 */
private class FakeGame(val p: GardenProfile, val files: Int = 1, val loadsSave: Boolean = true) : GameMemory {
    val ram = HashMap<Int, Int>()
    private val held = HashSet<Int>()
    private val pressed = HashSet<Int>()
    val module = 0x812A0560.toInt()
    val menuBss = 0x81300000.toInt()
    val chaoModule = 0x81290000.toInt()
    val chaoBss = 0x81350000.toInt()
    val panel = menuBss + 0x1000
    val manager = 0x81201234.toInt()
    val returnsOne = 0x80012340.toInt()
    val pressesOn = ArrayList<String>()
    var loads = 0
    var loadTimer = 0
    var arrivedWith: List<Int>? = null

    override fun u8(address: Int) = ram[address] ?: 0
    override fun u16(address: Int) = (u8(address) shl 8) or u8(address + 1)
    override fun i32(address: Int) = (u16(address) shl 16) or u16(address + 2)
    override fun write(address: Int, value: Int, size: Int): Boolean {
        for (i in 0 until size) ram[address + i] = (value ushr (8 * (size - 1 - i))) and 0xFF
        return true
    }
    override fun find(from: Int, to: Int, first: Int, second: Int) = if (first == 0x38600001 && second == 0x4E800020) returnsOne else 0

    private fun name(at: Int, s: String) = s.forEachIndexed { i, c -> write(at + i, c.code, 1) }
    private val control get() = menuBss + p.menuControl
    private var state: Int get() = i32(control + 4); set(v) { write(control + 4, v, 4) }

    init {
        write(p.topMode, p.modeLogos, 4)
        write(p.saveCardChannel, -1, 4)
        write(p.transition, 1, 1)
    }

    fun button(b: Int, down: Boolean) {
        if (down) { held.add(b); pressed.add(b); pressesOn += "${i32(p.topMode)}:${i32(control)}:$state:$b" } else held.remove(b)
    }

    fun openMenu() {
        write(p.topMode, p.modeMenu, 4)
        write(p.activeModule, module, 4)
        write(p.moduleBss, menuBss, 4)
        write(module + p.moduleManager, manager, 4)
        name(module, p.menuName)
        write(module - p.menuHeader + p.menuCardPanel, panel, 4)
        write(control, p.menuTitle, 4)
        state = 0
        write(panel + p.panelFileCount, files, 4)
        write(panel + p.panelNewFile, if (files == 0) 1 else 0, 1)
        write(panel + p.panelChoice, 1, 1)
    }

    fun frame() {
        val a = 0 in pressed; val start = 5 in pressed; val left = 8 in pressed
        pressed.clear()
        when (i32(p.topMode)) {
            p.modeLogos -> if (start) openMenu()
            p.modeMenu -> if (i32(module + p.moduleManager) == returnsOne) {
                write(p.topMode, if (u8(p.transition) != 0) 13 else i32(p.nextMode), 4)
            } else when (i32(control)) {
                p.menuTitle -> if (start) { write(control, p.menuFiles, 4); state = p.filesCard }
                p.menuFiles -> when (state) {
                    p.filesCard -> if (a) state = p.filesFile
                    p.filesFile -> if (a && files > 0) state = p.filesConfirm
                    p.filesConfirm -> when {
                        left -> write(panel + p.panelChoice, 0, 1)
                        a && u8(panel + p.panelChoice) == 0 -> {
                            loads++
                            write(p.saveCardChannel, if (loadsSave) 0 else -2, 4)
                            write(p.stockCount, 0, 4)
                            write(control, p.menuMain, 4)
                        }
                        a -> state = p.filesFile
                    }
                }
            }
            p.modeStageStart -> {
                write(p.activeModule, chaoModule, 4)
                write(p.moduleBss, chaoBss, 4)
                name(chaoModule, p.chaoName)
                write(chaoModule + p.previousArea, -1, 4)
                write(chaoModule + p.currentArea, -1, 4)
                write(chaoModule + p.nextArea, p.lobby, 4)
                write(p.topMode, p.modeStage, 4)
                loadTimer = 30
            }
            p.modeStage -> if (loadTimer > 0 && --loadTimer == 0) {
                write(chaoModule + p.currentArea, i32(chaoModule + p.nextArea), 4)
                write(p.stageStep, p.playStep, 2)
                arrivedWith = (0 until i32(p.stockCount)).map { i32(p.stockFirst + it * p.stockStride) }
            }
        }
    }
}

class GardenGuideTest {
    private val profile = GardenProfile(File("../profiles/${GardenActivity.PROFILE}").readText())
    private val log = ArrayList<String>()

    private fun play(game: FakeGame, items: List<Int> = emptyList(), fields: Int = 3000, each: (GardenGuide, Int) -> Unit = { _, _ -> }): GardenGuide {
        val guide = GardenGuide(profile, game, items, game::button) { log += it }
        // The game draws a frame every other field in places, so check it at half speed too.
        repeat(fields) { guide.onField(); if (it % 2 == 0) game.frame(); each(guide, it) }
        return guide
    }

    @Test fun reachesTheGardenAsSonicWithTheSaveLoadedOnce() {
        val game = FakeGame(profile)
        val guide = play(game)
        assertEquals(GardenPhase.GARDEN, guide.phase)
        assertEquals(1, game.loads)
        assertEquals(profile.chaoStage, game.u16(profile.stageNumber))
        assertEquals(profile.sonic, game.i32(profile.playerCharacter))
        assertEquals(profile.garden, game.i32(game.chaoModule + profile.currentArea))
        assertEquals(profile.lobby, game.i32(game.chaoModule + profile.previousArea))
        assertEquals(emptyList<Int>(), game.arrivedWith)
    }

    @Test fun bringsTheItemsAfterTheSaveLoadClearedTheStock() {
        val game = FakeGame(profile)
        play(game, listOf(3, 22))
        assertEquals(listOf(3, 22), game.arrivedWith)
    }

    @Test fun neverBringsMoreThanSonicCanCarry() {
        val game = FakeGame(profile)
        play(game, List(14) { it })
        assertEquals(List(10) { it }, game.arrivedWith)
    }

    @Test fun neverEntersChaoWorldWithoutALoadedSave() {
        val game = FakeGame(profile, loadsSave = false)
        val guide = play(game)
        assertEquals(GardenPhase.NO_SAVE, guide.phase)
        assertEquals(profile.modeMenu, game.i32(profile.topMode))
        assertEquals(game.manager, game.i32(game.module + profile.moduleManager))
        assertEquals(0, game.u16(profile.stageNumber))
    }

    @Test fun makesNoNewSaveOnAnEmptyCard() {
        val game = FakeGame(profile, files = 0)
        val guide = play(game)
        assertEquals(GardenPhase.NO_SAVE, guide.phase)
        assertFalse(game.pressesOn.any { it.startsWith("${profile.modeMenu}:${profile.menuFiles}:${profile.filesFile}:") })
    }

    @Test fun letsThePlayerChooseBetweenSeveralSaves() {
        val game = FakeGame(profile, files = 3)
        var pickedAt = 0
        val guide = play(game) { g, n ->
            if (g.phase == GardenPhase.CHOOSE_FILE && n == 1500) { pickedAt = n; game.button(0, true) }
            if (n == 1600) game.button(8, true)
            if (n == 1700) game.button(0, true)
        }
        assertEquals(1500, pickedAt)
        assertEquals(1, game.loads)
        assertEquals(GardenPhase.GARDEN, guide.phase)
    }

    @Test fun pressesNothingOnceInTheGarden() {
        val game = FakeGame(profile)
        var atArrival = -1
        play(game, fields = 6000) { g, _ -> if (g.phase == GardenPhase.GARDEN && atArrival < 0) atArrival = game.pressesOn.size }
        assertEquals(atArrival, game.pressesOn.size)
    }

    @Test fun seesTheGardenSaveAndDoesNotGoBackByItself() {
        val game = FakeGame(profile)
        val guide = play(game, fields = 4000) { g, n ->
            if (n == 3000) { assertFalse(g.saved); game.write(game.chaoBss + profile.saved, 1, 4) }
            if (n == 3100) game.openMenu()
        }
        assertTrue(guide.saved)
        assertEquals(GardenPhase.LEFT, guide.phase)
        assertEquals(profile.modeMenu, game.i32(profile.topMode))
    }

    @Test fun stopsWhenTheCodeIsNotWhereTheProfileSays() {
        val real = FakeGame(profile)
        val broken = object : GameMemory by real { override fun find(from: Int, to: Int, first: Int, second: Int) = 0 }
        val guide = GardenGuide(profile, broken, emptyList(), real::button) { log += it }
        repeat(3000) { guide.onField(); real.frame() }
        assertEquals(profile.modeMenu, real.i32(profile.topMode))
        assertEquals(1, log.count { it.startsWith("cannot start") })
    }

    private fun gci(id: String, name: String, blocks: Int = 3) = ByteArray(64 + blocks * 8192).also {
        id.toByteArray().copyInto(it, 0); name.toByteArray().copyInto(it, 8)
    }

    @Test fun acceptsOnlyUsableSaves() {
        val main = SaveFile("a.gci", gci("GSNE8P", "SONIC2B__S01"))
        assertEquals("SONIC2B__S01", main.saveName)
        assertNull(SaveFile.problem(listOf(main, SaveFile("b.gci", gci("GSNE8P", "SONIC2B__ALF"))), profile.discId))
        assertNull(SaveFile.problem(listOf(SaveFile("card.raw", ByteArray(0x200000))), profile.discId))
        assertTrue(SaveFile.problem(listOf(SaveFile("eu.gci", gci("GSNP8P", "SONIC2B__S01"))), profile.discId)!!.contains("USA"))
        assertTrue(SaveFile.problem(listOf(SaveFile("photo.jpg", ByteArray(1000))), profile.discId)!!.contains("photo.jpg"))
        assertTrue(SaveFile.problem(listOf(main, SaveFile("card.raw", ByteArray(0x80000))), profile.discId) != null)
        assertEquals("___x", SaveFile("x", gci("GSNE8P", "../x")).saveName)
    }
}
