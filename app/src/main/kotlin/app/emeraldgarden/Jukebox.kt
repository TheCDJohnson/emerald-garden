package app.emeraldgarden

/**
 * Plays any of the game's own songs in the lobby and the gardens. Call [onField] on the game's thread, once per video field.
 *
 * The game keeps the name of the song it wants in a piece of its heap, which always has room for 31 letters. The jukebox
 * writes another name there and lets the game start it the way it starts its own. The names come from the game's list too.
 */
class Jukebox(private val p: GardenProfile.Music, private val memory: GameMemory, private val log: (String) -> Unit) {
    /** The number of the song in the game's list, or null for the garden's own music. */
    @Volatile var want: Int? = null
    /** What the jukebox wrote last, and the name that stood there before. */
    private var mine: String? = null
    private var own: String? = null
    /** The name was changed, but the game has not been told to start it. */
    private var due = false
    private var refused: Int? = null
    /** For how many fields the song has been over. The game notices a new start a moment late. */
    private var over = 0
    private var sinceStart = 0

    fun onField(walking: Boolean) {
        if (!walking) return
        val work = memory.i32(p.work)
        if (!inMemory(work) || memory.i32(work + p.handle) == 0) return
        val place = memory.i32(work + p.requested)
        if (!inMemory(place)) return
        val now = text(place) ?: return
        if (now != mine) { own = now; mine = null }
        val song = want
        val name = if (song != null) name(song) else own
        if (name == null) {
            if (refused != song) { refused = song; log("song $song is not where the profile says") }
            return
        }
        if (now != name) {
            for (i in 0..name.length) memory.write(place + i, if (i < name.length) name[i].code else 0, 1)
            due = true
            log("song ${song ?: "of the garden"}: $name")
        }
        mine = if (song != null) name else null
        val mode = memory.u8(work)
        // A short tune, like the one for a new chao, comes first. After it the game starts the song by itself.
        if (memory.i32(work + p.pending) != 0 || memory.i32(work + p.current) != 0) return
        val state = memory.i32(work + p.state)
        over = if (song != null && mode == PLAYING && state == ENDED) over + 1 else 0
        // For the report: 3 is playing, 5 is over, and 0 means that the disc has no such song.
        if (mode == PLAYING && !due && sinceStart in 1..CHECK_FIELDS && ++sinceStart > CHECK_FIELDS) log("song state $state")
        if (mode == STARTING) { due = false; sinceStart = 1 }
        else if (mode == PLAYING && (due || over > OVER_FIELDS)) {
            due = false
            sinceStart = 1
            memory.write(work + p.timer, START_FRAMES, 2)
            memory.write(work, STARTING, 1)
        }
    }

    private fun name(song: Int): String? {
        if (song !in 0 until p.count) return null
        val at = memory.i32(p.names + song * 4)
        return if (inMemory(at)) text(at)?.takeIf { it.endsWith(".adx", ignoreCase = true) } else null
    }

    private fun text(at: Int): String? {
        val text = StringBuilder()
        for (i in 0..LONGEST) {
            val c = memory.u8(at + i)
            if (c == 0) return text.toString().ifEmpty { null }
            if (c !in 33..126) return null
            text.append(c.toChar())
        }
        return null
    }

    private fun inMemory(address: Int) = address ushr 24 in 0x80..0x81

    private companion object {
        const val LONGEST = 31
        const val STARTING = 0
        const val PLAYING = 1
        /** The sound library's word for a song that came to its end. */
        const val ENDED = 5
        const val START_FRAMES = 5
        const val OVER_FIELDS = 60
        const val CHECK_FIELDS = 180
    }
}

/** A song by its place in the game's list. */
class Song(val number: Int, val title: String)

