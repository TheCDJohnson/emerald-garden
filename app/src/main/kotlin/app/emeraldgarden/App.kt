package app.emeraldgarden

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.net.Uri
import android.view.Display
import app.emeraldgarden.haul.HaulConfig
import app.emeraldgarden.haul.Journal
import java.io.File

/** What the home screen, the level and the garden share. Each of them runs in its own process, so it all lives in files. */
object App {
    private val PROFILES = listOf("sonic2-genesis-rev00.json", "sonic2-genesis-rev01.json")

    fun prefs(c: Context) = c.getSharedPreferences("setup", Context.MODE_PRIVATE)!!
    fun config(assets: AssetManager) = HaulConfig(asset(assets, "haul.json"))
    fun journal(c: Context) = config(c.assets).let { Journal(File(c.filesDir, "journal.json"), it.maxRings, it.maxEmblems) }
    /** Whether the player wants the games in 16:9. */
    fun wide(c: Context) = prefs(c).getBoolean("wide", true)
    fun disc(c: Context): Uri? = prefs(c).getString("disc", null)?.let(Uri::parse)
    /** A private copy, because the core opens the game by path. Android removes it with the app. */
    fun romFile(c: Context) = File(c.noBackupFilesDir, "game.md")
    fun rom(c: Context): Rom? = romFile(c).takeIf { it.exists() }?.let { file -> file.inputStream().use(Rom::read) }
    fun asset(assets: AssetManager, name: String) = assets.open(name).bufferedReader().use { it.readText() }
    /** The profile for this game file, or null when the app does not know the game. */
    fun profile(assets: AssetManager, rom: Rom): Profile? =
        PROFILES.map { Profile(asset(assets, it)) }.firstOrNull { rom.version.startsWith(it.headerVersion) }

    /** For example "3 items and 1 ring". Leaves out what there is none of. */
    fun haul(items: Int, rings: Int, special: Int = 0): String = listOf(items to "item", special to "special item", rings to "ring").filter { it.first > 0 }
        .map { (n, what) -> "%,d %s".format(n, if (n == 1) what else what + "s") }
        .let { if (it.size < 3) it.joinToString(" and ") else it.dropLast(1).joinToString(", ") + " and " + it.last() }

    /** True while a garden visit may still be running in its own process. */
    fun gardenRuns(c: Context) = c.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty().any { it.processName.endsWith(":garden") }

    /** Starts [act], or a random one. */
    fun play(from: Activity, act: String? = null) =
        open(from, Intent(from, GameActivity::class.java).putExtra(GameActivity.EXTRA_WIDE, wide(from)).putExtra(GameActivity.EXTRA_ACT, act))

    /** Opens the garden with everything that waits. [thenPlay] goes on to the next level after it. */
    fun garden(from: Activity, thenPlay: Boolean) {
        open(from, Intent(from, GardenActivity::class.java).setData(disc(from) ?: return)
            .putExtra(GardenActivity.EXTRA_THEN_PLAY, thenPlay).putExtra(GardenActivity.EXTRA_GRAPHICS, prefs(from).getString("graphics", "Vulkan"))
            .putExtra(GardenActivity.EXTRA_WIDE, wide(from)))
    }

    private fun open(from: Activity, intent: Intent) = from.startActivity(
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
    )
}
