package uz.sogliq.nazorat

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Maxsus imkoniyatlar xizmati: qaysi ilova ochilganini darhol biladi va limit/blok qoidasini qo'llaydi.
 * Faqat oyna almashinuvini kuzatadi — matn, parol yoki xabarlarni o'qimaydi.
 */
class GuardAccessibility : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var curPkg: String? = null
    private var curCls: String? = null
    private var lastBlock = 0L

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, 3000)
        }
    }

    override fun onServiceConnected() {
        running = true
        handler.post(tick)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == imePackage()) return              // klaviatura oynasi — ilova almashmagan
        curPkg = pkg
        curCls = e.className?.toString()
        check()
    }

    private fun imePackage(): String? =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    private fun check() {
        val pkg = curPkg ?: return
        if (pkg == packageName) return
        val mode = try { Guard.decide(this, pkg, curCls) } catch (e: Exception) { null } ?: return
        val now = System.currentTimeMillis()
        if (now - lastBlock < 1500) return
        lastBlock = now
        performGlobalAction(GLOBAL_ACTION_HOME)
        handler.postDelayed({ Guard.block(this, pkg, mode) }, 250)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    companion object {
        @Volatile var running = false

        fun enabled(c: android.content.Context): Boolean {
            val s = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return s.split(':').any { it.startsWith(c.packageName + "/") && it.contains("GuardAccessibility") }
        }
    }
}