/** Every song of the game with a plain name: the stage, the boss or the moment it belongs to. The numbers are places in the game's own list. */
object Songs {
    val groups: List<Pair<String, List<Song>>> = listOf(
        "Stages" to list(
            80 to "City Escape 1", 81 to "City Escape 2", 82 to "City Escape 3", 154 to "Wild Canyon", 126 to "Prison Lane",
            118 to "Metal Harbor 1", 119 to "Metal Harbor 2", 110 to "Green Forest", 125 to "Pumpkin Hill", 122 to "Mission Street",
            5 to "Aquatic Mine", 112 to "Hidden Base", 124 to "Pyramid Cave", 85 to "Death Chamber", 106 to "Eternal Engine",
            120 to "Meteor Herd", 83 to "Crazy Gadget", 109 to "Final Rush", 115 to "Iron Gate", 86 to "Dry Lagoon",
            131 to "Sand Ocean", 128 to "Radical Highway", 107 to "Egg Quarters", 117 to "Lost Colony", 153 to "Weapons Bed",
            130 to "Security Hall", 155 to "White Jungle", 132 to "Sky Rail", 121 to "Mad Space", 84 to "Cosmic Wall",
            108 to "Final Chase", 76 to "Cannon's Core 1", 77 to "Cannon's Core 2", 78 to "Cannon's Core 3", 79 to "Cannon's Core 4",
            111 to "Green Hill", 116 to "Kart race",
        ),
        "Themes" to list(
            134 to "Sonic 1", 143 to "Sonic 2", 150 to "Sonic 3", 135 to "Tails 1", 139 to "Tails 2",
            147 to "Tails 3", 138 to "Knuckles 1", 141 to "Knuckles 2", 146 to "Knuckles 3", 133 to "Shadow 1",
            140 to "Shadow 2", 149 to "Shadow 3", 136 to "Rouge 1", 142 to "Rouge 2", 148 to "Rouge 3",
            137 to "Eggman 1", 145 to "Eggman 2", 144 to "Amy",
        ),
        "Bosses" to list(
            6 to "Big Foot, Hot Shot, Flying Dog", 7 to "King Boom Boo", 8 to "Egg Golem", 9 to "Rival battles", 10 to "Sonic vs. Shadow 1",
            11 to "Sonic vs. Shadow 2", 12 to "Biolizard", 13 to "Finalhazard",
        ),
        "2 player" to list(
            18 to "Battle opening", 21 to "Battle select", 14 to "Downtown Race", 15 to "Hidden Base, Pyramid Race", 16 to "Iron Gate",
            17 to "Metal Harbor", 19 to "Grind Race", 20 to "Mission Street", 22 to "Sand Ocean", 23 to "Weapons Bed, Deck Race",
            24 to "White Jungle",
        ),
        "Chao" to list(
            45 to "Chao lobby", 27 to "Neutral garden", 26 to "Hero garden", 25 to "Dark garden", 57 to "Chao Stadium",
            46 to "Kindergarten 1", 47 to "Kindergarten 2", 59 to "Chao Race A", 60 to "Chao Race B", 61 to "Chao Race C",
            62 to "Chao Race D", 63 to "Chao Race E", 65 to "Chao Race H", 67 to "Chao Race J", 70 to "Karate entrance",
            69 to "Karate CH", 71 to "Karate DR", 72 to "Karate GM", 73 to "Karate LS", 74 to "Karate SL",
            75 to "Karate WN", 38 to "Radio 1", 39 to "Radio 2", 40 to "Radio 3", 41 to "Radio 4",
            42 to "TV cartoon", 43 to "TV drama", 44 to "TV sports", 34 to "Chao dance", 54 to "Hero song 1",
            55 to "Hero song 2", 56 to "Hero song 3", 51 to "Dark song 1", 52 to "Dark song 2", 53 to "Dark song 3",
            28 to "Birth 1", 33 to "Birth 2", 31 to "Hero birth 1", 32 to "Hero birth 2", 29 to "Dark birth 1",
            30 to "Dark birth 2", 35 to "Farewell", 36 to "Garden gate opens", 64 to "Race gate opens", 37 to "New garden 1",
            58 to "New garden 2", 66 to "Race prize", 48 to "Transporter 1", 50 to "Transporter 2", 49 to "Transporter 3",
        ),
        "Story" to list(
            87 to "Scene 0", 88 to "Scene 6", 89 to "Scene 19", 90 to "Scene 21", 91 to "Scene 27",
            92 to "Scene 28", 93 to "Scene 101", 94 to "Scene 106", 95 to "Scene 111", 96 to "Scene 112",
            97 to "Scene 119", 98 to "Scene 127", 99 to "Scene 130", 100 to "Scene 205", 101 to "Scene 207",
            102 to "Scene 208", 103 to "Scene 210, part 1", 104 to "Scene 210, part 2", 105 to "Scene 350",
        ),
        "Menus" to list(
            152 to "Title", 0 to "Menu 1", 1 to "Menu 2", 2 to "Menu 3", 3 to "Menu 4",
            4 to "Menu 5", 127 to "Stage clear", 68 to "Continue", 113 to "Invincible", 129 to "Speed up",
            114 to "Item get", 123 to "Extra life", 151 to "Timer",
        ),
    )
    private fun list(vararg songs: Pair<Int, String>) = songs.map { Song(it.first, it.second) }

    fun title(number: Int?) = groups.firstNotNullOfOrNull { (group, songs) -> songs.firstOrNull { it.number == number }?.let { if (group == "Themes") "${it.title}, theme song" else it.title } }
}
