package app.emeraldgarden

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.moveTo
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import org.json.JSONObject

/** A picture as rows of colors, each with its alpha in the top byte. */
class Pixels(val width: Int, val height: Int, val colors: IntArray)

/**
 * The game's own icons of the animals, the chaos drives and the characters, read from the player's disc on their device. Nothing of them is in the app: without
 * a disc, or when it cannot be read, [ItemArt] shows its own drawings and [Portrait] a letter.
 */
object DiscIcons {
    private const val KEPT = "disc-icons.bin"
    private const val NOTE = "discIcons"
    /** What a character's picture is called among the icons, before their name. */
    private const val FACE = "portrait:"
    private var icons: Map<String, Bitmap> = emptyMap()
    private var faces: Map<String, Bitmap> = emptyMap()
    /** The part of every picture that has something on it. The same for all, so that they keep their sizes next to each other. */
    private var used = Rect()
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val place = RectF()

    val ready get() = icons.isNotEmpty()
    fun has(item: Item) = item.toString() in icons
    /** The character's head with a white edge, cut to what is on it. */
    fun face(hero: Hero): Bitmap? = faces[hero.id]

    fun draw(c: Canvas, item: Item, x: Float, y: Float, size: Float): Boolean {
        val icon = icons[item.toString()] ?: return false
        val one = size / maxOf(used.width(), used.height())
        place.set(x - used.width() * one / 2, y - used.height() * one / 2, x + used.width() * one / 2, y + used.height() * one / 2)
        c.drawBitmap(icon, used, place, smooth)
        return true
    }

    /** Takes the kept ones, if there are any. Every process does it for itself. */
    fun load(c: Context) = wear(runCatching { File(c.noBackupFilesDir, KEPT).takeIf(File::exists)?.let(::keptIn) }.getOrNull().orEmpty())

    /** Only the main thread draws, so only that one calls this. */
    fun wear(all: Map<String, Pixels>) {
        val (heads, items) = all.entries.partition { it.key.startsWith(FACE) }
        faces = heads.associate { (name, p) -> name.removePrefix(FACE) to edged(p).let { Bitmap.createBitmap(it.colors, it.width, it.height, Bitmap.Config.ARGB_8888) } }
        icons = items.associate { it.toPair() }.mapValues { (_, p) -> Bitmap.createBitmap(p.colors, p.width, p.height, Bitmap.Config.ARGB_8888).apply { setHasMipMap(true) } }
        used = bounds(items.map { it.value })
    }

