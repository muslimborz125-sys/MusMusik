package com.musmusik.app.extensions.theme

import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.TextView
import com.musmusik.app.AppTheme
import com.musmusik.app.ThemeCatalog
import com.musmusik.app.ThemeManager
import com.musmusik.app.ThemeUi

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
fun ThemeManager.themeFromSpec(spec: ThemeSpec, context: Context? = null): AppTheme {
    val id = if (spec.id.isBlank()) "custom_${System.currentTimeMillis()}" else spec.id
    val name = if (spec.name.isBlank()) "Своя тема" else spec.name
    val category = if (spec.category.isBlank()) ThemeCatalog.CUSTOM_CATEGORY else spec.category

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

    // Save the custom theme when a context is available
    if (context != null) {
        theme = saveCustom(context, theme)
    }

    return theme
}

/** Design specification for creating themes via extensions. */
data class ThemeSpec(
    val id: String = "",
    val name: String = "",
    val category: String = ThemeCatalog.CUSTOM_CATEGORY,
    // Colors
    val backgroundColor: Int = 0xFF000000.toInt(),
    val backgroundEndColor: Int = 0xFF000000.toInt(),
    val surfaceColor: Int = 0xFFFFFFFF.toInt(),
    val textPrimaryColor: Int = 0xFF000000.toInt(),
    val textSecondaryColor: Int = 0xFF666666.toInt(),
    val accentColor: Int = 0xFFFFFFFF.toInt(),
    val accentSecondaryColor: Int = 0xFFBBBBBB.toInt(),
    val playingColor: Int = 0xFFFFFFFF.toInt(),
    val buttonBgColor: Int = 0xFFFFFFFF.toInt(),
    val buttonIconColor: Int = 0xFFFFFFFF.toInt(),
    val playerBgColor: Int = 0xFFFFFFFF.toInt(),
    val playerBgEndColor: Int = 0xFF000000.toInt(),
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
)

/**
 * Applies a theme specification, saving it as a custom theme.
 * This is the main entry point for the visual editor.
 */
fun ThemeManager.applyAndSaveSpec(context: Context, spec: ThemeSpec): AppTheme {
    val theme = themeFromSpec(spec, context)
    setActive(context, theme.id)
    return theme
}

/**
 * Mixes the active theme with independent component overrides.
 * This enables the "visual mix & match" system described in the TZ.
 */
fun ThemeManager.applyComponentMix(context: Context, vararg components: Pair<String, String>): AppTheme {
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
    val map = ThemeManager.overrides(context).toMutableMap()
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
fun Int.themifiedAlpha(alpha: Int): Int =
    Color.argb(alpha.coerceIn(0, 255), Color.red(this), Color.green(this), Color.blue(this))

/** Convenience extension: check if theme has a specific player layout. */
fun AppTheme.hasLayout(layout: String): Boolean = playerLayout == layout

/** Convenience extension: check if theme uses a specific progress style. */
fun AppTheme.hasProgressStyle(style: String): Boolean = progressStyle == style

/** Convenience extension: check if theme uses a specific visualizer. */
fun AppTheme.hasVisualizer(mode: String): Boolean = visualizer == mode

/** Convenience extension: check if theme has specific card style. */
fun AppTheme.hasCardStyle(style: String): Boolean = cardStyle == style

/** Convenience extension: get the effective progress style with overrides considered. */
fun AppTheme.effectiveProgressStyle(overrides: Map<String, String> = emptyMap()): String {
    return overrides["progressStyle"] ?: progressStyle
}

/** Convenience extension: get the effective visualizer mode with overrides considered. */
fun AppTheme.effectiveVisualizer(overrides: Map<String, String> = emptyMap()): String {
    return overrides["visualizer"] ?: visualizer
}

/** Convenience extension: get the effective player layout with overrides considered. */
fun AppTheme.effectivePlayerLayout(overrides: Map<String, String> = emptyMap()): String {
    return overrides["playerLayout"] ?: playerLayout
}

/** Convenience extension: get the effective cover style with overrides considered. */
fun AppTheme.effectiveCoverStyle(overrides: Map<String, String> = emptyMap()): String {
    return overrides["coverStyle"] ?: coverStyle
}

/** Convenience extension: animate a view based on theme animation style. */
fun View.animateByStyle(style: String, duration: Long = 300L): Unit {
    when (style) {
        "energetic" -> {
            alpha = 0f
            ObjectAnimator.ofFloat(this, "alpha", 0f, 1f).apply {
                this.duration = duration
                start()
            }
        }
        "cinematic" -> {
            scaleBy(1.05f, duration)
            ObjectAnimator.ofFloat(this, "alpha", 1f, 0.95f).apply {
                this.duration = duration
                start()
            }
        }
        "dynamic" -> translateBy(dp(10f), duration)
        "minimal" -> {
            ObjectAnimator.ofFloat(this, "alpha", 0f, 1f).apply {
                this.duration = duration
                start()
            }
        }
        else -> {
            ObjectAnimator.ofFloat(this, "alpha", 0f, 1f).apply {
                this.duration = duration
                start()
            }
        }
    }
}

/** Convenience extension: scale a view with animation. */
fun View.scaleBy(factor: Float, duration: Long = 300L): View {
    ObjectAnimator.ofFloat(this, "scaleX", scaleX, factor).apply {
        this.duration = duration
        start()
    }
    ObjectAnimator.ofFloat(this, "scaleY", scaleY, factor).apply {
        this.duration = duration
        start()
    }
    return this
}

/** Convenience extension: translate a view with animation. */
fun View.translateBy(offset: Float, duration: Long = 300L): View {
    ObjectAnimator.ofFloat(this, "translationX", translationX, offset).apply {
        this.duration = duration
        start()
    }
    ObjectAnimator.ofFloat(this, "translationY", translationY, 0f).apply {
        this.duration = duration
        start()
    }
    return this
}

/** Convenience extension: apply themed ripple effect. */
fun View.applyThemedRipple(theme: AppTheme, centerY: Float = 0f): RippleDrawable {
    val base = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(theme.surface)
    }
    return RippleDrawable(
        ColorStateList.valueOf(ThemeUi.withAlpha(theme.accent, 110)),
        base,
        null
    )
}

