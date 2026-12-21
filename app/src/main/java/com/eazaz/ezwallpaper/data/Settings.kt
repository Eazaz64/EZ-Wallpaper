package com.eazaz.ezwallpaper.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Settings of the app itself. What the wallpaper does is in wall/WallConfig.kt. */
data class AppSettings(
    val setupDone: Boolean = false,
    val excludes: List<String> = emptyList(), // folders not shown in Photos
    val folderSortKey: String = "name",
    val folderSortAsc: Boolean = true,
    val imageSortKey: String = "taken",
    val imageSortAsc: Boolean = false,
    val folderCols: Int = 3,
    val imageCols: Int = 4,
    val cAppBg: String = "#FFFFFF",
    val cText: String = "#111827",
    val cAccent: String = "#2563EB",
    val cViewerBg: String = "#F3F4F6",
    val cBarBg: String = "#FFFFFF",
    val cBarText: String = "#111827",
    val cacheLimitMb: Int = 1500,
)

class SettingsStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var state by mutableStateOf(load())
        private set

    fun update(f: (AppSettings) -> AppSettings) {
        state = f(state)
        save(state)
    }

    private fun load(): AppSettings {
        val d = AppSettings()
        fun str(k: String, v: String) = sp.getString(k, v) ?: v
        return AppSettings(
            setupDone = sp.getBoolean("setupDone", d.setupDone),
            excludes = str("excludes", "").split('\n').filter { it.isNotBlank() },
            folderSortKey = str("folderSortKey", d.folderSortKey), folderSortAsc = sp.getBoolean("folderSortAsc", d.folderSortAsc),
            imageSortKey = str("imageSortKey", d.imageSortKey), imageSortAsc = sp.getBoolean("imageSortAsc", d.imageSortAsc),
            folderCols = sp.getInt("folderCols", d.folderCols), imageCols = sp.getInt("imageCols", d.imageCols),
            cAppBg = str("cAppBg", d.cAppBg), cText = str("cText", d.cText), cAccent = str("cAccent", d.cAccent),
            cViewerBg = str("cViewerBg", d.cViewerBg), cBarBg = str("cBarBg", d.cBarBg), cBarText = str("cBarText", d.cBarText),
            cacheLimitMb = sp.getInt("cacheLimitMb", d.cacheLimitMb),
        )
    }

    private fun save(s: AppSettings) {
        sp.edit()
            .putBoolean("setupDone", s.setupDone)
            .putString("excludes", s.excludes.joinToString("\n"))
            .putString("folderSortKey", s.folderSortKey).putBoolean("folderSortAsc", s.folderSortAsc)
            .putString("imageSortKey", s.imageSortKey).putBoolean("imageSortAsc", s.imageSortAsc)
            .putInt("folderCols", s.folderCols).putInt("imageCols", s.imageCols)
            .putString("cAppBg", s.cAppBg).putString("cText", s.cText).putString("cAccent", s.cAccent)
            .putString("cViewerBg", s.cViewerBg).putString("cBarBg", s.cBarBg).putString("cBarText", s.cBarText)
            .putInt("cacheLimitMb", s.cacheLimitMb)
            .apply()
    }
}
