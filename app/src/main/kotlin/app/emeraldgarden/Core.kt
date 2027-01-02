package app.emeraldgarden

import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The native frontend. Everything but [surface] and [effects] is called on the emulation thread. */
object Core {
    /** The console's 64 KB of work RAM after the last frame, in the console's byte order. */
    val ram: ByteBuffer = ByteBuffer.allocateDirect(0x10000)
    val times: ByteBuffer = ByteBuffer.allocateDirect(4 * 8).order(ByteOrder.nativeOrder())

    /** Reads the copy in [ram] and writes both the copy and the game. */
    val memory = object : GameRam {
        override fun u8(address: Int) = ram.get(address).toInt() and 0xFF
        override fun u16(address: Int) = ram.getShort(address).toInt() and 0xFFFF
        override fun write(address: Int, value: Int, size: Int) {
            if (size == 2) ram.putShort(address, value.toShort()) else ram.put(address, value.toByte())
            poke(address, value, size)
        }
    }

    init { System.loadLibrary("frontend") }

    /** [numbers] are [WidePicture.numbers], or null for a game that has none. [wide] is for a 16:9 picture. [smooth] is for 120 fps. [fast] gives the console a faster processor. [disc] is a [DiscChanges.list] for a CD game. Returns why it failed, or null. */
    external fun open(core: String, rom: String, dir: String, ram: ByteBuffer, times: ByteBuffer, numbers: IntArray?, wide: Boolean, smooth: Boolean, fast: Boolean, disc: ByteArray?): String?
    /** How many pictures went to the screen so far. */
    external fun shown(): Int
    /** How 120 fps went, or null at 60 fps: see frontend.c. */
    external fun smoothness(): IntArray?
    external fun fps(): Double
    external fun frame(buttons: Int, quiet: Boolean): Int
    private external fun poke(address: Int, value: Int, size: Int)
    external fun surface(surface: Surface?)
    /** How the picture is drawn: with [sharp] pixels or smooth ones, and see [Stage]. When it returns true, the picture needs a new surface first. */
    external fun effects(sharp: Boolean, on: Boolean, blur: Int, depth: Int, shadows: Boolean, light: Boolean): Boolean
    /** Why the device cannot do [effects], or null. */
    external fun effectsProblem(): String?
    external fun audio(on: Boolean)
    external fun underruns(): Int
    external fun save(): Int
    external fun load(): Boolean
    /** The game as it is now, for another process to go on from, with the state of [save]. */
    external fun keep(): ByteArray?
    /** Goes on from [kept]. 0 when it did not work, 1 when it did, and 2 when [load] works too now. */
    external fun back(kept: ByteArray): Int
}
