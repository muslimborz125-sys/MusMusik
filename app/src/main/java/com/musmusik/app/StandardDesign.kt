package com.musmusik.app

import android.content.Context
import android.content.res.Configuration

/** Neutral first launch. Resolve the system palette at display time, never persist its colours. */
object StandardDesign {
    const val SYSTEM = "standard_system"
    const val LIGHT = "standard_light"
    const val DARK = "standard_dark"
    fun all(context: Context) = listOf(SYSTEM, LIGHT, DARK).map { checkNotNull(byId(context, it)) }

    fun byId(context: Context, id: String): AppTheme? {
        val name = when (id) {
            SYSTEM -> "Как в системе"
            DARK -> "Тёмное"
            LIGHT -> "Светлое"
            else -> return null
        }
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val dark = id == DARK || (id == SYSTEM && mode == Configuration.UI_MODE_NIGHT_YES)
        fun color(light: Long, night: Long) = (if (dark) night else light).toInt()
        val background = color(0xfff7f8fb, 0xff101217)
        val accent = color(0xff434ab5, 0xffacb7ff)
        return AppTheme(
            id = id, name = name, category = "Стандарт", isStandard = true,
            background = background, backgroundEnd = background,
            playerBackground = background, playerBackgroundEnd = background,
            surface = color(0xffffffff, 0xff1d2029),
            textPrimary = color(0xff171620, 0xfff8f7ff),
            textSecondary = color(0xff575e70, 0xffbcc2d0),
            accent = accent, accentSecondary = color(0xff5353c2, 0xffc7ceff),
            playing = accent, buttonBg = accent, buttonIcon = color(0xffffffff, 0xff18152b),
            buttonShape = AppTheme.SHAPE_CIRCLE, controlFinish = "ink",
            playerStyle = AppTheme.STYLE_SOLID, playerLayout = AppTheme.LAYOUT_HERO,
            progressStyle = AppTheme.PROGRESS_THIN, visualizer = AppTheme.VIS_OFF,
            cardStyle = AppTheme.CARD_FLAT, miniStyle = "dock",
            glow = false, showDecorations = false, showParticles = false
        )
    }
}
