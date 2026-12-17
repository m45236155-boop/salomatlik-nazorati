package uz.sogliq.nazorat

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import uz.sogliq.nazorat.Ui.dp
import uz.sogliq.nazorat.Ui.lp
import uz.sogliq.nazorat.Ui.text

/** Taymerli mashg'ulot: har bir mashq sanoq bilan, ovozli signal va tebranish bilan almashadi. */
class WorkoutActivity : Activity() {
    private lateinit var w: Fitness.Workout
    private var idx = 0
    private var left = 0            // joriy mashqda qolgan soniya
    private var paused = false
    private var elapsed = 0
    private val h = Handler(Looper.getMainLooper())
    private var tone: ToneGenerator? = null

    private lateinit var progress: View
    private lateinit var counter: TextView
    private lateinit var bigEmoji: TextView
    private lateinit var title: TextView
    private lateinit var how: TextView
    private lateinit var nextT: TextView
    private lateinit var pauseB: TextView
    private lateinit var stepT: TextView
    private lateinit var bubble: FrameLayout
    private lateinit var pose: PoseView
    private lateinit var cue: TextView

    private val tick = object : Runnable {
        override fun run() {
            if (!paused) {
                left--; elapsed++
                if (w.id == "breath") breathPhase()
                if (left in 1..3) beep(ToneGenerator.TONE_PROP_BEEP, 80)
                if (left <= 0) { next(); return }
                show()
            }
            h.postDelayed(this, 1000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        w = Fitness.byId(intent.getStringExtra("id") ?: "") ?: run { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.TRANSPARENT
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        try { tone = ToneGenerator(AudioManager.STREAM_MUSIC, 70) } catch (e: Exception) { }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(w.colors[0], w.colors[1], Ui.PURPLE_D))
            setPadding(dp(26), dp(48), dp(26), dp(28))
        }
        stepT = text("", 14f, Color.parseColor("#D9FFFFFF")).apply { gravity = Gravity.CENTER }
        root.addView(stepT)
        val bar = FrameLayout(this).apply { background = Ui.rounded(Color.parseColor("#40FFFFFF"), dp(3).toFloat()) }
        progress = View(this).apply { background = Ui.rounded(Color.WHITE, dp(3).toFloat()) }
        bar.addView(progress, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(bar, lp(h = dp(6), t = dp(12)))
        bubble = FrameLayout(this).apply { background = Ui.rounded(Color.parseColor("#22FFFFFF"), dp(30).toFloat()) }
        bigEmoji = text("", 96f).apply { gravity = Gravity.CENTER }
        bubble.addView(bigEmoji, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        pose = PoseView(this)
        bubble.addView(pose, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply { topMargin = dp(34) })
        cue = text("", 13f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; setPadding(dp(12), dp(4), dp(12), dp(5))
            background = Ui.rounded(Color.parseColor("#33000000"), dp(14).toFloat())
        }
        bubble.addView(cue, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(12) })
        pose.onCue = { cue.text = it }
        root.addView(bubble, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(236)).apply { topMargin = dp(20) })
        title = text("", 26f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(20), 0, 0) }
        root.addView(title)
        how = text("", 15.5f, Color.parseColor("#EBFFFFFF")).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0); setLineSpacing(0f, 1.2f) }
        root.addView(how)
        counter = text("", 64f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }
        root.addView(counter)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val ctr = LinearLayout(this)
        fun btn(t: String, primary: Boolean, weight: Float, f: () -> Unit) = text(t, 17f, if (primary) w.colors[1] else Color.WHITE, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(15), 0, dp(15))
            background = Ui.rounded(if (primary) Color.WHITE else Color.parseColor("#2EFFFFFF"), dp(16).toFloat())
            setOnClickListener { f() }
            ctr.addView(this, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply { setMargins(dp(5), 0, dp(5), 0) })
        }
        btn("⏮", false, 1f) { if (idx > 0) { idx--; start() } else start() }
        pauseB = btn("⏸  Pauza", true, 2f) { paused = !paused; pose.paused = paused; show() }
        btn("⏭", false, 1f) { next() }
        root.addView(ctr, lp())
        nextT = text("", 12.5f, Color.parseColor("#CCFFFFFF")).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }
        root.addView(nextT)
        setContentView(root)
        start()
        h.postDelayed(tick, 1000)
    }

    private fun start() {
        left = w.steps[idx].seconds
        val s = w.steps[idx]
        val a = if (s.rest) null else Poses.forStep(s.name)
        pose.anim = a
        pose.visibility = if (a != null) View.VISIBLE else View.GONE
        cue.visibility = if (a != null) View.VISIBLE else View.GONE
        bigEmoji.visibility = if (a != null) View.GONE else View.VISIBLE
        if (a != null) { cue.text = a.cues[0]; pose.paused = paused }
        vibrate(); beep(ToneGenerator.TONE_PROP_ACK, 150)
        show()
    }

    private fun next() {
        if (idx >= w.steps.size - 1) { finishWorkout(); return }
        idx++; start()
        h.removeCallbacks(tick); h.postDelayed(tick, 1000)
    }

    private fun show() {
        val s = w.steps[idx]
        stepT.text = "${w.title} • ${idx + 1} / ${w.steps.size}"
        (progress.layoutParams as FrameLayout.LayoutParams).width =
            ((progress.parent as View).width * (idx + 1f - left / s.seconds.toFloat()) / w.steps.size).toInt().coerceAtLeast(0)
        progress.requestLayout()
        bigEmoji.text = s.emoji
        title.text = s.name
        if (w.id != "breath") how.text = s.how
        counter.text = "%d:%02d".format(left / 60, left % 60)
        pauseB.text = if (paused) "▶  Davom" else "⏸  Pauza"
        nextT.text = w.steps.getOrNull(idx + 1)?.let { "Keyingisi: ${it.name} • ${it.seconds} s" } ?: "Oxirgi mashq"
    }

    /** Nafas mashqi: 4 s olish, 4 s ushlash, 6 s chiqarish — doira kattalashib-kichrayadi. */
    private fun breathPhase() {
        val t = elapsed % 14
        val (txt, scale) = when {
            t < 4 -> "Nafas oling…" to 1f + 0.35f * (t + 1) / 4f
            t < 8 -> "Ushlang…" to 1.35f
            else -> "Sekin chiqaring…" to 1.35f - 0.35f * (t - 7) / 6f
        }
        how.text = txt
        if (pose.anim == null) bubble.animate().scaleX(scale).scaleY(scale).setDuration(900).start()
        if (t == 0 || t == 4 || t == 8) vibrate(40)
    }

    private fun finishWorkout() {
        h.removeCallbacks(tick)
        Fitness.done(this, w, elapsed)
        beep(ToneGenerator.TONE_CDMA_CONFIRM, 400); vibrate(300)
        pose.anim = null; pose.visibility = View.GONE; cue.visibility = View.GONE; bigEmoji.visibility = View.VISIBLE
        bigEmoji.text = "🎉"; title.text = "Barakalla!"
        how.text = "${w.title} bajarildi • ${(elapsed + 30) / 60} daqiqa\n+${if (w.id == "breath") 5 else 10} ⭐  •  seriya: ${Fitness.streak(this)} kun"
        counter.text = ""; nextT.text = ""
        pauseB.text = "Yopish"; pauseB.setOnClickListener { finish() }
    }

    private fun beep(t: Int, ms: Int) { try { tone?.startTone(t, ms) } catch (e: Exception) { } }

    private fun vibrate(ms: Long = 120) {
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) { }
    }

    override fun onDestroy() { h.removeCallbacks(tick); tone?.release(); super.onDestroy() }
}

