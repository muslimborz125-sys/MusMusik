package com.musmusik.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SynchronousChannel
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class ScanTrack(
    val uri: String,
    val path: String,
    val displayName: String,
    val tagTitle: String,
    val tagArtist: String,
    val tagAlbum: String,
    val tagYear: Int,
    val tagGenre: String,
    val duration: Long,
    var localMeta: TrackMeta? = null,
    val sourceModifiedAt: Long = 0L,
    val sourceSize: Long = 0L
)

object ScanLibrary {

    fun load(context: Context): List<ScanTrack> {
        val prefs = context.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
        val useGenre = Build.VERSION.SDK_INT >= 30
        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.SIZE
        )
        if (useGenre) projection.add(MediaStore.Audio.Media.GENRE)

        val result = mutableListOf<ScanTrack>()
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection.toTypedArray(),
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null
            )?.use { c ->
                val iId = c.getColumnIndex(MediaStore.Audio.Media._ID)
                val iTitle = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val iArtist = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val iAlbum = c.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val iYear = c.getColumnIndex(MediaStore.Audio.Media.YEAR)
                val iDuration = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val iName = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val iData = c.getColumnIndex(MediaStore.Audio.Media.DATA)
                val iModified = c.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val iSize = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val iGenre = if (useGenre) c.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1
                if (iId < 0) return@use
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val uri = Uri.withAppendedPath(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id.toString()
                    ).toString()
                    if (prefs.getBoolean("hidden_$uri", false)) continue
                    fun text(i: Int): String = if (i >= 0) c.getString(i) ?: "" else ""
                    result.add(
                        ScanTrack(
                            uri = uri,
                            path = text(iData),
                            displayName = text(iName),
                            tagTitle = text(iTitle),
                            tagArtist = text(iArtist),
                            tagAlbum = text(iAlbum),
                            tagYear = if (iYear >= 0) c.getInt(iYear) else 0,
                            tagGenre = text(iGenre),
                            duration = if (iDuration >= 0) c.getLong(iDuration) else 0L,
                            sourceModifiedAt = if (iModified >= 0) c.getLong(iModified) else 0L,
                            sourceSize = if (iSize >= 0) c.getLong(iSize) else 0L
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to query MediaStore audio library", e)
        }
        return result
    }

    private const val TAG = "ScanLibrary"
}

object MetadataNotification {
    private const val CHANNEL_ID = "musmusik_metadata"
    private const val NOTIFICATION_ID = 4201

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID, "Распознавание музыки", NotificationManager.IMPORTANCE_LOW
                )
                channel.setShowBadge(false)
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun builder(ctx: Context): NotificationCompat.Builder {
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, LibraryActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Распознавание музыки")
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
    }

    fun showProgress(ctx: Context, done: Int, total: Int) {
        try {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val n = builder(ctx)
                .setContentText("Распознано $done из $total треков…")
                .setProgress(total.coerceAtLeast(1), done, false)
                .setOngoing(true)
                .build()
            nm.notify(NOTIFICATION_ID, n)
        } catch (e: Exception) {
            Log.w("MetadataNotification", "Failed to show progress notification", e)
        }
    }

    fun showDone(ctx: Context, done: Int, total: Int) {
        try {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val n = builder(ctx)
                .setContentText("Распознавание завершено: $done из $total треков")
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIFICATION_ID, n)
        } catch (e: Exception) {
            Log.w("MetadataNotification", "Failed to show completion notification", e)
        }
    }

    fun cancel(ctx: Context) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.cancel(NOTIFICATION_ID)
        } catch (e: Exception) {
            Log.w("MetadataNotification", "Failed to cancel notification", e)
        }
    }
}

object TagWriter {
    private const val TAG = "TagWriter"

    /**
     * Writes only trusted values (manual edits or reliable/confirmed fields)
     * into MediaStore. On Android 11+ uses IS_PENDING pending rewrite so the
     * provider persists the values to the file; on older Android it does a plain
     * update. The method never shows a system dialog — callers must handle that
     * themselves (manual editor only).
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
     * MediaStore ignores metadata updates on files it does not consider owned.
     * Toggling IS_PENDING around a read-write open forces the media provider to
     * persist the new tag values for the file. Any failure falls back to a plain
     * update so the cache is never lost.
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

object MetadataScanner {

    data class Progress(
        val running: Boolean,
        val done: Int,
        val total: Int,
        val current: String
    )

    /** Bounded local/network concurrency: avoids battery/network bursts. */
    private const val LOCAL_WORKERS = 8
    private const val NETWORK_WORKERS = 8
    /** Parallel AI streams in AI-first mode (chunks of 25 are queued to them). */
    private const val AI_WORKERS = 3

