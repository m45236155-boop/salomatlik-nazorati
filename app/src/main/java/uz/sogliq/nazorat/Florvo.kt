package uz.sogliq.nazorat

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import uz.sogliq.nazorat.Ui.dp
import uz.sogliq.nazorat.Ui.text

/**
 * Florvo guli: beshta ilova orasidagi eshik. Sarlavhadagi kichik gul bosilsa, barglari ochiladi;
 * barg o'sha ilovani brauzerda ochadi, o'rtasi hamma ilovalar ro'yxatini ko'rsatadi.
 */
object Florvo {
    class App(val id: Char, val name: String, val url: String, val a: Int, val b: Int, val ink: Int, val about: String)

    private val DARK = Color.parseColor("#0D1330")
    const val CURRENT = 's'

    /** Tartib emblemadagi barglar tartibi bilan bir xil. */
    val APPS = listOf(
        App('b', "Buxoro\nTransport", "https://m45236155-boop.github.io/buxoro-transport-web/", Color.parseColor("#FFB400"), Color.parseColor("#F2701D"), DARK, "Avtobus yo'nalishlari va bekatlar"),
        App('l', "Lazurit\nSarhadi", "https://m45236155-boop.github.io/lazurit-sarhadi-web/", Color.parseColor("#E8455B"), Color.parseColor("#B3143A"), Color.WHITE, "3D strategiya o'yini"),
        App('t', "Tenderix", "https://sites.google.com/view/tenderix", Color.parseColor("#7A4DFF"), Color.parseColor("#2547D0"), Color.WHITE, "Transport tenderlari hisob-kitobi"),
        App('z', "Zeyvo", "https://sites.google.com/view/zeyvo", Color.parseColor("#2FD3C0"), Color.parseColor("#2F95DC"), DARK, "Sun'iy intellekt yordamchi"),
        App('s', "Salomatlik\nNazorati", "", Color.parseColor("#7DDB4A"), Color.parseColor("#2FAE62"), DARK, "Qadamlar va ekran vaqti")
    )

    /** Barg: cx, cy, rx, ry, burchak, aylanish markazi x, y (100x100 maydonda). */
    private fun shape(id: Char): List<FloatArray> = when (id) {
        'b' -> listOf(-27f, 27f, 0f).map { floatArrayOf(50f, 52f, 17f, 40f, it, 50f, 92f) }
        'l' -> listOf(45f, 135f, 225f, 315f).map { floatArrayOf(50f, 30f, 8f, 20f, it, 50f, 50f) } +
            listOf(0f, 90f, 180f, 270f).map { floatArrayOf(50f, 25f, 11f, 25f, it, 50f, 50f) }
        't' -> listOf(floatArrayOf(50f, 25f, 17f, 25f, -90f, 50f, 50f), floatArrayOf(50f, 25f, 17f, 25f, 90f, 50f, 50f), floatArrayOf(50f, 17f, 17f, 33f, 180f, 50f, 50f))
        'z' -> (0..4).map { floatArrayOf(50f, 26f, 15f, 24f, it * 72f, 50f, 50f) }
        's' -> listOf(floatArrayOf(36f, 48f, 21f, 35f, -42f, 36f, 48f), floatArrayOf(64f, 48f, 21f, 35f, 42f, 64f, 48f))
        else -> (0..4).map { floatArrayOf(50f, 25f, 20f, 24f, it * 72f, 50f, 50f) }
    }

    private fun hole(id: Char) = when (id) { 'b' -> 36f to 10f; 'l' -> 50f to 7f; 's' -> 51f to 8f; else -> 50f to 9f }

