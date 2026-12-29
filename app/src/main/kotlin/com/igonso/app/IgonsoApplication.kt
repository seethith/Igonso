package com.igonso.app

import android.app.Application
import com.igonso.app.data.IgonsoEngine
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IgonsoApplication : Application() {
    lateinit var engine: IgonsoEngine
        private set

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        engine = IgonsoEngine(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::engine.isInitialized) {
            engine.onTrimMemory(level)
        }
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        if (::engine.isInitialized) {
            engine.onTrimMemory(TRIM_MEMORY_COMPLETE)
        }
    }

    private fun installCrashRecorder() {
        val crashWriteLock = Any()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            synchronized(crashWriteLock) {
                runCatching {
                    val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                    val sw = StringWriter()
                    PrintWriter(sw).use { pw -> throwable.printStackTrace(pw) }
                    File(filesDir, CRASH_LOG_NAME).writeText("[$ts] Thread=${thread.name}\n$sw")
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        const val CRASH_LOG_NAME = "last_crash.txt"
    }
}
