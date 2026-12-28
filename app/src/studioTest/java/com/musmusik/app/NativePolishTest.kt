package com.musmusik.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-port-xhdpi")
class NativePolishTest {
    private fun jacket(index: Int): Bitmap? {
        if (index == 5) return null
        val image = Bitmap.createBitmap(if (index == 1) 600 else 400, if (index == 2) 600 else 400, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(listOf(0xff171629,0xffffd331,0xff086561,0xffffffff,0xfffc4163)[index].toInt())
        p.color = if (index % 2 == 0) Color.WHITE else Color.BLACK
        c.drawCircle(c.width*.46f,c.height*.45f,115f,p)
        p.textSize = 44f
        c.drawText("VOL. 0$index",c.width/2f-80f,c.height*.9f,p)
        return image
    }

    @Test fun narrowSceneLabelsAndTransport() {
        for (scale in listOf(1f, 1.3f, 1.5f)) {
            RuntimeEnvironment.setFontScale(scale)
            val a = Robolectric.buildActivity(MainActivity::class.java)
            val screen = a.get()
            shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
            val dir = File("build/studio/labels").apply { mkdirs() }
            val ids = listOf("p04","p13","p15","p24","p42","p47")
            for ((i,id) in ids.withIndex()) {
                ThemeManager.setActive(screen,id)
                if (i==0) a.setup() else a.pause().resume()
                assertEquals(scale,screen.resources.configuration.fontScale,.01f)
                val root = screen.findViewById<ViewGroup>(android.R.id.content)
                val title = screen.findViewById<TextView>(R.id.trackName)
                val artist = screen.findViewById<TextView>(R.id.artistText)
                title.text = "Огни у последней станции · Across the Water — Extended Edition 🎧"
                artist.text = "Александра Лесная & Northern Ensemble"
                val cover = screen.findViewById<ArtworkView>(R.id.coverImage)
                cover.setCover(jacket((i+(scale*10).toInt())%6),title.text.toString())
                fun place() {
                    root.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1320,View.MeasureSpec.EXACTLY))
                    root.layout(0,0,720,1320)
                }
                place()
                val image = Bitmap.createBitmap(720,1320,Bitmap.Config.ARGB_8888)
                root.draw(Canvas(image))
                SceneArt.request(screen,ThemeManager.current(screen),89,177) {}.get(15,TimeUnit.SECONDS)
                shadowOf(Looper.getMainLooper()).idle()
                place()
                root.draw(Canvas(image))
                File(dir,"$id-$scale.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                image.recycle()
                fun box(v: View) = Rect(0,0,v.width,v.height).also { root.offsetDescendantRectToMyCoords(v,it) }
                assertTrue("$id $scale",title.lineCount == 2 && artist.lineCount in 1..2)
                assertFalse(Rect.intersects(box(cover), box(title)))
                assertTrue(box(title).bottom <= box(artist).top)
                val buttons = listOf(R.id.btnPrev,R.id.btnPlay,R.id.btnNext,R.id.btnStop,R.id.btnHeart,
                    R.id.btnShuffle,R.id.btnRepeat,R.id.btnQueue).map { box(screen.findViewById(it)) }
                for ((j,b) in buttons.withIndex()) {
                    assertTrue("$id $scale $b",b.width() >= 96 && b.height() >= 96 && b.left >= 0 && b.right <= 720 && b.bottom <= root.height)
                    assertTrue(buttons.take(j).none { Rect.intersects(it,b) })
                }
                val group = title.parent as View
                group.performClick()
                place()
                assertTrue("$id $scale ${title.text} ${title.lineCount}",title.lineCount > 2)
                group.performClick()
                val header = screen.findViewById<TextView>(R.id.headerText)
                val label = header.text
                repeat(3) { screen.findViewById<View>(R.id.btnRepeat).performClick() }
                assertEquals(label,header.text)
            }
            a.pause().stop().destroy()
        }
    }

    @Test fun responseToMidrangeGainAndSilence() {
        val engine = AudioVisualizerEngine
        val frame = ByteArray(1024)
        fun midrange(strength: Int): Float {
            engine.release()
            for (bin in 10..42) frame[bin * 2] = strength.toByte()
            repeat(8) { engine.processFft(frame, 48_000_000) }
            assertTrue(engine.mid > engine.bass && engine.mid > engine.treble)
            return engine.mid
        }
        val quiet = midrange(12)
        val loud = midrange(60)
        assertTrue(loud > quiet * 2)
        frame.fill(0)
        repeat(72) { engine.processFft(frame, 48_000_000) }
        assertTrue(engine.mid < .001f)
        engine.release()
    }
}
