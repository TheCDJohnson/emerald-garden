package app.emeraldgarden

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import org.json.JSONObject
import java.io.File
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread

/** Where the Tiny Chao Garden is on the Sonic Advance cartridge, from the profile, in the order of gba/tiny_garden.h. */
class TinyGame(o: JSONObject) {
    val numbers = listOf("mainLoop", "enter", "language", "gardenLoop", "save", "screen", "first", "garden", "leaving", "parts", "hand", "menu", "linked").map { o.getString(it).removePrefix("0x").toLong(16).toInt() }.toIntArray()
}

/** The player's Sonic Advance with the garden on it, and the one save that the menu, the levels and the Chao Garden share. */
class TinyCartridge(val rom: File, val save: File, val game: TinyGame) {
    companion object {
        const val SAVE = "tiny-garden.sav"
        fun save(c: Context) = File(c.filesDir, SAVE)
        /** Null while the player has not added Sonic Advance. */
        fun of(c: Context): TinyCartridge? {
            val rom = File(c.noBackupFilesDir, "game-sonicadvance.gba")
            if (!rom.exists()) return null
            return TinyCartridge(rom, save(c), Profile(App.asset(c.assets, "sonicadvance-gba-usa.json")).tiny!!)
        }
    }
}

/** The library of gba/tiny.c. One garden at a time, and all of it on one thread. */
object Tiny {
    const val WIDTH = 240
    const val HEIGHT = 160
    const val NO_TOUCH = -1

    const val A = 1
    const val B = 2
    const val START = 8
    const val RIGHT = 16
    const val LEFT = 32
    const val UP = 64
    const val DOWN = 128
    const val R = 256
    const val L = 512

    init { System.loadLibrary("tiny") }

    /** 0 when the garden is open, 1 for a problem with the game, 2 with the save and 3 without a garden. */
    @JvmStatic external fun open(rom: String, save: String, numbers: IntArray): Int
    /** One picture on. Gives how many pairs of samples it put into [sound], or -1 once the player has left through the garden's own menu. */
    @JvmStatic external fun frame(keys: Int, touch: Int, picture: Bitmap?, sound: ShortArray?): Int
    @JvmStatic external fun rate(): Int
    @JvmStatic external fun save(): Boolean
    @JvmStatic external fun close()

    fun picture(): Bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)

    /** What a button of the controller is on the Game Boy Advance, or 0. */
    fun key(code: Int) = when (code) {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_Z -> A
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_X -> B
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER -> START
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_Y -> L
        KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2 -> R
        KeyEvent.KEYCODE_DPAD_UP -> UP
        KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
        else -> 0
    }
}

/** How a level and the Chao Garden let the player into the tiny one. */
interface TinyDoor {
    /** Why it does not open, or null. */
    val closed: String? get() = null
    fun open(views: List<TinyView>)
    /** Saves, and only comes back when the save is on the disk. */
    fun close()
}

/** Runs the garden on a thread of its own, from [open] to [close]. Each time it starts where the save says, which takes a moment. */
class TinyPlayer(private val cartridge: TinyCartridge?, private val sound: Boolean, private val onLeft: () -> Unit) : TinyDoor {
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null
    @Volatile private var running = false
    @Volatile private var touched = Tiny.NO_TOUCH
    @Volatile private var glass = 0
    /** What the controller holds, if it is not busy with a level. */
    @Volatile var pad = 0
    val open get() = worker != null
    override val closed get() = if (cartridge == null) MISSING else null

    override fun open(views: List<TinyView>) {
        if (worker != null || cartridge == null) return
        running = true
        pad = 0
        for (v in views) { v.say("Opening the tiny garden"); v.onInput = { keys, touch -> glass = keys; touched = touch } }
        worker = thread(name = "tiny garden") { synchronized(Tiny) { play(cartridge, views) } }
    }

    private fun play(on: TinyCartridge, views: List<TinyView>) {
        val how = Tiny.open(on.rom.path, on.save.path, on.game.numbers)
        if (how != 0) {
            val why = if (how == 2) "The save of the tiny garden is still in use, or this device is full. Try again." else "The tiny garden did not open. Add Sonic Advance again under Settings, Games."
            main.post { views.forEach { it.say(why) } }
            return
        }
        val rate = Tiny.rate()
        val track = if (sound) runCatching { speaker(rate) }.getOrNull() else null
        val samples = ShortArray(8192)
        val pictures = Array(3) { Tiny.picture() }
        var n = 0
        var next = System.nanoTime()
        var saved = next
        var left = false
        while (running) {
            val picture = pictures[n++ % 3]
            val got = Tiny.frame(glass or pad, touched, picture, samples)
            if (got < 0) { left = true; break }
            main.post { views.forEach { it.show(picture) } }
            // The speaker keeps the time when there is one.
            if (track != null) track.write(samples, 0, got * 2) else {
                next += FRAME_NS
                val now = System.nanoTime()
                if (now > next + 5 * FRAME_NS) next = now else while (running) { val wait = next - System.nanoTime(); if (wait <= 0) break; LockSupport.parkNanos(wait) }
                // In case the level beside it crashes. With sound one would hear it.
                if (now - saved > SAVE_EVERY_NS) { Tiny.save(); saved = System.nanoTime(); next = saved }
            }
        }
        track?.run { runCatching { pause(); flush() }; release() }
        Tiny.save()
        Tiny.close()
        val me = Thread.currentThread()
        if (left) main.post { if (worker === me) { close(); onLeft() } }
    }

    private fun speaker(rate: Int) = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), rate / 15 * 4))
        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build().apply { play() }

    override fun close() {
        val w = worker ?: return
        running = false
        w.join(6000)
        worker = null
        glass = 0
        touched = Tiny.NO_TOUCH
    }

    companion object {
        const val MISSING = "The tiny garden is part of Sonic Advance. Add the game under Settings, Games."
        /** The Game Boy Advance makes 59.73 pictures a second. */
        private const val FRAME_NS = 16_742_706L
        private const val SAVE_EVERY_NS = 60_000_000_000L
    }
}
