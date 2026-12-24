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

    private fun capture(activity: android.app.Activity, name: String) {
        val root = activity.findViewById<View>(android.R.id.content)
        render(root, 780, 1570).recycle()
        SceneArt.request(activity, ThemeManager.current(activity), 116, 240) {}.get(20, java.util.concurrent.TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        val frame = render(root, 780, 1570)
        val outDir = File("build/studio").apply { mkdirs() }
        File(outDir, name + ".png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        frame.recycle()
    }

    @Test fun selectorsEditorAndPersistence() {
        val a = Robolectric.buildActivity(ThemeSettingsActivity::class.java)
        val screen = a.get()
        AppearanceSettings.setReduceMotion(screen, true)
        ThemeManager.setActive(screen, "lofi")
        a.setup()
        capture(screen, "catalog")
        val sample = ThemePreviewView(screen)
        val original = ThemeManager.current(screen)
        for (options in listOf(ThemeChoices.coverStyles, ThemeChoices.progressStyles, ThemeChoices.visualizers,
            ThemeChoices.coverSizes, ThemeChoices.miniStyles, ThemeChoices.libraryLayouts,
            ThemeChoices.typography, ThemeChoices.cards, ThemeChoices.aligns, ThemeChoices.buttonShapes,
            ThemeChoices.positions, ThemeChoices.densities, ThemeChoices.animations, ThemeChoices.playerLayouts)) {
            val key = StudioPicker.key(options)
            val full = key in listOf("animationStyle", "playerLayout", "density", "controlsPosition")
            sample.component = if (full) "" else key
            for ((value, _) in options) {
                val theme = ThemeManager.applyOverrides(original, mapOf(key to value))
                assertEquals(key, value, theme.toJson().getString(key))
                sample.setTheme(theme)
                render(sample, 280, if (full) 384 else 190).recycle()
            }
        }
        ThemeManager.setOverride(screen, "playerLayout", StudioCollection.DECK)
        ThemeManager.setOverride(screen, "coverStyle", "vinyl")
        ThemeManager.setOverride(screen, "progressStyle", "neon")
        ThemeManager.setOverride(screen, "visualizer", "meter")
        ThemeManager.setOverride(screen, "backgroundStyle", "scene_a0")
        a.pause().stop().destroy()
        val e = Robolectric.buildActivity(ThemeEditorActivity::class.java).setup()
        val context = e.get()
        val edited = ThemeManager.current(context)
        assertEquals(StudioCollection.DECK, edited.playerLayout)
        assertEquals("vinyl", edited.coverStyle)
        assertEquals("neon", edited.progressStyle)
        assertEquals("meter", edited.visualizer)
        assertEquals("scene_a0", edited.backgroundStyle)
        capture(context, "editor")
        val saved = ThemeManager.saveCustom(context, edited.copy(id = "custom_test", name = "Студия", custom = true))
        assertTrue(ThemeManager.customThemes(context).any { it.id == saved.id })
        assertEquals("neon", ThemeManager.importTheme(ThemeManager.exportTheme(saved))?.progressStyle)
        ThemeManager.deleteCustom(context, saved.id)
        ThemeManager.clearOverrides(context)
        ThemeManager.setActive(context, original.id)
        assertEquals(original, ThemeManager.current(context))
        e.pause().stop().destroy()
    }

    @Test fun libraryStartsWithoutStorageAccess() {
        val a = Robolectric.buildActivity(LibraryActivity::class.java)
        val screen = a.get()
        AppearanceSettings.setReduceMotion(screen, true)
        ThemeManager.setActive(screen, "lofi")
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        a.setup()
        capture(screen, "library")
        a.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun narrowPhoneControlsRemainReachable() {
        val a = Robolectric.buildActivity(MainActivity::class.java)
        val screen = a.get()
        AppearanceSettings.setReduceMotion(screen, true)
        ThemeManager.setActive(screen, "lofi")
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        for ((i, pair) in ThemeChoices.playerLayouts.withIndex()) {
            val key = pair.first
            ThemeManager.setOverride(screen, "playerLayout", key)
            if (i == 0) a.setup() else a.pause().resume()
            val root = screen.findViewById<android.view.ViewGroup>(android.R.id.content)
            assertEquals(key, ThemeManager.current(screen).playerLayout)
            val title = screen.findViewById<TextView>(R.id.trackName)
            title.text = "Одна очень длинная композиция с длинным названием"
            render(root, 640, 1160).recycle()
            for (id in listOf(R.id.btnPrev, R.id.btnNext, R.id.btnPlay, R.id.btnHeart, R.id.btnQueue)) {
                val v = screen.findViewById<View>(id)
                val rect = android.graphics.Rect(0, 0, v.width, v.height)
                root.offsetDescendantRectToMyCoords(v, rect)
                assertTrue(key + " " + screen.resources.getResourceEntryName(id) + " " + rect,
                    rect.left >= 0 && rect.right <= root.width && rect.width() >= 64 && v.hasOnClickListeners())
            }
        }
        a.pause().stop().destroy()
    }
}
