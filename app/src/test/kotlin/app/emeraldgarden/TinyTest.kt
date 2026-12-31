package app.emeraldgarden

import android.graphics.Bitmap
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import app.emeraldgarden.haul.HaulConfig
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The doors to the Tiny Chao Garden, its touch controls and its place in a backup. The garden itself needs the player's cartridge. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TinyTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun itStaysClosedWithoutTheGame() {
        assertNull(TinyCartridge.of(app))
        assertEquals(TinyPlayer.MISSING, TinyPlayer(null, App.journal(app), false) {}.closed)
    }

    @Test fun theNumbersComeInTheOrderOfTheLibrary() {
        val tiny = Profile(File("../profiles/sonicadvance-gba-usa.json").readText()).tiny!!
        val header = File("../gba/tiny_garden.h").readText()
        assertEquals(Regex("TINY_NUMBERS (\\d+)").find(header)!!.groupValues[1].toInt(), tiny.numbers.size)
        assertArrayEquals(intArrayOf(0x080008DC, 0x0800E060, 0x03005179, 0x02000114, 0x020003AC, 0x03002760, 0x020014F9, 0x0200196D, 0x02001A21, 0x03003840, 0x020032C5, 0x02001DC5, 0x0200602D, 0x0300382C, 0x02002A1D, 0x030009BC, 0x030046B4), tiny.numbers)
        for (other in listOf("sonicadvance2", "sonicadvance3")) assertNull(Profile(File("../profiles/$other-gba-usa.json").readText()).tiny)
    }

    private fun send(v: View, action: Int, vararg at: Pair<Float, Float>) {
        val props = Array(at.size) { i -> MotionEvent.PointerProperties().apply { id = i } }
        val places = Array(at.size) { i -> MotionEvent.PointerCoords().apply { x = at[i].first; y = at[i].second } }
        MotionEvent.obtain(0, 0, action, at.size, props, places, 0, 0, 1f, 1f, 0, 0, 0, 0).let { v.onTouchEvent(it); it.recycle() }
    }

    /** The larger picture fills the screen without any stretching, and shows all of the garden, or all of a game. */
    @Test fun fillsTheScreen() {
        val header = File("../gba/tiny_scenery.h").readText()
        assertTrue(header.contains("LAND_W = ${TinyPart.LAND_W}, LAND_H = ${TinyPart.LAND_H},"))
        TinyPart.SCENE.size(1920, 1080, false).run { assertEquals(listOf(320, 180, 6), listOf(w, h, scale.toInt())) }
        TinyPart.SCENE.size(1280, 960, false).run { assertEquals(listOf(214, 160, 6), listOf(w, h, scale.toInt())) }
        for ((w, h) in listOf(1920 to 1080, 1280 to 960, 640 to 480, 1240 to 1080, 1334 to 750, 2400 to 1080, 1024 to 768, 720 to 720)) for (game in listOf(false, true)) for (part in listOf(TinyPart.WHOLE, TinyPart.SCENE, TinyPart.PAGE)) {
            val s = part.size(w, h, game)
            assertTrue("$part ${w}x$h fills", s.w * s.scale >= w - 1 && s.h * s.scale >= h - 1 && s.w * s.scale < w + 2 * s.scale && s.h * s.scale < h + 2 * s.scale)
            if (part != TinyPart.PAGE) assertTrue(s.w in (if (game || part == TinyPart.WHOLE) 240 else 176)..TinyPart.LAND_W && s.h in 160..TinyPart.LAND_H)
        }
    }

    /** A finger finds the garden wherever it lies on the larger picture, and on the land around it the hand goes to the edge. */
    @Test fun touchingTheLargerOne() {
        val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        var got = 0 to -1
        val v = TinyView(host, false, TinyPart.SCENE).apply { onInput = { k, t -> got = k to t }; layout(0, 0, 1920, 1080) }
        val at = { x: Int, y: Int -> x.toFloat() to y.toFloat() }
        val picture = v.next(false)!!
        assertEquals(320 to 180, picture.width to picture.height)
        v.show(picture, TinySpot(1 shl 24 or (256 + 64 shl 8) or 10))
        send(v, MotionEvent.ACTION_DOWN, at((64 + 100) * 6 + 2, (10 + 50) * 6 + 2)); assertEquals(100 shl 8 or 50, got.second)
        send(v, MotionEvent.ACTION_MOVE, at(1900, 1079)); assertEquals(173 shl 8 or 159, got.second)
        send(v, MotionEvent.ACTION_MOVE, at(0, 0)); assertEquals(0, got.second)
        send(v, MotionEvent.ACTION_UP, at(0, 0)); assertEquals(-1, got.second)
    }

    /** Finds the picture by its color, then touches its corners and the buttons around it. */
    @Test fun touching() {
        for ((w, h) in listOf(1240 to 950, 1920 to 980, 1280 to 850, 900 to 640)) {
            val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
            var got = 0 to -1
            val v = TinyView(host, true).apply { onInput = { k, t -> got = k to t }; layout(0, 0, w, h); show(Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }) }
            val drawn = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
            val xs = (0 until w).filter { drawn.getPixel(it, h / 3) == Color.MAGENTA }
            val ys = (0 until h).filter { drawn.getPixel(w / 2, it) == Color.MAGENTA }
            assertEquals("${w}x$h", 1.5, xs.size.toDouble() / ys.size, 0.01)
            assertTrue("large enough on ${w}x$h: ${xs.size}", xs.size >= w * 0.55)
            val at = { x: Int, y: Int -> x.toFloat() to y.toFloat() }
            send(v, MotionEvent.ACTION_DOWN, at(xs.first(), ys.first())); assertEquals(0 to 0, got)
            send(v, MotionEvent.ACTION_MOVE, at(xs.last(), ys.last())); assertEquals(0 to (239 shl 8 or 159), got)
            // A finger that leaves the picture still holds the hand, at the edge.
            send(v, MotionEvent.ACTION_MOVE, at(w - 1, ys.first() + ys.size / 2)); assertEquals(239, got.second shr 8)
            send(v, MotionEvent.ACTION_UP, at(xs.last(), ys.last())); assertEquals(0 to -1, got)
            // Every button is somewhere, large enough, and none lies on the picture.
            val found = HashMap<Int, Int>()
            for (x in 0 until w step 10) for (y in 0 until h step 10) { send(v, MotionEvent.ACTION_DOWN, at(x, y)); if (got.first != 0) { assertEquals(-1, got.second); found.merge(got.first, 1, Int::plus) }; send(v, MotionEvent.ACTION_UP, at(x, y)) }
            for (bit in listOf(Tiny.A, Tiny.B, Tiny.L, Tiny.START, Tiny.UP, Tiny.DOWN, Tiny.LEFT, Tiny.RIGHT)) assertTrue("$bit on ${w}x$h: ${found[bit]}", (found[bit] ?: 0) >= 9)
        }
    }

    @Test fun aBackupHasIt() {
        val at = TinyCartridge.save(app)
        val mine = ByteArray(0x10000) { (it * 5).toByte() }
        at.writeBytes(mine)
        val bytes = ByteArrayOutputStream().also(Backup.of(app, "0.66")::write).toByteArray()
        at.writeBytes(ByteArray(0x10000))
        Backup.read(bytes.inputStream(), app.cacheDir).restore(app)
        assertArrayEquals(mine, at.readBytes())
        assertArrayEquals("what was there stays beside it", ByteArray(0x10000), File(app.filesDir, "tiny-garden-before-restore.sav").readBytes())
        // One without it takes none away.
        at.delete()
        val empty = ByteArrayOutputStream().also(Backup.of(app, "0.66")::write).toByteArray()
        at.writeBytes(mine)
        Backup.read(empty.inputStream(), app.cacheDir).restore(app)
        assertArrayEquals(mine, at.readBytes())
    }
}
