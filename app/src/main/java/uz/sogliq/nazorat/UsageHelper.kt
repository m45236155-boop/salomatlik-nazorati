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

    fun query(c: Context, start: Long, end: Long): Result {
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
            }
        }
        val now = minOf(end, System.currentTimeMillis())
        for ((k, s) in open) {
            val pkg = k.substringBefore('/')
            total[pkg] = (total[pkg] ?: 0L) + (now - s)
        }
        val pm = c.packageManager
        val list = total.filter { it.value > 30_000 && it.key != c.packageName }.map { (pkg, ms) ->
            val label = try { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() } catch (ex: Exception) { pkg }
            AppUse(pkg, label, ms)
        }.sortedByDescending { it.ms }
        return Result(list, unlocks)
    }

    fun fmt(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60} soat ${m % 60} daq" else "$m daq"
    }
}
