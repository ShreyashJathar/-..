package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DevicesOther
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AutomationRoutine
import com.example.data.model.SmartDevice
import com.example.data.model.SmartReminder
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldPulse
import com.example.ui.viewmodel.AetherViewModel
import com.example.ui.viewmodel.StreamState
import java.util.Locale

@Composable
fun ControlCenterScreen(
    viewModel: AetherViewModel
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Routines", "Reminders", "Device & Apps", "Smart Home")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            Text(
                text = "Command Center",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                items(tabs.indices.toList()) { idx ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        label = { Text(tabs[idx]) },
                        modifier = Modifier.testTag("control_tab_$idx")
                    )
                }
            }

            when (selectedTab) {
                0 -> RoutinesTab(viewModel)
                1 -> RemindersTab(viewModel)
                2 -> DeviceAndAppsTab(viewModel)
                else -> SmartHomeTab(viewModel)
            }
        }
    }
}

@Composable
private fun RoutinesTab(viewModel: AetherViewModel) {
    val routinesState by viewModel.routinesState.collectAsStateWithLifecycle()
    val isBuilding by viewModel.isBuildingRoutine.collectAsStateWithLifecycle()
    var showAiBuilder by remember { mutableStateOf(false) }
    var naturalPrompt by remember { mutableStateOf("") }

    if (showAiBuilder) {
        AlertDialog(
            onDismissRequest = { if (!isBuilding) showAiBuilder = false },
            title = { Text("Create Routine with Gemini AI") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Describe your routine in plain English, Hindi, or Marathi. Gemini will build executable steps automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = naturalPrompt,
                        onValueChange = { naturalPrompt = it },
                        placeholder = { Text("e.g., Workout Mode: pause media, start 30 min timer, check battery") },
                        minLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_routine_prompt_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = naturalPrompt.isNotBlank() && !isBuilding,
                    onClick = {
                        viewModel.buildRoutineWithAi(naturalPrompt) {
                            naturalPrompt = ""
                            showAiBuilder = false
                        }
                    },
                    modifier = Modifier.testTag("generate_routine_button")
                ) {
                    if (isBuilding) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Build Routine")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBuilding,
                    onClick = { showAiBuilder = false }
                ) { Text("Cancel") }
            }
        )
    }

    val routines = (routinesState as? StreamState.Success)?.data.orEmpty()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_ai_routine_builder")
                    .clickable { showAiBuilder = true }
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Natural-Language Routine Builder",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Describe any routine and let Gemini generate multi-step actions.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Create AI routine",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (routinesState is StreamState.Loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            items(routines, key = { it.id }) { routine ->
                RoutineCard(
                    routine = routine,
                    onRun = { viewModel.runRoutine(routine) },
                    onToggle = { viewModel.toggleRoutine(routine.id, it) },
                    onDelete = { viewModel.deleteRoutine(routine.id) }
                )
            }
        }
    }
}

@Composable
private fun RoutineCard(
    routine: AutomationRoutine,
    onRun: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val icon = when (routine.iconKey) {
        "wb_sunny" -> Icons.Filled.WbSunny
        "menu_book" -> Icons.Filled.MenuBook
        "bedtime" -> Icons.Filled.Bedtime
        "explore" -> Icons.Filled.Explore
        "home" -> Icons.Filled.Home
        else -> Icons.Filled.Bolt
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(routine.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Voice: “${routine.triggerPhrase}”",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Switch(checked = routine.enabled, onCheckedChange = onToggle)
            }

            if (routine.description.isNotBlank()) {
                Text(
                    text = routine.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 10.dp)
            ) {
                items(routine.steps) { step ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = step.replace("_", " "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete routine",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onRun,
                    enabled = routine.enabled,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("run_routine_${routine.id}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Run Now")
                }
            }
        }
    }
}

@Composable
private fun RemindersTab(viewModel: AetherViewModel) {
    val remindersState by viewModel.remindersState.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var dueLabel by remember { mutableStateOf("Tomorrow 8:00 AM") }
    var notes by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("normal") }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("New Smart Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Task / Reminder") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reminder_title_input")
                    )
                    OutlinedTextField(
                        value = dueLabel,
                        onValueChange = { dueLabel = it },
                        label = { Text("When") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("low", "normal", "high").forEach { p ->
                            FilterChip(
                                selected = priority == p,
                                onClick = { priority = p },
                                label = { Text(p.uppercase()) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank(),
                    onClick = {
                        viewModel.addReminder(title, notes, dueLabel, priority)
                        title = ""
                        notes = ""
                        showAddDialog = false
                    },
                    modifier = Modifier.testTag("save_reminder_button")
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }

    val reminders = (remindersState as? StreamState.Success)?.data.orEmpty()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_reminder_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Reminder")
                }
                OutlinedButton(
                    onClick = {
                        viewModel.triggerQuickDeviceAction { viewModel.deviceControl.openCalendar() }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Filled.CalendarMonth, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Calendar")
                }
            }
        }

        if (reminders.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No reminders yet. Say “Remind me to study tomorrow” or tap Add Reminder above.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            items(reminders, key = { it.id }) { rem ->
                ReminderCard(
                    reminder = rem,
                    onToggle = { viewModel.toggleReminder(rem.id, !rem.completed) },
                    onAddToCalendar = {
                        viewModel.triggerQuickDeviceAction {
                            viewModel.deviceControl.openCalendar(rem.title)
                        }
                    },
                    onDelete = { viewModel.deleteReminder(rem.id) }
                )
            }
        }
    }
}

