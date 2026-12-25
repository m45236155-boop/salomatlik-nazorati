package uz.sogliq.nazorat

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import uz.sogliq.nazorat.Ui.dp
import uz.sogliq.nazorat.Ui.lp
import uz.sogliq.nazorat.Ui.text

/**
 * Mashg'ulot: avval hamma mashqlar rasmi bilan ro'yxat, keyin har bir mashq oldidan 5 soniya tayyorgarlik,
 * so'ng animatsion odam, sanoq, ovoz va tebranish. Kasb mashqlari va eslatmadagi mashq ham shu oynada ochiladi.
 */
class WorkoutActivity : Activity() {
    private enum class St { INTRO, PREP, RUN, DONE }

    private lateinit var w: Fitness.Workout
    private var st = St.INTRO
    private var idx = 0
    private var left = 0            // joriy bosqichda qolgan soniya
    private var paused = false
    private var elapsed = 0         // faqat mashq bajarilgan vaqt
    private var single = false      // bitta mashq: natijaga yozilmaydi
    private val h = Handler(Looper.getMainLooper())
    private var nextAt = 0L
    private var tone: ToneGenerator? = null

    private lateinit var progress: View
    private lateinit var counter: TextView
    private lateinit var title: TextView
    private lateinit var how: TextView
    private lateinit var nextT: TextView
    private lateinit var pauseB: TextView
    private lateinit var stepT: TextView
    private lateinit var pose: PoseView
    private lateinit var bigEmoji: TextView
    private lateinit var cue: TextView
    private lateinit var muscle: TextView
    private lateinit var phases: LinearLayout
    private lateinit var controls: LinearLayout
    private var phaseViews: List<View> = emptyList()

    private val tick = object : Runnable {
        override fun run() {
            if (paused || st == St.DONE || st == St.INTRO) return
            left--
            if (st == St.RUN) elapsed++
            if (left in 1..3) beep(ToneGenerator.TONE_PROP_BEEP, 80)
            if (left <= 0) { if (st == St.PREP) run2() else next() } else { show(); if (w.id == "breath") breathBuzz() }
            schedule()
        }
    }

    private fun schedule() {
        h.removeCallbacks(tick)
        if (paused || st == St.DONE || st == St.INTRO) return
        val now = SystemClock.uptimeMillis()
        nextAt = if (nextAt in (now - 500)..now) nextAt + 1000 else now + 1000
        h.postAtTime(tick, nextAt)
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        w = load() ?: run { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        try { tone = ToneGenerator(AudioManager.STREAM_MUSIC, 70) } catch (e: Exception) { }
        if (b != null) { idx = b.getInt("idx").coerceIn(w.steps.indices); elapsed = b.getInt("elapsed") }
        if (single || b?.getBoolean("run") == true) begin() else intro()
    }

    override fun onSaveInstanceState(o: Bundle) {
        super.onSaveInstanceState(o)
        o.putInt("idx", idx); o.putInt("elapsed", elapsed); o.putBoolean("run", st == St.RUN || st == St.PREP)
    }

    private fun load(): Fitness.Workout? {
        val id = intent.getStringExtra("id") ?: ""
        if (id != "job") return Fitness.byId(id)
        val all = Fitness.forJob(this)
        val only = intent.getIntExtra("only", -1)
        if (only !in all.steps.indices) return all
        single = true
        return Fitness.Workout("job", all.emoji, all.steps[only].name, all.sub, all.colors, listOf(all.steps[only]))
    }

    private fun bg() = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(w.colors[0], w.colors[1], Ui.PURPLE_D))
    private fun statusTop(): Int { val id = resources.getIdentifier("status_bar_height", "dimen", "android"); return if (id > 0) resources.getDimensionPixelSize(id) else dp(24) }

