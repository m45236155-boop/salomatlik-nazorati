package uz.sogliq.nazorat

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * "Oila" rejimi: bola telefoni o'z ko'rsatkichlarini Firebase (Firestore) ga yozadi,
 * ota-ona telefoni ularni o'qiydi. Firebase SDK o'rniga oddiy REST so'rovlar ishlatiladi.
 *
 * Firestore tuzilishi:
 *   families/{KOD}                 { parents: [uid, uid2…], created, parentKey, parentKeyExp, joinKey }
 *   families/{KOD}/children/{uid}  { name, updated, steps, sitMin, km, screenMs, unlocks, apps[], lat, lon, locAt, track[], ver, guard{} }
 *   families/{KOD}/controls/{uid}  { blockAll, limits{pkg: daqiqa, -2 = bloklangan}, pinHash, updated }  — faqat ota-ona yozadi
 * Xavfsizlik qoidalari: firestore.rules faylida.
 */
object Family {
    data class AppRow(val label: String, val ms: Long, val pkg: String = "")
    /** Ota-ona boshqaruvi: butun telefonni bloklash, ilova limitlari (daqiqa; -2 = butunlay bloklangan), PIN. */
    data class Controls(val blockAll: Boolean = false, val limits: Map<String, Int> = emptyMap(), val pinHash: String = "", val removed: Boolean = false)
    data class Pt(val lat: Double, val lon: Double)
    data class Child(
        val uid: String, val name: String, val updated: Long, val steps: Int, val sitMin: Int, val km: Double,
        val screenMs: Long, val unlocks: Int, val apps: List<AppRow>, val lat: Double?, val lon: Double?,
        val locAt: Long, val track: List<Pt>, val tracking: Boolean,
        val age: Int = 0, val active: Int = 0, val sosAt: Long = 0L,
        val avatar: String = "", val week: Int = 0,
        val ver: String = "", val usageOk: Boolean = true, val overlayOk: Boolean = true, val adminOk: Boolean = true,
    ) {
        /** Eski versiyalardagi GPS xatosidan himoya: masofa qadamlar sonidan oshmasin (~0,9 m qadam). */
        val kmSafe: Double get() = if (steps > 0) minOf(km, steps * 0.0009) else if (km > 3.0) 0.0 else km
    }

    @Volatile var controls: Map<String, Controls> = emptyMap()

    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun apiKey(c: Context) = c.getString(R.string.firebase_api_key).trim()
    fun projectId(c: Context) = c.getString(R.string.firebase_project_id).trim()
    fun configured(c: Context) = apiKey(c).isNotEmpty() && projectId(c).isNotEmpty()

    fun role(c: Context): String = Store.prefs(c).getString("fam_role", "") ?: ""      // "", "parent", "child"
    fun code(c: Context): String = Store.prefs(c).getString("fam_code", "") ?: ""
    fun pretty(code: String) = if (code.length == 8) code.substring(0, 4) + "-" + code.substring(4) else code
    fun normalize(input: String) = input.uppercase().filter { it in ALPHABET }

    @Volatile var children: List<Child> = emptyList()
    @Volatile var lastError: String? = null
    @Volatile var loading = false
    @Volatile var parentCount = 1
    @Volatile var parentKey: String? = null

    // ---------------- Auth (anonim) ----------------

