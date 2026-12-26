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
        val background = color(0xfffaf9fc, 0xff101015)
        val accent = color(0xff5842cc, 0xffb5a9ff)
        return AppTheme(
            id = id, name = name, category = "Стандарт", isStandard = true,
            background = background, backgroundEnd = background,
            playerBackground = background, playerBackgroundEnd = background,
            surface = color(0xffffffff, 0xff1d1d25),
            textPrimary = color(0xff171620, 0xfff8f7ff),
            textSecondary = color(0xff64616f, 0xffb8b7c5),
            accent = accent, accentSecondary = color(0xff8058dc, 0xffd0bcff),
            playing = accent, buttonBg = accent, buttonIcon = color(0xffffffff, 0xff18152b),
            buttonShape = AppTheme.SHAPE_CIRCLE, controlFinish = "ink",
            playerStyle = AppTheme.STYLE_SOLID, playerLayout = AppTheme.LAYOUT_HERO,
            progressStyle = AppTheme.PROGRESS_THIN, visualizer = AppTheme.VIS_OFF,
            cardStyle = AppTheme.CARD_FLAT, miniStyle = "dock",
            glow = false, showDecorations = false, showParticles = false
        )
    }
}
