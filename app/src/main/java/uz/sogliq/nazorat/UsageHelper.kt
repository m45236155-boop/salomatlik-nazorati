package uz.sogliq.nazorat

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

object UsageHelper {
    data class AppUse(val pkg: String, val label: String, val ms: Long)
    data class Result(val apps: List<AppUse>, val unlocks: Int)

    @Suppress("DEPRECATION")
    fun hasAccess(c: Context): Boolean {
        val ao = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val m = ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        return m == AppOpsManager.MODE_ALLOWED
    }

    private val cache = HashMap<Long, Pair<Long, Result>>()
    private var hidden: Set<String>? = null

    /** Bosh ekran va tizim paneli "ilova" emas — ekran vaqtiga qo'shilmaydi. */
    private fun hidden(c: Context): Set<String> = hidden ?: run {
        val home = c.packageManager.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0)
            .mapNotNull { it.activityInfo?.packageName }.filter { it != "com.android.settings" }
        (home + listOf("com.android.systemui", c.packageName)).toSet().also { hidden = it }
    }

    /** Kunlik natija keshlanadi: o'tgan kunlar o'zgarmaydi, bugungi kun 20 soniyada yangilanadi (sahifalar qotmasligi uchun). */
    @Synchronized
    fun query(c: Context, start: Long, end: Long): Result {
        val now = System.currentTimeMillis()
        cache[start]?.let { (at, r) -> if (at >= start + 86_400_000L || now - at < 20_000L) return r }
        val r = compute(c, start, end)
        if (cache.size > 40) cache.clear()
        cache[start] = now to r
        return r
    }

    private fun compute(c: Context, start: Long, end: Long): Result {
        val usm = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val ev = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        val open = HashMap<String, Long>()          // pkg/class -> boshlanish vaqti
        val total = HashMap<String, Long>()
        var unlocks = 0
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            val key = e.packageName + "/" + (e.className ?: "")
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> open[key] = e.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val s = open.remove(key)
                    if (s != null) total[e.packageName] = (total[e.packageName] ?: 0L) + (e.timeStamp - s)
                }
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks++
                // telefon o'chdi: ochiq qolgan ilovalar shu paytgacha hisoblanadi
                26 /* DEVICE_SHUTDOWN */ -> { for ((k, s) in open) { val pk = k.substringBefore('/'); total[pk] = (total[pk] ?: 0L) + (e.timeStamp - s) }; open.clear() }
            }
        }
        val now = minOf(end, System.currentTimeMillis())
        for ((k, s) in open) {
            val pkg = k.substringBefore('/')
            total[pkg] = (total[pkg] ?: 0L) + (now - s)
        }
        val pm = c.packageManager
        val list = total.filter { it.value > 30_000 && it.key !in hidden(c) }.map { (pkg, ms) ->
            val label = try { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() } catch (ex: Exception) { pkg }
            AppUse(pkg, label, ms)
        }.sortedByDescending { it.ms }
        return Result(list, unlocks)
    }

    fun fmt(ms: Long): String {
        val m = ms / 60_000
        return when { m < 60 -> "$m daq"; m % 60 == 0L -> "${m / 60} soat"; else -> "${m / 60} soat ${m % 60} daq" }
    }
}
