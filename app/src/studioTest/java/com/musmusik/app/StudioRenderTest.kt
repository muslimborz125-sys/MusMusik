package com.musmusik.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-port-xhdpi")
class StudioRenderTest {
    private fun render(root: View, w: Int, h: Int): Bitmap {
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(out))
        return out
    }

    @Test fun allPlayersInflateAndRender() {
        val activity = Robolectric.buildActivity(MainActivity::class.java)
        val screen = activity.get()
        val outDir = File("build/studio").apply { mkdirs() }
        val scenarios = ThemeCatalog.presets
        assertEquals(54, scenarios.size)
        val prefs = ThemeManager.prefs(screen)
        prefs.edit().putBoolean("reduce_motion", true).apply()
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        for ((i, t) in scenarios.withIndex()) {
            ThemeManager.setActive(screen, t.id)
            if (i == 0) activity.setup() else activity.pause().resume()
            val root = screen.findViewById<View>(android.R.id.content)
            val title = screen.findViewById<TextView>(R.id.trackName)
            title.text = "After the Rain"
            screen.findViewById<TextView>(R.id.artistText).text = "Тихий океан"
            val seek = screen.findViewById<WaveSeekBar>(R.id.seekBar)
            seek.setMaxDuration(225000)
            seek.setProgressMs(93000)
            screen.findViewById<TextView>(R.id.timeText).text = "1:33"
            screen.findViewById<TextView>(R.id.durationText).text = "3:45"
            render(root, 780, 1570).recycle()
            val photo = ArtRenderer.getBitmap(screen, t, 714, 1440)
            assertFalse(photo.isRecycled)
            if (t.backgroundStyle.startsWith("scene_")) {
                val mini = Bitmap.createBitmap(88, 176, Bitmap.Config.ARGB_8888)
                assertTrue(t.name, SceneArt.paint(Canvas(mini), screen, t, 88f, 176f))
                mini.recycle()
            }
            // Drain the single scene renderer before capturing a deterministic still.
            SceneArt.request(screen, t, 715, 1440) {}.get(15, java.util.concurrent.TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            val frame = render(root, 780, 1570)
            assertTrue(t.name, title.width > 0 && seek.width > 0)
            for (id in listOf(R.id.btnPrev, R.id.btnNext, R.id.btnPlay, R.id.btnHeart, R.id.btnQueue)) {
                val view = screen.findViewById<View>(id)
                assertTrue(t.name, view.width > 0 && view.hasOnClickListeners())
            }
            if (i < 12) File(outDir, t.id + ".png").outputStream().use {
                frame.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            frame.recycle()
            val preview = ThemePreviewView(screen)
            preview.setTheme(t)
            render(preview, 308, 526).recycle()
        }
        activity.pause().stop().destroy()
    }
}
