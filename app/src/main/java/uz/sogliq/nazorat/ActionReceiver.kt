package uz.sogliq.nazorat

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Bildirishnomadagi tugmalar (masalan, "+1 stakan"). */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            WATER -> {
                Health.addWater(c, 1)
                (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(ReminderActivity.nid(ReminderActivity.WATER))
            }
        }
    }
    companion object { const val WATER = "uz.sogliq.nazorat.WATER" }
}
