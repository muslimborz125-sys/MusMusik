package com.musmusik.app

import org.junit.Assert.*
import org.junit.Test

class AtelierTest {
    private fun preset(id: String) = requireNotNull(ThemeCatalog.byId(id))

    @Test fun allMaterialsAreSelectableAndPortable() {
        val catalog = ThemeCatalog.presets
        assertEquals(54,catalog.map { it.controlFinish }.distinct().size)
        for (t in catalog) {
            assertTrue(t.name,Atelier.custom(t.controlFinish))
            assertTrue(t.name,ThemeChoices.finishes.any { it.first==t.controlFinish })
            val copy = t.copy(id="custom_14",custom=true,category=ThemeCatalog.CUSTOM_CATEGORY)
            assertEquals(copy,ThemeManager.importTheme(ThemeManager.exportTheme(copy)))
        }
    }

    @Test fun overridesDoNotDependOnThePresetId() {
        val mix=ThemeManager.applyOverrides(preset("p01"),mapOf(
            "progressStyle" to "sail", "controlFinish" to "malachite",
            "visualizer" to "flames", "coverStyle" to "lancet"))
        val restored=ThemeJson.fromJson(mix.copy(id="custom_55").toJson())!!
        assertEquals(preset("coast").progressStyle,restored.progressStyle)
        assertEquals(preset("p04").controlFinish,restored.controlFinish)
        assertEquals(preset("p49").visualizer,restored.visualizer)
        assertEquals(preset("p27").coverStyle,restored.coverStyle)
        assertEquals("lava",preset("p49").progressStyle)
        assertEquals("tape_deck",preset("p30").coverStyle)
        assertEquals("vinyl",preset("p28").coverStyle)
        assertTrue(preset("p17").hasDial)
        assertFalse(restored.hasDial)
    }

    @Test fun preserveTheSubjectOfTheScene() {
        val mono = preset("p07")
        assertEquals(1,ThemeCatalog.presets.count { it.name=="Monochrome" })
        assertEquals("silver_lines",mono.backgroundStyle)
        for (id in listOf("p36","p07","p22")) {
            val t=preset(id)
            assertEquals(StudioCollection.SCENE,t.playerLayout)
            assertTrue(t.backgroundStyle in rightAlignedScenes)
            val width = coverPixels(t,360f,760f,1f)
            if (id=="p07") assertTrue(width in 91..105) else assertTrue(width <= 90)
        }
        assertEquals("Gothic Cathedral",preset("p27").name)
        assertNotEquals(preset("p25").backgroundStyle,preset("p27").backgroundStyle)
        assertEquals("print",preset("p45").coverStyle)
        assertTrue(ThemeChoices.playerLayouts.any { it.first == StudioCollection.IMMERSIVE })
    }

    @Test fun pressPhysicsPreservesHitboxAndVariesByMaterial() {
        val profiles = ThemeCatalog.presets.map { Atelier.pressScale(it.controlFinish) }
        assertTrue(profiles.distinct().size >= 8)
        profiles.forEach { (x, y) ->
            assertTrue(x in .85f..1f)
            assertTrue(y in .85f..1f)
        }
        assertNotEquals(Atelier.pressScale("velvet"), Atelier.pressScale("lathe"))
        assertNotEquals(Atelier.pressScale("malachite"), Atelier.pressScale("deco"))
    }

    @Test fun materialFeedbackIsShortAndBounded() {
        val samples=(1..4).map { TouchFeedback.transient(it,false) }
        assertEquals(4,samples.map { it.contentHashCode() }.distinct().size)
        samples.forEach {
            assertTrue(it.size <= 2400)
            assertEquals(0,it.first().toInt())
            assertEquals(0,it.last().toInt())
            assertTrue(it.any { value -> value.toInt()!=0 })
            assertTrue(it.all { value -> value.toInt() in -24000..24000 })
        }
    }

    @Test fun familiesMatchTheirIndependentComponents() {
        val samples = mutableSetOf<Int>()
        for (t in ThemeCatalog.presets) {
            assertEquals(t.name, AppTheme.ALIGN_CENTER, t.controlsAlign)
            assertTrue(t.name, ThemeChoices.progressStyles.any { it.first == t.progressStyle })
            val f = requireNotNull(Atelier.profile(t.controlFinish))
            for (strong in listOf(false, true)) {
                val pcm = f.voice.pcm(f.hz, strong)
                assertTrue(t.name, samples.add(pcm.contentHashCode()))
                assertTrue(t.name, pcm.size <= 2400 && pcm.maxOf { kotlin.math.abs(it.toInt()) } in 100..21000)
                assertEquals(0, pcm.first().toInt())
                assertEquals(0, pcm.last().toInt())
            }
            assertEquals(AppTheme.ALIGN_END, ThemeManager.applyOverrides(t,
                mapOf("controlsAlign" to AppTheme.ALIGN_END)).controlsAlign)
        }
    }
}
