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
    fun checkPin(c: Context, pin: String) = Store.prefs(c).getString("pin_hash", null) == Family.pinHash(pin)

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
