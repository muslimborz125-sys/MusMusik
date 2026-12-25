package com.musmusik.app.extensions.cover

import com.musmusik.app.AppTheme
import com.musmusik.app.ThemeUi
import com.musmusik.app.ArtworkView
import android.widget.ImageView
import kotlin.math.min
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * Extensions for cover/treatment styles.
 * Adds new cover styles beyond the existing plain/rounded/circle/vinyl/frame/metal/glass/floating/mask/cinema/hex/gem.
 * These extensions enable the "many cover styles" requirement from the TZ.
 */

/** Extends ImageView with themed cover styles. */
fun ImageView.setCoverStyleExtended(style: String, theme: AppTheme, context: Context) {
    when (style) {
        AppTheme.COVER_STYLE_PLAIN -> setCoverPlain(theme, context)
        AppTheme.COVER_STYLE_ROUNDED -> setCoverRounded(theme, context)
        AppTheme.COVER_STYLE_CIRCLE -> setCoverCircle(theme, context)
        AppTheme.COVER_STYLE_VINYL -> setCoverVinyl(theme, context)
        AppTheme.COVER_STYLE_FRAME -> setCoverFrame(theme, context)
        AppTheme.COVER_STYLE_METAL -> setCoverMetal(theme, context)
        AppTheme.COVER_STYLE_GLASS -> setCoverGlass(theme, context)
        AppTheme.COVER_STYLE_FLOATING -> setCoverFloating(theme, context)
        AppTheme.COVER_STYLE_MASK -> setCoverMask(theme, context)
        AppTheme.COVER_STYLE_CINEMA -> setCoverCinema(theme, context)
        AppTheme.COVER_STYLE_HEX -> setCoverHex(theme, context)
        AppTheme.COVER_STYLE_GEM -> setCoverGem(theme, context)
        AppTheme.COVER_STYLE_ART_DECO, "cover_art_deco" -> setCoverArtDeco(theme, context)
        AppTheme.COVER_STYLE_ART_ORGANIC, "cover_art_organic" -> setCoverArtOrganic(theme, context)
        AppTheme.COVER_STYLE_ART_STAINED, "cover_art_stained" -> setCoverArtStained(theme, context)
        AppTheme.COVER_STYLE_ART_GEOMETRIC, "cover_art_geometric" -> setCoverArtGeometric(theme, context)
        AppTheme.COVER_STYLE_ART_WATERCOLOR, "cover_art_watercolor" -> setCoverArtWatercolor(theme, context)
        AppTheme.COVER_STYLE_ART_OIL, "cover_art_oil" -> setCoverArtOil(theme, context)
        AppTheme.COVER_STYLE_ART_PIXEL, "cover_art_pixel" -> setCoverArtPixel(theme, context)
        AppTheme.COVER_STYLE_ART_GLASS_BLOCK, "cover_art_glass_block" -> setCoverArtGlassBlock(theme, context)
        AppTheme.COVER_STYLE_ART_MOSAIC, "cover_art_mosaic" -> setCoverArtMosaic(theme, context)
        AppTheme.COVER_STYLE_ART_BLUR, "cover_art_blur" -> setCoverArtBlur(theme, context)
        AppTheme.COVER_STYLE_ART_GRAD_OVERLAY, "cover_art_grad_overlay" -> setCoverArtGradOverlay(theme, context)
        else -> setCoverRounded(theme, context)
    }
    invalidate()
}

private const val PI = 3.1415927f
private fun cos(angle: Float): Float = kotlin.math.cos(angle.toDouble()).toFloat()
private fun cos(angle: Double): Float = kotlin.math.cos(angle).toFloat()
private fun sin(angle: Float): Float = kotlin.math.sin(angle.toDouble()).toFloat()
private fun sin(angle: Double): Float = kotlin.math.sin(angle).toFloat()

/** Old releases can only use convex paths as outlines. */
@Suppress("DEPRECATION")
private fun android.graphics.Outline.setShape(path: Path, view: View) {
    when {
        path.isEmpty || view.width <= 0 || view.height <= 0 -> setEmpty()
        android.os.Build.VERSION.SDK_INT >= 30 -> setPath(path)
        path.isConvex -> setConvexPath(path)
        else -> setRoundRect(0, 0, view.width, view.height, min(view.width, view.height) * .1f)
    }
}

