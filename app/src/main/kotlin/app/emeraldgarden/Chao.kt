package app.emeraldgarden

import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType
import java.nio.charset.Charset

enum class ChaoStat { SWIM, FLY, RUN, POWER, STAMINA }

/** [progress] is how far to the next level, 0 to 99. */
data class StatValue(val level: Int, val progress: Int, val points: Int, val grade: Int) {
    val letter get() = "EDCBAS"[grade].toString()
}

enum class Stages { CHILD, ADULT, FOREVER }

/** The game's numbers for growing up, from its own memory. */
data class Rules(
    val evolveAt: Float, val normalUnder: Float, val neutralUnder: Float, val growthPerAge: Float,
    val rebirthHappiness: Int, val rebirthStress: Int, val ageInterval: Int,
) {
    /** What a child would become now, counted from the first grown type. The game asks the same when the cocoon closes. */
    fun form(runPower: Float, swimFly: Float, darkHero: Float): Int {
        val kind = when {
            kotlin.math.abs(runPower) < normalUnder && kotlin.math.abs(swimFly) < normalUnder -> 0
            swimFly > runPower -> if (swimFly > -runPower) 2 else 3
            else -> if (swimFly > -runPower) 4 else 1
        }
        return kind * 3 + if (kotlin.math.abs(darkHero) < neutralUnder) 0 else if (darkHero > 0) 1 else 2
    }
}

/**
 * How far a chao has come. [progress] is the part of its [stage] that is over, from 0 to 1, and [left] how much older it gets
 * before that stage ends. 60 make one year. [belly], [energy] and [health] go from 0 to 1, [side] from -1 for dark to 1 for hero.
 */
data class Life(
    val stage: Stages, val progress: Float, val left: Int?, val age: Int, val ticks: Long, val rebirths: Int, val happiness: Int,
    val belly: Float, val energy: Float, val health: Float, val side: Float,
    /** The game's number of its form, or for a child of the form it would take now. */
    val form: Int,
    /** It would be born again at the end, and not leave for good. */
    val comesBack: Boolean,
) {
    val years get() = age / 60
    val formName: String get() = "${SIDES[(form - 5) % 3]} ${KINDS[(form - 5) / 3]}"

    companion object {
        private val SIDES = listOf("Neutral", "Hero", "Dark")
        private val KINDS = listOf("Normal", "Swim", "Fly", "Run", "Power", "Chaos")

        /** How much older an adult gets. The game takes more from its longest life each time, and it ends when none is left. */
        fun left(life: Int, most: Int, adult: Int): Int {
            if (life == 0) return 0
            var most = most
            var age = adult
            while (most > 0) { age++; most -= (age + 100) / 15 }
            return age - adult
        }

        /** [minutes] in words, as roughly as anyone can know them. */
        fun time(minutes: Float): String {
            val m = minutes.toInt()
            return when {
                m < 5 -> "a few minutes"
                m < 60 -> "${m / 5 * 5} min"
                m < 600 -> "${m / 60} h" + (m % 60 / 10 * 10).let { if (it == 0) "" else " $it min" }
                else -> "${m / 60} h"
            }
        }
    }
}

/**
 * Makes children grow up [times] as fast, for testing. It changes one rule in the game's memory, which is gone when the game
 * closes: how much a child grows each time it gets older. Adults live as long as ever.
 */
class ChaoGrowth(private val p: GardenProfile, private val memory: GameMemory, private val reader: ChaoReader) {
    @Volatile var times = 1
    private var own: Float? = null
    private var written: Float? = null

    /** Gives true when it changed the rule. */
    fun update(): Boolean {
        val rules = reader.rules ?: return false
        // Anything but the app's own number is the game's, also after the game loaded its rules anew.
        if (rules.growthPerAge != written) own = rules.growthPerAge
        val want = if (times == 1) own!! else minOf(own!! * times, rules.evolveAt / 2)
        if (want == rules.growthPerAge) return false
        written = want
        return memory.write(memory.i32(p.activeModule) + p.life.rules + p.life.growthPerAge, want.toRawBits(), 4)
    }

    companion object { val CHOICES = listOf(1, 5, 20) }
}

/** Measures how fast the game's time passes for the chao, from what it finds in their records. */
class ChaoClock {
    private var before = emptyMap<String, Long>()
    private var last = 0L
    var fields = 0L; private set
    var ticks = 0L; private set

