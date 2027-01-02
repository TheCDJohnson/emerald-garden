package app.emeraldgarden

import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class ArtAndIconsTest {
    private val app get() = RuntimeEnvironment.getApplication()

    // ---- the icons on the disc, with a disc of our own making ----

    private fun ByteArrayOutputStream.be16(v: Int) { write(v shr 8); write(v) }
    private fun ByteArrayOutputStream.be32(v: Int) { be16(v ushr 16); be16(v) }
    private fun ByteArrayOutputStream.le32(v: Int) = be32(Integer.reverseBytes(v))

    /** A picture of 8 x 8 where every pixel is [color], in RGB5A3. */
    private fun flat(color: Int) = picture(5, 0, ByteArrayOutputStream().apply { repeat(64) { be16(color) } }.toByteArray())
    private fun picture(form: Int, flags: Int, data: ByteArray, size: Int = 8) = ByteArrayOutputStream().apply {
        write("GVRT".toByteArray()); le32(8 + data.size); be16(0); write(flags); write(form); be16(size); be16(size); write(data)
    }.toByteArray()
    private fun gvm(pictures: List<ByteArray>) = ByteArrayOutputStream().apply {
        write("GVMH".toByteArray()); le32(24); be16(0); be16(pictures.size); write(ByteArray(20)); pictures.forEach(::write)
    }.toByteArray()
    /** With names in front, and room between the pictures that is no round number. */
    private fun named(pictures: List<ByteArray>, order: List<Int>) = ByteArrayOutputStream().apply {
        write("GVMH".toByteArray()); le32(4 + 30 * pictures.size); be16(8); be16(pictures.size)
        order.forEach { be16(it); write(ByteArray(28)) }; pictures.forEach { write(ByteArray(3)); write(it) }
    }.toByteArray()
    /** Everything as it is, which is a way to pack too. */
    private fun prs(bytes: ByteArray) = ByteArrayOutputStream().apply {
        val bits = ArrayList<Pair<Int, ByteArray>>()
        for (b in bytes) bits += 1 to byteArrayOf(b)
        bits += 0 to ByteArray(0); bits += 1 to byteArrayOf(0, 0)
        for (eight in bits.chunked(8)) { write(eight.foldIndexed(0) { i, all, (bit, _) -> all or (bit shl i) }); eight.forEach { write(it.second) } }
    }.toByteArray()
    private fun dol(address: Int, words: List<Int>) = ByteArrayOutputStream().apply {
        val head = IntArray(64); head[7] = 0x100; head[18 + 7] = address - 8; head[36 + 7] = 8 + 4 * words.size
        head.forEach { be32(it) }; be32(1); be32(2); words.forEach { be32(it) }
    }.toByteArray()

    @Test fun everyIconGoesToItsItem() {
        val profile = JSONObject(File("../profiles/sa2b-gamecube-usa.json").readText())
        // The picture for kind k is at 24 - k and has k as its blue.
        val archive = prs(gvm(List(25) { flat(0x8000 or (24 - it)) }))
        val found = DiscIcons.find(profile, archive, dol(0x80173FD0.toInt(), List(25) { 24 - it }))
        assertEquals(25, found.size)
        val kinds = profile.getJSONObject("kinds")
        for ((name, p) in found) { val k = kinds.getInt(name); assertEquals(name, 0xFF000000.toInt() or (k shl 3 or (k shr 2)), p.colors[37]) }
        for (bad in listOf(List(25) { 0 }, List(25) { 2 * it + 9 })) assertTrue("a table that does not fit", runCatching { DiscIcons.find(profile, archive, dol(0x80173FD0.toInt(), bad)) }.exceptionOrNull() is IOException)
        assertTrue("another program", runCatching { DiscIcons.find(profile, archive, dol(0x80100000.toInt(), List(25) { it })) }.exceptionOrNull() is IOException)
    }

    /** The table of a real disc: the game counts the pictures of the whole disc in one row. */
    @Test fun iconsByTheirNumbers() {
        val profile = JSONObject(File("../profiles/sa2b-gamecube-usa.json").readText())
        val kinds = profile.getJSONObject("kinds")
        val table = listOf(17, 4, 13, 7, 2, 9, 11, 19, 5, 10, 16, 6, 18, 14, 0, 15, 8, 1, 3, 20, 12, 21, 24, 23, 22).map { 140590 + it }
        val program = dol(0x80173FD0.toInt(), table)
        // Every picture has its kind as its blue, and they lie in no order at all.
        fun lies(at: List<Int>, front: Boolean, before: String?) = ByteArrayOutputStream().apply {
            val step = if (front) 38 else 2
            write("GVMH".toByteArray()); le32(4 + step * at.size); be16(if (front) 15 else 0); be16(at.size)
            at.forEachIndexed { i, id -> be16(i); if (front) { write(ByteArray(28)); be16(5); be16(0x11); be32(id) } }
            for (id in at) { before?.let { write(it.toByteArray()); le32(8); be32(id); be32(0) }; write(flat(0x8000 or maxOf(0, table.indexOf(id)))) }
        }.toByteArray()
        val mixed = List(25) { 140590 + it * 7 % 25 }
        for ((what, archive) in listOf("in front" to lies(mixed, true, null), "in front, with empty ones too" to lies(mixed, true, "GBIX"), "before each" to lies(mixed, false, "GBIX"), "before each, the other way" to lies(mixed, false, "GCIX"), "none, in a row" to lies(mixed.sorted(), false, null))) {
            val found = DiscIcons.find(profile, prs(archive), program)
            assertEquals(what, 25, found.size)
            for ((name, p) in found) { val k = kinds.getInt(name); assertEquals("$what: $name", 0xFF000000.toInt() or (k shl 3 or (k shr 2)), p.colors[37]) }
        }
        val wrong = runCatching { DiscIcons.find(profile, prs(lies(mixed.map { it + 100 }, true, null)), dol(0x80173FD0.toInt(), table.map { it * 2 })) }.exceptionOrNull()
        assertTrue("says what is there: ${wrong?.message}", wrong is IOException && "140690" in wrong.message!! && wrong.message!!.length < 200)
    }

    @Test fun iconsAreKeptAndForgotten() {
        App.prefs(app).edit().putString("disc", "content://disc").commit()
        assertTrue(DiscIcons.wanted(app))
        val items = listOf(prs(gvm(List(25) { flat(0x8000 or it) })), dol(0x80173FD0.toInt(), List(25) { it }), "AL_PANEL.PRS\nZANKI_SONIC.PRS".toByteArray())
        // With its number in front, as on the disc.
        fun head(color: Int) = "GBIX".toByteArray() + ByteArray(12) + flat(0x8000 or color)
        DiscIcons.fetch(app) { names -> if ("*" in names) { assertEquals(listOf("AL_PANEL.PRS", "", "*"), names); items } else { assertEquals(11, names.size); names.map { head(if (it == "ZANKI_EGG2.GVR") 31 else 0) } } }
        assertFalse(DiscIcons.wanted(app)); assertNull(DiscIcons.problem(app))
        assertFalse("the next version does not read it again", App.prefs(app).getString("discIcons", "")!!.contains(Updates.installed(app)))
        DiscIcons.load(app)
        val config = App.config(app.assets)
        val animal = Item(ItemType.ANIMAL, "penguin")
        assertTrue(DiscIcons.ready && DiscIcons.has(animal) && config.maxRings > 0)
        assertTrue(Hero.entries.all { DiscIcons.face(it) != null })
        // Its two halves, with the edge: 18 by 10, and the right half is blue.
        DiscIcons.face(Hero.EGGMAN)!!.let { b -> assertEquals(1.8f, b.width / b.height.toFloat(), 0.01f); assertEquals(0xFF000000.toInt(), b.getPixel(b.width / 4, b.height / 2)); assertEquals(0xFF0000FF.toInt(), b.getPixel(b.width * 3 / 4, b.height / 2)); assertEquals(0xFFFFFFFF.toInt(), b.getPixel(2, 2)) }
        // The icons stay when the characters are missing, and the other way around.
        App.prefs(app).edit().putString("disc", "content://half").commit()
        DiscIcons.fetch(app) { names -> if ("*" in names) items else names.map { null } }
        DiscIcons.load(app)
        assertEquals("ZANKI_SONIC.GVR is not among the 2 files of the disc, but ZANKI_SONIC.PRS", DiscIcons.problem(app))
        assertTrue(DiscIcons.ready && DiscIcons.face(Hero.SONIC) == null)
        DiscIcons.fetch(app) { names -> if ("*" in names) listOf(null) + items.drop(1) else names.map { head(1) } }
        DiscIcons.load(app)
        assertTrue(!DiscIcons.ready && DiscIcons.face(Hero.SONIC) != null && "AL_PANEL.PRS" in DiscIcons.problem(app)!!)
        // Another disc without them.
        App.prefs(app).edit().putString("disc", "content://other").commit()
        assertTrue(DiscIcons.wanted(app))
        DiscIcons.fetch(app) { names -> if ("*" in names) listOf(null, ByteArray(1), "A.PRS\nMY_PANEL.PRS\n".toByteArray()) else names.map { null } }
        assertTrue(DiscIcons.problem(app)!!.startsWith("AL_PANEL.PRS is not among the 2 files of the disc, but MY_PANEL.PRS, and ZANKI_SONIC.GVR is not")); assertFalse(DiscIcons.wanted(app))
        DiscIcons.load(app); assertFalse(DiscIcons.ready || DiscIcons.face(Hero.SONIC) != null)
    }

    @Test fun theArchiveSaysWhichIsWhich() {
        val got = Gvm.read(named(List(3) { flat(0x8000 or it) }, listOf(2, 0, 1)))
        assertEquals(listOf(2, 0, 1), got.map { it.pixels!!.colors[0] shr 3 and 3 })
        assertEquals("0/5, 8 x 8", got[0].form)
    }

    @Test fun packedBytesComeBack() {
        val bytes = ByteArray(500) { (it * 7).toByte() }
        assertTrue(bytes.contentEquals(Prs.unpack(prs(bytes))))
        // "A", then eleven more from one place back with a long copy, then four more with a short one.
        val out = ByteArrayOutputStream()
        // The bits: 1 (as it is), 0 1 (long), 0 0 (short) 1 0 (four of them), 0 | 1 (the end).
        out.write(0b00100101); val word = 0x1FFF shl 3
        out.write('A'.code); out.write(word and 255); out.write(word shr 8 and 255); out.write(10); out.write(0xFF); out.write(1); out.write(0); out.write(0)
        assertEquals("A".repeat(1 + 11 + 4), String(Prs.unpack(out.toByteArray())))
        for (cut in 1..6) assertTrue(runCatching { Prs.unpack(out.toByteArray().copyOf(cut)) }.exceptionOrNull() is IOException)
    }

    @Test fun formsOfPictures() {
        fun one(form: Int, flags: Int, data: ByteArray) = Gvm.read(gvm(listOf(picture(form, flags, data))))[0].pixels
        // A packed block: red and black, the left half red.
        val block = byteArrayOf(0xF8.toByte(), 0, 0, 0, 0x05, 0x05, 0x05, 0x05)
        one(14, 0, block + block + block + block)!!.colors.let { assertEquals(0xFFFF0000.toInt(), it[0]); assertEquals(0xFFFF0000.toInt(), it[1]); assertEquals(0xFF000000.toInt(), it[2]) }
        // 16 colors in front, then half a byte for each pixel.
        val palette = ByteArrayOutputStream().apply { be16(0); be16(0xFFFF); repeat(14) { be16(0x801F) } }.toByteArray()
        one(8, 0x28, palette + ByteArray(32) { 0x12 })!!.colors.let { assertEquals(-1, it[0]); assertEquals(0xFF0000FF.toInt(), it[1]) }
        assertNull("its colors are somewhere else", one(8, 2, palette))
        one(6, 0, ByteArray(256) { if (it % 64 < 32) (if (it % 2 == 0) 0x80 else 0x11).toByte() else (if (it % 2 == 0) 0x22 else 0x33).toByte() })!!.colors.let { assertEquals(0x80112233.toInt(), it[63]) }
        assertNull(one(12, 0, ByteArray(64)))
    }

    // ---- the box art ----

    private val png = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAABgAAAAgCAIAAACHPC9vAAAAJElEQVR4nGNQSLhAFcQwatCoQaMGjRo0atCoQaMGjRo0PAwCAAaK8C5ywOl9AAAAAElFTkSuQmCC")
    private class Fake(val asked: ArrayList<String> = ArrayList(), val say: (String, String?, Map<String, String>) -> Answer) : Web() {
        override fun ask(address: String, body: String?, headers: Map<String, String>): Answer { asked += address; return say(address, body, headers) }
    }
    private fun answer(text: String, status: Int = 200) = Web.Answer(status, text.toByteArray())

    @Test fun igdb() {
        val games = JSONArray("""[{"name":"Sonic the Hedgehog","cover":{"image_id":"wrong"},"platforms":[{"name":"Xbox 360"}]},
            {"name":"Sonic the Hedgehog","cover":{"image_id":"co1"},"platforms":[{"name":"Sega Mega Drive/Genesis"}]},
            {"name":"Sonic Advance 2","cover":{"image_id":"co2"},"platforms":[{"name":"Game Boy Advance"}]},
            {"name":"Sonic CD","cover":{"image_id":"../x"},"platforms":[{"name":"Sega CD"}]}]""")
        assertEquals(mapOf(GameInfo.SONIC1 to "co1", GameInfo.ADVANCE2 to "co2"), Covers.pickIgdb(games))
        val web = Fake { address, body, headers ->
            when {
                "oauth2" in address -> { assertTrue(body!!.contains("client_id=my+id") && body.contains("client_secret=a%26b")); answer("""{"access_token":"tok","expires_in":9}""") }
                "api.igdb" in address -> { assertEquals("Bearer tok", headers["Authorization"]); answer(games.toString()) }
                else -> Web.Answer(200, png)
            }
        }
        val covers = Covers(app, web)
        assertNull(covers.linked)
        assertEquals(2, covers.link(ArtSource.IGDB, " my id ", "a&b"))
        assertEquals(ArtSource.IGDB, covers.linked)
        assertTrue(covers.has(GameInfo.SONIC1) && covers.picture(GameInfo.SONIC1) != null && !covers.has(GameInfo.CD))
        assertEquals("https://images.igdb.com/igdb/image/upload/t_cover_big_2x/co1.jpg", web.asked[2])
        assertFalse("not with the other settings, which a backup takes along", App.prefs(app).all.toString().contains("a&b"))
        covers.unlink()
        assertTrue(covers.linked == null && covers.count() == 0)
    }

    /** A game of fans had the name and the console of Sonic 3, and its picture was on the card. */
    @Test fun notTheOneOfFans() {
        fun one(name: String, id: String, date: Long?) = """{"name":"$name","cover":{"image_id":"$id"},"platforms":[{"name":"Sega Mega Drive/Genesis"}]${date?.let { ",\"first_release_date\":$it" } ?: ""}}"""
        fun pick(vararg all: String) = Covers.pickIgdb(JSONArray(all.joinToString(",", "[", "]")))[GameInfo.SONIC3]
        val name = "Sonic the Hedgehog 3"
        val fans = one(name, "fans", 1_650_000_000); val real = one(name, "real", 760_000_000); val undated = one(name, "undated", null)
        assertEquals("real", pick(fans, undated, real)); assertEquals("undated", pick(fans, undated)); assertNull("rather our own drawing", pick(fans))
        // Who has the wrong one gets the right one without doing anything.
        var games = "[$fans]".replace("1650000000", "760000000")
        val web = Fake { a, _, _ -> if ("oauth2" in a) answer("""{"access_token":"t"}""") else if ("api.igdb" in a) answer(games) else Web.Answer(200, png) }
        val covers = Covers(app, web)
        covers.link(ArtSource.IGDB, "a", "b")
        web.asked.clear(); assertFalse(covers.renew()); assertTrue(web.asked.isEmpty())
        app.getSharedPreferences("artwork", 0).edit().remove("rules").commit()
        games = "[${real.replace(name, "Sonic the Hedgehog 2")}]"
        assertTrue(covers.renew()); assertFalse(covers.has(GameInfo.SONIC3)); assertTrue(covers.has(GameInfo.SONIC2)); assertFalse(covers.renew())
        covers.unlink()
    }

    @Test fun whatCanGoWrong() {
        fun why(web: Web, first: String = "a", second: String = "b") = runCatching { Covers(app, web).link(ArtSource.IGDB, first, second) }.exceptionOrNull()!!.message!!
        assertTrue("both fields" in why(Fake { _, _, _ -> error("nothing to ask") }, second = " "))
        assertTrue("does not know this Client ID" in why(Fake { _, _, _ -> answer("{}", 400) }))
        assertTrue("does not understand" in why(Fake { _, _, _ -> answer("<html>") }))
        assertTrue("answered 500" in why(Fake { a, _, _ -> if ("oauth2" in a) answer("""{"access_token":"t"}""") else answer("", 500) }))
        assertNull(Covers(app).linked)
        assertFalse("needs its makers' word first", Covers(app).open(ArtSource.SCREENSCRAPER))
    }

    @Test fun screenScraper() {
        val answer = JSONObject("""{"response":{"jeux":[{"noms":[{"region":"us","text":"Sonic Spinball"}]},{"noms":[{"region":"eu","text":"Sonic The Hedgehog 2"}],
            "medias":[{"type":"box-2D","region":"jp","url":"https://a/jp"},{"type":"box-2D","region":"us","url":"https://a/us"},{"type":"wheel","region":"us","url":"https://a/w"}]}]}}""")
        assertEquals("https://a/us", Covers.pickScreenScraper(answer, GameInfo.SONIC2))
        assertNull(Covers.pickScreenScraper(answer, GameInfo.SONIC1))
    }

    @Test fun theDiscBringsItsStages() {
        App.prefs(app).edit().putString("disc", "content://disc").commit()
        val game = App.games(app).single { it.profile.onSa2b }
        assertEquals("City Escape", game.profile.firstAct.name)
        App.prefs(app).edit().remove("disc").commit()
        assertEquals(0, App.games(app).count { it.profile.onSa2b })
    }

    @Test fun everyGameHasItsCard() = assertEquals(App.titles(app.assets).toSet(), GameInfo.entries.map { it.title }.toSet())
}
