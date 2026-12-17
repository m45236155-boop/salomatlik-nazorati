package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Mashqni ko'rsatuvchi animatsion odamcha. Pozalar kalit kadrlar bilan berilgan va silliq almashadi.
 * Yon tomondan (yoki "front" bayrog'i bilan old tomondan) chiziladi; rasm/GIF fayllarsiz, oflayn ishlaydi.
 * Kalit kadrlar dizayn prototipidan avtomatik olingan (design/mashq-animatsiya-namuna.gif).
 */
object Poses {
    // parametrlar tartibi: torso, head, bend, anu, anl, afu, afl, lnt, lns, lft, lfs, foot, x, shx, shy, sw, ts, hand
    class Anim(val period: Int, val flags: Int, val times: FloatArray, val keys: Array<FloatArray>, val cueT: FloatArray, val cues: Array<String>) {
        val anchor get() = flags and 3
        val front get() = flags and 4 != 0
        val chair get() = flags and 8 != 0
        val ground get() = flags and 16 == 0
        fun cueAt(t: Float): String { var c = cues[0]; for (i in cueT.indices) if (t >= cueT[i]) c = cues[i]; return c }
    }

    val ALL: Map<String, Anim> = mapOf(
        "mountain" to Anim(6000, 4, floatArrayOf(0f, 0.15f, 0.45f, 0.7f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 168f, 176f, -168f, -176f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 168f, 176f, -168f, -176f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.6f), arrayOf("Nafas oling, qo'llar yuqoriga", "Chiqaring, pastga")),
        "fold" to Anim(6000, 1, floatArrayOf(0f, 0.15f, 0.5f, 0.75f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 170f, 175f, 165f, 170f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 170f, 175f, 165f, 170f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(140f, 10f, 0f, -8f, -5f, -12f, -8f, -6f, 2f, -8f, 0f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(140f, 10f, 0f, -8f, -5f, -12f, -8f, -6f, 2f, -8f, 0f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 170f, 175f, 165f, 170f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.55f), arrayOf("Sekin egiling…", "Bosh erkin, nafas oling")),
        "catcow" to Anim(6000, 0, floatArrayOf(0f, 0.15f, 0.5f, 0.65f, 1f), arrayOf(
                floatArrayOf(90f, -45f, 0.13f, 2f, 0f, -4f, -2f, 0f, -90f, -4f, -92f, -90f, -0.1f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(90f, -45f, 0.13f, 2f, 0f, -4f, -2f, 0f, -90f, -4f, -92f, -90f, -0.1f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(90f, 60f, -0.1f, 2f, 0f, -4f, -2f, 0f, -90f, -4f, -92f, -90f, -0.1f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(90f, 60f, -0.1f, 2f, 0f, -4f, -2f, 0f, -90f, -4f, -92f, -90f, -0.1f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(90f, -45f, 0.13f, 2f, 0f, -4f, -2f, 0f, -90f, -4f, -92f, -90f, -0.1f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.5f), arrayOf("Nafas oling: bel pastga", "Chiqaring: orqa yuqoriga")),
        "child" to Anim(6000, 0, floatArrayOf(0f, 0.5f, 1f), arrayOf(
                floatArrayOf(118f, 10f, 0f, 98f, 94f, 96f, 92f, 58f, -90f, 56f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(110f, 6f, -0.02f, 98f, 96f, 96f, 94f, 58f, -90f, 56f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(118f, 10f, 0f, 98f, 94f, 96f, 92f, 58f, -90f, 56f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f), arrayOf("Bo'shashing, chuqur nafas")),
        "dog" to Anim(5000, 0, floatArrayOf(0f, 0.5f, 1f), arrayOf(
                floatArrayOf(135f, 15f, 0f, 40f, 40f, 37f, 37f, -35f, -35f, -38f, -38f, 60f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(128f, 10f, 0f, 45f, 45f, 42f, 42f, -28f, -28f, -31f, -31f, 60f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(135f, 15f, 0f, 40f, 40f, 37f, 37f, -35f, -35f, -38f, -38f, 60f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f), arrayOf("Tosni yuqoriga, tovon pastga")),
        "cobra" to Anim(6000, 0, floatArrayOf(0f, 0.15f, 0.5f, 0.7f, 1f), arrayOf(
                floatArrayOf(92f, 0f, 0f, -125f, 50f, -128f, 47f, -90f, -90f, -92f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(92f, 0f, 0f, -125f, 50f, -128f, 47f, -90f, -90f, -92f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(58f, -25f, 0f, 10f, 4f, 6f, 2f, -90f, -90f, -92f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(58f, -25f, 0f, 10f, 4f, 6f, 2f, -90f, -90f, -92f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(92f, 0f, 0f, -125f, 50f, -128f, 47f, -90f, -90f, -92f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.6f), arrayOf("Ko'krakni ko'taring…", "Sekin tushing")),
        "tree" to Anim(6000, 4, floatArrayOf(0f, 0.2f, 0.5f, 0.8f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 40f, -125f, -40f, 125f, 60f, -45f, -2f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 40f, -125f, -40f, 125f, 60f, -45f, -2f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 172f, 178f, -172f, -178f, 60f, -45f, -2f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 172f, 178f, -172f, -178f, 60f, -45f, -2f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 40f, -125f, -40f, 125f, 60f, -45f, -2f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f), arrayOf("Muvozanatni saqlang")),
        "savasana" to Anim(6000, 0, floatArrayOf(0f, 0.5f, 1f), arrayOf(
                floatArrayOf(-90f, 0f, 0f, 88f, 90f, 86f, 88f, 90f, 90f, 88f, 88f, 180f, 0.05f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-90f, 0f, 0.012f, 88f, 90f, 86f, 88f, 90f, 90f, 88f, 88f, 180f, 0.05f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-90f, 0f, 0f, 88f, 90f, 86f, 88f, 90f, 90f, 88f, 88f, 180f, 0.05f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f), arrayOf("Ko'zni yuming, bo'shashing")),
        "neck" to Anim(6000, 4, floatArrayOf(0f, 0.3f, 0.5f, 0.8f, 1f), arrayOf(
                floatArrayOf(0f, 42f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 42f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, -42f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, -42f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 42f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.5f), arrayOf("Boshni o'ngga…", "…endi chapga")),
        "shoulders" to Anim(2400, 1, floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 6f, 3f, -6f, -3f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 9f, 3f, -3f, -3f, 3f, 3f, -3f, -3f, 90f, 0f, 0.05f, -0.05f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 6f, 3f, -6f, -3f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, -0.09f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 3f, 3f, -9f, -3f, 3f, 3f, -3f, -3f, 90f, 0f, -0.05f, -0.045f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 6f, 3f, -6f, -3f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f), arrayOf("Yelkalarni aylantiring")),
        "seat_twist" to Anim(6000, 12, floatArrayOf(0f, 0.3f, 0.5f, 0.8f, 1f), arrayOf(
                floatArrayOf(0f, 40f, 0f, 40f, 100f, 60f, 120f, 8f, 2f, -8f, -2f, 90f, 0f, 0f, 0f, 0.45f, 0.25f, -999f),
                floatArrayOf(0f, 40f, 0f, 40f, 100f, 60f, 120f, 8f, 2f, -8f, -2f, 90f, 0f, 0f, 0f, 0.45f, 0.25f, -999f),
                floatArrayOf(0f, -40f, 0f, -60f, -120f, -40f, -100f, 8f, 2f, -8f, -2f, 90f, 0f, 0f, 0f, 0.45f, 0.25f, -999f),
                floatArrayOf(0f, -40f, 0f, -60f, -120f, -40f, -100f, 8f, 2f, -8f, -2f, 90f, 0f, 0f, 0f, 0.45f, 0.25f, -999f),
                floatArrayOf(0f, 40f, 0f, 40f, 100f, 60f, 120f, 8f, 2f, -8f, -2f, 90f, 0f, 0f, 0f, 0.45f, 0.25f, -999f)),
            floatArrayOf(0f, 0.5f), arrayOf("O'ngga buriling…", "…endi chapga")),
        "wrist" to Anim(4000, 1, floatArrayOf(0f, 0.4f, 0.5f, 0.9f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 88f, 90f, 70f, 100f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, 180f),
                floatArrayOf(0f, 0f, 0f, 88f, 90f, 70f, 100f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, 180f),
                floatArrayOf(0f, 0f, 0f, 88f, 90f, 70f, 100f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, 0f),
                floatArrayOf(0f, 0f, 0f, 88f, 90f, 70f, 100f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, 0f),
                floatArrayOf(0f, 0f, 0f, 88f, 90f, 70f, 100f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, 180f)),
            floatArrayOf(0f, 0.5f), arrayOf("Kaftni o'zingizga torting", "Endi pastga")),
        "calf" to Anim(2400, 2, floatArrayOf(0f, 0.15f, 0.45f, 0.6f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 10f, 6f, -6f, -4f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 10f, 6f, -6f, -4f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 10f, 6f, -6f, -4f, 3f, 3f, -3f, -3f, 20f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 10f, 6f, -6f, -4f, 3f, 3f, -3f, -3f, 20f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 10f, 6f, -6f, -4f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.6f), arrayOf("Oyoq uchiga ko'tariling", "Sekin tushing")),
        "chair_squat" to Anim(4000, 9, floatArrayOf(0f, 0.15f, 0.5f, 0.65f, 1f), arrayOf(
                floatArrayOf(-6f, 0f, 0f, 30f, 80f, 25f, 75f, 88f, 0f, 86f, -2f, 90f, -0.25f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-6f, 0f, 0f, 30f, 80f, 25f, 75f, 88f, 0f, 86f, -2f, 90f, -0.25f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 60f, 80f, 55f, 78f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 60f, 80f, 55f, 78f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-6f, 0f, 0f, 30f, 80f, 25f, 75f, 88f, 0f, 86f, -2f, 90f, -0.25f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.55f), arrayOf("Turing…", "Sekin o'tiring")),
        "breath" to Anim(14000, 4, floatArrayOf(0f, 0.29f, 0.57f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 168f, 176f, -168f, -176f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 168f, 176f, -168f, -176f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 12f, 8f, -12f, -8f, 4f, 2f, -4f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.29f, 0.57f), arrayOf("Nafas oling… 4", "Ushlang… 4", "Sekin chiqaring… 6")),
        "march" to Anim(1400, 1, floatArrayOf(0f, 0.5f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, -35f, -10f, 35f, 70f, 80f, 0f, -6f, -4f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 35f, 70f, -35f, -10f, -6f, -4f, 80f, 0f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, -35f, -10f, 35f, 70f, 80f, 0f, -6f, -4f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f), arrayOf("Tizzalar yuqoriga!")),
        "squat" to Anim(3200, 1, floatArrayOf(0f, 0.12f, 0.5f, 0.62f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 20f, 15f, 14f, 10f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 20f, 15f, 14f, 10f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(38f, -20f, 0f, 95f, 92f, 88f, 86f, 82f, -28f, 78f, -30f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(38f, -20f, 0f, 95f, 92f, 88f, 86f, 82f, -28f, 78f, -30f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 20f, 15f, 14f, 10f, 3f, 3f, -3f, -3f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.5f), arrayOf("Pastga…", "Yuqoriga…")),
        "pushup" to Anim(3000, 0, floatArrayOf(0f, 0.15f, 0.5f, 0.6f, 1f), arrayOf(
                floatArrayOf(72f, 0f, 0f, -4f, -2f, -6f, -4f, -72f, -135f, -74f, -137f, -135f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(72f, 0f, 0f, -4f, -2f, -6f, -4f, -72f, -135f, -74f, -137f, -135f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(86f, -6f, 0f, -135f, 8f, -137f, 6f, -86f, -140f, -88f, -142f, -140f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(86f, -6f, 0f, -135f, 8f, -137f, 6f, -86f, -140f, -88f, -142f, -140f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(72f, 0f, 0f, -4f, -2f, -6f, -4f, -72f, -135f, -74f, -137f, -135f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.55f), arrayOf("Pastga…", "Itaring!")),
        "plank" to Anim(5000, 0, floatArrayOf(0f, 0.5f, 1f), arrayOf(
                floatArrayOf(80f, 0f, 0f, 0f, 90f, -3f, 88f, -80f, -80f, -81f, -81f, 0f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(80f, 4f, 0.015f, 0f, 90f, -3f, 88f, -80f, -80f, -81f, -81f, 0f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(80f, 0f, 0f, 0f, 90f, -3f, 88f, -80f, -80f, -81f, -81f, 0f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f), arrayOf("Tana to'g'ri chiziqda")),
        "lunge" to Anim(3600, 1, floatArrayOf(0f, 0.12f, 0.5f, 0.62f, 1f), arrayOf(
                floatArrayOf(0f, 0f, 0f, 10f, 6f, -6f, -4f, 20f, 4f, -18f, -22f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 10f, 6f, -6f, -4f, 20f, 4f, -18f, -22f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 8f, 4f, -4f, -2f, 82f, 2f, -20f, -98f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 8f, 4f, -4f, -2f, 82f, 2f, -20f, -98f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 0f, 0f, 10f, 6f, -6f, -4f, 20f, 4f, -18f, -22f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.55f), arrayOf("Pastga…", "Yuqoriga…")),
        "bridge" to Anim(3600, 0, floatArrayOf(0f, 0.12f, 0.45f, 0.62f, 1f), arrayOf(
                floatArrayOf(-90f, 0f, 0f, 90f, 90f, 88f, 88f, 140f, 8f, 136f, 6f, 90f, 0.12f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-90f, 0f, 0f, 90f, 90f, 88f, 88f, 140f, 8f, 136f, 6f, 90f, 0.12f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-112f, -18f, 0f, 70f, 90f, 68f, 88f, 105f, -6f, 101f, -8f, 90f, 0.12f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-112f, -18f, 0f, 70f, 90f, 68f, 88f, 105f, -6f, 101f, -8f, 90f, 0.12f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-90f, 0f, 0f, 90f, 90f, 88f, 88f, 140f, 8f, 136f, 6f, 90f, 0.12f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.55f), arrayOf("Tosni ko'taring…", "Sekin tushiring")),
        "superman" to Anim(3600, 0, floatArrayOf(0f, 0.15f, 0.5f, 0.65f, 1f), arrayOf(
                floatArrayOf(92f, 0f, 0f, 92f, 92f, 90f, 90f, -90f, -90f, -92f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(92f, 0f, 0f, 92f, 92f, 90f, 90f, -90f, -90f, -92f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(74f, -12f, 0f, 112f, 112f, 110f, 110f, -106f, -110f, -108f, -112f, -110f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(74f, -12f, 0f, 112f, 112f, 110f, 110f, -106f, -110f, -108f, -112f, -110f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(92f, 0f, 0f, 92f, 92f, 90f, 90f, -90f, -90f, -92f, -92f, -90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.6f), arrayOf("Qo'l va oyoqni ko'taring", "Sekin tushiring")),
        "knees" to Anim(5000, 0, floatArrayOf(0f, 0.5f, 1f), arrayOf(
                floatArrayOf(-90f, -5f, 0f, 150f, 100f, 146f, 96f, 195f, 95f, 192f, 92f, 180f, 0.05f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-90f, -8f, 0f, 158f, 108f, 154f, 104f, 205f, 105f, 202f, 102f, 180f, 0.05f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-90f, -5f, 0f, 150f, 100f, 146f, 96f, 195f, 95f, 192f, 92f, 180f, 0.05f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f), arrayOf("Tizzalarni ko'krakka torting")),
        "lie_twist" to Anim(7000, 20, floatArrayOf(0f, 0.3f, 0.5f, 0.8f, 1f), arrayOf(
                floatArrayOf(0f, -40f, 0f, -90f, -90f, 90f, 90f, 50f, -15f, 40f, -25f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, -40f, 0f, -90f, -90f, 90f, 90f, 50f, -15f, 40f, -25f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 40f, 0f, -90f, -90f, 90f, 90f, -40f, 25f, -50f, 15f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, 40f, 0f, -90f, -90f, 90f, 90f, -40f, 25f, -50f, 15f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(0f, -40f, 0f, -90f, -90f, 90f, 90f, 50f, -15f, 40f, -25f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.5f), arrayOf("Tizzalar o'ngga, bosh chapga", "Endi teskarisiga")),
        "side" to Anim(6000, 4, floatArrayOf(0f, 0.3f, 0.5f, 0.8f, 1f), arrayOf(
                floatArrayOf(14f, 6f, 0f, 165f, -160f, -10f, -6f, 6f, 2f, -6f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(14f, 6f, 0f, 165f, -160f, -10f, -6f, 6f, 2f, -6f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-14f, -6f, 0f, 10f, 6f, -165f, 160f, 6f, 2f, -6f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(-14f, -6f, 0f, 10f, 6f, -165f, 160f, 6f, 2f, -6f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f),
                floatArrayOf(14f, 6f, 0f, 165f, -160f, -10f, -6f, 6f, 2f, -6f, -2f, 90f, 0f, 0f, 0f, 1f, 1f, -999f)),
            floatArrayOf(0f, 0.5f), arrayOf("Chapga cho'ziling…", "…endi o'ngga")),
    )

    /** Mashq nomidan animatsiyani tanlash. */
    fun forStep(name: String): Anim? {
        val n = name.lowercase()
        val id = when {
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
            "tizzalarni" in n -> "knees"
            "ko'prig" in n -> "bridge"
            "yotib burilish" in n -> "lie_twist"
            "o'tirgan holda" in n -> "seat_twist"
            "bilak" in n -> "wrist"
            "oyoq uchida" in n -> "calf"
            "yarim o'tirib" in n -> "chair_squat"
            "nafas" in n -> "breath"
            "yurish" in n -> "march"
            "squat" in n -> "squat"
            "otjimaniye" in n -> "pushup"
            "planka" in n -> "plank"
            "hamla" in n -> "lunge"
            "supermen" in n -> "superman"
            "cho'zilish" in n -> "side"
            else -> null
        }
        return id?.let { ALL[it] }
    }
}

class PoseView(c: Context) : View(c) {
    var anim: Poses.Anim? = null
        set(v) { field = v; progress = 0f; last = 0L; invalidate() }
    var paused = false
    var onCue: ((String) -> Unit)? = null
    private var progress = 0f
    private var last = 0L
    private var lastCue = ""
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0xFFFFFFFF.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val cur = FloatArray(18)

    // segment uzunliklari (bo'y ≈ 1)
    private val TH = 0.25f; private val SH = 0.25f; private val TO = 0.30f; private val NK = 0.05f; private val HD = 0.075f
    private val UA = 0.17f; private val FA = 0.16f; private val TOE = 0.07f; private val HAND = 0.07f

    private fun ease(t: Float) = (0.5 - 0.5 * cos(Math.PI * t)).toFloat()

    private fun sample(a: Poses.Anim, t: Float) {
        for (i in 0 until a.times.size - 1) {
            val t0 = a.times[i]; val t1 = a.times[i + 1]
            if (t in t0..t1) {
                val u = if (t1 > t0) ease((t - t0) / (t1 - t0)) else 0f
                val k0 = a.keys[i]; val k1 = a.keys[i + 1]
                for (j in cur.indices) cur[j] = k0[j] + (k1[j] - k0[j]) * u
                return
            }
        }
        a.keys.last().copyInto(cur)
    }

    // nuqtalar: x/y massivlarida
    private val xs = FloatArray(24); private val ys = FloatArray(24)
    private fun dx(a: Float) = sin(Math.toRadians(a.toDouble())).toFloat()
    private fun dy(a: Float) = cos(Math.toRadians(a.toDouble())).toFloat()

    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        val a = anim ?: return
        val now = SystemClock.uptimeMillis()
        if (last != 0L && !paused) progress = (progress + (now - last).toFloat() / a.period) % 1f
        last = now
        sample(a, progress)
        val cue = a.cueAt(progress)
        if (cue != lastCue) { lastCue = cue; onCue?.invoke(cue) }

        val front = a.front
        val q = cur
        // ---- skelet (son = 0,0) ----
        val tu = Math.toRadians(q[0].toDouble())
        val tdx = sin(tu).toFloat(); val tdy = (-cos(tu)).toFloat()
        val px = -tdy; val py = tdx
        val shX = tdx * TO + q[13]; val shY = tdy * TO + q[14]
        val ctrlX = shX / 2 + px * q[2]; val ctrlY = shY / 2 + py * q[2]
        val hr = Math.toRadians((q[0] + q[1]).toDouble())
        val hdx = sin(hr).toFloat(); val hdy = (-cos(hr)).toFloat()
        val headX = shX + hdx * (NK + HD); val headY = shY + hdy * (NK + HD)
        val sideX = cos(tu).toFloat(); val sideY = sin(tu).toFloat()
        // 0 hip,1 sh,2 ctrl,3 head; n: 4 so,5 e,6 w,7 hand, 8 ho,9 k,10 f,11 toe; f: 12..19
        xs[0] = 0f; ys[0] = 0f; xs[1] = shX; ys[1] = shY; xs[2] = ctrlX; ys[2] = ctrlY; xs[3] = headX; ys[3] = headY
        for (s in 0..1) {
            val b = 4 + s * 8; val sg = if (s == 0) 1f else -1f
            val sox = if (front) shX + sideX * sg * 0.1f * q[15] else shX
            val soy = if (front) shY + sideY * sg * 0.1f * q[15] else shY
            val hox = if (front) sideX * sg * 0.055f else 0f
            val hoy = if (front) sideY * sg * 0.055f else 0f
            val ua = if (s == 0) q[3] else q[5]; val la = if (s == 0) q[4] else q[6]
            xs[b] = sox; ys[b] = soy
            xs[b + 1] = sox + dx(ua) * UA; ys[b + 1] = soy + dy(ua) * UA
            xs[b + 2] = xs[b + 1] + dx(la) * FA; ys[b + 2] = ys[b + 1] + dy(la) * FA
            val hand = s == 0 && q[17] > -900
            xs[b + 3] = if (hand) xs[b + 2] + dx(q[17]) * HAND else xs[b + 2]
            ys[b + 3] = if (hand) ys[b + 2] + dy(q[17]) * HAND else ys[b + 2]
            val th = if (s == 0) q[7] else q[9]; val sn = if (s == 0) q[8] else q[10]
            xs[b + 4] = hox; ys[b + 4] = hoy
            xs[b + 5] = hox + dx(th) * TH * q[16]; ys[b + 5] = hoy + dy(th) * TH * q[16]
            xs[b + 6] = xs[b + 5] + dx(sn) * SH; ys[b + 6] = ys[b + 5] + dy(sn) * SH
            xs[b + 7] = if (!front) xs[b + 6] + dx(q[11]) * TOE else xs[b + 6]
            ys[b + 7] = if (!front) ys[b + 6] + dy(q[11]) * TOE else ys[b + 6]
        }
        // ---- yerga qo'yish ----
        var maxY = headY + HD
        for (i in 0..19) if (i != 2 && ys[i] > maxY) maxY = ys[i]
        maxY += 0.03f
        val offX = when (a.anchor) { 1 -> -xs[10]; 2 -> -xs[11]; else -> 0f } + q[12]
        for (i in 0..19) { xs[i] += offX; ys[i] -= maxY }

        // ---- chizish ----
        val w = width.toFloat(); val h = height.toFloat()
        val sc = min(w * 0.78f, h * 0.66f)
        val cx = w / 2; val gy = h * 0.88f
        fun X(v: Float) = cx + v * sc
        fun Y(v: Float) = gy + v * sc
        val lw = 0.062f * sc
        fun line(alpha: Int, wd: Float, vararg idx: Int) {
            p.alpha = alpha; p.strokeWidth = wd
            path.reset(); path.moveTo(X(xs[idx[0]]), Y(ys[idx[0]]))
            for (k in 1 until idx.size) path.lineTo(X(xs[idx[k]]), Y(ys[idx[k]]))
            cv.drawPath(path, p)
        }
        fun seg(alpha: Int, wd: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
            p.alpha = alpha; p.strokeWidth = wd; cv.drawLine(X(x1), Y(y1), X(x2), Y(y2), p)
        }
        if (a.ground) { fill.color = 0x46FFFFFF; cv.drawRoundRect(RectF(cx - 0.6f * sc, gy, cx + 0.6f * sc, gy + 0.012f * sc), 4f, 4f, fill) }
        else { fill.color = 0x28FFFFFF; cv.drawRoundRect(RectF(cx - 0.36f * sc, gy - 1.05f * sc, cx + 0.36f * sc, gy + 0.02f * sc), 0.08f * sc, 0.08f * sc, fill) }
        if (a.chair && front) {
            val hy = ys[0] + 0.02f
            seg(110, lw * 0.8f, -0.26f, hy, 0.26f, hy); seg(110, lw * 0.5f, -0.22f, hy, -0.22f, 0f); seg(110, lw * 0.5f, 0.22f, hy, 0.22f, 0f)
        } else if (a.chair) {
            seg(110, lw * 0.7f, -0.52f, -0.25f, -0.17f, -0.25f); seg(110, lw * 0.5f, -0.5f, -0.25f, -0.5f, 0f)
            seg(110, lw * 0.5f, -0.2f, -0.25f, -0.2f, 0f); seg(110, lw * 0.6f, -0.52f, -0.25f, -0.56f, -0.62f)
        }
        val far = if (front) 255 else 130
        line(far, lw, 16, 17, 18, 19)          // uzoqdagi oyoq
        line(far, lw * 0.85f, 12, 13, 14)       // uzoqdagi qo'l
        if (front) { line(255, lw * 1.2f, 12, 4); line(255, lw * 1.2f, 16, 8) }
        // umurtqa (egri chiziq)
        p.alpha = 255; p.strokeWidth = lw * 1.35f
        path.reset(); path.moveTo(X(xs[0]), Y(ys[0])); path.quadTo(X(xs[2]), Y(ys[2]), X(xs[1]), Y(ys[1])); cv.drawPath(path, p)
        line(255, lw * 0.8f, 1, 3)
        fill.color = 0xFFFFFFFF.toInt(); cv.drawCircle(X(xs[3]), Y(ys[3]), HD * sc, fill)
        line(255, lw, 8, 9, 10, 11)
        line(255, lw * 0.85f, 4, 5, 6, 7)

        if (isShown) postInvalidateOnAnimation()
    }
}
