@file:OptIn(ExperimentalMaterial3Api::class)

package com.binu.pilltracker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HighlightOff
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val weekdayFmt = DateTimeFormatter.ofPattern("EEE")
private val longDateFmt = DateTimeFormatter.ofPattern("EEEE, MMM d")
private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy")

@Composable
fun ProgressScreen(data: AppData, onOpenMed: (Int) -> Unit) {
    // Remember Charts or List across tab switches and app restarts.
    val ctx = LocalContext.current
    val ui = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var tab by remember { mutableIntStateOf(ui.getInt("progressTab", 0)) }
    fun pick(i: Int) {
        tab = i
        ui.edit().putInt("progressTab", i).apply()
    }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { pick(0) }, text = { Text("CHARTS", fontWeight = FontWeight.SemiBold) })
            Tab(selected = tab == 1, onClick = { pick(1) }, text = { Text("LIST", fontWeight = FontWeight.SemiBold) })
        }
        Box(Modifier.weight(1f)) {
            if (tab == 0) HistoryScreen(data, onOpenMed) else AllHistoryList(data)
        }
    }
}

/** Meds worth a 7-day card: those with reminders on, plus any used in the last week. */
fun weekMeds(data: AppData, now: Long): List<Med> {
    val weekStart = Schedules.toMillis(LocalDate.now().minusDays(6).atStartOfDay())
    val recent = data.logs.filter { it.scheduled in weekStart..now || it.at in weekStart..now }.map { it.medId }.toSet()
    return data.meds.filter { (it.active && it.schedule.type != ScheduleType.AS_NEEDED) || it.id in recent }
        .sortedBy { it.name.lowercase() }
}

private enum class DayState { NONE, TAKEN, PARTIAL, MISSED, SKIPPED, PENDING }

private fun dayState(data: AppData, med: Med, day: LocalDate, now: Long): DayState {
    val ds = dosesOn(data, day).filter { it.med.id == med.id }
    val extra = data.logs.count { it.asNeeded && it.medId == med.id && Schedules.toDate(it.at) == day }
    if (ds.isEmpty()) return if (extra > 0) DayState.TAKEN else DayState.NONE
    val taken = ds.count { it.log?.status == DoseStatus.TAKEN }
    val pending = ds.count { it.log == null && it.scheduled > now }
    val skipped = ds.count { it.log?.status == DoseStatus.SKIPPED }
    return when {
        taken == ds.size -> DayState.TAKEN
        pending > 0 && taken + pending + skipped == ds.size -> if (taken > 0) DayState.PARTIAL else DayState.PENDING
        taken > 0 -> DayState.PARTIAL
        skipped > 0 && skipped + pending == ds.size -> DayState.SKIPPED
        else -> DayState.MISSED
    }
}

@Composable
private fun takenColor(): Color = if (isSystemInDarkTheme()) Color(0xFF5EF2C2) else TakenGreen

@Composable
fun WeekCard(med: Med, data: AppData, now: Long, onClick: () -> Unit) {
    val today = LocalDate.now()
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val states = remember(data, med.id, today) { days.map { dayState(data, med, it, now) } }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Medication, null, tint = medColor(med), modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(med.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open history")
            }
            Text("Last 7 days", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                days.forEachIndexed { i, d ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val isToday = d == today
                        Text(
                            d.format(weekdayFmt),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isToday) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isToday) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        DayDot(states[i])
                    }
                }
            }
        }
    }
}

@Composable
private fun DayDot(state: DayState) {
    val size = 40.dp
    val taken = takenColor()
    when (state) {
        DayState.NONE -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)))
        }
        DayState.TAKEN -> Circle(taken, Icons.Filled.Check, Color(0xFF0B2A22))
        DayState.PARTIAL -> Circle(DueAmber, Icons.Filled.Check, Color.White)
        DayState.MISSED -> Circle(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f), Icons.Filled.QuestionMark, SkipGrey)
        DayState.SKIPPED -> Circle(MissedRed.copy(alpha = 0.22f), Icons.Filled.Close, MissedRed)
        DayState.PENDING -> Box(
            Modifier.size(size).border(3.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
        }
    }
}

@Composable
private fun Circle(bg: Color, icon: ImageVector, tint: Color) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** Every recorded dose for a med, plus past scheduled doses that were never marked (shown as missed). */
fun medHistory(data: AppData, med: Med, now: Long): List<DoseItem> {
    val logs = data.logs.filter { it.medId == med.id }
    val out = logs.map { DoseItem(med, it.scheduled, it) }.toMutableList()
    if (med.active && med.schedule.type != ScheduleType.AS_NEEDED) {
        val logged = logs.filter { !it.asNeeded }.map { it.scheduled }.toHashSet()
        val today = LocalDate.now()
        var d = maxOf(LocalDate.ofEpochDay(med.schedule.startDay), today.minusDays(730))
        while (!d.isAfter(today)) {
            Schedules.occurrencesOn(med, d).filter { it <= now && it !in logged }.forEach { out += DoseItem(med, it, null) }
            d = d.plusDays(1)
        }
    }
    return out.sortedByDescending { it.scheduled }
}

