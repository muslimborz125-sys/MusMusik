package com.musmusik.app

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ListView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject

object ThemeManager {
    private const val PREFS = "musmusik"
    private const val KEY_ID = "theme_id"
    private const val KEY_LIBRARY = "library_theme_id"
    private const val KEY_CUSTOM = "custom_themes_json"
    private const val KEY_OVERRIDES = "theme_overrides_json"
    private const val KEY_FAVORITES = "theme_favorites"

    fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun customThemes(context: Context): List<AppTheme> =
        ThemeJson.listFromJson(prefs(context).getString(KEY_CUSTOM, null))

    fun allThemes(context: Context): List<AppTheme> =
        StandardDesign.all(context) + ThemeCatalog.presets + customThemes(context)

    fun themesInCategory(context: Context, category: String): List<AppTheme> =
        when (category) {
            ThemeCatalog.CUSTOM_CATEGORY -> customThemes(context)
            ThemeCatalog.FAVORITES_CATEGORY -> {
                val fav = favoriteThemes(context)
                allThemes(context).filter { it.id in fav }
            }
            else -> ThemeCatalog.inCategory(category)
        }

    fun activeId(context: Context): String =
        prefs(context).getString(KEY_ID, null) ?: StandardDesign.SYSTEM

    fun baseTheme(context: Context): AppTheme {
        val id = activeId(context)
        if (id.isNotBlank()) {
            StandardDesign.byId(context, id)?.let { return it }
            ThemeCatalog.byId(id)?.let { return it }
            customThemes(context).firstOrNull { it.id == id }?.let { return it }
        }
        return ThemeCatalog.presets.first()
    }

    fun current(context: Context): AppTheme = applyOverrides(baseTheme(context), overrides(context))

    fun libraryId(context: Context): String? = prefs(context).getString(KEY_LIBRARY, null)

    fun setLibrary(context: Context, id: String?) {
        prefs(context).edit().putString(KEY_LIBRARY, id).apply()
    }

    fun libraryComponent(key: String) = key == "libraryLayout" || key == "miniStyle"

    fun libraryBase(context: Context): AppTheme {
        val id = libraryId(context) ?: return baseTheme(context)
        return StandardDesign.byId(context, id) ?: ThemeCatalog.byId(id)
            ?: customThemes(context).firstOrNull { it.id == id } ?: baseTheme(context)
    }

    fun library(context: Context): AppTheme {
        val mix = overrides(context)
        return applyOverrides(libraryBase(context),
            if (libraryId(context) == null) mix else mix.filterKeys(::libraryComponent))
    }

    fun clearPlayerOverrides(context: Context) {
        if (libraryId(context) == null) return clearOverrides(context)
        val keep = overrides(context).filterKeys(::libraryComponent)
        prefs(context).edit().putString(KEY_OVERRIDES, JSONObject(keep).toString()).apply()
    }

    fun setActive(context: Context, id: String) {
        prefs(context).edit().putString(KEY_ID, id).apply()
    }

