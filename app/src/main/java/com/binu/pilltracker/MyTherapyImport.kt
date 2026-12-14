package com.binu.pilltracker

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.zip.ZipInputStream

/**
 * Reads a MyTherapy export ("MyTherapy Archive.csv", or the zip it comes in).
 * The export only has dose history, so current schedules are worked out from the
 * most recent doses: a medication taken at a steady rhythm in the last two weeks
 * stays active, everything else is imported paused.
 */
object MyTherapyImport {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** Returns the CSV text if [bytes] is a MyTherapy CSV or a zip containing one. */
    fun extractCsv(bytes: ByteArray): String? {
        val text = if (bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            var found: String? = null
            ZipInputStream(bytes.inputStream()).use { z ->
                while (found == null) {
                    val e = z.nextEntry ?: break
                    if (e.name.endsWith(".csv", ignoreCase = true)) found = z.readBytes().decodeToString()
                }
            }
            found ?: return null
        } else bytes.decodeToString()
        val clean = text.trimStart('﻿')
        return if (clean.startsWith("actual_date")) clean else null
    }

    private class Row(
        val name: String,
        val type: String,
        val value: Double,
        val unit: String,
        val status: String,
        val actual: LocalDateTime?,
        val scheduled: LocalDateTime?,
    )

    private fun parseLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') { sb.append('"'); i++ } else quoted = false
                } else sb.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    private fun time(s: String?): LocalDateTime? =
        s?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDateTime.parse(it, fmt) }.getOrNull() }

    private fun formFor(type: String, unit: String): String {
        val u = unit.lowercase()
        return when {
            type == "activity" || u.startsWith("minute") -> "minute"
            u.startsWith("pill") -> "pill"
            u.startsWith("tablet") -> "tablet"
            u.startsWith("capsule") -> "capsule"
            u.startsWith("puff") -> "puff"
            u.startsWith("milliliter") || u.startsWith("ml") -> "ml"
            u.startsWith("milligram") || u == "mg" -> "mg"
            u.startsWith("drop") -> "drop"
            u.startsWith("spray") -> "spray"
            u.startsWith("injection") -> "injection"
            u.startsWith("patch") -> "patch"
            else -> "unit"
        }
    }

    private fun inferSchedule(sched: List<LocalDateTime>, today: LocalDate): Pair<Schedule, Boolean> {
        val paused = Schedule(type = ScheduleType.AS_NEEDED, startDay = today.toEpochDay()) to false
        val recent = sched.takeLast(6)
        val last = recent.lastOrNull() ?: return paused
        if (recent.size < 3 || ChronoUnit.DAYS.between(last.toLocalDate(), today) > 14) return paused

        val lastDay = last.toLocalDate()
        val dayGaps = recent.map { it.toLocalDate() }.distinct().zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }
        if (dayGaps.isEmpty()) return paused

        // Several doses a day, every day: keep each time of day seen recently.
        if (recent.map { it.toLocalDate() }.distinct().size < recent.size && dayGaps.all { it == 1L }) {
            val times = recent.filter { ChronoUnit.DAYS.between(it.toLocalDate(), lastDay) <= 1 }
                .map { it.hour * 60 + it.minute }.distinct().sorted()
            return Schedule(type = ScheduleType.DAILY, times = times, startDay = lastDay.toEpochDay()) to true
        }

        val gap = dayGaps.last()
        val sameTime = recent.all { it.hour == last.hour && it.minute == last.minute }
        if (gap < 1 || dayGaps.any { it != gap } || !sameTime) return paused
        val t = last.hour * 60 + last.minute
        val s = if (gap == 1L) Schedule(type = ScheduleType.DAILY, times = listOf(t), startDay = lastDay.toEpochDay())
        else Schedule(type = ScheduleType.EVERY_N_DAYS, times = listOf(t), everyDays = gap.toInt(), startDay = lastDay.toEpochDay())
        return s to true
    }

    fun parse(csv: String, today: LocalDate = LocalDate.now()): AppData {
        val lines = csv.lines().filter { it.isNotBlank() }
        val header = parseLine(lines.first()).map { it.trim() }
        fun col(cells: List<String>, name: String): String? = header.indexOf(name).takeIf { it >= 0 }?.let { cells.getOrNull(it) }

        val rows = lines.drop(1).mapNotNull { line ->
            val c = parseLine(line)
            val name = col(c, "name")?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            Row(
                name = name,
                type = col(c, "type")?.trim().orEmpty(),
                value = col(c, "value")?.trim()?.toDoubleOrNull() ?: 1.0,
                unit = col(c, "unit")?.trim().orEmpty(),
                status = col(c, "status")?.trim()?.lowercase().orEmpty(),
                actual = time(col(c, "actual_date")),
                scheduled = time(col(c, "scheduled_date")),
            )
        }
        if (rows.isEmpty()) error("No entries found")

        val meds = mutableListOf<Med>()
        val logs = mutableListOf<DoseLog>()
        var id = 1
        for ((name, rs) in rows.groupBy { it.name }) {
            val first = rs.first()
            val amount = rs.groupingBy { it.value }.eachCount().maxByOrNull { it.value }?.key ?: 1.0
            val (schedule, active) = inferSchedule(rs.mapNotNull { it.scheduled }.sorted(), today)
            meds += Med(
                id = id,
                name = name,
                form = formFor(first.type, first.unit),
                amount = amount,
                schedule = schedule,
                color = (id - 1) % MedColors.size,
                active = active,
                notes = if (first.type == "activity") "Activity imported from MyTherapy" else "",
            )
            for (r in rs) {
                val status = when (r.status) {
                    "confirmed" -> DoseStatus.TAKEN
                    "rejected" -> DoseStatus.SKIPPED
                    else -> DoseStatus.MISSED
                }
                val sched = r.scheduled
                val actual = r.actual
                if (sched == null) {
                    if (status == DoseStatus.TAKEN && actual != null) {
                        val ms = Schedules.toMillis(actual)
                        logs += DoseLog(id, ms, DoseStatus.TAKEN, ms, r.value, asNeeded = true)
                    }
                } else {
                    logs += DoseLog(id, Schedules.toMillis(sched), status, Schedules.toMillis(actual ?: sched), r.value)
                }
            }
            id++
        }
        return AppData(meds = meds, logs = logs, prefs = Store.data.value.prefs, nextId = id)
    }
}
