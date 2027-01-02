package app.emeraldgarden

import org.json.JSONObject

/** The console's work RAM after the last frame, big-endian. Writes reach the game before the next frame. */
interface GameRam {
    fun u8(address: Int): Int
    fun u16(address: Int): Int
    fun write(address: Int, value: Int, size: Int)
}

/** Not a part of [GameRam] itself: as a default method there it was missing on the device. */
fun GameRam.u32(address: Int): Int = u16(address) shl 16 or u16(address + 2)

enum class LevelPhase {
    /** On the way to the act. Hide the game and run it as fast as it goes. */
    STARTING,
    PLAYING,
    /** The score has been counted. Stop the game here, before it loads the act it would play next. */
    CLEARED,
    GAME_OVER,
    /** The act never began. */
    STUCK,
    /** The game itself crashed: it stands still, or its memory makes no sense any more. */
    BROKEN,
}

/** What happens to the player during an act. */
interface LevelEvents {
    fun enemyDefeated(spawnId: Int)
    fun checkpoint()
    fun death()
}

/**
 * Starts the act it is told to and reports what happens in it. Call [onFrame] after every frame.
 *
 * From power-on it presses Start until the game begins a level. Then it writes the act it wants and asks the game to load
 * it, exactly as the game does at the end of an act. A CD game waits for the app's word instead, see [Profile.request].
 *
 * A defeated enemy is an object slot that held an enemy last frame and holds the explosion now.
 */
class LevelGuide(private val p: Profile, private val ram: GameRam, private val events: LevelEvents, private val log: (String) -> Unit) {
    lateinit var act: Act; private set
    var phase = LevelPhase.STARTING; private set
    /** The guide is holding Start. */
    var pressStart = false; private set
    var invincible = false
    /** Who plays. Changes with [start]. */
    var runner = Runner.SONIC; private set
    val checkpoints get() = act.passed(lastCheckpoint)
    var defeated = 0; private set
    /** What the player last held while the act ran. The game may clear its own count on the frame that ends the act. */
    var rings = 0; private set

    private val cheat = Invincible(p, ram)
    private val lastId = IntArray(p.slots)
    private val lastSpawn = IntArray(p.slots)
    private var primed = false
    private var asked = false
    private var frames = 0
    private var lastCheckpoint = 0
    private var dead = false
    private var lastCount = 0
    private var still = 0
    /** Frames since a CD game left the act. */
    private var leaving = 0
    /** The game did not finish its step in the last frame. */
    var behind = false
        private set

    /** The game went on to its ending. */
    private var ended = false

    /** Goes to [act], from power-on or from the end of another act. [loaded] tells that the app just put the game back to the start of the last one. */
    fun start(act: Act, loaded: Boolean = false, runner: Runner = Runner.SONIC) {
        this.act = act
        this.runner = p.runner(act, runner)
        val wasPlaying = phase == LevelPhase.PLAYING
        phase = LevelPhase.STARTING
        asked = false
        frames = 0
        ended = false
        // After an act the game is about to load its own next one. Ask before it gets there.
        // An act given up while its title card is still up is different: the game is loading it and would forget the request, so it waits.
        if (mode() == p.levelMode && !(titleCard() && (wasPlaying || loaded))) ask()
    }

    /** The app put the game back to the start of the act. */
    fun restarted() {
        phase = LevelPhase.PLAYING
        begin()
    }

    /** The app put the game back into the middle of [act], where [kept] of [toJson] was true. */
    fun resumed(act: Act, kept: JSONObject) {
        this.act = act
        runner = p.runner(act, Runner.of(kept.getString("runner")))
        restarted()
        lastCheckpoint = kept.getInt("checkpoint")
        defeated = kept.getInt("defeated")
        dead = kept.getBoolean("dead")
        log("went on with ${act.name} as ${runner.label}")
    }

    fun toJson(): JSONObject = JSONObject().put("runner", runner.id).put("checkpoint", lastCheckpoint).put("defeated", defeated).put("dead", dead)

