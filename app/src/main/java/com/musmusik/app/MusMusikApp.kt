package com.musmusik.app

import android.app.Application
import android.os.Process
import android.util.Log
import java.io.File

class MusMusikApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // CrashActivity runs in a separate :crash process. Do not initialize
        // playback/metadata subsystems there; the process only renders the
        // saved stacktrace and lets the user copy it.
        if (isCrashProcess()) return
        PlayerEngine.init(this)
        MetadataStore.init(this)
        LyricsStore.init(this)
        installCrashReporter()
    }

    private fun isCrashProcess(): Boolean = try {
        val raw = File("/proc/self/cmdline").readText()
        raw.trim('\u0000', '\n', '\r', ' ').endsWith(":crash")
    } catch (_: Throwable) {
        false
    }

    private fun installCrashReporter() {
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val trace = Log.getStackTraceString(e)
                getSharedPreferences("musmusik", MODE_PRIVATE)
                    .edit()
                    .putString("last_crash", trace.takeLast(4000))
                    .commit()
            } catch (ignored: Exception) {
                Log.w("MusMusikApp", "Failed to persist crash report", ignored)
            }
            if (system != null) {
                system.uncaughtException(t, e)
            } else {
                Process.killProcess(Process.myPid())
            }
        }
    }
}
