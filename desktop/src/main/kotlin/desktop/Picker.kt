package desktop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.emeraldgarden.App
import app.emeraldgarden.Backdrop
import app.emeraldgarden.Part
import app.emeraldgarden.Ui
import app.emeraldgarden.Ui.below
import java.io.File
import java.util.concurrent.Executors
import java.util.function.Consumer

/** The app's own way to choose files: works with a controller, and shows only what fits [part]. [save] is the name of a file to
 *  make, null to open. [system] opens the dialog of the system instead, for places that this cannot reach. */
internal class Picker(context: Context, private val part: Part?, private val save: String?, private val many: Boolean, private val system: (Consumer<List<File>>) -> Unit, private val then: (List<File>) -> Unit) : FrameLayout(context) {
    /** What one folder has in it. */
    class Inside(val folder: File, val up: File?, val folders: List<File>, /** By their ending. Which of them really fit takes a look into each. */ val maybe: List<File>, val wrong: Boolean) { val files = ArrayList<File>() }

    private val kinds = KINDS[part]
    private val prefs = context.getSharedPreferences("picker", Context.MODE_PRIVATE)
    private val key = "last.${part ?: "any"}"
    private val reader = Executors.newSingleThreadExecutor { Thread(it, "folder").apply { isDaemon = true } }
    private val ticked = LinkedHashSet<File>()
    private val rows = HashMap<File, TextView>()
    @Volatile private var asked = 0
    private var note: View? = null
    private var here: Inside? = null
    @Volatile private var done = false

