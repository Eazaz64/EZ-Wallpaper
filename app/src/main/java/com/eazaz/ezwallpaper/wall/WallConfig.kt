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
    val liquidStyle: String = "glow", // glow / photo / minimal / subtle
    val animGapSec: Int = 60,        // shortest time between two liquid animations, 0 = every time
    val dim: Int = 0,                // 0..70 %
    val blur: Int = 0,               // 0..20
    val timerOn: Boolean = true,
    val intervalSec: Int = 3600,     // 30 s .. 24 h
    val unlockOn: Boolean = true,
    val unlockGapSec: Int = 900,     // shortest time between two changes by unlocking, 0 = every unlock
    val doubleTap: Boolean = true,
    val tripleTap: Boolean = true,
    val shuffle: Boolean = true,
    val pauseOnSaver: Boolean = true,
    val paused: Boolean = false,
    // Text on the home screen
    val textClock: Boolean = true,
    val textDate: Boolean = true,
    val textBattery: Boolean = false,
    val textUnlocks: Boolean = false,
    val textSize: Int = 100,          // 70..200 %
    val textWeight: String = "regular", // thin / regular / bold
    val textColor: String = "auto",   // auto / white / #RRGGBB
    val textLang: String = "en",      // en / bn
    val textX: Float = 0f,            // 0 left .. 1 right
    val textY: Float = 0f,            // 0 top .. 1 bottom
) {
    val hasText: Boolean get() = textClock || textDate || textBattery || textUnlocks

    fun fitFor(id: Long): String = fits[id] ?: fit

    /** Changes when a photo has to be drawn again (not for timer settings). */
    fun lookKey(id: Long): String = "${fitFor(id)}|$bg|$position|$dim|$blur"

    fun save(file: File) {
        val p = Properties()
        p["folders"] = folders.joinToString("\n") { "${it.bucket}|${it.path}" }
        p["singles"] = singles.joinToString(",")
        p["fits"] = fits.entries.joinToString(",") { "${it.key}:${it.value}" }
        p["fit"] = fit; p["bg"] = bg; p["position"] = position; p["effect"] = effect
        p["powerUp"] = "$powerUp"; p["liquidStyle"] = liquidStyle; p["animGapSec"] = "$animGapSec"
        p["dim"] = "$dim"; p["blur"] = "$blur"
        p["timerOn"] = "$timerOn"; p["intervalSec"] = "$intervalSec"; p["unlockOn"] = "$unlockOn"; p["unlockGapSec"] = "$unlockGapSec"
        p["doubleTap"] = "$doubleTap"; p["tripleTap"] = "$tripleTap"
        p["shuffle"] = "$shuffle"; p["pauseOnSaver"] = "$pauseOnSaver"; p["paused"] = "$paused"
        p["textClock"] = "$textClock"; p["textDate"] = "$textDate"; p["textBattery"] = "$textBattery"; p["textUnlocks"] = "$textUnlocks"
        p["textSize"] = "$textSize"; p["textWeight"] = textWeight; p["textColor"] = textColor; p["textLang"] = textLang
        p["textX"] = "$textX"; p["textY"] = "$textY"
        p.writeAtomic(file)
    }

    companion object {
        const val DAY = 86_400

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
                powerUp = b("powerUp", d.powerUp), liquidStyle = s("liquidStyle", d.liquidStyle), animGapSec = i("animGapSec", d.animGapSec).coerceIn(0, DAY),
                dim = i("dim", d.dim), blur = i("blur", d.blur),
                timerOn = b("timerOn", d.timerOn),
                // Version 1.0 saved minutes
                intervalSec = i("intervalSec", i("intervalMin", d.intervalSec / 60) * 60).coerceIn(30, DAY),
                unlockOn = b("unlockOn", d.unlockOn), unlockGapSec = i("unlockGapSec", d.unlockGapSec).coerceIn(0, DAY),
                doubleTap = b("doubleTap", d.doubleTap), tripleTap = b("tripleTap", d.tripleTap),
                shuffle = b("shuffle", d.shuffle), pauseOnSaver = b("pauseOnSaver", d.pauseOnSaver), paused = b("paused", d.paused),
                textClock = b("textClock", d.textClock), textDate = b("textDate", d.textDate), textBattery = b("textBattery", d.textBattery), textUnlocks = b("textUnlocks", d.textUnlocks),
                textSize = i("textSize", d.textSize).coerceIn(70, 200), textWeight = s("textWeight", d.textWeight), textColor = s("textColor", d.textColor), textLang = s("textLang", d.textLang),
                textX = (p.getProperty("textX")?.toFloatOrNull() ?: d.textX).coerceIn(0f, 1f), textY = (p.getProperty("textY")?.toFloatOrNull() ?: d.textY).coerceIn(0f, 1f),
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
