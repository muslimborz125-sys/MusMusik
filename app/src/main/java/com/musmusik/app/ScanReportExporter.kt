package com.musmusik.app

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Builds and saves a compact human-readable report of all recognized tracks
 * in MetadataStore. On Android 10+ the report is written through
 * MediaStore.Downloads (no storage permission needed); on older versions it
 * goes to the public Download directory using the already-declared legacy
 * storage permission.
 */
object ScanReportExporter {
    private const val TAG = "ScanReportExporter"
    const val FILE_NAME = "musmusik_scan_report.txt"

    private val whitespace = safeRegex("\\s+")

    private data class AudioInfo(val displayName: String, val durationMs: Long)

    private class AudioLookup(
        private val byUri: Map<String, AudioInfo>,
        private val byId: Map<String, AudioInfo>
    ) {
        fun find(uri: String): AudioInfo? {
            byUri[uri]?.let { return it }
            val id = uri.substringAfterLast('/').substringBefore('?')
            return if (id.isNotBlank()) byId[id] else null
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "—"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    internal fun sanitize(value: String): String {
        var cleaned = value.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ')
        cleaned = cleaned.replace('|', '/')
        return whitespace.replace(cleaned, " ").trim()
    }

    internal fun formatField(value: String, info: FieldInfo): String {
        val cleanValue = sanitize(value).ifBlank { "—" }
        val source = sanitize(info.source).ifBlank { "—" }
        return "$cleanValue [$source, ${info.status.value}]"
    }

    internal fun formatLine(displayName: String, durationMs: Long, meta: TrackMeta): String {
        val name = sanitize(displayName).ifBlank { "—" }
        val genres = meta.genres.filter { it.isNotBlank() }.ifEmpty {
            listOf(meta.genre).filter { it.isNotBlank() }
        }.distinct()
        val languages = meta.languages.filter { it.isNotBlank() }.ifEmpty {
            listOf(meta.language).filter { it.isNotBlank() }
        }.distinct()
        val year = if (meta.year in 1850..2100) meta.year.toString() else ""
        return listOf(
            name,
            formatDuration(durationMs),
            formatField(meta.title, meta.titleInfo),
            formatField(meta.artist, meta.artistInfo),
            formatField(meta.album, meta.albumInfo),
            formatField(year, meta.yearInfo),
            formatField(genres.joinToString(", "), meta.genreInfo),
            formatField(languages.joinToString(", "), meta.languageInfo)
        ).joinToString(" | ")
    }

    private fun fileNameFromUri(uriString: String): String {
        val path = Uri.parse(uriString).path.orEmpty()
        val last = path.substringAfterLast('/').substringBefore('?')
        if (last.isBlank()) return ""
        if (last.all { it.isDigit() }) return ""
        return Uri.decode(last)
    }

    private fun loadAudioInfo(resolver: ContentResolver): AudioLookup {
        val byUri = HashMap<String, AudioInfo>()
        val byId = HashMap<String, AudioInfo>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION
        )
        try {
            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { c ->
                val iId = c.getColumnIndex(MediaStore.Audio.Media._ID)
                val iName = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val iDuration = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
                if (iId < 0) return@use
                while (c.moveToNext()) {
                    val id = c.getLong(iId).toString()
                    val name = if (iName >= 0) c.getString(iName).orEmpty() else ""
                    val duration = if (iDuration >= 0) c.getLong(iDuration) else 0L
                    val info = AudioInfo(name, duration)
                    byId[id] = info
                    val itemUri = Uri.withAppendedPath(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    ).toString()
                    byUri[itemUri] = info
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query audio metadata for scan report", e)
        }
        return AudioLookup(byUri, byId)
    }

    fun buildReport(context: Context, entries: Map<String, TrackMeta>): String {
        val lookup = loadAudioInfo(context.contentResolver)
        val sb = StringBuilder()
        for ((uri, meta) in entries.toSortedMap()) {
            val info = lookup.find(uri)
            val name = info?.displayName?.takeIf { it.isNotBlank() }
                ?: fileNameFromUri(uri).takeIf { it.isNotBlank() }
                ?: meta.title.ifBlank { uri }
            sb.append(formatLine(name, info?.durationMs ?: 0L, meta)).append('\n')
        }
        return sb.toString()
    }

    private fun saveModern(context: Context, content: String): String {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/"
        try {
            resolver.delete(
                collection,
                "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH}=?",
                arrayOf(FILE_NAME, relativePath)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not remove previous scan report", e)
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore вернул пустой URI")
        var savedName = FILE_NAME
        try {
            resolver.openOutputStream(uri, "w")?.use { out ->
                out.write(content.toByteArray(StandardCharsets.UTF_8))
                out.flush()
            } ?: throw IOException("Не удалось открыть поток записи")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            try {
                resolver.query(
                    uri,
                    arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val actual = c.getString(0)
                        if (!actual.isNullOrBlank()) savedName = actual
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not read saved scan report name", e)
            }
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (cleanup: Exception) {
                Log.w(TAG, "Could not clean up failed scan report", cleanup)
            }
            throw e
        }
        return savedName
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(content: String): String {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Не удалось создать папку Download")
        }
        val outFile = File(dir, FILE_NAME)
        FileOutputStream(outFile).use { out ->
            out.write(content.toByteArray(StandardCharsets.UTF_8))
            out.flush()
        }
        return outFile.name
    }

    /** Saves the report and returns the actual display name of the saved file. */
    fun export(context: Context, entries: Map<String, TrackMeta>): String {
        val content = buildReport(context, entries)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveModern(context, content)
        } else {
            saveLegacy(content)
        }
    }
}
