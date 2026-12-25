package uz.sogliq.nazorat

/**
 * Mashq harakatlari: har biri bir nechta kalit holat (P) bilan beriladi, PoseView ularni silliq ulaydi.
 *
 * Burchaklar gradusda: 0 = pastga, 90 = oldinga (o'ngga), 180 = yuqoriga, -90 = orqaga.
 * Gavda uchun: 0 = tik, 90 = oldinga yotgan (yuztuban), -90 = chalqancha.
 */
object Poses {
    // parametr raqamlari
    const val TORSO = 0; const val HEAD = 1; const val BEND = 2
    const val AU = 3; const val AL = 4; const val BU = 5; const val BL = 6        // yaqin / uzoq qo'l
    const val T = 7; const val S = 8; const val FT = 9; const val FS = 10         // yaqin / uzoq oyoq
    const val FOOT = 11; const val SHX = 12; const val SHY = 13; const val SW = 14; const val TS = 15
    const val HAND = 16; const val TURN = 17
    const val COUNT = 18
    const val NONE = -999f

    /** Bitta holat. au/al — yaqin qo'l (yelka-tirsak, tirsak-bilak), bu/bl — uzoq qo'l, t/s — yaqin son va boldir, ft/fs — uzog'i. */
    private fun P(torso: Float = 0f, head: Float = 0f, bend: Float = 0f, au: Float = 8f, al: Float = 4f, bu: Float = -8f, bl: Float = -4f,
                  t: Float = 3f, s: Float = 3f, ft: Float = -3f, fs: Float = -3f, foot: Float = 90f, shx: Float = 0f, shy: Float = 0f,
                  sw: Float = 1f, ts: Float = 1f, hand: Float = NONE, turn: Float = 0f) =
        floatArrayOf(torso, head, bend, au, al, bu, bl, t, s, ft, fs, foot, shx, shy, sw, ts, hand, turn)

    /** Qaysi nuqta joyidan qo'zg'almaydi (bo'g'in raqami — PoseView dagi tartib). */
    const val HIP = 0; const val SHOULDER = 1; const val KNEE = 9; const val ANKLE = 10; const val TOE = 11; const val FAR_ANKLE = 18

    /** Yerga (yoki boshqa joyga) mahkamlangan qo'l-oyoqlar. */
    const val PIN_ARMS = 1; const val PIN_LEGS = 2; const val PIN_FAR_LEG = 4
    const val HANDS_KNEE = 8; const val HANDS_HIP = 16; const val FAR_TO_HAND = 32

    enum class Zone { NECK, SHOULDER, CHEST, BACK, CORE, GLUTE, THIGH, HAMS, CALF, ARM, WRIST, EYES }

    /** Harakat yo'nalishini ko'rsatuvchi strelka: bo'g'in va undan surilish. */
    class Trace(val joint: Int, val ox: Float = 0f, val oy: Float = 0f)

    class Anim(
        val period: Int,
        val times: FloatArray, val keys: Array<FloatArray>,
        val cues: List<Pair<Float, String>>,
        val muscles: String, val zones: List<Zone>,
        /** Kichik rasmlardagi izohlar: boshlang'ich va yakuniy holat. [peak] — yakuniy holat kadri, -1 = harakatsiz mashq. */
        val peak: Int, val from: String, val to: String,
        val front: Boolean = false, val chair: Boolean = false, val mat: Boolean = false, val top: Boolean = false,
        val anchor: Int = HIP, val pins: Int = 0, val pinKey: Int = 0, val elbow: Float = 1f, val knee: Float = 1f,
        /** Yaqinlashtirish: markaz x, markaz y, balandlik (bo'y ≈ 1). */
        val zoom: FloatArray? = null,
        val traces: List<Trace> = emptyList(),
    ) {
        fun cueAt(t: Float): String = cues.last { t >= it.first }.second
        val holds get() = peak < 0
    }

    private fun times(vararg t: Float) = t
    /** Boshlang'ich holat → yakuniy holat → qaytish. */
    private fun cycle(a: FloatArray, b: FloatArray) = arrayOf(a, a, b, b, a)