    fun onFrame() {
        behind = false
        when (phase) {
            LevelPhase.STARTING -> starting()
            LevelPhase.PLAYING -> playing()
            else -> Unit
        }
    }

    private fun mode() = ram.u8(p.gameMode) and p.titleCardFlag.inv()
    private fun titleCard() = ram.u8(p.gameMode) and p.titleCardFlag != 0
    private fun inAct() = ram.u8(p.shownAct) == act.zone && ram.u8(p.shownAct + 1) == act.act
    /** How far along the act the player is, from 0 to 1. */
    val progress get() = act.progress(ram.u16(p.player.x), inNext = p.shownAct != p.zone && ram.u8(p.act) != act.act)
    /** The act is over in a way the game does not come back from by itself: its ending, its title screen, or a crash. */
    val needsReset get() = ended || phase == LevelPhase.GAME_OVER || phase == LevelPhase.BROKEN

    private fun starting() {
        frames++
        pressStart = false
        when {
            p.request != 0 && mode() != p.levelMode -> if (mode() == p.waitMode && !asked) ask()
            mode() != p.levelMode -> pressStart = frames % START_EVERY < START_HELD
            // A paused game does not look at the request until it goes on.
            !titleCard() && asked && ram.u16(p.paused) != 0 -> pressStart = frames % START_EVERY < START_HELD
            // What is left of the screen before stays out of sight.
            titleCard() && inAct() -> if (!p.fadesFirst || ram.u16(p.frameCounter) == 0) {
                ram.write(p.lives, p.startLives, 1)
                phase = LevelPhase.PLAYING
                log("start ${act.name} as ${runner.label}")
                begin()
            }
            !titleCard() && !asked -> ask()
        }
        if (phase == LevelPhase.STARTING && frames > START_LIMIT) {
            log("the game did not start ${act.name}: mode %02X zone %02X act %d".format(ram.u8(p.gameMode), ram.u8(p.zone), ram.u8(p.act)))
            phase = LevelPhase.STUCK
        }
    }

    private fun ask() {
        asked = true
        if (p.request != 0) {
            for ((address, value) in p.choose(runner)) ram.write(address, value, 2)
            ram.write(p.request, REQUEST or (act.zone shl 8) or act.act, 2)
            // A level that runs ends when it has to load again and no lives are left.
            if (mode() == p.levelMode) { ram.write(p.lives, 0, 1); ram.write(p.restart, 1, 2) }
            return
        }
        ram.write(p.zone, act.zone, 1)
        ram.write(p.act, act.act, 1)
        if (p.shownAct != p.zone) ram.write(p.shownAct, act.zone shl 8 or act.act, 2)
        ram.write(p.lastCheckpoint, 0, 1)
        for ((address, value) in p.choose(runner)) ram.write(address, value, 2)
        for (address in p.clear) ram.write(address, 0, 1)
        ram.write(p.restart, 1, 2)
    }

    private fun begin() {
        primed = false
        lastCheckpoint = 0
        dead = false
        still = 0
        leaving = 0
        defeated = 0
        rings = 0
        cheat.reset(act.carrier)
    }

