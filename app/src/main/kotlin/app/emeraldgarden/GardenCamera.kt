package app.emeraldgarden

import app.emeraldgarden.haul.CameraConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns the game's camera around Sonic with the right stick, which the game itself does not use. Call [onField] while the
 * game stands still.
 *
 * The camera follows a goal beside Sonic. Each frame the game takes the direction from Sonic to that goal and puts a new
 * goal in the same direction, at its own distance and height. Its L and R buttons only turn that direction, and so does
 * this, by any amount. To tilt, this changes the distance and the height, so the goal moves over a ball around Sonic. The
 * way to the goal, the walls and the water stay the game's own work.
 */
class GardenCamera(private val p: GardenProfile, private val memory: GameMemory, private val config: CameraConfig, private val onLog: (String) -> Unit = {}) {
    /** The stick, from -1 to 1. Right and up are positive. */
    @Volatile var turn = 0f
    @Volatile var tilt = 0f

    private var camera = 0
    /** The game's own distance and height, and what this last put in their place. */
    private var distance = 0f
    private var height = 0f
    private var setDistance = Float.NaN
    private var setHeight = Float.NaN
    /** How high the camera stands over Sonic, as an angle. */
    private var angle = 0f
    private var ball = 0f
    private var refused = false

    /** [playing] is false when the game is paused or somewhere without this camera. */
    fun onField(playing: Boolean) {
        val x = curve(turn)
        val y = curve(tilt)
        if (!playing || (x == 0f && y == 0f)) return
        val c = p.camera
        val now = work(memory.i32(memory.i32(p.moduleBss) + c.task))
        val sonic = memory.i32(c.player)
        // The game sets the camera up in its first frame.
        if (now == 0 || !inRam(sonic) || memory.u8(now) == 0) return
        val distanceAt = memory.i32(p.activeModule) - c.header + c.distance
        if (!measure(now, distanceAt)) return

        if (y != 0f) {
            angle = (angle - y * radians(config.tiltPerSecond) / FIELDS).coerceIn(minOf(radians(config.lowest), angle), maxOf(radians(config.highest), angle))
            setDistance = ball * cos(angle)
            setHeight = float(now + c.targetHeight) + ball * sin(angle)
            put(distanceAt, setDistance)
            put(now + c.height, setHeight)
        }
        if (x != 0f) {
            val sonicX = float(sonic + c.position)
            val sonicZ = float(sonic + c.position + 8)
            val goalX = float(now + c.goal) - sonicX
            val goalZ = float(now + c.goal + 8) - sonicZ
            val far = hypot(goalX, goalZ)
            if (!(far > 0.01f && far < SANE)) return
            // To look right, the camera itself goes to the left around Sonic.
            val by = -x * radians(config.turnPerSecond) / FIELDS
            put(now + c.goal, sonicX + goalX * cos(by) + goalZ * sin(by))
            put(now + c.goal + 8, sonicZ + goalZ * cos(by) - goalX * sin(by))
        }
    }

    /** Learns the game's own numbers from each new camera. False when they cannot be a camera's. */
    private fun measure(now: Int, distanceAt: Int): Boolean {
        val c = p.camera
        val farNow = float(distanceAt)
        val highNow = float(now + c.height)
        val target = float(now + c.targetHeight)
        // Not what this put there, so the game set it anew.
        val newDistance = farNow != setDistance
        if (now == camera && !newDistance && highNow == setHeight) return true
        if (now == camera && setHeight.isNaN() && farNow == distance && highNow == height) return true
        val own = if (newDistance) farNow else distance
        if (!(own > 1f && own < SANE) || !(abs(highNow) < SANE) || !(abs(target) < SANE)) {
            if (!refused) { refused = true; onLog("the garden camera is not where the profile says") }
            return false
        }
        if (camera == 0) onLog("turned the camera, distance %.1f, height %.1f over %.1f".format(own, highNow, target))
        camera = now
        distance = own
        height = highNow
        angle = atan2(highNow - target, own)
        ball = sqrt(own * own + (highNow - target) * (highNow - target))
        if (!newDistance) put(distanceAt, own)
        setDistance = own
        setHeight = highNow
        return true
    }

    private fun work(task: Int) = if (inRam(task)) memory.i32(task + p.camera.work).takeIf(::inRam) ?: 0 else 0
    private fun inRam(address: Int) = address ushr 24 in 0x80..0x81
    private fun float(address: Int) = Float.fromBits(memory.i32(address))
    private fun put(address: Int, value: Float) = memory.write(address, value.toRawBits(), 4)
    private fun radians(degrees: Float) = degrees * PI.toFloat() / 180

    /** Nothing near the middle, then slow for small moves of the stick. */
    private fun curve(v: Float): Float {
        val much = ((abs(v) - config.deadZone) / (1 - config.deadZone)).coerceIn(0f, 1f)
        return if (v < 0) -much * much else much * much
    }

    private companion object {
        const val FIELDS = 60f
        const val SANE = 1000f
    }
}
