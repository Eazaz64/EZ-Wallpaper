package com.eazaz.ezwallpaper.wall

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The three effects. Each one is a pure drawing: draw(canvas, x) paints the moment x seconds after it started.
 * At x >= DURATION the picture stands still, so the wallpaper stops drawing and uses no battery.
 * Sizes are based on a 390-wide screen and scaled by s.
 */

private val HEAVY: Typeface = Typeface.create(Typeface.DEFAULT, 800, false)

// =================== Liquid Battery ===================

/** style: glow (golden line), photo (line in the photo's own colour), minimal (thin line), subtle (no line, soft edge). */
class LiquidEffect(private val base: Bitmap, private val accent: Int = Color.rgb(255, 200, 110)) {
    private val w = base.width
    private val h = base.height
    private val s = w / 390f
    private val full = RectF(0f, 0f, w.toFloat(), h.toFloat())
    private val path = Path()
    private val src = Rect()
    private val dst = RectF()
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG)
    private val greyDark = greyPaint(0.38f)
    private val greyMid = greyPaint(0.55f)
    private val greySoft = greyPaint(0.78f)
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }

    /** Black and white picture; k = how bright it stays */
    private fun greyPaint(k: Float) = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        val r = 0.213f * k; val g = 0.715f * k; val b = 0.072f * k
        colorFilter = ColorMatrixColorFilter(
            floatArrayOf(r, g, b, 0f, 6f, r, g, b, 0f, 7f, r, g, b, 0f, 13f, 0f, 0f, 0f, 1f, 0f),
        )
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    /** The photo in red tones, for a low battery. Works on every photo, also on green or blue ones. */
    private val redTone = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            floatArrayOf(0.26f, 0.87f, 0.09f, 0f, 48f, 0.07f, 0.24f, 0.02f, 0f, 6f, 0.05f, 0.18f, 0.02f, 0f, 6f, 0f, 0f, 0f, 1f, 0f),
        )
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    /** level and from are 0..1. x = seconds since the liquid started to move. */
    fun draw(c: Canvas, x: Float, level: Float, from: Float, style: String = "glow") {
        val calm = style == "minimal" || style == "subtle"
        val u = clamp01(x / DURATION)
        val t = max(0f, x - 0.15f)
        val k = if (u >= 1f) 1f else if (x < 0.15f) 0f else 1f - exp(-2.6f * t) * cos(4.4f * t)
        val lv = from + (level - from) * k
        val e = exp(-0.95f * t) * (1f - smooth(u))
        val amp = (if (calm) 3f + 9f * e else 5f + 22f * e) * s
        val ph = 2f + 11f * (1f - (1f - u).pow(3))
        val tilt = (if (calm) 0.05f else 0.16f) * e * cos(3.6f * x)
        val top = h * (1f - lv)
        val red = clamp01((0.21f - lv) / 0.05f)

        c.drawBitmap(base, null, full, when (style) { "subtle" -> greySoft; "minimal" -> greyMid; else -> greyDark })
        if (style == "subtle") {
            softEdge(c, top, tilt, red)
            return
        }

        if (!calm) {
            surface(top, -13f, amp, ph, tilt, closed = true)
            fill.shader = null
            fill.style = Paint.Style.FILL
            fill.color = if (red > 0.5f) argb(0.28f, 255, 90, 70) else argb(0.26f, 255, 240, 215)
            c.drawPath(path, fill)
        }

        surface(top, 0f, amp, ph, tilt, closed = true)
        c.save()
        c.clipPath(path)
        if (calm || e < 0.01f) {
            c.drawBitmap(base, null, full, photo)
        } else {
            // Wobble like looking through water
            val step = max(4, (4 * s).roundToInt())
            var y = max(0, (top - 60 * s).toInt())
            while (y < h) {
                val dx = 9f * s * e * sin(y / (17f * s) + ph * 2.4f)
                src.set(0, y, w, min(h, y + step))
                dst.set(dx - 10 * s, y.toFloat(), w + 10 * s + dx, y + step + 0.6f)
                c.drawBitmap(base, src, dst, photo)
                y += step
            }
        }
        if (red > 0f) { redTone.alpha = (255 * red * (if (calm) 0.7f else 0.9f)).roundToInt(); c.drawBitmap(base, null, full, redTone) }
        if (!calm) {
            fill.shader = LinearGradient(0f, top - 20 * s, 0f, top + 90 * s, argb(0.42f, 255, 255, 255), argb(0f, 255, 255, 255), Shader.TileMode.CLAMP)
            fill.color = Color.WHITE
            c.drawRect(0f, top - 60 * s, w.toFloat(), top + 90 * s, fill)
            fill.shader = null
            if (e > 0.02f) {
                line.strokeWidth = 1.5f * s
                line.color = argb(0.75f * min(1f, e * 1.7f), 255, 255, 255)
                val room = max(1f, h - top + 10 * s)
                for (i in 0 until 26) {
                    val r = (i * 0.618f) % 1f
                    val by = h - ((x * (120 + 130 * r) * s + i * 71 * s) % room)
                    val bx = (i * 97 % 390) * s + 8 * s * sin(x * 3 + i)
                    c.drawCircle(bx, by, (2 + 6 * r) * s, line)
                }
            }
        }
        c.restore()

        // The surface line
        surface(top, 0f, amp, ph, tilt, closed = false)
        if (calm) {
            line.strokeWidth = 1.2f * s
            line.color = if (red > 0.5f) argb(0.85f, 255, 110, 90) else argb(0.7f, 255, 255, 255)
            c.drawPath(path, line)
        } else {
            val tone = if (red > 0.5f) Color.rgb(255, 59, 32) else if (style == "photo") accent else Color.rgb(255, 200, 110)
            for ((width, a) in GLOW) {
                line.strokeWidth = width * s
                line.color = argb(a, Color.red(tone), Color.green(tone), Color.blue(tone))
                c.drawPath(path, line)
            }
            line.strokeWidth = (if (style == "photo") 2.4f else 3.5f) * s
            line.color = if (style == "photo") lighter(tone) else Color.WHITE
            c.drawPath(path, line)
        }
    }

    /** No line at all: the colour melts into the black and white part. */
    private fun softEdge(c: Canvas, y: Float, tilt: Float, red: Float) {
        val r = 48f * s
        val lean = tilt * 4f * r
        val top = if (y < r) 2 * y - r else y // near 100 % the fade leaves the screen, so the photo is fully coloured
        c.saveLayer(full, null)
        c.drawBitmap(base, null, full, photo)
        if (red > 0f) { redTone.alpha = (255 * red * 0.6f).roundToInt(); c.drawBitmap(base, null, full, redTone) }
        mask.shader = LinearGradient(w / 2f - lean, top - r, w / 2f + lean, top + r, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(full, mask)
        c.restore()
    }

    private fun lighter(v: Int) = Color.rgb((Color.red(v) + 2 * 255) / 3, (Color.green(v) + 2 * 255) / 3, (Color.blue(v) + 2 * 255) / 3)

    private fun surface(top: Float, off: Float, amp: Float, ph: Float, tilt: Float, closed: Boolean) {
        path.rewind()
        var px = 0f
        while (px <= 390f + 6f) {
            val y = top + off * s + amp * (sin(px / 62f + ph + off * 0.12f) + 0.45f * sin(px / 29f - ph * 1.6f)) + tilt * (px - 195f) * s
            if (px == 0f) path.moveTo(0f, y) else path.lineTo(px * s, y)
            px += 6f
        }
        if (closed) { path.lineTo(w + 6 * s, h.toFloat()); path.lineTo(0f, h.toFloat()); path.close() }
    }

    companion object {
        const val DURATION = 3.2f
        private val GLOW = listOf(26f to 0.10f, 17f to 0.16f, 9f to 0.30f)
    }
}

