package app.emeraldgarden

import android.os.Handler
import android.os.Looper
import android.os.Process
import app.emeraldgarden.haul.Haul
import app.emeraldgarden.haul.HaulConfig
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.Slot
import app.emeraldgarden.haul.Snapshot
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.LockSupport
import kotlin.random.Random
import org.json.JSONObject

/** What the bottom screen shows. A new one is made a few times a second and at every change of the items. */
class LevelStatus(
    val phase: LevelPhase, val act: Act, val minutes: Int, val seconds: Int, val rings: Int, val lives: Int,
    val progress: Float, val checkpoints: Int, val slots: List<Slot>,
    val defeated: Int, val timing: Timing, val events: List<String>,
)

class Timing(
    val frames: Int, val budgetMs: Double, val mean: Double, val p99: Double, val max: Double, val late: Int,
    val memoryMean: Double, val underruns: Int,
)

/** What the engine tells the app, on the emulation thread. */
interface EngineListener {
    fun checkpoint(act: Act, kept: Snapshot)
    /** [rings] is what the player held at the end. */
    fun cleared(act: Act, items: List<Item>, rings: Int)
}

/** Runs the 2D game on its own thread, one frame at a time, and keeps the items in step with it. */
class Engine(
    private val profile: Profile,
    private val config: HaulConfig,
    private val listener: EngineListener,
    private val open: () -> String?,
    private val onStatus: (LevelStatus) -> Unit,
    private val onFailed: (String) -> Unit,
) {
    @Volatile var buttons = 0
    @Volatile var invincible = false
    /** Who the player wants to be. Counts from the next act on. */
    @Volatile var runner = Runner.SONIC
    /** The trait that the drops are for, or null. Counts from the next act on. */
    @Volatile var focus: String? = null
    /** Frames in which the game had not finished its step, as on the real console when much is going on. */
    @Volatile var behind = 0
        private set
    @Volatile var running = false
        set(value) { field = value; LockSupport.unpark(thread) }

    private val main = Handler(Looper.getMainLooper())
    private val thread = Thread(::loop, "emulation")
    private val commands = ConcurrentLinkedQueue<() -> Unit>()
    private val events = ArrayDeque<String>()
    private var frameNumber = 0
    private var haul: Haul? = null
    private lateinit var act: Act
    private var hasStart = false
    /** The memory one frame ago, to see what a crash of the game changed. */
    private val before = ByteArray(Core.ram.capacity())

    private val guide: LevelGuide = LevelGuide(profile, Core.memory, object : LevelEvents {
        override fun enemyDefeated(spawnId: Int) { haul!!.enemyDefeated(spawnId) }
        override fun checkpoint() { haul!!.checkpoint(); listener.checkpoint(act, haul!!.banked) }
        override fun death() = haul!!.death()
    }, ::log)

    /** With a [level] left in the middle of [act] it goes on from there. When that does not work, [act] starts anew. */
    fun start(act: Act, kept: Snapshot, level: Kept? = null) { prepare(act, kept); this.level = level; thread.start() }
    private var level: Kept? = null
    /** Until then the game stands still, so that the player can see where they are. */
    private var holdUntil = 0L

    /** The level as it is now, for [Kept], or null when none runs. Waits for the end of a frame, so not for the emulation thread. */
    fun keep(): Pair<JSONObject, ByteArray>? {
        if (Thread.currentThread() === thread || !thread.isAlive) return null
        val done = CompletableFuture<Pair<JSONObject, ByteArray>?>()
        command { done.complete(runCatching { if (guide.phase != LevelPhase.PLAYING) null else Core.keep()?.let { JSONObject().put("act", act.key).put("guide", guide.toJson()).put("haul", haul!!.toJson()) to it } }.getOrNull()) }
        return runCatching { done.get(KEEP_MS, TimeUnit.MILLISECONDS) }.getOrNull()
    }

    private fun goOn(level: Kept) {
        // The core takes a state only once it runs.
        repeat(START_FRAMES) { Core.frame(0, true) }
        val how = runCatching { Core.back(level.state) }.getOrDefault(0)
        if (how == 0) return log("could not go on with ${act.name}")
        hasStart = how == 2
        haul = Haul(config, Random.Default, level.said.getJSONObject("haul"), focus)
        guide.resumed(act, level.said.getJSONObject("guide"))
        Core.frame(0, false)
        holdUntil = System.nanoTime() + HOLD_NS
    }
    /** After an act or a game over: goes to [act]. */
    fun next(act: Act, kept: Snapshot) = command { prepare(act, kept) }
    /** In the middle of an act: gives it up for [act]. Too late once the act has ended. */
    fun reroll(act: Act, kept: Snapshot) = command { if (guide.phase == LevelPhase.PLAYING) { log("gave up ${this.act.name}"); prepare(act, kept) } }
    /** After a game over: the same act from its start, with what the last checkpoint kept. */
    fun retry() = command {
        if (hasStart && Core.load()) { haul!!.death(); guide.restarted(); log("trying again") }
        else if (!hasStart) prepare(act, haul!!.banked)
    }
    fun lock(slot: Int) = command { haul?.lock(slot) }

    private fun command(run: () -> Unit) {
        commands.add(run)
        LockSupport.unpark(thread)
    }

    private fun prepare(act: Act, kept: Snapshot) {
        this.act = act
        haul = Haul(config, Random.Default, kept, focus)
        val canLoad = hasStart
        hasStart = false
        // Go back to where the last act began when the game would not listen, and on from there.
        guide.start(act, loaded = guide.needsReset && canLoad && Core.load(), runner)
    }

    private fun log(text: String) {
        events.addLast("%7.1f  %s".format(frameNumber / 60.0, text))
        if (events.size > MAX_EVENTS) events.removeFirst()
    }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
        open()?.let { reason -> main.post { onFailed(reason) }; return }

        level?.let(::goOn)
        level = null
        val fps = Core.fps()
        val frameNs = (1e9 / fps).toLong()
        val work = FrameStats(frameNs)
        val memory = FrameStats(frameNs)
        var skip = WARM_UP
        var next = 0L
        var sinceStatus = STATUS_EVERY
        var shown = -1 to LevelPhase.STUCK
        var audioOn = false
        var phase = guide.phase

        while (true) {
            while (true) (commands.poll() ?: break)()
            val going = guide.phase == LevelPhase.STARTING || guide.phase == LevelPhase.PLAYING
            val hidden = guide.phase == LevelPhase.STARTING
            if (going && running && holdUntil > System.nanoTime()) LockSupport.parkNanos(10_000_000)
            else if (going && running) {
                if (audioOn == hidden) { Core.audio(!hidden); audioOn = !hidden }
                guide.invincible = invincible
                val paced = Core.frame(if (hidden) (if (guide.pressStart) START_BUTTON else 0) else buttons, hidden) != 0
                frameNumber++
                val since = System.nanoTime()
                guide.onFrame()
                if (guide.behind) behind++
                val detect = System.nanoTime() - since

                val frameMs = Core.times.getLong(0) / 1_000_000
                if (!hidden && frameMs >= 1000) log("one frame took $frameMs ms")
                if (guide.phase != phase) {
                    // Where "Try again" goes back to.
                    if (phase == LevelPhase.STARTING && guide.phase == LevelPhase.PLAYING) hasStart = Core.save() > 0
                    if (guide.phase == LevelPhase.BROKEN) log(changes())
                    if (guide.phase == LevelPhase.CLEARED) listener.cleared(guide.act, haul!!.finish(), guide.rings)
                    skip = WARM_UP
                    next = 0
                }
                if (guide.phase == LevelPhase.PLAYING) Core.ram.duplicate().get(before)
                if (!hidden && skip-- <= 0) {
                    val read = Core.times.getLong(8) + detect
                    work.add(Core.times.getLong(0) + read)
                    memory.add(read)
                }
                // Sound normally holds the game to real time. Without it, wait for the next frame here.
                if (paced || hidden) next = 0 else {
                    val now = System.nanoTime()
                    next = if (next == 0L || now - next > frameNs * 4) now + frameNs else next + frameNs
                    while (true) {
                        val left = next - System.nanoTime()
                        if (left <= 0) break
                        LockSupport.parkNanos(left)
                    }
                }
            } else {
                if (audioOn) { Core.audio(false); audioOn = false }
                skip = WARM_UP
                next = 0
            }
            phase = guide.phase

            val now = haul!!.version to phase
            if (now != shown || ++sinceStatus >= STATUS_EVERY) {
                shown = now
                sinceStatus = 0
                val status = status(Timing(work.count, frameNs / 1e6, work.mean, work.percentile(99.0), work.max, work.late, memory.mean, Core.underruns()))
                main.post { onStatus(status) }
            }
            if (!(going && running) && commands.isEmpty()) LockSupport.parkNanos(200_000_000)
        }
    }

    /** Where the memory changed in the last frame, for the report. Only the places, not what is in them. */
    private fun changes(): String {
        val spans = ArrayList<IntArray>()
        for (at in before.indices) if (Core.ram.get(at) != before[at]) {
            val last = spans.lastOrNull()
            if (last != null && at - last[1] <= 16) last[1] = at else spans += intArrayOf(at, at)
        }
        return "memory changed in the last frame: " + spans.sortedByDescending { it[1] - it[0] }.take(12).sortedBy { it[0] }.joinToString(" ") { "%04X-%04X".format(it[0], it[1]) }
    }

    private fun status(timing: Timing): LevelStatus {
        val ram = Core.memory
        val h = haul!!
        return LevelStatus(
            guide.phase, guide.act, ram.u8(profile.timerMinute), ram.u8(profile.timerSecond), ram.u16(profile.rings), ram.u8(profile.lives),
            guide.progress, guide.checkpoints, h.slots,
            guide.defeated, timing, events.toList(),
        )
    }

    private companion object {
        const val WARM_UP = 120
        const val START_FRAMES = 10
        const val KEEP_MS = 3000L
        const val HOLD_NS = 1_500_000_000L
        const val STATUS_EVERY = 15
        const val MAX_EVENTS = 300
        /** Start, by libretro's joypad button numbers. */
        const val START_BUTTON = 1 shl 3
    }
}
