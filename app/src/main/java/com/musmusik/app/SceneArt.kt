package com.musmusik.app

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object SceneArt {
    private val sheets = intArrayOf(R.drawable.scene_a, R.drawable.scene_b, R.drawable.scene_c,
        R.drawable.scene_d, R.drawable.scene_e, R.drawable.scene_f, R.drawable.scene_g)
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    // Each request keeps only an application context during decoding. A stale
    // request cannot replace an edited scene, even after recycling a grid cell.
    fun request(context: Context, t: AppTheme, w: Int, h: Int, ready: (Bitmap) -> Unit): Future<*> {
        val app = context.applicationContext
        return worker.submit {
            val bitmap = runCatching { ArtRenderer.getBitmap(app, t, w, h) }.getOrNull()
            if (bitmap != null) ui.post { ready(bitmap) }
        }
    }

    // Keep at most one decoded sheet, independently of the bounded frame cache.
    private var sheetKey = -1
    private var sheetBitmap: Bitmap? = null

    @Synchronized private fun readTile(context: Context, sheet: Int, index: Int, cols: Int, rows: Int): Bitmap? {
        val source = if (sheetKey == sheet && sheetBitmap != null) sheetBitmap!! else {
            val opts = BitmapFactory.Options().apply { inScaled = false }
            val decoded = BitmapFactory.decodeResource(context.resources, sheets[sheet], opts) ?: return null
            sheetBitmap = decoded
            sheetKey = sheet
            decoded
        }
        val dx = source.width.toFloat() / cols
        val dy = source.height.toFloat() / rows
        val x = index % cols
        val y = index / cols
        return Bitmap.createBitmap(source, (x * dx).roundToInt() + 4, (y * dy).roundToInt() + 3,
            dx.toInt() - 8, dy.toInt() - 6)
    }

    @Synchronized fun clear() { sheetBitmap = null; sheetKey = -1 }

    fun paint(canvas: Canvas, context: Context, t: AppTheme, w: Float, h: Float): Boolean {
        val key = t.backgroundStyle
        if (!key.startsWith("scene_") || key.length != 8) return false
        val sheet = key[6] - 'a'
        val index = key[7] - '0'
        val cols = if (sheet < 3) 3 else 4
        val rows = if (sheet < 3) 1 else 2
        if (sheet !in sheets.indices || index !in 0 until (cols * rows)) return false
        return try {
            val image = readTile(context, sheet, index, cols, rows) ?: return false
            drawPhoto(canvas, image, w, h, t)
            true
        } catch (_: Exception) { false }
    }

    fun drawPhoto(c: Canvas, image: Bitmap, w: Float, h: Float, theme: AppTheme) {
        val scale = max(w / image.width, h / image.height)
        val left = (w - image.width * scale) / 2f
        val top = (h - image.height * scale) * .34f
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image, null, RectF(left, top, left + image.width * scale, top + image.height * scale), p)
        shade(c, theme, w, h, p)
    }

    fun shade(c: Canvas, theme: AppTheme, w: Float, h: Float, p: Paint) {
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        val light = ThemeCustomization.luminance(theme.textPrimary) < .48
        val shade = if (light) ThemeUi.blend(theme.background, Color.WHITE, .48f)
            else ThemeUi.blend(theme.background, Color.BLACK, .38f)
        fun tint(a: Int) = ThemeUi.withAlpha(shade, a)
        val atTop = theme.playerLayout in listOf(StudioCollection.TYPE, "poster", "magazine", StudioCollection.REACTOR) ||
            theme.controlsPosition == "top"
        val airy = theme.playerLayout == StudioCollection.STATION || theme.backgroundStyle in openScenes
        // Leave the red sun and ink untouched. Only the text zones need a wash.
        if (theme.cherryGrove) {
            // Keep the train and blossoms saturated. Fade in rice paper only behind the ink.
            p.shader = LinearGradient(0f, 0f, 0f, h,
                intArrayOf(tint(204), tint(112), tint(0), tint(0), tint(104), tint(185), tint(237)),
                floatArrayOf(0f, .068f, .115f, .49f, .555f, .70f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
            return
        }
        if (theme.backgroundStyle == "scene_d2") {
            p.shader = LinearGradient(0f,0f,0f,h,
                intArrayOf(tint(114), tint(0), tint(0), tint(189), tint(152), tint(202)),
                floatArrayOf(0f,.11f,.36f,.49f,.65f,1f),Shader.TileMode.CLAMP)
            c.drawRect(0f,0f,w,h,p)
            p.shader=null
            return
        }
        if (theme.backgroundStyle == "scene_g5" || theme.backgroundStyle == "scene_e4") {
            p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(tint(132), tint(0), tint(0), tint(150), tint(198)),
                floatArrayOf(0f, .115f, .5f, .71f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
            return
        }
        p.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(tint(223), tint(if (atTop) 182 else 90), tint(if (atTop) 132 else 10),
                tint(if (airy) 8 else 36), tint(if (light) 224 else 201), tint(246)),
            floatArrayOf(0f, .12f, .22f, if (airy) .44f else .39f, .64f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
    }
}

/** Per-view frame kept outside the global LRU so animation never decodes a background. */
internal class SceneFrame(private val view: android.view.View) {
    private var frame: Bitmap? = null
    val currentFrame: Bitmap? get() = frame
    var onFrameReady: (() -> Unit)? = null
    private var work: Future<*>? = null
    private var token = 0
    private var spec: AppTheme? = null
    private var reqW = 0
    private var reqH = 0
    private val target = RectF()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun clear() {
        token++
        work?.cancel(false)
        work = null
        frame = null
        spec = null
    }

    fun draw(canvas: Canvas, t: AppTheme, w: Int, h: Int, limit: Int) {
        if (w <= 0 || h <= 0) return
        val scale = min(1f, limit.toFloat() / max(w, h))
        val rw = max(1, (w * scale).roundToInt())
        val rh = max(1, (h * scale).roundToInt())
        if (spec != t || reqW != rw || reqH != rh) {
            // Keep the last complete frame while adjusting sliders. Never borrow
            // an image from a different catalog item or a previous album.
            val keep = if (spec?.id == t.id && spec?.backgroundStyle == t.backgroundStyle &&
                spec?.imageUri == t.imageUri) frame else null
            clear()
            frame = keep
            reqW = rw
            reqH = rh
            spec = t
            val generation = token
            work = SceneArt.request(view.context, t, rw, rh) {
                if (token == generation) {
                    frame = it
                    view.invalidate()
                    onFrameReady?.invoke()
                }
            }
        }
        target.set(0f, 0f, w.toFloat(), h.toFloat())
        val bitmap = frame
        if (bitmap != null) canvas.drawBitmap(bitmap, null, target, paint)
        else {
            paint.color = t.background
            canvas.drawRect(target, paint)
        }
    }
}
