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

    @Test fun standardEntryAndLibraryChoiceAreIndependent() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        assertEquals(StandardDesign.SYSTEM, ThemeManager.current(app).id)
        assertEquals(AppTheme.VIS_OFF, ThemeManager.current(app).visualizer)
        val all = ThemeManager.allThemes(app)
        assertEquals(57, all.map { it.id }.distinct().size)
        for (t in StandardDesign.all(app)) {
            assertEquals(t, ThemeJson.fromJson(t.toJson()))
        }
        ThemeManager.setActive(app, "lofi")
        assertEquals("lofi", ThemeManager.library(app).id)
        val copy = ThemeManager.saveCustom(app, all.first().copy(id = "custom_1"))
        ThemeManager.setLibrary(app, copy.id)
        assertTrue(ThemeManager.library(app).isStandard)
        ThemeManager.deleteCustom(app, copy.id)
        assertNull(ThemeManager.libraryId(app))
        assertEquals("lofi", ThemeManager.library(app).id)
        ThemeManager.setLibrary(app, StandardDesign.LIGHT)
        ThemeManager.setActive(app, StandardDesign.DARK)
        assertEquals(StandardDesign.LIGHT, ThemeManager.library(app).id)
        assertEquals(StandardDesign.DARK, ThemeManager.current(app).id)
        ThemeManager.setOverride(app, "miniStyle", "pulse")
        ThemeManager.setOverride(app, "playerLayout", "classic")
        ThemeManager.clearPlayerOverrides(app)
        assertEquals("pulse", ThemeManager.library(app).miniStyle)
        assertEquals(AppTheme.LAYOUT_HERO, ThemeManager.current(app).playerLayout)
        ThemeManager.setLibrary(app, null)
        assertEquals(ThemeManager.current(app), ThemeManager.library(app))
        assertEquals("1 трек", trackCount(1))
        assertEquals("12 треков", trackCount(12))
        assertEquals("23 трека", trackCount(23))
        assertEquals("101 альбом", albumCount(101))
    }

    class MusicProvider : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun getType(uri: android.net.Uri) = null
        override fun insert(uri: android.net.Uri, values: android.content.ContentValues?) = null
        override fun delete(uri: android.net.Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: android.net.Uri, values: android.content.ContentValues?,
                            selection: String?, args: Array<out String>?) = 0
        override fun query(uri: android.net.Uri, projection: Array<out String>?, selection: String?,
                           args: Array<out String>?, order: String?): android.database.Cursor? {
            if (uri != android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI || projection == null) return null
            val cursor = android.database.MatrixCursor(projection)
            val titles = listOf("Огни на воде", "Невесомость", "Между нами", "Шум дождя", "Останься",
                "Тихая бухта", "Закат", "Ветер", "В белом городе", "Причал", "Не спи", "Там, где растут сосны")
            val artists = listOf("Вера Север", "Линии", "Илья Март", "Смена", "Свет маяка", "Кварц")
            val albums = listOf("Отражения", "Воздух", "Наши города", "Пятый сезон", "Эхо", "Январь")
            for ((i, title) in titles.withIndex()) {
                val j = i % albums.size
                val data = mapOf("_id" to i + 1, "title" to title, "artist" to artists[j],
                    "duration" to 225000, "album_id" to j + 1, "album" to albums[j], "_size" to 5400000,
                    "year" to 2025, "date_added" to 800 - i, "date_modified" to 900 - i,
                    "track" to i + 1, "_data" to "/Music/" + title + ".mp3", "genre" to "Pop")
                cursor.addRow(projection.map { data[it] })
            }
            return cursor
        }
    }

    @Test fun standardPagesAndPlayback() {
        val a = Robolectric.buildActivity(LibraryActivity::class.java)
        val screen = a.get()
        val app = screen.application
        // Robolectric can recycle the Kotlin singleton across distinct Application instances.
        org.robolectric.util.ReflectionHelpers.setStaticField(PlayerEngine::class.java, "appContext", app)
        ThemeManager.prefs(app).edit().putBoolean("auto_metadata", false).apply()
        ThemeManager.setActive(app, StandardDesign.LIGHT)
        AppearanceSettings.setReduceMotion(app, true)
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_MEDIA_AUDIO,
            android.Manifest.permission.POST_NOTIFICATIONS)
        Robolectric.buildContentProvider(MusicProvider::class.java).create("media")
        val item = "content://media/external/audio/media/1"
        MetadataStore.init(app)
        MetadataStore.put(item, TrackMeta(title = "Огни на воде", artist = "Вера Север", album = "Отражения"), false)
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
            org.robolectric.shadows.util.DataSource.toDataSource(item),
            org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(225000, 0)
        )
        a.setup()
        fun view(id: Int) = screen.findViewById<View>(id)
        fun tap(id: Int) { assertTrue(view(id).performClick()) }
        fun field() = screen.findViewById<android.widget.EditText>(R.id.searchField)
        val grid = screen.findViewById<android.widget.GridView>(R.id.trackList)
        try {
            assertTrue(view(R.id.navHome).isSelected)
            assertTrue(view(R.id.homePage).isShown)
            val home = view(R.id.homeRows) as android.widget.LinearLayout
            val strip = home.getChildAt(1) as android.widget.HorizontalScrollView
            (strip.getChildAt(0) as android.widget.LinearLayout).getChildAt(0).performClick()
            assertTrue(PlayerEngine.title, PlayerEngine.isPrepared)
            assertEquals(item, PlayerEngine.currentUri())
            PlayerEngine.seekTo(93000)
            PlayerEngine.pause()
            assertTrue(view(R.id.nowPlayingBar).isShown)
            assertEquals("Вера Север", screen.findViewById<TextView>(R.id.nowPlayingArtist).text.toString())
            capture(screen, "home-light")
            tap(R.id.navLibrary)
            tap(R.id.tabAlbums)
            assertTrue(view(R.id.albumGrid).isShown)
            capture(screen, "albums-light")
            val albums = screen.findViewById<android.widget.GridView>(R.id.albumGrid)
            assertTrue(albums.performItemClick(albums.getChildAt(0), 0, albums.getItemIdAtPosition(0)))
            val intent = shadowOf(screen).nextStartedActivity
            assertEquals("album", intent.getStringExtra("type"))
            a.pause()
            val section = Robolectric.buildActivity(SectionActivity::class.java, intent).setup()
            assertTrue(section.get().findViewById<View>(R.id.sectionArtwork).isShown)
            assertTrue(section.get().findViewById<View>(R.id.nowPlayingArtist).isShown)
            capture(section.get(), "section-light")
            section.pause().stop().destroy()
            a.resume()
            tap(R.id.navSearch)
            field().setText("отражения")
            assertEquals(2, grid.count)
            capture(screen, "search-light")
            field().setText("совпадений нет")
            assertTrue(view(R.id.emptyText).isShown)
            tap(R.id.clearSearch)
            assertEquals(12, grid.count)
            tap(R.id.navLibrary)
            assertTrue(view(R.id.tabAlbums).isSelected)
            tap(R.id.tabTracks)
            capture(screen, "library-light")
            tap(R.id.navFav)
            assertTrue(view(R.id.emptyText).isShown)
            a.pause()
            val player = Robolectric.buildActivity(MainActivity::class.java).setup()
            val full = player.get()
            full.findViewById<View>(R.id.btnHeart).performClick()
            assertTrue(PlayerEngine.isFavorite())
            assertTrue(ThemeManager.prefs(screen).getBoolean("fav_$item", false))
            shadowOf(Looper.getMainLooper()).idleFor(1800, java.util.concurrent.TimeUnit.MILLISECONDS)
            assertEquals("Сейчас играет", full.findViewById<TextView>(R.id.headerText).text.toString())
            capture(full, "player-light")
            ThemeManager.setActive(app, StandardDesign.DARK)
            player.pause().resume()
            capture(full, "player-dark")
            player.pause().stop().destroy()
            val queue = Robolectric.buildActivity(QueueActivity::class.java).setup()
            capture(queue.get(), "queue-dark")
            queue.pause().stop().destroy()
            a.resume()
            assertEquals(1, grid.count)
            ThemeManager.prefs(screen).edit().remove("fav_$item").apply()
            a.pause().resume()
            assertTrue(view(R.id.emptyText).isShown)
            tap(R.id.navLibrary)
            capture(screen, "library-dark")
            tap(R.id.navHome)
            capture(screen, "home-dark")
            a.pause()
            val studio = Robolectric.buildActivity(ThemeSettingsActivity::class.java).setup()
            capture(studio.get(), "studio-dark")
            studio.pause().stop().destroy()
            val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            capture(settings.get(), "settings-dark")
            settings.pause().stop().destroy()
            a.resume()
        } finally {
            PlayerEngine.stop()
            a.pause().stop().destroy()
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-night-xhdpi")
    fun standardSystemPaletteAndSmallPlayer() {
        val a = Robolectric.buildActivity(MainActivity::class.java)
        val screen = a.get()
        val dark = checkNotNull(StandardDesign.byId(screen, StandardDesign.DARK))
        assertEquals(dark.background, ThemeManager.current(screen).background)
        AppearanceSettings.setReduceMotion(screen, true)
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        a.setup()
        val root = screen.findViewById<android.view.ViewGroup>(android.R.id.content)
        screen.findViewById<TextView>(R.id.trackName).text = "Очень длинное название композиции из нескольких частей"
        screen.findViewById<TextView>(R.id.artistText).text = "Первый исполнитель и второй исполнитель"
        val frame = render(root, 640, 1160)
        val dir = File("build/studio").apply { mkdirs() }
        File(dir, "small-dark.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        frame.recycle()
        for (id in listOf(R.id.btnPrev, R.id.btnNext, R.id.btnHeart, R.id.btnPlay, R.id.btnRepeat, R.id.btnStop)) {
            val view = screen.findViewById<View>(id)
            val rect = android.graphics.Rect(0, 0, view.width, view.height)
            root.offsetDescendantRectToMyCoords(view, rect)
            assertTrue(screen.resources.getResourceEntryName(id) + " " + rect,
                rect.left >= 0 && rect.right <= root.width && rect.bottom <= root.height && rect.width() >= 90)
        }
        ThemeManager.setActive(screen, "lofi")
        a.pause().resume()
        render(root, 640, 1160).recycle()
        assertTrue(screen.findViewById<View>(R.id.btnHeart).isShown)
        a.pause().stop().destroy()
    }

    private val themeIds = ThemeCatalog.presets.map { it.id }

    @Test fun gesturesHaveDistinctMotionWithoutTheSceneOrTheKey() {
        val blank=Bitmap.createBitmap(264,264,Bitmap.Config.ARGB_8888)
        val gestures=mutableMapOf<String,Bitmap>()
        for(t in ThemeCatalog.presets) {
            fun frame(phase:Float, intensity:Int=100): Bitmap {
                val bmp=Bitmap.createBitmap(blank.width,blank.height,Bitmap.Config.ARGB_8888)
                val canvas=Canvas(bmp)
                canvas.translate(132f,132f)
                KeyResponse(t.copy(motionIntensity=intensity,accent=0xffdddddd.toInt(),
                    accentSecondary=0xffbbbbbb.toInt()),0,50f).apply { progress=phase }.paintFrame(canvas)
                return bmp
            }
            val first=frame(.31f)
            val second=frame(.71f)
            val muted=frame(.31f,0)
            assertFalse(t.id,first.sameAs(blank))
            assertFalse(t.id,second.sameAs(blank))
            assertFalse(t.id,first.sameAs(second))
            assertTrue(t.id,muted.sameAs(blank))
            for ((id,earlier) in gestures) assertFalse(id+" / "+t.id,earlier.sameAs(first))
            gestures[t.id]=first
            second.recycle()
            muted.recycle()
        }
        assertEquals(54,gestures.size)
        gestures.values.forEach { it.recycle() }
        blank.recycle()
    }

    @Test fun luxuryLightIsConfinedToTheIconAndMovesOnSmallKeys() {
        val context=org.robolectric.RuntimeEnvironment.getApplication()
        for(t in ThemeCatalog.presets.filter { it.id in setOf("p01","p02","p03","p04","p05") }) {
            for(icon in listOf(R.drawable.heart_filled,R.drawable.ic_next,R.drawable.ic_play)) {
                val base=Bitmap.createBitmap(72,72,Bitmap.Config.ARGB_8888)
                KeyArt.draw(Canvas(base),context,t,icon,36f,36f,72f)
                val bmp=base.copy(Bitmap.Config.ARGB_8888,true)
                val canvas=Canvas(bmp)
                canvas.translate(36f,36f)
                canvas.scale(.72f,.72f)
                val effect=KeyResponse(t,0,36f)
                assertTrue(t.id,effect.hasFinishLight)
                effect.progress=.47f
                effect.surface(canvas)
                assertFalse(t.id+" / "+icon,base.sameAs(bmp))
                for(y in 0..71) for(x in 0..71) if(base.getPixel(x,y)==0) assertEquals(t.id,0,bmp.getPixel(x,y))
                base.recycle()
                bmp.recycle()
            }
        }
    }

    @Test fun secondaryMaterialGlyphsStayDistinctAndUnboxed() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val side = 116
        fun key(t: AppTheme, icon: Int, selected: Boolean = false): Bitmap =
            Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888).also {
                KeyArt.draw(Canvas(it),app,t,icon,58f,58f,side.toFloat(),selected)
            }
        fun silhouette(bitmap: Bitmap): BooleanArray {
            val pixels = IntArray(side*side)
            bitmap.getPixels(pixels,0,side,0,0,side,side)
            return BooleanArray(pixels.size) { pixels[it] ushr 24 >= 128 }
        }
        fun assertUnboxed(id: String, bitmap: Bitmap) {
            val pixels = IntArray(side*side)
            bitmap.getPixels(pixels,0,side,0,0,side,side)
            val opaque = pixels.count { it ushr 24 >= 245 }
            assertTrue(id,opaque > 40 && opaque < side*side*.38f)
            assertEquals(id,0,bitmap.getPixel(7,7) ushr 24)
            assertEquals(id,0,bitmap.getPixel(side-8,side-8) ushr 24)
        }
        // Six finishes, deliberately identical world palette. Differences must
        // survive without merely recolouring the same next/previous character.
        val nextShapes = mutableListOf<BooleanArray>()
        for (id in listOf("p01","p13","p06","p26","p47","p49")) {
            val preset = requireNotNull(ThemeCatalog.byId(id))
            val t = preset.copy(background=0xff12151b.toInt(),backgroundEnd=0xff12151b.toInt(),
                surface=0xff242832.toInt(),textPrimary=0xfff1f1f1.toInt(),textSecondary=0xffc7c7c7.toInt(),
                accent=0xff7ac4e8.toInt(),accentSecondary=0xffd5a5a9.toInt(),
                buttonBg=0xff343b48.toInt(),buttonIcon=0xfff1f1f1.toInt())
            val next = key(t,R.drawable.ic_next)
            val prev = key(t,R.drawable.ic_prev)
            // The product now deliberately asks for related *mounted* transport
            // siblings. Keep the unboxed invariant for utilities, not Prev/Next.
            // Their shared body may have the same silhouette; action pixels differ.
            assertFalse("$id previous/next",next.sameAs(prev))
            assertTrue("$id visible next",silhouette(next).any { it })
            assertTrue("$id visible previous",silhouette(prev).any { it })
            val nextMask = silhouette(next)
            assertTrue("$id material silhouette",nextShapes.none { it.contentEquals(nextMask) })
            nextShapes.add(nextMask)
            next.recycle(); prev.recycle()

            val utility = listOf(R.drawable.ic_shuffle,R.drawable.ic_repeat,
                R.drawable.ic_repeat_one,R.drawable.ic_queue,R.drawable.ic_stop).map { icon ->
                key(t,icon).also { assertUnboxed("$id utility/$icon",it) }
            }
            val utilityMasks = utility.map { silhouette(it) }
            for (i in utilityMasks.indices) {
                for (j in 0 until i) {
                    assertFalse("$id canonical action $i/$j",utilityMasks[i].contentEquals(utilityMasks[j]))
                }
            }
            val selected = key(t,R.drawable.ic_repeat,true)
            assertFalse("$id visible active repeat",utility[1].sameAs(selected))
            utility.forEach { it.recycle() }; selected.recycle()
            val empty = key(t,R.drawable.heart_empty)
            val filled = key(t,R.drawable.heart_filled)
            assertEquals(id,0,empty.getPixel(58,58) ushr 24)
            assertTrue(id,(filled.getPixel(58,58) ushr 24)>120)
            assertEquals(id,0,filled.getPixel(7,7) ushr 24)
            empty.recycle(); filled.recycle()
        }
        assertEquals(6,nextShapes.size)
    }

    @Test fun collectionMaterialsAndSignalsRemainIndependent() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val known = ThemeChoices.visualizers.map { it.first }.toSet()
        val shapes = mutableListOf<Bitmap>()
        for (t in ThemeCatalog.presets) {
            assertTrue(t.id,t.visualizer in known)
            val remix = requireNotNull(ThemeJson.fromJson(t.copy(id = "custom_"+t.id, visualizer = "off").toJson()))
            assertTrue(KeyArt.supports(remix))
            assertEquals(t.controlFinish,remix.controlFinish)
            fun key(theme: AppTheme, icon: Int): Bitmap {
                val bmp = Bitmap.createBitmap(116,116,Bitmap.Config.ARGB_8888)
                KeyArt.draw(Canvas(bmp),app,theme,icon,58f,58f,116f)
                return bmp
            }
            val play = key(t,R.drawable.ic_play)
            assertFalse(t.id,shapes.any { play.sameAs(it) })
            shapes.add(play)
            val copy = key(remix,R.drawable.ic_play)
            assertTrue(t.id,play.sameAs(copy))
            copy.recycle()
            val pause = key(t,R.drawable.ic_pause)
            assertFalse(t.id,play.sameAs(pause))
            pause.recycle()
            val inactive = key(t,R.drawable.heart_empty)
            val active = key(t,R.drawable.heart_filled)
            assertEquals(t.id,0,inactive.getPixel(58,58) ushr 24)
            assertTrue(t.id,(active.getPixel(58,58) ushr 24)>120)
            assertEquals(t.id,0,active.getPixel(7,7) ushr 24)
            active.recycle()
            inactive.recycle()
            val pair = listOf("Огни на воде","Тихая бухта").map { title ->
                val bmp = Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888)
                PlaceholderArtDrawable(t,title).apply { setBounds(0,0,128,128) }.draw(Canvas(bmp))
                bmp
            }
            assertFalse(t.id,pair[0].sameAs(pair[1]))
            pair.forEach { it.recycle() }
            if(t.visualizer==AppTheme.VIS_OFF) continue
            val sample = VisualizerView(app)
            sample.setTheme(t)
            sample.setMode(t.visualizer)
            sample.setPreviewSample(.2f)
            val first = render(sample,360,if(linearVis(t.visualizer)) 100 else 360)
            sample.setPreviewSample(.9f)
            val second = render(sample,360,first.height)
            assertFalse(t.id,first.sameAs(second))
            first.recycle()
            second.recycle()
        }
        assertEquals(themeIds.size,shapes.size)
        shapes.forEach { it.recycle() }
        val pointer = CollectionSignal()
        assertEquals(0f,pointer.needle(0,0f,100L,false),.0001f)
        val attack = pointer.needle(0,1f,133L,false)
        val release = pointer.needle(0,0f,166L,false)
        assertTrue(attack in 0.1f..0.9f && release>0 && release<attack)
        assertEquals(0f,pointer.needle(1,0f,166L,false),.0001f)
        assertEquals(.5f,pointer.needle(0,.5f,199L,true),.0001f)
        pointer.clear()
        assertEquals(0f,pointer.needle(0,0f,200L,false),.0001f)
    }

    @Test fun collectionLibraryMiniAndActions() {
        val a = Robolectric.buildActivity(LibraryActivity::class.java)
        val screen = a.get()
        val app = screen.application
        org.robolectric.util.ReflectionHelpers.setStaticField(PlayerEngine::class.java, "appContext", app)
        ThemeManager.prefs(app).edit().putBoolean("auto_metadata", false).apply()
        ThemeManager.setActive(app, "lofi")
        AppearanceSettings.setReduceMotion(app, true)
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_MEDIA_AUDIO,
            android.Manifest.permission.POST_NOTIFICATIONS)
        Robolectric.buildContentProvider(MusicProvider::class.java).create("media")
        val item = "content://media/external/audio/media/1"
        MetadataStore.init(app)
        MetadataStore.put(item, TrackMeta(title = "Огни на воде", artist = "Вера Север", album = "Отражения"), false)
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
            org.robolectric.shadows.util.DataSource.toDataSource(item),
            org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(225000, 0)
        )
        a.setup()
        try {
            screen.findViewById<View>(R.id.navHome).performClick()
            val home = screen.findViewById<android.widget.LinearLayout>(R.id.homeRows)
            val strip = home.getChildAt(1) as android.widget.HorizontalScrollView
            (strip.getChildAt(0) as android.widget.LinearLayout).getChildAt(0).performClick()
            assertTrue(PlayerEngine.isPrepared)
            PlayerEngine.seekTo(93000)
            PlayerEngine.pause()
            screen.findViewById<View>(R.id.navLibrary).performClick()
            for (id in themeIds) {
                ThemeManager.setActive(app,id)
                a.pause().resume()
                val t = ThemeManager.library(screen)
                val play = screen.findViewById<PlayerButton>(R.id.barPlay)
                assertEquals(id,t.id)
                assertEquals(id,t.controlFinish,play.finish?.controlFinish)
                assertTrue(id, play.isShown && play.hasOnClickListeners())
                capture(screen, "list-"+id)
                if (id=="p02") {
                    val gallery = screen.findViewById<android.widget.GridView>(R.id.trackList)
                    val caption = (0 until gallery.childCount).map { gallery.getChildAt(it) }
                        .first { it.findViewById<TextView>(R.id.text1).text.toString()=="Невесомость" }
                    val name = caption.findViewById<TextView>(R.id.text1)
                    val artist = caption.findViewById<TextView>(R.id.text2)
                    assertEquals(1,name.lineCount)
                    assertEquals(0,name.layout.getEllipsisCount(0))
                    assertTrue(artist.isShown && artist.text.isNotBlank())
                }
                assertEquals(item, PlayerEngine.currentUri())
                KeyResponse.play(play,t)
                assertNull(play.getTag(R.id.keyResponse))
            }
            ThemeManager.setActive(app,"p05")
            a.pause().resume()
            // Keep a visible song through a list → gallery → list transition after scrolling.
            val grid = screen.findViewById<android.widget.GridView>(R.id.trackList)
            val root = screen.findViewById<View>(android.R.id.content)
            grid.setSelection(6)
            render(root,780,1570).recycle()
            val first = (grid.firstVisiblePosition..grid.lastVisiblePosition)
                .first { grid.adapter.getItemViewType(it)==1 }
            val key = grid.adapter.getItemId(first)
            ThemeManager.setActive(app,"p02")
            a.pause().resume()
            render(root,780,1570).recycle()
            assertTrue((grid.firstVisiblePosition..grid.lastVisiblePosition).any { grid.adapter.getItemId(it)==key })
            ThemeManager.setActive(app,"p05")
            a.pause().resume()
            render(root,780,1570).recycle()
            a.pause()
            val full = Robolectric.buildActivity(MainActivity::class.java).setup()
            val player = full.get()
            val heart = player.findViewById<PlayerButton>(R.id.btnHeart)
            heart.performClick()
            for (id in themeIds) {
                ThemeManager.setActive(app,id)
                full.pause().resume()
                assertTrue(id,PlayerEngine.isFavorite())
                assertEquals(id,"Убрать из избранного",heart.contentDescription)
                assertEquals(id,heart.finish?.id)
                assertEquals(item,PlayerEngine.currentUri())
                assertEquals(93000,PlayerEngine.position())
                capture(player,"favorite-"+id)
            }
            heart.performClick()
            assertFalse(PlayerEngine.isFavorite())
            full.pause().stop().destroy()
            a.resume()
            AppearanceSettings.setReduceMotion(app,false)
            val play = screen.findViewById<PlayerButton>(R.id.barPlay)
            val t = ThemeManager.library(screen)
            KeyResponse.play(play, t.copy(motionIntensity=0))
            assertNull(play.getTag(R.id.keyResponse))
            KeyResponse.play(play,t)
            KeyResponse.play(play,t)
            shadowOf(Looper.getMainLooper()).idleFor(2,java.util.concurrent.TimeUnit.SECONDS)
            assertNull(play.getTag(R.id.keyResponse))
            ThemeManager.setActive(app,StandardDesign.LIGHT)
            a.pause().resume()
            assertNull(play.finish)
            assertEquals(item,PlayerEngine.currentUri())
        } finally {
            PlayerEngine.stop()
            a.pause().stop().destroy()
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun collectionSmallPlayer() {
        val a = Robolectric.buildActivity(MainActivity::class.java)
        val screen = a.get()
        AppearanceSettings.setReduceMotion(screen,true)
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val problems = mutableListOf<String>()
        for ((i,id) in themeIds.withIndex()) {
            ThemeManager.setActive(screen,id)
            if(i==0) a.setup() else a.pause().resume()
            val root = screen.findViewById<android.view.ViewGroup>(android.R.id.content)
            screen.findViewById<TextView>(R.id.trackName).text = "Горизонт за последним поворотом"
            render(root,640,1160).recycle()
            SceneArt.request(screen,ThemeManager.current(screen),89,177) {}.get(15,java.util.concurrent.TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            screen.findViewById<ArtworkView>(R.id.coverImage).setCover(null,"Горизонт за последним поворотом")
            val image = render(root,640,1160)
            val dir = File("build/studio/small").apply { mkdirs() }
            File(dir,id+".png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
            image.recycle()
            for (vId in listOf(R.id.btnPrev,R.id.btnPlay,R.id.btnNext,R.id.btnStop,R.id.btnHeart,
                    R.id.btnShuffle,R.id.btnRepeat,R.id.btnQueue)) {
                val v = screen.findViewById<PlayerButton>(vId)
                val box = android.graphics.Rect(0,0,v.width,v.height)
                root.offsetDescendantRectToMyCoords(v,box)
                assertEquals(id,id,v.finish?.id)
                val fits = v.hasOnClickListeners() && box.width() >= 64 && box.height() >= 64 &&
                        box.left >= 0 && box.right <= root.width && box.top>=0 && box.bottom<=root.height
                if (!fits) problems += id+" "+screen.resources.getResourceEntryName(vId)+" "+box
            }
        }
        a.pause().stop().destroy()
        assertTrue(problems.joinToString(),problems.isEmpty())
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
            title.text = "Огни на воде"
            screen.findViewById<ArtworkView>(R.id.coverImage).setCover(null,title.text.toString())
            screen.findViewById<TextView>(R.id.artistText).text = "Вера Север"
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
            run {
                val play = screen.findViewById<PlayerButton>(R.id.btnPlay)
                assertEquals(t.id,play.finish?.id)
                val box = android.graphics.Rect(0,0,play.width,play.height)
                (root as android.view.ViewGroup).offsetDescendantRectToMyCoords(play,box)
                // Freeze the same foreground pass at 40% for a reproducible still, without a timer.
                val effect=KeyResponse(t,0,minOf(box.width(),box.height())*.5f).apply { progress=.40f }
                play.setTag(R.id.keyResponse,effect)
                val canvas=Canvas(frame)
                frame.eraseColor(0)
                root.draw(canvas)
                play.setTag(R.id.keyResponse,null)
                canvas.translate(box.exactCenterX(),box.exactCenterY())
                effect.paintFrame(canvas)
                File(outDir,"touch-"+t.id+".png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG,100,it) }
            }
            frame.recycle()
            val preview = ThemePreviewView(screen)
            preview.setTheme(t)
            preview.setSeedText(title.text.toString())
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
