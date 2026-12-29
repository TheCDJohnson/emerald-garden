package app.emeraldgarden

import org.junit.Assume
import org.junit.Test
import java.io.DataInputStream
import java.io.File

/** The guide against a real game file, run by the emulator in another program. Needs EG_BRIDGE, EG_ROM and EG_OUT, and is skipped without them. */
class RealGameTest {
    @Test fun run() {
        val bridge = System.getenv("EG_BRIDGE"); Assume.assumeTrue(bridge != null)
        val rom = File(System.getenv("EG_ROM")); val out = File(System.getenv("EG_OUT"))
        val p = Profile(File("../profiles/${System.getenv("EG_PROFILE") ?: "sonic3-genesis.json"}").readText(), if (rom.extension == "chd") CdFile.read(rom).bytes else rom.readBytes())
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        val picked = System.getenv("EG_ACTS")?.split(',')
        p.acts.filter { picked == null || it.key in picked }.map { act -> pool.submit { one(p, act, bridge, rom, out) } }.forEach { it.get() }
    }

    /** Writes what the core changes in a CD game to EG_CHANGES. */
    @Test fun changes() {
        val to = System.getenv("EG_CHANGES"); Assume.assumeTrue(to != null && System.getenv("EG_BRIDGE") == null)
        File(to).writeBytes(Profile(File("../profiles/${System.getenv("EG_PROFILE")}").readText(), ByteArray(0)).disc!!.list(System.getenv("EG_NARROW") == null))
    }

    /** Writes the copy for 16:9 to EG_WIDE, and the numbers for the core next to it. */
    @Test fun wide() {
        val to = System.getenv("EG_WIDE"); Assume.assumeTrue(to != null)
        val rom = File(System.getenv("EG_ROM")).readBytes()
        val w = Profile(File("../profiles/${System.getenv("EG_PROFILE") ?: "sonic3-genesis.json"}").readText(), rom).wide!!
        File(to).writeBytes(w.apply(rom, System.getenv("EG_NARROW") == null)); File("$to.numbers").writeText(w.numbers.joinToString(" "))
    }

    private fun one(p: Profile, act: Act, bridge: String, rom: File, out: File) {
        val name = act.name.replace(' ', '_')
        val log = File(out, "$name.log").printWriter()
        val proc = ProcessBuilder((System.getenv("EG_RUN")?.split(' ') ?: listOf("qemu-aarch64-static")) + listOf(bridge, rom.path) + listOfNotNull(System.getenv("EG_CHANGES"))).directory(out).redirectError(File(out, "$name.err")).start()
        val to = proc.outputStream.buffered(); val from = DataInputStream(proc.inputStream)
        val bytes = java.nio.ByteBuffer.allocate(0x10000); var n = 0
        val ram = object : GameRam {
            override fun u8(address: Int) = bytes.get(address).toInt() and 0xFF
            override fun u16(address: Int) = bytes.getShort(address).toInt() and 0xFFFF
            override fun write(address: Int, value: Int, size: Int) = repeat(size) { i ->
                val b = value shr 8 * (size - 1 - i); bytes.put(address + i, b.toByte())
                val a = (address + i) and 0xFFFF; to.write('P'.code); to.write(a shr 8); to.write(a); to.write(b)
            }
        }
        val events = object : LevelEvents { override fun enemyDefeated(spawnId: Int) = Unit; override fun checkpoint() = Unit; override fun death() = Unit }
        val guide = LevelGuide(p, ram, events) { log.println("$n $it") }
        try {
            guide.invincible = System.getenv("EG_CHEAT") != "off"
            // "key:x:y:sign" for each act, in hex: goes past the sign, and on to another act once the app calls this one cleared.
            val goal = System.getenv("EG_GOAL")?.split(',')?.firstOrNull { it.startsWith(act.key + ":") }?.split(':')?.takeLast(3)?.map { it.toInt(16) }
            var walked = 0; var second = false
            guide.start(act, runner = Runner.of(System.getenv("EG_RUNNER")))
            var since = 0; var stuck = 0; var lastX = 0; var before = ""
            val at = System.getenv("EG_AT")?.split(',')?.map { it.toInt(16) }
            while (since < (if (goal != null && !second) 9000 else 0) + (System.getenv("EG_FRAMES") ?: "2400").toInt()) {
                val playing = guide.phase == LevelPhase.PLAYING
                // Run right, and jump when stuck and now and then.
                val pad = if (goal != null && !second) 0 else if (at != null && playing) 0 else if (!playing) (if (guide.pressStart) 8 else 0) else (1 shl 7) or (if (since % 50 < 18 && (stuck > 5 || since % 200 < 50)) 1 else 0)
                to.write('F'.code); to.write(pad shr 8); to.write(pad); to.flush()
                from.readFully(bytes.array()); n++
                val was = guide.phase
                guide.onFrame()
                if (was != guide.phase) { log.println("$n ${guide.phase}"); if (guide.phase == LevelPhase.PLAYING) to.write('S'.code) }
                if (guide.phase == LevelPhase.PLAYING) {
                    since++
                    if (goal != null && !second && since > 60) goal.let { (gx, gy, sign) ->
                        // In steps, for the game loads the pictures of what it passes.
                        val steps = (gx - 0x100) / 0x180; val n = since - 60
                        val x = if (n < steps * 60) 0x100 + n / 60 * 0x180 else if (n < steps * 60 + 200) gx - 40 else gx + (n - steps * 60 - 200) * 12
                        if (x < sign + 0x20) {
                            val left = if (n < steps * 60) x - 160 else minOf(if (n < steps * 60 + 200) gx - 200 else x - 160, ram.u16(0xF72A))
                            for ((a, v) in listOf(p.player.x to x, p.player.y to gy, 0xF700 to maxOf(0, left), 0xF704 to maxOf(0, gy - 112), 0xD010 to 0, 0xD012 to 0, 0xD014 to 0)) ram.write(a, v, 2)
                        } else if (walked++ == 0) log.println("$n at the sign")
                    }
                    // Puts the player at one place, for example above spikes, and says what happens to them.
                    at?.let { (px, py) -> if (since in 300..330) { ram.write(p.player.x, px, 2); ram.write(p.player.y, py, 2); ram.write(p.rings, 20, 2) } }
                    val state = "routine ${ram.u8(p.player.routine)} rings ${ram.u16(p.rings)}"
                    if (at != null && since > 300 && state != before) log.println("$n $state")
                    before = state
                    val x = ram.u16(p.player.x); if (x == lastX) stuck++ else stuck = 0; lastX = x
                    if (since % 400 == 0) { to.write('X'.code); to.write("$name\n".toByteArray()); log.println("$n x %04X y %04X routine %d rings %d lives %d mode %02X zone %04X defeated %d".format(x, ram.u16(p.player.y), ram.u8(p.player.routine), ram.u16(p.rings), ram.u8(p.lives), ram.u8(p.gameMode), ram.u16(p.zone), guide.defeated)) }
                } else if (guide.phase == LevelPhase.CLEARED && goal != null && !second) {
                    second = true; since = 0
                    guide.start(p.acts[(p.acts.indexOf(act) + 4) % p.acts.size], runner = Runner.of(System.getenv("EG_RUNNER")))
                } else if (guide.phase != LevelPhase.STARTING) break
            }
        } catch (e: Throwable) { log.println("$n FAILED $e"); e.stackTrace.take(6).forEach { log.println("   $it") } }
        log.close(); proc.destroy()
    }
}
