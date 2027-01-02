package app.emeraldgarden

/** The game's memory, big-endian. Addresses are the console's. */
interface GameMemory {
    fun u8(address: Int): Int
    fun u16(address: Int): Int
    fun i32(address: Int): Int
    /** Writes the low [size] bytes of [value]. False when the address is not in memory. */
    fun write(address: Int, value: Int, size: Int): Boolean
    /** The first place in [from, to) holding these two words, or 0. */
    fun find(from: Int, to: Int, first: Int, second: Int): Int
}

enum class GardenPhase(val text: String) {
    STARTING("Starting the game"),
    LOADING_SAVE("Loading your save"),
    CHOOSE_FILE("Choose your save file on the game screen"),
    MAKING_SAVE("Making your garden save"),
    NO_SAVE("The game could not make a save. Press A on the game screen to try again."),
    LOADING_CHAO_WORLD("Loading Chao World"),
    CHAO_WORLD("In Chao World"),
    LEFT("Closing the garden"),
}

/**
 * Takes the game from power-on to the lobby of Chao World as Sonic. Call [onField] once per video field, while the game
 * stands still.
 *
 * Up to the main menu it presses the buttons a player would, checking the menu's own state each time, so the game loads
 * the save itself. Then it makes the menu report "start a stage" with Chao World chosen, which is how the menu ends when
 * a player picks it on the Stage Map. The game's own code does all the loading and saving.
 *
 * From the lobby the player walks on alone. The rings join the game's total there already, because the black market can
 * come before a garden. The items wait for the first garden the player enters, whichever that is, and go into Sonic's
 * hands once it is the current area. Entering an area with full hands makes the game
 * forget everything on the garden floor, so they must not be there sooner. The game then drops them at his feet. The
 * floor has a fixed number of places. What is left there from before makes room and comes back to the app, and what does
 * not fit is never handed over.
 *
 * Special items go onto the list of things the player bought at the black market. The game drops those right after the
 * animals and keeps in its own save what it has not dropped yet.
 *
 * It ends at [GardenPhase.LEFT], when the player has left Chao World and the game has saved. Stop the game there, before
 * it reaches the menu: this app opens the garden, not the rest of SA2B.
 */
