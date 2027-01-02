package app.emeraldgarden.haul

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

class HaulTest {
    @get:Rule val folder = TemporaryFolder()
    private val config = HaulConfig(File("../config/haul.json").readText())
    private fun haul(seed: Int = 1, start: Snapshot = Snapshot.EMPTY) = Haul(config, Random(seed), start)

    @Test fun everyEnemyDropsOneItem() {
        for (seed in 1..50) {
            val h = haul(seed)
            for (n in 1..config.slots) { h.enemyDefeated(n); assertEquals(n, h.slots.size) }
            h.enemyDefeated(99)
            assertEquals(config.slots, h.slots.size)
        }
    }

    @Test fun dropsEveryKindAndRepeatsWithTheSameSeed() {
        val all = (1..3000).flatMap { s -> haul(s).also { it.enemyDefeated(1) }.finish() }
        assertEquals((config.animals + config.rareAnimals).toSet(), all.filter { it.type == ItemType.ANIMAL }.map { it.name }.toSet())
        assertEquals(config.crystals.toSet(), all.filter { it.type == ItemType.CRYSTAL }.map { it.name }.toSet())
        assertEquals(0.5, all.count { it.type == ItemType.ANIMAL } / all.size.toDouble(), 0.04)
        fun run() = haul(7).also { h -> repeat(9, h::enemyDefeated) }.finish()
        assertEquals(run(), run())
    }

    /** Over many acts, with real randomness, every animal comes up as often as any other, and so does every crystal. */
    @Test fun everyAnimalIsAsLikelyAsAnyOther() {
        assertEquals("no animal is listed twice", config.animals.size + config.rareAnimals.size, (config.animals + config.rareAnimals).toSet().size)
        val all = (1..30_000).flatMap { Haul(config, Random.Default).also { h -> repeat(config.slots, h::enemyDefeated) }.finish() }
        val rare = config.rareAnimalPercent / 100
        for ((type, names, share) in listOf(Triple(ItemType.ANIMAL, config.animals, 1 - rare), Triple(ItemType.ANIMAL, config.rareAnimals, rare), Triple(ItemType.CRYSTAL, config.crystals, 1.0))) {
            val counts = all.filter { it.type == type }.groupingBy { it.name }.eachCount()
            val fair = all.size / 2.0 * share / names.size
            // More than six times the usual spread, so chance alone does not fail this.
            for (name in names) assertEquals(name, 1.0, counts.getValue(name) / fair, maxOf(0.1, 6.5 / Math.sqrt(fair)))
        }
    }

    @Test fun anEnemyPaysOnce() {
        val h = haul()
        assertTrue(h.enemyDefeated(5))
        assertFalse(h.enemyDefeated(5))
        assertEquals(1, h.slots.size)
    }

    @Test fun deathGoesBackToTheCheckpoint() {
        val h = haul()
        repeat(3, h::enemyDefeated)
        h.checkpoint()
        val kept = h.finish()
        h.enemyDefeated(10)
        assertEquals(listOf(true, true, true, false), h.slots.map { it.banked })
        h.death()
        assertEquals(kept, h.finish())
        assertTrue("an enemy beaten after the checkpoint pays again", h.enemyDefeated(10))
        assertFalse("one beaten before it does not", h.enemyDefeated(2))
        h.death(); h.death()
        assertEquals(kept, h.finish())
    }

    @Test fun deathBeforeAnyCheckpointLosesAll() {
        val h = haul()
        repeat(3, h::enemyDefeated)
        h.death()
        assertTrue(h.slots.isEmpty())
    }

    /** Which slots a new drop changed. Two drops can be the same item, so look at the lost "safe" mark. */
    private fun Haul.replacedBy(enemy: Int): List<Int> {
        checkpoint()
        enemyDefeated(enemy)
        return slots.indices.filter { !slots[it].banked }
    }

    @Test fun aFullHaulReplacesTheLastSlotThatIsNotLocked() {
        val h = haul()
        repeat(9, h::enemyDefeated)
        assertNull("there is room", h.slots.nextOut(config.slots))
        h.enemyDefeated(9)
        assertEquals(9, h.slots.nextOut(config.slots))
        assertEquals(listOf(9), h.replacedBy(20))
        assertEquals("again the last one", listOf(9), h.replacedBy(21))
        h.lock(9); h.lock(8); h.lock(3)
        assertEquals(listOf(7), h.replacedBy(22))
        h.lock(9)
        assertEquals("unlocked again", listOf(9), h.replacedBy(23))
        for (i in 0..9) if (!h.slots[i].locked) h.lock(i)
        assertNull(h.slots.nextOut(config.slots))
        assertEquals("all locked, so the drop is lost", emptyList<Int>(), h.replacedBy(24))
        assertFalse("but it was paid", h.enemyDefeated(24))
        h.lock(50)
        assertEquals(10, h.slots.size)
    }