    private val FRONT = P(au = 12f, al = 8f, bu = -12f, bl = -8f, t = 4f, s = 2f, ft = -4f, fs = -2f)
    private val FRONT_UP = P(au = 165f, al = 176f, bu = -165f, bl = -176f, t = 4f, s = 2f, ft = -4f, fs = -2f)
    private val HEAD_ZOOM = floatArrayOf(0f, -0.83f, 0.62f)

    val ALL: Map<String, Anim> = mapOf(
        "mountain" to Anim(6000, times(0f, 0.12f, 0.42f, 0.65f, 1f), cycle(FRONT, FRONT_UP),
            listOf(0f to "Nafas oling — qo'llar yuqoriga", 0.65f to "Nafas chiqaring — pastga"),
            "yelka va umurtqa cho'ziladi", listOf(Zone.SHOULDER), 2, "Tik turing", "Qo'llar tepada",
            front = true, traces = listOf(Trace(6, 0.07f), Trace(14, -0.07f))),
        "fold" to Anim(6500, times(0f, 0.12f, 0.45f, 0.72f, 1f), cycle(
                P(au = 168f, al = 175f, bu = 163f, bl = 170f),
                P(torso = 136f, head = 14f, bend = -0.03f, au = 36f, al = -44f, bu = 32f, bl = -48f, t = -8f, s = 3f, ft = -10f, fs = 1f)),
            listOf(0f to "Sekin oldinga egiling", 0.45f to "Bosh erkin, nafas oling", 0.72f to "Sekin ko'tariling"),
            "son orqasi va bel cho'ziladi", listOf(Zone.HAMS, Zone.BACK), 2, "Qo'llar tepada", "Oldinga egiling",
            anchor = ANKLE, traces = listOf(Trace(3, 0.13f, 0f))),
        "catcow" to Anim(6000, times(0f, 0.12f, 0.45f, 0.62f, 1f), cycle(
                P(torso = 90f, head = -45f, bend = 0.12f, au = 0f, al = 0f, bu = -4f, bl = -2f, t = 0f, s = -90f, ft = -4f, fs = -92f, foot = -90f),
                P(torso = 90f, head = 55f, bend = -0.13f, au = 0f, al = 0f, bu = -4f, bl = -2f, t = 0f, s = -90f, ft = -4f, fs = -92f, foot = -90f)),
            listOf(0f to "Nafas chiqaring — orqani yuqoriga", 0.62f to "Nafas oling — belni pastga"),
            "umurtqa va bel", listOf(Zone.BACK), 2, "Sigir: bel pastda", "Mushuk: orqa yuqorida",
            mat = true, anchor = KNEE, traces = listOf(Trace(2, 0f, -0.11f))),
        "child" to Anim(6000, times(0f, 0.45f, 0.55f, 1f), arrayOf(
                P(torso = 103f, head = -13f, au = 101f, al = 92f, bu = 99f, bl = 91f, t = 62f, s = -90f, ft = 60f, fs = -92f, foot = -90f),
                P(torso = 104f, head = -14f, bend = -0.035f, au = 101f, al = 92f, bu = 99f, bl = 91f, t = 62f, s = -90f, ft = 60f, fs = -92f, foot = -90f),
                P(torso = 104f, head = -14f, bend = -0.035f, au = 101f, al = 92f, bu = 99f, bl = 91f, t = 62f, s = -90f, ft = 60f, fs = -92f, foot = -90f),
                P(torso = 103f, head = -13f, au = 101f, al = 92f, bu = 99f, bl = 91f, t = 62f, s = -90f, ft = 60f, fs = -92f, foot = -90f)),
            listOf(0f to "Bo'shashing, nafas oling", 0.5f to "Sekin nafas chiqaring"),
            "bel va yelka cho'ziladi", listOf(Zone.BACK), -1, "Shu holatda turing", "", mat = true, anchor = KNEE),
        "dog" to Anim(5000, times(0f, 0.15f, 0.5f, 0.75f, 1f), cycle(
                P(torso = 128f, head = 8f, au = 48f, al = 48f, bu = 46f, bl = 46f, t = -14f, s = -48f, ft = -17f, fs = -50f, foot = 38f),
                P(torso = 138f, head = 8f, au = 42f, al = 42f, bu = 40f, bl = 40f, t = -30f, s = -30f, ft = -33f, fs = -33f, foot = 86f)),
            listOf(0f to "Tosni yuqoriga suring", 0.45f to "Tovonni yerga bosing", 0.75f to "Tizzani biroz bo'shating"),
            "boldir, son orqasi va yelka", listOf(Zone.HAMS, Zone.CALF), 2, "Tizza biroz bukik", "Oyoq to'g'ri, tovon pastda",
            mat = true, anchor = TOE, pins = PIN_ARMS, elbow = -1f, traces = listOf(Trace(0, 0f, -0.1f))),
        "cobra" to Anim(6000, times(0f, 0.12f, 0.45f, 0.7f, 1f), cycle(
                P(torso = 91f, au = -125f, al = 45f, bu = -128f, bl = 43f, t = -90f, s = -90f, ft = -92f, fs = -92f, foot = -90f),
                P(torso = 50f, head = -18f, bend = 0.03f, au = -40f, al = 20f, bu = -42f, bl = 18f, t = -90f, s = -90f, ft = -92f, fs = -92f, foot = -90f)),
            listOf(0f to "Nafas oling — ko'krakni ko'taring", 0.7f to "Sekin yotib oling"),
            "bel va ko'krak", listOf(Zone.BACK), 2, "Yuztuban yoting", "Ko'krak yuqorida",
            mat = true, anchor = HIP, pins = PIN_ARMS, elbow = -1f, traces = listOf(Trace(3, 0.13f, -0.02f))),
        "tree" to Anim(6500, times(0f, 0.12f, 0.45f, 0.8f, 1f), cycle(
                P(au = 28f, al = -108f, bu = -28f, bl = 108f, t = 52f, s = -62f, ft = -2f, fs = -2f),
                P(au = 170f, al = -152f, bu = -170f, bl = 152f, t = 52f, s = -62f, ft = -2f, fs = -2f)),
            listOf(0f to "Kaftlarni tepada birlashtiring", 0.45f to "Muvozanatni saqlang", 0.8f to "Qo'llarni tushiring"),
            "muvozanat, oyoq mushaklari", listOf(Zone.THIGH), 2, "Kaftlar ko'krakda", "Kaftlar tepada",
            front = true, anchor = FAR_ANKLE, traces = listOf(Trace(6, 0.12f))),
        "savasana" to Anim(6000, times(0f, 0.5f, 1f), arrayOf(
                P(torso = -90f, au = 80f, al = 88f, bu = 78f, bl = 86f, t = 90f, s = 90f, ft = 88f, fs = 88f, foot = 165f),
                P(torso = -90f, bend = 0.02f, au = 80f, al = 88f, bu = 78f, bl = 86f, t = 90f, s = 90f, ft = 88f, fs = 88f, foot = 165f),
                P(torso = -90f, au = 80f, al = 88f, bu = 78f, bl = 86f, t = 90f, s = 90f, ft = 88f, fs = 88f, foot = 165f)),
            listOf(0f to "Ko'zni yuming, bo'shashing"), "butun tana dam oladi", emptyList(), -1, "Shu holatda yoting", "", mat = true),
        "neck" to Anim(8000, times(0f, 0.1f, 0.38f, 0.5f, 0.6f, 0.88f, 1f), arrayOf(
                FRONT, P(head = 32f, au = 12f, al = 8f, bu = -12f, bl = -8f), P(head = 32f, au = 12f, al = 8f, bu = -12f, bl = -8f),
                FRONT, P(head = -32f, au = 12f, al = 8f, bu = -12f, bl = -8f), P(head = -32f, au = 12f, al = 8f, bu = -12f, bl = -8f), FRONT),
            listOf(0f to "Boshni o'ng yelkaga eging", 0.44f to "Endi chap yelkaga"),
            "bo'yin yon mushaklari", listOf(Zone.NECK), 1, "Bosh to'g'ri", "Boshni yonga eging",
            front = true, zoom = HEAD_ZOOM, traces = listOf(Trace(3, 0f, -0.12f))),
        "shoulders" to Anim(3200, times(0f, 0.3f, 0.5f, 0.75f, 1f), arrayOf(
                FRONT, P(au = 12f, al = 8f, bu = -12f, bl = -8f, shy = -0.055f, sw = 0.93f), P(au = 14f, al = 8f, bu = -14f, bl = -8f, shy = -0.045f, sw = 1.08f),
                P(au = 14f, al = 8f, bu = -14f, bl = -8f, shy = 0.012f, sw = 1.08f), FRONT),
            listOf(0f to "Yelkalarni quloqqa ko'taring", 0.42f to "Orqaga va pastga aylantiring"),
            "yelka va bo'yin asosi", listOf(Zone.SHOULDER), 1, "Yelka pastda", "Yelka yuqorida",
            front = true, zoom = HEAD_ZOOM, traces = listOf(Trace(4, 0.1f), Trace(12, -0.1f))),
        "seat_twist" to Anim(7000, times(0f, 0.12f, 0.4f, 0.5f, 0.62f, 0.9f, 1f), arrayOf(
                P(au = 18f, al = -30f, bu = -18f, bl = 30f, t = 12f, s = 1f, ft = -12f, fs = -1f, ts = 0.3f),
                P(au = 30f, al = 12f, bu = 38f, bl = 60f, t = 12f, s = 1f, ft = -12f, fs = -1f, ts = 0.3f, sw = 0.62f, turn = 1f),
                P(au = 30f, al = 12f, bu = 38f, bl = 60f, t = 12f, s = 1f, ft = -12f, fs = -1f, ts = 0.3f, sw = 0.62f, turn = 1f),
                P(au = 18f, al = -30f, bu = -18f, bl = 30f, t = 12f, s = 1f, ft = -12f, fs = -1f, ts = 0.3f),
                P(au = -38f, al = -60f, bu = -30f, bl = -12f, t = 12f, s = 1f, ft = -12f, fs = -1f, ts = 0.3f, sw = 0.62f, turn = -1f),
                P(au = -38f, al = -60f, bu = -30f, bl = -12f, t = 12f, s = 1f, ft = -12f, fs = -1f, ts = 0.3f, sw = 0.62f, turn = -1f),
                P(au = 18f, al = -30f, bu = -18f, bl = 30f, t = 12f, s = 1f, ft = -12f, fs = -1f, ts = 0.3f)),
            listOf(0f to "Gavdani o'ngga buring", 0.45f to "Endi chapga buring"),
            "bel va qorin yon mushaklari", listOf(Zone.CORE), 1, "To'g'ri o'tiring", "Gavda va boshni buring",
            front = true, chair = true, traces = listOf(Trace(14, 0f, -0.05f))),
        "wrist" to Anim(5000, times(0f, 0.12f, 0.38f, 0.5f, 0.62f, 0.88f, 1f), arrayOf(
                P(au = 68f, al = 92f, bu = 40f, bl = 105f, hand = 90f), P(au = 68f, al = 92f, bu = 40f, bl = 105f, hand = 178f), P(au = 68f, al = 92f, bu = 40f, bl = 105f, hand = 178f),
                P(au = 68f, al = 92f, bu = 40f, bl = 105f, hand = 90f), P(au = 68f, al = 92f, bu = 40f, bl = 105f, hand = 2f), P(au = 68f, al = 92f, bu = 40f, bl = 105f, hand = 2f),
                P(au = 68f, al = 92f, bu = 40f, bl = 105f, hand = 90f)),
            listOf(0f to "Barmoqlar yuqoriga — o'zingizga torting", 0.44f to "Endi barmoqlar pastga"),
            "bilak va kaft", listOf(Zone.WRIST), 1, "Qo'l oldinda", "Kaftni torting",
            anchor = ANKLE, pins = FAR_TO_HAND, zoom = floatArrayOf(0.17f, -0.78f, 0.62f), traces = listOf(Trace(7, 0.07f))),
        "calf" to Anim(2800, times(0f, 0.15f, 0.45f, 0.65f, 1f), cycle(
                P(au = 6f, al = 8f, bu = -4f, bl = 0f), P(au = 6f, al = 8f, bu = -4f, bl = 0f, foot = 22f)),
            listOf(0f to "Oyoq uchiga ko'tariling", 0.6f to "Sekin tushing"),
            "boldir mushaklari", listOf(Zone.CALF), 2, "Tovon yerda", "Oyoq uchida",
            anchor = TOE, zoom = floatArrayOf(-0.03f, -0.30f, 0.68f), traces = listOf(Trace(10, -0.13f, 0f))),
        "chair_squat" to Anim(4200, times(0f, 0.12f, 0.45f, 0.62f, 1f), cycle(
                P(torso = 8f, au = 55f, al = 85f, bu = 50f, bl = 82f, t = 88f, s = -4f, ft = 86f, fs = -6f),
                P(au = 70f, al = 85f, bu = 65f, bl = 82f)),
            listOf(0f to "Turing", 0.62f to "Sekin o'tiring"),
            "son va dumba", listOf(Zone.THIGH, Zone.GLUTE), 2, "Stul chetida o'tiring", "Tik turing",
            chair = true, anchor = ANKLE, traces = listOf(Trace(3, 0.15f, 0f))),
        "breath" to Anim(14000, times(0f, 0.286f, 0.571f, 1f), arrayOf(FRONT, FRONT_UP, FRONT_UP, FRONT),
            listOf(0f to "Nafas oling… 4 soniya", 0.286f to "Ushlab turing… 4 soniya", 0.571f to "Sekin chiqaring… 6 soniya"),
            "nafas va asablar tinchlanadi", listOf(Zone.CHEST), 1, "Chiqaring", "Nafas oling",
            front = true, traces = listOf(Trace(6, 0.07f), Trace(14, -0.07f))),
        "march" to Anim(1500, times(0f, 0.5f, 1f), arrayOf(
                P(au = -35f, al = -5f, bu = 30f, bl = 85f, t = 82f, s = 0f, ft = -5f, fs = -5f),
                P(au = 30f, al = 85f, bu = -35f, bl = -5f, t = -5f, s = -5f, ft = 82f, fs = 0f),
                P(au = -35f, al = -5f, bu = 30f, bl = 85f, t = 82f, s = 0f, ft = -5f, fs = -5f)),
            listOf(0f to "Tizzalarni navbat bilan ko'taring"),
            "butun tana isiydi", listOf(Zone.THIGH), 1, "Bir tizza yuqoriga", "Endi ikkinchisi"),
        "squat" to Anim(3600, times(0f, 0.12f, 0.45f, 0.58f, 1f), cycle(
                P(au = 25f, al = 30f, bu = 20f, bl = 26f),
                P(torso = 36f, head = -22f, au = 92f, al = 92f, bu = 88f, bl = 88f, t = 84f, s = -24f, ft = 80f, fs = -26f)),
            listOf(0f to "Tosni orqaga surib o'tiring", 0.58f to "Tovonga tayanib turing"),
            "son va dumba", listOf(Zone.THIGH, Zone.GLUTE), 2, "Oyoq yelka kengligida", "Son yerga parallel",
            anchor = ANKLE, traces = listOf(Trace(0, -0.15f, 0f))),
        "pushup" to Anim(3400, times(0f, 0.12f, 0.45f, 0.58f, 1f), cycle(
                P(torso = 56f, au = 0f, al = 0f, bu = -3f, bl = -3f, t = -56f, s = -112f, ft = -58f, fs = -116f, foot = -150f),
                P(torso = 79f, au = -60f, al = 20f, bu = -62f, bl = 18f, t = -79f, s = -118f, ft = -81f, fs = -122f, foot = -150f)),
            listOf(0f to "Ko'krakni yerga yaqinlashtiring", 0.58f to "Itarib ko'tariling"),
            "ko'krak, yelka va qo'l", listOf(Zone.CHEST, Zone.ARM), 2, "Qo'llar to'g'ri", "Ko'krak yerga yaqin",
            mat = true, anchor = KNEE, pins = PIN_ARMS, elbow = -1f, traces = listOf(Trace(3, 0.13f, 0f))),
        "plank" to Anim(4000, times(0f, 0.5f, 1f), arrayOf(
                P(torso = 83f, au = 0f, al = 90f, bu = -4f, bl = 88f, t = -83f, s = -83f, ft = -84f, fs = -84f, foot = 5f),
                P(torso = 83f, head = 3f, bend = -0.012f, au = 0f, al = 90f, bu = -4f, bl = 88f, t = -83f, s = -83f, ft = -84f, fs = -84f, foot = 5f),
                P(torso = 83f, au = 0f, al = 90f, bu = -4f, bl = 88f, t = -83f, s = -83f, ft = -84f, fs = -84f, foot = 5f)),
            listOf(0f to "Bel tushmasin — tana bir chiziqda", 0.5f to "Qorinni torting, nafas oling"),
            "qorin va bel", listOf(Zone.CORE), -1, "Shu holatni ushlang", "", mat = true, anchor = SHOULDER),
        "lunge" to Anim(3800, times(0f, 0.12f, 0.45f, 0.58f, 1f), cycle(
                P(au = 6f, al = 10f, bu = -6f, bl = -2f, t = 42f, s = 13f, ft = -25f, fs = -40f, foot = 90f),
                P(au = 6f, al = 10f, bu = -6f, bl = -2f, t = 86f, s = 2f, ft = -8f, fs = -78f, foot = 90f)),
            listOf(0f to "Orqa tizzani yerga tushiring", 0.58f to "Oldingi oyoqqa tayanib turing"),
            "son va dumba", listOf(Zone.THIGH, Zone.GLUTE), 2, "Bir qadam oldinga", "Ikkala tizza bukilgan",
            anchor = ANKLE, pins = PIN_FAR_LEG, pinKey = 2, knee = 1f, traces = listOf(Trace(3, 0.15f, 0f))),
        "bridge" to Anim(3800, times(0f, 0.12f, 0.42f, 0.62f, 1f), cycle(
                P(torso = -90f, au = 88f, al = 90f, bu = 86f, bl = 90f, t = 138f, s = 8f, ft = 135f, fs = 6f),
                P(torso = -122f, head = 32f, au = 88f, al = 90f, bu = 86f, bl = 90f, t = 105f, s = -5f, ft = 102f, fs = -7f)),
            listOf(0f to "Tosni yuqoriga ko'taring", 0.42f to "Yuqorida ushlang", 0.62f to "Sekin tushiring"),
            "dumba va bel", listOf(Zone.GLUTE, Zone.BACK), 2, "Tos yerda", "Tos yuqorida",
            mat = true, anchor = SHOULDER, pins = PIN_LEGS, knee = 1f, traces = listOf(Trace(0, 0.02f, -0.14f))),
        "superman" to Anim(3800, times(0f, 0.12f, 0.42f, 0.62f, 1f), cycle(
                P(torso = 91f, au = 92f, al = 92f, bu = 90f, bl = 90f, t = -90f, s = -90f, ft = -92f, fs = -92f, foot = -90f),
                P(torso = 70f, head = -8f, bend = 0.02f, au = 108f, al = 110f, bu = 105f, bl = 107f, t = -106f, s = -110f, ft = -109f, fs = -113f, foot = -110f)),
            listOf(0f to "Qo'l va oyoqni birga ko'taring", 0.42f to "2 soniya ushlang", 0.62f to "Sekin tushiring"),
            "bel va dumba", listOf(Zone.BACK, Zone.GLUTE), 2, "Yuztuban yoting", "Qo'l-oyoq yuqorida",
            mat = true, traces = listOf(Trace(6, 0f, -0.08f), Trace(10, 0f, -0.08f))),
        "knees" to Anim(5000, times(0f, 0.15f, 0.5f, 0.75f, 1f), cycle(
                P(torso = -90f, au = 100f, al = 100f, bu = 100f, bl = 100f, t = 175f, s = 85f, ft = 172f, fs = 82f, foot = 170f),
                P(torso = -90f, head = -6f, au = 100f, al = 100f, bu = 100f, bl = 100f, t = 214f, s = 70f, ft = 211f, fs = 67f, foot = 160f)),
            listOf(0f to "Tizzalarni ko'krakka torting", 0.5f to "Ushlab turing, nafas oling", 0.75f to "Biroz bo'shating"),
            "bel va dumba cho'ziladi", listOf(Zone.BACK, Zone.GLUTE), 2, "Tizzalar yuqorida", "Ko'krakka torting",
            mat = true, pins = HANDS_KNEE, elbow = 1f, traces = listOf(Trace(9, 0.02f, -0.1f))),
        "lie_twist" to Anim(8000, times(0f, 0.12f, 0.38f, 0.5f, 0.62f, 0.88f, 1f), arrayOf(
                P(au = 90f, al = 90f, bu = -90f, bl = -90f, t = 14f, s = -4f, ft = -14f, fs = 4f, ts = 0.55f),
                P(au = 90f, al = 90f, bu = -90f, bl = -90f, t = 76f, s = 4f, ft = 64f, fs = -4f, ts = 0.95f, turn = -1f),
                P(au = 90f, al = 90f, bu = -90f, bl = -90f, t = 76f, s = 4f, ft = 64f, fs = -4f, ts = 0.95f, turn = -1f),
                P(au = 90f, al = 90f, bu = -90f, bl = -90f, t = 14f, s = -4f, ft = -14f, fs = 4f, ts = 0.55f),
                P(au = 90f, al = 90f, bu = -90f, bl = -90f, t = -64f, s = 4f, ft = -76f, fs = -4f, ts = 0.95f, turn = 1f),
                P(au = 90f, al = 90f, bu = -90f, bl = -90f, t = -64f, s = 4f, ft = -76f, fs = -4f, ts = 0.95f, turn = 1f),
                P(au = 90f, al = 90f, bu = -90f, bl = -90f, t = 14f, s = -4f, ft = -14f, fs = 4f, ts = 0.55f)),
            listOf(0f to "Tizzalar bir tomonga, bosh teskari", 0.44f to "Endi ikkinchi tomonga"),
            "bel va qorin yon mushaklari", listOf(Zone.CORE), 1, "Chalqancha, tizza bukik", "Tizzalar yonga",
            front = true, top = true, traces = listOf(Trace(9, 0f, 0.12f))),
        "side" to Anim(7000, times(0f, 0.12f, 0.38f, 0.5f, 0.62f, 0.88f, 1f), arrayOf(
                FRONT, P(torso = 17f, head = 6f, au = 0f, al = -4f, bu = -172f, bl = -218f, t = 4f, s = 2f, ft = -4f, fs = -2f), P(torso = 17f, head = 6f, au = 0f, al = -4f, bu = -172f, bl = -218f, t = 4f, s = 2f, ft = -4f, fs = -2f),
                FRONT, P(torso = -17f, head = -6f, au = 172f, al = 218f, bu = 0f, bl = 4f, t = 4f, s = 2f, ft = -4f, fs = -2f), P(torso = -17f, head = -6f, au = 172f, al = 218f, bu = 0f, bl = 4f, t = 4f, s = 2f, ft = -4f, fs = -2f), FRONT),
            listOf(0f to "Bir qo'l tepada — yonga egiling", 0.44f to "Endi ikkinchi tomonga"),
            "tananing yon tomoni", listOf(Zone.CORE), 1, "Tik turing", "Yonga cho'ziling",
            front = true, anchor = ANKLE, traces = listOf(Trace(3, 0f, -0.2f))),
        "eyes" to Anim(6000, times(0f, 0.12f, 0.45f, 0.62f, 0.95f, 1f), arrayOf(
                P(ts = 1f, turn = 0f, shx = 0f), P(shx = 0f), P(shx = 0f), P(shx = 1f), P(shx = 1f), P(shx = 0f)),
            listOf(0f to "Uzoqqa qarang", 0.53f to "Endi yaqinga qarang"),
            "ko'z mushaklari dam oladi", listOf(Zone.EYES), 3, "Uzoqqa qarang", "Yaqinga qarang",
            front = true, zoom = floatArrayOf(0f, -0.93f, 0.36f)),
        "backbend" to Anim(5000, times(0f, 0.12f, 0.42f, 0.68f, 1f), cycle(
                P(), P(torso = -24f, head = -14f, bend = 0.025f, t = 9f, s = 0f, ft = 5f, fs = -4f)),
            listOf(0f to "Qo'l belda — sekin orqaga egiling", 0.42f to "Ushlab turing", 0.68f to "Sekin to'g'rilaning"),
            "bel va qorin old tomoni", listOf(Zone.BACK), 2, "Qo'llar belda", "Orqaga egiling",
            anchor = ANKLE, pins = HANDS_HIP, elbow = -1f, traces = listOf(Trace(3, 0f, -0.13f))),
        "chest" to Anim(5000, times(0f, 0.12f, 0.42f, 0.68f, 1f), cycle(
                P(torso = 6f, head = 6f, au = -18f, al = -12f, bu = -20f, bl = -14f),
                P(torso = -7f, head = -8f, bend = 0.03f, au = -58f, al = -52f, bu = -60f, bl = -54f)),
            listOf(0f to "Qo'llarni orqaga va yuqoriga torting", 0.42f to "Ko'krakni oching, ushlang", 0.68f to "Bo'shashing"),
            "ko'krak va yelka old tomoni", listOf(Zone.CHEST), 2, "Qo'llar orqada birlashgan", "Ko'krak ochiq",
            anchor = ANKLE, traces = listOf(Trace(6, -0.08f, 0f))),
        "hamstring" to Anim(6000, times(0f, 0.12f, 0.42f, 0.72f, 1f), cycle(
                P(au = 14f, al = 12f, bu = 8f, bl = 8f, t = 30f, s = 30f, ft = -4f, fs = -10f, foot = 90f),
                P(torso = 62f, head = -12f, au = 22f, al = 34f, bu = 18f, bl = 30f, t = 42f, s = 42f, ft = -6f, fs = -22f, foot = 90f)),
            listOf(0f to "Tizzani bukmasdan oldinga egiling", 0.42f to "Ushlab turing, nafas oling", 0.72f to "Sekin to'g'rilaning"),
            "son orqasi", listOf(Zone.HAMS), 2, "Bir oyoq oldinda", "Oldinga egiling",
            anchor = FAR_ANKLE, traces = listOf(Trace(3, 0.13f, 0f))),
    )

