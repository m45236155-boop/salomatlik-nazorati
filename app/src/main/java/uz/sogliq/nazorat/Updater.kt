package uz.sogliq.nazorat

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * GitHub Releases orqali avtomatik yangilanish.
 * Har bir reliz tegi "v1.2" ko'rinishida, ichida .apk fayl bo'ladi.
 * Yangi versiya topilsa, APK yuklab olinadi va PackageInstaller orqali o'rnatiladi.
 */
object Updater {
    const val REPO = "m45236155-boop/salomatlik-nazorati"
    private const val CHECK_EVERY = 6 * 3_600_000L

    data class Release(val version: String, val apkUrl: String, val notes: String)

    @Volatile var available: Release? = null
    @Volatile var busy = false
    @Volatile var status: String? = null

    fun currentVersion(c: Context): String =
        c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"

    /** "1.10" > "1.9" kabi raqamli taqqoslash. */
    fun newer(a: String, b: String): Boolean {
        val x = a.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        val y = b.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }

    private fun fetchLatest(): Release? {
        val con = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        con.connectTimeout = 15_000; con.readTimeout = 15_000
        con.setRequestProperty("Accept", "application/vnd.github+json")
        con.setRequestProperty("User-Agent", "SalomatlikNazorati")
        try {
            if (con.responseCode != 200) return null
            val js = JSONObject(con.inputStream.bufferedReader().readText())
            val assets = js.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk"))
                    return Release(js.getString("tag_name").trimStart('v', 'V'), a.getString("browser_download_url"), js.optString("body", ""))
            }
            return null
        } finally { con.disconnect() }
    }

    /**
     * Yangi versiyani tekshiradi. [force] bo'lmasa, 6 soatda bir martadan ko'p tekshirmaydi.
     * [autoInstall] bo'lsa, topilgan versiyani darhol yuklab o'rnatadi.
     */
    fun check(c: Context, force: Boolean = false, autoInstall: Boolean = false, done: (() -> Unit)? = null) {
        val ctx = c.applicationContext
        val p = Store.prefs(ctx)
        val now = System.currentTimeMillis()
        if (!force && now - p.getLong("upd_checked", 0L) < CHECK_EVERY) { done?.let { Handler(Looper.getMainLooper()).post(it) }; return }
        Thread {
            try {
                val r = fetchLatest()
                p.edit().putLong("upd_checked", now).apply()
                available = if (r != null && newer(r.version, currentVersion(ctx))) r else null
                val rel = available
                if (rel != null) {
                    if (autoInstall && p.getBoolean("auto_update", true) && ctx.packageManager.canRequestPackageInstalls()) download(ctx, rel)
                    else if (p.getString("upd_notified", "") != rel.version) {
                        p.edit().putString("upd_notified", rel.version).apply()
                        notify(ctx, "Yangi versiya: ${rel.version}", "Yangilash uchun bosing.")
                    }
                }
            } catch (e: Exception) { /* internet yo'q va h.k. */ }
            done?.let { Handler(Looper.getMainLooper()).post(it) }
        }.start()
    }

    /** APK ni yuklab, o'rnatish oynasini ochadi (yoki ruxsat bo'lsa, so'ramasdan o'rnatadi). */
    fun download(c: Context, r: Release, done: (() -> Unit)? = null) {
        if (busy) return
        busy = true
        status = "Yuklanmoqda…"
        val ctx = c.applicationContext
        Thread {
            try {
                var url = URL(r.apkUrl)
                var con: HttpURLConnection
                var hops = 0
                while (true) {      // GitHub boshqa domenga yo'naltiradi
                    con = url.openConnection() as HttpURLConnection
                    con.instanceFollowRedirects = false
                    con.connectTimeout = 20_000; con.readTimeout = 60_000
                    con.setRequestProperty("User-Agent", "SalomatlikNazorati")
                    val code = con.responseCode
                    if (code in 300..399 && hops++ < 5) { url = URL(url, con.getHeaderField("Location")); con.disconnect(); continue }
                    if (code != 200) throw IllegalStateException("HTTP $code")
                    break
                }
                val pi = ctx.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(ctx.packageName)
                if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    con.inputStream.use { inp ->
                        s.openWrite("app.apk", 0, con.contentLengthLong.takeIf { it > 0 } ?: -1).use { out ->
                            inp.copyTo(out); s.fsync(out)
                        }
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val cb = PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstallReceiver::class.java), flags)
                    s.commit(cb.intentSender)
                }
                con.disconnect()
                status = "O'rnatilmoqda…"
            } catch (e: Exception) {
                status = "Yuklab bo'lmadi: ${e.message ?: "xato"}"
            } finally {
                busy = false
                done?.let { Handler(Looper.getMainLooper()).post(it) }
            }
        }.start()
    }

    fun notify(c: Context, title: String, text: String, intent: Intent? = null) {
        val pi = PendingIntent.getActivity(c, 7, intent ?: Intent(c, MainActivity::class.java).putExtra("update", true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, TrackerService.CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(Ui.GREEN)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(pi).setAutoCancel(true).build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(9, n)
    }
}

/** O'rnatish natijasini qabul qiladi; foydalanuvchi tasdig'i kerak bo'lsa, tizim oynasini ochadi. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                               else i.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try { c.startActivity(confirm) }
                catch (e: Exception) { Updater.notify(c, "Yangilash tayyor", "O'rnatish uchun bosing.", confirm) }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.status = "Yangilandi"
            else -> Updater.status = "O'rnatilmadi: " + (i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "")
        }
    }
}
