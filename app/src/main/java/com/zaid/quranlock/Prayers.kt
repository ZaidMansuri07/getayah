package com.zaid.quranlock

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val PRAYER_NAMES = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")

data class PrayerTime(val name: String, val at: Long)

object Prayers {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("prayer", Context.MODE_PRIVATE)

    // Default location: Ahmedabad (used until a GPS fix is stored)
    fun lat(ctx: Context) = sp(ctx).getFloat("lat", 23.0225f).toDouble()
    fun lon(ctx: Context) = sp(ctx).getFloat("lon", 72.5714f).toDouble()
    fun hasFix(ctx: Context) = sp(ctx).contains("lat")

    fun offset(ctx: Context, i: Int) = sp(ctx).getInt("off$i", 0)
    fun setOffset(ctx: Context, i: Int, v: Int) = sp(ctx).edit().putInt("off$i", v).apply()

    fun manualEnabled(ctx: Context) = sp(ctx).getBoolean("manual", false)
    fun setManualEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("manual", v).apply()
    /** minutes after midnight */
    fun manualMinutes(ctx: Context, i: Int) = sp(ctx).getInt("man$i", listOf(5 * 60, 12 * 60 + 30, 16 * 60, 18 * 60 + 30, 20 * 60)[i])
    fun setManualMinutes(ctx: Context, i: Int, v: Int) = sp(ctx).edit().putInt("man$i", v).apply()

    @SuppressLint("MissingPermission")
    fun storeLastKnownLocation(ctx: Context): Boolean {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = try {
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        } catch (_: SecurityException) { null } ?: return false
        sp(ctx).edit().putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
        return true
    }

    fun forDay(ctx: Context, cal: Calendar): List<PrayerTime> {
        if (manualEnabled(ctx)) {
            val c = cal.clone() as Calendar
            return PRAYER_NAMES.mapIndexed { i, n ->
                c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
                c.add(Calendar.MINUTE, manualMinutes(ctx, i))
                PrayerTime(n, c.timeInMillis)
            }
        }
        val params = CalculationMethod.MUSLIM_WORLD_LEAGUE.parameters
        params.adjustments.fajr = offset(ctx, 0)
        params.adjustments.dhuhr = offset(ctx, 1)
        params.adjustments.asr = offset(ctx, 2)
        params.adjustments.maghrib = offset(ctx, 3)
        params.adjustments.isha = offset(ctx, 4)
        val dc = DateComponents(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
        val t = PrayerTimes(Coordinates(lat(ctx), lon(ctx)), dc, params)
        return listOf(t.fajr, t.dhuhr, t.asr, t.maghrib, t.isha).mapIndexed { i, d -> PrayerTime(PRAYER_NAMES[i], d.time) }
    }

    fun today(ctx: Context): List<PrayerTime> = forDay(ctx, Calendar.getInstance())

    fun next(ctx: Context, now: Long = System.currentTimeMillis()): PrayerTime {
        today(ctx).firstOrNull { it.at > now }?.let { return it }
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }
        return forDay(ctx, tomorrow).first()
    }

    fun fmt(ms: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))
}
