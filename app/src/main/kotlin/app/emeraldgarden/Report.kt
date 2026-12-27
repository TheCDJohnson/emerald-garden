package app.emeraldgarden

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

    /** Which of the two reports is newer, or null without any. */
    fun latest(context: Context): String? = listOf(SONIC, GARDEN).filter { File(context.filesDir, it).exists() }.maxByOrNull { File(context.filesDir, it).lastModified() }

    /** The device, for the top of every report. */
    private fun device(context: Context) = buildString {
        val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        val screens = context.getSystemService(DisplayManager::class.java).displays.joinToString("; ") {
            "${it.displayId} ${it.name} ${it.mode.physicalWidth}x${it.mode.physicalHeight} @ %.0f Hz".format(it.mode.refreshRate)
        }
        val heat = context.getSystemService(PowerManager::class.java).currentThermalStatus
        appendLine("Emerald Garden ${context.packageManager.getPackageInfo(context.packageName, 0).versionName}")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, $soc, Android ${Build.VERSION.RELEASE}")
        appendLine("Screens: $screens")
        appendLine("Heat status: $heat (0 is none)")
    }

    fun writeGarden(context: Context, body: String): String {
        val text = device(context) + body
        File(context.filesDir, GARDEN).writeText(text)
        return text
    }

    fun write(context: Context, core: String, picture: String, rom: Rom, profile: Profile, cheat: Boolean, s: LevelStatus): String {
        val t = s.timing
        val text = buildString {
            append(device(context))
            appendLine("Emulator: $core")
            appendLine("Picture: $picture")
            appendLine("Game: ${rom.title}, ${rom.version}")
            appendLine("SHA-1: ${rom.sha1}")
            appendLine("Profile: ${profile.id}")
            appendLine()
            appendLine("Frames timed: ${t.frames}")
            appendLine("Work per frame: mean %.2f, 99%% %.2f, longest %.2f, limit %.2f ms; late frames %d".format(t.mean, t.p99, t.max, t.budgetMs, t.late))
            appendLine("Memory check: mean %.3f ms".format(t.memoryMean))
            appendLine("Sound gaps: ${if (t.underruns < 0) "no sound" else t.underruns}")
            appendLine()
            appendLine("Now: ${s.act.name}, ${s.phase}, %.0f%% of the way, checkpoint ${s.checkpoints}, rings ${s.rings}, lives ${s.lives}".format(s.progress * 100))
            appendLine("Enemies defeated: ${s.defeated} of ${s.act.enemyCount}. Invincible Sonic: ${if (cheat) "on" else "off"}")
            appendLine("Items: ${s.slots.joinToString { it.item.name + (if (it.banked) " (safe)" else "") + if (it.locked) " (locked)" else "" }.ifEmpty { "none" }}")
            appendLine("Events, in seconds of play:")
            s.events.forEach { appendLine(it) }
        }
        File(context.filesDir, SONIC).writeText(text)
        return text
    }

    /** What [Core.smoothness] says, in words. */
    fun smoothness(n: IntArray?): String = if (n == null) ", 120 fps, not started" else
        ", 120 fps\nPictures in between: ${n[0]} drawn; none for ${n[1]} not understood, ${n[2]} not a level, ${n[3]} cuts" +
            "\nScreen: ${n[7]} Hz, ${n[4]} pictures shown, ${n[5]} late, ${n[6]} dropped"

    fun share(context: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Emerald Garden test results").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "Share results").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
