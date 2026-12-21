package com.eazaz.ezwallpaper.wall

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The words on the home screen. null = switched off. */
data class TextLines(val clock: String? = null, val date: String? = null, val extra: String? = null) {
    val empty: Boolean get() = clock == null && date == null && extra == null

    companion object {
        private val EN_DAY = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        private val EN_MONTH = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        private val BN_DAY = listOf("সোমবার", "মঙ্গলবার", "বুধবার", "বৃহস্পতিবার", "শুক্রবার", "শনিবার", "রবিবার")
        private val BN_MONTH = listOf("জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর")

        fun bangla(s: String): String = buildString { for (ch in s) append(if (ch in '0'..'9') '০' + (ch - '0') else ch) }

        fun of(cfg: WallConfig, now: LocalDateTime, is24: Boolean, level: Int, unlocks: Int): TextLines {
            val bn = cfg.textLang == "bn"
            fun num(s: String) = if (bn) bangla(s) else s
            val hour = if (is24) now.hour else (now.hour + 11) % 12 + 1
            val clock = if (!cfg.textClock) null else num("$hour:" + now.minute.toString().padStart(2, '0'))
            val d = now.dayOfWeek.value - 1
            val m = now.monthValue - 1
            val date = if (!cfg.textDate) null else if (bn) "${BN_DAY[d]}, ${num("${now.dayOfMonth}")} ${BN_MONTH[m]}" else "${EN_DAY[d]} ${now.dayOfMonth} ${EN_MONTH[m]}"
            val extra = listOfNotNull(
                if (cfg.textBattery) num("$level%") else null,
                if (!cfg.textUnlocks) null else if (bn) num("$unlocks") + " বার আনলক" else if (unlocks == 1) "1 unlock" else "$unlocks unlocks",
            ).joinToString(" · ").ifEmpty { null }
            return TextLines(clock, date, extra)
        }
    }
}

/** A tiny copy of the finished picture, to know which colours are behind the text. */
class Tone(val w: Int, val h: Int, val px: IntArray)

/**
 * Draws the quiet text block. It has one position (textX, textY from 0 to 1): 0 = left or top, 0.5 = middle, 1 = right or bottom,
 * and the lines are aligned the same way, so the block never moves out of the screen when the time gets longer.
 */
class HomeText(private val w: Int, private val h: Int) {
    private val s = min(w, h) / 390f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private class Row(val text: String, val size: Float, val weight: Int, val width: Float, val base: Float)
    private var key = ""
    private var rows: List<Row> = emptyList()
    val rect = RectF()
    /** How far the block can move, in pixels */
    var freeX = 1f; private set
    var freeY = 1f; private set

    fun layout(cfg: WallConfig, t: TextLines) {
        val k = "$t|${cfg.textSize}|${cfg.textWeight}|${cfg.textX}|${cfg.textY}"
        if (k == key) return
        key = k
        val z = s * cfg.textSize / 100f
        val big = 54f * z; val small = 17f * z
        val wBig = when (cfg.textWeight) { "thin" -> 300; "bold" -> 700; else -> 400 }
        val wSmall = when (cfg.textWeight) { "thin" -> 400; "bold" -> 700; else -> 500 }
        val out = ArrayList<Row>()
        var y = 0f
        fun add(text: String, size: Float, weight: Int, up: Float, line: Float) {
            p.typeface = Typeface.create(Typeface.DEFAULT, weight, false); p.textSize = size
            out += Row(text, size, weight, p.measureText(text), y + size * up)
            y += size * line
        }
        t.clock?.let { add(it, big, wBig, 0.82f, 1.02f) }
        t.date?.let { add(it, small, wSmall, 1.0f, 1.38f) }
        t.extra?.let { add(it, small, wSmall, 1.0f, 1.38f) }
        rows = out
        val bw = out.maxOfOrNull { it.width } ?: 0f
        val side = 28f * s; val top = 46f * s; val bottom = 24f * s
        freeX = max(1f, w - 2 * side - bw)
        freeY = max(1f, h - top - bottom - y)
        val left = min(side, max(0f, w - bw)) + freeX * cfg.textX
        rect.set(left, top + freeY * cfg.textY, left + bw, top + freeY * cfg.textY + y)
    }

