package com.personal.shizukuvibetoggle.schedule

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ScheduleTimeCalculator {

    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.JAPAN)

    private val dateTimeWithDayFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MM/dd(E) HH:mm", Locale.JAPAN)

    /**
     * Computes the next future epoch timestamp matching [hour]:[minute]:00.
     *
     * - When [repeatDays] is empty (one-shot), returns today's [hour]:[minute] if strictly in the
     *   future, otherwise tomorrow's.
     * - When [repeatDays] is non-empty (ISO DayOfWeek 1=Mon..7=Sun), finds the earliest strictly
     *   future occurrence matching one of the selected weekdays.
     */
    fun computeNextTriggerEpochMs(
        hour: Int,
        minute: Int,
        nowEpochMs: Long,
        repeatDays: Set<Int> = emptySet(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        require(hour in 0..23) { "hour must be in 0..23" }
        require(minute in 0..59) { "minute must be in 0..59" }

        val validDays = repeatDays.filter { it in 1..7 }.toSet()
        val nowInstant = Instant.ofEpochMilli(nowEpochMs)
        val nowZoned = nowInstant.atZone(zoneId)

        if (validDays.isEmpty()) {
            var candidate = nowZoned
                .withHour(hour)
                .withMinute(minute)
                .withSecond(0)
                .withNano(0)

            if (!candidate.toInstant().isAfter(nowInstant)) {
                candidate = candidate.plusDays(1)
            }
            return candidate.toInstant().toEpochMilli()
        }

        for (dayOffset in 0L..7L) {
            val candidateDate = nowZoned.toLocalDate().plusDays(dayOffset)
            if (candidateDate.dayOfWeek.value !in validDays) continue

            val candidate = candidateDate
                .atTime(hour, minute, 0, 0)
                .atZone(zoneId)

            if (candidate.toInstant().isAfter(nowInstant)) {
                return candidate.toInstant().toEpochMilli()
            }
        }

        // Fallback (should never happen when validDays is non-empty)
        return nowZoned
            .plusDays(1)
            .withHour(hour)
            .withMinute(minute)
            .withSecond(0)
            .withNano(0)
            .toInstant()
            .toEpochMilli()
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

    fun formatEpochDateTimeWithDay(
        epochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        return dateTimeWithDayFormatter.format(zdt)
    }
}
