package app.emeraldgarden

import app.emeraldgarden.haul.HaulConfig
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType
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
internal class FakeGame(val p: GardenProfile, val files: Int = 1, val loadsSave: Boolean = true, val makesSave: Boolean = true) : GameMemory {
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
    /** How often the game was told to make a new save. */
    var made = 0
    /** The ring total in the save file. */
    var savedRings = 1200
    var loadTimer = 0
    var arrivedWith: List<Int>? = null
    /** Item kinds on the garden floor. The game wipes them when Sonic enters an area with something in his hands. */
    val floor = MutableList(p.floorCount) { p.floorFree }
    /** The garden each of them is in. */
    val places = MutableList(p.floorCount) { 1 }
    /** So many things of each other category have no garden. */
    var lost = 0
    fun onFloor() = List(p.floorCount) { u16(chaoBss + p.floorItems + it * p.floorStride).toShort().toInt() }
    /** Shadow, Eggman and Rouge have their own stock. */
    val side get() = if (i32(p.playerCharacter) % 2 == 1) 0xB4 else 0
    var dropTimer = 0
    /** Bought at the black market in an earlier visit, as category and number. */
    var bought = listOf<Pair<Int, Int>>()
    val floors = p.bought.categories.filterValues { it.places > 0 }.mapValues { MutableList(it.value.places) { p.floorFree } }
    var chao = 1
    var gardenFlags = 0x7F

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

    private var nextArea = 0
    val area get() = i32(chaoModule + p.currentArea)
    /** Sonic can move. */
    val playable get() = i32(p.topMode) == p.modeStage && loadTimer == 0 && dropTimer == 0
    /** Sonic walks through a door. */
    fun enter(area: Int) { nextArea = area; loadTimer = 30 }

    /** Puts something into the garden, with a place in the save, like the game's own list. */
    fun lay(category: Int, place: Int, kind: Int, slot: Int, y: Float = 1f): Int {
        val w = p.world
        val entry = chaoBss + w.list + (category * w.places + place) * w.stride
        val task = 0x81400000.toInt() + (category * w.places + place) * 0x100
        val record = chaoBss + p.saveRecord + p.bought.categories.getValue(category).floor + slot * p.floorStride
        write(entry + w.task, task, 4)
        write(entry + w.record, record, 4)
        write(task + w.work, task + 0x80, 4)
        write(task + 0x80 + w.size, 700 + place, 4)
        listOf(10f + place, y, 20f).forEachIndexed { i, v -> write(task + 0x80 + w.position + i * 4, v.toRawBits(), 4) }
        write(record, kind, 2)
        write(record + w.area, -1, 2)
        write(chaoBss + w.count + category * 4, i32(chaoBss + w.count + category * 4) + 1, 4)
        return record
    }

    /** What the game does in the pause step, with its mistake: it looks only at as many places as there are things. */
    private fun note() {
        val w = p.world
        for (category in w.categories) for (i in 0 until i32(chaoBss + w.count + category * 4)) {
            val entry = chaoBss + w.list + (category * w.places + i) * w.stride
            if (i32(entry + w.task) != 0) write(i32(entry + w.record) + w.area, area, 2)
        }
        write(chaoBss + w.noted, 1, 4)
    }

