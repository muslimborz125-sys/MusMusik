package com.musmusik.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.ColorUtils
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A palette-independent native raster check: uniqueness, familiar action states,
 * real hit targets tested separately by the player's layout suite. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-port-xhdpi")
class CraftedTransportTest {
    private val side=116

    private fun draw(t: AppTheme, icon: Int, size: Float, selected:Boolean=false):Bitmap =
        Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888).also {
            KeyArt.draw(Canvas(it),RuntimeEnvironment.getApplication(),t,icon,
                side/2f,side/2f,size,selected)
        }

    private fun widthOfInk(b:Bitmap):Int {
        var min=side
        var max=-1
        for(y in 0 until side) for(x in 0 until side) {
            if(b.getPixel(x,y) ushr 24 >= 86) {
                min=kotlin.math.min(min,x)
                max=kotlin.math.max(max,x)
            }
        }
        return max-min+1
    }

    @Test fun allFiftyFourUtilityEngravingsSurviveAnIdenticalPalette() {
        val hearts=mutableListOf<Bitmap>()
        val shuffles=mutableListOf<Bitmap>()
        try {
            for(preset in ThemeCatalog.presets) {
                val theme=preset.copy(background=0xff12151b.toInt(),backgroundEnd=0xff12151b.toInt(),
                    surface=0xff242832.toInt(),textPrimary=0xfff1f1f1.toInt(),textSecondary=0xffc7c7c7.toInt(),
                    accent=0xff7ac4e8.toInt(),accentSecondary=0xffd5a5a9.toInt(),
                    buttonBg=0xff343b48.toInt(),buttonIcon=0xfff1f1f1.toInt())
                val heart=draw(theme,R.drawable.heart_filled,116f)
                val shuffle=draw(theme,R.drawable.ic_shuffle,116f)
                assertFalse(theme.id+" heart pigment",hearts.any { heart.sameAs(it) })
                assertFalse(theme.id+" shuffle pigment",shuffles.any { shuffle.sameAs(it) })
                hearts.add(heart)
                shuffles.add(shuffle)
                assertTrue(theme.id+" heart visible",(heart.getPixel(side/2,side/2) ushr 24)>120)
                assertEquals(theme.id+" no all-purpose box",0,shuffle.getPixel(7,7) ushr 24)
                assertTrue(theme.id+" visible shuffle",widthOfInk(shuffle)>30)
                val empty=draw(theme,R.drawable.heart_empty,116f)
                assertEquals(theme.id+" outlined favorite",0,empty.getPixel(side/2,side/2) ushr 24)
                empty.recycle()
                val active=draw(theme,R.drawable.ic_shuffle,116f,true)
                assertFalse(theme.id+" selected feedback",active.sameAs(shuffle)); active.recycle()

                // Paint stops satisfy the same contrast bound in standard and
                // remixed palettes. Textures are clipped inside the actual marks.
                val painter=KeyPainter(Canvas(heart),theme,R.drawable.heart_filled)
                for(color in painter.craftedPalette(intArrayOf(0xfafafa,0x151515),false))
                    assertTrue(theme.id+" contrast",ColorUtils.calculateContrast(color,theme.background)>=4.5)
            }
            assertEquals(54,hearts.size)
            assertEquals(54,shuffles.size)
        } finally {
            hearts.forEach { it.recycle() }
            shuffles.forEach { it.recycle() }
        }
    }

    @Test fun transportHierarchyAndRecognizableSiblingActions() {
        for(theme in ThemeCatalog.presets) {
            // Expected visual sizes after the main player allocates separate
            // view targets (play, skip, utility). Action-relative drawing.
            val main=draw(theme,R.drawable.ic_pause,94f)
            val next=draw(theme,R.drawable.ic_next,68f)
            val prev=draw(theme,R.drawable.ic_prev,68f)
            val utility=draw(theme,R.drawable.heart_filled,48f)
            try {
                assertTrue(theme.id+" pause larger",widthOfInk(main)>widthOfInk(next))
                assertTrue(theme.id+" skip larger",widthOfInk(next)>widthOfInk(utility))
                assertFalse(theme.id+" direction",next.sameAs(prev))
            } finally {
                main.recycle(); next.recycle(); prev.recycle(); utility.recycle()
            }
        }
    }
}