/** The photo's own strongest colour, made bright enough to glow. */
fun accentOf(pic: Bitmap): Int {
    val w = 36; val h = 72
    val small = Bitmap.createScaledBitmap(pic, w, h, true)
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    if (small !== pic) small.recycle()
    // 12 colour groups around the colour wheel; the group with the most vivid pixels wins
    val sum = Array(12) { FloatArray(4) }
    for (v in px) {
        val r = Color.red(v) / 255f; val g = Color.green(v) / 255f; val b = Color.blue(v) / 255f
        val hi = max(r, max(g, b)); val lo = min(r, min(g, b)); val d = hi - lo
        if (d < 0.08f) continue
        val hue = when (hi) { r -> ((g - b) / d + 6) % 6; g -> (b - r) / d + 2; else -> (r - g) / d + 4 }
        val t = sum[(hue * 2).toInt().coerceIn(0, 11)]; val weight = d * d
        t[0] += r * weight; t[1] += g * weight; t[2] += b * weight; t[3] += weight
    }
    val best = sum.maxByOrNull { it[3] } ?: return Color.WHITE
    if (best[3] < 0.5f) return Color.rgb(225, 230, 240) // black and white photo
    val r = best[0] / best[3]; val g = best[1] / best[3]; val b = best[2] / best[3]
    val k = 1f / max(0.2f, max(r, max(g, b)))
    return Color.rgb((r * k * 255).toInt().coerceIn(0, 255), (g * k * 255).toInt().coerceIn(0, 255), (b * k * 255).toInt().coerceIn(0, 255))
}

