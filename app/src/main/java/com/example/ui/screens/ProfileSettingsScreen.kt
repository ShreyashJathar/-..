package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.auth.signOutUser
import com.example.ui.viewmodel.AetherViewModel
import com.example.ui.viewmodel.StreamState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsScreen(
    viewModel: AetherViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val currentUser = Firebase.auth.currentUser

    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val commandsState by viewModel.commandsState.collectAsStateWithLifecycle()
    val backgroundWakeStatus by viewModel.backgroundWakeStatus.collectAsStateWithLifecycle()
    val lockScreenEnabled by viewModel.lockScreenEnabled.collectAsStateWithLifecycle()

    val bgPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            viewModel.setBackgroundWakeServiceEnabled(true)
        }
    }

    fun toggleBackgroundWake(enable: Boolean) {
        if (!enable) {
            viewModel.setBackgroundWakeServiceEnabled(false)
            return
        }
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            viewModel.setBackgroundWakeServiceEnabled(true)
        } else {
            bgPermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    var assistantName by remember(profile.assistantName) { mutableStateOf(profile.assistantName) }
    var wakePhrase by remember(profile.wakePhrase) { mutableStateOf(profile.wakePhrase) }
    var wakeGreeting by remember(profile.wakeGreeting) { mutableStateOf(profile.wakeGreeting) }
    var newWakePhrase by remember { mutableStateOf("") }
    var homeCity by remember(profile.homeCity) { mutableStateOf(profile.homeCity) }
    var voiceSpeed by remember(profile.voiceSpeed) { mutableStateOf(profile.voiceSpeed.toFloat()) }
    var voicePitch by remember(profile.voicePitch) { mutableStateOf(profile.voicePitch.toFloat()) }

    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var memoryCategory by remember { mutableStateOf("preference") }
    var memoryText by remember { mutableStateOf("") }

    var showAddCommandDialog by remember { mutableStateOf(false) }
    var cmdTrigger by remember { mutableStateOf("") }
    var cmdType by remember { mutableStateOf("open_app") }
    var cmdTarget by remember { mutableStateOf("") }

    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    if (showAddMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddMemoryDialog = false },
            title = { Text("Add Personal Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("preference", "profile", "routine", "note")) { cat ->
                            FilterChip(
                                selected = memoryCategory == cat,
                                onClick = { memoryCategory = cat },
                                label = { Text(cat.uppercase()) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = memoryText,
                        onValueChange = { memoryText = it },
                        label = { Text("What should ${profile.assistantName} remember?") },
                        placeholder = { Text("e.g., I am preparing for engineering exams in Marathi and English.") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("memory_fact_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = memoryText.isNotBlank(),
                    onClick = {
                        viewModel.addMemory(memoryCategory, memoryText)
                        memoryText = ""
                        showAddMemoryDialog = false
                    },
                    modifier = Modifier.testTag("save_memory_button")
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddMemoryDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddCommandDialog) {
        AlertDialog(
            onDismissRequest = { showAddCommandDialog = false },
            title = { Text("New Custom Voice Command") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = cmdTrigger,
                        onValueChange = { cmdTrigger = it },
                        label = { Text("When I say…") },
                        placeholder = { Text("e.g., open coding videos") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("command_trigger_input")
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(
                            listOf(
                                "open_app" to "Open App",
                                "ai_prompt" to "AI Prompt",
                                "open_url" to "Open URL",
                                "device_action" to "Device Action"
                            )
                        ) { (key, label) ->
                            FilterChip(
                                selected = cmdType == key,
                                onClick = { cmdType = key },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = cmdTarget,
                        onValueChange = { cmdTarget = it },
                        label = { Text("Target (App name, prompt, URL, or action)") },
                        placeholder = { Text("e.g., YouTube") },
                        modifier = Modifier.fillMaxWidth().testTag("command_target_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = cmdTrigger.isNotBlank() && cmdTarget.isNotBlank(),
                    onClick = {
                        viewModel.addCustomCommand(cmdTrigger, cmdType, cmdTarget)
                        cmdTrigger = ""
                        cmdTarget = ""
                        showAddCommandDialog = false
                    },
                    modifier = Modifier.testTag("save_command_button")
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddCommandDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            title = { Text("Delete All Personal Data?") },
            text = {
                Text("This permanently erases your conversation history, personal memories, custom commands, reminders, routines, and smart devices from your private cloud storage.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        viewModel.deleteAllPersonalData()
                        showDeleteAllConfirm = false
                    },
                    modifier = Modifier.testTag("confirm_delete_all_data")
                ) { Text("Delete Everything") }
            },
            dismissButton = { TextButton(onClick = { showDeleteAllConfirm = false }) { Text("Cancel") } }
        )
    }

    val memories = (memoriesState as? StreamState.Success)?.data.orEmpty()
    val commands = (commandsState as? StreamState.Success)?.data.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            // Account Card
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (currentUser?.photoUrl != null) {
                            AsyncImage(
                                model = currentUser.photoUrl,
                                contentDescription = "User profile avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(52.dp).clip(CircleShape)
                            )
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentUser?.displayName ?: "Authenticated User",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = currentUser?.email ?: "Private Google Session",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.stopVoiceAndSpeech()
                                signOutUser(credentialManager, scope)
                            },
                            modifier = Modifier.size(48.dp).testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sign out",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Assistant Identity & Theme
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Identity & Appearance", style = MaterialTheme.typography.titleLarge)
                        OutlinedTextField(
                            value = assistantName,
                            onValueChange = { assistantName = it },
                            label = { Text("Assistant Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("assistant_name_input")
                        )
                        OutlinedTextField(
                            value = wakePhrase,
                            onValueChange = { wakePhrase = it },
                            label = { Text("Custom Wake Phrase") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("wake_phrase_input")
                        )
                        OutlinedTextField(
                            value = homeCity,
                            onValueChange = { homeCity = it },
                            label = { Text("Home City (Live Weather)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Theme", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("dark" to "Obsidian Dark", "light" to "Daylight", "system" to "System").forEach { (key, label) ->
                                FilterChip(
                                    selected = profile.darkThemeMode == key,
                                    onClick = {
                                        viewModel.saveProfile(
                                            profile.copy(
                                                assistantName = assistantName,
                                                wakePhrase = wakePhrase,
                                                homeCity = homeCity,
                                                darkThemeMode = key
                                            )
                                        )
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                viewModel.saveProfile(
                                    profile.copy(
                                        assistantName = assistantName,
                                        wakePhrase = wakePhrase,
                                        wakeGreeting = wakeGreeting,
                                        homeCity = homeCity,
                                        voiceSpeed = voiceSpeed.toDouble(),
                                        voicePitch = voicePitch.toDouble()
                                    )
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_profile_button")
                        ) {
                            Text("Save Assistant Preferences")
                        }
                    }
                }
            }

            // Wake-Up Commands Studio
            item {
                val activeWakePhrases = viewModel.effectiveWakePhrases(profile)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Hearing, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Wake-Up & Lock Screen", style = MaterialTheme.typography.titleLarge)
                        }
                        Text(
                            text = "Keep ${profile.assistantName} ready even when the app is closed or your phone is locked. Supports English, हिन्दी, and मराठी wake phrases.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = if (backgroundWakeStatus.isRunning) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Always-Ready Background Service", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = if (backgroundWakeStatus.isRunning) {
                                                backgroundWakeStatus.statusLine
                                            } else {
                                                "Listen & answer aloud even on the lock screen."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = backgroundWakeStatus.isRunning,
                                        onCheckedChange = { toggleBackgroundWake(it) },
                                        modifier = Modifier.testTag("profile_background_wake_switch")
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Show Over Lock Screen", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "Allow ${profile.assistantName} to wake the screen and open from lock-screen notification or Quick Tile.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = lockScreenEnabled,
                                        onCheckedChange = { viewModel.setLockScreenAccessEnabled(it) },
                                        modifier = Modifier.testTag("profile_lock_screen_switch")
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.triggerQuickDeviceAction {
                                                viewModel.deviceControl.openDefaultAssistantSettings()
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Default Assistant")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.triggerQuickDeviceAction {
                                                viewModel.deviceControl.openBatteryOptimizationSettings()
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Unrestricted Battery")
                                    }
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeWakePhrases.forEach { phrase ->
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        if (activeWakePhrases.size > 1) viewModel.removeWakePhrase(phrase)
                                    },
                                    label = { Text(phrase) },
                                    trailingIcon = if (activeWakePhrases.size > 1) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Remove $phrase",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else null
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = newWakePhrase,
                                onValueChange = { newWakePhrase = it },
                                label = { Text("Add wake-up phrase") },
                                placeholder = { Text("e.g., Good morning ${profile.assistantName}") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("profile_add_wake_phrase_input")
                            )
                            IconButton(
                                onClick = {
                                    viewModel.addWakePhrase(newWakePhrase)
                                    newWakePhrase = ""
                                },
                                enabled = newWakePhrase.isNotBlank() && activeWakePhrases.size < 10,
                                modifier = Modifier.size(48.dp).testTag("profile_add_wake_phrase_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add wake-up phrase")
                            }
                        }
                        Text("Wake-Up Action", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    "listen" to "Listen Immediately",
                                    "morning_briefing" to "Morning Briefing",
                                    "good_morning_routine" to "Good Morning Routine"
                                )
                            ) { (key, label) ->
                                FilterChip(
                                    selected = profile.wakeUpAction == key,
                                    onClick = { viewModel.updateWakeUpSettings(wakeGreeting, key) },
                                    label = { Text(label) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = wakeGreeting,
                            onValueChange = { wakeGreeting = it },
                            label = { Text("Wake-Up Greeting") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("profile_wake_greeting_input")
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.updateWakeUpSettings(wakeGreeting, profile.wakeUpAction) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("Save Greeting")
                            }
                            Button(
                                onClick = { viewModel.triggerWakeUpNow() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Test Wake-Up")
                            }
                        }
                    }
                }
            }

            // Voice & Multilingual Studio
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Voice & Language Studio", style = MaterialTheme.typography.titleLarge)
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    "auto" to "Auto Detect",
                                    "en" to "English",
                                    "hi" to "हिन्दी",
                                    "mr" to "मराठी"
                                )
                            ) { (code, label) ->
                                FilterChip(
                                    selected = profile.preferredLanguage == code,
                                    onClick = { viewModel.setPreferredLanguage(code) },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Continuous Conversation Mode", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Automatically listen again after ${profile.assistantName} finishes speaking.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = profile.continuousMode,
                                onCheckedChange = { enabled ->
                                    viewModel.saveProfile(profile.copy(continuousMode = enabled))
                                }
                            )
                        }

                        Text(
                            text = String.format(Locale.US, "Voice Speed: %.2fx", voiceSpeed),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = voiceSpeed,
                            onValueChange = { voiceSpeed = it },
                            onValueChangeFinished = {
                                viewModel.saveProfile(profile.copy(voiceSpeed = voiceSpeed.toDouble()))
                            },
                            valueRange = 0.6f..1.8f
                        )

                        Text(
                            text = String.format(Locale.US, "Voice Pitch: %.2fx", voicePitch),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = voicePitch,
                            onValueChange = { voicePitch = it },
                            onValueChangeFinished = {
                                viewModel.saveProfile(profile.copy(voicePitch = voicePitch.toDouble()))
                            },
                            valueRange = 0.7f..1.5f
                        )

                        if (availableVoices.isNotEmpty()) {
                            Text("Device TTS Voices", style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(availableVoices.take(8)) { voice ->
                                    FilterChip(
                                        selected = profile.preferredVoiceName == voice.name,
                                        onClick = {
                                            viewModel.saveProfile(profile.copy(preferredVoiceName = voice.name))
                                        },
                                        label = { Text(voice.localeTag) }
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val sample = when (profile.preferredLanguage) {
                                    "mr" -> "नमस्कार! मी ${profile.assistantName} आहे. मी तुमची मदत करण्यासाठी तयार आहे."
                                    "hi" -> "नमस्ते! मैं ${profile.assistantName} हूँ। मैं आपकी सहायता के लिए तैयार हूँ।"
                                    else -> "Hello! I am ${profile.assistantName}, your personal AI voice assistant."
                                }
                                viewModel.speakText(sample, profile.preferredLanguage)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("test_voice_button")
                        ) {
                            Text("Preview Voice")
                        }
                    }
                }
            }

            // Personal Memories (Review & Delete)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Personal Memory (${memories.size})", style = MaterialTheme.typography.titleLarge)
                            }
                            IconButton(
                                onClick = { showAddMemoryDialog = true },
                                modifier = Modifier.size(44.dp).testTag("add_memory_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add memory")
                            }
                        }
                        if (memories.isEmpty()) {
                            Text(
                                text = "No saved memories yet. Say “Remember that I prefer concise Python examples” or tap + to add one.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            memories.forEach { mem ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                mem.category.uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(mem.fact, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteMemory(mem.id) },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete memory")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Custom Voice Commands
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(8.dp))
                                Text("Custom Commands (${commands.size})", style = MaterialTheme.typography.titleLarge)
                            }
                            IconButton(
                                onClick = { showAddCommandDialog = true },
                                modifier = Modifier.size(44.dp).testTag("add_command_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add custom command")
                            }
                        }
                        if (commands.isEmpty()) {
                            Text(
                                text = "Create voice shortcuts that launch an app, run a device action, open a URL, or send a custom AI prompt.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            commands.forEach { cmd ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("“${cmd.triggerPhrase}”", style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                "${cmd.actionType} → ${cmd.actionTarget}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteCustomCommand(cmd.id) },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete custom command")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Security, Privacy & Data Deletion Controls
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Security & Data Controls", style = MaterialTheme.typography.titleLarge)
                        }
                        Text(
                            text = "All AI calls are attested via Firebase App Check with zero client API keys. Microphone and camera are activated only with visible indicators and your explicit permission.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                viewModel.triggerQuickDeviceAction { viewModel.deviceControl.openAppSettings() }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Manage Android Permissions")
                        }
                        OutlinedButton(
                            onClick = { viewModel.clearConversationHistory() },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("clear_history_button")
                        ) {
                            Text("Clear Conversation History")
                        }
                        Button(
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            onClick = { showDeleteAllConfirm = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_all_data_button")
                        ) {
                            Icon(Icons.Filled.DeleteForever, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Delete All Stored Personal Data")
                        }
                    }
                }
            }
        }
    }
}
