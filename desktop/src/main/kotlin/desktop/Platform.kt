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
    val SYSTEM = "${System.getProperty("os.name")} ${System.getProperty("os.version")}"
    const val SELECT = "Press Tab, or Select on a controller, to open or close this menu"
    val SAVES = "Look in ${if (File.separatorChar == '\\') "Documents or AppData, Roaming" else ".local/share"} for Dolphin Emulator, then GC, USA, Card A, and choose every SONIC2B file."
    const val KEYS = "Arrows or WASD: move\nZ or Space: A, jump and choose\nX: B      C: X      V: Y\nEnter: Start\nTab: options      Esc: back\nI, J, K, L: turn the camera in the garden\nF11: full screen"

    fun install(host: Activity, file: File, ended: (String) -> Unit) = ended("")
}
