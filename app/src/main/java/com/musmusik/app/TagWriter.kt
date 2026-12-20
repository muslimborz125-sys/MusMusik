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
 * All values go through [TagWriteValidator] first: empty, junk, control-char
 * or invalid-year values are never written. Cover files are validated and
 * persisted atomically by [MetadataStore.saveCover]/[SafeFileWriter].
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
     * Writes only validated, trusted values (manual edits or reliable/confirmed
     * fields) into MediaStore and, when possible, through an IS_PENDING rewrite
     * so the change is applied to the file rather than only to the database.
     *
     * @return true when at least one column was updated.
     */
    fun write(context: Context, uri: String, meta: TrackMeta): Boolean {
        if (uri.isBlank()) return false
        return try {
            val plan = TagWriteValidator.plan(meta)
            if (plan.isEmpty) return false
            val values = ContentValues()
            plan.title?.let { values.put(MediaStore.Audio.Media.TITLE, it) }
            plan.artist?.let { values.put(MediaStore.Audio.Media.ARTIST, it) }
            plan.album?.let { values.put(MediaStore.Audio.Media.ALBUM, it) }
            plan.year?.let { values.put(MediaStore.Audio.Media.YEAR, it) }
            plan.genre?.let {
                if (Build.VERSION.SDK_INT >= 30) values.put(MediaStore.Audio.Media.GENRE, it)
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

    private fun snapshot(
        context: Context,
        uri: Uri,
        keys: Set<String>
    ): Map<String, Any?> {
        val old = LinkedHashMap<String, Any?>()
        if (keys.isEmpty()) return old
        try {
            context.contentResolver.query(
                uri, keys.toTypedArray(), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    for (key in keys) {
                        val idx = c.getColumnIndex(key)
                        if (idx >= 0) {
                            old[key] = if (c.isNull(idx)) null else c.getString(idx)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not snapshot tags for $uri", e)
        }
        return old
    }

    private fun restore(context: Context, uri: Uri, old: Map<String, Any?>): Boolean {
        if (old.isEmpty()) return false
        return try {
            val restore = ContentValues()
            for ((k, v) in old) {
                if (v == null) restore.putNull(k) else restore.put(k, v.toString())
            }
            context.contentResolver.update(uri, restore, null, null) > 0
        } catch (e: Exception) {
            Log.w(TAG, "Could not restore previous tags for $uri", e)
            false
        }
    }

    /**
     * MediaStore ignores metadata updates on files it does not consider
     * owned. Toggling IS_PENDING around a read-write open forces the media
     * provider to persist the new tag values for the file. The previous values
     * are snapshotted and restored if the update fails; IS_PENDING is always
     * cleared in finally so an interruption cannot leave the file hidden.
     */
    private fun writePending(uri: Uri, context: Context, values: ContentValues): Boolean {
        val resolver = context.contentResolver
        val pendingOn = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }
        val pendingOff = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        val old = snapshot(context, uri, values.keySet())
        var locked = false
        try {
            locked = resolver.update(uri, pendingOn, null, null) > 0
        } catch (e: Exception) {
            Log.w(TAG, "Could not set IS_PENDING for $uri", e)
        }
        if (!locked) {
            return try {
                resolver.update(uri, values, null, null) > 0
            } catch (e: Exception) {
                Log.w(TAG, "Plain tag update failed for $uri", e)
                false
            }
        }
        var updated = false
        return try {
            // Opening "rw" makes the provider operate on the real file.
            try {
                resolver.openFileDescriptor(uri, "rw")?.use { }
            } catch (e: Exception) {
                Log.w(TAG, "Could not open file descriptor for $uri", e)
            }
            updated = resolver.update(uri, values, null, null) > 0
            updated
        } catch (e: Exception) {
            Log.w(TAG, "Pending tag rewrite failed for $uri", e)
            try {
                updated = resolver.update(uri, values, null, null) > 0
                updated
            } catch (inner: Exception) {
                Log.w(TAG, "Plain tag update failed for $uri", inner)
                false
            }
        } finally {
            if (!updated) restore(context, uri, old)
            try {
                resolver.update(uri, pendingOff, null, null)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear IS_PENDING for $uri", e)
            }
        }
    }
}
