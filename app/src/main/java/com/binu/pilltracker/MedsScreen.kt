@file:OptIn(ExperimentalMaterial3Api::class)

package com.binu.pilltracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun MedsScreen(data: AppData, onEdit: (Med) -> Unit) {
    if (data.meds.isEmpty()) {
        EmptyState(
            Icons.Filled.Medication,
            "No medications yet",
            "Tap Add to set up a medication, its dose and when to take it.",
            "Add medication",
        ) { onEdit(Med(id = 0, name = "")) }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(data.meds.sortedWith(compareBy({ !it.active }, { it.name.lowercase() })), key = { it.id }) { m ->
            Card(
                onClick = { onEdit(m) },
                modifier = Modifier.fillMaxWidth().alpha(if (m.active) 1f else 0.6f),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    MedBadge(m)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(doseText(m), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            describe(m.schedule),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!m.active) Text("Reminders paused", style = MaterialTheme.typography.labelMedium, color = DueAmber)
                    }
                    val stock = m.stock
                    if (stock != null) {
                        val low = m.refillAt != null && stock <= m.refillAt
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
                            Text(
                                fmtNum(stock),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (low) MissedRed else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                if (low) "refill soon" else "left",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (low) MissedRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
