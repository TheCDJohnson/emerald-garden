package app.emeraldgarden

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.net.Uri
import android.view.Display
import app.emeraldgarden.Rom.Companion.plus
import app.emeraldgarden.Rom.Companion.start
import app.emeraldgarden.haul.HaulConfig
import app.emeraldgarden.haul.Journal
import app.emeraldgarden.haul.moveTo
import java.io.File
import java.io.IOException
import java.io.InputStream
import org.json.JSONObject

/** What the home screen, the level and the garden share. Each of them runs in its own process, so it all lives in files. */
object App {
    private const val CD = ".chd"
    private const val ADVANCE = ".gba"
    private const val STAGES = "sa2b-stages-gamecube-usa.json"
    private const val LITTLE = 16L shl 20
    /** In the order the games appear in the app. The first game the player has also gives their very first level. */
    private val PROFILES = listOf("sonic1-genesis-rev00.json", "sonic2-genesis-rev00.json", "sonic2-genesis-rev01.json", "sonic2-genesis-rev02.json", "soniccd-segacd-usa.json", "sonic3-genesis.json",
        "sonicknuckles-genesis.json", "sonic3k-genesis.json", "knuckles2-genesis.json",
        "sonicadvance-gba-usa.json", "sonicadvance2-gba-usa.json", "sonicadvance3-gba-usa.json", STAGES)

    /** Ask for it anew each time: a level changes some of it from its own process, and this looks whether it did. */
    @Suppress("DEPRECATION") fun prefs(c: Context) = c.getSharedPreferences("setup", Context.MODE_MULTI_PROCESS)!!
    fun config(assets: AssetManager) = HaulConfig(asset(assets, "haul.json"))
    fun journal(c: Context) = config(c.assets).let { Journal(File(c.filesDir, "journal.json"), it.maxRings, it.maxEmblems) }
    /** Whether the player wants the games in 16:9, or null for what fits the screen. */
    fun wide(c: Context): Boolean? = prefs(c).run { if (contains("wide")) getBoolean("wide", true) else null }
    /** Whether 16:9 fills more of a screen of this size than 4:3 does. */
    fun fitsWide(width: Int, height: Int) = maxOf(width, height) > minOf(width, height) * 1.54f
    /** The frame rate the player wants from every game: "original", "60" or "120". */
    fun rate(c: Context) = prefs(c).getString("rate", "120")!!
    /** Whether the console gets a faster processor, so that the games do not slow down. */
    fun fast(c: Context) = prefs(c).getBoolean("fast", true)
    /** How many screens the player wants the app to use: "auto", "dual" or "single". Versions 0.47 to 0.51 kept only whether it was one. */
    fun screens(c: Context) = prefs(c).run { getString("screens", null) ?: if (getBoolean("oneScreen", false)) "single" else "auto" }
    /** Whether there are buttons on the glass, over the games. */
    fun touch(c: Context) = prefs(c).getBoolean("touch", false)
    fun touch(c: Context, on: Boolean) = prefs(c).edit().putBoolean("touch", on).apply()
    /** Whether the Sonic games keep the edges of their pixels, in place of a smooth picture. */
    fun sharp(c: Context) = prefs(c).getBoolean("sharp", true)
    fun sharp(c: Context, on: Boolean) = prefs(c).edit().putBoolean("sharp", on).apply()
    /** Who the player wants to run as, in the games that have them. */
    fun runner(c: Context) = Runner.of(prefs(c).getString("runner", null))
    fun runner(c: Context, runner: Runner) = prefs(c).edit().putString("runner", runner.id).apply()
    /** The 2.5D look of the Sonic games. */
    fun stage(c: Context) = Stage.of(prefs(c).getString("stage", null))
    fun stage(c: Context, stage: Stage) = prefs(c).edit().putString("stage", stage.save()).apply()
    /** The cheat that opens every level in the level select. */
    fun allLevels(c: Context) = prefs(c).getBoolean("allLevels", false)
    /** The trait of a chao that the drops of the enemies are for, as [HaulConfig.traits] calls it, or null for all. */
    fun focus(c: Context): String? = prefs(c).getString("focus", null)
    fun focus(c: Context, trait: String?) = prefs(c).edit().putString("focus", trait).apply()
    /** Where the four round buttons of the controller stand. */
    fun pad(c: Context) = Pad.of(prefs(c).getString("controller", null))
    fun pad(c: Context, pad: Pad) = prefs(c).edit().putString("controller", pad.toString()).apply()
    /** The act that comes next for a player who takes the levels of [p] in order. */
    fun inOrder(c: Context, p: Profile): Act = p.inOrder(runner(c)).let { all -> prefs(c).getString("order:${p.game}", null).let { key -> all.firstOrNull { it.key == key } } ?: all.first() }
    /** Another process looks at it right after this one has ended. */
    fun inOrder(c: Context, p: Profile, next: Act) = prefs(c).edit().putString("order:${p.game}", next.key).commit()
    fun disc(c: Context): Uri? = prefs(c).getString("disc", null)?.let(Uri::parse)
    fun asset(assets: AssetManager, name: String) = assets.open(name).bufferedReader().use { it.readText() }