class GardenGuide(
    private val p: GardenProfile,
    private val memory: GameMemory,
    private val items: List<Int>,
    private val special: List<MarketItem>,
    /** Rings to add to the game's total, or below 0 to take from it: the player spent them in the tiny garden. */
    private val rings: Int,
    /** The game is about to get this many rings, maybe 0. When this returns, that is on the disk. */
    private val onRings: (Int) -> Unit,
    /**
     * The same for this many of the items, the first ones, and the special items at these places in the list. The items in
     * [back] come off the garden floor to make room.
     */
    private val onItems: (items: Int, special: List<Int>, back: List<Int>) -> Unit,
    private val press: (button: Int, down: Boolean) -> Unit,
    /** The app adds rings only up to here. A total that is already higher stays as it is. */
    private val ringCap: Int,
    /** Who goes to the garden. */
    private val wanted: Hero,
    /** Go here and not to the garden. Then nothing above is of use, and the guide is done once the game has left its menu. */
    private val stage: StageDoor? = null,
    private val log: (String) -> Unit,
) {
    @Volatile var phase = GardenPhase.STARTING; private set
    /** The game wrote both of its save files on the way out. */
    @Volatile var saved = false; private set
    @Volatile var stock = 0; private set
    /** How many items Sonic was given. */
    @Volatile var delivered = 0; private set
    /** How many came off the garden floor to make room. They wait for the next visit. */
    @Volatile var tookBack = 0; private set
    /** Which special items the game got, by their place in the list. */
    @Volatile var deliveredSpecial = emptyList<Int>(); private set
    /** How many rings were added, and the game's total now. The total counts only once [ringsKnown]. */
    @Volatile var deliveredRings = 0; private set
    @Volatile var ringTotal = 0; private set
    /** Sonic is in Chao World, and the game's ring total was read. */
    @Volatile var ringsKnown = false; private set
    /** Sonic went into a garden and got what fits. */
    @Volatile var handedOver = false; private set
    /** The floor could not be read, so nothing was handed over. */
    @Volatile var floorUnknown = false; private set
    @Volatile var fields = 0L; private set
    /** The player reached Chao World. */
    @Volatile var visited = false; private set
    /** Sonic is walking in the lobby or a garden: no pause, no other game, no loading. */
    var walking = false; private set
    /** The game would open its pause menu now if the player pressed Start. */
    val mayPause get() = pauseField != 0L && fields - pauseField <= 1
    @Volatile private var pauseField = 0L
    val inRace get() = area == p.race
    /** On the way out of a race, through the game's own pause menu, which nobody sees. */
    @Volatile var leavingRace = false; private set
    private var raceFields = 0
    /** The game's number of the place Sonic is in. */
    var area = -1; private set
    /** Only the way to Chao World may run faster than the console, and not for ever if something goes wrong. */
    val hurry get() = !inChaoWorld && fields < HURRY_FIELDS && loading
    /** On the way and getting on by itself. False when nothing has changed for a while, so the player can look and help. */
    val loading get() = fields - lastChange < STALL_FIELDS &&
        (phase == GardenPhase.STARTING || phase == GardenPhase.LOADING_SAVE || phase == GardenPhase.MAKING_SAVE || phase == GardenPhase.LOADING_CHAO_WORLD)
    /** The game was asked to save and leave, and has not finished. */
    @Volatile var saving = false; private set
    /** Who really went: [wanted], or the one the game makes in their place when its code is not what the app expects. */
    @Volatile var hero = wanted; private set
    /** Why the last [saveAndLeave] did not work. */
    @Volatile var saveProblem: String? = null; private set
    /** On the main menu the player's buttons must do nothing, or they could start the rest of the game. */
    @Volatile var locked = false; private set

    /** Where this character's stock is, from Sonic's. */
    private val side get() = if (p.cast.dark(hero)) p.stockDark else 0
    private var held: Int? = null
    private var pressTimer = 0
    @Volatile private var inChaoWorld = false
    @Volatile private var lastChange = 0L
    private var saveFields = 0
    private var noteFields = 0
    private val floor = GardenFloor(p, memory, log)
    private var menuSettled = 0
    private var menuWithoutSave = 0
    private var saveTries = 0
    /** The game has left its menu for where the app sent it. */
    var jumped = false; private set
    private val seen = HashMap<String, Int>()

    fun onField() {
        if (phase == GardenPhase.LEFT) return
        fields++
        walking = false
        releaseWhenDue()
        val mode = watch("mode", memory.i32(p.topMode))
        stock = memory.i32(p.stockCount + side)
        val module = memory.i32(p.activeModule)
        when {
            // The opening movie plays before the title.
            (mode == p.modeLogos || mode == p.modeMovie) && !jumped -> tap(START)
            mode == p.modeMenu && nameIs(module, p.menuName) -> if (inChaoWorld) leave(false) else if (!jumped) menu(module)
            (mode == p.modeStageStart || mode == p.modeStage) && nameIs(module, p.chaoName) -> chaoWorld(module)
        }
    }

    private fun menu(module: Int) {
        val control = memory.i32(p.moduleBss) + p.menuControl
        val screen = watch("menu screen", memory.i32(control))
        val state = memory.i32(control + 4)
        if (screen != p.menuMain) menuSettled = 0
        locked = screen == p.menuMain
        when (screen) {
            p.menuTitle -> tap(START)
            p.menuFiles -> chooseFile(module, state)
            p.menuMain -> {
                // Leaving Chao World also writes the main save, so never go there without one loaded.
                if (memory.i32(p.saveCardChannel) < 0) {
                    phase(GardenPhase.NO_SAVE)
                    if (++menuWithoutSave >= NO_SAVE_FIELDS) leave(false)
                }
                else if (++menuSettled >= SETTLE_FIELDS) goToChaoWorld(module)
            }
        }
    }

    private fun chooseFile(module: Int, state: Int) {
        val panel = memory.i32(module - p.menuHeader + p.menuCardPanel)
        val files = memory.i32(panel + p.panelFileCount)
        when (state) {
            p.filesCard -> { if (phase == GardenPhase.STARTING) phase(GardenPhase.LOADING_SAVE); tap(A) }
            p.filesFile -> when {
                // The first visit. The game stands on "new file" and makes one at a press, and there is none it could write over.
                files == 0 && memory.u8(panel + p.panelNewFile) != 0 && saveTries < SAVE_TRIES -> {
                    phase(GardenPhase.MAKING_SAVE)
                    if (tap(A)) saveTries++
                }
                files == 0 -> phase(GardenPhase.NO_SAVE)
                files == 1 && memory.u8(panel + p.panelNewFile) == 0 -> { phase(GardenPhase.LOADING_SAVE); tap(A) }
                else -> phase(GardenPhase.CHOOSE_FILE)
            }
            // The choices are load, cancel, delete, and it opens on cancel. Only help with the file we picked.
            p.filesConfirm -> if (phase == GardenPhase.LOADING_SAVE) when (memory.u8(panel + p.panelChoice)) {
                0 -> tap(A)
                1 -> tap(LEFT)
            }
        }
    }

    private fun goToChaoWorld(module: Int) {
        // Some function in the game that just returns 1, the menu's "start a stage" answer.
        val returnsOne = memory.find(p.codeStart, p.codeEnd, LI_R3_1, BLR)
        if (returnsOne == 0 || memory.i32(module + p.moduleManager) == 0) {
            if (menuSettled == SETTLE_FIELDS) log("cannot start the garden: the game's code is not where the profile says")
            return
        }
        if (stage != null) {
            if (!stage.ready()) return
            release()
            stage.open()
            memory.write(p.nextMode, p.modeStageStart, 4)
            memory.write(module + p.moduleManager, returnsOne, 4)
            jumped = true
            return
        }
        release()
        memory.write(p.stageNumber, p.chaoStage, 2)
        hero = if (letIn(wanted)) wanted else p.cast.base(wanted)
        memory.write(p.playerCharacter, p.cast.number(hero), 4)
        for (flag in listOf(p.playMode, p.twoPlayer, p.demoMode, p.stageEntryMode, p.transition)) memory.write(flag, 0, 1)
        memory.write(p.nextMode, p.modeStageStart, 4)
        memory.write(module + p.moduleManager, returnsOne, 4)
        jumped = true
        log("sent ${hero.title} to Chao World")
        phase(GardenPhase.LOADING_CHAO_WORLD)
    }

    /**
     * Makes the game accept [hero]. Amy and three others only come when two players race, so the function that makes the
     * player first asks for two players. The app takes out that one question, and only when the code around it is what the
     * game's source says: load "two players", go on to X if it is 0, load "special", go on to the same X if it is 0.
     */
    private fun letIn(hero: Hero): Boolean {
        val c = p.cast
        val create = c.create(hero)
        if (create == null) { memory.write(c.special, 0, 1); return true }
        val code = List(CREATE_WORDS) { memory.i32(create + it * 4) }
        fun load(from: Int, offset: Int) = (from until code.size).firstOrNull { code[it] and LOAD_BYTE_MASK == LOAD_BYTE or offset }
        fun branch(from: Int) = (from until minOf(from + 5, code.size)).firstOrNull { code[it] and 0xFFFF0003.toInt() == BRANCH_IF_ZERO }
        fun target(at: Int) = at * 4 + code[at].toShort()
        val asks = load(0, c.twoPlayerOffset)
        val first = asks?.let { branch(it + 1) }
        val special = first?.let { load(it + 1, c.specialOffset) }?.takeIf { it - first <= 4 }
        val second = special?.let { branch(it + 1) }
        if (first == null || second == null || target(first) != target(second) || !memory.write(create + first * 4, NOP, 4)) {
            log("cannot bring ${hero.title}: the game's code is not what the profile says")
            memory.write(c.special, 0, 1)
            return false
        }
        memory.write(c.special, 1, 1)
        return true
    }

    private fun chaoWorld(module: Int) {
        inChaoWorld = true
        locked = saving || leavingRace
        val current = watch("area", memory.i32(module + p.currentArea))
        area = current
        // The game always begins in the lobby. Before that the area is -1.
        if (jumped && current == p.lobby && !ringsKnown) {
            handOverRings()
            ringTotal = memory.i32(p.ringTotal)
            ringsKnown = true
        }
        if (ringsKnown && current in p.gardens && !handedOver) {
            log("chose garden $current")
            handOverItems()
            handedOver = true
        }
        if (ringsKnown) ringTotal = watch("rings", memory.i32(p.ringTotal))
        val step = watch("stage step", memory.u16(p.stageStep))
        if (ringsKnown && step == p.playStep) {
            visited = true
            walking = !saving && (current == p.lobby || current in p.gardens)
            phase(GardenPhase.CHAO_WORLD)
        }
        if (leavingRace) leaveRace(step)
        else if (ringsKnown && step == p.playStep && !saving && p.pauseLocks.all { memory.u8(it) == 0 }) pauseField = fields
        watch("items carried", stock)
        // During play for the doors, which the game's own code handles, and in the pause menu, which has the way out.
        if (ringsKnown && current in p.gardens && (step == p.pauseStep || step == p.playStep && fields % NOTE_EVERY == 0L)) floor.noteMissed(current)
        val bss = memory.i32(p.moduleBss)
        val busy = watch("save busy", memory.i32(bss + p.saveBusy))
        val written = watch("saved", memory.i32(bss + p.saved))
        // "Saved" is only the Chao file. The game stays busy until the main save is written too, and then leaves.
        if (jumped && step in p.leaveSteps && busy == 0) leave(written == 1)
        else if (saving) save(current, step, busy, memory.i32(bss + p.world.noted) == 1)
    }

    /** The save is loaded by now, so the total is the player's own. */
    private fun handOverRings() {
        val total = memory.i32(p.ringTotal)
        val sane = total in 0..p.ringMax
        if (!sane) return log("kept the rings: the total $total is not where the profile says")
        onRings(rings)
        if (rings == 0) return
        deliveredRings = if (rings < 0) maxOf(rings, -total) else minOf(rings, ringCap - total).coerceAtLeast(0)
        memory.write(p.ringTotal, total + deliveredRings, 4)
        log("added $deliveredRings of $rings rings to $total")
    }

    private fun handOverItems() {
        val room = makeRoom()
        val give = items.take(room.places)
        val bought = boughtThatFit()
        if (give.isEmpty() && bought.isEmpty()) return
        onItems(give.size, bought, room.back)
        if (bought.isNotEmpty()) {
            val b = p.bought
            val bss = memory.i32(p.moduleBss)
            val had = memory.i32(bss + b.count)
            // The list first and the count last.
            bought.forEachIndexed { i, which ->
                memory.write(bss + b.list + (had + i) * 2, special[which].category, 1)
                memory.write(bss + b.list + (had + i) * 2 + 1, special[which].id, 1)
            }
            memory.write(bss + b.count, had + bought.size, 4)
            deliveredSpecial = bought
            log("gave the game ${bought.size} of ${special.size} special items")
        }
        if (give.isEmpty()) return
        for (record in room.take) {
            memory.write(record + p.world.area, p.floorFree, 2)
            memory.write(record, p.floorFree, 2)
        }
        tookBack = room.back.size
        if (tookBack > 0) log("took ${room.back} off the floor to make room")
        // The items first and the count last. The game drops the last one first, so what it did not get to is the newest.
        give.asReversed().forEachIndexed { i, kind ->
            memory.write(p.stockFirst + side + i * p.stockStride, kind, 4)
            memory.write(p.stockFirst + side + i * p.stockStride + p.stockTimer, 0, 4)
        }
        memory.write(p.stockCount + side, give.size, 4)
        stock = give.size
        delivered = give.size
        log("gave ${hero.title} ${give.size} of ${items.size} items")
    }

    /** [places] for new items, once the records in [take] are free. The items [back] were in them. */
    private class Room(val places: Int, val take: List<Int> = emptyList(), val back: List<Int> = emptyList())

    /**
     * The save has 10 places for animals and Chaos Drives on the ground of all gardens together. Those that already lie
     * there go back to the app when the new ones need their places, and come along next time. The garden is still loading
     * at this moment, so the game has not put them there yet. One that is there already stays.
     */
    private fun makeRoom(): Room {
        if (items.isEmpty()) return Room(0)
        val card = if (memory.i32(p.saveCardChannel) == 1) 1 else 0
        val at = memory.i32(p.moduleBss) + p.floorItems + card * p.floorCard
        val records = List(p.floorCount) { at + it * p.floorStride }
        fun kind(record: Int) = memory.u16(record).toShort().toInt()
        fun place(record: Int) = memory.u16(record + p.world.area)
        log("on the floor ${records.map(::kind)}, in ${records.map { place(it).toShort() }}")
        if (records.any { kind(it) != p.floorFree && kind(it) !in 0..p.maxKind }) {
            floorUnknown = true
            log("kept the items: the floor is not where the profile says")
            return Room(0)
        }
        val (free, used) = records.partition { kind(it) == p.floorFree }
        val wanted = minOf(p.stockMax, items.size, p.floorCount)
        // First those the game is about to throw away because they have no garden, then those in this garden.
        val take = used.filter { !floor.isThere(ANIMALS, it) }
            .sortedBy { when (place(it)) { !in p.gardens -> 0; area -> 1; else -> 2 } }
            .let { can -> can.take(maxOf(wanted - free.size, can.count { place(it) !in p.gardens })) }
        return Room(minOf(wanted, free.size + take.size), take, take.map(::kind)).also { if (it.places == 0) log("kept the items: the floor is full") }
    }

    /** The special items there is room for, by the rules the black market follows before it sells something. */
    private fun boughtThatFit(): List<Int> {
        if (special.isEmpty()) return emptyList()
        val b = p.bought
        val bss = memory.i32(p.moduleBss)
        val had = memory.i32(bss + b.count)
        val listed = if (had in 0..b.max) List(had) { memory.u8(bss + b.list + it * 2) } else null
        if (listed == null || listed.any { it !in b.categories }) {
            log("kept the special items: the list $had $listed is not where the profile says")
            return emptyList()
        }
        val record = bss + p.saveRecord + (if (memory.i32(p.saveCardChannel) == 1) 1 else 0) * p.floorCard
        val room = b.categories.mapValues { (number, category) ->
            (if (number == b.egg) placesForEggs(record) else placesOnFloor(record, number, category)) - listed.count { it == number }
        }.toMutableMap()
        log("bought before $listed, room for $room")
        val give = ArrayList<Int>()
        special.forEachIndexed { i, item ->
            val free = room[item.category] ?: 0
            if (free > 0 && had + give.size < b.max) { give += i; room[item.category] = free - 1 }
        }
        return give
    }

    private fun placesOnFloor(record: Int, number: Int, c: GardenProfile.Category): Int {
        val kinds = List(c.places) { memory.u16(record + c.floor + it * p.floorStride).toShort().toInt() }
        if (kinds.any { it != p.floorFree && it !in 0..c.maxId }) {
            log("kept category $number: its floor items are not where the profile says")
            return 0
        }
        // The game throws away what has no garden before it drops anything new.
        return kinds.indices.count { kinds[it] == p.floorFree || memory.u16(record + c.floor + it * p.floorStride + p.world.area) !in p.gardens }
    }

    /** An egg needs a free place among the chao, and the game keeps some free for gardens that are not open yet. */
    private fun placesForEggs(record: Int): Int {
        val b = p.bought
        val chao = (0 until b.chaoCount).count { memory.u8(record + b.chaoType + it * b.chaoStride) != 0 }
        val flags = memory.i32(record + b.flags)
        return b.chaoCount - chao - b.gardens.count { flags and it == 0 } * b.closedGarden
    }

    /** Goes back to the lobby the way the pause menu's own "quit" does in a race. Call from any thread. */
    fun leaveRace() {
        raceFields = 0
        leavingRace = true
    }

    private fun leaveRace(step: Int) {
        val n = raceFields++
        when {
            n >= RACE_FIELDS || step != p.playStep && step != p.pauseStep -> {
                press(START, false)
                press(A, false)
                leavingRace = false
                log(if (n >= RACE_FIELDS) "could not leave the race" else "left the race")
            }
            step == p.playStep -> { press(A, false); press(START, n % 20 < 4) }
            else -> { press(START, false); memory.write(p.pauseRow, p.pauseQuit, 1); press(A, n % 20 in 8..11) }
        }
    }

    /**
     * Saves and leaves the way the pause menu's own "quit" does. Call from any thread while [visited]. It ends at
     * [GardenPhase.LEFT], or with a [saveProblem].
     */
    fun saveAndLeave() {
        if (saving) return
        saveProblem = null
        saveFields = 0
        noteFields = 0
        saving = true
    }

    /**
     * The game notes what lies in the garden, and what the player bought, only in the pause step. So this goes there
     * first, as a player does, and on to the save step once that is done. Going straight there loses everything that came
     * onto the floor during this visit. Not every area has something to note, so it does not wait long.
     */
    private fun save(area: Int, step: Int, busy: Int, noted: Boolean) {
        if (area == p.race && step != p.saveStep) return stopSaving("The game cannot save during a race. Finish or leave the race first.")
        // The player's buttons are off, so the pause menu cannot open or close in between.
        if (busy == 0 && step == p.playStep && (stock <= 0 || area !in p.gardens || saveFields >= DROP_FIELDS)) {
            log("asked the game to save and leave")
            memory.write(p.pauseRows, 2, 1)
            memory.write(p.stageStep, p.pauseStep, 2)
        } else if (busy == 0 && step == p.pauseStep && (noted || ++noteFields >= NOTE_FIELDS)) {
            if (!noted) log("the game noted nothing")
            memory.write(p.stageStep, p.saveStep, 2)
        }
        if (++saveFields >= SAVE_FIELDS) stopSaving("The game has not finished saving. Check the game screen, it may be asking something.")
    }

    private fun stopSaving(why: String) {
        saving = false
        locked = false
        log("not saved: $why")
        saveProblem = why
    }

    private fun leave(gameSaved: Boolean) {
        saved = gameSaved
        locked = true
        phase(GardenPhase.LEFT)
    }

    private fun nameIs(module: Int, name: String): Boolean {
        if (module ushr 28 != 8) return false
        return name.indices.all { memory.u8(module + it) == name[it].code }
    }

    private fun phase(to: GardenPhase) {
        if (phase == to) return
        phase = to
        log(to.name.lowercase().replace('_', ' '))
    }

    /** Logs each change of a value, for the report. */
    private fun watch(name: String, value: Int): Int {
        if (seen.put(name, value) != value) {
            lastChange = fields
            log("$name $value")
        }
        return value
    }

    /** One short press, then a pause so the game sees each press as new. */
    private fun tap(button: Int): Boolean {
        if (pressTimer > 0) return false
        press(button, true)
        held = button
        pressTimer = HOLD_FIELDS + PAUSE_FIELDS
        return true
    }

    private fun releaseWhenDue() {
        if (pressTimer > 0 && --pressTimer <= PAUSE_FIELDS) release()
    }

    private fun release() {
        held?.let { press(it, false) }
        held = null
    }

    companion object {
        // Dolphin's GameCube pad numbers.
        const val A = 0
        const val START = 5
        const val LEFT = 8
        private const val HOLD_FIELDS = 6
        private const val PAUSE_FIELDS = 24
        private const val SETTLE_FIELDS = 60
        private const val NO_SAVE_FIELDS = 300
        private const val SAVE_TRIES = 4
        /** Five minutes of the console's time. The Thor needed under two. */
        private const val STALL_FIELDS = 1800
        private const val SAVE_FIELDS = 1200
        private const val RACE_FIELDS = 300
        /** The game's number for animals and Chaos Drives in its list of what lies in a garden. */
        private const val ANIMALS = 2
        /** Sonic still has animals in his hands. The game drops one about every 16 frames, and forgets the rest. */
        private const val DROP_FIELDS = 400
        private const val NOTE_FIELDS = 40
        private const val NOTE_EVERY = 15
        private const val HURRY_FIELDS = 18_000L
        private const val LI_R3_1 = 0x38600001
        private const val BLR = 0x4E800020
        private const val CREATE_WORDS = 32
        /** lbz any, offset(any) */
        private const val LOAD_BYTE = 0x88000000.toInt()
        private const val LOAD_BYTE_MASK = 0xFC00FFFF.toInt()
        /** beq to a place further on */
        private const val BRANCH_IF_ZERO = 0x41820000
        private const val NOP = 0x60000000
    }
}
