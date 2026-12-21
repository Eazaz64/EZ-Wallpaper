package com.eazaz.ezwallpaper.wall

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF

/** One finished wallpaper picture with its effects and text. Used by the live wallpaper and by the preview inside the app. */
class Scene(val id: Long, val key: String, val base: Bitmap, private val tone: Tone, private val accent: Int) {
    private val liquid by lazy(LazyThreadSafetyMode.NONE) { LiquidEffect(base, accent) }
    private val glass by lazy(LazyThreadSafetyMode.NONE) { GlassEffect(base) }
    val text by lazy(LazyThreadSafetyMode.NONE) { HomeText(base.width, base.height) }
    private val full = RectF(0f, 0f, base.width.toFloat(), base.height.toFloat())
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** What is moving right now. The default is a still picture. */
    class Motion(
        val x: Float = STILL,
        val levelFrom: Float = 0f,
        val unlocksFrom: Int = -1,
        val heal: Float = 0f,
    )

    fun draw(c: Canvas, cfg: WallConfig, level: Float, unlocks: Int, lines: TextLines, m: Motion = Motion()) {
        val words: ((Canvas) -> Unit)? = if (lines.empty) null else {
            text.layout(cfg, lines)
            val ink = Inks.pick(cfg.textColor, accent, text.rect, base.width, base.height) { x, y -> behind(cfg, level, x, y) }
            ({ k -> text.draw(k, cfg, ink) })
        }
        when (cfg.effect) {
            "liquid" -> liquid.draw(c, m.x, level, if (m.x >= LiquidEffect.DURATION) level else m.levelFrom, cfg.liquidStyle)
            // The glass paints the words itself, so the crack lines go over them
            "glass" -> { glass.draw(c, m.x, if (m.unlocksFrom >= 0) m.unlocksFrom else unlocks, unlocks, m.heal, if (words == null) null else text.rect, words); return }
            else -> c.drawBitmap(base, null, full, paint)
        }
        words?.invoke(c)
    }

    /** Power Up at x seconds: the text lights up when the wave has passed it, then calms down again. */
    fun drawNeonText(c: Canvas, cfg: WallConfig, lines: TextLines, x: Float) {
        if (lines.empty) return
        text.layout(cfg, lines)
        text.drawNeon(c, cfg, smooth((x - 0.7f) / 0.35f) * (1f - smooth((x - 2.5f) / 0.9f)))
    }

    /** The colour behind a spot of the text, with the liquid effect taken into account. */
    private fun behind(cfg: WallConfig, level: Float, x: Float, y: Float): Int {
        val v = tone.px[(y * tone.h).toInt().coerceIn(0, tone.h - 1) * tone.w + (x * tone.w).toInt().coerceIn(0, tone.w - 1)]
        if (cfg.effect != "liquid") return v
        val r = Color.red(v); val g = Color.green(v); val b = Color.blue(v)
        if (y < 1f - level) {
            val k = when (cfg.liquidStyle) { "subtle" -> 0.78f; "minimal" -> 0.55f; else -> 0.38f }
            val l = (r * 0.213f + g * 0.715f + b * 0.072f) * k
            return Color.rgb((l + 6).toInt().coerceIn(0, 255), (l + 7).toInt().coerceIn(0, 255), (l + 13).toInt().coerceIn(0, 255))
        }
        if (level >= 0.18f) return v
        val l = r * 0.213f + g * 0.715f + b * 0.072f
        return Color.rgb((l * 1.1f + 40).toInt().coerceIn(0, 255), (l * 0.4f).toInt(), (l * 0.35f).toInt())
    }

    fun crackTime(from: Int, to: Int): Float = glass.duration(from, to)

    /** Neon outlines for Power Up. Takes a moment, so call it off the main thread. */
    fun power(): PowerEffect {
        val soft = if (base.config == Bitmap.Config.HARDWARE) (base.copy(Bitmap.Config.ARGB_8888, false) ?: base) else base
        val neon = Neon.make(soft)
        if (soft !== base) soft.recycle()
        return PowerEffect(neon, base.width, base.height)
    }

    companion object {
        const val STILL = 99f

        fun toneOf(pic: Bitmap): Tone {
            val w = 40; val h = 84
            val small = Bitmap.createScaledBitmap(pic, w, h, true)
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)
            if (small !== pic) small.recycle()
            return Tone(w, h, px)
        }

        /** Load a photo and make its finished picture. Off the main thread. */
        fun build(repo: PhotoRepo, id: Long, cfg: WallConfig, w: Int, h: Int, hardware: Boolean = true): Scene? {
            val fit = cfg.fitFor(id)
            val photo = repo.load(id, w, h, fit) ?: return null
            return try {
                val pic = Composer.compose(photo, w, h, fit, cfg.bg, cfg.position, cfg.dim, cfg.blur)
                photo.recycle()
                val tone = toneOf(pic)
                val accent = accentOf(pic)
                // Kept in graphics memory: nothing to upload again when it is drawn
                val hw = if (hardware) pic.copy(Bitmap.Config.HARDWARE, false) else null
                if (hw != null) pic.recycle()
                Scene(id, cfg.lookKey(id), hw ?: pic, tone, accent)
            } catch (_: Throwable) {
                null
            }
        }
    }
}
