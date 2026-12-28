package com.musmusik.app

/** Shared by the full player, catalog, component picker and editor. */
internal fun linearVis(mode: String): Boolean = mode in Atelier.linear || when (mode) {
        AppTheme.VIS_BARS, AppTheme.VIS_MIRROR, AppTheme.VIS_WAVE,
        AppTheme.VIS_LINES, AppTheme.VIS_SPECTRUM_WAVE, AppTheme.VIS_FREQUENCY_BAND,
        AppTheme.VIS_WAVE_PARTICLE, AppTheme.VIS_SPATIAL_3D, AppTheme.VIS_HEART_BEAT, "meter" -> true
        else -> false
    }


internal val AppTheme.hifiDeck get() = playerLayout == StudioCollection.DECK && backgroundStyle == AppTheme.BG_CHROME
internal val AppTheme.stoneSplit get() = playerLayout == AppTheme.LAYOUT_SPLIT && backgroundStyle == "scene_f1"

internal val AppTheme.botanicalSplit get() = playerLayout == AppTheme.LAYOUT_SPLIT && backgroundStyle == "scene_d5"
internal val AppTheme.wideSceneArt get() = playerLayout == StudioCollection.SCENE &&
    (backgroundStyle == "silver_lines" || backgroundStyle == "scene_a0" || backgroundStyle == "scene_d4" ||
        backgroundStyle == "scene_d2" || backgroundStyle == "scene_g4" || backgroundStyle == "scene_e7")
internal val AppTheme.submerged get() = playerLayout == StudioCollection.ORBIT && backgroundStyle == "scene_c0"
internal val AppTheme.cherryGrove get() = backgroundStyle == "scene_b1"

internal fun coverPixels(t: AppTheme, screenW: Float, screenH: Float, density: Float): Int {
        fun dp(n: Int) = (n*density).toInt()
        val layoutFactor = when (t.playerLayout) {
            StudioCollection.SCENE -> if(t.wideSceneArt) .267f else .225f
            StudioCollection.STATION -> .26f
            StudioCollection.REACTOR -> .22f
            StudioCollection.IMMERSIVE -> if (t.controlFinish=="pigment") .29f else .19f
            StudioCollection.GALLERY -> .39f
            StudioCollection.DECK -> if (t.hifiDeck) .55f else .34f
            StudioCollection.ORBIT -> if (t.hasDial) .60f else .53f
            StudioCollection.SLEEVE -> .56f
            StudioCollection.TYPE -> .53f
            AppTheme.LAYOUT_MINIMAL -> 0.42f
            AppTheme.LAYOUT_COMPACT -> 0.30f
            AppTheme.LAYOUT_SPLIT -> if (t.stoneSplit) .50f else 0.36f
            AppTheme.LAYOUT_HERO -> 0.82f
            AppTheme.LAYOUT_CINEMATIC -> 0.90f
            AppTheme.LAYOUT_POSTER -> 0.62f
            AppTheme.LAYOUT_MAGAZINE -> 0.62f
            AppTheme.LAYOUT_GLASS -> 0.66f
            AppTheme.LAYOUT_VINYL -> 0.72f
            AppTheme.LAYOUT_CIRCLE -> 0.62f
            AppTheme.LAYOUT_CASSETTE -> 0.55f
            else -> if (t.bigCover) 0.70f else 0.56f
        }
        val densityScale = when (t.density) {
            AppTheme.DENSITY_COMPACT -> 0.86f
            AppTheme.DENSITY_SPACIOUS -> 1.06f
            else -> 1f
        }
        val coverScale = when (t.coverSize) {
            AppTheme.COVER_SIZE_SMALL -> 0.76f
            AppTheme.COVER_SIZE_MEDIUM -> 0.9f
            AppTheme.COVER_SIZE_LARGE -> 1.12f
            else -> 1f
        }
        val base = minOf(screenW * layoutFactor, screenH * 0.42f) * densityScale * coverScale * (t.coverScale / 100f)
        val limit = when (t.playerLayout) {
            AppTheme.LAYOUT_SPLIT, AppTheme.LAYOUT_COMPACT -> screenW * if (t.stoneSplit) .50f else if (t.botanicalSplit) .46f else .34f
            StudioCollection.STATION, StudioCollection.SCENE, StudioCollection.IMMERSIVE -> screenW * if (t.wideSceneArt && t.backgroundStyle!="scene_d2") .29f else .25f
            StudioCollection.SLEEVE -> screenW * .60f
            else -> screenW - dp(64)
        }
        return base.toInt().coerceIn(dp(42), minOf(limit.toInt(), dp(380)).coerceAtLeast(dp(42)))
    }
