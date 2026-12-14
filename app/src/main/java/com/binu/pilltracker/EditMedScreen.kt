@file:OptIn(ExperimentalMaterial3Api::class)

package com.binu.pilltracker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private const val DAY_MS = 86_400_000L

@Composable
fun EditMedScreen(initial: Med, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val isNew = initial.id == 0
    val s = initial.schedule

    var name by remember { mutableStateOf(initial.name) }
    var strength by remember { mutableStateOf(initial.strength) }
    var amount by remember { mutableStateOf(fmtNum(initial.amount)) }
    var form by remember { mutableStateOf(initial.form) }
    var color by remember {
        mutableIntStateOf(if (isNew) Store.data.value.meds.size % MedColors.size else initial.color)
    }
    var type by remember { mutableStateOf(s.type) }
    val times = remember { mutableStateListOf<Int>().apply { addAll(s.times.ifEmpty { listOf(8 * 60) }) } }
    var weekdays by remember { mutableStateOf(s.weekdays) }
    var everyDays by remember { mutableStateOf(s.everyDays.toString()) }
    var intervalHours by remember { mutableStateOf(s.intervalHours.toString()) }
    var intervalStart by remember { mutableIntStateOf(s.intervalStart) }
    var startDay by remember { mutableLongStateOf(s.startDay) }
    var endDay by remember { mutableStateOf(s.endDay) }
    var trackStock by remember { mutableStateOf(initial.stock != null) }
    var stock by remember { mutableStateOf(initial.stock?.let { fmtNum(it) } ?: "30") }
    var refillAt by remember { mutableStateOf(initial.refillAt?.let { fmtNum(it) } ?: "7") }
    var notes by remember { mutableStateOf(initial.notes) }
    var active by remember { mutableStateOf(initial.active) }

    var timeEdit by remember { mutableStateOf<Int?>(null) } // index, -1 = new time, -2 = interval start
    var datePick by remember { mutableStateOf<String?>(null) } // "start" or "end"
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        val amt = amount.replace(',', '.').toDoubleOrNull()
        if (name.isBlank()) { error = "Enter the medication's name"; return }
        if (amt == null || amt <= 0.0) { error = "Enter how much you take each time"; return }
        if (type == ScheduleType.WEEKDAYS && weekdays.isEmpty()) { error = "Pick at least one day"; return }
        if (type in listOf(ScheduleType.DAILY, ScheduleType.WEEKDAYS, ScheduleType.EVERY_N_DAYS) && times.isEmpty()) {
            error = "Add at least one time"; return
        }
        val sched = Schedule(
            type = type,
            times = times.toList().distinct().sorted(),
            weekdays = weekdays,
            everyDays = (everyDays.toIntOrNull() ?: 2).coerceIn(1, 365),
            intervalHours = (intervalHours.toIntOrNull() ?: 8).coerceIn(1, 72),
            intervalStart = intervalStart,
            startDay = startDay,
            endDay = endDay?.takeIf { it >= startDay },
        )
        val med = initial.copy(
            name = name.trim(),
            strength = strength.trim(),
            amount = amt,
            form = form,
            color = color,
            schedule = sched,
            stock = if (trackStock) (stock.replace(',', '.').toDoubleOrNull() ?: 0.0) else null,
            refillAt = if (trackStock) refillAt.replace(',', '.').toDoubleOrNull() else null,
            notes = notes.trim(),
            active = active,
        )
        val id = Store.upsertMed(med)
        Reminders.scheduleNext(ctx, id, System.currentTimeMillis())
        onClose()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "Add medication" else "Edit medication") },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = { TextButton(onClick = { save() }) { Text("Save", fontWeight = FontWeight.Bold) } },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null },
                label = { Text("Medication name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = strength,
                onValueChange = { strength = it },
                label = { Text("Strength (optional)") },
                placeholder = { Text("e.g. 500 mg") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it; error = null },
                    label = { Text("Per dose") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                FormDropdown(form, { form = it }, Modifier.weight(1f))
            }

            SectionTitle("Colour")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MedColors.forEachIndexed { i, c ->
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(c)
                            .then(
                                if (i == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                else Modifier
                            )
                            .clickable { color = i }
                    )
                }
            }

            SectionTitle("How often")
            Column {
                ScheduleType.entries.forEach { t ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { type = t; error = null },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = type == t, onClick = { type = t; error = null })
                        Text(t.label)
                    }
                }
            }

            when (type) {
                ScheduleType.WEEKDAYS -> WeekdayPicker(weekdays) { weekdays = it; error = null }
                ScheduleType.EVERY_N_DAYS -> OutlinedTextField(
                    value = everyDays,
                    onValueChange = { v -> everyDays = v.filter { it.isDigit() }.take(3) },
                    label = { Text("Every how many days?") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                ScheduleType.INTERVAL -> {
                    OutlinedTextField(
                        value = intervalHours,
                        onValueChange = { v -> intervalHours = v.filter { it.isDigit() }.take(2) },
                        label = { Text("Every how many hours?") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(onClick = { timeEdit = -2 }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Alarm, null)
                        Spacer(Modifier.width(8.dp))
                        Text("First dose at ${fmtMinutes(intervalStart)}")
                    }
                }
                else -> {}
            }

            if (type == ScheduleType.DAILY || type == ScheduleType.WEEKDAYS || type == ScheduleType.EVERY_N_DAYS) {
                SectionTitle("Reminder times")
                times.forEachIndexed { i, m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { timeEdit = i }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Alarm, null)
                            Spacer(Modifier.width(8.dp))
                            Text(fmtMinutes(m), style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = { times.removeAt(i) }, enabled = times.size > 1) {
                            Icon(Icons.Filled.Close, "Remove time")
                        }
                    }
                }
                TextButton(onClick = { timeEdit = -1 }) {
                    Icon(Icons.Filled.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add another time")
                }
            }

            if (type != ScheduleType.AS_NEEDED) {
                SectionTitle("Duration")
                OutlinedButton(onClick = { datePick = "start" }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.DateRange, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Starts ${fmtDate(startDay)}")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Has an end date", Modifier.weight(1f))
                    Switch(checked = endDay != null, onCheckedChange = { on -> endDay = if (on) startDay + 6 else null })
                }
                endDay?.let { e ->
                    OutlinedButton(onClick = { datePick = "end" }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.DateRange, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Last day ${fmtDate(e)}")
                    }
                }
            }

            SectionTitle("Pill count")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Track how many I have left", Modifier.weight(1f))
                Switch(checked = trackStock, onCheckedChange = { trackStock = it })
            }
            if (trackStock) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = stock,
                        onValueChange = { stock = it },
                        label = { Text("I have") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = refillAt,
                        onValueChange = { refillAt = it },
                        label = { Text("Warn me at") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    "The count goes down each time you mark a dose as taken.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle("Notes")
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                placeholder = { Text("e.g. take with food") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )

            if (!isNew) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Reminders on")
                        Text(
                            "Turn off to pause this medication without deleting it",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = active, onCheckedChange = { active = it })
                }
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Delete, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Delete medication")
                }
            }

            Button(onClick = { save() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Save", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    timeEdit?.let { idx ->
        val start = when (idx) {
            -1 -> times.lastOrNull()?.let { (it + 4 * 60) % (24 * 60) } ?: (8 * 60)
            -2 -> intervalStart
            else -> times.getOrElse(idx) { 8 * 60 }
        }
        TimeDialog(start, onDismiss = { timeEdit = null }) { m ->
            when (idx) {
                -1 -> times.add(m)
                -2 -> intervalStart = m
                else -> if (idx in times.indices) times[idx] = m
            }
            timeEdit = null
            error = null
        }
    }

    datePick?.let { which ->
        val initialDay = if (which == "start") startDay else (endDay ?: startDay)
        val state = rememberDatePickerState(initialSelectedDateMillis = initialDay * DAY_MS)
        DatePickerDialog(
            onDismissRequest = { datePick = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val d = Math.floorDiv(ms, DAY_MS)
                        if (which == "start") {
                            startDay = d
                            endDay?.let { e -> if (e < d) endDay = d }
                        } else {
                            endDay = maxOf(d, startDay)
                        }
                    }
                    datePick = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { datePick = null }) { Text("Cancel") } },
        ) {
            DatePicker(state = state)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${initial.name}?") },
            text = { Text("Its reminders and history will be removed. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    Store.deleteMed(initial.id)
                    Reminders.scheduleNext(ctx, initial.id, System.currentTimeMillis())
                    confirmDelete = false
                    onClose()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FormDropdown(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text("Form") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Forms.forEach { f ->
                DropdownMenuItem(text = { Text(f) }, onClick = { onChange(f); open = false })
            }
        }
    }
}

@Composable
private fun WeekdayPicker(selected: Set<Int>, onChange: (Set<Int>) -> Unit) {
    val labels = listOf("M", "T", "W", "T", "F", "S", "S")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        (1..7).forEach { d ->
            val on = d in selected
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onChange(if (on) selected - d else selected + d) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    labels[d - 1],
                    fontWeight = FontWeight.Bold,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun TimeDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val ctx = LocalContext.current
    val state = rememberTimePickerState(
        initialHour = initial / 60,
        initialMinute = initial % 60,
        is24Hour = android.text.format.DateFormat.is24HourFormat(ctx),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = state) }
        },
    )
}