// =================== Broken Glass ===================

class GlassEffect(private val base: Bitmap) {
    private val w = base.width
    private val h = base.height
    private val s = w / 390f
    private val sy = h / 844f

    private class Hit(val k: Int, val d: Float, val a: Float, val m: Float)
    private class Shard(val path: Path, val box: RectF, val x: Float, val y: Float, val hits: List<Hit>, val r1: Float, val r2: Float, val r3: Float, val fallAt: Int)
    private class Moved(val sh: Shard, val dx: Float, val dy: Float, val u: Float, val fall: Float)

    private val full = RectF(0f, 0f, w.toFloat(), h.toFloat())
    private val dst = RectF()
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeWidth = 1.2f * s }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val inverse = Matrix()
    private val box = RectF()
    private var area: RectF? = null
    private var words: ((Canvas) -> Unit)? = null

    private val shards: List<Shard> = GlassShards.pieces.mapIndexed { i, p ->
        val n = p.size / 2
        var x = 0f; var y = 0f
        for (j in 0 until n) { x += p[2 * j] / n; y += p[2 * j + 1] / n }
        fun rnd(q: Int): Float { val v = sin(i * 12.9898 + q * 78.233) * 43758.5453; return (v - floor(v)).toFloat() }
        val path = Path()
        path.moveTo(p[0] * s, p[1] * sy)
        for (j in 1 until n) path.lineTo(p[2 * j] * s, p[2 * j + 1] * sy)
        path.close()
        val box = RectF(p[0] * s, p[1] * sy, p[0] * s, p[1] * sy)
        for (j in 1 until n) { box.left = min(box.left, p[2 * j] * s); box.right = max(box.right, p[2 * j] * s); box.top = min(box.top, p[2 * j + 1] * sy); box.bottom = max(box.bottom, p[2 * j + 1] * sy) }
        val hits = IMPACT.indices.map { k ->
            val d = hypot(x - IMPACT[k][0], y - IMPACT[k][1])
            Hit(k, d, atan2(y - IMPACT[k][1], x - IMPACT[k][0]), (if (k == 2) 5f else 10f) * exp(-d / 230f) + 2.2f)
        }
        val near = hits.minOf { it.d }
        Shard(path, box, x * s, y * sy, hits, rnd(1), rnd(2), rnd(3), if (near < 74f && rnd(4) < 0.62f) (STEP[2] + rnd(5) * 30).toInt() else Int.MAX_VALUE)
    }

    /** How long the change from one unlock count to the next one moves. */
    fun duration(from: Int, to: Int): Float = when {
        from == to || to < STEP[0] -> 0f
        shards.any { it.fallAt in (from + 1)..to } -> 2.2f
        STEP.any { it in (from + 1)..to } -> 0.75f
        else -> 0.4f
    }

    /**
     * from = unlocks before, to = unlocks now, x = seconds since this unlock. heal 0..1 repairs everything.
     * words paints the home screen text inside area. The text itself never moves: only the crack lines cut across it, so it stays readable.
     */
    fun draw(c: Canvas, x: Float, from: Int, to: Int, heal: Float, area: RectF?, words: ((Canvas) -> Unit)?) {
        this.area = area
        this.words = words
        val left = 1f - smooth(heal)
        var kick = 0f
        for (st in STEP) if (st in (from + 1)..to && x < 0.35f) kick = 1f - x / 0.35f
        c.drawBitmap(base, null, full, photo)
        words?.invoke(c)
        c.save()
        if (kick > 0f) c.translate(kick * 7 * s * sin(x * 95), kick * 5 * s * cos(x * 83))
        val moved = ArrayList<Moved>()
        for (sh in shards) {
            var dx = 0f; var dy = 0f; var u = 0f
            for (q in sh.hits) {
                val now = radius(q.k, to)
                if (q.d >= now) continue
                val v = if (q.d < radius(q.k, from)) 1f else clamp01((x - q.d / 2300f) / 0.14f)
                if (v <= 0f) continue
                u = max(u, v)
                dx += cos(q.a) * q.m * v * (0.5f + sh.r1); dy += sin(q.a) * q.m * v * (0.5f + sh.r1)
            }
            if (u * left <= 0.02f) continue
            val fall = if (sh.fallAt <= from) GONE else if (sh.fallAt <= to) max(0f, x - 0.12f - sh.r2 * 0.5f) else 0f
            fill.color = argb(min(1f, u * left * 1.5f), 7, 6, 15)
            c.drawPath(sh.path, fill)
            moved += Moved(sh, dx * s * left, dy * s * left, u * left, fall)
        }
        for (m in moved) if (m.fall <= 0f) piece(c, m, left)
        for (m in moved) if (m.fall > 0f) piece(c, m, left)
        for (k in STEP.indices) if (STEP[k] in (from + 1)..to && x < 0.4f) {
            val ix = IMPACT[k][0] * s; val iy = IMPACT[k][1] * sy
            fill.color = Color.WHITE
            fill.shader = RadialGradient(ix, iy, 190 * s * (0.4f + x * 2), argb(0.95f * (1 - x / 0.4f), 255, 255, 255), argb(0f, 255, 255, 255), Shader.TileMode.CLAMP)
            c.drawRect(-20f * s, -20f * s, w + 20 * s, h + 20 * s, fill)
            fill.shader = null
        }
        c.restore()
        if (heal > 0f && heal < 1f) {
            val y = h * (1.15f - 1.3f * heal); val r = 110 * s
            fill.color = Color.WHITE
            fill.shader = LinearGradient(
                0f, y - r, 0f, y + r,
                intArrayOf(argb(0f, 190, 220, 255), argb(0.75f, 235, 245, 255), argb(0f, 190, 220, 255)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, y - r, w.toFloat(), y + r, fill)
            fill.shader = null
        }
    }

    private fun piece(c: Canvas, m: Moved, left: Float) {
        val sh = m.sh; val u = m.u
        var fall = m.fall; var dx = m.dx; var dy = m.dy; var alpha = 1f
        if (fall > 0f) {
            if (left < 1f) { alpha = 1f - left; fall = 0f; dx = 0f; dy = 0f } // comes back while healing
            else if (fall > 1.6f) return
        }
        if (alpha <= 0.02f) return
        matrix.setTranslate(-sh.x, -sh.y)
        matrix.postScale(1 + 0.02f * u, 1 + 0.02f * u)
        matrix.postRotate(((sh.r3 - 0.5f) * 0.13f * u + fall * 5f * (sh.r3 - 0.5f)) * 57.29578f)
        matrix.postTranslate(sh.x + dx + fall * 40 * s * (sh.r2 - 0.5f), sh.y + dy + 620 * s * fall * fall)
        c.save()
        c.concat(matrix)
        shadow.color = argb(alpha, 26, 20, 48)
        shadow.setShadowLayer(max(0.1f, 7 * u * s), 0f, 3 * u * s, argb(0.7f * alpha, 0, 0, 0))
        c.drawPath(sh.path, shadow)
        c.save()
        c.clipPath(sh.path)
        val z = 1f + 0.10f * u * sh.r1
        val ox = (sh.r2 - 0.5f) * 30 * u * s; val oy = (sh.r3 - 0.5f) * 30 * u * s
        val l = sh.x - sh.x * z + ox; val t = sh.y - sh.y * z + oy
        dst.set(l, t, l + w * z, t + h * z)
        photo.alpha = (alpha * 255).roundToInt()
        c.drawBitmap(base, null, dst, photo)
        photo.alpha = 255
        val b = sh.r1 - 0.5f
        c.drawColor(if (b > 0) argb(b * 0.5f * u * alpha, 255, 255, 255) else argb(-b * 0.75f * u * alpha, 4, 2, 20))
        // Same words, same place, but only inside this piece of glass
        val a = area; val t2 = words
        if (a != null && t2 != null && fall <= 0f && touches(sh, a) && matrix.invert(inverse)) { c.concat(inverse); t2(c) }
        c.restore()
        edge.color = argb((0.35f + 0.6f * sh.r2) * u * alpha, 235, 242, 255)
        c.drawPath(sh.path, edge)
        c.restore()
    }

    private fun touches(sh: Shard, a: RectF): Boolean {
        val r = 24f * s
        box.set(sh.box.left - r, sh.box.top - r, sh.box.right + r, sh.box.bottom + r)
        return box.left < a.right && box.right > a.left && box.top < a.bottom && box.bottom > a.top
    }

    companion object {
        const val HEAL = 1.1f
        /** Unlocks at which a new hit lands. Between them the cracks keep growing with every unlock. */
        val STEP = intArrayOf(20, 45, 80)
        private const val GONE = 99f
        private val IMPACT = arrayOf(floatArrayOf(262f, 330f), floatArrayOf(96f, 560f), floatArrayOf(215f, 120f))

        fun radius(k: Int, unlocks: Int): Float {
            if (unlocks < STEP[k]) return 0f
            return when (k) {
                0 -> 95f + 120f * clamp01((unlocks - 20) / 25f)
                1 -> 95f + 235f * clamp01((unlocks - 45) / 35f)
                else -> 900f
            }
        }
    }
}

