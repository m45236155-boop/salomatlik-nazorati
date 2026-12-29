package uz.sogliq.nazorat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import uz.sogliq.nazorat.Ui.card
import uz.sogliq.nazorat.Ui.dp
import uz.sogliq.nazorat.Ui.iconBadge
import uz.sogliq.nazorat.Ui.lp
import uz.sogliq.nazorat.Ui.pill
import uz.sogliq.nazorat.Ui.primaryButton
import uz.sogliq.nazorat.Ui.roundClip
import uz.sogliq.nazorat.Ui.squareButton
import uz.sogliq.nazorat.Ui.text
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var content: FrameLayout
    private lateinit var navBar: LinearLayout
    private var statusInset = 0
    private var tab = 0
    private var dayOffset = 0
    private var sub = ""                 // Salomatlik ichidagi sahifa: guide / work / weight
    private var calMonth = 0              // Hafta: kalendar oyi (0 = joriy)
    private var selDay = 0L               // Hafta: tanlangan kun
    private var wRange = 90               // Vazn: necha kunlik grafik
    private var lastPageKey = ""
    private var map: MapView? = null
    private var myLoc: MyLocationNewOverlay? = null
    private val familyMaps = mutableListOf<MapView>()
    private val drafts = HashMap<String, String>()   // Oila: yozib turilgan maydonlar sahifa yangilanganda o'chmasin
    private var familySeen = ""
    private var fresh = true
    private var wantTracking = false                 // ruxsat berilishi bilan kuzatuv yoqilsin
    private val tf = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val df = SimpleDateFormat("d-MMMM, EEEE", Locale("uz"))

    private val refresher = object : Runnable {
        override fun run() {
            if (tab == 4) loadFamily() else if (tab != 2 && content.touchables.none { it.isPressed }) render()
            handler.postDelayed(this, if (tab == 4) 60_000 else 30_000)
        }
    }

    override fun onCreate(b: Bundle?) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar) // ochilish ekranidan keyin oddiy ko'rinish
        super.onCreate(b)
        val cfg = Configuration.getInstance()
        cfg.userAgentValue = packageName
        cfg.osmdroidBasePath = File(cacheDir, "osm")
        cfg.osmdroidTileCache = File(cacheDir, "osm/tiles")

        // Shaffof status bar: rangli sarlavha ekran tepasigacha chiqadi
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val sid = resources.getIdentifier("status_bar_height", "dimen", "android")
        statusInset = if (sid > 0) resources.getDimensionPixelSize(sid) else dp(24)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(View(this).apply { setBackgroundColor(Color.parseColor("#E7EEEC")) }, lp(h = 1))
        navBar = LinearLayout(this).apply { setBackgroundColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
        root.addView(navBar, lp(h = dp(66)))
        setContentView(root)

        b?.let { tab = it.getInt("tab"); sub = it.getString("sub") ?: ""; dayOffset = it.getInt("dayOffset"); calMonth = it.getInt("calMonth"); selDay = it.getLong("selDay"); wRange = it.getInt("wRange", 90) }
        TrackerService.channels(this)
        if (b == null && !Store.prefs(this).getBoolean("perm_asked", false)) askPermissions(false)
        if (b == null && intent?.getIntExtra("tab", -1) == 4) tab = 4
        render()
        if (tab == 4) loadFamily()
        UpdateJob.schedule(this)
        try { FamilyJob.schedule(this) } catch (e: Exception) { }
        if (b == null && intent?.getBooleanExtra("do_update", false) == true) startUpdate()
        else Updater.check(this, force = b == null) { render() }
    }

    override fun onSaveInstanceState(o: Bundle) {
        super.onSaveInstanceState(o)
        o.putInt("tab", tab); o.putString("sub", sub); o.putInt("dayOffset", dayOffset)
        o.putInt("calMonth", calMonth); o.putLong("selDay", selDay); o.putInt("wRange", wRange)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        if (i.getIntExtra("tab", -1) == 4) { open(4); loadFamily() }
        else if (i.getBooleanExtra("do_update", false)) startUpdate()
        else if (i.getBooleanExtra("update", false)) open(0)
    }

    private fun open(t: Int, s: String = "") { tab = t; sub = s; dayOffset = 0; render() }

    /** Bildirishnomadagi "Yangilash" tugmasi. */
    private fun startUpdate() {
        tab = 0; sub = ""
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Yangilash uchun \"noma'lum ilovalarni o'rnatish\" ruxsatini bering, keyin orqaga qayting", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            Store.prefs(this).edit().putBoolean("upd_pending", true).apply()
            return
        }
        Updater.updateNow(this) { render() }
        render()
    }
    override fun onResume() {
        super.onResume()
        val p = Store.prefs(this)
        if (p.getBoolean("upd_pending", false) && packageManager.canRequestPackageInstalls()) {
            p.edit().putBoolean("upd_pending", false).apply(); Updater.updateNow(this) { render() }
        }
        // ilova ochilganda xizmat qayta chaqiriladi: fonda yo'qotgan joylashuv huquqini shu payt qaytarib oladi
        if (p.getBoolean("on", false)) {
            val dead = !TrackerService.alive(this)
            if (TrackerService.start(this) && dead) p.edit().putLong("tick_at", System.currentTimeMillis()).apply()
        }
        familyMaps.forEach { it.onResume() }; map?.onResume()
        if (hasLocation()) myLoc?.enableMyLocation()
        handler.removeCallbacks(refresher)
        if (fresh) handler.postDelayed(refresher, 30_000) else { if (tab == 4) render(); handler.post(refresher) }
        fresh = false
    }

    override fun onPause() {
        super.onPause()
        familyMaps.forEach { it.onPause() }; map?.onPause(); myLoc?.disableMyLocation()
        handler.removeCallbacks(refresher)
    }

    private fun hasLocation() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun missingPermissions(): List<String> {
        val perms = mutableListOf<String>()
        if (!hasLocation()) { perms.add(Manifest.permission.ACCESS_FINE_LOCATION); perms.add(Manifest.permission.ACCESS_COARSE_LOCATION) }
        if (!TrackerService.hasActivity(this)) perms.add(Manifest.permission.ACTIVITY_RECOGNITION)
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        return perms
    }

    /** Ruxsat so'raydi. Ilgari butunlay rad etilgan bo'lsa tizim oynasi chiqmaydi, shuning uchun ilova sozlamalarini ochamiz. */
    private fun askPermissions(byUser: Boolean = true) {
        val missing = missingPermissions()
        if (missing.isEmpty()) return
        val p = Store.prefs(this)
        if (byUser && p.getBoolean("perm_asked", false) && missing.none { shouldShowRequestPermissionRationale(it) }) {
            Toast.makeText(this, "\"Ruxsatlar\" bo'limini ochib, joylashuv, jismoniy faollik va bildirishnomalarga ruxsat bering", Toast.LENGTH_LONG).show()
            appSettings(); return
        }
        requestPermissions(missing.toTypedArray(), 1)
    }

    private fun appSettings() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    /** Ba'zi telefonlarda tizim sahifasi bo'lmasligi mumkin: ilova yiqilmasin, umumiy sozlamalar ochilsin. */
    private fun openSettings(i: Intent) {
        try { startActivity(i) } catch (e: Exception) { try { appSettings() } catch (e: Exception) { } }
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(c, p, r)
        if (r.isNotEmpty()) Store.prefs(this).edit().putBoolean("perm_asked", true).apply()
        val anyTracking = hasLocation() || TrackerService.hasActivity(this)
        if (anyTracking && (wantTracking || Store.prefs(this).getBoolean("on", false))) TrackerService.start(this)
        wantTracking = false
        if (tab != 2 || hasLocation()) render()
        handler.postDelayed({ render() }, 600)
    }

    private fun setTracking(on: Boolean) {
        if (!on) {
            if (Guard.needsPin(this)) { askPin("Kuzatuvni o'chirish uchun ota-ona PIN kodi kerak") { TrackerService.stop(this); render() }; render(); return }
            TrackerService.stop(this)
        } else if (!TrackerService.start(this)) { wantTracking = true; askPermissions(); render(); return }
        handler.postDelayed({ render() }, 500)
    }

    private fun parentOf(s: String) = if (s == "work") "settings" else ""

    private fun goBack() { sub = parentOf(sub); render() }

    @Deprecated("eski API")
    override fun onBackPressed() {
        when {
            sub.isNotEmpty() -> goBack()
            tab != 0 || dayOffset != 0 -> open(0)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun dayStart() = Store.dayStart(System.currentTimeMillis()) + dayOffset * 86_400_000L

    private fun render() {
        val start = dayStart()
        // eski xaritani har doim yopamiz, aks holda GPS orqa fonda ishlab, batareyani yeydi
        map?.onPause(); myLoc?.disableMyLocation(); myLoc = null; map = null
        familyMaps.forEach { it.onPause() }; familyMaps.clear()
        // aylantirish joyini saqlaymiz: "+" bosilganda yoki avtomatik yangilanganda sahifa tepaga qochmasin
        val pageKey = "$tab/$sub/$dayOffset/$calMonth"
        val old = content.getChildAt(0) as? ScrollView
        val keepY = pageKey == lastPageKey && old != null
        lastPageKey = pageKey
        val v = when (tab) {
            0 -> when (sub) { "guide" -> guideView(); "work" -> workView(); "weight" -> weightView(); "settings" -> settingsView(); else -> healthView(start) }
            1 -> phoneView(start)
            2 -> mapView(start)
            3 -> weekView()
            5 -> fitnessView()
            else -> familyView()
        }
        if (keepY && v is ScrollView && v.childCount == 1) {
            // o'sha sahifa: eski ScrollView qoladi, faqat ichidagi mazmun almashadi — joy saqlanadi, ekran sakramaydi
            val inner = v.getChildAt(0)
            v.removeAllViews()
            val y = old!!.scrollY
            old.removeAllViews()
            old.addView(inner)
            old.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    old.viewTreeObserver.removeOnPreDrawListener(this)
                    if (old.scrollY != y) old.scrollTo(0, y)
                    return true
                }
            })
        } else {
            content.removeAllViews()
            content.addView(v)
        }
        renderNav()
    }

    // ---------------- umumiy qismlar ----------------

    private fun renderNav() {
        navBar.removeAllViews()
        // tab raqamlari o'zgarmaydi (5 = Fitnes), faqat ko'rinish tartibi
        val items = listOf(Triple(0, "Asosiy", R.drawable.ic_heart), Triple(5, "Fitnes", R.drawable.ic_fitness),
            Triple(1, "Telefon", R.drawable.ic_phone), Triple(2, "Xarita", R.drawable.ic_map),
            Triple(3, "Hisobot", R.drawable.ic_chart), Triple(4, "Oila", R.drawable.ic_family))
        items.forEach { (i, name, icon) ->
            val on = i == tab
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                isClickable = true
                contentDescription = name; isSelected = on
                background = Ui.press(Color.WHITE, dp(14).toFloat())
                // shu tabni qayta bossangiz: bugungi kunga va sahifa boshiga qaytadi
                setOnClickListener {
                    if (tab == i && sub.isEmpty() && dayOffset == 0) (content.getChildAt(0) as? ScrollView)?.smoothScrollTo(0, 0)
                    else { if (tab == i) dayOffset = 0; tab = i; sub = ""; render(); if (i == 4) loadFamily() }
                }
            }
            val ic = ImageView(this).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(if (on) Ui.GREEN else Ui.NAV_OFF)
                setPadding(dp(14), dp(3), dp(14), dp(3))
                if (on) background = Ui.rounded(Ui.TINT_GREEN, dp(14).toFloat())
            }
            col.addView(ic, LinearLayout.LayoutParams(dp(50), dp(28)))
            col.addView(text(name, 11f, if (on) Ui.GREEN_D else Ui.NAV_OFF, on).apply { gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0) })
            navBar.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    /** Gradientli sarlavha: kichik yozuv, katta sarlavha, izoh, sana tugmalari. */
    private fun header(colors: IntArray, kicker: String, title: String, sub: String, bottomPad: Int,
                       dateNav: Boolean = true, hero: Boolean = false, settings: Boolean = false): FrameLayout {
        val fl = FrameLayout(this).apply {
            background = Ui.gradient(colors)
            setPadding(dp(20), statusInset + dp(14), dp(20), dp(bottomPad))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        if (this.sub.isNotEmpty()) top.addView(circleBtn(R.drawable.ic_left, "Orqaga") { goBack() }.apply { (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(12) })
        top.addView(text(kicker, 14f, Color.parseColor("#E6FFFFFF")), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (dateNav) {
            if (dayOffset < 0) top.addView(text("Bugunga", 13f, Color.WHITE, true).apply {
                background = Ui.rounded(Color.parseColor("#33FFFFFF"), dp(20).toFloat()); gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener { dayOffset = 0; render() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply { rightMargin = dp(8) })
            top.addView(circleBtn(R.drawable.ic_left, "Oldingi kun") { dayOffset--; render() })
            top.addView(circleBtn(R.drawable.ic_right, "Keyingi kun") { if (dayOffset < 0) { dayOffset++; render() } }.apply {
                alpha = if (dayOffset < 0) 1f else 0.45f
                (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(8)
            })
        }
        if (settings) top.addView(circleBtn(R.drawable.ic_settings, "Sozlamalar") { this@MainActivity.sub = "settings"; render() }.apply { (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(8) })
        // Florvo guli: bosh sahifalarda, o'ng yuqori burchakda (o'tgan kunlarda o'rnini "Bugunga" tugmasi oladi)
        if (this.sub.isEmpty() && (!dateNav || dayOffset == 0)) top.addView(Florvo.button(this), LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(8) })
        col.addView(top)
        col.addView(text(title, 26f, Color.WHITE, true).apply { setPadding(0, dp(10), 0, 0) })
        col.addView(text(sub, 14f, Color.parseColor("#F2FFFFFF")).apply { setPadding(0, dp(2), 0, 0) })
        fl.addView(col)
        if (hero) fl.addView(ImageView(this).apply { setImageResource(R.drawable.hero_walk) },
            FrameLayout.LayoutParams(dp(96), dp(84), Gravity.END or Gravity.BOTTOM).apply { bottomMargin = dp(bottomPad - 72) })
        return fl
    }

    private fun circleBtn(icon: Int, desc: String, onClick: () -> Unit) = FrameLayout(this).apply {
        contentDescription = desc
        background = Ui.press(Color.parseColor("#33FFFFFF"), dp(20).toFloat())
        addView(ImageView(context).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(Color.WHITE) },
            FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        setOnClickListener { onClick() }
    }

    private fun dayTitle(start: Long) = if (dayOffset == 0) "Bugun" else if (dayOffset == -1) "Kecha" else df.format(Date(start))

    private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..10 -> "Xayrli tong ☀️"
        in 11..17 -> "Assalomu alaykum 👋"
        in 18..22 -> "Xayrli kech 🌙"
        else -> "Xayrli tun 🌙"
    }

    /** Sarlavha + ustiga chiqib turgan kartochkalar ro'yxati, hammasi aylantiriladi. */
    private fun page(head: View, overlap: Int, body: LinearLayout): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(head)
        body.setPadding(dp(14), 0, dp(14), dp(18))
        col.addView(body, lp(t = -dp(overlap)))
        return ScrollView(this).apply { isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER; addView(col) }
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipToPadding = false; clipChildren = false }

    private fun hint(t: String) = text(t, 12.5f, Ui.MUTED).apply { setPadding(dp(6), dp(4), dp(6), dp(8)); setLineSpacing(0f, 1.15f) }

    // ---------------- 1. Salomatlik ----------------
    // ---------------- sozlanish holati ----------------
    private class Need(val ok: Boolean, val title: String, val why: String, val button: String, val optional: Boolean = false, val fix: () -> Unit)

    /** Ilova to'liq ishlashi uchun kerakli hamma narsa bir ro'yxatda: bosh sahifa birinchisini, Sozlamalar hammasini ko'rsatadi. */
    private fun needs(): List<Need> {
        val pr = Reminders.problems(this)
        val pkg = Uri.parse("package:$packageName")
        val on = Store.prefs(this).getBoolean("on", false)
        return listOfNotNull(
            Need(on, "Kuzatuv", "Qadam, o'tirgan vaqt va eslatmalar shu yoqilganda ishlaydi.", "Yoqish") { setTracking(true) },
            if (android.os.Build.VERSION.SDK_INT >= 29) Need(TrackerService.hasActivity(this), "Jismoniy faollik ruxsati", "Busiz telefon qadamlaringizni sanay olmaydi.", "Ruxsat berish") { askPermissions() } else null,
            Need("notif" !in pr, "Bildirishnomalar", "O'chiq bo'lsa, suv va turish eslatmalari ko'rinmaydi.", "Yoqish") {
                if (android.os.Build.VERSION.SDK_INT >= 33 && missingPermissions().contains(Manifest.permission.POST_NOTIFICATIONS) &&
                    (!Store.prefs(this).getBoolean("perm_asked", false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) askPermissions()
                else openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            },
            Need("battery" !in pr, "Batareya cheklovi", "Telefon batareyani tejab ilovani to'xtatib qo'yadi, shunda qadam va eslatmalar to'xtaydi. Chiqqan oynada \"Ruxsat berish\" ni bosing.", "Tuzatish") {
                try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)) }
                catch (e: Exception) { openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            },
            Need(Health.profile(this) != null, "Profil", "Yosh, bo'y va vazn bo'yicha suv, uyqu va faollik me'yorlari sizga moslashadi.", "To'ldirish") { profileDialog(null) },
            Need(hasLocation(), "Joylashuv ruxsati", "Yurgan yo'lingiz xaritada chizilishi uchun kerak.", "Ruxsat berish") { askPermissions() },
            Need(UsageHelper.hasAccess(this), "Ilovalar statistikasi", "Ekran vaqti va uyqu shundan hisoblanadi. Ro'yxatdan \"Salomatlik nazorati\" ni topib yoqing.", "Ruxsat berish") {
                openSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            },
            if (Reminders.strongEnabled(this)) Need(Settings.canDrawOverlays(this), "To'liq ekran eslatma", "Eslatma boshqa ilova ustida ham ko'rinishi uchun \"Ustidan ko'rsatish\" ruxsati kerak.", "Ruxsat berish", true) {
                openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg))
            } else null)
    }

    private fun bigPill(t: String, fg: Int, bg: Int, f: () -> Unit) = pill(t, fg, bg).apply {
        textSize = 14f; gravity = Gravity.CENTER; background = Ui.press(bg, dp(22).toFloat()); minHeight = dp(44)
        setPadding(dp(18), dp(8), dp(18), dp(8)); setOnClickListener { f() }
    }

    /** Bosh sahifada faqat navbatdagi bitta qadam: bosdim, bo'ldi, keyingisi chiqadi. */
    private fun setupCard(): View? {
        val all = needs().filter { !it.optional }
        val next = all.firstOrNull { !it.ok } ?: return null
        val done = all.count { it.ok }
        val c = card()
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text("Ilovani sozlash", 13f, Ui.ORANGE_D, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(text("$done / ${all.size} tayyor", 13f, Ui.MUTED, true))
        })
        c.addView(LinearLayout(this).apply {
            all.forEachIndexed { i, _ -> addView(View(context).apply { background = Ui.rounded(if (i < done) Ui.GREEN else Color.parseColor("#DDE7E4"), dp(3).toFloat()) },
                LinearLayout.LayoutParams(0, dp(6), 1f).apply { rightMargin = if (i < all.size - 1) dp(4) else 0 }) }
        }, lp(t = dp(8), b = dp(12)))
        c.addView(text(if (next.title == "Kuzatuv") "Kuzatuvni yoqing" else next.title, 17f, Ui.TEXT, true))
        c.addView(text(next.why, 13.5f, Ui.MUTED).apply { setPadding(0, dp(3), 0, dp(12)); setLineSpacing(0f, 1.15f) })
        c.addView(LinearLayout(this).apply {
            addView(bigPill(next.button, Color.WHITE, Ui.GREEN_D, next.fix), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
            addView(bigPill("Hammasi", Ui.GREEN_D, Ui.TINT_GREEN) { sub = "settings"; render() })
        })
        return c
    }

    private fun num(v: Int) = "%,d".format(v).replace(',', ' ').replace('\u00A0', ' ')

    // ---------------- 1. Asosiy ----------------
    private fun healthView(start: Long): View {
        val p = Store.prefs(this)
        val key = Store.dayKey(start + 1000)
        val on = p.getBoolean("on", false)
        val steps = p.getInt("steps_$key", 0)
        val goal = Store.goal(this)
        val pr = Health.profile(this)
        val today = dayOffset == 0
        val body = column()

        Updater.available?.let { rel -> body.addView(updateCard(rel), lp(b = dp(12))) }
        if (Family.role(this) == "child" && today) body.addView(sosButton(), lp(b = dp(12)))

        // qadam halqasi
        val ringCard = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        ringCard.addView(RingView(this, steps / goal.toFloat(), num(steps), "/ ${num(goal)} qadam"), LinearLayout.LayoutParams(dp(130), dp(130)))
        val left = (goal - steps).coerceAtLeast(0)
        ringCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0)
            addView(text(when {
                left == 0 -> "Maqsad bajarildi! 🎉"
                !today -> "Maqsadning ${steps * 100 / goal}% i"
                steps == 0 && !on -> "Kuzatuv o'chiq"
                else -> "Yana ${num(left)} qadam"
            }, 17f, Ui.TEXT, true))
            // qolgan qadam necha daqiqalik yurish ekani: raqamdan ko'ra tushunarliroq (daqiqasiga ~100 qadam)
            addView(text(when {
                left == 0 -> "Ajoyib natija, shunday davom eting."
                !today -> "${num(left)} qadam yetmay qolgan."
                steps == 0 && !on -> "Qadam sanalishi uchun kuzatuvni yoqing."
                else -> "Bu taxminan ${((left + 50) / 100).coerceAtLeast(1)} daqiqa tez yurish."
            }, 13.5f, Ui.MUTED).apply { setPadding(0, dp(4), 0, 0); setLineSpacing(0f, 1.15f) })
            if (on && today) addView(pill("● Kuzatuv yoqilgan", Ui.GREEN_D, Ui.TINT_GREEN).apply { textSize = 12f }, lp(LinearLayout.LayoutParams.WRAP_CONTENT, t = dp(10)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(ringCard, lp(b = dp(12)))

        if (today) setupCard()?.let { body.addView(it, lp(b = dp(12))) }

        // suv va faol harakat
        body.addView(normsCard(pr, key), lp(b = dp(12)))

        // ikki kichik kartochka
        val grid = LinearLayout(this)
        grid.addView(mini(R.drawable.ic_sit, Ui.ORANGE, Ui.TINT_ORANGE, short(p.getInt("sit_$key", 0) * 60_000L), "O'tirgan vaqt"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { rightMargin = dp(6) })
        grid.addView(mini(R.drawable.ic_pin, Ui.MAP_BLUE, Ui.TINT_BLUE, "${"%.1f".format(Store.walkedKm(this, start))} km", "Yurilgan masofa"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = dp(6) })
        body.addView(grid, lp(b = dp(12)))

        body.addView(sleepCard(pr, start), lp(b = dp(12)))

        // kasb bo'yicha mashqlar
        val job = Guide.forProfession(pr?.profession ?: 10)
        val pose = job.exercises.firstNotNullOfOrNull { e -> Poses.forStep(e.name)?.takeIf { it.peak >= 0 } }
        if (today) body.addView(card().apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Ui.gradient(Ui.HEADERS[1], dp(22).toFloat())
            if (pose != null) addView(FrameLayout(context).apply {
                background = Ui.rounded(Color.WHITE, dp(16).toFloat())
                addView(PoseView(context).apply { hints = false; anim = pose; frame = pose.peak }, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER))
            }, LinearLayout.LayoutParams(dp(68), dp(68)).apply { rightMargin = dp(12) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("Kasbingizga mos mashqlar", 12.5f, Color.WHITE))
                addView(text(job.title, 17f, Color.WHITE, true))
                addView(text("${job.exercises.size} ta mashq va kunlik qoidalar", 12.5f, Color.WHITE))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_right); imageTintList = ColorStateList.valueOf(Color.WHITE) },
                LinearLayout.LayoutParams(dp(22), dp(22)))
            setOnClickListener { sub = "guide"; render() }
        }, lp(b = dp(12)))

        if (today && pr != null) body.addView(profileCard(pr), lp(b = dp(12)))
        if (today) body.addView(hint("💡 Telefonni cho'ntakda olib yuring: qadamni telefon sezadi."))

        return page(header(Ui.HEADERS[0], greeting(), dayTitle(start), df.format(Date(start)), 62, hero = true, settings = true), 44, body)
    }

    // ---------------- Sozlamalar ----------------
    private fun settingsView(): View {
        val p = Store.prefs(this)
        val body = column()
        fun title(t: String) = body.addView(text(t, 15f, Ui.MUTED, true).apply { setPadding(dp(6), dp(6), 0, dp(8)) })
        fun line(c: LinearLayout) = c.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, lp(h = dp(1)))
        fun stepper(c: LinearLayout, t: String, d: String, minus: () -> Unit, plus: () -> Unit) = c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8))
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(text(t, 14.5f, Ui.TEXT, true)); addView(text(d, 13f, Ui.MUTED)) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(squareButton("−") { minus(); render() }.apply { contentDescription = "$t: kamaytirish" })
            addView(squareButton("+") { plus(); render() }.apply { contentDescription = "$t: oshirish" })
        })

        // ruxsatlar holati
        val list = needs()
        val bad = list.count { !it.ok }
        val nc = card()
        nc.addView(text(if (bad == 0) "✅ Hammasi tayyor" else "Tuzatish kerak: $bad ta", 16f, if (bad == 0) Ui.GREEN_D else Ui.RED, true).apply { setPadding(0, 0, 0, dp(4)) })
        list.sortedBy { it.ok }.forEach { n ->
            line(nc)
            nc.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(9), 0, dp(9))
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text((if (n.ok) "✅ " else "⚠️ ") + n.title, 14.5f, Ui.TEXT, !n.ok))
                    if (!n.ok) addView(text(n.why, 13f, Ui.MUTED).apply { setPadding(0, dp(2), 0, 0); setLineSpacing(0f, 1.1f) })
                }, lp())
                if (!n.ok) addView(bigPill(n.button, Color.WHITE, Ui.ORANGE_D, n.fix), lp(LinearLayout.LayoutParams.WRAP_CONTENT, t = dp(8)))
            })
        }
        body.addView(nc, lp(b = dp(14)))

        title("Kundalik maqsad va kuzatuv")
        val gc = card()
        val goal = Store.goal(this)
        stepper(gc, "Kunlik qadam maqsadi", "${num(goal)} qadam", { p.edit().putInt("goal", maxOf(2000, goal - 1000)).apply() }, { p.edit().putInt("goal", minOf(30000, goal + 1000)).apply() })
        line(gc)
        val on = p.getBoolean("on", false)
        gc.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(10))
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(text("Kuzatuv", 14.5f, Ui.TEXT, true)); addView(text(if (on) "Qadam, yo'l va eslatmalar ishlayapti" else "O'chiq: hech narsa sanalmaydi", 13f, Ui.MUTED)) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Switch(context).apply { isChecked = on; contentDescription = "Kuzatuv"; setOnCheckedChangeListener { _, v -> setTracking(v) } })
        })
        body.addView(gc, lp(b = dp(14)))

        title("Eslatmalar")
        body.addView(card().apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(iconBadge(R.drawable.ic_clock, Ui.GREEN, Ui.TINT_GREEN))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(6), 0)
                addView(text("Ish jadvali", 14.5f, Ui.TEXT, true))
                addView(text(Schedule.summary(this@MainActivity) + if (Schedule.atWork(this@MainActivity)) " • hozir ishdasiz" else "", 13f, Ui.MUTED))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_right); imageTintList = ColorStateList.valueOf(Ui.NAV_OFF) }, LinearLayout.LayoutParams(dp(20), dp(20)))
            setOnClickListener { sub = "work"; render() }
        }, lp(b = dp(10)))
        val rem = card()
        val sit = p.getInt("sitMin", 30)
        stepper(rem, "O'rnidan turish", "Har $sit daqiqa o'tirgandan keyin", { p.edit().putInt("sitMin", maxOf(15, sit - 5)).apply() }, { p.edit().putInt("sitMin", minOf(120, sit + 5)).apply() })
        line(rem); switchRow(rem, "Suv ichish", "Me'yordan orqada qolsangiz, 1,5 soatda bir", "water_on", true)
        line(rem); switchRow(rem, "Kam harakat", "Kun o'tib boryapti-yu, faollik yarmiga yetmagan bo'lsa", "active_on", true)
        line(rem); switchRow(rem, "Ko'z dami (20-20-20)", "Har 20 daqiqa ekrandan keyin 20 soniya uzoqqa qarash", "eye_on", true)
        line(rem); switchRow(rem, "Dam olish kunlari ham eslatsin", "9:00 dan 21:00 gacha", "ws_weekend", true)
        line(rem); switchRow(rem, "To'liq ekranda ko'rsatish", "Eslatma butun ekranga chiqadi. O'chirilsa, faqat bildirishnoma keladi", "strong_on", true) { render() }
        body.addView(rem, lp(b = dp(14)))

        title("Ma'lumot")
        val pr = Health.profile(this)
        val ic = card()
        ic.addView(text("😴 Tavsiya etilgan uyqu: ${Health.sleepNorm(pr)}", 13.5f, Ui.TEXT).apply { setPadding(0, dp(3), 0, dp(3)) })
        Health.screenLimitMin(pr).takeIf { it > 0 }?.let { ic.addView(text("📱 Yoshingiz uchun ekran vaqti: kuniga ${it / 60} soatgacha", 13.5f, Ui.TEXT).apply { setPadding(0, dp(3), 0, dp(3)) }) }
        ic.addView(text("Me'yorlar JSST (Jahon sog'liqni saqlash tashkiloti) tavsiyalariga asoslangan va shifokor maslahati o'rnini bosmaydi.", 13f, Ui.MUTED).apply { setPadding(0, dp(3), 0, dp(3)); setLineSpacing(0f, 1.15f) })
        ic.addView(text("Versiya ${Updater.currentVersion(this)}" + if (Updater.available != null) " • yangisi bor" else "", 13f, Ui.MUTED).apply { setPadding(0, dp(3), 0, 0) })
        body.addView(ic, lp(b = dp(8)))
        return page(header(Ui.HEADERS[0], "Asosiy", "Sozlamalar", "Maqsad, eslatmalar va ruxsatlar", 40, dateNav = false), 22, body)
    }

    private fun sleepCard(pr: Health.Profile?, start: Long): View {
        val c = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        c.addView(iconBadge(R.drawable.ic_moon, Ui.PURPLE_D, Ui.TINT_PURPLE))
        val n = Sleep.night(this, start)
        c.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(6), 0)
            addView(text(if (n != null) "Uyqu: ${Sleep.fmt(n.ms)}" else "Uyqu", 14.5f, Ui.TEXT, true))
            addView(text(when {
                n != null -> "${tf.format(Date(n.from))}–${tf.format(Date(n.to))} • me'yor ${Health.sleepNorm(pr)} (taxminiy)"
                !UsageHelper.hasAccess(this@MainActivity) -> "\"Telefon\" tabida ruxsat bersangiz, uyqu taxminan hisoblanadi"
                else -> "Me'yor: ${Health.sleepNorm(pr)}. Ma'lumot ertalab chiqadi"
            }, 12f, Ui.MUTED))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return c
    }

    // ---------------- kasb yo'riqnomasi ----------------
    private fun guideView(): View {
        val pr = Health.profile(this)
        val job = Guide.forProfession(pr?.profession ?: 10)
        val p = Store.prefs(this)
        val dk = Store.dayKey()
        val body = column()

        val rules = card()
        rules.addView(text("Kunlik qoidalar", 15f, Ui.TEXT, true).apply { setPadding(0, 0, 0, dp(6)) })
        job.rules.forEachIndexed { i, r ->
            rules.addView(android.widget.CheckBox(this).apply {
                text = r; textSize = 13.5f; setTextColor(Ui.TEXT)
                buttonTintList = ColorStateList.valueOf(Ui.GREEN)
                isChecked = p.getBoolean("rule_${i}_$dk", false)
                setOnCheckedChangeListener { _, v -> p.edit().putBoolean("rule_${i}_$dk", v).apply() }
            })
        }
        body.addView(rules, lp(b = dp(12)))

        body.addView(text("Qisqa mashqlar", 17f, Ui.TEXT, true).apply { setPadding(dp(4), dp(4), 0, dp(2)) })
        body.addView(text("Rasmni bossangiz, harakat jonli ko'rsatiladi va vaqt sanaladi", 13f, Ui.MUTED).apply { setPadding(dp(4), 0, 0, dp(8)) })
        job.exercises.forEachIndexed { i, e ->
            body.addView(WorkoutActivity.stepRow(this, e.name, e.how, e.seconds, Poses.forStep(e.name), "🧍") { WorkoutActivity.openJob(this, i) }.apply { elevation = dp(2).toFloat() }, lp(b = dp(8)))
        }
        val total = (job.exercises.sumOf { it.seconds } + 59) / 60
        body.addView(primaryButton("▶  Hammasini boshlash • $total daqiqa") { WorkoutActivity.openJob(this) }, lp(t = dp(4), b = dp(10)))
        body.addView(hint("Og'riq bo'lsa, mashqni to'xtating va shifokorga murojaat qiling. Kasbni profilda o'zgartirish mumkin."))
        return page(header(Ui.HEADERS[1], "Kasbim bo'yicha", job.title, job.risks, 40, dateNav = false), 22, body)
    }

    // ---------------- ish jadvali ----------------
    private fun pickRange(title: String, cur: Schedule.Range?, done: (Schedule.Range) -> Unit) {
        val st = cur?.from ?: 9 * 60
        android.app.TimePickerDialog(this, { _, h1, m1 ->
            val en = cur?.to ?: 18 * 60
            android.app.TimePickerDialog(this, { _, h2, m2 ->
                val r = Schedule.Range(h1 * 60 + m1, h2 * 60 + m2)
                if (r.from == r.to) Toast.makeText(this, "Boshlanish va tugash bir xil bo'lmasin", Toast.LENGTH_SHORT).show() else done(r)
            }, en / 60, en % 60, true).apply { setTitle("$title: tugash") }.show()
        }, st / 60, st % 60, true).apply { setTitle("$title: boshlanish") }.show()
    }

    private fun switchRow(c: LinearLayout, title: String, subT: String, key: String, def: Boolean, onChange: ((Boolean) -> Unit)? = null) {
        val p = Store.prefs(this)
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, 14f, Ui.TEXT, true))
                if (subT.isNotEmpty()) addView(text(subT, 12f, Ui.MUTED))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Switch(context).apply {
                isChecked = p.getBoolean(key, def)
                setOnCheckedChangeListener { _, v -> p.edit().putBoolean(key, v).apply(); onChange?.invoke(v) }
            })
        })
    }

    private fun workView(): View {
        val body = column()
        val cfg = Schedule.configured(this)
        val today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)

        if (!cfg) {
            body.addView(card().apply {
                addView(text("Ish vaqtingizni kiriting", 15f, Ui.TEXT, true))
                addView(text("Eslatmalar (suv, turish, faollik) faqat ish va kun davomida chiqadi, kechasi bezovta qilmaydi.", 12.5f, Ui.MUTED).apply { setPadding(0, dp(4), 0, dp(10)); setLineSpacing(0f, 1.15f) })
                addView(primaryButton("Du–Ju, 9:00–18:00 bilan boshlash") {
                    Schedule.DAYS.forEachIndexed { i, d -> Schedule.setDay(this@MainActivity, d, if (i < 5) Schedule.Range(540, 1080) else null) }
                    render()
                })
            }, lp(b = dp(12)))
        }

        // kunlar
        val days = card()
        days.addView(text("Ish kunlari", 15f, Ui.TEXT, true).apply { setPadding(0, 0, 0, dp(8)) })
        val row = LinearLayout(this)
        Schedule.DAYS.forEachIndexed { i, d ->
            val r = Schedule.day(this, d)
            val on = r != null
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = Ui.rounded(if (on) Ui.TINT_GREEN else Ui.LINE, dp(12).toFloat())
                if (d == today) foreground = android.graphics.drawable.GradientDrawable().apply { setStroke(dp(2), Ui.GREEN); cornerRadius = dp(12).toFloat() }
                setPadding(0, dp(8), 0, dp(8))
                contentDescription = Schedule.SHORT[i] + ": " + (r?.text() ?: "dam olish")
                addView(text(Schedule.SHORT[i], 14f, if (on) Ui.GREEN_D else Ui.MUTED, true).apply { gravity = Gravity.CENTER })
                // to'liq vaqt ikki qatorda: 9:30 kabi yarim soatlar ham ko'rinadi
                addView(text(r?.let { "${Schedule.hm(it.from).removePrefix("0")}\n${Schedule.hm(it.to).removePrefix("0")}" } ?: "dam\nolish", 11f, if (on) Ui.GREEN_D else Ui.MUTED).apply { setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11.5f); gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0) })
                setOnClickListener {
                    android.app.AlertDialog.Builder(this@MainActivity).setTitle(Schedule.SHORT[i] + ": " + (r?.text() ?: "dam olish"))
                        .setItems(arrayOf("Ish vaqtini o'zgartirish", "Dam olish kuni", "Shu vaqtni Du–Ju ga qo'llash")) { _, w ->
                            when (w) {
                                0 -> pickRange(Schedule.SHORT[i], r) { Schedule.setDay(this@MainActivity, d, it); render() }
                                1 -> { Schedule.setDay(this@MainActivity, d, null); render() }
                                2 -> { if (r != null) Schedule.DAYS.take(5).forEach { Schedule.setDay(this@MainActivity, it, r) }; render() }
                            }
                        }.show()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        days.addView(row)
        days.addView(text("Kunni bosib vaqtni o'zgartiring. Tungi smena: tugashni boshlanishdan oldin tanlang (masalan 20:00 → 08:00).", 12f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0); setLineSpacing(0f, 1.15f) })
        body.addView(days, lp(b = dp(12)))

        // tushlik
        val l = Schedule.lunch(this)
        body.addView(card().apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(text("🍽  Tushlik (eslatmalar jim turadi)", 14f, Ui.TEXT), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(text(l?.text() ?: "yo'q", 14f, Ui.GREEN, true))
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity).setTitle("Tushlik")
                    .setItems(arrayOf("Vaqtni o'zgartirish", "Tushlik yo'q")) { _, w ->
                        if (w == 0) pickRange("Tushlik", l) { Schedule.setLunch(this@MainActivity, it); render() }
                        else { Schedule.setLunch(this@MainActivity, null); render() }
                    }.show()
            }
        }, lp(b = dp(12)))

        // bugun kech qolaman
        val t = Schedule.today(this)
        val base = Schedule.day(this, today)
        if (base != null && !base.overnight) {
            val late = card().apply { background = Ui.rounded(Color.parseColor("#FFF7E6"), dp(22).toFloat()) }
            late.addView(text("Bugun kech qolaman", 15f, Ui.TEXT, true))
            late.addView(text(if (t != null && t.to != base.to) "Bugun ish ${Schedule.hm(t.to)} gacha — eslatmalar ham shu vaqtgacha" else "Ish odatdagidek ${Schedule.hm(base.to)} da tugaydi", 12.5f, Ui.MUTED).apply { setPadding(0, dp(4), 0, dp(10)) })
            late.addView(LinearLayout(this).apply {
                fun chip(label: String, col: Int, f: () -> Unit) = addView(pill(label, Color.WHITE, col).apply {
                    setPadding(dp(12), dp(7), dp(12), dp(7)); setOnClickListener { f(); render() }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
                chip("+1 soat", Ui.AMBER) { Schedule.setLate(this@MainActivity, minOf(base.to + 60, 1439)) }
                chip("+2 soat", Ui.AMBER) { Schedule.setLate(this@MainActivity, minOf(base.to + 120, 1439)) }
                chip("Boshqa…", Ui.ORANGE) {
                    android.app.TimePickerDialog(this@MainActivity, { _, h, m -> Schedule.setLate(this@MainActivity, h * 60 + m); render() },
                        (base.to / 60 + 3).coerceAtMost(23), 0, true).show()
                }
                if (t != null && t.to != base.to) chip("Bekor", Ui.NAV_OFF) { Schedule.setLate(this@MainActivity, null) }
            })
            body.addView(late, lp(b = dp(12)))
        }

        if (!Store.prefs(this).getBoolean("on", false))
            body.addView(hint("⚠️ Eslatmalar ishlashi uchun Sozlamalarda kuzatuv yoqilgan bo'lishi kerak."))
        val title = if (!cfg) "Kiritilmagan" else t?.let { "Bugun ${it.text()}" } ?: "Bugun dam olish"
        return page(header(Ui.HEADERS[0], "Ish jadvali", title, "Eslatmalar ish vaqtiga moslashadi", 40, dateNav = false), 22, body)
    }

    // ---------------- vazn dinamikasi ----------------
    private fun weightView(): View {
        val pr = Health.profile(this)
        val body = column()
        val now = System.currentTimeMillis()
        val all = Health.weights(this)
        val from = now - wRange * 86_400_000L
        val pts = all.filter { it.first >= from }
        val goal = Health.goalWeight(this)
        val normal = pr?.takeIf { !it.isChild }?.let { Health.normalWeight(it) }?.let { it.first.toFloat() to it.second.toFloat() }

        val chart = card()
        chart.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text("Grafik", 15f, Ui.TEXT, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            listOf(30 to "1 oy", 90 to "3 oy", 365 to "1 yil").forEach { (d, l) ->
                addView(pill(l, if (wRange == d) Color.WHITE else Ui.PURPLE_D, if (wRange == d) Ui.PURPLE_D else Ui.TINT_PURPLE).apply {
                    setOnClickListener { wRange = d; render() }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(5) })
            }
        })
        if (pts.isEmpty()) chart.addView(text("Bu davrda vazn kiritilmagan. Haftada 1–2 marta, ertalab nonushtadan oldin o'lchash tavsiya etiladi.", 13f, Ui.MUTED).apply { setPadding(0, dp(12), 0, dp(6)) })
        else chart.addView(WeightChart(this, pts, from, now, normal, goal), lp(t = dp(8)))
        if (normal != null) chart.addView(text("Yashil yo'lak — me'yoriy vazn ${normal.first.toInt()}–${normal.second.toInt()} kg (TVI 18,5–24,9)", 12f, Ui.MUTED).apply { setPadding(0, dp(6), 0, 0) })
        body.addView(chart, lp(b = dp(12)))
        if (pr != null) body.addView(card().apply {
            addView(text("Maslahat", 15f, Ui.TEXT, true))
            addView(text(Health.advice(pr), 13.5f, Ui.MUTED).apply { setLineSpacing(0f, 1.15f); setPadding(0, dp(4), 0, 0) })
        }, lp(b = dp(12)))

        // ko'rsatkichlar
        if (pts.size >= 2) {
            val first = pts.first().second; val last = pts.last().second; val diff = last - first
            val st = card(); val row = LinearLayout(this)
            fun stat(v: String, l: String, col: Int = Ui.TEXT) = row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = Ui.rounded(Ui.BG, dp(14).toFloat()); setPadding(dp(4), dp(10), dp(4), dp(10))
                addView(text(v, 16f, col, true)); addView(text(l, 12f, Ui.MUTED))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
            stat(fmtKg(first), "boshida")
            stat((if (diff > 0) "+" else "") + "%.1f".format(diff), "kg", if (diff > 0.05f) Ui.RED else Ui.GREEN)
            if (pr != null && !pr.isChild) {
                val m = pr.heightCm / 100f
                stat("%.1f→%.1f".format(first / (m * m), last / (m * m)), "TVI")
            } else stat(fmtKg(last), "hozir")
            st.addView(row)
            Health.weeklyRate(pts)?.let { r ->
                val msg = when {
                    r < -1f -> "⚠️ Haftasiga ${"%.1f".format(-r)} kg kamaymoqda — bu juda tez. Xavfsiz sur'at haftasiga 0,5–1 kg. Shifokor bilan maslahatlashing."
                    r < -0.1f -> "▼ Haftasiga ${"%.1f".format(-r)} kg kamaymoqda — xavfsiz sur'at."
                    r > 0.5f -> "▲ Haftasiga ${"%.1f".format(r)} kg ko'paymoqda. Ovqatlanish va faollikka e'tibor bering."
                    r > 0.1f -> "▲ Haftasiga ${"%.1f".format(r)} kg ko'paymoqda."
                    else -> "● Vazn barqaror."
                }
                st.addView(text(msg, 12.5f, if (r < -1f || r > 0.5f) Ui.RED else Ui.MUTED).apply { setPadding(dp(4), dp(10), 0, 0); setLineSpacing(0f, 1.15f) })
            }
            if (goal != null) {
                val left = last - goal
                st.addView(text(if (Math.abs(left) < 0.3f) "🎯 Maqsadga yetdingiz!" else "🎯 Maqsadgacha ${"%.1f".format(Math.abs(left))} kg ${if (left > 0) "kamaytirish" else "qo'shish"} kerak", 12.5f, Ui.TEXT, true).apply { setPadding(dp(4), dp(8), 0, 0) })
            }
            body.addView(st, lp(b = dp(12)))
        }

        // ro'yxat
        if (all.isNotEmpty()) {
            val list = card()
            list.addView(text("Yozuvlar", 15f, Ui.TEXT, true).apply { setPadding(0, 0, 0, dp(4)) })
            val dfw = SimpleDateFormat("d-MMM, HH:mm", Locale("uz"))
            val rev = all.reversed()
            rev.take(20).forEachIndexed { i, (t, v) ->
                val prev = rev.getOrNull(i + 1)?.second
                list.addView(LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(9), 0, dp(9))
                    addView(text(dfw.format(Date(t)), 13.5f, Ui.MUTED), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(text("${fmtKg(v)} kg", 14f, Ui.TEXT, true))
                    if (prev != null && Math.abs(v - prev) >= 0.05f) addView(text((if (v > prev) "  ▲" else "  ▼") + "%.1f".format(Math.abs(v - prev)), 13f, if (v > prev) Ui.RED else Ui.GREEN, true))
                    setOnLongClickListener {
                        android.app.AlertDialog.Builder(this@MainActivity).setMessage("${fmtKg(v)} kg yozuvi o'chirilsinmi?")
                            .setPositiveButton("O'chirish") { _, _ -> Health.deleteWeight(this@MainActivity, t); render() }
                            .setNegativeButton("Yo'q", null).show(); true
                    }
                })
                if (i < minOf(rev.size, 20) - 1) list.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, lp(h = 1))
            }
            list.addView(text("Yozuvni o'chirish uchun ustiga bosib turing", 12f, Ui.MUTED).apply { setPadding(0, dp(6), 0, 0) })
            body.addView(list, lp(b = dp(12)))
        }

        if (pr != null) body.addView(primaryButton("Vaznni kiritish", intArrayOf(Ui.PURPLE_D, Ui.PURPLE)) { weightDialog(pr) }, lp(b = dp(10)))
        body.addView(text(if (goal != null) "Maqsad vazn: ${fmtKg(goal)} kg (o'zgartirish)" else "Maqsad vaznni belgilash", 14f, Ui.PURPLE_D, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(6))
            setOnClickListener {
                val f = numField("Maqsad vazn, kg", goal?.let { fmtKg(it) } ?: "", true)
                formDialog("Maqsad vazn", f, neutral = "Olib tashlash" to { Health.setGoalWeight(this@MainActivity, null); render() }) {
                    val v = f.text.toString().replace(',', '.').toFloatOrNull()
                    if (v == null || v !in 8f..300f) "Vaznni kilogrammda kiriting (masalan, 72,5)" else { Health.setGoalWeight(this@MainActivity, v); render(); null }
                }
            }
        })
        val last = all.lastOrNull()
        val d = if (pts.size >= 2) pts.last().second - pts.first().second else 0f
        val subT = if (pts.size >= 2) "${if (d > 0) "▲ +" else "▼ "}${"%.1f".format(Math.abs(d))} kg • ${when (wRange) { 30 -> "1 oyda"; 90 -> "3 oyda"; else -> "1 yilda" }}" else "Vaznni muntazam kiriting"
        return page(header(Ui.HEADERS[1], "Vazn dinamikasi", last?.let { "${fmtKg(it.second)} kg" } ?: "—", subT, 40, dateNav = false), 22, body)
    }

    // ---------------- kalendar ----------------
    private fun calendarCard(): View {
        val p = Store.prefs(this)
        val goal = Store.goal(this)
        val today = Store.dayStart(System.currentTimeMillis())
        val cal = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, calMonth) }
        val monthName = SimpleDateFormat("LLLL yyyy", Locale("uz")).format(cal.time).replaceFirstChar { it.uppercase() }
        val c = card()
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(squareButton("‹") { calMonth--; render() }.apply { layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)) })
            addView(text(monthName, 15f, Ui.TEXT, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(squareButton("›") { if (calMonth < 0) { calMonth++; render() } }.apply {
                alpha = if (calMonth < 0) 1f else 0.4f; layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)) })
        })
        val head = LinearLayout(this).apply { setPadding(0, dp(10), 0, dp(4)) }
        Schedule.SHORT.forEach { head.addView(text(it, 12f, Ui.MUTED).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
        c.addView(head)
        val lead = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7          // dushanbadan boshlab
        val n = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val first = Store.dayStart(cal.timeInMillis)
        var good = 0; var counted = 0
        var row: LinearLayout? = null
        for (cell in 0 until ((lead + n + 6) / 7) * 7) {
            if (cell % 7 == 0) { row = LinearLayout(this); c.addView(row) }
            val dnum = cell - lead + 1
            val v: View = if (dnum in 1..n) {
                val ds = Store.dayStart(first + (dnum - 1) * 86_400_000L + 3_600_000L)
                val key = Store.dayKey(ds + 1000)
                val steps = p.getInt("steps_$key", 0)
                val future = ds > today
                val dot = when {
                    future || (steps == 0 && !p.contains("steps_$key")) -> Color.TRANSPARENT
                    steps >= goal -> Ui.GREEN
                    steps >= goal / 2 -> Ui.AMBER
                    else -> Ui.RED
                }
                if (!future && dot != Color.TRANSPARENT) { counted++; if (steps >= goal) good++ }
                val sel = ds == (if (selDay == 0L) today else selDay)
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, dp(6))
                    if (sel) background = Ui.rounded(Ui.TINT_GREEN, dp(10).toFloat())
                    if (ds == today) foreground = android.graphics.drawable.GradientDrawable().apply { setStroke(dp(2), Ui.ORANGE); cornerRadius = dp(10).toFloat() }
                    addView(text("$dnum", 13f, if (future) Color.parseColor("#C5D2CF") else Ui.TEXT, sel).apply { gravity = Gravity.CENTER })
                    addView(View(context).apply { background = Ui.rounded(dot, dp(3).toFloat()) }, LinearLayout.LayoutParams(dp(6), dp(6)).apply { topMargin = dp(3) })
                    if (!future) setOnClickListener { selDay = ds; render() }
                }
            } else View(this)
            row!!.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(1), dp(1), dp(1), dp(1)) })
        }
        c.addView(text("🟢 maqsad bajarildi   🟡 yarmi   🔴 kam  •  $good / $counted kun", 12f, Ui.MUTED).apply { setPadding(dp(2), dp(8), 0, 0) })
        return c
    }

    private fun dayDetailCard(ds: Long): View {
        val p = Store.prefs(this)
        val key = Store.dayKey(ds + 1000)
        val c = card()
        c.addView(text(SimpleDateFormat("d-MMMM, EEEE", Locale("uz")).format(Date(ds)), 15f, Ui.TEXT, true).apply { setPadding(0, 0, 0, dp(8)) })
        fun grid(vararg items: Pair<String, String>) = c.addView(LinearLayout(this).apply {
            items.forEach { (v, l) ->
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    background = Ui.rounded(Ui.BG, dp(14).toFloat()); setPadding(dp(4), dp(10), dp(4), dp(10))
                    addView(text(v, 15.5f, Ui.TEXT, true).apply { gravity = Gravity.CENTER }); addView(text(l, 12f, Ui.MUTED).apply { gravity = Gravity.CENTER })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
        })
        val wg = Health.waterGlasses(Health.profile(this))
        grid("%,d".format(p.getInt("steps_$key", 0)).replace(',', ' ') to "qadam",
            "${p.getInt("active_$key", 0)} daq" to "faol harakat",
            "${p.getInt("water_$key", 0)} / $wg" to "stakan suv")
        val sl = Sleep.night(this, ds)
        val wt = Health.weights(this).lastOrNull { it.first < ds + 86_400_000L && it.first >= ds - 3 * 86_400_000L }
        grid((sl?.let { tile(it.ms) } ?: "–") to "uyqu",
            tile(p.getInt("sit_$key", 0) * 60_000L) to "o'tirgan",
            (wt?.let { fmtKg(it.second) + " kg" } ?: "–") to "vazn")
        val extra = mutableListOf<String>()
        val cal = Calendar.getInstance().apply { timeInMillis = ds }
        Schedule.day(this, cal.get(Calendar.DAY_OF_WEEK))?.let { r ->
            val late = p.getInt("ws_late_$key", -1)
            extra.add("Ish: " + if (late > r.to) "${Schedule.hm(r.from)}–${Schedule.hm(late)} (kech qolgan)" else r.text())
        }
        if (UsageHelper.hasAccess(this)) extra.add("Ekran " + short(UsageHelper.query(this, ds, ds + 86_400_000L).apps.sumOf { it.ms }))
        extra.add("Yurgan ${"%.1f".format(Store.walkedKm(this, ds))} km")
        c.addView(text(extra.joinToString(" • "), 12.5f, Ui.MUTED).apply { setPadding(dp(3), dp(8), 0, 0) })
        c.addView(text("Shu kunni batafsil ochish →", 14f, Ui.GREEN_D, true).apply {
            setPadding(dp(3), dp(10), 0, 0)
            setOnClickListener {
                dayOffset = ((ds - Store.dayStart(System.currentTimeMillis())) / 86_400_000.0).roundToInt()
                tab = 0; sub = ""; render()
            }
        })
        return c
    }

    // ---------------- limit, PIN, himoya ----------------
    /** Limit tanlash: tayyor variantlar, qo'lda kiritish, bloklash. Natija: 0 yo'q, >0 daqiqa, -1 ish soatida, -2 bloklangan. */
    private fun limitDialog(label: String, cur: Int, allowWorkHours: Boolean, done: (Int) -> Unit) {
        val opts = mutableListOf("Limit yo'q" to 0, "15 daqiqa" to 15, "30 daqiqa" to 30, "1 soat" to 60, "1,5 soat" to 90, "2 soat" to 120,
            "Qo'lda kiritish…" to Int.MIN_VALUE)
        if (allowWorkHours) opts.add((if (Schedule.configured(this)) "Ish vaqtida yopiq (ish jadvalingiz bo'yicha)" else "Ish vaqtida yopiq (Du–Ju, 8:00–19:00)") to -1)
        opts.add("Butunlay bloklash" to -2)
        android.app.AlertDialog.Builder(this).setTitle("$label: kunlik limit" + if (cur > 0) " (hozir $cur daq)" else "")
            .setItems(opts.map { it.first }.toTypedArray()) { _, w ->
                val v = opts[w].second
                if (v != Int.MIN_VALUE) { done(v); return@setItems }
                val f = numField("Daqiqa (1–720)", if (cur > 0) "$cur" else "")
                formDialog("$label: limit, daqiqada", f) {
                    val m = f.text.toString().toIntOrNull()
                    if (m == null || m !in 1..720) "1 dan 720 gacha daqiqa kiriting" else { done(m); null }
                }
            }.show()
    }

    /** Ma'lumot kiritish oynasi. Xato bo'lsa oyna yopilmaydi: yozilganlar yo'qolmaydi, sababi shu yerda ko'rinadi. */
    private fun formDialog(title: String, v: View, okText: String = "Saqlash", neutral: Pair<String, () -> Unit>? = null, onOk: () -> String?) {
        val err = text("", 13.5f, Ui.RED, true).apply { setPadding(dp(4), dp(8), dp(4), 0); visibility = View.GONE }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0); addView(v, lp()); addView(err) }
        val b = android.app.AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(okText, null).setNegativeButton("Bekor", null)
        neutral?.let { (t, f) -> b.setNeutralButton(t) { _, _ -> f() } }
        val d = b.create()
        d.setOnShowListener {
            d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val e = onOk()
                if (e == null) d.dismiss() else { err.text = e; err.visibility = View.VISIBLE }
            }
        }
        d.show()
    }

    private fun askPin(why: String, ok: () -> Unit) {
        val f = numField("PIN", "").apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD; gravity = Gravity.CENTER
        }
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(text(why, 14f, Ui.MUTED)); addView(f, lp(t = dp(8))) }
        formDialog("Ota-ona PIN kodi", v, "Tasdiqlash") {
            if (Guard.checkPin(this, f.text.toString())) { ok(); null } else { f.setText(""); Guard.pinError(this) }
        }
    }

    /** Cheklov ishlashi uchun kerakli hamma narsa bir joyda, tuzatish tugmalari bilan. */
    private fun guardStatusCard(): View {
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        val on = Store.prefs(this).getBoolean("on", false)
        val usage = UsageHelper.hasAccess(this)
        val overlay = Settings.canDrawOverlays(this)
        val acc = GuardAccessibility.enabled(this)
        val battery = pm.isIgnoringBatteryOptimizations(packageName)
        val allOk = on && usage && overlay && acc && battery
        val c = card()
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(iconBadge(R.drawable.ic_shield, if (allOk) Ui.GREEN else Ui.RED, if (allOk) Ui.TINT_GREEN else Ui.TINT_ORANGE))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
                addView(text("Cheklov holati", 15f, Ui.TEXT, true))
                addView(text(if (allOk) "Hammasi tayyor — limitlar ishlaydi" else "Limitlar ishlashi uchun ⚠️ belgilarini yoqing", 12f, if (allOk) Ui.MUTED else Ui.RED))
            })
        })
        fun row(ok: Boolean, t: String, fix: () -> Unit) = if (allOk) Unit else c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(9), 0, 0)
            addView(text((if (ok) "✅ " else "⚠️ ") + t, 13.5f, Ui.TEXT), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (!ok) addView(pill("Yoqish", Color.WHITE, Ui.ORANGE).apply { setPadding(dp(12), dp(6), dp(12), dp(6)); setOnClickListener { fix() } })
        })
        row(on, "Kuzatuv yoqilgan") { setTracking(true) }
        row(usage, "Ilovalar statistikasi") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        row(overlay, "Boshqa ilovalar ustidan ko'rsatish") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        row(acc, "Maxsus imkoniyatlar: ilova cheklovi") {
            android.app.AlertDialog.Builder(this).setTitle("Maxsus imkoniyatlar")
                .setMessage("Bu xizmat qaysi ilova ochilganini darhol bilib, limit tugaganda uni yopadi. U ekrandagi matn, parol yoki xabarlarni o'qimaydi.\n\n" +
                    "Ro'yxatdan \"Salomatlik nazorati: ilova cheklovi\" ni topib yoqing.\n\n" +
                    "Agar tugma kulrang bo'lsa: Sozlamalar → Ilovalar → Salomatlik nazorati → yuqoridagi ⋮ → \"Cheklangan sozlamalarga ruxsat berish\", keyin qayta urinib ko'ring.")
                .setPositiveButton("Ochish") { _, _ -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                .setNeutralButton("Ilova sozlamalari") { _, _ -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
                .setNegativeButton("Bekor", null).show()
        }
        row(battery, "Batareya tejash ilovani to'xtatmaydi") {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        c.addView(text("To'siq ekranini sinab ko'rish", 13.5f, Ui.PURPLE_D, true).apply {
            setPadding(0, dp(12), 0, 0)
            setOnClickListener { startActivity(Intent(this@MainActivity, BlockActivity::class.java).putExtra("pkg", "com.google.android.youtube").putExtra("mode", "test")) }
        })
        return c
    }

    /** Bola telefoni: himoya holati (administrator, ruxsatlar, PIN). */
    private fun protectionCard(): View {
        val c = card()
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(iconBadge(R.drawable.ic_shield, Ui.GREEN, Ui.TINT_GREEN))
            addView(text("Himoya", 15f, Ui.TEXT, true).apply { setPadding(dp(12), 0, 0, 0) })
        })
        fun row(ok: Boolean, t: String, fix: (() -> Unit)?) = c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0)
            addView(text((if (ok) "✅ " else "⚠️ ") + t, 13.5f, Ui.TEXT), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (!ok && fix != null) addView(pill("Yoqish", Color.WHITE, Ui.ORANGE).apply { setPadding(dp(12), dp(6), dp(12), dp(6)); setOnClickListener { fix() } })
        })
        row(Guard.adminActive(this), "O'chirib tashlashdan himoya") { startActivity(Guard.adminIntent(this)) }
        row(UsageHelper.hasAccess(this), "Ilovalar statistikasi") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        row(GuardAccessibility.enabled(this), "Maxsus imkoniyatlar: ilova cheklovi") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        row(Settings.canDrawOverlays(this), "Ilovalarni to'sish (ustidan ko'rsatish)") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        row(Guard.hasPin(this), "Ota-ona PIN kodi") {
            val f = numField("Yangi PIN (4–8 raqam)", "")
            formDialog("Ota-ona PIN kodi", f) {
                if (f.text.length !in 4..8) "PIN 4 dan 8 gacha raqamdan iborat bo'lsin" else { Guard.setPin(this, f.text.toString()); render(); null }
            }
        }
        if (Guard.blockAll(this)) c.addView(pill("Ota-ona telefonni bloklagan", Color.WHITE, Ui.RED), lp(LinearLayout.LayoutParams.WRAP_CONTENT, t = dp(10)))
        val pl = Guard.parentLimits(this).count { it.value != 0 }
        if (pl > 0) c.addView(text("Ota-ona $pl ta ilovaga limit qo'ygan", 12.5f, Ui.MUTED).apply { setPadding(0, dp(8), 0, 0) })
        return c
    }

    // ---------------- profil va TVI ----------------
    private fun profileCard(pr: Health.Profile?): View {
        val c = card()
        if (pr == null) {
            c.orientation = LinearLayout.HORIZONTAL; c.gravity = Gravity.CENTER_VERTICAL
            c.addView(avatarWithBadge(Avatar.get(this), "", 48), LinearLayout.LayoutParams(dp(52), dp(52)))
            c.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0)
                addView(text("Profilingizni to'ldiring", 14.5f, Ui.TEXT, true))
                addView(text("Yosh, bo'y va vazn bo'yicha TVI va shaxsiy normalar", 12f, Ui.MUTED))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(pill("To'ldirish", Color.WHITE, Ui.GREEN).apply { setPadding(dp(14), dp(8), dp(14), dp(8)) })
            c.setOnClickListener { profileDialog(null) }
            return c
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(avatarWithBadge(Avatar.get(this), pr.name, 56), LinearLayout.LayoutParams(dp(60), dp(60)).apply { rightMargin = dp(12) })
        top.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("${pr.name.ifBlank { "Mening profilim" }}, ${pr.age} yosh", 16f, Ui.TEXT, true))
            addView(text("${Health.PROFESSIONS.getOrElse(pr.profession) { "" }} • ${pr.heightCm} sm • ${fmtKg(pr.weightKg)} kg", 12f, Ui.MUTED))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(FrameLayout(this).apply {
            background = Ui.rounded(Ui.LINE, dp(11).toFloat())
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_edit); imageTintList = ColorStateList.valueOf(Ui.GREEN) },
                FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
            setOnClickListener { profileDialog(pr) }
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        c.addView(top)

        val b = Health.bmi(pr)
        val cat = Health.bmiCat(b)
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(4))
            addView(text("Tana vazni\nindeksi", 12f, Ui.MUTED, true).apply { setPadding(0, 0, dp(10), 0) })
            addView(text("%.1f".format(b), 26f, Ui.TEXT, true).apply { setPadding(0, 0, dp(10), 0) })
            if (!pr.isChild) addView(pill(cat.name, Color.WHITE, cat.color))
        })
        if (!pr.isChild) c.addView(BmiBar(this, b), lp(b = dp(4)))
        c.addView(LinearLayout(this).apply {
            setPadding(0, dp(12), 0, 0)
            addView(pill("Vaznni kiritish", Ui.GREEN, Ui.TINT_GREEN).apply {
                textSize = 13.5f; gravity = Gravity.CENTER; minHeight = dp(44); setPadding(dp(10), dp(9), dp(10), dp(9)); setOnClickListener { weightDialog(pr) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
            addView(pill("Vazn dinamikasi →", Ui.PURPLE_D, Ui.TINT_PURPLE).apply {
                textSize = 13.5f; gravity = Gravity.CENTER; minHeight = dp(44); setPadding(dp(10), dp(9), dp(10), dp(9)); setOnClickListener { sub = "weight"; render() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        })
        return c
    }

    private val REQ_AVATAR = 41

    /** Avatar + pastki burchakda kamera belgisi: bosilsa tanlash oynasi ochiladi. */
    private fun avatarWithBadge(spec: String, name: String, size: Int): View = FrameLayout(this).apply {
        addView(Avatar.view(this@MainActivity, spec, name, size), FrameLayout.LayoutParams(dp(size), dp(size)))
        addView(text("📷", 11f).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(11).toFloat(); setStroke(dp(1), Ui.LINE) }
            elevation = dp(2).toFloat()
        }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.END or Gravity.BOTTOM))
        setOnClickListener { avatarDialog() }
    }

    /** Avatarka tanlash: tayyor to'plam yoki galereyadan rasm. */
    private fun avatarDialog() {
        val grid = android.widget.GridLayout(this).apply { columnCount = 5; setPadding(dp(16), dp(8), dp(16), dp(4)) }
        var dlg: android.app.AlertDialog? = null
        Avatar.PRESETS.forEachIndexed { i, _ ->
            grid.addView(Avatar.view(this, "e:$i", "", 48).apply {
                setOnClickListener {
                    Avatar.setPreset(this@MainActivity, i); dlg?.dismiss(); render()
                    if (Family.role(this@MainActivity) == "child") Thread { try { Family.push(this@MainActivity) } catch (e: Exception) { } }.start()
                }
            }, android.widget.GridLayout.LayoutParams().apply { width = dp(48); height = dp(48); setMargins(dp(5), dp(5), dp(5), dp(5)) })
        }
        dlg = android.app.AlertDialog.Builder(this).setTitle("Avatarka tanlang").setView(ScrollView(this).apply { addView(grid) })
            .setPositiveButton("Galereyadan rasm") { _, _ ->
                try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_AVATAR) }
                catch (e: Exception) { Toast.makeText(this, "Galereya ochilmadi", Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton("Bekor", null).show()
    }

    @Deprecated("eski API")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(req, res, data)
        if (req != REQ_AVATAR || res != RESULT_OK) return
        val uri = data?.data ?: return
        Thread {
            val ok = try { Avatar.setImage(this, uri) } catch (e: Exception) { false }
            if (ok && Family.role(this) == "child") try { Family.push(this) } catch (e: Exception) { }
            runOnUiThread { if (!ok) Toast.makeText(this, "Rasmni ochib bo'lmadi", Toast.LENGTH_SHORT).show(); render() }
        }.start()
    }

    private fun fmtKg(v: Float) = if (v % 1f == 0f) v.toInt().toString() else "%.1f".format(v)

    private fun numField(hint: String, v: String, decimal: Boolean = false) = android.widget.EditText(this).apply {
        this.hint = hint; setText(v); textSize = 15f
        inputType = android.text.InputType.TYPE_CLASS_NUMBER or (if (decimal) android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
    }

    private fun profileDialog(pr: Health.Profile?) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val name = android.widget.EditText(this).apply { hint = "Ismingiz"; setText(pr?.name ?: ""); textSize = 15f }
        val year = numField("Tug'ilgan yil (masalan, 1988)", pr?.birthYear?.toString() ?: "")
        val h = numField("Bo'y, sm", pr?.heightCm?.toString() ?: "")
        val w = numField("Vazn, kg", pr?.weightKg?.let { fmtKg(it) } ?: "", true)
        val sex = android.widget.RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        val male = android.widget.RadioButton(this).apply { text = "Erkak"; id = View.generateViewId() }
        val female = android.widget.RadioButton(this).apply { text = "Ayol"; id = View.generateViewId() }
        sex.addView(male); sex.addView(female)
        sex.check(if (pr?.male != false) male.id else female.id)
        val job = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, Health.PROFESSIONS)
            setSelection(pr?.profession ?: 0)
        }
        box.addView(text("📷  Avatarkani tanlash", 15f, Ui.GREEN, true).apply {
            setPadding(dp(4), dp(10), 0, dp(10)); setOnClickListener { avatarDialog() }
        })
        box.addView(name); box.addView(year); box.addView(h); box.addView(w); box.addView(sex)
        box.addView(text("Kasbingiz", 12f, Ui.MUTED).apply { setPadding(dp(4), dp(10), 0, 0) }); box.addView(job)
        formDialog("Mening profilim", box) {
            val y = year.text.toString().toIntOrNull()
            val hc = h.text.toString().toIntOrNull()
            val wk = w.text.toString().replace(',', '.').toFloatOrNull()
            val nowY = Calendar.getInstance().get(Calendar.YEAR)
            when {
                y == null || y !in (nowY - 110)..(nowY - 2) -> "Tug'ilgan yilni to'liq kiriting (masalan, 1988)"
                hc == null || hc !in 60..250 -> "Bo'yingizni santimetrda kiriting (masalan, 172)"
                wk == null || wk !in 8f..300f -> "Vazningizni kilogrammda kiriting (masalan, 72,5)"
                else -> {
                    Health.save(this, Health.Profile(name.text.toString().trim(), y, sex.checkedRadioButtonId == male.id, hc, wk, job.selectedItemPosition))
                    render(); null
                }
            }
        }
    }

    private fun weightDialog(pr: Health.Profile) {
        val w = numField("Vazn, kg", fmtKg(pr.weightKg), true)
        formDialog("Bugungi vazn", w) {
            val wk = w.text.toString().replace(',', '.').toFloatOrNull()
            if (wk == null || wk !in 8f..300f) "Vaznni kilogrammda kiriting (masalan, 72,5)" else {
                if (wk == pr.weightKg) Health.logWeight(this, wk)
                Health.save(this, pr.copy(weightKg = wk))
                render(); null
            }
        }
    }

    /** Faol daqiqalar va suv — JSST/EFSA normalariga nisbatan. */
    private fun normsCard(pr: Health.Profile?, key: String): View {
        val p = Store.prefs(this)
        val row = LinearLayout(this)
        val act = p.getInt("active_$key", 0)
        val actGoal = Health.activeGoal(pr)
        val a = card(12).apply { gravity = Gravity.CENTER_HORIZONTAL }
        a.addView(RingView(this, act / actGoal.toFloat(), "$act", "/ $actGoal daq", 17f,
            intArrayOf(Ui.ORANGE, Ui.AMBER, Ui.ORANGE2, Ui.ORANGE), 8f), LinearLayout.LayoutParams(dp(84), dp(84)))
        a.addView(text("Faol harakat", 13f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) })
        a.addView(text(if (pr?.isChild == true) "yugurish, o'yin, sport" else "tez yurish, mashq, sport", 12f, Ui.MUTED).apply { gravity = Gravity.CENTER })
        row.addView(a, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { rightMargin = dp(6) })

        val dk = key
        val drunk = Health.water(this, dk)
        val wGoal = Health.waterGlasses(pr)
        val today = dayOffset == 0
        val wc = card(12).apply { gravity = Gravity.CENTER_HORIZONTAL }
        wc.addView(RingView(this, drunk / wGoal.toFloat(), "$drunk", "/ $wGoal stakan", 17f,
            intArrayOf(Ui.BLUE, Color.parseColor("#4FC3F7"), Ui.MAP_BLUE, Ui.BLUE), 8f), LinearLayout.LayoutParams(dp(84), dp(84)))
        wc.addView(text("Suv • ${"%.1f".format(Health.waterGoalMl(pr) / 1000f)} litr", 13f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) })
        if (today) wc.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0)
            addView(squareButton("−") { Health.addWater(this@MainActivity, -1); render() }.apply { layoutParams = LinearLayout.LayoutParams(dp(44), dp(40)) })
            addView(squareButton("+1") { Health.addWater(this@MainActivity, 1); render() }.apply {
                textSize = 15f; contentDescription = "Bir stakan suv qo'shish"; layoutParams = LinearLayout.LayoutParams(dp(60), dp(40)).apply { leftMargin = dp(6) } })
        }) else wc.addView(text("EFSA tavsiyasi", 12f, Ui.MUTED).apply { gravity = Gravity.CENTER })
        row.addView(wc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = dp(6) })
        return row
    }

    private fun updateCard(rel: Updater.Release): View {
        val c = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        c.addView(iconBadge(R.drawable.ic_download, Ui.GREEN, Ui.TINT_GREEN))
        c.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0)
            addView(text("Yangi versiya: ${rel.version}", 14.5f, Ui.TEXT, true))
            addView(text(Updater.status ?: "Yangilash bir necha soniya oladi", 12f, Ui.MUTED))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (Updater.failed) {
            c.addView(pill("Brauzerda", Color.WHITE, Ui.GREEN).apply {
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener {
                    Toast.makeText(this@MainActivity, "APK yuklanadi. Uni oching, Play Protect so'rasa \"Baribir o'rnatish\" ni bosing", Toast.LENGTH_LONG).show()
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rel.apkUrl))) } catch (e: Exception) { }
                }
            })
            return c
        }
        c.addView(pill(if (Updater.busy) "…" else "Yangilash", Color.WHITE, Ui.GREEN).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener {
                if (!packageManager.canRequestPackageInstalls()) {
                    Toast.makeText(this@MainActivity, "Ushbu ilovaga \"noma'lum ilovalarni o'rnatish\" ruxsatini bering", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                } else Updater.download(this@MainActivity, rel) { render() }
                render()
            }
        })
        return c
    }

    private fun mini(icon: Int, tint: Int, bg: Int, value: String, label: String) = card(12).apply {
        addView(iconBadge(icon, tint, bg))
        addView(text(value, 20f, Ui.TEXT, true).apply { setPadding(0, dp(8), 0, 0) })
        addView(text(label, 12f, Ui.MUTED))
    }

    private fun short(ms: Long) = UsageHelper.fmt(ms)

    /** Tor kataklar uchun qisqa ko'rinish: "5:20 soat" yoki "45 daq". */
    private fun tile(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "%d:%02d soat".format(m / 60, m % 60) else "$m daq"
    }

    // ---------------- 2. Telefon ----------------
    private fun phoneView(start: Long): View {
        val body = column()
        if (!UsageHelper.hasAccess(this)) {
            val c = card()
            c.addView(iconBadge(R.drawable.ic_screen, Ui.PURPLE, Ui.TINT_PURPLE, 44))
            c.addView(text("Ilovalar statistikasi", 17f, Ui.TEXT, true).apply { setPadding(0, dp(10), 0, dp(4)) })
            c.addView(text("Qaysi ilovada qancha vaqt o'tirganingizni ko'rish uchun \"Foydalanish statistikasi\" ruxsati kerak. Ro'yxatdan shu ilovani topib yoqing.", 13.5f, Ui.MUTED).apply { setLineSpacing(0f, 1.15f) })
            c.addView(primaryButton("Ruxsat berish", intArrayOf(Ui.PURPLE_D, Ui.PURPLE)) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }, lp(t = dp(14)))
            body.addView(c)
            return page(header(Ui.HEADERS[1], "Raqamli farovonlik", "Telefon", "Ekran vaqti va ilova limitlari", 56), 36, body)
        }
        val pr = Store.prefs(this)
        val r = UsageHelper.query(this, start, start + 86_400_000L)
        val total = r.apps.sumOf { it.ms }

        val anyLimit = Guard.child(this) || pr.all.any { (k, v) -> k.startsWith("limit_") && v is Int && v != 0 }
        if (anyLimit) body.addView(guardStatusCard(), lp(b = dp(12)))

        if (r.apps.isNotEmpty()) body.addView(hint("👇 Ilovani bosing va kuniga necha daqiqa ruxsat berishni tanlang."))
        val strict = pr.getBoolean("strict", false)
        val sc = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sc.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("Qat'iy rejim", 14.5f, Ui.TEXT, true))
            addView(text(if (strict) "15 daqiqalik ruxsat tugmasi yo'q" else "Limit tugaganda 15 daqiqa ruxsat bor", 12f, Ui.MUTED))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sc.addView(Switch(this).apply {
            isChecked = strict
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Ui.PURPLE, Color.parseColor("#C9D6D3")))
            setOnCheckedChangeListener { _, v -> pr.edit().putBoolean("strict", v).apply(); render() }
        })

        val list = card(14)
        val max = (r.apps.firstOrNull()?.ms ?: 1L).toFloat()
        val apps = r.apps.take(30)
        for ((idx, a) in apps.withIndex()) {
            val lim = Guard.rule(this, a.pkg)
            val over = lim > 0 && a.ms >= lim * 60_000L
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8))
                setOnClickListener {
                    if (Guard.child(this@MainActivity) && (Guard.parentLimits(this@MainActivity)[a.pkg] ?: 0) != 0) {
                        Toast.makeText(this@MainActivity, "Bu limitni ota-onangiz qo'ygan", Toast.LENGTH_SHORT).show(); return@setOnClickListener
                    }
                    val apply = {
                        limitDialog(a.label, lim, Guard.child(this@MainActivity).not()) { nx ->
                            val e = pr.edit()
                            if (nx == 0) e.remove("limit_${a.pkg}") else e.putInt("limit_${a.pkg}", nx)
                            e.apply(); render()
                        }
                    }
                    if (Guard.needsPin(this@MainActivity)) askPin("Limitni o'zgartirish uchun ota-ona PIN kodi kerak") { apply() } else apply()
                }
            }
            val icon = ImageView(this).apply {
                try { setImageDrawable(packageManager.getApplicationIcon(a.pkg)) } catch (e: Exception) { setImageResource(R.drawable.ic_screen) }
                post { roundClip(dp(11).toFloat()) }
            }
            row.addView(icon, LinearLayout.LayoutParams(dp(38), dp(38)))
            val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(10), 0) }
            mid.addView(text(a.label, 14f, Ui.TEXT, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            mid.addView(text(UsageHelper.fmt(a.ms), 11.5f, if (over) Ui.RED else Ui.MUTED))
            val track = FrameLayout(this).apply { background = Ui.rounded(Ui.LINE, dp(4).toFloat()) }
            val frac = (a.ms / max).coerceIn(0.03f, 1f)
            track.addView(View(this).apply { background = Ui.rounded(if (over) Ui.ORANGE else Ui.PURPLE, dp(4).toFloat()) },
                FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT).also { lpv ->
                    track.post { lpv.width = (track.width * frac).toInt(); track.requestLayout() }
                })
            mid.addView(track, lp(h = dp(6), t = dp(5)))
            row.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(when {
                lim == -2 -> pill("bloklangan", Color.WHITE, Ui.RED)
                lim == -1 -> pill("ish soatida yopiq", Ui.PURPLE_D, Ui.TINT_PURPLE)
                over -> pill("limit ${UsageHelper.fmt(lim * 60_000L)}", Ui.RED, Ui.TINT_ORANGE)
                lim > 0 -> pill("limit ${UsageHelper.fmt(lim * 60_000L)}", Ui.GREEN_D, Ui.TINT_GREEN)
                else -> pill("+ limit", Ui.PURPLE_D, Ui.TINT_PURPLE)
            })
            list.addView(row)
            if (idx < apps.size - 1) list.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, lp(h = 1))
        }
        if (apps.isEmpty()) list.addView(text("Bu kun uchun ma'lumot yo'q.", 14f, Ui.MUTED).apply { setPadding(dp(4), dp(8), dp(4), dp(8)) })
        body.addView(list, lp(b = dp(12)))
        if (anyLimit) body.addView(sc, lp(b = dp(10)))

        return page(header(Ui.HEADERS[1], "Raqamli farovonlik", short(total),
            "Jami ekran vaqti • qulf ${r.unlocks} marta ochildi", 56), 36, body)
    }

    // ---------------- Fitnes ----------------
    /** Mashg'ulot kartasidagi rasm: shu mashg'ulotni eng yaxshi tanitadigan harakat. */
    private val COVER = mapOf("yoga" to "tree", "back" to "catcow", "office" to "seat_twist", "strength" to "squat")

    private fun fitnessView(): View {
        val body = column()
        val streak = Fitness.streak(this)

        // mashg'ulotlar
        for (w in Fitness.WORKOUTS) {
            val c = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            // mashg'ulotdan bitta harakat rasmi: nima qilinishi darhol ko'rinadi
            val pose = w.steps.firstNotNullOfOrNull { Poses.forStep(it.name) }.let { d -> Poses.byId(COVER[w.id]) ?: d }
            c.addView(FrameLayout(this).apply {
                background = Ui.rounded(Color.argb(38, Color.red(w.colors[0]), Color.green(w.colors[0]), Color.blue(w.colors[0])), dp(16).toFloat())
                if (pose != null) addView(PoseView(context).apply { hints = false; anim = pose; frame = if (pose.holds) 0 else pose.peak }, FrameLayout.LayoutParams(dp(66), dp(66), Gravity.CENTER))
                else addView(text(w.emoji, 32f).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }, LinearLayout.LayoutParams(dp(74), dp(74)))
            c.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0)
                addView(text(w.title, 15f, Ui.TEXT, true))
                addView(text("${w.minutes} daq • ${if (w.id == "breath") "4-4-6 nafas" else "${w.poses} ta mashq"} • ${w.sub}", 12f, Ui.MUTED))
                val n = Store.prefs(this@MainActivity).getInt("cnt_${w.id}", 0)
                if (n > 0) addView(text("$n marta bajarilgan", 11f, Ui.GREEN))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(pill("▶", Color.WHITE, w.colors[1]).apply { textSize = 15f; contentDescription = "Boshlash"; setPadding(dp(16), dp(10), dp(16), dp(10)) })
            c.setOnClickListener { startActivity(Intent(this, WorkoutActivity::class.java).putExtra("id", w.id)) }
            body.addView(c, lp(b = dp(10)))
        }

        // kunlik vazifalar
        val tc = card()
        tc.addView(text("Bugungi vazifalar", 15f, Ui.TEXT, true).apply { setPadding(0, 0, 0, dp(4)) })
        val tasks = Fitness.tasks(this)
        tasks.forEachIndexed { i, t ->
            tc.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(9), 0, dp(9))
                addView(text((if (t.ok) "✅ " else "⬜ ") + t.title, 14f, Ui.TEXT), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(text(t.value, 14f, if (t.ok) Ui.GREEN else Ui.TEXT, true))
            })
            if (i < tasks.size - 1) tc.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, lp(h = 1))
        }
        tc.addView(text("4 vazifadan 3 tasini bajarsangiz, kun seriyaga qo'shiladi", 12f, Ui.MUTED).apply { setPadding(0, dp(6), 0, 0) })
        body.addView(tc, lp(b = dp(12)))

        // nishonlar
        val bc = card()
        bc.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text("Nishonlar", 15f, Ui.TEXT, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(text("⭐ ${Fitness.stars(this@MainActivity)}", 18f, Ui.AMBER, true))
        })
        val badges = Fitness.badges(this)
        badges.chunked(4).forEach { rowB ->
            bc.addView(LinearLayout(this).apply {
                setPadding(0, dp(10), 0, 0)
                rowB.forEach { b ->
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; alpha = if (b.got) 1f else 0.3f
                        addView(text(b.emoji, 28f).apply { gravity = Gravity.CENTER })
                        addView(text(b.name, 12f, Ui.MUTED).apply { gravity = Gravity.CENTER })
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }
            })
        }
        body.addView(bc, lp(b = dp(12)))
        body.addView(hint("Og'riq yoki bosh aylanishi bo'lsa, mashqni to'xtating. Surunkali kasalligingiz bo'lsa, avval shifokor bilan maslahatlashing."))

        val title = if (streak > 0) "🔥 $streak kunlik seriya" else "Bugun nima qilamiz?"
        val subT = if (streak > 0) "Ertaga ham bajarsangiz — ${streak + 1} kun!" else "5–15 daqiqalik mashg'ulotlar, jihozsiz"
        return page(header(intArrayOf(Ui.PURPLE, Color.parseColor("#E96A8D"), Color.parseColor("#F29A76")), "Fitnes va yoga", title, subT, 40, dateNav = false), 22, body)
    }

    // ---------------- 3. Xarita ----------------
    private fun mapView(start: Long): View {
        val pts = Store.day(this, start)
        val stops = Store.stops(pts)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(header(Ui.HEADERS[2], "Kunlik yo'l • ${dayTitle(start)}", "${"%.1f".format(Store.walkedKm(this, start))} km",
            if (stops.isEmpty()) "To'xtash joylari yo'q" else "${stops.size} ta to'xtash joyi", 22))

        val m = MapView(this)
        m.setTileSource(TileSourceFactory.MAPNIK)
        m.setMultiTouchControls(true)
        m.zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        m.controller.setZoom(15.0)

        // Joriy joylashuv (ko'k nuqta)
        val loc = MyLocationNewOverlay(GpsMyLocationProvider(this).apply {
            addLocationSource(LocationManager.NETWORK_PROVIDER)
        }, m)
        val dot = blueDot()
        loc.setPersonIcon(dot); loc.setDirectionIcon(dot)
        loc.setPersonAnchor(0.5f, 0.5f); loc.setDirectionAnchor(0.5f, 0.5f)
        if (hasLocation()) loc.enableMyLocation()
        m.overlays.add(loc)
        myLoc = loc

        if (pts.isNotEmpty()) {
            val geo = pts.map { GeoPoint(it.lat, it.lon) }
            val line = Polyline(m)
            line.setPoints(geo)
            line.outlinePaint.color = Ui.MAP_BLUE
            line.outlinePaint.strokeWidth = dp(5).toFloat()
            line.outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
            m.overlays.add(line)
            for ((i, s) in stops.withIndex()) {
                val mk = Marker(m)
                mk.position = GeoPoint(s.lat, s.lon)
                mk.icon = numberDot("${i + 1}", Ui.ORANGE)
                mk.title = "${i + 1}-joy: ${tf.format(Date(s.from))}–${tf.format(Date(s.to))}"
                mk.subDescription = UsageHelper.fmt(s.to - s.from)
                mk.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                m.overlays.add(mk)
            }
            m.controller.setCenter(geo.last())
            if (geo.size > 1) {
                val bb = BoundingBox.fromGeoPoints(geo)
                m.post { try { m.zoomToBoundingBox(bb, false, dp(48)) } catch (e: Exception) { } }
            }
        } else {
            // Yo'l yo'q: oxirgi ma'lum joyga, keyin GPS topgach o'sha yerga o'tamiz
            lastKnown()?.let { m.controller.setCenter(it) } ?: m.controller.setCenter(GeoPoint(41.3111, 69.2797))
            loc.runOnFirstFix { runOnUiThread { loc.myLocation?.let { m.controller.animateTo(it) } } }
        }
        map = m

        val mapBox = FrameLayout(this).apply { elevation = dp(3).toFloat() }
        mapBox.addView(m)
        mapBox.post { mapBox.roundClip(dp(22).toFloat()) }
        // "Mening joyim" tugmasi
        mapBox.addView(FrameLayout(this).apply {
            background = Ui.rounded(Color.WHITE, dp(24).toFloat())
            elevation = dp(6).toFloat()
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_my_location); imageTintList = ColorStateList.valueOf(Ui.MAP_BLUE) },
                FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            setOnClickListener { goToMyLocation() }
        }, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END or Gravity.BOTTOM).apply { setMargins(0, 0, dp(12), dp(12)) })
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        wrap.addView(mapBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        if (stops.isNotEmpty()) {
            val c = card(12)
            for ((i, s) in stops.take(3).withIndex()) {
                c.addView(LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(3))
                    addView(text("${i + 1}", 12f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = Ui.rounded(Ui.ORANGE, dp(8).toFloat()) },
                        LinearLayout.LayoutParams(dp(24), dp(24)))
                    addView(text("${tf.format(Date(s.from))}–${tf.format(Date(s.to))}", 13.5f, Ui.TEXT, true).apply { setPadding(dp(10), 0, 0, 0) },
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(text(UsageHelper.fmt(s.to - s.from), 12.5f, Ui.MUTED))
                })
            }
            wrap.addView(c, lp(t = dp(12)))
        } else if (pts.isEmpty()) {
            wrap.addView(hint(if (Store.prefs(this).getBoolean("on", false)) "Bugungi yo'l hali yozilmagan. Ko'k nuqta — hozirgi joyingiz."
                              else "Yo'lni yozish uchun Asosiy → Sozlamalarda kuzatuvni yoqing. Ko'k nuqta — hozirgi joyingiz."), lp(t = dp(6)))
        }
        box.addView(wrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return box
    }

    private fun lastKnown(): GeoPoint? {
        if (!hasLocation()) return null
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        return try {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let { GeoPoint(it.latitude, it.longitude) }
        } catch (e: SecurityException) { null }
    }

    private fun goToMyLocation() {
        if (!hasLocation()) { askPermissions(); return }
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        if (!lm.isLocationEnabled) {
            Toast.makeText(this, "Telefonda joylashuv (GPS) o'chiq. Uni yoqing.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        val m = map ?: return
        val loc = myLoc ?: return
        loc.enableMyLocation()
        val here = loc.myLocation ?: lastKnown()
        if (here != null) { m.controller.animateTo(here, 17.0, 600L) }
        else {
            Toast.makeText(this, "Joylashuv aniqlanmoqda…", Toast.LENGTH_SHORT).show()
            loc.runOnFirstFix { runOnUiThread { loc.myLocation?.let { m.controller.animateTo(it, 17.0, 600L) } } }
        }
    }

    /** Hozirgi joy uchun oq hoshiyali ko'k nuqta. */
    private fun blueDot(): android.graphics.Bitmap {
        val s = dp(24)
        val bmp = android.graphics.Bitmap.createBitmap(s, s, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = Color.parseColor("#331F7FD6"); cv.drawCircle(s / 2f, s / 2f, s / 2f, p)
        p.color = Color.WHITE; cv.drawCircle(s / 2f, s / 2f, s / 2f - dp(4), p)
        p.color = Ui.MAP_BLUE; cv.drawCircle(s / 2f, s / 2f, s / 2f - dp(6.5), p)
        return bmp
    }

    private fun numberDot(n: String, color: Int): android.graphics.drawable.Drawable {
        val s = dp(26)
        val bmp = android.graphics.Bitmap.createBitmap(s, s, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE; cv.drawCircle(s / 2f, s / 2f, s / 2f, p)
        p.color = color; cv.drawCircle(s / 2f, s / 2f, s / 2f - dp(2.5), p)
        p.color = Color.WHITE; p.textSize = dp(12).toFloat(); p.textAlign = android.graphics.Paint.Align.CENTER; p.isFakeBoldText = true
        cv.drawText(n, s / 2f, s / 2f + dp(4), p)
        return android.graphics.drawable.BitmapDrawable(resources, bmp)
    }

    // ---------------- 4. Hafta ----------------
    private fun weekView(): View {
        val body = column()
        val p = Store.prefs(this)
        val dfShort = SimpleDateFormat("EEE", Locale("uz"))
        val today = Store.dayStart(System.currentTimeMillis())
        val days = (6 downTo 0).map { today - it * 86_400_000L }
        val labels = days.map { dfShort.format(Date(it)).take(2).replaceFirstChar { c -> c.uppercase() } }
        val keys = days.map { Store.dayKey(it + 1000) }

        fun chart(icon: Int, tint: Int, bg: Int, title: String, sub: String, v: BarView) = card().apply {
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(iconBadge(icon, tint, bg, 32))
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0)
                    addView(text(title, 14.5f, Ui.TEXT, true)); addView(text(sub, 12f, Ui.MUTED))
                })
            })
            addView(v, lp(t = dp(8)))
        }

        body.addView(calendarCard(), lp(b = dp(12)))
        body.addView(dayDetailCard(if (selDay == 0L) today else selDay), lp(b = dp(12)))

        val sm = Weekly.summary(this)
        body.addView(card().apply {
            addView(text("JSST normalari bo'yicha", 15f, Ui.TEXT, true).apply { setPadding(0, 0, 0, dp(6)) })
            fun row(ok: Boolean, t: String) = addView(text((if (ok) "✅ " else "⬜ ") + t, 13.5f, Ui.TEXT).apply { setPadding(0, dp(4), 0, dp(4)) })
            row(sm.activeMin >= sm.activeGoal, "Faol daqiqalar: ${sm.activeMin} / ${sm.activeGoal}")
            row(sm.goalDays >= 5, "Qadam maqsadi: ${sm.goalDays} / 7 kun")
            row(sm.avgWater >= sm.waterGoal * 0.8f, "Suv: o'rtacha ${"%.1f".format(sm.avgWater)} / ${sm.waterGoal} stakan")
            sm.avgSleepMs?.let { row(it >= 7 * 3_600_000L, "Uyqu: o'rtacha ${Sleep.fmt(it)} (taxminiy)") }
            row(sm.avgSitMin < 8 * 60, "O'tirish: kuniga o'rtacha ${short(sm.avgSitMin * 60_000L)}")
        }, lp(b = dp(12)))

        val steps = keys.map { p.getInt("steps_$it", 0).toFloat() }
        body.addView(chart(R.drawable.ic_steps, Ui.GREEN, Ui.TINT_GREEN, "Qadamlar", "o'rtacha ${steps.average().toInt()} kuniga",
            BarView(this, steps, labels, steps.map { if (it >= 1000) "%.1fk".format(it / 1000) else it.toInt().toString() }, Ui.TEAL, Ui.GREEN)), lp(b = dp(12)))

        val sit = keys.map { p.getInt("sit_$it", 0).toFloat() }
        body.addView(chart(R.drawable.ic_sit, Ui.ORANGE, Ui.TINT_ORANGE, "O'tirgan vaqt", "kuniga necha soat",
            BarView(this, sit, labels, sit.map { "%.1f".format(it / 60) }, Ui.ORANGE2, Ui.ORANGE)), lp(b = dp(12)))

        val km = days.map { Store.walkedKm(this, it).toFloat() }
        body.addView(chart(R.drawable.ic_pin, Color.parseColor("#2B86DE"), Ui.TINT_BLUE, "Yurgan masofa", "jami ${"%.1f".format(km.sum())} km",
            BarView(this, km, labels, km.map { "%.1f".format(it) }, Color.parseColor("#55A7EC"), Ui.MAP_BLUE)), lp(b = dp(12)))

        if (UsageHelper.hasAccess(this)) {
            val scr = days.map { UsageHelper.query(this, it, it + 86_400_000L).apps.sumOf { a -> a.ms } / 3_600_000f }
            body.addView(chart(R.drawable.ic_screen, Ui.PURPLE, Ui.TINT_PURPLE, "Ekran vaqti", "o'rtacha ${"%.1f".format(scr.average())} soat",
                BarView(this, scr, labels, scr.map { "%.1f".format(it) }, Ui.PURPLE, Ui.PURPLE_D)), lp(b = dp(12)))
            val sl = days.map { (Sleep.night(this, it)?.ms ?: 0L) / 3_600_000f }
            if (sl.any { it > 0f }) body.addView(chart(R.drawable.ic_moon, Ui.PURPLE_D, Ui.TINT_PURPLE, "Uyqu (taxminiy)", "kuniga necha soat",
                BarView(this, sl, labels, sl.map { if (it > 0f) "%.1f".format(it) else "–" }, Color.parseColor("#8E86E8"), Ui.PURPLE_D)), lp(b = dp(12)))
        } else body.addView(hint("Ekran vaqti grafigi uchun \"Telefon\" tabida ruxsat bering."))

        val avg = steps.average().toInt()
        return page(header(Ui.HEADERS[3], "Oxirgi 7 kun", "Haftalik hisobot", "o'rtacha ${"%,d".format(avg).replace(',', ' ')} qadam kuniga", 22, dateNav = false), -12, body)
    }

    // ---------------- 5. Oila ----------------
    private fun loadFamily() {
        if (Family.role(this) != "parent" || Family.loading || !Family.configured(this)) return
        Family.loading = true
        Thread {
            try { Family.children = Family.fetchChildren(this); Family.lastError = null; Family.fetchFamily(this); Family.fetchControls(this) }
            catch (e: Exception) { Family.lastError = Family.friendly(e) }
            Family.loading = false
            runOnUiThread {
                // hech narsa o'zgarmagan bo'lsa qayta chizmaymiz: xaritani surib turganda joyidan qochmasin
                val sig = "${Family.children}${Family.controls}${Family.lastError}${Family.parentCount}"
                if (tab == 4 && (sig != familySeen || familyMaps.isEmpty())) render()
                familySeen = sig
            }
        }.start()
    }

    private fun ago(ms: Long): String {
        if (ms <= 0) return "hali yo'q"
        val m = (System.currentTimeMillis() - ms) / 60_000
        return when { m < 1 -> "hozirgina"; m < 60 -> "$m daqiqa oldin"; m < 1440 -> "${m / 60} soat oldin"; else -> "${m / 1440} kun oldin" }
    }

    private fun familyView(): View {
        val body = column()
        val role = Family.role(this)
        val code = Family.code(this)
        val sub = when (role) { "parent" -> "Kod: ${Family.pretty(code)}"; "child" -> "Ota-ona bilan ulangan"; else -> "Farzandingiz holatini kuzating" }

        if (!Family.configured(this)) {
            val c = card()
            c.addView(iconBadge(R.drawable.ic_family, Ui.PINK, Ui.TINT_PINK, 44))
            c.addView(text("Oila rejimi hali sozlanmagan", 17f, Ui.TEXT, true).apply { setPadding(0, dp(10), 0, dp(4)) })
            c.addView(text("Bu versiyada Firebase ulanmagan. Keyingi yangilanishda yoqiladi.", 13.5f, Ui.MUTED))
            body.addView(c)
            return page(header(Ui.HEADERS[4], "Oila", "Oila rejimi", sub, 56, dateNav = false), 36, body)
        }

        when (role) {
            "" -> {
                val parent = card()
                parent.addView(iconBadge(R.drawable.ic_family, Ui.PINK, Ui.TINT_PINK, 44))
                parent.addView(text("Men ota-onaman", 17f, Ui.TEXT, true).apply { setPadding(0, dp(10), 0, dp(4)) })
                parent.addView(text("Kod olasiz. Shu kodni bolaning telefonidagi ilovaga kiritasiz, keyin uning ko'rsatkichlari shu yerda ko'rinadi.", 13.5f, Ui.MUTED).apply { setLineSpacing(0f, 1.15f) })
                parent.addView(primaryButton(if (Family.loading) "Kutilmoqda…" else "Kod olish", intArrayOf(Ui.PINK, Color.parseColor("#E96A8D"))) {
                    if (Family.loading) return@primaryButton
                    Family.loading = true; render()
                    Thread {
                        val err = try { Family.createFamily(this); FamilyJob.schedule(this); null } catch (e: Exception) { Family.friendly(e) }
                        Family.loading = false
                        runOnUiThread { if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show(); render(); loadFamily() }
                    }.start()
                }, lp(t = dp(14)))
                body.addView(parent, lp(b = dp(12)))

                val child = card()
                child.addView(iconBadge(R.drawable.ic_link, Ui.GREEN, Ui.TINT_GREEN, 44))
                child.addView(text("Bu bolaning telefoni", 17f, Ui.TEXT, true).apply { setPadding(0, dp(10), 0, dp(4)) })
                child.addView(text("Ota-onadagi kodni kiriting. Qadam, ekran vaqti, ilovalar va joylashuv ota-onaga ko'rinadi.", 13.5f, Ui.MUTED).apply { setLineSpacing(0f, 1.15f) })
                fun field(hint: String) = android.widget.EditText(this).apply {
                    this.hint = hint; setText(drafts[hint] ?: "")
                    addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, n: Int) {}
                        override fun onTextChanged(c: CharSequence?, a: Int, b: Int, n: Int) {}
                        override fun afterTextChanged(e: android.text.Editable) { drafts[hint] = e.toString() }
                    })
                    textSize = 16f; setTextColor(Ui.TEXT); setHintTextColor(Ui.NAV_OFF)
                    background = Ui.rounded(Ui.LINE, dp(14).toFloat()); setPadding(dp(14), dp(12), dp(14), dp(12)); isSingleLine = true
                }
                val nameIn = field("Ismi (masalan, Ali)")
                val ageIn = field("Yoshi (masalan, 12)").apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER }
                val codeIn = field("Kod: XXXX-XXXX").apply {
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                }
                child.addView(nameIn, lp(t = dp(12)))
                child.addView(ageIn, lp(t = dp(8)))
                child.addView(codeIn, lp(t = dp(8)))
                val pinIn = field("Ota-ona PIN kodi (4–8 raqam)").apply {
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
                }
                child.addView(pinIn, lp(t = dp(8)))
                child.addView(text("PIN kodni ota-ona kiritadi. U bilan ilovani o'chirish, kuzatuvni to'xtatish va bloklarni ochish mumkin.", 12f, Ui.MUTED).apply { setPadding(dp(4), dp(6), 0, 0) })
                child.addView(primaryButton(if (Family.loading) "Kutilmoqda…" else "Ulanish") {
                    if (Family.loading) return@primaryButton
                    val cd = codeIn.text.toString(); val nm = nameIn.text.toString()
                    val pin = pinIn.text.toString()
                    if (pin.length !in 4..8) { Toast.makeText(this, "Ota-ona PIN kodini kiriting (4–8 raqam)", Toast.LENGTH_LONG).show(); return@primaryButton }
                    ageIn.text.toString().toIntOrNull()?.takeIf { it in 1..99 }?.let { Store.prefs(this).edit().putInt("fam_age", it).apply() }
                    Family.loading = true; render()
                    Thread {
                        val err = try { Family.joinAsChild(this, cd, nm); Guard.setPin(this, pin); null } catch (e: Exception) { Family.friendly(e) }
                        Family.loading = false
                        runOnUiThread {
                            Toast.makeText(this, err ?: "Ulandi ✅", Toast.LENGTH_LONG).show()
                            if (err == null) drafts.clear()
                            if (err == null && !Store.prefs(this).getBoolean("on", false)) setTracking(true)
                            if (err == null && !Guard.adminActive(this)) try { startActivity(Guard.adminIntent(this)) } catch (e: Exception) { }
                            render()
                        }
                    }.start()
                }, lp(t = dp(12)))
                body.addView(child, lp(b = dp(12)))

                val second = card()
                second.addView(iconBadge(R.drawable.ic_family, Ui.PURPLE, Ui.TINT_PURPLE, 44))
                second.addView(text("Men ikkinchi ota-onaman", 17f, Ui.TEXT, true).apply { setPadding(0, dp(10), 0, dp(4)) })
                second.addView(text("Oila allaqachon bor bo'lsa: birinchi ota-onadagi oila kodi va \"2-ota-ona kaliti\"ni kiriting. Ikkalangiz ham hamma farzandlarni ko'rasiz.", 13.5f, Ui.MUTED).apply { setLineSpacing(0f, 1.15f) })
                val famIn = field("Oila kodi: XXXX-XXXX").apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS }
                val keyIn = field("Kalit: 6 belgi").apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS }
                second.addView(famIn, lp(t = dp(12)))
                second.addView(keyIn, lp(t = dp(8)))
                second.addView(primaryButton(if (Family.loading) "Kutilmoqda…" else "Oilaga qo'shilish", intArrayOf(Ui.PURPLE_D, Ui.PURPLE)) {
                    if (Family.loading) return@primaryButton
                    val cd = famIn.text.toString(); val k = keyIn.text.toString()
                    Family.loading = true; render()
                    Thread {
                        val err = try { Family.joinAsParent(this, cd, k); FamilyJob.schedule(this); null } catch (e: Exception) { Family.friendly(e) }
                        Family.loading = false
                        runOnUiThread { if (err == null) drafts.clear(); Toast.makeText(this, err ?: "Oilaga qo'shildingiz ✅", Toast.LENGTH_LONG).show(); render(); loadFamily() }
                    }.start()
                }, lp(t = dp(12)))
                body.addView(second, lp(b = dp(10)))
                body.addView(hint("Bola telefonida doim \"Ota-ona bilan ulangan\" degan yozuv ko'rinib turadi. Ma'lumot har 5 daqiqada yuboriladi, buning uchun kuzatuv yoqilgan bo'lishi kerak."))
            }
            "child" -> {
                val p = Store.prefs(this)
                val c = card()
                c.addView(LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(Avatar.view(this@MainActivity, Avatar.get(this@MainActivity), p.getString("fam_name", "") ?: "", 44).apply {
                        setOnClickListener { avatarDialog() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
                        addView(text("Ota-ona bilan ulangan", 16f, Ui.TEXT, true))
                        addView(text("Oxirgi yuborish: ${ago(p.getLong("fam_sent", 0L))}", 12.5f, Ui.MUTED))
                    })
                })
                c.addView(text("Ota-onangiz quyidagilarni ko'radi: qadamlar, o'tirgan vaqt, yurgan masofa, ekran vaqti, eng ko'p ishlatilgan ilovalar va joylashuv (bugungi yo'l).", 13.5f, Ui.MUTED).apply {
                    setPadding(0, dp(12), 0, 0); setLineSpacing(0f, 1.15f)
                })
                body.addView(sosButton(), lp(b = dp(12)))
                body.addView(protectionCard(), lp(b = dp(12)))
                if (!p.getBoolean("on", false))
                    c.addView(pill("Kuzatuv o'chiq: ma'lumot yuborilmayapti", Ui.RED, Ui.TINT_ORANGE), lp(LinearLayout.LayoutParams.WRAP_CONTENT, t = dp(10)))
                c.addView(primaryButton(if (Family.loading) "Yuborilmoqda…" else "Hozir yuborish") {
                    if (Family.loading) return@primaryButton
                    Family.loading = true; render()
                    Thread {
                        val err = try { Family.push(this); null } catch (e: Exception) { Family.friendly(e) }
                        Family.loading = false
                        runOnUiThread { Toast.makeText(this, err ?: "Yuborildi ✅", Toast.LENGTH_SHORT).show(); render() }
                    }.start()
                }, lp(t = dp(14)))
                c.addView(text("Uzish", 14f, Ui.MUTED, true).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(4))
                    setOnClickListener {
                        android.app.AlertDialog.Builder(this@MainActivity).setMessage("Ota-ona bilan aloqa uzilsinmi?")
                            .setPositiveButton("Uzish") { _, _ ->
                                if (Guard.needsPin(this@MainActivity)) askPin("Uzish uchun ota-ona PIN kodi kerak") { Family.leave(this@MainActivity); render() }
                                else { Family.leave(this@MainActivity); render() }
                            }
                            .setNegativeButton("Yo'q", null).show()
                    }
                })
                body.addView(c)
            }
            else -> {   // ota-ona
                val codeCard = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                codeCard.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text("Bola telefoniga kiritiladigan kod", 12f, Ui.MUTED))
                    addView(text(Family.pretty(code), 26f, Ui.PINK, true).apply { letterSpacing = 0.08f })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                codeCard.addView(pill(if (Family.loading) "…" else "Yangilash", Color.WHITE, Ui.PINK).apply {
                    setPadding(dp(14), dp(8), dp(14), dp(8)); setOnClickListener { loadFamily(); render() }
                })
                body.addView(codeCard, lp(b = dp(12)))
                Family.lastError?.let { body.addView(pill(it, Ui.RED, Ui.TINT_ORANGE), lp(LinearLayout.LayoutParams.WRAP_CONTENT, b = dp(10))) }
                if (Family.children.isEmpty()) {
                    body.addView(card().apply {
                        addView(text(if (Family.loading) "Yuklanmoqda…" else "Hali bola ulanmagan", 16f, Ui.TEXT, true))
                        addView(text("Bolaning telefoniga shu ilovani o'rnating, \"Oila\" tabida \"Bu bolaning telefoni\" ni tanlang va yuqoridagi kodni kiriting.", 13.5f, Ui.MUTED).apply {
                            setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.15f)
                        })
                    })
                }
                val now = System.currentTimeMillis()
                Family.children.filter { it.sosAt > 0 && now - it.sosAt < 6 * 3_600_000L }.forEach { ch ->
                    body.addView(card().apply {
                        background = Ui.rounded(Ui.RED, dp(22).toFloat())
                        addView(text("🆘 ${ch.name} yordam so'radi", 17f, Color.WHITE, true))
                        addView(text("${ago(ch.sosAt)} • pastda joylashuvi bor. Darhol bog'laning.", 13f, Color.WHITE))
                    }, lp(b = dp(12)))
                }
                if (Family.children.isNotEmpty()) body.addView(cupCard(Family.children), lp(b = dp(12)))
                if (Family.children.size >= 2) {
                    body.addView(summaryCard(Family.children), lp(b = dp(12)))
                    familyMap(Family.children)?.let { body.addView(it, lp(b = dp(12))) }
                }
                for (ch in Family.children) body.addView(childCard(ch), lp(b = dp(12)))
                body.addView(secondParentCard(), lp(b = dp(12)))
            }
        }
        val title = when {
            role == "parent" && Family.children.size == 1 -> Family.children[0].name
            role == "parent" && Family.children.size > 1 -> "${Family.children.size} farzand"
            else -> "Oila rejimi"
        }
        val sub2 = if (role == "parent") "Kod: ${Family.pretty(code)} • ${Family.parentCount} ota-ona" else sub
        return page(header(Ui.HEADERS[4], "Oila", title, sub2, 56, dateNav = false), 36, body)
    }

    private fun sosButton(): View = primaryButton("🆘  SOS — yordam kerak", intArrayOf(Ui.RED, Color.parseColor("#E5673A"))) {
        android.app.AlertDialog.Builder(this)
            .setTitle("SOS yuborilsinmi?")
            .setMessage("Ota-onangizga darhol xabar va joylashuvingiz yuboriladi.")
            .setPositiveButton("Yuborish") { _, _ ->
                Thread {
                    val err = try { Family.sos(this); null } catch (e: Exception) { Family.friendly(e) }
                    runOnUiThread {
                        Toast.makeText(this, if (err == null) "SOS yuborildi. Ota-onangiz xabar oladi." else "$err Shoshilinch bo'lsa 112 ga qo'ng'iroq qiling.", Toast.LENGTH_LONG).show()
                        if (err != null) try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))) } catch (e: Exception) { }
                    }
                }.start()
            }
            .setNeutralButton("112 ga qo'ng'iroq") { _, _ -> try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))) } catch (e: Exception) { } }
            .setNegativeButton("Bekor", null).show()
    }

    /** Oilaviy musobaqa: joriy hafta qadamlari reytingi (ota-ona ham qatnashadi). */
    private fun cupCard(list: List<Family.Child>): View {
        val me = Fitness.weekSteps(this)
        val myName = Health.profile(this)?.name?.ifBlank { null } ?: "Men"
        val rows = (list.map { Triple(it.name + if (it.age > 0) ", ${it.age} yosh" else "", it.week, it.avatar to it.name) } +
            Triple("$myName (siz)", me, Avatar.get(this) to myName)).sortedByDescending { it.second }
        val cal = Calendar.getInstance()
        val daysLeft = (8 - cal.get(Calendar.DAY_OF_WEEK)) % 7
        val c = card()
        c.addView(text("🏆 Haftalik qadam kubogi", 15f, Ui.TEXT, true))
        c.addView(text(if (daysLeft == 0) "Bugun yakshanba — oxirgi kun!" else "Yakshanbagacha $daysLeft kun qoldi", 12f, Ui.MUTED).apply { setPadding(0, dp(2), 0, dp(6)) })
        rows.forEachIndexed { i, (name, steps, av) ->
            c.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(7), 0, dp(7))
                addView(text(when (i) { 0 -> "🥇"; 1 -> "🥈"; 2 -> "🥉"; else -> "${i + 1}." }, 18f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(Avatar.view(this@MainActivity, av.first, av.second, 30), LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(10) })
                addView(text(name, 14f, Ui.TEXT, i == 0), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(text("%,d".format(steps).replace(',', ' '), 14.5f, Ui.TEXT, true))
            })
        }
        c.addView(text("Farzandning qadamlari uning telefonida 2.0 versiya bo'lsa ko'rinadi", 12f, Ui.MUTED).apply { setPadding(0, dp(6), 0, 0) })
        return c
    }

    /** Ko'p bolali oila: hamma farzandlar bitta ro'yxatda. */
    private fun summaryCard(list: List<Family.Child>): View {
        val c = card()
        c.addView(text("Farzandlar", 15f, Ui.TEXT, true).apply { setPadding(dp(2), 0, 0, dp(6)) })
        val now = System.currentTimeMillis()
        list.forEachIndexed { i, ch ->
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
            row.addView(Avatar.view(this, ch.avatar, ch.name, 38), LinearLayout.LayoutParams(dp(38), dp(38)))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            col.addView(text(ch.name + if (ch.age > 0) "  •  ${ch.age} yosh" else "", 14.5f, Ui.TEXT, true))
            val lim = Health.screenLimitForAge(ch.age)
            val scrBad = lim > 0 && ch.screenMs >= lim * 60_000L
            val stale = now - ch.updated > 3_600_000L
            val chips = LinearLayout(this).apply { setPadding(0, dp(4), 0, 0) }
            fun chip(t: String, fg: Int, bg: Int) = chips.addView(pill(t, fg, bg), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(5) })
            chip("🚶 ${ch.steps}", Ui.GREEN_D, Ui.TINT_GREEN)
            chip("📱 ${short(ch.screenMs)}", if (scrBad) Ui.RED else Ui.PURPLE_D, if (scrBad) Ui.TINT_ORANGE else Ui.TINT_PURPLE)
            if (stale) chip(ago(ch.updated), Ui.RED, Ui.TINT_ORANGE)
            col.addView(chips)
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(text("⋮", 22f, Ui.MUTED, true).apply { setPadding(dp(12), 0, dp(2), 0); setOnClickListener { childMenu(ch) } })
            row.setOnLongClickListener { childMenu(ch); true }
            c.addView(row)
            if (i < list.size - 1) c.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, lp(h = 1))
        }
        return c
    }

    /** Hamma farzandlar bitta xaritada. */
    private fun familyMap(list: List<Family.Child>): View? {
        val located = list.filter { it.lat != null && it.lon != null }
        if (located.size < 2) return null
        val m = MapView(this)
        m.setTileSource(TileSourceFactory.MAPNIK)
        m.setMultiTouchControls(true)
        m.zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        val colors = intArrayOf(Ui.PINK, Ui.MAP_BLUE, Ui.GREEN, Ui.ORANGE, Ui.PURPLE_D, Ui.TEAL)
        val pts = located.mapIndexed { i, ch ->
            val gp = GeoPoint(ch.lat!!, ch.lon!!)
            m.overlays.add(Marker(m).apply {
                position = gp; icon = numberDot(ch.name.take(1).uppercase(), colors[i % colors.size])
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); title = "${ch.name} • ${ago(ch.locAt)}"
            })
            gp
        }
        m.setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
        m.addOnFirstLayoutListener { _, _, _, _, _ ->
            val box = BoundingBox.fromGeoPoints(pts)
            if (box.latitudeSpan < 0.002 && box.longitudeSpanWithDateLine < 0.002) { m.controller.setZoom(16.0); m.controller.setCenter(box.centerWithDateLine) }
            else m.zoomToBoundingBox(box.increaseByScale(1.4f), false)
        }
        m.controller.setZoom(13.0); m.controller.setCenter(pts[0])
        familyMaps.add(m)
        val c = card(10)
        c.addView(text("Hammasi xaritada", 15f, Ui.TEXT, true).apply { setPadding(dp(4), 0, 0, dp(8)) })
        val box = FrameLayout(this); box.addView(m); box.post { box.roundClip(dp(16).toFloat()) }
        c.addView(box, lp(h = dp(240)))
        return c
    }

    /** Ikkinchi ota-onani qo'shish. */
    private fun secondParentCard(): View {
        val c = card()
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(iconBadge(R.drawable.ic_family, Ui.PURPLE, Ui.TINT_PURPLE))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
                addView(text("Ikkinchi ota-ona", 14.5f, Ui.TEXT, true))
                addView(text("Hozir: ${Family.parentCount} ota-ona (ko'pi bilan 4)", 12f, Ui.MUTED))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        val key = Family.parentKey
        if (key != null) {
            c.addView(text("Ikkinchi ota-ona o'z telefonida \"Oila\" → \"Men ikkinchi ota-onaman\" ni tanlab, shularni kiritsin (24 soat amal qiladi):", 12.5f, Ui.MUTED).apply { setPadding(0, dp(10), 0, dp(6)); setLineSpacing(0f, 1.15f) })
            c.addView(text("Oila kodi: ${Family.pretty(Family.code(this))}\nKalit: $key", 18f, Ui.PURPLE_D, true).apply { letterSpacing = 0.05f })
        } else {
            c.addView(pill("Kalit olish", Color.WHITE, Ui.PURPLE).apply {
                gravity = Gravity.CENTER; setPadding(dp(14), dp(9), dp(14), dp(9))
                setOnClickListener {
                    Thread {
                        val err = try { Family.makeParentKey(this@MainActivity); null } catch (e: Exception) { Family.friendly(e) }
                        runOnUiThread { if (err != null) Toast.makeText(this@MainActivity, err, Toast.LENGTH_LONG).show(); render() }
                    }.start()
                }
            }, lp(t = dp(12)))
        }
        return c
    }

    private fun childMenu(ch: Family.Child) {
        android.app.AlertDialog.Builder(this).setTitle(ch.name)
            .setItems(arrayOf("🗑  Oiladan o'chirish")) { _, _ -> confirmRemoveChild(ch) }
            .setNegativeButton("Yopish", null).show()
    }

    private fun confirmRemoveChild(ch: Family.Child) {
        android.app.AlertDialog.Builder(this).setTitle("${ch.name} oiladan o'chirilsinmi?")
            .setMessage("Uning ma'lumotlari ro'yxatdan o'chadi, telefonidagi ilova oiladan uziladi va cheklovlar olib tashlanadi. Keyin qayta ulash uchun kodni yana kiritish kerak bo'ladi.")
            .setPositiveButton("O'chirish") { _, _ ->
                Thread {
                    val err = try { Family.removeChild(this, ch.uid); null } catch (e: Exception) { Family.friendly(e) }
                    runOnUiThread { Toast.makeText(this, err ?: "${ch.name} oiladan o'chirildi", Toast.LENGTH_LONG).show(); render() }
                }.start()
            }.setNegativeButton("Yo'q", null).show()
    }

    private fun childCard(ch: Family.Child): View {
        val c = card()
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(Avatar.view(this@MainActivity, ch.avatar, ch.name, 44), LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
                addView(text(ch.name + if (ch.age > 0) ", ${ch.age} yosh" else "", 17f, Ui.TEXT, true))
                addView(text("Yangilangan: ${ago(ch.updated)}", 12f, if (System.currentTimeMillis() - ch.updated > 3_600_000L) Ui.RED else Ui.MUTED))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (!ch.tracking) addView(pill("kuzatuv o'chiq", Ui.RED, Ui.TINT_ORANGE))
            addView(text("⋮", 24f, Ui.MUTED, true).apply {
                gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(4), 0)
                setOnClickListener { childMenu(ch) }
            })
        })
        // ko'rsatkichlar
        val grid = LinearLayout(this).apply { setPadding(0, dp(12), 0, 0) }
        fun stat(icon: Int, tint: Int, bg: Int, v: String, l: String) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.rounded(bg, dp(14).toFloat()); setPadding(dp(4), dp(10), dp(4), dp(10))
            addView(ImageView(context).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(tint) }, LinearLayout.LayoutParams(dp(20), dp(20)))
            addView(text(v, 14f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
            addView(text(l, 12f, Ui.MUTED))
        }
        val w = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) } }
        grid.addView(stat(R.drawable.ic_steps, Ui.GREEN, Ui.TINT_GREEN, "${ch.steps}", "qadam"), w())
        grid.addView(stat(R.drawable.ic_screen, Ui.PURPLE, Ui.TINT_PURPLE, tile(ch.screenMs), "ekran"), w())
        grid.addView(stat(R.drawable.ic_sit, Ui.ORANGE, Ui.TINT_ORANGE, tile(ch.sitMin * 60_000L), "o'tirgan"), w())
        grid.addView(stat(R.drawable.ic_pin, Ui.MAP_BLUE, Ui.TINT_BLUE, "%.1f km".format(ch.kmSafe), "yurgan"), w())
        c.addView(grid)
        val lim = Health.screenLimitForAge(ch.age)
        c.addView(text("Telefon qulfi ${ch.unlocks} marta ochildi • faol ${ch.active} daq / 60" +
            (if (lim > 0) "\nEkran vaqti tavsiyasi: kuniga ${lim / 60} soatgacha" else ""), 12.5f, Ui.MUTED).apply { setPadding(dp(4), dp(10), 0, 0) })

        // versiya va himoya holati
        val warn = mutableListOf<String>()
        if (ch.ver.isEmpty() || Updater.newer("1.7", ch.ver)) warn.add("Bolaning ilovasi eski (${ch.ver.ifEmpty { "1.4 dan oldingi" }}) — yangilang")
        if (!ch.usageOk) warn.add("Statistika ruxsati o'chiq")
        if (!ch.overlayOk) warn.add("\"Ustidan ko'rsatish\" ruxsati o'chiq — limitlar ishlamaydi")
        if (!ch.adminOk) warn.add("O'chirishdan himoya yoqilmagan")
        if (warn.isNotEmpty()) c.addView(text(warn.joinToString("\n") { "⚠️ $it" }, 12.5f, Ui.RED).apply {
            background = Ui.rounded(Ui.TINT_ORANGE, dp(12).toFloat()); setPadding(dp(10), dp(8), dp(10), dp(8)); setLineSpacing(0f, 1.2f)
        }, lp(t = dp(10)))

        // boshqaruv
        val ctl = Family.controls[ch.uid] ?: Family.Controls()
        fun save(n: Family.Controls) = Thread {
            val err = try { Family.saveControls(this, ch.uid, n); null } catch (e: Exception) { Family.friendly(e) }
            runOnUiThread { Toast.makeText(this, err ?: "Saqlandi. Bolaning telefoniga 1 daqiqa ichida yetib boradi", Toast.LENGTH_SHORT).show(); render() }
        }.start()
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(10), dp(6), dp(10))
            background = Ui.rounded(if (ctl.blockAll) Ui.TINT_ORANGE else Ui.BG, dp(14).toFloat())
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("Telefonni bloklash", 14.5f, if (ctl.blockAll) Ui.RED else Ui.TEXT, true))
                addView(text(if (ctl.blockAll) "Bloklangan: faqat qo'ng'iroq ishlaydi" else "Barcha ilovalar yopiladi, qo'ng'iroq ishlaydi", 12f, Ui.MUTED))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Switch(context).apply { isChecked = ctl.blockAll; setOnCheckedChangeListener { _, v -> save(ctl.copy(blockAll = v)) } })
        }, lp(t = dp(10)))
        c.addView(text("PIN kodni o'zgartirish", 13f, Ui.PINK, true).apply {
            setPadding(dp(4), dp(10), 0, 0)
            setOnClickListener {
                val f = numField("Yangi PIN (4–8 raqam)", "")
                formDialog("${ch.name}: ota-ona PIN kodi", f) {
                    if (f.text.length !in 4..8) "PIN 4 dan 8 gacha raqamdan iborat bo'lsin" else { save(ctl.copy(pinHash = Family.pinHash(f.text.toString()))); null }
                }
            }
        })

        c.addView(text("🗑  Bolani oiladan o'chirish", 14f, Ui.RED, true).apply {
            gravity = Gravity.CENTER; setPadding(dp(10), dp(12), dp(10), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Ui.TINT_ORANGE); setStroke(dp(1), Ui.RED) }
            setOnClickListener { confirmRemoveChild(ch) }
        }, lp(t = dp(12)))

        // ilovalar
        if (ch.apps.isNotEmpty()) {
            c.addView(text("Ko'p ishlatgan ilovalari", 14f, Ui.TEXT, true).apply { setPadding(0, dp(12), 0, dp(4)) })
            val max = ch.apps.maxOf { it.ms }.coerceAtLeast(1L).toFloat()
            for (a in ch.apps.take(12)) {
                c.addView(LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4))
                    addView(text(a.label, 13f, Ui.TEXT).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT))
                    val track = FrameLayout(context).apply { background = Ui.rounded(Ui.LINE, dp(4).toFloat()) }
                    val frac = (a.ms / max).coerceIn(0.03f, 1f)
                    track.addView(View(context).apply { background = Ui.rounded(Ui.PURPLE, dp(4).toFloat()) },
                        FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT).also { l -> track.post { l.width = (track.width * frac).toInt(); track.requestLayout() } })
                    addView(track, LinearLayout.LayoutParams(0, dp(6), 1f).apply { setMargins(dp(8), 0, dp(8), 0) })
                    addView(text(short(a.ms), 12f, Ui.MUTED))
                    if (a.pkg.isNotEmpty()) {
                        val l = ctl.limits[a.pkg] ?: 0
                        val over = l > 0 && a.ms >= l * 60_000L
                        addView(pill(when { l == -2 -> "blok"; l > 0 -> "limit $l daq"; else -> "+ limit" },
                            if (l == -2 || over) Color.WHITE else if (l > 0) Ui.GREEN_D else Ui.MUTED,
                            if (l == -2 || over) Ui.RED else if (l > 0) Ui.TINT_GREEN else Ui.LINE).apply {
                            setPadding(dp(8), dp(4), dp(8), dp(4))
                            setOnClickListener { limitDialog(a.label, l, false) { v -> save(ctl.copy(limits = ctl.limits + (a.pkg to v))) } }
                        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
                    }
                })
            }
        }

        // xarita
        if (ch.lat != null && ch.lon != null) {
            c.addView(text("Joylashuvi • ${ago(ch.locAt)}", 14f, Ui.TEXT, true).apply { setPadding(0, dp(12), 0, dp(6)) })
            val m = MapView(this)
            m.setTileSource(TileSourceFactory.MAPNIK)
            m.setMultiTouchControls(true)
            m.zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            val here = GeoPoint(ch.lat, ch.lon)
            if (ch.track.size > 1) {
                val line = Polyline(m)
                line.setPoints(ch.track.map { GeoPoint(it.lat, it.lon) })
                line.outlinePaint.color = Ui.PINK; line.outlinePaint.strokeWidth = dp(4).toFloat()
                m.overlays.add(line)
            }
            m.overlays.add(Marker(m).apply {
                position = here; icon = numberDot(ch.name.take(1).uppercase(), Ui.PINK)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); title = "${ch.name} • ${ago(ch.locAt)}"
            })
            m.controller.setZoom(15.0); m.controller.setCenter(here)
            // xarita ScrollView ichida: barmoq xaritada bo'lsa, sahifa aylanmasin
            m.setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
            val box = FrameLayout(this); box.addView(m); box.post { box.roundClip(dp(16).toFloat()) }
            c.addView(box, lp(h = dp(220)))
            c.addView(text("Xaritada ochish", 13.5f, Ui.MAP_BLUE, true).apply {
                setPadding(0, dp(10), 0, 0)
                setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${ch.lat},${ch.lon}?q=${ch.lat},${ch.lon}(${Uri.encode(ch.name)})"))) }
            })
            familyMaps.add(m)
        } else {
            c.addView(text("Joylashuv hali kelmagan (bolaning telefonida kuzatuv va GPS yoqilgan bo'lishi kerak).", 12.5f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })
        }
        return c
    }
}
