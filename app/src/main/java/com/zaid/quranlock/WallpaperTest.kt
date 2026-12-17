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

        val arPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val enPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB8C7CF.toInt(); textSize = w * 0.036f }
        val refPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0B84C.toInt(); textSize = w * 0.034f }

        // --- prayer row: anchored so its last baseline clears the shortcut buttons ---
        val times = runCatching { Prayers.today(ctx) }.getOrElse { emptyList() }
        val next = runCatching { Prayers.next(ctx) }.getOrNull()
        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.030f }
        val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w * 0.042f; isFakeBoldText = true }
        val rowHeight = namePaint.textSize + timePaint.textSize * 1.6f
        val rowNameY = shortcutsTop - rowHeight + namePaint.textSize

        if (times.isNotEmpty()) {
            val colW = inner / times.size.toFloat()
            times.forEachIndexed { i, t ->
                val hi = t.name == next?.name
                namePaint.color = if (hi) 0xFFE0B84C.toInt() else 0xFF8FA3AD.toInt()
                timePaint.color = if (hi) 0xFFE0B84C.toInt() else Color.WHITE
                val cx = pad + colW * i + colW / 2
                c.drawText(t.name, cx - namePaint.measureText(t.name) / 2, rowNameY, namePaint)
                val s = Prayers.fmt(t.at).replace(" AM", "").replace(" PM", "")
                c.drawText(s, cx - timePaint.measureText(s) / 2, rowNameY + timePaint.textSize * 1.5f, timePaint)
            }
        }

        // --- verse block: centred in whatever space is left between clock and prayer row ---
        val bandTop = clockBottom
        val bandBottom = rowNameY - namePaint.textSize - h * 0.05f
        val band = bandBottom - bandTop
        val gapArEn = h * 0.025f
        val gapEnRef = h * 0.018f

        var size = w * 0.078f
        var arL: StaticLayout
        var enL: StaticLayout
        while (true) {
            arPaint.textSize = size
            enPaint.textSize = size * 0.48f
            arL = layout(verse.ar, arPaint, inner)
            enL = layout(verse.en, enPaint, inner)
            val total = arL.height + gapArEn + enL.height + gapEnRef + refPaint.textSize
            if (total <= band || size <= w * 0.028f) break
            size -= 1.5f
        }

        val total = arL.height + gapArEn + enL.height + gapEnRef + refPaint.textSize
        var y = bandTop + (band - total) / 2f
        c.save(); c.translate(pad.toFloat(), y); arL.draw(c); c.restore()
        y += arL.height + gapArEn
        c.save(); c.translate(pad.toFloat(), y); enL.draw(c); c.restore()
        y += enL.height + gapEnRef
        val ref = "${verse.sura}:${verse.aya}"
        c.drawText(ref, (w - refPaint.measureText(ref)) / 2f, y + refPaint.textSize, refPaint)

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
