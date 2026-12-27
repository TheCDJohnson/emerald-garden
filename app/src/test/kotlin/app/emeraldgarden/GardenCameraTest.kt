package app.emeraldgarden

import app.emeraldgarden.haul.HaulConfig
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Against a stand-in that does what the decompiled camera does with its goal each frame. The numbers in it are made up. */
class GardenCameraTest {
    private val p = GardenProfile(File("../profiles/sa2b-gamecube-usa.json").readText())
    private val config = HaulConfig(File("../config/haul.json").readText()).camera
    private val c = p.camera
    private val ram = Bytes()
    private val log = ArrayList<String>()
    private val camera = GardenCamera(p, ram, config, log::add)
    private val bss = 0x81350000.toInt()
    private val data = 0x81200000.toInt()
    private val task = 0x80900000.toInt()
    private val sonic = 0x80A00000.toInt()
    private var work = 0x80910000.toInt()

    private fun put(at: Int, v: Float) = ram.write(at, v.toRawBits(), 4)
    private fun get(at: Int) = Float.fromBits(ram.i32(at))
    private val distanceAt = data + c.distance

    init {
        ram.write(p.moduleBss, bss, 4)
        ram.write(p.activeModule, data + c.header, 4)
        ram.write(bss + c.task, task, 4)
        ram.write(c.player, sonic, 4)
        put(sonic + c.position, 100f); put(sonic + c.position + 4, 5f); put(sonic + c.position + 8, -40f)
        put(distanceAt, 30f)
        newCamera(work)
    }

    private fun newCamera(at: Int) {
        work = at
        ram.write(task + c.work, at, 4)
        ram.write(at, 1, 1)
        put(at + c.targetHeight, 6f)
        put(at + c.height, 14f)
        // Behind Sonic, who looks to -z.
        put(at + c.goal, 100f); put(at + c.goal + 8, -10f)
    }

    /** The game: the same direction, its distance and height. */
    private fun game() {
        val x = get(work + c.goal) - 100f
        val z = get(work + c.goal + 8) + 40f
        val far = hypot(x, z)
        put(work + c.goal, 100f + x / far * get(distanceAt)); put(work + c.goal + 4, 5f + get(work + c.height)); put(work + c.goal + 8, -40f + z / far * get(distanceAt))
    }

    private fun run(fields: Int, turn: Float = 0f, tilt: Float = 0f, playing: Boolean = true) {
        camera.turn = turn; camera.tilt = tilt
        repeat(fields) { camera.onField(playing); game() }
    }
    private val side get() = atan2(get(work + c.goal) - 100f, get(work + c.goal + 8) + 40f) * 180 / PI.toFloat()
    private val far get() = hypot(hypot(get(work + c.goal) - 100f, get(work + c.goal + 8) + 40f), get(work + c.goal + 4) - 5f - 6f)

    @Test fun turnsAllTheWayRound() {
        run(15, turn = 1f)
        assertEquals("to look right the camera goes left", -config.turnPerSecond / 4, side, 0.5f)
        run((60 * 360 / config.turnPerSecond).toInt() - 15, turn = 1f)
        assertEquals("a full circle", 0f, side, 2f)
        assertEquals(30f, hypot(get(work + c.goal) - 100f, get(work + c.goal + 8) + 40f), 0.05f)
        assertEquals("turning keeps the height", 14f, get(work + c.height), 0f)
        assertEquals(30f, get(distanceAt), 0f)
    }

    @Test fun aLightPushTurnsSlowlyAndARestingStickNotAtAll() {
        run(60, turn = config.deadZone, tilt = -config.deadZone)
        assertEquals(0f, side, 0f)
        assertEquals(emptyList<String>(), log)
        run(30, turn = -0.5f)
        assertTrue(side > 1f && side < config.turnPerSecond / 5)
    }

    @Test fun tiltsOverABallBetweenItsLimits() {
        game()
        val ball = far
        run(600, tilt = -1f)
        assertEquals(ball, far, 0.05f)
        val top = atan2(get(work + c.height) - 6f, get(distanceAt)) * 180 / PI.toFloat()
        assertEquals(config.highest, top, 0.1f)
        run(600, tilt = 1f)
        assertEquals(ball, far, 0.05f)
        assertEquals(config.lowest, atan2(get(work + c.height) - 6f, get(distanceAt)) * 180 / PI.toFloat(), 0.1f)
    }

    @Test fun aNewAreaBeginsWithTheGamesOwnView() {
        run(60, tilt = -1f)
        assertTrue(get(distanceAt) < 25f)
        // The number for the distance outlives the camera, and the one for the height does not.
        newCamera(0x80920000.toInt())
        run(1, turn = 1f)
        assertEquals(30f, get(distanceAt), 0.01f)
        assertEquals(14f, get(work + c.height), 0f)
        // The game may also use the same place again.
        run(60, tilt = -1f)
        newCamera(work)
        run(1, turn = 1f)
        assertEquals(30f, get(distanceAt), 0.01f)
        assertEquals("told once", 1, log.size)
    }

    @Test fun leavesEverythingAloneWhenItShould() {
        val before = HashMap(ram.ram)
        val same = { assertEquals(before, HashMap(ram.ram)) }
        repeat(5) { camera.turn = 1f; camera.tilt = 1f; camera.onField(false) }
        same()
        // The camera is gone, or has not had its first frame.
        for ((at, value, size) in listOf(Triple(bss + c.task, 0, 4), Triple(work, 0, 1), Triple(c.player, 0, 4), Triple(distanceAt, 0x7FC00000, 4), Triple(distanceAt, 0, 4))) {
            ram.ram.clear(); ram.ram.putAll(before)
            ram.write(at, value, size)
            val now = HashMap(ram.ram)
            camera.onField(true)
            assertEquals(now, HashMap(ram.ram))
        }
        assertEquals(listOf("the garden camera is not where the profile says"), log)
    }
}