    // ---- Independent component overrides ("visual mix & match") ----
    fun overrides(context: Context): Map<String, String> {
        val raw = prefs(context).getString(KEY_OVERRIDES, null) ?: return emptyMap()
        return try {
            val o = JSONObject(raw)
            val out = LinkedHashMap<String, String>()
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = o.optString(k, "")
                if (v.isNotBlank()) out[k] = v
            }
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun setOverride(context: Context, key: String, value: String?) {
        val map = overrides(context).toMutableMap()
        if (value.isNullOrBlank()) map.remove(key) else map[key] = value
        val o = JSONObject()
        for ((k, v) in map) o.put(k, v)
        prefs(context).edit().putString(KEY_OVERRIDES, o.toString()).apply()
    }

    fun clearOverrides(context: Context) {
        prefs(context).edit().remove(KEY_OVERRIDES).apply()
    }

    fun applyOverrides(theme: AppTheme, map: Map<String, String>): AppTheme {
        if (map.isEmpty()) return theme
        var t = theme
        map["playerLayout"]?.let { t = t.copy(playerLayout = it) }
        map["progressStyle"]?.let { t = t.copy(progressStyle = it) }
        map["visualizer"]?.let { t = t.copy(visualizer = it) }
        map["coverSize"]?.let { t = t.copy(coverSize = it) }
        map["controlsAlign"]?.let { t = t.copy(controlsAlign = it) }
        map["controlFinish"]?.let { t = t.copy(controlFinish = it) }
        map["buttonShape"]?.let { t = t.copy(buttonShape = it) }
        map["density"]?.let { t = t.copy(density = it) }
        map["coverStyle"]?.let { t = t.copy(coverStyle = it) }
        map["animationStyle"]?.let { t = t.copy(animationStyle = it) }
        map["backgroundStyle"]?.let { t = t.copy(backgroundStyle = it, imageUri = "") }
        map["cardStyle"]?.let { t = t.copy(cardStyle = it) }
        map["libraryLayout"]?.let { t = t.copy(libraryLayout = it) }
        map["typography"]?.let { t = t.copy(typography = it) }
        map["controlsPosition"]?.let { t = t.copy(controlsPosition = it) }
        map["miniStyle"]?.let { t = t.copy(miniStyle = it) }
        map["decoration"]?.let { t = t.copy(decoration = it, showDecorations = true,
            showParticles = it in listOf("rain", "stars", "petals") || t.showParticles) }
        map["texture"]?.let { t = t.copy(texture = it) }
        return t
    }

    // ---- Favourite presets ----
    fun favoriteThemes(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun toggleFavorite(context: Context, id: String): Boolean {
        val set = favoriteThemes(context).toMutableSet()
        val nowFav = if (id in set) { set.remove(id); false } else { set.add(id); true }
        prefs(context).edit().putStringSet(KEY_FAVORITES, set).apply()
        return nowFav
    }

    // ---- Custom themes ----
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
        val themes = customThemes(context)
        if (themes.none { it.id == id }) return
        val edit = prefs(context).edit()
            .putString(KEY_CUSTOM, ThemeJson.listToJson(themes.filterNot { it.id == id }))
            .putStringSet(KEY_FAVORITES, favoriteThemes(context) - id)
        if (libraryId(context) == id) edit.remove(KEY_LIBRARY)
        if (activeId(context) == id) {
            edit.putString(KEY_ID, ThemeCatalog.presets.first().id).remove(KEY_OVERRIDES)
        }
        edit.apply()
    }

    fun exportTheme(theme: AppTheme): String = theme.toJson().toString(2)

    fun importTheme(raw: String): AppTheme? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return null
        return try {
            ThemeJson.fromJson(JSONObject(trimmed))?.copy(custom = true, category = ThemeCatalog.CUSTOM_CATEGORY)
        } catch (e: Exception) {
            null
        }
    }
}

/** Global appearance / performance preferences. */
object AppearanceSettings {
    private fun prefs(context: Context) = ThemeManager.prefs(context)

    fun performanceMode(context: Context): Boolean =
        prefs(context).getBoolean("performance_mode", false)

    fun setPerformanceMode(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("performance_mode", on).apply()
    }

    fun reduceMotion(context: Context): Boolean =
        prefs(context).getBoolean("reduce_motion", false)

    fun setReduceMotion(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("reduce_motion", on).apply()
    }

    fun dynamicCover(context: Context): Boolean =
        prefs(context).getBoolean("dynamic_cover_colors", false)

    fun setDynamicCover(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("dynamic_cover_colors", on).apply()
    }

    fun visualizerEnabled(context: Context): Boolean =
        prefs(context).getBoolean("visualizer_enabled", true)

    fun setVisualizerEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("visualizer_enabled", on).apply()
    }

    fun systemAnimationsDisabled(context: Context): Boolean = try {
        val scale = android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        )
        scale == 0f
    } catch (_: Exception) {
        false
    }

    fun animationsOff(context: Context, theme: AppTheme): Boolean =
        reduceMotion(context) || systemAnimationsDisabled(context) ||
            theme.animationStyle == AppTheme.ANIM_OFF || !theme.animate

    fun effectsOff(context: Context): Boolean = performanceMode(context)
}

