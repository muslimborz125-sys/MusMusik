package com.musmusik.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.Resources
import android.view.View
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

object ThemeUi {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun dpF(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    fun gradient(start: Int, end: Int, orientation: GradientDrawable.Orientation =
        GradientDrawable.Orientation.TOP_BOTTOM): GradientDrawable =
        GradientDrawable(orientation, intArrayOf(start, end))

    fun screenBackground(theme: AppTheme): Drawable =
        gradient(theme.background, theme.backgroundEnd)

    fun playerBackground(theme: AppTheme): Drawable {
        return when (theme.playerStyle) {
            AppTheme.STYLE_SOLID -> GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(theme.playerBackground)
            }
            AppTheme.STYLE_GLASS -> gradient(
                blend(theme.playerBackground, theme.surface, 0.25f),
                blend(theme.playerBackgroundEnd, theme.accent, 0.12f)
            )
            else -> gradient(theme.playerBackground, theme.playerBackgroundEnd)
        }
    }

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

    /** Bright gradient + accent border for the currently playing track row. */
    fun playingRowBackground(theme: AppTheme, context: Context): Drawable {
        val start = withAlpha(theme.playing, if (theme.glow) 86 else 62)
        val end = withAlpha(theme.accentSecondary, if (theme.glow) 42 else 24)
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(start, end)
        ).apply {
            cornerRadius = dpF(context, 14f)
            setStroke(dpF(context, if (theme.glow) 2f else 1f).toInt().coerceAtLeast(1),
                withAlpha(theme.playing, if (theme.glow) 235 else 150))
        }
    }

    fun normalRowBackground(theme: AppTheme, context: Context): Drawable =
        rounded(withAlpha(theme.surface, 150), 14f)

    fun playlistMoodBackground(color: Int, theme: AppTheme, context: Context): Drawable =
        rounded(color, 16f, withAlpha(theme.accent, 160), 1.5f)

    fun rounded(
        color: Int,
        radiusDp: Float,
        strokeColor: Int? = null,
        strokeWidthDp: Float = 0f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = radiusDp * Resources.getSystem().displayMetrics.density
        if (strokeColor != null && strokeWidthDp > 0f) {
            setStroke((strokeWidthDp * Resources.getSystem().displayMetrics.density).toInt().coerceAtLeast(1), strokeColor)
        }
    }

    /** Background for wide text buttons. */
    fun buttonBackground(theme: AppTheme, context: Context, primary: Boolean = true): Drawable {
        val color = if (primary) theme.buttonBg else theme.surface
        val radius = when (theme.buttonShape) {
            AppTheme.SHAPE_CIRCLE -> 24f
            AppTheme.SHAPE_SQUARE -> 2f
            else -> 12f
        }
        val base = rounded(color, radius)
        val rippleColor = withAlpha(theme.accent, 90)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), base, null)
    }

    /** Background for square ImageButtons: real circle when circle shape selected. */
    fun iconButtonBackground(theme: AppTheme, context: Context, accentFill: Boolean = false): Drawable {
        val color = if (accentFill) theme.accent else theme.buttonBg
        val base = GradientDrawable().apply {
            when (theme.buttonShape) {
                AppTheme.SHAPE_CIRCLE -> shape = GradientDrawable.OVAL
                AppTheme.SHAPE_SQUARE -> {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(context, 3f)
                }
                else -> {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(context, 14f)
                }
            }
            setColor(color)
        }
        return RippleDrawable(ColorStateList.valueOf(withAlpha(theme.buttonIcon, 70)), base, null)
    }

    fun styleTextButton(button: Button, theme: AppTheme, primary: Boolean = true) {
        button.background = buttonBackground(theme, button.context, primary)
        button.setTextColor(if (primary) theme.buttonIcon else theme.textPrimary)
    }

    fun styleIconButton(button: ImageButton, theme: AppTheme, accentFill: Boolean = false) {
        button.background = iconButtonBackground(theme, button.context, accentFill)
        button.imageTintList = ColorStateList.valueOf(if (accentFill) theme.buttonIcon else theme.buttonIcon)
    }

    fun styleScreen(root: View, theme: AppTheme) {
        root.background = screenBackground(theme)
    }

    fun styleInput(edit: EditText, theme: AppTheme) {
        edit.background = rounded(theme.surface, 10f)
        edit.setTextColor(theme.textPrimary)
        edit.setHintTextColor(withAlpha(theme.textSecondary, 190))
    }

    fun styleSpinner(spinner: Spinner, theme: AppTheme) {
        spinner.background = rounded(theme.surface, 10f)
    }

    fun styleText(view: TextView, color: Int) {
        view.setTextColor(color)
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