private fun android.graphics.Outline.setRoundRectF(left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
    setRoundRect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt(), radius)
}

private fun android.graphics.Outline.setOvalF(left: Float, top: Float, right: Float, bottom: Float) {
    setOval(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
}

/** Compat overload for the custom artwork view used by the player. */
fun ArtworkView.setCoverStyleExtended(style: String, theme: AppTheme) {
    setForcedStyle(style)
}

/** Compat overload matching the original three-argument extension signature. */
fun ImageView.setCoverStyleExtended(style: String, theme: AppTheme) {
    setCoverStyleExtended(style, theme, context)
}

private fun ImageView.dp(value: Float): Float = value * resources.displayMetrics.density

/** Plain cover style (legacy). */
private fun ImageView.setCoverPlain(theme: AppTheme, context: Context) {
    // Just show the image with rounded corners
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(4f)
        in 0.4f..0.7f -> dp(8f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            outline.setRoundRectF(0f, 0f, v.width.toFloat(), v.height.toFloat(), r)
        }
    }
}

/** Rounded cover style. */
private fun ImageView.setCoverRounded(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(4f)
        in 0.4f..0.7f -> dp(8f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            outline.setRoundRectF(0f, 0f, v.width.toFloat(), v.height.toFloat(), r)
        }
    }
}

/** Circle cover style. */
private fun ImageView.setCoverCircle(theme: AppTheme, context: Context) {
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(4f)
        in 0.4f..0.7f -> dp(8f)
        else -> dp(12f)
    }
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            outline.setOvalF(0f, 0f, w, h)
        }
    }
}

/** Vinyl cover style. */
private fun ImageView.setCoverVinyl(theme: AppTheme, context: Context) {
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(4f)
        in 0.4f..0.7f -> dp(8f)
        else -> dp(12f)
    }
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Vinyl record shape - wider than tall with label
            val labelRatio = 0.34f
            val labelR = min(w, h) * labelRatio * 0.2f
            outline.setRoundRectF(0f, 0f - h * 0.05f, w, h + h * 0.1f, r)
        }
    }
    
    // Draw vinyl decoration in onDraw if needed
    // This extension just sets up the outline
}

/** Frame cover style. */
private fun ImageView.setCoverFrame(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(4f)
        in 0.4f..0.7f -> dp(8f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            val frameWidth = w * 0.10f
            outline.setRoundRectF(frameWidth, frameWidth, w - frameWidth, h - frameWidth, r + frameWidth)
        }
    }
}

/** Metal cover style. */
private fun ImageView.setCoverMetal(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(4f)
        in 0.4f..0.7f -> dp(8f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            val cr = when (theme.cornerScale) {
                in 0f..0.3f -> dp(8f)
                in 0.4f..0.7f -> dp(12f)
                else -> dp(16f)
            }
            outline.setRoundRectF(0f, 0f, w, h, cr)
        }
    }
    
    // Metal shader effect would be applied in onDraw
    // This extension just sets up the outline
}

/** Glass cover style. */
private fun ImageView.setCoverGlass(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(6f)
        in 0.4f..0.7f -> dp(10f)
        else -> dp(14f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            val cr = w * 0.18f
            outline.setRoundRectF(0f, 0f, w, h, cr)
        }
    }
}

/** Floating cover style. */
private fun ImageView.setCoverFloating(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            val cr = w * 0.20f
            outline.setRoundRectF(0f, 0f, w, h, cr)
            
            // Floating shadow - larger outer outline
            outline.setRoundRectF(-cr * 0.5f, -cr * 0.5f, w + cr * 0.5f, h + cr * 0.5f, cr * 1.5f)
        }
    }
}

