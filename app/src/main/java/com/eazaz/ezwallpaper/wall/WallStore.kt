package com.eazaz.ezwallpaper.wall

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.Properties
import java.util.Random

/** Which photo is showing and how far the list has got. */
data class WallState(
    val currentId: Long = 0,
    val pos: Int = -1,
    val count: Int = 0,
    val lastChangeAt: Long = 0,
    val generation: Long = -1, // Android's media counter when the list was built
)

/** Counters for the "Battery check" in Settings, plus today's unlocks. */
data class WallStats(
    val day: String = "",
    val unlocks: Int = 0,
    val draws: Int = 0,
    val loads: Int = 0,
    val workMs: Long = 0,
)

/**
 * The photo list and its position, kept in small files.
 * The app and the live wallpaper run as two separate processes (so the wallpaper stays small),
 * and both may move the list, so every change is made under a file lock.
 * The list holds only photo ids (8 bytes each) and is read from disk one entry at a time:
 * 400,000 photos cost 3 MB on disk and nothing in memory.
 */
class WallStore(private val dir: File, private val rnd: Random = Random()) {
    init { dir.mkdirs() }

    val configFile = File(dir, "config.properties")
    private val stateFile = File(dir, "state.properties")
    private val statsFile = File(dir, "stats.properties")
    private val listFile = File(dir, "playlist.bin")
    private val lockFile = File(dir, "lock")

    fun <T> locked(block: () -> T): T = synchronized(LOCK) {
        if (depth.get()!! > 0) return@synchronized block()
        RandomAccessFile(lockFile, "rw").use { f ->
            val l = f.channel.lock()
            depth.set(1)
            try { block() } finally { depth.set(0); l.release() }
        }
    }

    fun config(): WallConfig = WallConfig.load(configFile)

    fun updateConfig(f: (WallConfig) -> WallConfig): WallConfig = locked {
        val n = f(config())
        n.save(configFile)
        n
    }

    fun state(): WallState {
        val p = readProps(stateFile) ?: return WallState()
        fun l(k: String, d: Long) = p.getProperty(k)?.toLongOrNull() ?: d
        return WallState(l("id", 0), l("pos", -1).toInt(), l("count", 0).toInt(), l("at", 0), l("gen", -1))
    }

    private fun save(s: WallState): WallState {
        val p = Properties()
        p["id"] = "${s.currentId}"; p["pos"] = "${s.pos}"; p["count"] = "${s.count}"; p["at"] = "${s.lastChangeAt}"; p["gen"] = "${s.generation}"
        p.writeAtomic(stateFile)
        return s
    }

    fun stats(): WallStats {
        val p = readProps(statsFile) ?: return WallStats()
        fun i(k: String) = p.getProperty(k)?.toIntOrNull() ?: 0
        return WallStats(p.getProperty("day") ?: "", i("unlocks"), i("draws"), i("loads"), p.getProperty("ms")?.toLongOrNull() ?: 0)
    }

    fun saveStats(s: WallStats) {
        val p = Properties()
        p["day"] = s.day; p["unlocks"] = "${s.unlocks}"; p["draws"] = "${s.draws}"; p["loads"] = "${s.loads}"; p["ms"] = "${s.workMs}"
        p.writeAtomic(statsFile)
    }

    // ---------- list ----------

    private fun readAll(): LongArray {
        if (!listFile.exists()) return LongArray(0)
        val b = ByteBuffer.wrap(listFile.readBytes()).asLongBuffer()
        return LongArray(b.remaining()).also { b.get(it) }
    }

    private fun writeAll(a: LongArray) {
        val b = ByteBuffer.allocate(a.size * 8)
        b.asLongBuffer().put(a)
        val tmp = File(listFile.path + ".tmp")
        tmp.writeBytes(b.array())
        if (!tmp.renameTo(listFile)) { listFile.delete(); tmp.renameTo(listFile) }
    }

    private fun idAt(i: Int): Long = try {
        RandomAccessFile(listFile, "r").use { f -> f.seek(i * 8L); f.readLong() }
    } catch (_: Exception) {
        0
    }

    private fun shuffle(a: LongArray, from: Int) {
        for (i in a.size - 1 downTo from + 1) {
            val j = from + rnd.nextInt(i - from + 1)
            val t = a[i]; a[i] = a[j]; a[j] = t
        }
    }

