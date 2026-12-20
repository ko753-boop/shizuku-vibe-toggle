package com.personal.shizukuvibetoggle.schedule

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ScheduleTimeCalculator {

    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.JAPAN)

    /**
     * Computes the next future epoch timestamp matching [hour]:[minute]:00.
     * If today's [hour]:[minute] is already at or before [nowEpochMs], returns tomorrow's occurrence.
     */
    fun computeNextTriggerEpochMs(
        hour: Int,
        minute: Int,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        require(hour in 0..23) { "hour must be in 0..23" }
        require(minute in 0..59) { "minute must be in 0..59" }

        val now = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId)
        var candidate = now
            .withHour(hour)
            .withMinute(minute)
            .withSecond(0)
            .withNano(0)

        if (!candidate.toInstant().isAfter(Instant.ofEpochMilli(nowEpochMs))) {
            candidate = candidate.plusDays(1)
        }
        return candidate.toInstant().toEpochMilli()
    }

    fun formatHourMinute(hour: Int, minute: Int): String =
        String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun formatEpochDateTime(
        epochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        return dateTimeFormatter.format(zdt)
    }
}