    @Test fun aDeathBringsReplacedItemsBackAndKeepsLocks() {
        val h = haul()
        repeat(10, h::enemyDefeated)
        h.lock(2)
        h.checkpoint()
        val before = h.finish()
        h.lock(4); h.lock(2)
        repeat(3) { h.enemyDefeated(30 + it) }
        h.lock(9)
        h.death()
        assertEquals(before, h.finish())
        assertTrue(h.slots.all { it.banked })
        assertEquals("the lock on the lost drop goes with it", listOf(4), h.slots.indices.filter { h.slots[it].locked })
        h.checkpoint()
        val later = haul(9, Snapshot.fromJson(h.banked.toJson()))
        // The serials only tell items of one run apart.
        assertEquals(h.slots.map { it.copy(serial = 0) }, later.slots.map { it.copy(serial = 0) })
        assertEquals("every item has its own serial", h.slots.size, h.slots.map { it.serial }.toSet().size)
    }

    @Test fun anUnfinishedActKeepsItsCheckpoint() {
        val journal = Journal(File(folder.root, "journal"))
        val h = haul()
        repeat(4, h::enemyDefeated)
        h.checkpoint()
        journal.saveAttempt("ehz1", h.banked)
        val again = haul(2, Journal(File(folder.root, "journal")).attempt("ehz1"))
        assertEquals(h.finish(), again.finish())
        assertFalse(again.enemyDefeated(3))
        assertNull(journal.lastCleared)
        journal.actCleared("ehz1", again.finish(), 0)
        assertEquals("ehz1", journal.lastCleared)
        assertEquals(Snapshot.EMPTY, journal.attempt("ehz1"))
        assertEquals(again.finish(), journal.pending)
    }

    private fun card(garden: Int, main: Int = garden) = CardMark("garden $garden", "main $main")

    @Test fun ringsAddUpUntilTheMainSaveHasThem() {
        val file = File(folder.root, "journal")
        val journal = Journal(file)
        journal.actCleared("x", items(2), 45)
        journal.actCleared("y", emptyList(), 100)
        assertEquals(145, Journal(file).rings)
        journal.visit(2, 145, card(1))
        Journal(file).visitEnded(card(1))
        assertEquals("nothing was saved", 145, journal.rings)

        journal.visit(2, 145, card(1))
        journal.visitEnded(card(2, main = 1))
        assertEquals("a crash between the two saves", 145 to 0, journal.rings to journal.pending.size)

        journal.visit(0, 145, card(2, main = 1))
        journal.visitEnded(card(2))
        journal.visitEnded(card(3))
        assertEquals(0, journal.rings)
    }

    @Test fun readsAJournalFromBeforeRings() {
        val file = File(folder.root, "journal")
        file.writeText("""{"pending":["animal:seal"],"attempts":{},"visit":{"count":1,"card":"old"}}""")
        val journal = Journal(file)
        assertEquals(0 to 0, journal.rings to journal.emblems + journal.special.size)
        journal.visitEnded(card(1))
        assertEquals(0, journal.pending.size)
    }

    private fun items(n: Int) = (1..n).map { Item(ItemType.ANIMAL, "a$it") }

    @Test fun itemsLeaveOnlyAfterTheGardenSaved() {
        val file = File(folder.root, "journal")
        val journal = Journal(file)
        journal.actCleared("x", items(12), 0)
        journal.visit(10, 0, card(1))
        assertEquals("a crash in the garden loses nothing", 12, Journal(file).pending.size)
        Journal(file).visitEnded(card(1))
        assertEquals(12, journal.pending.size)
        assertFalse(journal.visiting)

        journal.visit(10, 0, card(1))
        Journal(file).visitEnded(card(2))
        assertEquals("a crash after the save duplicates nothing", items(12).drop(10), journal.pending)
        journal.visitEnded(card(3))
        assertEquals(2, journal.pending.size)
        assertEquals("x", journal.lastCleared)
    }

    @Test fun itemsSonicStillCarriedStay() {
        val journal = Journal(File(folder.root, "journal"))
        journal.actCleared("x", items(5), 0)
        journal.visit(5, 0, card(1))
        journal.visitEnded(card(2), left = 2)
        assertEquals(items(5).drop(3), journal.pending)
    }

