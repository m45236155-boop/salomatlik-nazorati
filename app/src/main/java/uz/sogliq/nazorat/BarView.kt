package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** Yumaloq ustunli diagramma: qiymatlar + pastki yozuvlar. Eng katta ustun to'qroq rangda. */
class BarView(c: Context, private val values: List<Float>, private val labels: List<String>,
              private val shown: List<String>, private val barColor: Int, private val peakColor: Int = barColor) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (resources.displayMetrics.density * 128).toInt())
    }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val n = values.size.coerceAtLeast(1)
        val max = (values.maxOrNull() ?: 1f).coerceAtLeast(0.0001f)
        val peak = values.indices.maxByOrNull { values[it] } ?: -1
        val slot = width.toFloat() / n
        val top = 18 * d
        val bottom = height - 20 * d
        p.textAlign = Paint.Align.CENTER
        for (i in values.indices) {
            val h = ((bottom - top) * (values[i] / max)).coerceAtLeast(4 * d)
            p.color = Ui.LINE
            cv.drawRoundRect(i * slot + slot * 0.16f, top, i * slot + slot * 0.84f, bottom, 8 * d, 8 * d, p)
            p.color = if (i == peak && values[i] > 0f) peakColor else barColor
            cv.drawRoundRect(i * slot + slot * 0.16f, bottom - h, i * slot + slot * 0.84f, bottom, 8 * d, 8 * d, p)
            p.color = Ui.TEXT; p.textSize = 9.5f * d; p.isFakeBoldText = true
            cv.drawText(shown[i], i * slot + slot / 2, (bottom - h - 4 * d).coerceAtLeast(10 * d), p)
            p.color = Ui.MUTED; p.textSize = 10.5f * d; p.isFakeBoldText = false
            cv.drawText(labels[i], i * slot + slot / 2, height - 4 * d, p)
        }
    }
}
