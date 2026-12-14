package com.binu.pilltracker

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
private val shortDayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")

fun fmtTime(ms: Long): String = Schedules.toDateTime(ms).toLocalTime().format(timeFmt)

fun fmtMinutes(m: Int): String = LocalTime.of((m / 60) % 24, m % 60).format(timeFmt)

fun fmtDate(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dateFmt)

fun fmtNum(d: Double): String =
    if (d % 1.0 == 0.0) d.toLong().toString()
    else String.format(Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')

fun formLabel(form: String, amount: Double): String =
    if (amount == 1.0 || form == "ml" || form == "mg") form else form + "s"

fun doseText(m: Med): String =
    listOf("${fmtNum(m.amount)} ${formLabel(m.form, m.amount)}", m.strength.trim())
        .filter { it.isNotBlank() }
        .joinToString(" · ")

private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

fun describe(s: Schedule): String {
    val at = s.times.sorted().joinToString(", ") { fmtMinutes(it) }
    val base = when (s.type) {
        ScheduleType.DAILY -> "Every day at $at"
        ScheduleType.WEEKDAYS ->
            if (s.weekdays.size == 7) "Every day at $at"
            else s.weekdays.sorted().joinToString(", ") { dayNames[it - 1] } + " at $at"
        ScheduleType.EVERY_N_DAYS -> "Every ${s.everyDays} days at $at"
        ScheduleType.INTERVAL -> "Every ${s.intervalHours} hours from ${fmtMinutes(s.intervalStart)}"
        ScheduleType.AS_NEEDED -> "As needed"
    }
    return if (s.endDay != null) "$base, until ${LocalDate.ofEpochDay(s.endDay).format(shortDayFmt)}" else base
}

fun relativeDay(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> day.format(shortDayFmt)
    }
}

data class DoseItem(val med: Med, val scheduled: Long, val log: DoseLog?)

/** Scheduled doses for a day, with whatever was logged for them. */
fun dosesOn(data: AppData, day: LocalDate): List<DoseItem> {
    val logs = data.logs.filter { !it.asNeeded }.associateBy { it.medId to it.scheduled }
    val medsById = data.meds.associateBy { it.id }
    val seen = HashSet<Pair<Int, Long>>()
    val out = mutableListOf<DoseItem>()
    for (m in data.meds) {
        for (t in Schedules.occurrencesOn(m, day)) {
            val log = logs[m.id to t]
            if (m.active || log != null) {
                out += DoseItem(m, t, log)
                seen += m.id to t
            }
        }
    }
    // Logged doses that don't match the current schedule (old times, imported history).
    for (l in logs.values) {
        if ((l.medId to l.scheduled) in seen) continue
        val m = medsById[l.medId] ?: continue
        if (Schedules.toDate(l.scheduled) == day) out += DoseItem(m, l.scheduled, l)
    }
    return out.sortedWith(compareBy({ it.scheduled }, { it.med.name.lowercase() }))
}
