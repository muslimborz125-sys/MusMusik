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
            File(outDir, t.id + ".png").outputStream().use {
                frame.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            frame.recycle()
            val preview = ThemePreviewView(screen)
            preview.setTheme(t)
            render(preview, 308, 526).recycle()
            SceneArt.request(screen,t,89,177) {}.get(15,java.util.concurrent.TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            val sample = render(preview,308,526)
            val samples=File(outDir,"previews").apply { mkdirs() }
            File(samples,t.id+".png").outputStream().use { sample.compress(Bitmap.CompressFormat.PNG,100,it) }
            sample.recycle()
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
            ThemeChoices.positions, ThemeChoices.densities, ThemeChoices.animations, ThemeChoices.playerLayouts,
            ThemeChoices.finishes, ThemeChoices.decorations, ThemeChoices.textures, ThemeChoices.backgrounds)) {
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
        val saved = ThemeManager.saveCustom(context, edited.copy(id = "custom_test", name = "Студия", custom = true,
            controlFinish = ThemeChoices.finishes.last().first, coverScale = 85, signalGain = 157,
            visualizerOpacity = 63, visualizerScale = 110, textureStrength = 145))
        assertTrue(ThemeManager.customThemes(context).any { it.id == saved.id })
        assertEquals(saved, ThemeManager.importTheme(ThemeManager.exportTheme(saved)))
        val legacy = saved.toJson()
        for (key in listOf("controlFinish", "coverScale", "signalGain", "visualizerOpacity", "visualizerScale", "textureStrength"))
            legacy.remove(key)
        assertEquals(saved.copy(controlFinish = "auto", coverScale = 100, signalGain = 100, visualizerOpacity = 100,
            visualizerScale = 100, textureStrength = 100), ThemeManager.importTheme(legacy.toString()))
        ThemeManager.toggleFavorite(context, saved.id)
        ThemeManager.toggleFavorite(context, original.id)
        ThemeManager.deleteCustom(context, saved.id)
        assertEquals(setOf(original.id), ThemeManager.favoriteThemes(context))
        assertEquals(edited, ThemeManager.current(context))
        ThemeManager.saveCustom(context, saved)
        ThemeManager.setActive(context, saved.id)
        ThemeManager.deleteCustom(context, saved.id)
        assertEquals(ThemeCatalog.presets.first(), ThemeManager.current(context))
        ThemeManager.setActive(context, original.id)
        assertEquals(original, ThemeManager.current(context))
        e.pause().stop().destroy()
    }

    @Test fun fullScreenArtworkCoversMissingSmallAndLargeAlbums() {
        val context = org.robolectric.RuntimeEnvironment.getApplication() as Application
        val v = BackgroundView(context)
        v.setAnimateAllowed(false)
        val tiny = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        val photo = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        val full = ThemeCatalog.presets.filter { it.playerLayout == StudioCollection.IMMERSIVE }
        assertTrue(full.isNotEmpty())
        for (theme in full) {
            v.setTheme(theme)
            v.setAlbumBackground(null, "content://local/one")
            val a = render(v, 360, 710)
            v.setAlbumBackground(null, "content://local/two")
            val b = render(v, 360, 710)
            assertFalse(theme.name, a.sameAs(b))
            v.setAlbumBackground(tiny, "content://local/one")
            val c = render(v, 360, 710)
            assertTrue(theme.name, a.sameAs(c))
            v.setAlbumBackground(photo, "content://local/one")
            val d = render(v, 360, 710)
            val paletteOnly = theme.backgroundStyle == AppTheme.BG_MESH && theme.dynamicCover
            assertEquals(theme.name, paletteOnly, a.sameAs(d))
            if (!paletteOnly) assertTrue(theme.name, android.graphics.Color.red(d.getPixel(180, 203)) > 200)
            v.setAlbumBackground(null, "content://local/one")
            val e = render(v, 360, 710)
            assertTrue(theme.name, a.sameAs(e))
            listOf(a, b, c, d, e).forEach { it.recycle() }
        }
        tiny.recycle()
        photo.recycle()
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun pickerPreviewAndCancelAreNonDestructive() = checkPicker("picker")

    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun pickerWithEnlargedTextKeepsActionsOnScreen() {
        val previous = org.robolectric.RuntimeEnvironment.getFontScale()
        try {
            org.robolectric.RuntimeEnvironment.setFontScale(1.5f)
            checkPicker("picker-large")
        } finally {
            org.robolectric.RuntimeEnvironment.setFontScale(previous)
        }
    }

    private fun checkPicker(name: String) {
        val a = Robolectric.buildActivity(ThemeSettingsActivity::class.java)
        val screen = a.get()
        AppearanceSettings.setReduceMotion(screen, true)
        ThemeManager.setActive(screen, "lofi")
        a.setup()
        val before = ThemeManager.current(screen)
        val entries = ThemeChoices.progressStyles
        var selected = -1
        fun open(): androidx.appcompat.app.AlertDialog {
            StudioPicker.show(screen, "Прогресс", "progressStyle", entries.map { it.second }, 0,
                { before.copy(progressStyle = entries[it].first) }, { selected = it })
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
            val root = dialog.window!!.decorView
            render(root, 600, 1140).recycle()
            fun grid(v: View): android.widget.GridView? {
                if (v is android.widget.GridView) return v
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) grid(v.getChildAt(i))?.let { return it }
                return null
            }
            for (id in listOf(android.content.DialogInterface.BUTTON_NEUTRAL,
                android.content.DialogInterface.BUTTON_NEGATIVE, android.content.DialogInterface.BUTTON_POSITIVE)) {
                val button = dialog.getButton(id)
                val rect = android.graphics.Rect(0, 0, button.width, button.height)
                (root as android.view.ViewGroup).offsetDescendantRectToMyCoords(button, rect)
                assertTrue("${button.text}: $rect", button.isShown && rect.width() > 0 && rect.height() > 0 &&
                    rect.bottom <= root.height && rect.right <= root.width && rect.left >= 0)
            }
            val list = requireNotNull(grid(root))
            assertTrue(list.childCount >= 2)
            list.performItemClick(list.getChildAt(1), 1, 1)
            assertEquals(-1, selected)
            return dialog
        }
        val dialog = open()
        val frame = render(dialog.window!!.decorView, 600, 1140)
        File("build/studio").mkdirs()
        File("build/studio/$name.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        frame.recycle()
        dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).performClick()
        val intent = shadowOf(screen).nextStartedActivity
        val draft = org.json.JSONObject(intent.getStringExtra(MainActivity.EXTRA_DRAFT)!!)
        assertEquals(entries[1].first, draft.getString("progressStyle"))
        assertTrue(dialog.isShowing)
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(-1, selected)
        assertEquals(before, ThemeManager.current(screen))
        open().getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, selected)
        a.pause().stop().destroy()
    }

    @Test fun glassSamplesTheCurrentSceneAndReleasesItOnDetach() {
        val a = Robolectric.buildActivity(MainActivity::class.java)
        val screen = a.get()
        ThemeManager.setActive(screen, "p40")
        AppearanceSettings.setReduceMotion(screen, true)
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        a.setup()
        val root = screen.findViewById<android.view.ViewGroup>(android.R.id.content)
        val frame = root.getChildAt(0) as android.view.ViewGroup
        val scene = frame.getChildAt(0) as BackgroundView
        assertNotNull(scene.sceneFrame.onFrameReady)
        val t = ThemeManager.current(screen)
        render(root, 780, 1570).recycle()
        SceneArt.request(screen, t, 300, 640) {}.get(15, java.util.concurrent.TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(scene.sceneFrame.currentFrame)
        val normal = render(root, 780, 1570)
        AppearanceSettings.setPerformanceMode(screen, true)
        a.pause().resume()
        val fast = render(root, 780, 1570)
        assertFalse(normal.sameAs(fast))
        normal.recycle()
        fast.recycle()
        ThemeManager.setActive(screen, "lofi")
        a.pause().resume()
        assertNull(scene.sceneFrame.onFrameReady)
        a.pause().stop().destroy()
    }

    @Test fun thumbnailsDiscardOldRequestsAndPreserveAspectRatio() {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as Application
        val queue = java.util.concurrent.Executors.newSingleThreadExecutor()
        val loader = AlbumThumbnails(queue)
        val view = android.widget.ImageView(app)
        val theme = defaultTheme()
        fun drain() {
            queue.submit {}.get(5, java.util.concurrent.TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val picture = File(app.cacheDir, "local-test.png")
        val sample = Bitmap.createBitmap(1280, 640, Bitmap.Config.ARGB_8888)
        try {
            sample.eraseColor(android.graphics.Color.BLUE)
            picture.outputStream().use { sample.compress(Bitmap.CompressFormat.PNG, 100, it) }
            loader.bind(view, theme, "A", custom = picture.path)
            // IO has finished, but its result is still waiting for the UI thread.
            queue.submit {}.get(5, java.util.concurrent.TimeUnit.SECONDS)
            loader.bind(view, theme, "B")
            drain()
            assertTrue(view.drawable is PlaceholderArtDrawable)
            loader.bind(view, theme, "A", custom = picture.path)
            val thumb = (view.drawable as android.graphics.drawable.BitmapDrawable).bitmap
            assertEquals(320, thumb.width)
            assertEquals(160, thumb.height)
            loader.clear()
            picture.writeText("bad file")
            var fallback = false
            loader.bind(view, theme, "A", custom = picture.path) { fallback = true }
            drain()
            assertTrue(fallback)
            assertTrue(view.drawable is PlaceholderArtDrawable)
        } finally {
            loader.close()
            sample.recycle()
            picture.delete()
        }
        assertTrue(queue.isShutdown)
    }

    @Test fun libraryStartsWithoutStorageAccess() {
        val a = Robolectric.buildActivity(LibraryActivity::class.java)
        val screen = a.get()
        AppearanceSettings.setReduceMotion(screen, true)
        ThemeManager.setActive(screen, "lofi")
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        a.setup()
        assertEquals(View.VISIBLE, screen.findViewById<View>(R.id.libraryAccess).visibility)
        assertTrue(screen.findViewById<View>(R.id.grantMusicAccess).hasOnClickListeners())
        capture(screen, "library")
        a.pause()
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.READ_MEDIA_AUDIO)
        a.resume()
        assertEquals(View.GONE, screen.findViewById<View>(R.id.libraryAccess).visibility)
        assertEquals(View.VISIBLE, screen.findViewById<View>(R.id.btnSort).visibility)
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

    @Test fun frequencyBandsRejectSilenceAndSeparateBassAndTreble() {
        val engine = AudioVisualizerEngine
        engine.release()
        val frame = ByteArray(1024)
        engine.processFft(frame, 48_000_000)
        assertEquals(0f, engine.level, .00001f)
        // These are analysis bins, never time-domain audio or a playback source.
        for (i in 1..3) frame[i * 2] = 90
        engine.processFft(frame, 48_000_000)
        assertTrue(engine.bass > .45f && engine.treble < .01f)
        engine.release()
        frame.fill(0)
        for (i in 140..310) frame[i * 2] = 90
        engine.processFft(frame, 48_000_000)
        assertTrue(engine.treble > .10f && engine.bass < .01f)
        frame.fill(0)
        repeat(64) { engine.processFft(frame, 48_000_000) }
        assertTrue(engine.level < .001f)
        engine.release()
        assertTrue(engine.copyBands(64).all { it == 0f })
    }

    @Test fun seekRespondsToDragAndRing() {
        val view = WaveSeekBar(org.robolectric.RuntimeEnvironment.getApplication())
        view.setMaxDuration(10000)
        fun event(action: Int, x: Float, y: Float) {
            val touch = android.view.MotionEvent.obtain(0L, 10L, action, x, y, 0)
            try { assertTrue(view.onTouchEvent(touch)) } finally { touch.recycle() }
        }
        for ((key, _) in ThemeChoices.progressStyles) {
            view.setTheme(defaultTheme().copy(progressStyle = key))
            view.setProgressMs(0)
            render(view, 608, 100).recycle()
            if (key in listOf("ring", "ring_dual")) {
                render(view, 400, 400).recycle()
                val center = android.view.MotionEvent.obtain(0L, 10L, android.view.MotionEvent.ACTION_DOWN, 200f, 200f, 0)
                assertFalse(view.onTouchEvent(center))
                center.recycle()
                event(android.view.MotionEvent.ACTION_DOWN, 374f, 200f)
                assertEquals(2500, view.progress())
                event(android.view.MotionEvent.ACTION_MOVE, 200f, 374f)
                assertEquals(5000, view.progress())
                event(android.view.MotionEvent.ACTION_MOVE, 26f, 200f)
                event(android.view.MotionEvent.ACTION_MOVE, 182f, 26f)
                event(android.view.MotionEvent.ACTION_UP, 220f, 26f)
                assertEquals(10000, view.progress())
                event(android.view.MotionEvent.ACTION_DOWN, 214f, 26f)
                event(android.view.MotionEvent.ACTION_MOVE, 180f, 26f)
                assertEquals(0, view.progress())
                event(android.view.MotionEvent.ACTION_CANCEL, 180f, 26f)
                assertEquals(10000, view.progress())
                continue
            }
            event(android.view.MotionEvent.ACTION_DOWN, 168f, 50f)
            event(android.view.MotionEvent.ACTION_MOVE, 390f, 50f)
            assertTrue(key, view.isDragging && view.progress() in 5000..7000)
            event(android.view.MotionEvent.ACTION_UP, 588f, 50f)
            assertTrue(key, !view.isDragging && view.progress() == 10000)
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun mixedDialsShareTheCoverStageAndNeverDuplicateTheTimeline() {
        val a = Robolectric.buildActivity(MainActivity::class.java)
        val activity = a.get()
        AppearanceSettings.setReduceMotion(activity, true)
        ThemeManager.setActive(activity, "p17")
        shadowOf(activity.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val layouts = ThemeChoices.playerLayouts
        for ((i, entry) in layouts.withIndex()) {
            val name = entry.first
            ThemeManager.setOverride(activity, "playerLayout", name)
            ThemeManager.setOverride(activity, "progressStyle", if (i % 2 == 0) "ring_dual" else "ring")
            ThemeManager.setOverride(activity, "coverSize", "large")
            ThemeManager.setOverride(activity, "coverStyle", if (i % 2 == 0) "plain" else "circle")
            ThemeManager.setOverride(activity, "density", "spacious")
            ThemeManager.setOverride(activity, "controlsPosition", if (i % 2 == 0) "top" else "bottom")
            if (i == 0) a.setup() else a.pause().resume()
            val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            render(root, 640, 1160).recycle()
            val dial = activity.findViewById<WaveSeekBar>(R.id.seekBar)
            val art = activity.findViewById<ArtworkView>(R.id.coverImage)
            val time = activity.findViewById<View>(R.id.timeText)
            val duration = activity.findViewById<View>(R.id.durationText)
            val counter = activity.findViewById<View>(R.id.counterText)
            assertSame(name,time.parent,duration.parent)
            assertSame(name,counter.parent,duration.parent)
            assertSame(name, art.parent, dial.parent)
            val row = time.parent as android.widget.LinearLayout
            val group = row.parent as android.widget.LinearLayout
            var anchor = dial.parent as View
            while(anchor.parent !== group) anchor = anchor.parent as View
            assertEquals(name,group.indexOfChild(anchor)+1,group.indexOfChild(row))
            assertTrue(name,time.width>0 && duration.width>0)
            assertEquals(name, dial.width, dial.height)
            assertTrue(name, dial.width > art.width && art.width > 0)
            val rect = android.graphics.Rect(0, 0, dial.width, dial.height)
            root.offsetDescendantRectToMyCoords(dial, rect)
            assertTrue("$name $rect", rect.left >= 0 && rect.right <= root.width)
            assertTrue(name, kotlin.math.abs(art.left + art.right - dial.left - dial.right) <= 1)
            assertTrue(name, kotlin.math.abs(art.top + art.bottom - dial.top - dial.bottom) <= 1)
        }
        ThemeManager.setOverride(activity, "progressStyle", "thin")
        a.pause().resume()
        render(activity.findViewById(android.R.id.content), 640, 1160).recycle()
        assertNotSame(activity.findViewById<View>(R.id.coverImage).parent, activity.findViewById<View>(R.id.seekBar).parent)
        ThemeManager.clearOverrides(activity)
        a.pause().stop().destroy()
    }

    @Test fun newTracksRespectMotionAndTheSelectedPosition() {
        val ctx=org.robolectric.RuntimeEnvironment.getApplication() as Application
        for (name in listOf("coast","p49","p12","p19","p48")) {
            val t=ThemeCatalog.byId(name)!!
            val view=WaveSeekBar(ctx)
            view.setTheme(t)
            view.setMaxDuration(10000)
            view.setProgressMs(4810)
            view.setAnimateAllowed(false)
            view.setPlaying(true)
            val still=render(view,620,104)
            assertTrue(name,still.sameAs(render(view,620,104)))
            view.showSample(1.7f)
            val sample=render(view,620,104)
            assertFalse(name,still.sameAs(sample))
            assertEquals(name,4810,view.progress())
            view.setProgressMs(9900)
            val end=render(view,620,104)
            assertFalse(name,end.sameAs(sample))
            listOf(still,sample,end).forEach { it.recycle() }
        }
    }

    @Test fun monochromeAndNoirKeepRealAlbumColoursAtBottomRight() {
        val a=Robolectric.buildActivity(MainActivity::class.java)
        val activity=a.get()
        AppearanceSettings.setReduceMotion(activity,true)
        shadowOf(activity.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val original=Bitmap.createBitmap(380,380,Bitmap.Config.ARGB_8888)
        original.eraseColor(0xff09dc2f.toInt())
        for ((i,id) in listOf("p07","p36").withIndex()) {
            ThemeManager.setActive(activity,id)
            if(i==0) a.setup() else a.pause().resume()
            val root=activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            val art=activity.findViewById<ArtworkView>(R.id.coverImage)
            art.setCover(original,"Проверка цвета")
            val frame=render(root,780,1570)
            val r=android.graphics.Rect(0,0,art.width,art.height)
            root.offsetDescendantRectToMyCoords(art,r)
            assertTrue(id,r.left>root.width/2 && r.top>root.height/2)
            assertEquals(id,0xff09dc2f.toInt(),frame.getPixel(r.centerX(),r.centerY()))
            assertNotEquals(id,0xff09dc2f.toInt(),frame.getPixel(390,240))
            frame.recycle()
        }
        a.pause().stop().destroy()
        original.recycle()
    }

    @Test fun shadeNotificationControlsDriveTheQueue() {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as Application
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        PlayerEngine.init(app)
        val tracks = listOf("content://studio/one", "content://studio/two")
        for (uri in tracks) {
            org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
                org.robolectric.shadows.util.DataSource.toDataSource(uri),
                org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(180000, 0)
            )
        }
        PlayerEngine.setQueue(tracks, listOf("A", "B"), 0)
        PlayerEngine.playAt(0)
        assertTrue(PlayerEngine.title, PlayerEngine.isPlaying())
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        val service = controller.get()
        fun dispatch(command: String) {
            service.onStartCommand(android.content.Intent("com.musmusik.app.action." + command), 0, 1)
            shadowOf(Looper.getMainLooper()).idle()
        }
        try {
            val actions = shadowOf(service).lastForegroundNotification.actions
            assertEquals(5, actions.size)
            assertEquals(listOf("PREVIOUS", "PAUSE", "NEXT", "FAVORITE", "STOP"),
                actions.map { shadowOf(it.actionIntent).savedIntent.action!!.substringAfterLast('.') })
            dispatch("PAUSE")
            assertFalse(PlayerEngine.isPlaying())
            dispatch("PLAY")
            assertTrue(PlayerEngine.isPlaying())
            dispatch("NEXT")
            assertEquals(tracks[1], PlayerEngine.currentUri())
            assertFalse(PlayerEngine.canAdvance())
            dispatch("FAVORITE")
            assertTrue(PlayerEngine.isFavorite())
            PlayerEngine.seekTo(5000)
            dispatch("PREVIOUS")
            assertEquals(tracks[0], PlayerEngine.currentUri())
            assertFalse(PlayerEngine.isFavorite())
            dispatch("NEXT")
            assertTrue(PlayerEngine.isFavorite())
            dispatch("FAVORITE")
            assertFalse(PlayerEngine.isFavorite())
            PlayerEngine.setSleepTimer(1)
            shadowOf(Looper.getMainLooper()).idleFor(60, java.util.concurrent.TimeUnit.SECONDS)
            assertFalse(PlayerEngine.isPlaying())
            assertEquals(0L, PlayerEngine.sleepDeadline)
            dispatch("PLAY")
            PlayerEngine.setSleepTimer(5)
            dispatch("STOP")
            assertEquals(0L, PlayerEngine.sleepDeadline)
            assertFalse(PlayerEngine.isPrepared)
            assertNull(PlayerEngine.currentUri())
        } finally {
            PlayerEngine.stop()
            controller.destroy()
        }
    }

    @Test fun tryingAnUnsavedDesignLeavesActiveThemeAlone() {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as Application
        ThemeManager.setActive(app, "lofi")
        val current = ThemeManager.current(app)
        val draft = ThemeCatalog.presets.first { it.id == "p30" }.copy(
            name = "Кассета", motionSpeed = 145, motionIntensity = 65, imageOpacity = 72)
        val json = draft.toJson().toString()
        assertEquals(draft, ThemeJson.fromJson(org.json.JSONObject(json)))
        val intent = android.content.Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_DRAFT, json)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val screen = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        assertTrue(screen.get().findViewById<TextView>(R.id.headerText).text.toString().contains(draft.name))
        screen.pause().stop().destroy()
        assertEquals(current, ThemeManager.current(app))
    }
}
