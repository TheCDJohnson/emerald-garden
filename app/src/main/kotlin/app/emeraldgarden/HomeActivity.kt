package app.emeraldgarden

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.emeraldgarden.Ui.below
import kotlin.concurrent.thread

/** Play, visit the garden, and choose the game files. */
class HomeActivity : Activity() {
    private val prefs by lazy { App.prefs(this) }
    private val garden by lazy { GardenFiles(this) }
    private val journal by lazy { App.journal(this) }
    private lateinit var play: TextView
    private lateinit var playText: TextView
    private lateinit var visit: TextView
    private lateinit var visitText: TextView
    private lateinit var sonicText: TextView
    private lateinit var discText: TextView
    private lateinit var saveText: TextView
    private lateinit var tally: Tally
    private lateinit var graphics: List<Pair<String, TextView>>
    private lateinit var pictures: List<Pair<Boolean, TextView>>
    private lateinit var shareGarden: TextView
    private lateinit var shareSonic: TextView
    private var rom: Rom? = null
    private var profile: Profile? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = Ui.dp(this, 20)
        play = Ui.button(this, "Play", true) { App.play(this) }
        playText = Ui.text(this, "", 16f, Ui.dim)
        visit = Ui.button(this, "Chao Garden") { App.garden(this, thenPlay = false) }
        visitText = Ui.text(this, "", 16f, Ui.dim)
        tally = Tally(this)
        sonicText = Ui.text(this, "", 16f, Ui.dim)
        discText = Ui.text(this, "", 16f, Ui.dim)
        saveText = Ui.text(this, "", 16f, Ui.dim)
        graphics = listOf("Vulkan" to "Vulkan", "OGL" to "OpenGL").map { (id, name) ->
            id to Ui.button(this, name) { prefs.edit().putString("graphics", id).apply(); refresh() }
        }
        pictures = listOf(true to "16:9", false to "4:3").map { (wide, name) ->
            wide to Ui.button(this, name) { prefs.edit().putBoolean("wide", wide).apply(); refresh() }
        }
        shareSonic = Ui.button(this, "Share level results") { share(Report.SONIC) }
        shareGarden = Ui.button(this, "Share garden results") { share(Report.GARDEN) }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            below(Ui.spread(context, Ui.text(context, "Emerald Garden", 28f, Ui.ink, true), tally), 0)
            below(play, 16)
            below(playText, 4)
            below(visit, 14)
            below(visitText, 4)

            below(Ui.text(context, "Your files", 20f, Ui.accent, true), 32)
            below(Ui.text(context, "Sonic 2", 16f, Ui.ink, true), 12)
            below(sonicText, 2)
            below(Ui.button(context, "Choose game file") { pick(PICK_ROM, false) }, 6)
            below(Ui.text(context, "SA2B disc", 16f, Ui.ink, true), 16)
            below(discText, 2)
            below(Ui.button(context, "Choose disc file") { pick(PICK_DISC, false) }, 6)
            below(Ui.text(context, "SA2B save", 16f, Ui.ink, true), 16)
            below(saveText, 2)
            below(Ui.button(context, "Choose save files") { pick(PICK_SAVES, true) }, 6)

            below(Ui.text(context, "Picture", 20f, Ui.accent, true), 32)
            below(Ui.text(context, "16:9 shows more of the level and the garden at both sides.", 16f, Ui.dim), 4)
            below(Ui.row(context, *pictures.map { it.second }.toTypedArray()), 8)
            below(Ui.text(context, "Garden graphics", 20f, Ui.accent, true), 32)
            below(Ui.row(context, *graphics.map { it.second }.toTypedArray()), 8)
            below(Ui.row(context, shareSonic, shareGarden), 24)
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
        if (App.romFile(this).exists()) work(sonicText, "Could not read the saved game.") { use(App.rom(this)!!) }
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun use(r: Rom) {
        profile = requireNotNull(App.profile(assets, r)) { "The app does not know this game: ${r.title}, ${r.version}. It needs Sonic 2." }
        rom = r
    }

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
                val r = contentResolver.openInputStream(uri)!!.use(Rom::read)
                use(r)
                App.romFile(this).writeBytes(r.bytes)
            }
            // A disc is too big to copy, so keep the right to read it where it is.
            PICK_DISC -> work(discText, "Could not open that file.") {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prefs.edit().putString("disc", uri.toString()).putString("discName", name(uri)).apply()
            }
            PICK_SAVES -> work(saveText, "Could not read those files.") {
                val files = uris.map { SaveFile(name(it), readSave(it)) }
                val discId = GardenProfile(App.asset(assets, GardenActivity.PROFILE)).discId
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
        // If the last visit ended in a crash, find out now whether its items arrived.
        if (journal.visiting && !App.gardenRuns(this)) journal.visitEnded(garden.mark())
        val disc = App.disc(this)
        val p = profile
        val waiting = journal.pending.size
        val special = journal.special.size
        tally.show(journal.emblems, journal.ringTotal)
        val rings = journal.rings
        enable(play, p != null)
        playText.text = when {
            p == null -> "Add your Sonic 2 below to play."
            journal.lastCleared == null -> "Your first level is ${p.firstAct.name}."
            else -> "A random act from your games."
        }
        enable(visit, disc != null)
        visitText.text = when {
            disc == null -> "Add your SA2B disc below to visit."
            waiting == 0 && rings == 0 && special == 0 -> "Nothing to bring. Just hang out."
            else -> "Sonic has ${App.haul(waiting, rings, special)} to bring."
        }
        sonicText.text = rom?.let { "${it.title}\n${it.version}" } ?: "None yet. Use your own copy, as .md, .gen, .bin or a ZIP."
        discText.text = if (disc != null) prefs.getString("discName", "") else "None yet. Use your own USA GameCube copy, as .iso, .gcm, .rvz, .gcz or .ciso."
        saveText.text = garden.describe()
            ?: "None yet. In the file picker, open Dolphin Emulator, then GC, USA, Card A, and hold to select every SONIC2B file. The app works on copies."
        val chosen = prefs.getString("graphics", "Vulkan")
        pictures.forEach { (wide, view) -> Ui.choose(view, wide == App.wide(this)) }
        graphics.forEach { (id, view) -> Ui.choose(view, id == chosen) }
        shareGarden.visibility = if (Report.last(this, Report.GARDEN) != null) View.VISIBLE else View.GONE
        shareSonic.visibility = if (Report.last(this, Report.SONIC) != null) View.VISIBLE else View.GONE
    }

    private fun enable(view: TextView, on: Boolean) {
        view.isEnabled = on
        view.alpha = if (on) 1f else 0.4f
    }

    private fun share(report: String) { Report.last(this, report)?.let { Report.share(this, it) } }

    private companion object {
        const val PICK_ROM = 1
        const val PICK_DISC = 2
        const val PICK_SAVES = 3
    }
}
