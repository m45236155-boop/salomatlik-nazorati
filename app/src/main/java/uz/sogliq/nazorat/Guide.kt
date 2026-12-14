package uz.sogliq.nazorat

/**
 * Kasblar bo'yicha yo'riqnoma va qisqa mashqlar.
 * Asos: JSST jismoniy faollik tavsiyalari (2020), ILO/EU-OSHA ergonomika tavsiyalari,
 * AOA (20-20-20), umumiy fizioterapiya amaliyoti. Tibbiy maslahat o'rnini bosmaydi.
 */
object Guide {
    data class Exercise(val name: String, val how: String, val seconds: Int)
    data class Job(val title: String, val risks: String, val rules: List<String>, val exercises: List<Exercise>)

    private val NECK = Exercise("Bo'yin cho'zish", "Boshni sekin o'ngga, keyin chapga egib, har tomonda 15 soniya ushlab turing.", 30)
    private val SHOULDERS = Exercise("Yelka aylantirish", "Yelkalarni 10 marta oldinga, 10 marta orqaga aylantiring.", 30)
    private val TWIST = Exercise("O'tirgan holda burilish", "Stulda to'g'ri o'tiring, gavdani o'ngga burib 15 soniya, keyin chapga.", 30)
    private val EYES = Exercise("Ko'z mashqi", "Uzoqdagi narsaga 10 soniya, yaqindagiga 10 soniya qarang. 5 marta takrorlang.", 60)
    private val WRISTS = Exercise("Bilak cho'zish", "Qo'lni oldinga uzating, kaftni ikkinchi qo'l bilan o'zingizga torting, 15 soniya. Ikkala qo'l.", 40)
    private val CALVES = Exercise("Oyoq uchida ko'tarilish", "Tik turing, oyoq uchiga 15 marta sekin ko'tarilib tushing. Qon aylanishini yaxshilaydi.", 45)
    private val SQUAT = Exercise("Yarim o'tirib turish", "Stul oldida 10 marta sekin o'tirib-turing, tizza oyoq uchidan chiqmasin.", 60)
    private val BACK = Exercise("Bel cho'zish", "Tik turing, qo'llarni belga qo'yib, sekin orqaga egiling, 10 soniya. 3 marta.", 40)
    private val CHEST = Exercise("Ko'krak ochish", "Qo'llarni orqada birlashtirib, yelkalarni orqaga torting, 20 soniya.", 30)
    private val HAMSTRING = Exercise("Son orqasini cho'zish", "Bir oyoqni oldinga qo'yib, tizzani bukmasdan oldinga egiling, 20 soniya. Ikkala oyoq.", 45)
    private val BREATH = Exercise("Chuqur nafas", "4 soniya burundan nafas oling, 4 soniya ushlang, 6 soniya chiqaring. 5 marta.", 70)
    private val WALK = Exercise("Joyida yurish", "1 daqiqa joyida tizzalarni baland ko'tarib yuring.", 60)

    val JOBS = listOf(
        Job("Ofis xodimi", "Uzoq o'tirish • ko'z • bo'yin-bel",
            listOf("Har 30 daqiqada 2–3 daqiqa turing (JSST)", "Ekran ko'z darajasida, 50–70 sm uzoqda", "Tushlikda 10 daqiqa yuring", "Kuniga 1,5–2 L suv"),
            listOf(NECK, SHOULDERS, TWIST, EYES)),
        Job("Dasturchi / IT", "Uzoq o'tirish • bilak • ko'z",
            listOf("Har 20 daqiqada 20-20-20 qoidasi", "Bilaklar klaviatura bilan bir tekislikda", "Har soatda 5 daqiqa tanaffus", "Kechqurun ekranni uyqudan 1 soat oldin qo'ying"),
            listOf(WRISTS, NECK, EYES, CHEST)),
        Job("O'qituvchi", "Uzoq tik turish • ovoz • stress",
            listOf("Darslar orasida o'tirib dam oling", "Ovozni zo'riqtirmang, suvni tez-tez iching", "Qulay, past poshnali poyabzal", "Haftada 2 marta kuch mashqlari (JSST)"),
            listOf(CALVES, BACK, BREATH, NECK)),
        Job("Shifokor / hamshira", "Uzoq tik turish • smena • stress",
            listOf("Smenadan keyin 7–9 soat uxlang", "Kompressiyali paypoq varikozdan saqlaydi", "Bemorni ko'tarishda tizzani buking, belni emas", "Smena davomida ham suv iching"),
            listOf(CALVES, BACK, HAMSTRING, BREATH)),
        Job("Haydovchi", "Uzoq o'tirish • bel • tebranish",
            listOf("Har 2 soatda to'xtab, 10 daqiqa yuring", "O'rindiqni bel tayanchi bilan sozlang", "Charchaganda haydamang, 15–20 daqiqa uxlab oling", "Shirin ichimlik o'rniga suv"),
            listOf(BACK, HAMSTRING, NECK, WALK)),
        Job("Quruvchi / usta", "Og'ir yuk • bel • issiq",
            listOf("Yukni tizzani bukib ko'taring, belni to'g'ri tuting", "25 kg dan og'ir yukni ikki kishi ko'taring", "Issiqda har 15–20 daqiqada suv iching", "Himoya vositalarini taqing"),
            listOf(BACK, HAMSTRING, SHOULDERS, CHEST)),
        Job("Sotuvchi / kassir", "Uzoq tik turish • yelka",
            listOf("Har soatda 2–3 daqiqa o'tiring yoki yuring", "Oyoq ostiga yumshoq gilam", "Og'irlikni ikki oyoqqa teng taqsimlang", "Kuniga 1,5–2 L suv"),
            listOf(CALVES, SHOULDERS, BACK, NECK)),
        Job("Oshpaz", "Tik turish • issiq • qo'l",
            listOf("Issiq oshxonada suvni ko'proq iching", "Pichoq bilan ishlashda bilakka dam bering", "Sirpanmaydigan poyabzal", "Ovqatni o'z vaqtida va o'tirib yeng"),
            listOf(WRISTS, CALVES, BACK, BREATH)),
        Job("Talaba / o'quvchi", "Uzoq o'tirish • ekran • uyqu",
            listOf("Kuniga kamida 60 daqiqa faol harakat (JSST)", "Har 45 daqiqa o'qishdan keyin 5–10 daqiqa tanaffus", "8–10 soat uyqu, telefon yotoqda emas", "Ko'z uchun 20-20-20"),
            listOf(WALK, EYES, NECK, SQUAT)),
        Job("Uy bekasi", "Egilish • bel • ko'p yuk",
            listOf("Pol yuvishda uzun dastali asbob", "Og'irlikni tizzani bukib ko'taring", "Kuniga 30 daqiqa tashqarida yuring", "O'zingiz uchun 7–9 soat uyqu"),
            listOf(BACK, HAMSTRING, SHOULDERS, BREATH)),
        Job("Boshqa", "Umumiy tavsiyalar",
            listOf("Kattalar: haftasiga 150–300 daqiqa o'rtacha faollik (JSST)", "Haftada 2 marta kuch mashqlari", "Uzoq o'tirishni bo'ling: har 30 daqiqada turing", "7–9 soat uyqu"),
            listOf(NECK, SHOULDERS, SQUAT, BREATH)),
    )

    fun forProfession(i: Int) = JOBS.getOrElse(i) { JOBS.last() }
}
