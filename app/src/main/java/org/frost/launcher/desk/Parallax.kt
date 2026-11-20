package org.frost.launcher.desk

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import kotlin.math.roundToInt

/**
 * Parallax needs a wallpaper a little wider than the screen, so it can slide as
 * you move between pages. This makes a copy of your picture 25% wider than the
 * screen by continuing each row's edge colour outwards (seamless on a plain
 * background) and sets it on the home screen only. Your original file and the
 * lock screen wallpaper are not touched.
 */
object ParallaxWallpaper {
    fun widen(ctx: Context, uri: Uri): Bitmap {
        val dm = ctx.resources.displayMetrics
        val screenW = dm.widthPixels; val screenH = dm.heightPixels
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outHeight / (sample * 2) >= screenH) sample *= 2
        val raw = ctx.contentResolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Could not read that picture")
        // fit the screen's height
        val w = (raw.width * screenH.toFloat() / raw.height).roundToInt()
        val src = Bitmap.createScaledBitmap(raw, w, screenH, true)
        val target = (screenW * 1.25f).roundToInt()
        if (src.width >= target) {   // already wide enough: centre-crop to the target width
            return Bitmap.createBitmap(src, (src.width - target) / 2, 0, target, screenH)
        }
        val out = Bitmap.createBitmap(target, screenH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val left = (target - src.width) / 2
        val p = Paint()
        // continue each row's edge colour (the average of its outer 4 pixels) to the new edges
        for (y in 0 until screenH) {
            p.color = edge(src, y, 0 until minOf(4, src.width))
            c.drawLine(0f, y + 0.5f, left.toFloat(), y + 0.5f, p)
            p.color = edge(src, y, maxOf(0, src.width - 4) until src.width)
            c.drawLine((left + src.width).toFloat(), y + 0.5f, target.toFloat(), y + 0.5f, p)
        }
        c.drawBitmap(src, left.toFloat(), 0f, null)
        return out
    }

    private fun edge(b: Bitmap, y: Int, xs: IntRange): Int {
        var r = 0; var g = 0; var bl = 0; var n = 0
        for (x in xs) { val px = b.getPixel(x, y); r += Color.red(px); g += Color.green(px); bl += Color.blue(px); n++ }
        return if (n == 0) Color.BLACK else Color.rgb(r / n, g / n, bl / n)
    }

    fun apply(ctx: Context, bmp: Bitmap) {
        WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM)
    }
}
