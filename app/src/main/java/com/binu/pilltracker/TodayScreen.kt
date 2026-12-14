@file:OptIn(ExperimentalMaterial3Api::class)

package com.binu.pilltracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun TodayScreen(data: AppData, onAddMed: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var dayNum by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val day = LocalDate.ofEpochDay(dayNum)
    val isToday = day == LocalDate.now()
    val doses = remember(data, dayNum) { dosesOn(data, day) }
    val asNeeded = data.meds.filter { it.active && it.schedule.type == ScheduleType.AS_NEEDED }
    var selected by remember { mutableStateOf<DoseItem?>(null) }

    // Refresh "due now" / "missed" labels every minute.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    val taken = doses.count { it.log?.status == DoseStatus.TAKEN }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            DayHeader(
                day,
                onPrev = { dayNum -= 1 },
                onNext = { dayNum += 1 },
                onToday = if (isToday) null else ({ dayNum = LocalDate.now().toEpochDay() }),
            )
        }
        if (data.meds.isEmpty()) {
            item {
                EmptyState(
                    Icons.Filled.Medication,
                    "No medications yet",
                    "Add your medications and when you take them, and you'll get a reminder each time a dose is due.",
                    "Add medication",
                    onAddMed,
                )
            }
        } else {
            if (doses.isNotEmpty()) item { ProgressCard(taken, doses.size) }
            if (doses.isEmpty() && (asNeeded.isEmpty() || !isToday)) {
                item {
                    Text(
                        "Nothing scheduled for this day.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp).fillMaxWidth(),
                    )
                }
            }
            doses.groupBy { it.scheduled }.forEach { (time, list) ->
                item(key = "h$time") {
                    Text(
                        fmtTime(time),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(list, key = { "d${it.med.id}@${it.scheduled}" }) { d ->
                    DoseCard(
                        d, now,
                        onClick = { selected = d },
                        onTake = {
                            confirmHaptic(view)
                            Reminders.resolve(ctx, d.med.id, d.scheduled, DoseStatus.TAKEN)
                        },
                    )
                }
            }
            if (asNeeded.isNotEmpty() && isToday) {
                item(key = "asneeded") {
                    Text(
                        "As needed",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(asNeeded, key = { "a${it.id}" }) { m -> AsNeededCard(m, data.logs, day) }
            }
        }
    }

    selected?.let { d -> DoseDialog(d) { selected = null } }
}

@Composable
private fun DayHeader(day: LocalDate, onPrev: () -> Unit, onNext: () -> Unit, onToday: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(relativeDay(day), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    day.format(DateTimeFormatter.ofPattern("EEEE, MMMM d")),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day") }
        }
        if (onToday != null) TextButton(onClick = onToday) { Text("Back to today") }
    }
}

@Composable
private fun ProgressCard(taken: Int, total: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                if (taken == total) "All doses taken" else "$taken of $total doses taken",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else taken / total.toFloat() },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            )
        }
    }
}

@Composable
private fun DoseCard(d: DoseItem, now: Long, onClick: () -> Unit, onTake: () -> Unit) {
    val (label, color) = statusOf(d, now)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            MedBadge(d.med)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(d.med.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(doseText(d.med), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(label, style = MaterialTheme.typography.labelLarge, color = color)
            }
            when (d.log?.status) {
                DoseStatus.TAKEN -> Icon(Icons.Filled.CheckCircle, "Taken", tint = TakenGreen, modifier = Modifier.size(40.dp))
                DoseStatus.SKIPPED -> Icon(Icons.Filled.Cancel, "Skipped", tint = MissedRed, modifier = Modifier.size(40.dp))
                DoseStatus.MISSED -> Icon(Icons.AutoMirrored.Filled.Help, "Not confirmed", tint = SkipGrey, modifier = Modifier.size(40.dp))
                null -> FilledTonalIconButton(onClick = onTake, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Check, "Mark as taken")
                }
            }
        }
    }
}

@Composable
private fun AsNeededCard(m: Med, logs: List<DoseLog>, day: LocalDate) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val todays = logs.filter { it.asNeeded && it.medId == m.id && Schedules.toDate(it.at) == day }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            MedBadge(m)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(doseText(m), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (todays.isEmpty()) "Not taken today"
                    else "Taken ${todays.size}× today, last at ${fmtTime(todays.maxOf { it.at })}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (todays.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else TakenGreen,
                )
            }
            FilledTonalButton(onClick = { confirmHaptic(view); Reminders.takeAsNeeded(ctx, m.id) }) { Text("Take") }
        }
    }
}

@Composable
fun DoseDialog(d: DoseItem, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val asNeeded = d.log?.asNeeded == true
    if (asNeeded) {
        val l = d.log!!
        AlertDialog(
            onDismissRequest = onDismiss,
            icon = { MedBadge(d.med) },
            title = { Text(d.med.name) },
            text = { Text("Taken as needed on ${Schedules.toDate(l.at).format(DateTimeFormatter.ofPattern("EEE, MMM d"))} at ${fmtTime(l.at)}.") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
            dismissButton = {
                TextButton(onClick = { Store.removeLog(l); onDismiss() }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
        )
        return
    }
    val data by Store.data.collectAsState()
    val log = data.logs.firstOrNull { it.medId == d.med.id && it.scheduled == d.scheduled && !it.asNeeded }
    val view = LocalView.current
    fun set(status: DoseStatus?) {
        if (status == DoseStatus.TAKEN) confirmHaptic(view)
        Reminders.resolve(ctx, d.med.id, d.scheduled, status)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { MedBadge(d.med) },
        title = { Text(d.med.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(doseText(d.med), style = MaterialTheme.typography.bodyLarge)
                Text("Scheduled for ${relativeDay(Schedules.toDate(d.scheduled))} at ${fmtTime(d.scheduled)}")
                if (log != null) {
                    if (log.status == DoseStatus.TAKEN) Text("Taken at ${fmtTime(log.at)}", color = TakenGreen, fontWeight = FontWeight.SemiBold)
                    else if (log.status == DoseStatus.SKIPPED) Text("Skipped", color = MissedRed, fontWeight = FontWeight.SemiBold)
                    else Text("Not confirmed", color = SkipGrey, fontWeight = FontWeight.SemiBold)
                }
                if (d.med.notes.isNotBlank()) {
                    Text(d.med.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            if (log?.status != DoseStatus.TAKEN) TextButton(onClick = { set(DoseStatus.TAKEN) }) { Text("Mark taken") }
        },
        dismissButton = {
            Row {
                if (log != null) TextButton(onClick = { set(null) }) { Text("Clear") }
                if (log?.status != DoseStatus.SKIPPED) TextButton(onClick = { set(DoseStatus.SKIPPED) }) { Text("Mark skipped") }
            }
        },
    )
}
