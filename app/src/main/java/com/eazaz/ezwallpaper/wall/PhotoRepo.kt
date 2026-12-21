package com.eazaz.ezwallpaper.wall

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PhotoInfo(val id: Long, val path: String, val name: String, val width: Int, val height: Int) {
    val folder: String get() = path.substringBeforeLast('/', "").substringAfterLast('/')
}

/** Reads photos through Android's media index. Read-only: this app has no permission to change files. */
class PhotoRepo(private val ctx: Context) {
    private val table: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    fun uri(id: Long): Uri = ContentUris.withAppendedId(table, id)

    /** A number that changes whenever photos are added, changed or removed. */
    fun generation(): Long = try {
        MediaStore.getExternalVolumeNames(ctx).sumOf { MediaStore.getGeneration(ctx, it) }
    } catch (_: Exception) {
        0L
    }

    /** All photo ids of the chosen folders and single photos, or null if they can't be read right now. */
    @Suppress("DEPRECATION")
    fun idsFor(cfg: WallConfig): LongArray? {
        if (!canRead(ctx)) return null
        return try {
            val out = ArrayList<Long>()
            cfg.folders.chunked(300).forEach { part ->
                val marks = part.joinToString(",") { "?" }
                query("${MediaStore.Images.Media.BUCKET_ID} IN ($marks) AND $NO_GIF", part.map { it.bucket.toString() }, out)
            }
            cfg.singles.chunked(300).forEach { part ->
                query("${MediaStore.Images.Media._ID} IN (${part.joinToString(",") { "?" }})", part.map { it.toString() }, out)
            }
            out.toLongArray()
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun query(sel: String, args: List<String>, out: ArrayList<Long>) {
        val cur = ctx.contentResolver.query(
            table, arrayOf(MediaStore.Images.Media._ID), sel, args.toTypedArray(), "${MediaStore.Images.Media.DATA} ASC",
        ) ?: throw IllegalStateException("no answer from the media index")
        cur.use { c -> while (c.moveToNext()) out.add(c.getLong(0)) }
    }

    @Suppress("DEPRECATION")
    fun info(id: Long): PhotoInfo? = try {
        ctx.contentResolver.query(
            uri(id),
            arrayOf(MediaStore.Images.Media.DATA, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT),
            null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) PhotoInfo(id, c.getString(0) ?: "", c.getString(1) ?: "", c.getInt(2), c.getInt(3)) else null
        }
    } catch (_: Exception) {
        null
    }

    /** Decode only as big as the screen needs. */
    fun load(id: Long, w: Int, h: Int, fit: String): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri(id))) { d, info, _ ->
            val iw = info.size.width; val ih = info.size.height
            val sx = w / iw.toFloat(); val sy = h / ih.toFloat()
            val s = if (fit == "fill") max(sx, sy) else min(sx, sy)
            if (s < 1f) d.setTargetSize(max(1, (iw * s).roundToInt()), max(1, (ih * s).roundToInt()))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (_: Throwable) { // deleted, broken or far too large
        null
    }

    companion object {
        const val NO_GIF = "mime_type != 'image/gif'"

        val permission: String
            get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

        fun canRead(ctx: Context): Boolean = ctx.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }
}
