package com.zaid.quranlock

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Translations that are not bundled.
 *
 * Mufti Taqi Usmani's translation is under copyright, so it is NOT shipped in the APK or the
 * repository. The app downloads it once onto this device, from quran.com, and then works offline.
 */
object Translations {
    const val SAHIH = "sahih"
    const val USMANI = "usmani"

    private const val USMANI_URL = "https://api.quran.com/api/v4/quran/translations/84"
    private val TAGS = Regex("<[^>]*>")

    private fun sp(ctx: Context) = ctx.getSharedPreferences("translation", Context.MODE_PRIVATE)
    private fun file(ctx: Context) = File(ctx.filesDir, "usmani.bin")

    fun active(ctx: Context): String = sp(ctx).getString("active", SAHIH) ?: SAHIH
    fun setActive(ctx: Context, id: String) = sp(ctx).edit().putString("active", id).apply()
    fun isDownloaded(ctx: Context) = file(ctx).length() > 0

    fun label(id: String) = if (id == USMANI) "Mufti Taqi Usmani" else "Saheeh International"

    /** Blocking: call off the main thread. Returns a human-readable status. */
    fun downloadUsmani(ctx: Context): String = try {
        val conn = (URL(USMANI_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Accept", "application/json")
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val arr = JSONObject(body).getJSONArray("translations")
        if (arr.length() != 6236) {
            "unexpected verse count ${arr.length()}, not saved"
        } else {
            val text = buildString {
                for (i in 0 until arr.length()) {
                    if (i > 0) append('\n')
                    append(TAGS.replace(arr.getJSONObject(i).getString("text"), "").trim())
                }
            }
            GZIPOutputStream(file(ctx).outputStream()).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
            cache = null
            "downloaded ${arr.length()} verses (${file(ctx).length() / 1024} KB)"
        }
    } catch (t: Throwable) {
        "${t.javaClass.simpleName}: ${t.message}"
    }

    fun delete(ctx: Context): String {
        cache = null
        return if (file(ctx).delete()) "deleted" else "nothing to delete"
    }

    @Volatile private var cache: List<String>? = null

    /** Downloaded translation lines in mushaf order, or null if not present. */
    fun usmaniLines(ctx: Context): List<String>? {
        cache?.let { return it }
        val f = file(ctx)
        if (f.length() <= 0) return null
        return runCatching {
            GZIPInputStream(f.inputStream()).bufferedReader(Charsets.UTF_8).readLines()
        }.getOrNull()?.takeIf { it.size == 6236 }?.also { cache = it }
    }
}
