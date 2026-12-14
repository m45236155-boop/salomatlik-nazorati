package uz.sogliq.nazorat

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build

/**
 * Uyquni taxminan baholash: kechasi (20:00–13:00) ekran eng uzoq o'chiq turgan oraliq.
 * Telefon qo'lga olinmagan vaqt = uyqu deb hisoblanadi, shuning uchun bu taxminiy ko'rsatkich.
 */
object Sleep {
    data class Night(val from: Long, val to: Long) { val ms get() = to - from }

    /** [dayStart] kunining tongigacha bo'lgan tun (oldingi kun 20:00 dan shu kun 13:00 gacha). */
    private val cache = HashMap<Long, Pair<Long, Night?>>()

    /** Natija keshlanadi: o'tgan kunlar uchun doimiy, bugun uchun 10 daqiqa. */
    @Synchronized
    fun night(c: Context, dayStart: Long): Night? {
        val now = System.currentTimeMillis()
        cache[dayStart]?.let { (at, n) -> if (dayStart + 13 * 3_600_000L < at || now - at < 600_000L) return n }
        val n = compute(c, dayStart)
        if (UsageHelper.hasAccess(c)) cache[dayStart] = now to n
        return n
    }

    private fun compute(c: Context, dayStart: Long): Night? {
        if (Build.VERSION.SDK_INT < 28 || !UsageHelper.hasAccess(c)) return null
        val from = dayStart - 4 * 3_600_000L
        val to = minOf(dayStart + 13 * 3_600_000L, System.currentTimeMillis())
        if (to <= from) return null
        val usm = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val ev = usm.queryEvents(from - 12 * 3_600_000L, to)
        val e = UsageEvents.Event()
        var offSince: Long? = null
        var best: Night? = null
        var seen = false
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> { offSince = e.timeStamp; seen = true }
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    seen = true
                    val s = offSince
                    if (s != null) {
                        val n = Night(maxOf(s, from), e.timeStamp)
                        if (n.to > from && (best == null || n.ms > best.ms)) best = n
                    }
                    offSince = null
                }
            }
        }
        if (!seen) return null
        return best?.takeIf { it.ms >= 2 * 3_600_000L }
    }

    fun fmt(ms: Long): String { val m = ms / 60_000; return "${m / 60} s ${m % 60} d" }
}
