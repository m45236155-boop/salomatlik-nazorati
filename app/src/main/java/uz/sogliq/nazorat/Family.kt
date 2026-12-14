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
 *   families/{KOD}                 { parents: [uid], created }
 *   families/{KOD}/children/{uid}  { name, updated, steps, sitMin, km, screenMs, unlocks, apps[], lat, lon, locAt, track[] }
 * Xavfsizlik qoidalari: firestore.rules faylida.
 */
object Family {
    data class AppRow(val label: String, val ms: Long)
    data class Pt(val lat: Double, val lon: Double)
    data class Child(
        val uid: String, val name: String, val updated: Long, val steps: Int, val sitMin: Int, val km: Double,
        val screenMs: Long, val unlocks: Int, val apps: List<AppRow>, val lat: Double?, val lon: Double?,
        val locAt: Long, val track: List<Pt>, val tracking: Boolean,
    )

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
        val (st, txt) = http("GET", "${docs(c)}/families/${code(c)}/children?pageSize=20", null, tok)
        if (st != 200) throw IllegalStateException(errorText(st, txt))
        val arr = JSONObject(txt).optJSONArray("documents") ?: return emptyList()
        return (0 until arr.length()).map { parseChild(arr.getJSONObject(it)) }.sortedBy { it.name }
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
            it.optJSONObject("ms")?.optString("integerValue")?.toLongOrNull() ?: 0L) }
        val track = list("track").mapNotNull {
            val la = it.optJSONObject("lat")?.optDouble("doubleValue"); val lo = it.optJSONObject("lon")?.optDouble("doubleValue")
            if (la != null && lo != null && !la.isNaN() && !lo.isNaN()) Pt(la, lo) else null
        }
        return Child(d.getString("name").substringAfterLast('/'), s("name").ifEmpty { "Bola" }, t("updated"), l("steps").toInt(),
            l("sitMin").toInt(), dv("km") ?: 0.0, l("screenMs"), l("unlocks").toInt(), apps, dv("lat"), dv("lon"), t("locAt"), track,
            f.optJSONObject("tracking")?.optBoolean("booleanValue") ?: false)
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

    fun leave(c: Context) {
        Store.prefs(c).edit().remove("fam_role").remove("fam_code").remove("fam_sent").apply()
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
        if (UsageHelper.hasAccess(c)) {
            val r = UsageHelper.query(c, start, now)
            f.put("screenMs", int(r.apps.sumOf { it.ms }))
            f.put("unlocks", int(r.unlocks.toLong()))
            f.put("apps", arr(r.apps.take(10).map { map(JSONObject().put("label", str(it.label)).put("ms", int(it.ms))) }))
        }
        val last = pts.lastOrNull()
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
