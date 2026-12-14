@file:OptIn(ExperimentalMaterial3Api::class)

package com.binu.pilltracker

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        Reminders.ensureChannels(this)
        Reminders.rescheduleAll(this)
        enableEdgeToEdge()
        setContent { PillTheme { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val data by Store.data.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Med?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var historyMed by rememberSaveable { mutableStateOf<Int?>(null) }
    var update by remember { mutableStateOf<Long?>(null) }
    var downloading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val latest = Updater.latestBuild()
        if (latest != null && latest > Updater.currentBuild(ctx)) update = latest
    }

    val med = editing
    if (med != null) {
        BackHandler { editing = null }
        EditMedScreen(med, onClose = { editing = null })
        return
    }
    val hm = historyMed
    if (hm != null) {
        BackHandler { historyMed = null }
        MedHistoryScreen(hm, data, onClose = { historyMed = null }, onEdit = { m -> historyMed = null; editing = m })
        return
    }
    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(data, onClose = { showSettings = false })
        return
    }

    val tabs = listOf(
        Triple("Today", Icons.Filled.Today, "Today"),
        Triple("Medications", Icons.Filled.Medication, "Meds"),
        Triple("Progress", Icons.Filled.BarChart, "Progress"),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tabs[tab].first, fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, "Settings") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, (_, icon, label) ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(icon, null) },
                        label = { Text(label) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == 1 && data.meds.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { editing = Med(id = 0, name = "") },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("Add") },
                )
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            update?.let { build ->
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SystemUpdate, null)
                        Spacer(Modifier.width(10.dp))
                        Text("Update available (build $build)", Modifier.weight(1f))
                        TextButton(
                            enabled = !downloading,
                            onClick = {
                                scope.launch {
                                    downloading = true
                                    val f = Updater.download(ctx)
                                    downloading = false
                                    if (f == null) Toast.makeText(ctx, "Download failed", Toast.LENGTH_LONG).show()
                                    else if (!Updater.install(ctx, f)) {
                                        Toast.makeText(ctx, "Allow installs from PillTracker, then tap Install again", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                        ) { Text(if (downloading) "Downloading…" else "Install") }
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> TodayScreen(data, onAddMed = { editing = Med(id = 0, name = "") })
                    1 -> MedsScreen(data) { editing = it }
                    else -> ProgressScreen(data, onOpenMed = { historyMed = it })
                }
            }
        }
    }
}