    @Test fun aTraitDrawsItsAnimalsAndCrystals() {
        assertEquals(setOf("swim", "fly", "run", "power"), config.traits.keys)
        for ((name, trait) in config.traits) {
            assertTrue(name, config.animals.containsAll(trait.animals) && config.crystals.containsAll(trait.crystals) && trait.animals.isNotEmpty() && trait.crystals.isNotEmpty())
            val all = (1..2000).flatMap { s -> Haul(config, Random(s), Snapshot.EMPTY, name).also { h -> repeat(config.slots, h::enemyDefeated) }.finish() }
            val fits = all.count { it.name in if (it.type == ItemType.ANIMAL) trait.animals else trait.crystals } / all.size.toDouble()
            assertTrue("$name $fits", fits in 0.77..0.88)
            assertEquals("as many animals as ever", 0.5, all.count { it.type == ItemType.ANIMAL } / all.size.toDouble(), 0.03)
            assertTrue("the others still come", all.map { it.name }.toSet().containsAll(config.animals + config.crystals))
        }
    }

    @Test fun aBossBringsMoreEggs() {
        val random = Random(4)
        val won = List(100_000) { config.special.roll(random, boss = true).type }.groupingBy { it }.eachCount().mapValues { it.value / 100_000.0 }
        assertEquals(0.25, won.getValue(ItemType.EGG), 0.006)
        assertEquals("the others keep their share of the rest", 7.5, won.getValue(ItemType.FRUIT) / won.getValue(ItemType.HAT), 0.4)
    }

    @Test fun theMachineKeepsItsOdds() {
        val n = 200_000
        val random = Random(4)
        val won = List(n) { config.special.roll(random) }
        fun share(type: ItemType) = won.count { it.type == type } / n.toDouble()
        assertEquals(0.75, share(ItemType.FRUIT), 0.01)
        for (rare in listOf(ItemType.SEED to 0.10, ItemType.HAT to 0.10, ItemType.EGG to 0.05)) assertEquals(rare.second, share(rare.first), 0.003)
        val eggs = won.filter { it.type == ItemType.EGG }.groupingBy { config.special.rarity(it) }.eachCount().mapValues { it.value / (n * 0.05) }
        assertEquals(0.70, eggs.getValue("common"), 0.05)
        assertEquals(0.07, eggs.getValue("rare"), 0.02)
        assertTrue(eggs.getValue("legendary") < 0.03)
        assertEquals("everything can come up", config.special.all.toSet(), won.toSet())
    }

    @Test fun specialItemsWaitAndEmblemsStay() {
        val file = File(folder.root, "journal")
        val journal = Journal(file)
        val hat = Item(ItemType.HAT, "apple")
        val egg = Item(ItemType.EGG, "white egg")
        for (won in listOf(hat, null, egg, hat, null)) journal.actCleared("x", items(1), 0, won)
        assertEquals("one for each act", 5, Journal(file).emblems)
        assertEquals(listOf(hat, egg, hat), Journal(file).special)

        journal.visit(0, 0, card(1), listOf(egg, hat))
        Journal(file).visitEnded(card(1, main = 2))
        assertEquals("the garden was not saved", 3, journal.special.size)
        journal.visit(0, 0, card(1), listOf(egg, hat))
        Journal(file).visitEnded(card(2))
        assertEquals(listOf(hat), journal.special)
        assertEquals(5, journal.emblems)
        assertEquals(5, journal.pending.size)
    }

    @Test fun ringsAndEmblemsStopAtTheirLimits() {
        val journal = Journal(File(folder.root, "journal"), config.maxRings, config.maxEmblems)
        repeat(249) { journal.actCleared("x", emptyList(), 400) }
        assertEquals(249 to 99_600, journal.emblems to journal.ringTotal)
        journal.actCleared("x", emptyList(), 400)
        journal.actCleared("x", emptyList(), 400)
        assertEquals(250 to 99_999, journal.emblems to journal.ringTotal)
    }

    @Test fun theRingTotalFollowsTheGame() {
        val journal = Journal(File(folder.root, "journal"))
        journal.actCleared("x", emptyList(), 100)
        journal.visit(0, 100, card(1))
        journal.visitEnded(card(1), total = 5100)
        assertEquals("not saved", 100, journal.ringTotal)
        journal.visit(0, 100, card(1))
        journal.visitEnded(card(2), total = 4600) // had 5000, and spent 500
        assertEquals(4600, journal.ringTotal)
        journal.actCleared("x", emptyList(), 50)
        assertEquals(4650, journal.ringTotal)
        journal.visit(0, 50, card(2))
        journal.visitEnded(card(3)) // a crash after the save: nobody read the total
        assertEquals(4650 to 0, journal.ringTotal to journal.rings)
    }

