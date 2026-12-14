package uz.sogliq.nazorat

import android.content.Context
import java.util.Calendar

/**
 * Ish jadvali: har bir hafta kuni uchun boshlanish/tugash vaqti, tushlik, "bugun kech qolaman".
 * Smena (tungi ish) uchun tugash vaqti boshlanishdan oldin bo'lishi mumkin (masalan 20:00–08:00).
 * Eslatmalar shu jadvalga qarab chiqadi. Jadval kiritilmagan bo'lsa: har kuni 8:00–20:00.
 */
object Schedule {
    data class Range(val from: Int, val to: Int) {      // daqiqalarda, 0..1440
        val overnight get() = to <= from
        val length get() = if (overnight) to + 1440 - from else to - from
        fun text() = "${hm(from)}–${hm(to)}"
    }

    /** Hafta kunlari: Calendar.MONDAY..SUNDAY tartibida. */
    val DAYS = listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY)
    val SHORT = listOf("Du", "Se", "Ch", "Pa", "Ju", "Sh", "Ya")

    fun hm(m: Int) = "%02d:%02d".format((m / 60) % 24, m % 60)

    fun parse(s: String?): Range? {
        if (s.isNullOrBlank()) return null
        val p = s.split('-'); if (p.size != 2) return null
        return try { Range(p[0].toInt(), p[1].toInt()) } catch (e: Exception) { null }
    }

    fun configured(c: Context) = Store.prefs(c).getBoolean("ws_on", false)

    /** Kun bo'yicha ish vaqti (null = dam olish kuni). */
    fun day(c: Context, dow: Int): Range? {
        val p = Store.prefs(c)
        if (!configured(c)) return null
        return parse(p.getString("ws_d$dow", null))
    }

    fun setDay(c: Context, dow: Int, r: Range?) {
        Store.prefs(c).edit().putBoolean("ws_on", true).putString("ws_d$dow", r?.let { "${it.from}-${it.to}" } ?: "").apply()
    }

    fun lunch(c: Context): Range? = parse(Store.prefs(c).getString("ws_lunch", "780-840"))
    fun setLunch(c: Context, r: Range?) = Store.prefs(c).edit().putString("ws_lunch", r?.let { "${it.from}-${it.to}" } ?: "").apply()

    fun weekendRemind(c: Context) = Store.prefs(c).getBoolean("ws_weekend", true)

    /** Bugungi ish vaqti, "kech qolaman" hisobga olingan. */
    fun today(c: Context, now: Long = System.currentTimeMillis()): Range? {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val base = day(c, cal.get(Calendar.DAY_OF_WEEK)) ?: return null
        val late = Store.prefs(c).getInt("ws_late_" + Store.dayKey(now), -1)
        return if (late >= 0 && !base.overnight) base.copy(to = maxOf(base.to, late)) else base
    }

    fun setLate(c: Context, endMin: Int?) {
        val k = "ws_late_" + Store.dayKey()
        Store.prefs(c).edit().apply { if (endMin == null) remove(k) else putInt(k, endMin) }.apply()
    }

    private fun minuteOfDay(now: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    private fun inRange(r: Range, m: Int) = if (r.overnight) m >= r.from || m < r.to else m in r.from until r.to

    /** Hozir ish vaqtimi (kechagi tungi smena davomi ham hisobga olinadi). */
    fun atWork(c: Context, now: Long = System.currentTimeMillis()): Boolean {
        val m = minuteOfDay(now)
        val t = today(c, now)
        if (t != null && (if (t.overnight) m >= t.from else m in t.from until t.to)) return true
        val y = today(c, now - 86_400_000L)
        return y != null && y.overnight && m < y.to
    }

    fun atLunch(c: Context, now: Long = System.currentTimeMillis()): Boolean {
        val l = lunch(c) ?: return false
        return atWork(c, now) && inRange(l, minuteOfDay(now))
    }

    /**
     * Eslatma oynasi: ish vaqti bo'lsa — ish vaqti; dam olish kunida yoki jadval yo'q bo'lsa — 8:00–20:00
     * (dam olish kunlari eslatma o'chirilgan bo'lsa, null).
     */
    fun window(c: Context, now: Long = System.currentTimeMillis()): Range? {
        if (!configured(c)) return Range(8 * 60, 20 * 60)
        today(c, now)?.let { return it }
        val y = today(c, now - 86_400_000L)
        if (y != null && y.overnight && minuteOfDay(now) < y.to) return y
        return if (weekendRemind(c)) Range(9 * 60, 21 * 60) else null
    }

    /** Hozir eslatma berish mumkinmi (oynada va tushlikda emas). */
    fun remindNow(c: Context, now: Long = System.currentTimeMillis()): Boolean {
        val w = window(c, now) ?: return false
        return inRange(w, minuteOfDay(now)) && !atLunch(c, now)
    }

    /** Oynaning qancha qismi o'tgani (0..1) — suv va faollik sur'atini baholash uchun. */
    fun progress(c: Context, now: Long = System.currentTimeMillis()): Float {
        val w = window(c, now) ?: return 1f
        val m = minuteOfDay(now)
        val passed = if (w.overnight) (if (m >= w.from) m - w.from else m + 1440 - w.from) else m - w.from
        return (passed / w.length.toFloat()).coerceIn(0f, 1f)
    }

    fun summary(c: Context): String {
        if (!configured(c)) return "Kiritilmagan • eslatmalar 8:00–20:00"
        val t = today(c)
        return if (t != null) "Bugun ${t.text()}" else "Bugun dam olish kuni"
    }
}
