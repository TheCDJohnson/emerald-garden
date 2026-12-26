package app.emeraldgarden.phase0

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.emeraldgarden.phase0.Ui.below
import java.io.File
import kotlin.concurrent.thread

/** Choose the files, then run one of the two tests. */
class SetupActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("setup", MODE_PRIVATE) }
    private val garden by lazy { GardenFiles(this) }
    private lateinit var discText: TextView
    private lateinit var saveText: TextView
    private lateinit var items: TextView
    private lateinit var graphics: List<Pair<String, TextView>>
    private lateinit var openGarden: TextView
    private lateinit var shareGarden: TextView
    private lateinit var sonicText: TextView
    private lateinit var playSonic: TextView
    private lateinit var shareSonic: TextView
    private var rom: Rom? = null
    private val disc: Uri? get() = prefs.getString("disc", null)?.let(Uri::parse)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = Ui.dp(this, 20)
        discText = Ui.text(this, "", 16f, Ui.dim)
        saveText = Ui.text(this, "", 16f, Ui.dim)
        items = Ui.button(this, "") { prefs.edit().putBoolean("items", !prefs.getBoolean("items", false)).apply(); refresh() }
        graphics = listOf("Vulkan" to "Vulkan", "OGL" to "OpenGL").map { (id, name) ->
            id to Ui.button(this, name) { prefs.edit().putString("graphics", id).apply(); refresh() }
        }
        openGarden = Ui.button(this, "Open the garden", true, ::openGarden)
        shareGarden = Ui.button(this, "Share last results") { share(Report.GARDEN) }
        sonicText = Ui.text(this, "", 16f, Ui.dim)
        playSonic = Ui.button(this, "Play Sonic 2", true, ::playSonic)
        shareSonic = Ui.button(this, "Share last results") { share(Report.SONIC) }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            below(Ui.text(context, "Emerald Garden test", 26f, Ui.ink, true), 0)

            below(Ui.text(context, "Chao Garden", 20f, Ui.accent, true), 20)
            below(Ui.text(context, "Opens your own SA2B in Dolphin and takes Sonic straight to the garden.", 16f, Ui.dim), 2)
            below(Ui.text(context, "Your disc", 16f, Ui.ink, true), 14)
            below(discText, 2)
            below(Ui.button(context, "Choose disc file") { pick(PICK_DISC, false) }, 6)
            below(Ui.text(context, "Your save", 16f, Ui.ink, true), 14)
            below(saveText, 2)
            below(Ui.button(context, "Choose save files") { pick(PICK_SAVES, true) }, 6)
            below(Ui.text(context, "Graphics", 16f, Ui.ink, true), 14)
            below(Ui.row(context, *graphics.map { it.second }.toTypedArray()), 6)
            below(items, 14)
            below(openGarden, 8)
            below(shareGarden, 8)

            below(Ui.text(context, "Sonic 2", 20f, Ui.accent, true), 28)
            below(Ui.text(context, "Checks speed, and whether the app notices every enemy you defeat.", 16f, Ui.dim), 2)
            below(sonicText, 14)
            below(Ui.button(context, "Choose game file") { pick(PICK_ROM, false) }, 6)
            below(playSonic, 8)
            below(shareSonic, 8)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.background)
            isFillViewport = true
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(column, LinearLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, Ui.dp(context, 560)), LinearLayout.LayoutParams.WRAP_CONTENT))
            })
            setOnApplyWindowInsetsListener { v, insets ->
                if (android.os.Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }
                insets
            }
        })
        refresh()
        romFile().takeIf { it.exists() }?.let { file -> work(sonicText, "Could not read the saved game.") { rom = Rom.read(file.inputStream()) } }
    }

    override fun onResume() { super.onResume(); refresh() }

    /** A private copy, because the core opens the game by path. Android removes it with the app. */
    private fun romFile() = File(noBackupFilesDir, "game.md")

    private fun pick(request: Int, several: Boolean) = startActivityForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, several), request,
    )

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK || data == null) return
        val uris = data.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(data.data)
        val uri = uris.firstOrNull() ?: return
        when (requestCode) {
            PICK_ROM -> work(sonicText, "Could not read that file.") {
                rom = contentResolver.openInputStream(uri)!!.use(Rom::read).also { romFile().writeBytes(it.bytes) }
            }
            // A disc is too big to copy, so keep the right to read it where it is.
            PICK_DISC -> work(discText, "Could not open that file.") {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prefs.edit().putString("disc", uri.toString()).putString("discName", name(uri)).apply()
            }
            PICK_SAVES -> work(saveText, "Could not read those files.") {
                val files = uris.map { SaveFile(name(it), readSave(it)) }
                val discId = GardenProfile(assets.open(GardenActivity.PROFILE).bufferedReader().readText()).discId
                SaveFile.problem(files, discId)?.let { throw IllegalArgumentException(it) }
                garden.import(files)
            }
        }
    }

    private fun readSave(uri: Uri): ByteArray = contentResolver.openInputStream(uri)!!.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(65536)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            out.write(chunk, 0, n)
            require(out.size() <= SaveFile.MAX_SIZE) { "\"${name(uri)}\" is too big to be a save." }
        }
        out.toByteArray()
    }

    private fun name(uri: Uri): String = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "chosen file"

    /** Runs [task] off the main thread, then shows the result, or why it failed, in [view]. */
    private fun work(view: TextView, failed: String, task: () -> Unit) {
        view.text = "Reading"
        thread {
            val error = runCatching(task).exceptionOrNull()
            runOnUiThread {
                refresh()
                if (error != null) view.text = (error as? IllegalArgumentException)?.message ?: failed
            }
        }
    }

    private fun refresh() {
        discText.text = if (disc != null) prefs.getString("discName", "") else "None yet. Use your own USA GameCube copy, as .iso, .gcm, .rvz, .gcz or .ciso."
        saveText.text = garden.describe()
            ?: "None yet. In the file picker, open Dolphin Emulator, then GC, USA, Card A, and hold to select every SONIC2B file. The app works on copies."
        val withItems = prefs.getBoolean("items", false)
        items.text = if (withItems) "Bring a rabbit and a green drive: on" else "Bring a rabbit and a green drive: off"
        choose(items, withItems)
        val chosen = prefs.getString("graphics", "Vulkan")
        graphics.forEach { (id, view) -> choose(view, id == chosen) }
        enable(openGarden, disc != null)
        sonicText.text = rom?.let { "${it.title}\n${it.version}" } ?: "None yet. Use your own copy of Sonic 2, as .md, .gen, .bin or a ZIP."
        enable(playSonic, rom != null)
        shareGarden.visibility = if (Report.last(this, Report.GARDEN) != null) View.VISIBLE else View.GONE
        shareSonic.visibility = if (Report.last(this, Report.SONIC) != null) View.VISIBLE else View.GONE
    }

    private fun choose(view: TextView, on: Boolean) {
        Ui.paint(view, if (on) Ui.accent else Ui.card)
        view.setTextColor(if (on) Ui.background else Ui.ink)
    }

    private fun enable(view: TextView, on: Boolean) {
        view.isEnabled = on
        view.alpha = if (on) 1f else 0.4f
    }

    private fun share(report: String) { Report.last(this, report)?.let { Report.share(this, it) } }

    private fun openGarden() {
        open(Intent(this, GardenActivity::class.java).setData(disc ?: return)
            .putExtra(GardenActivity.EXTRA_ITEMS, prefs.getBoolean("items", false))
            .putExtra(GardenActivity.EXTRA_GRAPHICS, prefs.getString("graphics", "Vulkan")))
    }

    private fun playSonic() {
        val r = rom ?: return
        open(Intent(this, GameActivity::class.java).putExtra(GameActivity.EXTRA_ROM, romFile().path).putExtra(GameActivity.EXTRA_TITLE, r.title)
            .putExtra(GameActivity.EXTRA_VERSION, r.version).putExtra(GameActivity.EXTRA_SHA1, r.sha1))
    }

    private fun open(intent: Intent) = startActivity(
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
    )

    private companion object {
        const val PICK_ROM = 1
        const val PICK_DISC = 2
        const val PICK_SAVES = 3
    }
}