    private fun playing() {
        val mode = mode()
        if (mode == p.levelMode) for ((address, value) in p.hold) if (ram.u16(address) != value) ram.write(address, value, 2)
        if (mode == p.specialStageMode) { primed = false; return }
        if (mode == p.endingMode && act.next(runner) == Profile.ENDING) { ended = true; return end(LevelPhase.CLEARED) }
        if (mode != p.levelMode) return end(LevelPhase.GAME_OVER)
        // The game picks the next act only once the score has been counted.
        if (!inAct()) {
            if (act.leadsTo(ram.u16(p.shownAct))) return end(LevelPhase.CLEARED)
            // A CD game counts on to its own next act first, and then says that the act is over.
            if (p.request != 0 && titleCard() && ++leaving < STILL_LIMIT) return
            return broken("the game went to zone %02X act %d".format(ram.u8(p.shownAct), ram.u8(p.shownAct + 1)))
        }
        if (titleCard()) {
            primed = false
            still = 0
            // Time travel leads to another map of the same act.
            if (p.request != 0) cheat.reset(act.carrier)
            return
        }
        val count = ram.u16(p.frameCounter)
        behind = primed && count == lastCount && ram.u16(p.paused) == 0
        still = if (count == lastCount && ram.u16(p.paused) == 0) still + 1 else 0
        lastCount = count
        if (still >= STILL_LIMIT) return broken("the game stands still")
        rings = ram.u16(p.rings)

        if (invincible && cheat.onFrame()) log("kept alive at x %04X y %04X".format(ram.u16(p.player.x), ram.u16(p.player.y)))
        val routine = ram.u8(p.player.routine)
        if (routine >= p.player.dead && !dead) {
            dead = true
            log("died at x %04X".format(ram.u16(p.player.x)))
            events.death()
        } else if (routine < p.player.dead) dead = false

        val checkpoint = ram.u8(p.lastCheckpoint) and 0x7F
        if (checkpoint > lastCheckpoint) {
            lastCheckpoint = checkpoint
            log("checkpoint $checkpoint")
            events.checkpoint()
        }
        objects()
    }

    private fun broken(why: String) {
        log("$why: restart %04X, lives %d, rings %d, frame %04X, player routine %d x %04X y %04X".format(
            ram.u16(p.restart), ram.u8(p.lives), ram.u16(p.rings), ram.u16(p.frameCounter), ram.u8(p.player.routine), ram.u16(p.player.x), ram.u16(p.player.y)))
        end(LevelPhase.BROKEN)
    }

    private fun end(how: LevelPhase) {
        phase = how
        log(how.name.lowercase().replace('_', ' '))
    }

    private fun objects() {
        for (i in 0 until p.slots) {
            val at = p.tableStart + i * p.stride
            val id = id(at)
            if (primed && id in p.becomes && lastId[i] !in p.becomes && lastId[i] != 0) exploded(lastId[i], lastSpawn[i], ram.u8(at + p.statusOffset))
            lastId[i] = id
            lastSpawn[i] = if (id != 0) spawn(at, id) else 0
            for ((unwanted, routine) in p.removeObjects) if (id == unwanted && ram.u8(at + p.routineOffset) == routine) {
                for (offset in 0 until p.stride step 2) ram.write(at + offset, 0, 2)
                lastId[i] = 0
            }
        }
        primed = true
    }

    private fun id(at: Int) = if (p.longIds) ram.u32(at + p.idOffset) else ram.u8(at + p.idOffset)

    /** What tells this enemy from the others in the act, or 0. A part of an enemy counts as that enemy. */
    private fun spawn(at: Int, id: Int): Int {
        val own = if (p.partId == null || id != p.partId) number(at) else 0
        if (own != 0 || (p.partId != null && id != p.partId)) return own
        val parent = ram.u16(at + p.parentOffset)
        return if (parent in p.tableStart until p.tableStart + p.slots * p.stride) number(parent) else 0
    }

    private fun number(at: Int): Int {
        val list = p.spawnList ?: return ram.u8(at + p.spawnOffset)
        val place = ram.u16(at + p.spawnOffset)
        // The map of the next act may come in before this one is over, and starts counting anew.
        return if (place in list) (ram.u8(p.act) shl 12) + place - list.first + 1 else 0
    }

    private fun exploded(id: Int, spawn: Int, status: Int) {
        val where = "object %02X spawn %02X x %04X".format(id, spawn, ram.u16(p.player.x))
        when {
            p.enemyIds?.contains(id) == false -> log("not on the list: $where")
            status and p.byPlayer == 0 -> log("blew itself up: $where")
            spawn == 0 && !act.enemiesHaveIds -> {
                defeated++
                log("defeated $where")
                events.enemyDefeated(NO_ID + defeated)
            }
            // Without a spawn ID it cannot be told from others, and could pay for ever.
            spawn == 0 -> log("no spawn ID: $where")
            else -> {
                defeated++
                log("defeated $where")
                events.enemyDefeated(spawn)
            }
        }
    }

