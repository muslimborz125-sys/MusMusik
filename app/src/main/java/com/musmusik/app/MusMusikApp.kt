package com.musmusik.app

import android.app.Application
import android.os.Process
import android.util.Log

class MusMusikApp : Application() {

    override fun onCreate() {
        super.onCreate()
        PlayerEngine.init(this)
        MetadataStore.init(this)
        LyricsStore.init(this)
        installCrashReporter()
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
