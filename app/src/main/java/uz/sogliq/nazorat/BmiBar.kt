package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Canvas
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
