package app.emeraldgarden

import org.json.JSONObject

/** Where the app sends the game from its main menu. [ready] is asked until it says yes, and [open] then chooses the stage. */
class StageDoor(val ready: () -> Boolean, val open: () -> Unit)

/** Where a stage of SA2B keeps what the app needs, from the garden's profile. */
class StageMap(o: JSONObject) {
    val mission = o.hex("mission")
    /** 1 once the player has reached the goal or beaten the boss. */
    val cleared = o.hex("cleared")
    /** Not 0 sends the player to Chao World after the stage. */
    val chaoKey = o.hex("chaoKey")
    /** Not 0 takes the time and the rings of the stage before along. */
    val goesOn = o.hex("goesOn")
    /** Which story runs, or 0 for none. */
    val story = o.hex("story")
    /** One byte for each thing Sonic and Shadow find in the stages, such as the light shoes. Some stages cannot be done without them. */
    val upgrades = o.getJSONArray("upgrades").let { a -> List(a.length()) { parse(a.getString(it)) } }
    val minutes = o.hex("minutes")
    val seconds = o.hex("seconds")
    val lives = o.hex("lives")
    val rings = o.hex("rings")
    val startLives = o.getInt("startLives")
    /** The number of the last checkpoint, below 0 before the first. */
    val checkpoint = o.hex("checkpoint")
    /** Points to the player's work, which has the powers they picked up in [item]. */
    val player = o.hex("player")
    val item = o.hex("item")
    val invincible = o.hex("invincible")
    private val steps = o.getJSONObject("steps")
    val play = steps.getInt("play")
    val pause = steps.getInt("pause")
    val again = steps.getInt("again")
    val restart = steps.getInt("restart")
    val over = steps.numbers("over")
    val away = steps.numbers("away")
    private val defeated = o.getJSONObject("defeated")
    val function = defeated.hex("function")
    val code = defeated.hex("code")
    val box = defeated.hex("box")
    val homeX = defeated.hex("homeX")
    val homeZ = defeated.hex("homeZ")

    private companion object {
        fun parse(s: String): Int = java.lang.Long.decode(s).toInt()
        fun JSONObject.hex(key: String) = parse(getString(key))
        fun JSONObject.numbers(key: String) = getJSONArray(key).let { a -> List(a.length()) { a.getInt(it) } }
    }
}

/**
 * Takes SA2B from power-on into the stage of [act], as Sonic or Shadow, and reports what happens there. Call [onField] once per video field, while
 * the game stands still.
 *
 * Up to the main menu [GardenGuide] does it. From there the game starts the stage as its own Stage Map does, outside of any story and with no memory
 * card, so it has nothing to save or to ask. Every way out of a stage goes through a step of the game's own, which this watches: the goal, a beaten boss,
 * a death, the last one, a restart, a way to Chao World, and everything else that leads away. It never lets the game go on to another place.
 */
