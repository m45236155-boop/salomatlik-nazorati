package uz.sogliq.nazorat

import android.content.Context
import android.location.Location
import java.io.File
import java.util.Calendar

object Store {
    data class Pt(val t: Long, val lat: Double, val lon: Double)
    data class Stop(val lat: Double, val lon: Double, val from: Long, val to: Long)

    private fun file(c: Context) = File(c.filesDir, "track.csv")
    fun prefs(c: Context) = c.getSharedPreferences("p", Context.MODE_PRIVATE)

    @Synchronized
    fun add(c: Context, p: Pt) {
        file(c).appendText("${p.t},${p.lat},${p.lon}\n")
    }

    @Synchronized
    fun last(c: Context): Pt? = day(c, dayStart(System.currentTimeMillis())).lastOrNull()

    @Synchronized
    fun day(c: Context, start: Long): List<Pt> {
        val f = file(c)
        if (!f.exists()) return emptyList()
        val end = start + 86_400_000L
        return f.readLines().mapNotNull { l ->
            val s = l.split(',')
            try { Pt(s[0].toLong(), s[1].toDouble(), s[2].toDouble()) } catch (e: Exception) { null }
        }.filter { it.t in start until end }
    }

    fun dayStart(ts: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = ts
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun meters(a: Pt, b: Pt): Float {
        val r = FloatArray(1)
        Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, r)
        return r[0]
    }

    /** Bir kunda yurilgan masofa, km (GPS bo'yicha, taxminiy). */
    fun km(pts: List<Pt>): Double {
        var m = 0.0
        for (i in 1 until pts.size) {
            val d = meters(pts[i - 1], pts[i])
            val dt = (pts[i].t - pts[i - 1].t) / 1000.0
            if (d >= 15 && dt > 0 && d / dt < 60) m += d   // GPS sakrashlarini tashlab yuboradi
        }
        return m / 1000.0
    }

    /** Kamida 10 daqiqa turilgan joylar. */
    fun stops(pts: List<Pt>): List<Stop> {
        val res = mutableListOf<Stop>()
        var i = 0
        while (i < pts.size) {
            var j = i
            while (j + 1 < pts.size && meters(pts[i], pts[j + 1]) < 60) j++
            if (j > i && pts[j].t - pts[i].t >= 10 * 60_000L) {
                val seg = pts.subList(i, j + 1)
                res.add(Stop(seg.map { it.lat }.average(), seg.map { it.lon }.average(), pts[i].t, pts[j].t))
            }
            i = j + 1
        }
        return res
    }

    fun dayKey(ts: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance(); c.timeInMillis = ts
        return "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
    }
}
