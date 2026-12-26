package app.emeraldgarden

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.emeraldgarden.Ui.below
import kotlin.concurrent.thread

/** One way to play: a picture, what it is, and what happens. */
@SuppressLint("ViewConstructor")
private class Tile(context: Context, icon: Int, label: String, primary: Boolean = false, onClick: () -> Unit) : LinearLayout(context) {
    private val name = Ui.text(context, label, 20f, if (primary) Ui.background else Ui.ink, true)
    private val text = Ui.text(context, "", 15f, if (primary) Ui.background else Ui.dim)

    init {
        // A tall tile in a row on a wide screen, and a flat one on others.
        val tall = Ui.wide(context)
        orientation = if (tall) VERTICAL else HORIZONTAL
        gravity = if (tall) Gravity.CENTER else Gravity.CENTER_VERTICAL
        val pad = Ui.dp(context, 18)
        setPadding(pad, if (tall) pad else Ui.dp(context, 10), pad, if (tall) pad else Ui.dp(context, 10))
        Ui.paint(this, if (primary) Ui.accent else Ui.card)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        val size = Ui.dp(context, if (tall) 84 else 48)
        addView(ImageView(context).apply { setImageResource(icon) }, LayoutParams(size, size))
        val words = LinearLayout(context).apply { orientation = VERTICAL; below(name, 0); below(text, 2) }
        if (tall) { name.gravity = Gravity.CENTER; text.gravity = Gravity.CENTER; below(words, 14) }
        else addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = pad })
    }

    fun show(label: String, says: String, ready: Boolean) {
        name.text = label
        text.text = says
        contentDescription = "$label. $says"
        alpha = if (ready) 1f else 0.5f
    }
}

/** Three ways to play, the list of levels, and the game files and settings. */
class HomeActivity : Activity() {
    private val prefs by lazy { App.prefs(this) }
    private val garden by lazy { GardenFiles(this) }
    private val journal by lazy { App.journal(this) }
    private lateinit var play: Tile
    private lateinit var pick: Tile
    private lateinit var visit: Tile
    private lateinit var levels: LinearLayout
    private lateinit var pages: Map<Page, View>
    private var page = Page.HOME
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
    private var listed: Profile? = null

    private enum class Page { HOME, LEVELS, FILES }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        play = Tile(this, R.drawable.shuffle, "Random level", true) { if (profile != null) App.play(this) else show(Page.FILES) }
        pick = Tile(this, R.drawable.levels, "Pick a level") { if (profile != null) show(Page.LEVELS) else show(Page.FILES) }
        visit = Tile(this, R.drawable.chao, "Chao Garden") { if (App.disc(this) != null) App.garden(this, thenPlay = false) else show(Page.FILES) }
        tally = Tally(this)
        levels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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

        val home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(Ui.spread(context, Ui.text(context, "Emerald Garden", 28f, Ui.ink, true), tally), 0)
            val across = Ui.wide(context)
            val tiles = listOf(play, pick, visit)
            if (across) addView(Ui.row(context, *tiles.toTypedArray()).apply {
                for (tile in tiles) (tile.layoutParams as LinearLayout.LayoutParams).height = LinearLayout.LayoutParams.MATCH_PARENT
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 16) })
            else tiles.forEach { below(it, 8) }
            below(Ui.button(context, "Files and settings") { show(Page.FILES) }, if (across) 12 else 8)
        }
        val files = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(title("Files and settings"), 0)
            below(Ui.text(context, "Your files", 20f, Ui.accent, true), 16)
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
        pages = mapOf(Page.HOME to sheet(home, 1100), Page.LEVELS to sheet(levels, 1100), Page.FILES to sheet(files, 560))
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Ui.background)
            pages.values.forEach { addView(it) }
            setOnApplyWindowInsetsListener { v, insets ->
                if (android.os.Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }
                insets
            }
        })
        show(Page.entries.firstOrNull { it.name == savedInstanceState?.getString("page") } ?: Page.HOME)
        refresh()
        if (App.romFile(this).exists()) work(sonicText, "Could not read the saved game.") { use(App.rom(this)!!) }
    }

    override fun onResume() { super.onResume(); refresh() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("page", page.name)
    }

    /** [content] in the middle, at most [most] dp wide, scrolling when it is too tall. */
    private fun sheet(content: View, most: Int) = ScrollView(this).apply {
        isFillViewport = true
        val pad = Ui.dp(context, 14)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad, pad, pad)
            addView(content, LinearLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels - 2 * pad, Ui.dp(context, most)), LinearLayout.LayoutParams.MATCH_PARENT))
        })
    }

    private fun title(text: String) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(Ui.button(context, "Back") { show(Page.HOME) })
        addView(Ui.text(context, text, 24f, Ui.ink, true), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(context, 14) })
    }

    private fun show(to: Page) {
        page = to
        pages.forEach { (p, view) -> view.visibility = if (p == to) View.VISIBLE else View.GONE }
        // For players who use the pad here. A touch screen shows no selection.
        if (to == Page.HOME) play.requestFocus() else pages.getValue(to).requestFocus()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (page == Page.HOME) @Suppress("DEPRECATION") super.onBackPressed() else show(Page.HOME) }

    /** Every level of every added game, by game and zone. */
    private fun listLevels(p: Profile?) {
        levels.removeAllViews()
        levels.below(title("Pick a level"), 0)
        if (p == null) return
        levels.below(Ui.text(this, p.title, 20f, Ui.accent, true), 16)
        val zones = p.acts.groupBy { it.zoneName }.map { (zone, acts) ->
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val pad = Ui.dp(context, 12)
                setPadding(pad, pad, pad, pad)
                Ui.paint(this, Ui.card)
                below(Ui.text(context, zone, 18f, Ui.ink, true), 0)
                below(Ui.row(context, *acts.map { act ->
                    Ui.button(context, act.actName) { App.play(this@HomeActivity, act.key) }.apply { Ui.paint(this, Ui.background); contentDescription = act.name }
                }.toTypedArray()), 8)
            }
        }
        val across = if (Ui.wide(this)) 4 else 2
        zones.chunked(across).forEach { some ->
            levels.below(Ui.row(this, *(some + List(across - some.size) { View(this) }).toTypedArray()), 10)
        }
    }

    private fun use(r: Rom) {
        profile = requireNotNull(App.profile(assets, r)) { "${r.title} (${r.version}) is not supported yet. The app plays Sonic 2 so far." }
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
        val firstDone = journal.lastCleared != null
        play.show(if (firstDone || p == null) "Random level" else "Play", when {
            p == null -> "Add your Sonic 2 to play."
            !firstDone -> "Your first level is ${p.firstAct.name}."
            else -> "A random act from your games."
        }, p != null)
        // The very first playthrough has its fixed level.
        pick.isEnabled = p == null || firstDone
        pick.show("Pick a level", when {
            p == null -> "Add your Sonic 2 to play."
            !firstDone -> "Opens once you clear ${p.firstAct.name}."
            else -> "All ${p.acts.size} levels, by zone."
        }, p != null && firstDone)
        visit.show("Chao Garden", when {
            disc == null -> "Add your SA2B disc to visit."
            waiting == 0 && rings == 0 && special == 0 -> "Nothing to bring. Just hang out."
            else -> "Sonic has ${App.haul(waiting, rings, special)} to bring."
        }, disc != null)
        if (p !== listed || levels.childCount == 0) { listed = p; listLevels(p) }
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

    private fun share(report: String) { Report.last(this, report)?.let { Report.share(this, it) } }

    private companion object {
        const val PICK_ROM = 1
        const val PICK_DISC = 2
        const val PICK_SAVES = 3
    }
}
