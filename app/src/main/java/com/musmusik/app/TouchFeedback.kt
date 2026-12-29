package com.musmusik.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import kotlin.math.*

/** Short local UI transients only. No audio focus, music processing or microphone. */
internal object TouchFeedback {
    const val SOUND = "studio_sounds"
    const val TOUCH = "studio_haptics"
    const val MUTE = "studio_silence_while_playing"
    const val VOLUME = "studio_fx_volume"
    const val PACK = "studio_fx_pack"
    const val FIRM = "studio_firm_haptics"
    val packs = listOf("По материалу", "Механика", "Фарфор", "Бумага", "Электроника")
    private const val RATE = MaterialSound.SAMPLE_RATE
    private val worker = Executors.newSingleThreadExecutor()
    // Never layer rapid taps over one another. Keep the existing music-mute option.
    private val slots = Semaphore(1)
    private val cache by lazy { android.util.LruCache<String, ShortArray>(24) }

    internal fun pack(finish: String): Int = when(finish) {
        "glaze", "crystal", "malachite", "sakura", "prism", "seafoam", "bubble", "pearl", "lead" -> 2
        "velvet", "ivory", "cashmere", "washi", "letterpress", "sumi", "leaf", "album", "wood", "wash" -> 3
        "fiber", "dash", "tunnel", "glitch", "satellite", "pixel", "sign", "uv", "cad", "plasma" -> 4
        else -> 1
    }

    /** Damped material impacts, 40–78 ms. */
    internal fun transient(pack: Int, strong: Boolean): ShortArray {
        val random = java.util.Random(319L)
        var last = 0.0
        val count = if (pack==2) 1872 else 960
        return ShortArray(count) { i ->
            val t = i.toDouble()/RATE
            val x = t * (if (strong) .82 else 1.0)
            val noise = random.nextDouble()*2-1
            last = last*.62 + noise*.38
            val impact = when(pack) {
                2 -> (.45*sin(12418*x)+.28*sin(20832*x))*exp(-69*t)+.18*noise*exp(-690*t)
                3 -> (noise-last)*(.5+.32*sin(633*t))*exp(-92*t)
                4 -> (.64*sin(6850*x+190000*x*x)+.18*sin(17430*x))*exp(-250*t)
                else -> (last+.42*sin(2740*x))*exp(-283*t) + if(t>.01) .38*noise*exp(-323*(t-.01)) else 0.0
            }
            val envelope = min(1.0,min(i/10.0,(count-1-i)/60.0))
            (impact.coerceIn(-1.0,1.0)*envelope*24000).toInt().toShort()
        }
    }

    fun trigger(view: View, t: AppTheme, strong: Boolean = false, demo: Boolean = false) {
        if (!demo) KeyResponse.play(view,t)
        val context = view.context.applicationContext
        val prefs = ThemeManager.prefs(context)
        if (prefs.getBoolean(TOUCH,false)) {
            val firm = prefs.getBoolean(FIRM,false)
            view.performHapticFeedback(if (firm || strong) HapticFeedbackConstants.VIRTUAL_KEY
                else HapticFeedbackConstants.KEYBOARD_TAP)
        }
        if (!demo && (!prefs.getBoolean(SOUND,false) ||
            prefs.getBoolean(MUTE,true) && PlayerEngine.isPlaying())) return
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (manager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val volume = prefs.getInt(VOLUME,30).coerceIn(0,100) / 200f
        val choice = prefs.getInt(PACK,0).takeIf { it in 1..4 }
        val finish = t.controlFinish
        val profile = if (choice == null) Atelier.profile(finish) else null
        if (volume == 0f || !slots.tryAcquire()) return
        worker.execute {
            var output: AudioTrack? = null
            try {
                val key = "${choice ?: finish}/$strong"
                val data = cache.get(key) ?: (
                    (if (choice == null) MaterialSound.pcm(finish, strong) else null)
                    ?: profile?.voice?.pcm(profile.hz,strong)
                    ?: transient(choice ?: pack(finish),strong)
                ).also { cache.put(key,it) }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(data.size*2).build()
                output = track
                if (track.state != AudioTrack.STATE_UNINITIALIZED && track.write(data,0,data.size)==data.size) {
                    track.setVolume(volume)
                    track.play()
                    android.os.SystemClock.sleep(data.size*1000L/RATE+25)
                }
            } catch (_: RuntimeException) {
                // A missing audio output must never prevent a player action.
            } finally {
                try { output?.release() } finally { slots.release() }
            }
        }
    }
}
