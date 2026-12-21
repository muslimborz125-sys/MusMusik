package com.musmusik.app

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Writes recognized metadata back into the audio file through MediaStore.
 *
 * All values go through [TagWriteValidator] first: empty, junk, control-char
 * or invalid-year values are never written. Cover files are validated and
 * persisted atomically by [MetadataStore.saveCover]/[SafeFileWriter].
 *
 * Two write layers:
 *  - MediaStore columns (always attempted, validated)
 *  - real embedded file tags for MP3/FLAC via [EmbeddedTagWriter] when the
 *    caller asks for it ([writeToFile], used by the manual editor and the
 *    Settings "write all tags" button).
 *
 * On Android 11+ editing media files requires user consent obtained once via
 * MediaStore.createWriteRequest ([writeRequestIntentSender]).
 */
object TagWriter {
    private const val TAG = "TagWriter"
    private const val MAX_EMBEDDED_BYTES = 320L * 1024L * 1024L

    data class WriteOutcome(
        val updated: Boolean = false,
        val embedded: Boolean = false,
        val dbUpdated: Boolean = false,
        val needsConsent: Boolean = false,
        val reason: String = ""
    )

    /**
     * Builds the MediaStore write-consent intent for the manual editor on
     * Android 11+. Returns null when no consent is required (older Android) or
     * the URI is not a MediaStore entry.
     */
    fun writeRequestIntentSender(context: Context, uri: String): IntentSender? =
        writeRequestIntentSender(context, listOf(uri))

