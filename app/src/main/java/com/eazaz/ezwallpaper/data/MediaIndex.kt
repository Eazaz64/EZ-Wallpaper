package com.eazaz.ezwallpaper.data

import android.content.Context
import android.provider.MediaStore
import com.eazaz.ezwallpaper.wall.PhotoRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** A folder with photos. bucket is Android's own number for it. */
data class Folder(
    val path: String,
    val bucket: Long,
    val count: Int,
    val size: Long,
    val coverId: Long,
    val coverTime: Long,
    val newestTaken: Long,
    val newestModified: Long,
) {
    val name: String get() = path.substringAfterLast('/')
}

data class Photo(val id: Long, val name: String, val modified: Long, val taken: Long, val size: Long)

/**
 * Finds all folders with photos by reading Android's media index once.
 * The result is saved, so the app opens instantly; it is read again only when photos have changed.
 */
class MediaIndex(private val ctx: Context, private val repo: PhotoRepo) {
    data class Progress(val running: Boolean = false, val photos: Int = 0)

    private val file = File(ctx.filesDir, "folders.txt")
    private val sp = ctx.getSharedPreferences("index", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    private val _folders = MutableStateFlow<List<Folder>?>(null)
    val folders: StateFlow<List<Folder>?> = _folders
    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress

    suspend fun refresh(force: Boolean = false) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (_folders.value == null) loadSaved()?.let { _folders.value = it }
            val g = repo.generation()
            if (!force && _folders.value != null && sp.getLong("gen", -1) == g) return@withLock
            _progress.value = Progress(true, 0)
            try {
                val list = readAll()
                _folders.value = list
                save(list)
                sp.edit().putLong("gen", g).apply()
            } catch (_: Exception) {
                if (_folders.value == null) _folders.value = emptyList()
            } finally {
                _progress.value = Progress(false, _progress.value.photos)
            }
        }
    }

    private class Sum(val path: String) {
        var count = 0; var size = 0L; var coverId = 0L; var coverTime = 0L; var taken = Long.MIN_VALUE; var modified = 0L
    }

    @Suppress("DEPRECATION")
    private fun readAll(): List<Folder> {
        val map = HashMap<Long, Sum>()
        var n = 0
        val m = MediaStore.Images.Media.BUCKET_ID
        ctx.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(m, MediaStore.Images.Media.DATA, MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_MODIFIED, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.SIZE),
            PhotoRepo.NO_GIF, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(1) ?: continue
                val bucket = c.getLong(0)
                val s = map.getOrPut(bucket) { Sum(path.substringBeforeLast('/', "")) }
                val mod = c.getLong(3) * 1000
                val taken = if (c.isNull(4) || c.getLong(4) <= 0) DateParse.taken(path.substringAfterLast('/'), mod) else c.getLong(4)
                s.count++; s.size += c.getLong(5)
                if (mod > s.modified) s.modified = mod
                if (taken > s.taken) { s.taken = taken; s.coverId = c.getLong(2); s.coverTime = mod }
                if (++n % 5000 == 0) _progress.value = Progress(true, n)
            }
        } ?: throw IllegalStateException("no answer from the media index")
        _progress.value = Progress(true, n)
        return map.map { (b, s) -> Folder(s.path, b, s.count, s.size, s.coverId, s.coverTime, s.taken, s.modified) }.filter { it.path.isNotEmpty() }
    }

    @Suppress("DEPRECATION")
    suspend fun photos(bucket: Long): List<Photo> = withContext(Dispatchers.IO) {
        val out = ArrayList<Photo>()
        try {
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_MODIFIED, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.SIZE),
                "${MediaStore.Images.Media.BUCKET_ID} = ? AND ${PhotoRepo.NO_GIF}", arrayOf(bucket.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: ""
                    val mod = c.getLong(2) * 1000
                    val taken = if (c.isNull(3) || c.getLong(3) <= 0) DateParse.taken(name, mod) else c.getLong(3)
                    out += Photo(c.getLong(0), name, mod, taken, c.getLong(4))
                }
            }
        } catch (_: Exception) {
        }
        out
    }

    private fun save(list: List<Folder>) {
        val tmp = File(file.path + ".tmp")
        tmp.bufferedWriter().use { w ->
            for (f in list) w.write("${f.bucket}|${f.count}|${f.size}|${f.coverId}|${f.coverTime}|${f.newestTaken}|${f.newestModified}|${f.path}\n")
        }
        tmp.renameTo(file)
    }

    private fun loadSaved(): List<Folder>? = try {
        if (!file.exists()) null else file.readLines().mapNotNull { l ->
            val p = l.split('|', limit = 8)
            if (p.size < 8) null else Folder(p[7], p[0].toLong(), p[1].toInt(), p[2].toLong(), p[3].toLong(), p[4].toLong(), p[5].toLong(), p[6].toLong())
        }
    } catch (_: Exception) {
        null
    }
}
