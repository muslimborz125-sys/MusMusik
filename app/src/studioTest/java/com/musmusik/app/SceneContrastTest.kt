package com.musmusik.app

import android.app.Application
import android.graphics.*
import android.os.Looper
import android.view.*
import android.widget.TextView
import java.io.File
import java.util.concurrent.TimeUnit
import androidx.core.graphics.ColorUtils
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Compare actual opaque ink to the local scene under the same glyph. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34], application=Application::class)
class SceneContrastTest {
    @Test @Config(qualifiers="w360dp-h720dp-port-xhdpi")
    fun narrow() = verify(360,660,listOf(1f,1.3f,1.5f))
    @Test @Config(qualifiers="w480dp-h853dp-port-xhdpi")
    fun regular() = verify(480,791,listOf(1f))
    private fun verify(dp:Int,h:Int,scales:List<Float>) {
        val result=File("build/studio/scene-contrast-$dp.csv")
        result.parentFile?.mkdirs()
        result.writeText("width_dp,fontScale,theme,view,ink_argb,core_pixels,min_ratio,p05,median,below_4.5\n")
        for (scale in scales) {
            RuntimeEnvironment.setFontScale(scale)
            val a=Robolectric.buildActivity(MainActivity::class.java)
            val screen=a.get()
            shadowOf(screen.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
            AppearanceSettings.setReduceMotion(screen,true)
            for ((i,id) in listOf("p04","p13","p15","p24","p42","p47").withIndex()) {
                ThemeManager.setActive(screen,id)
                if(i==0) a.setup() else a.pause().resume()
                val root=screen.findViewById<ViewGroup>(android.R.id.content)
                val labels=listOf(R.id.trackName,R.id.artistText,R.id.timeText,R.id.durationText)
                    .map { screen.findViewById<TextView>(it) }
                labels[0].text="Огни у последней станции · Across the Water — Extended Edition 🎧"
                labels[1].text="Александра Лесная & Northern Ensemble"
                labels[2].text="1:23"
                labels[3].text="4:59"
                val bg=Bitmap.createBitmap(dp*2,h*2,Bitmap.Config.ARGB_8888)
                fun draw() {
                    root.measure(View.MeasureSpec.makeMeasureSpec(dp*2,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h*2,View.MeasureSpec.EXACTLY))
                    root.layout(0,0,dp*2,h*2)
                    root.draw(Canvas(bg))
                }
                draw()
                SceneArt.request(screen,ThemeManager.current(screen),89,177) {}.get(15,TimeUnit.SECONDS)
                shadowOf(Looper.getMainLooper()).idle()
                // Keep both layout and its parent wash alive to sample the real background.
                labels.forEach { it.alpha=0f }
                draw()
                for (v in labels) {
                    v.alpha=1f
                    val field = screen.resources.getResourceEntryName(v.id)
                    val key = "$dp/$scale $id $field"
                    assertTrue(key, v.isShown && v.width > 0 && v.height > 0)
                    val rect=Rect(0,0,v.width,v.height)
                    root.offsetDescendantRectToMyCoords(v,rect)
                    val mask=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888)
                    v.draw(Canvas(mask))
                    val ink = ColorUtils.calculateLuminance(v.currentTextColor)
                    val ratios=ArrayList<Double>()
                    for(x in 0 until v.width) for(j in 0 until v.height) {
                        if(Color.alpha(mask.getPixel(x,j))<200) continue
                        if(x+rect.left !in 0 until bg.width || j+rect.top !in 0 until bg.height) continue
                        val back = ColorUtils.calculateLuminance(bg.getPixel(x+rect.left,j+rect.top))
                        ratios.add((maxOf(back,ink)+.05)/(minOf(back,ink)+.05))
                    }
                    mask.recycle()
                    assertTrue(key, ratios.isNotEmpty())
                    ratios.sort()
                    result.appendText(listOf(dp,scale,id,field,v.currentTextColor.toUInt().toString(16),
                        ratios.size,ratios.first(),ratios[ratios.size/20],ratios[ratios.size/2],ratios.count { it<4.5 }).joinToString(",")+"\n")
                    // Ignore a few outliers at glyph edges, but report every pixel in the CSV.
                    assertTrue("$key p05=${ratios[ratios.size/20]}", ratios[ratios.size/20] >= 4.5)
                }
                bg.recycle()
            }
            a.pause().stop().destroy()
        }
    }
}
