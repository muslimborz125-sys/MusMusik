package com.musmusik.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.content.SharedPreferences
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat

class PlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "musmusik_playback"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_PLAY = "com.musmusik.app.action.PLAY"
        private const val ACTION_PAUSE = "com.musmusik.app.action.PAUSE"
        private const val ACTION_STOP = "com.musmusik.app.action.STOP"

        private const val ACTION_NEXT = "com.musmusik.app.action.NEXT"
        private const val ACTION_PREVIOUS = "com.musmusik.app.action.PREVIOUS"
        private const val ACTION_FAVORITE = "com.musmusik.app.action.FAVORITE"

        fun startFor(context: Context) {
            val intent = Intent(context, PlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopFor(context: Context) {
            context.stopService(Intent(context, PlaybackService::class.java))
        }
    }

    private var mediaSession: MediaSession? = null
    private var cachedPlaceholder: Bitmap? = null
    private var cachedPlaceholderSeed = ""
    private var cachedPlaceholderTheme = ""

    private val mainHandler = Handler(Looper.getMainLooper())

    private val refresh = Runnable {
        if (PlayerEngine.isPrepared) updateSessionAndNotification()
        else stopSelf()
    }
    private val engineListener: () -> Unit = {
        mainHandler.removeCallbacks(refresh)
        mainHandler.post(refresh)
    }
    private val favoritesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "fav_" + PlayerEngine.currentUri()) engineListener()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        setupSession()
        PlayerEngine.addListener(engineListener)
        ThemeManager.prefs(this).registerOnSharedPreferenceChangeListener(favoritesListener)
        startInForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_NEXT -> PlayerEngine.playNext()
            ACTION_PREVIOUS -> PlayerEngine.playPrev()
            ACTION_FAVORITE -> PlayerEngine.toggleFavorite()
            ACTION_PLAY -> PlayerEngine.resume()
            ACTION_PAUSE -> PlayerEngine.pause()
            ACTION_STOP -> {
                PlayerEngine.stop()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        engineListener()
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        PlayerEngine.stop()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        super.onDestroy()
        PlayerEngine.removeListener(engineListener)
        ThemeManager.prefs(this).unregisterOnSharedPreferenceChangeListener(favoritesListener)
        mainHandler.removeCallbacks(refresh)
        stopForeground(STOP_FOREGROUND_REMOVE)
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "MusMusik", NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun startInForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(
                NOTIFICATION_ID, notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun setupSession() {
        val session = MediaSession(this, "MusMusik")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = PlayerEngine.resume()
            override fun onPause() = PlayerEngine.pause()
            override fun onStop() = PlayerEngine.stop()
            override fun onSkipToPrevious() { PlayerEngine.playPrev() }
            override fun onSkipToNext() { PlayerEngine.playNext() }
            override fun onSeekTo(pos: Long) {
                PlayerEngine.seekTo(pos.coerceIn(0L, PlayerEngine.duration().toLong().coerceAtLeast(0L)).toInt())
            }
            override fun onCustomAction(action: String?, extras: Bundle?) {
                when (action) {
                    ACTION_FAVORITE -> PlayerEngine.toggleFavorite()
                    ACTION_STOP -> PlayerEngine.stop()
                }
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun updateSessionAndNotification() {
        val session = mediaSession ?: return
        val playing = PlayerEngine.isPlaying()
        val duration = PlayerEngine.duration().toLong()
        val position = PlayerEngine.position().toLong()
        val state = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val favorite = PlayerEngine.isFavorite()
        var commands = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (PlayerEngine.canAdvance()) commands = commands or PlaybackState.ACTION_SKIP_TO_NEXT
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(commands)
                .setExtras(Bundle().apply {
                    putBoolean("android.media.playback.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_NEXT", true)
                })
                .addCustomAction(ACTION_FAVORITE, favoriteLabel(favorite), heart(favorite))
                .addCustomAction(ACTION_STOP, "Остановить", R.drawable.ic_stop)
                .setState(state, position, if (playing) 1f else 0f)
                .build()
        )
        val theme = ThemeManager.current(this)
        val title = PlayerEngine.title.ifEmpty { "MusMusik" }
        val artwork = PlayerEngine.cover ?: placeholderArtwork(theme, title)
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, PlayerEngine.currentUri())
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, PlayerEngine.artist ?: "")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration.toLong())
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
                .build()
        )
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun placeholderArtwork(theme: AppTheme, title: String): Bitmap? {
        val cached = cachedPlaceholder
        if (cached != null && !cached.isRecycled &&
            cachedPlaceholderSeed == title && cachedPlaceholderTheme == theme.id) return cached
        return try {
            val size = (96 * resources.displayMetrics.density).toInt().coerceIn(96, 256)
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val drawable = PlaceholderArtDrawable(theme, title)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            cachedPlaceholder = bmp
            cachedPlaceholderSeed = title
            cachedPlaceholderTheme = theme.id
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    private fun heart(active: Boolean) = if (active) R.drawable.heart_filled else R.drawable.heart_empty
    private fun favoriteLabel(active: Boolean) = if (active) "Убрать из избранного" else "В избранное"

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val theme = ThemeManager.current(this)
        val title = PlayerEngine.title.ifEmpty { "MusMusik" }

        var builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentIntent(openApp)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(PlayerEngine.artist ?: "")
            .setColor(theme.accent)
            .setColorized(false)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
        (PlayerEngine.cover ?: placeholderArtwork(theme, title))?.let { builder = builder.setLargeIcon(it) }

        fun add(icon: Int, label: String, action: String) {
            val command = PendingIntent.getService(
                this, 0, Intent(this, PlaybackService::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(icon, label, command)
        }
        val favorite = PlayerEngine.isFavorite()
        val hasNext = PlayerEngine.canAdvance()
        add(R.drawable.ic_prev, "Назад", ACTION_PREVIOUS)
        if (PlayerEngine.isPlaying()) add(R.drawable.ic_pause, "Пауза", ACTION_PAUSE)
        else add(R.drawable.ic_play, "Играть", ACTION_PLAY)
        if (hasNext) add(R.drawable.ic_next, "Вперёд", ACTION_NEXT)
        add(heart(favorite), favoriteLabel(favorite), ACTION_FAVORITE)
        add(R.drawable.ic_stop, "Стоп", ACTION_STOP)
        builder = builder.setStyle(
            androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(
                    android.support.v4.media.session.MediaSessionCompat.Token
                        .fromToken(mediaSession!!.sessionToken)
                )
                .setShowActionsInCompactView(0, 1, 2)
        )
        return builder.build()
    }
}
