package com.musmusik.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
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

    private val mainHandler = Handler(Looper.getMainLooper())

    private val engineListener: () -> Unit = {
        mainHandler.post { updateSessionAndNotification() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        setupSession()
        PlayerEngine.addListener(engineListener)
        startInForeground()
        updateSessionAndNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> PlayerEngine.resume()
            ACTION_PAUSE -> PlayerEngine.pause()
            ACTION_STOP -> {
                PlayerEngine.stop()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        updateSessionAndNotification()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        PlayerEngine.stop()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        super.onDestroy()
        PlayerEngine.removeListener(engineListener)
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
            override fun onPlay() {
                PlayerEngine.resume()
                updateSessionAndNotification()
            }
            override fun onPause() {
                PlayerEngine.pause()
                updateSessionAndNotification()
            }
            override fun onStop() {
                PlayerEngine.stop()
                stopSelf()
            }
            override fun onSeekTo(pos: Long) {
                PlayerEngine.seekTo(pos.toInt())
                updateSessionAndNotification()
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
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO
                )
                .setState(state, position, if (playing) 1f else 0f)
                .build()
        )
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, PlayerEngine.title.ifEmpty { "MusMusik" })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, PlayerEngine.artist ?: "")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration.toLong())
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, PlayerEngine.cover)
                .build()
        )
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        var builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentIntent(openApp)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(PlayerEngine.title.ifEmpty { "MusMusik" })
            .setContentText(PlayerEngine.artist ?: "")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
        PlayerEngine.cover?.let { builder = builder.setLargeIcon(it) }

        val piPlay = PendingIntent.getService(
            this, 1,
            Intent(this, PlaybackService::class.java).setAction(ACTION_PLAY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val piPause = PendingIntent.getService(
            this, 2,
            Intent(this, PlaybackService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val piStop = PendingIntent.getService(
            this, 3,
            Intent(this, PlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (PlayerEngine.isPlaying()) {
            builder.addAction(0, "Пауза", piPause)
        } else {
            builder.addAction(0, "Играть", piPlay)
        }
        builder.addAction(0, "Стоп", piStop)
        builder = builder.setStyle(
            androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(
                    android.support.v4.media.session.MediaSessionCompat.Token
                        .fromToken(mediaSession!!.sessionToken)
                )
                .setShowActionsInCompactView(0, 1)
        )
        return builder.build()
    }
}