    /** Ilova belgisi (ink rangida); id bo'sh bo'lsa, besh rangli Florvo guli. */
    @SuppressLint("ViewConstructor")
    class Mark(c: Context, private val id: Char = ' ', private val ink: Int? = null) : View(c) {
        private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        private val petals = shape(id).mapIndexed { i, p ->
            p to Paint(Paint.ANTI_ALIAS_FLAG).apply {
                if (ink != null) color = ink
                else shader = LinearGradient(p[0] - p[2], p[1] - p[3], p[0] + p[2], p[1] + p[3], APPS[i].a, APPS[i].b, Shader.TileMode.CLAMP)
                alpha = 224
            }
        }
        init { setLayerType(LAYER_TYPE_HARDWARE, null) }   // teshik faqat shu rasmning o'zida ochilsin

        override fun onDraw(cv: Canvas) {
            val k = minOf(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom) / 100f
            cv.translate(paddingLeft.toFloat(), paddingTop.toFloat()); cv.scale(k, k)
            if (id == 't') cv.translate(0f, -19f)
            for ((p, paint) in petals) {
                cv.save(); cv.rotate(p[4], p[5], p[6])
                cv.drawOval(p[0] - p[2], p[1] - p[3], p[0] + p[2], p[1] + p[3], paint)
                cv.restore()
            }
            val (y, r) = hole(id)
            cv.drawCircle(50f, y, r, clear)
        }
    }

