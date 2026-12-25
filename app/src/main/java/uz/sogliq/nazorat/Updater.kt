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
    private const val CHECK_EVERY = 3_600_000L      // har soatda

    data class Release(val version: String, val apkUrl: String, val notes: String)
    /** Tizim o'rnatishni bekor qilgan bo'lsa (masalan, Play Protect), brauzer orqali o'rnatish taklif qilinadi. */
    @Volatile var failed = false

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
     * Yangi versiyani tekshiradi. [force] bo'lmasa, soatiga bir martadan ko'p tekshirmaydi.
     * Yangi versiya topilsa, "Yangilash" tugmali bildirishnoma chiqaradi.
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
                val prev = available?.version
                available = if (r != null && newer(r.version, currentVersion(ctx))) r else null
                if (available?.version != prev) { failed = false; if (!busy) status = null }
                val rel = available
                // bildirishnoma: har bir versiya uchun, eslatma sifatida kuniga ko'pi bilan 1 marta
                if (rel != null && !busy && (p.getString("upd_notified", "") != rel.version || now - p.getLong("upd_notified_at", 0L) > 86_400_000L)) {
                    p.edit().putString("upd_notified", rel.version).putLong("upd_notified_at", now).apply()
                    notifyUpdate(ctx, rel)
                }
            } catch (e: Exception) { /* internet yo'q va h.k. */ }
            done?.let { Handler(Looper.getMainLooper()).post(it) }
        }.start()
    }

    private const val CH_UPD = "upd"
    private const val NID = 9

    private fun channel(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CH_UPD) == null)
            nm.createNotificationChannel(android.app.NotificationChannel(CH_UPD, "Ilova yangilanishlari", NotificationManager.IMPORTANCE_HIGH))
    }

    /** "Yangi versiya" bildirishnomasi: o'zi yoki "Yangilash" tugmasi bosilsa, yangilash boshlanadi. */
    fun notifyUpdate(c: Context, rel: Release) {
        channel(c)
        val go = PendingIntent.getActivity(c, 8, Intent(c, MainActivity::class.java).putExtra("do_update", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notes = rel.notes.lines().dropWhile { !it.trim().startsWith("-") }.takeWhile { !it.startsWith("#") }.filter { it.trim().startsWith("-") }.joinToString("\n") { "• " + it.trim().removePrefix("-").trim() }
        val n = Notification.Builder(c, CH_UPD)
            .setSmallIcon(R.drawable.ic_stat).setColor(Ui.GREEN)
            .setContentTitle("Yangi versiya: ${rel.version}")
            .setContentText("Yangilash uchun bosing")
            .setStyle(Notification.BigTextStyle().bigText(if (notes.isNotEmpty()) notes else "Yangilash uchun bosing"))
            .setContentIntent(go)
            .addAction(Notification.Action.Builder(null, "Yangilash", go).build())
            .setAutoCancel(true).build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NID, n)
    }

    private fun progress(c: Context, text: String, ongoing: Boolean) {
        channel(c)
        val n = Notification.Builder(c, CH_UPD)
            .setSmallIcon(R.drawable.ic_stat).setColor(Ui.GREEN)
            .setContentTitle("Salomatlik nazorati yangilanmoqda").setContentText(text)
            .setOngoing(ongoing).setOnlyAlertOnce(true)
            .apply { if (ongoing) setProgress(0, 0, true) }
            .build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NID, n)
    }

    /** Bildirishnomadagi "Yangilash" bosilganda: kerak bo'lsa qayta tekshirib, yuklab o'rnatadi. */
    fun updateNow(c: Context, done: (() -> Unit)? = null) {
        val rel = available
        if (rel != null) { download(c, rel, done); return }
        check(c, force = true) { available?.let { download(c, it, done) } ?: done?.invoke() }
    }

    /** APK ni yuklab, o'rnatish oynasini ochadi (yoki ruxsat bo'lsa, so'ramasdan o'rnatadi). */
    fun download(c: Context, r: Release, done: (() -> Unit)? = null) {
        if (busy) return
        busy = true
        status = "Yuklanmoqda…"
        val ctx = c.applicationContext
        progress(ctx, "Yuklanmoqda…", true)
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
                (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NID)
            } catch (e: Exception) {
                status = "Yuklab bo'lmadi: ${e.message ?: "xato"}"
                progress(ctx, "Yuklab bo'lmadi. Internetni tekshirib, qayta urinib ko'ring.", false)
            } finally {
                busy = false
                done?.let { Handler(Looper.getMainLooper()).post(it) }
            }
        }.start()
    }

    fun notify(c: Context, title: String, text: String, intent: Intent? = null) {
        val pi = PendingIntent.getActivity(c, 7, intent ?: Intent(c, MainActivity::class.java).putExtra("update", true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        channel(c)
        val n = Notification.Builder(c, CH_UPD)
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
            PackageInstaller.STATUS_FAILURE_ABORTED -> { Updater.status = "Bekor qilindi. Brauzer orqali o'rnating"; Updater.failed = true }
            else -> { Updater.status = "O'rnatilmadi. Brauzer orqali o'rnating"; Updater.failed = true }
        }
    }
}

/** Fon rejimida har soatda yangi versiyani tekshiradi (ilova yopiq bo'lsa ham). */
class UpdateJob : android.app.job.JobService() {
    override fun onStartJob(p: android.app.job.JobParameters): Boolean {
        try { TrackerService.revive(this) } catch (e: Exception) { }
        Updater.check(this) { jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: android.app.job.JobParameters) = true

    companion object {
        fun schedule(c: Context) {
            val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as android.app.job.JobScheduler
            if (js.getPendingJob(77) != null) return
            js.schedule(android.app.job.JobInfo.Builder(77, android.content.ComponentName(c, UpdateJob::class.java))
                .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(3_600_000L)
                .setPersisted(true)
                .build())
        }
    }
}
