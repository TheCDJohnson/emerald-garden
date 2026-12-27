package app.emeraldgarden

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType
import java.io.File
import java.time.Duration
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

/** Draws the app's own menu animation for the trailer, 60 pictures a second. Not a test: trailer/frames.sh puts it among the tests to run it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TrailerFrames {
    /** From here on an animation only goes on when [shoot] moves the clock. */
    private fun hold() { ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(1)) }

    private fun shoot(view: View, name: String, count: Int, width: Int, height: Int) {
        val folder = File("build/trailer/$name").apply { mkdirs() }
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (i in 0 until count) {
            view.draw(Canvas(picture))
            File(folder, "%04d.jpg".format(i)).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 97, it) }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(if (i % 3 == 0) 16 else 17))
        }
    }

    @Test fun top() {
        RuntimeEnvironment.setQualifiers("w853dp-h480dp-land-360dpi")
        val app = RuntimeEnvironment.getApplication()
        App.add(app, Rom(Sonic1Test.fakeRom()))
        App.add(app, Rom(Sonic3Test.fakeRom()))
        val journal = App.journal(app)
        val games = App.games(app)
        journal.actCleared(games.first().profile.firstAct.key, listOf("rabbit", "penguin", "condor", "skunk", "peacock").map { Item(ItemType.ANIMAL, it) }, 1352, Item(ItemType.FRUIT, "heart fruit"))
        for (act in games.flatMap { it.profile.acts }.take(9)) journal.actCleared(act.key, emptyList(), 0, null)
        App.prefs(app).edit().putString("disc", "content://disc").putString("discName", "game.rvz").commit()
        val control = Robolectric.buildActivity(HomeActivity::class.java).setup()
        val until = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < until) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idle() }
        hold()
        // Come back to it, now that the games are read, so that the menu flies in anew.
        control.pause().resume()
        val content = control.get().findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        println("trailer top ${content.width}x${content.height}")
        shoot(content, "top", 230, content.width, content.height)
    }

    @Test fun sign() {
        val app = RuntimeEnvironment.getApplication()
        val picture = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888)
        app.getDrawable(R.drawable.sign)!!.apply { setBounds(0, 0, 1200, 1200); draw(Canvas(picture)) }
        File("build/trailer").mkdirs()
        File("build/trailer/sign.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun bottom() {
        RuntimeEnvironment.setQualifiers("w472dp-h411dp-420dpi")
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val screen = ChaoScreen(host)
        host.setContentView(screen)
        shadowOf(Looper.getMainLooper()).idle()
        val content = host.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        println("trailer bottom ${content.width}x${content.height}")
        hold()
        screen.enter()
        shoot(content, "bottom", 230, content.width, content.height)
    }
}