    private fun http(method: String, url: String, body: String?, token: String? = null, form: Boolean = false): Pair<Int, String> {
        val con = URL(url).openConnection() as HttpURLConnection
        con.requestMethod = if (method == "PATCH") "POST" else method
        if (method == "PATCH") con.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        con.connectTimeout = 15_000; con.readTimeout = 20_000
        con.setRequestProperty("Content-Type", if (form) "application/x-www-form-urlencoded" else "application/json; charset=utf-8")
        if (token != null) con.setRequestProperty("Authorization", "Bearer $token")
        try {
            if (body != null) { con.doOutput = true; con.outputStream.use { it.write(body.toByteArray()) } }
            val code = con.responseCode
            val txt = (if (code in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.readText() ?: ""
            return code to txt
        } finally { con.disconnect() }
    }

    /** Amal qiluvchi ID token qaytaradi (kerak bo'lsa yangi anonim akkaunt ochadi yoki tokenni yangilaydi). */
    @Synchronized
    private fun token(c: Context): Pair<String, String> {
        val p = Store.prefs(c)
        val key = apiKey(c)
        val now = System.currentTimeMillis()
        val idt = p.getString("fb_id", null); val uid = p.getString("fb_uid", null)
        if (idt != null && uid != null && now < p.getLong("fb_exp", 0L)) return idt to uid
        val refresh = p.getString("fb_refresh", null)
        if (refresh != null) {
            val (code, txt) = http("POST", "https://securetoken.googleapis.com/v1/token?key=$key",
                "grant_type=refresh_token&refresh_token=$refresh", form = true)
            if (code == 200) {
                val j = JSONObject(txt)
                p.edit().putString("fb_id", j.getString("id_token")).putString("fb_refresh", j.getString("refresh_token"))
                    .putString("fb_uid", j.getString("user_id"))
                    .putLong("fb_exp", now + (j.optString("expires_in", "3600").toLong() - 300) * 1000).apply()
                return j.getString("id_token") to j.getString("user_id")
            }
            // Vaqtinchalik server xatosida yangi akkaunt ochilmasin: aks holda telefon oilasini butunlay yo'qotadi
            val gone = code == 400 && listOf("TOKEN_EXPIRED", "INVALID_REFRESH_TOKEN", "USER_NOT_FOUND", "USER_DISABLED").any { it in txt }
            if (!gone) throw IllegalStateException("Server vaqtincha javob bermadi ($code). Birozdan keyin qayta urinib ko'ring.")
        }
        val (code, txt) = http("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$key", "{\"returnSecureToken\":true}")
        if (code != 200) throw IllegalStateException("Firebase'ga kirib bo'lmadi ($code). Anonymous sign-in yoqilganini tekshiring.")
        val j = JSONObject(txt)
        p.edit().putString("fb_id", j.getString("idToken")).putString("fb_refresh", j.getString("refreshToken"))
            .putString("fb_uid", j.getString("localId"))
            .putLong("fb_exp", now + (j.optString("expiresIn", "3600").toLong() - 300) * 1000).apply()
        return j.getString("idToken") to j.getString("localId")
    }

    private fun docs(c: Context) = "https://firestore.googleapis.com/v1/projects/${projectId(c)}/databases/(default)/documents"

    private val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    private fun ts(ms: Long) = JSONObject().put("timestampValue", synchronized(iso) { iso.format(Date(ms)) })
    private fun str(s: String) = JSONObject().put("stringValue", s)
    private fun int(v: Long) = JSONObject().put("integerValue", v.toString())
    private fun dbl(v: Double) = JSONObject().put("doubleValue", v)
    private fun bool(v: Boolean) = JSONObject().put("booleanValue", v)
    private fun arr(items: List<JSONObject>) = JSONObject().put("arrayValue", JSONObject().put("values", JSONArray(items)))
    private fun map(fields: JSONObject) = JSONObject().put("mapValue", JSONObject().put("fields", fields))

    // ---------------- Ota-ona ----------------

    /** Yangi oila yaratadi va kodini saqlaydi. */
    fun createFamily(c: Context): String {
        val (tok, uid) = token(c)
        val rnd = SecureRandom()
        repeat(5) {
            val code = (1..8).map { ALPHABET[rnd.nextInt(ALPHABET.length)] }.joinToString("")
            val body = JSONObject().put("fields", JSONObject()
                .put("parents", arr(listOf(str(uid))))
                .put("created", ts(System.currentTimeMillis())))
            val (st, txt) = http("PATCH", "${docs(c)}/families/$code?currentDocument.exists=false", body.toString(), tok)
            if (st == 200) {
                Store.prefs(c).edit().putString("fam_role", "parent").putString("fam_code", code).apply()
                return code
            }
            if (st != 400 && st != 409 && st != 412) throw IllegalStateException(errorText(st, txt))
        }
        throw IllegalStateException("Kod yaratib bo'lmadi, qayta urinib ko'ring")
    }

    /** Oiladagi bolalar ma'lumotini yuklaydi. */
    fun fetchChildren(c: Context): List<Child> {
        val (tok, _) = token(c)
        val (st, txt) = http("GET", "${docs(c)}/families/${code(c)}/children?pageSize=50", null, tok)
        if (st != 200) throw IllegalStateException(errorText(st, txt))
        val arr = JSONObject(txt).optJSONArray("documents") ?: return emptyList()
        return (0 until arr.length()).map { parseChild(arr.getJSONObject(it)) }.sortedWith(compareByDescending<Child> { it.age }.thenBy { it.name })
    }

    /** Oila hujjati: ota-onalar soni va 2-ota-ona uchun amaldagi kalit. */
    fun fetchFamily(c: Context) {
        val (tok, _) = token(c)
        val (st, txt) = http("GET", "${docs(c)}/families/${code(c)}", null, tok)
        if (st != 200) return
        val f = JSONObject(txt).optJSONObject("fields") ?: return
        parentCount = f.optJSONObject("parents")?.optJSONObject("arrayValue")?.optJSONArray("values")?.length() ?: 1
        val exp = f.optJSONObject("parentKeyExp")?.optString("integerValue")?.toLongOrNull() ?: 0L
        parentKey = if (exp > System.currentTimeMillis()) f.optJSONObject("parentKey")?.optString("stringValue") else null
    }

    /** Ikkinchi ota-ona uchun 24 soat amal qiladigan 6 belgili kalit yaratadi. */
    fun makeParentKey(c: Context): String {
        val (tok, _) = token(c)
        val rnd = SecureRandom()
        val key = (1..6).map { ALPHABET[rnd.nextInt(ALPHABET.length)] }.joinToString("")
        val body = JSONObject().put("fields", JSONObject().put("parentKey", str(key))
            .put("parentKeyExp", int(System.currentTimeMillis() + 24 * 3_600_000L)))
        val (st, txt) = http("PATCH", "${docs(c)}/families/${code(c)}?updateMask.fieldPaths=parentKey&updateMask.fieldPaths=parentKeyExp", body.toString(), tok)
        if (st != 200) throw IllegalStateException(errorText(st, txt))
        parentKey = key
        return key
    }

    /** Ikkinchi ota-ona: oila kodi + kalit bilan qo'shiladi. */
    fun joinAsParent(c: Context, rawCode: String, rawKey: String) {
        val code = normalize(rawCode); val key = normalize(rawKey)
        if (code.length != 8 || key.length != 6) throw IllegalStateException("Oila kodi 8 ta, kalit 6 ta belgidan iborat")
        val (tok, uid) = token(c)
        val name = "projects/${projectId(c)}/databases/(default)/documents/families/$code"
        val write = JSONObject()
            .put("update", JSONObject().put("name", name).put("fields", JSONObject().put("joinKey", str(key))))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("joinKey")))
            .put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "parents")
                .put("appendMissingElements", JSONObject().put("values", JSONArray().put(str(uid))))))
            .put("currentDocument", JSONObject().put("exists", true))
        val (st, txt) = http("POST", "${docs(c)}:commit", JSONObject().put("writes", JSONArray().put(write)).toString(), tok)
        if (st == 403 || st == 404 || st == 400) throw IllegalStateException("Kod yoki kalit noto'g'ri (yoki kalit muddati tugagan)")
        if (st != 200) throw IllegalStateException(errorText(st, txt))
        Store.prefs(c).edit().putString("fam_role", "parent").putString("fam_code", code).apply()
    }

    private fun parseChild(d: JSONObject): Child {
        val f = d.getJSONObject("fields")
        fun s(k: String) = f.optJSONObject(k)?.optString("stringValue") ?: ""
        fun l(k: String) = f.optJSONObject(k)?.optString("integerValue")?.toLongOrNull() ?: 0L
        fun dv(k: String): Double? = f.optJSONObject(k)?.let { o -> if (o.has("doubleValue")) o.getDouble("doubleValue") else o.optString("integerValue").toDoubleOrNull() }
        fun t(k: String): Long = f.optJSONObject(k)?.optString("timestampValue")?.let {
            try { synchronized(iso) { iso.parse(it.replace(Regex("\\.(\\d{3})\\d*Z$"), ".$1Z").let { s -> if (s.contains('.')) s else s.replace("Z", ".000Z") })!!.time } } catch (e: Exception) { 0L }
        } ?: 0L
        fun list(k: String): List<JSONObject> {
            val a = f.optJSONObject(k)?.optJSONObject("arrayValue")?.optJSONArray("values") ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("mapValue")?.optJSONObject("fields") }
        }
        val apps = list("apps").map { AppRow(it.optJSONObject("label")?.optString("stringValue") ?: "?",
            it.optJSONObject("ms")?.optString("integerValue")?.toLongOrNull() ?: 0L,
            it.optJSONObject("pkg")?.optString("stringValue") ?: "") }
        val guard = f.optJSONObject("guard")?.optJSONObject("mapValue")?.optJSONObject("fields")
        fun gb(k: String) = guard?.optJSONObject(k)?.optBoolean("booleanValue", true) ?: true
        val track = list("track").mapNotNull {
            val la = it.optJSONObject("lat")?.optDouble("doubleValue"); val lo = it.optJSONObject("lon")?.optDouble("doubleValue")
            if (la != null && lo != null && !la.isNaN() && !lo.isNaN()) Pt(la, lo) else null
        }
        return Child(d.getString("name").substringAfterLast('/'), s("name").ifEmpty { "Bola" }, t("updated"), l("steps").toInt(),
            l("sitMin").toInt(), dv("km") ?: 0.0, l("screenMs"), l("unlocks").toInt(), apps, dv("lat"), dv("lon"), t("locAt"), track,
            f.optJSONObject("tracking")?.optBoolean("booleanValue") ?: false,
            l("age").toInt(), l("active").toInt(), t("sosAt"), s("avatar"), l("week").toInt(), s("ver"), gb("usage"), gb("overlay"), gb("admin"))
    }

    // ---------------- Bola ----------------

    /** Bola telefonini oilaga ulaydi va birinchi ma'lumotni yuboradi. */
    fun joinAsChild(c: Context, rawCode: String, name: String) {
        val code = normalize(rawCode)
        if (code.length != 8) throw IllegalStateException("Kod 8 ta belgidan iborat bo'lishi kerak")
        Store.prefs(c).edit().putString("fam_name", name.trim().ifEmpty { "Bola" }).apply()
        push(c, code)
        Store.prefs(c).edit().putString("fam_role", "child").putString("fam_code", code).apply()
    }

    // ---------------- Ota-ona boshqaruvi ----------------

    private fun parseControls(f: JSONObject?): Controls {
        if (f == null) return Controls()
        val lim = f.optJSONObject("limits")?.optJSONObject("mapValue")?.optJSONObject("fields")
        val m = HashMap<String, Int>()
        lim?.keys()?.forEach { k -> lim.optJSONObject(k)?.optString("integerValue")?.toIntOrNull()?.let { m[k] = it } }
        return Controls(f.optJSONObject("blockAll")?.optBoolean("booleanValue") ?: false, m,
            f.optJSONObject("pinHash")?.optString("stringValue") ?: "",
            f.optJSONObject("removed")?.optBoolean("booleanValue") ?: false)
    }

    /** Ota-ona: hamma bolalar uchun boshqaruv sozlamalarini yuklaydi. */
    fun fetchControls(c: Context): Map<String, Controls> {
        val (tok, _) = token(c)
        val (st, txt) = http("GET", "${docs(c)}/families/${code(c)}/controls?pageSize=50", null, tok)
        if (st != 200) return controls
        val arr = JSONObject(txt).optJSONArray("documents") ?: return emptyMap()
        val m = HashMap<String, Controls>()
        for (i in 0 until arr.length()) {
            val d = arr.getJSONObject(i)
            m[d.getString("name").substringAfterLast('/')] = parseControls(d.optJSONObject("fields"))
        }
        controls = m
        return m
    }

    /** Ota-ona: bitta bola uchun boshqaruvni yozadi. */
    fun saveControls(c: Context, childUid: String, ctl: Controls) {
        val (tok, _) = token(c)
        val lim = JSONObject(); ctl.limits.forEach { (k, v) -> lim.put(k, int(v.toLong())) }
        val f = JSONObject().put("blockAll", bool(ctl.blockAll)).put("limits", map(lim))
            .put("pinHash", str(ctl.pinHash)).put("removed", bool(ctl.removed)).put("updated", ts(System.currentTimeMillis()))
        val (st, txt) = http("PATCH", "${docs(c)}/families/${code(c)}/controls/$childUid", JSONObject().put("fields", f).toString(), tok)
        if (st != 200) throw IllegalStateException(if (st == 403) RULES_HINT else errorText(st, txt))
        controls = controls + (childUid to ctl)
    }

    const val RULES_HINT = "Firebase qoidalari hali yangilanmagan. Firebase → Firestore → Rules ga yangi matnni qo'yib, Publish bosing."

    /** Ota-ona: bolani oiladan chiqaradi. Bola telefoni 1 daqiqa ichida o'zi uziladi va qayta yozolmaydi. */
    fun removeChild(c: Context, childUid: String) {
        saveControls(c, childUid, (controls[childUid] ?: Controls()).copy(removed = true, blockAll = false))
        val (tok, _) = token(c)
        val (st, txt) = http("DELETE", "${docs(c)}/families/${code(c)}/children/$childUid", null, tok)
        if (st != 200) throw IllegalStateException(if (st == 403) RULES_HINT else errorText(st, txt))
        children = children.filter { it.uid != childUid }
    }

    /** Bola: ota-ona sozlamalarini olib, telefonda saqlaydi (internet bo'lmasa ham ishlashi uchun). */
    fun pullControls(c: Context) {
        val (tok, uid) = token(c)
        val (st, txt) = http("GET", "${docs(c)}/families/${code(c)}/controls/$uid", null, tok)
        val p = Store.prefs(c)
        if (st == 404) { p.edit().putBoolean("pc_block", false).putString("pc_limits", "{}").apply(); return }
        if (st != 200) return
        val ctl = parseControls(JSONObject(txt).optJSONObject("fields"))
        if (ctl.removed) {
            leave(c)
            // keyin qayta ulanish mumkin bo'lishi uchun yangi anonim identifikator olinadi
            p.edit().remove("fb_id").remove("fb_refresh").remove("fb_uid").remove("fb_exp").apply()
            alert(c, 2999, false, "Oiladan chiqarildingiz", "Ota-onangiz bu telefonni oila ro'yxatidan olib tashladi. Endi ma'lumot yuborilmaydi va cheklovlar olib tashlandi.")
            return
        }
        val lim = JSONObject(); ctl.limits.forEach { (k, v) -> lim.put(k, v) }
        p.edit().putBoolean("pc_block", ctl.blockAll).putString("pc_limits", lim.toString()).apply()
        if (ctl.pinHash.isNotEmpty()) p.edit().putString("pin_hash", ctl.pinHash).apply()
    }

    fun pinHash(pin: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(("salomatlik:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** SOS: vaqt va joylashuvni darhol ota-onaga yuboradi. Internet bo'lmasa, ulanishi bilan o'zi yuboriladi. */
    fun sos(c: Context) {
        Store.prefs(c).edit().putLong("sos_at", System.currentTimeMillis()).apply()
        push(c)
    }

    /** Telefon biladigan eng yangi joylashuv (kuzatuv nuqtasi eskirgan bo'lsa kerak bo'ladi). */
    private fun freshLocation(c: Context, after: Long): Store.Pt? = try {
        val lm = c.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        listOf("gps", "network", "passive").mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
            ?.takeIf { it.time > after }?.let { Store.Pt(it.time, it.latitude, it.longitude, it.accuracy) }
    } catch (e: Exception) { null }

    /** Xatoni foydalanuvchiga tushunarli tilda. */
    fun friendly(e: Exception): String = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> "Internet yo'q. Ulanishni tekshirib, qayta urinib ko'ring."
        is java.net.SocketTimeoutException -> "Internet sekin: javob kelmadi. Qayta urinib ko'ring."
        is java.io.IOException -> "Internet xatosi. Qayta urinib ko'ring."
        is IllegalStateException -> e.message ?: "Xato yuz berdi"
        else -> "Kutilmagan xato. Qayta urinib ko'ring."
    }

    // ---------------- Ota-ona uchun ogohlantirishlar ----------------

    /** Bolalar holatini tekshirib, kerak bo'lsa bildirishnoma chiqaradi (har bir holat uchun bir marta). */
    fun checkAlerts(c: Context, list: List<Child>) {
        val p = Store.prefs(c)
        val now = System.currentTimeMillis()
        val dk = Store.dayKey()
        for (ch in list) {
            val id = 2000 + (ch.uid.hashCode() and 0x3ff) * 4
            if (ch.sosAt > 0 && now - ch.sosAt < 6 * 3_600_000L && p.getLong("sos_seen_${ch.uid}", 0L) < ch.sosAt) {
                p.edit().putLong("sos_seen_${ch.uid}", ch.sosAt).apply()
                alert(c, id, true, "🆘 ${ch.name}: SOS!", "${ch.name} yordam so'radi. Joylashuvini ko'rish uchun bosing va darhol bog'laning.")
            }
            val limit = Health.screenLimitForAge(ch.age)
            if (limit > 0 && ch.screenMs >= limit * 60_000L && !p.getBoolean("al_scr_${ch.uid}_$dk", false) && Store.dayStart(ch.updated) == Store.dayStart(now)) {
                p.edit().putBoolean("al_scr_${ch.uid}_$dk", true).apply()
                alert(c, id + 1, false, "${ch.name}: ekran vaqti ko'p", "Bugun ${UsageHelper.fmt(ch.screenMs)}. ${ch.age} yosh uchun tavsiya: kuniga ${limit / 60} soatgacha (JSST/AAP).")
            }
            if (!(ch.usageOk && ch.overlayOk && ch.adminOk) && !p.getBoolean("al_guard_${ch.uid}_$dk", false) && now - ch.updated < 3_600_000L) {
                p.edit().putBoolean("al_guard_${ch.uid}_$dk", true).apply()
                alert(c, id + 3, false, "${ch.name}: himoya o'chirilgan", "Bolaning telefonida ruxsat olib tashlangan (${listOfNotNull(
                    "statistika".takeIf { !ch.usageOk }, "ustidan ko'rsatish".takeIf { !ch.overlayOk }, "administrator".takeIf { !ch.adminOk }).joinToString(", ")}). Cheklovlar ishlamasligi mumkin.")
            }
            if (ch.updated > 0 && now - ch.updated > 3 * 3_600_000L && p.getLong("al_old_${ch.uid}", 0L) < ch.updated) {
                p.edit().putLong("al_old_${ch.uid}", ch.updated).apply()
                alert(c, id + 2, false, "${ch.name}: ma'lumot kelmayapti", "3 soatdan beri yangilanmagan. Telefon o'chgan, internet yo'q yoki kuzatuv o'chirilgan bo'lishi mumkin.")
            }
        }
    }

    private fun alert(c: Context, id: Int, urgent: Boolean, title: String, text: String) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val ch = if (urgent) "sos" else "family"
        if (nm.getNotificationChannel(ch) == null)
            nm.createNotificationChannel(android.app.NotificationChannel(ch, if (urgent) "SOS" else "Oila ogohlantirishlari",
                android.app.NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
        val open = android.app.PendingIntent.getActivity(c, id, android.content.Intent(c, MainActivity::class.java).putExtra("tab", 4)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val n = android.app.Notification.Builder(c, ch)
            .setSmallIcon(R.drawable.ic_stat).setColor(if (urgent) Ui.RED else Ui.PINK)
            .setContentTitle(title).setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true)
            .apply { if (urgent) setCategory(android.app.Notification.CATEGORY_ALARM) }
            .build()
        nm.notify(id, n)
    }

    fun leave(c: Context) {
        Store.prefs(c).edit().remove("fam_role").remove("fam_code").remove("fam_sent")
            .remove("pc_block").remove("pc_limits").remove("pin_hash").apply()
        children = emptyList()
    }

    /** Bola telefonidan joriy kunlik ko'rsatkichlarni yuboradi. [codeOverride] faqat ulanish paytida. */
    fun push(c: Context, codeOverride: String? = null) {
        val code = codeOverride ?: code(c)
        if (code.isEmpty()) return
        val (tok, uid) = token(c)
        val p = Store.prefs(c)
        val now = System.currentTimeMillis()
        val start = Store.dayStart(now)
        val key = Store.dayKey()
        val pts = Store.day(c, start)
        val f = JSONObject()
            .put("name", str(p.getString("fam_name", "Bola") ?: "Bola"))
            .put("updated", ts(now))
            .put("steps", int(p.getInt("steps_$key", 0).toLong()))
            .put("sitMin", int(p.getInt("sit_$key", 0).toLong()))
            .put("km", dbl(Store.walkedKm(c, start)))
            .put("tracking", bool(p.getBoolean("on", false)))
            .put("active", int(p.getInt("active_$key", 0).toLong()))
            .put("ver", str(Updater.currentVersion(c)))
            .put("avatar", str(Avatar.forUpload(c)))
            .put("week", int(Fitness.weekSteps(c).toLong()))
            .put("guard", map(JSONObject()
                .put("usage", bool(UsageHelper.hasAccess(c)))
                .put("overlay", bool(android.provider.Settings.canDrawOverlays(c)))
                .put("admin", bool(Guard.adminActive(c)))
                .put("acc", bool(GuardAccessibility.enabled(c)))))
            .put("age", int((Health.profile(c)?.age ?: p.getInt("fam_age", 0)).toLong()))
        val sos = p.getLong("sos_at", 0L)
        if (sos > 0) f.put("sosAt", ts(sos))
        if (UsageHelper.hasAccess(c)) {
            val r = UsageHelper.query(c, start, now)
            f.put("screenMs", int(r.apps.sumOf { it.ms }))
            f.put("unlocks", int(r.unlocks.toLong()))
            f.put("apps", arr(r.apps.take(15).map { map(JSONObject().put("label", str(it.label)).put("ms", int(it.ms)).put("pkg", str(it.pkg))) }))
        }
        val tracked = pts.lastOrNull()
        val last = (if (tracked == null || now - tracked.t > 5 * 60_000L) freshLocation(c, tracked?.t ?: (now - 86_400_000L)) else null) ?: tracked
        if (last != null) {
            f.put("lat", dbl(last.lat)).put("lon", dbl(last.lon)).put("locAt", ts(last.t))
        }
        // yo'l chizig'i: ko'pi bilan 300 nuqta
        val step = (pts.size / 300).coerceAtLeast(1)
        f.put("track", arr(pts.filterIndexed { i, _ -> i % step == 0 || i == pts.size - 1 }
            .map { map(JSONObject().put("lat", dbl(it.lat)).put("lon", dbl(it.lon))) }))
        val (st, txt) = http("PATCH", "${docs(c)}/families/$code/children/$uid", JSONObject().put("fields", f).toString(), tok)
        if (st == 403 || st == 404) throw IllegalStateException("Kod noto'g'ri yoki oila topilmadi")
        if (st != 200) throw IllegalStateException(errorText(st, txt))
        p.edit().putLong("fam_sent", now).apply()
    }

    private fun errorText(st: Int, txt: String): String {
        val msg = try { JSONObject(txt).optJSONObject("error")?.optString("message") } catch (e: Exception) { null }
        return when (st) {
            403 -> "Ruxsat yo'q (403). Firestore qoidalarini tekshiring."
            404 -> "Topilmadi (404). Firestore bazasi yaratilganini tekshiring."
            else -> "Xato $st${if (!msg.isNullOrEmpty()) ": $msg" else ""}"
        }
    }
}

/** Ota-ona telefonida: ilova yopiq bo'lsa ham har 15 daqiqada bolalar holatini tekshiradi. */
class FamilyJob : android.app.job.JobService() {
    override fun onStartJob(p: android.app.job.JobParameters): Boolean {
        if (Family.role(this) != "parent" || !Family.configured(this)) return false
        Thread {
            try { val l = Family.fetchChildren(this); Family.children = l; Family.checkAlerts(this, l) } catch (e: Exception) { }
            jobFinished(p, false)
        }.start()
        return true
    }
    override fun onStopJob(p: android.app.job.JobParameters) = true

    companion object {
        fun schedule(c: Context) {
            val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as android.app.job.JobScheduler
            if (Family.role(c) != "parent") { js.cancel(78); return }
            if (js.getPendingJob(78) != null) return
            js.schedule(android.app.job.JobInfo.Builder(78, android.content.ComponentName(c, FamilyJob::class.java))
                .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60_000L).setPersisted(true).build())
        }
    }
}