    /**
     * Use this set of photos from now on. Photos already shown stay "shown", so nothing repeats early
     * when a folder gets new pictures or another folder is added.
     */
    fun rebuild(ids: LongArray, shuffle: Boolean, generation: Long): WallState = locked {
        val s = state()
        val set = ids.copyOf().also { it.sort() }
        fun has(a: LongArray, v: Long) = a.binarySearch(v) >= 0
        val order: LongArray
        var pos: Int
        if (shuffle) {
            val old = readAll()
            val shown = LongArray(old.size); var n = 0
            for (i in 0..minOf(s.pos, old.size - 1)) if (has(set, old[i])) shown[n++] = old[i]
            val head = shown.copyOf(n).also { it.sort() }
            order = LongArray(distinctCount(set))
            for (i in 0 until n) order[i] = shown[i]
            var k = n; var prev = Long.MIN_VALUE
            for (v in set) { if (v != prev && !has(head, v)) order[k++] = v; prev = v }
            shuffle(order, n)
            pos = n - 1
        } else {
            val seen = HashSet<Long>()
            order = ids.filter { seen.add(it) }.toLongArray()
            pos = order.indexOf(s.currentId)
        }
        writeAll(order)
        var st = s.copy(pos = pos, count = order.size, generation = generation)
        if (order.isEmpty()) st = st.copy(pos = -1)
        save(st)
        // The photo on screen was removed from the list (or there was none yet): go to the next one.
        if (order.isNotEmpty() && (s.currentId == 0L || !has(set, s.currentId))) st = next(shuffle)
        st
    }

    private fun distinctCount(sorted: LongArray): Int {
        var n = 0; var prev = Long.MIN_VALUE
        for (v in sorted) { if (v != prev) n++; prev = v }
        return n
    }

    fun next(shuffle: Boolean, now: Long = System.currentTimeMillis()): WallState = locked {
        val s = state()
        if (s.count == 0) return@locked s
        var p = s.pos + 1
        if (p >= s.count) {
            // Everything has been shown once: new round.
            if (shuffle && s.count > 1) {
                val a = readAll()
                shuffle(a, 0)
                if (a[0] == s.currentId) { a[0] = a[a.size - 1]; a[a.size - 1] = s.currentId }
                writeAll(a)
            }
            p = 0
        }
        save(s.copy(pos = p, currentId = idAt(p), lastChangeAt = now))
    }

    fun prev(now: Long = System.currentTimeMillis()): WallState = locked {
        val s = state()
        if (s.count == 0) return@locked s
        // After "Set as wallpaper" on one photo, Previous goes back to where the list was.
        val onList = s.pos >= 0 && idAt(s.pos) == s.currentId
        val p = if (!onList && s.pos >= 0) s.pos else if (s.pos <= 0) s.count - 1 else s.pos - 1
        save(s.copy(pos = p, currentId = idAt(p), lastChangeAt = now))
    }

    /** Show this photo now; the list continues from where it was. */
    fun show(id: Long, now: Long = System.currentTimeMillis()): WallState = locked {
        save(state().copy(currentId = id, lastChangeAt = now))
    }

    fun touch(now: Long): WallState = locked { save(state().copy(lastChangeAt = now)) }

    companion object {
        private val LOCK = Any()
        private val depth = object : ThreadLocal<Int>() { override fun initialValue(): Int = 0 }
    }
}

/** Should the photo change now? One place for the rules, so they can be tested. */
object ChangeRules {
    const val UNLOCK_GAP = 15 * 60_000L

    fun due(cfg: WallConfig, st: WallState, now: Long, unlocked: Boolean, saver: Boolean): Boolean {
        if (cfg.paused || st.count == 0 || (saver && cfg.pauseOnSaver)) return false
        val passed = now - st.lastChangeAt
        if (passed < 0) return false // the clock was moved back
        if (cfg.unlockOn && unlocked && passed >= UNLOCK_GAP) return true
        return cfg.timerOn && passed >= cfg.intervalMin * 60_000L
    }

    /** Milliseconds until the timer is due, or null if the timer is off. */
    fun waitMs(cfg: WallConfig, st: WallState, now: Long): Long? {
        if (!cfg.timerOn || cfg.paused || st.count == 0) return null
        return (st.lastChangeAt + cfg.intervalMin * 60_000L - now).coerceIn(0, cfg.intervalMin * 60_000L)
    }
}