class StageGuide(private val p: GardenProfile, private val memory: GameMemory, private val act: Act, private val events: LevelEvents, press: (button: Int, down: Boolean) -> Unit,
    /** Asked on the main menu, until it says yes. */
    ready: () -> Boolean, private val log: (String) -> Unit) {
    private val m = p.stages
    private val way = GardenGuide(p, memory, emptyList(), emptyList(), 0, {}, { _, _, _ -> }, press, 0, Hero.SONIC, StageDoor({ (counts || waited()) && ready() }, ::open), log)
    @Volatile var phase = LevelPhase.STARTING; private set
    @Volatile var invincible = false
    @Volatile var checkpoints = 0; private set
    @Volatile var defeated = 0; private set
    /** What the player held at the end, or holds now. */
    @Volatile var rings = 0; private set
    val minutes get() = memory.u8(m.minutes)
    val seconds get() = memory.u8(m.seconds)
    val lives get() = if (phase == LevelPhase.STARTING) m.startLives else short(m.lives).coerceAtLeast(0)
    /** The stage is on the screen, and the player has the buttons. */
    val playing get() = phase == LevelPhase.PLAYING && doneAt == 0L
    /** Only the way there may run faster than the console, and not for ever if something goes wrong. */
    val hurry get() = phase == LevelPhase.STARTING && fields < HURRY_FIELDS
    var fields = 0L; private set
    private var jumpedAt = 0L
    private var doneAt = 0L
    /** The app's own instructions are in the game. */
    private var counts = false
    private var atMenu = 0
    private var count = 0
    private var lastStep = -1
    private var checkpoint = -1
    private var opened = false
    private var helped = false

    fun onField() {
        fields++
        if (!counts) countEnemies()
        when (phase) {
            LevelPhase.STARTING -> start()
            LevelPhase.PLAYING -> play()
            else -> Unit
        }
    }

    private fun start() {
        way.onField()
        if (way.jumped && jumpedAt == 0L) jumpedAt = fields
        if (jumpedAt != 0L && here() && memory.u16(p.stageStep) == m.play) {
            memory.write(m.lives, m.startLives, 2)
            if (counts) count = memory.i32(m.box)
            checkpoint = short(m.checkpoint)
            opened = false
            phase = LevelPhase.PLAYING
            log("in ${act.name}")
        } else if (jumpedAt != 0L && fields - jumpedAt > STAGE_FIELDS || fields > START_FIELDS || way.phase == GardenPhase.LEFT) {
            log("${act.name} did not start: mode ${memory.i32(p.topMode)}, step ${memory.u16(p.stageStep)}, stage ${memory.u16(p.stageNumber)}, ${way.phase}")
            phase = LevelPhase.STUCK
        }
    }

    /** A stage without drops is better than none. By the time of the main menu the function is there. */
    private fun waited(): Boolean {
        if (++atMenu == MENU_FIELDS) log("cannot count enemies: the function begins with %08X".format(memory.i32(m.function)))
        return atMenu >= MENU_FIELDS
    }

    private fun here() = memory.i32(p.topMode) == p.modeStage && memory.u16(p.stageNumber) == act.zone

    private fun open() {
        memory.write(p.stageNumber, act.zone, 2)
        memory.write(p.playerCharacter, act.act, 4)
        // As in the garden, and no story, so that no film comes before or after it.
        for (flag in listOf(p.playMode, p.twoPlayer, p.demoMode, p.stageEntryMode, p.transition, p.cast.special, m.mission, m.goesOn, m.chaoKey, m.story)) memory.write(flag, 0, 1)
        for (one in m.upgrades) memory.write(one, 1, 1)
        // Without a card the game neither saves nor asks about it.
        memory.write(p.saveCardChannel, -1, 4)
        log("sent to ${act.name}")
    }

    private fun play() {
        if (doneAt != 0L) { if (fields - doneAt >= END_FIELDS) phase = LevelPhase.CLEARED; return }
        val step = memory.u16(p.stageStep)
        val before = lastStep
        lastStep = step
        if (!here()) return over("the game went somewhere else")
        memory.write(m.chaoKey, 0, 1)
        news()
        // The sign of the last stage may still be up at first.
        val cleared = memory.u8(m.cleared) != 0
        if (!cleared) opened = true
        if (cleared && opened) {
            doneAt = fields
            return log("cleared with $rings rings")
        }
        if (step == m.play) { rings = short(m.rings).coerceAtLeast(0); help() }
        if (step == before) return
        when (step) {
            m.again, m.restart -> {
                log(if (step == m.again) "death" else "from the start")
                if (step == m.restart) checkpoint = -1
                events.death()
            }
            in m.over -> over("game over")
            in m.away -> over("step $step leads away")
        }
    }

    private fun over(why: String) {
        log(why)
        phase = LevelPhase.GAME_OVER
    }

    private fun news() {
        val now = if (counts) memory.i32(m.box) else count
        if (now != count) {
            // The box has room for the last eight.
            for (i in maxOf(count, now - 8) until now) {
                val home = memory.i32(m.box + 4 + (i and 7) * 4)
                defeated++
                events.enemyDefeated(if (home != 0) home else -1 - i)
            }
            count = now
        }
        val at = short(m.checkpoint)
        if (at != checkpoint) {
            if (at > checkpoint) { checkpoints++; log("checkpoint $at"); events.checkpoint() }
            checkpoint = at
        }
    }

    /** Holds the power of the invincibility box. The game's own one runs out by itself. */
    private fun help() {
        if (!invincible && !helped) return
        val player = memory.i32(m.player)
        if (player ushr 24 != 0x80 && player ushr 24 != 0x81) return
        val item = memory.u16(player + m.item)
        memory.write(player + m.item, if (invincible) item or m.invincible else item and m.invincible.inv(), 2)
        helped = invincible
    }

    /**
     * Puts a few instructions in front of what the game does for each defeated enemy, before that runs for the first time. They add one to the count
     * in the box and keep a number made of the place where the enemy was put, then do the instruction whose place they took, and go back.
     */
    private fun countEnemies() {
        val first = memory.i32(m.function)
        // It came back with a state.
        if (first == jump(m.function, m.code)) { counts = true; return }
        // The game is not in the memory yet, or is not the one the profile is about.
        if (first ushr 16 != MAKES_ROOM && first != SAVES_LINK) return
        val code = counter(m, first)
        memory.write(m.box, 0, 4)
        code.forEachIndexed { i, word -> memory.write(m.code + i * 4, word, 4) }
        memory.write(m.function, jump(m.function, m.code), 4)
        counts = true
        log("counting enemies")
    }

    /** The console is back in the middle of the stage, or at its start. False when it is not in the stage. */
    fun back(kept: JSONObject?): Boolean {
        if (!here() || memory.u16(p.stageStep).let { it != m.play && it != m.pause }) return false
        counts = memory.i32(m.function) == jump(m.function, m.code)
        count = if (counts) memory.i32(m.box) else 0
        checkpoint = short(m.checkpoint)
        checkpoints = kept?.getInt("checkpoints") ?: 0
        defeated = kept?.getInt("defeated") ?: 0
        rings = short(m.rings).coerceAtLeast(0)
        doneAt = 0
        lastStep = -1
        opened = false
        helped = true
        phase = LevelPhase.PLAYING
        return true
    }

    fun toJson(): JSONObject = JSONObject().put("checkpoints", checkpoints).put("defeated", defeated)

    private fun short(address: Int) = memory.u16(address).toShort().toInt()

    companion object {
        /** So long the player sees that they made it. The game shows its results much longer. */
        private const val END_FIELDS = 240
        private const val HURRY_FIELDS = 18_000L
        private const val STAGE_FIELDS = 5400
        private const val START_FIELDS = HURRY_FIELDS
        private const val MENU_FIELDS = 60
        /** mflr r0: how a function of the game begins, which was made with an old compiler. */
        private const val SAVES_LINK = 0x7C0802A6
        /** stwu r1, any(r1): the same from a newer one. */
        private const val MAKES_ROOM = 0x9421

        internal fun jump(from: Int, to: Int) = 0x48000000 or ((to - from) and 0x03FFFFFC)

        /** r4 is the EnemyWork. r0, r11 and r12 are free where a function begins. */
        internal fun counter(m: StageMap, first: Int): List<Int> {
            val code = listOf(
                0x3D800000 or (m.box ushr 16),             // lis    r12, box
                0x618C0000 or (m.box and 0xFFFF),          // ori    r12, r12, box
                0x816C0000.toInt(),                        // lwz    r11, 0(r12)
                0x556016FA,                                // rlwinm r0, r11, 2, 27, 29
                0x396B0001,                                // addi   r11, r11, 1
                0x916C0000.toInt(),                        // stw    r11, 0(r12)
                0x7D8C0214,                                // add    r12, r12, r0
                0x81640000.toInt() or m.homeX,             // lwz    r11, x(r4)
                0x80040000.toInt() or m.homeZ,             // lwz    r0, z(r4)
                0x7D6B0278,                                // xor    r11, r11, r0
                0x916C0004.toInt(),                        // stw    r11, 4(r12)
                first,
            )
            return code + jump(m.code + code.size * 4, m.function + 4)
        }
    }
}
