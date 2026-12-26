package app.emeraldgarden.phase0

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
    NO_SAVE("There is no SA2B save on the card. Add yours, or make one here."),
    LOADING_GARDEN("Loading the garden"),
    GARDEN("In the garden"),
    LEFT("Left Chao World"),
}

/**
 * Takes the game from power-on to the neutral garden as Sonic. Call [onField] once per video field, while the game
 * stands still.
 *
 * Up to the main menu it presses the buttons a player would, checking the menu's own state each time, so the game loads
 * the save itself. Then it makes the menu report "start a stage" with Chao World chosen, which is how the menu ends when
 * a player picks it on the Stage Map. The game's own code does all the loading and saving.
 */
class GardenGuide(
    private val p: GardenProfile,
    private val memory: GameMemory,
    private val items: List<Int>,
    private val press: (button: Int, down: Boolean) -> Unit,
    private val log: (String) -> Unit,
) {
    @Volatile var phase = GardenPhase.STARTING; private set
    /** The Chao file was written since the player last arrived. */
    @Volatile var saved = false; private set
    @Volatile var stock = 0; private set
    @Volatile var fields = 0L; private set

    private var held: Int? = null
    private var pressTimer = 0
    private var menuSettled = 0
    private var jumped = false
    private var areaSet = false
    private val seen = HashMap<String, Int>()

    fun onField() {
        fields++
        releaseWhenDue()
        val mode = watch("mode", memory.i32(p.topMode))
        stock = memory.i32(p.stockCount)
        val module = memory.i32(p.activeModule)
        when {
            mode == p.modeLogos && !jumped -> tap(START)
            mode == p.modeMenu && nameIs(module, p.menuName) -> if (jumped) left() else menu(module)
            (mode == p.modeStageStart || mode == p.modeStage) && nameIs(module, p.chaoName) -> chaoWorld(module)
        }
    }

    private fun menu(module: Int) {
        val control = memory.i32(p.moduleBss) + p.menuControl
        val screen = watch("menu screen", memory.i32(control))
        val state = memory.i32(control + 4)
        if (screen != p.menuMain) menuSettled = 0
        when (screen) {
            p.menuTitle -> tap(START)
            p.menuFiles -> chooseFile(module, state)
            p.menuMain -> {
                // Leaving Chao World also writes the main save, so never go there without one loaded.
                if (memory.i32(p.saveCardChannel) < 0) phase(GardenPhase.NO_SAVE)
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
        release()
        memory.write(p.stageNumber, p.chaoStage, 2)
        memory.write(p.playerCharacter, p.sonic, 4)
        for (flag in listOf(p.playMode, p.twoPlayer, p.demoMode, p.stageEntryMode, p.transition)) memory.write(flag, 0, 1)
        memory.write(p.nextMode, p.modeStageStart, 4)
        // Items first and the count last. With none, leave the game's stock alone.
        items.take(p.stockMax).forEachIndexed { i, kind ->
            memory.write(p.stockFirst + i * p.stockStride, kind, 4)
            memory.write(p.stockFirst + i * p.stockStride + p.stockTimer, 0, 4)
        }
        if (items.isNotEmpty()) memory.write(p.stockCount, minOf(items.size, p.stockMax), 4)
        memory.write(module + p.moduleManager, returnsOne, 4)
        jumped = true
        log("sent Sonic to Chao World with ${items.size} items")
        phase(GardenPhase.LOADING_GARDEN)
    }

    private fun chaoWorld(module: Int) {
        val current = watch("area", memory.i32(module + p.currentArea))
        val next = memory.i32(module + p.nextArea)
        // The first area is always the lobby. Before it loads, ask for the garden and say Sonic comes from the lobby.
        if (jumped && !areaSet && current == -1 && next == p.lobby) {
            memory.write(module + p.previousArea, p.lobby, 4)
            memory.write(module + p.nextArea, p.garden, 4)
            areaSet = true
            log("chose the neutral garden")
        }
        val step = watch("stage step", memory.u16(p.stageStep))
        if (current == p.garden && step == p.playStep) {
            if (phase != GardenPhase.GARDEN) saved = false
            phase(GardenPhase.GARDEN)
        }
        watch("items carried", stock)
        val bss = memory.i32(p.moduleBss)
        watch("save busy", memory.i32(bss + p.saveBusy))
        if (watch("saved", memory.i32(bss + p.saved)) == 1) saved = true
    }

    private fun left() = phase(GardenPhase.LEFT)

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
        if (seen.put(name, value) != value) log("$name $value")
        return value
    }

    /** One short press, then a pause so the game sees each press as new. */
    private fun tap(button: Int) {
        if (pressTimer > 0) return
        press(button, true)
        held = button
        pressTimer = HOLD_FIELDS + PAUSE_FIELDS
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
        private const val LI_R3_1 = 0x38600001
        private const val BLR = 0x4E800020
    }
}