    /** [walking] means that no menu was open since the last call. */
    fun update(now: ChaoList, field: Long, walking: Boolean) {
        val here = if (!walking) emptyMap() else now.all.filter { it.place == now.area && it.life != null }.associate { it.id to it.life!!.ticks }
        for ((id, count) in here) {
            val passed = count - (before[id] ?: continue)
            if (passed in 0..field - last) { ticks += passed; fields += field - last }
        }
        before = here
        last = field
    }

    /** How many minutes it takes to get one older. The usual time until enough was counted. */
    fun minutes(rules: Rules?): Float {
        if (rules == null || fields < ENOUGH || ticks == 0L) return USUAL
        return (fields / ticks.toFloat() * (rules.ageInterval + 1) / 3600).takeIf { it in 0.1f..60f } ?: USUAL
    }

    companion object {
        /** Three hours for a year, as players have measured it. */
        const val USUAL = 3f
        private const val ENOUGH = 3600
    }
}

/** One chao as its save record has it. [id] is good for one visit. [place] is the game's number of the garden it lives in. */
data class Chao(val id: String, val name: String, val egg: Boolean, val place: Int, val stats: Map<ChaoStat, StatValue>, val life: Life? = null,
    /** Every animal there is, and whether this chao got one since it was last born. Null for an egg and when it cannot be read. */
    val animals: Map<Item, Boolean>? = null)

/** All chao of the player, and which one Sonic holds. [known] is false when the records are not where the profile says. */
class ChaoList(
    val all: List<Chao>, val held: String?, val known: Boolean = true,
    /** The game's number of the place Sonic is in. Time only passes for the chao there. */
    val area: Int = 0,
    /** How long a chao takes to get one older, in minutes. 60 of them are one year. */
    val minutes: Float = ChaoClock.USUAL,
)

/** Reads the chao from the game's memory, and writes nothing but a new name and what the chao settings change. Use it while the game stands still. */
class ChaoReader(private val p: GardenProfile, private val memory: GameMemory) {
    /** [shown] is the record of a chao that counts as the one in Sonic's hands while he holds none, for he gives it something. */
    fun read(area: Int = 0, minutes: Float = ChaoClock.USUAL, shown: Int = 0): ChaoList {
        val b = p.bought
        val first = first()
        val held = if (shown != 0) shown else held()
        val all = ArrayList<Chao>()
        var inHand: String? = null
        for (i in 0 until b.chaoCount) {
            val at = first + i * b.chaoStride
            if (memory.u8(at + p.record.type) == 0) continue
            val chao = chao(i, at) ?: return ChaoList(emptyList(), null, known = false)
            all += chao
            if (at == held) inHand = chao.id
        }
        return ChaoList(all, inHand, area = area, minutes = minutes)
    }

    /** Whether a chao can have its record there. */
    fun isRecord(at: Int) = (at - first()).let { it >= 0 && it % p.bought.chaoStride == 0 && it / p.bought.chaoStride < p.bought.chaoCount }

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