@Composable
private fun ReminderCard(
    reminder: SmartReminder,
    onToggle: () -> Unit,
    onAddToCalendar: () -> Unit,
    onDelete: () -> Unit
) {
    val prioColor = when (reminder.priority) {
        "high" -> CoralAlert
        "low" -> EmeraldPulse
        else -> AmberGlow
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggle, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (reminder.completed) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = "Toggle reminder",
                    tint = if (reminder.completed) EmeraldPulse else MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = reminder.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (reminder.completed) TextDecoration.LineThrough else TextDecoration.None
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    if (reminder.dueLabel.isNotBlank()) {
                        Text(
                            text = reminder.dueLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = reminder.priority.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = prioColor
                    )
                }
                if (reminder.notes.isNotBlank()) {
                    Text(
                        text = reminder.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            IconButton(onClick = onAddToCalendar, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Filled.CalendarMonth,
                    contentDescription = "Add to Calendar",
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete reminder",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DeviceAndAppsTab(viewModel: AetherViewModel) {
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val flashlightOn by viewModel.flashlightOn.collectAsStateWithLifecycle()
    var appQuery by remember { mutableStateOf("") }

    val filteredApps = remember(installedApps, appQuery) {
        if (appQuery.isBlank()) installedApps.take(24)
        else installedApps.filter { it.label.contains(appQuery, ignoreCase = true) }.take(24)
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Live Telemetry Card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Live Device Telemetry", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { viewModel.refreshDeviceInfo() }) { Text("Refresh") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, tint = EmeraldPulse)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Battery: ${telemetry.batteryPercent}% ${if (telemetry.isCharging) "(Charging)" else "(Discharging)"}",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (telemetry.batteryPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                    val usedRatio = if (telemetry.totalStorageGb > 0) {
                        ((telemetry.totalStorageGb - telemetry.freeStorageGb) / telemetry.totalStorageGb).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = String.format(
                                Locale.US,
                                "Storage: %.1f GB free / %.1f GB total",
                                telemetry.freeStorageGb,
                                telemetry.totalStorageGb
                            ),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    LinearProgressIndicator(
                        progress = { usedRatio },
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                }
            }
        }

        // Media & Flashlight Controls
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Media & Hardware", style = MaterialTheme.typography.titleLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        MediaIconButton(Icons.Filled.SkipPrevious, "Previous track") {
                            viewModel.triggerQuickDeviceAction { viewModel.deviceControl.controlMedia("previous") }
                        }
                        MediaIconButton(Icons.Filled.PlayArrow, "Play or Pause") {
                            viewModel.triggerQuickDeviceAction { viewModel.deviceControl.controlMedia("play_pause") }
                        }
                        MediaIconButton(Icons.Filled.SkipNext, "Next track") {
                            viewModel.triggerQuickDeviceAction { viewModel.deviceControl.controlMedia("next") }
                        }
                        MediaIconButton(Icons.Filled.VolumeDown, "Volume down") {
                            viewModel.triggerQuickDeviceAction { viewModel.deviceControl.controlMedia("volume down") }
                        }
                        MediaIconButton(Icons.Filled.VolumeUp, "Volume up") {
                            viewModel.triggerQuickDeviceAction { viewModel.deviceControl.controlMedia("volume up") }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.triggerQuickDeviceAction {
                                    viewModel.deviceControl.setFlashlight(!flashlightOn)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.FlashlightOn, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (flashlightOn) "Torch ON" else "Torch OFF")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.triggerQuickDeviceAction { viewModel.deviceControl.openCamera() }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text("Open Camera")
                        }
                    }
                }
            }
        }

        // Official Android Settings Grid
        item {
            val settingsItems = listOf(
                Triple(Icons.Filled.Wifi, "Wi-Fi", "wifi"),
                Triple(Icons.Filled.Bluetooth, "Bluetooth", "bluetooth"),
                Triple(Icons.Filled.VolumeUp, "Sound", "sound"),
                Triple(Icons.Filled.Brightness6, "Display", "display"),
                Triple(Icons.Filled.DoNotDisturbOn, "Do Not Disturb", "dnd"),
                Triple(Icons.Filled.LocationOn, "Location", "location"),
                Triple(Icons.Filled.SignalCellularAlt, "Mobile Net", "mobile"),
                Triple(Icons.Filled.Notifications, "Notifications", "notifications")
            )
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("System Settings", style = MaterialTheme.typography.titleLarge)
                    settingsItems.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { (icon, label, key) ->
                                OutlinedButton(
                                    onClick = {
                                        viewModel.triggerQuickDeviceAction {
                                            viewModel.deviceControl.openSystemSetting(key)
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Communication Hub
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Communication Intents", style = MaterialTheme.typography.titleLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.triggerQuickDeviceAction { viewModel.deviceControl.openDialer("") } },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Dialer")
                        }
                        OutlinedButton(
                            onClick = { viewModel.triggerQuickDeviceAction { viewModel.deviceControl.openContacts() } },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Contacts")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.triggerQuickDeviceAction { viewModel.deviceControl.composeSms("", "") } },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SMS")
                        }
                        OutlinedButton(
                            onClick = { viewModel.triggerQuickDeviceAction { viewModel.deviceControl.composeEmail("", "", "") } },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Email")
                        }
                    }
                }
            }
        }

        // Searchable Installed Apps Launcher
        item {
            OutlinedTextField(
                value = appQuery,
                onValueChange = { appQuery = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search installed apps to launch…") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("installed_apps_search")
            )
        }

        items(filteredApps, key = { it.packageName }) { app ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        viewModel.triggerQuickDeviceAction {
                            viewModel.deviceControl.launchPackage(app.packageName, app.label)
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            app.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = {
                            viewModel.triggerQuickDeviceAction {
                                viewModel.deviceControl.openAppSettings(app.packageName)
                            }
                        }
                    ) { Text("App Info") }
                }
            }
        }
    }
}