    @Test fun theTinyGardenSpendsTheSameRings() {
        val file = File(folder.root, "journal")
        val journal = Journal(file)
        journal.actCleared("x", emptyList(), 100)
        journal.visit(0, 100, card(1)); journal.visitEnded(card(2), total = 5000)
        assertFalse(journal.tinyJoined)
        journal.tinyRings(25) // its own, from before
        assertEquals(true to 5025, Journal(file).run { tinyJoined to ringTotal })
        journal.tinyRings(-1000)
        assertEquals(4025 to -975, journal.ringTotal to journal.rings)
        journal.actCleared("y", emptyList(), 50)
        assertEquals(4075, journal.ringTotal)
        // SA2B had 5000 and gives 925 back. In the visit the tiny garden spends 75 more, and SA2B 1000.
        journal.visit(0, -925, card(2))
        journal.tinyRings(-75)
        assertEquals("before SA2B saved", 4000, journal.ringTotal)
        Journal(file).visitEnded(card(2))
        assertEquals("a crash", 4000 to -1000, journal.ringTotal to journal.rings)
        journal.visit(0, -1000, card(2))
        journal.visitEnded(card(3), total = 3000)
        assertEquals(3000 to 0, journal.ringTotal to journal.rings)
        journal.tinyRings(-9999)
        assertEquals("never below nothing", 0, journal.ringTotal)
        journal.tinyRings(200_000)
        assertEquals(99_999, journal.ringTotal)
        journal.tinyRings(-9)
        assertEquals(99_990, journal.ringTotal)
    }

    @Test fun ringsOfTheTinyGardenGoIntoTheJournalTogether() {
        val file = File(folder.root, "journal")
        val slip = RingSlip(Journal(file))
        slip.turn(null)
        assertFalse(file.exists())
        slip.turn(12)
        assertEquals("the first ones at once", 12, Journal(file).ringTotal)
        repeat(5) { slip.turn(1); repeat(10) { slip.turn(0) } }
        assertEquals(12, Journal(file).ringTotal)
        repeat(30) { slip.turn(0) }
        assertEquals(17, Journal(file).ringTotal)
        slip.turn(-7); slip.flush(); slip.flush()
        assertEquals(10, Journal(file).ringTotal)
        val again = RingSlip(Journal(file)); again.turn(0); again.flush()
        assertEquals(10, Journal(file).ringTotal)
    }

    @Test fun onePurseForBothGardens() {
        val p = RingPurse(1000, 99_999)
        assertEquals(1000, p.tiny)
        assertEquals(0 to 1040, p.turn(1000, 40, false) to p.game)
        assertEquals("bought at the black market", -300 to 740, p.turn(740, 0, false) to p.game)
        assertEquals("both at once", 10 to 690, p.turn(750, -60, false) to p.game)
        // The chao from the tiny garden brings its 690 rings, then a sale, which counts.
        p.turn(690, 0, true)
        assertEquals(0 to 690, p.turn(690 + 690, 0, true) to p.game)
        assertEquals(1, p.refused)
        assertEquals(80 to 770, p.turn(770, 0, true) to p.game)
        repeat(1800) { p.turn(770, 0, false) }
        assertEquals("long after the link it is a real one", 770 to 1540, p.turn(1540, 0, false) to p.game)
        val rich = RingPurse(150_000, 99_999)
        assertEquals(99_999, rich.tiny)
        assertEquals("still more than the tiny one shows", 60 to 149_940, rich.turn(150_000, -60, false) to rich.game)
        val poor = RingPurse(50, 99_999)
        assertEquals("spent in both at the same moment", 0, poor.turn(10, -40, false).let { poor.game })
    }

    @Test fun remembersTheLevelsPlayed() {
        val file = File(folder.root, "journal")
        file.writeText("""{"pending":[],"attempts":{},"lastCleared":"a"}""")
        val journal = Journal(file)
        assertEquals("from an older version", listOf("a"), journal.recent)
        for (act in listOf("b", "c", "a", "d")) journal.levelStarted(act)
        assertEquals(listOf("b", "c", "a", "d"), Journal(file).recent)
        journal.levelSkipped("d")
        assertEquals(listOf("b", "c", "a"), Journal(file).recent)
    }

