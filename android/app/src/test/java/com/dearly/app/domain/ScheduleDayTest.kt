package com.dearly.app.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleDayTest {
    @Test
    fun `the day changes at midnight in Vietnam`() {
        assertEquals(LocalDate.of(2026, 12, 28), scheduleDay(Instant.parse("2026-12-28T16:59:59Z")))
        assertEquals(LocalDate.of(2026, 12, 29), scheduleDay(Instant.parse("2026-12-28T17:00:00Z")))
        assertEquals(Duration.ofMinutes(30), untilNextScheduleDay(Instant.parse("2026-12-28T16:30:00Z")))
        assertEquals(Duration.ofDays(1), untilNextScheduleDay(Instant.parse("2026-12-28T17:00:00Z")))
    }
}
