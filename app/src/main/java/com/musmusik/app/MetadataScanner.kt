package com.musmusik.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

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
                null, null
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
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString()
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
                val channel = NotificationChannel(CHANNEL_ID, "Распознавание музыки", NotificationManager.IMPORTANCE_LOW)
                channel.setShowBadge(false)
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun builder(ctx: Context): NotificationCompat.Builder {
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, LibraryActivity::class.java),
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
            nm.notify(NOTIFICATION_ID, builder(ctx)
                .setContentText("Распознано $done из $total треков…")
                .setProgress(total.coerceAtLeast(1), done, false)
                .setOngoing(true).build())
        } catch (e: Exception) { Log.w("MetadataNotification", "Failed to show progress", e) }
    }

    fun showDone(ctx: Context, done: Int, total: Int) {
        try {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIFICATION_ID, builder(ctx)
                .setContentText("Распознавание завершено: $done из $total треков")
                .setProgress(0, 0, false).setOngoing(false).setAutoCancel(true).build())
        } catch (e: Exception) { Log.w("MetadataNotification", "Failed to show done", e) }
    }

    fun cancel(ctx: Context) {
        try { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(NOTIFICATION_ID) } catch (_: Exception) {}
    }
}

object MetadataScanner {
    data class Progress(val running: Boolean, val done: Int, val total: Int, val current: String)

    private const val LOCAL_WORKERS = 8
    private const val NETWORK_WORKERS = 8
    private const val AI_WORKERS = 2

    private val listeners = CopyOnWriteArrayList<(Progress) -> Unit>()
    // Initialized lazily so merely loading MetadataScanner during startup never
    // triggers coroutine dispatcher / thread-pool initialization.
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    @Volatile var currentProgress = Progress(false, 0, 0, "")
        private set
    @Volatile private var running = false
    @Volatile private var cancelled = false
    @Volatile var lastAiError: String = ""
        private set
    private var job: Job? = null

    fun addListener(listener: (Progress) -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
        try { listener(currentProgress) } catch (e: Exception) { Log.w("MetadataScanner", "Progress listener failed", e) }
    }
    fun removeListener(listener: (Progress) -> Unit) { listeners.remove(listener) }
    fun isRunning(): Boolean = running

