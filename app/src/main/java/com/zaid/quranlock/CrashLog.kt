package com.zaid.quranlock

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The phone is tested away from a computer, so there is no logcat.
 * Any uncaught crash is written to a file and shown at the top of the screen on the next launch.
 */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "crash.txt")

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, error, "uncaught on ${thread.name}") }
            previous?.uncaughtException(thread, error)
        }
    }

    fun write(ctx: Context, error: Throwable, where: String) {
        val sw = StringWriter()
        PrintWriter(sw).use { error.printStackTrace(it) }
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val text = buildString {
            appendLine("$stamp  $where")
            appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine()
            append(sw.toString())
        }
        runCatching { file(ctx).writeText(text) }
    }

    fun read(ctx: Context): String? = runCatching {
        val f = file(ctx)
        if (f.exists() && f.length() > 0) f.readText() else null
    }.getOrNull()

    fun clear(ctx: Context) {
        runCatching { file(ctx).delete() }
    }

    fun deviceInfo(): String =
        "v${BuildConfig.VERSION_NAME} - Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) - ${Build.MANUFACTURER} ${Build.MODEL}"
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }
}

