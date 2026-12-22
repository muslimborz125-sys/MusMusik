package com.musmusik.app

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.SeekBar
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView

object ThemeManager {
    private const val PREFS = "musmusik"
    private const val KEY_ID = "theme_id"
    private const val KEY_CUSTOM = "custom_themes_json"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun customThemes(context: Context): List<AppTheme> =
        ThemeJson.listFromJson(prefs(context).getString(KEY_CUSTOM, null))

    fun allThemes(context: Context): List<AppTheme> =
        ThemeCatalog.presets + customThemes(context)

    fun themesInCategory(context: Context, category: String): List<AppTheme> =
        if (category == ThemeCatalog.CUSTOM_CATEGORY) customThemes(context)
        else ThemeCatalog.inCategory(category)

    fun activeId(context: Context): String =
        prefs(context).getString(KEY_ID, "").orEmpty()

    fun current(context: Context): AppTheme {
        val id = activeId(context)
        if (id.isNotBlank()) {
            customThemes(context).firstOrNull { it.id == id }?.let { return it }
            ThemeCatalog.byId(id)?.let { return it }
        }
        return ThemeCatalog.presets.first()
    }

    fun setActive(context: Context, id: String) {
        prefs(context).edit().putString(KEY_ID, id).apply()
    }

    fun nextCustomId(context: Context): String {
        val existing = customThemes(context).map { it.id }.toSet()
        var n = existing.size + 1
        while (existing.contains("custom_$n")) n++
        return "custom_$n"
    }

    fun saveCustom(context: Context, theme: AppTheme): AppTheme {
        val normalized = theme.copy(
            category = ThemeCatalog.CUSTOM_CATEGORY,
            custom = true
        )
        val list = customThemes(context).toMutableList()
        val idx = list.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) list[idx] = normalized else list.add(normalized)
        prefs(context).edit().putString(KEY_CUSTOM, ThemeJson.listToJson(list)).apply()
        return normalized
    }

    fun deleteCustom(context: Context, id: String) {
        val list = customThemes(context).filterNot { it.id == id }
        prefs(context).edit().putString(KEY_CUSTOM, ThemeJson.listToJson(list)).apply()
        if (activeId(context) == id) setActive(context, ThemeCatalog.presets.first().id)
    }
}

/**
 * Premium visual toolkit shared by every screen.
 *
 * The look is built from layered gradients, glass surfaces, soft accent
 * borders and rounded geometry derived from the active [AppTheme], so every
 * one of the 50 presets (and any custom theme) instantly gets a polished,
 * modern appearance.
 */