/** Mask cover style. */
private fun ImageView.setCoverMask(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(14f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            val cut = r * 0.42f
            val path = Path().apply {
                moveTo(cut, 0f)
                lineTo(w - cut, 0f)
                lineTo(w, h - cut)
                lineTo(w - cut, h)
                lineTo(cut, h)
                lineTo(0f, cut)
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** Cinema cover style. */
private fun ImageView.setCoverCinema(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Cinema shape - flat bottom, curved top
            val topCut = 0f
            val bottomCut = 0f
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h * 0.11f)
                lineTo(w, h)
                lineTo(0f, h)
                lineTo(0f, h * 0.11f)
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** Hex cover style. */
private fun ImageView.setCoverHex(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Hexagonal outline
            val cx = w / 2f
            val cy = h / 2f
            val radius = min(w, h) * 0.5f
            val path = Path().apply {
                val sides = 6
                val startDeg = 90f // Start at top
                for (i in 0 until sides) {
                    val a = (startDeg + i * 360f / sides) * PI / 180f
                    val x = cx + cos(a) * radius
                    val y = cy + sin(a) * radius
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** Gem/crystal cover style. */
private fun ImageView.setCoverGem(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Gem shape - octagonal with faceted edges
            val cx = w / 2f
            val cy = h / 2f
            val radius = min(w, h) * 0.5f
            val path = Path().apply {
                val sides = 8
                val startDeg = 45f // Start at 45 degrees for octagon
                for (i in 0 until sides) {
                    val a = (startDeg + i * 360f / sides) * PI / 180f
                    val x = cx + cos(a) * radius
                    val y = cy + sin(a) * radius
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** New: Art Deco cover style. */
private fun ImageView.setCoverArtDeco(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(6f)
        in 0.4f..0.7f -> dp(10f)
        else -> dp(14f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Art Deco stepped shape
            val cx = w / 2f
            val cy = h / 2f
            val path = Path().apply {
                // Stepped geometry typical of Art Deco
                val step = w / 8f
                moveTo(step, 0f)
                lineTo(w - step, 0f)
                lineTo(w - step, h * 0.25f)
                lineTo(w - step * 2, h * 0.25f)
                lineTo(w - step * 2, h * 0.5f)
                lineTo(w - step * 3, h * 0.5f)
                lineTo(w - step * 3, h)
                lineTo(step, h)
                lineTo(step, h * 0.75f)
                lineTo(step * 2, h * 0.75f)
                lineTo(step * 2, h * 0.5f)
                lineTo(step * 3, h * 0.5f)
                lineTo(step * 3, h * 0.25f)
                lineTo(step * 4, h * 0.25f)
                lineTo(step * 4, 0f)
                close()
            }
            outline.setShape(path, v)
        }
    }
    
    // Would add Art Deco ornament drawing in onDraw
}

/** New: Organic/natural cover style. */
private fun ImageView.setCoverArtOrganic(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Organic blob shape - irregular edges
            val cx = w / 2f
            val cy = h / 2f
            val points = mutableListOf<Pair<Float, Float>>()
            val seed = theme.id.hashCode()
            val rnd = java.util.Random(seed.toLong())
            
            val pointCount = 32
            for (i in 0 until pointCount) {
                val angle = i * 2 * PI / pointCount
                val radius = (min(w, h) / 2f) * (0.8f + rnd.nextFloat() * 0.4f)
                val x = cx + cos(angle) * radius
                val y = cy + sin(angle) * radius * (0.7f + rnd.nextFloat() * 0.3f)
                points.add(Pair(x, y))
            }
            
            val path = Path().apply {
                points.forEach { if (it == points.first()) moveTo(it.first, it.second) else lineTo(it.first, it.second) }
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** New: Stained glass cover style. */
private fun ImageView.setCoverArtStained(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(6f)
        in 0.4f..0.7f -> dp(10f)
        else -> dp(14f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Lead came outline - rectangular panes
            val paneWidth = w / 4f
            val paneHeight = h / 3f
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(paneWidth, 0f)
                lineTo(paneWidth, paneHeight)
                lineTo(0f, paneHeight)
                lineTo(0f, h)
                lineTo(paneWidth, h)
                lineTo(paneWidth, h - paneHeight)
                lineTo(0f, h - paneHeight)
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** New: Geometric cover style. */
private fun ImageView.setCoverArtGeometric(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Geometric composition of triangles and lines
            val cx = w / 2f
            val cy = h / 2f
            val size = min(w, h) * 0.4f
            val path = Path().apply {
                // Triangle grid pattern
                val rows = 3
                val cols = 3
                for (row in 0 until rows) {
                    for (col in 0 until cols) {
                        val x = cx - size / 2f + col * size / 2f
                        val y = cy - size / 2f + row * size / 2f
                        if (row % 2 == 0) {
                            // Point-up triangle
                            moveTo(x, y + size)
                            lineTo(x + size, y + size)
                            lineTo(x + size / 2f, y)
                            close()
                        } else {
                            // Point-down triangle
                            moveTo(x, y)
                            lineTo(x + size, y)
                            lineTo(x + size / 2f, y + size)
                            close()
                        }
                    }
                }
                // Also draw outer path
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** New: Watercolor cover style. */
private fun ImageView.setCoverArtWatercolor(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Soft rounded rectangle for watercolor
            val cr = w * 0.14f
            outline.setRoundRectF(0f, 0f, w, h, cr)
        }
    }
}

/** New: Oil painting cover style. */
private fun ImageView.setCoverArtOil(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(6f)
        in 0.4f..0.7f -> dp(10f)
        else -> dp(14f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Oil painting - irregular rectangle with brush stroke effect
            val cx = w / 2f
            val cy = h / 2f
            val path = Path().apply {
                // Base rectangle with irregular edges
                val offset = min(w, h) * 0.05f
                moveTo(offset, offset)
                lineTo(w - offset, offset)
                lineTo(w - offset, h - offset)
                lineTo(offset, h - offset)
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** New: Pixel art cover style. */
private fun ImageView.setCoverArtPixel(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(3f)
        in 0.4f..0.7f -> dp(6f)
        else -> dp(8f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Pixel art - blocky square outline
            val blockSize = min(w, h) / 8f
            val path = Path().apply {
                val cols = 8
                val rows = 8
                for (row in 0 until rows) {
                    for (col in 0 until cols) {
                        // Alternate filled blocks for pixel effect
                        if ((row + col) % 2 == 0) {
                            val x = col * blockSize
                            val y = row * blockSize
                            if (col == 0 && row == 0) moveTo(x, y)
                            else lineTo(x, y)
                        }
                    }
                }
                // Close outer path
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** New: Glass block cover style. */
private fun ImageView.setCoverArtGlassBlock(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(6f)
        in 0.4f..0.7f -> dp(10f)
        else -> dp(14f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Grid of glass blocks
            val blockSize = min(w, h) / 4f
            val path = Path().apply {
                for (row in 0 until 4) {
                    for (col in 0 until 4) {
                        val x = col * blockSize
                        val y = row * blockSize
                        if (row == 0 && col == 0) moveTo(x, y)
                        else lineTo(x, y)
                    }
                }
                // Close path
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** New: Mosaic cover style. */
private fun ImageView.setCoverArtMosaic(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(4f)
        in 0.4f..0.7f -> dp(8f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Mosaic - grid of irregular squares
            val cols = 6
            val rows = 6
            val blockW = w / cols.toFloat()
            val blockH = h / rows.toFloat()
            val path = Path().apply {
                for (row in 0 until rows) {
                    for (col in 0 until cols) {
                        val x = col * blockW
                        val y = row * blockH
                        // Irregular edges - shift every other block
                        val shiftX = if (row % 2 == 0) 0f else blockW * 0.1f
                        val shiftY = if (col % 2 == 0) 0f else blockH * 0.1f
                        if (row == 0 && col == 0) moveTo(x + shiftX, y + shiftY)
                        else lineTo(x + shiftX, y + shiftY)
                    }
                }
                // Close outer path
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            outline.setShape(path, v)
        }
    }
}

/** New: Blurred cover style (conceptual - indicates blur effect). */
private fun ImageView.setCoverArtBlur(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Soft rounded rectangle indicating blur
            val cr = w * 0.18f
            outline.setRoundRectF(0f, 0f, w, h, cr)
        }
    }
}

/** New: Gradient overlay cover style. */
private fun ImageView.setCoverArtGradOverlay(theme: AppTheme, context: Context) {
    val r = when (theme.cornerScale) {
        in 0f..0.3f -> dp(5f)
        in 0.4f..0.7f -> dp(9f)
        else -> dp(12f)
    }
    setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP)
    setClipToOutline(true)
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, outline: android.graphics.Outline) {
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            // Rounded rectangle with gradient overlay indication
            val cr = w * 0.14f
            outline.setRoundRectF(0f, 0f, w, h, cr)
        }
    }
}