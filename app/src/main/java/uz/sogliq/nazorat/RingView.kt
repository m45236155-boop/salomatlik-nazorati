package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.view.View

/** Qadam maqsadi uchun dumaloq progress halqasi. */
class RingView(c: Context, private val progress: Float, private val big: String, private val small: String,
               private val bigSize: Float = 23f, private val colors: IntArray = intArrayOf(Ui.GREEN, Ui.TEAL, Ui.BLUE, Ui.GREEN),
               private val stroke: Float = 12f) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    override fun onDraw(cv: Canvas) {
        val sw = stroke * d
        val r = RectF(sw / 2, sw / 2, width - sw / 2, height - sw / 2)
        p.style = Paint.Style.STROKE; p.strokeWidth = sw; p.strokeCap = Paint.Cap.ROUND
        p.shader = null; p.color = Color.parseColor("#E8F1EF")
        cv.drawArc(r, 0f, 360f, false, p)
        val sweep = 360f * progress.coerceIn(0f, 1f)
        if (sweep > 0f) {
            val g = SweepGradient(width / 2f, height / 2f, colors, null)
            g.setLocalMatrix(Matrix().apply { setRotate(-90f, width / 2f, height / 2f) })
            p.shader = g
            cv.drawArc(r, -90f, sweep, false, p)
        }
        p.shader = null; p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
        p.color = Ui.TEXT; p.textSize = bigSize * d; p.isFakeBoldText = true
        cv.drawText(big, width / 2f, height / 2f + (if (small.isEmpty()) bigSize * 0.35f else 4f) * d, p)
        p.color = Ui.MUTED; p.textSize = 10 * d; p.isFakeBoldText = false
        if (small.isNotEmpty()) cv.drawText(small, width / 2f, height / 2f + 20 * d, p)
    }
}