    fun draw(c: Canvas, cfg: WallConfig, ink: Ink) {
        p.color = ink.color
        if (ink.shadow != 0) p.setShadowLayer(5f * s, 0f, 0.6f * s, ink.shadow) else p.clearShadowLayer()
        paint(c, cfg)
    }

    /** During Power Up: the same words as a neon sign. */
    fun drawNeon(c: Canvas, cfg: WallConfig, alpha: Float) {
        if (alpha <= 0.01f) return
        p.color = argb(alpha, 239, 252, 255)
        for (r in floatArrayOf(18f, 7f)) {
            p.setShadowLayer(r * s, 0f, 0f, argb(alpha, 53, 200, 255))
            paint(c, cfg)
        }
        p.clearShadowLayer()
    }

    private fun paint(c: Canvas, cfg: WallConfig) {
        p.textAlign = Paint.Align.LEFT
        val bw = rect.width()
        for (r in rows) {
            p.typeface = Typeface.create(Typeface.DEFAULT, r.weight, false)
            p.textSize = r.size
            c.drawText(r.text, rect.left + (bw - r.width) * cfg.textX, rect.top + r.base, p)
        }
    }
}

/** Text colour and an optional soft shadow (0 = none). */
class Ink(val color: Int, val shadow: Int)

object Inks {
    private fun lin(v: Int): Float { val x = v / 255f; return if (x <= 0.04045f) x / 12.92f else ((x + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat() }
    fun lum(c: Int): Float = 0.2126f * lin(Color.red(c)) + 0.7152f * lin(Color.green(c)) + 0.0722f * lin(Color.blue(c))
    fun contrast(a: Float, b: Float): Float = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)
    private fun mix(a: Int, b: Int, k: Float): Int = Color.rgb(
        (Color.red(a) * (1 - k) + Color.red(b) * k).roundToInt(), (Color.green(a) * (1 - k) + Color.green(b) * k).roundToInt(), (Color.blue(a) * (1 - k) + Color.blue(b) * k).roundToInt(),
    )

    /**
     * Auto: takes the photo's own colour and makes it lighter or darker until it is easy to read (contrast 6.5; the usual rule for text is 4.5).
     * behind(x, y) gives the colour that is really behind a spot, 0..1 across the screen.
     */
    fun pick(mode: String, accent: Int, area: RectF, w: Int, h: Int, behind: (Float, Float) -> Int): Ink {
        var sum = 0f; var sq = 0f; var n = 0
        for (iy in 0 until 6) for (ix in 0 until 10) {
            val v = lum(behind((area.left + area.width() * (ix + 0.5f) / 10) / w, (area.top + area.height() * (iy + 0.5f) / 6) / h))
            sum += v; sq += v * v; n++
        }
        val mean = sum / n
        val spread = sqrt(max(0f, sq / n - mean * mean))
        if (mode != "auto") {
            val col = own(mode)
            val weak = contrast(lum(col), mean) < 3.5f || spread > 0.12f
            return Ink(col, if (!weak) 0 else if (lum(col) > 0.3f) argb(0.6f, 0, 0, 0) else argb(0.6f, 255, 255, 255))
        }
        val dark = mean > 0.2f
        // Judge against the harder part of a busy background
        val hard = if (dark) max(0.02f, mean - spread) else min(1f, mean + spread)
        val end = if (dark) Color.rgb(12, 10, 14) else Color.WHITE
        var best = end
        for (i in 0..12) {
            val c = mix(accent, end, (if (dark) 0.45f else 0.35f) + i * 0.05f)
            if (contrast(lum(c), hard) >= 6.5f) { best = c; break }
        }
        val busy = spread > 0.10f || contrast(lum(best), hard) < 4.5f
        return Ink(argb(0.95f, Color.red(best), Color.green(best), Color.blue(best)), if (!busy) 0 else if (dark) argb(0.55f, 255, 255, 255) else argb(0.55f, 0, 0, 0))
    }

    private fun own(mode: String): Int = if (mode == "white") Color.WHITE else {
        val v = mode.removePrefix("#").toLongOrNull(16)
        if (v == null) Color.WHITE else Color.rgb((v shr 16 and 255).toInt(), (v shr 8 and 255).toInt(), (v and 255).toInt())
    }
}
