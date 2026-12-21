package com.personal.shizukuvibetoggle.schedule

import com.personal.shizukuvibetoggle.model.AutomationRule
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleTimeCalculatorTest {

    private val tokyoZone = ZoneId.of("Asia/Tokyo")

    @Test
    fun computeNextTriggerEpochMs_oneShot_returnsSameDayWhenTargetIsInFuture() {
        val now = ZonedDateTime.of(2026, 12, 20, 21, 30, 0, 0, tokyoZone)
        val trigger = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = 23,
            minute = 0,
            nowEpochMs = now.toInstant().toEpochMilli(),
            repeatDays = emptySet(),
            zoneId = tokyoZone,
        )
        val expected = ZonedDateTime.of(2026, 12, 20, 23, 0, 0, 0, tokyoZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(expected, trigger)
    }

    @Test
    fun computeNextTriggerEpochMs_oneShot_rollsOverToNextDayWhenTargetPassedOrEqual() {
        val now = ZonedDateTime.of(2026, 12, 20, 23, 0, 0, 0, tokyoZone)
        val trigger = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = 23,
            minute = 0,
            nowEpochMs = now.toInstant().toEpochMilli(),
            repeatDays = emptySet(),
            zoneId = tokyoZone,
        )
        val expected = ZonedDateTime.of(2026, 12, 21, 23, 0, 0, 0, tokyoZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(expected, trigger)
    }

    @Test
    fun computeNextTriggerEpochMs_weekdays_skipsWeekendFromFridayNightToMonday() {
        // 2026-12-18 is Friday (dayOfWeek = 5)
        val fridayNight = ZonedDateTime.of(2026, 12, 18, 23, 30, 0, 0, tokyoZone)
        val trigger = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = 7,
            minute = 0,
            nowEpochMs = fridayNight.toInstant().toEpochMilli(),
            repeatDays = AutomationRule.WEEKDAYS,
            zoneId = tokyoZone,
        )
        // Next weekday is Monday 2026-12-21 07:00
        val expectedMonday = ZonedDateTime.of(2026, 12, 21, 7, 0, 0, 0, tokyoZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedMonday, trigger)
    }

    @Test
    fun computeNextTriggerEpochMs_weekend_selectsSaturdayFromWednesday() {
        // 2026-12-16 is Wednesday (dayOfWeek = 3)
        val wednesday = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, tokyoZone)
        val trigger = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = 9,
            minute = 15,
            nowEpochMs = wednesday.toInstant().toEpochMilli(),
            repeatDays = AutomationRule.WEEKENDS,
            zoneId = tokyoZone,
        )
        // Saturday is 2026-12-19 09:15
        val expectedSaturday = ZonedDateTime.of(2026, 12, 19, 9, 15, 0, 0, tokyoZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedSaturday, trigger)
    }

    @Test
    fun computeNextTriggerEpochMs_singleWeekday_wrapsToNextWeekWhenAlreadyPassedToday() {
        // 2026-12-21 is Monday (dayOfWeek = 1)
        val mondayEvening = ZonedDateTime.of(2026, 12, 21, 20, 0, 0, 0, tokyoZone)
        val trigger = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = 19,
            minute = 0,
            nowEpochMs = mondayEvening.toInstant().toEpochMilli(),
            repeatDays = setOf(1), // Monday only
            zoneId = tokyoZone,
        )
        val expectedNextMonday = ZonedDateTime.of(2026, 12, 28, 19, 0, 0, 0, tokyoZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedNextMonday, trigger)
    }

    @Test
    fun formatHourMinute_zeroPadsProperly() {
        assertEquals("07:05", ScheduleTimeCalculator.formatHourMinute(7, 5))
        assertEquals("23:00", ScheduleTimeCalculator.formatHourMinute(23, 0))
    }
}