    /** These pictures are tiny, and the game shows them pixel by pixel. So they become larger the same way, and smooth scaling does only the rest. */
    private fun edged(p: Pixels): Pixels {
        val on = bounds(listOf(p))
        val w = on.width() + 2
        val h = on.height() + 2
        fun at(x: Int, y: Int) = if (x in 1..w - 2 && y in 1..h - 2) p.colors[(on.top + y - 1) * p.width + on.left + x - 1] else 0
        val small = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val c = at(x, y)
            val edge = (-1..1).any { dy -> (-1..1).any { dx -> at(x + dx, y + dy) ushr 24 > 127 } }
            if (!edge) c else Ui.mix(Color.WHITE, c or (0xFF shl 24), (c ushr 24) / 255f)
        }
        val by = (256 / maxOf(w, h)).coerceIn(1, 8)
        return Pixels(w * by, h * by, IntArray(w * by * h * by) { i -> small[i / (w * by) / by * w + i % (w * by) / by] })
    }

    /** Whether the disc still has to be read. Once is enough: what was found stays, also in later versions of the app. Only a disc that could not be read gets another try with each of them. */
    fun wanted(c: Context) = App.disc(c).let { disc -> disc != null && when (note(c)?.first) { done(disc) -> !File(c.noBackupFilesDir, KEPT).exists(); failed(c, disc) -> false; else -> true } }
    /** Why there are none, or null. */
    fun problem(c: Context) = note(c)?.second?.ifEmpty { null }

    /** For the reports. */
    fun state(c: Context) = "Icons from the disc: " + "${icons.size} items, ${faces.size} characters" + (problem(c)?.let { ", $it" } ?: "")

    /** Goes up only when what is kept would come out differently. */
    private const val READER = 3
    private fun done(disc: Uri) = "read $READER $disc"
    private fun failed(c: Context, disc: Uri) = "${Updates.installed(c)} $disc"
    private fun note(c: Context) = App.prefs(c).getString(NOTE, null)?.split("\n")?.let { it[0] to it.getOrElse(1) { "" } }

    /** Reads the disc and keeps what it finds. Not on the main thread. [open] reads a file of the disc by its name, or its program with "". */
    fun fetch(c: Context, open: (List<String>) -> List<ByteArray?> = { names ->
        (c.contentResolver.openFileDescriptor(App.disc(c)!!, "r") ?: throw IOException("the disc cannot be opened")).use { d -> names.map { Dolphin.discFile(d.fd, it) } }
    }) {
        val disc = App.disc(c) ?: return
        val file = File(c.noBackupFilesDir, KEPT)
        val problem = try {
            val o = JSONObject(App.asset(c.assets, GardenActivity.PROFILE))
            val name = o.getJSONObject("icons").getString("file")
            val (archive, program, list) = open(listOf(name, "", "*"))
            if (program == null) throw IOException("Dolphin cannot open the disc")
            // One can be there without the other.
            val wrong = ArrayList<String>()
            fun some(get: () -> Map<String, Pixels>) = try { get() } catch (e: IOException) { wrong += e.message.orEmpty(); emptyMap() }
            val items = some { find(o, archive ?: throw IOException(missing(name, list, "PANEL")), program) }
            val heads = o.getJSONObject("portraits").let { all -> Hero.entries.associateWith { h -> all.getJSONArray(h.id).let { a -> List(a.length(), a::getString) } } }
            val files = heads.values.flatten()
            val got = files.zip(open(files)).toMap()
            val found = items + some { heads.entries.associate { (h, parts) -> FACE + h.id to beside(parts.map { Gvm.one(got[it] ?: throw IOException(missing(it, list, "ZANKI"))) }) } }
            if (found.isEmpty()) throw IOException(wrong.joinToString(", and "))
            val fresh = File(file.path + ".new")
            keep(fresh, found)
            if (!fresh.moveTo(file)) throw IOException("they could not be kept")
            wrong.joinToString().replace('\n', ' ').take(200)
        } catch (e: Exception) { file.delete(); (e.message ?: e.javaClass.simpleName).replace('\n', ' ').take(200) } catch (e: LinkageError) { file.delete(); "Dolphin did not start" }
        App.prefs(c).edit().putString(NOTE, (if (problem.isEmpty()) done(disc) else failed(c, disc)) + "\n" + problem).commit()
    }

    /** Says enough to find out from afar what the disc has instead. */
    private fun missing(name: String, list: ByteArray?, part: String): String {
        val all = list?.decodeToString()?.lines()?.filter(String::isNotBlank).orEmpty()
        val like = all.filter { part in it }.take(4)
        return "$name is not among the ${all.size} files of the disc" + if (like.isEmpty()) "" else ", but ${like.joinToString()}"
    }

    /** The pictures in [archive], by the item that each belongs to. The game's own table in [program] says which is which. */
    fun find(profile: JSONObject, archive: ByteArray, program: ByteArray): Map<String, Pixels> {
        val kinds = profile.getJSONObject("kinds")
        val names = kinds.keys().asSequence().associateBy(kinds::getInt)
        val table = Dol.words(program, profile.getJSONObject("icons").getString("table").removePrefix("0x").toLong(16), names.size) ?: throw IOException("the program has no table there")
        val pictures = Gvm.read(if (Gvm.isOne(archive)) archive else Prs.unpack(archive))
        val places = places(table, pictures) ?: throw IOException("the game wants ${table.distinct().size} pictures from ${table.min()} to ${table.max()}, and the file has ${pictures.size}: " + pictures.take(3).joinToString { it.ids.joinToString("/") })
        return names.map { (kind, name) -> name to (pictures[places[kind]].let { it.pixels ?: throw IOException("the picture of $name has the form ${it.form}, which the app does not know") }) }.toMap()
    }

    /** Where among the [pictures] each one of the [table] is. The game asks for them by the numbers they carry, which are the same on the whole disc. */
    private fun places(table: List<Int>, pictures: List<Gvm.Entry>): List<Int>? {
        if (table.toSet().size < table.size / 2) return null
        for (way in 0 until (pictures.minOfOrNull { it.ids.size } ?: return null)) {
            val at = pictures.withIndex().associate { (i, p) -> p.ids[way] to i }
            if (at.size == pictures.size && table.all(at::containsKey)) return table.map(at::getValue)
        }
        if (table.all(pictures.indices::contains)) return table
        // Without numbers on the pictures: as many in a row as there are pictures.
        val first = table.min()
        return if (table.toSet().size == pictures.size && table.max() - first == pictures.size - 1) table.map { it - first } else null
    }

    private fun bounds(all: Collection<Pixels>): Rect {
        val first = all.firstOrNull() ?: return Rect()
        if (all.any { it.width != first.width || it.height != first.height }) return Rect(0, 0, first.width, first.height)
        var (l, t) = first.width to first.height
        var (r, b) = 0 to 0
        for (p in all) p.colors.forEachIndexed { i, color -> if (color ushr 24 > 24) { val x = i % p.width; val y = i / p.width; l = minOf(l, x); r = maxOf(r, x + 1); t = minOf(t, y); b = maxOf(b, y + 1) } }
        return if (r > l && b > t) Rect(l, t, r, b) else Rect(0, 0, first.width, first.height)
    }

    /** Halves of a picture, from left to right. */
    private fun beside(parts: List<Pixels>): Pixels {
        if (parts.size == 1) return parts[0]
        val width = parts.sumOf { it.width }
        val out = Pixels(width, parts.maxOf { it.height }, IntArray(width * parts.maxOf { it.height }))
        var left = 0
        for (p in parts) { for (y in 0 until p.height) p.colors.copyInto(out.colors, y * width + left, y * p.width, (y + 1) * p.width); left += p.width }
        return out
    }

    private fun keep(file: File, all: Map<String, Pixels>) = DataOutputStream(file.outputStream().buffered()).use { out ->
        out.writeInt(all.size)
        for ((name, p) in all) { out.writeUTF(name); out.writeShort(p.width); out.writeShort(p.height); p.colors.forEach(out::writeInt) }
    }

    private fun keptIn(file: File) = DataInputStream(file.inputStream().buffered()).use { from ->
        (0 until from.readInt()).associate { from.readUTF() to Pixels(from.readUnsignedShort(), from.readUnsignedShort(), IntArray(0)).let { p -> Pixels(p.width, p.height, IntArray(p.width * p.height) { from.readInt() }) } }
    }
}

