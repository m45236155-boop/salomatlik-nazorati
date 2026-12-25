package uz.sogliq.nazorat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.provider.Settings
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.Calendar

class TrackerService : Service(), SensorEventListener, LocationListener {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var sm: SensorManager
    private lateinit var lm: LocationManager

    private var lastMove = System.currentTimeMillis()
    private var winSteps = -1f
    private var winTime = 0L
    private var lastRemind = 0L
    private var lastPoint: Store.Pt? = null
    private var stepsAtTick = -1
    private var eyeRun = 0
    private lateinit var steps: Steps
    private var lastTick = 0L
    private val due = HashMap<String, Long>()

    /** [min] daqiqada bir marta true. Telefon uxlab, daqiqalar tashlab ketilsa ham navbat yo'qolmaydi. */
    private fun every(key: String, min: Int, now: Long): Boolean {
        if (now - (due[key] ?: 0L) < min * 60_000L - 5_000L) return false
        due[key] = now
        return true
    }

    private val tick = object : Runnable {
        override fun run() {
            minuteTick()
            handler.postDelayed(this, 60_000)
        }
    }

    private var fgPkg: String? = null
    private var evFrom = System.currentTimeMillis() - 60_000L
    private val guard = object : Runnable {
        override fun run() {
            try { guardTick() } catch (e: Exception) { }
            handler.postDelayed(this, 2000)
        }
    }

    private var fgCls: String? = null
    private var evInit = false

