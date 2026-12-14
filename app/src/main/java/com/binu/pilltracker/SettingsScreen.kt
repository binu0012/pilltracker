@file:OptIn(ExperimentalMaterial3Api::class)

package com.binu.pilltracker

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate

private fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

@Composable
fun SettingsScreen(data: AppData, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = data.prefs

    // Re-check permission states whenever we come back from system settings.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifeState by lifecycle.currentStateFlow.collectAsState()
    val notifOn = remember(lifeState) { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val batteryOk = remember(lifeState) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    val exactOk = remember(lifeState) {
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    var pendingImport by remember { mutableStateOf<AppData?>(null) }
    var latest by remember { mutableStateOf<Long?>(null) }
    var checkMsg by remember { mutableStateOf<String?>(null) }
    var downloading by remember { mutableStateOf(false) }
    val current = remember { Updater.currentBuild(ctx) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.openOutputStream(uri)!!.use { it.write(Store.exportJson().toByteArray()) }
            }.onSuccess { toast(ctx, "Backup saved") }.onFailure { toast(ctx, "Couldn't save the backup") }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                val csv = MyTherapyImport.extractCsv(bytes)
                if (csv != null) MyTherapyImport.parse(csv) else appDataFrom(JSONObject(bytes.decodeToString()))
            }.onSuccess { pendingImport = it }.onFailure {
                toast(ctx, "That file isn't a PillTracker backup or MyTherapy export")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle("Reminders")
            ChoiceRow("Snooze for", listOf(5, 10, 15, 30), p.snoozeMin, { "$it min" }) { v ->
                Store.setPrefs { it.copy(snoozeMin = v) }
            }
            ChoiceRow("Remind me again if I don't respond", listOf(0, 5, 10, 15, 30), p.nagMin, {
                if (it == 0) "Off" else "$it min"
            }) { v -> Store.setPrefs { it.copy(nagMin = v) } }
            if (p.nagMin > 0) {
                ChoiceRow("Repeat up to", listOf(1, 2, 3, 5, 10), p.nagMax, { "$it×" }) { v ->
                    Store.setPrefs { it.copy(nagMax = v) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hide details on lock screen", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Reminders say a dose is due without naming the medication until you unlock",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = p.hideOnLock, onCheckedChange = { v -> Store.setPrefs { it.copy(hideOnLock = v) } })
            }
            OutlinedButton(onClick = { Reminders.showTest(ctx) }, modifier = Modifier.fillMaxWidth()) {
                Text("Send a test reminder")
            }

            SectionTitle("Make reminders reliable")
            StatusRow(
                "Notifications",
                if (notifOn) "Allowed" else "Turned off. Reminders can't show.",
                notifOn,
                "Fix",
            ) {
                ctx.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                )
            }
            StatusRow(
                "Battery optimization",
                if (batteryOk) "Unrestricted, so reminders arrive on time"
                else "Samsung may delay or block reminders to save battery",
                batteryOk,
                "Allow",
            ) {
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                    )
                }.onFailure {
                    ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            StatusRow(
                "Exact alarms",
                if (exactOk) "Allowed" else "Not allowed. Reminders may come a few minutes late.",
                exactOk,
                "Fix",
            ) {
                if (Build.VERSION.SDK_INT >= 31) {
                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
                }
            }

            SectionTitle("Backup")
            Text(
                "Save your medications and history to a file, for example before switching phones. Import also accepts a MyTherapy export (the zip or the CSV inside it).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { exportLauncher.launch("pilltracker-backup-${LocalDate.now()}.json") }, modifier = Modifier.weight(1f)) {
                    Text("Export")
                }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                    Text("Import")
                }
            }

            SectionTitle("Updates")
            Text("Version ${Updater.versionName(ctx)} (build $current)", style = MaterialTheme.typography.bodyMedium)
            checkMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val l = latest
            if (l != null && l > current) {
                Button(
                    onClick = {
                        scope.launch {
                            downloading = true
                            val f = Updater.download(ctx)
                            downloading = false
                            if (f == null) toast(ctx, "Download failed")
                            else if (!Updater.install(ctx, f)) toast(ctx, "Allow installs from PillTracker, then tap Install again")
                        }
                    },
                    enabled = !downloading,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (downloading) "Downloading…" else "Install build $l") }
            } else {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            checkMsg = "Checking…"
                            val found = Updater.latestBuild()
                            latest = found
                            checkMsg = when {
                                found == null -> "Couldn't reach GitHub"
                                found > current -> "Build $found is available"
                                else -> "You're up to date"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Check for updates") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    pendingImport?.let { imported ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Import this file?") },
            text = {
                val on = imported.meds.count { it.active }
                Text(
                    "It has ${imported.meds.size} medications and ${imported.logs.size} history entries" +
                        (if (on > 0) ", with reminders on for $on of them" else "") +
                        ". Everything currently in the app will be replaced."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Store.replaceAll(imported)
                    Reminders.rescheduleAll(ctx)
                    pendingImport = null
                    toast(ctx, "Imported")
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun <T> ChoiceRow(label: String, options: List<T>, value: T, text: (T) -> String, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o ->
                FilterChip(selected = o == value, onClick = { onPick(o) }, label = { Text(text(o)) })
            }
        }
    }
}

@Composable
private fun StatusRow(title: String, detail: String, ok: Boolean, action: String, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) TakenGreen else MissedRed,
                fontWeight = if (ok) FontWeight.Normal else FontWeight.SemiBold,
            )
        }
        if (!ok) FilledTonalButton(onClick = onFix) { Text(action) }
    }
}
