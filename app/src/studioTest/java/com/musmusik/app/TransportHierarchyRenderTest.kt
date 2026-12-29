package com.musmusik.app

import android.app.Application
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Verify the shared dimensions at the activity entry point, not just the math. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-port-xhdpi")
class TransportHierarchyRenderTest {
    private fun testRows(width: Int, height: Int) {
        RuntimeEnvironment.setFontScale(1.3f)
        val a = Robolectric.buildActivity(MainActivity::class.java)
        val screen = a.get()
        shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        try {
            for ((i,id) in listOf("p01","p13","p40","p30","p47","p49").withIndex()) {
                ThemeManager.setActive(screen,id)
                if(i==0) a.setup() else a.pause().resume()
                val root = screen.findViewById<ViewGroup>(android.R.id.content)
                root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
                root.layout(0,0,width,height)
                fun box(id: Int) = screen.findViewById<View>(id).let { view ->
                    assertTrue(view.hasOnClickListeners())
                    Rect(0,0,view.width,view.height).also { root.offsetDescendantRectToMyCoords(view,it) }
                }
                val all = listOf(R.id.btnShuffle,R.id.btnPrev,R.id.btnPlay,R.id.btnNext,R.id.btnRepeat)
                    .map { box(it) }
                val (shuffle,prev,play,next,repeat) = all
                assertTrue(id, play.width()>prev.width() && prev.width()>shuffle.width())
                assertEquals(id,prev.width(),next.width())
                assertEquals(id,shuffle.width(),repeat.width())
                for((j,b) in all.withIndex()) {
                    assertTrue("$id $b",b.left>=0 && b.right<=width && b.height()>=96)
                    assertTrue("$id $b",all.take(j).none{Rect.intersects(it,b)})
                }
                assertEquals(id,width/2f, play.exactCenterX(),1f)
                assertEquals(id,play.exactCenterX()-prev.exactCenterX(),next.exactCenterX()-play.exactCenterX(),1f)
                val heart=screen.findViewById<View>(R.id.btnHeart)
                val timer = (heart.parent as ViewGroup).let { row ->
                    (0 until row.childCount).map { row.getChildAt(it) }.filterIsInstance<TextView>()
                        .first { it.text.toString().startsWith("Таймер") }
                }
                assertTrue(id,timer.hasOnClickListeners())
                assertTrue(id,timer.height >= 96 && timer.width >= 96)
                assertTrue(id,timer.textSize < play.height()*.6)
            }
        } finally { a.pause().stop().destroy() }
    }

    @Test fun narrowNamedScenes() = testRows(720,1480)

    @Test @Config(qualifiers="w480dp-h960dp-port-xhdpi")
    fun largePhoneNamedScenes() = testRows(960,1800)
}
