package com.zaid.quranlock

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

private const val GOLD = 0xFFC9A227.toInt()

object WallpaperTest {

    private fun centred(text: String, paint: TextPaint, w: Int) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, w)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.18f)
            .build()

    fun render(ctx: Context, verse: Verse): Bitmap {
        // displayMetrics reports the app WINDOW, which is shorter than the screen; a bitmap of that
        // size gets scaled up by the system and every safe zone shifts down. Use the real display.
        val dm = ctx.resources.displayMetrics
        val bounds = if (android.os.Build.VERSION.SDK_INT >= 30)
            runCatching { ctx.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds }.getOrNull()
        else null
        val w = bounds?.width()?.takeIf { it > 0 } ?: dm.widthPixels
        val h = bounds?.height()?.takeIf { it > 0 } ?: dm.heightPixels

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(
            0f, 0f, w.toFloat(), h.toFloat(),
            Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF0C1620.toInt(), 0xFF04080C.toInt(), Shader.TileMode.CLAMP)
            },
        )

        // Safe zones measured on ColorOS 16 (OPPO, Android 16).
        val clockBottom = h * 0.295f
        val shortcutsTop = h * 0.785f

        val pad = (w * 0.075f).toInt()
        val inner = w - 2 * pad
        val serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL)

        val times = runCatching { Prayers.today(ctx) }.getOrElse { emptyList() }
        val next = runCatching { Prayers.next(ctx) }.getOrNull()

        // ---------------- top band: reference on the left, the day's times on the right
        val refPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEDF1F3.toInt(); textSize = w * 0.033f
            typeface = Typeface.create(serif, Typeface.BOLD)
        }
        val suraName = SURA_NAMES.getOrNull(verse.sura - 1) ?: "Sura ${verse.sura}"
        c.drawText("{ $suraName ${verse.sura}:${verse.aya} }", pad.toFloat(), clockBottom + refPaint.textSize, refPaint)

        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.029f }
        val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.032f; isFakeBoldText = true }
        val colLeft = pad + inner * 0.56f
        val rowStep = w * 0.048f
        var rowY = clockBottom + refPaint.textSize
        times.forEach { t ->
            val hi = t.name == next?.name
            namePaint.color = if (hi) GOLD else 0xFF84949D.toInt()
            timePaint.color = if (hi) GOLD else 0xFFEDF1F3.toInt()
            val s = Prayers.fmt(t.at).replace(" AM", "").replace(" PM", "")
            c.drawText(t.name, colLeft, rowY, namePaint)
            c.drawText(s, (w - pad) - timePaint.measureText(s), rowY, timePaint)
            rowY += rowStep
        }

        val bandBottom = maxOf(rowY, clockBottom + refPaint.textSize * 2f)

        // ---------------- the verse: Arabic, a small rule, then the translation
        val areaTop = bandBottom + h * 0.035f
        val areaBottom = shortcutsTop - h * 0.015f
        val area = areaBottom - areaTop

        val cardPad = w * 0.055f
        val textW = (inner - cardPad * 2).toInt()
        val ruleGap = h * 0.022f
        val ruleW = w * 0.11f

        val arPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F5F7.toInt() }
        val enPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBDC9D0.toInt(); typeface = Typeface.create(serif, Typeface.ITALIC)
        }

        var size = w * 0.075f
        var arL: StaticLayout
        var enL: StaticLayout
        while (true) {
            arPaint.textSize = size
            enPaint.textSize = size * 0.46f
            arL = centred(verse.ar, arPaint, textW)
            enL = centred(verse.en, enPaint, textW)
            val need = arL.height + ruleGap * 2 + enL.height + cardPad * 2
            if (need <= area || size <= w * 0.032f) break
            size -= 1.5f
        }

        val contentH = arL.height + ruleGap * 2 + enL.height
        val cardH = contentH + cardPad * 2
        val cardTop = areaTop + ((area - cardH) / 2f).coerceAtLeast(0f)
        val card = RectF(pad.toFloat(), cardTop, (w - pad).toFloat(), cardTop + cardH)
        val radius = w * 0.055f

        c.drawRoundRect(card, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x0DFFFFFF })
        c.drawRoundRect(
            card, radius, radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = w * 0.0016f; color = 0x1AFFFFFF
            },
        )

        var y = cardTop + cardPad
        c.save(); c.translate(pad + cardPad, y); arL.draw(c); c.restore()
        y += arL.height + ruleGap

        c.drawRect(
            (w - ruleW) / 2f, y - w * 0.0008f, (w + ruleW) / 2f, y + w * 0.0008f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD },
        )
        y += ruleGap

        c.save(); c.translate(pad + cardPad, y); enL.draw(c); c.restore()

        return bmp
    }

    private fun backupFile(ctx: Context) = File(ctx.filesDir, "lock_backup.png")

    private fun backupOnce(ctx: Context, wm: WallpaperManager) {
        val f = backupFile(ctx)
        if (f.exists()) return
        runCatching {
            wm.getWallpaperFile(WallpaperManager.FLAG_LOCK)?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { i -> FileOutputStream(f).use { o -> i.copyTo(o) } }
            }
        }
    }

    /** Returns "ok" or the exception text, so the UI can show exactly what ColorOS did. */
    fun apply(ctx: Context, verse: Verse): String = try {
        val wm = WallpaperManager.getInstance(ctx)
        if (!wm.isWallpaperSupported) "not supported"
        else if (!wm.isSetWallpaperAllowed) "set wallpaper not allowed"
        else {
            backupOnce(ctx, wm)
            val id = wm.setBitmap(render(ctx, verse), null, true, WallpaperManager.FLAG_LOCK)
            "ok (id $id)"
        }
    } catch (t: Throwable) {
        "${t.javaClass.simpleName}: ${t.message}"
    }

    fun restore(ctx: Context): String = try {
        val wm = WallpaperManager.getInstance(ctx)
        val f = backupFile(ctx)
        if (f.exists() && f.length() > 0) {
            FileInputStream(f).use { wm.setStream(it, null, true, WallpaperManager.FLAG_LOCK) }
            "restored from backup"
        } else {
            wm.clear(WallpaperManager.FLAG_LOCK)
            "no backup, cleared lock wallpaper"
        }
    } catch (t: Throwable) {
        "${t.javaClass.simpleName}: ${t.message}"
    }
}
