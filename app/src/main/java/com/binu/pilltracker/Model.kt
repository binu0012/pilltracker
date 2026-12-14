package com.binu.pilltracker

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

enum class ScheduleType(val label: String) {
    DAILY("Every day"),
    WEEKDAYS("Specific days of the week"),
    EVERY_N_DAYS("Every few days"),
    INTERVAL("Every X hours"),
    AS_NEEDED("Only as needed"),
}

data class Schedule(
    val type: ScheduleType = ScheduleType.DAILY,
    /** Minutes after midnight. */
    val times: List<Int> = listOf(8 * 60),
    /** 1 = Monday … 7 = Sunday. */
    val weekdays: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val everyDays: Int = 2,
    val intervalHours: Int = 8,
    val intervalStart: Int = 8 * 60,
    val startDay: Long = LocalDate.now().toEpochDay(),
    val endDay: Long? = null,
)

data class Med(
    val id: Int,
    val name: String,
    val strength: String = "",
    val form: String = "pill",
    val amount: Double = 1.0,
    val schedule: Schedule = Schedule(),
    val stock: Double? = null,
    val refillAt: Double? = null,
    val notes: String = "",
    val color: Int = 0,
    val active: Boolean = true,
)

enum class DoseStatus { TAKEN, SKIPPED, MISSED }

data class DoseLog(
    val medId: Int,
    /** Scheduled time in millis. For as-needed doses this equals [at]. */
    val scheduled: Long,
    val status: DoseStatus,
    val at: Long,
    val amount: Double,
    val asNeeded: Boolean = false,
)

data class Prefs(
    val snoozeMin: Int = 10,
    val nagMin: Int = 15,
    val nagMax: Int = 3,
    val hideOnLock: Boolean = true,
)

data class AppData(
    val meds: List<Med> = emptyList(),
    val logs: List<DoseLog> = emptyList(),
    val prefs: Prefs = Prefs(),
    val nextId: Int = 1,
)

val Forms = listOf("pill", "tablet", "capsule", "ml", "drop", "puff", "spray", "injection", "patch", "sachet", "unit", "mg", "minute")

// ---------- JSON ----------

private fun JSONArray?.ints(): List<Int> =
    if (this == null) emptyList() else (0 until length()).map { getInt(it) }

private fun JSONObject.optDoubleOrNull(k: String): Double? =
    if (has(k) && !isNull(k)) getDouble(k) else null

private fun JSONObject.optLongOrNull(k: String): Long? =
    if (has(k) && !isNull(k)) getLong(k) else null

fun Schedule.toJson(): JSONObject = JSONObject().apply {
    put("type", type.name)
    put("times", JSONArray(times))
    put("weekdays", JSONArray(weekdays.toList()))
    put("everyDays", everyDays)
    put("intervalHours", intervalHours)
    put("intervalStart", intervalStart)
    put("startDay", startDay)
    endDay?.let { put("endDay", it) }
}

fun scheduleFrom(o: JSONObject): Schedule = Schedule(
    type = runCatching { ScheduleType.valueOf(o.optString("type")) }.getOrDefault(ScheduleType.DAILY),
    times = o.optJSONArray("times").ints(),
    weekdays = o.optJSONArray("weekdays").ints().toSet(),
    everyDays = o.optInt("everyDays", 2),
    intervalHours = o.optInt("intervalHours", 8),
    intervalStart = o.optInt("intervalStart", 480),
    startDay = o.optLong("startDay", LocalDate.now().toEpochDay()),
    endDay = o.optLongOrNull("endDay"),
)

fun Med.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("strength", strength)
    put("form", form)
    put("amount", amount)
    put("schedule", schedule.toJson())
    stock?.let { put("stock", it) }
    refillAt?.let { put("refillAt", it) }
    put("notes", notes)
    put("color", color)
    put("active", active)
}

fun medFrom(o: JSONObject): Med = Med(
    id = o.getInt("id"),
    name = o.optString("name"),
    strength = o.optString("strength"),
    form = o.optString("form", "pill"),
    amount = o.optDouble("amount", 1.0),
    schedule = o.optJSONObject("schedule")?.let(::scheduleFrom) ?: Schedule(),
    stock = o.optDoubleOrNull("stock"),
    refillAt = o.optDoubleOrNull("refillAt"),
    notes = o.optString("notes"),
    color = o.optInt("color"),
    active = o.optBoolean("active", true),
)

fun DoseLog.toJson(): JSONObject = JSONObject().apply {
    put("med", medId)
    put("scheduled", scheduled)
    put("status", status.name)
    put("at", at)
    put("amount", amount)
    if (asNeeded) put("asNeeded", true)
}

fun logFrom(o: JSONObject): DoseLog = DoseLog(
    medId = o.getInt("med"),
    scheduled = o.getLong("scheduled"),
    status = runCatching { DoseStatus.valueOf(o.optString("status")) }.getOrDefault(DoseStatus.TAKEN),
    at = o.optLong("at"),
    amount = o.optDouble("amount", 1.0),
    asNeeded = o.optBoolean("asNeeded", false),
)

fun AppData.toJson(): JSONObject = JSONObject().apply {
    put("app", "PillTracker")
    put("version", 1)
    put("meds", JSONArray().apply { meds.forEach { put(it.toJson()) } })
    put("logs", JSONArray().apply { logs.forEach { put(it.toJson()) } })
    put("prefs", JSONObject().apply {
        put("snoozeMin", prefs.snoozeMin)
        put("nagMin", prefs.nagMin)
        put("nagMax", prefs.nagMax)
        put("hideOnLock", prefs.hideOnLock)
    })
    put("nextId", nextId)
}

fun appDataFrom(o: JSONObject): AppData {
    val medsArr = o.getJSONArray("meds")
    val meds = (0 until medsArr.length()).map { medFrom(medsArr.getJSONObject(it)) }
    val logsArr = o.optJSONArray("logs") ?: JSONArray()
    val logs = (0 until logsArr.length()).mapNotNull { runCatching { logFrom(logsArr.getJSONObject(it)) }.getOrNull() }
    val p = o.optJSONObject("prefs") ?: JSONObject()
    val prefs = Prefs(
        snoozeMin = p.optInt("snoozeMin", 10),
        nagMin = p.optInt("nagMin", 15),
        nagMax = p.optInt("nagMax", 3),
        hideOnLock = p.optBoolean("hideOnLock", true),
    )
    val nextId = maxOf(o.optInt("nextId", 1), (meds.maxOfOrNull { it.id } ?: 0) + 1)
    return AppData(meds, logs, prefs, nextId)
}
