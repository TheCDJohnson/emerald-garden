package app.emeraldgarden

import java.nio.charset.Charset

enum class ChaoStat { SWIM, FLY, RUN, POWER, STAMINA }

/** [progress] is how far to the next level, 0 to 99. */
data class StatValue(val level: Int, val progress: Int, val points: Int, val grade: Int) {
    val letter get() = "EDCBAS"[grade].toString()
}

/** One chao as its save record has it. [id] is good for one visit. [place] is the game's number of the garden it lives in. */
data class Chao(val id: String, val name: String, val egg: Boolean, val place: Int, val stats: Map<ChaoStat, StatValue>)

/** All chao of the player, and which one Sonic holds. [known] is false when the records are not where the profile says. */
class ChaoList(val all: List<Chao>, val held: String?, val known: Boolean = true)

/** Reads the chao from the game's memory, and writes nothing but a new name and what the chao settings change. Use it while the game stands still. */
class ChaoReader(private val p: GardenProfile, private val memory: GameMemory) {
    fun read(): ChaoList {
        val b = p.bought
        val first = first()
        val held = held()
        val all = ArrayList<Chao>()
        var inHand: String? = null
        for (i in 0 until b.chaoCount) {
            val at = first + i * b.chaoStride
            if (memory.u8(at + p.record.type) == 0) continue
            val chao = chao(i, at) ?: return ChaoList(emptyList(), null, known = false)
            all += chao
            if (at == held) inHand = chao.id
        }
        return ChaoList(all, inHand)
    }

    /** The record of the first place. */
    private fun first(): Int {
        val card = if (memory.i32(p.saveCardChannel) == 1) 1 else 0
        return memory.i32(p.moduleBss) + p.saveRecord + card * p.floorCard + p.bought.chaoType - p.record.type
    }

    /** Gives chao [id] the name [name], as the fortune teller in the game does it. False when that chao is not there any more. */
    fun rename(id: String, name: String): Boolean {
        val codes = codes(name) ?: return false
        val place = id.substringBefore(':').toInt()
        val at = first() + place * p.bought.chaoStride
        if (!read().known || memory.u8(at + p.record.type) == 0 || chao(place, at)?.id != id) return false
        return (0 until p.record.nameLength).all { memory.write(at + p.record.name + it, codes.getOrElse(it) { 0 }, 1) }
    }

    /** Makes every hatched chao as hungry as it gets. Gives how many, or null when the records are not where the profile says. */
    fun makeHungry(): Int? = each { memory.write(it + p.needs.hunger, p.needs.max, 2) }

    /** Takes away everything that lets a chao sleep. Those that sleep then wake up by themselves. */
    fun wake(): Int? = each { at -> p.needs.sleep.forEach { memory.write(at + it, 0, 2) } }

    private fun each(change: (record: Int) -> Unit): Int? {
        val chao = read()
        if (!chao.known) return null
        val records = chao.all.filter { !it.egg }.map { first() + it.id.substringBefore(':').toInt() * p.bought.chaoStride }
        // The same numbers must make sense in every record before the app changes one.
        if (records.any { at -> (p.needs.sleep + p.needs.hunger).any { memory.u16(at + it) > p.needs.max } }) return null
        records.forEach(change)
        return records.size
    }

    private fun chao(place: Int, at: Int): Chao? {
        val r = p.record
        val type = memory.u8(at + r.type)
        val stats = r.stats.mapValues { (_, i) ->
            StatValue(memory.u8(at + r.level + i), memory.u8(at + r.progress + i), memory.u16(at + r.points + i * 2), memory.u8(at + r.grade + i))
        }
        if (type > r.maxType || stats.values.any { it.level > r.maxLevel || it.progress > 100 || it.grade > r.maxGrade }) return null
        // The place alone would do until a chao leaves and another gets its place.
        return Chao("$place:${memory.i32(at + r.id)}:${memory.i32(at + r.id + 4)}", name(List(r.nameLength) { memory.u8(at + r.name + it) }), type == r.egg, memory.u8(at + r.place), stats)
    }

    /** The record of the chao in Sonic's hands. It may be something else he holds, so compare it with the real records. */
    private fun held(): Int {
        var at = memory.i32(p.record.player)
        for (step in listOf(p.record.held, p.record.heldWork, p.record.heldRecord)) {
            if (at ushr 24 !in 0x80..0x81) return 0
            at = memory.i32(at + step)
        }
        return at
    }

    companion object {
        private val JAPANESE = Charset.forName("Shift_JIS")

        /** [name] in the game's letters, or null when it is empty, too long or has something else than plain letters, digits and signs. */
        fun codes(name: String): List<Int>? {
            val plain = name.trim()
            if (plain.isEmpty() || plain.length > NAME_LENGTH || plain.any { it !in ' '..'~' }) return null
            return plain.map { if (it == ' ') 0x5F else it.code - 0x20 }
        }
        const val NAME_LENGTH = 7

        /** The game's own letters for chao names. The last 16 are special marks the app does not know. */
        fun name(codes: List<Int>): String = codes.takeWhile { it != 0 }.joinToString("") { c ->
            when {
                c == 0x5F -> " "
                c < 0x5F -> (c + 0x20).toChar().toString()
                c == 0x77 -> "\u00BF"
                c == 0x97 -> "\u00A1"
                c < 0xA0 -> (c + 0x60).toChar().toString()
                c >= 0xEF -> "?"
                else -> {
                    val jis = (when (c) { 0xC2 -> 0xC3; 0xC3 -> 0xC2; else -> c }) + if (c < 0xDF) 0x82A0 else 0x82A1
                    String(byteArrayOf((jis shr 8).toByte(), jis.toByte()), JAPANESE)
                }
            }
        }.trim()
    }
}

/** Chooses which chao to show: the one Sonic picks up, or the one the player turned to. Remembers how each began the visit. */
class ChaoFocus {
    private val before = HashMap<String, Chao>()
    private var held: String? = null
    private var shown: String? = null
    private var list = emptyList<Chao>()

    fun update(news: ChaoList) {
        list = news.all.filter { !it.egg }
        for (chao in list) before.putIfAbsent(chao.id, chao)
        if (news.held != held) {
            held = news.held
            if (list.any { it.id == held }) shown = held
        }
        if (list.none { it.id == shown }) shown = list.firstOrNull()?.id
    }

    val count get() = list.size
    val index get() = list.indexOfFirst { it.id == shown }
    val current: Chao? get() = list.getOrNull(index)
    val holding get() = shown != null && shown == held

    fun turn(by: Int) { if (list.isNotEmpty()) shown = list[(index + by).mod(list.size)].id }

    /** How many points [stat] of the current chao has gained in this visit. */
    fun gained(stat: ChaoStat): Int {
        val now = current ?: return 0
        return now.stats.getValue(stat).points - before.getValue(now.id).stats.getValue(stat).points
    }
}
