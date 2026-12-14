package uz.sogliq.nazorat

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import uz.sogliq.nazorat.Ui.dp
import uz.sogliq.nazorat.Ui.lp
import uz.sogliq.nazorat.Ui.text

/**
 * To'liq ekran eslatma: suv, ko'p o'tirish, kam faollik.
 * Har doim yopish/keyinroq tugmasi bor; foydalanuvchini majburlamaydi.
 */
class ReminderActivity : Activity() {

    private var timer: CountDownTimer? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.TRANSPARENT
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        show(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); show(i) }

    private fun show(i: Intent) {
        timer?.cancel()
        val kind = i.getStringExtra(KIND) ?: WATER
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(NID)
        Store.prefs(this).edit().remove("pending_reminder").apply()
        val p = Store.prefs(this)
        val pr = Health.profile(this)
        val dk = Store.dayKey()
        val tf = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())

        val colors: IntArray
        val emoji: String; val title: String; val body: String; val pct: Int
        when (kind) {
            SIT -> {
                val min = i.getIntExtra("idle", 0)
                colors = intArrayOf(Ui.ORANGE, Ui.ORANGE2, Ui.AMBER)
                emoji = "🪑"; title = "Ko'p o'tirib qoldingiz!"
                body = "$min daqiqadan beri harakatsizsiz. JSST uzoq o'tirishni bo'lib turishni tavsiya qiladi: 1–3 daqiqa turing, cho'ziling."
                pct = -1
            }
            ACTIVE -> {
                val act = p.getInt("active_$dk", 0); val goal = Health.activeGoal(pr)
                colors = intArrayOf(Ui.GREEN, Ui.TEAL, Ui.BLUE)
                emoji = "🚶"; title = "Bugun faollik kam"
                body = "Faol daqiqalar: $act / $goal. 10 daqiqa tez yurish ham hisobga kiradi — hozir bir aylanib keling."
                pct = (act * 100 / goal.coerceAtLeast(1)).coerceAtMost(100)
            }
            else -> {
                val drunk = Health.water(this); val goal = Health.waterGlasses(pr)
                val last = p.getLong("water_last", 0L)
                colors = intArrayOf(Ui.MAP_BLUE, Ui.BLUE, Ui.TEAL)
                emoji = "💧"; title = if (drunk == 0) "Bugun hali suv ichmadingiz!" else "Suv ichish vaqti!"
                body = "Bugun $drunk / $goal stakan." + if (last > 0 && Store.dayStart(last) == Store.dayStart(System.currentTimeMillis()))
                    "\nOxirgi marta ${tf.format(java.util.Date(last))} da ichgansiz." else ""
                pct = (drunk * 100 / goal.coerceAtLeast(1)).coerceAtMost(100)
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.gradient(colors).apply { orientation = android.graphics.drawable.GradientDrawable.Orientation.TL_BR }
            setPadding(dp(28), dp(56), dp(28), dp(30))
        }
        root.addView(text("${tf.format(java.util.Date())}${if (Schedule.atWork(this)) " • Ish vaqti" else ""}", 14f, Color.parseColor("#D9FFFFFF")))
        root.addView(text(emoji, 84f).apply { gravity = Gravity.CENTER; setPadding(0, dp(24), 0, 0) })
        root.addView(text(title, 27f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) })
        root.addView(text(body, 16f, Color.parseColor("#EBFFFFFF")).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0); setLineSpacing(0f, 1.2f) })
        val big = text(if (pct >= 0) "$pct%" else "", 34f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
        if (pct >= 0) {
            val ring = FrameLayout(this)
            ring.addView(RingView(this, pct / 100f, "", "", 1f, intArrayOf(Color.WHITE, Color.WHITE, Color.WHITE, Color.WHITE), 12f).apply { alpha = 0.95f })
            ring.addView(big, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            root.addView(ring, LinearLayout.LayoutParams(dp(150), dp(150)).apply { topMargin = dp(24) })
        } else root.addView(big.apply { textSize = 64f }, lp(t = dp(20)))
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        fun button(t: String, primary: Boolean, onClick: () -> Unit) = text(t, 16f, if (primary) colors[0] else Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(if (primary) Color.WHITE else Color.parseColor("#2EFFFFFF"), dp(16).toFloat())
            setPadding(dp(14), dp(15), dp(14), dp(15))
            setOnClickListener { onClick() }
        }

        when (kind) {
            WATER -> {
                root.addView(button("✓  Ichdim (+1 stakan)", true) { Health.addWater(this, 1); finish() }, lp())
                root.addView(button("10 daqiqadan keyin eslat", false) { snooze(this, WATER, 10); finish() }, lp(t = dp(10)))
            }
            else -> {
                val ex = Guide.forProfession(pr?.profession ?: 10).exercises.let { it[(System.currentTimeMillis() / 60_000 % it.size).toInt()] }
                root.addView(button(if (kind == SIT) "▶  1 daqiqalik mashq: ${ex.name}" else "▶  Hozir yuraman", true) {
                    moved(this)
                    if (kind == SIT) exercise(big, body, ex) else finish()
                }, lp())
                root.addView(button(if (kind == SIT) "Turdim, rahmat" else "30 daqiqadan keyin eslat", false) {
                    if (kind == SIT) moved(this) else snooze(this, ACTIVE, 30)
                    finish()
                }, lp(t = dp(10)))
            }
        }
        root.addView(text("Eslatmalarni Salomatlik → \"Ish jadvali\" bo'limida sozlash mumkin", 11.5f, Color.parseColor("#BFFFFFFF")).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(14), 0, 0)
        })
        setContentView(root)
    }

    private fun exercise(big: TextView, body: String, ex: Guide.Exercise) {
        val secs = ex.seconds.coerceAtMost(60)
        timer?.cancel()
        timer = object : CountDownTimer(secs * 1000L, 1000L) {
            override fun onTick(ms: Long) { big.textSize = 64f; big.text = "${(ms + 999) / 1000}" }
            override fun onFinish() { big.textSize = 34f; big.text = "Barakalla! ✅"; big.postDelayed({ if (!isFinishing) finish() }, 1500) }
        }.start()
        Toast.makeText(this, ex.how, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() { timer?.cancel(); super.onDestroy() }

    companion object {
        const val KIND = "kind"
        const val WATER = "water"; const val SIT = "sit"; const val ACTIVE = "active"
        const val NID = 7

        fun snooze(c: Context, kind: String, min: Int) =
            Store.prefs(c).edit().putLong("snooze_$kind", System.currentTimeMillis() + min * 60_000L).apply()

        fun snoozed(c: Context, kind: String) = Store.prefs(c).getLong("snooze_$kind", 0L) > System.currentTimeMillis()

        /** Foydalanuvchi harakat qildi: o'tirish hisoblagichi qaytadan boshlanadi. */
        fun moved(c: Context) = Store.prefs(c).edit().putLong("moved_at", System.currentTimeMillis()).apply()
    }
}

private typealias Toast = android.widget.Toast
