package app.emeraldgarden

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.emeraldgarden.haul.moveTo
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONException
import org.json.JSONObject

/** Where the pictures of the boxes can come from, with an account of the player's own. */
enum class ArtSource(val label: String) { IGDB("IGDB"), SCREENSCRAPER("ScreenScraper") }

/**
 * The official box art of the games. None of it is in the app: it is fetched only when the player links an account of their own, and it
 * stays on their device, as does the account. Neither gets into a backup or a report.
 */
class Covers(private val c: Context, private val web: Web = Web()) {
    private val prefs get() = c.getSharedPreferences("artwork", Context.MODE_PRIVATE)
    private val folder get() = File(c.noBackupFilesDir, "covers")

    /** The source that is linked, or null. */
    val linked: ArtSource? get() = prefs.getString("source", null)?.let { name -> ArtSource.entries.firstOrNull { it.name == name } }
    /** Gets the pictures again if an earlier version of the app picked them. Tells whether it did. Not on the main thread. */
    fun renew(): Boolean {
        val source = linked?.takeIf { prefs.getInt("rules", 1) < RULES } ?: return false
        val (first, second) = account(source)
        return runCatching { link(source, first, second) }.isSuccess
    }
    /** The two fields of the account, as the player typed them. */
    fun account(source: ArtSource) = prefs.run { getString("${source.name}1", "")!! to getString("${source.name}2", "")!! }

    /** ScreenScraper lets in only apps that it knows. Without its word for this one, there is nothing to link yet. */
    private val maker: Pair<String, String>? by lazy {
        runCatching { java.util.Properties().apply { load(App.asset(c.assets, "screenscraper.properties").reader()) } }.getOrNull()?.let { p -> p.getProperty("devid")?.let { id -> p.getProperty("devpassword")?.let { id to it } } }
    }
    fun open(source: ArtSource) = source == ArtSource.IGDB || maker != null

    private fun file(game: GameInfo) = File(folder, "${game.name.lowercase()}.image")
    fun has(game: GameInfo) = file(game).exists()
    fun count() = GameInfo.entries.count(::has)

    /** No larger than any screen shows it. */
    fun picture(game: GameInfo): Bitmap? = file(game).takeIf(File::exists)?.let { runCatching { decode(it.readBytes()) }.getOrNull() }?.let { b ->
        val large = maxOf(b.width, b.height)
        if (large <= LARGE) b else Bitmap.createScaledBitmap(b, maxOf(1, b.width * LARGE / large), maxOf(1, b.height * LARGE / large), true)
    }

    /** Forgets the account and the pictures. */
    fun unlink() { prefs.edit().clear().commit(); GameInfo.entries.forEach { file(it).delete() } }

    /**
     * Looks the games up, keeps the pictures, and then the account. Gives how many it found. Not on the main thread. Throws an
     * [IOException] with a reason for the player.
     */
    fun link(source: ArtSource, first: String, second: String, progress: (Int, Int) -> Unit = { _, _ -> }): Int {
        if (first.isBlank() || second.isBlank()) throw IOException("Fill in both fields first.")
        val from = try { if (source == ArtSource.IGDB) igdb(first.trim(), second.trim()) else screenScraper(first.trim(), second) } catch (_: JSONException) { throw IOException("${source.label} sent an answer that the app does not understand. Try again later.") }
        if (from.isEmpty()) throw IOException("${source.label} has no pictures for these games right now.")
        folder.mkdirs()
        var done = 0
        from.entries.forEachIndexed { i, (game, address) ->
            progress(i, from.size)
            val bytes = runCatching { web.get(address) }.getOrNull()?.takeIf { it.status == 200 }?.bytes ?: return@forEachIndexed
            if (runCatching { decode(bytes) }.getOrNull() == null) return@forEachIndexed
            val fresh = File(folder, "new")
            fresh.writeBytes(bytes)
            if (fresh.moveTo(file(game))) done++
        }
        if (done == 0) throw IOException("The pictures could not be downloaded. Check your internet connection and try again.")
        // What it has no picture for any more was the wrong one.
        for (game in GameInfo.entries) if (game !in from) file(game).delete()
        prefs.edit().putInt("rules", RULES).putString("source", source.name).putString("${source.name}1", first.trim()).putString("${source.name}2", second.trim()).commit()
        return done
    }