@Composable
fun MedHistoryScreen(medId: Int, data: AppData, onClose: () -> Unit, onEdit: (Med) -> Unit) {
    val med = data.meds.firstOrNull { it.id == medId }
    val now = remember(data) { System.currentTimeMillis() }
    val entries = remember(data, medId) { med?.let { medHistory(data, it, now) } ?: emptyList() }
    var selected by remember { mutableStateOf<DoseItem?>(null) }
    selected?.let { DoseDialog(it) { selected = null } }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(med?.name ?: "History", maxLines = 1) },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (med != null) IconButton(onClick = { onEdit(med) }) { Icon(Icons.Filled.Edit, "Edit medication") }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        ) {
            if (med != null) {
                item {
                    val cutoff = now - 30L * 86_400_000L
                    val last30 = entries.filter { it.scheduled >= cutoff && it.log?.asNeeded != true }
                    val taken = last30.count { it.log?.status == DoseStatus.TAKEN }
                    Text(
                        if (last30.isEmpty()) doseText(med)
                        else "Taken $taken of ${last30.size} doses in the last 30 days",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            if (entries.isEmpty()) {
                item { Text("Nothing recorded yet.", modifier = Modifier.padding(vertical = 24.dp)) }
            }
            historyGroups(entries, now, showName = false) { selected = it }
        }
    }
}

@Composable
private fun AllHistoryList(data: AppData) {
    val now = remember(data) { System.currentTimeMillis() }
    val entries = remember(data) { data.meds.flatMap { medHistory(data, it, now) }.sortedByDescending { it.scheduled } }
    var selected by remember { mutableStateOf<DoseItem?>(null) }
    selected?.let { DoseDialog(it) { selected = null } }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
    ) {
        if (entries.isEmpty()) {
            item {
                Text(
                    "Nothing recorded yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp).fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }
        historyGroups(entries, now, showName = true) { selected = it }
    }
}

private fun LazyListScope.historyGroups(entries: List<DoseItem>, now: Long, showName: Boolean, onClick: (DoseItem) -> Unit) {
    entries.groupBy { YearMonth.from(Schedules.toDate(it.scheduled)) }.forEach { (ym, list) ->
        item(key = "m$ym") {
            Text(
                ym.atDay(1).format(monthFmt),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 10.dp),
            )
        }
        itemsIndexed(list, key = { _, it -> "e${it.med.id}@${it.scheduled}@${it.log?.asNeeded}" }) { i, item ->
            val r = 22.dp
            val shape: Shape = when {
                list.size == 1 -> RoundedCornerShape(r)
                i == 0 -> RoundedCornerShape(topStart = r, topEnd = r)
                i == list.lastIndex -> RoundedCornerShape(bottomStart = r, bottomEnd = r)
                else -> RectangleShape
            }
            HistoryRow(item, now, showName, shape, divider = i != list.lastIndex) { onClick(item) }
        }
    }
}

@Composable
private fun HistoryRow(item: DoseItem, now: Long, showName: Boolean, shape: Shape, divider: Boolean, onClick: () -> Unit) {
    val log = item.log
    val taken = takenColor()
    val (icon, color) = when {
        log?.status == DoseStatus.TAKEN -> Icons.Filled.CheckCircleOutline to taken
        log?.status == DoseStatus.SKIPPED -> Icons.Filled.HighlightOff to MissedRed
        log == null && item.scheduled > now -> Icons.Filled.Schedule to MaterialTheme.colorScheme.onSurfaceVariant
        else -> Icons.AutoMirrored.Filled.HelpOutline to SkipGrey
    }
    val amount = log?.amount ?: item.med.amount
    val amountText = "${fmtNum(amount)} ${formLabel(item.med.form, amount)}" + if (log?.asNeeded == true) " · as needed" else ""
    val dateText = Schedules.toDate(item.scheduled).format(longDateFmt)
    Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onClick)) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (showName) item.med.name else dateText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    if (showName) "$dateText · $amountText" else amountText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(fmtTime(if (log != null && log.asNeeded) log.at else item.scheduled), color = color, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(10.dp))
            Icon(icon, null, tint = color, modifier = Modifier.size(30.dp))
        }
        if (divider) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}
