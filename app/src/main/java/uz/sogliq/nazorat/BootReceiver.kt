package uz.sogliq.nazorat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        try { UpdateJob.schedule(c); FamilyJob.schedule(c) } catch (e: Exception) { }
        if (Store.prefs(c).getBoolean("on", false)) try { TrackerService.start(c) } catch (e: Exception) { }
    }
}