    /** Barg faqat oval ichidan bosiladi: burchaklari qo'shni bargni to'sib qo'ymasin. */
    private class Petal(c: Context) : FrameLayout(c) {
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                val x = (e.x - width / 2f) / (width / 2f); val y = (e.y - height / 2f) / (height / 2f)
                if (x * x + y * y > 1f) return false
            }
            return super.dispatchTouchEvent(e)
        }
    }

    /** Sarlavha burchagidagi kichik gul. */
    fun button(a: Activity): View = Mark(a).apply {
        contentDescription = "Florvo ilovalari"
        val p = a.dp(3); setPadding(p, p, p, p)
        setOnClickListener { show(a) }
    }

    private fun gradient(o: GradientDrawable.Orientation, x: App) = GradientDrawable(o, intArrayOf(x.a, x.b))

    private fun pill(c: Context, t: String, fg: Int, bg: Int, line: Int, click: () -> Unit): TextView = c.text(t, 15f, fg, true).apply {
        gravity = Gravity.CENTER; setPadding(c.dp(18), 0, c.dp(18), 0)
        background = GradientDrawable().apply { setColor(bg); cornerRadius = c.dp(22).toFloat(); setStroke(c.dp(1), line) }
        setOnClickListener { click() }
    }

    fun show(a: Activity): Dialog {
        val d = Dialog(a, android.R.style.Theme_Material_NoActionBar)
        val root = FrameLayout(a).apply { fitsSystemWindows = true }
        d.setContentView(root)
        d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.parseColor("#EB0D1330")))
        fun go(x: App) {
            d.dismiss()
            if (x.id == CURRENT) return
            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(x.url))) } catch (e: Exception) { }
        }
        fun corner(v: View, g: Int) = root.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, a.dp(44), Gravity.TOP or g).apply { setMargins(a.dp(14), a.dp(12), a.dp(14), 0) })
        fun flower() {
            root.removeAllViews(); root.setBackgroundColor(Color.TRANSPARENT)
            root.setOnClickListener { d.dismiss() }
            root.addView(petals(a, { go(it) }) { list(a, root, { go(it) }, { d.dismiss() }) { flower() } }, FrameLayout.LayoutParams(size(a), size(a), Gravity.CENTER))
            corner(pill(a, "Yopish", Color.WHITE, DARK, Color.parseColor("#88FFFFFF")) { d.dismiss() }, Gravity.END)
        }
        flower()
        d.show()
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        return d
    }

    private fun size(c: Context): Int = c.resources.displayMetrics.let { minOf(it.widthPixels * 0.94f, it.heightPixels * 0.78f, 600 * it.density).toInt() }

    private fun wrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun petals(c: Context, go: (App) -> Unit, all: () -> Unit): View {
        val s = size(c); val sdp = s / c.resources.displayMetrics.density
        val box = FrameLayout(c).apply { clipChildren = false; clipToPadding = false }
        val w = (s * 0.38f).toInt(); val h = (s * 0.48f).toInt()
        // Ochiq ilovaning bargi oxirida qo'shiladi: oq hoshiyasi to'liq ko'rinsin.
        APPS.withIndex().sortedBy { it.value.id == CURRENT }.forEach { (i, x) ->
            val here = x.id == CURRENT
            val inner = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                rotation = -72f * i
                val m = (s * 0.08f).toInt().coerceAtLeast(c.dp(24))
                addView(Mark(c, x.id, x.ink), LinearLayout.LayoutParams(m, m))
                addView(c.text(x.name, 14f, x.ink, true).apply { gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_DIP, (sdp * 0.036f).coerceIn(12f, 20f)); setPadding(0, c.dp(2), 0, 0) }, wrap())
                if (here && sdp > 320) addView(c.text("hozir ochiq", 12f, x.ink).apply { setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f) }, wrap())
            }
            val p = Petal(c).apply {
                contentDescription = x.name.replace('\n', ' ') + if (here) ", hozir ochiq" else ""
                background = gradient(GradientDrawable.Orientation.TOP_BOTTOM, x).apply { shape = GradientDrawable.OVAL; if (here) setStroke(c.dp(3), Color.WHITE) }
                addView(inner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply { bottomMargin = (s * 0.1f).toInt() })
                clipChildren = false
                pivotX = w / 2f; pivotY = s * 0.49f; rotation = 72f * i
                scaleX = 0.1f; scaleY = 0.1f
                setOnClickListener { go(x) }
                animate().scaleX(1f).scaleY(1f).setStartDelay(40L + 50L * i).setDuration(380).setInterpolator(OvershootInterpolator(1f)).start()
            }
            box.addView(p, FrameLayout.LayoutParams(w, h).apply { leftMargin = (s * 0.31f).toInt(); topMargin = (s * 0.01f).toInt() })
        }
        val m = (s * 0.21f).toInt()
        box.addView(c.text("Hammasi", 14f, DARK, true).apply {
            gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_DIP, (sdp * 0.034f).coerceIn(12f, 17f))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
            setOnClickListener { all() }
        }, FrameLayout.LayoutParams(m, m, Gravity.CENTER))
        return box
    }

    private fun list(c: Context, root: FrameLayout, go: (App) -> Unit, close: () -> Unit, back: () -> Unit) {
        root.removeAllViews(); root.setBackgroundColor(Color.WHITE); root.setOnClickListener(null); root.isClickable = false
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(0, c.dp(72), 0, c.dp(20)) }
        col.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(c.dp(20), 0, c.dp(20), c.dp(22))
            addView(Mark(c), LinearLayout.LayoutParams(c.dp(88), c.dp(88)).apply { rightMargin = c.dp(18) })
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                addView(c.text("Florvo", 38f, DARK, true)); addView(c.text("Beshta ilova, bitta gul", 15f, Color.parseColor("#39415A")))
            })
        })
        APPS.forEach { x ->
            col.addView(LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(c.dp(20), c.dp(13), c.dp(20), c.dp(13))
                background = gradient(GradientDrawable.Orientation.LEFT_RIGHT, x)
                addView(Mark(c, x.id, x.ink), LinearLayout.LayoutParams(c.dp(50), c.dp(50)).apply { rightMargin = c.dp(16) })
                addView(LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(c.text(x.name.replace('\n', ' '), 19f, x.ink, true)); addView(c.text(x.about, 14.5f, x.ink))
                })
                setOnClickListener { go(x) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(ScrollView(c).apply { addView(col) }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val line = Color.parseColor("#550D1330")
        fun corner(v: View, g: Int) = root.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, c.dp(44), Gravity.TOP or g).apply { setMargins(c.dp(14), c.dp(12), c.dp(14), 0) })
        corner(pill(c, "Orqaga", DARK, Color.WHITE, line) { back() }, Gravity.START)
        corner(pill(c, "Yopish", DARK, Color.WHITE, line) { close() }, Gravity.END)
    }
}