private fun ByteArray.u8(at: Int) = this[at].toInt() and 0xFF
private fun ByteArray.u16(at: Int) = u8(at) shl 8 or u8(at + 1)
private fun ByteArray.i32(at: Int) = u16(at) shl 16 or u16(at + 2)
private fun ByteArray.little(at: Int) = Integer.reverseBytes(i32(at))
private fun ByteArray.says(text: String, at: Int) = at >= 0 && at + text.length <= size && text.indices.all { this[at + it] == text[it].code.toByte() }

/** The program of a GameCube disc: its sections, and where in memory each goes. */
object Dol {
    /** [count] numbers from the place in memory that [address] says, or null when the program has nothing there. */
    fun words(dol: ByteArray, address: Long, count: Int): List<Int>? {
        if (dol.size < 0x100) return null
        for (i in 0 until 18) {
            val to = dol.i32(0x48 + 4 * i).toLong() and 0xFFFFFFFF
            val size = dol.i32(0x90 + 4 * i).toLong() and 0xFFFFFFFF
            val at = (dol.i32(4 * i).toLong() and 0xFFFFFFFF) + address - to
            if (address >= to && address + 4 * count <= to + size && at >= 0 && at + 4 * count <= dol.size) return List(count) { dol.i32(at.toInt() + 4 * it) }
        }
        return null
    }
}

/** Sega's packing of files, which goes on from what is unpacked already. */
object Prs {
    private const val MOST = 16 shl 20

