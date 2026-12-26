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
    private fun haul(enemies: Int, seed: Int = 1, start: Snapshot = Snapshot.EMPTY) = Haul(config, enemies, Random(seed), start)

    @Test fun dropsMatchTheRate() {
        fun mean(enemies: Int, beaten: Int) = (1..4000).map { seed -> haul(enemies, seed).also { h -> repeat(beaten, h::enemyDefeated) }.slots.size }.average()
        assertEquals(4.5, mean(32, 16), 0.15)
        assertEquals(1.0, mean(9, 1), 0.0)
        assertEquals(2.0, mean(2, 1), 0.0)
        assertEquals(0.0, mean(0, 5), 0.0)
        assertEquals(1.5, mean(6, 1), 0.04)
    }

    @Test fun dropsEveryKindAndRepeatsWithTheSameSeed() {
        val all = (1..3000).flatMap { s -> haul(9, s).also { it.enemyDefeated(1) }.finish() }
        assertEquals(config.animals.toSet(), all.filter { it.type == ItemType.ANIMAL }.map { it.name }.toSet())
        assertEquals(config.crystals.toSet(), all.filter { it.type == ItemType.CRYSTAL }.map { it.name }.toSet())
        assertEquals(0.5, all.count { it.type == ItemType.ANIMAL } / all.size.toDouble(), 0.04)
        fun run() = haul(9, 7).also { h -> repeat(9, h::enemyDefeated) }.finish()
        assertEquals(run(), run())
    }

    @Test fun anEnemyPaysOnce() {
        val h = haul(9)
        assertTrue(h.enemyDefeated(5))
        assertFalse(h.enemyDefeated(5))
        assertEquals(1, h.slots.size)
    }

    @Test fun deathGoesBackToTheCheckpoint() {
        val h = haul(9)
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
        val h = haul(9)
        repeat(3, h::enemyDefeated)
        h.death()
        assertTrue(h.slots.isEmpty())
    }

    @Test fun aFullHaulOffersASwap() {
        val h = haul(9)
        repeat(10, h::enemyDefeated)
        h.checkpoint()
        assertNull(h.waiting)
        repeat(2) { h.enemyDefeated(20 + it) }
        val first = h.waiting!!
        h.tick(1.0)
        assertEquals(0.75, h.waitingLeft, 1e-9)
        val before = h.finish()
        h.swap(3)
        assertEquals(before.toMutableList().also { it[3] = first }, h.finish())
        assertFalse(h.slots[3].banked)
        assertNotNull("the second one waits its turn", h.waiting)
        assertEquals(1.0, h.waitingLeft, 1e-9)
        h.tick(4.0)
        assertNull(h.waiting)
        h.swap(1)
        h.death()
        assertEquals("a death brings the swapped item back", before, h.finish())
        assertEquals(10, h.slots.size)
    }

    @Test fun anUnfinishedActKeepsItsCheckpoint() {
        val journal = Journal(File(folder.root, "journal"))
        val h = haul(9)
        repeat(4, h::enemyDefeated)
        h.checkpoint()
        journal.saveAttempt("ehz1", h.banked)
        val again = haul(9, 2, Journal(File(folder.root, "journal")).attempt("ehz1"))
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
        journal.visitStarted(2, 145, card(1))
        Journal(file).visitEnded(card(1))
        assertEquals("nothing was saved", 145, journal.rings)

        journal.visitStarted(2, 145, card(1))
        journal.visitEnded(card(2, main = 1))
        assertEquals("a crash between the two saves", 145 to 0, journal.rings to journal.pending.size)

        journal.visitStarted(0, 145, card(2, main = 1))
        journal.visitEnded(card(2))
        journal.visitEnded(card(3))
        assertEquals(0, journal.rings)
    }

    @Test fun readsAJournalFromBeforeRings() {
        val file = File(folder.root, "journal")
        file.writeText("""{"pending":["animal:seal"],"attempts":{},"visit":{"count":1,"card":"old"}}""")
        val journal = Journal(file)
        assertEquals(0, journal.rings)
        journal.visitEnded(card(1))
        assertEquals(0, journal.pending.size)
    }

    private fun items(n: Int) = (1..n).map { Item(ItemType.ANIMAL, "a$it") }

    @Test fun itemsLeaveOnlyAfterTheGardenSaved() {
        val file = File(folder.root, "journal")
        val journal = Journal(file)
        journal.actCleared("x", items(12), 0)
        journal.visitStarted(10, 0, card(1))
        assertEquals("a crash in the garden loses nothing", 12, Journal(file).pending.size)
        Journal(file).visitEnded(card(1))
        assertEquals(12, journal.pending.size)
        assertFalse(journal.visiting)

        journal.visitStarted(10, 0, card(1))
        Journal(file).visitEnded(card(2))
        assertEquals("a crash after the save duplicates nothing", items(12).drop(10), journal.pending)
        journal.visitEnded(card(3))
        assertEquals(2, journal.pending.size)
        assertEquals("x", journal.lastCleared)
    }

    @Test fun itemsSonicStillCarriedStay() {
        val journal = Journal(File(folder.root, "journal"))
        journal.actCleared("x", items(5), 0)
        journal.visitStarted(5, 0, card(1))
        journal.visitEnded(card(2), left = 2)
        assertEquals(items(5).drop(3), journal.pending)
    }
}
