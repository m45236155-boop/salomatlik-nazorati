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
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val pkg = intent.getStringExtra("pkg") ?: ""
        val p = Store.prefs(this)
        val label = try { packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString() } catch (e: Exception) { pkg }
        val rule = p.getInt("limit_$pkg", 0)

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
        col.addView(text(if (rule == -1) "$label ish vaqtida yopiq" else "$label uchun bugungi limit tugadi", 23f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(22), 0, 0)
        })
        col.addView(text(if (rule == -1) "Ish soatlarida (du–ju, 8:00–19:00) bu ilova bloklangan. Ishingizga qayting 💪"
                         else "Limit: $rule daqiqa. Ko'zlaringizga dam bering, biroz yuring 🚶", 15f, Color.parseColor("#B5CFCA")).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(32)); setLineSpacing(0f, 1.2f)
        })
        col.addView(primaryButton("Bosh ekranga") { goHome() }, lp(b = dp(12)))
        if (!p.getBoolean("strict", false)) {
            col.addView(text("15 daqiqa ruxsat berish", 15f, Color.parseColor("#B5CFCA"), true).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(Color.parseColor("#1AFFFFFF"), dp(16).toFloat())
                setPadding(dp(14), dp(14), dp(14), dp(14))
                setOnClickListener {
                    p.edit().putLong("snooze_$pkg", System.currentTimeMillis() + 15 * 60_000L).apply()
                    finish()
                }
            }, lp())
        }
        setContentView(col)
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("eski API")
    override fun onBackPressed() { goHome() }
}
