package com.zaid.quranlock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.runBlocking
import kotlin.concurrent.thread

object Hourly {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("hourly", Context.MODE_PRIVATE)

    var Context.running: Boolean
        get() = sp(this).getBoolean("running", false)
        set(v) { sp(this).edit().putBoolean("running", v).apply() }
    var Context.notifOn: Boolean
        get() = sp(this).getBoolean("notif", true)
        set(v) { sp(this).edit().putBoolean("notif", v).apply() }
    var Context.wallpaperOn: Boolean
        get() = sp(this).getBoolean("wall", false)
        set(v) { sp(this).edit().putBoolean("wall", v).apply() }
    var Context.lastRun: String
        get() = sp(this).getString("last", "never") ?: "never"
        set(v) { sp(this).edit().putString("last", v).apply() }

    fun nextTop(now: Long = System.currentTimeMillis()): Long = (now / 3_600_000L + 1) * 3_600_000L

    private fun pi(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 77, Intent(ctx, HourlyReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Returns true if an exact alarm was set, false if we had to fall back to an inexact one. */
    fun schedule(ctx: Context): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val t = nextTop()
        return if (canExact(ctx)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi(ctx)); true
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi(ctx)); false
        }
    }

    fun cancel(ctx: Context) = ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx))

    /** The actual hourly work. Returns a short human-readable result for the UI. */
    fun runOnce(ctx: Context): String {
        val verse = Quran.hourly(ctx)
        val out = mutableListOf<String>()
        if (ctx.notifOn) out += "notif=" + Notifier.post(ctx, verse)
        if (ctx.wallpaperOn) out += "wallpaper=" + WallpaperTest.apply(ctx, verse)
        runCatching {
            runBlocking {
                PrayerWidget().updateAll(ctx)
                VerseWidget().updateAll(ctx)
                TimesWidget().updateAll(ctx)
            }
        }.onFailure { out += "widget failed: ${it.message}" }
        val stamp = java.text.SimpleDateFormat("EEE HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        return "$stamp ${verse.ref} " + out.joinToString(", ")
    }
}

class HourlyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pending = goAsync()
        val app = ctx.applicationContext
        thread {
            try {
                with(Hourly) {
                    if (!app.running) return@thread
                    app.lastRun = runOnce(app)
                    schedule(app) // chain the next hour
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        with(Hourly) { if (ctx.running) schedule(ctx.applicationContext) }
    }
}