    fun frame() {
        if (i32(p.topMode) == p.modeStage) if (u16(p.stageStep) == p.pauseStep) note() else write(chaoBss + p.world.noted, 0, 4)
        val a = 0 in pressed; val start = 5 in pressed; val left = 8 in pressed
        pressed.clear()
        when (i32(p.topMode)) {
            p.modeLogos -> if (start) write(p.topMode, p.modeMovie, 4)
            p.modeMovie -> if (start) openMenu()
            p.modeMenu -> if (i32(module + p.moduleManager) == returnsOne) {
                write(p.topMode, if (u8(p.transition) != 0) 13 else i32(p.nextMode), 4)
            } else when (i32(control)) {
                p.menuTitle -> if (start) { write(control, p.menuFiles, 4); state = p.filesCard }
                p.menuFiles -> when (state) {
                    p.filesCard -> if (a) state = p.filesFile
                    p.filesFile -> if (a && files > 0) state = p.filesConfirm else if (a) {
                        made++
                        if (makesSave) {
                            write(p.saveCardChannel, 0, 4)
                            write(control, p.menuMain, 4)
                        } else state = p.filesCard
                    }
                    p.filesConfirm -> when {
                        left -> write(panel + p.panelChoice, 0, 1)
                        a && u8(panel + p.panelChoice) == 0 -> {
                            loads++
                            write(p.saveCardChannel, if (loadsSave) 0 else -2, 4)
                            write(p.stockCount, 0, 4)
                            write(p.ringTotal, savedRings, 4)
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
                write(chaoModule + p.currentArea, -1, 4)
                nextArea = p.lobby
                write(p.topMode, p.modeStage, 4)
                floor.forEachIndexed { i, kind -> write(chaoBss + p.floorItems + i * p.floorStride, kind, 2); write(chaoBss + p.floorItems + i * p.floorStride + p.world.area, places[i], 2) }
                val record = chaoBss + p.saveRecord
                for ((number, kinds) in floors) kinds.forEachIndexed { i, kind ->
                    write(record + p.bought.categories.getValue(number).floor + i * p.floorStride, kind, 2)
                    write(record + p.bought.categories.getValue(number).floor + i * p.floorStride + p.world.area, if (i < lost) -1 else 1, 2)
                }
                repeat(chao) { write(record + p.bought.chaoType + it * p.bought.chaoStride, 2, 1) }
                write(record + p.bought.flags, gardenFlags, 4)
                bought.forEachIndexed { i, (category, id) -> write(chaoBss + p.bought.list + i * 2, category, 1); write(chaoBss + p.bought.list + i * 2 + 1, id, 1) }
                write(chaoBss + p.bought.count, bought.size, 4)
                loadTimer = 30
            }
            p.modeStage -> if (loadTimer > 0 && --loadTimer == 0) {
                if (i32(p.stockCount) > 0) floor.fill(p.floorFree)
                write(chaoModule + p.currentArea, nextArea, 4)
                dropTimer = 50
            } else if (dropTimer > 0 && --dropTimer == 0) {
                write(p.stageStep, p.playStep, 2)
                if (nextArea in p.gardens) arrivedWith = (0 until i32(p.stockCount + side)).map { i32(p.stockFirst + side + it * p.stockStride) }.reversed() // in the order the game drops them
            }
        }
    }
}

class GardenGuideTest {
    private val profile = GardenProfile(File("../profiles/${GardenActivity.PROFILE}").readText())
    private val log = ArrayList<String>()
    private val given = ArrayList<Int>()
    private val takenBack = ArrayList<Int>()
    private val givenRings = ArrayList<Int>()
    private val givenSpecial = ArrayList<List<Int>>()

    private fun play(game: FakeGame, items: List<Int> = emptyList(), rings: Int = 0, special: List<MarketItem> = emptyList(), fields: Int = 3000, way: List<Int> = listOf(profile.gardens[0]), hero: Hero = Hero.SONIC, each: (GardenGuide, Int) -> Unit = { _, _ -> }): GardenGuide {
        val guide = GardenGuide(profile, game, items, special, rings, { if (it > 0) givenRings += it }, { n, s, b -> takenBack += b; if (n > 0) given += n; if (s.isNotEmpty()) givenSpecial += s }, game::button, 99_999, hero) { log += it }
        // The game draws a frame every other field in places, so check it at half speed too.
        val doors = ArrayDeque(way)
        repeat(fields) {
            guide.onField()
            if (it % 2 == 0) game.frame()
            // Once the guide has seen that Sonic can move, he goes on to the next place on his way.
            if (guide.phase == GardenPhase.CHAO_WORLD && game.playable && it % 2 == 1 && doors.isNotEmpty()) game.enter(doors.removeFirst())
            each(guide, it)
        }
        return guide
    }

    @Test fun reachesTheLobbyAsSonicWithTheSaveLoadedOnce() {
        val game = FakeGame(profile)
        val guide = play(game, listOf(3), rings = 20, special = listOf(fruit), way = emptyList())
        assertEquals(GardenPhase.CHAO_WORLD, guide.phase)
        assertEquals(1, game.loads)
        assertEquals(profile.chaoStage, game.u16(profile.stageNumber))
        assertEquals(profile.sonic, game.i32(profile.playerCharacter))
        assertEquals(profile.lobby, game.area)
        assertTrue("so the garden can be left from the lobby too", guide.visited)
        assertEquals("the rings are there for the black market", 1220, game.i32(profile.ringTotal))
        assertFalse(guide.handedOver)
        assertEquals("the items wait", emptyList<Any>(), given + givenSpecial + list(game))
        assertEquals(0, game.i32(profile.stockCount))
    }

    /** The start of the function that makes a player, as a compiler would write it. [second] is where the second question goes when the answer is no. */
    private fun FakeGame.maker(at: Int, second: Int = 0x18) = listOf(
        0x7C0802A6, 0x3C80801D, 0x38A4C168.toInt(), 0x8805001E.toInt(), 0x7C000775, 0x41820000 or 0x24, 0x7C851A14, 0x88040055.toInt(), 0x7C000775, 0x41820000 or (second - 4), 0x48000001,
    ).forEachIndexed { i, word -> write(at + i * 4, word, 4) }

    @Test fun takesTheChosenCharacter() {
        for ((hero, number) in listOf(Hero.SONIC to 0, Hero.SHADOW to 1, Hero.TAILS to 2, Hero.EGGMAN to 3, Hero.KNUCKLES to 4, Hero.ROUGE to 5)) {
            val game = FakeGame(profile)
            assertEquals(hero, play(game, way = emptyList(), hero = hero).hero)
            assertEquals(number, game.i32(profile.playerCharacter))
            assertEquals(0, game.u8(profile.cast.special))
        }
    }

    @Test fun letsInThoseTheGameKeepsForTwoPlayers() {
        for ((hero, number) in listOf(Hero.AMY to 0, Hero.METAL to 1, Hero.TIKAL to 4, Hero.CHAOS to 5)) {
            val game = FakeGame(profile)
            val at = profile.cast.create(hero)!!
            game.maker(at)
            val before = HashMap(game.ram)
            assertEquals(hero, play(game, way = emptyList(), hero = hero).hero)
            assertEquals(number, game.i32(profile.playerCharacter))
            assertEquals(1, game.u8(profile.cast.special))
            assertEquals(0x60000000, game.i32(at + 20))
            for (i in 0 until 128 step 4) if (i != 20) assertEquals(before[at + i], game.ram[at + i])
        }
    }

    @Test fun leavesUnknownCodeAlone() {
        val at = profile.cast.create(Hero.AMY)!!
        for (setUp in listOf<FakeGame.() -> Unit>({}, { maker(at, second = 0x1C) }, { maker(at); write(at + 12, 0x8805001F.toInt(), 4) })) {
            val game = FakeGame(profile).apply(setUp)
            assertEquals(Hero.SONIC, play(game, way = emptyList(), hero = Hero.AMY).hero)
            assertEquals(0, game.i32(profile.playerCharacter))
            assertEquals(0, game.u8(profile.cast.special))
            assertFalse(game.i32(at + 20) == 0x60000000)
        }
    }

    @Test fun bringsTheItemsToWhicheverGardenComesFirst() {
        val kindergarten = 6
        for (garden in profile.gardens) for (way in listOf(listOf(garden), listOf(kindergarten, profile.lobby, garden, profile.lobby, profile.gardens.first { it != garden }))) {
            given.clear(); givenSpecial.clear(); givenRings.clear()
            val game = FakeGame(profile)
            game.floor[0] = 4
            var at = 0
            play(game, listOf(3, 22), 20, listOf(hat), 4000, way) { g, _ -> if (g.handedOver && at == 0) at = game.area }
            assertEquals(garden, at)
            assertEquals(listOf(2), given)
            assertEquals(listOf(20), givenRings)
            assertEquals(listOf(hat), list(game))
        }
    }

    @Test fun arrivingFromTheLobbyKeepsTheFloor() {
        val game = FakeGame(profile)
        game.floor[0] = 4
        play(game, listOf(3), way = listOf(6, profile.lobby, profile.gardens[2]))
        assertEquals(4, game.floor[0])
        assertEquals(listOf(3), game.arrivedWith)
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
        assertEquals(listOf(10), given)
    }

    @Test fun leavesTheFloorAloneWhenThereIsRoom() {
        val game = FakeGame(profile)
        for (i in 0 until 7) game.floor[i] = i
        play(game, listOf(3, 22, 5))
        assertEquals(game.floor, game.onFloor())
        assertEquals(listOf(3, 22, 5), game.arrivedWith)
        assertEquals(emptyList<Int>(), takenBack)
    }

    @Test fun everythingComesAndWhatWasOnTheFloorWaits() {
        val game = FakeGame(profile)
        for (i in 0 until 8) { game.floor[i] = i; game.places[i] = if (i < 6) 3 else 1 }
        val guide = play(game, List(5) { 20 + it })
        assertEquals(List(5) { 20 + it }, game.arrivedWith)
        assertEquals("those in this garden first", listOf(6, 7, 0), takenBack)
        assertEquals(listOf(-1, 1, 2, 3, 4, 5, -1, -1, -1, -1), game.onFloor())
        assertEquals(3, guide.tookBack)
    }

    @Test fun whatTheGameWouldThrowAwayTakesNoPlace() {
        val game = FakeGame(profile).also { it.lost = 24 }
        for (i in 0 until 9) { game.floor[i] = i; game.places[i] = if (i == 4) 1 else -1 }
        game.floors.getValue(9).fill(3)
        play(game, List(10) { 11 }, special = listOf(hat))
        assertEquals(List(10) { 11 }, game.arrivedWith)
        assertEquals(listOf(0, 1, 2, 3, 5, 6, 7, 8, 4), takenBack)
        assertEquals(listOf(hat), list(game))
    }

    @Test fun whatIsAlreadyInTheGardenKeepsItsPlace() {
        val game = FakeGame(profile)
        game.floor.fill(4)
        val guide = play(game, listOf(3, 22)) { _, _ ->
            for (i in 0 until 9) {
                val entry = game.chaoBss + profile.world.list + (2 * profile.world.places + i) * profile.world.stride
                game.write(entry + profile.world.task, 0x81400000.toInt(), 4)
                game.write(entry + profile.world.record, game.chaoBss + profile.floorItems + i * profile.floorStride, 4)
            }
        }
        assertEquals(listOf(3), game.arrivedWith)
        assertEquals(1, guide.delivered)
        assertEquals(listOf(4), takenBack)
    }

    @Test fun theDarkSideHasItsOwnStock() {
        for (hero in listOf(Hero.SHADOW, Hero.EGGMAN, Hero.ROUGE)) {
            val game = FakeGame(profile)
            val guide = play(game, listOf(3, 22), hero = hero)
            assertEquals(listOf(3, 22), game.arrivedWith)
            assertEquals(2, guide.stock)
            assertEquals(0, game.i32(profile.stockCount))
        }
    }

    @Test fun bringsNothingToAnUnreadableFloor() {
        val game = FakeGame(profile)
        game.floor.fill(0x4321)
        val guide = play(game, listOf(3, 22))
        assertEquals(GardenPhase.CHAO_WORLD, guide.phase)
        assertEquals(emptyList<Int>(), game.arrivedWith)
        assertTrue(guide.floorUnknown)
        assertEquals(emptyList<Int>(), given)
    }

    @Test fun addsTheRingsOnceToTheTotalInTheSave() {
        val game = FakeGame(profile)
        val guide = play(game, rings = 145, fields = 4000) { _, n ->
            if (n == 2500) game.write(profile.ringTotal, 1000, 4) // bought something
            if (n == 3000) game.write(game.chaoModule + profile.currentArea, profile.lobby, 4)
            if (n == 3200) game.write(game.chaoModule + profile.currentArea, profile.gardens[0], 4)
        }
        assertEquals(listOf(145), givenRings)
        assertTrue(log.contains("added 145 of 145 rings to 1200"))
        assertEquals(1000, game.i32(profile.ringTotal))
        assertEquals(1000, guide.ringTotal)
        assertEquals(emptyList<Int>(), game.arrivedWith)
    }

    @Test fun takesOutWhatTheTinyGardenSpent() {
        for ((had, spent, after) in listOf(Triple(1200, 300, 900), Triple(200, 300, 0))) {
            val game = FakeGame(profile).also { it.savedRings = had }
            assertEquals(after - had, play(game, rings = -spent).deliveredRings)
            assertEquals(after, game.i32(profile.ringTotal))
        }
    }

    @Test fun addsRingsOnlyUpToTheLimitAndLeavesAnOddTotalAlone() {
        for ((had, after) in listOf(99_970 to 99_999, 99_999 to 99_999, 150_000 to 150_000)) {
            val rich = FakeGame(profile).also { it.savedRings = had }
            assertEquals(after - had, play(rich, rings = 50).deliveredRings)
            assertEquals(after, rich.i32(profile.ringTotal))
        }
        givenRings.clear()
        val odd = FakeGame(profile).also { it.savedRings = -5 }
        play(odd, rings = 50)
        assertEquals(-5, odd.i32(profile.ringTotal))
        assertEquals(emptyList<Int>(), givenRings)
    }

    @Test fun givesTheItemsOnlyOnce() {
        val game = FakeGame(profile)
        play(game, listOf(3), fields = 4000) { _, n ->
            if (n == 2500) game.write(profile.stockCount, 0, 4)
            if (n == 3000) game.write(game.chaoModule + profile.currentArea, profile.lobby, 4)
            if (n == 3200) game.write(game.chaoModule + profile.currentArea, profile.gardens[0], 4)
        }
        assertEquals(listOf(1), given)
        assertEquals(0, game.i32(profile.stockCount))
    }

    @Test fun theGameHasANumberForEveryItemThatCanDrop() {
        val config = HaulConfig(File("../config/haul.json").readText())
        val all = (config.animals + config.rareAnimals).map { Item(ItemType.ANIMAL, it) } + config.crystals.map { Item(ItemType.CRYSTAL, it) }
        assertEquals(all.size, all.map(profile::kind).toSet().size)
        assertEquals(3, profile.kind(Item(ItemType.ANIMAL, "rabbit")))
        assertEquals(22, profile.kind(Item(ItemType.CRYSTAL, "green")))
    }

    private fun list(game: FakeGame) = List(game.i32(game.chaoBss + profile.bought.count)) {
        val at = game.chaoBss + profile.bought.list + it * 2
        MarketItem(game.u8(at), game.u8(at + 1))
    }
    private val fruit = MarketItem(3, 7)
    private val seed = MarketItem(7, 0)
    private val hat = MarketItem(9, 3)
    private val egg = MarketItem(1, 28)

    @Test fun putsSpecialItemsBehindWhatWasBoughtBefore() {
        val game = FakeGame(profile).also { it.bought = listOf(9 to 12, 3 to 10) }
        val guide = play(game, listOf(3), special = listOf(egg, fruit))
        assertEquals(listOf(MarketItem(9, 12), MarketItem(3, 10), egg, fruit), list(game))
        assertEquals(listOf(listOf(0, 1)), givenSpecial)
        assertEquals(listOf(0, 1), guide.deliveredSpecial)
        assertEquals(listOf(3), game.arrivedWith)
    }

    @Test fun bringsSpecialItemsWithNothingElse() {
        val game = FakeGame(profile)
        play(game, special = listOf(hat))
        assertEquals(listOf(hat), list(game))
    }

    @Test fun theListTakesFiveAndTheRestWait() {
        val game = FakeGame(profile).also { it.bought = listOf(3 to 7) }
        play(game, special = List(7) { seed })
        assertEquals(5, list(game).size)
        assertEquals(listOf(listOf(0, 1, 2, 3)), givenSpecial)
    }

    @Test fun whatHasNoPlaceWaitsWithoutHoldingUpTheRest() {
        val game = FakeGame(profile)
        game.floors.getValue(7).let { f -> for (i in 0 until 11) f[i] = 1 } // one place left for a seed
        game.floors.getValue(9).fill(3) // none for a hat
        play(game, special = listOf(hat, seed, seed, fruit))
        assertEquals(listOf(seed, fruit), list(game))
        assertEquals(listOf(listOf(1, 3)), givenSpecial)
    }

    @Test fun anEggNeedsAPlaceAmongTheChao() {
        // Two closed gardens hold 7 places each, so 10 are left of 24.
        for ((chao, flags, queued, fits) in listOf(listOf(9, 0, 0, 1), listOf(10, 0, 0, 0), listOf(9, 0, 1, 0), listOf(16, 0x10, 0, 1), listOf(23, 0x50, 0, 1), listOf(24, 0x50, 0, 0))) {
            givenSpecial.clear()
            val game = FakeGame(profile).also { it.chao = chao; it.gardenFlags = flags; it.bought = List(queued) { 1 to 2 } }
            play(game, special = listOf(egg, egg))
            assertEquals("$chao chao, flags $flags", fits, givenSpecial.flatten().size)
            assertEquals(queued + fits, list(game).size)
        }
    }

    @Test fun leavesTheListAloneWhenItMakesNoSense() {
        for (odd in listOf(FakeGame(profile).also { it.bought = listOf(77 to 1) }, FakeGame(profile).also { it.bought = List(6) { 3 to 7 } })) {
            val before = odd.bought.size
            play(odd, listOf(3), special = listOf(fruit))
            assertEquals(before, list(odd).size)
            assertEquals(listOf(3), odd.arrivedWith)
        }
        val floor = FakeGame(profile).also { it.floors.getValue(3)[5] = 0x4321 }
        play(floor, special = listOf(fruit, hat))
        assertEquals(listOf(hat), list(floor))
    }

    @Test fun theGameHasANumberForEverySpecialItem() {
        val all = HaulConfig(File("../config/haul.json").readText()).special.all
        val numbers = all.map(profile.bought::item)
        assertEquals(all.size, numbers.toSet().size)
        assertTrue(numbers.all { it.id in 0..profile.bought.categories.getValue(it.category).maxId })
        assertEquals(egg, profile.bought.item(Item(ItemType.EGG, "shiny yellow egg")))
        assertEquals(hat, profile.bought.item(Item(ItemType.HAT, "apple")))
    }

    @Test fun neverEntersChaoWorldWithoutALoadedSave() {
        val game = FakeGame(profile, loadsSave = false)
        val guide = play(game)
        assertEquals(GardenPhase.LEFT, guide.phase)
        assertFalse(guide.visited)
        assertEquals(profile.modeMenu, game.i32(profile.topMode))
        assertEquals(game.manager, game.i32(game.module + profile.moduleManager))
        assertEquals(0, game.u16(profile.stageNumber))
    }

    @Test fun makesASaveOnAnEmptyCardByItself() {
        val game = FakeGame(profile, files = 0)
        var making = false
        val guide = play(game, listOf(3)) { g, _ -> if (g.phase == GardenPhase.MAKING_SAVE) { making = true; assertTrue(g.loading); assertTrue(g.hurry) } }
        assertTrue(making)
        assertEquals(1, game.made)
        assertEquals(GardenPhase.CHAO_WORLD, guide.phase)
        assertEquals(listOf(3), game.arrivedWith)
    }

    @Test fun asksForHelpWhenNoSaveCanBeMade() {
        val game = FakeGame(profile, files = 0, makesSave = false)
        val guide = play(game)
        assertEquals(4, game.made)
        assertEquals(GardenPhase.NO_SAVE, guide.phase)
        assertFalse(guide.loading)
        assertFalse(guide.visited)
    }

    @Test fun neverMakesASaveNextToAnother() {
        for (files in 1..3) assertEquals(0, FakeGame(profile, files).also { play(it) }.made)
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
        assertEquals(GardenPhase.CHAO_WORLD, guide.phase)
    }

    @Test fun pressesNothingOnceInTheGarden() {
        val game = FakeGame(profile)
        var atArrival = -1
        play(game, fields = 6000) { g, _ -> if (g.phase == GardenPhase.CHAO_WORLD && atArrival < 0) atArrival = game.pressesOn.size }
        assertEquals(atArrival, game.pressesOn.size)
    }

    /** The order an AYN Thor logged on 2026-12-26, after the player used the lobby's exit. */
    @Test fun closesOnceBothSavesAreWrittenAndBeforeTheMenu() {
        val game = FakeGame(profile)
        val busy = game.chaoBss + profile.saveBusy
        val written = game.chaoBss + profile.saved
        val guide = play(game, fields = 4000) { g, n ->
            when (n) {
                3000 -> { game.write(profile.stageStep, 29, 2); game.write(busy, 1, 4) }
                3100 -> { assertEquals(GardenPhase.CHAO_WORLD, g.phase); game.write(written, 1, 4) }
                3200 -> { assertEquals(GardenPhase.CHAO_WORLD, g.phase); assertFalse(g.saved); game.write(busy, 0, 4); game.write(profile.stageStep, 8, 2) }
                3201 -> { assertEquals(GardenPhase.LEFT, g.phase); assertTrue(g.saved); assertTrue(g.locked) }
            }
        }
        assertEquals(profile.modeStage, game.i32(profile.topMode))
        assertTrue(guide.visited)
    }

    @Test fun saveAndQuitUsesTheGamesOwnWayOut() {
        val game = FakeGame(profile)
        val busy = game.chaoBss + profile.saveBusy
        val guide = play(game, fields = 4000) { g, n ->
            when (n) {
                3000 -> g.saveAndLeave()
                3001 -> { assertEquals("so the game notes the floor", profile.pauseStep, game.u16(profile.stageStep)); assertTrue(g.locked) }
                3003 -> { assertEquals(profile.saveStep, game.u16(profile.stageStep)); assertTrue(g.locked); game.write(busy, 1, 4) }
                3100 -> { game.write(game.chaoBss + profile.saved, 1, 4); game.write(busy, 0, 4); game.write(profile.stageStep, 21, 2) }
            }
        }
        assertEquals(GardenPhase.LEFT, guide.phase)
        assertTrue(guide.saved)
        assertNull(guide.saveProblem)
    }

    @Test fun saveAndQuitKeepsWhatLiesInTheGarden() {
        val game = FakeGame(profile)
        val w = profile.world
        val seed = 7; val hat = 9; val fruit = w.fruit
        val records = ArrayList<Int>()
        play(game, fields = 3100) { g, n ->
            if (n == 2990) {
                // Gaps in the list, as after a chao put on a hat or ate a fruit. The game itself misses all but the first two.
                records += listOf(game.lay(seed, 0, 2, 0), game.lay(hat, 1, 4, 0), game.lay(hat, 3, 12, 5), game.lay(fruit, 1, 7, 3), game.lay(hat, 7, 10, 6, y = -500f))
            }
            if (n == 3000) g.saveAndLeave()
        }
        assertEquals(profile.saveStep, game.u16(profile.stageStep))
        for (record in records) assertEquals(profile.gardens[0], game.u16(record + w.area))
        assertEquals(13f, Float.fromBits(game.i32(records[2] + w.at)))
        assertEquals("a fruit without a size is thrown away", 701, game.u16(records[3] + w.state))
        assertEquals("a place under the garden is not a place", 0, game.i32(records[4] + w.at + 4))
        assertEquals("only what was there", 12, game.u16(records[2]))
    }

    @Test fun saveAndQuitLetsTheGameDropTheAnimalsFirst() {
        val game = FakeGame(profile)
        play(game, listOf(3, 4), fields = 3200) { g, n ->
            when (n) {
                3000 -> { assertEquals(2, game.i32(profile.stockCount)); g.saveAndLeave() }
                3090 -> { assertEquals(profile.playStep, game.u16(profile.stageStep)); game.write(profile.stockCount, 0, 4) }
                3099 -> assertEquals(profile.saveStep, game.u16(profile.stageStep))
            }
        }
    }

    @Test fun savesWhereTheGameNotesNothing() {
        val game = FakeGame(profile)
        play(game, fields = 3100) { g, n ->
            if (n >= 3000) game.write(game.chaoBss + profile.world.noted, 0, 4)
            if (n == 3000) g.saveAndLeave()
        }
        assertEquals(profile.saveStep, game.u16(profile.stageStep))
    }

    @Test fun saveAndQuitWorksFromThePauseMenuAndWaitsForAreaChanges() {
        val game = FakeGame(profile)
        play(game, fields = 3300) { g, n ->
            when (n) {
                3000 -> { game.write(profile.stageStep, 12, 2); g.saveAndLeave() }
                3100 -> { assertEquals(12, game.u16(profile.stageStep)); game.write(profile.stageStep, profile.pauseStep, 2) }
                3103 -> assertEquals(profile.saveStep, game.u16(profile.stageStep))
            }
        }
    }

    @Test fun saveAndQuitRefusesDuringARace() {
        val game = FakeGame(profile)
        val guide = play(game, fields = 3300) { g, n ->
            if (n == 3000) { game.write(game.chaoModule + profile.currentArea, profile.race, 4); g.saveAndLeave() }
        }
        assertTrue(guide.saveProblem!!.contains("race"))
        assertFalse(guide.locked)
        assertEquals(profile.playStep, game.u16(profile.stageStep))
    }

    @Test fun leavesARaceThroughTheGamesOwnPauseMenu() {
        val game = FakeGame(profile)
        var seen = 0
        val guide = play(game, fields = 3200) { g, n ->
            val step = game.u16(profile.stageStep)
            if (n == 2999) assertTrue("the game would pause", g.mayPause)
            if (n == 3000) { game.write(game.chaoModule + profile.currentArea, profile.race, 4); seen = game.pressesOn.size; g.leaveRace() }
            if (n > 3000) {
                val new = game.pressesOn.drop(seen).map { it.substringAfterLast(':').toInt() }
                seen = game.pressesOn.size
                if (step == profile.playStep && GardenGuide.START in new) game.write(profile.stageStep, profile.pauseStep, 2)
                if (step == profile.pauseStep && GardenGuide.A in new) { assertEquals(profile.pauseQuit, game.u8(profile.pauseRow)); game.write(profile.stageStep, 12, 2) }
            }
        }
        assertEquals("on the way to the lobby", 12, game.u16(profile.stageStep))
        assertFalse(guide.leavingRace)
        assertNull(guide.saveProblem)
    }

    @Test fun doesNotPauseWhereTheGameWouldNot() {
        for (lock in profile.pauseLocks) {
            val game = FakeGame(profile)
            val guide = play(game, fields = 3100) { _, n -> if (n == 3000) game.write(lock, 1, 1) }
            assertFalse(guide.mayPause)
        }
    }

    @Test fun givesTheButtonsBackWhenASaveHangs() {
        val game = FakeGame(profile)
        val guide = play(game, fields = 5000) { g, n -> if (n == 3000) g.saveAndLeave() }
        assertFalse(guide.saving)
        assertFalse(guide.locked)
        assertTrue(guide.saveProblem != null)
    }

    @Test fun showsTheGameWhenItNeedsThePlayer() {
        val several = FakeGame(profile, files = 3)
        assertFalse(play(several).loading)
        val stuck = FakeGame(profile)
        val guide = GardenGuide(profile, stuck, emptyList(), emptyList(), 0, { }, { _, _, _ -> }, { _, _ -> }, 99_999, Hero.SONIC, log = {})
        repeat(1000) { guide.onField() }
        assertTrue(guide.loading)
        repeat(1000) { guide.onField() }
        assertFalse(guide.loading)
    }

    @Test fun savingADroppedOffChaoDoesNotCloseTheGarden() {
        val game = FakeGame(profile)
        val guide = play(game, fields = 4000) { _, n -> if (n == 3000) game.write(game.chaoBss + profile.saved, 1, 4) }
        assertEquals(GardenPhase.CHAO_WORLD, guide.phase)
    }

    @Test fun aGardenThatEndsWithoutASaveSaysSo() {
        val game = FakeGame(profile)
        val guide = play(game, fields = 3200) { _, n -> if (n == 3000) game.openMenu() }
        assertEquals(GardenPhase.LEFT, guide.phase)
        assertFalse(guide.saved)
    }

    @Test fun hurriesOnlyUntilChaoWorldStarts() {
        val game = FakeGame(profile)
        var hurried = false
        play(game) { g, _ ->
            if (game.i32(profile.activeModule) == game.chaoModule && game.i32(profile.topMode) == profile.modeStage && g.fields > 0 && game.loadTimer < 29) assertFalse(g.hurry)
            else hurried = hurried || g.hurry
        }
        assertTrue(hurried)
        val stuck = GardenGuide(profile, object : GameMemory by game { override fun i32(address: Int) = 0 }, emptyList(), emptyList(), 0, { }, { _, _, _ -> }, { _, _ -> }, 99_999, Hero.SONIC, log = {})
        repeat(18_000) { stuck.onField() }
        assertFalse(stuck.hurry)
    }

    @Test fun thePlayerCannotUseTheMainMenu() {
        val game = FakeGame(profile)
        play(game) { g, _ ->
            val menu = game.i32(profile.topMode) == profile.modeMenu && game.i32(game.menuBss + profile.menuControl) == profile.menuMain
            if (menu && game.i32(game.module + profile.moduleManager) == game.returnsOne) assertTrue(g.locked)
            if (g.phase == GardenPhase.CHAO_WORLD) assertFalse(g.locked)
        }
    }

    @Test fun stopsWhenTheCodeIsNotWhereTheProfileSays() {
        val real = FakeGame(profile)
        val broken = object : GameMemory by real { override fun find(from: Int, to: Int, first: Int, second: Int) = 0 }
        val guide = GardenGuide(profile, broken, emptyList(), emptyList(), 0, { }, { _, _, _ -> }, real::button, 99_999, Hero.SONIC) { log += it }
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

    @Test fun writesTheWideCodeTheWayDolphinReadsIt() {
        val lines = profile.wideSettings.trim().lines()
        assertEquals(listOf("[Gecko]", "$16:9 Widescreen"), lines.take(2))
        assertEquals(listOf("[Gecko_Enabled]", "$16:9 Widescreen"), lines.takeLast(2))
        val code = lines.subList(2, lines.size - 2).map { l -> l.split(" ").map { it.toLong(16) } }
        assertTrue(code.all { it.size == 2 })
        // C2 lines say how many lines of new code follow. 04 lines stand alone.
        var i = 0
        while (i < code.size) {
            val kind = (code[i][0] shr 24).toInt()
            assertTrue("line $i", kind == 0xC2 || kind == 0x04)
            i += if (kind == 0xC2) 1 + code[i][1].toInt() else 1
        }
        assertEquals(code.size, i)
    }
}
