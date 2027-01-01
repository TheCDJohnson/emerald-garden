package app.emeraldgarden

import android.app.Activity
import java.io.File

/** What is not the same as on Android, see the file of this name there. */
object Platform {
    val FILE = if (File.separatorChar == '\\') "-windows.zip" else "-linux.tar.gz"
    const val GET = "Open the download page"
    const val WAIT = ""
    const val ASKS = "Download the new one, close Emerald Garden, and unpack it over the old one."
    const val COMPUTER = true
    val SYSTEM = "${System.getProperty("os.name")} ${System.getProperty("os.version")}" + distribution()
    private fun distribution() = runCatching { File("/etc/os-release").readLines().first { it.startsWith("PRETTY_NAME=") }.substringAfter('=').trim('"') }.getOrNull()?.let { ", $it" + if (desktop.Desktop.deck()) ", Gaming Mode" else "" } ?: ""
    const val SELECT = "Press Tab, or Select on a controller, to open or close this menu"
    val SAVES = if (File.separatorChar == '\\') "Look in Documents or AppData, Roaming for Dolphin Emulator, then GC, USA, Card A, and choose every SONIC2B file."
        else "Press Dolphin saves on the left, or look for dolphin-emu, GC, USA, Card A, and choose every SONIC2B file."
    const val KEYS = "Arrows or WASD: move\nZ or Space: A, jump and choose\nX: B      C: X      V: Y\nEnter: Start\nTab: options      Esc: back\nI, J, K, L: turn the camera in the garden\nF11: full screen"

    fun install(host: Activity, file: File, ended: (String) -> Unit) = ended("")
}
