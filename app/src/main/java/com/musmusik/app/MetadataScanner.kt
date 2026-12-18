package com.musmusik.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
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
    var localMeta: TrackMeta? = null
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
            MediaStore.Audio.Media.DATA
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
                            duration = if (iDuration >= 0) c.getLong(iDuration) else 0L
                        )
                    )
                }
            }
        } catch (e: Exception) {
        }
        return result
    }
}

object TagWriter {
    fun write(context: Context, uri: String, meta: TrackMeta) {
        try {
            val values = ContentValues()
            if (meta.title.isNotBlank()) values.put(MediaStore.Audio.Media.TITLE, meta.title)
            if (meta.artist.isNotBlank()) values.put(MediaStore.Audio.Media.ARTIST, meta.artist)
            if (meta.album.isNotBlank()) values.put(MediaStore.Audio.Media.ALBUM, meta.album)
            if (meta.year > 0) values.put(MediaStore.Audio.Media.YEAR, meta.year)
            if (meta.genre.isNotBlank() && Build.VERSION.SDK_INT >= 30) {
                values.put(MediaStore.Audio.Media.GENRE, meta.genre)
            }
            if (values.size() == 0) return
            context.contentResolver.update(Uri.parse(uri), values, null, null)
        } catch (e: Exception) {
        }
    }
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
        }
    }

    fun cancel(ctx: Context) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.cancel(NOTIFICATION_ID)
        } catch (e: Exception) {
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

    /** 10 local tag readers + 15 parallel network workers. */
    private const val LOCAL_WORKERS = 10
    private const val NETWORK_WORKERS = 15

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
        private set

    private var job: Job? = null

    fun addListener(listener: (Progress) -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
        try {
            listener(currentProgress)
        } catch (e: Exception) {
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
            val savedKey = prefs.getString("acoustid_key", null)
            val apiKey = if (savedKey.isNullOrBlank()) AcoustId.DEFAULT_KEY else savedKey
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

            // Step 1: instant local pass (MediaMetadataRetriever, no internet).
            // Resolved tracks are counted in `done`; unresolved ones go to the network phase.
            val pending = localPass(ctx, all, force, ignoreCache, done, ::report)

            if (pending.isEmpty()) {
                report(lastLabel, forceReport = true)
                return
            }
            publish(Progress(true, done.get(), total, ""))
            MetadataNotification.showProgress(ctx, done.get(), total)

            val index = AtomicInteger(0)
            val workers = min(NETWORK_WORKERS, pending.size)
            coroutineScope {
                repeat(workers) {
                    launch(Dispatchers.IO) {
                        while (isActive && !cancelled) {
                            if (!NetworkUtils.isOnline(ctx)) break
                            val i = index.getAndIncrement()
                            if (i >= pending.size) break
                            val track = pending[i]
                            val label = track.localMeta?.title?.ifBlank { track.tagTitle }
                                ?: track.tagTitle.ifBlank { track.displayName }
                            try {
                                val manual = if (force) {
                                    MetadataStore.get(track.uri)?.takeIf { it.isManuallyEdited }
                                } else null
                                if (manual != null) {
                                    // Full rescan of a hand-edited track: keep every
                                    // filled user field, only fill empty ones.
                                    val needsFill = manual.album.isBlank() || manual.year <= 0 ||
                                        manual.genre.isBlank() || manual.language.isBlank()
                                    val merged = (if (needsFill) {
                                        val fetched = MetadataRecognizer.recognizeForManualFill(
                                            ctx, track, apiKey, manual
                                        )
                                        mergeManualFill(manual, fetched)
                                    } else {
                                        manual.copy(verified = true)
                                    }).copy(pipelineVersion = MetadataStore.PIPELINE_VERSION)
                                    if (merged != manual || !manual.verified ||
                                        manual.pipelineVersion != MetadataStore.PIPELINE_VERSION
                                    ) {
                                        MetadataStore.put(track.uri, merged, save = false)
                                        TagWriter.write(ctx, track.uri, merged)
                                        PlayerEngine.onMetadataUpdated(track.uri)
                                    }
                                } else {
                                    val meta = MetadataRecognizer.recognize(ctx, track, apiKey)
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
                                        val stored = fixed.copy(
                                            verified = true,
                                            pipelineVersion = MetadataStore.PIPELINE_VERSION
                                        )
                                        MetadataStore.put(track.uri, stored, save = false)
                                        TagWriter.write(ctx, track.uri, stored)
                                        PlayerEngine.onMetadataUpdated(track.uri)
                                    } else {
                                        val old = MetadataStore.get(track.uri)
                                        if (old == null) {
                                            MetadataStore.markNotFound(track.uri, save = false)
                                        } else if (!old.verified ||
                                            old.pipelineVersion != MetadataStore.PIPELINE_VERSION
                                        ) {
                                            MetadataStore.put(
                                                track.uri,
                                                old.copy(
                                                    verified = true,
                                                    pipelineVersion = MetadataStore.PIPELINE_VERSION
                                                ),
                                                save = false
                                            )
                                        }
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                // Leave the track unscanned so it is retried next launch.
                            }
                            val d = done.incrementAndGet()
                            if (d % 10 == 0) MetadataStore.flush()
                            report(label)
                        }
                    }
                }
            }
            // Step 2: batch AI verification of the regular search results.
            if (!cancelled) {
                publish(Progress(true, done.get(), total, "ИИ-проверка…"))
                MetadataNotification.showProgress(ctx, done.get(), total)
                verifyWithAi(ctx, pending, done.get(), total)
            }
        } catch (e: CancellationException) {
            // Cancelled by the user.
        } catch (e: Exception) {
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

    private suspend fun verifyWithAi(
        ctx: Context,
        tracks: List<ScanTrack>,
        done: Int,
        total: Int
    ) {
        if (!NetworkUtils.isOnline(ctx)) return
        val candidates = ArrayList<ScanTrack>()
        for (t in tracks) {
            val meta = MetadataStore.get(t.uri) ?: continue
            if (meta.isManuallyEdited) continue
            if (meta.title.isBlank() && meta.artist.isBlank() && meta.album.isBlank()) continue
            candidates.add(t)
        }
        if (candidates.isEmpty()) return

        var processed = 0
        for (chunk in candidates.chunked(AiMetadataVerifier.BATCH_SIZE)) {
            if (cancelled) break
            if (!NetworkUtils.isOnline(ctx)) break
            val inputs = withContext(Dispatchers.IO) {
                chunk.map { t ->
                    val m = MetadataStore.get(t.uri) ?: TrackMeta()
                    val fileName = t.displayName.ifBlank { t.path.substringAfterLast('/') }
                    val aiCandidates = try {
                        MetadataRecognizer.collectCandidatesForAi(ctx, t, m)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                    AiMetadataVerifier.AiTrackInput(
                        fileName = fileName,
                        artist = m.artist,
                        title = m.title,
                        album = m.album,
                        year = m.year,
                        genre = m.genre,
                        language = m.language,
                        durationMs = t.duration,
                        candidates = aiCandidates
                    )
                }
            }
            val shown = min(processed + chunk.size, candidates.size)
            publish(Progress(true, done, total, "ИИ-проверка $shown/${candidates.size}"))
            val results = try {
                AiMetadataVerifier.verifyBatch(inputs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            // Keep regular search results when the AI server is unavailable, but
            // do not hammer a dead/limited endpoint or silently pretend the chunk
            // was AI-verified: remember the reason and stop on fatal errors.
            if (results == null) {
                processed += chunk.size
                val err = AiMetadataVerifier.lastError.ifBlank { "ИИ временно недоступен" }
                lastAiError = err
                val fatal = !NetworkUtils.isOnline(ctx) ||
                    err.contains("Лимит запросов") ||
                    err.contains("HTTP 401") ||
                    err.contains("HTTP 403") ||
                    err.contains("HTTP 429") ||
                    err.contains("HTTP 5") ||
                    err.contains("Ошибка сети") ||
                    err.contains("Пустой ответ") ||
                    err.contains("Некорректный ответ")
                if (fatal) break
                delay(600L)
                continue
            }

            var changedAny = false
            for ((idx, result) in results) {
                val track = chunk.getOrNull(idx) ?: continue
                val input = inputs.getOrNull(idx) ?: continue
                val current = MetadataStore.get(track.uri) ?: continue
                if (current.isManuallyEdited) continue
                var updated = AiMetadataVerifier.applyResult(
                    current, result, input.fileName, input.candidates
                )
                val correctedName = updated.title != current.title ||
                    updated.artist != current.artist
                if (correctedName &&
                    (AiMetadataVerifier.isHighConfidence(result) || result.candidateIndex >= 0)
                ) {
                    val cover = try {
                        withContext(Dispatchers.IO) {
                            AiMetadataVerifier.downloadCorrectedCover(
                                ctx, track.uri, updated.artist, updated.title, track.duration
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ""
                    }
                    if (cover.isNotBlank()) updated = updated.copy(coverPath = cover)
                }
                if (updated != current) {
                    val stored = updated.copy(
                        updatedAt = System.currentTimeMillis(),
                        verified = true,
                        pipelineVersion = MetadataStore.PIPELINE_VERSION
                    )
                    MetadataStore.put(track.uri, stored, save = false)
                    TagWriter.write(ctx, track.uri, stored)
                    PlayerEngine.onMetadataUpdated(track.uri)
                    changedAny = true
                }
            }
            if (changedAny) MetadataStore.flush()
            processed += chunk.size
            MetadataNotification.showProgress(ctx, done, total)
        }
        MetadataStore.flush()
    }

    private suspend fun localPass(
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
                        if (!force && existing != null &&
                            existing.pipelineVersion >= MetadataStore.PIPELINE_VERSION
                        ) {
                            // Startup auto-scan: skip entries already processed by
                            // the current metadata pipeline. Entries from older
                            // versions are re-checked so old/AI-corrupted fields can heal.
                            done.incrementAndGet()
                            report(track.displayName, false)
                            continue
                        }
                        val local = LocalTags.read(ctx, uri, track.path)
                        if (local != null) track.localMeta = local
                        var needsNetwork = true
                        if (!ignoreCache && !force && local != null &&
                            LocalTags.isComplete(local, track.path) &&
                            LanguageDetector.titleLanguageLocked(
                                local.title, local.artist, local.album
                            )
                        ) {
                            val verified = local.copy(
                                verified = true,
                                pipelineVersion = MetadataStore.PIPELINE_VERSION
                            )
                            MetadataStore.put(uri, verified, save = false)
                            needsNetwork = false
                            try {
                                TagWriter.write(ctx, uri, verified)
                            } catch (e: Exception) {
                            }
                        }
                        if (needsNetwork) pending.add(track) else done.incrementAndGet()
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
        return manual.copy(
            album = manual.album.ifBlank { fetched.album },
            year = if (manual.year > 0) manual.year else fetched.year,
            genre = manual.genre.ifBlank { fetched.genre },
            language = manual.language.ifBlank { fetched.language },
            coverPath = manual.coverPath.ifBlank { fetched.coverPath },
            verified = true,
            pipelineVersion = MetadataStore.PIPELINE_VERSION
        )
    }

    private fun publish(progress: Progress) {
        currentProgress = progress
        for (listener in listeners) {
            try {
                listener(progress)
            } catch (e: Exception) {
            }
        }
    }
}
