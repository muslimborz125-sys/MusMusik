package com.musmusik.app.extensions.theme

import com.musmusik.app.ThemeManager
import com.musmusik.app.AppTheme
import com.musmusik.app.ThemeCatalog
import com.musmusik.app.AppearanceSettings
import android.content.Context
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.runExtensions.isNotBlank
import kotlin.runExtensions.isNullOrBlank

/**
 * Extensions for ThemeManager that add new theme mixing, creation, and management
 * capabilities without modifying the original class.
 */
fun ThemeManager.applyMix(context: Context, mixSpec: Map<String, String>): AppTheme {
    val base = baseTheme(context)
    return applyOverrides(base, mixSpec)
}

/**
 * Creates a theme from a design specification map.
 * Useful for the visual theme editor.
 */
fun ThemeManager.themeFromSpec(spec: ThemeSpec): AppTheme {
    val id = spec.id.isBlank() ? "custom_${System.currentTimeMillis()}" : spec.id
    val name = spec.name.isBlank() ? "Своя тема" : spec.name
    val category = spec.category.isBlank() ? ThemeCatalog.CUSTOM_CATEGORY : spec.category
    
    // Build the theme from spec components
    var theme = AppTheme(
        id = id,
        name = name,
        category = category,
        background = spec.backgroundColor,
        backgroundEnd = spec.backgroundEndColor,
        surface = spec.surfaceColor,
        textPrimary = spec.textPrimaryColor,
        textSecondary = spec.textSecondaryColor,
        accent = spec.accentColor,
        accentSecondary = spec.accentSecondaryColor,
        playing = spec.playingColor,
        buttonBg = spec.buttonBgColor,
        buttonIcon = spec.buttonIconColor,
        playerBackground = spec.playerBgColor,
        playerBackgroundEnd = spec.playerBgEndColor,
        buttonShape = spec.buttonShape,
        controlsAlign = spec.controlsAlign,
        controlsPosition = spec.controlsPosition,
        coverShape = spec.coverShape,
        playerStyle = spec.playerStyle,
        glow = spec.glow,
        animate = spec.animate,
        bigCover = spec.bigCover,
        custom = true,
        backgroundStyle = spec.backgroundStyle,
        texture = spec.texture,
        decoration = spec.decoration,
        playerLayout = spec.playerLayout,
        progressStyle = spec.progressStyle,
        visualizer = spec.visualizer,
        coverStyle = spec.coverStyle,
        animationStyle = spec.animationStyle,
        cardStyle = spec.cardStyle,
        typography = spec.typography,
        cornerScale = spec.cornerScale,
        density = spec.density,
        darken = spec.darken,
        imageUri = spec.imageUri,
        imageBlur = spec.imageBlur,
        coverSize = spec.coverSize,
        showDecorations = spec.showDecorations,
        showParticles = spec.showParticles,
        dynamicCover = spec.dynamicCover,
        libraryLayout = spec.libraryLayout
    )
    
    // Apply overrides if any
    if (spec.overrides.isNotEmpty()) {
        theme = applyOverrides(theme, spec.overrides)
    }
    
    // Save the custom theme
    saveCustom(context, theme)
    
    return theme
}

/** Design specification for creating themes via extensions. */
data class ThemeSpec(
    val id: String = "",
    val name: String = "",
    val category: String = ThemeCatalog.CUSTOM_CATEGORY,
    // Colors
    val backgroundColor: Int = 0xFF000000,
    val backgroundEndColor: Int = 0xFF000000,
    val surfaceColor: Int = 0xFFFFFFFF,
    val textPrimaryColor: Int = 0xFF000000,
    val textSecondaryColor: Int = 0xFF666666,
    val accentColor: Int = 0xFFFFFFFF,
    val accentSecondaryColor: Int = 0xFFBBBBBB,
    val playingColor: Int = 0xFFFFFFFF,
    val buttonBgColor: Int = 0xFFFFFFFF,
    val buttonIconColor: Int = 0xFFFFFFFF,
    val playerBgColor: Int = 0xFFFFFFFF,
    val playerBgEndColor: Int = 0xFF000000,
    // Layout
    val buttonShape: String = "rounded",
    val controlsAlign: String = "center",
    val controlsPosition: String = "bottom",
    val coverShape: String = "rounded",
    val playerStyle: String = "gradient",
    val glow: Boolean = true,
    val animate: Boolean = true,
    val bigCover: Boolean = true,
    // Styles
    val backgroundStyle: String = "gradient",
    val texture: String = "none",
    val decoration: String = "none",
    val playerLayout: String = "classic",
    val progressStyle: String = "gradient",
    val visualizer: String = "bars",
    val coverStyle: String = "rounded",
    val animationStyle: String = "smooth",
    val cardStyle: String = "glass",
    val typography: String = "sans",
    val cornerScale: Float = 1f,
    val density: String = "comfortable",
    val darken: Float = 0f,
    val imageUri: String = "",
    val imageBlur: Float = 0f,
    val coverSize: String = "auto",
    val showDecorations: Boolean = true,
    val showParticles: Boolean = true,
    val dynamicCover: Boolean = false,
    val libraryLayout: String = "list",
    // Overrides map (for mix & match)
    val overrides: Map<String, String> = emptyMap()
}