    private companion object {
        const val REQUEST = 0x8000
        /** Above every spawn ID. */
        const val NO_ID = 0x100000
        const val START_EVERY = 30
        const val START_HELD = 4
        /** One minute of the game's time. */
        const val START_LIMIT = 3600
        /** Three seconds. The longest a level is busy without running a frame is far shorter. */
        const val STILL_LIMIT = 180
    }
}

/**
 * Keeps the player alive: nothing can hurt them, air and time never run out, and what kills outright, such as a pit,
 * puts them back where they last stood.
 */
class Invincible(private val p: Profile, private val ram: GameRam) {
    private class Place(val x: Int, val y: Int, val artTile: Int, val solidBits: Int)
    private val safe = ArrayDeque<Place>()
    private var frame = 0
    private var lastRescue = -RESCUE_GAP
    private var carrier = 0
    /** The zone and act whose map is loaded. */
    private var map = 0

    /** [carrier] is the object the player rides through the act, or 0. */
    fun reset(carrier: Int) {
        this.carrier = carrier
        safe.clear()
        lastRescue = frame - RESCUE_GAP
    }

    /** True when the player had just died and was put back. */
    fun onFrame(): Boolean {
        frame++
        val o = p.player
        val v = p.invincible
        val routine = ram.u8(o.routine)
        // Another map has other places.
        if (ram.u16(p.zone) != map) { map = ram.u16(p.zone); safe.clear() }
        if (ram.u8(p.timerMinute) >= v.lastMinute && ram.u8(p.timerSecond) >= v.lastSecond) ram.write(p.timerSecond, v.backToSecond, 1)
        if (routine == o.dead) return rescue()
        if (routine != o.playing) return false
        ram.write(o.safeTime, v.safeTime, v.safeTimeSize)
        ram.write(o.air, v.air, 1)
        val standing = ram.u8(o.status) and (o.inAir or o.rolling or o.onObject) == 0 && ram.u8(o.heldBy) == 0
        if (standing && frame % REMEMBER_EVERY == 0) {
            safe.addLast(Place(ram.u16(o.x), ram.u16(o.y), ram.u16(o.artTile), ram.u16(o.solidBits)))
            if (safe.size > PLACES) safe.removeFirst()
        }
        return false
    }

    private fun rescue(): Boolean {
        // Dead again right after a rescue means that place was not safe. Go further back.
        if (frame - lastRescue < RESCUE_GAP && safe.size > 1) safe.removeLast()
        val place = onCarrier() ?: safe.lastOrNull() ?: return false
        lastRescue = frame
        val o = p.player
        ram.write(o.x, place.x, 2)
        ram.write(o.y, place.y, 2)
        ram.write(o.artTile, place.artTile, 2)
        ram.write(o.solidBits, place.solidBits, 2)
        for (speed in listOf(o.xSpeed, o.ySpeed, o.groundSpeed)) ram.write(speed, 0, 2)
        ram.write(o.animation, o.walking, 1)
        ram.write(o.status, o.inAir, 1)
        ram.write(o.heldBy, 0, 1)
        ram.write(p.scrollLock, 0, 1)
        ram.write(o.safeTime, p.invincible.safeTime, p.invincible.safeTimeSize)
        ram.write(o.routine, o.playing, 1)
        return true
    }

    /** Just above what carries the player. Every object keeps its place where the player does. */
    private fun onCarrier(): Place? {
        if (carrier == 0) return null
        val o = p.player
        val at = (0 until p.slots).map { p.tableStart + it * p.stride }.firstOrNull { (if (p.longIds) ram.u32(it + p.idOffset) else ram.u8(it + p.idOffset)) == carrier } ?: return null
        return Place(ram.u16(at + o.x - o.base), ram.u16(at + o.y - o.base) - ABOVE_CARRIER, ram.u16(o.artTile), ram.u16(o.solidBits))
    }

    private companion object {
        const val ABOVE_CARRIER = 0x30
        const val REMEMBER_EVERY = 15
        const val PLACES = 8
        const val RESCUE_GAP = 120
    }
}
