package app.emeraldgarden.phase0

import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The native frontend. Everything but [surface] is called on the emulation thread. */
object Core {
    /** The console's 64 KB of work RAM after the last frame, in the console's byte order. */
    val ram: ByteBuffer = ByteBuffer.allocateDirect(0x10000)
    val times: ByteBuffer = ByteBuffer.allocateDirect(4 * 8).order(ByteOrder.nativeOrder())

    init { System.loadLibrary("frontend") }

    external fun open(core: String, rom: String, dir: String, ram: ByteBuffer, times: ByteBuffer): String?
    external fun fps(): Double
    external fun frame(buttons: Int, quiet: Boolean): Int
    external fun surface(surface: Surface?)
    external fun audio(on: Boolean)
    external fun underruns(): Int
    external fun save(): Int
    external fun load(): Boolean
}