/**
 * Applies a theme specification, saving it as a custom theme.
 * This is the main entry point for the visual editor.
 */
fun ThemeManager.applyAndSaveSpec(context: Context, spec: ThemeSpec): AppTheme {
    val theme = themeFromSpec(spec)
    setActive(context, theme.id)
    return theme
}

/**
 * Mixes the active theme with independent component overrides.
 * This enables the "visual mix & match" system described in the TZ.
 */
fun ThemeManager.applyComponentMix(context: Context, components: Pair<String, String>*): AppTheme {
    val map = mutableMapOf<String, String>()
    for ((key, value) in components) {
        if (value.isNotBlank()) map[key] = value
    }
    return applyMix(context, map)
}

/**
 * Toggles a theme component override.
 * Adds or removes a single component override from the current theme.
 */
fun ThemeManager.toggleComponentOverride(context: Context, key: String, value: String?): AppTheme {
    val current = ThemeManager.current(context)
    var map = ThemeManager.overrides(context).toMutableMap()
    if (value.isNullOrBlank()) {
        map.remove(key)
    } else {
        map[key] = value
    }
    val theme = applyOverrides(current, map)
    setActive(context, theme.id)
    saveCustom(context, theme)
    return theme
}

/** Convenience extension: get a themed color with alpha. */
fun Int.themifiedAlpha(alpha: Int): Int = Color.argb(alpha.coerceIn(0, 255), Color.red(this), Color.green(this), Color.blue(this))

/** Convenience extension: check if theme has a specific player layout. */
fun AppTheme.hasLayout(layout: String): Boolean = playerLayout == layout

/** Convenience extension: check if theme uses a specific progress style. */
fun AppTheme.hasProgressStyle(style: String): Boolean = progressStyle == style

/** Convenience extension: check if theme uses a specific visualizer. */
fun AppTheme.hasVisualizer(mode: String): Boolean = visualizer == mode

/** Convenience extension: check if theme has specific card style. */
fun AppTheme.hasCardStyle(style: String): Boolean = cardStyle == style

/** Convenience extension: get the effective progress style with overrides considered. */
fun AppTheme.effectiveProgressStyle(overrides: Map<String, String> = ThemeManager.overrides(context?.applicationContext)): String {
    return overrides["progressStyle"] ?: progressStyle
}

/** Convenience extension: get the effective visualizer mode with overrides considered. */
fun AppTheme.effectiveVisualizer(overrides: Map<String, String> = ThemeManager.overrides(context?.applicationContext)): String {
    return overrides["visualizer"] ?: visualizer
}

/** Convenience extension: get the effective player layout with overrides considered. */
fun AppTheme.effectivePlayerLayout(overrides: Map<String, String> = ThemeManager.overrides(context?.applicationContext)): String {
    return overrides["playerLayout"] ?: playerLayout
}

/** Convenience extension: get the effective cover style with overrides considered. */
fun AppTheme.effectiveCoverStyle(overrides: Map<String, String> = ThemeManager.overrides(context?.applicationContext)): String {
    return overrides["coverStyle"] ?: coverStyle
}

/** Convenience extension: animate a view based on theme animation style. */
fun View.animateByStyle(style: String, duration: Long = 300L): Unit {
    when (style) {
        "energetic" -> alpha.animateToFloat(1f, android.animation.ObjectAnimator.ofFloat(this, "alpha", 0f, 1f).setDuration(duration))
        "cinematic" -> scaleBy(1.05f, duration).alpha.animateToFloat(0.95f, duration)
        "dynamic" -> translateBy(dp(10f), duration)
        "minimal" -> alpha.animateToFloat(1f, duration)
        else -> alpha.animateToFloat(1f, duration)
    }
}

/** Convenience extension: scale a view with animation. */
fun View.scaleBy(factor: Float, duration: Long = 300L): View {
    scaleX.animateToFloat(factor).setDuration(duration)
    scaleY.animateToFloat(factor).setDuration(duration)
    return this
}

/** Convenience extension: translate a view with animation. */
fun View.translateBy(offset: Float, duration: Long = 300L): View {
    translationX.animateToFloat(offset).setDuration(duration)
    translationY.animateToFloat(0f).setDuration(duration)
    return this
}

