package com.musmusik.app

import org.junit.Assert.*
import org.junit.Test

class TransportGeometryTest {
    @Test fun allThemesAndMixedLayoutsKeepThreePhysicalTiers() {
        val widths = listOf(320, 340, 360, 390, 430, 480, 600)
        val layouts = ThemeChoices.playerLayouts.map { it.first }
        val densities = listOf(AppTheme.DENSITY_COMPACT, AppTheme.DENSITY_COMFORTABLE, AppTheme.DENSITY_SPACIOUS)
        for (theme in ThemeCatalog.presets) {
            assertEquals(theme.id, AppTheme.ALIGN_CENTER, theme.controlsAlign)
            for (layout in layouts) for (density in densities) for (w in widths) for (compact in listOf(false,true)) {
                val t = theme.copy(playerLayout=layout,density=density)
                val g = transportGeometry(t,w,compact)
                val name = "${theme.id} $layout $density $w $compact $g"
                val outer = when { w < 340 -> 8; w <= 360 -> 12; else -> 16 }
                val panel = when(layout) {
                    AppTheme.LAYOUT_GLASS, AppTheme.LAYOUT_CASSETTE, AppTheme.LAYOUT_VINYL -> 14
                    AppTheme.LAYOUT_COMPACT -> 12
                    StudioCollection.STATION -> 6
                    else -> 0
                }
                assertTrue(name, g.width <= w - (outer+panel)*2)
                assertTrue(name, g.play > g.skip && g.skip > g.utility && g.utility >= 48)
                assertTrue(name, g.gap >= 0)
                assertEquals(name, g.width/2f, g.utilityOffset+g.utility/2f, .01f)
                assertEquals(name, g.gap.toFloat(), g.skipOffset-g.skip/2f-g.play/2f, .01f)
            }
        }
    }
}
