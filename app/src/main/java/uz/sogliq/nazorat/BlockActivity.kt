package uz.sogliq.nazorat

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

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
            setBackgroundColor(Color.rgb(20, 24, 33))
            setPadding(56, 56, 56, 56)
        }
        col.addView(TextView(this).apply {
            text = if (rule == -1) "$label ish vaqtida yopiq" else "$label uchun bugungi limit tugadi"
            textSize = 24f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        })
        col.addView(TextView(this).apply {
            text = if (rule == -1) "Ish soatlarida (du-ju, 8:00-19:00) bu ilova bloklangan. Ishingizga qayting."
                   else "Limit: $rule daqiqa. Ko'zlaringizga dam bering, biroz yuring."
            textSize = 16f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER; setPadding(0, 32, 0, 48)
        })
        col.addView(Button(this).apply { text = "Bosh ekranga"; setOnClickListener { goHome() } })
        if (!p.getBoolean("strict", false)) {
            col.addView(Button(this).apply {
                text = "15 daqiqa ruxsat berish"
                setOnClickListener {
                    p.edit().putLong("snooze_$pkg", System.currentTimeMillis() + 15 * 60_000L).apply()
                    finish()
                }
            })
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
