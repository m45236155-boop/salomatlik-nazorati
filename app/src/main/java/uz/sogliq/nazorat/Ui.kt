package uz.sogliq.nazorat

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Ilova bo'ylab ishlatiladigan ranglar va kichik UI yordamchilari. */
object Ui {
    val BG = Color.parseColor("#F3F6F5")
    val TEXT = Color.parseColor("#14262B")
    val MUTED = Color.parseColor("#546E69")
    val LINE = Color.parseColor("#EEF3F2")
    val NAV_OFF = Color.parseColor("#677F7A")

    val GREEN = Color.parseColor("#0F9D77")
    val GREEN_D = Color.parseColor("#0B7F60")      // oq fonda o'qiladigan yashil matn
    val TEAL = Color.parseColor("#16B8A0")
    val BLUE = Color.parseColor("#1FA3D6")
    val MAP_BLUE = Color.parseColor("#1F7FD6")
    val ORANGE = Color.parseColor("#E5673A")
    val ORANGE_D = Color.parseColor("#C04E22")     // oq matn yoki oq fonda o'qiladigan to'q sariq
    val ORANGE2 = Color.parseColor("#F08A4B")
    val AMBER = Color.parseColor("#F2B44A")
    val PURPLE = Color.parseColor("#7A6EE0")
    val PURPLE_D = Color.parseColor("#5B4FD6")
    val RED = Color.parseColor("#D2502A")

    val TINT_GREEN = Color.parseColor("#E3F7F0")
    val TINT_ORANGE = Color.parseColor("#FDEEE8")
    val TINT_BLUE = Color.parseColor("#E6F1FC")
    val TINT_PURPLE = Color.parseColor("#F0EDFC")

    /** Har bir tab uchun sarlavha gradienti. */
    val HEADERS = arrayOf(
        intArrayOf(GREEN, TEAL, BLUE),
        intArrayOf(PURPLE_D, PURPLE, Color.parseColor("#2B86DE")),
        intArrayOf(MAP_BLUE, Color.parseColor("#2B9EE0"), TEAL),
        intArrayOf(ORANGE, ORANGE2, AMBER),
        intArrayOf(Color.parseColor("#D9467A"), Color.parseColor("#E96A8D"), Color.parseColor("#F29A76")),
    )
    val PINK = Color.parseColor("#D9467A")
    val TINT_PINK = Color.parseColor("#FCEAF0")

    fun Context.dp(v: Number) = (v.toFloat() * resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radiusPx: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radiusPx }

    /** Bosilganda to'lqin beradigan fon: qayer bosilishi mumkinligi seziladi. */
    fun press(color: Int, radiusPx: Float): android.graphics.drawable.Drawable =
        android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Color.parseColor("#22000000")), rounded(color, radiusPx), rounded(Color.WHITE, radiusPx))

    fun gradient(colors: IntArray, radiusPx: Float = 0f) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply { cornerRadius = radiusPx }

    fun Context.card(pad: Int = 14): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.WHITE, dp(22).toFloat())
        elevation = dp(3).toFloat()
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    }

    fun Context.text(t: CharSequence, size: Float = 14f, color: Int = TEXT, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = t; textSize = size; setTextColor(color)
            typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    /** Rangli fon ustida ikonka (kartochkalar uchun). */
    fun Context.iconBadge(res: Int, tint: Int, bg: Int, size: Int = 36): View = FrameLayout(this).apply {
        background = rounded(bg, dp(12).toFloat())
        addView(ImageView(context).apply {
            setImageResource(res); imageTintList = ColorStateList.valueOf(tint)
        }, FrameLayout.LayoutParams(dp(size * 0.58f), dp(size * 0.58f), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    fun Context.pill(t: String, fg: Int, bg: Int): TextView = text(t, 11.5f, fg, true).apply {
        background = rounded(bg, dp(20).toFloat())
        setPadding(dp(10), dp(4), dp(10), dp(4))
    }

    fun Context.primaryButton(t: String, colors: IntArray = intArrayOf(GREEN, TEAL), onClick: () -> Unit): TextView =
        text(t, 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = gradient(colors, dp(16).toFloat()).apply { orientation = GradientDrawable.Orientation.LEFT_RIGHT }
            elevation = dp(4).toFloat()
            setPadding(dp(14), dp(14), dp(14), dp(14))
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun Context.squareButton(t: String, onClick: () -> Unit): TextView = text(t, 18f, GREEN, true).apply {
        gravity = Gravity.CENTER
        background = press(LINE, dp(13).toFloat())
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(6) }
        setOnClickListener { onClick() }
    }

    fun View.roundClip(radiusPx: Float) {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, radiusPx) }
        }
        clipToOutline = true
    }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
           l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
        LinearLayout.LayoutParams(w, h).apply { setMargins(l, t, r, b) }
}
