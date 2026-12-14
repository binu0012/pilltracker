package com.binu.pilltracker

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

/** All app data lives in one JSON file. Every change is saved immediately. */
object Store {
    private lateinit var file: File
    private val state = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = state
    @Volatile private var loaded = false

    fun init(ctx: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            file = File(ctx.applicationContext.filesDir, "data.json")
            state.value = if (file.exists()) {
                runCatching { appDataFrom(JSONObject(file.readText())) }.getOrElse { AppData() }
            } else AppData()
            loaded = true
        }
    }

    fun update(change: (AppData) -> AppData) {
        synchronized(this) {
            val next = change(state.value)
            if (next === state.value) return
            state.value = next
            val tmp = File(file.path + ".tmp")
            tmp.writeText(next.toJson().toString())
            if (!tmp.renameTo(file)) {
                file.writeText(next.toJson().toString())
                tmp.delete()
            }
        }
    }

    fun exportJson(): String = data.value.toJson().toString(2)

    fun replaceAll(newData: AppData) = update { newData }

    fun med(id: Int): Med? = data.value.meds.firstOrNull { it.id == id }

    fun log(medId: Int, scheduled: Long): DoseLog? =
        data.value.logs.firstOrNull { it.medId == medId && it.scheduled == scheduled && !it.asNeeded }

    /** Saves the med and returns its id (new meds get one assigned). */
    fun upsertMed(m: Med): Int {
        var id = m.id
        update { d ->
            if (m.id == 0) {
                id = d.nextId
                d.copy(meds = d.meds + m.copy(id = id), nextId = d.nextId + 1)
            } else {
                d.copy(meds = d.meds.map { if (it.id == m.id) m else it })
            }
        }
        return id
    }

    fun deleteMed(id: Int) = update { d ->
        d.copy(meds = d.meds.filterNot { it.id == id }, logs = d.logs.filterNot { it.medId == id })
    }

    fun setPrefs(change: (Prefs) -> Prefs) = update { it.copy(prefs = change(it.prefs)) }

    /**
     * Records a scheduled dose as taken or skipped, or clears it when [status] is null.
     * Keeps the pill count in step. Returns true if this pushed the count down to the refill level.
     */
    fun setDose(medId: Int, scheduled: Long, status: DoseStatus?): Boolean {
        var becameLow = false
        update { d ->
            val med = d.meds.firstOrNull { it.id == medId } ?: return@update d
            val old = d.logs.firstOrNull { it.medId == medId && it.scheduled == scheduled && !it.asNeeded }
            var logs = if (old != null) d.logs.filterNot { it === old } else d.logs
            var delta = 0.0
            if (old?.status == DoseStatus.TAKEN) delta += old.amount
            if (status != null) {
                val now = System.currentTimeMillis()
                // Marking an old dose after the fact: record it at its scheduled time, not now.
                val at = if (now - scheduled > 2 * 3_600_000L) scheduled else now
                logs = logs + DoseLog(medId, scheduled, status, at, med.amount)
                if (status == DoseStatus.TAKEN) delta -= med.amount
            }
            val newMed = withStock(med, delta)
            becameLow = crossedRefill(med, newMed)
            d.copy(meds = d.meds.map { if (it.id == medId) newMed else it }, logs = logs)
        }
        return becameLow
    }

    /** Logs an as-needed dose right now. Returns true if the count reached the refill level. */
    fun logAsNeeded(medId: Int): Boolean {
        var becameLow = false
        update { d ->
            val med = d.meds.firstOrNull { it.id == medId } ?: return@update d
            val now = System.currentTimeMillis()
            val newMed = withStock(med, -med.amount)
            becameLow = crossedRefill(med, newMed)
            d.copy(
                meds = d.meds.map { if (it.id == medId) newMed else it },
                logs = d.logs + DoseLog(medId, now, DoseStatus.TAKEN, now, med.amount, asNeeded = true),
            )
        }
        return becameLow
    }

    fun removeLog(log: DoseLog) = update { d ->
        val med = d.meds.firstOrNull { it.id == log.medId }
        val restored = if (med != null && log.status == DoseStatus.TAKEN) withStock(med, log.amount) else med
        d.copy(
            logs = d.logs.filterNot { it === log },
            meds = d.meds.map { if (it.id == log.medId && restored != null) restored else it },
        )
    }

    private fun withStock(m: Med, delta: Double): Med =
        if (m.stock == null || delta == 0.0) m else m.copy(stock = maxOf(0.0, m.stock + delta))

    private fun crossedRefill(before: Med, after: Med): Boolean {
        val limit = after.refillAt ?: return false
        val a = before.stock ?: return false
        val b = after.stock ?: return false
        return a > limit && b <= limit
    }
}
