package com.eazaz.ezwallpaper.wall

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.text.format.DateFormat
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.max

/**
 * The live wallpaper. How it saves battery:
 *  - a picture is drawn once and then left alone; the screen keeps showing it for free
 *  - no background timers: when the home screen appears it simply checks whether the time has passed
 *  - everything stops as soon as the home screen is hidden
 *  - effects move for a few seconds at most, and not at all in Battery Saver
 *  - it runs in its own small process, without the gallery part of the app
 */
class WallService : WallpaperService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    private lateinit var store: WallStore
    private lateinit var repo: PhotoRepo
    private val engines = ArrayList<WallEngine>()

    private var stats = WallStats()
    private var healFrom = 0          // yesterday's unlocks, until the repair has been shown
    private var unlockedNow = false   // an unlock that has not been used for a photo change yet
    private var crackPending = false
    private var lastRefresh = 0L

    override fun onCreate() {
        super.onCreate()
        store = storeOf(this)
        repo = PhotoRepo(this)
        stats = store.stats()
        thread = HandlerThread("wall").apply { start() }
        worker = Handler(thread.looper)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(ACTION_SYNC)
        }
        listen(events, f)
    }

    override fun onDestroy() {
        try { unregisterReceiver(events) } catch (_: Exception) {}
        saveStats()
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onCreateEngine(): Engine = WallEngine()

    private fun listen(r: BroadcastReceiver, f: IntentFilter) {
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(r, f)
    }

    private val events = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_USER_PRESENT -> {
                    rollDay()
                    stats = stats.copy(unlocks = stats.unlocks + 1)
                    unlockedNow = true
                    crackPending = true
                    saveStats()
                    engines.toList().forEach { it.onUnlock() }
                }
                Intent.ACTION_POWER_CONNECTED -> engines.toList().forEach { it.onPlugged() }
                ACTION_SYNC -> engines.toList().forEach { it.onSync() }
            }
        }
    }

    /** A new day: unlocks start at 0 again and the glass repairs itself. */
    private fun rollDay() {
        val today = LocalDate.now().toString()
        if (stats.day == today) return
        if (stats.unlocks >= GlassEffect.STEP[0]) healFrom = stats.unlocks
        stats = WallStats(day = today)
        crackPending = false
    }

    private fun saveStats() { val s = stats; if (thread.isAlive) worker.post { store.saveStats(s) } }

    private fun count(draws: Int = 0, loads: Int = 0, ms: Long = 0) {
        stats = stats.copy(draws = stats.draws + draws, loads = stats.loads + loads, workMs = stats.workMs + ms)
    }

    private fun saverOn(): Boolean = (getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode

    private fun batteryLevel(): Int {
        val v = (getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (v in 0..100) v else 50
    }

    /** Photos were added or removed: update the list, at most once an hour. Worker thread. */
    private fun refreshList(cfg: WallConfig) {
        val now = SystemClock.elapsedRealtime()
        if (lastRefresh != 0L && now - lastRefresh < 3_600_000L) return
        val g = repo.generation()
        if (g == store.state().generation) return
        lastRefresh = now
        val ids = repo.idsFor(cfg) ?: return
        store.rebuild(ids, cfg.shuffle, g)
    }

    // =================== One wallpaper surface ===================

    private inner class WallEngine : Engine() {
        private var cfg = store.config()
        private var cfgStamp = store.configFile.lastModified()
        private var w = 0
        private var h = 0
        private var shown = false
        private var animAt = 0L // when the liquid moved last
        private var level = batteryLevel()

        private var scene: Scene? = null
        private var loadingKey = ""
        private var token = 0
        private var message = ""

        // Things that can be moving; 0 = not moving
        private var old: Scene? = null
        private var fadeAt = 0L
        private var moveAt = 0L
        private var moveLen = 0f
        private var moveLevelFrom = 0f
        private var moveUnlocksFrom = -1
        private var healing = false
        private var power: PowerEffect? = null
        private var powerAt = 0L
        private var lastFrame = 0L
        private var ticking = false

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            engines.add(this)
            setTouchEventsEnabled(!isPreview && (cfg.doubleTap || cfg.tripleTap))
            setOffsetNotificationsEnabled(false)
        }

        override fun onDestroy() {
            engines.remove(this)
            hide()
            token++
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (width != w || height != h) {
                w = width; h = height
                scene = null; old = null; fadeAt = 0; loadingKey = ""
                stopPower()
                if (shown) refresh()
            }
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            paint()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible == shown) return
            shown = visible
            if (visible) show() else hide()
        }

        private val battery = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                val max = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val v = i.getIntExtra(BatteryManager.EXTRA_LEVEL, level) * 100 / max
                if (v != level) {
                    level = v
                    if ((cfg.effect == "liquid" || cfg.textBattery) && !ticking) paint()
                }
            }
        }

        /** Android's own minute signal. Only listened to while the home screen is visible, so the clock costs one drawing a minute. */
        private val minute = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                rollDay()
                if (healFrom > 0 && cfg.effect == "glass" && motionOk()) heal() else if (!ticking) paint()
            }
        }

        private fun show() {
            readConfig()
            rollDay()
            level = batteryLevel()
            // Android tells us the level only while the home screen is visible
            if (cfg.effect == "liquid" || cfg.textBattery) try { listen(battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_: Exception) {}
            if (cfg.textClock || cfg.textDate) try {
                listen(minute, IntentFilter(Intent.ACTION_TIME_TICK).apply { addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) })
            } catch (_: Exception) {}
            startAppear() // first, so the very first picture is already the start of the movement
            refresh()
            if (ticking) paint()
        }

        private fun hide() {
            main.removeCallbacks(timer)
            main.removeCallbacks(tapAction)
            Choreographer.getInstance().removeFrameCallback(frame)
            ticking = false
            fadeAt = 0; moveAt = 0; healing = false; old = null
            stopPower()
            try { unregisterReceiver(battery) } catch (_: Exception) {}
            try { unregisterReceiver(minute) } catch (_: Exception) {}
            saveStats()
        }

        private fun readConfig() {
            val t = store.configFile.lastModified()
            if (t != cfgStamp) {
                cfgStamp = t
                cfg = store.config()
                setTouchEventsEnabled(!isPreview && (cfg.doubleTap || cfg.tripleTap))
            }
        }

        // ---------- which photo ----------

        /** Change the photo if it is time, load it if it is a different one, or just draw. */
        private fun refresh() {
            if (w == 0 || h == 0) return
            val st = store.state()
            val due = !isPreview && ChangeRules.due(cfg, st, System.currentTimeMillis(), unlockedNow, saverOn())
            unlockedNow = false
            if (due) change { store.next(cfg.shuffle) } else load(st)
            planTimer(st)
        }

        private fun change(step: () -> WallState) {
            val c = cfg
            worker.post {
                refreshList(c)
                val st = step()
                sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
                main.post { if (shown) { load(st); planTimer(st) } }
            }
        }

        private fun load(st: WallState) {
            val id = st.currentId
            if (!PhotoRepo.canRead(this@WallService)) { message = "Open EZ Wallpaper and allow photos"; paint(); return }
            if (id == 0L) { message = "Open EZ Wallpaper and choose photos"; paint(); return }
            val key = "$id|${cfg.lookKey(id)}"
            val s = scene
            if (s != null && s.id == id && s.key == cfg.lookKey(id)) { if (!ticking) paint(); return }
            if (key == loadingKey) return
            loadingKey = key
            val my = ++token
            val c = cfg; val lw = w; val lh = h
            if (s == null) paint()
            worker.post {
                if (my != token) return@post
                val t0 = SystemClock.elapsedRealtime()
                var made = Scene.build(repo, id, c, lw, lh)
                var tries = 0
                // Deleted or broken photo: take the next one
                while (made == null && !isPreview && tries++ < 12 && my == token) {
                    val n = store.next(c.shuffle)
                    made = Scene.build(repo, n.currentId, c, lw, lh)
                }
                val ms = SystemClock.elapsedRealtime() - t0
                val done = made
                main.post {
                    count(loads = 1, ms = ms)
                    if (my == token) {
                        loadingKey = ""
                        if (done != null && lw == w && lh == h) swap(done)
                        else if (done == null && scene == null) { message = "This photo could not be opened"; paint() }
                    }
                }
            }
        }

        private fun swap(next: Scene) {
            message = ""
            old = scene
            scene = next
            stopPower()
            if (shown && old != null && motionOk()) { fadeAt = SystemClock.uptimeMillis(); run() } else { old = null; if (shown && !ticking) paint() }
        }

        private val timer = Runnable { if (shown) refresh() }

        /** Only while the home screen is visible, so it never wakes the phone. */
        private fun planTimer(st: WallState) {
            main.removeCallbacks(timer)
            if (!shown || isPreview || (cfg.pauseOnSaver && saverOn())) return
            val wait = ChangeRules.waitMs(cfg, st, System.currentTimeMillis()) ?: return
            main.postDelayed(timer, max(wait, 1000L) + 200)
        }

        // ---------- what moves ----------

        private fun motionOk() = !saverOn()

        private fun startAppear() {
            if (!motionOk()) return
            val now = SystemClock.elapsedRealtime()
            when (cfg.effect) {
                "liquid" -> if (isPreview || animAt == 0L || now - animAt >= cfg.animGapSec * 1000L) {
                    animAt = now
                    moveLevelFrom = max(0f, level / 100f - 0.45f)
                    move(LiquidEffect.DURATION)
                }
                "glass" -> if (isPreview) return else if (healFrom > 0) heal() else crack()
            }
        }

        fun onUnlock() {
            if (isPreview || !shown) return
            refresh()
            if (cfg.effect == "glass" && motionOk()) { if (healFrom > 0) heal() else crack() } else if ((cfg.effect == "glass" || cfg.textUnlocks) && !ticking) paint()
        }

        private fun crack() {
            if (!crackPending) return
            crackPending = false
            val len = scene?.crackTime(stats.unlocks - 1, stats.unlocks) ?: 0f
            if (len > 0f) { moveUnlocksFrom = stats.unlocks - 1; move(len) } else if (!ticking) paint()
        }

        private fun heal() { healing = true; crackPending = false; move(GlassEffect.HEAL) }

        private fun move(len: Float) { moveLen = len; moveAt = SystemClock.uptimeMillis(); run() }

        fun onPlugged() {
            if (!shown || isPreview || !cfg.powerUp || !motionOk()) return
            val s = scene ?: return
            worker.post {
                val t0 = SystemClock.elapsedRealtime()
                val p = try { s.power() } catch (_: Throwable) { null }
                val ms = SystemClock.elapsedRealtime() - t0
                main.post {
                    count(ms = ms)
                    if (p != null && shown && scene === s) { level = batteryLevel(); power = p; powerAt = SystemClock.uptimeMillis(); run() }
                }
            }
        }

        private fun stopPower() { power = null; powerAt = 0 }

        fun onSync() {
            readConfig()
            if (shown) { refresh(); if (!ticking) paint() }
        }

        // ---------- drawing ----------

        private val frame: Choreographer.FrameCallback = Choreographer.FrameCallback { ns ->
            if (!ticking) return@FrameCallback
            val t = ns / 1_000_000
            if (t - lastFrame >= 14) { lastFrame = t; if (!paint()) { ticking = false } }
            if (ticking) again()
        }

        private fun again(): Unit = Choreographer.getInstance().postFrameCallback(frame)

        private fun run() { if (!ticking && shown) { ticking = true; again() } }

        /** Draw one picture. Returns true while something is still moving. */
        private fun paint(): Boolean {
            if (w == 0 || h == 0) return false
            val t0 = SystemClock.elapsedRealtimeNanos()
            val now = SystemClock.uptimeMillis()
            var fade = if (fadeAt > 0) (now - fadeAt) / 320f else 1f
            if (fade >= 1f) { fade = 1f; fadeAt = 0; old = null }
            var mx = if (moveAt > 0) max(0L, now - moveAt) / 1000f else Scene.STILL
            if (moveAt > 0 && mx >= moveLen) { moveAt = 0; mx = Scene.STILL; moveUnlocksFrom = -1; if (healing) { healing = false; healFrom = 0 } }
            var px = if (powerAt > 0) max(0L, now - powerAt) / 1000f else Scene.STILL
            if (powerAt > 0 && px >= PowerEffect.DURATION) { stopPower(); px = Scene.STILL }

            val holder = surfaceHolder
            var c: Canvas? = null
            try {
                c = holder.lockHardwareCanvas()
                if (c != null) draw(c, fade, mx, px)
            } catch (_: Exception) {
            } finally {
                if (c != null) try { holder.unlockCanvasAndPost(c) } catch (_: Exception) {}
            }
            count(draws = 1)
            drawNs += SystemClock.elapsedRealtimeNanos() - t0
            if (drawNs > 1_000_000) { count(ms = drawNs / 1_000_000); drawNs %= 1_000_000 }
            return fadeAt > 0 || moveAt > 0 || powerAt > 0
        }

        private var drawNs = 0L

        private fun draw(c: Canvas, fade: Float, mx: Float, px: Float) {
            val s = scene
            if (s == null || message.isNotEmpty()) { drawMessage(c); return }
            val lv = level / 100f
            val lines = if (cfg.hasText) TextLines.of(cfg, LocalDateTime.now(), DateFormat.is24HourFormat(this@WallService), level, stats.unlocks) else TextLines()
            val picture: (Canvas) -> Unit = { k ->
                old?.takeIf { fade < 1f }?.draw(k, cfg, lv, stats.unlocks, lines)
                if (fade < 1f) k.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (fade * 255).toInt())
                val m = if (healing) Scene.Motion(Scene.STILL, 0f, healFrom, (mx / GlassEffect.HEAL).coerceIn(0.001f, 0.999f))
                else Scene.Motion(mx, moveLevelFrom, moveUnlocksFrom, 0f)
                s.draw(k, cfg, lv, if (healing) healFrom else stats.unlocks, lines, m)
                if (fade < 1f) k.restore()
            }
            val p = power
            if (p != null && powerAt > 0) { p.draw(c, px, level, picture); s.drawNeonText(c, cfg, lines, px) } else picture(c)
        }

        private fun drawMessage(c: Canvas) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.rgb(27, 36, 71), Color.rgb(67, 50, 79), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            if (message.isEmpty()) return
            p.shader = null; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = w / 22f
            c.drawText(message, w / 2f, h / 2f, p)
        }

        // ---------- taps ----------

        private var taps = 0
        private var lastTap = 0L
        private var downX = 0f
        private var downY = 0f
        private var downAt = 0L

        // Home screens that report taps on empty space are more exact than raw touches (which include icons).
        private var launcherTaps = getSharedPreferences("taps", MODE_PRIVATE).getBoolean("launcher", false)

        override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean): Bundle? {
            if (action == WallpaperManager.COMMAND_TAP) {
                if (!launcherTaps) { launcherTaps = true; getSharedPreferences("taps", MODE_PRIVATE).edit().putBoolean("launcher", true).apply() }
                tap()
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        override fun onTouchEvent(e: MotionEvent) {
            super.onTouchEvent(e)
            if (launcherTaps) return
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; downAt = e.eventTime }
                MotionEvent.ACTION_UP -> if (e.eventTime - downAt < 250 && abs(e.x - downX) < w * 0.04f && abs(e.y - downY) < w * 0.04f) tap()
            }
        }

        private fun tap() {
            if (isPreview || !shown) return
            val now = SystemClock.uptimeMillis()
            if (now - lastTap < 70) return // the same tap reported twice
            taps = if (now - lastTap < 350) taps + 1 else 1
            lastTap = now
            main.removeCallbacks(tapAction)
            when {
                taps >= 3 && cfg.tripleTap -> { taps = 0; openInGallery() }
                taps == 2 && cfg.doubleTap -> if (cfg.tripleTap) main.postDelayed(tapAction, 360) else { taps = 0; tapAction.run() }
            }
        }

        private val tapAction = Runnable { taps = 0; if (shown) change { store.next(cfg.shuffle) } }

        private fun openInGallery() {
            val id = store.state().currentId
            if (id == 0L) return
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(repo.uri(id), "image/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(Intent(i).setPackage(FAST_GALLERY))
            } catch (_: Exception) {
                try { startActivity(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (_: Exception) {}
            }
        }
    }

    companion object {
        const val ACTION_SYNC = "com.eazaz.ezwallpaper.SYNC"   // app -> wallpaper: settings or photo changed
        const val ACTION_STATE = "com.eazaz.ezwallpaper.STATE" // wallpaper -> app: another photo is showing
        const val FAST_GALLERY = "com.eazaz.fastgallery"

        fun storeOf(ctx: Context) = WallStore(File(ctx.filesDir, "wall"))
    }
}