    fun startAuto(context: Context) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("auto_metadata", true)) return
        MetadataStore.init(ctx)
        // Never re-scan the whole library on every app start. When a metadata
        // cache is already present, only tracks that are not in the store yet
        // are sent to the scanner; a full rescan is an explicit button action.
        val cacheLoaded = MetadataStore.all().isNotEmpty()
        start(ctx, force = false, onlyNew = cacheLoaded)
    }

    fun start(
        context: Context,
        force: Boolean,
        ignoreCache: Boolean = false,
        onlyNew: Boolean = false
    ) {
        val ctx = context.applicationContext
        synchronized(this) {
            if (running) return
            running = true
            cancelled = false
            publish(Progress(true, 0, 0, ""))
            job = scope.launch { scan(ctx, force, ignoreCache, onlyNew) }
        }
    }

    fun cancel() { cancelled = true; job?.cancel() }

    private fun trackLabel(t: ScanTrack): String =
        t.localMeta?.title?.ifBlank { t.tagTitle }?.ifBlank { t.displayName }
            ?: t.tagTitle.ifBlank { t.displayName }

    private fun trackMetaFromLocal(t: ScanTrack): TrackMeta {
        val local = t.localMeta
        return if (local != null) local else TrackMeta(
            title = t.tagTitle,
            artist = t.tagArtist,
            album = t.tagAlbum,
            year = t.tagYear,
            genre = t.tagGenre,
            source = MetadataStore.SOURCE_NONE
        )
    }

    private suspend fun scan(ctx: Context, force: Boolean, ignoreCache: Boolean, onlyNew: Boolean = false) {
        val done = AtomicInteger(0)
        var total = 0
        val lastPublish = AtomicLong(0L)
        val lastNotify = AtomicLong(0L)
        var lastLabel = ""
        fun report(label: String, forceReport: Boolean = false) {
            val d = done.get()
            val now = System.currentTimeMillis()
            if (forceReport || now - lastPublish.get() >= 250L) {
                lastPublish.set(now); lastLabel = label
                publish(Progress(true, d, total, label))
            }
            if (forceReport || now - lastNotify.get() >= 700L) {
                lastNotify.set(now); MetadataNotification.showProgress(ctx, d, total)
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
            MetadataStore.init(ctx)
            val oldSnapshot: Map<String, TrackMeta> = if (ignoreCache) {
                MetadataStore.all().also { MetadataStore.clearNonManual() }
            } else emptyMap()

            val loadedFromMediaStore = withContext(Dispatchers.IO) { ScanLibrary.load(ctx) }
            if (loadedFromMediaStore.isEmpty()) return
            val loaded = if (onlyNew) {
                loadedFromMediaStore.filter { MetadataStore.get(it.uri) == null }
            } else {
                loadedFromMediaStore
            }
            if (loaded.isEmpty()) return

            val all = loaded.map { t ->
                val old = if (ignoreCache) oldSnapshot[t.uri] else MetadataStore.get(t.uri)
                if (old != null && old.pipelineVersion < MetadataStore.PIPELINE_VERSION && !old.isManuallyEdited) {
                    t.copy(
                        tagTitle = t.tagTitle.takeUnless { it.equals(old.title, true) } ?: "",
                        tagArtist = t.tagArtist.takeUnless { it.equals(old.artist, true) } ?: "",
                        tagAlbum = t.tagAlbum.takeUnless { it.equals(old.album, true) } ?: "",
                        tagYear = if (t.tagYear == old.year) 0 else t.tagYear,
                        tagGenre = t.tagGenre.takeUnless { it.equals(old.genre, true) } ?: ""
                    )
                } else t
            }
            total = all.size
            MetadataRecognizer.resetCaches()
            publish(Progress(true, 0, total, ""))
            MetadataNotification.showProgress(ctx, 0, total)

            val pending = localPassLegacy(ctx, all, force, ignoreCache, done, ::report)
            if (pending.isNotEmpty() && !cancelled) {
                publish(Progress(true, done.get(), total, ""))
                MetadataNotification.showProgress(ctx, done.get(), total)
                val acoustIdKey = AcoustIdConfig.resolve(ctx)
                if (NetworkUtils.isOnline(ctx)) {
                    runNetworkPass(ctx, pending, acoustIdKey, aiKey, aiEndpoint, done, ::report)
                } else {
                    runOfflinePass(ctx, pending, done, ::report)
                }
            }
        } catch (e: CancellationException) {
            // cancelled
        } catch (e: Exception) {
            Log.e("MetadataScanner", "Metadata scan failed", e)
        } finally {
            MetadataStore.flush()
            LyricsStore.flush()
            try { MetadataStore.backupNow(ctx) } catch (e: Exception) { Log.w("MetadataScanner", "Backup failed", e) }
            synchronized(this) { running = false; job = null }
            cancelled = false
            val d = done.get()
            publish(Progress(false, d, total, lastLabel))
            if (d > 0) MetadataNotification.showDone(ctx, d, total) else MetadataNotification.cancel(ctx)
        }
    }


    /**
     * AI-first local pass: read embedded tags only (no network). Every track is
     * queued for the AI, including tracks with complete local ID3 tags and
     * manual tracks. Local tags are only a draft; manualFields stay hard anchors.
     */
    private suspend fun localPassAiFirst(
        ctx: Context,
        tracks: List<ScanTrack>,
        force: Boolean,
        ignoreCache: Boolean,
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
                        val local = LocalTags.read(ctx, uri, track.path)
                        if (local != null) track.localMeta = local

                        // AI-first never skips a track just because it already has
                        // local ID3 tags or a complete cached entry: every track is
                        // sent to AI. Local tags are the draft; manualFields stay
                        // locked so the model can still fix typos, replace
                        // compilation albums, fill empty year/language and replace
                        // a false "Саундтреки" genre.
                        val draft = buildAiDraft(existing, local, track)
                        val analyzedDraft = try {
                            AudioAnalysisService.ensureAnalyzed(ctx, track, draft)
                        } catch (e: Exception) {
                            Log.w("MetadataScanner", "Audio analysis failed during AI-first pass", e)
                            draft
                        }
                        MetadataStore.put(uri, analyzedDraft, save = false)
                        pending.add(track)
                        report(track.displayName, false)
                        if (pending.size % 20 == 0) MetadataStore.flush()
                    }
                }
            }
        }
        MetadataStore.flush()
        return pending
    }

    private fun isSourceChanged(track: ScanTrack, meta: TrackMeta): Boolean {
        val oldModified = meta.sourceModifiedAt
        val oldSize = meta.sourceSize
        return (track.sourceModifiedAt > 0L && oldModified > 0L && track.sourceModifiedAt != oldModified) ||
            (track.sourceSize > 0L && oldSize > 0L && track.sourceSize != oldSize)
    }

    /**
     * Builds the AI-first draft sent to the model. Fresh local tags are the
     * source of truth for unlocked fields; fields locked by the user in
     * manualFields are copied from the existing entry and never touched.
     */
    private fun buildAiDraft(existing: TrackMeta?, local: TrackMeta?, track: ScanTrack): TrackMeta {
        val locked = existing?.manualFields ?: emptySet()
        val base = when {
            local != null -> local
            existing != null -> existing
            else -> TrackMeta(source = MetadataStore.SOURCE_NONE, needsRetry = true)
        }
        val analysisSource = if (existing != null && !isSourceChanged(track, existing)) existing else base
        var draft = base.copy(
            manualFields = locked,
            pipelineVersion = MetadataStore.PIPELINE_VERSION,
            updatedAt = System.currentTimeMillis(),
            bpm = analysisSource.bpm,
            musicalKey = analysisSource.musicalKey,
            keyConfidence = analysisSource.keyConfidence,
            energy = analysisSource.energy,
            audioAnalyzedAt = analysisSource.audioAnalyzedAt,
            sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L } ?: base.sourceModifiedAt,
            sourceSize = track.sourceSize.takeIf { it > 0L } ?: base.sourceSize
        )
        if (existing != null && locked.isNotEmpty()) {
            draft = draft.copy(
                title = if (ManualFields.TITLE in locked) existing.title else draft.title,
                titleInfo = if (ManualFields.TITLE in locked) existing.titleInfo else draft.titleInfo,
                artist = if (ManualFields.ARTIST in locked) existing.artist else draft.artist,
                artistInfo = if (ManualFields.ARTIST in locked) existing.artistInfo else draft.artistInfo,
                album = if (ManualFields.ALBUM in locked) existing.album else draft.album,
                albumInfo = if (ManualFields.ALBUM in locked) existing.albumInfo else draft.albumInfo,
                year = if (ManualFields.YEAR in locked) existing.year else draft.year,
                yearInfo = if (ManualFields.YEAR in locked) existing.yearInfo else draft.yearInfo,
                genre = if (ManualFields.GENRE in locked) existing.genre else draft.genre,
                genreInfo = if (ManualFields.GENRE in locked) existing.genreInfo else draft.genreInfo,
                language = if (ManualFields.LANGUAGE in locked) existing.language else draft.language,
                languageInfo = if (ManualFields.LANGUAGE in locked) existing.languageInfo else draft.languageInfo,
                coverPath = if (ManualFields.COVER in locked) existing.coverPath else draft.coverPath
            )
        } else if (draft.coverPath.isBlank() && existing != null) {
            draft = draft.copy(coverPath = existing.coverPath)
        }
        return draft
    }

    /**
     * AI-first verification: chunks of 15, 2 parallel workers. No catalog search.
     * After each result, pulls cover via CoverFinder when artist+title are known.
     */
    private suspend fun verifyWithAiFirst(
        ctx: Context,
        tracks: List<ScanTrack>,
        apiKey: String,
        endpoint: AiEndpoint,
        done: AtomicInteger,
        total: Int,
        report: (String, Boolean) -> Unit
    ) {
        val chunks = tracks.chunked(AiMetadataVerifier.BATCH_SIZE)
        val nextChunk = AtomicInteger(0)
        val processedTracks = AtomicInteger(0)

        fun markNeedsRetry(track: ScanTrack) {
            val current = MetadataStore.get(track.uri) ?: return
            if (!current.needsRetry) {
                MetadataStore.put(track.uri, current.copy(needsRetry = true), save = false)
            }
        }

        coroutineScope {
            val workers = min(AI_WORKERS, chunks.size.coerceAtLeast(1))
            repeat(workers) {
                launch(Dispatchers.IO) {
                    while (isActive && !cancelled) {
                        val ci = nextChunk.getAndIncrement()
                        if (ci >= chunks.size) break
                        val chunk = chunks[ci]
                        if (!NetworkUtils.isOnline(ctx)) {
                            for (t in chunk) markNeedsRetry(t)
                            processedTracks.addAndGet(chunk.size)
                            continue
                        }
                        val inputs = chunk.map { t ->
                            val m = MetadataStore.get(t.uri) ?: trackMetaFromLocal(t)
                            val fileName = t.displayName.ifBlank { t.path.substringAfterLast('/') }
                            AiMetadataVerifier.AiTrackInput(
                                fileName = fileName,
                                artist = m.artist,
                                title = m.title,
                                album = m.album,
                                year = m.year,
                                genre = m.genre,
                                language = m.language,
                                durationMs = t.duration,
                                candidates = emptyList(), // AI-first: no catalog search
                                hint = "",
                                manualFields = m.manualFields
                            )
                        }
                        val outcome = try {
                            AiMetadataVerifier.verifyBatchDetailed(inputs, apiKey, endpoint)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("MetadataScanner", "AI batch failed", e)
                            AiMetadataVerifier.BatchOutcome(
                                emptyMap(), inputs.indices.toSet(), fatal = true,
                                error = AiMetadataVerifier.lastError.ifBlank { "ИИ временно недоступен" }
                            )
                        }
                        if (outcome.error.isNotBlank()) lastAiError = outcome.error

                        var changedAny = false
                        for ((idx, result) in outcome.results) {
                            val track = chunk.getOrNull(idx) ?: continue
                            val input = inputs.getOrNull(idx) ?: continue
                            val current = MetadataStore.get(track.uri) ?: continue
                            var updated = AiMetadataVerifier.applyResult(
                                current, result, input.fileName, input.candidates
                            )
                            // Pull cover via CoverFinder by cleaned artist+title.
                            val needCover = updated.coverPath.isBlank() || !java.io.File(updated.coverPath).exists()
                            val hasName = updated.title.isNotBlank() || updated.artist.isNotBlank()
                            val nameChanged = updated.title != current.title || updated.artist != current.artist
                            if (hasName && (needCover || nameChanged)) {
                                val cover = try {
                                    AiMetadataVerifier.downloadCorrectedCover(
                                        ctx, track.uri, updated.artist, updated.title, track.duration
                                    )
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w("MetadataScanner", "Cover download failed", e)
                                    ""
                                }
                                if (cover.isNotBlank()) {
                                    updated = updated.copy(coverPath = cover)
                                }
                            }
                            if (updated != current) {
                                val stored = updated.copy(
                                    updatedAt = System.currentTimeMillis(),
                                    pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                    needsRetry = false,
                                    sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L } ?: updated.sourceModifiedAt,
                                    sourceSize = track.sourceSize.takeIf { it > 0L } ?: updated.sourceSize
                                )
                                MetadataStore.put(track.uri, stored, save = false)
                                // Silent write only (no system dialogs on mass autoscan).
                                TagWriter.write(ctx, track.uri, stored)
                                PlayerEngine.onMetadataUpdated(track.uri)
                                changedAny = true
                            } else if (current.needsRetry && idx !in outcome.failedIndices) {
                                MetadataStore.put(track.uri, current.copy(needsRetry = false), save = false)
                                changedAny = true
                            }
                        }
                        for (failedIdx in outcome.failedIndices) {
                            chunk.getOrNull(failedIdx)?.let { markNeedsRetry(it) }
                            changedAny = true
                        }
                        if (changedAny) MetadataStore.flush()
                        val p = processedTracks.addAndGet(chunk.size)
                        val label = chunk.lastOrNull()?.let { trackLabel(it) }.orEmpty()
                        report(label, false)
                        MetadataNotification.showProgress(ctx, min(done.get() + p, total), total)
                        if (outcome.fatal) {
                            // Mark remaining chunks as retry and stop.
                            for (rest in ci + 1 until chunks.size) {
                                for (t in chunks[rest]) markNeedsRetry(t)
                            }
                            MetadataStore.flush()
                            return@launch
                        }
                    }
                }
            }
        }
        // Count all AI-first tracks as done for progress.
        done.set(min(done.get() + tracks.size, total))
        MetadataNotification.showProgress(ctx, done.get(), total)
    }


    /** Legacy local pass (no AI key): resolve fully-tagged files locally, queue the rest for catalog search. */
    private suspend fun localPassLegacy(
        ctx: Context,
        tracks: List<ScanTrack>,
        force: Boolean,
        ignoreCache: Boolean,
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
                        val manual = existing?.takeIf { it.manualFields.isNotEmpty() }
                        if (manual != null) {
                            if (!force) {
                                // Manual tracks are not skipped entirely; if empty fields remain,
                                // enqueue for fill (legacy uses catalog fill only on force/manual fill path).
                                if (!manual.hasEmptyCoreFields && !manual.coverPath.isBlank() &&
                                    manual.pipelineVersion >= MetadataStore.PIPELINE_VERSION && !manual.needsRetry
                                ) {
                                    done.incrementAndGet()
                                } else {
                                    track.localMeta = manual
                                    pending.add(track)
                                }
                            } else {
                                track.localMeta = manual
                                pending.add(track)
                            }
                            report(track.displayName, false)
                            continue
                        }
                        val sourceChanged = existing != null && isSourceChanged(track, existing)
                        if (!force && !ignoreCache && existing != null &&
                            existing.pipelineVersion >= MetadataStore.PIPELINE_VERSION &&
                            !existing.needsRetry && !sourceChanged
                        ) {
                            val analyzed = try {
                                AudioAnalysisService.ensureAnalyzed(ctx, track, existing)
                            } catch (e: Exception) {
                                Log.w("MetadataScanner", "Audio analysis failed for cached track", e)
                                existing
                            }
                            if (analyzed != existing) MetadataStore.put(uri, analyzed, save = false)
                            done.incrementAndGet()
                            report(track.displayName, false)
                            continue
                        }
                        val local = LocalTags.read(ctx, uri, track.path)
                        if (local != null) track.localMeta = local
                        // Always queue newly discovered/forced tracks for the complete
                        // multi-source pass (tags + local analysis + catalog + AcoustID + AI).
                        val analysisSource = if (existing != null && !sourceChanged) existing else local
                        if (local != null) {
                            val draft = local.copy(
                                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                bpm = analysisSource?.bpm ?: local.bpm,
                                musicalKey = analysisSource?.musicalKey ?: local.musicalKey,
                                keyConfidence = analysisSource?.keyConfidence ?: local.keyConfidence,
                                energy = analysisSource?.energy ?: local.energy,
                                audioAnalyzedAt = analysisSource?.audioAnalyzedAt ?: local.audioAnalyzedAt,
                                sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L } ?: existing?.sourceModifiedAt ?: 0L,
                                sourceSize = track.sourceSize.takeIf { it > 0L } ?: existing?.sourceSize ?: 0L
                            )
                            val analyzed = try {
                                AudioAnalysisService.ensureAnalyzed(ctx, track, draft)
                            } catch (e: Exception) {
                                Log.w("MetadataScanner", "Audio analysis failed for local draft", e)
                                draft
                            }
                            MetadataStore.put(uri, analyzed, save = false)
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

    private suspend fun runNetworkPass(
        ctx: Context,
        pending: List<ScanTrack>,
        acoustIdKey: String,
        aiKey: String,
        aiEndpoint: AiEndpoint,
        done: AtomicInteger,
        report: (String, Boolean) -> Unit
    ) {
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
                            val existing = MetadataStore.get(track.uri)
                            val manual = existing?.takeIf { it.manualFields.isNotEmpty() }
                            var fetched: TrackMeta? = null
                            val base: TrackMeta = if (manual != null) {
                                val needsFill = manual.hasEmptyCoreFields || manual.coverPath.isBlank() || !manual.verified
                                fetched = if (needsFill) {
                                    try {
                                        MetadataRecognizer.recognizeForManualFill(ctx, track, acoustIdKey, manual)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Log.w("MetadataScanner", "Manual fill recognition failed", e)
                                        null
                                    }
                                } else null
                                if (needsFill) mergeManualFill(manual, fetched) else manual.copy(verified = true)
                            } else {
                                fetched = try {
                                    MetadataRecognizer.recognize(ctx, track, acoustIdKey)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w("MetadataScanner", "Multi-source recognition failed for ${track.displayName}", e)
                                    null
                                }
                                val proposed = fetched ?: MetadataRecognizer.recognizeOffline(track)
                                if (proposed != null && existing != null &&
                                    proposed.coverPath.isBlank() && existing.coverPath.isNotBlank() &&
                                    java.io.File(existing.coverPath).exists() &&
                                    existing.title.equals(proposed.title, true) &&
                                    existing.artist.equals(proposed.artist, true)
                                ) {
                                    MetadataFieldMerger.merge(
                                        existing, proposed.copy(coverPath = existing.coverPath),
                                        protectManual = true
                                    )
                                } else if (proposed != null) {
                                    MetadataFieldMerger.merge(existing, proposed, protectManual = true)
                                } else {
                                    existing ?: track.localMeta ?: TrackMeta(source = MetadataStore.SOURCE_NONE)
                                }
                            }

                            var merged = base.copy(
                                verified = true,
                                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                needsRetry = false,
                                updatedAt = System.currentTimeMillis(),
                                sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L } ?: base.sourceModifiedAt,
                                sourceSize = track.sourceSize.takeIf { it > 0L } ?: base.sourceSize
                            )

                            // AI verifies/grounds the combined multi-source result using
                            // real catalog candidates (never an AI-only empty-candidate pass).
                            if (aiKey.isNotBlank() && !cancelled) {
                                val candidates = collectVerificationCandidates(ctx, track, merged)
                                var result: AiMetadataVerifier.AiTrackResult? = null
                                try {
                                    result = AiMetadataVerifier.verifySingle(
                                        AiMetadataVerifier.AiTrackInput(
                                            fileName = track.displayName.ifBlank { track.path.substringAfterLast('/') },
                                            artist = merged.artist,
                                            title = merged.title,
                                            album = merged.album,
                                            year = merged.year,
                                            genre = merged.genre,
                                            language = merged.language,
                                            durationMs = track.duration,
                                            candidates = candidates,
                                            hint = "",
                                            manualFields = merged.manualFields
                                        ),
                                        aiKey,
                                        aiEndpoint
                                    )
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w("MetadataScanner", "AI verification failed for ${track.displayName}", e)
                                    lastAiError = AiMetadataVerifier.lastError.ifBlank { e.message ?: "ИИ недоступен" }
                                }
                                if (result == null && AiMetadataVerifier.lastError.isNotBlank()) {
                                    lastAiError = AiMetadataVerifier.lastError
                                }
                                if (result != null) {
                                    val fileName = track.displayName.ifBlank { track.path.substringAfterLast('/') }
                                    val before = merged
                                    var applied = AiMetadataVerifier.applyResult(merged, result, fileName, candidates)
                                    val nameChanged = applied.title != before.title || applied.artist != before.artist
                                    val needCover = applied.coverPath.isBlank() ||
                                        !java.io.File(applied.coverPath).exists() || nameChanged
                                    if (needCover && (applied.title.isNotBlank() || applied.artist.isNotBlank())) {
                                        try {
                                            val cover = AiMetadataVerifier.downloadCorrectedCover(
                                                ctx, track.uri, applied.artist, applied.title, track.duration
                                            )
                                            if (cover.isNotBlank()) applied = applied.copy(coverPath = cover)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            Log.w("MetadataScanner", "Corrected cover download failed", e)
                                        }
                                    }
                                    merged = applied
                                }
                            }

                            val analyzed = try {
                                AudioAnalysisService.ensureAnalyzed(ctx, track, merged)
                            } catch (e: Exception) {
                                Log.w("MetadataScanner", "Audio analysis failed", e)
                                merged
                            }
                            val stored = analyzed.copy(
                                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                needsRetry = false,
                                updatedAt = System.currentTimeMillis(),
                                sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L } ?: analyzed.sourceModifiedAt,
                                sourceSize = track.sourceSize.takeIf { it > 0L } ?: analyzed.sourceSize
                            )
                            MetadataStore.put(track.uri, stored, save = false)
                            if (stored.title.isNotBlank() || stored.artist.isNotBlank()) {
                                TagWriter.write(ctx, track.uri, stored)
                            }
                            PlayerEngine.onMetadataUpdated(track.uri)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("MetadataScanner", "Failed to recognize ${track.displayName}", e)
                            val old = MetadataStore.get(track.uri)
                            val base = old ?: track.localMeta ?: TrackMeta(source = MetadataStore.SOURCE_NONE)
                            MetadataStore.put(track.uri, base.copy(
                                needsRetry = true, updatedAt = System.currentTimeMillis(),
                                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L } ?: base.sourceModifiedAt,
                                sourceSize = track.sourceSize.takeIf { it > 0L } ?: base.sourceSize
                            ), save = false)
                        }
                        val d = done.incrementAndGet()
                        if (d % 10 == 0) MetadataStore.flush()
                        report(label, false)
                    }
                }
            }
        }
    }

    private suspend fun collectVerificationCandidates(
        ctx: Context,
        track: ScanTrack,
        meta: TrackMeta
    ): List<AiMetadataVerifier.AiCandidate> {
        val out = ArrayList<AiMetadataVerifier.AiCandidate>()
        val catalog = try {
            MetadataRecognizer.collectCandidatesForAi(ctx, track, meta)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MetadataScanner", "Candidate collection failed", e)
            emptyList()
        }
        out.addAll(catalog)
        return out.distinctBy {
            "${it.artist.lowercase()}|${it.title.lowercase()}|${it.album.lowercase()}"
        }.take(4)
    }

    private suspend fun runOfflinePass(
        ctx: Context,
        pending: List<ScanTrack>,
        done: AtomicInteger,
        report: (String, Boolean) -> Unit
    ) {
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
                            val existing = MetadataStore.get(track.uri)
                            val manual = existing?.takeIf { it.manualFields.isNotEmpty() }
                            val offline = MetadataRecognizer.recognizeOffline(track)
                            val base: TrackMeta = if (manual != null) {
                                mergeManualFill(manual, offline)
                            } else {
                                val proposed = offline ?: TrackMeta(source = MetadataStore.SOURCE_NONE)
                                MetadataFieldMerger.merge(existing, proposed, protectManual = true)
                            }
                            val storedBase = base.copy(
                                verified = base.verified || offline?.hasData == true,
                                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                                needsRetry = true,
                                updatedAt = System.currentTimeMillis(),
                                sourceModifiedAt = track.sourceModifiedAt.takeIf { it > 0L } ?: existing?.sourceModifiedAt ?: 0L,
                                sourceSize = track.sourceSize.takeIf { it > 0L } ?: existing?.sourceSize ?: 0L
                            )
                            val stored = try {
                                AudioAnalysisService.ensureAnalyzed(ctx, track, storedBase)
                            } catch (e: Exception) {
                                Log.w("MetadataScanner", "Audio analysis failed offline", e)
                                storedBase
                            }
                            MetadataStore.put(track.uri, stored, save = false)
                            if (offline != null) TagWriter.write(ctx, track.uri, stored)
                            PlayerEngine.onMetadataUpdated(track.uri)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("MetadataScanner", "Offline pass failed for ${track.displayName}", e)
                            val old = MetadataStore.get(track.uri)
                            val base = old ?: track.localMeta ?: TrackMeta(source = MetadataStore.SOURCE_NONE)
                            MetadataStore.put(track.uri, base.copy(
                                needsRetry = true, updatedAt = System.currentTimeMillis(),
                                pipelineVersion = MetadataStore.PIPELINE_VERSION
                            ), save = false)
                        }
                        val d = done.incrementAndGet()
                        if (d % 20 == 0) MetadataStore.flush()
                        report(label, false)
                    }
                }
            }
        }
    }

    private fun mergeManualFill(manual: TrackMeta, fetched: TrackMeta?): TrackMeta {
        if (fetched == null) return manual.copy(verified = true)
        val keepAlbum = manual.isManual(ManualFields.ALBUM) || manual.album.isNotBlank()
        val fetchedAlbumSafe = fetched.album.isNotBlank() &&
            TrackMatcher.normalize(fetched.album) != TrackMatcher.normalize(manual.title)
        val useFetchedAlbum = !keepAlbum && fetchedAlbumSafe && fetched.albumInfo.status != FieldStatus.UNKNOWN
        val useFetchedYear = !manual.isManual(ManualFields.YEAR) && manual.year <= 0 && fetched.year in 1850..2100 &&
            fetched.yearInfo.status != FieldStatus.UNKNOWN
        val manualGenreReal = GenreNormalizer.isReal(GenreNormalizer.normalize(manual.genre))
        val useFetchedGenre = !manual.isManual(ManualFields.GENRE) && !manualGenreReal && GenreNormalizer.isReal(fetched.genre) &&
            fetched.genreInfo.isReliable
        val manualLangUnknown = manual.language.isBlank() || manual.language == LanguageDetector.UNKNOWN
        val useFetchedLang = !manual.isManual(ManualFields.LANGUAGE) && manualLangUnknown && fetched.language.isNotBlank() &&
            fetched.language != LanguageDetector.UNKNOWN && fetched.languageInfo.status != FieldStatus.UNKNOWN
        val useFetchedCover = !manual.isManual(ManualFields.COVER) && manual.coverPath.isBlank() && fetched.coverPath.isNotBlank()
        return manual.copy(
            title = if (!manual.isManual(ManualFields.TITLE) && manual.title.isBlank()) fetched.title.ifBlank { manual.title } else manual.title,
            artist = if (!manual.isManual(ManualFields.ARTIST) && manual.artist.isBlank()) fetched.artist.ifBlank { manual.artist } else manual.artist,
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
            bpm = if (fetched.audioAnalyzedAt > 0L) fetched.bpm else manual.bpm,
            musicalKey = if (fetched.audioAnalyzedAt > 0L) fetched.musicalKey else manual.musicalKey,
            keyConfidence = if (fetched.audioAnalyzedAt > 0L) fetched.keyConfidence else manual.keyConfidence,
            energy = if (fetched.audioAnalyzedAt > 0L) fetched.energy else manual.energy,
            audioAnalyzedAt = if (fetched.audioAnalyzedAt > 0L) fetched.audioAnalyzedAt else manual.audioAnalyzedAt,
            manualFields = manual.manualFields,
            verified = true,
            pipelineVersion = MetadataStore.PIPELINE_VERSION
        )
    }

    private fun publish(progress: Progress) {
        currentProgress = progress
        for (listener in listeners) {
            try { listener(progress) } catch (e: Exception) { Log.w("MetadataScanner", "Progress listener failed", e) }
        }
    }
}
