package com.eazaz.ezwallpaper.wall

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun smooth(v: Float): Float { val x = v.coerceIn(0f, 1f); return x * x * (3 - 2 * x) }
internal fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)
internal fun argb(a: Float, r: Int, g: Int, b: Int): Int = Color.argb((clamp01(a) * 255).roundToInt(), r, g, b)

/** Makes the finished wallpaper picture for one photo: whole photo or filled, background, blur, dim. Done once per photo. */
object Composer {
    private const val MAX_ENLARGE = 3f

    fun photoRect(iw: Int, ih: Int, w: Int, h: Int, fit: String, position: String): RectF {
        val sx = w / iw.toFloat()
        val sy = h / ih.toFloat()
        if (fit == "fill") {
            val s = max(sx, sy)
            val pw = iw * s; val ph = ih * s
            return RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2)
        }
        val s = min(min(sx, sy), MAX_ENLARGE)
        val pw = iw * s; val ph = ih * s
        val freeX = w - pw; val freeY = h - ph
        // Nearly the same shape as the screen: no thin stripes at the edges.
        if (freeX < w * 0.015f && freeY < h * 0.015f) return RectF(0f, 0f, w.toFloat(), h.toFloat())
        val top = freeY * when (position) { "top" -> 0.16f; "bottom" -> 0.84f; else -> 0.5f }
        return RectF(freeX / 2, top, freeX / 2 + pw, top + ph)
    }

    fun compose(photo: Bitmap, w: Int, h: Int, fit: String, bg: String, position: String, dim: Int, blur: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val r = photoRect(photo.width, photo.height, w, h, fit, position)
        val covers = r.left <= 0.5f && r.top <= 0.5f && r.right >= w - 0.5f && r.bottom >= h - 0.5f
        if (covers) {
            c.drawBitmap(photo, null, r, p)
        } else if (bg == "blur") {
            blurredCopy(photo, w, h).let { b -> c.drawBitmap(b, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), p); b.recycle() }
            c.drawBitmap(photo, null, r, p)
        } else {
            blendBackground(photo, w, h, r).let { b -> c.drawBitmap(b, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), p); b.recycle() }
            drawFeathered(c, photo, r, w, h, p)
        }
        if (blur > 0) softBlur(out, c, blur, p)
        if (dim > 0) c.drawColor(argb(dim / 100f, 0, 0, 0))
        return out
    }

    /** The photo with edges that fade out, only where there is empty space next to them. */
    private fun drawFeathered(c: Canvas, photo: Bitmap, r: RectF, w: Int, h: Int, p: Paint) {
        // A little larger than the photo, so no half-covered pixel row stays behind as a thin line
        val all = RectF(r.left - 2, r.top - 2, r.right + 2, r.bottom + 2)
        c.saveLayer(all, null)
        c.drawBitmap(photo, null, r, p)
        val m = Paint()
        m.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        val f = 0.10f
        val clear = 0x00000000; val solid = 0xFF000000.toInt()
        val t = r.top > 1f; val b = r.bottom < h - 1f; val l = r.left > 1f; val e = r.right < w - 1f
        if (t || b) {
            m.shader = LinearGradient(
                0f, r.top, 0f, r.bottom,
                intArrayOf(if (t) clear else solid, solid, solid, if (b) clear else solid), floatArrayOf(0f, f, 1 - f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawRect(all, m)
        }
        if (l || e) {
            m.shader = LinearGradient(
                r.left, 0f, r.right, 0f,
                intArrayOf(if (l) clear else solid, solid, solid, if (e) clear else solid), floatArrayOf(0f, f, 1 - f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawRect(all, m)
        }
        c.restore()
    }

    /** Continues the colours at the photo's edges into the empty space, getting calmer and darker further away. */
    private fun blendBackground(photo: Bitmap, w: Int, h: Int, r: RectF): Bitmap {
        val n = 24
        val mid = Bitmap.createScaledBitmap(photo, 96, 96, true)
        val mp = IntArray(96 * 96)
        mid.getPixels(mp, 0, 96, 0, 0, 96, 96)
        if (mid !== photo) mid.recycle()
        boxBlur(mp, 96, 96, 3, 2)
        fun at(x: Float, y: Float): Int = mp[(y * 95).roundToInt().coerceIn(0, 95) * 96 + (x * 95).roundToInt().coerceIn(0, 95)]
        val gw = n
        val gh = max(8, (n * h / w.toFloat()).roundToInt())
        val px = IntArray(gw * gh)
        val vertical = r.width() >= w - 2 // empty space above and below, not at the sides
        for (gy in 0 until gh) for (gx in 0 until gw) {
            val x = (gx + 0.5f) / gw * w
            val y = (gy + 0.5f) / gh * h
            val nx = ((x - r.left) / r.width()).coerceIn(0.02f, 0.98f)
            val ny = ((y - r.top) / r.height()).coerceIn(0.02f, 0.98f)
            val near = at(nx, ny)
            val away = max(max(r.top - y, y - r.bottom) / h, max(r.left - x, x - r.right) / w).coerceAtLeast(0f)
            var red = 0f; var gr = 0f; var bl = 0f
            for (k in 0 until 8) {
                val q = if (vertical) at((k + 0.5f) / 8, ny) else at(nx, (k + 0.5f) / 8)
                red += Color.red(q) / 8f; gr += Color.green(q) / 8f; bl += Color.blue(q) / 8f
            }
            val mix = smooth(away / 0.22f)
            val dark = 1f - 0.42f * smooth(away / 0.45f)
            px[gy * gw + gx] = Color.rgb(
                ((Color.red(near) * (1 - mix) + red * mix) * dark).toInt().coerceIn(0, 255),
                ((Color.green(near) * (1 - mix) + gr * mix) * dark).toInt().coerceIn(0, 255),
                ((Color.blue(near) * (1 - mix) + bl * mix) * dark).toInt().coerceIn(0, 255),
            )
        }
        boxBlur(px, gw, gh, 1, 2)
        val small = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888)
        small.setPixels(px, 0, gw, 0, 0, gw, gh)
        // Enlarge in two steps: smoother than one big jump.
        val step = Bitmap.createScaledBitmap(small, gw * 6, gh * 6, true)
        if (step !== small) small.recycle()
        val sp = IntArray(step.width * step.height)
        step.getPixels(sp, 0, step.width, 0, 0, step.width, step.height)
        boxBlur(sp, step.width, step.height, 4, 2)
        val out = Bitmap.createBitmap(step.width, step.height, Bitmap.Config.ARGB_8888)
        out.setPixels(sp, 0, step.width, 0, 0, step.width, step.height)
        step.recycle()
        return out
    }

    private fun blurredCopy(photo: Bitmap, w: Int, h: Int): Bitmap {
        val sw = max(16, w / 10); val sh = max(16, h / 10)
        val b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawBitmap(photo, null, photoRect(photo.width, photo.height, sw, sh, "fill", "center"), Paint(Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(sw * sh)
        b.getPixels(px, 0, sw, 0, 0, sw, sh)
        boxBlur(px, sw, sh, max(2, sw / 24), 3)
        for (i in px.indices) {
            val v = px[i]
            px[i] = Color.rgb((Color.red(v) * 0.72f).toInt(), (Color.green(v) * 0.72f).toInt(), (Color.blue(v) * 0.72f).toInt())
        }
        b.setPixels(px, 0, sw, 0, 0, sw, sh)
        return b
    }

    private fun softBlur(out: Bitmap, c: Canvas, blur: Int, p: Paint) {
        val sw = max(16, out.width / 4); val sh = max(16, out.height / 4)
        val small = Bitmap.createScaledBitmap(out, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        small.recycle()
        boxBlur(px, sw, sh, max(1, (blur * sw / 390f).roundToInt()), 3)
        val b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        b.setPixels(px, 0, sw, 0, 0, sw, sh)
        c.drawBitmap(b, Rect(0, 0, sw, sh), RectF(0f, 0f, out.width.toFloat(), out.height.toFloat()), p)
        b.recycle()
    }
}

/** Fast box blur (sliding window). Three passes look like a real soft blur. Result is opaque. */
internal fun boxBlur(px: IntArray, w: Int, h: Int, radius: Int, passes: Int) {
    val r = min(radius, (min(w, h) - 1) / 2)
    if (r < 1) return
    val tmp = IntArray(px.size)
    repeat(passes) {
        blurLines(px, tmp, w, h, r)  // rows, written turned by 90 degrees
        blurLines(tmp, px, h, w, r)  // columns, turned back
    }
}

private fun blurLines(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val n = 2 * r + 1
    for (y in 0 until h) {
        val o = y * w
        var a = 0; var b = 0; var c = 0
        for (i in -r..r) {
            val v = src[o + i.coerceIn(0, w - 1)]
            a += v shr 16 and 255; b += v shr 8 and 255; c += v and 255
        }
        for (x in 0 until w) {
            dst[x * h + y] = (255 shl 24) or (a / n shl 16) or (b / n shl 8) or (c / n)
            val v1 = src[o + min(x + r + 1, w - 1)]
            val v0 = src[o + max(x - r, 0)]
            a += (v1 shr 16 and 255) - (v0 shr 16 and 255)
            b += (v1 shr 8 and 255) - (v0 shr 8 and 255)
            c += (v1 and 255) - (v0 and 255)
        }
    }
}