// =================== Power Up ===================

/** Finds the outlines in the photo and turns them into glowing neon lines (half size, made only when you plug in). */
object Neon {
    fun make(base: Bitmap): Bitmap {
        val w = max(32, base.width / 2); val h = max(32, base.height / 2)
        val small = Bitmap.createScaledBitmap(base, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== base) small.recycle()
        boxBlur(px, w, h, 1, 1)
        // Strongest colour change of the three channels, so red on green counts too
        val mag = IntArray(w * h); val sideways = BooleanArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            var best = 0
            var sh = 0
            while (sh <= 16) {
                val a = px[i - w - 1] shr sh and 255; val b = px[i - w] shr sh and 255; val c = px[i - w + 1] shr sh and 255
                val d = px[i - 1] shr sh and 255; val e = px[i + 1] shr sh and 255
                val f = px[i + w - 1] shr sh and 255; val g = px[i + w] shr sh and 255; val q = px[i + w + 1] shr sh and 255
                val gx = abs((c + 2 * e + q) - (a + 2 * d + f)); val gy = abs((f + 2 * g + q) - (a + 2 * b + c))
                if (gx + gy > best) { best = gx + gy; sideways[i] = gx > gy }
                sh += 8
            }
            mag[i] = min(1023, best)
        }
        // Keep only the ridge of every edge: thin, clean lines
        val thin = IntArray(w * h); val hist = IntArray(1024)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val step = if (sideways[i]) 1 else w
            if (mag[i] > mag[i - step] && mag[i] >= mag[i + step]) { thin[i] = mag[i]; hist[mag[i]]++ }
        }
        // Take about the strongest 2.5 % of the picture, whatever the photo's contrast is.
        var cut = 1023; var sum = 0; val want = (w * h * 0.025f).toInt()
        while (cut > 48 && sum < want) { sum += hist[cut]; cut-- }
        val low = cut * 0.75f; val soft = max(12f, cut * 0.5f)
        val line = IntArray(w * h)
        for (y in 0 until h) {
            val ty = y / (h - 1f)
            val r = 210 * (1 - ty) + 25 * ty; val g = 110 + 145 * ty; val b = 255f
            for (x in 0 until w) {
                val a = clamp01((thin[y * w + x] - low) / soft)
                line[y * w + x] = Color.rgb((r * a).toInt(), (g * a).toInt(), (b * a).toInt())
            }
        }
        // Two soft glows: one tight, one wide
        val near = line.copyOf().also { boxBlur(it, w, h, 1, 2) }
        val wide = line.copyOf().also { boxBlur(it, w, h, max(3, w / 75), 3) }
        for (i in line.indices) {
            fun ch(shift: Int) = min(255, ((line[i] shr shift and 255) * 1.1f + (near[i] shr shift and 255) * 2.4f + (wide[i] shr shift and 255) * 3.2f).toInt())
            line[i] = (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(line, 0, w, 0, 0, w, h)
        return out
    }
}

