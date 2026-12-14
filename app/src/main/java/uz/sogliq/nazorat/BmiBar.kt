package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** TVI shkalasi (15–35) va ko'rsatkich. */
class BmiBar(c: Context, private val bmi: Float) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private val lo = 15f; private val hi = 35f
    private fun x(v: Float) = (v.coerceIn(lo, hi) - lo) / (hi - lo) * width

    override fun onDraw(cv: Canvas) {
        val h = 8 * d; val top = 6 * d
        val segs = listOf(lo to 18.5f to Ui.BLUE, 18.5f to 25f to Ui.GREEN, 25f to 30f to Ui.AMBER, 30f to hi to Ui.RED)
        segs.forEachIndexed { i, (r, col) ->
            p.color = col
            val rect = RectF(x(r.first) + if (i > 0) 1.5f * d else 0f, top, x(r.second), top + h)
            cv.drawRoundRect(rect, h / 2, h / 2, p)
        }
        val mx = x(bmi)
        p.color = Ui.TEXT
        cv.drawRoundRect(RectF(mx - 2 * d, 0f, mx + 2 * d, top * 2 + h), 2 * d, 2 * d, p)
        p.color = Ui.MUTED; p.textSize = 10 * d; p.textAlign = Paint.Align.CENTER
        for (v in listOf(18.5f, 25f, 30f)) cv.drawText(if (v == 18.5f) "18,5" else v.toInt().toString(), x(v), top * 2 + h + 12 * d, p)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (38 * d).toInt())
}

/** Vazn tarixi uchun oddiy chiziqli grafik. */
class LineView(c: Context, private val values: List<Float>) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    override fun onDraw(cv: Canvas) {
        if (values.size < 2) return
        val mn = values.min() - 0.5f; val mx = values.max() + 0.5f
        val pad = 6 * d
        fun px(i: Int) = pad + i * (width - 2 * pad) / (values.size - 1)
        fun py(v: Float) = pad + (1 - (v - mn) / (mx - mn)) * (height - 2 * pad)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = Ui.TEAL; p.strokeCap = Paint.Cap.ROUND
        val path = android.graphics.Path()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(px(i), py(v)) else path.lineTo(px(i), py(v)) }
        cv.drawPath(path, p)
        p.style = Paint.Style.FILL
        cv.drawCircle(px(values.size - 1), py(values.last()), 4 * d, p)
    }
}

/**
 * Vazn dinamikasi grafigi: vaqt bo'yicha nuqtalar, me'yoriy oraliq (yashil yo'lak) va maqsad (uzuq chiziq).
 */
class WeightChart(c: Context, private val pts: List<Pair<Long, Float>>, private val from: Long, private val to: Long,
                  private val normal: Pair<Float, Float>?, private val goal: Float?) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private val mf = java.text.SimpleDateFormat("d MMM", java.util.Locale("uz"))

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (190 * d).toInt())

    override fun onDraw(cv: Canvas) {
        val left = 34 * d; val right = width - 8 * d; val top = 10 * d; val bottom = height - 22 * d
        val vals = pts.map { it.second } + listOfNotNull(goal)
        if (vals.isEmpty()) return
        var mn = vals.min() - 1.5f; var mx = vals.max() + 1.5f
        if (mx - mn < 4f) { val m = (mx + mn) / 2; mn = m - 2f; mx = m + 2f }
        fun x(t: Long) = left + (t - from).toFloat() / (to - from).coerceAtLeast(1) * (right - left)
        fun y(v: Float) = top + (1 - (v - mn) / (mx - mn)) * (bottom - top)

        // me'yor yo'lagi
        normal?.let { (lo, hi) ->
            val a = y(hi.coerceIn(mn, mx)); val b = y(lo.coerceIn(mn, mx))
            if (b > a) { p.style = Paint.Style.FILL; p.color = Ui.TINT_GREEN; cv.drawRect(left, a, right, b, p) }
        }
        // o'q yozuvlari
        p.style = Paint.Style.FILL; p.color = Ui.MUTED; p.textSize = 10 * d; p.textAlign = Paint.Align.RIGHT
        for (k in 0..3) { val v = mn + (mx - mn) * k / 3; cv.drawText("%.0f".format(v), left - 5 * d, y(v) + 3 * d, p) }
        p.textAlign = Paint.Align.CENTER
        for (k in 0..3) { val t = from + (to - from) * k / 3; cv.drawText(mf.format(java.util.Date(t)), (x(t)).coerceIn(left + 18 * d, right - 18 * d), height - 6 * d, p) }
        // maqsad
        goal?.let {
            p.color = Ui.AMBER; p.strokeWidth = 1.5f * d; p.style = Paint.Style.STROKE
            p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
            cv.drawLine(left, y(it), right, y(it), p); p.pathEffect = null
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.RIGHT; p.color = Color.parseColor("#C98A12")
            cv.drawText("maqsad ${"%.1f".format(it)}", right, y(it) - 4 * d, p)
        }
        if (pts.isEmpty()) return
        // chiziq
        p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.color = Ui.PURPLE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        val path = android.graphics.Path()
        pts.forEachIndexed { i, (t, v) -> if (i == 0) path.moveTo(x(t), y(v)) else path.lineTo(x(t), y(v)) }
        cv.drawPath(path, p)
        p.style = Paint.Style.FILL
        pts.forEachIndexed { i, (t, v) ->
            val up = i > 0 && v > pts[i - 1].second
            p.color = if (i == pts.size - 1) Ui.PURPLE_D else if (up) Ui.RED else Ui.PURPLE
            cv.drawCircle(x(t), y(v), (if (i == pts.size - 1) 5f else 3f) * d, p)
        }
    }
}
