package com.personal.shizukuvibetoggle.schedule

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleTimeCalculatorTest {

    private val tokyoZone = ZoneId.of("Asia/Tokyo")

    @Test
    fun computeNextTriggerEpochMs_returnsSameDayWhenTargetIsInFuture() {
        val now = ZonedDateTime.of(2026, 12, 20, 21, 30, 0, 0, tokyoZone)
        val trigger = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = 23,
            minute = 0,
            nowEpochMs = now.toInstant().toEpochMilli(),
            zoneId = tokyoZone,
        )
        val expected = ZonedDateTime.of(2026, 12, 20, 23, 0, 0, 0, tokyoZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(expected, trigger)
    }

    @Test
    fun computeNextTriggerEpochMs_rollsOverToNextDayWhenTargetAlreadyPassedOrEqual() {
        val now = ZonedDateTime.of(2026, 12, 20, 23, 0, 0, 0, tokyoZone)
        val trigger = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = 23,
            minute = 0,
            nowEpochMs = now.toInstant().toEpochMilli(),
            zoneId = tokyoZone,
        )
        val expected = ZonedDateTime.of(2026, 12, 21, 23, 0, 0, 0, tokyoZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(expected, trigger)
    }

    @Test
    fun formatHourMinute_zeroPadsProperly() {
        assertEquals("07:05", ScheduleTimeCalculator.formatHourMinute(7, 5))
        assertEquals("23:00", ScheduleTimeCalculator.formatHourMinute(23, 0))
    }
}
