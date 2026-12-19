package com.musmusik.app

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log

/**
 * Writes recognized metadata back into the audio file through MediaStore.
 *
 * Two modes:
 * - [write] is the silent, best-effort path used by the background scan. It
 *   NEVER shows a system dialog (a scan must never block on UI), so it can only
 *   touch files the app already has direct access to; everything else stays in
 *   the [MetadataStore] cache.
 * - [writeRequestIntentSender] is used by the manual editor on Android 11+:
 *   the activity asks the user once via MediaStore.createWriteRequest and then
 *   calls [write] again.
 */
object TagWriter {
    private const val TAG = "TagWriter"

    /**
     * Builds the MediaStore write-consent intent for the manual editor on
     * Android 11+. Returns null when no consent is required (older Android) or
     * the URI is not a MediaStore entry.
     */
    fun writeRequestIntentSender(context: Context, uri: String): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            val parsed = Uri.parse(uri)
            if (parsed.authority != MediaStore.AUTHORITY) return null
            MediaStore.createWriteRequest(context.contentResolver, listOf(parsed)).intentSender
        } catch (e: Exception) {
            Log.w(TAG, "Failed to create write request for $uri", e)
            null
        }
    }

    /**
     * Writes only trusted values (manual edits or reliable/confirmed fields)
     * into MediaStore and, when possible, through an IS_PENDING rewrite so the
     * change is applied to the file rather than only to the database.
     *
     * @return true when at least one column was updated.
     */
    fun write(context: Context, uri: String, meta: TrackMeta): Boolean {
        return try {
            val values = ContentValues()
            if (meta.title.isNotBlank() && trusted(meta, ManualFields.TITLE, meta.titleInfo.isReliable)) {
                values.put(MediaStore.Audio.Media.TITLE, meta.title)
            }
            if (meta.artist.isNotBlank() && trusted(meta, ManualFields.ARTIST, meta.artistInfo.isReliable)) {
                values.put(MediaStore.Audio.Media.ARTIST, meta.artist)
            }
            if (meta.album.isNotBlank() && trusted(meta, ManualFields.ALBUM, meta.albumInfo.isReliable)) {
                values.put(MediaStore.Audio.Media.ALBUM, meta.album)
            }
            if (meta.year in 1850..2100 && trusted(meta, ManualFields.YEAR, meta.yearInfo.isReliable)) {
                values.put(MediaStore.Audio.Media.YEAR, meta.year)
            }
            if (meta.genre.isNotBlank() && trusted(meta, ManualFields.GENRE, meta.genreInfo.isReliable) &&
                GenreNormalizer.isReal(meta.genre) && Build.VERSION.SDK_INT >= 30
            ) {
                values.put(MediaStore.Audio.Media.GENRE, meta.genre)
            }
            if (values.size() == 0) return false
            val target = Uri.parse(uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                writePending(target, context, values)
            } else {
                context.contentResolver.update(target, values, null, null) > 0
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "No direct write access for $uri (cache only)", e)
            false
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write tags for $uri", e)
            false
        }
    }

    private fun trusted(meta: TrackMeta, field: String, reliable: Boolean): Boolean =
        field in meta.manualFields || reliable

    /**
     * MediaStore ignores metadata updates on files it does not consider
     * owned. Toggling IS_PENDING around a read-write open forces the media
     * provider to persist the new tag values for the file. Any failure falls
     * back to a plain update so the cache is never lost.
     */
    private fun writePending(uri: Uri, context: Context, values: ContentValues): Boolean {
        val resolver = context.contentResolver
        val pendingOn = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }
        val pendingOff = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        var locked = false
        try {
            locked = resolver.update(uri, pendingOn, null, null) > 0
        } catch (e: Exception) {
            Log.w(TAG, "Could not set IS_PENDING for $uri", e)
        }
        if (!locked) {
            return resolver.update(uri, values, null, null) > 0
        }
        return try {
            // Opening "rw" makes the provider operate on the real file.
            resolver.openFileDescriptor(uri, "rw")?.use { }
            resolver.update(uri, values, null, null) > 0
        } catch (e: Exception) {
            Log.w(TAG, "Pending tag rewrite failed for $uri", e)
            try {
                resolver.update(uri, values, null, null) > 0
            } catch (inner: Exception) {
                Log.w(TAG, "Plain tag update failed for $uri", inner)
                false
            }
        } finally {
            try {
                resolver.update(uri, pendingOff, null, null)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear IS_PENDING for $uri", e)
            }
        }
    }
}
