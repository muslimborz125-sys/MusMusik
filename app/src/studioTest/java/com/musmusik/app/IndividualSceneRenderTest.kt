package com.musmusik.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34], application=Application::class)
class IndividualSceneRenderTest {
    private fun pixels(w:Int,h:Int,paint:(Canvas)->Unit):IntArray {
        val out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        paint(Canvas(out))
        val data=IntArray(w*h)
        out.getPixels(data,0,w,0,0,w,h)
        out.recycle()
        return data
    }

    @Test fun localSceneryIsDistinctAndZeroIntensityDisablesIt() {
        val ids=listOf("p01","p11","p12","p15","p16","p17","p19","p32","p34","p35","p49","coast")
        val painter=Atmosphere()
        val seen=mutableSetOf<Int>()
        for(id in ids) {
            val t=ThemeCatalog.byId(id)!!
            val kind=Atmosphere.kind(t)
            assertFalse(id,kind.isEmpty())
            val before=pixels(400,800) { painter.draw(it,t,kind,3200L) }
            val after=pixels(400,800) { painter.draw(it,t,kind,8100L) }
            assertTrue(id,before.any { it ushr 24 !=0 })
            assertFalse(id,before.contentEquals(after))
            assertTrue(id,seen.add(before.contentHashCode()))
            val quiet=pixels(400,800) { painter.draw(it,t.copy(motionIntensity=0),kind,8100L) }
            assertTrue(id,quiet.all { it ushr 24==0 })
        }
        val mixed=ThemeCatalog.byId("p12")!!.copy(id="custom_ocean",decoration="petals")
        assertEquals("petals",Atmosphere.kind(mixed))
        assertEquals("",Atmosphere.kind(mixed.copy(imageUri="content://example/1")))
    }

    @Test fun alternateSeekComponentsMoveWithTheActualFraction() {
        val keys=listOf("gothic_rail","cad_measure","fiber_line","violet_drop","dream_cloud","bookmark")
        val painter=ArtTrack()
        val t=ThemeCatalog.byId("p01")!!
        val seen=mutableSetOf<Int>()
        for(key in keys) {
            val early=pixels(360,58) { painter.draw(it,key,t,360f,58f,1f,.19f,0f,false,false) }
            val late=pixels(360,58) { painter.draw(it,key,t,360f,58f,1f,.78f,0f,false,false) }
            assertTrue(key,seen.add(early.contentHashCode()))
            assertFalse(key,early.contentEquals(late))
        }
    }

    @Test fun signalPatternsRespondToChangedBands() {
        val modes=listOf("fan_rays","champagne_bubbles","impasto","watercolour","drafting",
            "book_pages","rain_glass","tape_levels","ridge")
        val painter=IndividualSignal()
        val weak=FloatArray(64){.09f}
        val strong=FloatArray(64){if(it%4==0).85f else .31f}
        val wave=FloatArray(64){kotlin.math.sin(it*.54f)}
        val seen=mutableSetOf<Int>()
        for(mode in modes) {
            val one=pixels(360,100){ assertTrue(painter.draw(it,mode,360f,100f,weak,wave,0xffdbac5e.toInt(),0xff68bacf.toInt())) }
            val two=pixels(360,100){ assertTrue(painter.draw(it,mode,360f,100f,strong,wave,0xffdbac5e.toInt(),0xff68bacf.toInt())) }
            assertTrue(mode,seen.add(two.contentHashCode()))
            assertFalse(mode,one.contentEquals(two))
        }
    }
}
