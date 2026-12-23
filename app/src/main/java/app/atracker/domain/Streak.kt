package app.atracker.domain

import java.time.LocalDate
import java.time.ZoneId

/** Counts consecutive days with at least one tracked update, ending today (or yesterday, so the streak is not lost before you update today). */
object Streak {
    fun compute(timestamps: List<Long>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val days = timestamps.map { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }.toSet()
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }
}
