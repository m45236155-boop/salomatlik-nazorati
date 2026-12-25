package uz.sogliq.nazorat

import android.content.Context
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Foydalanuvchi profili va xalqaro sog'liq normalari.
 *
 * Manbalar:
 *  - JSST (WHO) 2020: jismoniy faollik va o'tirib qolish bo'yicha tavsiyalar
 *    (kattalar haftasiga 150–300 daq o'rtacha faollik, bolalar 5–17 yosh kuniga 60 daq).
 *  - Lancet Public Health 2025 meta-tahlili: kuniga ~7 000 qadam o'lim xavfini sezilarli kamaytiradi.
 *  - JSST: TVI (BMI) toifalari, kattalar uchun 18,5–24,9 me'yor.
 *  - EFSA 2010: kunlik suv (ayollar ~2,0 L, erkaklar ~2,5 L, ichimlik ~70–80%).
 *  - AASM / AAP: yoshga qarab uyqu soatlari, bolalar uchun ekran vaqti.
 *  - Amerika optometriya assotsiatsiyasi: 20-20-20 qoidasi.
 */
object Health {

    val PROFESSIONS = listOf(
        "Ofis xodimi", "Dasturchi / IT", "O'qituvchi", "Shifokor / hamshira", "Haydovchi",
        "Quruvchi / usta", "Sotuvchi / kassir", "Oshpaz", "Talaba / o'quvchi", "Uy bekasi", "Boshqa",
    )

    data class Profile(
        val name: String, val birthYear: Int, val male: Boolean,
        val heightCm: Int, val weightKg: Float, val profession: Int,
    ) {
        val age: Int get() = Calendar.getInstance().get(Calendar.YEAR) - birthYear
        val isChild: Boolean get() = age < 18
    }

    fun profile(c: Context): Profile? {
        val p = Store.prefs(c)
        if (!p.contains("pr_year")) return null
        return Profile(
            p.getString("pr_name", "") ?: "", p.getInt("pr_year", 1990), p.getBoolean("pr_male", true),
            p.getInt("pr_h", 170), p.getFloat("pr_w", 70f), p.getInt("pr_job", 0),
        )
    }

    fun save(c: Context, pr: Profile) {
        val p = Store.prefs(c)
        val old = profile(c)
        p.edit().putString("pr_name", pr.name).putInt("pr_year", pr.birthYear).putBoolean("pr_male", pr.male)
            .putInt("pr_h", pr.heightCm).putFloat("pr_w", pr.weightKg).putInt("pr_job", pr.profession)
            .apply()
        if (old == null || stepGoal(old) != stepGoal(pr)) p.edit().putInt("goal", stepGoal(pr)).apply()
        if (old == null || old.weightKg != pr.weightKg) logWeight(c, pr.weightKg)
    }

    // ---------- TVI (BMI) ----------
    fun bmi(pr: Profile): Float { val m = pr.heightCm / 100f; return pr.weightKg / (m * m) }

    data class BmiCat(val name: String, val color: Int)

    fun bmiCat(b: Float): BmiCat = when {
        b < 18.5f -> BmiCat("Vazn yetishmaydi", Ui.BLUE)
        b < 25f -> BmiCat("Me'yorda", Ui.GREEN)
        b < 30f -> BmiCat("Ortiqcha vazn", Ui.AMBER)
        else -> BmiCat("Semizlik", Ui.RED)
    }

    /** Kattalar uchun me'yoriy vazn oralig'i (TVI 18,5–24,9). */
    fun normalWeight(pr: Profile): Pair<Int, Int> {
        val m = pr.heightCm / 100f
        return (18.5f * m * m).roundToInt() to (24.9f * m * m).roundToInt()
    }

    // ---------- kunlik normalar ----------
    /** Qadam maqsadi: bolalar 11–12 ming, kattalar 8 ming, 65+ yoshlilar 7 ming. */
    fun stepGoal(pr: Profile): Int = when {
        pr.age < 6 -> 8000
        pr.age < 18 -> 11000
        pr.age < 65 -> 8000
        else -> 7000
    }

    /** Kunlik faol daqiqalar: bolalar 60, kattalar haftasiga 150 → kuniga ~22 (yaxlitlab 30). */
    fun activeGoal(pr: Profile?): Int = if (pr != null && pr.isChild) 60 else 30

    /** Suv, stakanlarda (250 ml): ~30 ml/kg, EFSA chegaralari bilan. */
    fun waterGoalMl(pr: Profile?): Int {
        if (pr == null) return 2000
        val byWeight = (pr.weightKg * 30).roundToInt()
        val cap = when { pr.age < 9 -> 1300; pr.age < 14 -> 1700; pr.male -> 2500; else -> 2000 }
        return (byWeight.coerceIn(1000, cap) / 250) * 250
    }

    fun waterGlasses(pr: Profile?) = waterGoalMl(pr) / 250

    /** Uyqu soatlari (AASM). */
    fun sleepNorm(pr: Profile?): String = when {
        pr == null -> "7–9 soat"
        pr.age < 6 -> "10–13 soat"
        pr.age < 13 -> "9–12 soat"
        pr.age < 18 -> "8–10 soat"
        pr.age < 65 -> "7–9 soat"
        else -> "7–8 soat"
    }

    /** Ekran vaqti tavsiyasi (o'yin-kulgi uchun), daqiqada. 0 = cheklov tavsiya qilinmaydi. */
    fun screenLimitMin(pr: Profile?): Int = if (pr == null) 0 else screenLimitForAge(pr.age)

    fun screenLimitForAge(age: Int): Int = when {
        age <= 0 -> 0
        age < 2 -> 0
        age < 6 -> 60
        age < 18 -> 120
        else -> 0
    }

    fun advice(pr: Profile): String {
        val b = bmi(pr)
        if (pr.isChild) return "Bolalar uchun TVI yosh va jinsga qarab baholanadi (JSST jadvallari). " +
            "Kuniga kamida 60 daqiqa faol harakat, ${sleepNorm(pr)} uyqu tavsiya etiladi."
        val (lo, hi) = normalWeight(pr)
        val tail = "Haftasiga 150+ daqiqa faollik tavsiya etiladi (JSST)."
        return when {
            b < 18.5f -> "Me'yoriy vazn: $lo–$hi kg. Shifokor bilan ovqatlanishni maslahatlashing. $tail"
            b < 25f -> "Vazningiz me'yorda ($lo–$hi kg). Shunday davom eting! $tail"
            else -> "Me'yoriy vazn: $lo–$hi kg. Haftasiga 0,5 kg dan ko'p bo'lmagan sur'atda kamaytirish xavfsiz. $tail"
        }
    }

    // ---------- vazn tarixi ----------
    fun logWeight(c: Context, kg: Float) {
        val p = Store.prefs(c)
        val now = System.currentTimeMillis()
        val list = weights(c).filter { now - it.first > 12 * 3_600_000L || it.first > now }.toMutableList()
        list.add(now to kg)
        p.edit().putString("wlog", list.takeLast(400).joinToString(";") { "${it.first}:${it.second}" }).apply()
    }

    fun deleteWeight(c: Context, t: Long) {
        val list = weights(c).filter { it.first != t }
        val e = Store.prefs(c).edit().putString("wlog", list.joinToString(";") { "${it.first}:${it.second}" })
        list.maxByOrNull { it.first }?.let { e.putFloat("pr_w", it.second) }       // profildagi vazn ham oxirgi yozuvga qaytadi
        e.apply()
    }

    fun goalWeight(c: Context): Float? = Store.prefs(c).getFloat("pr_goal_w", 0f).takeIf { it > 0f }
    fun setGoalWeight(c: Context, v: Float?) = Store.prefs(c).edit().putFloat("pr_goal_w", v ?: 0f).apply()

    /** Haftalik o'zgarish sur'ati (kg/hafta), chiziqli regressiya bo'yicha. */
    fun weeklyRate(pts: List<Pair<Long, Float>>): Float? {
        if (pts.size < 2 || pts.last().first - pts.first().first < 5 * 86_400_000L) return null
        val xs = pts.map { (it.first - pts[0].first) / (7 * 86_400_000.0) }; val ys = pts.map { it.second.toDouble() }
        val mx = xs.average(); val my = ys.average()
        val num = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) }; val den = xs.sumOf { (it - mx) * (it - mx) }
        return if (den == 0.0) null else (num / den).toFloat()
    }

    fun weights(c: Context): List<Pair<Long, Float>> =
        (Store.prefs(c).getString("wlog", "") ?: "").split(';').mapNotNull {
            val s = it.split(':'); if (s.size != 2) null else try { s[0].toLong() to s[1].toFloat() } catch (e: Exception) { null }
        }.sortedBy { it.first }

    // ---------- suv ----------
    fun water(c: Context, dk: String = Store.dayKey()) = Store.prefs(c).getInt("water_$dk", 0)
    fun addWater(c: Context, d: Int) {
        val dk = Store.dayKey(); val p = Store.prefs(c)
        p.edit().putInt("water_$dk", (p.getInt("water_$dk", 0) + d).coerceIn(0, 30)).putLong("water_last", System.currentTimeMillis()).apply()
    }
}