    private fun decode(bytes: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.takeIf { it.width in 16..6000 && it.height in 16..6000 }

    // ---- IGDB, which lets one in through Twitch ----

    private fun igdb(id: String, secret: String): Map<GameInfo, String> {
        val login = web.post("https://id.twitch.tv/oauth2/token", "client_id=${enc(id)}&client_secret=${enc(secret)}&grant_type=client_credentials", mapOf("Content-Type" to "application/x-www-form-urlencoded"))
        if (login.status in listOf(400, 401, 403)) throw IOException("Twitch does not know this Client ID and Secret. Copy both again, and take care that nothing is missing.")
        val token = login.json("Twitch").getString("access_token")
        val names = GameInfo.entries.flatMap { it.names }.joinToString(" | ") { "name ~ \"$it\"" }
        val answer = web.post("https://api.igdb.com/v4/games", "fields name,cover.image_id,platforms.name,first_release_date; where cover != null & ($names); limit 200;", mapOf("Client-ID" to id, "Authorization" to "Bearer $token", "Accept" to "application/json", "Content-Type" to "text/plain"))
        if (answer.status in listOf(401, 403)) throw IOException("IGDB did not let this account in. Check the application on Twitch and try again.")
        return pickIgdb(org.json.JSONArray(answer.text("IGDB"))).mapValues { "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/${it.value}.jpg" }
    }

    // ---- ScreenScraper ----

    private fun screenScraper(user: String, password: String): Map<GameInfo, String> {
        val (id, word) = maker ?: throw IOException("ScreenScraper is not open for this app yet.")
        val found = LinkedHashMap<GameInfo, String>()
        for (game in GameInfo.entries) {
            val system = when (game.system) { "Genesis" -> 1; "Sega CD" -> 20; "GameCube" -> 13; else -> 12 }
            val answer = web.get("https://api.screenscraper.fr/api2/jeuRecherche.php?devid=${enc(id)}&devpassword=${enc(word)}&softname=EmeraldGarden&output=json&ssid=${enc(user)}&sspassword=${enc(password)}&systemeid=$system&recherche=${enc(game.names[0])}")
            val text = answer.bytes.decodeToString()
            if ("Erreur de login" in text && "veloppeur" in text) throw IOException("ScreenScraper does not let this app in at the moment. Use IGDB instead.")
            if ("Erreur de login" in text || answer.status == 403) throw IOException("ScreenScraper does not know this name and password.")
            if (answer.status == 429 || answer.status == 430) throw IOException("ScreenScraper says that your account has asked for enough today. Try again tomorrow.")
            if (answer.status != 200) continue
            // It leaves lone backslashes in its texts.
            pickScreenScraper(JSONObject(text.replace(Regex("\\\\(?![\"\\\\/bfnrtu])"), "\\\\\\\\")), game)?.let { found[game] = it }
        }
        return found
    }

    companion object {
        private const val LARGE = 900
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        private fun plain(name: String) = name.lowercase().filter(Char::isLetterOrDigit)
        private fun fits(system: String, platforms: List<String>) = platforms.any { p ->
            when (system) { "Genesis" -> "Genesis" in p || "Mega Drive" in p; "Sega CD" -> "Sega CD" in p || "Mega-CD" in p || "Mega CD" in p; "GameCube" -> "GameCube" in p; else -> p == "Game Boy Advance" }
        }

        /** This many years off is still the same game, on its way from one country to another. */
        private const val NEAR = 3
        /** Goes up when the app picks the pictures differently, so that it gets them again. */
        private const val RULES = 3
        private fun year(game: JSONObject) = game.optLong("first_release_date").takeIf { it != 0L }?.let { java.time.Instant.ofEpochSecond(it).atOffset(java.time.ZoneOffset.UTC).year }

        /** The number of the picture for each game: the same name, on the same console, and from the same time. */
        internal fun pickIgdb(all: org.json.JSONArray): Map<GameInfo, String> {
            val games = (0 until all.length()).map(all::getJSONObject).filter { it.optJSONObject("cover")?.optString("image_id").orEmpty().matches(Regex("[A-Za-z0-9_]+")) }
            return GameInfo.entries.mapNotNull { game ->
                val named = game.names.firstNotNullOfOrNull { name -> games.filter { plain(it.optString("name")) == plain(name) }.ifEmpty { null } } ?: return@mapNotNull null
                val best = named.filter { g -> fits(game.system, g.optJSONArray("platforms")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name") } }.orEmpty()) }
                    // Fans make games of the same name for the same console, decades later. One without a date is the last choice.
                    .map { it to (year(it)?.let { y -> kotlin.math.abs(y - game.year) } ?: NEAR) }.filter { it.second <= NEAR }.minByOrNull { it.second }?.first
                best?.let { game to it.getJSONObject("cover").getString("image_id") }
            }.toMap()
        }

        /** The front of the American box, or of another one. */
        internal fun pickScreenScraper(answer: JSONObject, game: GameInfo): String? {
            val all = answer.optJSONObject("response")?.optJSONArray("jeux") ?: return null
            val wanted = game.names.map(::plain).toSet()
            for (i in 0 until all.length()) {
                val one = all.optJSONObject(i) ?: continue
                val names = one.optJSONArray("noms")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("text") } }.orEmpty()
                if (names.none { plain(it) in wanted }) continue
                val fronts = one.optJSONArray("medias")?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty().filter { it.optString("type") == "box-2D" && it.optString("url").startsWith("https://") }
                return (listOf("us", "wor", "ss", "eu", "jp").firstNotNullOfOrNull { r -> fronts.firstOrNull { it.optString("region") == r } } ?: fronts.firstOrNull())?.getString("url")
            }
            return null
        }
    }
}

/** Questions to the art services. The tests answer them themselves. */
open class Web {
    class Answer(val status: Int, val bytes: ByteArray) {
        fun text(who: String): String { if (status != 200) throw IOException("$who answered $status. Try again later."); return bytes.decodeToString() }
        fun json(who: String) = JSONObject(text(who))
    }

    fun get(address: String) = ask(address, null, emptyMap())
    fun post(address: String, body: String, headers: Map<String, String>) = ask(address, body, headers)

    protected open fun ask(address: String, body: String?, headers: Map<String, String>): Answer {
        val c = URL(address).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 25_000
            c.setRequestProperty("User-Agent", "EmeraldGarden")
            headers.forEach(c::setRequestProperty)
            if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val status = c.responseCode
            val from = if (status < 400) c.inputStream else c.errorStream
            return Answer(status, from?.use { read(it) } ?: ByteArray(0))
        } catch (_: java.net.UnknownHostException) { throw IOException("There is no internet connection right now.") }
        catch (e: IOException) { throw if (e.message?.endsWith(".") == true) e else IOException("The connection broke off. Try again.") }
        finally { c.disconnect() }
    }

    private fun read(from: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(1 shl 15)
        while (true) { val n = from.read(buffer); if (n < 0) return out.toByteArray(); out.write(buffer, 0, n); if (out.size() > MOST) throw IOException("The answer is too long.") }
    }

    private companion object { const val MOST = 12 shl 20 }
}
