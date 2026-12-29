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
        // Compact phones keep their previous safe footprint. Taller screens
        // give genuine album artwork more presence while preserving composition.
        val compact = screenW / density < 340 || screenH / density < 700
        // These three scenes are composed around large, unobstructed subjects.
        // Cover is a small physical print in a deliberately clear corner.
        val subjectFirst = t.backgroundStyle in setOf("silver_lines","scene_e4","scene_d2")
        val smallSceneCover = compact || subjectFirst
        val layoutFactor = when (t.playerLayout) {
            StudioCollection.SCENE -> if(smallSceneCover) (if(t.wideSceneArt) .267f else .225f)
                else (if(t.wideSceneArt) .35f else .33f)
            StudioCollection.STATION -> if(compact) .26f else .34f
            StudioCollection.REACTOR -> if(compact) .22f else .30f
            StudioCollection.IMMERSIVE -> if(compact) (if (t.controlFinish=="pigment") .29f else .19f) else .34f
            StudioCollection.GALLERY -> if(compact) .39f else .47f
            StudioCollection.DECK -> if (t.hifiDeck) .55f else if(compact) .34f else .39f
            StudioCollection.ORBIT -> if (t.hasDial) .60f else .53f
            StudioCollection.SLEEVE -> .56f
            StudioCollection.TYPE -> if(compact) .53f else .58f
            AppTheme.LAYOUT_MINIMAL -> if(compact) .42f else .52f
            AppTheme.LAYOUT_COMPACT -> 0.30f
            AppTheme.LAYOUT_SPLIT -> if (t.stoneSplit) .50f else if(compact) .36f else .40f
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
            AppTheme.LAYOUT_SPLIT, AppTheme.LAYOUT_COMPACT -> screenW *
                if (t.stoneSplit) .50f else if (t.botanicalSplit) .46f else if(compact) .34f else .41f
            StudioCollection.STATION, StudioCollection.SCENE, StudioCollection.IMMERSIVE -> screenW *
                if(smallSceneCover) (if (t.wideSceneArt && t.backgroundStyle!="scene_d2") .29f else .25f) else .41f
            StudioCollection.SLEEVE -> screenW * .60f
            else -> screenW - dp(64)
        }
        return base.toInt().coerceIn(dp(42), minOf(limit.toInt(), dp(380)).coerceAtLeast(dp(42)))
    }

/**
 * Shared physical control hierarchy. A small visual symbol is still a real 48 dp
 * target. The two skip keys form one balanced transport group with play/pause.
 * Only their scale, not the artist's material or shape, differs.
 */
internal data class TransportGeometry(
    val play: Int, val skip: Int, val utility: Int = 48, val gap: Int
) {
    val width: Int get() = play + 2 * skip + 2 * utility + 4 * gap
    val skipOffset: Float get() = (play + skip) / 2f + gap
    val utilityOffset: Float get() = play / 2f + skip + utility / 2f + 2 * gap
}

internal fun transportGeometry(t: AppTheme, screenDp: Int, compact: Boolean): TransportGeometry {
    // Match the native nested panel in each composition, not the window width.
    val outer = when {
        screenDp < 340 -> 8
        screenDp <= 360 -> 12
        else -> 16
    }
    val inner = when (t.playerLayout) {
        AppTheme.LAYOUT_GLASS, AppTheme.LAYOUT_CASSETTE, AppTheme.LAYOUT_VINYL -> 14
        AppTheme.LAYOUT_COMPACT -> 12
        StudioCollection.STATION -> 6
        else -> 0
    }
    val available = (screenDp - 2 * (outer + inner)).coerceAtLeast(248)
    val adjust = when (t.density) {
        AppTheme.DENSITY_COMPACT -> -4
        AppTheme.DENSITY_SPACIOUS -> 4
        else -> 0
    }
    val desiredPlay = when {
        compact && screenDp <= 360 -> 64
        compact && screenDp >= 430 -> 78
        compact -> 72
        screenDp <= 360 -> 78
        screenDp >= 430 -> 92
        else -> 84
    }
    val desiredSkip = when {
        compact && screenDp >= 430 -> 58
        compact -> 54
        screenDp <= 360 -> 58
        screenDp >= 430 -> 64
        else -> 60
    }
    var play = (desiredPlay + adjust).coerceIn(60, 96)
    var skip = (desiredSkip + adjust / 2).coerceIn(52, 66)
    val utility = 48
    val preferredGap = if(screenDp < 340) 4 else if(screenDp <= 360) 6 else 8
    val desired = play + 2 * skip + 2 * utility + 4 * preferredGap
    // First conserve spacing, then reduce the larger targets evenly; never
    // convert a utility to a tiny hit box to fit a compact screen.
    val gap = (preferredGap - (desired - available).coerceAtLeast(0).let { (it + 3) / 4 }).coerceAtLeast(0)
    val room = available - 2 * utility - 4 * gap
    while (play + 2 * skip > room && skip > 52) skip--
    if (play + 2 * skip > room) play = (room - 2 * skip).coerceAtLeast(58)
    while (play + 2 * skip > room && skip > utility) skip--
    if (play + 2 * skip > room) play = room - 2 * skip
    play = play.coerceAtLeast(skip + 4)
    return TransportGeometry(play, skip, utility, gap)
}