    fun writeRequestIntentSender(context: Context, uris: Collection<String>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            val parsed = uris.mapNotNull { u ->
                val uri = runCatching { Uri.parse(u) }.getOrNull() ?: return@mapNotNull null
                if (uri.authority == MediaStore.AUTHORITY) uri else null
            }.distinct()
            if (parsed.isEmpty()) return null
            MediaStore.createWriteRequest(context.contentResolver, parsed).intentSender
        } catch (e: Exception) {
            Log.w(TAG, "Failed to create write request", e)
            null
        }
    }

    /**
     * Lightweight write used by background scans: updates validated MediaStore
     * columns without touching the file bytes. Returns true when at least one
     * column was updated.
     */
    fun write(context: Context, uri: String, meta: TrackMeta): Boolean {
        if (uri.isBlank()) return false
        return writeInternal(context, uri, meta, embedFile = false).updated
    }

    /**
     * Full write used by the manual editor and Settings: rewrites real embedded
     * tags for MP3/FLAC and updates MediaStore columns. Returns detailed status
     * including whether Android 11+ write consent is still required.
     */
    fun writeToFile(context: Context, uri: String, meta: TrackMeta): WriteOutcome {
        if (uri.isBlank()) return WriteOutcome(reason = "empty_uri")
        return writeInternal(context, uri, meta, embedFile = true)
    }

    private fun writeInternal(
        context: Context,
        uri: String,
        meta: TrackMeta,
        embedFile: Boolean
    ): WriteOutcome {
        val plan = TagWriteValidator.plan(meta)
        if (plan.isEmpty) return WriteOutcome(reason = "empty_plan")
        val target = runCatching { Uri.parse(uri) }.getOrNull()
            ?: return WriteOutcome(reason = "bad_uri")
        val isMediaStore = target.authority == MediaStore.AUTHORITY
        var needsConsent = false
        var embedded = false
        var reason = ""

        if (embedFile) {
            val coverBytes = if (plan.coverValid) readFileBytes(meta.coverPath) else null
            val embed = tryEmbeddedRewrite(context, target, uri, plan, coverBytes)
            embedded = embed.first
            if (!embedded && embed.second && isMediaStore &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            ) needsConsent = true
            if (!embedded && embed.second) reason = "embedded_failed"
        }

        var dbUpdated = false
        val values = ContentValues()
        plan.title?.let { values.put(MediaStore.Audio.Media.TITLE, it) }
        plan.artist?.let { values.put(MediaStore.Audio.Media.ARTIST, it) }
        plan.album?.let { values.put(MediaStore.Audio.Media.ALBUM, it) }
        plan.year?.let { values.put(MediaStore.Audio.Media.YEAR, it) }
        plan.genre?.let {
            if (Build.VERSION.SDK_INT >= 30) values.put(MediaStore.Audio.Media.GENRE, it)
        }
        if (values.size() > 0) {
            try {
                dbUpdated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    writePending(target, context, values)
                } else {
                    context.contentResolver.update(target, values, null, null) > 0
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "No direct write access for $uri (cache only)", e)
                needsConsent = needsConsent || (isMediaStore && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                if (reason.isBlank()) reason = "no_access"
            } catch (e: Exception) {
                Log.w(TAG, "Failed to write tags for $uri", e)
                if (reason.isBlank()) reason = "write_failed"
            }
        }
        val updated = embedded || dbUpdated
        if (!updated && reason.isBlank()) reason = if (needsConsent) "no_access" else "not_updated"
        return WriteOutcome(
            updated = updated,
            embedded = embedded,
            dbUpdated = dbUpdated,
            needsConsent = needsConsent && !embedded,
            reason = reason
        )
    }

    private fun readFileBytes(path: String): ByteArray? {
        if (path.isBlank()) return null
        return try {
            val f = File(path)
            if (!f.isFile || f.length() <= 0L || f.length() > 20L * 1024L * 1024L) return null
            f.readBytes()
        } catch (e: Exception) {
            Log.w(TAG, "Could not read cover file $path", e)
            null
        }
    }

    /**
     * @return Pair(success, failureLikelyNeedsConsent)
     */
    private fun tryEmbeddedRewrite(
        context: Context,
        target: Uri,
        uriStr: String,
        plan: TagWriteValidator.WritePlan,
        coverBytes: ByteArray?
    ): Pair<Boolean, Boolean> {
        val path = dataPath(context, target) ?: uriStr
        var original: ByteArray? = null
        try {
            original = readAllBytes(context, target, path)
        } catch (e: SecurityException) {
            Log.w(TAG, "No read access for embedded rewrite of $uriStr", e)
            return false to true
        } catch (e: Exception) {
            Log.w(TAG, "Could not read bytes for embedded rewrite of $uriStr", e)
        }
        if (original == null || original.isEmpty()) return false to false
        if (original.size.toLong() > MAX_EMBEDDED_BYTES) return false to false
        val rewritten = try {
            EmbeddedTagWriter.rewrite(original, plan, coverBytes)
        } catch (e: Exception) {
            Log.w(TAG, "Embedded tag rewrite failed for $uriStr", e)
            null
        } ?: return false to false

        // Prefer the real file descriptor provided by MediaStore on modern
        // Android (works after createWriteRequest consent). For older Android
        // the direct file path gives an atomic temp-file replace.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pfdResult = writeThroughPfd(context, target, rewritten, original)
            if (pfdResult.first) return true to false
            if (pfdResult.second) return false to true
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val file = File(path)
            if (file.isFile && file.canWrite()) {
                val ok = SafeFileWriter.writeAtomic(file, rewritten) { out ->
                    out.isNotEmpty() && EmbeddedTagWriter.audioPayload(out)?.isNotEmpty() == true
                }
                if (ok) {
                    notifyScan(context, file.absolutePath)
                    return true to false
                }
            }
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) false to true else false to false
    }

    /** @return Pair(success, permissionDenied) */
    private fun writeThroughPfd(
        context: Context,
        target: Uri,
        bytes: ByteArray,
        original: ByteArray
    ): Pair<Boolean, Boolean> {
        var pfd: ParcelFileDescriptor? = null
        try {
            pfd = context.contentResolver.openFileDescriptor(target, "rw")
        } catch (e: SecurityException) {
            Log.w(TAG, "Write descriptor denied for $target", e)
            return false to true
        } catch (e: Exception) {
            Log.w(TAG, "Could not open write descriptor for $target", e)
        }
        val descriptor = pfd ?: return false to false
        var ok = false
        var permissionProblem = false
        try {
            writeDescriptorBytes(descriptor, bytes)
            ok = true
        } catch (e: SecurityException) {
            permissionProblem = true
            Log.w(TAG, "Writing descriptor denied for $target", e)
        } catch (e: Exception) {
            Log.w(TAG, "Writing embedded tags failed for $target", e)
        } finally {
            if (!ok) {
                try {
                    writeDescriptorBytes(descriptor, original)
                } catch (_: Exception) {
                }
            }
            try {
                descriptor.close()
            } catch (_: Exception) {
            }
        }
        return ok to permissionProblem
    }

    private fun writeDescriptorBytes(pfd: ParcelFileDescriptor, bytes: ByteArray) {
        val out = FileOutputStream(pfd.fileDescriptor)
        try {
            try {
                out.channel.position(0L)
            } catch (_: Exception) {
            }
            var off = 0
            while (off < bytes.size) {
                val n = minOf(64 * 1024, bytes.size - off)
                out.write(bytes, off, n)
                off += n
            }
            out.flush()
            try {
                out.channel.truncate(bytes.size.toLong())
            } catch (_: Exception) {
            }
            try {
                out.fd.sync()
            } catch (_: Exception) {
            }
        } finally {
            try {
                out.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun readAllBytes(context: Context, uri: Uri, path: String): ByteArray? {
        try {
            val input = context.contentResolver.openInputStream(uri)
            if (input != null) {
                input.use { stream ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = stream.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_EMBEDDED_BYTES) return null
                        out.write(buf, 0, n)
                    }
                    return out.toByteArray()
                }
            }
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Input stream read failed for $uri, trying path", e)
        }
        val file = File(path)
        if (!file.isFile || file.length() > MAX_EMBEDDED_BYTES) return null
        return file.readBytes()
    }

    private fun dataPath(context: Context, uri: Uri): String? {
        if (uri.authority != MediaStore.AUTHORITY) return null
        return try {
            context.contentResolver.query(
                uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (idx >= 0) c.getString(idx) else null
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun notifyScan(context: Context, path: String) {
        try {
            MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
        } catch (_: Exception) {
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
