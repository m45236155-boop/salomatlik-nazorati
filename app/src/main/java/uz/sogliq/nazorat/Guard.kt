package uz.sogliq.nazorat

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import org.json.JSONObject

/**
 * Bola telefonidagi himoya:
 *  - ota-ona limitlari va "telefonni bloklash" rejimi;
 *  - ilovani o'chirish va administratorlikni bekor qilish oynalarini ota-ona PIN kodisiz ochib bo'lmaydi;
 *  - qurilma administratori yoqilgan bo'lsa, ilovani to'g'ridan-to'g'ri o'chirib bo'lmaydi.
 * Bola har doim ilovani ko'radi va "Ota-ona bilan ulangan" yozuvi doim turadi — bu yashirin kuzatuv emas.
 */
object Guard {
    fun child(c: Context) = Family.role(c) == "child"

    fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)
    fun adminActive(c: Context) = (c.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(admin(c))
    fun adminIntent(c: Context) = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(c))
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Bu ruxsat ilovani ota-ona bilmasdan o'chirib tashlashdan himoya qiladi. Ilova doim ko'rinib turadi.")

    // ---------- PIN ----------
    fun hasPin(c: Context) = !Store.prefs(c).getString("pin_hash", null).isNullOrEmpty()
    fun setPin(c: Context, pin: String) = Store.prefs(c).edit().putString("pin_hash", Family.pinHash(pin)).apply()

    /** Ko'p marta noto'g'ri kiritilgan bo'lsa, necha daqiqa kutish kerak (0 = kutish shart emas). */
    fun pinWait(c: Context): Int = ((Store.prefs(c).getLong("pin_lock", 0L) - System.currentTimeMillis() + 59_999L) / 60_000L).toInt().coerceIn(0, 15)

    /** PIN tekshiruvi: 5 marta xato kiritilsa, 5 daqiqa kutiladi (raqamlarni birma-bir sinab topib bo'lmasin). */
    fun checkPin(c: Context, pin: String): Boolean {
        val p = Store.prefs(c)
        if (pinWait(c) > 0) return false
        if (p.getString("pin_hash", null) == Family.pinHash(pin)) { p.edit().remove("pin_bad").apply(); return true }
        val bad = p.getInt("pin_bad", 0) + 1
        if (bad >= 5) p.edit().remove("pin_bad").putLong("pin_lock", System.currentTimeMillis() + 5 * 60_000L).apply()
        else p.edit().putInt("pin_bad", bad).apply()
        return false
    }
    fun pinError(c: Context) = pinWait(c).let { if (it > 0) "Ko'p xato kiritildi. $it daqiqadan keyin urinib ko'ring" else "PIN noto'g'ri" }

    /** PIN to'g'ri kiritilgach, [min] daqiqa himoya vaqtincha ochiladi. */
    fun unlock(c: Context, min: Int) = Store.prefs(c).edit().putLong("pin_unlock", System.currentTimeMillis() + min * 60_000L).apply()
    fun unlocked(c: Context) = Store.prefs(c).getLong("pin_unlock", 0L) > System.currentTimeMillis()

    /** PIN kerakmi: bola rejimida va PIN o'rnatilgan bo'lsa. */
    fun needsPin(c: Context) = child(c) && hasPin(c) && !unlocked(c)

    // ---------- qoidalar ----------
    fun parentLimits(c: Context): Map<String, Int> = try {
        val j = JSONObject(Store.prefs(c).getString("pc_limits", "{}") ?: "{}")
        j.keys().asSequence().associateWith { j.getInt(it) }
    } catch (e: Exception) { emptyMap() }

    /** Ilova uchun amaldagi qoida: 0 = yo'q, >0 = daqiqa limit, -1 = ish soatida yopiq, -2 = butunlay bloklangan. */
    fun rule(c: Context, pkg: String): Int {
        if (child(c)) parentLimits(c)[pkg]?.let { if (it != 0) return it }
        return Store.prefs(c).getInt("limit_$pkg", 0)
    }

    // ---------- qaror ----------
    private var usageCache: Map<String, Long> = emptyMap()
    private var usageAt = 0L

    /** Ochiq ilova uchun: bloklash kerak bo'lsa sabab ("protect" / "all" / "app"), aks holda null. */
    @Synchronized
    fun decide(c: Context, pkg: String, cls: String?, now: Long = System.currentTimeMillis()): String? {
        if (pkg == c.packageName) return null
        val child = child(c)
        if (child && protectedScreen(cls) && !unlocked(c)) return "protect"
        if (blockAll(c) && !alwaysAllowed(c, pkg) && !unlocked(c)) return "all"
        val p = Store.prefs(c)
        val rule = rule(c, pkg)
        if (rule == 0) return null
        if (p.getLong("snooze_$pkg", 0L) > now) return null
        val block = when (rule) {
            -2 -> true
            -1 -> workTime(c, now)
            else -> {
                if (!UsageHelper.hasAccess(c)) return null
                if (now - usageAt > 15_000L) {
                    usageCache = UsageHelper.query(c, Store.dayStart(now), now).apps.associate { it.pkg to it.ms }
                    usageAt = now
                }
                (usageCache[pkg] ?: 0L) >= rule * 60_000L
            }
        }
        return if (block) "app" else null
    }

    /** "Ish vaqtida yopiq" qoidasi: ish jadvali kiritilgan bo'lsa shunga qarab (tushlikda ochiq), aks holda Du–Ju 8:00–19:00. */
    fun workTime(c: Context, now: Long = System.currentTimeMillis()): Boolean {
        if (Schedule.configured(c)) return Schedule.atWork(c, now) && !Schedule.atLunch(c, now)
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        return cal.get(java.util.Calendar.HOUR_OF_DAY) in 8..18 && cal.get(java.util.Calendar.DAY_OF_WEEK) in java.util.Calendar.MONDAY..java.util.Calendar.FRIDAY
    }

    /** To'siq ekranini ochadi. */
    fun block(c: Context, pkg: String, mode: String) {
        try {
            c.startActivity(Intent(c, BlockActivity::class.java).putExtra("pkg", pkg).putExtra("mode", mode)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (e: Exception) { }
    }

    fun blockAll(c: Context) = child(c) && Store.prefs(c).getBoolean("pc_block", false)

    private val PROTECTED = listOf("UninstallerActivity", "UninstallAlertActivity", "DeviceAdminAdd", "DeviceAdminSettings")

    /** O'chirish / administratorni bekor qilish oynasimi. */
    fun protectedScreen(cls: String?) = cls != null && PROTECTED.any { cls.contains(it) }

    /** "Telefon bloklangan" rejimida ham ochiladigan ilovalar: o'zimiz, bosh ekran, qo'ng'iroq, tizim paneli. */
    fun alwaysAllowed(c: Context, pkg: String): Boolean {
        if (pkg == c.packageName || pkg == "com.android.systemui" || pkg == "android") return true
        if (pkg.contains("dialer") || pkg.contains("incallui") || pkg == "com.android.phone" || pkg.contains("emergency")) return true
        val tm = c.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        if (tm?.defaultDialerPackage == pkg) return true
        val home = c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
        return home?.activityInfo?.packageName == pkg
    }
}

/** Qurilma administratori: yoqilgan bo'lsa, ilovani to'g'ridan-to'g'ri o'chirib bo'lmaydi. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(c: Context, i: Intent): CharSequence =
        "Diqqat: himoya o'chirilsa, ota-onangizga xabar boradi. Ota-ona ruxsatisiz o'chirmang."

    override fun onDisabled(c: Context, i: Intent) {
        if (Family.role(c) == "child") Thread { try { Family.push(c) } catch (e: Exception) { } }.start()
    }
}
