package com.zaid.quranlock

import android.content.Context
import java.util.zip.GZIPInputStream

data class Verse(val sura: Int, val aya: Int, val ar: String, val en: String) {
    val ref get() = "$sura:$aya"
}

object Quran {
    @Volatile private var cache: List<Verse>? = null

    fun all(ctx: Context): List<Verse> = cache ?: synchronized(this) {
        cache ?: load(ctx).also { cache = it }
    }

    private fun load(ctx: Context): List<Verse> =
        GZIPInputStream(ctx.applicationContext.assets.open("quran.bin")).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotEmpty() && !it.startsWith("#") }.map {
                val p = it.split('|', limit = 4)
                Verse(p[0].toInt(), p[1].toInt(), p[2], p[3])
            }.toList()
        }

    /** Applies the translation the user picked, falling back to the bundled one. */
    private fun translated(ctx: Context, index: Int, base: Verse): Verse {
        if (Translations.active(ctx) != Translations.USMANI) return base
        val line = Translations.usmaniLines(ctx)?.getOrNull(index) ?: return base
        return base.copy(en = line)
    }

    /** Deterministic verse for the current clock hour: no stored state needed. */
    fun hourly(ctx: Context, nowMs: Long = System.currentTimeMillis()): Verse {
        val v = all(ctx)
        val i = ((nowMs / 3_600_000L) * 7919L % v.size).toInt()
        return translated(ctx, i, v[i])
    }

    fun random(ctx: Context): Verse {
        val v = all(ctx)
        val i = v.indices.random()
        return translated(ctx, i, v[i])
    }
}