    private fun guardTick() {
        if (!UsageHelper.hasAccess(this)) return
        val now = System.currentTimeMillis()
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        if (!evInit) { evFrom = now - 10 * 60_000L; evInit = true }
        // hodisalar bir necha soniya kechikib keladi: oxirgi ko'rilgan hodisadan davom etamiz, "hozir"dan emas
        val ev = usm.queryEvents(evFrom, now)
        val e = UsageEvents.Event()
        var lastTs = evFrom
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) { fgPkg = e.packageName; fgCls = e.className }
            if (e.timeStamp > lastTs) lastTs = e.timeStamp
        }
        evFrom = maxOf(lastTs + 1, now - 60_000L)
        val pkg = fgPkg ?: return
        if (pkg == packageName) return
        val cls = fgCls

        if (GuardAccessibility.running) return          // maxsus imkoniyatlar xizmati o'zi tezroq bloklaydi
        Guard.decide(this, pkg, fgCls, now)?.let { Guard.block(this, pkg, it) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createChannels()
        lastPoint = Store.last(this)
        steps = Steps(Store.prefs(this))
        // xizmat qayta ishga tushsa, "o'tirgan vaqt" noldan boshlanmasin
        val moved = Store.prefs(this).getLong("moved_at", 0L)
        if (System.currentTimeMillis() - moved in 0..3 * 3_600_000L) lastMove = moved
    }

    /** Xizmat turlari: joylashuv ruxsati ilova ochilgandagina to'liq ishlaydi, shuning uchun zaxira turlar ham bor. */
    private fun goForeground(n: Notification): Boolean {
        if (Build.VERSION.SDK_INT < 29) { startForeground(1, n); return true }
        val loc = hasLocation(this); val act = hasActivity(this)
        val L = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        val tries = if (Build.VERSION.SDK_INT >= 34) {
            val H = ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
            listOfNotNull((L or H).takeIf { loc && act }, L.takeIf { loc }, H.takeIf { act }, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else listOf(L)
        for (t in tries) try { startForeground(1, n, t); return true } catch (e: Exception) { }
        return false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notification.Builder(this, CH_BG)
            .setSmallIcon(R.drawable.ic_stat).setColor(Ui.GREEN)
            .setContentTitle("Salomatlik nazorati ishlayapti")
            .setContentText(if (Family.role(this) == "child") "Ota-ona bilan ulangan: qadam, ekran vaqti va joylashuv ulashilmoqda"
                            else "Harakat va joylashuv kuzatilmoqda")
            .setContentIntent(openApp())
            .setOngoing(true)
            .build()
        if (!goForeground(n)) { stopSelf(); return START_NOT_STICKY }

        Store.prefs(this).edit().putBoolean("on", true).apply()
        val stepSensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        Store.prefs(this).edit().putBoolean("has_step_sensor", stepSensor != null).apply()
        // ruxsat keyin berilgan bo'lishi mumkin: sensor har safar qaytadan ulanadi
        steps.save(System.currentTimeMillis()); sm.unregisterListener(this)
        stepSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 20_000L, 0f, this)
        } catch (e: Exception) { /* ruxsat yo'q yoki provayder mavjud emas */ }
        try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 60_000L, 0f, this) } catch (e: Exception) { }
        if (!unlockReg) {
            registerReceiver(unlock, android.content.IntentFilter(Intent.ACTION_USER_PRESENT))
            unlockReg = true
        }
        handler.removeCallbacks(tick)
        // uyg'otgich orqali kelgan bo'lsa (telefon uxlab, daqiqalar o'tkazib yuborilgan), darhol hisoblaymiz
        if (lastTick > 0L && System.currentTimeMillis() - lastTick >= 60_000L) handler.post(tick) else handler.postDelayed(tick, 60_000)
        handler.removeCallbacks(guard)
        handler.postDelayed(guard, 2000)
        WakeReceiver.schedule(this)
        return START_STICKY
    }

    private var unlockReg = false
    private val unlock = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { Reminders.onUnlock(c) }
    }

    override fun onDestroy() {
        if (unlockReg) { try { unregisterReceiver(unlock) } catch (e: Exception) { }; unlockReg = false }
        handler.removeCallbacks(tick)
        handler.removeCallbacks(guard)
        steps.save(System.currentTimeMillis())
        sm.unregisterListener(this)
        try { lm.removeUpdates(this) } catch (e: Exception) { }
        super.onDestroy()
    }

    // ---------- qadamlar ----------
    override fun onSensorChanged(e: SensorEvent) {
        val v = e.values[0]
        val now = System.currentTimeMillis()
        steps.onSensor(v, now, now - android.os.SystemClock.elapsedRealtime())

        if (winSteps < 0 || v < winSteps || now - winTime > 5 * 60_000L) { winSteps = v; winTime = now }
        if (v - winSteps >= 40) {          // 5 daqiqada 40+ qadam = haqiqiy yurish
            lastMove = now
            Store.prefs(this).edit().putLong("moved_at", now).apply()
            winSteps = v; winTime = now
        }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    // ---------- joylashuv ----------
    private var lastGpsFix = 0L

    override fun onLocationChanged(l: Location) {
        val acc = if (l.hasAccuracy()) l.accuracy else 999f
        if (acc > 35f) return                                           // noaniq nuqta
        val now = System.currentTimeMillis()
        if (l.provider == LocationManager.GPS_PROVIDER) lastGpsFix = now
        else if (now - lastGpsFix < 120_000L) return                    // GPS bor bo'lsa, tarmoqqa ishonmaymiz
        val pt = Store.Pt(now, l.latitude, l.longitude, acc)
        val lp = lastPoint
        if (lp != null) {
            val d = Store.meters(lp, pt)
            val dt = ((now - lp.t) / 1000.0).coerceAtLeast(1.0)
            if (d / dt > 40.0) return                                   // imkonsiz sakrash
            // aniqlik doirasidagi siljish — harakat emas
            if (d < maxOf(15f, lp.acc + acc) && now - lp.t < 5 * 60_000L) return
        }
        run {
            Store.add(this, pt)
            lastPoint = pt
        }
    }
    @Deprecated("eski API") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}

    // ---------- eslatma ----------
    private fun minuteTick() {
        val now = System.currentTimeMillis()
        val p = Store.prefs(this)
        p.edit().putLong("tick_at", now).apply()
        steps.save(now)
        // telefon uxlab qolsa, bir nechta daqiqa birdan o'tadi
        val gap = if (lastTick > 0L) ((now - lastTick + 30_000L) / 60_000L).toInt().coerceIn(1, 60) else 1
        lastTick = now
        WakeReceiver.schedule(this)
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        val sitMin = p.getInt("sitMin", 30)
        val idle = (now - lastMove) / 60_000

        val cal = Calendar.getInstance()
        // uyqu "o'tirgan vaqt"ga kirmaydi: kechasi (23–7) faqat telefon ishlatilayotgan yoki smena paytida sanaladi
        val awake = cal.get(Calendar.HOUR_OF_DAY) in 7..22 || pm.isInteractive || Schedule.atWork(this, now)
        if (idle >= 2 && awake) {
            val k = "sit_" + Store.dayKey()
            p.edit().putInt(k, p.getInt(k, 0) + minOf(gap, idle.toInt())).apply()
        }
        val hm = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val dk = Store.dayKey()
        if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && hm >= 19 * 60 && !p.getBoolean("wrep_$dk", false)) {
            p.edit().putBoolean("wrep_$dk", true).apply()
            notifyUser(6, "Haftalik hisobot 📊", Weekly.text(this))
        }
        if (hm >= 18 * 60 + 30 && !p.getBoolean("rep_$dk", false)) {
            p.edit().putBoolean("rep_$dk", true).apply()
            eveningReport(p, dk)
        }
        if (UsageHelper.hasAccess(this) && every("limits", 5, now)) checkLimits(p, dk)
        if (every("update", 30, now)) Updater.check(this)   // o'zi soatiga bir marta tekshiradi
        if (Family.role(this) == "parent" && Family.configured(this) && every("parent", 2, now))
            Thread { try { val l = Family.fetchChildren(this); Family.children = l; Family.checkAlerts(this, l) } catch (e: Exception) { } }.start()
        if (Family.role(this) == "child" && Family.configured(this))
            Thread { try { Family.pullControls(this) } catch (e: Exception) { } }.start()
        if (Family.role(this) == "child" && Family.configured(this) && every("push", 5, now))
            Thread { try { Family.push(this) } catch (e: Exception) { } }.start()
        // faol daqiqalar: daqiqasiga 80+ qadam = o'rtacha jadallikdagi yurish (JSST hisobiga kiradi)
        val stepsNow = p.getInt("steps_$dk", 0)
        if (stepsAtTick in 0..stepsNow) {
            val d = stepsNow - stepsAtTick
            val act = if (d >= 80 * gap) gap else if (gap > 1) d / 120 else 0
            if (act > 0) p.edit().putInt("active_$dk", p.getInt("active_$dk", 0) + act).apply()
        }
        stepsAtTick = stepsNow

        // 20-20-20: ekranga 20 daqiqa uzluksiz qaralsa, ko'zga dam
        if (pm.isInteractive && gap <= 2) eyeRun++ else eyeRun = 0
        if (p.getBoolean("eye_on", true) && eyeRun >= 20) {
            eyeRun = 0
            p.edit().putInt("eye_$dk", p.getInt("eye_$dk", 0) + 1).apply()
            notifyUser(4, "Ko'zlarga dam bering 👀", "20 soniya davomida 6 metr (20 fut) uzoqlikdagi narsaga qarang. Ko'zni bir necha marta yumib-oching.")
        }

        // ---- eslatmalar ish jadvaliga moslashgan (Schedule) ----
        val remind = Schedule.remindNow(this, now)
        val pr = Health.profile(this)

        // suv: ~1,5 soatda bir, me'yor sur'atidan orqada qolsa; "keyinroq" bosilgan bo'lsa — o'sha vaqtda
        if (p.getBoolean("water_on", true) && remind) {
            val goal = Health.waterGlasses(pr)
            val drunk = Health.water(this)
            val snoozeAt = p.getLong("snooze_water", 0L)
            val last = p.getLong("water_last", 0L).coerceAtLeast(p.getLong("water_rem", 0L))
            val behind = drunk < goal && drunk < goal * Schedule.progress(this, now) + 1
            if (!behind && snoozeAt in 1..now) p.edit().remove("snooze_water").apply()
            val snoozeDue = snoozeAt in 1..now
            if (behind && ((snoozeDue) || (snoozeAt <= now && now - last >= 90 * 60_000L))) {
                p.edit().putLong("water_rem", now).remove("snooze_water").apply()
                Reminders.fire(this, ReminderActivity.WATER, 0,
                    if (drunk == 0) "Bugun hali suv ichmadingiz! 💧" else "Suv ichish vaqti 💧", "Bugun $drunk / $goal stakan. Bir stakan suv iching.")
            }
        }

        // kam faollik: kunning 60% i o'tib, faol daqiqalar maqsadning yarmidan kam bo'lsa (kuniga 1 marta + "keyinroq")
        if (remind && p.getBoolean("active_on", true)) {
            val goal = Health.activeGoal(pr)
            val act = p.getInt("active_$dk", 0)
            val snoozeAt = p.getLong("snooze_active", 0L)
            val due = (!p.getBoolean("act_rem_$dk", false) && snoozeAt <= now) || snoozeAt in 1..now
            if (Schedule.progress(this, now) >= 0.6f && act < goal / 2 && due && idle >= 10) {
                p.edit().putBoolean("act_rem_$dk", true).remove("snooze_active").apply()
                Reminders.fire(this, ReminderActivity.ACTIVE, 0, "Bugun faollik kam 🚶", "Faol daqiqalar: $act / $goal. 10 daqiqa tez yuring.")
            }
        }

        // ko'p o'tirish
        val idleReal = (now - maxOf(lastMove, p.getLong("moved_at", 0L))) / 60_000
        if (remind && idleReal >= sitMin && now - lastRemind >= 10 * 60_000L && p.getLong("snooze_sit", 0L) <= now) {
            lastRemind = now
            Reminders.fire(this, ReminderActivity.SIT, idleReal.toInt(), "Ko'p o'tirdingiz! 🪑",
                "$idleReal daqiqadan beri harakatsizsiz. 1–3 daqiqa turing va cho'ziling.",
                strong = now - p.getLong("sit_popup", 0L) >= 30 * 60_000L)
        }
    }

    private fun notifyUser(id: Int, title: String, text: String) {
        val n = Notification.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat).setColor(Ui.GREEN)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(id, n)
    }

    private fun eveningReport(p: android.content.SharedPreferences, dk: String) {
        val start = Store.dayStart(System.currentTimeMillis())
        val km = Store.walkedKm(this, start)
        var screen = ""
        if (UsageHelper.hasAccess(this)) {
            val r = UsageHelper.query(this, start, System.currentTimeMillis())
            screen = "\nEkran vaqti: ${UsageHelper.fmt(r.apps.sumOf { it.ms })}, qulf ${r.unlocks} marta ochildi."
        }
        notifyUser(3, "Bugungi hisobot",
            "Qadam: ${p.getInt("steps_$dk", 0)}\nYurgan masofa: ${"%.1f".format(km)} km\n" +
            "Harakatsiz vaqt: ${UsageHelper.fmt(p.getInt("sit_$dk", 0) * 60_000L)}" + screen)
    }

    private fun checkLimits(p: android.content.SharedPreferences, dk: String) {
        val limits = p.all.filterKeys { it.startsWith("limit_") }
        if (limits.isEmpty()) return
        val r = UsageHelper.query(this, Store.dayStart(System.currentTimeMillis()), System.currentTimeMillis())
        for (a in r.apps) {
            val lim = (limits["limit_" + a.pkg] as? Int) ?: continue
            if (lim <= 0) continue
            val nk = "limn_${a.pkg}_$dk"
            if (a.ms >= lim * 60_000L && !p.getBoolean(nk, false)) {
                p.edit().putBoolean(nk, true).apply()
                notifyUser(1000 + (a.pkg.hashCode() and 0xfff), "${a.label}: limit tugadi",
                    "Bugun ${UsageHelper.fmt(a.ms)} foydalandingiz (limit $lim daqiqa). Telefonni qo'ying.")
            }
        }
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun createChannels() = channels(this)

    companion object {
        const val CH_BG = "bg"
        const val CH_ALERT = "alert"

        /** Bildirishnoma kanallari kuzatuv yoqilmasdan ham kerak bo'lishi mumkin. */
        fun channels(c: Context) {
            val nm = c.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CH_BG, "Fon rejimi", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Salomatlik eslatmalari", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
        }
        private fun has(c: Context, perm: String) = c.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
        fun hasLocation(c: Context) = has(c, android.Manifest.permission.ACCESS_FINE_LOCATION) || has(c, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        fun hasActivity(c: Context) = Build.VERSION.SDK_INT < 29 || has(c, android.Manifest.permission.ACTIVITY_RECOGNITION)

        /** Joylashuv yoki qadam ruxsatidan bittasi yetarli: eslatmalar va qadam xaritasiz ham ishlaydi. */
        fun start(c: Context): Boolean {
            if (!hasLocation(c) && !hasActivity(c)) return false
            return try { c.startForegroundService(Intent(c, TrackerService::class.java)); true } catch (e: Exception) { false }
        }
        /** Xizmat so'nggi 5 daqiqada ishlaganmi (eslatmalar shu xizmatdan chiqadi). */
        fun alive(c: Context) = System.currentTimeMillis() - Store.prefs(c).getLong("tick_at", 0L) < 5 * 60_000L

        /** Kuzatuv yoqilgan, lekin xizmatni tizim to'xtatib qo'ygan bo'lsa — qayta ishga tushiradi. */
        fun revive(c: Context) {
            if (Store.prefs(c).getBoolean("on", false) && !alive(c)) start(c)
        }
        fun stop(c: Context) {
            Store.prefs(c).edit().putBoolean("on", false).apply()
            c.stopService(Intent(c, TrackerService::class.java))
            WakeReceiver.cancel(c)
        }
    }
}

/**
 * Telefon chuqur uyquga ketganda ham kuzatuvni ~10 daqiqada bir uyg'otadi. Busiz ekran o'chiq turganda
 * eslatmalar kechikar, tizim xizmatni to'xtatsa esa u ilova ochilguncha qaytmas edi.
 */
class WakeReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (!Store.prefs(c).getBoolean("on", false)) return
        TrackerService.start(c)
        schedule(c)
    }
    companion object {
        private fun pi(c: Context) = PendingIntent.getBroadcast(c, 60, Intent(c, WakeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun schedule(c: Context) = try {
            (c.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager)
                .setAndAllowWhileIdle(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, android.os.SystemClock.elapsedRealtime() + 10 * 60_000L, pi(c))
        } catch (e: Exception) { }
        fun cancel(c: Context) = (c.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager).cancel(pi(c))
    }
}