object ThemeUi {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun dpF(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    private fun globalDensity(): Float = Resources.getSystem().displayMetrics.density

    fun gradient(
        start: Int,
        end: Int,
        orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TOP_BOTTOM
    ): GradientDrawable = GradientDrawable(orientation, intArrayOf(start, end))

    fun blend(a: Int, b: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val ar = Color.red(a); val ag = Color.green(a); val ab = Color.blue(a)
        val br = Color.red(b); val bg = Color.green(b); val bb = Color.blue(b)
        return Color.argb(
            Color.alpha(a),
            (ar + (br - ar) * r).toInt(),
            (ag + (bg - ag) * r).toInt(),
            (ab + (bb - ab) * r).toInt()
        )
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun threeColor(
        colors: IntArray,
        orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR
    ): GradientDrawable = GradientDrawable().apply {
        this.orientation = orientation
        setColors(colors)
    }

    /** Deep ambient gradient with a faint accent glow in the upper corner. */
    fun screenBackground(theme: AppTheme): Drawable =
        threeColor(
            intArrayOf(
                blend(theme.background, theme.accent, 0.16f),
                theme.background,
                theme.backgroundEnd
            ),
            GradientDrawable.Orientation.TL_BR
        )

    fun playerBackground(theme: AppTheme): GradientDrawable {
        return when (theme.playerStyle) {
            AppTheme.STYLE_SOLID -> GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(theme.playerBackground)
            }
            AppTheme.STYLE_GLASS -> threeColor(
                intArrayOf(
                    blend(theme.playerBackground, theme.surface, 0.45f),
                    blend(theme.playerBackground, theme.background, 0.25f),
                    blend(theme.playerBackgroundEnd, theme.accent, 0.18f)
                ),
                GradientDrawable.Orientation.TL_BR
            )
            else -> threeColor(
                intArrayOf(
                    blend(theme.playerBackground, theme.accent, 0.22f),
                    theme.playerBackground,
                    theme.playerBackgroundEnd
                ),
                GradientDrawable.Orientation.TL_BR
            )
        }
    }

    /** Frosted glass card with a luminous top edge and hairline accent border. */
    fun glassCard(
        theme: AppTheme,
        radiusDp: Float = 22f,
        borderAlpha: Int = 52,
        strong: Boolean = false
    ): GradientDrawable = threeColor(
        intArrayOf(
            blend(theme.surface, 0xFFFFFFFF.toInt(), if (strong) 0.14f else 0.085f),
            theme.surface,
            blend(theme.surface, theme.background, 0.32f)
        ),
        GradientDrawable.Orientation.TL_BR
    ).apply {
        cornerRadius = radiusDp * globalDensity()
        setStroke(
            (1f * globalDensity()).toInt().coerceAtLeast(1),
            withAlpha(theme.accent, borderAlpha)
        )
    }

    /** Elevated hero surface for headers, previews and the player card. */
    fun heroBackground(theme: AppTheme, radiusDp: Float = 26f): GradientDrawable =
        threeColor(
            intArrayOf(
                blend(theme.surface, theme.accent, 0.28f),
                blend(theme.surface, theme.background, 0.35f),
                blend(theme.backgroundEnd, theme.accentSecondary, 0.18f)
            ),
            GradientDrawable.Orientation.TL_BR
        ).apply {
            cornerRadius = radiusDp * globalDensity()
            setStroke(
                (1.2f * globalDensity()).toInt().coerceAtLeast(1),
                withAlpha(theme.accent, 105)
            )
        }

    /** Saturated brand gradient for primary actions and active chips. */
    fun primaryGradient(theme: AppTheme, radiusDp: Float = 18f): GradientDrawable =
        threeColor(
            intArrayOf(
                theme.accent,
                blend(theme.accent, theme.accentSecondary, 0.65f),
                theme.accentSecondary
            ),
            GradientDrawable.Orientation.TL_BR
        ).apply {
            cornerRadius = radiusDp * globalDensity()
            setStroke(
                (1f * globalDensity()).toInt().coerceAtLeast(1),
                withAlpha(0xFFFFFFFF.toInt(), 48)
            )
        }

    fun rounded(
        color: Int,
        radiusDp: Float,
        strokeColor: Int? = null,
        strokeWidthDp: Float = 0f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = radiusDp * globalDensity()
        if (strokeColor != null && strokeWidthDp > 0f) {
            setStroke(
                (strokeWidthDp * globalDensity()).toInt().coerceAtLeast(1),
                strokeColor
            )
        }
    }

    fun circle(color: Int, strokeColor: Int? = null, strokeWidthDp: Float = 0f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            if (strokeColor != null && strokeWidthDp > 0f) {
                setStroke(
                    (strokeWidthDp * globalDensity()).toInt().coerceAtLeast(1),
                    strokeColor
                )
            }
        }

    fun playingRowBackground(theme: AppTheme, context: Context): Drawable =
        threeColor(
            intArrayOf(
                blend(theme.surface, theme.playing, if (theme.glow) 0.30f else 0.20f),
                blend(theme.surface, theme.surface, 0.5f),
                blend(theme.surface, theme.accentSecondary, 0.14f)
            ),
            GradientDrawable.Orientation.LEFT_RIGHT
        ).apply {
            cornerRadius = dpF(context, 20f)
            setStroke(
                dpF(context, if (theme.glow) 1.6f else 1f).toInt().coerceAtLeast(1),
                withAlpha(theme.playing, if (theme.glow) 220 else 150)
            )
        }

    fun normalRowBackground(theme: AppTheme, context: Context): Drawable =
        glassCard(theme, 20f, 28)

    fun rowWithHeader(theme: AppTheme, context: Context): Drawable =
        glassCard(theme, 18f, 26)

    fun playlistMoodBackground(color: Int, theme: AppTheme, context: Context? = null): Drawable {
        val density = context?.resources?.displayMetrics?.density ?: globalDensity()
        return threeColor(
            intArrayOf(
                blend(color, 0xFFFFFFFF.toInt(), 0.24f),
                color,
                blend(color, 0x00000000, 0.22f)
            ),
            GradientDrawable.Orientation.TL_BR
        ).apply {
            cornerRadius = 16f * density
            setStroke(
                (1.2f * density).toInt().coerceAtLeast(1),
                withAlpha(0xFFFFFFFF.toInt(), 76)
            )
        }
    }

    fun buttonBackground(theme: AppTheme, context: Context, primary: Boolean = true): Drawable {
        val radius = when (theme.buttonShape) {
            AppTheme.SHAPE_CIRCLE -> 28f
            AppTheme.SHAPE_SQUARE -> 7f
            else -> 17f
        }
        val base = if (primary) primaryGradient(theme, radius)
        else glassCard(theme, radius, 62, strong = true)
        return RippleDrawable(ColorStateList.valueOf(withAlpha(theme.accent, 110)), base, null)
    }

    /** Background for square ImageButtons: circle/rounded/square from theme. */
    fun iconButtonBackground(theme: AppTheme, context: Context, accentFill: Boolean = false): Drawable {
        val base = GradientDrawable()
        when (theme.buttonShape) {
            AppTheme.SHAPE_CIRCLE -> base.shape = GradientDrawable.OVAL
            AppTheme.SHAPE_SQUARE -> {
                base.shape = GradientDrawable.RECTANGLE
                base.cornerRadius = dpF(context, 5f)
            }
            else -> {
                base.shape = GradientDrawable.RECTANGLE
                base.cornerRadius = dpF(context, 17f)
            }
        }
        if (accentFill) {
            base.setColors(intArrayOf(theme.accent, theme.accentSecondary))
            base.orientation = GradientDrawable.Orientation.TL_BR
            base.setStroke(
                dpF(context, 1f).toInt().coerceAtLeast(1),
                withAlpha(0xFFFFFFFF.toInt(), 55)
            )
        } else {
            base.setColors(
                intArrayOf(
                    blend(theme.surface, 0xFFFFFFFF.toInt(), 0.12f),
                    theme.surface
                )
            )
            base.setStroke(
                dpF(context, 1f).toInt().coerceAtLeast(1),
                withAlpha(theme.accent, 62)
            )
        }
        return RippleDrawable(ColorStateList.valueOf(withAlpha(theme.accent, 100)), base, null)
    }

    fun styleTextButton(button: Button, theme: AppTheme, primary: Boolean = true) {
        button.background = buttonBackground(theme, button.context, primary)
        button.setTextColor(
            if (primary) ThemeCustomization.contrastText(theme.accent) else theme.textPrimary
        )
        button.setTypeface(button.typeface, android.graphics.Typeface.BOLD)
        button.letterSpacing = 0.02f
        button.elevation = if (theme.glow) dpF(button.context, if (primary) 4f else 1f) else 0f
    }

    fun styleIconButton(
        button: ImageButton,
        theme: AppTheme,
        accentFill: Boolean = false,
        iconTint: Int? = null
    ) {
        button.background = iconButtonBackground(theme, button.context, accentFill)
        val tint = iconTint ?: if (accentFill) ThemeCustomization.contrastText(theme.accent) else theme.buttonIcon
        button.imageTintList = ColorStateList.valueOf(tint)
        button.elevation = if (theme.glow) dpF(button.context, if (accentFill) 5f else 1f) else 0f
    }

    fun chipBackground(theme: AppTheme, selected: Boolean): Drawable =
        if (selected) primaryGradient(theme, 100f)
        else glassCard(theme, 100f, 40)

    fun styleChip(view: TextView, theme: AppTheme, selected: Boolean) {
        view.background = chipBackground(theme, selected)
        view.setTextColor(
            if (selected) ThemeCustomization.contrastText(theme.accent) else theme.textSecondary
        )
        view.setTypeface(view.typeface, android.graphics.Typeface.BOLD)
        view.elevation = if (selected && theme.glow) dpF(view.context, 3f) else 0f
    }

    fun styleTab(view: TextView, theme: AppTheme, selected: Boolean) {
        view.background = if (selected) primaryGradient(theme, 100f) else glassCard(theme, 100f, 30)
        view.setTextColor(
            if (selected) ThemeCustomization.contrastText(theme.accent) else theme.textSecondary
        )
        view.setTypeface(view.typeface, android.graphics.Typeface.BOLD)
        view.elevation = if (selected && theme.glow) dpF(view.context, 3f) else 0f
    }

    fun styleScreen(root: View, theme: AppTheme) {
        root.background = screenBackground(theme)
    }

    fun styleInput(edit: EditText, theme: AppTheme) {
        edit.background = glassCard(theme, 16f, 55, strong = true)
        edit.setTextColor(theme.textPrimary)
        edit.setHintTextColor(withAlpha(theme.textSecondary, 180))
        edit.setPadding(
            dp(edit.context, 16), dp(edit.context, 12),
            dp(edit.context, 16), dp(edit.context, 12)
        )
    }

    fun styleSpinner(spinner: Spinner, theme: AppTheme) {
        spinner.background = glassCard(theme, 16f, 55, strong = true)
    }

    fun styleText(view: TextView, color: Int) {
        view.setTextColor(color)
    }

    /** Styles a card-like surface consistently across all screens. */
    fun styleCard(
        view: View,
        theme: AppTheme,
        radiusDp: Float = 22f,
        strong: Boolean = false,
        hero: Boolean = false,
        elevated: Boolean = true
    ) {
        view.background = if (hero) heroBackground(theme, radiusDp)
        else glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
        view.clipToOutline = true
        view.elevation = if (elevated && theme.glow) dpF(view.context, if (hero) 6f else 2.5f) else 0f
    }

    fun styleCardBackground(
        view: View,
        theme: AppTheme,
        radiusDp: Float = 22f,
        strong: Boolean = false,
        hero: Boolean = false
    ): Drawable {
        val bg = if (hero) heroBackground(theme, radiusDp)
        else glassCard(theme, radiusDp, if (strong) 68 else 42, strong)
        view.background = bg
        return bg
    }

    /** A clean, airy list with transparent dividers and inset cards. */
    fun styleList(list: ListView, theme: AppTheme) {
        list.divider = null
        list.dividerHeight = 0
        list.selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        list.clipToPadding = false
        list.setPadding(dp(list.context, 12), dp(list.context, 4), dp(list.context, 12), dp(list.context, 10))
        list.scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
    }

    /** Gradient progress track and luminous thumb for the player. */
    fun styleSeekBar(seekBar: SeekBar, theme: AppTheme) {
        val ctx = seekBar.context
        val trackH = dp(ctx, 6).coerceAtLeast(4)
        val track = rounded(withAlpha(theme.textSecondary, 70), 100f)
        track.setSize(0, trackH)
        val fill = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(theme.accent, theme.accentSecondary)
        ).apply {
            cornerRadius = dpF(ctx, 100f)
            setSize(0, trackH)
        }
        val clip = ClipDrawable(fill, Gravity.START, 10000)
        val layer = LayerDrawable(arrayOf(track, clip))
        layer.setId(0, android.R.id.background)
        layer.setId(1, android.R.id.progress)
        seekBar.progressDrawable = layer
        seekBar.thumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(theme.playing)
            setStroke(dp(ctx, 2).coerceAtLeast(1), withAlpha(0xFFFFFFFF.toInt(), 235))
            setSize(dp(ctx, 18), dp(ctx, 18))
        }
        seekBar.thumbOffset = 0
        seekBar.splitTrack = false
        try {
            seekBar.progressTintList = null
            seekBar.thumbTintList = null
            seekBar.progressBackgroundTintList = null
        } catch (_: Exception) {
        }
    }

    /** Soft drop shadow for text sitting on top of album artwork. */
    fun liftText(view: TextView, radiusDp: Float = 8f) {
        view.setShadowLayer(dpF(view.context, radiusDp), 0f, dpF(view.context, 2f), 0xCC000000.toInt())
        view.setPadding(dp(view.context, 2), dp(view.context, 2), dp(view.context, 2), dp(view.context, 2))
    }

    fun applyWindow(activity: Activity, theme: AppTheme) {
        try {
            activity.window.statusBarColor = blend(theme.background, theme.accent, 0.10f)
            activity.window.navigationBarColor = theme.backgroundEnd
            activity.window.decorView.background = screenBackground(theme)
        } catch (_: Exception) {
        }
    }

    fun applyCoverShape(view: ImageView, theme: AppTheme, cornerDp: Float = 22f) {
        val shape = theme.coverShape
        view.clipToOutline = true
        view.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, outline: android.graphics.Outline) {
                val w = v.width
                val h = v.height
                if (w <= 0 || h <= 0) return
                when (shape) {
                    AppTheme.COVER_CIRCLE -> outline.setOval(0, 0, w, h)
                    AppTheme.COVER_SQUARE -> outline.setRect(0, 0, w, h)
                    else -> {
                        val r = dpF(v.context, cornerDp)
                        outline.setRoundRect(0, 0, w, h, r)
                    }
                }
            }
        }
        view.invalidateOutline()
    }
}
