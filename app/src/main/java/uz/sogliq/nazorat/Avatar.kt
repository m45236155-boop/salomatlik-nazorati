package uz.sogliq.nazorat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import uz.sogliq.nazorat.Ui.dp
import uz.sogliq.nazorat.Ui.roundClip
import uz.sogliq.nazorat.Ui.text
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Avatarka: tayyor to'plam (emoji + rangli fon) yoki galereyadan rasm.
 * Saqlash formati: "e:<raqam>" — tayyor avatar, "img" — telefondagi rasm (filesDir/avatar.jpg),
 * oilaga yuborishda "b64:<kichik JPEG>" ko'rinishida boradi.
 */
object Avatar {
    data class Preset(val emoji: String, val colors: IntArray)

    val PRESETS = listOf(
        Preset("🦁", intArrayOf(Color.parseColor("#F2B44A"), Color.parseColor("#E5673A"))),
        Preset("🐼", intArrayOf(Color.parseColor("#93A8A3"), Color.parseColor("#4D6B66"))),
        Preset("🦊", intArrayOf(Color.parseColor("#F08A4B"), Color.parseColor("#D2502A"))),
        Preset("🐯", intArrayOf(Color.parseColor("#F2B44A"), Color.parseColor("#F08A4B"))),
        Preset("🐨", intArrayOf(Color.parseColor("#9FB3AE"), Color.parseColor("#6B8580"))),
        Preset("🐸", intArrayOf(Color.parseColor("#16B8A0"), Color.parseColor("#0F9D77"))),
        Preset("🦄", intArrayOf(Color.parseColor("#E96A8D"), Color.parseColor("#7A6EE0"))),
        Preset("🐬", intArrayOf(Color.parseColor("#1FA3D6"), Color.parseColor("#1F7FD6"))),
        Preset("🦉", intArrayOf(Color.parseColor("#7A6EE0"), Color.parseColor("#5B4FD6"))),
        Preset("🐝", intArrayOf(Color.parseColor("#F2B44A"), Color.parseColor("#14262B"))),
        Preset("🌟", intArrayOf(Color.parseColor("#F2B44A"), Color.parseColor("#E96A8D"))),
        Preset("⚽", intArrayOf(Color.parseColor("#0F9D77"), Color.parseColor("#1FA3D6"))),
        Preset("🏃", intArrayOf(Color.parseColor("#16B8A0"), Color.parseColor("#1FA3D6"))),
        Preset("🧘", intArrayOf(Color.parseColor("#7A6EE0"), Color.parseColor("#E96A8D"))),
        Preset("👩", intArrayOf(Color.parseColor("#E96A8D"), Color.parseColor("#D9467A"))),
        Preset("👨", intArrayOf(Color.parseColor("#2B86DE"), Color.parseColor("#5B4FD6"))),
        Preset("👧", intArrayOf(Color.parseColor("#F29A76"), Color.parseColor("#E96A8D"))),
        Preset("👦", intArrayOf(Color.parseColor("#55A7EC"), Color.parseColor("#16B8A0"))),
        Preset("👵", intArrayOf(Color.parseColor("#C9D6D3"), Color.parseColor("#93A8A3"))),
        Preset("👴", intArrayOf(Color.parseColor("#9FB3AE"), Color.parseColor("#4D6B66"))),
    )

    fun get(c: Context): String = Store.prefs(c).getString("avatar", "") ?: ""
    fun setPreset(c: Context, i: Int) = Store.prefs(c).edit().putString("avatar", "e:$i").apply()
    private fun file(c: Context) = File(c.filesDir, "avatar.jpg")

    /** Galereyadagi rasmni kvadrat qilib qirqib, 320 px ga kichraytirib saqlaydi. */
    fun setImage(c: Context, uri: Uri): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return false
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 320) sample *= 2
        val bmp = c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return false
        // telefon kamerasi rasmni ko'pincha "yotqizib" saqlaydi: burilish belgisi hisobga olinadi
        val deg = try {
            c.contentResolver.openInputStream(uri)?.use {
                when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
            } ?: 0f
        } catch (e: Exception) { 0f }
        val side = minOf(bmp.width, bmp.height)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side,
            android.graphics.Matrix().apply { postRotate(deg) }, true)
        val out = Bitmap.createScaledBitmap(sq, 320, 320, true)
        file(c).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        cache.remove("img")
        Store.prefs(c).edit().putString("avatar", "img").putLong("avatar_at", System.currentTimeMillis()).apply()
        return true
    }

    /** Oilaga yuborish uchun: tayyor avatar yoki ~96 px JPEG (base64). */
    fun forUpload(c: Context): String {
        val a = get(c)
        if (a != "img") return a
        val f = file(c); if (!f.exists()) return ""
        val bmp = BitmapFactory.decodeFile(f.path) ?: return ""
        val small = Bitmap.createScaledBitmap(bmp, 96, 96, true)
        val bos = ByteArrayOutputStream(); small.compress(Bitmap.CompressFormat.JPEG, 80, bos)
        return "b64:" + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }

    private val cache = HashMap<String, Bitmap?>()

    /** Avatar ko'rinishi. [spec] — "e:N", "img", "b64:..." yoki bo'sh (unda ismning birinchi harfi). */
    fun view(c: Context, spec: String, letter: String, sizeDp: Int): View {
        val fl = FrameLayout(c)
        val r = c.dp(sizeDp * 0.32f).toFloat()
        val bmp: Bitmap? = when {
            spec == "img" -> cache.getOrPut("img") { file(c).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }
            spec.startsWith("b64:") -> cache.getOrPut(spec) {
                try { Base64.decode(spec.substring(4), Base64.DEFAULT).let { BitmapFactory.decodeByteArray(it, 0, it.size) } } catch (e: Exception) { null }
            }
            else -> null
        }
        val preset = if (spec.startsWith("e:")) PRESETS.getOrNull(spec.substring(2).toIntOrNull() ?: -1) else null
        when {
            bmp != null -> {
                fl.addView(ImageView(c).apply { setImageBitmap(bmp); scaleType = ImageView.ScaleType.CENTER_CROP },
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                fl.post { fl.roundClip(r) }
            }
            preset != null -> {
                fl.background = Ui.gradient(preset.colors, r)
                fl.addView(c.text(preset.emoji, sizeDp * 0.5f).apply { gravity = Gravity.CENTER },
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
            else -> {
                fl.background = Ui.gradient(Ui.HEADERS[4], r)
                fl.addView(c.text(letter.take(1).uppercase().ifEmpty { "🙂" }, sizeDp * 0.4f, Color.WHITE, true).apply { gravity = Gravity.CENTER },
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
        }
        return fl
    }
}
