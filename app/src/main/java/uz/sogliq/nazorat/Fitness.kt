package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Color

/**
 * Fitnes va yoga: jihozsiz qisqa mashg'ulotlar, kunlik vazifalar, seriya, nishonlar va yulduzlar.
 * Mashqlar umumiy, xavfsiz variantlarda berilgan; og'riq bo'lsa to'xtatish tavsiya etiladi.
 */
object Fitness {
    data class Step(val emoji: String, val name: String, val how: String, val seconds: Int, val rest: Boolean = false)
    data class Workout(val id: String, val emoji: String, val title: String, val sub: String, val colors: IntArray, val steps: List<Step>) {
        val seconds get() = steps.sumOf { it.seconds }
        val minutes get() = ((seconds + 30) / 60).coerceAtLeast(1)
        val poses get() = steps.count { !it.rest }
    }

    private fun rest(s: Int = 15) = Step("😮‍💨", "Dam oling", "Nafasni rostlang, suv ichib oling.", s, true)

    val WORKOUTS = listOf(
        Workout("yoga", "🧘", "Ertalabki yoga", "oson • tanani uyg'otadi", intArrayOf(Color.parseColor("#F2B44A"), Color.parseColor("#E96A8D")), listOf(
            Step("🧍", "Tog' pozasi", "Tik turing, oyoqlar birga. Qo'llarni yuqoriga cho'zing, chuqur nafas oling.", 45),
            Step("🙇", "Oldinga egilish", "Sekin oldinga egiling, tizzalarni biroz bukishingiz mumkin. Bosh erkin osilib tursin.", 45),
            Step("🐈", "Mushuk-sigir", "To'rt oyoqlab turing. Nafas olganda belni pastga, chiqarganda orqani yuqoriga egib turing.", 60),
            Step("🧎", "Bola pozasi", "Tizzada o'tirib, oldinga egiling, peshona yerga, qo'llar oldinga cho'zilgan.", 60),
            Step("🔺", "Pastga qaragan it", "Qo'l va oyoqlarda tayanib, tosni yuqoriga ko'taring. Tovonlarni yerga bosishga harakat qiling.", 45),
            Step("🐍", "Kobra", "Qorinda yoting, kaftlarni yelka ostiga qo'yib, ko'krakni sekin ko'taring. Belni zo'riqtirmang.", 30),
            Step("🌳", "Daraxt pozasi", "Bir oyoqda turing, ikkinchisini boldir yoki songa qo'ying. 30 soniyadan keyin oyoqni almashtiring.", 60),
            Step("😌", "Dam olish (shavasana)", "Chalqancha yoting, ko'zni yuming, tanani bo'shashtiring va sekin nafas oling.", 60),
        )),
        Workout("back", "🦴", "Bel va bo'yin", "uzoq o'tirganlar uchun", intArrayOf(Ui.TEAL, Ui.BLUE), listOf(
            Step("🙆", "Bo'yin cho'zish", "Boshni sekin o'ngga, keyin chapga egib, har tomonda 15 soniya ushlang.", 40),
            Step("🔄", "Yelka aylantirish", "Yelkalarni 10 marta oldinga, 10 marta orqaga aylantiring.", 30),
            Step("🐈", "Mushuk-sigir", "To'rt oyoqlab turing, belni navbat bilan pastga va yuqoriga eging.", 60),
            Step("🧎", "Bola pozasi", "Tizzada o'tirib oldinga egiling, belni cho'zing.", 45),
            Step("🤗", "Tizzalarni ko'krakka", "Chalqancha yotib, ikki tizzani ko'krakka torting va ushlang.", 45),
            Step("🌉", "Tos ko'prigi", "Chalqancha yotib, tizzalarni buking va tosni 12 marta sekin ko'tarib tushiring.", 45),
            Step("↪️", "Yotib burilish", "Chalqancha yotib, bukilgan tizzalarni bir tomonga, boshni teskari tomonga buring. Keyin almashtiring.", 60),
        )),
        Workout("office", "💼", "Ofisda qisqa mashq", "stulda bajariladi", intArrayOf(Color.parseColor("#2B86DE"), Ui.PURPLE_D), listOf(
            Step("🙆", "Bo'yin cho'zish", "Boshni o'ngga va chapga egib, har tomonda 15 soniya ushlang.", 30),
            Step("🔄", "Yelka aylantirish", "Yelkalarni oldinga va orqaga aylantiring.", 30),
            Step("🪑", "O'tirgan holda burilish", "Gavdani o'ngga burib 15 soniya, keyin chapga.", 30),
            Step("✋", "Bilak cho'zish", "Qo'lni oldinga uzatib, kaftni ikkinchi qo'l bilan o'zingizga torting. Ikkala qo'l.", 40),
            Step("👀", "Ko'z mashqi", "Uzoqqa 10 soniya, yaqinga 10 soniya qarang, takrorlang.", 40),
            Step("🦵", "Oyoq uchida ko'tarilish", "Tik turib, 15 marta oyoq uchiga ko'tarilib tushing.", 40),
            Step("🧍", "Yarim o'tirib turish", "Stuldan 10 marta sekin turib, o'tiring.", 60),
            Step("🌬️", "Chuqur nafas", "4 soniya nafas oling, 6 soniya chiqaring.", 40),
        )),
        Workout("strength", "💪", "Uyda kuch mashqlari", "o'rta • JSST: haftasiga 2 marta", intArrayOf(Ui.ORANGE, Ui.AMBER), listOf(
            Step("🏃", "Isinish: joyida yurish", "Tizzalarni ko'tarib joyida yuring, qo'llar ham harakatda.", 60),
            Step("🏋️", "O'tirib turish (squat)", "Oyoqlar yelka kengligida, tosni orqaga surib o'tiring. Tizza oyoq uchidan chiqmasin.", 45),
            rest(),
            Step("🤸", "Tizzada otjimaniye", "Tizzada turib, ko'krakni yerga yaqinlashtiring va itaring. Bel to'g'ri.", 40),
            rest(),
            Step("🧱", "Planka", "Tirsaklarda tayanib, tanani to'g'ri chiziqda ushlang. Belni tushirmang.", 30),
            rest(),
            Step("🚶", "Hamla (lunge)", "Bir oyoq bilan oldinga qadam tashlab, tizzani buking. Oyoqlarni almashtiring.", 45),
            rest(),
            Step("🌉", "Tos ko'prigi", "Chalqancha yotib, tosni ko'taring, yuqorida 2 soniya ushlang.", 45),
            rest(),
            Step("🦸", "Supermen", "Qorinda yotib, qo'l va oyoqni birga sekin ko'taring va tushiring.", 30),
            rest(30),
            Step("🏋️", "2-davra: squat", "Yana 45 soniya o'tirib turish.", 45),
            rest(),
            Step("🤸", "2-davra: otjimaniye", "Tizzada yoki oddiy otjimaniye.", 40),
            rest(),
            Step("🧱", "2-davra: planka", "Tanani to'g'ri ushlang.", 30),
            Step("🧘", "Cho'zilish", "Bir qo'lni tepaga ko'tarib, sekin yonga egiling. Tomonlarni almashtiring, nafasni tinchlantiring.", 60),
        )),
        Workout("breath", "🌬️", "1 daqiqalik nafas", "stress va charchoqqa qarshi", intArrayOf(Ui.TEAL, Ui.GREEN), listOf(
            Step("🌬️", "Nafas: 4-4-6", "4 soniya burundan nafas oling, 4 soniya ushlang, 6 soniya og'izdan chiqaring.", 70),
        )),
    )

