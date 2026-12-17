package com.zaid.quranlock

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val PRAYER_NAMES = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")

/** name shown in settings -> Adhan method */
val METHODS: List<Pair<String, CalculationMethod>> = listOf(
    "Karachi" to CalculationMethod.KARACHI,
    "Muslim World League" to CalculationMethod.MUSLIM_WORLD_LEAGUE,
    "ISNA" to CalculationMethod.NORTH_AMERICA,
    "Egyptian" to CalculationMethod.EGYPTIAN,
    "Umm al-Qura" to CalculationMethod.UMM_AL_QURA,
    "Dubai" to CalculationMethod.DUBAI,
    "Qatar" to CalculationMethod.QATAR,
    "Kuwait" to CalculationMethod.KUWAIT,
    "Singapore" to CalculationMethod.SINGAPORE,
    "Moonsighting Committee" to CalculationMethod.MOON_SIGHTING_COMMITTEE,
)

data class PrayerTime(val name: String, val at: Long, val fixed: Boolean = false)

object Prayers {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("prayer", Context.MODE_PRIVATE)

    // ---- location (default: Ahmedabad, until a GPS fix is stored)
    fun lat(ctx: Context) = sp(ctx).getFloat("lat", 23.0225f).toDouble()
    fun lon(ctx: Context) = sp(ctx).getFloat("lon", 72.5714f).toDouble()
    fun hasFix(ctx: Context) = sp(ctx).contains("lat")

    // ---- calculation
    fun methodIndex(ctx: Context) = sp(ctx).getInt("method", 1).coerceIn(0, METHODS.lastIndex)
    fun setMethodIndex(ctx: Context, i: Int) = sp(ctx).edit().putInt("method", i).apply()
    fun methodName(ctx: Context) = METHODS[methodIndex(ctx)].first

    fun hanafi(ctx: Context) = sp(ctx).getBoolean("hanafi", false)
    fun setHanafi(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("hanafi", v).apply()

    // ---- per prayer: an offset in minutes, or a fixed time of your own
    fun offset(ctx: Context, i: Int) = sp(ctx).getInt("off$i", 0)
    fun setOffset(ctx: Context, i: Int, v: Int) = sp(ctx).edit().putInt("off$i", v.coerceIn(-120, 120)).apply()

    fun isFixed(ctx: Context, i: Int) = sp(ctx).getBoolean("fix$i", false)
    /** minutes after midnight */
    fun fixedMinutes(ctx: Context, i: Int) =
        sp(ctx).getInt("man$i", listOf(5 * 60, 12 * 60 + 30, 16 * 60, 18 * 60 + 30, 20 * 60)[i])

    fun setFixed(ctx: Context, i: Int, minutes: Int) =
        sp(ctx).edit().putBoolean("fix$i", true).putInt("man$i", minutes).apply()

    fun clearFixed(ctx: Context, i: Int) = sp(ctx).edit().putBoolean("fix$i", false).apply()

    fun fixedCount(ctx: Context) = PRAYER_NAMES.indices.count { isFixed(ctx, it) }

    @SuppressLint("MissingPermission")
    fun storeLastKnownLocation(ctx: Context): Boolean {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = try {
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        } catch (_: SecurityException) { null } ?: return false
        sp(ctx).edit().putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
        return true
    }

    private fun midnight(cal: Calendar): Calendar = (cal.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    /**
     * Calculated times, with each prayer replaced by your own fixed time where you set one.
     * That is why both can be used at once.
     */
    fun forDay(ctx: Context, cal: Calendar): List<PrayerTime> {
        val calculated: List<Long> = runCatching {
            val params = METHODS[methodIndex(ctx)].second.parameters
            params.madhab = if (hanafi(ctx)) Madhab.HANAFI else Madhab.SHAFI
            params.adjustments.fajr = offset(ctx, 0)
            params.adjustments.dhuhr = offset(ctx, 1)
            params.adjustments.asr = offset(ctx, 2)
            params.adjustments.maghrib = offset(ctx, 3)
            params.adjustments.isha = offset(ctx, 4)
            val dc = DateComponents(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
            val t = PrayerTimes(Coordinates(lat(ctx), lon(ctx)), dc, params)
            listOf(t.fajr, t.dhuhr, t.asr, t.maghrib, t.isha).map { it.time }
        }.getOrElse { emptyList() }

        return PRAYER_NAMES.indices.map { i ->
            if (isFixed(ctx, i) || calculated.size != 5) {
                val c = midnight(cal)
                c.add(Calendar.MINUTE, fixedMinutes(ctx, i))
                PrayerTime(PRAYER_NAMES[i], c.timeInMillis, fixed = true)
            } else {
                PrayerTime(PRAYER_NAMES[i], calculated[i], fixed = false)
            }
        }
    }

    fun today(ctx: Context): List<PrayerTime> = forDay(ctx, Calendar.getInstance())

    fun next(ctx: Context, now: Long = System.currentTimeMillis()): PrayerTime {
        today(ctx).firstOrNull { it.at > now }?.let { return it }
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }
        return forDay(ctx, tomorrow).first()
    }

    fun fmt(ms: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))

    fun fmtMinutes(min: Int): String {
        val c = midnight(Calendar.getInstance()); c.add(Calendar.MINUTE, min)
        return fmt(c.timeInMillis)
    }
}
