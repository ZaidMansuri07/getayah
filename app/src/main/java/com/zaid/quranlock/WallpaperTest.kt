package com.zaid.quranlock

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextUtils
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

private const val GOLD = 0xFFE0B84C.toInt()

object WallpaperTest {
    private fun layout(text: String, paint: TextPaint, w: Int) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, w)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.15f).build()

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
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF0B1F2A.toInt(), 0xFF020608.toInt(), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)

        // Safe zones measured on ColorOS 16 (OPPO, Android 16):
        //   above CLOCK_BOTTOM  -> date + big clock
        //   below SHORTCUTS_TOP -> torch / camera buttons and the system quote line
        val clockBottom = h * 0.30f
        val shortcutsTop = h * 0.78f

        val pad = (w * 0.08f).toInt()
        val inner = w - 2 * pad

        val times = runCatching { Prayers.today(ctx) }.getOrElse { emptyList() }
        val next = runCatching { Prayers.next(ctx) }.getOrNull()

        // ================= info band, sitting directly under the system clock =================
        // Left: sura reference + translation. Right: the five prayer times.
        val colGap = inner * 0.06f
        val leftW = ((inner - colGap) * 0.56f).toInt()
        val rightW = (inner - colGap) * 0.44f
        val leftX = pad.toFloat()
        val rightX = pad + leftW + colGap

        val serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        val refPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEDEDED.toInt(); textSize = w * 0.032f; typeface = Typeface.create(serif, Typeface.BOLD)
        }
        val enPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCFCFCF.toInt(); textSize = w * 0.032f
            typeface = Typeface.create(serif, Typeface.ITALIC)
        }

        val suraName = SURA_NAMES.getOrNull(verse.sura - 1) ?: "Sura ${verse.sura}"
        val refText = "{ $suraName ${verse.sura}:${verse.aya} }"

        var bandY = clockBottom
        c.drawText(refText, leftX, bandY + refPaint.textSize, refPaint)
        val enTop = bandY + refPaint.textSize * 2.1f
        val enL = StaticLayout.Builder.obtain(verse.en, 0, verse.en.length, enPaint, leftW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.2f)
            .setMaxLines(4)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        c.save(); c.translate(leftX, enTop); enL.draw(c); c.restore()
        val leftBottom = enTop + enL.height

        // right column: one row per prayer, name left, time right, next one highlighted
        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.028f }
        val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.031f; isFakeBoldText = true }
        val rowStep = w * 0.049f
        var rowY = bandY + refPaint.textSize
        times.forEach { t ->
            val hi = t.name == next?.name
            namePaint.color = if (hi) GOLD else 0xFF9AA6AD.toInt()
            timePaint.color = if (hi) GOLD else 0xFFEDEDED.toInt()
            val s = Prayers.fmt(t.at).replace(" AM", "").replace(" PM", "")
            c.drawText(t.name, rightX, rowY, namePaint)
            c.drawText(s, rightX + rightW - timePaint.measureText(s), rowY, timePaint)
            rowY += rowStep
        }
        val rightBottom = rowY

        // ================= Arabic verse, centred in the space that is left =================
        val arTop = maxOf(leftBottom, rightBottom) + h * 0.045f
        val arBottom = shortcutsTop - h * 0.02f
        val arBand = arBottom - arTop

        if (arBand > h * 0.05f) {
            val arPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            var size = w * 0.082f
            var arL: StaticLayout
            while (true) {
                arPaint.textSize = size
                arL = layout(verse.ar, arPaint, inner)
                if (arL.height <= arBand || size <= w * 0.030f) break
                size -= 1.5f
            }
            val y = arTop + (arBand - arL.height) / 2f
            c.save(); c.translate(pad.toFloat(), y); arL.draw(c); c.restore()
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
            "ok (id $id, lockId ${wm.getWallpaperId(WallpaperManager.FLAG_LOCK)})"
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

