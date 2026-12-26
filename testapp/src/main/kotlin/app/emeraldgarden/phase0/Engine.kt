package app.emeraldgarden.phase0

import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.locks.LockSupport

/** What the bottom screen shows. A new one is made a few times a second, never while a frame is being timed. */
class Status(
    val inLevel: Boolean, val zone: Int, val actNumber: Int, val act: Act?,
    val rings: Int, val lives: Int, val minutes: Int, val seconds: Int, val playerX: Int, val checkpoint: Int,
    val found: Int, val repeats: Int, val unlisted: Int, val events: List<String>,
    val timing: Timing, val speedTest: String?,
)

class Timing(
    val frames: Int, val shownFps: Double, val targetFps: Double, val budgetMs: Double,
    val mean: Double, val p99: Double, val max: Double, val late: Int,
    val memoryMean: Double, val memoryMax: Double, val drawMean: Double, val drawP99: Double, val underruns: Int,
)

/** Runs the game on its own thread, one frame at a time, and watches its memory after every frame. */
class Engine(
    private val profile: Profile,
    private val open: () -> String?,
    private val onStatus: (Status) -> Unit,
    private val onFailed: (String) -> Unit,
) {
    @Volatile var buttons = 0
    @Volatile var running = false
        set(value) { field = value; LockSupport.unpark(thread) }
    @Volatile private var wantSpeedTest = false
    @Volatile private var wantReset = false

    private val main = Handler(Looper.getMainLooper())
    private val thread = Thread(::loop, "emulation")

    fun start() = thread.start()
    fun speedTest() { wantSpeedTest = true }
    fun resetTiming() { wantReset = true }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
        open()?.let { reason -> main.post { onFailed(reason) }; return }

        val fps = Core.fps()
        val frameNs = (1e9 / fps).toLong()
        val work = FrameStats(frameNs)
        val memory = FrameStats(frameNs)
        val draw = FrameStats(frameNs)
        val detector = KillDetector(profile)
        val events = ArrayDeque<String>()
        var repeats = 0
        var unlisted = 0
        var speed: String? = null
        var skip = WARM_UP
        var next = 0L
        var sinceStatus = 0
        var windowStart = 0L
        var underrunsAtReset = 0
        var audioOn = false

        val onKill: (Kill) -> Unit = { k ->
            when (k.kind) {
                KillKind.REPEAT -> repeats++
                KillKind.UNLISTED -> unlisted++
                KillKind.NEW -> Unit
            }
            val ram = Core.ram
            events.addLast(
                "%d:%02d  %s  object %02X  spawn %02X  x %04X  zone %02X act %d".format(
                    ram.u8(profile.timerMinute), ram.u8(profile.timerMinute + 1), k.kind.name.lowercase().padEnd(8),
                    k.objectId, k.spawnId, k.playerX, k.zone, k.act + 1,
                ),
            )
            if (events.size > MAX_EVENTS) events.removeFirst()
        }

        while (true) {
            if (!running) {
                if (audioOn) { Core.audio(false); audioOn = false }
                LockSupport.parkNanos(200_000_000)
                skip = WARM_UP
                next = 0
                sinceStatus = 0
                continue
            }
            if (!audioOn) { Core.audio(true); audioOn = true; underrunsAtReset = 0 }
            if (wantReset) {
                wantReset = false
                work.clear(); memory.clear(); draw.clear()
                underrunsAtReset = Core.underruns()
                skip = WARM_UP
            }
            if (wantSpeedTest) {
                wantSpeedTest = false
                Core.audio(false); audioOn = false
                speed = runSpeedTest(frameNs)
                skip = WARM_UP
                next = 0
                sinceStatus = 0
                continue
            }

            val paced = Core.frame(buttons, false) != 0
            val before = System.nanoTime()
            detector.update(Core.ram, onKill)
            val detect = System.nanoTime() - before

            if (skip > 0) skip-- else {
                val read = Core.times.getLong(8) + detect
                work.add(Core.times.getLong(0) + read)
                memory.add(read)
                draw.add(Core.times.getLong(16))
            }

            if (sinceStatus == 0) windowStart = System.nanoTime()
            if (sinceStatus++ == STATUS_EVERY) {
                val shown = (sinceStatus - 1) * 1e9 / (System.nanoTime() - windowStart)
                sinceStatus = 0
                val status = status(detector, repeats, unlisted, events, speed, Timing(
                    work.count, shown, fps, frameNs / 1e6, work.mean, work.percentile(99.0), work.max, work.late,
                    memory.mean, memory.max, draw.mean, draw.percentile(99.0),
                    Core.underruns().let { if (it < 0) it else it - underrunsAtReset },
                ))
                main.post { onStatus(status) }
            }

            // Sound normally holds the game to real time. Without it, wait for the next frame here.
            if (paced) next = 0 else {
                val now = System.nanoTime()
                next = if (next == 0L || now - next > frameNs * 4) now + frameNs else next + frameNs
                while (true) {
                    val left = next - System.nanoTime()
                    if (left <= 0) break
                    LockSupport.parkNanos(left)
                }
            }
        }
    }

    /** Runs from the current spot as fast as it can, without picture or sound, then puts the game back. */
    private fun runSpeedTest(frameNs: Long): String {
        val from = System.nanoTime()
        val size = Core.save()
        val saveMs = (System.nanoTime() - from) / 1e6
        if (size == 0) return "failed: the core could not save its state"
        val stats = FrameStats(frameNs)
        repeat(SPEED_FRAMES) {
            Core.frame(0, true)
            stats.add(Core.times.getLong(0) + Core.times.getLong(8))
        }
        val loadFrom = System.nanoTime()
        val loaded = Core.load()
        val loadMs = (System.nanoTime() - loadFrom) / 1e6
        if (!loaded) return "failed: the core could not go back to its saved state"
        return "%.1fx full speed, mean %.2f ms, 99%% %.2f ms, longest %.2f ms; state %d KB, save %.1f ms, load %.1f ms".format(
            frameNs / 1e6 / stats.mean, stats.mean, stats.percentile(99.0), stats.max, size / 1024, saveMs, loadMs,
        )
    }

    private fun status(d: KillDetector, repeats: Int, unlisted: Int, events: Collection<String>, speed: String?, timing: Timing): Status {
        val ram = Core.ram
        return Status(
            d.zone >= 0, d.zone, d.act, profile.act(d.zone, d.act),
            ram.u16(profile.rings), ram.u8(profile.lives), ram.u8(profile.timerMinute), ram.u8(profile.timerMinute + 1),
            ram.u16(profile.playerX), ram.u8(profile.lastCheckpoint),
            d.found, repeats, unlisted, events.toList(), timing, speed,
        )
    }

    private companion object {
        const val WARM_UP = 120
        const val STATUS_EVERY = 15
        const val SPEED_FRAMES = 600
        const val MAX_EVENTS = 200
    }
}
