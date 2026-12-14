package uz.sogliq.nazorat

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings

/**
 * Eslatmani ko'rsatadi:
 *  - telefon ishlatilayotgan bo'lsa va "ustidan ko'rsatish" ruxsati bo'lsa — to'liq ekran (ReminderActivity);
 *  - ekran o'chiq bo'lsa — ovozli bildirishnoma, qulf ochilganda esa to'liq ekran oynasi chiqadi;
 *  - to'liq ekran o'chirilgan bo'lsa — oddiy bildirishnoma.
 */
object Reminders {

    fun strongEnabled(c: Context) = Store.prefs(c).getBoolean("strong_on", true)

    fun fire(c: Context, kind: String, idle: Int, title: String, text: String, strong: Boolean = true) {
        val p = Store.prefs(c)
        val intent = Intent(c, ReminderActivity::class.java).putExtra(ReminderActivity.KIND, kind).putExtra("idle", idle)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val interactive = (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        val canPopup = strong && strongEnabled(c) && Settings.canDrawOverlays(c)
        if (kind == ReminderActivity.SIT && canPopup) p.edit().putLong("sit_popup", System.currentTimeMillis()).apply()
        if (canPopup && interactive) {
            try { c.startActivity(intent); return } catch (e: Exception) { }
        }
        if (canPopup && !interactive)
            p.edit().putString("pending_reminder", kind).putInt("pending_idle", idle).putLong("pending_at", System.currentTimeMillis()).apply()
        notify(c, kind, idle, title, text, intent)
    }

    /** Qulf ochildi: kutib turgan eslatma (1 soatdan eski bo'lmasa) to'liq ekranda chiqadi. */
    fun onUnlock(c: Context) {
        val p = Store.prefs(c)
        val kind = p.getString("pending_reminder", null) ?: return
        val at = p.getLong("pending_at", 0L)
        p.edit().remove("pending_reminder").apply()
        if (System.currentTimeMillis() - at > 3_600_000L || !Settings.canDrawOverlays(c)) return
        if (kind == ReminderActivity.WATER && Health.water(c) >= Health.waterGlasses(Health.profile(c))) return
        try {
            c.startActivity(Intent(c, ReminderActivity::class.java).putExtra(ReminderActivity.KIND, kind)
                .putExtra("idle", p.getInt("pending_idle", 0) + ((System.currentTimeMillis() - at) / 60_000).toInt())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (e: Exception) { }
    }

    private fun notify(c: Context, kind: String, idle: Int, title: String, text: String, intent: Intent) {
        val open = PendingIntent.getActivity(c, 30 + kind.hashCode() % 10, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = Notification.Builder(c, TrackerService.CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(when (kind) { ReminderActivity.WATER -> Ui.BLUE; ReminderActivity.SIT -> Ui.ORANGE; else -> Ui.GREEN })
            .setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true)
        if (kind == ReminderActivity.WATER) {
            val add = PendingIntent.getBroadcast(c, 5, Intent(c, ActionReceiver::class.java).setAction(ActionReceiver.WATER),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(Notification.Action.Builder(null, "+1 stakan ichdim", add).build())
        }
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ReminderActivity.NID, b.build())
    }
}
