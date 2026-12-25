package uz.sogliq.nazorat

import android.content.SharedPreferences

/**
 * Telefon qadam sensori yoqilgandan beri jami qadamni beradi va telefon o'chib-yonsa noldan boshlaydi.
 * Shu sababli kunlik son "farqlarni qo'shib borish" bilan hisoblanadi: telefon qayta yoqilsa ham kunlik qadam yo'qolmaydi.
 */
class Steps(private val p: SharedPreferences) {
    private var last = p.getFloat("step_last", -1f)
    private var lastDay = p.getString("step_day", "") ?: ""
    private var day = lastDay
    private var today = p.getInt("steps_$lastDay", 0)
    private var lastAt = p.getLong("step_at", 0L)     // sensor oxirgi marta xabar bergan vaqt
    private var savedAt = 0L

    /** [v] — sensor qiymati, [bootAt] — telefon yoqilgan vaqt. Bugungi jami qadamni qaytaradi. */
    @Synchronized
    fun onSensor(v: Float, now: Long, bootAt: Long): Int {
        val key = Store.dayKey(now)
        if (last < 0f && p.contains("base_$key")) {        // eski versiyadan o'tish
            last = p.getFloat("base_$key", v) + p.getInt("steps_$key", 0)
            lastDay = key; day = key; today = p.getInt("steps_$key", 0).coerceAtLeast(0)
        }
        if (key != day) { if (day.isNotEmpty()) save(now); day = key; today = p.getInt("steps_$key", 0).coerceAtLeast(0) }
        val rebooted = last >= 0f && v < last
        val add = when {
            last < 0f -> 0f                                                  // birinchi o'lchov
            rebooted -> if (bootAt >= Store.dayStart(now)) v else 0f          // bugun qayta yoqilgan: yoqilgandan beri hammasi bugunniki
            lastDay == key -> v - last
            now - lastAt < 15 * 60_000L -> v - last          // yarim tunda uzluksiz yurish
            else -> 0f                                                       // kecha to'xtab qolgan: qaysi kunniki ekani noma'lum
        }
        today += add.toInt().coerceIn(0, 60_000)
        last = v; lastDay = key; lastAt = now
        if (now - savedAt >= 10_000L || add >= 30f || savedAt == 0L) save(now)
        return today
    }

    /** Xotiraga yozish: har qadamda emas, 10 soniyada bir marta (batareya uchun). */
    @Synchronized
    fun save(now: Long) {
        if (last < 0f || day.isEmpty()) return
        savedAt = now
        p.edit().putInt("steps_$day", today).putFloat("step_last", last).putString("step_day", lastDay).putLong("step_at", lastAt).apply()
    }
}
