package uz.sogliq.nazorat

import android.content.Context

/** Oxirgi 7 kunlik xulosa: JSST normalariga nisbatan. */
object Weekly {
    data class Summary(val avgSteps: Int, val activeMin: Int, val activeGoal: Int, val avgWater: Float, val waterGoal: Int,
                       val avgSleepMs: Long?, val goalDays: Int, val avgSitMin: Int)

    fun summary(c: Context): Summary {
        val p = Store.prefs(c)
        val pr = Health.profile(c)
        val today = Store.dayStart(System.currentTimeMillis())
        val days = (6 downTo 0).map { today - it * 86_400_000L }
        val keys = days.map { Store.dayKey(it + 1000) }
        val goal = Store.goal(c)
        // o'rtacha faqat ma'lumot bor kunlar bo'yicha: ilova yangi o'rnatilgan bo'lsa, bo'sh kunlar natijani buzmasin
        val used = keys.filter { k -> listOf("steps_", "sit_", "water_").any { p.contains(it + k) } }.ifEmpty { listOf(keys.last()) }
        val steps = used.map { p.getInt("steps_$it", 0) }
        val sleeps = days.mapNotNull { Sleep.night(c, it)?.ms }
        return Summary(
            steps.average().toInt(),
            keys.sumOf { p.getInt("active_$it", 0) },
            if (pr?.isChild == true) 420 else 150,
            used.map { p.getInt("water_$it", 0) }.average().toFloat(),
            Health.waterGlasses(pr),
            if (sleeps.isEmpty()) null else sleeps.average().toLong(),
            steps.count { it >= goal },
            used.map { p.getInt("sit_$it", 0) }.average().toInt(),
        )
    }

    fun text(c: Context): String {
        val s = summary(c)
        val pr = Health.profile(c)
        val lines = mutableListOf(
            "Qadam: o'rtacha ${s.avgSteps} kuniga, maqsad ${s.goalDays}/7 kun bajarildi",
            "Faol daqiqalar: ${s.activeMin} / ${s.activeGoal} (JSST) ${if (s.activeMin >= s.activeGoal) "✅" else "— ko'proq yuring"}",
            "Suv: o'rtacha ${"%.1f".format(s.avgWater)} / ${s.waterGoal} stakan",
        )
        s.avgSleepMs?.let { lines.add("Uyqu (taxminiy): o'rtacha ${Sleep.fmt(it)}, me'yor ${Health.sleepNorm(pr)}") }
        lines.add("O'tirgan vaqt: o'rtacha ${s.avgSitMin / 60} s ${s.avgSitMin % 60} d kuniga")
        return lines.joinToString("\n")
    }
}