    /**
     * Takes the animal parts off chao [id], or off all of them when it is empty, and leaves everything else as it is. A chao that is in the garden now keeps
     * its looks until the game builds it anew, the next time Sonic comes in. Gives how many had any, or null when the records are not where the profile says.
     */
    fun removeParts(id: String): Int? {
        val chao = read()
        if (!chao.known) return null
        val r = p.record
        val records = chao.all.filter { !it.egg && (id.isEmpty() || it.id == id) }.map { first() + it.id.substringBefore(':').toInt() * p.bought.chaoStride + r.parts }
        val parts = 0 until r.partCount
        // An animal's number, or -1 for none. Anything else is not the parts.
        if (records.any { at -> parts.any { memory.u8(at + it).toByte() !in -1..r.partMax } }) return null
        val dressed = records.filter { at -> parts.any { memory.u8(at + it) != NONE } }
        for (at in dressed) parts.forEach { memory.write(at + it, NONE, 1) }
        return dressed.size
    }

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
        return Chao("$place:${memory.i32(at + r.id)}:${memory.i32(at + r.id + 4)}", name(List(r.nameLength) { memory.u8(at + r.name + it) }), type == r.egg, memory.u8(at + r.place), stats, life(type, at), if (type == r.egg) null else animals(at))
    }

    private fun animals(at: Int): Map<Item, Boolean>? {
        val got = memory.i32(at + p.record.animals)
        val kinds = 0..p.record.partMax
        // No other bit is ever set.
        if (got ushr kinds.count() != 0) return null
        return kinds.associate { (p.itemOf[it] ?: return null) to (got ushr it and 1 == 1) }
    }

    private fun float(at: Int) = Float.fromBits(memory.i32(at))

    /** The game's own rules, or null when they are not where the profile says. */
    val rules: Rules? get() {
        val l = p.life
        val at = memory.i32(p.activeModule) + l.rules
        if (at ushr 24 !in 0x80..0x81) return null
        val rules = Rules(float(at + l.evolveAt), float(at + l.normalUnder), float(at + l.neutralUnder), float(at + l.growthPerAge),
            memory.u16(at + l.rebirthHappiness).toShort().toInt(), memory.u16(at + l.rebirthStress), memory.u16(at + l.ageInterval))
        return rules.takeIf { it.evolveAt in 0.01f..100f && it.growthPerAge > 0 && it.growthPerAge < it.evolveAt && it.normalUnder in 0f..10f && it.neutralUnder in 0f..1f && it.ageInterval > 0 }
    }

    /** Null for an egg, for the few chao that never change, and when a number is one the game cannot have. */
    private fun life(type: Int, at: Int): Life? {
        val l = p.life
        val n = p.needs
        val child = type == l.child
        if (!child && type !in l.firstAdult..l.lastChaos) return null
        val rules = rules ?: return null
        val growth = float(at + l.growth)
        val (runPower, swimFly, darkHero) = listOf(l.runPower, l.swimFly, l.darkHero).map { float(at + it) }
        val needs = (n.sleep + n.hunger + l.health + l.stress).map { memory.u16(at + it) }
        if (needs.any { it > n.max } || growth !in 0f..100f || darkHero !in -1.01f..1.01f || runPower !in -100f..100f || swimFly !in -100f..100f) return null
        val age = memory.u16(at + l.age)
        val adult = memory.u16(at + l.adultAge)
        val happiness = memory.u16(at + l.happiness).toShort().toInt()
        val left = when {
            child -> kotlin.math.ceil((rules.evolveAt - growth) / rules.growthPerAge).toInt().coerceAtLeast(0)
            type >= l.firstChaos -> null
            else -> Life.left(memory.u16(at + l.left), memory.u16(at + l.most), adult)
        }
        val share = { need: Int -> 1 - need / n.max.toFloat() }
        return Life(
            stage = if (child) Stages.CHILD else if (left == null) Stages.FOREVER else Stages.ADULT,
            progress = if (child) (growth / rules.evolveAt).coerceAtMost(1f) else if (left == null) 1f else if (adult + left == 0) 1f else adult / (adult + left).toFloat(),
            left = left, age = age, ticks = age * (rules.ageInterval + 1L) + memory.i32(at + l.timer),
            rebirths = memory.u16(at + l.rebirths), happiness = happiness,
            belly = share(memory.u16(at + n.hunger)), energy = share(maxOf(memory.u16(at + n.sleep.first()), memory.u16(at + n.sleep.last()))),
            health = 1 - share(memory.u16(at + l.health)), side = darkHero.coerceIn(-1f, 1f),
            form = if (child) l.firstAdult + rules.form(runPower, swimFly, darkHero) else type,
            comesBack = happiness > rules.rebirthHappiness && memory.u16(at + l.stress) < rules.rebirthStress,
        ).takeIf { it.form in l.firstAdult..l.lastChaos }
    }

    /** What lies in the gardens that a chao can still take, of the things this app brings, and what Sonic still carries. Null when it cannot be read. */
    fun leftovers(): List<Item>? {
        val card = if (memory.i32(p.saveCardChannel) == 1) 1 else 0
        val record = memory.i32(p.moduleBss) + p.saveRecord + card * p.floorCard
        fun kinds(at: Int, places: Int) = List(places) { memory.u16(at + it * p.floorStride).toShort().toInt() }
        // The side nobody plays has nothing.
        val carried = listOf(0, p.stockDark).flatMap { side -> List(memory.i32(p.stockCount + side).coerceIn(0, p.stockMax)) { memory.i32(p.stockFirst + side + it * p.stockStride) } }
        val loose = kinds(record - p.saveRecord + p.floorItems, p.floorCount)
        if (loose.any { it != p.floorFree && it !in 0..p.maxKind }) return null
        val all = (carried + loose).mapNotNull(p.itemOf::get).toMutableList()
        for ((number, c) in p.bought.categories) {
            val ids = kinds(record + c.floor, c.places)
            if (ids.any { it != p.floorFree && it !in 0..c.maxId }) return null
            all += ids.mapNotNull { p.bought.itemOf[MarketItem(number, it)] }
        }
        return all.filter { it.type != ItemType.HAT && it.type != ItemType.EGG }
    }

    /** The record of the chao in Sonic's hands. It may be something else he holds, so compare it with the real records. */
    fun held(): Int {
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
        private const val NONE = 0xFF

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
