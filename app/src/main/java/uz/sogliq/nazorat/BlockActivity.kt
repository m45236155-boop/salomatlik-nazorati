package uz.sogliq.nazorat

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import uz.sogliq.nazorat.Ui.dp
import uz.sogliq.nazorat.Ui.lp
import uz.sogliq.nazorat.Ui.primaryButton
import uz.sogliq.nazorat.Ui.text

class BlockActivity : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); show() }

    /** Ekran ochiq turganda boshqa ilova to'silsa, yozuvlar yangi ilovaga almashadi. */
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); intent = i; show() }

    private fun show() {
        val pkg = intent.getStringExtra("pkg") ?: ""
        val p = Store.prefs(this)
        val label = try { packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString() } catch (e: Exception) { pkg }
        val rule = Guard.rule(this, pkg)          // ota-ona qo'ygan limit ham hisobga olinadi

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.gradient(intArrayOf(Color.parseColor("#0D1B1E"), Color.parseColor("#123A36"), Color.parseColor("#0F4D5E")))
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        col.addView(FrameLayout(this).apply {
            background = Ui.rounded(Color.parseColor("#2216B8A0"), dp(48).toFloat())
            addView(ImageView(context).apply {
                try { setImageDrawable(packageManager.getApplicationIcon(pkg)) } catch (e: Exception) {
                    setImageResource(R.drawable.ic_shield); imageTintList = ColorStateList.valueOf(Ui.TEAL)
                }
            }, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(96), dp(96)))
        val mode = intent.getStringExtra("mode") ?: "app"
        val child = Guard.child(this)
        val (title, sub) = when {
            mode == "test" -> "Sinov: to'siq ekrani ishlayapti ✅" to "Limit tugaganda shu ekran chiqadi. \"Bosh ekranga\" ni bosing."
            mode == "protect" -> "Himoyalangan sozlama" to "Ilovani o'chirish yoki himoyani bekor qilish uchun ota-ona PIN kodi kerak."
            mode == "all" -> "Telefon ota-ona tomonidan bloklangan" to "Hozir faqat qo'ng'iroq qilish mumkin. Ota-onangiz blokni ochganda telefon yana ishlaydi."
            rule == -2 -> "$label ota-ona tomonidan bloklangan" to "Bu ilovani ochish uchun ota-onangizdan so'rang."
            rule == -1 -> "$label ish vaqtida yopiq" to "Ish vaqtida bu ilova yopiladi" + (Schedule.today(this)?.let { " (bugun ${it.text()})" } ?: " (Du–Ju, 8:00–19:00)") + ". Ishingizga qayting 💪"
            else -> "$label uchun bugungi limit tugadi" to "Limit: $rule daqiqa. Ko'zlaringizga dam bering, biroz yuring 🚶"
        }
        col.addView(text(title, 23f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(22), 0, 0) })
        col.addView(text(sub, 15f, Color.parseColor("#B5CFCA")).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(32)); setLineSpacing(0f, 1.2f)
        })
        col.addView(primaryButton("Bosh ekranga") { goHome() }, lp(b = dp(12)))
        if (mode == "all") col.addView(primaryButton("📞  Qo'ng'iroq qilish", intArrayOf(Color.parseColor("#2B86DE"), Ui.TEAL)) {
            try { startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
        }, lp(b = dp(12)))

        fun ghost(t: String, f: () -> Unit) = col.addView(text(t, 15f, Color.parseColor("#B5CFCA"), true).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(Color.parseColor("#1AFFFFFF"), dp(16).toFloat())
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setOnClickListener { f() }
        }, lp(b = dp(10)))

        val today = Store.dayKey()
        if (child && Guard.hasPin(this)) {
            ghost("🔑  Ota-ona PIN kodi bilan ochish") { pinDialog(pkg, mode) }
        } else if (!child && mode == "app" && !p.getBoolean("strict", false) && !p.getBoolean("snoozed_${pkg}_$today", false)) {
            // limitni chetlab o'tishning oldini olish: kuniga bir marta
            ghost("15 daqiqa ruxsat (bugun 1 marta)") {
                p.edit().putLong("snooze_$pkg", System.currentTimeMillis() + 15 * 60_000L).putBoolean("snoozed_${pkg}_$today", true).apply()
                finish()
            }
        }
        setContentView(col)
    }

    private fun pinDialog(pkg: String, mode: String) {
        val f = android.widget.EditText(this).apply {
            hint = "PIN"; textSize = 20f; gravity = Gravity.CENTER
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        val opts = arrayOf("15 daqiqa", "1 soat", "Bugun oxirigacha")
        android.app.AlertDialog.Builder(this).setTitle("Ota-ona PIN kodi")
            .setView(FrameLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(f) })
            .setPositiveButton("Ochish") { _, _ ->
                if (!Guard.checkPin(this, f.text.toString())) {
                    android.widget.Toast.makeText(this, Guard.pinError(this), android.widget.Toast.LENGTH_SHORT).show(); return@setPositiveButton
                }
                android.app.AlertDialog.Builder(this).setTitle("Qancha vaqtga?").setItems(opts) { _, w ->
                    val min = when (w) { 0 -> 15; 1 -> 60; else -> ((Store.dayStart(System.currentTimeMillis()) + 86_400_000L - System.currentTimeMillis()) / 60_000).toInt() }
                    if (mode == "app") Store.prefs(this).edit().putLong("snooze_$pkg", System.currentTimeMillis() + min * 60_000L).apply()
                    else Guard.unlock(this, min)
                    finish()
                }.show()
            }
            .setNegativeButton("Bekor", null).show()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("eski API")
    override fun onBackPressed() { goHome() }
}