    private val path = Ui.text(context, "", 13f, Ui.dim).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.START }
    private val places = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context).apply { isFocusable = false; addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
    private val all = Ui.button(context, "Tick all") { tickAll() }
    private val go = Ui.button(context, if (save != null) "Save here" else "Add", primary = true) { if (save != null) here?.takeIf { !it.wrong }?.let { finish(listOf(free(it.folder, save))) } else if (ticked.isEmpty()) Desktop.toast("Choose a file first.", 2500) else finish(ticked.toList()) }

    init {
        isClickable = true
        addView(Backdrop(context, App.runner(context).color), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val page = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; val p = Ui.dp(context, 14); setPadding(p, p, p, p) }
        page.below(Ui.slab(context, Ui.red) {
            below(Ui.text(context, TITLES[part].takeIf { save == null } ?: "Where should the backup go?", 20f, Ui.accent, true), 0)
            below(path, 2)
        }, 0)
        val middle = LinearLayout(context).apply { isBaselineAligned = false }
        middle.addView(ScrollView(context).apply { isFocusable = false; addView(places, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 3f))
        middle.addView(scroll, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 7f).apply { marginStart = Ui.dp(context, 10) })
        page.addView(middle, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 10) })
        val buttons = listOfNotNull(Ui.button(context, "Cancel") { finish(emptyList()) }, if (Desktop.deck()) null else Ui.button(context, "$SYSTEM picker") { system { l -> if (l.isNotEmpty()) finish(l) } }, all.takeIf { many }, go.takeIf { many || save != null })
        page.below(Ui.row(context, *buttons.toTypedArray()), 10)
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        count()
        reader.execute {
            val known = places(part)
            val last = prefs.getString(key, null)?.let(::File)?.takeIf { it.isDirectory }
            val first = last ?: known.firstOrNull()?.second ?: File(System.getProperty("user.home"))
            Desktop.later {
                if (done) return@later
                for ((name, folder) in known) places.below(row(name, folder, true) { open(folder) }, if (places.childCount == 0) 0 else 4)
                open(first)
            }
        }
    }

    private fun open(folder: File) {
        val mine = ++asked
        path.text = folder.path
        reader.execute {
            val found = look(folder, kinds)
            Desktop.later { if (!done && mine == asked) show(found) }
            var others = 0
            for (f in found.maybe) {
                if (done || mine != asked) return@execute
                if (save != null || Fits.fits(context, f, part)) Desktop.later { if (!done && mine == asked) offer(found, f) } else others++
            }
            Desktop.later { if (!done && mine == asked) looked(found, others) }
        }
    }

    private fun show(found: Inside) {
        here = found
        rows.clear()
        note = null
        list.removeAllViews()
        found.up?.let { up -> add(row("Up one folder", up, true) { open(up) }) }
        for (f in found.folders.take(MOST)) add(row(f.name, f, true) { open(f) })
        if (found.wrong) say("This folder does not open.") else if (found.maybe.isNotEmpty() && save == null) say("Checking files\u2026")
        scroll.scrollTo(0, 0)
        post { requestFocus() }
    }

    private fun add(v: View) = list.below(v, if (list.childCount == 0) 0 else 4)

    /** The last line of the list, or none. */
    private fun say(text: String?) {
        note?.let(list::removeView)
        note = text?.let { Ui.slab(context) { below(Ui.text(context, it, 14f, Ui.dim), 0) }.also(::add) }
    }

    private fun offer(found: Inside, f: File) {
        if (found.files.size >= MOST) return
        found.files += f
        val said = note
        said?.let(list::removeView)
        add(row(f.name, f, false) { if (save != null) Unit else if (many) tick(f) else finish(listOf(f)) })
        said?.let(::add)
    }

    private fun looked(found: Inside, others: Int) {
        if (found.wrong) return
        val what = WHAT[part] ?: "files that fit"
        say(when {
            found.folders.size > MOST || found.files.size >= MOST -> "There is more in here than fits this list. The $SYSTEM picker shows all of it."
            save != null -> null
            found.files.isEmpty() -> "No $what in this folder." + if (others > 0) " Hidden: ${if (others == 1) "1 file" else "$others files"} the app cannot use." else ""
            others > 0 -> "Hidden: ${if (others == 1) "1 other file" else "$others other files"} the app cannot use."
            else -> null
        })
    }

    private fun row(name: String, file: File, folder: Boolean, click: () -> Unit): View = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = Ui.dp(context, 40)
        setPadding(Ui.dp(context, 10), Ui.dp(context, 4), Ui.dp(context, 10), Ui.dp(context, 4))
        Ui.paint(this, Ui.background)
        isClickable = true
        isFocusable = true
        addView(Sign(context, folder), LinearLayout.LayoutParams(Ui.dp(context, 20), Ui.dp(context, 18)))
        addView(Ui.text(context, name, 14f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, 10) })
        if (!folder && many) addView(Ui.text(context, if (file in ticked) "\u2713" else "", 16f, Ui.safe).also { rows[file] = it }, LinearLayout.LayoutParams(Ui.dp(context, 20), LayoutParams.WRAP_CONTENT))
        contentDescription = name
        setOnClickListener { click() }
    }

    private fun tick(f: File) {
        if (!ticked.add(f)) ticked.remove(f)
        rows[f]?.text = if (f in ticked) "\u2713" else ""
        count()
    }

    private fun tickAll() {
        val files = here?.files.orEmpty().toList()
        if (files.isEmpty()) return
        val on = !ticked.containsAll(files)
        for (f in files) if ((f in ticked) != on) tick(f)
    }

    private fun count() { if (save == null) { go.text = if (ticked.isEmpty()) "Add" else "Add ${ticked.size}"; go.alpha = if (ticked.isEmpty()) 0.5f else 1f } }

    private fun finish(files: List<File>) {
        if (done) return
        done = true
        reader.shutdownNow()
        files.firstOrNull()?.absoluteFile?.parentFile?.let { prefs.edit().putString(key, it.path).apply() }
        then(files)
    }

    /** The first of the list, not of the places beside it. */
    override fun requestFocus(way: Int, from: android.graphics.Rect?): Boolean = (0 until list.childCount).map(list::getChildAt).firstOrNull { it.isFocusable }?.requestFocus(way, from) ?: super.requestFocus(way, from)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (super.dispatchKeyEvent(event)) return true
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        // The second half of the key, or the screen below would take it.
        if (event.action == KeyEvent.ACTION_UP) finish(emptyList())
        return true
    }

    /** A folder or a sheet of paper. */
    private class Sign(context: Context, private val folder: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (folder) Ui.accent else Ui.dim }
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val p = Path()
            val points = if (folder) floatArrayOf(0f, .08f, .4f, .08f, .5f, .24f, 1f, .24f, 1f, .95f, 0f, .95f) else floatArrayOf(.18f, 0f, .62f, 0f, .84f, .26f, .84f, 1f, .18f, 1f)
            for (i in points.indices step 2) if (i == 0) p.moveTo(points[0] * w, points[1] * h) else p.lineTo(points[i] * w, points[i + 1] * h)
            p.close()
            canvas.drawPath(p, paint)
        }
    }

    companion object {
        private const val MOST = 300
        private val KINDS = mapOf(
            Part.GAMES to listOf("md", "gen", "bin", "gba", "chd", "zip"),
            Part.DISC to listOf("iso", "gcm", "rvz", "gcz", "ciso"),
            Part.SAVE to listOf("gci", "raw"),
            Part.BACKUP to listOf("zip"),
        )
        private val WHAT = mapOf(Part.GAMES to "Sonic games the app plays", Part.DISC to "USA disc of Sonic Adventure 2: Battle", Part.SAVE to "SA2B saves", Part.BACKUP to "Emerald Garden backups")
        private val TITLES = mapOf(Part.GAMES to "Choose your Sonic games", Part.DISC to "Choose your SA2B disc", Part.SAVE to "Choose your SA2B save files", Part.BACKUP to "Choose a backup")

        fun look(folder: File, kinds: List<String>?): Inside {
            val inside = folder.listFiles()?.filter { !it.name.startsWith(".") && !it.name.startsWith("$") && !it.isHidden }
            val (folders, files) = inside.orEmpty().sortedBy { it.name.lowercase() }.partition { it.isDirectory }
            return Inside(folder, folder.absoluteFile.parentFile, folders, files.filter { kinds == null || it.extension.lowercase() in kinds }, inside == null)
        }

        /** A name that is not taken yet, so that no backup writes over another. */
        fun free(folder: File, name: String): File {
            val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
            return generateSequence(1) { it + 1 }.map { File(folder, if (it == 1) name else "${name.take(dot)} ($it)${name.drop(dot)}") }.first { !it.exists() }
        }

        private val SYSTEM = if (Desktop.windows()) "Windows" else "System"

        /** Downloads and the like have names in the player's language, which the desktop keeps in a file. */
        private fun named(home: String, name: String): File {
            val line = runCatching { File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "user-dirs.dirs").readLines() }.getOrNull()?.find { it.startsWith("XDG_${if (name == "Downloads") "DOWNLOAD" else name.uppercase()}_DIR=") }
            return File(line?.substringAfter('=')?.trim('"')?.replace("\$HOME", home) ?: "$home/$name")
        }

        /** Where Dolphin keeps its card, by itself and from Flatpak (as on a Steam Deck), and where EmuDeck has the games. */
        private fun linux(home: String, part: Part?): List<Pair<String, File>> =
            if (part == Part.SAVE) listOf(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", "$home/.var/app/org.DolphinEmu.dolphin-emu/data").map { "Dolphin saves" to File(it, "dolphin-emu/GC/USA/Card A") }
            else (listOf("EmuDeck games" to File(home)) + drives().map { "EmuDeck on drive" to it.second }).map { (name, at) -> name to File(at, "Emulation/roms") }

        /** SD cards and USB drives. The Steam Deck has them under /run/media, some systems one folder deeper, by the player's name. */
        private fun drives(): List<Pair<String, File>> = listOf("/run/media", "/media").flatMap { at -> File(at).listFiles().orEmpty().filter { it.isDirectory } }
            .flatMap { if (it.name == System.getProperty("user.name")) it.listFiles().orEmpty().filter(File::isDirectory) else listOf(it) }
            .filter { it.canRead() && !it.list().isNullOrEmpty() }
            // The Steam Deck has a second name for the same card.
            .distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.path) }.sortedBy { it.name }.take(6).map { "Drive ${it.name}" to it }

        private fun places(part: Part?): List<Pair<String, File>> {
            val home = System.getProperty("user.home")
            fun known(name: String) = System.getProperty("eg.${name.lowercase()}")?.let(::File) ?: named(home, name)
            val dolphin = if (part != Part.SAVE) emptyList() else listOfNotNull(known("Documents"), System.getenv("APPDATA")?.let(::File)).map { "Dolphin saves" to File(it, "Dolphin Emulator/GC/USA/Card A") }
            val own = listOf("Downloads", "Documents", "Desktop").map { it to known(it) }
            if (!Desktop.windows()) return (linux(home, part) + own).filter { it.second.isDirectory } + ("Home" to File(home)) + drives() + ("Computer" to File("/"))
            return (dolphin + own).filter { it.second.isDirectory } + ("Home" to File(home)) + File.listRoots().orEmpty().map { "Drive ${it.path.trimEnd('\\')}" to it }
        }
    }
}
