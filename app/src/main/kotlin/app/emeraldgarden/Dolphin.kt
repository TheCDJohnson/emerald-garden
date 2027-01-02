package app.emeraldgarden

import android.view.Surface

/** Dolphin, through libgarden.so (garden/src/main/cpp/garden_jni.cpp). The garden runs it in its own process. [DiscIcons] only reads files of the disc with it. */
object Dolphin {
    /** Called once per video field on the emulated CPU's thread. */
    @Volatile var fieldListener: (() -> Unit)? = null
    /** Called with Dolphin's own error messages, on any thread. */
    @Volatile var alertListener: ((String) -> Unit)? = null

    init { System.loadLibrary("garden") }

    @JvmStatic private fun onField() { fieldListener?.invoke() }
    @JvmStatic private fun onAlert(text: String) { alertListener?.invoke(text) }

    /** Once per process. [card] is a folder of .gci files, or a card image ending in .raw. [wide] is for a 16:9 picture. */
    @JvmStatic external fun init(userDir: String, sysDir: String, card: String, backend: String, wide: Boolean)
    /** "id revision title" for a disc Dolphin can read, else null. */
    @JvmStatic external fun setDisc(fd: Int): String?
    /** The file with this [name], in capitals, on a disc, its program with "", or the names of all its files with "*". Null when it is not there. Not while a disc runs. */
    @JvmStatic external fun discFile(fd: Int, name: String): ByteArray?
    @JvmStatic external fun setSurface(surface: Surface?)
    /** Boots the disc and runs it on this thread until [stop]. 0 after a stop, 1 when it did not boot. */
    @JvmStatic external fun run(): Int
    @JvmStatic external fun stop()
    @JvmStatic external fun setPaused(paused: Boolean)
    /**
     * Keeps the whole console as it is in the file [path], or brings it [back] from there. Only a file of the same version of the app fits. True when it was
     * kept, or when there was something to bring back. Waits, so not from [fieldListener].
     */
    @JvmStatic external fun state(path: String, back: Boolean): Boolean
    /** A GameCube pad control by Dolphin's number. Buttons and triggers 0..1, sticks -1..1 with up and right positive. */
    @JvmStatic external fun setControl(control: Int, value: Float)
    /** As fast as it can and silent, or at the console's speed. */
    @JvmStatic external fun setFast(fast: Boolean)
    /** Where the game ends its scene, and where it copies to around its shadows. Before [run]. */
    @JvmStatic external fun setScene(end: Int, shadowMarker: Int)
    @JvmStatic private external fun setGraphics(resolution: Int, samples: Int, everySample: Boolean, smooth: Boolean, shadows: Int, blur: Float)
    /** Any time after [init]. Dolphin takes it over at its next frame. */
    fun draw(look: Look) = look.run { setGraphics(resolution, smoothing.samples, smoothing.everySample, smoothing.filter, shadows, blur.radius) }
    /** The distance that stays sharp, or 0 to blur nothing right now. */
    @JvmStatic external fun setFocus(distance: Float)
    /** Fills in the samples in use, and how often the scene ended, was blurred, and had a shadow drawn larger. */
    @JvmStatic external fun graphicsWork(out: IntArray)
    /** Fills in frames per second, fields per second and percent of the console's speed, and the loudest sound since the last call. */
    @JvmStatic external fun speed(out: FloatArray)

    /** Plugs a Game Boy Advance with the Tiny Chao Garden into the second controller port, while the game runs. */
    @JvmStatic external fun tinyStart(rom: String, save: String, numbers: IntArray)
    /** The buttons of [Tiny], and the place of a finger on its picture as x * 256 + y or -1. */
    @JvmStatic external fun tinyKeys(keys: Int, touch: Int)
    /** Lets it save, a moment later. It also does that by itself when the game stops. */
    @JvmStatic external fun tinySave()
    /** The rings the tiny garden has from now on. With [join] its own ones, from before the app shared them, count on top. */
    @JvmStatic external fun tinyPurse(total: Int, join: Boolean)
    /** Adds rings there. Gives what the player won and spent there since the last call, or [Tiny.NOT_YET] while it has not got its rings or is linked. */
    @JvmStatic external fun tinyRings(add: Int): Int
    /** The game and the tiny garden are talking to each other. */
    @JvmStatic external fun tinyLinked(): Boolean
    /** How often the player chose "Save & Exit" in the tiny garden, which has saved then. */
    @JvmStatic external fun tinyLeft(): Int
    /** Copies its picture and gives the number of that, or 0 when there is none. */
    @JvmStatic external fun tinyPicture(picture: android.graphics.Bitmap): Int

    @JvmStatic private external fun read32(address: Int): Int
    @JvmStatic private external fun read16(address: Int): Int
    @JvmStatic private external fun read8(address: Int): Int
    @JvmStatic private external fun write(address: Int, value: Int, size: Int): Boolean
    @JvmStatic private external fun find(from: Int, to: Int, first: Int, second: Int): Int

    /** Use only from [fieldListener], while the game stands still. */
    val memory = object : GameMemory {
        override fun u8(address: Int) = read8(address)
        override fun u16(address: Int) = read16(address)
        override fun i32(address: Int) = read32(address)
        override fun write(address: Int, value: Int, size: Int) = Dolphin.write(address, value, size)
        override fun find(from: Int, to: Int, first: Int, second: Int) = Dolphin.find(from, to, first, second)
    }
}