    @Test fun clearingKnocksALevelOffTheListUntilItBeginsAnew() {
        val file = File(folder.root, "journal")
        file.writeText("""{"pending":[],"attempts":{},"lastCleared":"a","cleared":["a","b"]}""")
        val journal = Journal(file)
        assertEquals("from an older version", setOf("a", "b"), journal.knockedOut)
        journal.levelStarted("c")
        assertEquals("only played", setOf("a", "b"), journal.knockedOut)
        journal.actCleared("c", emptyList(), 0, null)
        journal.actCleared("other game", emptyList(), 0, null)
        journal.newRound(listOf("a", "b", "c"))
        assertEquals(setOf("other game"), Journal(file).knockedOut)
        assertEquals("they stay open in the level select", setOf("a", "b", "c", "other game"), Journal(file).cleared)
    }

    @Test fun remembersWhichLevelsWereCleared() {
        val file = File(folder.root, "journal")
        val journal = Journal(file)
        journal.actCleared("a", emptyList(), 0, null)
        journal.actCleared("b", emptyList(), 0, null)
        journal.levelStarted("c")
        assertEquals(setOf("a", "b"), Journal(file).cleared)
        // An older version kept no list. What it played and did not leave unfinished counts.
        file.writeText("""{"pending":[],"attempts":{"c":{"items":[],"defeated":[]}},"lastCleared":"a","recent":["b","c","a"]}""")
        assertEquals(setOf("a", "b"), Journal(file).cleared)
        file.writeText("""{"pending":[],"attempts":{}}""")
        assertEquals(emptySet<String>(), Journal(file).cleared)
    }

    /** Rings in the lobby and items in a garden, with nothing saved in between. */
    private fun Journal.visit(count: Int, rings: Int, card: CardMark, special: List<Item> = emptyList()) {
        ringsHandedOver(rings, card)
        itemsHandedOver(count, card, special)
    }

    @Test fun aSaveBetweenRingsAndItemsLosesNothing() {
        val journal = Journal(File(folder.root, "journal"))
        journal.actCleared("x", items(3), 100)
        // The kindergarten saves the garden before Sonic has the items, and then the app dies.
        journal.ringsHandedOver(100, card(1))
        journal.itemsHandedOver(3, card(2, main = 1))
        journal.visitEnded(card(2, main = 1))
        assertEquals(3 to 100, journal.pending.size to journal.rings)
        // The same, but both are saved in the end.
        journal.ringsHandedOver(100, card(1))
        journal.itemsHandedOver(3, card(2, main = 1))
        journal.visitEnded(card(3, main = 2))
        assertEquals(0 to 0, journal.pending.size to journal.rings)
    }

    @Test fun whatMadeRoomWaitsOnceTheGardenIsSavedWithoutIt() {
        val file = File(folder.root, "journal")
        val journal = Journal(file)
        val old = Item(ItemType.ANIMAL, "phoenix")
        journal.actCleared("x", items(3), 0)
        // Not saved: the old one still lies in the garden.
        journal.itemsHandedOver(3, card(1), back = listOf(old))
        journal.visitEnded(card(1))
        assertEquals(items(3), journal.pending)
        // Saved, and the app only finds out at the next start.
        journal.itemsHandedOver(3, card(1), back = listOf(old))
        Journal(file).visitEnded(card(2))
        assertEquals(listOf(old), Journal(file).pending)
    }

    @Test fun leavingFromTheLobbyKeepsTheItems() {
        val journal = Journal(File(folder.root, "journal"))
        journal.actCleared("x", items(3), 100)
        journal.ringsHandedOver(100, card(1))
        journal.visitEnded(card(2), total = 1300)
        assertEquals(3 to 0, journal.pending.size to journal.rings)
        assertEquals(1300, journal.ringTotal)
    }

    /** A level left in the middle goes on with the same items, and a death after that goes back to the same checkpoint. */
    @Test fun goesOnInTheMiddle() {
        val haul = Haul(config, Random(4))
        repeat(3) { haul.enemyDefeated(it) }
        haul.lock(1)
        haul.checkpoint()
        repeat(2) { haul.enemyDefeated(10 + it) }
        val again = Haul(config, Random(5), org.json.JSONObject(haul.toJson().toString()), null)
        assertEquals(haul.slots, again.slots)
        assertEquals(haul.banked, again.banked)
        assertFalse(again.enemyDefeated(1))
        assertFalse(again.enemyDefeated(11))
        again.death()
        assertEquals(haul.slots.take(3), again.slots)
        assertTrue(again.enemyDefeated(11))
    }
}