    /** Kasbga mos mashqlar (Guide) mashg'ulot ko'rinishida. */
    fun forJob(c: Context): Workout {
        val job = Guide.forProfession(Health.profile(c)?.profession ?: 10)
        return Workout("job", "💼", "Kasb mashqlari", job.title, intArrayOf(Ui.PURPLE_D, Color.parseColor("#2B86DE")), job.exercises.map { Step("💼", it.name, it.how, it.seconds) })
    }

    fun byId(id: String) = WORKOUTS.firstOrNull { it.id == id }

    /** Mashg'ulot hisoblanishi uchun kamida yarmi bajarilishi kerak (⏭ bilan o'tkazib yuborish yulduz bermaydi). */
    fun counts(w: Workout, seconds: Int) = seconds >= w.seconds / 2

    // ---------- natijalar ----------
    fun done(c: Context, w: Workout, seconds: Int) {
        val p = Store.prefs(c)
        val dk = Store.dayKey()
        val mins = (seconds + 30) / 60
        val e = p.edit()
            .putInt("fit_$dk", p.getInt("fit_$dk", 0) + if (w.id == "breath") 0 else 1)
            .putInt("fitmin_$dk", p.getInt("fitmin_$dk", 0) + mins)
            .putInt("cnt_${w.id}", p.getInt("cnt_${w.id}", 0) + 1)
            .putInt("stars", p.getInt("stars", 0) + if (w.id == "breath") 5 else 10)
        if (w.id == "breath") e.putInt("breath_$dk", p.getInt("breath_$dk", 0) + 1)
        // mashg'ulot faol daqiqa sifatida ham hisoblanadi (nafasdan tashqari)
        if (w.id !in listOf("breath", "office", "job")) e.putInt("active_$dk", p.getInt("active_$dk", 0) + mins)
        e.apply()
    }

