package com.eazaz.ezwallpaper.wall

import java.io.File
import java.util.Properties

/** A chosen folder. [bucket] is Android's own id for it, so its photos can be looked up quickly. */
data class FolderRef(val path: String, val bucket: Long)

/** Everything the user can choose. Written by the app, read by the live wallpaper. */
data class WallConfig(
    val folders: List<FolderRef> = emptyList(),
    val singles: List<Long> = emptyList(),
    val fits: Map<Long, String> = emptyMap(), // fit for one photo: id -> full / fill
    val fit: String = "full",        // full (no crop) / fill
    val bg: String = "blend",        // blend / blur
    val position: String = "center", // top / center / bottom
    val effect: String = "liquid",   // none / liquid / glass
    val powerUp: Boolean = true,
    val showNumbers: Boolean = true,
    val dim: Int = 0,                // 0..70 %
    val blur: Int = 0,               // 0..20
    val timerOn: Boolean = true,
    val intervalMin: Int = 60,
    val unlockOn: Boolean = true,
    val doubleTap: Boolean = true,
    val tripleTap: Boolean = true,
    val shuffle: Boolean = true,
    val pauseOnSaver: Boolean = true,
    val paused: Boolean = false,
) {
    fun fitFor(id: Long): String = fits[id] ?: fit

    /** Changes when a photo has to be drawn again (not for timer settings). */
    fun lookKey(id: Long): String = "${fitFor(id)}|$bg|$position|$dim|$blur"

    fun save(file: File) {
        val p = Properties()
        p["folders"] = folders.joinToString("\n") { "${it.bucket}|${it.path}" }
        p["singles"] = singles.joinToString(",")
        p["fits"] = fits.entries.joinToString(",") { "${it.key}:${it.value}" }
        p["fit"] = fit; p["bg"] = bg; p["position"] = position; p["effect"] = effect
        p["powerUp"] = "$powerUp"; p["showNumbers"] = "$showNumbers"
        p["dim"] = "$dim"; p["blur"] = "$blur"
        p["timerOn"] = "$timerOn"; p["intervalMin"] = "$intervalMin"; p["unlockOn"] = "$unlockOn"
        p["doubleTap"] = "$doubleTap"; p["tripleTap"] = "$tripleTap"
        p["shuffle"] = "$shuffle"; p["pauseOnSaver"] = "$pauseOnSaver"; p["paused"] = "$paused"
        p.writeAtomic(file)
    }

    companion object {
        fun load(file: File): WallConfig {
            val p = readProps(file) ?: return WallConfig()
            val d = WallConfig()
            fun s(k: String, def: String): String = p.getProperty(k) ?: def
            fun b(k: String, def: Boolean): Boolean = p.getProperty(k)?.let { it == "true" } ?: def
            fun i(k: String, def: Int): Int = p.getProperty(k)?.toIntOrNull() ?: def
            return WallConfig(
                folders = s("folders", "").split('\n').mapNotNull { l ->
                    val cut = l.indexOf('|')
                    val id = if (cut > 0) l.substring(0, cut).toLongOrNull() else null
                    if (id == null) null else FolderRef(l.substring(cut + 1), id)
                },
                singles = s("singles", "").split(',').mapNotNull { it.toLongOrNull() },
                fits = s("fits", "").split(',').mapNotNull { e ->
                    val id = e.substringBefore(':').toLongOrNull()
                    if (id == null) null else id to e.substringAfter(':')
                }.toMap(),
                fit = s("fit", d.fit), bg = s("bg", d.bg), position = s("position", d.position), effect = s("effect", d.effect),
                powerUp = b("powerUp", d.powerUp), showNumbers = b("showNumbers", d.showNumbers),
                dim = i("dim", d.dim), blur = i("blur", d.blur),
                timerOn = b("timerOn", d.timerOn), intervalMin = i("intervalMin", d.intervalMin), unlockOn = b("unlockOn", d.unlockOn),
                doubleTap = b("doubleTap", d.doubleTap), tripleTap = b("tripleTap", d.tripleTap),
                shuffle = b("shuffle", d.shuffle), pauseOnSaver = b("pauseOnSaver", d.pauseOnSaver), paused = b("paused", d.paused),
            )
        }
    }
}

internal fun readProps(file: File): Properties? = try {
    if (!file.exists()) null else Properties().also { p -> file.inputStream().buffered().use { p.load(it) } }
} catch (_: Exception) {
    null
}

/** Write to a temp file first, then swap: the other process never sees a half-written file. */
internal fun Properties.writeAtomic(file: File) {
    file.parentFile?.mkdirs()
    val tmp = File(file.path + "." + uniqueTag() + ".tmp")
    tmp.outputStream().buffered().use { store(it, null) }
    if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
}

private fun uniqueTag(): String = Thread.currentThread().id.toString() + "_" + System.nanoTime()