    /** Mashq nomidan harakat kaliti. */
    fun idFor(name: String): String? {
        val n = name.lowercase()
        return when {
            "tog'" in n -> "mountain"
            "oldinga egilish" in n -> "fold"
            "mushuk" in n -> "catcow"
            "bola pozasi" in n -> "child"
            "pastga qaragan" in n -> "dog"
            "kobra" in n -> "cobra"
            "daraxt" in n -> "tree"
            "shavasana" in n -> "savasana"
            "bo'yin" in n -> "neck"
            "yelka" in n -> "shoulders"
            "ko'z" in n -> "eyes"
            "bel cho'zish" in n -> "backbend"
            "ko'krak ochish" in n -> "chest"
            "son orqasi" in n -> "hamstring"
            "tizzalarni" in n -> "knees"
            "ko'prig" in n -> "bridge"
            "yotib burilish" in n -> "lie_twist"
            "o'tirgan holda" in n -> "seat_twist"
            "bilak" in n -> "wrist"
            "oyoq uchida" in n -> "calf"
            "yarim o'tirib" in n -> "chair_squat"
            "nafas" in n -> "breath"
            "yurish" in n -> "march"
            "squat" in n || "o'tirib turish" in n -> "squat"
            "otjimaniye" in n -> "pushup"
            "planka" in n -> "plank"
            "hamla" in n -> "lunge"
            "supermen" in n -> "superman"
            "cho'zilish" in n -> "side"
            else -> null
        }
    }

    fun byId(id: String?): Anim? = ALL[id]
    fun forStep(name: String): Anim? = idFor(name)?.let { ALL[it] }
}