    /** Private copies of the games, because the core opens a game by path. Android removes them with the app. Up to version 0.20 there was one, game.md. */
    private fun files(c: Context) = c.noBackupFilesDir.listFiles { f -> f.name.startsWith("game") && listOf(".md", CD, ADVANCE).any(f.name::endsWith) }.orEmpty().toList()
    fun hasGame(c: Context) = files(c).isNotEmpty() || disc(c) != null
    /** The stages on the disc of the garden. */
    fun stages(c: Context) = Game(Profile(asset(c.assets, STAGES)), Rom(ByteArray(0), "GSNE8P", "SONIC ADVENTURE 2 BATTLE"), File(""))
    /** Changes with everything that a state of the console in Dolphin depends on. */
    fun stageStamp(c: Context, wide: Boolean) = "${c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime} $wide ${disc(c)}"

    /** The games the player added. Leaves out what cannot be read. Takes a moment. */
    fun games(c: Context): List<Game> = files(c).sorted().mapNotNull { file -> runCatching {
        val kept = when { file.name.endsWith(CD) -> CdFile.read(file); file.name.endsWith(ADVANCE) -> AdvanceGame.read(file); else -> file.inputStream().use(Rom::read) }
        recognize(c.assets, kept)?.let { (p, rom) ->
            // A copy from before version 0.57 can still have the codes that [Rom.withoutCodes] takes out.
            if (rom !== kept && rom.bytes.size == kept.bytes.size) replace(file, rom.bytes)
            Game(p, rom, file)
        }
    }.getOrNull() }.plus(listOfNotNull(if (disc(c) != null) runCatching { stages(c) }.getOrNull() else null))
        .distinctBy { it.profile.game }.sortedBy { titles(c.assets).indexOf(it.profile.title) }

    /** Every game the app can play, by its short name. */
    fun titles(assets: AssetManager): List<String> = PROFILES.map { JSONObject(asset(assets, it)).getString("title") }.distinct()

    /** The game that another one has in it, by their titles: whole to part. */
    fun parts(assets: AssetManager): Map<String, String> = PROFILES.map { JSONObject(asset(assets, it)) }.filter { it.has("holds") }.associate { it.getString("title") to it.getString("holds") }

    /** The profile for this game, and the game as the app plays it. Null when the app does not know the game. */
    private fun recognize(assets: AssetManager, rom: Rom): Pair<Profile, Rom>? {
        val top = rom.lockedOn()?.version
        val json = PROFILES.map { asset(assets, it) }.firstOrNull { text ->
            val o = JSONObject(text)
            // Games on the same cartridge differ in what is on top of it.
            rom.version.startsWith(o.getString("headerVersion")) && o.optString("lockedOn").let { if (it.isEmpty()) top == null else top?.startsWith(it) == true }
        } ?: return null
        val places = JSONObject(json).optJSONObject("emulatorCodes")?.getJSONArray("places")
        val game = rom.withoutCodes(places?.let { a -> (0 until a.length()).map { a.getString(it).removePrefix("0x").toInt(16) } }.orEmpty())
        return Profile(json, game.bytes) to game
    }

    /** Keeps a copy of the game in [input], which can be a CD or a ZIP. Throws [IllegalArgumentException] with a reason. */
    fun add(c: Context, input: InputStream): List<Profile> {
        val start = input.start(AdvanceGame.HEADER)
        val all = start.inputStream() + input
        return when {
            CdFile.isOne(start) -> addDisc(c, all)
            AdvanceGame.isOne(start) -> addAdvance(c, all)
            // The first game in it.
            Rom.isZip(start) -> requireNotNull(Rom.unzip(all) { first, inner -> if (AdvanceGame.isOne(first)) addAdvance(c, inner) else Rom.genesis(inner)?.let { add(c, it) } }) { "There is no game for the Genesis or the Game Boy Advance in that ZIP." }
            else -> add(c, Rom.read(all))
        }
    }