    data class Task(val title: String, val value: String, val ok: Boolean)

    fun tasks(c: Context, dk: String = Store.dayKey()): List<Task> {
        val p = Store.prefs(c)
        val goal = Store.goal(c)
        val steps = p.getInt("steps_$dk", 0)
        val wg = Health.waterGlasses(Health.profile(c))
        val water = p.getInt("water_$dk", 0)
        val fit = p.getInt("fit_$dk", 0)
        val br = p.getInt("breath_$dk", 0)
        return listOf(
            Task("${"%,d".format(goal).replace(',', ' ')} qadam", "%,d".format(steps).replace(',', ' '), steps >= goal),
            Task("1 ta mashg'ulot", if (fit > 0) "$fit ta" else "—", fit > 0),
            Task("$wg stakan suv", "$water / $wg", water >= wg),
            Task("1 daqiqalik nafas", if (br > 0) "✓" else "—", br > 0),
        )
    }

    /** Kun bajarildi: 4 vazifadan kamida 3 tasi. */
    fun dayDone(c: Context, dk: String) = tasks(c, dk).count { it.ok } >= 3

    /** Ketma-ket bajarilgan kunlar (bugun hali bajarilmagan bo'lsa, kechadan sanaladi). */
    fun streak(c: Context): Int {
        val today = Store.dayStart(System.currentTimeMillis())
        var n = 0
        var d = if (dayDone(c, Store.dayKey(today + 1000))) today else today - 86_400_000L
        while (n < 400 && dayDone(c, Store.dayKey(d + 1000))) { n++; d -= 86_400_000L }
        return n
    }

    data class Badge(val emoji: String, val name: String, val got: Boolean)

    fun badges(c: Context): List<Badge> {
        val p = Store.prefs(c)
        val totalSteps = p.all.filterKeys { it.startsWith("steps_") }.values.sumOf { (it as? Int) ?: 0 }
        val km = totalSteps * Store.stride(c) / 1000.0
        val wg = Health.waterGlasses(Health.profile(c))
        val waterDays = p.all.filterKeys { it.startsWith("water_") && it != "water_on" && it != "water_last" && it != "water_rem" }
            .values.count { ((it as? Int) ?: 0) >= wg }
        val best = maxOf(streak(c), p.getInt("best_streak", 0))
        if (best > p.getInt("best_streak", 0)) p.edit().putInt("best_streak", best).apply()
        return listOf(
            Badge("🥇", "7 kun", best >= 7),
            Badge("🏆", "30 kun", best >= 30),
            Badge("🚶", "100 km", km >= 100),
            Badge("⛰️", "500 km", km >= 500),
            Badge("💧", "Suv ustasi", waterDays >= 7),
            Badge("🧘", "10 yoga", p.getInt("cnt_yoga", 0) >= 10),
            Badge("💪", "10 kuch", p.getInt("cnt_strength", 0) >= 10),
            Badge("🌬️", "10 nafas", p.getInt("cnt_breath", 0) >= 10),
        )
    }

    fun stars(c: Context) = Store.prefs(c).getInt("stars", 0)

    /** Joriy hafta (dushanbadan bugungacha) qadamlari. */
    fun weekSteps(c: Context): Int {
        val p = Store.prefs(c)
        val cal = java.util.Calendar.getInstance()
        val back = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
        val today = Store.dayStart(System.currentTimeMillis())
        return (0..back).sumOf { p.getInt("steps_" + Store.dayKey(today - it * 86_400_000L + 1000), 0) }
    }
}
