package com.musmusik.app

import org.junit.Assert.*
import org.junit.Test

class SceneArtDirectionTest {
    @Test fun eachPresetHasItsOwnSeekAndSelectedSignal() {
        val catalog=ThemeCatalog.presets
        assertEquals(54,catalog.size)
        assertEquals(54,catalog.map { it.progressStyle }.distinct().size)
        val signal=catalog.filter { it.visualizer!=AppTheme.VIS_OFF }
        assertEquals(signal.size,signal.map { it.visualizer }.distinct().size)
        for(t in catalog) {
            assertTrue(t.id, ThemeChoices.progressStyles.any { it.first==t.progressStyle })
            assertTrue(t.id, ThemeChoices.visualizers.any { it.first==t.visualizer })
            assertEquals(t.progressStyle, t.copy(id="custom_scene").progressStyle)
        }
        // Still artwork is a valid, intentional choice for these presets.
        assertEquals(AppTheme.VIS_OFF,ThemeCatalog.byId("p28")!!.visualizer)
        assertEquals(AppTheme.VIS_OFF,ThemeCatalog.byId("p36")!!.visualizer)
    }
}