/** Convenience extension: apply themed ripple effect. */
fun View.applyThemedRipple(theme: AppTheme, centerY: Float = 0f): RippleDrawable {
    val base = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(theme.surface)
    }
    return RippleDrawable(
        android.content.res.ColorStateList.valueOf(theme.accent.withAlpha(110)),
        base,
        null
    )
}

/** Convenience extension: parse a hex color string safely. */
fun String?.parseHexColor(): Int = try { android.graphics.Color.parseColor(this) } catch (e: Exception) { 0xFFFFFFFF }

/** Convenience extension: build a gradient drawable thematically. */
fun GradientDrawable.themedGradient(theme: AppTheme, orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TOP_BOTTOM): GradientDrawable {
    return GradientDrawable(orientation).apply {
        setColors(intArrayOf(theme.accent, theme.accentSecondary))
    }
}

/** Convenience extension: apply a themed card style to a view. */
fun View.applyThemedCard(view: View, theme: AppTheme, radiusDp: Float = 22f, strong: Boolean = false): Unit {
    val radius = (radiusDp * theme.cornerScale).coerceAtLeast(4f).toInt()
    when (theme.cardStyle) {
        "glass" -> view.background = com.musmusik.app.ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
        "outline" -> {
            view.background = com.musmusik.app.ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
            view.setBackgroundResource(0)
            view.setPadding(0, 0, 0, 0)
        }
        "solid" -> view.background = com.musmusik.app.ThemeUi.rounded(theme.surface, radiusDp)
        "flat" -> view.background = com.musmusik.app.ThemeUi.glassCard(theme, radiusDp, 0, false)
        "elevated" -> {
            view.background = com.musmusik.app.ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
            view.elevation = if (theme.glow && theme.cardStyle != "flat") 6f else 0f
        }
        "ticket" -> {
            view.background = com.musmusik.app.ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
            view.setBackgroundResource(0)
        }
        "pill" -> {
            view.background = com.musmusik.app.ThemeUi.rounded(theme.surface, radiusDp)
            view.setMinimumHeight(dp(56f))
        }
        "sharp" -> {
            view.background = com.musmusik.app.ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
            // sharp corners handled by cornerScale
        }
        else -> view.background = com.musmusik.app.ThemeUi.glassCard(theme, radiusDp, 42, false)
    }
    view.clipToOutline = true
    view.elevation = if (theme.glow && theme.cardStyle != "flat") 3f else 0f
}

/** Convenience extension: apply themed button style. */
fun View.applyThemedButton(view: View, theme: AppTheme, primary: Boolean = true): Unit {
    val isPrimary = primary
    when (theme.buttonShape) {
        "circle" -> {
            view.background = com.musmusik.app.ThemeUi.iconButtonBackground(theme, view.context, true)
            view.setMinWidth(dp(56f))
            view.setMinHeight(dp(56f))
        }
        "square" -> {
            view.background = com.musmusik.app.ThemeUi.buttonBackground(theme, view.context, primary)
        }
        else -> { // rounded
            view.background = com.musmusik.app.ThemeUi.buttonBackground(theme, view.context, primary)
            view.setMinWidth(dp(48f))
            view.setMinHeight(dp(48f))
        }
    }
    if (primary && isPrimary) {
        view.setTextColor(theme.accent)
        view.typeface = android.graphics.Typeface.DEFAULT_BOLD
    } else {
        view.setTextColor(theme.textSecondary)
    }
}

/** Convenience extension: apply themed text style. */
fun View.applyThemedText(view: TextView, theme: AppTheme, color: Int? = null): Unit {
    val textColor = color ?: theme.textPrimary
    view.setTextColor(textColor)
    view.typeface = com.musmusik.app.ThemeUi.typeface(theme, false)
    if (theme.typography == "mono") {
        view.setTypeface(android.graphics.Typeface.MONOSPACE)
    } else if (theme.typography == "serif") {
        view.setTypeface(android.graphics.Typeface.SERIF)
    } else if (theme.typography == "display") {
        view.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
    } else if (theme.typography == "rounded") {
        view.setTypeface(android.graphics.Typeface.SANS_SERIF)
    }
}

/** Convenience extension: check if theme is dark. */
fun AppTheme.isDarkTheme(): Boolean {
    return luminance(background) > 0.6
}

/** Convenience extension: compute luminance for dark detection. */
fun AppTheme.luminance(color: Int): Double {
    val r = (color shr 16) and 0xFF
    val g = (color shr 8) and 0xFF
    val b = color and 0xFF
    return 0.2126 * r / 255.0 + 0.7152 * g / 255.0 + 0.0722 * b / 255.0
}