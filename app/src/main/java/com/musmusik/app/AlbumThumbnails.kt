package com.musmusik.app

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.io.InputStream
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Screen-scoped thumbnail cache. Decoding and IO stay off the UI thread. */
internal class AlbumThumbnails(
    private val worker: java.util.concurrent.ExecutorService = Executors.newFixedThreadPool(2)
) {
    private val main = Handler(Looper.getMainLooper())
    private val requests = WeakHashMap<ImageView, Request>()
    private class Request { var future: Future<*>? = null }
    private class Entry(val image: Bitmap?)
    private val cache = object : LruCache<String, Entry>(8 * 1024) {
        override fun sizeOf(key: String, value: Entry) =
            ((value.image?.allocationByteCount ?: 0) / 1024).coerceAtLeast(4)
    }
    private val albumUri = Uri.parse("content://media/external/audio/albumart")
    @Volatile private var generation = 0

    fun clear() {
        for (request in requests.values) request.future?.cancel(false)
        requests.clear()
        synchronized(cache) {
            generation++
            cache.evictAll()
        }
    }

    fun close() {
        clear()
        worker.shutdownNow()
        main.removeCallbacksAndMessages(null)
    }

    fun cancel(image: ImageView) {
        requests.remove(image)?.future?.cancel(false)
        image.imageTintList = null
    }

    /** Local playlist picture, then track metadata, then the platform album picture. */
    fun bind(image: ImageView, theme: AppTheme, label: String, albumId: Long? = null,
             uri: String? = null, custom: String = "", missing: (() -> Unit)? = null) {
        cancel(image)
        val context = image.context.applicationContext
        val path = if (custom.isNotBlank()) custom else uri?.let { MetadataStore.get(it)?.coverPath }.orEmpty()
        val key = when {
            path.isNotBlank() -> "$path@$albumId"
            albumId != null && albumId > 0L -> "album:$albumId"
            else -> null
        }
        val hit = key?.let { cache.get(it) }
        if (hit?.image != null) {
            image.setImageBitmap(hit.image)
            return
        }
        image.setImageDrawable(PlaceholderArtDrawable(theme, label))
        if (hit != null || key == null || worker.isShutdown) {
            missing?.invoke()
            return
        }
        val target = WeakReference(image)
        val request = Request()
        val current = generation
        requests[image] = request
        request.future = worker.submit {
            if (generation != current) return@submit
            val result = cache.get(key) ?: Entry(read(context, path, albumId))
            synchronized(cache) {
                if (generation != current) return@submit
                cache.put(key, result)
            }
            main.post {
                val view = target.get() ?: return@post
                if (requests[view] !== request) return@post
                requests.remove(view)
                if (result.image != null) view.setImageBitmap(result.image) else missing?.invoke()
            }
        }
    }

    private fun read(context: Context, path: String, albumId: Long?): Bitmap? {
        if (path.isNotBlank()) decode { File(path).inputStream() }?.let { return it }
        if (albumId == null || albumId <= 0L) return null
        val source = ContentUris.withAppendedId(albumUri, albumId)
        return decode { context.contentResolver.openInputStream(source) }
    }

    private fun decode(open: () -> InputStream?): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open()?.use { BitmapFactory.decodeStream(it, null, options) }
            val side = maxOf(options.outWidth, options.outHeight)
            if (side <= 0) return null
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (side / options.inSampleSize > 640) options.inSampleSize *= 2
            val result = open()?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
            val length = maxOf(result.width, result.height)
            if (length <= 320) result else Bitmap.createScaledBitmap(result,
                (result.width * 320 / length).coerceAtLeast(1),
                (result.height * 320 / length).coerceAtLeast(1), true)
        } catch (_: Exception) {
            // Permissions can be revoked while the library is open.
            null
        }
    }
}