/** Convenience extension: parse a hex color string safely. */
fun String?.parseHexColor(): Int = try {
    if (this == null) 0xFFFFFFFF.toInt() else Color.parseColor(this)
} catch (e: Exception) {
    0xFFFFFFFF.toInt()
}

/** Convenience extension: build a gradient drawable thematically. */
fun GradientDrawable.themedGradient(
    theme: AppTheme,
    orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TOP_BOTTOM
): GradientDrawable {
    return GradientDrawable().apply {
        this.orientation = orientation
        setColors(intArrayOf(theme.accent, theme.accentSecondary))
    }
}

/** Convenience extension: apply a themed card style to a view. */
fun View.applyThemedCard(view: View, theme: AppTheme, radiusDp: Float = 22f, strong: Boolean = false): Unit {
    view.applyThemedCard(theme, radiusDp, strong)
}

fun View.applyThemedCard(theme: AppTheme, radiusDp: Float = 22f, strong: Boolean = false): Unit {
    when (theme.cardStyle) {
        "glass" -> background = ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
        "outline" -> {
            background = ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
        }
        "solid" -> background = ThemeUi.rounded(theme.surface, radiusDp)
        "flat" -> background = ThemeUi.glassCard(theme, radiusDp, 0, false)
        "elevated" -> {
            background = ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
            elevation = if (theme.glow && theme.cardStyle != "flat") 6f else 0f
        }
        "ticket" -> {
            background = ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
        }
        "pill" -> {
            background = ThemeUi.rounded(theme.surface, radiusDp)
            minimumHeight = dp(56f).toInt()
        }
        "sharp" -> {
            background = ThemeUi.glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
        }
        else -> background = ThemeUi.glassCard(theme, radiusDp, 42, false)
    }
    clipToOutline = true
    elevation = if (theme.glow && theme.cardStyle != "flat") 3f else 0f
}

/** Convenience extension: apply themed button style. */
fun View.applyThemedButton(view: View, theme: AppTheme, primary: Boolean = true): Unit {
    view.applyThemedButton(theme, primary)
}

fun View.applyThemedButton(theme: AppTheme, primary: Boolean = true): Unit {
    when (theme.buttonShape) {
        "circle" -> {
            background = ThemeUi.iconButtonBackground(theme, context, true)
            minimumWidth = dp(56f).toInt()
            minimumHeight = dp(56f).toInt()
        }
        "square" -> {
            background = ThemeUi.buttonBackground(theme, context, primary)
        }
        else -> { // rounded
            background = ThemeUi.buttonBackground(theme, context, primary)
            minimumWidth = dp(48f).toInt()
            minimumHeight = dp(48f).toInt()
        }
    }
    if (this is TextView) {
        setTextColor(if (primary) theme.accent else theme.textSecondary)
        typeface = if (primary) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
}

/** Convenience extension: apply themed text style. */
fun View.applyThemedText(view: TextView, theme: AppTheme, color: Int? = null): Unit {
    view.applyThemedText(theme, color)
}

fun TextView.applyThemedText(theme: AppTheme, color: Int? = null): Unit {
    setTextColor(color ?: theme.textPrimary)
    typeface = when (theme.typography) {
        "mono" -> Typeface.MONOSPACE
        "serif" -> Typeface.SERIF
        "display" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        "rounded" -> Typeface.SANS_SERIF
        else -> ThemeUi.typeface(theme, false)
    }
}

/** Convenience extension: check if theme is dark. */
fun AppTheme.isDarkTheme(): Boolean {
    return luminance(background) < 0.5
}

/** Convenience extension: compute luminance for dark detection. */
fun AppTheme.luminance(color: Int): Double {
    val r = (color shr 16) and 0xFF
    val g = (color shr 8) and 0xFF
    val b = color and 0xFF
    return 0.2126 * r / 255.0 + 0.7152 * g / 255.0 + 0.0722 * b / 255.0
}

private fun View.dp(value: Float): Float = value * resources.displayMetrics.density