    /** What the games the app knows say they are, at the start of the file. */
    private var known: Set<String>? = null
    private fun known(assets: AssetManager) = known ?: PROFILES.map { JSONObject(asset(assets, it)).getString("headerVersion") }.toSet().also { known = it }

    /** Whether [add] would take [file]. Reads no more of it than that needs, for a picker that shows only what fits. */
    fun knows(c: Context, file: File): Boolean = try {
        val start = file.inputStream().use { it.start(PEEK) }
        when {
            CdFile.isOne(start) -> recognize(c.assets, CdFile.read(file)) != null
            Rom.isZip(start) -> java.util.zip.ZipFile(file).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory && it.size in PEEK..LARGEST }.take(100).any { e -> zip.getInputStream(e).use { it.start(PEEK) }.let { knows(c, it, e.size) { zip.getInputStream(e) } } }
            }
            else -> knows(c, start, file.length()) { file.inputStream() } && (!AdvanceGame.isOne(start) || AdvanceGame.read(file).let { it.sha1 == recognize(c.assets, it)?.first?.sha1 })
        }
    } catch (_: IOException) { false } catch (_: IllegalArgumentException) { false }

    private fun knows(c: Context, start: ByteArray, size: Long, open: () -> InputStream): Boolean {
        if (AdvanceGame.isOne(start)) return size == recognize(c.assets, AdvanceGame.header(start))?.first?.advance?.size?.toLong()
        // Most files are other games, and their first bytes are enough to tell.
        if (start.size < PEEK || known(c.assets).none(Rom(start).version::startsWith)) return false
        return open().use(Rom::genesis)?.games()?.any { recognize(c.assets, it) != null } == true
    }

    /** As far as the names in the header of a Genesis game go. */
    private const val PEEK = 0x200
    private const val LARGEST = 32L shl 20

    /** A CD has a few hundred MB, so it goes to the storage at once and is looked at there. */
    private fun addDisc(c: Context, input: InputStream) = addLarge(c, input, CD) { file ->
        val disc = CdFile.read(file)
        requireNotNull(recognize(c.assets, disc)) { "This is not a disc the app knows (${disc.version}). It plays the USA version of Sonic CD." }.first
    }

    /** The app changes these games as they run, at exact places, so it takes only the very copies it knows. */
    private fun addAdvance(c: Context, input: InputStream) = addLarge(c, input, ADVANCE) { file ->
        val rom = AdvanceGame.read(file)
        val (profile) = requireNotNull(recognize(c.assets, rom)) { "${rom.title} (${rom.version}) is not supported. The app plays the USA versions of Sonic Advance 1, 2 and 3." }
        require(file.length() == profile.advance!!.size.toLong() && rom.sha1 == profile.sha1) { "This copy of ${profile.title} is not complete, or somebody changed it. The app needs the original game." }
        profile
    }

    private fun addLarge(c: Context, input: InputStream, ending: String, look: (File) -> Profile): List<Profile> {
        val fresh = File(c.noBackupFilesDir, "game.new")
        try {
            try { fresh.outputStream().use { input.copyTo(it, 1 shl 20) } } catch (e: IOException) {
                require(c.noBackupFilesDir.usableSpace > LITTLE) { "There is not enough free space on this device. The app keeps its own copy of the game." }
                throw e
            }
            val profile = look(fresh)
            check(fresh.moveTo(File(c.noBackupFilesDir, "game-${profile.game}$ending"))) { "Could not save the game." }
            return listOf(profile)
        } finally { fresh.delete() }
    }

    /**
     * Keeps a copy of each game in [rom], in place of another version of the same game. Once Sonic 3 and Sonic & Knuckles are
     * both there, it puts them together. Throws [IllegalArgumentException] with a reason.
     */
    fun add(c: Context, rom: Rom): List<Profile> {
        val found = rom.games().mapNotNull { recognize(c.assets, it) }
        require(found.isNotEmpty()) { "${rom.title} (${rom.version}) is not supported yet. The app plays ${list(titles(c.assets), "and")} so far." }
        for ((profile, game) in found) keep(c, profile, game)
        val kept = games(c).filter { !it.profile.onSa2b }.map { it.rom }
        kept.firstNotNullOfOrNull { base -> kept.firstOrNull(base::takes)?.let(base::with) }?.let { recognize(c.assets, it) }?.let { (profile, game) -> keep(c, profile, game) }
        return found.map { it.first }
    }

    private fun keep(c: Context, profile: Profile, game: Rom) {
        val old = games(c).filter { it.profile.game == profile.game }
        // Sonic & Knuckles alone is a part of the two together.
        if (old.any { it.rom.bytes.size > game.bytes.size && it.profile.id != profile.id }) return
        val file = File(c.noBackupFilesDir, "game-${profile.game}.md")
        replace(file, game.bytes)
        old.forEach { if (it.file != file) it.file.delete() }
    }

    private fun replace(file: File, bytes: ByteArray) {
        val fresh = File(file.path + ".new")
        fresh.writeBytes(bytes)
        check(fresh.moveTo(file)) { "Could not save the game." }
    }

    /** For example "3 items and 1 ring". Leaves out what there is none of. */
    fun haul(items: Int, rings: Int, special: Int = 0): String = listOf(items to "item", special to "special item", rings to "ring").filter { it.first > 0 }
        .map { (n, what) -> "%,d %s".format(n, if (n == 1) what else what + "s") }
        .let { list(it, "and") }

    /** For example "one, two [word] three". */
    fun list(names: List<String>, word: String) = if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString(", ") + " $word " + names.last()

    /** True while a garden visit may still be running in its own process. */
    fun gardenRuns(c: Context) = runs(c, ":garden")
    fun levelRuns(c: Context) = runs(c, ":game") || runs(c, ":stage")
    fun tinyRuns(c: Context) = runs(c, ":tiny")
    private fun runs(c: Context, process: String) = c.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty().any { it.processName.endsWith(process) }

    /** Starts [act], or a random one. With [order], the game's other acts follow it one after the other. */
    fun play(from: Activity, act: String? = null, order: Boolean = false) = play(from, Intent().putExtra(GameActivity.EXTRA_ACT, act).putExtra(GameActivity.EXTRA_ORDER, order))
    /** Starts what [extras] say. */
    fun play(from: Activity, extras: Intent) = open(from, Intent(from, if (extras.getStringExtra(GameActivity.EXTRA_ACT)?.startsWith("sa2b:") == true) StageActivity::class.java else GameActivity::class.java).putExtras(extras).shape(from, GameActivity.EXTRA_WIDE).putExtra(GameActivity.EXTRA_RATE, rate(from)))

    /** From an act of one game to [act] of another. The process with the core has to end in between. */
    fun change(from: Activity, act: Act, skipped: List<String>, order: Boolean = false) = open(from, Intent(from, ChangeActivity::class.java).putExtra(GameActivity.EXTRA_ACT, act.key).putExtra(GameActivity.EXTRA_ORDER, order)
        .putExtra(GameActivity.EXTRA_SKIPPED, skipped.toTypedArray()).putExtra(ChangeActivity.EXTRA_NAME, act.name).putExtra(ChangeActivity.EXTRA_COLOR, act.color))

    /** Opens the garden with everything that waits. The main menu comes after it. */
    fun garden(from: Activity) {
        open(from, Intent(from, GardenActivity::class.java).setData(disc(from) ?: return)
            .shape(from, GardenActivity.EXTRA_WIDE))
    }

    /** Opens the Tiny Chao Garden by itself. */
    fun tiny(from: Activity) = open(from, Intent(from, TinyActivity::class.java))

    /** Only a game itself knows which screen it will be on, so it gets no word when the player leaves the shape to the app. */
    private fun Intent.shape(c: Context, extra: String) = apply { wide(c)?.let { putExtra(extra, it) } }

    /** From the garden, once it is saved, back into it as [hero]. */
    fun gardenAgain(from: Activity, hero: Hero) = open(from, Intent(from, ChangeActivity::class.java)
        .putExtra(ChangeActivity.EXTRA_GARDEN, true).putExtra(ChangeActivity.EXTRA_HERO, hero.id))

    private fun open(from: Activity, intent: Intent) = from.startActivity(
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
    )
}
