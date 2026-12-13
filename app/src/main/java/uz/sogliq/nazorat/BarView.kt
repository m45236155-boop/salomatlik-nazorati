package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** Oddiy ustunli diagramma: qiymatlar + pastki yozuvlar. */
class BarView(c: Context, private val values: List<Float>, private val labels: List<String>,
              private val shown: List<String>, private val barColor: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (resources.displayMetrics.density * 130).toInt())
    }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val n = values.size.coerceAtLeast(1)
        val max = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val slot = width.toFloat() / n
        val top = 18 * d
        val bottom = height - 18 * d
        p.textAlign = Paint.Align.CENTER
        for (i in values.indices) {
            val h = (bottom - top) * (values[i] / max)
            p.color = barColor
            cv.drawRoundRect(i * slot + slot * 0.2f, bottom - h, i * slot + slot * 0.8f, bottom, 4 * d, 4 * d, p)
            p.color = Color.DKGRAY; p.textSize = 10 * d
            cv.drawText(shown[i], i * slot + slot / 2, bottom - h - 4 * d, p)
            p.color = Color.GRAY; p.textSize = 11 * d
            cv.drawText(labels[i], i * slot + slot / 2, height - 3 * d, p)
        }
    }
}
