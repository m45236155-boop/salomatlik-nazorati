package uz.sogliq.nazorat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var content: FrameLayout
    private lateinit var dateLabel: TextView
    private var tab = 0
    private var dayOffset = 0
    private var map: MapView? = null
    private val tf = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val df = SimpleDateFormat("d-MMMM, EEEE", Locale("uz"))

    private val refresher = object : Runnable {
        override fun run() { if (tab != 2) render(); handler.postDelayed(this, 30_000) }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val cfg = Configuration.getInstance()
        cfg.userAgentValue = packageName
        cfg.osmdroidBasePath = File(cacheDir, "osm")
        cfg.osmdroidTileCache = File(cacheDir, "osm/tiles")

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }

        // sana navigatsiyasi
        val nav = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(28), dp(8), dp(4)) }
        val prev = Button(this).apply { text = "◀"; setOnClickListener { dayOffset--; render() } }
        val next = Button(this).apply { text = "▶"; setOnClickListener { if (dayOffset < 0) { dayOffset++; render() } } }
        dateLabel = TextView(this).apply { textSize = 17f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD }
        nav.addView(prev); nav.addView(dateLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); nav.addView(next)
        root.addView(nav)

        // tablar
        val tabs = LinearLayout(this)
        listOf("Bugun", "Telefon", "Xarita", "Hafta").forEachIndexed { i, n ->
            tabs.addView(Button(this).apply { text = n; setOnClickListener { tab = i; render() } },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(tabs)

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        askPermissions()
        render()
    }

    override fun onResume() { super.onResume(); map?.onResume(); handler.post(refresher); render() }
    override fun onPause() { super.onPause(); map?.onPause(); handler.removeCallbacks(refresher) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun askPermissions() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACTIVITY_RECOGNITION)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(c, p, r)
        render()
    }

    private fun dayStart() = Store.dayStart(System.currentTimeMillis()) + dayOffset * 86_400_000L

    private fun render() {
        val start = dayStart()
        dateLabel.text = if (dayOffset == 0) "Bugun" else df.format(Date(start))
        if (tab != 2) { map?.onPause(); map = null }
        content.removeAllViews()
        when (tab) {
            0 -> content.addView(healthView(start))
            1 -> content.addView(phoneView(start))
            2 -> content.addView(mapView(start))
            else -> content.addView(weekView())
        }
    }

    private fun tv(t: String, size: Float = 16f, bold: Boolean = false, color: Int = Color.BLACK) =
        TextView(this).apply {
            text = t; textSize = size; setTextColor(color); setPadding(dp(16), dp(6), dp(16), dp(6))
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun scroll(col: LinearLayout) = ScrollView(this).apply { addView(col) }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    // ---------------- 1. Salomatlik ----------------
    private fun healthView(start: Long): View {
        val p = Store.prefs(this)
        val key = Store.dayKey(start + 1000)
        val pts = Store.day(this, start)
        val col = column()
        val on = p.getBoolean("on", false)

        col.addView(tv(if (on) "● Kuzatuv yoqilgan" else "○ Kuzatuv o'chiq", 18f, true, if (on) Color.rgb(0, 140, 60) else Color.GRAY))
        col.addView(Button(this).apply {
            text = if (on) "Kuzatuvni o'chirish" else "Kuzatuvni yoqish"
            setOnClickListener {
                if (on) TrackerService.stop(this@MainActivity)
                else if (!TrackerService.start(this@MainActivity)) { askPermissions(); return@setOnClickListener }
                handler.postDelayed({ render() }, 500)
            }
        })
        col.addView(tv("Qadamlar: ${p.getInt("steps_$key", 0)}", 20f, true))
        col.addView(tv("Harakatsiz (o'tirgan) vaqt: ${UsageHelper.fmt(p.getInt("sit_$key", 0) * 60_000L)}", 18f))
        col.addView(tv("Yurilgan masofa (GPS): ${"%.1f".format(Store.km(pts))} km", 18f))

        val sit = p.getInt("sitMin", 45)
        col.addView(tv("Eslatma: har $sit daqiqada bir turish (soat 8–20 oralig'ida)", 16f))
        val row = LinearLayout(this)
        row.addView(Button(this).apply { text = "−5 daq"; setOnClickListener { p.edit().putInt("sitMin", maxOf(15, sit - 5)).apply(); render() } })
        row.addView(Button(this).apply { text = "+5 daq"; setOnClickListener { p.edit().putInt("sitMin", minOf(120, sit + 5)).apply(); render() } })
        col.addView(row)
        col.addView(tv("Eslatma: qadamni telefon sezadi. Ish paytida telefonni cho'ntakda yoki yoningizda olib yuring, aks holda yurganingizni bilmaydi.", 13f, false, Color.GRAY))
        return scroll(col)
    }

    // ---------------- 2. Telefon ----------------
    private fun phoneView(start: Long): View {
        val col = column()
        if (!UsageHelper.hasAccess(this)) {
            col.addView(tv("Ilovalar bo'yicha vaqtni ko'rish uchun \"Foydalanish statistikasi\" ruxsati kerak.", 16f))
            col.addView(Button(this).apply {
                text = "Ruxsat berish"
                setOnClickListener { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            })
            return scroll(col)
        }
        val pr = Store.prefs(this)
        if (!Settings.canDrawOverlays(this)) {
            col.addView(tv("Ilovani to'sish uchun 'Boshqa ilovalar ustida ko'rsatish' ruxsati kerak.", 15f, false, Color.rgb(200, 40, 40)))
            col.addView(Button(this).apply {
                text = "To'sish ruxsatini berish"
                setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
            })
        }
        val strict = pr.getBoolean("strict", false)
        col.addView(Button(this).apply {
            text = if (strict) "Qat'iy rejim: YOQILGAN (ruxsat tugmasi yo'q)" else "Qat'iy rejim: o'chiq (15 daq ruxsat bor)"
            setOnClickListener { pr.edit().putBoolean("strict", !strict).apply(); render() }
        })
        val r = UsageHelper.query(this, start, start + 86_400_000L)
        val total = r.apps.sumOf { it.ms }
        col.addView(tv("Jami ekran vaqti: ${UsageHelper.fmt(total)}", 20f, true))
        col.addView(tv("Telefon qulfi ochilgan: ${r.unlocks} marta", 17f))
        val max = (r.apps.firstOrNull()?.ms ?: 1L).toFloat()
        for (a in r.apps.take(30)) {
            val lim = Store.prefs(this).getInt("limit_${a.pkg}", 0)
            val over = lim > 0 && a.ms >= lim * 60_000L
            val tag = when { lim > 0 -> "   [limit $lim daq]"; lim == -1 -> "   [ish soatida yopiq]"; else -> "   [limit qo'yish]" }
            col.addView(tv("${a.label} — ${UsageHelper.fmt(a.ms)}" + tag, 16f, false,
                if (over) Color.rgb(200, 40, 40) else Color.BLACK).apply {
                setOnClickListener {
                    val steps = listOf(0, 15, 30, 60, 90, 120, -1)
                    val nx = steps[(steps.indexOf(lim).coerceAtLeast(0) + 1) % steps.size]
                    val e = Store.prefs(this@MainActivity).edit()
                    if (nx == 0) e.remove("limit_${a.pkg}") else e.putInt("limit_${a.pkg}", nx)
                    e.apply(); render()
                }
            })
            col.addView(View(this).apply { setBackgroundColor(Color.rgb(30, 110, 220)) },
                LinearLayout.LayoutParams(((resources.displayMetrics.widthPixels - dp(32)) * (a.ms / max)).toInt().coerceAtLeast(dp(4)), dp(6)).apply { leftMargin = dp(16) })
        }
        if (r.apps.isEmpty()) col.addView(tv("Bu kun uchun ma'lumot yo'q.", 16f))
        col.addView(tv("Ilova nomini bossangiz qoida o'zgaradi: limit 15/30/60/90/120 daqiqa yoki 'ish soatida yopiq' (du-ju 8-19). Limit tugasa ilova ochilganda to'siq ekrani chiqadi. Kuzatuv yoqilgan bo'lishi shart.", 13f, false, Color.GRAY))
        return scroll(col)
    }

    // ---------------- 3. Xarita ----------------
    private fun mapView(start: Long): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pts = Store.day(this, start)
        val stops = Store.stops(pts)
        box.addView(tv("Yurilgan masofa: ${"%.1f".format(Store.km(pts))} km  •  to'xtagan joylar: ${stops.size}", 16f, true))

        val m = MapView(this)
        m.setTileSource(TileSourceFactory.MAPNIK)
        m.setMultiTouchControls(true)
        m.controller.setZoom(14.0)
        if (pts.isNotEmpty()) {
            val geo = pts.map { GeoPoint(it.lat, it.lon) }
            val line = Polyline(m)
            line.setPoints(geo)
            line.outlinePaint.color = Color.rgb(30, 110, 220)
            line.outlinePaint.strokeWidth = 8f
            m.overlays.add(line)
            for ((i, s) in stops.withIndex()) {
                val mk = Marker(m)
                mk.position = GeoPoint(s.lat, s.lon)
                mk.title = "${i + 1}-joy: ${tf.format(Date(s.from))}–${tf.format(Date(s.to))}"
                mk.subDescription = UsageHelper.fmt(s.to - s.from)
                mk.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                m.overlays.add(mk)
            }
            val end = Marker(m); end.position = geo.last(); end.title = "Oxirgi nuqta ${tf.format(Date(pts.last().t))}"
            m.overlays.add(end)
            m.controller.setCenter(geo.last())
            if (geo.size > 1) {
                val bb = BoundingBox.fromGeoPoints(geo)
                m.post { try { m.zoomToBoundingBox(bb, false, 80) } catch (e: Exception) { } }
            }
        } else {
            m.controller.setCenter(GeoPoint(39.7747, 64.4286)) // Buxoro
            box.addView(tv("Bu kun uchun yo'l ma'lumoti yo'q. Kuzatuvni yoqing.", 14f, false, Color.GRAY))
        }
        map = m
        box.addView(m, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return box
    }

    // ---------------- 4. Hafta ----------------
    private fun weekView(): View {
        val col = column()
        val p = Store.prefs(this)
        val dfShort = SimpleDateFormat("EEE", Locale("uz"))
        val today = Store.dayStart(System.currentTimeMillis())
        val days = (6 downTo 0).map { today - it * 86_400_000L }
        val labels = days.map { dfShort.format(Date(it)) }
        val keys = days.map { Store.dayKey(it + 1000) }

        val steps = keys.map { p.getInt("steps_$it", 0).toFloat() }
        col.addView(tv("Qadamlar (7 kun)  •  o'rtacha ${steps.average().toInt()}", 17f, true))
        col.addView(BarView(this, steps, labels, steps.map { it.toInt().toString() }, Color.rgb(29, 158, 117)))

        val sit = keys.map { p.getInt("sit_$it", 0).toFloat() }
        col.addView(tv("Harakatsiz vaqt (soat)", 17f, true))
        col.addView(BarView(this, sit, labels, sit.map { "%.1f".format(it / 60) }, Color.rgb(216, 90, 48)))

        val km = days.map { Store.km(Store.day(this, it)).toFloat() }
        col.addView(tv("Yurgan masofa (km)  •  jami ${"%.1f".format(km.sum())}", 17f, true))
        col.addView(BarView(this, km, labels, km.map { "%.1f".format(it) }, Color.rgb(55, 138, 221)))

        if (UsageHelper.hasAccess(this)) {
            val scr = days.map { UsageHelper.query(this, it, it + 86_400_000L).apps.sumOf { a -> a.ms } / 3_600_000f }
            col.addView(tv("Ekran vaqti (soat)  •  o'rtacha ${"%.1f".format(scr.average())}", 17f, true))
            col.addView(BarView(this, scr, labels, scr.map { "%.1f".format(it) }, Color.rgb(127, 119, 221)))
        } else col.addView(tv("Ekran vaqti grafigi uchun \"Telefon\" tabida ruxsat bering.", 14f, false, Color.GRAY))
        return scroll(col)
    }
}
