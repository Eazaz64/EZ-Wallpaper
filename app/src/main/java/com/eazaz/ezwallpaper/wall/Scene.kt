package com.eazaz.ezwallpaper.wall

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** One finished wallpaper picture with its effects. Used by the live wallpaper and by the preview inside the app. */
class Scene(val id: Long, val key: String, val base: Bitmap) {
    private val liquid by lazy(LazyThreadSafetyMode.NONE) { LiquidEffect(base) }
    private val glass by lazy(LazyThreadSafetyMode.NONE) { GlassEffect(base) }
    private val full = RectF(0f, 0f, base.width.toFloat(), base.height.toFloat())
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** What is moving right now. The default is a still picture. */
    class Motion(
        val x: Float = STILL,
        val levelFrom: Float = 0f,
        val unlocksFrom: Int = -1,
        val heal: Float = 0f,
    )

    fun draw(c: Canvas, cfg: WallConfig, level: Float, unlocks: Int, m: Motion = Motion()) {
        when (cfg.effect) {
            "liquid" -> liquid.draw(c, m.x, level, if (m.x >= LiquidEffect.DURATION) level else m.levelFrom, cfg.showNumbers)
            "glass" -> glass.draw(c, m.x, if (m.unlocksFrom >= 0) m.unlocksFrom else unlocks, unlocks, m.heal, cfg.showNumbers)
            else -> c.drawBitmap(base, null, full, paint)
        }
    }

    fun crackTime(from: Int, to: Int): Float = glass.duration(from, to)

    /** Neon outlines for Power Up. Takes a moment, so call it off the main thread. */
    fun power(): PowerEffect {
        val soft = if (base.config == Bitmap.Config.HARDWARE) base.copy(Bitmap.Config.ARGB_8888, false) else base
        val neon = Neon.make(soft)
        if (soft !== base) soft.recycle()
        return PowerEffect(neon, base.width, base.height)
    }

    companion object {
        const val STILL = 99f

        /** Load a photo and make its finished picture. Off the main thread. */
        fun build(repo: PhotoRepo, id: Long, cfg: WallConfig, w: Int, h: Int, hardware: Boolean = true): Scene? {
            val fit = cfg.fitFor(id)
            val photo = repo.load(id, w, h, fit) ?: return null
            return try {
                val pic = Composer.compose(photo, w, h, fit, cfg.bg, cfg.position, cfg.dim, cfg.blur)
                photo.recycle()
                // Kept in graphics memory: nothing to upload again when it is drawn
                val hw = if (hardware) pic.copy(Bitmap.Config.HARDWARE, false) else null
                if (hw != null) pic.recycle()
                Scene(id, cfg.lookKey(id), hw ?: pic)
            } catch (_: Throwable) {
                null
            }
        }
    }
}
