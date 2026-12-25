package uz.sogliq.nazorat

import android.content.Context
import android.location.Location
import java.io.File
import java.util.Calendar

object Store {
    /** acc: GPS aniqligi metrda (eski yozuvlarda yo'q, 30 deb olinadi). */
    data class Pt(val t: Long, val lat: Double, val lon: Double, val acc: Float = 30f)
    data class Stop(val lat: Double, val lon: Double, val from: Long, val to: Long)

    private fun file(c: Context) = File(c.filesDir, "track.csv")
    fun prefs(c: Context) = c.getSharedPreferences("p", Context.MODE_PRIVATE)

    /** Kunlik qadam maqsadi (hamma joyda bitta qiymat). */
    fun goal(c: Context) = prefs(c).getInt("goal", 8_000).coerceAtLeast(1000)

    // Yo'l fayli xotirada saqlanadi: har safar butun faylni qayta o'qish ilovani yildan-yilga sekinlashtirardi.
    private var cache: ArrayList<Pt>? = null
    private const val KEEP_DAYS = 90

    @Synchronized
    fun add(c: Context, p: Pt) {
        val all = points(c)
        file(c).appendText("${p.t},${p.lat},${p.lon},${p.acc.toInt()}\n")
        all.add(p)
        cleaned.clear()
    }

    private fun points(c: Context): ArrayList<Pt> {
        cache?.let { return it }
        val f = file(c)
        val out = ArrayList<Pt>()
        var old = 0
        val from = System.currentTimeMillis() - KEEP_DAYS * 86_400_000L
        if (f.exists()) f.forEachLine { l ->
            val s = l.split(',')
            val p = try { Pt(s[0].toLong(), s[1].toDouble(), s[2].toDouble(), s.getOrNull(3)?.toFloatOrNull() ?: 30f) } catch (e: Exception) { null }
            if (p != null) { if (p.t >= from) out.add(p) else old++ }
        }
        // 90 kundan eski yo'llar o'chiriladi (qadam va boshqa ko'rsatkichlar saqlanib qoladi)
        if (old > 0) try {
            val tmp = File(c.filesDir, "track.tmp")
            tmp.bufferedWriter().use { w -> out.forEach { w.write("${it.t},${it.lat},${it.lon},${it.acc.toInt()}\n") } }
            tmp.renameTo(f)
        } catch (e: Exception) { }
        cache = out
        return out
    }

    /** Sinovlar uchun: xotiradagi nusxani tashlab, faylni qayta o'qitadi. */
    @Synchronized fun resetCache() { cache = null; cleaned.clear() }

    @Synchronized
    fun last(c: Context): Pt? = day(c, dayStart(System.currentTimeMillis())).lastOrNull()

    /** Kunlik nuqtalar, GPS sakrashlaridan tozalangan. */
    @Synchronized
    fun day(c: Context, start: Long): List<Pt> = cleaned.getOrPut(start) { clean(rawDay(c, start)) }
    private val cleaned = HashMap<Long, List<Pt>>()

    @Synchronized
    fun rawDay(c: Context, start: Long): List<Pt> {
        val end = start + 86_400_000L
        return points(c).filter { it.t in start until end }
    }

    /**
     * GPS shovqinini olib tashlaydi:
     *  - aniqligi 35 m dan yomon nuqtalar;
     *  - imkonsiz tezlikdagi sakrashlar (> 40 m/s);
     *  - "nina" nuqtalar: oldingi va keyingi nuqta yaqin, o'rtadagisi uzoqqa sakragan.
     */
    fun clean(input: List<Pt>): List<Pt> {
        var pts = input.filter { it.acc <= 35f }
        repeat(3) {
            if (pts.size < 3) return pts
            val out = ArrayList<Pt>(pts.size)
            out.add(pts[0])
            for (i in 1 until pts.size) {
                val a = out.last(); val b = pts[i]
                val dt = ((b.t - a.t) / 1000.0).coerceAtLeast(1.0)
                val dab = meters(a, b)
                if (dab / dt > 40.0) continue                            // imkonsiz tezlik
                if (i < pts.size - 1) {
                    val n = pts[i + 1]
                    val dbn = meters(b, n); val dan = meters(a, n)
                    if (dab > 60 && dbn > 60 && dan < 0.5 * minOf(dab, dbn)) continue   // borib-qaytgan sakrash
                }
                out.add(b)
            }
            if (out.size == pts.size) return out
            pts = out
        }
        return pts
    }

    /** Qadam uzunligi, metr: bo'yning ~41,4 foizi (bo'y kiritilmagan bo'lsa 0,7 m). */
    fun stride(c: Context): Double {
        val h = prefs(c).getInt("pr_h", 0)
        return if (h in 60..250) (h * 0.00414).coerceIn(0.3, 0.9) else 0.7
    }

    /**
     * Piyoda yurilgan masofa, km. Qadamlar × qadam uzunligi: uy ichida yoki GPS o'chiq bo'lsa ham to'g'ri chiqadi
     * va mashinada yurilgan yo'l qo'shilib ketmaydi. GPS natijasi shunga yaqin bo'lsa, aniqrog'i sifatida GPS olinadi.
     */
    fun walkedKm(c: Context, start: Long): Double {
        val gps = km(day(c, start))
        val steps = prefs(c).getInt("steps_" + dayKey(start + 1000), 0)
        val sensor = prefs(c).getBoolean("has_step_sensor", false) || steps > 0 ||
            (c.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager)
                .getDefaultSensor(android.hardware.Sensor.TYPE_STEP_COUNTER) != null
        if (!sensor) return gps
        val bySteps = steps * stride(c) / 1000.0
        return if (gps > bySteps * 0.75 && gps < bySteps * 1.25) gps else bySteps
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
            val noise = maxOf(15f, pts[i - 1].acc + pts[i].acc).toDouble()
            // faqat aniqlik doirasidan tashqariga chiqqan va piyoda/yugurish tezligidagi (≤ 4 m/s) harakat
            if (d >= noise && dt > 0 && d / dt <= 4.0) m += d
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
