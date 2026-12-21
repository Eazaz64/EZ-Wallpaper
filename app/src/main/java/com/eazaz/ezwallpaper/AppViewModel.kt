package com.eazaz.ezwallpaper

import android.app.Application
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eazaz.ezwallpaper.data.Folder
import com.eazaz.ezwallpaper.data.MediaIndex
import com.eazaz.ezwallpaper.data.Photo
import com.eazaz.ezwallpaper.data.SettingsStore
import com.eazaz.ezwallpaper.data.Sorts
import com.eazaz.ezwallpaper.wall.FolderRef
import com.eazaz.ezwallpaper.wall.PhotoInfo
import com.eazaz.ezwallpaper.wall.PhotoRepo
import com.eazaz.ezwallpaper.wall.WallConfig
import com.eazaz.ezwallpaper.wall.WallService
import com.eazaz.ezwallpaper.wall.WallState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Wallpaper : Screen
    data object Photos : Screen
    data object Settings : Screen
    data class FolderView(val bucket: Long) : Screen
    data class Viewer(val bucket: Long, val index: Int, val id: Long) : Screen
    data object Sources : Screen
    data object Look : Screen
    data object Timing : Screen
    data object HomeTextView : Screen
    data object Colors : Screen
    data object LeftOut : Screen
    data object Setup : Screen
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val settings = SettingsStore(app)
    val repo = PhotoRepo(app)
    val index = MediaIndex(app, repo)
    val store = WallService.storeOf(app)
    val thumbs get() = App.instance.thumbs

    val stack = mutableStateListOf<Screen>(Screen.Wallpaper)
    var hasPermission by mutableStateOf(PhotoRepo.canRead(app))
        private set
    /** Is EZ Wallpaper the phone's live wallpaper right now? */
    var active by mutableStateOf(false)
        private set
    var wall by mutableStateOf(store.config())
        private set
    var state by mutableStateOf(store.state())
        private set
    var current by mutableStateOf<PhotoInfo?>(null)
        private set

    private val sorted = HashMap<String, List<Photo>>()
    private val lastViewed = HashMap<Long, Int>()
    private val listLock = Mutex()
    private val saveLock = Mutex() // changes are saved one after the other, in the order they were made
    private var trimmed = false

    // ---------- moving between screens ----------

    fun push(s: Screen) { if (stack.lastOrNull() != s) stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun tab(s: Screen) { stack.clear(); if (s != Screen.Wallpaper) stack.add(Screen.Wallpaper); stack.add(s) }

    fun setLastViewed(bucket: Long, i: Int) { lastViewed[bucket] = i }
    fun takeLastViewed(bucket: Long): Int? = lastViewed.remove(bucket)

    fun onResume() {
        val app = getApplication<Application>()
        hasPermission = PhotoRepo.canRead(app)
        active = try {
            WallpaperManager.getInstance(app).wallpaperInfo?.component == ComponentName(app, WallService::class.java)
        } catch (_: Exception) {
            false
        }
        reload()
        if (!hasPermission) return
        viewModelScope.launch {
            index.refresh()
            sorted.clear()
            // New photos in a chosen folder: bring the list up to date
            if (wall.folders.isNotEmpty() && withContext(Dispatchers.IO) { repo.generation() } != state.generation) rebuild()
        }
        if (!trimmed) {
            trimmed = true
            viewModelScope.launch(Dispatchers.IO) {
                try { thumbs.trim(settings.state.cacheLimitMb * 1024L * 1024L) } catch (_: Exception) {}
            }
        }
    }

    fun rescan() = viewModelScope.launch { index.refresh(force = true); sorted.clear() }

    fun folder(bucket: Long): Folder? = index.folders.value?.firstOrNull { it.bucket == bucket }

    fun cachedPhotos(bucket: Long): List<Photo>? = sorted[sortId(bucket)]

    private fun sortId(bucket: Long) = "$bucket|${settings.state.imageSortKey}|${settings.state.imageSortAsc}"

    suspend fun photos(bucket: Long): List<Photo> {
        val s = settings.state
        val id = sortId(bucket)
        sorted[id]?.let { return it }
        val list = index.photos(bucket)
        return withContext(Dispatchers.Default) { Sorts.photos(list, s.imageSortKey, s.imageSortAsc) }.also { sorted[id] = it }
    }

    // ---------- the wallpaper ----------

    /** Read what the wallpaper is showing now. */
    fun reload() = viewModelScope.launch {
        val (c, s) = withContext(Dispatchers.IO) { store.config() to store.state() }
        wall = c
        show(s)
    }

    private suspend fun show(s: WallState) {
        state = s
        if (s.currentId != current?.id) current = if (s.currentId == 0L) null else withContext(Dispatchers.IO) { repo.info(s.currentId) }
    }

    private fun tellWallpaper() {
        val app = getApplication<Application>()
        app.sendBroadcast(Intent(WallService.ACTION_SYNC).setPackage(app.packageName))
    }

    /** Change an option (look, timing, ...). */
    fun option(f: (WallConfig) -> WallConfig) {
        wall = f(wall)
        viewModelScope.launch {
            saveLock.withLock { withContext(Dispatchers.IO) { store.updateConfig(f) } }
            tellWallpaper()
        }
    }

    /** Change which photos are used, then make the list again. */
    private fun choose(f: (WallConfig) -> WallConfig) {
        wall = f(wall)
        viewModelScope.launch {
            saveLock.withLock { withContext(Dispatchers.IO) { store.updateConfig(f) } }
            rebuild()
        }
    }

    private suspend fun rebuild() = listLock.withLock {
        val s = withContext(Dispatchers.IO) {
            val c = store.config()
            val g = repo.generation()
            repo.idsFor(c)?.let { store.rebuild(it, c.shuffle, g) }
        }
        if (s != null) { show(s); tellWallpaper() } else toast("Could not read your photos")
    }

    fun usesFolder(f: Folder): Boolean = wall.folders.any { it.bucket == f.bucket }

    fun toggleFolder(f: Folder) {
        val on = usesFolder(f)
        choose { c -> if (on) c.copy(folders = c.folders.filter { it.bucket != f.bucket }) else c.copy(folders = c.folders + FolderRef(f.path, f.bucket)) }
        toast(if (on) "${f.name} removed" else "${f.name} added")
    }

    fun removeFolder(ref: FolderRef) = choose { c -> c.copy(folders = c.folders.filter { it.bucket != ref.bucket }) }

    fun addPhotos(ids: List<Long>) {
        choose { c -> c.copy(singles = (c.singles + ids).distinct()) }
        toast(if (ids.size == 1) "Photo added" else "${fmt(ids.size)} photos added")
    }

    fun useOnly(ids: List<Long>) {
        choose { c -> c.copy(folders = emptyList(), singles = ids.distinct()) }
        toast(if (ids.size == 1) "Using only this photo" else "Using only these ${fmt(ids.size)} photos")
    }

    fun removePhoto(id: Long) = choose { c -> c.copy(singles = c.singles - id) }

    fun setShuffle(on: Boolean) = choose { it.copy(shuffle = on) }

    private fun step(f: () -> WallState) = viewModelScope.launch {
        show(withContext(Dispatchers.IO) { f() })
        tellWallpaper()
    }

    fun next() = step { store.next(wall.shuffle) }
    fun prev() = step { store.prev() }

    /** Show this photo now; afterwards the list goes on as before. */
    fun showNow(id: Long) {
        step { store.show(id) }
        toast(if (active) "Wallpaper set" else "Now turn on the live wallpaper")
    }

    fun setFit(id: Long, fit: String?) = option { c -> c.copy(fits = if (fit == null) c.fits - id else c.fits + (id to fit)) }

    fun clearThumbs(done: () -> Unit) = viewModelScope.launch {
        withContext(Dispatchers.IO) { thumbs.clear() }
        done()
    }

    private fun fmt(n: Int) = java.text.NumberFormat.getIntegerInstance().format(n)

    fun toast(msg: String) = Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
}
