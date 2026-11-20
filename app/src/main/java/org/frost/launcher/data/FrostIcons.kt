package org.frost.launcher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import kotlin.math.roundToInt

/**
 * Frost's icon pack, made on the phone from each app's own icon: a dark glass
 * tile (the same fill, border and top highlight as Frost's cards) with the
 * app's symbol in the Frost red.
 *
 * The symbol comes from, in order:
 *  1. the app's themed-icon layer (Android 13 "monochrome"), made for exactly this;
 *  2. otherwise, whatever stands out from the icon's own background colour.
 */
object FrostIcons {
    private val ACCENT = Color.rgb(0xF2, 0x1D, 0x43)

    fun render(icon: Drawable, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val stroke = px / 72f
        val rect = RectF(stroke, stroke, px - stroke, px - stroke)
        val r = px * 0.30f

        // glass tile
        c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 18, 18, 22) })
        c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; color = Color.argb(46, 255, 255, 255)
        })
        c.drawLine(r, stroke * 2.2f, px - r, stroke * 2.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = stroke; color = Color.argb(30, 255, 255, 255)
        })

        // red symbol
        val mask = glyph(icon, px)
        c.drawBitmap(mask, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = ACCENT })
        return out
    }

    /** An ALPHA_8 mask of the app's symbol, centred in a px × px square. */
    private fun glyph(icon: Drawable, px: Int): Bitmap {
        // 1. the themed-icon layer: drawn on the full 108 dp canvas, its symbol sits in the middle
        //    (unless it is only a filled blob, like a plain circle: then the full icon says more)
        if (icon is AdaptiveIconDrawable && Build.VERSION.SDK_INT >= 33) icon.monochrome?.let {
            val mono = draw(it, px, 0f)
            if (!isBlob(mono)) return mono.extractAlpha()
        }
        // 2. the whole icon, slightly smaller than the tile; keep what differs from its background
        val mask = standOut(draw(icon, px, 0.07f))
        // a plain filled shape (a dot, a pill) reads better as its outline
        return if (isBlob(mask)) outline(mask, (px * 0.07f).roundToInt()) else mask
    }

    /** The shape's rim, r pixels wide: the mask minus the mask shrunk by r. */
    private fun outline(m: Bitmap, r: Int): Bitmap {
        val w = m.width; val h = m.height
        val a = IntArray(w * h).also { m.getPixels(it, 0, w, 0, 0, w, h) }.map { Color.alpha(it) }.toIntArray()
        fun erode(src: IntArray, horizontal: Boolean): IntArray {
            val out = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                var mn = 255
                for (k in -r..r) {
                    val xx = if (horizontal) x + k else x; val yy = if (horizontal) y else y + k
                    val v = if (xx in 0 until w && yy in 0 until h) src[yy * w + xx] else 0
                    if (v < mn) mn = v
                }
                out[y * w + x] = mn
            }
            return out
        }
        val inner = erode(erode(a, true), false)
        val px = IntArray(w * h) { i -> Color.argb((a[i] * (255 - inner[i]) / 255).coerceIn(0, 255), 255, 255, 255) }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).extractAlpha()
    }

    /** True when the shape fills almost all of its own bounding box: a dot, a pill, a square. */
    private fun isBlob(b: Bitmap): Boolean {
        val w = b.width; val h = b.height
        val p = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1; var n = 0
        for (y in 0 until h) for (x in 0 until w) if (Color.alpha(p[y * w + x]) > 128) {
            n++; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        if (n == 0) return true
        val box = (x1 - x0 + 1) * (y1 - y0 + 1)
        return n.toFloat() / box > 0.74f
    }

    private fun draw(d: Drawable, px: Int, inset: Float): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val i = (px * inset).roundToInt()
        val old = d.copyBounds()
        d.setBounds(i, i, px - i, px - i)
        d.draw(Canvas(b))
        d.bounds = old
        return b
    }

    /**
     * The icon's background colour is the most common colour just inside its edge.
     * Each pixel's alpha is how far its colour is from that background, stretched
     * to the icon's own range: the symbol (and its inner lines) stays, the
     * background and the icon's outline disappear.
     */
    private fun standOut(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val p = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        fun opaque(c: Int) = Color.alpha(c) >= 250

        // background: the commonest colour on rings 12–18 % in from the edge (inside the icon's shape)
        val ring = ArrayList<Int>()
        for (f in listOf(0.12f, 0.15f, 0.18f)) {
            val lo = (w * f).toInt(); val hi = w - 1 - lo
            for (k in lo..hi) { ring += p[lo * w + k]; ring += p[hi * w + k]; ring += p[k * w + lo]; ring += p[k * w + hi] }
        }
        val solid = ring.filter(::opaque)
        if (solid.size < ring.size / 3) {
            // no filled background (a symbol on a clear canvas): its own shape is the symbol
            return b.extractAlpha()
        }
        fun bucket(c: Int) = (Color.red(c) / 20) * 10000 + (Color.green(c) / 20) * 100 + Color.blue(c) / 20
        val top = solid.groupingBy(::bucket).eachCount().maxBy { it.value }.key
        val inTop = solid.filter { bucket(it) == top }
        val br = inTop.sumOf { Color.red(it) } / inTop.size
        val bgG = inTop.sumOf { Color.green(it) } / inTop.size
        val bb = inTop.sumOf { Color.blue(it) } / inTop.size

        val dist = FloatArray(w * h)
        for (i in p.indices) {
            val c = p[i]
            if (!opaque(c)) continue          // outside the icon's shape, and its soft edge
            val dr = Color.red(c) - br; val dg = Color.green(c) - bgG; val db = Color.blue(c) - bb
            dist[i] = kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat())
        }
        // stretch to this icon's contrast: the 97th percentile of distance is full strength
        val sorted = dist.filter { it > 0f }.sorted()
        if (sorted.isEmpty()) return b.extractAlpha()
        val full = sorted[((sorted.size - 1) * 0.97f).toInt()].coerceAtLeast(60f)
        val floor = full * 0.18f
        val out = IntArray(w * h)
        for (i in p.indices) {
            val v = ((dist[i] - floor) / (full - floor)).coerceIn(0f, 1f)
            if (v > 0f) out[i] = Color.argb((v * 255).toInt(), 255, 255, 255)
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).extractAlpha()
    }
}