    fun unpack(from: ByteArray): ByteArray {
        var done = ByteArray(maxOf(64, from.size * 3))
        var size = 0
        var at = 0
        var bits = 0
        var left = 0
        fun next(): Int { if (at >= from.size) throw IOException("the file with the icons ends too early"); return from.u8(at++) }
        fun bit(): Int { if (left == 0) { bits = next(); left = 8 }; return (bits and 1).also { bits = bits shr 1; left-- } }
        fun put(b: Byte) { if (size == MOST) throw IOException("the file with the icons is too large"); if (size == done.size) done = done.copyOf(minOf(MOST, size * 2)); done[size++] = b }
        while (true) {
            if (bit() == 1) { put(next().toByte()); continue }
            val back: Int
            val count: Int
            if (bit() == 1) {
                val word = next() or (next() shl 8)
                if (word == 0) break
                back = (word shr 3) - 0x2000
                count = if (word and 7 == 0) next() + 1 else (word and 7) + 2
            } else {
                count = (bit() shl 1 or bit()) + 2
                back = next() - 0x100
            }
            if (size + back < 0) throw IOException("the file with the icons is damaged")
            repeat(count) { put(done[size + back]) }
        }
        return done.copyOf(size)
    }
}

/** Sega's folder of GameCube pictures. */
object Gvm {
    fun isOne(bytes: ByteArray) = bytes.says("GVMH", 0)

    /** [pixels] is null when the app does not know its [form]. [ids] are the numbers it may carry: from the list in front, then from right before the picture. -1 is none. */
    class Entry(val pixels: Pixels?, val form: String, val ids: List<Int>)

    /** All as the game counts them. */
    fun read(bytes: ByteArray): List<Entry> {
        if (!isOne(bytes) || bytes.size < 12) throw IOException("the file with the icons is of another kind: " + bytes.take(8).joinToString(" ") { "%02x".format(it) })
        val count = bytes.u16(10)
        val flags = bytes.u16(8)
        // The list in front says for each number where among the pictures its own comes. It can hold more about them.
        val step = 2 + (if (flags and 8 != 0) 28 else 0) + (if (flags and 4 != 0) 2 else 0) + (if (flags and 2 != 0) 2 else 0) + (if (flags and 1 != 0) 4 else 0)
        val listed = List(count) { val end = 12 + (it + 1) * step; if (flags and 1 != 0 && end <= bytes.size) bytes.i32(end - 4) else -1 }
        val order = if (12 + count * step > bytes.size) null else List(count) { bytes.u16(12 + it * step) }.takeIf { it.sorted() == List(count) { i -> i } }
        var at = 8 + bytes.little(4).coerceIn(0, bytes.size)
        val all = List(count) { i ->
            // Some have their number in front, or room to a round place.
            while (at + 16 <= bytes.size && !bytes.says("GVRT", at)) at++
            if (at + 16 > bytes.size) throw IOException("the file with the icons has $i pictures and not $count")
            val start = at
            at += 8 + bytes.little(start + 4).coerceIn(8, bytes.size)
            Entry(runCatching { picture(bytes, start) }.getOrNull(), "${bytes.u8(start + 10)}/${bytes.u8(start + 11)}, ${bytes.u16(start + 12)} x ${bytes.u16(start + 14)}",
                listOf(12, 16).firstOrNull { bytes.says("GBIX", start - it) || bytes.says("GCIX", start - it) }.let { listOf(if (it == null) -1 else bytes.i32(start - it + 8)) })
        }
        return (if (order == null) all else order.map(all::get)).mapIndexed { i, p -> Entry(p.pixels, p.form, listOf(listed[i]) + p.ids) }
    }

    /** A picture that is a file of its own. */
    fun one(bytes: ByteArray): Pixels {
        val start = (0..bytes.size - 16).firstOrNull { bytes.says("GVRT", it) } ?: throw IOException("a character's picture is of another kind: " + bytes.take(8).joinToString(" ") { "%02x".format(it) })
        return runCatching { picture(bytes, start) }.getOrNull() ?: throw IOException("a character's picture has the form ${bytes.u8(start + 10)}/${bytes.u8(start + 11)}, which the app does not know")
    }

