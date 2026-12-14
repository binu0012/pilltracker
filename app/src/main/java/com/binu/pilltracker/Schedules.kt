package com.binu.pilltracker

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object Schedules {
    fun zone(): ZoneId = ZoneId.systemDefault()

    fun toMillis(dt: LocalDateTime): Long = dt.atZone(zone()).toInstant().toEpochMilli()

    fun toDateTime(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone())

    fun toDate(ms: Long): LocalDate = toDateTime(ms).toLocalDate()

    /** All scheduled dose times (millis) for [med] on [date], sorted. */
    fun occurrencesOn(med: Med, date: LocalDate): List<Long> {
        val s = med.schedule
        val day = date.toEpochDay()
        if (s.type == ScheduleType.AS_NEEDED) return emptyList()
        if (day < s.startDay) return emptyList()
        if (s.endDay != null && day > s.endDay) return emptyList()

        val times: List<Int> = when (s.type) {
            ScheduleType.DAILY -> s.times
            ScheduleType.WEEKDAYS -> if (date.dayOfWeek.value in s.weekdays) s.times else emptyList()
            ScheduleType.EVERY_N_DAYS ->
                if ((day - s.startDay) % maxOf(1, s.everyDays) == 0L) s.times else emptyList()
            ScheduleType.INTERVAL -> return intervalOn(s, date)
            ScheduleType.AS_NEEDED -> emptyList()
        }
        val midnight = date.atStartOfDay()
        return times.distinct().sorted().map { toMillis(midnight.plusMinutes(it.toLong())) }
    }

    private fun intervalOn(s: Schedule, date: LocalDate): List<Long> {
        val step = maxOf(1, s.intervalHours) * 60L
        val anchor = LocalDate.ofEpochDay(s.startDay).atStartOfDay().plusMinutes(s.intervalStart.toLong())
        val dayStart = date.atStartOfDay()
        val dayEnd = dayStart.plusDays(1)
        val gap = ChronoUnit.MINUTES.between(anchor, dayStart)
        var k = if (gap <= 0) 0L else (gap + step - 1) / step
        val out = mutableListOf<Long>()
        while (true) {
            val t = anchor.plusMinutes(k * step)
            if (!t.isBefore(dayEnd)) break
            if (!t.isBefore(dayStart)) out += toMillis(t)
            k++
        }
        return out
    }

    /** The first scheduled dose strictly after [afterMs], or null if there is none. */
    fun nextAfter(med: Med, afterMs: Long): Long? {
        if (!med.active || med.schedule.type == ScheduleType.AS_NEEDED) return null
        var date = toDate(afterMs)
        val start = LocalDate.ofEpochDay(med.schedule.startDay)
        if (date.isBefore(start)) date = start
        repeat(400) {
            occurrencesOn(med, date).firstOrNull { it > afterMs }?.let { return it }
            date = date.plusDays(1)
        }
        return null
    }
}
