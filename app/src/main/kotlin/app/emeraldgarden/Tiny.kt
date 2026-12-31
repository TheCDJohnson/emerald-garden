package app.emeraldgarden

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import app.emeraldgarden.haul.Journal
import app.emeraldgarden.haul.RingSlip
import org.json.JSONObject
import java.io.File
import java.util.concurrent.locks.LockSupport
import kotlin.math.ceil
import kotlin.concurrent.thread

/** Where the Tiny Chao Garden is on the Sonic Advance cartridge, from the profile, in the order of gba/tiny_garden.h. */
class TinyGame(o: JSONObject) {
    val numbers = listOf("mainLoop", "enter", "language", "gardenLoop", "save", "screen", "first", "garden", "leaving", "parts", "hand", "menu", "icons", "linked", "cable", "talk", "rings").map { o.getString(it).removePrefix("0x").toLong(16).toInt() }.toIntArray()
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
    /** Whether the garden itself is on, and not one of its games. */
    @JvmStatic external fun inGarden(): Boolean
    /** Draws a [TinyPart] by its number, as wide and high as [picture] is. Gives what [TinySpot] reads, or 0 when there was nothing to draw. */
    @JvmStatic external fun look(part: Int, picture: Bitmap): Int
    /** The rings the garden has from now on. With [join] its own ones, from before the app shared them, count on top. */
    @JvmStatic external fun purse(total: Int, join: Boolean)
    /** What the player won and spent here since the last call, or [NOT_YET] while the garden has not got its rings. */
    @JvmStatic external fun rings(): Int
    const val NOT_YET = Int.MIN_VALUE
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

/** What a view shows of the garden. The first is the console's own picture, and the others are as large as the screen: gba/tiny_view.h. */
enum class TinyPart(val number: Int, private val gardenWide: Int, private val gardenHigh: Int) {
    CONSOLE(-1, Tiny.WIDTH, Tiny.HEIGHT), WHOLE(0, Tiny.WIDTH, Tiny.HEIGHT), SCENE(1, 176, Tiny.HEIGHT), PAGE(2, 276, 240);

    /**
     * How large the picture is for a view of [w] x [h], so that it fills the view and stays as it is, never stretched. Each of its
     * dots takes a whole number of the screen's where the land that we have drawn reaches that far. In a [game] all of the
     * console's picture has to be there. The page has four pixels for each dot.
     */
    fun size(w: Int, h: Int, game: Boolean): Size {
        val wide = if (game && this != PAGE) Tiny.WIDTH else gardenWide
        val most = minOf(w.toFloat() / wide, h.toFloat() / gardenHigh)
        val least = if (this == PAGE) 0f else maxOf(w.toFloat() / LAND_W, h.toFloat() / LAND_H)
        val whole = most.toInt().toFloat()
        val scale = if (whole >= 1 && whole >= least) whole else minOf(most, maxOf(least, 0.1f))
        val room = if (this == PAGE) 4096 else LAND_W
        return Size(ceil(w / scale - 0.01f).toInt().coerceIn(wide, room), ceil(h / scale - 0.01f).toInt().coerceIn(gardenHigh, if (this == PAGE) 4096 else LAND_H), scale)
    }

    class Size(val w: Int, val h: Int, val scale: Float)

    companion object {
        /** What gba/tiny_scenery.h draws, with the garden in it. */
        const val LAND_W = 384
        const val LAND_H = 240
    }
}

/** Where the console's own corner lies on a picture, from [Tiny.look]. */
class TinySpot(how: Int) {
    val garden = how shr 24 == 1
    val x = (how shr 8 and 0xFFFF) - 256
    val y = how and 0xFF
}

/** How the Chao Garden lets the player into the tiny one. */
interface TinyDoor {
    /** Why it does not open, or null. */
    val closed: String? get() = null
    fun open(views: List<TinyView>)
    /** Saves, and only comes back when the save is on the disk. */
    fun close()
}

/** Runs the garden on a thread of its own, from [open] to [close]. Each time it starts where the save says, which takes a moment. */
class TinyPlayer(private val cartridge: TinyCartridge?, private val journal: Journal, private val sound: Boolean, private val onLeft: () -> Unit) : TinyDoor {
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null
    @Volatile private var running = false
    @Volatile private var touched = Tiny.NO_TOUCH
    @Volatile private var glass = 0
    /** What the controller holds. */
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
        // The rings are the ones of the whole app. What is won or spent goes into the journal, and never by the garden's own save.
        val slip = RingSlip(journal)
        Tiny.purse(journal.ringTotal, !journal.tinyJoined)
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
            slip.turn(Tiny.rings().takeIf { it != Tiny.NOT_YET })
            if (got < 0) { left = true; break }
            val plain = views.filter { it.part == TinyPart.CONSOLE }
            if (plain.isNotEmpty()) main.post { plain.forEach { it.show(picture) } }
            if (plain.size < views.size) {
                val game = !Tiny.inGarden()
                for (v in views) if (v.part != TinyPart.CONSOLE) {
                    val page = v.next(game) ?: continue
                    val how = Tiny.look(v.part.number, page)
                    if (how != 0) main.post { v.show(page, TinySpot(how)) }
                }
            }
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
        slip.flush()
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