    private fun picture(b: ByteArray, start: Int): Pixels? {
        val flags = b.u8(start + 10)
        val form = b.u8(start + 11)
        val width = b.u16(start + 12)
        val height = b.u16(start + 14)
        if (width !in 1..1024 || height !in 1..1024) return null
        var at = start + 16
        val palette = if (form != 8 && form != 9) null else {
            // Its colors can also be in another file.
            if (flags and 8 == 0) return null
            IntArray(if (form == 8) 16 else 256) { color(b, at + 2 * it, flags shr 4) ?: return null }.also { at += 2 * it.size }
        }
        val out = IntArray(width * height)
        fun put(x: Int, y: Int, color: Int) { if (x < width && y < height) out[y * width + x] = color }
        when (form) {
                0, 8 -> each(width, height, 8, 8) { x, y, i, tile -> val v = b.u8(at + tile * 32 + i / 2).let { if (i % 2 == 0) it shr 4 else it and 15 }; put(x, y, palette?.get(v) ?: gray(v * 17, v * 17)) }
                1, 9 -> each(width, height, 8, 4) { x, y, i, tile -> val v = b.u8(at + tile * 32 + i); put(x, y, palette?.get(v) ?: gray(v, v)) }
                2 -> each(width, height, 8, 4) { x, y, i, tile -> val v = b.u8(at + tile * 32 + i); put(x, y, gray((v shr 4) * 17, (v and 15) * 17)) }
                3, 4, 5 -> each(width, height, 4, 4) { x, y, i, tile -> put(x, y, color(b, at + tile * 32 + 2 * i, form - 3)!!) }
                6 -> each(width, height, 4, 4) { x, y, i, tile -> put(x, y, b.u16(at + tile * 64 + 2 * i) shl 16 or b.u16(at + tile * 64 + 32 + 2 * i)) }
                14 -> each(width, height, 8, 8) { x, y, i, tile ->
                    val block = at + tile * 32 + ((i / 32) * 2 + i % 8 / 4) * 8
                    val row = i / 8 % 4
                    put(x, y, packed(b, block, b.u8(block + 4 + row) shr (6 - 2 * (i % 4)) and 3))
                }
                else -> return null
            }
        return Pixels(width, height, out)
    }

    /** Goes through every pixel. They lie in tiles of [w] by [h], one after the other, and each tile is row by row: x, y, the pixel's number in its tile, the tile's number. */
    private inline fun each(width: Int, height: Int, w: Int, h: Int, one: (Int, Int, Int, Int) -> Unit) {
        var tile = 0
        for (top in 0 until height step h) for (left in 0 until width step w) { for (i in 0 until w * h) one(left + i % w, top + i / w, i, tile); tile++ }
    }

    private fun gray(alpha: Int, light: Int) = alpha shl 24 or (light * 0x10101)

    /** One of 16 bits: gray with alpha, 5-6-5, or 5-5-5 where the top bit says that there is no alpha. */
    private fun color(b: ByteArray, at: Int, form: Int): Int? = b.u16(at).let { v ->
        fun five(shift: Int) = (v shr shift and 31).let { it shl 3 or (it shr 2) }
        fun four(shift: Int) = (v shr shift and 15) * 17
        when (form) {
            0 -> gray(v shr 8, v and 255)
            1 -> 0xFF shl 24 or (five(11) shl 16) or ((v shr 5 and 63).let { it shl 2 or (it shr 4) } shl 8) or five(0)
            2 -> if (v and 0x8000 != 0) 0xFF shl 24 or (five(10) shl 16) or (five(5) shl 8) or five(0) else ((v shr 12 and 7) * 255 / 7 shl 24) or (four(8) shl 16) or (four(4) shl 8) or four(0)
            else -> null
        }
    }

    /** One of the four colors of a packed block, which has two of them and mixes the others. */
    private fun packed(b: ByteArray, block: Int, which: Int): Int {
        val one = color(b, block, 1)!!
        if (which == 0) return one
        val two = color(b, block + 2, 1)!!
        if (which == 1) return two
        val solid = b.u16(block) > b.u16(block + 2)
        if (!solid && which == 3) return 0
        fun part(shift: Int) = (one shr shift and 255).let { x -> (two shr shift and 255).let { y -> if (!solid) (x + y) / 2 else if (which == 2) (2 * x + y) / 3 else (x + 2 * y) / 3 } }
        return 0xFF shl 24 or (part(16) shl 16) or (part(8) shl 8) or part(0)
    }
}
