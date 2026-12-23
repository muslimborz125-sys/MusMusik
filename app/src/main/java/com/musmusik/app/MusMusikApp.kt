package com.musmusik.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

class MusMusikApp : Application() {

    private var crashBaseContext: Context? = null
    private val crashHandling = AtomicBoolean(false)

    override fun attachBaseContext(base: Context) {
        // Install the global handler before anything else, including
        // super.attachBaseContext(), so even early process initialization
        // failures are persisted and shown on CrashActivity.
        crashBaseContext = base
        installCrashHandler(base)
        super.attachBaseContext(base)
    }

    override fun onCreate() {
        super.onCreate()
        // CrashActivity runs in a separate :crash process. Do not initialize
        // playback/metadata subsystems there; the process only renders the
        // saved stacktrace and lets the user copy it.
        if (isCrashProcess()) return
        // A corrupted cache or unavailable storage must never prevent the UI
        // from starting. Failures are logged (and remain visible in logcat)
        // while the application continues with a clean in-memory state.
        safeInit("PlayerEngine") { PlayerEngine.init(this) }
        safeInit("MetadataStore") { MetadataStore.init(this) }
        safeInit("LyricsStore") { LyricsStore.init(this) }
    }

    private inline fun safeInit(name: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            Log.e(TAG, "$name initialization failed", error)
        }
    }

    private fun isCrashProcess(): Boolean = try {
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            val raw = File("/proc/self/cmdline").readText()
            raw.trim('\u0000', '\n', '\r', ' ')
        }
        processName.endsWith(":crash")
    } catch (_: Throwable) {
        try {
            val raw = File("/proc/self/cmdline").readText()
            raw.trim('\u0000', '\n', '\r', ' ').endsWith(":crash")
        } catch (_: Throwable) {
            false
        }
    }

    private fun installCrashHandler(base: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (!crashHandling.compareAndSet(false, true)) {
                // A failure while reporting a crash must not recurse forever.
                try {
                    Process.killProcess(Process.myPid())
                } catch (_: Throwable) {
                }
                Runtime.getRuntime().halt(1)
                return@setDefaultUncaughtExceptionHandler
            }

            try {
                Log.e(TAG, "Uncaught exception in process", throwable)
            } catch (_: Throwable) {
            }

            // CrashActivity itself runs in :crash. Launching another crash screen
            // from that process would loop forever, so just terminate it.
            if (isCrashProcess()) {
                try {
                    previous?.uncaughtException(thread, throwable)
                } catch (_: Throwable) {
                }
                try {
                    Process.killProcess(Process.myPid())
                } catch (_: Throwable) {
                }
                Runtime.getRuntime().halt(1)
                return@setDefaultUncaughtExceptionHandler
            }

            val trace = try {
                buildCrashTrace(thread, throwable)
            } catch (_: Throwable) {
                "MusMusik crash report\nThread: ${thread.name}\n${throwable.javaClass.name}: ${throwable.message}"
            }
            val context = resolveCrashContext(base)
            var crashFile: File? = null

            try {
                val file = File(context.filesDir, CrashActivity.CRASH_FILE)
                file.writeText(trace)
                crashFile = file
            } catch (error: Throwable) {
                Log.e(TAG, "Failed to save crash stacktrace", error)
            }

            try {
                context.getSharedPreferences("musmusik", MODE_PRIVATE)
                    .edit()
                    .putString("last_crash", trace)
                    .commit()
            } catch (error: Throwable) {
                Log.e(TAG, "Failed to persist crash report", error)
            }

            try {
                val intent = Intent(context, CrashActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TASK or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                    putExtra(CrashActivity.EXTRA_TRACE_FILE, crashFile?.absolutePath.orEmpty())
                    putExtra(CrashActivity.EXTRA_TRACE_TEXT, trace)
                }
                context.startActivity(intent)
            } catch (error: Throwable) {
                Log.e(TAG, "Failed to open crash screen", error)
            }

            try {
                // Give the system a moment to start the separate :crash process.
                Thread.sleep(350L)
            } catch (_: Throwable) {
            }

            try {
                // Preserve the default behaviour (system crash dialog / app exit)
                // only as a last resort after our own screen has been requested.
                if (previous != null && crashFile == null) {
                    previous.uncaughtException(thread, throwable)
                }
            } catch (_: Throwable) {
            }

            try {
                Process.killProcess(Process.myPid())
            } catch (_: Throwable) {
            }
            Runtime.getRuntime().halt(1)
        }
    }

    private fun resolveCrashContext(base: Context): Context = try {
        applicationContext ?: crashBaseContext ?: base
    } catch (_: Throwable) {
        crashBaseContext ?: base
    }

    private fun buildCrashTrace(thread: Thread, throwable: Throwable): String {
        val writer = StringWriter()
        val printer = PrintWriter(writer)
        printer.println("MusMusik crash report")
        printer.println("Time: ${Date()}")
        printer.println("Thread: ${thread.name} (id=${thread.id})")
        printer.println(
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}, " +
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        )
        printer.println()
        throwable.printStackTrace(printer)
        printer.flush()
        return writer.toString()
    }

    companion object {
        private const val TAG = "MusMusikApp"
    }
}
