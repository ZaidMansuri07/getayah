package com.zaid.quranlock

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object WallpaperTest {
    private fun layout(text: String, paint: TextPaint, w: Int) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, w)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.15f).build()

    fun render(ctx: Context, verse: Verse): Bitmap {
        val dm = ctx.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF0B1F2A.toInt(), 0xFF020608.toInt(), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)

        val pad = (w * 0.08f).toInt()
        val inner = w - 2 * pad
        val top = (h * 0.34f).toInt()            // leave the system clock area free
        val bottom = (h * 0.80f).toInt()         // prayer list sits below

        val arPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val enPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB8C7CF.toInt(); textSize = w * 0.036f }
        val refPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0B84C.toInt(); textSize = w * 0.034f }

        var size = w * 0.075f
        var arL: StaticLayout
        var enL: StaticLayout
        do {
            arPaint.textSize = size
            arL = layout(verse.ar, arPaint, inner)
            enL = layout(verse.en, enPaint, inner)
            size -= 2f
        } while (arL.height + enL.height + 120 > bottom - top && size > w * 0.03f)

        var y = top.toFloat()
        c.save(); c.translate(pad.toFloat(), y); arL.draw(c); c.restore(); y += arL.height + 40
        c.save(); c.translate(pad.toFloat(), y); enL.draw(c); c.restore(); y += enL.height + 24
        val ref = "${verse.sura}:${verse.aya}"
        c.drawText(ref, (w - refPaint.measureText(ref)) / 2f, y + refPaint.textSize, refPaint)

        // Prayer times row
        val times = Prayers.today(ctx)
        val next = Prayers.next(ctx)
        val colW = inner / 5f
        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.032f }
        val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.04f; isFakeBoldText = true }
        val rowY = h * 0.86f
        times.forEachIndexed { i, t ->
            val hi = t.name == next.name
            namePaint.color = if (hi) 0xFFE0B84C.toInt() else 0xFF8FA3AD.toInt()
            timePaint.color = if (hi) 0xFFE0B84C.toInt() else Color.WHITE
            val cx = pad + colW * i + colW / 2
            c.drawText(t.name, cx - namePaint.measureText(t.name) / 2, rowY, namePaint)
            val s = Prayers.fmt(t.at).replace(" AM", "").replace(" PM", "")
            c.drawText(s, cx - timePaint.measureText(s) / 2, rowY + timePaint.textSize * 1.5f, timePaint)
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