    private fun button(t: String, primary: Boolean, f: () -> Unit) = text(t, 17f, if (primary) Ui.TEXT else Color.WHITE, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(8), dp(15), dp(8), dp(15)); isClickable = true
        background = Ui.press(if (primary) Color.WHITE else Color.parseColor("#40FFFFFF"), dp(16).toFloat())
        setOnClickListener { f() }
    }

    private fun iconButton(t: String, desc: String, f: () -> Unit) = text(t, 18f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER; contentDescription = desc; isClickable = true
        background = Ui.press(Color.parseColor("#33FFFFFF"), dp(22).toFloat()); setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    }

    // ---------------- 1. Tanishuv: mashqlar ro'yxati ----------------
    private fun intro() {
        st = St.INTRO
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = Ui.gradient(w.colors); setPadding(dp(20), statusTop() + dp(10), dp(20), dp(18))
        }
        head.addView(iconButton("✕", "Yopish") { finish() })
        head.addView(text(w.title, 25f, Color.WHITE, true).apply { setPadding(0, dp(10), 0, dp(2)) })
        head.addView(text("${w.minutes} daqiqa  •  ${if (w.id == "breath") "nafas 4-4-6" else "${w.poses} ta mashq"}  •  ${w.sub}", 14f, Color.WHITE))
        root.addView(head)

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        list.addView(text("Mashqni oldindan ko'rish uchun ustiga bosing", 13f, Ui.MUTED).apply { setPadding(dp(4), 0, 0, dp(8)) })
        var n = 0
        w.steps.forEach { s ->
            if (s.rest) { list.addView(text("Dam olish • ${s.seconds} soniya", 12.5f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(1), 0, dp(9)) }); return@forEach }
            n++
            list.addView(stepRow(this, "$n. ${s.name}", s.how, s.seconds, Poses.forStep(s.name), s.emoji) { preview(this, s.name, s.how) }, lp(b = dp(8)))
        }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE); setPadding(dp(16), dp(12), dp(16), dp(14)); elevation = dp(8).toFloat()
            addView(text("▶  Boshlash", 18f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(15), 0, dp(15)); isClickable = true
                background = Ui.gradient(intArrayOf(Ui.GREEN, Ui.TEAL), dp(16).toFloat()); setOnClickListener { begin() }
            })
        })
        setContentView(root)
    }

    // ---------------- 2. Bajarish ----------------
    private fun begin() {
        val tall = resources.configuration.screenHeightDp >= 660
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = bg()
            setPadding(dp(18), statusTop() + dp(6), dp(18), dp(16))
        }
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(iconButton("✕", "Mashg'ulotni to'xtatish") { askExit() })
            stepT = text("", 14.5f, Color.WHITE, true).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            addView(stepT, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val snd = iconButton(if (soundOn()) "🔊" else "🔇", "Ovoz") { }
            snd.setOnClickListener { Store.prefs(this@WorkoutActivity).edit().putBoolean("fit_sound", !soundOn()).apply(); snd.text = if (soundOn()) "🔊" else "🔇" }
            addView(snd)
        }, lp())
        val bar = FrameLayout(this).apply { background = Ui.rounded(Color.parseColor("#4DFFFFFF"), dp(3).toFloat()) }
        progress = View(this).apply { background = Ui.rounded(Color.WHITE, dp(3).toFloat()) }
        bar.addView(progress, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(bar, lp(h = dp(6), t = dp(8)))

        // oq oyna: odam, ko'rsatma, "1 → 2" holatlar
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.rounded(Color.WHITE, dp(26).toFloat()); setPadding(dp(12), dp(12), dp(12), dp(10))
        }
        cue = text("", 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8)); background = Ui.rounded(Ui.TEXT, dp(18).toFloat())
        }
        panel.addView(cue, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val stage = FrameLayout(this)
        pose = PoseView(this)
        pose.onCue = { t -> if (st == St.RUN) cue.text = t; markPhase() }
        stage.addView(pose, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        bigEmoji = text("", 88f).apply { gravity = Gravity.CENTER }
        stage.addView(bigEmoji, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        panel.addView(stage, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(6) })
        muscle = text("", 13f, Ui.TEXT).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }
        panel.addView(muscle)
        phases = LinearLayout(this).apply { gravity = Gravity.CENTER; visibility = if (tall) View.VISIBLE else View.GONE }
        panel.addView(phases, lp(t = dp(6)))
        root.addView(panel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(12) })

        title = text("", 23f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0); maxLines = 2 }
        root.addView(title)
        how = text("", 15f, Color.WHITE).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0); setLineSpacing(0f, 1.12f); maxLines = 4; ellipsize = TextUtils.TruncateAt.END }
        root.addView(how)
        counter = text("", if (tall) 54f else 40f, Color.WHITE, true).apply { gravity = Gravity.CENTER; includeFontPadding = false; setPadding(0, dp(8), 0, dp(8)) }
        root.addView(counter)

        controls = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        controls.addView(button("⏮", false) { prev() }.apply { contentDescription = "Oldingi mashq" }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        pauseB = button("", true) { togglePause() }
        controls.addView(pauseB, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2.2f).apply { leftMargin = dp(10); rightMargin = dp(10) })
        controls.addView(button("⏭", false) { next(); schedule() }.apply { contentDescription = "Keyingi mashq" }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(controls, lp())
        nextT = text("", 13.5f, Color.WHITE).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        root.addView(nextT)
        setContentView(root)
        prep(); schedule()
    }

    /** Mashq oldidan 5 soniya: qanday turish kerakligini ko'rib, joylashib olish uchun. */
    private fun prep() {
        val s = w.steps[idx]
        // dam olishda keyingi mashq ko'rsatib turiladi, undan keyin alohida tayyorgarlik shart emas
        if (s.rest || (idx > 0 && w.steps[idx - 1].rest)) { run2(); return }
        st = St.PREP; left = PREP
        figure(s); cue.text = "Tayyorlaning"; vibrate(); show()
    }

    private fun run2() {
        st = St.RUN
        val s = w.steps[idx]
        left = s.seconds
        val shown = if (s.rest) w.steps.getOrNull(idx + 1) else s
        figure(shown ?: s)
        cue.text = if (s.rest) "Dam oling 😮‍💨" else pose.anim?.cueAt(0f) ?: "Boshladik"
        cue.background = Ui.rounded(if (s.rest) Ui.PURPLE_D else Ui.GREEN, dp(18).toFloat())
        vibrate(); beep(ToneGenerator.TONE_PROP_ACK, 150); show()
    }

    private fun figure(s: Fitness.Step) {
        val a = Poses.forStep(s.name)
        pose.anim = a; pose.paused = paused
        pose.visibility = if (a != null) View.VISIBLE else View.GONE
        bigEmoji.visibility = if (a != null) View.GONE else View.VISIBLE; bigEmoji.text = s.emoji
        if (st == St.PREP) cue.background = Ui.rounded(Ui.ORANGE, dp(18).toFloat())
        muscle.visibility = if (a != null) View.VISIBLE else View.GONE
        muscle.text = a?.let { if (it.zones.isEmpty()) it.muscles.replaceFirstChar { c -> c.uppercase() } else "🔴 Ishlaydigan joy: ${it.muscles}" } ?: ""
        phases.removeAllViews(); phaseViews = emptyList()
        if (a == null || a.holds) return
        fun one(n: Int, frame: Int, label: String) = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(5), dp(8), dp(5))
            addView(PoseView(context).apply { hints = false; anim = a; this.frame = frame }, LinearLayout.LayoutParams(dp(54), dp(54)))
            addView(text("$n. $label", 12.5f, Ui.TEXT, true).apply { setPadding(dp(6), 0, 0, 0); maxLines = 3 }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val p1 = one(1, 0, a.from); val p2 = one(2, a.peak, a.to)
        phases.addView(p1, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        phases.addView(text("→", 18f, PoseView.ARROW, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(24), LinearLayout.LayoutParams.WRAP_CONTENT))
        phases.addView(p2, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        phaseViews = listOf(p1, p2); markPhase()
    }

    /** Hozir qaysi holatga o'tilayotganini kichik rasmda belgilab turadi. */
    private fun markPhase() {
        val a = pose.anim ?: return
        if (phaseViews.size != 2) return
        val second = pose.progress < a.times[(a.peak + 1).coerceAtMost(a.times.size - 1)]
        phaseViews.forEachIndexed { i, v -> v.background = Ui.rounded(if ((i == 1) == second) Color.parseColor("#FFF0E3") else Ui.BG, dp(14).toFloat()) }
    }

    private fun prev() { if (idx > 0) { idx--; if (w.steps[idx].rest && idx > 0) idx-- }; prep(); schedule() }

    private fun next() {
        if (st == St.PREP) { run2(); return }
        if (idx >= w.steps.size - 1) { finishWorkout(); return }
        idx++; prep()
    }

    private fun togglePause() { paused = !paused; pose.paused = paused; show(); nextAt = 0L; schedule() }

    private fun show() {
        val s = w.steps[idx]
        val prep = st == St.PREP
        val total = w.steps.count { !it.rest }
        val num = w.steps.take(idx + 1).count { !it.rest }.coerceAtLeast(1)
        stepT.text = if (single) w.title else "${w.title}  •  $num / $total"
        val done = idx + if (prep) 0f else 1f - left / s.seconds.toFloat()
        bar(done / w.steps.size)
        val nx = w.steps.getOrNull(idx + 1)
        title.text = if (s.rest && nx != null) "Keyingisi: ${nx.name}" else s.name
        how.text = if (s.rest && nx != null) nx.how else s.how
        counter.text = when {
            prep -> "$left"
            w.id == "breath" -> { val t = (s.seconds - left) % 14; "${if (t < 4) 4 - t else if (t < 8) 8 - t else 14 - t}" }
            else -> "%d:%02d".format(left / 60, left % 60)
        }
        pauseB.text = if (paused) "▶  Davom etish" else "⏸  Pauza"
        nextT.text = when {
            prep -> "Joylashib oling — hozir boshlaymiz"
            w.id == "breath" -> "Yana %d:%02d".format(left / 60, left % 60)
            s.rest -> "Suv ichib, nafasni rostlang"
            nx == null -> if (single) "" else "Oxirgi mashq"
            nx.rest -> "Keyin: ${nx.seconds} soniya dam olish"
            else -> "Keyingisi: ${nx.name}"
        }
    }

    private fun bar(f: Float) {
        val track = progress.parent as View
        progress.layoutParams.width = (track.width * f.coerceIn(0f, 1f)).toInt(); progress.requestLayout()
        if (track.width == 0) track.post { if (track.width > 0) { progress.layoutParams.width = (track.width * f.coerceIn(0f, 1f)).toInt(); progress.requestLayout() } }
    }

    /** Nafas bosqichi almashganda yengil tebranish: ko'z yumilgan holda ham bajarsa bo'ladi. */
    private fun breathBuzz() { val t = (w.steps[idx].seconds - left) % 14; if (st == St.RUN && (t == 0 || t == 4 || t == 8)) vibrate(40) }

    // ---------------- 3. Yakun ----------------
    private fun finishWorkout() {
        h.removeCallbacks(tick)
        st = St.DONE
        val ok = !single && Fitness.counts(w, elapsed)
        if (ok) Fitness.done(this, w, elapsed)
        ReminderActivity.moved(this)
        beep(ToneGenerator.TONE_CDMA_CONFIRM, 400); vibrate(300)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = bg(); setPadding(dp(28), dp(48), dp(28), dp(28)) }
        root.addView(text(if (single || ok) "🎉" else "👌", 88f).apply { gravity = Gravity.CENTER })
        root.addView(text(if (single || ok) "Barakalla!" else "Mashg'ulot tugadi", 30f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(8)) })
        root.addView(text(when {
            single -> "Mashq bajarildi. Tanangiz rahmat aytadi!"
            ok -> "${w.title} bajarildi • ${((elapsed + 30) / 60).coerceAtLeast(1)} daqiqa\n+${if (w.id == "breath") 5 else 10} ⭐" +
                Fitness.streak(this).let { if (it > 0) "  •  $it kunlik seriya 🔥" else "" }
            else -> "Mashqlarning ko'pi o'tkazib yuborildi, shuning uchun yulduz berilmadi. Keyingi safar kamida yarmini bajaring."
        }, 16.5f, Color.WHITE).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f); setPadding(0, 0, 0, dp(28)) })
        root.addView(button("Yopish", true) { finish() }, lp())
        root.addView(button("↻  Yana bir marta", false) { idx = 0; elapsed = 0; paused = false; begin() }, lp(t = dp(10)))
        setContentView(root)
    }

    private fun askExit() {
        if (single || elapsed < 5) { finish(); return }
        val was = paused
        if (!paused) togglePause()
        AlertDialog.Builder(this).setTitle("Mashg'ulot to'xtatilsinmi?").setMessage("Tugatmasangiz, bu mashg'ulot hisobga olinmaydi.")
            .setPositiveButton("Davom etish") { _, _ -> if (!was && paused) togglePause() }
            .setNegativeButton("To'xtatish") { _, _ -> finish() }.show()
    }

    @Deprecated("eski API")
    override fun onBackPressed() { if (st == St.RUN || st == St.PREP) askExit() else @Suppress("DEPRECATION") super.onBackPressed() }

    /** Qo'ng'iroq keldi yoki ilova yopildi: vaqt behuda ketmasin. */
    override fun onPause() { super.onPause(); if ((st == St.RUN || st == St.PREP) && !paused) togglePause() }

    private fun soundOn() = Store.prefs(this).getBoolean("fit_sound", true)
    private fun beep(t: Int, ms: Int) { if (soundOn()) try { tone?.startTone(t, ms) } catch (e: Exception) { } }

    private fun vibrate(ms: Long = 120) {
        try { (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (e: Exception) { }
    }

    override fun onDestroy() { h.removeCallbacks(tick); tone?.release(); super.onDestroy() }

    companion object {
        private const val PREP = 5

        /** Mashq qatori: chapda odam rasmi, o'ngda nomi va tushuntirishi. */
        fun stepRow(c: Context, name: String, how: String, seconds: Int, a: Poses.Anim?, emoji: String, onClick: () -> Unit): View = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; background = Ui.press(Color.WHITE, c.dp(18).toFloat()); setPadding(c.dp(10), c.dp(10), c.dp(12), c.dp(10))
            val tile = FrameLayout(c).apply { background = Ui.rounded(Ui.BG, c.dp(14).toFloat()) }
            if (a != null) tile.addView(PoseView(c).apply { hints = false; anim = a; frame = if (a.holds) 0 else a.peak }, FrameLayout.LayoutParams(c.dp(68), c.dp(68), Gravity.CENTER))
            else tile.addView(c.text(emoji, 32f).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(tile, LinearLayout.LayoutParams(c.dp(78), c.dp(78)))
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; setPadding(c.dp(12), 0, 0, 0)
                addView(c.text(name, 15.5f, Ui.TEXT, true))
                addView(c.text(how, 13f, Ui.MUTED).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END; setPadding(0, c.dp(2), 0, c.dp(4)) })
                addView(c.text("⏱ $seconds soniya", 12.5f, Ui.GREEN_D, true))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            setOnClickListener { onClick() }
        }

        /** Mashqni boshlamasdan ko'rib olish. */
        fun preview(c: Activity, name: String, how: String) {
            val a = Poses.forStep(name)
            val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(20), c.dp(8), c.dp(20), 0) }
            if (a != null) {
                val q = c.text(a.cueAt(0f), 14.5f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = Ui.rounded(Ui.GREEN, c.dp(16).toFloat()); setPadding(c.dp(12), c.dp(6), c.dp(12), c.dp(6)) }
                box.addView(q, lp())
                box.addView(PoseView(c).apply { anim = a; onCue = { t -> q.text = t } }, lp(h = c.dp(220), t = c.dp(6)))
                if (a.zones.isNotEmpty()) box.addView(c.text("🔴 Ishlaydigan joy: ${a.muscles}", 13f, Ui.TEXT).apply { gravity = Gravity.CENTER; setPadding(0, c.dp(6), 0, 0) })
            }
            box.addView(c.text(how, 15f, Ui.TEXT).apply { setPadding(0, c.dp(10), 0, 0); setLineSpacing(0f, 1.15f) })
            AlertDialog.Builder(c).setTitle(name).setView(ScrollView(c).apply { addView(box) }).setPositiveButton("Tushunarli", null).show()
        }

        fun openJob(c: Context, only: Int = -1) = c.startActivity(Intent(c, WorkoutActivity::class.java).putExtra("id", "job").putExtra("only", only).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