@Composable
private fun MediaIconButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.size(48.dp).clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = desc, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SmartHomeTab(viewModel: AetherViewModel) {
    val devicesState by viewModel.smartDevicesState.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var room by remember { mutableStateOf("Living Room") }
    var type by remember { mutableStateOf("light") }
    var webhook by remember { mutableStateOf("") }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Smart Home Device") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Device Name (e.g., Desk Lamp)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("smart_device_name_input")
                    )
                    OutlinedTextField(
                        value = room,
                        onValueChange = { room = it },
                        label = { Text("Room") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("light", "plug", "thermostat", "appliance", "tv")) { dt ->
                            FilterChip(
                                selected = type == dt,
                                onClick = { type = dt },
                                label = { Text(dt.uppercase()) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = webhook,
                        onValueChange = { webhook = it },
                        label = { Text("Home Assistant / Matter Webhook URL (optional)") },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank() && room.isNotBlank(),
                    onClick = {
                        viewModel.addSmartDevice(name, room, type, if (type == "thermostat") 22L else 80L, webhook)
                        name = ""
                        webhook = ""
                        showAddDialog = false
                    },
                    modifier = Modifier.testTag("save_smart_device_button")
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }

    val devices = (devicesState as? StreamState.Success)?.data.orEmpty()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("add_smart_device_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Device")
                }
                OutlinedButton(
                    onClick = {
                        viewModel.triggerQuickDeviceAction { viewModel.deviceControl.openSmartHomeApp() }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Filled.Home, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Home App")
                }
            }
        }

        if (devices.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Add lights, smart plugs, thermostats, or TVs here. Link an optional HTTPS webhook (Home Assistant / IFTTT / Matter bridge) to trigger real hardware directly by voice.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            items(devices, key = { it.id }) { dev ->
                SmartDeviceCard(
                    device = dev,
                    onToggle = { viewModel.toggleSmartDevice(dev) },
                    onValueChange = { viewModel.updateSmartDeviceValue(dev, it) },
                    onDelete = { viewModel.deleteSmartDevice(dev.id) }
                )
            }
        }
    }
}

@Composable
private fun SmartDeviceCard(
    device: SmartDevice,
    onToggle: () -> Unit,
    onValueChange: (Long) -> Unit,
    onDelete: () -> Unit
) {
    val isOn = device.powerState == "on"
    val icon = when (device.deviceType) {
        "light" -> Icons.Filled.Lightbulb
        "plug" -> Icons.Filled.Power
        "thermostat" -> Icons.Filled.Thermostat
        "tv" -> Icons.Filled.Tv
        else -> Icons.Filled.DevicesOther
    }
    var sliderVal by remember(device.id, device.targetValue) {
        mutableStateOf(device.targetValue.toFloat())
    }

    Surface(
        color = if (isOn) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${device.room} • ${if (device.webhookEndpoint.isNotBlank()) "Webhook Linked" else "Cloud Synced"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = isOn, onCheckedChange = { onToggle() })
                IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete device")
                }
            }

            if (device.deviceType == "light" || device.deviceType == "thermostat") {
                val unit = if (device.deviceType == "thermostat") "°C" else "%"
                val range = if (device.deviceType == "thermostat") 16f..32f else 0f..100f
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${sliderVal.toInt()}$unit",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(44.dp)
                    )
                    Slider(
                        value = sliderVal.coerceIn(range.start, range.endInclusive),
                        onValueChange = { sliderVal = it },
                        onValueChangeFinished = { onValueChange(sliderVal.toLong()) },
                        valueRange = range,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
