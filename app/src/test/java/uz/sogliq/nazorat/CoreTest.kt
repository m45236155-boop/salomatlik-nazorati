package uz.sogliq.nazorat

import android.content.Intent
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val p get() = Store.prefs(app)
    private val noon = Store.dayStart(System.currentTimeMillis()) + 12 * 3_600_000L
    private val hour = 3_600_000L

    @Test fun qadamlarQoshibBoriladi() {
        val s = Steps(p)
        assertEquals(0, s.onSensor(5000f, noon, noon - 48 * hour))
        assertEquals(300, s.onSensor(5300f, noon + hour, noon - 48 * hour))
    }

    @Test fun telefonOchibYonsaQadamYoqolmaydi() {
        val s = Steps(p)
        s.onSensor(5000f, noon, noon - 48 * hour); s.onSensor(6000f, noon + hour, noon - 48 * hour)
        val s2 = Steps(p)                                   // qayta yoqildi, sensor noldan
        assertEquals(1040, s2.onSensor(40f, noon + 2 * hour, noon + 2 * hour - 60_000))
        assertEquals(1100, s2.onSensor(100f, noon + 3 * hour, noon + 2 * hour - 60_000))
    }

    @Test fun yangiKunNoldanBoshlanadi() {
        val s = Steps(p)
        s.onSensor(1000f, noon, noon - 48 * hour); s.onSensor(3000f, noon + hour, noon - 48 * hour)
        assertEquals(0, s.onSensor(3500f, noon + 24 * hour, noon - 48 * hour))
        assertEquals(200, s.onSensor(3700f, noon + 25 * hour, noon - 48 * hour))
        assertEquals(2000, p.getInt("steps_" + Store.dayKey(noon), 0))
    }

    @Test fun eskiVersiyadanOtishdaQadamSaqlanadi() {
        val k = Store.dayKey(noon)
        p.edit().putFloat("base_$k", 1000f).putInt("steps_$k", 500).commit()
        assertEquals(600, Steps(p).onSensor(1600f, noon, noon - 48 * hour))
    }

    @Test fun harBirMashqningRasmiBor() {
        val missing = Fitness.WORKOUTS.flatMap { it.steps }.filter { !it.rest }.map { it.name } +
            (0 until Health.PROFESSIONS.size).flatMap { Guide.forProfession(it).exercises }.map { it.name }
        assertEquals(emptyList<String>(), missing.distinct().filter { Poses.forStep(it) == null })
    }

    @Test fun animatsiyaKadrlariMosKeladi() = Poses.ALL.forEach { (id, a) ->
        assertEquals(id, a.times.size, a.keys.size)
        assertEquals(id, 1f, a.times.last(), 0f)
        assertTrue(id, a.peak < a.keys.size)
        assertNotNull(id, a.cueAt(0f))
    }

    @Test fun pinBeshXatodanKeyinQulflanadi() {
        Guard.setPin(app, "1234")
        repeat(5) { assertFalse(Guard.checkPin(app, "0000")) }
        assertFalse(Guard.checkPin(app, "1234"))
        assertTrue(Guard.pinWait(app) > 0)
    }

    @Test fun masofaQadamlardanHisoblanadi() {
        val d = Store.dayStart(noon)
        p.edit().putInt("steps_" + Store.dayKey(d + 1000), 10_000).putInt("pr_h", 0).commit()
        assertEquals(7.0, Store.walkedKm(app, d), 0.01)
    }

    @Test fun vaqtYozuvi() {
        assertEquals("45 daq", UsageHelper.fmt(45 * 60_000L))
        assertEquals("5 soat", UsageHelper.fmt(300 * 60_000L))
        assertEquals("5 soat 20 daq", UsageHelper.fmt(320 * 60_000L))
    }

    @Test fun kuzatuvXizmatiIshlaydi() {
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACTIVITY_RECOGNITION)
        val s = Robolectric.buildService(TrackerService::class.java).create().startCommand(0, 1)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5))
        assertTrue(p.getBoolean("on", false))
        assertTrue(p.getLong("tick_at", 0L) > 0L)
        s.startCommand(0, 2).destroy()
    }

    @Test fun oynalarXatosizOchiladi() {
        for (k in listOf("water", "sit", "active", "eye"))
            Robolectric.buildActivity(ReminderActivity::class.java, Intent().putExtra("kind", k)).setup().pause().destroy()
        Robolectric.buildActivity(BlockActivity::class.java, Intent().putExtra("pkg", "a.b").putExtra("mode", "test")).setup().destroy()
        for (w in Fitness.WORKOUTS.map { it.id } + "job")
            Robolectric.buildActivity(WorkoutActivity::class.java, Intent().putExtra("id", w)).setup().recreate().destroy()
    }

    @Test fun boshSahifaAylantirilgandaJoyiniSaqlaydi() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val f = MainActivity::class.java.getDeclaredField("tab").apply { isAccessible = true }
        f.set(c.get(), 3)
        c.recreate()
        assertEquals(3, f.get(c.get()))
    }

    @Test fun florvoGuliOchiladi() {
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val d = Florvo.show(a)
        fun all(v: android.view.View): List<android.view.View> = listOf(v) + ((v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } } ?: emptyList())
        fun find(t: String) = all(d.window!!.decorView).first { (it as? android.widget.TextView)?.text?.toString() == t }
        find("Hammasi").performClick()
        assertNotNull(find("Beshta ilova, bitta gul"))
        find("Orqaga").performClick()
        all(d.window!!.decorView).first { it.contentDescription == "Tenderix" }.performClick()
        assertFalse(d.isShowing)
        assertEquals("https://sites.google.com/view/tenderix", Shadows.shadowOf(a).nextStartedActivity.dataString)
    }
}
