@file:OptIn(ExperimentalMaterial3Api::class)

package com.binu.pilltracker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private data class DayStats(val due: Int, val taken: Int, val skipped: Int)

private fun dayStats(data: AppData, day: LocalDate, now: Long): DayStats {
    val ds = dosesOn(data, day).filter { it.scheduled <= now || it.log != null }
    return DayStats(
        ds.size,
        ds.count { it.log?.status == DoseStatus.TAKEN },
        ds.count { it.log?.status == DoseStatus.SKIPPED },
    )
}

private fun adherence(data: AppData, days: Int, now: Long): Int? {
    val today = LocalDate.now()
    var due = 0
    var taken = 0
    for (i in 0 until days) {
        val st = dayStats(data, today.minusDays(i.toLong()), now)
        due += st.due
        taken += st.taken
    }
    return if (due == 0) null else (taken * 100 + due / 2) / due
}

private fun dayColor(st: DayStats, day: LocalDate): Color? = when {
    st.due == 0 -> null
    st.taken == st.due -> TakenGreen
    st.taken == 0 && st.skipped == st.due -> MissedRed
    st.taken == 0 && day.isBefore(LocalDate.now()) -> SkipGrey
    else -> DueAmber
}

@Composable
fun HistoryScreen(data: AppData, onOpenMed: (Int) -> Unit) {
    val today = LocalDate.now()
    var month by rememberSaveable { mutableLongStateOf(today.withDayOfMonth(1).toEpochDay()) }
    var selDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val first = LocalDate.ofEpochDay(month)
    val now = System.currentTimeMillis()
    val stats = remember(data, month) {
        (1..first.lengthOfMonth()).associateWith { d -> dayStats(data, first.withDayOfMonth(d), now) }
    }
    val week = remember(data) { adherence(data, 7, now) }
    val month30 = remember(data) { adherence(data, 30, now) }
    val sel = LocalDate.ofEpochDay(selDay)
    var selected by remember { mutableStateOf<DoseItem?>(null) }
    selected?.let { DoseDialog(it) { selected = null } }
    val selDoses = remember(data, selDay) { dosesOn(data, sel).filter { it.scheduled <= now || it.log != null } }
    val selAsNeeded = remember(data, selDay) {
        data.logs.filter { it.asNeeded && Schedules.toDate(it.at) == sel }.sortedBy { it.at }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val cardMeds = weekMeds(data, now)
        items(cardMeds, key = { "w${it.id}" }) { m -> WeekCard(m, data, now) { onOpenMed(m.id) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Last 7 days", week, Modifier.weight(1f))
                StatCard("Last 30 days", month30, Modifier.weight(1f))
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { month = first.minusMonths(1).toEpochDay() }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month")
                        }
                        Text(
                            first.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        IconButton(onClick = { month = first.plusMonths(1).toEpochDay() }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                            Text(
                                it,
                                Modifier.weight(1f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    val offset = first.dayOfWeek.value - 1
                    val len = first.lengthOfMonth()
                    val rows = (offset + len + 6) / 7
                    for (r in 0 until rows) {
                        Row(Modifier.fillMaxWidth()) {
                            for (c in 0 until 7) {
                                val d = r * 7 + c - offset + 1
                                Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp), contentAlignment = Alignment.Center) {
                                    if (d in 1..len) {
                                        val date = first.withDayOfMonth(d)
                                        val color = stats[d]?.let { dayColor(it, date) }
                                        val isSel = date.toEpochDay() == selDay
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                                .background(color?.copy(alpha = 0.22f) ?: Color.Transparent)
                                                .then(
                                                    if (isSel) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                                    else Modifier
                                                )
                                                .clickable { selDay = date.toEpochDay() },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                "$d",
                                                color = color ?: MaterialTheme.colorScheme.onSurface,
                                                fontWeight = if (date == today) FontWeight.ExtraBold else FontWeight.Normal,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Legend(TakenGreen, "All taken")
                        Legend(DueAmber, "Some")
                        Legend(MissedRed, "Skipped")
                        Legend(SkipGrey, "Not confirmed")
                    }
                }
            }
        }
        item {
            Text(
                relativeDay(sel) + if (relativeDay(sel).length < 10) " · " + sel.format(DateTimeFormatter.ofPattern("MMM d")) else "",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (selDoses.isEmpty() && selAsNeeded.isEmpty()) {
            item {
                Text("Nothing recorded for this day.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(selDoses, key = { "h${it.med.id}@${it.scheduled}" }) { d ->
            val (label, color) = statusOf(d, now)
            ListItem(
                modifier = Modifier.clickable { selected = d },
                leadingContent = { MedBadge(d.med, 40.dp) },
                headlineContent = { Text(d.med.name, fontWeight = FontWeight.SemiBold) },
                supportingContent = { Text("${fmtTime(d.scheduled)} · ${doseText(d.med)}") },
                trailingContent = { Text(label, color = color, style = MaterialTheme.typography.labelLarge) },
            )
        }
        items(selAsNeeded, key = { "n${it.medId}@${it.at}" }) { l ->
            val med = data.meds.firstOrNull { it.id == l.medId } ?: return@items
            ListItem(
                leadingContent = { MedBadge(med, 40.dp) },
                headlineContent = { Text(med.name, fontWeight = FontWeight.SemiBold) },
                supportingContent = { Text("${fmtTime(l.at)} · as needed") },
                modifier = Modifier.clickable { selected = DoseItem(med, l.scheduled, l) },
            )
        }
    }
}

@Composable
private fun StatCard(label: String, pct: Int?, modifier: Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                pct?.let { "$it%" } ?: "–",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                "$label taken",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
