package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Mashqni ko'rsatuvchi animatsion odam: kiyimli gavda, yuz (qaysi tomonga qaragani ko'rinadi), stul/gilamcha.
 *  - to'q sariq strelka — harakat yo'nalishi;
 *  - qizil dog' — shu mashqda ishlaydigan joy.
 * [frame] berilsa, harakatsiz bitta holat chiziladi (ro'yxat va "1 → 2" rasmlari uchun).
 */
class PoseView(c: Context) : View(c) {
    var anim: Poses.Anim? = null
        set(v) { field = v; progress = 0f; last = 0L; lastCue = ""; fitW = 0; invalidate() }
    var paused = false
        set(v) { field = v; last = 0L; invalidate() }
    /** Kalit kadr raqami; -1 = jonli animatsiya. */
    var frame = -1
        set(v) { field = v; invalidate() }
    /** Strelka va ishlaydigan joy belgisi (kichik rasmlarda o'chiriladi). */
    var hints = true
    var onCue: ((String) -> Unit)? = null
    var progress = 0f
        private set
    /** Taymer bilan bir vaqtda yurishi kerak bo'lgan mashqlar (nafas) uchun. */
    fun seek(p: Float) { progress = ((p % 1f) + 1f) % 1f; last = 0L; invalidate() }

    private var last = 0L
    private var lastCue = ""
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val cur = FloatArray(Poses.COUNT)
    private val xs = FloatArray(N); private val ys = FloatArray(N)
    private val tx = FloatArray(N); private val ty = FloatArray(N)      // strelka hisobi uchun alohida

    // ekranga o'tkazish
    private var sc = 1f; private var ox = 0f; private var oy = 0f
    private var fitW = 0; private var fitH = 0
    private fun X(v: Float) = ox + v * sc
    private fun Y(v: Float) = oy + v * sc

    // ---------------- skelet ----------------

    private fun sx(a: Float) = sin(Math.toRadians(a.toDouble())).toFloat()
    private fun cy(a: Float) = cos(Math.toRadians(a.toDouble())).toFloat()

    private fun sample(a: Poses.Anim, t: Float, out: FloatArray) {
        for (i in 0 until a.times.size - 1) {
            val t0 = a.times[i]; val t1 = a.times[i + 1]
            if (t in t0..t1) {
                val u = if (t1 > t0) (0.5 - 0.5 * cos(Math.PI * (t - t0) / (t1 - t0))).toFloat() else 0f
                val k0 = a.keys[i]; val k1 = a.keys[i + 1]
                for (j in out.indices) out[j] = k0[j] + (k1[j] - k0[j]) * u
                return
            }
        }
        a.keys.last().copyInto(out)
    }

    /** Burchaklardan bo'g'in nuqtalarini hisoblaydi. Yer sathi y = 0. */
    private fun solve(a: Poses.Anim, q: FloatArray, x: FloatArray, y: FloatArray, pin: Boolean = true) {
        val dX = sx(q[Poses.TORSO]); val dY = -cy(q[Poses.TORSO])           // gavda yo'nalishi (son → yelka)
        val fX = -dY; val fY = dX                                           // odam qaragan tomon (yonboshdan)
        x[0] = 0f; y[0] = 0f
        x[1] = dX * TO; y[1] = dY * TO
        x[2] = x[1] / 2 + fX * q[Poses.BEND] * 1f; y[2] = y[1] / 2 + fY * q[Poses.BEND]
        val ha = q[Poses.TORSO] + q[Poses.HEAD]
        x[3] = x[1] + sx(ha) * (NK + HD); y[3] = y[1] - cy(ha) * (NK + HD)
        val eyes = a.zones.contains(Poses.Zone.EYES)
        for (s in 0..1) {
            val b = 4 + s * 8; val sg = if (s == 0) 1f else -1f
            x[b] = x[1] + (if (a.front) fX * sg * SHW * q[Poses.SW] else 0f) + (if (eyes) 0f else q[Poses.SHX])
            y[b] = y[1] + (if (a.front) fY * sg * SHW * q[Poses.SW] else 0f) + 0.012f + q[Poses.SHY]
            val u = q[if (s == 0) Poses.AU else Poses.BU]; val l = q[if (s == 0) Poses.AL else Poses.BL]
            x[b + 1] = x[b] + sx(u) * UA; y[b + 1] = y[b] + cy(u) * UA
            x[b + 2] = x[b + 1] + sx(l) * FA; y[b + 2] = y[b + 1] + cy(l) * FA
            if (s == 0 && q[Poses.HAND] > -900f) {                      // bilak mashqi: kaft kattaroq ko'rsatiladi
                x[b + 3] = x[b + 2] + sx(q[Poses.HAND]) * 0.068f; y[b + 3] = y[b + 2] + cy(q[Poses.HAND]) * 0.068f
            } else hand(x, y, b, l)
            val th = q[if (s == 0) Poses.T else Poses.FT]; val sn = q[if (s == 0) Poses.S else Poses.FS]
            x[b + 4] = if (a.front) fX * sg * HPW else 0f; y[b + 4] = if (a.front) fY * sg * HPW else 0f
            x[b + 5] = x[b + 4] + sx(th) * TH * q[Poses.TS]; y[b + 5] = y[b + 4] + cy(th) * TH * q[Poses.TS]
            x[b + 6] = x[b + 5] + sx(sn) * SH; y[b + 6] = y[b + 5] + cy(sn) * SH
            val ft = q[Poses.FOOT]
            x[b + 7] = x[b + 6] + if (a.front) sg * 0.022f else sx(ft) * TOE
            y[b + 7] = y[b + 6] + if (a.front) (if (a.top) 0.01f else 0.012f) else cy(ft) * TOE
        }
        // hamla: orqadagi oyoq uchida turadi
        if (a.pins and Poses.PIN_FAR_LEG != 0) { x[19] = x[18] + sx(25f) * TOE; y[19] = y[18] + cy(25f) * TOE }

        // yerga qo'yish
        val fixed = a.pins and (Poses.PIN_ARMS or Poses.PIN_LEGS or Poses.PIN_FAR_LEG) != 0
        val g = if (a.top) y[0] + 0.54f
            else if (fixed && a.anchor != Poses.HIP) y[a.anchor] + RAD[a.anchor]
            else if (fixed) y[0] + RAD[0]
            else { var m = -9f; for (i in 0 until N) if (i != 2 && y[i] + RAD[i] > m) m = y[i] + RAD[i]; m }
        val shift = x[a.anchor]
        for (i in 0 until N) { x[i] -= shift; y[i] -= g }
        if (!pin) return

        // mahkamlangan qo'l-oyoqlar
        if (fixed) {
            val k = pinTargets(a)
            for (s in 0..1) {
                val b = 4 + s * 8
                if (a.pins and Poses.PIN_ARMS != 0) {
                    reach(x, y, b, b + 1, b + 2, k[s * 4], -0.026f, UA, FA, a.elbow)
                    x[b + 3] = x[b + 2] + HAND_L; y[b + 3] = -0.02f
                }
                if (a.pins and Poses.PIN_LEGS != 0 || (s == 1 && a.pins and Poses.PIN_FAR_LEG != 0)) {
                    val lunge = a.pins and Poses.PIN_FAR_LEG != 0
                    reach(x, y, b + 4, b + 5, b + 6, k[s * 4 + 2], if (lunge) -0.09f else -RAD[10], TH, SH, a.knee)
                    x[b + 7] = x[b + 6] + (if (lunge) 0.03f else TOE); y[b + 7] = -RAD[11]
                }
            }
        }
        if (a.pins and Poses.HANDS_KNEE != 0) for (s in 0..1) {
            val b = 4 + s * 8
            reach(x, y, b, b + 1, b + 2, x[b + 5] + 0.035f, y[b + 5] - 0.005f, UA, FA, a.elbow); hand(x, y, b, 60f)
        }
        if (a.pins and Poses.HANDS_HIP != 0) for (s in 0..1) {
            val b = 4 + s * 8
            reach(x, y, b, b + 1, b + 2, x[0] - 0.055f, y[0] - 0.05f, UA, FA, a.elbow); hand(x, y, b, 60f)
        }
        if (a.pins and Poses.FAR_TO_HAND != 0) {
            x[12] += 0.045f                                                 // uzoq yelka biroz oldinda ko'rinadi
            reach(x, y, 12, 13, 14, x[7], y[7], UA, FA, -1f); hand(x, y, 12, 178f)
        }
    }

    private fun hand(x: FloatArray, y: FloatArray, b: Int, ang: Float) { x[b + 3] = x[b + 2] + sx(ang) * HAND_L; y[b + 3] = y[b + 2] + cy(ang) * HAND_L }

    private var pinFor: Poses.Anim? = null
    private val pinT = FloatArray(8)
    private fun pinTargets(a: Poses.Anim): FloatArray {
        if (pinFor === a) return pinT
        val x = FloatArray(N); val y = FloatArray(N)
        solve(a, a.keys[a.pinKey], x, y, pin = false)
        for (s in 0..1) { val b = 4 + s * 8; pinT[s * 4] = x[b + 2]; pinT[s * 4 + 1] = y[b + 2]; pinT[s * 4 + 2] = x[b + 6]; pinT[s * 4 + 3] = y[b + 6] }
        pinFor = a
        return pinT
    }

    /** Ikki bo'g'inli qo'l/oyoq uchini (px, py) nuqtaga yetkazadi; [side] — tirsak yoki tizza qaysi tomonga bukiladi. */
    private fun reach(x: FloatArray, y: FloatArray, r: Int, m: Int, e: Int, px: Float, py: Float, l1: Float, l2: Float, side: Float) {
        val dx = px - x[r]; val dy = py - y[r]
        val d = hypot(dx, dy).coerceIn(abs(l1 - l2) + 0.01f, l1 + l2 - 0.0005f)
        val base = atan2(dy, dx)
        val k = acos(((l1 * l1 + d * d - l2 * l2) / (2 * l1 * d)).coerceIn(-1f, 1f)) * side
        x[m] = x[r] + cos(base - k) * l1; y[m] = y[r] + sin(base - k) * l1
        x[e] = x[r] + cos(base) * d; y[e] = y[r] + sin(base) * d
    }

    /** Harakatning hamma holati sig'adigan masshtab. */
    private fun fit(a: Poses.Anim) {
        if (fitW == width && fitH == height) return
        fitW = width; fitH = height
        val w = width.toFloat(); val h = height.toFloat()
        a.zoom?.let { z ->
            sc = min(h / z[2], w / (z[2] * 0.95f)); ox = w / 2 - z[0] * sc; oy = h / 2 - z[1] * sc
            return
        }
        var x0 = 9f; var x1 = -9f; var y0 = 9f; var y1 = 0.03f
        val q = FloatArray(Poses.COUNT)
        for (i in 0..24) {
            sample(a, i / 24f, q); solve(a, q, tx, ty)
            for (j in 0 until N) if (j != 2) { x0 = min(x0, tx[j] - RAD[j]); x1 = max(x1, tx[j] + RAD[j]); y0 = min(y0, ty[j] - RAD[j]); if (a.top) y1 = max(y1, ty[j] + RAD[j]) }
        }
        if (a.chair && !a.front) x0 = min(x0, -0.46f)
        if (a.traces.isNotEmpty()) { x0 -= 0.06f; x1 += 0.06f; y0 -= 0.05f }
        val pad = 0.04f
        sc = min(w / (x1 - x0 + 2 * pad), h / (y1 - y0 + 2 * pad))
        ox = w / 2 - (x0 + x1) / 2 * sc
        oy = if (a.top) h / 2 - (y0 + y1) / 2 * sc else h - (h - (y1 - y0) * sc) / 2 - y1 * sc
    }

    // ---------------- chizish yordamchilari ----------------

    private fun dot(cv: Canvas, x: Float, y: Float, r: Float, col: Int) { fill.color = col; cv.drawCircle(X(x), Y(y), r * sc, fill) }

    /** Uchlari har xil qalinlikdagi yumaloq bo'lak (qo'l, oyoq). */
    private fun limb(cv: Canvas, x1: Float, y1: Float, r1: Float, x2: Float, y2: Float, r2: Float, col: Int) {
        dot(cv, x1, y1, r1, col); dot(cv, x2, y2, r2, col)
        val dx = x2 - x1; val dy = y2 - y1; val d = hypot(dx, dy)
        if (d < 0.001f) return
        val nx = -dy / d; val ny = dx / d
        path.reset()
        path.moveTo(X(x1 + nx * r1), Y(y1 + ny * r1)); path.lineTo(X(x2 + nx * r2), Y(y2 + ny * r2))
        path.lineTo(X(x2 - nx * r2), Y(y2 - ny * r2)); path.lineTo(X(x1 - nx * r1), Y(y1 - ny * r1)); path.close()
        cv.drawPath(path, fill)
    }

    private fun limb(cv: Canvas, i: Int, r1: Float, j: Int, r2: Float, col: Int) = limb(cv, xs[i], ys[i], r1, xs[j], ys[j], r2, col)

    private fun shade(c: Int, k: Float) = Color.rgb((Color.red(c) * k).toInt(), (Color.green(c) * k).toInt(), (Color.blue(c) * k).toInt())

    private fun leg(cv: Canvas, b: Int, k: Float, front: Boolean) {
        val pants = shade(PANTS, k); val shoe = shade(SHOE, k); val skin = shade(SKIN, k)
        limb(cv, b + 5, 0.036f, b + 6, 0.025f, pants)
        dot(cv, xs[b + 6], ys[b + 6], 0.024f, skin)
        if (front) {
            fill.color = shoe
            cv.drawOval(RectF(X(xs[b + 7]) - 0.036f * sc, Y(ys[b + 7]) - 0.022f * sc, X(xs[b + 7]) + 0.036f * sc, Y(ys[b + 7]) + 0.022f * sc), fill)
        } else {
            // tovon biroz orqada: oyoq kiyimi shakli yo'nalishni ko'rsatadi
            val hx = xs[b + 6] - (xs[b + 7] - xs[b + 6]) * 0.22f; val hy = ys[b + 6] - (ys[b + 7] - ys[b + 6]) * 0.22f
            limb(cv, hx, hy, 0.027f, xs[b + 7], ys[b + 7], 0.021f, shoe)
        }
        limb(cv, b + 4, 0.054f, b + 5, 0.037f, pants)
    }

    private fun arm(cv: Canvas, b: Int, k: Float) {
        val skin = shade(SKIN, k); val shirt = shade(SHIRT, k * 0.94f)
        limb(cv, b + 1, 0.0235f, b + 2, 0.018f, skin)
        limb(cv, b + 2, 0.019f, b + 3, 0.0175f, skin)
        limb(cv, b, 0.032f, b + 1, 0.0245f, skin)
        val mx = xs[b] + (xs[b + 1] - xs[b]) * 0.62f; val my = ys[b] + (ys[b + 1] - ys[b]) * 0.62f
        limb(cv, xs[b], ys[b], 0.037f, mx, my, 0.032f, shirt)
    }

    private fun torsoSide(cv: Canvas) {
        dot(cv, xs[0], ys[0], 0.06f, PANTS)
        var px = xs[0]; var py = ys[0]; var pr = 0.056f
        for (i in 1..14) {
            val t = i / 14f
            val x = (1 - t) * (1 - t) * xs[0] + 2 * t * (1 - t) * xs[2] + t * t * xs[1]
            val y = (1 - t) * (1 - t) * ys[0] + 2 * t * (1 - t) * ys[2] + t * t * ys[1]
            val r = if (t < 0.7f) 0.056f + 0.014f * (t / 0.7f) else 0.070f - 0.018f * ((t - 0.7f) / 0.3f)
            limb(cv, px, py, pr, x, y, r, if (i <= 2) PANTS else SHIRT)
            px = x; py = y; pr = r
        }
    }

    private fun torsoFront(cv: Canvas) {
        val r = 0.032f
        // chanoq
        limb(cv, 8, 0.05f, 16, 0.05f, PANTS)
        // ko'ylak: yelkadan belga torayadi
        val wx1 = xs[16] + (xs[12] - xs[16]) * 0.12f; val wy1 = ys[16] + (ys[12] - ys[16]) * 0.12f
        val wx2 = xs[8] + (xs[4] - xs[8]) * 0.12f; val wy2 = ys[8] + (ys[4] - ys[8]) * 0.12f
        path.reset()
        path.moveTo(X(xs[12]), Y(ys[12])); path.lineTo(X(xs[1]), Y(min(ys[1], (ys[4] + ys[12]) / 2) - 0.004f)); path.lineTo(X(xs[4]), Y(ys[4]))
        path.lineTo(X(wx2), Y(wy2)); path.lineTo(X(wx1), Y(wy1)); path.close()
        fill.color = SHIRT; cv.drawPath(path, fill)
        stroke.color = SHIRT; stroke.strokeWidth = 2 * r * sc; stroke.pathEffect = null; cv.drawPath(path, stroke)
    }

    private fun head(cv: Canvas, a: Poses.Anim, turn: Float, near: Float, closed: Boolean) {
        // bosh yo'nalishi (bo'yin → tepa) va yuz tomoni
        val d = hypot(xs[3] - xs[1], ys[3] - ys[1]).coerceAtLeast(0.001f)
        val ux = (xs[3] - xs[1]) / d; val uy = (ys[3] - ys[1]) / d
        val rx = -uy; val ry = ux
        limb(cv, xs[1], ys[1], 0.030f, xs[3], ys[3], 0.028f, shade(SKIN, 0.9f))
        val hx = xs[3]; val hy = ys[3]
        fun at(r: Float, u: Float): Pair<Float, Float> = (hx + rx * r + ux * u) to (hy + ry * r + uy * u)
        fun d(r: Float, u: Float, rad: Float, col: Int) { val (x, y) = at(r, u); dot(cv, x, y, rad, col) }
        if (a.front) {
            d(-0.066f + turn * 0.02f, -0.008f, 0.014f, shade(SKIN, 0.92f)); d(0.066f + turn * 0.02f, -0.008f, 0.014f, shade(SKIN, 0.92f))
            d(0f, 0.012f, HD, HAIR); d(turn * 0.014f, -0.010f, HD * 0.86f, SKIN)
            val e = turn * 0.028f
            if (a.zones.contains(Poses.Zone.EYES)) {
                // katta ko'zlar: qorachiq uzoqqa (to'g'ri) yoki yaqinga (burunga) qaraydi
                for (s in intArrayOf(-1, 1)) {
                    val r = s * 0.028f
                    val (x, y) = at(r, 0f)
                    fill.color = Color.WHITE; cv.drawOval(RectF(X(x) - 0.021f * sc, Y(y) - 0.015f * sc, X(x) + 0.021f * sc, Y(y) + 0.015f * sc), fill)
                    d(r - s * 0.010f * near, 0.002f - 0.006f * near, 0.0095f, EYE)
                }
                line(cv, listOf(at(-0.045f, 0.024f), at(-0.014f, 0.027f)), HAIR, 0.007f)
                line(cv, listOf(at(0.045f, 0.024f), at(0.014f, 0.027f)), HAIR, 0.007f)
            } else {
                for (s in intArrayOf(-1, 1)) d(s * 0.025f + e, 0.0f, 0.0075f, EYE)
            }
            line(cv, listOf(at(-0.016f + e, -0.036f), at(e, -0.042f), at(0.016f + e, -0.036f)), shade(SKIN, 0.62f), 0.007f)
        } else {
            d(-0.012f, 0.012f, HD, HAIR)
            d(0.076f, -0.014f, 0.012f, SKIN)                                // burun
            d(0.010f, -0.010f, HD * 0.86f, SKIN)
            d(-0.022f, -0.012f, 0.014f, shade(SKIN, 0.85f))                 // quloq
            if (closed) line(cv, listOf(at(0.040f, 0.0f), at(0.056f, 0.0f)), EYE, 0.007f) else d(0.047f, 0.002f, 0.0085f, EYE)
            line(cv, listOf(at(0.040f, -0.034f), at(0.050f, -0.040f), at(0.062f, -0.039f)), shade(SKIN, 0.62f), 0.007f)
        }
    }

    private fun line(cv: Canvas, pts: List<Pair<Float, Float>>, col: Int, w: Float) {
        stroke.color = col; stroke.strokeWidth = w * sc; stroke.pathEffect = null
        path.reset()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(X(x), Y(y)) else path.lineTo(X(x), Y(y)) }
        cv.drawPath(path, stroke)
    }

    private fun chairSide(cv: Canvas) {
        val top = -0.225f + 0.02f
        limb(cv, -0.36f, top, 0.014f, -0.38f, -0.018f, 0.012f, CHAIR_D); limb(cv, -0.13f, top, 0.014f, -0.11f, -0.018f, 0.012f, CHAIR_D)
        limb(cv, -0.37f, top, 0.016f, -0.42f, -0.56f, 0.014f, CHAIR)
        limb(cv, -0.38f, top, 0.02f, -0.11f, top, 0.02f, CHAIR)
    }

    private fun chairFront(cv: Canvas) {
        val y = ys[0] + 0.05f
        limb(cv, -0.13f, y, 0.014f, -0.13f, y - 0.36f, 0.014f, CHAIR_D); limb(cv, 0.13f, y, 0.014f, 0.13f, y - 0.36f, 0.014f, CHAIR_D)
        limb(cv, -0.13f, y - 0.34f, 0.022f, 0.13f, y - 0.34f, 0.022f, CHAIR)
        limb(cv, -0.15f, y, 0.014f, -0.17f, -0.018f, 0.012f, CHAIR_D); limb(cv, 0.15f, y, 0.014f, 0.17f, -0.018f, 0.012f, CHAIR_D)
        limb(cv, -0.16f, y, 0.022f, 0.16f, y, 0.022f, CHAIR)
    }

    /** Ishlaydigan mushaklar ustidagi qizil dog'. */
    private fun zones(cv: Canvas, a: Poses.Anim, pulse: Float) {
        val col = Color.argb((125 + 90 * pulse).toInt(), 0xF0, 0x3E, 0x3E)
        val dX = (xs[1] - xs[0]) / TO; val dY = (ys[1] - ys[0]) / TO
        val fX = -dY; val fY = dX
        fun p(along: Float, side: Float) = (xs[0] + dX * TO * along + fX * side + (xs[2] - (xs[0] + xs[1]) / 2) * along * (1 - along) * 2) to
            (ys[0] + dY * TO * along + fY * side + (ys[2] - (ys[0] + ys[1]) / 2) * along * (1 - along) * 2)
        fun band(p1: Pair<Float, Float>, p2: Pair<Float, Float>, r: Float) {
            stroke.color = col; stroke.strokeWidth = 2 * r * sc; stroke.pathEffect = null
            cv.drawLine(X(p1.first), Y(p1.second), X(p2.first), Y(p2.second), stroke)
        }
        fun j(i: Int, k: Int, t: Float) = (xs[i] + (xs[k] - xs[i]) * t) to (ys[i] + (ys[k] - ys[i]) * t)
        val sides = if (a.front) intArrayOf(4, 12) else intArrayOf(4)
        for (z in a.zones) when (z) {
            Poses.Zone.NECK -> band((xs[1] + (xs[3] - xs[1]) * 0.05f) to (ys[1] + (ys[3] - ys[1]) * 0.05f), (xs[1] + (xs[3] - xs[1]) * 0.35f) to (ys[1] + (ys[3] - ys[1]) * 0.35f), 0.03f)
            Poses.Zone.SHOULDER -> for (b in sides) band(j(b, b + 1, 0f), j(b, b + 1, 0.15f), 0.034f)
            Poses.Zone.CHEST -> if (a.front) band(p(0.72f, -0.045f), p(0.72f, 0.045f), 0.034f) else band(p(0.62f, 0.026f), p(0.8f, 0.022f), 0.034f)
            Poses.Zone.BACK -> {
                stroke.color = col; stroke.strokeWidth = 0.05f * sc; stroke.pathEffect = null
                path.reset(); val s0 = p(0.12f, -0.032f); path.moveTo(X(s0.first), Y(s0.second))
                for (i in 1..8) { val s = p(0.12f + 0.62f * i / 8, -0.034f); path.lineTo(X(s.first), Y(s.second)) }
                cv.drawPath(path, stroke)
            }
            Poses.Zone.CORE -> if (a.front) { band(p(0.2f, -0.055f), p(0.5f, -0.06f), 0.025f); band(p(0.2f, 0.055f), p(0.5f, 0.06f), 0.025f) }
                else band(p(0.15f, 0.028f), p(0.52f, 0.032f), 0.027f)
            Poses.Zone.GLUTE -> band(p(-0.02f, -0.022f), p(0.04f, -0.024f), 0.036f)
            Poses.Zone.THIGH -> for (b in (if (a.anchor == Poses.FAR_ANKLE) intArrayOf(12) else sides)) band(j(b + 4, b + 5, 0.2f), j(b + 4, b + 5, 0.82f), 0.028f)
            Poses.Zone.HAMS -> {
                val lx = (xs[9] - xs[8]) / TH; val ly = (ys[9] - ys[8]) / TH
                val s1 = j(8, 9, 0.15f); val s2 = j(8, 9, 0.85f)
                band((s1.first - ly * 0.02f) to (s1.second + lx * 0.02f), (s2.first - ly * 0.014f) to (s2.second + lx * 0.014f), 0.026f)
            }
            Poses.Zone.CALF -> { val ly = (ys[10] - ys[9]) / SH; val lx = (xs[10] - xs[9]) / SH
                val s1 = j(9, 10, 0.15f); val s2 = j(9, 10, 0.6f)
                band((s1.first - ly * 0.012f) to (s1.second + lx * 0.012f), (s2.first - ly * 0.01f) to (s2.second + lx * 0.01f), 0.022f) }
            Poses.Zone.ARM -> for (b in sides) band(j(b, b + 1, 0.3f), j(b, b + 1, 0.85f), 0.02f)
            Poses.Zone.WRIST -> band(j(5, 6, 0.55f), j(6, 7, 0.3f), 0.018f)
            Poses.Zone.EYES -> {}
        }
    }

    private val tq = FloatArray(Poses.COUNT)

    /** Harakat strelkasi: hozirgi bosqichda bo'g'in qayerdan qayerga borishini ko'rsatadi. */
    private fun arrows(cv: Canvas, a: Poses.Anim, t: Float) {
        val i = (0 until a.times.size - 1).firstOrNull { t in a.times[it]..a.times[it + 1] } ?: return
        if (a.keys[i] === a.keys[i + 1] || a.keys[i].contentEquals(a.keys[i + 1])) return
        val t0 = a.times[i]; val t1 = a.times[i + 1]
        val u = (t - t0) / (t1 - t0)
        val alpha = (255 * min(1f, min(u / 0.12f, (1f - u) / 0.12f))).toInt().coerceIn(0, 255)
        for (tr in a.traces) {
            val n = 12
            val pts = Array(n + 1) { FloatArray(2) }
            for (k in 0..n) {
                sample(a, t0 + (t1 - t0) * k / n, tq); solve(a, tq, tx, ty)
                pts[k][0] = X(tx[tr.joint] + tr.ox); pts[k][1] = Y(ty[tr.joint] + tr.oy)
            }
            var len = 0f
            for (k in 1..n) len += hypot(pts[k][0] - pts[k - 1][0], pts[k][1] - pts[k - 1][1])
            val w = 0.02f * min(sc, height / 0.85f)
            if (len < w * 2.2f) continue
            stroke.color = ARROW; stroke.alpha = alpha; stroke.strokeWidth = w; stroke.pathEffect = null
            path.reset(); path.moveTo(pts[0][0], pts[0][1]); for (k in 1 until n) path.lineTo(pts[k][0], pts[k][1])
            cv.drawPath(path, stroke)
            // uchi
            val ang = atan2(pts[n][1] - pts[n - 2][1], pts[n][0] - pts[n - 2][0])
            val hl = w * 2.3f
            path.reset()
            path.moveTo(pts[n][0] + cos(ang) * hl * 0.9f, pts[n][1] + sin(ang) * hl * 0.9f)
            path.lineTo(pts[n][0] + cos(ang + 2.3f) * hl, pts[n][1] + sin(ang + 2.3f) * hl)
            path.lineTo(pts[n][0] + cos(ang - 2.3f) * hl, pts[n][1] + sin(ang - 2.3f) * hl)
            path.close(); fill.color = ARROW; fill.alpha = alpha; cv.drawPath(path, fill); fill.alpha = 255; stroke.alpha = 255
        }
    }

    // ---------------- kadr ----------------

    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        val a = anim ?: return
        if (width == 0 || height == 0) return
        val live = frame < 0
        if (live) {
            val now = SystemClock.uptimeMillis()
            if (last != 0L && !paused) progress = (progress + (now - last).toFloat() / a.period) % 1f
            last = now
            sample(a, progress, cur)
            val cue = a.cueAt(progress)
            if (cue != lastCue) { lastCue = cue; onCue?.invoke(cue) }
        } else a.keys[frame.coerceIn(a.keys.indices)].copyInto(cur)
        fit(a)
        solve(a, cur, xs, ys)

        val save = cv.save(); cv.clipRect(0, 0, width, height)
        // yer
        if (a.top) {
            fill.color = MAT; cv.drawRoundRect(RectF(X(-0.30f), Y(ys[3] - 0.16f), X(0.30f), Y(0.05f)), 0.05f * sc, 0.05f * sc, fill)
        } else if (a.mat) {
            var x0 = 9f; var x1 = -9f
            for (i in 0 until N) { x0 = min(x0, xs[i]); x1 = max(x1, xs[i]) }
            fill.color = MAT; cv.drawRoundRect(RectF(min(X(x0 - 0.12f), width * 0.03f), Y(0f), max(X(x1 + 0.12f), width * 0.97f), Y(0.028f)), 0.014f * sc, 0.014f * sc, fill)
        } else if (a.zoom == null) {
            fill.color = FLOOR
            val fx = if (a.front) 0f else (xs[10] + xs[18]) / 2 + 0.02f
            cv.drawOval(RectF(X(fx - 0.24f), Y(-0.006f), X(fx + 0.24f), Y(0.03f)), fill)
        }
        val turn = cur[Poses.TURN]
        val near = cur[Poses.SHX]
        val closed = a.holds && a.zones.isEmpty()
        if (a.front) {
            if (a.chair) chairFront(cv)
            if (a.top) { arm(cv, 12, 1f); arm(cv, 4, 1f) }
            leg(cv, 12, 0.93f, true); leg(cv, 4, 1f, true)
            torsoFront(cv)
            val armsUp = ys[6] < ys[3] || ys[14] < ys[3]
            if (!a.top && armsUp) { arm(cv, 12, 1f); arm(cv, 4, 1f) }
            head(cv, a, turn, if (a.zones.contains(Poses.Zone.EYES)) near else 0f, closed)
            if (!a.top && !armsUp) { arm(cv, 12, 1f); arm(cv, 4, 1f) }
        } else {
            leg(cv, 12, 0.72f, false); arm(cv, 12, 0.74f)
            if (a.chair) chairSide(cv)
            val handsFront = a.pins and Poses.HANDS_KNEE != 0
            if (handsFront) leg(cv, 4, 1f, false)
            head(cv, a, 0f, 0f, closed)
            torsoSide(cv)
            if (!handsFront) leg(cv, 4, 1f, false)
            arm(cv, 4, 1f)
        }
        if (a.zones.contains(Poses.Zone.EYES)) {
            // qaraladigan narsa: uzoqda kichik, yaqinda katta
            val r = 0.010f + 0.020f * near
            val y = ys[3] - 0.125f + near * 0.205f
            dot(cv, 0f, y, r * 1.5f, Color.argb(70, 0xFF, 0x8A, 0x1F)); dot(cv, 0f, y, r, ARROW)
        }
        if (hints) {
            val pulse = if (live) (0.5f + 0.5f * sin(SystemClock.uptimeMillis() / 380.0)).toFloat() else 0.6f
            zones(cv, a, pulse)
            if (live) arrows(cv, a, progress)
        }
        cv.restoreToCount(save)
        if (live && !paused && isShown) postInvalidateOnAnimation()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        last = 0L
        if (isVisible) invalidate()
    }

    companion object {
        private const val N = 20
        // uzunliklar (bo'y ≈ 1)
        private const val TH = 0.25f; private const val SH = 0.25f; private const val TO = 0.30f; private const val NK = 0.045f; private const val HD = 0.078f
        private const val UA = 0.16f; private const val FA = 0.15f; private const val TOE = 0.075f; private const val HAND_L = 0.045f
        private const val SHW = 0.088f; private const val HPW = 0.05f
        /** Bo'g'inlar qalinligi: tana yerga "botib" ketmasligi uchun. */
        private val RAD = floatArrayOf(0.058f, 0.055f, 0f, 0.08f,
            0.034f, 0.026f, 0.02f, 0.018f, 0.054f, 0.036f, 0.027f, 0.021f,
            0.034f, 0.026f, 0.02f, 0.018f, 0.054f, 0.036f, 0.027f, 0.021f)

        private val SKIN = Color.parseColor("#F1BE97"); private val HAIR = Color.parseColor("#3B2B26"); private val EYE = Color.parseColor("#2B2326")
        private val SHIRT = Color.parseColor("#17B39B"); private val PANTS = Color.parseColor("#35508F"); private val SHOE = Color.parseColor("#1D2A44")
        private val CHAIR = Color.parseColor("#C08A57"); private val CHAIR_D = Color.parseColor("#9A6B40")
        private val MAT = Color.parseColor("#C9BDF3"); private val FLOOR = Color.parseColor("#D8E2E0")
        val ARROW = Color.parseColor("#FF7A1A")
    }
}
