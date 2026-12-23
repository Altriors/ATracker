package app.atracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StreakTest {
    private val today = LocalDate.of(2026, 12, 23)
    private fun ts(d: LocalDate) = d.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    @Test fun countsConsecutiveDaysEndingToday() = assertEquals(3, Streak.compute(listOf(0L, 1L, 2L).map { ts(today.minusDays(it)) }, today, ZoneOffset.UTC))
    @Test fun yesterdayStillCounts() = assertEquals(2, Streak.compute(listOf(1L, 2L).map { ts(today.minusDays(it)) }, today, ZoneOffset.UTC))
    @Test fun aGapBreaksIt() = assertEquals(1, Streak.compute(listOf(0L, 2L, 3L).map { ts(today.minusDays(it)) }, today, ZoneOffset.UTC))
    @Test fun noActivityIsZero() = assertEquals(0, Streak.compute(emptyList(), today, ZoneOffset.UTC))
}
