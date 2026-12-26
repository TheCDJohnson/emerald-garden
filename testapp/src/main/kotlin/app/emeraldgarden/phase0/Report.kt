package app.emeraldgarden.phase0

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import java.io.File

/** The text the tester sends back. It holds device, timing and event data, and nothing from the game file but its name and hash. */
object Report {
    const val SONIC = "last-results.txt"
    const val GARDEN = "last-garden-results.txt"

    fun last(context: Context, name: String): String? = File(context.filesDir, name).takeIf { it.exists() }?.readText()

    /** The device, for the top of every report. */
    private fun device(context: Context) = buildString {
        val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        val screens = context.getSystemService(DisplayManager::class.java).displays.joinToString("; ") {
            "${it.displayId} ${it.name} ${it.mode.physicalWidth}x${it.mode.physicalHeight} @ %.0f Hz".format(it.mode.refreshRate)
        }
        val heat = context.getSystemService(PowerManager::class.java).currentThermalStatus
        appendLine("Emerald Garden test app ${context.packageManager.getPackageInfo(context.packageName, 0).versionName}")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, $soc, Android ${Build.VERSION.RELEASE}")
        appendLine("Screens: $screens")
        appendLine("Heat status: $heat (0 is none)")
    }

    fun writeGarden(context: Context, body: String): String {
        val text = device(context) + body
        File(context.filesDir, GARDEN).writeText(text)
        return text
    }

    fun write(context: Context, core: String, title: String, version: String, sha1: String, profile: Profile, s: Status): String {
        val t = s.timing
        val text = buildString {
            append(device(context))
            appendLine("Emulator: $core")
            appendLine("Game: $title, $version")
            appendLine("SHA-1: $sha1")
            appendLine("Profile: ${profile.id}${if (version.startsWith(profile.headerVersion)) "" else " (WRONG GAME OR REVISION)"}")
            appendLine()
            appendLine("Frames timed: ${t.frames}, showing %.1f of %.1f fps".format(t.shownFps, t.targetFps))
            appendLine("Work per frame: mean %.2f, 99%% %.2f, longest %.2f, limit %.2f ms; late frames %d".format(t.mean, t.p99, t.max, t.budgetMs, t.late))
            appendLine("Memory check: mean %.3f, longest %.3f ms".format(t.memoryMean, t.memoryMax))
            appendLine("Drawing: mean %.2f, 99%% %.2f ms".format(t.drawMean, t.drawP99))
            appendLine("Sound gaps: ${if (t.underruns < 0) "no sound" else t.underruns}")
            appendLine("Speed test: ${s.speedTest ?: "not run"}")
            appendLine()
            appendLine("Now: ${if (s.inLevel) "zone %02X act %d".format(s.zone, s.actNumber + 1) else "not in a level"}, " +
                "rings ${s.rings}, lives ${s.lives}, x %04X, checkpoint ${s.checkpoint}".format(s.playerX))
            appendLine("Enemies found this act: ${s.found}${s.act?.let { " of ${it.enemyCount}" } ?: ""}")
            appendLine("Repeats: ${s.repeats}, not on the list: ${s.unlisted}")
            appendLine("Events:")
            if (s.events.isEmpty()) appendLine("none")
            s.events.forEach { appendLine(it) }
        }
        File(context.filesDir, SONIC).writeText(text)
        return text
    }

    fun share(context: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Emerald Garden test results").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "Share results").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
