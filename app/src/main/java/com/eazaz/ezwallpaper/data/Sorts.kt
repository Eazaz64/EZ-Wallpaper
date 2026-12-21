package com.eazaz.ezwallpaper.data

import java.time.LocalDateTime
import java.time.ZoneId

/** "Date taken" from the file name (IMG_20240312_161800, Screenshot_2024-03-12-16-18-00, ...).
 *  Falls back to the file's modified time. Reading EXIF for 400k files would make scanning very slow. */
object DateParse {
    private val re = Regex("(19\\d{2}|20\\d{2})[-_.]?(\\d{2})[-_.]?(\\d{2})(?:[-_ .T]?(\\d{2})[-_.:]?(\\d{2})[-_.:]?(\\d{2}))?")
    private val maxYear = LocalDateTime.now().year + 1

    fun taken(name: String, fallback: Long): Long {
        val m = re.find(name) ?: return fallback
        val g = m.groupValues
        val y = g[1].toInt(); val mo = g[2].toInt(); val d = g[3].toInt()
        if (y > maxYear || mo !in 1..12 || d !in 1..31) return fallback
        var h = g.getOrNull(4)?.toIntOrNull() ?: 0
        var mi = g.getOrNull(5)?.toIntOrNull() ?: 0
        var s = g.getOrNull(6)?.toIntOrNull() ?: 0
        if (h > 23 || mi > 59 || s > 59) { h = 0; mi = 0; s = 0 }
        return try {
            LocalDateTime.of(y, mo, d, h, mi, s).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (_: Exception) {
            fallback
        }
    }
}

object Sorts {
    fun photos(list: List<Photo>, key: String, asc: Boolean): List<Photo> {
        val byName = Comparator<Photo> { a, b -> naturalCompare(a.name, b.name) }
        val cmp: Comparator<Photo> = when (key) {
            "name" -> byName
            "modified" -> compareBy<Photo> { it.modified }.then(byName)
            "size" -> compareBy<Photo> { it.size }.then(byName)
            else -> compareBy<Photo> { it.taken }.then(byName)
        }
        val s = list.sortedWith(cmp)
        return if (asc) s else s.asReversed()
    }

    fun folders(list: List<Folder>, key: String, asc: Boolean): List<Folder> {
        val byName = Comparator<Folder> { a, b -> naturalCompare(a.name, b.name) }
        val cmp: Comparator<Folder> = when (key) {
            "name" -> byName
            "modified" -> compareBy<Folder> { it.newestModified }.then(byName)
            "size" -> compareBy<Folder> { it.size }.then(byName)
            else -> compareBy<Folder> { it.newestTaken }.then(byName)
        }
        val s = list.sortedWith(cmp)
        return if (asc) s else s.asReversed()
    }
}

/** Natural order: img2 before img10, case-insensitive. */
fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            val si = i
            while (i < a.length && a[i].isDigit()) i++
            val sj = j
            while (j < b.length && b[j].isDigit()) j++
            val na = a.substring(si, i).trimStart('0')
            val nb = b.substring(sj, j).trimStart('0')
            if (na.length != nb.length) return na.length - nb.length
            val c = na.compareTo(nb)
            if (c != 0) return c
        } else {
            val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
            if (c != 0) return c
            i++; j++
        }
    }
    return (a.length - i) - (b.length - j)
}