/**
 * Premium visual toolkit shared by every screen.
 *
 * The look is built from layered procedural art, glass surfaces, accent
 * borders and geometry derived from the active [AppTheme], so every one of
 * the 50 presets (and any custom theme) instantly gets a distinct, polished
 * appearance.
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

    /** Retain the requested hue while lifting contrast against the actual surface. */
    fun readable(requested: Int, background: Int, minimum: Double = 4.5): Int {
        val bg = withAlpha(background, 255)
        if (androidx.core.graphics.ColorUtils.calculateContrast(requested, bg) >= minimum) return requested
        val target = if (androidx.core.graphics.ColorUtils.calculateLuminance(bg) > .179) Color.BLACK else Color.WHITE
        for (i in 1..10) {
            val proposed = blend(withAlpha(requested, 255), target, i / 10f)
            if (androidx.core.graphics.ColorUtils.calculateContrast(proposed, bg) >= minimum) return proposed
        }
        return target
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

    fun cornerRadius(theme: AppTheme, baseDp: Float): Float {
        val shapeScale = when (theme.cardStyle) {
            AppTheme.CARD_SHARP -> 0.18f
            AppTheme.CARD_OUTLINE -> 0.55f
            AppTheme.CARD_MAGAZINE -> 0.25f
            AppTheme.CARD_TICKET -> 0.7f
            AppTheme.CARD_PILL -> 1.65f
            AppTheme.CARD_FLAT -> 0.75f
            AppTheme.CARD_SOLID -> 0.85f
            else -> 1f
        }
        return (baseDp * theme.cornerScale * shapeScale).coerceAtMost(if (baseDp >= 80f) 60f else 32f)
    }

    fun typeface(theme: AppTheme, bold: Boolean = false, context: Context? = null): Typeface {
        if (!bold && KeyArt.supports(theme) && theme.typography in listOf(AppTheme.FONT_SERIF,AppTheme.FONT_DISPLAY))
            return Typeface.create("sans-serif", Typeface.NORMAL)
        val res = when (theme.typography) {
            AppTheme.FONT_DISPLAY -> R.font.prata
            AppTheme.FONT_ROUNDED -> R.font.marmelad
            "russo" -> R.font.russoone
            else -> null
        }
        // Keep fine letterforms intact at title sizes. ResourcesCompat also
        // caches the local resources on API 24/25.
        if (context != null && res != null) {
            val face = androidx.core.content.res.ResourcesCompat.getFont(context, res)
            if (face != null) return face
        }
        val family = when (theme.typography) {
            AppTheme.FONT_SERIF, AppTheme.FONT_DISPLAY -> "serif"
            AppTheme.FONT_MONO -> "monospace"
            AppTheme.FONT_CONDENSED -> "sans-serif-condensed"
            AppTheme.FONT_ROUNDED -> "sans-serif-medium"
            "russo" -> "sans-serif-black"
            else -> "sans-serif"
        }
        return Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    fun applyTypeface(view: TextView, theme: AppTheme, bold: Boolean = false) {
        view.typeface = typeface(theme, bold, view.context)
    }

    fun screenBackground(context: Context?, theme: AppTheme): Drawable =
        ArtBackgroundDrawable(context, theme)

    /** Legacy overload used across screens; still renders full art direction. */
    fun screenBackground(theme: AppTheme): Drawable =
        ArtBackgroundDrawable(null, theme)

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

    /** Card surface respecting the theme's card language. */
    fun glassCard(
        theme: AppTheme,
        radiusDp: Float = 22f,
        borderAlpha: Int = 52,
        strong: Boolean = false
    ): GradientDrawable {
        val radius = cornerRadius(theme, radiusDp) * globalDensity()
        val surface = when (theme.cardStyle) {
            AppTheme.CARD_FLAT, AppTheme.CARD_SOLID -> theme.surface
            AppTheme.CARD_OUTLINE -> withAlpha(theme.surface, 110)
            AppTheme.CARD_SHARP -> withAlpha(theme.surface, 235)
            else -> theme.surface
        }
        val drawable = when (theme.cardStyle) {
            AppTheme.CARD_FLAT -> GradientDrawable().apply { setColor(withAlpha(surface, if (strong) 221 else 177)) }
            AppTheme.CARD_SOLID -> GradientDrawable().apply { setColor(withAlpha(surface, 255)) }
            AppTheme.CARD_GLASS -> lens(theme, radiusDp)
            AppTheme.CARD_TICKET -> gradient(theme.surface, blend(theme.surface, theme.accent, .10f))
            AppTheme.CARD_SHARP -> gradient(theme.surface, blend(theme.surface, theme.backgroundEnd, .28f))
            AppTheme.CARD_PILL -> gradient(blend(theme.surface, theme.accent, .10f), theme.surface,
                GradientDrawable.Orientation.LEFT_RIGHT)
            AppTheme.CARD_OUTLINE -> GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(withAlpha(theme.surface, if (strong) 175 else 106))
            }
            AppTheme.CARD_MAGAZINE -> GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(blend(theme.surface, theme.background, 0.25f))
            }
            AppTheme.CARD_ELEVATED -> threeColor(
                intArrayOf(
                    blend(theme.surface, 0xFFFFFFFF.toInt(), if (strong) 0.18f else 0.12f),
                    theme.surface,
                    blend(theme.surface, theme.background, 0.22f)
                ),
                GradientDrawable.Orientation.TL_BR
            )
            else -> threeColor(
                intArrayOf(
                    blend(theme.surface, 0xFFFFFFFF.toInt(), if (strong) 0.14f else 0.085f),
                    theme.surface,
                    blend(theme.surface, theme.background, 0.32f)
                ),
                GradientDrawable.Orientation.TL_BR
            )
        }
        drawable.cornerRadius = radius
        if (theme.cardStyle == AppTheme.CARD_TICKET) {
            drawable.setStroke((globalDensity() * 1.15f).toInt().coerceAtLeast(1),
                withAlpha(theme.accent, 182), globalDensity() * 4f, globalDensity() * 3f)
            return drawable
        }
        if (theme.cardStyle == AppTheme.CARD_GLASS) return drawable
        val strokeWidth = when (theme.cardStyle) {
            AppTheme.CARD_OUTLINE -> 1.6f
            AppTheme.CARD_MAGAZINE -> 0f
            AppTheme.CARD_FLAT, AppTheme.CARD_SOLID -> 0f
            else -> 1f
        }
        if (strokeWidth > 0f) {
            drawable.setStroke(
                (strokeWidth * globalDensity()).toInt().coerceAtLeast(1),
                withAlpha(theme.accent, when (theme.cardStyle) {
                    AppTheme.CARD_OUTLINE -> (borderAlpha + 70).coerceAtMost(220)
                    AppTheme.CARD_FLAT -> 22
                    else -> borderAlpha
                })
            )
        }
        return drawable
    }

    fun lens(t: AppTheme, radiusDp: Float, open: Boolean = false): GradientDrawable {
        val d = globalDensity()
        val base = if (open) 99 else 212
        return threeColor(intArrayOf(
            withAlpha(blend(t.surface, Color.WHITE, .24f), base + 26),
            withAlpha(t.surface, base),
            withAlpha(blend(t.surface, t.accentSecondary, .12f), base + 12)
        )).apply {
            cornerRadius = radiusDp * d
            setStroke(d.toInt().coerceAtLeast(1), withAlpha(Color.WHITE, 94))
        }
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
            cornerRadius = cornerRadius(theme, radiusDp) * globalDensity()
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
            cornerRadius = cornerRadius(theme, radiusDp) * globalDensity()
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

    fun playingRowBackground(theme: AppTheme, context: Context): Drawable {
        if (theme.isStandard) return rounded(blend(theme.background, theme.accent, .10f), 14f)
        if (KeyArt.supports(theme)) {
            val color = if (theme.controlFinish == "malachite") theme.accentSecondary else theme.accent
            val radius = when (theme.controlFinish) {
                "swiss","bauhaus","pixel","cad","cement","noir","pigment","glitch" -> 0f
                "pebble","sakura","glaze","crystal","pearl","toffee" -> 23f
                "deco","lathe","letterpress","leather","album","obsidian","satellite","bakelite","marble" -> 6f
                "seafoam","velvet" -> 19f
                else -> 12f
            }
            if (theme.controlFinish=="swiss" || theme.controlFinish=="matte")
                return rounded(blend(theme.background,color,.064f),0f)
            if (theme.controlFinish in listOf("wood","sandstone","obsidian","amber","plasma","frost","impasto","wash","filigree","tunnel","uv","sign")) return gradient(
                blend(theme.background,color,.19f),withAlpha(theme.surface,95),
                GradientDrawable.Orientation.LEFT_RIGHT
            ).apply { cornerRadius=dpF(context,14f) }
            return rounded(blend(theme.background,color,.105f),radius,withAlpha(color,if (theme.stoneSplit) 188 else 77),1f)
        }
        val surface = blend(theme.surface, theme.accent,.09f)
        val active = gradient(blend(surface,theme.accent,.09f),surface,GradientDrawable.Orientation.LEFT_RIGHT)
        active.cornerRadius = dpF(context,cornerRadius(theme,15f))
        active.setStroke(dp(context,1),withAlpha(theme.accent,135))
        return active
    }

    fun normalRowBackground(theme: AppTheme, context: Context): Drawable {
        val row = glassCard(theme,13f,39,strong=true)
        if(theme.libraryLayout=="minimal") row.setColor(withAlpha(theme.surface,180))
        return row
    }

    fun styleRowMenu(view: ImageView, theme: AppTheme, active: Boolean) {
        view.background = null
        view.imageTintList = ColorStateList.valueOf(trackInk(theme,active,detail=true))
        view.isSoundEffectsEnabled = false
    }

    fun trackInk(t: AppTheme,playing: Boolean,detail: Boolean = false): Int {
        val bg = if(playing) blend(t.surface,t.accent,.12f) else t.surface
        val color = when {
            detail -> t.textSecondary
            playing -> t.playing
            else -> t.textPrimary
        }
        return readable(color,bg)
    }

    fun miniBackground(t: AppTheme): GradientDrawable {
        val radius = when (t.miniStyle) { "strip" -> 3f; "float" -> 32f; "sleeve" -> 12f; else -> 20f }
        if (KeyArt.supports(t)) {
            val end = when (t.controlFinish) {
                "washi","lamplight" -> blend(t.background,t.accent,.11f)
                "seafoam" -> blend(t.background,t.accent,.21f)
                "petals" -> blend(t.background,t.accent,.12f)
                "deco" -> 0xff13110f.toInt()
                "velvet" -> blend(t.surface,0xff82142c.toInt(),.29f)
                "ivory","letterpress" -> blend(t.surface,Color.WHITE,.44f)
                "bubble" -> blend(t.surface,t.accent,.17f)
                "wood" -> blend(t.background,t.surface,.51f)
                "leaf" -> blend(t.surface,t.accentSecondary,.10f)
                "sandstone" -> blend(t.background,t.accent,.19f)
                "sakura" -> blend(t.surface,t.accent,.08f)
                "pebble" -> blend(t.surface,t.background,.28f)
                "swiss","matte","mercury","glitch","noir","cad","cement" -> t.backgroundEnd
                "lead","satellite","sign","prism","dash","pigment","glaze" -> blend(t.surface,t.accentSecondary,.16f)
                "obsidian","frost","tunnel","amber","plasma","pearl","wash","fiber","crystal" -> blend(t.surface,t.accent,.20f)
                "toffee","album","marble","cashmere","sumi" -> blend(t.surface,Color.WHITE,.23f)
                "bakelite","patina","leather","filigree" -> blend(t.surface,t.accent,.09f)
                else -> t.surface
            }
            val keyline = if(t.controlFinish=="malachite") t.accentSecondary else t.accent
            val alpha = if (t.miniStyle=="glass") 221 else 255
            return gradient(withAlpha(end,alpha),withAlpha(t.background,alpha),
                GradientDrawable.Orientation.LEFT_RIGHT).apply {
                val dense=globalDensity()
                val angular=t.controlFinish in listOf("bakelite","pixel","glitch","cad","cement","noir","pigment","leather","album")
                cornerRadius = (if(angular) minOf(radius,5f) else radius) * dense
                val width=dense.toInt().coerceAtLeast(1)
                if (t.controlFinish=="cashmere") setStroke(width,withAlpha(keyline,152),4*dense,3*dense)
                else if (t.miniStyle != "strip") setStroke(width,withAlpha(keyline,if(t.controlFinish=="leather") 152 else 89))
            }
        }
        return when (t.miniStyle) {
            "dock" -> rounded(blend(t.surface, t.accent, .065f), 18f, withAlpha(t.accent, 48), 1f)
            "glass" -> lens(t, radius)
            "gradient" -> gradient(blend(t.surface, t.accent, .31f), blend(t.surface, t.accentSecondary, .19f),
                GradientDrawable.Orientation.LEFT_RIGHT).apply { cornerRadius = radius * globalDensity() }
            "float" -> rounded(blend(t.surface, t.background, .3f), radius, withAlpha(t.textPrimary, 46), 1f)
            "sleeve" -> rounded(t.surface, radius, withAlpha(t.accent, 92), 1f)
            "pulse" -> rounded(blend(t.surface, t.accent, .09f), radius, withAlpha(t.accent, 118), 1f)
            else -> rounded(t.background, radius, withAlpha(t.textSecondary, 69), 1f)
        }
    }

    fun styleMini(bar: View, image: ImageView, name: TextView, t: AppTheme) {
        val style = t.miniStyle
        val compact = bar.resources.configuration.screenWidthDp <= 360 || bar.resources.configuration.fontScale >= 1.3f
        val size = when (style) {
            "strip" -> 34
            "sleeve" -> if (compact) 44 else 56
            else -> if (compact) 38 else 44
        }
        val pad = if (compact) 5 else when (style) {
            "strip" -> 4
            "sleeve" -> 6
            else -> 9
        }
        bar.setPadding(dp(bar.context, pad), dp(bar.context, pad), dp(bar.context, pad), dp(bar.context, pad + 3))
        image.layoutParams = image.layoutParams.apply {
            width = dp(bar.context, size)
            height = width
        }
        name.textSize = if (style == "strip") 13f else 15f
        name.typeface = typeface(t, true, bar.context)
        name.maxLines = 1
        (bar as? MiniPlayerBar)?.style(t)
        name.ellipsize = android.text.TextUtils.TruncateAt.END
        bar.background = miniBackground(t)
        bar.elevation = if (style == "float") dpF(bar.context, 8f) else 0f
        bar.clipToOutline = true
    }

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
            cornerRadius = cornerRadius(theme, 16f) * density
            setStroke(
                (1.2f * density).toInt().coerceAtLeast(1),
                withAlpha(0xFFFFFFFF.toInt(), 76)
            )
        }
    }

    fun buttonBackground(theme: AppTheme, context: Context, primary: Boolean = true): Drawable {
        if (Atelier.custom(theme.controlFinish)) return RippleDrawable(
            ColorStateList.valueOf(withAlpha(MaterialFace.symbol(theme,primary),55)), MaterialFace(theme,primary),null)
        val radius = when (theme.buttonShape) {
            AppTheme.SHAPE_CIRCLE -> 28f
            AppTheme.SHAPE_SQUARE -> 7f
            else -> 17f
        }
        val base = if (theme.isStandard && theme.controlFinish == "ink")
            rounded(if (primary) theme.buttonBg else blend(theme.surface, theme.textPrimary, .06f), radius)
        else if (primary) primaryGradient(theme, radius)
        else glassCard(theme, radius, 62, strong = true)
        return RippleDrawable(ColorStateList.valueOf(withAlpha(theme.accent, 110)), base, null)
    }

    /** Background for square ImageButtons: circle/rounded/square from theme. */
    fun iconButtonBackground(theme: AppTheme, context: Context, accentFill: Boolean = false): Drawable {
        if (Atelier.custom(theme.controlFinish)) return buttonBackground(theme,context,accentFill)
        val base = GradientDrawable()
        when (theme.buttonShape) {
            AppTheme.SHAPE_CIRCLE -> base.shape = GradientDrawable.OVAL
            AppTheme.SHAPE_SQUARE -> {
                base.shape = GradientDrawable.RECTANGLE
                base.cornerRadius = dpF(context, 5f) * theme.cornerScale
            }
            else -> {
                base.shape = GradientDrawable.RECTANGLE
                base.cornerRadius = dpF(context, 17f) * theme.cornerScale
            }
        }
        if (accentFill) {
            val control = theme.buttonBg
            val finish = when (theme.playerLayout) {
                StudioCollection.DECK -> intArrayOf(blend(control, Color.WHITE, .52f), control, blend(control, Color.BLACK, .22f))
                StudioCollection.REACTOR -> intArrayOf(control, blend(control, theme.accentSecondary, .42f))
                StudioCollection.TYPE -> intArrayOf(control, control)
                else -> intArrayOf(control, blend(control, theme.accentSecondary, .19f))
            }
            base.setColors(finish)
            base.orientation = GradientDrawable.Orientation.TL_BR
            base.setStroke(
                dpF(context, 1f).toInt().coerceAtLeast(1),
                withAlpha(0xFFFFFFFF.toInt(), 55)
            )
        } else {
            if (theme.playerLayout == StudioCollection.DECK) {
                base.setColors(intArrayOf(blend(theme.surface, theme.textPrimary, .16f), theme.surface))
                base.setStroke(1, withAlpha(theme.textPrimary, 55))
            } else {
                base.setColor(Color.TRANSPARENT)
            }
        }
        return RippleDrawable(ColorStateList.valueOf(withAlpha(theme.accent, 100)), base, null)
    }

    fun styleTextButton(button: Button, theme: AppTheme, primary: Boolean = true) {
        button.backgroundTintList = null
        button.background = buttonBackground(theme, button.context, primary)
        button.setTextColor(
            if (Atelier.custom(theme.controlFinish)) MaterialFace.symbol(theme,primary)
            else if (primary) readable(theme.buttonIcon, theme.accent) else readable(theme.textPrimary, theme.surface)
        )
        button.typeface = typeface(theme, true, button.context)
        button.letterSpacing = when (theme.typography) {
            AppTheme.FONT_MONO -> 0.08f
            AppTheme.FONT_DISPLAY -> 0.04f
            else -> 0.02f
        }
        button.elevation = if (theme.glow && theme.cardStyle != AppTheme.CARD_FLAT) {
            dpF(button.context, if (primary) 4f else 1f)
        } else 0f
    }

    fun styleIconButton(
        button: ImageButton,
        theme: AppTheme,
        accentFill: Boolean = false,
        iconTint: Int? = null
    ) {
        if (KeyArt.supports(theme) && button !is PlayerButton && !accentFill) {
            button.background = android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(withAlpha(theme.accent,60)),null,circle(Color.WHITE))
            button.imageTintList = ColorStateList.valueOf(readable(iconTint ?: theme.textPrimary,theme.background))
            button.elevation = 0f
            return
        }
        if (Atelier.custom(theme.controlFinish)) {
            Transport.apply(button,theme,accentFill)
            if (iconTint != null) button.imageTintList = ColorStateList.valueOf(MaterialFace.symbol(theme,accentFill,iconTint))
            return
        }
        if (button is PlayerButton) button.finish = null
        button.background = iconButtonBackground(theme, button.context, accentFill)
        val tint = iconTint ?: if (!accentFill) theme.textPrimary else {
            val delta = kotlin.math.abs(ThemeCustomization.luminance(theme.buttonIcon) - ThemeCustomization.luminance(theme.buttonBg))
            if (delta >= .42) theme.buttonIcon else ThemeCustomization.contrastText(theme.buttonBg)
        }
        button.imageTintList = ColorStateList.valueOf(tint)
        button.elevation = if (theme.glow && accentFill) dpF(button.context, 3f) else 0f
    }

    fun chipBackground(theme: AppTheme, selected: Boolean): Drawable =
        if (Atelier.custom(theme.controlFinish)) MaterialFace(theme,selected)
        else if (selected) primaryGradient(theme, 100f)
        else glassCard(theme, 100f, 40)

    fun styleChip(view: TextView, theme: AppTheme, selected: Boolean) {
        view.background = chipBackground(theme, selected)
        view.setTextColor(
            if (Atelier.custom(theme.controlFinish)) MaterialFace.symbol(theme,selected)
            else if (selected) readable(theme.buttonIcon, theme.accent) else readable(theme.textSecondary, theme.surface)
        )
        view.typeface = typeface(theme, true, view.context)
        view.elevation = if (selected && theme.glow) dpF(view.context, 3f) else 0f
    }

    fun styleTab(view: TextView, theme: AppTheme, selected: Boolean) {
        view.background = when {
            !selected -> null
            theme.isStandard -> rounded(blend(theme.background, theme.accent, .16f), 14f)
            KeyArt.supports(theme) -> rounded(blend(theme.background,theme.accent,.17f),
                if(theme.controlFinish in listOf("deco","lathe","swiss","bauhaus","letterpress")) 5f else 30f)
            Atelier.custom(theme.controlFinish) -> MaterialFace(theme,false)
            else -> rounded(withAlpha(theme.accent,36),cornerRadius(theme,14f))
        }
        view.setTextColor(if (theme.isStandard && selected) readable(theme.accent,blend(theme.background, theme.accent, .16f))
            else if (KeyArt.supports(theme)) readable(if(selected) theme.textPrimary else theme.textSecondary,theme.background,6.0)
            else if (selected && Atelier.custom(theme.controlFinish)) MaterialFace.symbol(theme,false)
            else readable(if(selected) theme.textPrimary else theme.textSecondary,theme.background))
        view.typeface = typeface(theme, selected, view.context)
        view.isSelected = selected
        view.letterSpacing = .01f
        view.elevation = 0f
    }

    fun styleScreen(root: View, theme: AppTheme) {
        root.background = screenBackground(root.context, theme)
    }

    fun styleInput(edit: EditText, theme: AppTheme) {
        edit.background = if (theme.isStandard) rounded(blend(theme.background, theme.textPrimary, .065f), 14f)
            else glassCard(theme, 16f, 55, strong = true)
        val fieldSurface = if (theme.isStandard) blend(theme.background, theme.textPrimary, .065f) else theme.surface
        edit.setTextColor(readable(theme.textPrimary, fieldSurface))
        edit.setHintTextColor(readable(theme.textSecondary, fieldSurface))
        edit.typeface = typeface(theme, false, edit.context)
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
        view.elevation = if (elevated && theme.glow && theme.cardStyle != AppTheme.CARD_FLAT) {
            dpF(view.context, if (hero) 6f else 2.5f)
        } else 0f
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
        val endPad = if (list.isFastScrollEnabled) 24 else 12
        list.setPaddingRelative(dp(list.context, 12), dp(list.context, 4), dp(list.context, endPad), dp(list.context, 10))
        list.scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
    }

    /** Gradient progress track and luminous thumb for the player (legacy SeekBar). */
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
            activity.window.statusBarColor = theme.background
            activity.window.navigationBarColor = theme.backgroundEnd
            val bars = androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            bars.isAppearanceLightStatusBars = ThemeCustomization.luminance(activity.window.statusBarColor) > 0.48
            bars.isAppearanceLightNavigationBars = ThemeCustomization.luminance(theme.backgroundEnd) > 0.48
            // Screens draw their background with a live BackgroundView; keep the
            // decor layer transparent so art is never rendered twice.
            activity.window.decorView.setBackgroundColor(Color.TRANSPARENT)
        } catch (_: Exception) {
        }
    }

    fun applyCoverShape(view: ImageView, theme: AppTheme, cornerDp: Float = 22f) {
        val shape = when (theme.coverStyle) {
            AppTheme.COVER_STYLE_CIRCLE, AppTheme.COVER_STYLE_VINYL -> AppTheme.COVER_CIRCLE
            AppTheme.COVER_STYLE_PLAIN, AppTheme.COVER_STYLE_CINEMA, AppTheme.COVER_STYLE_ART_PIXEL -> AppTheme.COVER_SQUARE
            else -> AppTheme.COVER_ROUNDED
        }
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
                        val r = dpF(v.context, cornerDp * theme.cornerScale)
                        outline.setRoundRect(0, 0, w, h, r)
                    }
                }
            }
        }
        view.invalidateOutline()
    }

    /** Themed placeholder artwork for rows/cards without embedded covers. */
    fun placeholderDrawable(theme: AppTheme, seedText: String): Drawable =
        PlaceholderArtDrawable(theme, seedText)
}