class PowerEffect(private val neon: Bitmap, private val w: Int, private val h: Int) {
    private val s = w / 390f
    private val cx = w / 2f
    private val cy = h + 6 * s
    private val reach = hypot(cx, h.toFloat()) + 30 * s
    private val full = RectF(0f, 0f, w.toFloat(), h.toFloat())
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val add = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val keep = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val spark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = HEAVY; textAlign = Paint.Align.CENTER; textSize = 104f * s }
    private val bolt = Path().apply {
        moveTo(12 * s, -120 * s); lineTo(-34 * s, -52 * s); lineTo(-4 * s, -52 * s); lineTo(-14 * s, -4 * s)
        lineTo(34 * s, -74 * s); lineTo(4 * s, -74 * s); close()
    }

    /** back paints the normal wallpaper. x = seconds since the charger was plugged in. */
    fun draw(c: Canvas, x: Float, level: Int, back: (Canvas) -> Unit) {
        back(c)
        if (x >= DURATION) return
        val dark = smooth(x / 0.35f)
        val front = reach * 1.12f * clamp01((x - 0.25f) / 1.15f).pow(0.8f)
        val flood = reach * 1.18f * smooth((x - 2f) / 1f)
        val glow = 1f - smooth((x - 2.5f) / 0.9f)

        // Night falls; later the colours come back from the charging port upwards
        if (flood < reach * 1.15f) {
            val r1 = flood + 1f
            ring(p, max(0f, flood - 150 * s), r1, floatArrayOf(0f, 1f), intArrayOf(argb(0f, 3, 4, 16), argb(0.9f * dark, 3, 4, 16)))
            c.drawRect(full, p)
            p.shader = null
        }
        if (front > 1f && glow > 0f) {
            for (pass in 0..1) {
                val a = if (pass == 0) glow else 0.55f * glow * (0.6f + 0.4f * sin(x * 21))
                add.shader = null
                add.alpha = (clamp01(a) * 255).roundToInt()
                c.saveLayer(full, add)
                c.drawBitmap(neon, null, full, plain)
                if (front < reach) {
                    ring(keep, 0f, front, floatArrayOf(0f, 0.9f, 1f), intArrayOf(Color.BLACK, Color.BLACK, 0))
                    c.drawRect(full, keep)
                }
                c.restore()
            }
            add.alpha = 255
        }
        shock(c, front, clamp01(1.7f - x), 1f)
        shock(c, front * 0.8f, 0.6f * clamp01(1.6f - x), 0.6f)
        if (x > 2f) shock(c, flood, 0.9f * clamp01(3.1f - x), 1f)

        val port = clamp01(2.2f - x) * clamp01(x * 5)
        if (port > 0f) {
            add.shader = RadialGradient(cx, h.toFloat(), 210 * s, argb(port, 190, 250, 255), argb(0f, 0, 160, 255), Shader.TileMode.CLAMP)
            c.drawRect(0f, h - 220 * s, w.toFloat(), h.toFloat(), add)
            add.shader = null
        }
        for (i in 0 until 70) {
            val r1 = (i * 0.618f) % 1f; val r2 = (i * 0.7548f) % 1f
            val d = x - 0.25f - r2 * 0.9f
            if (d < 0f || d > 1.3f) continue
            val an = -PI.toFloat() / 2 + (r1 - 0.5f) * 1.5f
            val v = (420 + 560 * r2) * s
            val px = cx + cos(an) * v * d; val py = h + sin(an) * v * d + 70 * s * d * d
            val a = 1 - d / 1.3f
            spark.color = if (i % 3 != 0) argb(a, 120, 240, 255) else argb(a, 255, 255, 255)
            spark.strokeWidth = (1 + 2 * r1) * s
            c.drawLine(px, py, px - cos(an) * 20 * s * a, py - sin(an) * 20 * s * a, spark)
        }
        val pop = clamp01((x - 0.75f) / 0.3f)
        val out = 1f - smooth((x - 3f) / 0.45f)
        if (pop > 0f && out > 0f) {
            val a = pop * out
            val z = 0.6f + 0.4f * (1 - (1 - pop).pow(3)) + 0.12f * sin(pop * PI.toFloat())
            c.save()
            c.translate(cx, h * 0.391f)
            c.scale(z, z)
            text.color = argb(a, 255, 255, 255)
            text.setShadowLayer(26 * s, 0f, 0f, argb(a, 25, 200, 255))
            c.drawPath(bolt, text)
            c.drawText("$level%", 4 * s, 96 * s, text)
            c.restore()
        }
    }

    private val plain = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun shock(c: Canvas, r: Float, a: Float, width: Float) {
        if (r < 8 * s || a <= 0f || r > reach * 1.15f) return
        ring(
            add, max(0f, r - 90 * s * width), r + 26 * s * width, floatArrayOf(0f, 0.7f, 0.8f, 0.86f, 1f),
            intArrayOf(argb(0f, 0, 150, 255), argb(0.34f * a, 40, 190, 255), argb(0.95f * a, 235, 252, 255), argb(0.45f * a, 140, 120, 255), argb(0f, 120, 60, 255)),
        )
        c.drawRect(full, add)
        add.shader = null
    }

    /** Colour ring between radius r0 and r1 around the charging port. */
    private fun ring(paint: Paint, r0: Float, r1: Float, at: FloatArray, colors: IntArray) {
        val end = max(1f, r1)
        val stops = FloatArray(at.size) { i -> clamp01((r0 + at[i] * (end - r0)) / end) }
        paint.shader = RadialGradient(cx, cy, end, colors, stops, Shader.TileMode.CLAMP)
    }

    companion object { const val DURATION = 3.5f }
}
