package app.emeraldgarden.phase0

import java.nio.ByteBuffer

enum class KillKind {
    /** A listed enemy, the first time it is defeated in this act. */
    NEW,
    /** A listed enemy that already counted, for example after a death. */
    REPEAT,
    /** Something not on the profile's enemy list turned into an explosion. */
    UNLISTED,
}

data class Kill(val kind: KillKind, val objectId: Int, val spawnId: Int, val zone: Int, val act: Int, val playerX: Int)

/**
 * Finds defeated enemies by comparing the object table between frames: a slot that held an enemy and now holds the
 * explosion was a kill. Call [update] once per emulated frame. Allocates only when there is something to report.
 */
class KillDetector(private val profile: Profile) {
    private val slots = (profile.tableEnd - profile.tableStart) / profile.stride
    private val lastId = IntArray(slots)
    private val lastSpawn = IntArray(slots)
    private val counted = HashSet<Int>()
    private var primed = false

    var zone = -1; private set
    var act = -1; private set
    /** Different enemies defeated in the current act. */
    var found = 0; private set

    fun update(ram: ByteBuffer, onKill: (Kill) -> Unit) {
        val mode = ram.u8(profile.gameMode)
        if (mode != profile.levelMode) {
            primed = false
            // The title card is the same act starting again. Any other screen ends the act.
            if (mode != profile.levelMode or profile.titleCardFlag) newAct(-1, -1)
            return
        }
        val z = ram.u8(profile.zone)
        val a = ram.u8(profile.act)
        if (z != zone || a != act) {
            newAct(z, a)
            primed = false
        }
        for (i in 0 until slots) {
            val at = profile.tableStart + i * profile.stride
            val id = ram.u8(at + profile.idOffset)
            val was = lastId[i]
            if (primed && id == profile.becomes && was != 0 && was != profile.becomes) onKill(kill(was, lastSpawn[i], ram))
            lastId[i] = id
            lastSpawn[i] = ram.u8(at + profile.spawnOffset)
        }
        primed = true
    }

    private fun kill(id: Int, spawn: Int, ram: ByteBuffer): Kill {
        val kind = when {
            id !in profile.enemyIds -> KillKind.UNLISTED
            // Spawn 0 means the game does not track this one, so it cannot be told apart from others like it.
            spawn != 0 && !counted.add(spawn) -> KillKind.REPEAT
            else -> KillKind.NEW
        }
        if (kind == KillKind.NEW) found++
        return Kill(kind, id, spawn, zone, act, ram.u16(profile.playerX))
    }

    private fun newAct(z: Int, a: Int) {
        zone = z
        act = a
        found = 0
        counted.clear()
    }
}

fun ByteBuffer.u8(at: Int): Int = get(at).toInt() and 0xFF
fun ByteBuffer.u16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)
