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

    private val tick = object : Runnable {
        override fun run() {
            minuteTick()
            handler.postDelayed(this, 60_000)
        }
    }

    private var fgPkg: String? = null
    private var evFrom = System.currentTimeMillis() - 60_000L
    private var usageCache: Map<String, Long> = emptyMap()
    private var usageAt = 0L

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

        val child = Guard.child(this)
        val reason: String? = when {
            child && Guard.protectedScreen(cls) && !Guard.unlocked(this) -> "protect"
            Guard.blockAll(this) && !Guard.alwaysAllowed(this, pkg) && !Guard.unlocked(this) -> "all"
            else -> appRule(pkg, now)
        }
        if (reason != null && Settings.canDrawOverlays(this)) {
            startActivity(Intent(this, BlockActivity::class.java).putExtra("pkg", pkg).putExtra("mode", reason)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }
    }

    /** Ilova limiti bo'yicha bloklash kerakmi ("app" yoki null). */
    private fun appRule(pkg: String, now: Long): String? {
        val p = Store.prefs(this)
        val rule = Guard.rule(this, pkg)
        if (rule == 0) return null
        if (p.getLong("snooze_$pkg", 0L) > now) return null
        val block = when (rule) {
            -2 -> true
            -1 -> {
                val c = Calendar.getInstance()
                c.get(Calendar.HOUR_OF_DAY) in 8..18 && c.get(Calendar.DAY_OF_WEEK) in Calendar.MONDAY..Calendar.FRIDAY
            }
            else -> {
                if (now - usageAt > 20_000L) {
                    usageCache = UsageHelper.query(this, Store.dayStart(now), now).apps.associate { it.pkg to it.ms }
                    usageAt = now
                }
                (usageCache[pkg] ?: 0L) >= rule * 60_000L
            }
        }
        return if (block) "app" else null
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createChannels()
        lastPoint = Store.last(this)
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
        try {
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(1, n)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        Store.prefs(this).edit().putBoolean("on", true).apply()
        val stepSensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        Store.prefs(this).edit().putBoolean("has_step_sensor", stepSensor != null).apply()
        stepSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 20_000L, 0f, this)
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 60_000L, 0f, this)
        } catch (e: Exception) { /* ruxsat yo'q yoki provayder mavjud emas */ }
        if (!unlockReg) {
            registerReceiver(unlock, android.content.IntentFilter(Intent.ACTION_USER_PRESENT))
            unlockReg = true
        }
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 60_000)
        handler.removeCallbacks(guard)
        handler.postDelayed(guard, 2000)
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
        sm.unregisterListener(this)
        try { lm.removeUpdates(this) } catch (e: Exception) { }
        super.onDestroy()
    }

    // ---------- qadamlar ----------
    override fun onSensorChanged(e: SensorEvent) {
        val v = e.values[0]
        val now = System.currentTimeMillis()
        val p = Store.prefs(this)
        val key = Store.dayKey()
        if (!p.contains("base_$key")) p.edit().putFloat("base_$key", v).apply()
        p.edit().putInt("steps_$key", (v - p.getFloat("base_$key", v)).toInt()).apply()

        if (winSteps < 0 || now - winTime > 5 * 60_000L) { winSteps = v; winTime = now }
        if (v - winSteps >= 40) {          // 5 daqiqada 40+ qadam = haqiqiy yurish
            lastMove = now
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
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val sitMin = p.getInt("sitMin", 30)
        val idle = (now - lastMove) / 60_000

        if (idle >= 2) {
            val k = "sit_" + Store.dayKey()
            p.edit().putInt(k, p.getInt(k, 0) + 1).apply()
        }
        val cal = Calendar.getInstance()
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
        if (hm % 5 == 0 && UsageHelper.hasAccess(this)) checkLimits(p, dk)
        if (hm % 30 == 0) Updater.check(this)   // o'zi soatiga bir marta tekshiradi
        if (hm % 2 == 0 && Family.role(this) == "parent" && Family.configured(this))
            Thread { try { val l = Family.fetchChildren(this); Family.children = l; Family.checkAlerts(this, l) } catch (e: Exception) { } }.start()
        if (Family.role(this) == "child" && Family.configured(this))
            Thread { try { Family.pullControls(this) } catch (e: Exception) { } }.start()
        if (hm % 5 == 0 && Family.role(this) == "child" && Family.configured(this))
            Thread { try { Family.push(this) } catch (e: Exception) { } }.start()
        // faol daqiqalar: daqiqasiga 80+ qadam = o'rtacha jadallikdagi yurish (JSST hisobiga kiradi)
        val stepsNow = p.getInt("steps_$dk", 0)
        if (stepsAtTick in 0..stepsNow && stepsNow - stepsAtTick >= 80)
            p.edit().putInt("active_$dk", p.getInt("active_$dk", 0) + 1).apply()
        stepsAtTick = stepsNow

        // 20-20-20: ekranga 20 daqiqa uzluksiz qaralsa, ko'zga dam
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        if (pm.isInteractive) eyeRun++ else eyeRun = 0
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

    private fun createChannels() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH_BG, "Fon rejimi", NotificationManager.IMPORTANCE_LOW))
        val ch = NotificationChannel(CH_ALERT, "Salomatlik eslatmalari", NotificationManager.IMPORTANCE_HIGH)
        ch.enableVibration(true)
        nm.createNotificationChannel(ch)
    }

    companion object {
        const val CH_BG = "bg"
        const val CH_ALERT = "alert"
        fun start(c: Context): Boolean {
            val ok = c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                c.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!ok) return false
            return try { c.startForegroundService(Intent(c, TrackerService::class.java)); true } catch (e: Exception) { false }
        }
        fun stop(c: Context) {
            Store.prefs(c).edit().putBoolean("on", false).apply()
            c.stopService(Intent(c, TrackerService::class.java))
        }
    }
}
