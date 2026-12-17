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

        // Order down the screen: the system clock, then the verse, then the times.
        val areaTop = clockBottom + h * 0.030f
        val areaBottom = shortcutsTop - h * 0.015f
        val area = areaBottom - areaTop

        val cardPad = w * 0.055f
        val textW = (inner - cardPad * 2).toInt()
        val ruleGap = h * 0.020f
        val refGap = h * 0.016f
        val ruleW = w * 0.11f
        val groupGap = h * 0.032f

        // prayer chips, measured first so the verse can take the space that is left
        val boxGap = w * 0.018f
        val boxW = (inner - boxGap * 4) / 5f
        val boxH = w * 0.125f
        val boxRadius = w * 0.030f

        val refPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GOLD; textSize = w * 0.029f; letterSpacing = 0.06f
            typeface = Typeface.create(serif, Typeface.BOLD)
        }
        val arPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F5F7.toInt() }
        val enPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBDC9D0.toInt(); typeface = Typeface.create(serif, Typeface.ITALIC)
        }

        val suraName = SURA_NAMES.getOrNull(verse.sura - 1) ?: "Sura ${verse.sura}"
        val refText = "{ $suraName ${verse.sura}:${verse.aya} }"

        var size = w * 0.075f
        var arL: StaticLayout
        var enL: StaticLayout
        while (true) {
            arPaint.textSize = size
            enPaint.textSize = size * 0.46f
            arL = centred(verse.ar, arPaint, textW)
            enL = centred(verse.en, enPaint, textW)
            val panel = refPaint.textSize + refGap + arL.height + ruleGap * 2 + enL.height + cardPad * 2
            if (panel + groupGap + boxH <= area || size <= w * 0.030f) break
            size -= 1.5f
        }

        val panelH = refPaint.textSize + refGap + arL.height + ruleGap * 2 + enL.height + cardPad * 2
        val groupH = panelH + groupGap + boxH
        val top = areaTop + ((area - groupH) / 2f).coerceAtLeast(0f)

        // ---- the verse panel
        val card = RectF(pad.toFloat(), top, (w - pad).toFloat(), top + panelH)
        val radius = w * 0.055f
        c.drawRoundRect(card, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x0DFFFFFF })
        c.drawRoundRect(
            card, radius, radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = w * 0.0016f; color = 0x1AFFFFFF
            },
        )

        var y = top + cardPad
        c.drawText(refText, (w - refPaint.measureText(refText)) / 2f, y + refPaint.textSize, refPaint)
        y += refPaint.textSize + refGap

        c.save(); c.translate(pad + cardPad, y); arL.draw(c); c.restore()
        y += arL.height + ruleGap
        c.drawRect(
            (w - ruleW) / 2f, y - w * 0.0008f, (w + ruleW) / 2f, y + w * 0.0008f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD },
        )
        y += ruleGap
        c.save(); c.translate(pad + cardPad, y); enL.draw(c); c.restore()

        // ---- the times: the next one is a solid pill, the rest are quiet chips
        val boxTop = top + panelH + groupGap
        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.024f; textAlign = Paint.Align.CENTER }
        val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = w * 0.034f; isFakeBoldText = true; textAlign = Paint.Align.CENTER
        }
        times.forEachIndexed { i, t ->
            val hi = t.name == next?.name
            val left = pad + i * (boxW + boxGap)
            val box = RectF(left, boxTop, left + boxW, boxTop + boxH)
            c.drawRoundRect(
                box, boxRadius, boxRadius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (hi) GOLD else 0x12FFFFFF },
            )
            if (!hi) c.drawRoundRect(
                box, boxRadius, boxRadius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = w * 0.0014f; color = 0x1AFFFFFF
                },
            )
            namePaint.color = if (hi) 0xB3000000.toInt() else 0xFF84949D.toInt()
            timePaint.color = if (hi) 0xFF0A0F14.toInt() else 0xFFEDF1F3.toInt()
            val cx = box.centerX()
            c.drawText(t.name, cx, boxTop + boxH * 0.40f, namePaint)
            c.drawText(
                Prayers.fmt(t.at).replace(" AM", "").replace(" PM", ""),
                cx, boxTop + boxH * 0.80f, timePaint,
            )
        }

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