    private val listeners = CopyOnWriteArrayList<(Progress) -> Unit>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var currentProgress = Progress(false, 0, 0, "")
        private set

    @Volatile
    private var running = false

    @Volatile
    private var cancelled = false

    @Volatile
    var lastAiError: String = ""

    private var job: Job? = null

    fun addListener(listener: (Progress) -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
        try {
            listener(currentProgress)
        } catch (e: Exception) {
            Log.w("MetadataScanner", "Progress listener failed", e)
        }
    }

    fun removeListener(listener: (Progress) -> Unit) {
        listeners.remove(listener)
    }

    fun isRunning(): Boolean = running

    fun startAuto(context: Context) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("auto_metadata", true)) return
        start(ctx, false)
    }

    fun start(context: Context, force: Boolean, ignoreCache: Boolean = false) {
        val ctx = context.applicationContext
        synchronized(this) {
            if (running) return
            running = true
            cancelled = false
            publish(Progress(true, 0, 0, ""))
            job = scope.launch {
                scan(ctx, force, ignoreCache)
            }
        }
    }

    fun cancel() {
        cancelled = true
        job?.cancel()
    }

    private suspend fun scan(ctx: Context, force: Boolean, ignoreCache: Boolean) {
        val done = AtomicInteger(0)
        var total = 0
        val lastPublish = AtomicLong(0L)
        val lastNotify = AtomicLong(0L)
        var lastLabel = ""
        fun report(label: String, forceReport: Boolean = false) {
            val d = done.get()
            val now = System.currentTimeMillis()
            if (forceReport || now - lastPublish.get() >= 250L) {
                lastPublish.set(now)
                lastLabel = label
                publish(Progress(true, d, total, label))
            }
            if (forceReport || now - lastNotify.get() >= 700L) {
                lastNotify.set(now)
                MetadataNotification.showProgress(ctx, d, total)
            }
        }
        try {
            lastAiError = ""
            val prefs = ctx.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
            val aiKey = prefs.getString(AiRouter.API_KEY, "").orEmpty().trim()
            val aiEndpoint = AiRouter.resolve(
                aiKey,
                prefs.getString(AiRouter.PROVIDER, AiRouter.AUTO).orEmpty(),
                prefs.getString(AiRouter.BASE_URL, "").orEmpty(),
                prefs.getString(AiRouter.MODEL, "").orEmpty()
            )
            val aiFirst = aiKey.isNotBlank()
            MetadataStore.init(ctx)
            val oldSnapshot: Map<String, TrackMeta> = if (ignoreCache) {
                MetadataStore.all().also { MetadataStore.clearNonManual() }
            } else {
                emptyMap()
            }
            val loaded = withContext(Dispatchers.IO) { ScanLibrary.load(ctx) }
            if (loaded.isEmpty()) return
            // Old online-only entries may have had their MediaStore tags written
            // from the previous buggy AI/search pass. For those entries ignore
            // tag fields that exactly equal the stored old values, so the
            // re-scan starts from the file name / embedded tags instead of
            // reinforcing the old mistake.
            val all = loaded.map { t ->
                val old = if (ignoreCache) oldSnapshot[t.uri] else MetadataStore.get(t.uri)
                if (old != null &&
                    old.pipelineVersion < MetadataStore.PIPELINE_VERSION &&
                    !old.isManuallyEdited
                ) {
                    t.copy(
                        tagTitle = t.tagTitle.takeUnless { it.equals(old.title, true) } ?: "",
                        tagArtist = t.tagArtist.takeUnless { it.equals(old.artist, true) } ?: "",
                        tagAlbum = t.tagAlbum.takeUnless { it.equals(old.album, true) } ?: "",
                        tagYear = if (t.tagYear == old.year) 0 else t.tagYear,
                        tagGenre = t.tagGenre.takeUnless { it.equals(old.genre, true) } ?: ""
                    )
                } else {
                    t
                }
            }
            total = all.size
            MetadataRecognizer.resetCaches()
            publish(Progress(true, 0, total, ""))
            MetadataNotification.showProgress(ctx, 0, total)

            // --- AI-first path ---
            if (aiFirst && !cancelled) {
                publish(Progress(true, done.get(), total, "AI-First режим…"))
                MetadataNotification.showProgress(ctx, done.get(), total)

                val pending = localPassAI(ctx, all, done, ::report)
                if (pending.isEmpty()) {
                    report(lastLabel, forceReport = true)
                    return
                }
                publish(Progress(true, done.get(), total, ""))
                MetadataNotification.showProgress(ctx, done.get(), total)

                // Batch AI verification: 25 tracks per chunk, 3 parallel threads
                var processed = 0
                val aiChunkIndices = pending.indices.toList()
                val aiChunkOffsets = Array(aiChunkIndices.size) { it -> 0 }
                val aiChunkResults = ConcurrentHashMap<Int, AiMetadataVerifier.BatchOutcome>()
                val aiChunkLock = Any()
                val aiActive = AtomicInteger(0)
                val aiWorkerJobs = mutableListOf<Job>()

                fun submitAiChunk(chunkIdx: Int) {
                    val start = aiChunkOffsets[chunkIdx]
                    val end = minOf(start + 25, aiChunkIndices.size)
                    val chunkTracks = aiChunkIndices.slice(start until end).mapNotNull { aiChunkIndices[it] }
                    // Build inputs from cached metadata
                    val inputJob = coroutineScope {
                        launch(Dispatchers.IO) {
                            val inputs = chunkTracks.map { t ->
                                val m = MetadataStore.get(t.uri) ?: TrackMeta()
                                AiMetadataVerifier.AiTrackInput(
                                    fileName = t.displayName.ifBlank { t.path.substringAfterLast('/') },
                                    artist = m.artist,
                                    title = m.title,
                                    album = m.album,
                                    year = m.year,
                                    genre = m.genre,
                                    language = m.language,
                                    durationMs = t.duration,
                                    hint = null,
                                    manualFields = m.manualFields
                                )
                            }
                            val outcome = AiMetadataVerifier.verifyBatchDetailed(inputs, aiKey, aiEndpoint)
                            synchronized(aiChunkLock) {
                                aiChunkResults[chunkIdx] = outcome
                            }
                            aiActive.decrementAndGet()
                            report("AI-Verify")
                        }
                    }
                    aiWorkerJobs.add(inputJob)
                }

                // Submit all chunks to workers
                for (i in aiChunkIndices.indices) {
                    aiActive.incrementAndGet()
                    submitAiChunk(i)
                }

                // Wait for all workers to finish
                while (aiActive.get() > 0 && !cancelled) {
                    Thread.sleep(100)
                }

                // Apply results
                for (chunkIdx in aiChunkIndices.indices) {
                    val outcome = aiChunkResults[chunkIdx]
                    val start = aiChunkOffsets[chunkIdx]
                    val end = minOf(start + 25, aiChunkIndices.size)
                    for ((trackLocalIdx, result) in outcome.results.indices) {
                        val trackIdx = start + trackLocalIdx
                        if (trackIdx >= pending.size) continue
                        val track = pending[trackIdx]
                        val current = MetadataStore.get(track.uri) ?: continue
                        if (current.isManuallyEdited) continue
                        var updated = AiMetadataVerifier.applyResult(
                            current, result, track.displayName, emptyList()
                        )
                        if (updated != current) {
                            val stored = updated.copy(
                                updatedAt = System.currentTimeMillis(),
                                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                needsRetry = false,
                                sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L }
                                    ?: updated.sourceModifiedAt,
                                sourceSize = track.sourceSize.takeIf { it > 0L }
                                    ?: updated.sourceSize
                            )
                            MetadataStore.put(track.uri, stored, save = false)
                            TagWriter.write(ctx, track.uri, stored)
                            PlayerEngine.onMetadataUpdated(track.uri)
                        }
                    }
                }
                MetadataStore.flush()
                MetadataNotification.showProgress(ctx, done.get(), total)
                MetadataNotification.showDone(ctx, done.get(), total)
                return
            }

            // --- Non-AI fallback path (catalog search + old verifier) ---
            val index = AtomicInteger(0)
            val workers = min(NETWORK_WORKERS, pending.size)
            coroutineScope {
                repeat(workers) {
                    launch(Dispatchers.IO) {
                        while (isActive && !cancelled) {
                            val i = index.getAndIncrement()
                            if (i >= pending.size) break
                            val track = pending[i]
                            val label = track.localMeta?.title?.ifBlank { track.tagTitle }
                                ?: track.tagTitle.ifBlank { track.displayName }
                            try {
                                if (!NetworkUtils.isOnline(ctx)) {
                                    // Offline core stays functional: use embedded
                                    // tags + filename/path locally and keep the
                                    // track marked for later online enrichment.
                                    val manual = MetadataStore.get(track.uri)
                                        ?.takeIf { it.isManuallyEdited }
                                    if (manual == null) {
                                        val old = MetadataStore.get(track.uri)
                                        val offline = MetadataRecognizer.recognizeOffline(track)
                                        val proposed = offline ?: TrackMeta(source = MetadataStore.SOURCE_NONE)
                                        val merged = MetadataFieldMerger.merge(old, proposed, protectManual = true)
                                        val stored = merged.copy(
                                            verified = merged.verified || offline?.hasData == true,
                                            pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                            needsRetry = true,
                                            updatedAt = System.currentTimeMillis(),
                                            sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L }
                                                ?: old?.sourceModifiedAt ?: 0L,
                                            sourceSize = track.sourceSize.takeIf { it > 0L }
                                                ?: old?.sourceSize ?: 0L
                                        )
                                        MetadataStore.put(track.uri, stored, save = false)
                                        if (offline != null) TagWriter.write(ctx, track.uri, stored)
                                        PlayerEngine.onMetadataUpdated(track.uri)
                                    }
                                } else {
                                    val manual = if (force) {
                                        MetadataStore.get(track.uri)?.takeIf { it.isManuallyEdited }
                                    } else null
                                    if (manual != null) {
                                        // Full rescan of a hand-edited track: keep every
                                        // filled user field, only fill empty ones.
                                        val needsFill = manual.album.isBlank() || manual.year <= 0 ||
                                            manual.genre.isBlank() || manual.language.isBlank() ||
                                            manual.coverPath.isBlank()
                                        val merged = (if (needsFill) {
                                            val fetched = MetadataRecognizer.recognizeForManualFill(
                                                ctx, track, aiKey, manual
                                            )
                                            mergeManualFill(manual, fetched)
                                        } else {
                                            manual.copy(verified = true)
                                        }).copy(
                                            pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                            needsRetry = false,
                                            sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L }
                                                ?: manual.sourceModifiedAt,
                                            sourceSize = track.sourceSize.takeIf { it > 0L }
                                                ?: manual.sourceSize
                                        )
                                        if (merged != manual || !manual.verified ||
                                            manual.pipelineVersion != MetadataStore.PIPELINE_VERSION
                                        ) {
                                            MetadataStore.put(track.uri, merged, save = false)
                                            TagWriter.write(ctx, track.uri, merged)
                                            PlayerEngine.onMetadataUpdated(track.uri)
                                        }
                                    } else {
                                        val meta = MetadataRecognizer.recognize(ctx, track, aiKey)
                                        if (meta != null) {
                                            val old = MetadataStore.get(track.uri)
                                            val oldNameFits = old != null &&
                                                old.title.equals(meta.title, true) &&
                                                old.artist.equals(meta.artist, true)
                                            val fixed = if (meta.coverPath.isBlank() &&
                                                old != null && old.coverPath.isNotBlank() &&
                                                java.io.File(old.coverPath).exists() &&
                                                (old.pipelineVersion >= MetadataStore.PIPELINE_VERSION ||
                                                    oldNameFits)
                                            ) {
                                                meta.copy(coverPath = old.coverPath)
                                            } else meta
                                            // Never replace reliable/manual fields with a
                                            // doubtful new result; merge field by field.
                                            val merged = MetadataFieldMerger.merge(old, fixed, protectManual = true)
                                            val stored = merged.copy(
                                                verified = true,
                                                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                                needsRetry = false,
                                                updatedAt = System.currentTimeMillis(),
                                                sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L }
                                                    ?: old?.sourceModifiedAt ?: 0L,
                                                sourceSize = track.sourceSize.takeIf { it > 0L }
                                                    ?: old?.sourceSize ?: 0L
                                            )
                                            MetadataStore.put(track.uri, stored, save = false)
                                            TagWriter.write(ctx, track.uri, stored)
                                            PlayerEngine.onMetadataUpdated(track.uri)
                                        } else {
                                            val old = MetadataStore.get(track.uri)
                                            if (old == null) {
                                                MetadataStore.put(
                                                    track.uri,
                                                    TrackMeta(
                                                        source = MetadataStore.SOURCE_NONE,
                                                        updatedAt = System.currentTimeMillis(),
                                                        verified = false,
                                                        needsRetry = false,
                                                        pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                                        sourceModifiedAt = track.sourceModifiedAt,
                                                        sourceSize = track.sourceSize
                                                    ),
                                                    save = false
                                                )
                                            } else if (!old.verified ||
                                                old.pipelineVersion != MetadataStore.PIPELINE_VERSION
                                            ) {
                                                MetadataStore.put(
                                                    track.uri,
                                                    old.copy(
                                                        verified = true,
                                                        pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                                        needsRetry = false,
                                                        sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L }
                                                            ?: old.sourceModifiedAt,
                                                        sourceSize = track.sourceSize.takeIf { it > 0L }
                                                            ?: old.sourceSize
                                                    ),
                                                    save = false
                                                )
                                            }
                                        }
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                // Record the failure on the track so it is visibly
                                // retried next launch instead of disappearing silently.
                                Log.w("MetadataScanner", "Failed to recognize ${track.displayName}", e)
                                val old = MetadataStore.get(track.uri)
                                val local = track.localMeta
                                val base = old ?: local ?: TrackMeta(source = MetadataStore.SOURCE_NONE)
                                MetadataStore.put(
                                    track.uri,
                                    base.copy(
                                        needsRetry = true,
                                        updatedAt = System.currentTimeMillis(),
                                        pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                        sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L }
                                            ?: base.sourceModifiedAt,
                                        sourceSize = track.sourceSize.takeIf { it > 0L }
                                            ?: base.sourceSize
                                    ),
                                    save = false
                                )
                            }
                            val d = done.incrementAndGet()
                            if (d % 10 == 0) MetadataStore.flush()
                            report(label)
                        }
                    }
                }
            }
            // Step 2: batch AI verification of the regular search results (only if AI key exists now)
            if (aiKey.isNotBlank() && !cancelled) {
                publish(Progress(true, done.get(), total, "ИИ-проверка…"))
                MetadataNotification.showProgress(ctx, done.get(), total)
                verifyWithAi(ctx, pending, done.get(), total, aiKey, aiEndpoint)
            }
        } catch (e: CancellationException) {
            // Cancelled by the user.
        } catch (e: Exception) {
            Log.e("MetadataScanner", "Metadata scan failed", e)
        } finally {
            MetadataStore.flush()
            LyricsStore.flush()
            synchronized(this) {
                running = false
                job = null
            }
            cancelled = false
            val d = done.get()
            publish(Progress(false, d, total, lastLabel))
            if (d > 0) MetadataNotification.showDone(ctx, d, total)
            else MetadataNotification.cancel(ctx)
        }
    }

    private suspend fun localPassAI(
        ctx: Context,
        tracks: List<ScanTrack>,
        done: AtomicInteger,
        report: (String, Boolean) -> Unit
    ): List<ScanTrack> {
        val pending = Collections.synchronizedList(ArrayList<ScanTrack>())
        val index = AtomicInteger(0)
        val workers = min(LOCAL_WORKERS, tracks.size)
        coroutineScope {
            repeat(workers) {
                launch(Dispatchers.IO) {
                    while (isActive && !cancelled) {
                        val i = index.getAndIncrement()
                        if (i >= tracks.size) break
                        val track = tracks[i]
                        val uri = track.uri
                        val existing = MetadataStore.get(uri)
                        if (existing?.isManuallyEdited == true) {
                            if (!force) {
                                done.incrementAndGet()
                            } else {
                                // Full rescan: enqueue manual track for empty-field fill.
                                track.localMeta = existing
                                pending.add(track)
                            }
                            report(track.displayName, false)
                            continue
                        }
                        val oldModified = existing?.sourceModifiedAt ?: 0L
                        val oldSize = existing?.sourceSize ?: 0L
                        val sourceChanged = (track.sourceModifiedAt > 0L &&
                            oldModified > 0L &&
                            track.sourceModifiedAt != oldModified) ||
                            (track.sourceSize > 0L &&
                                oldSize > 0L &&
                                track.sourceSize != oldSize)
                        if (!force && !ignoreCache && existing != null &&
                            existing.pipelineVersion >= MetadataStore.PIPELINE_VERSION &&
                            !existing.needsRetry && !sourceChanged
                        ) {
                            // Startup auto-scan: skip unchanged entries that were
                            // already processed by the current pipeline. Changed or
                            // failed/problem files are re-checked.
                            done.incrementAndGet()
                            report(track.displayName, false)
                            continue
                        }
                        val local = LocalTags.read(ctx, uri, track.path)
                        if (local != null) track.localMeta = local
                        if (local != null &&
                            LocalTags.isComplete(local, track.path)
                        ) {
                            val verified = local.copy(
                                verified = true,
                                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                needsRetry = false,
                                sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L }
                                    : existing?.sourceModifiedAt ?: 0L,
                                sourceSize = track.sourceSize.takeIf { it > 0L }
                                    : existing?.sourceSize ?: 0L
                            )
                            MetadataStore.put(uri, verified, save = false)
                            TagWriter.write(ctx, uri, verified)
                        }
                        pending.add(track)
                        report(track.displayName, false)
                        if (done.get() % 20 == 0) MetadataStore.flush()
                    }
                }
            }
        }
        MetadataStore.flush()
        return pending
    }

    private fun mergeManualFill(manual: TrackMeta, fetched: TrackMeta?): TrackMeta {
        if (fetched == null) return manual.copy(verified = true)
        val keepAlbum = manual.album.isNotBlank()
        val fetchedAlbumSafe = fetched.album.isNotBlank() &&
            TrackMatcher.normalize(fetched.album) != TrackMatcher.normalize(manual.title)
        val useFetchedAlbum = !keepAlbum && fetchedAlbumSafe && fetched.albumInfo.status != FieldStatus.UNKNOWN
        val useFetchedYear = manual.year <= 0 && fetched.year in 1850..2100 &&
            fetched.yearInfo.status != FieldStatus.UNKNOWN
        val manualGenreReal = GenreNormalizer.isReal(GenreNormalizer.normalize(manual.genre))
        val useFetchedGenre = !manualGenreReal && GenreNormalizer.isReal(fetched.genre) &&
            fetched.genreInfo.isReliable
        val manualLangUnknown = manual.language.isBlank() ||
            manual.language == LanguageDetector.UNKNOWN
        val useFetchedLang = manualLangUnknown && fetched.language.isNotBlank() &&
            fetched.language != LanguageDetector.UNKNOWN &&
            fetched.languageInfo.status != FieldStatus.UNKNOWN
        val useFetchedCover = manual.coverPath.isBlank() && fetched.coverPath.isNotBlank()
        return manual.copy(
            album = if (useFetchedAlbum) fetched.album else manual.album,
            albumInfo = if (useFetchedAlbum) fetched.albumInfo else manual.albumInfo,
            year = if (useFetchedYear) fetched.year else manual.year,
            yearInfo = if (useFetchedYear) fetched.yearInfo else manual.yearInfo,
            originalYear = if (useFetchedYear) fetched.originalYear else manual.originalYear,
            editionYear = if (useFetchedYear) fetched.editionYear else manual.editionYear,
            genre = if (useFetchedGenre) fetched.genre else manual.genre,
            genreInfo = if (useFetchedGenre) fetched.genreInfo else manual.genreInfo,
            genres = if (useFetchedGenre && fetched.genres.isNotEmpty()) fetched.genres else manual.genres,
            language = if (useFetchedLang) fetched.language else manual.language,
            languageInfo = if (useFetchedLang) fetched.languageInfo else manual.languageInfo,
            languages = if (useFetchedLang && fetched.languages.isNotEmpty()) fetched.languages else manual.languages,
            coverPath = if (useFetchedCover) fetched.coverPath else manual.coverPath,
            releaseType = if (useFetchedAlbum) fetched.releaseType else manual.releaseType,
            isManuallyEdited = true,
            verified = true,
            pipelineVersion = MetadataStore.PIPELINE_VERSION
        )
    }

    private suspend fun post(progress: Progress) {
        currentProgress = progress
        for (listener in listeners) {
            try {
                listener(progress)
            } catch (e: Exception) {
                Log.w("MetadataScanner", "Progress listener failed", e)
            }
        }
    }
}