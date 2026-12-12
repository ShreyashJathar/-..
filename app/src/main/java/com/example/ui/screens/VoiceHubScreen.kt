package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ConversationMessage
import com.example.ui.components.AetherOrb
import com.example.ui.components.OrbVisualState
import com.example.ui.components.SoundWaveStrip
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.EmeraldPulse
import com.example.ui.viewmodel.AetherViewModel
import com.example.ui.viewmodel.StreamState
import com.example.voice.ListeningPhase

@Composable
fun VoiceHubScreen(
    viewModel: AetherViewModel
) {
    val context = LocalContext.current
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val speechState by viewModel.speechState.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val isProcessing by viewModel.isProcessing.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val activeTimer by viewModel.activeTimer.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val flashlightOn by viewModel.flashlightOn.collectAsStateWithLifecycle()
    val backgroundWakeStatus by viewModel.backgroundWakeStatus.collectAsStateWithLifecycle()
    val lockScreenEnabled by viewModel.lockScreenEnabled.collectAsStateWithLifecycle()

    var textInput by remember { mutableStateOf("") }
    var showLangMenu by remember { mutableStateOf(false) }
    var showWakeCommandsDialog by remember { mutableStateOf(false) }
    var newWakePhraseInput by remember { mutableStateOf("") }
    var wakeGreetingDraft by remember(profile.wakeGreeting) { mutableStateOf(profile.wakeGreeting) }
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        }
        pendingMicAction = null
    }

    val bgPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            viewModel.setBackgroundWakeServiceEnabled(true)
        }
    }

    fun requestMicAndRun(action: () -> Unit) {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            action()
        } else {
            pendingMicAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun toggleBackgroundWakeMode(enable: Boolean) {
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

    val orbVisualState = when {
        speechState.phase == ListeningPhase.LISTENING -> OrbVisualState.LISTENING
        isProcessing -> OrbVisualState.PROCESSING
        isSpeaking -> OrbVisualState.SPEAKING
        speechState.phase == ListeningPhase.WAKE_STANDBY || backgroundWakeStatus.isRunning -> OrbVisualState.WAKE_STANDBY
        else -> OrbVisualState.IDLE
    }

    val messages = (messagesState as? StreamState.Success)?.data.orEmpty()
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    // Explicit Confirmation Dialog for sensitive actions (Call, SMS, WhatsApp, Email)
    pendingConfirmation?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingAction() },
            title = { Text(pending.title, style = MaterialTheme.typography.titleLarge) },
            text = { Text(pending.description, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmPendingAction() },
                    modifier = Modifier.testTag("confirm_sensitive_action_button")
                ) {
                    Text("Confirm & Open")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.cancelPendingAction() },
                    modifier = Modifier.testTag("cancel_sensitive_action_button")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showWakeCommandsDialog) {
        val activeWakePhrases = viewModel.effectiveWakePhrases(profile)
        val wakeActive = speechState.phase == ListeningPhase.WAKE_STANDBY
        WakeUpCommandsDialog(
            assistantName = profile.assistantName,
            wakeActive = wakeActive,
            backgroundWakeRunning = backgroundWakeStatus.isRunning,
            lockScreenEnabled = lockScreenEnabled,
            wakePhrases = activeWakePhrases,
            wakeUpAction = profile.wakeUpAction,
            wakeGreeting = wakeGreetingDraft,
            newPhraseInput = newWakePhraseInput,
            onNewPhraseChange = { newWakePhraseInput = it },
            onAddPhrase = {
                viewModel.addWakePhrase(newWakePhraseInput)
                newWakePhraseInput = ""
            },
            onRemovePhrase = { viewModel.removeWakePhrase(it) },
            onToggleStandby = { requestMicAndRun { viewModel.toggleWakeStandby() } },
            onToggleBackgroundWake = { toggleBackgroundWakeMode(it) },
            onToggleLockScreen = { viewModel.setLockScreenAccessEnabled(it) },
            onOpenDefaultAssistant = {
                viewModel.triggerQuickDeviceAction { viewModel.deviceControl.openDefaultAssistantSettings() }
            },
            onOpenBatterySettings = {
                viewModel.triggerQuickDeviceAction { viewModel.deviceControl.openBatteryOptimizationSettings() }
            },
            onSelectAction = { action -> viewModel.updateWakeUpSettings(wakeGreetingDraft, action) },
            onGreetingChange = { wakeGreetingDraft = it },
            onSaveGreeting = { viewModel.updateWakeUpSettings(wakeGreetingDraft, profile.wakeUpAction) },
            onTestWakeUp = {
                showWakeCommandsDialog = false
                viewModel.triggerWakeUpNow()
            },
            onSetWakeAlarm = {
                showWakeCommandsDialog = false
                viewModel.submitUserInput("Wake me up at 7 AM", speakReply = true)
            },
            onDismiss = { showWakeCommandsDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            // --- TOP TELEMETRY & STATUS HEADER ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = profile.assistantName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusDotPill(
                            text = if (isOnline) "ONLINE" else "OFFLINE",
                            dotColor = if (isOnline) EmeraldPulse else AmberGlow
                        )
                        StatusDotPill(
                            text = "${telemetry.batteryPercent}%",
                            dotColor = MaterialTheme.colorScheme.primary
                        )
                        if (backgroundWakeStatus.isRunning) {
                            StatusDotPill(
                                text = "LOCK SCREEN",
                                dotColor = EmeraldPulse
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Language selector
                    Box {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .testTag("language_selector_chip")
                                .clickable { showLangMenu = true }
                        ) {
                            Text(
                                text = when (profile.preferredLanguage) {
                                    "hi" -> "हिन्दी"
                                    "mr" -> "मराठी"
                                    "en" -> "EN"
                                    else -> "AUTO"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showLangMenu,
                            onDismissRequest = { showLangMenu = false }
                        ) {
                            listOf(
                                "auto" to "Auto Detect (EN / HI / MR)",
                                "en" to "English",
                                "hi" to "हिन्दी (Hindi)",
                                "mr" to "मराठी (Marathi)"
                            ).forEach { (code, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        showLangMenu = false
                                        viewModel.setPreferredLanguage(code)
                                    }
                                )
                            }
                        }
                    }

                    // Transparent Wake-Word / Always-Ready Button
                    val wakeActive = speechState.phase == ListeningPhase.WAKE_STANDBY || backgroundWakeStatus.isRunning
                    Surface(
                        color = if (wakeActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (wakeActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("wake_standby_toggle")
                            .clickable { showWakeCommandsDialog = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Hearing,
                                contentDescription = if (wakeActive) {
                                    "Wake phrase listening active"
                                } else {
                                    "Enable wake phrase listening"
                                },
                                tint = if (wakeActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }

            // --- ACTIVE IN-APP COUNTDOWN TIMER PILL ---
            AnimatedVisibility(visible = activeTimer != null) {
                activeTimer?.let { timer ->
                    val mins = timer.remainingSeconds / 60
                    val secs = timer.remainingSeconds % 60
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Timer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${timer.label}  •  %02d:%02d".format(mins, secs),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            IconButton(
                                onClick = { viewModel.cancelInAppTimer() },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Cancel timer",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // --- ERROR / STATUS BANNERS ---
            val activeError = errorBanner ?: speechState.errorMessage
            AnimatedVisibility(visible = activeError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.dismissBanners() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = statusBanner != null && activeError == null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.dismissBanners() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss notice",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            // --- ANIMATED ASSISTANT ORB STAGE ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AetherOrb(
                    orbState = orbVisualState,
                    rmsLevel = speechState.rmsLevel,
                    orbSize = if (messages.isEmpty()) 172.dp else 132.dp,
                    onClick = {
                        when (orbVisualState) {
                            OrbVisualState.LISTENING,
                            OrbVisualState.SPEAKING,
                            OrbVisualState.PROCESSING -> viewModel.stopVoiceAndSpeech()
                            else -> requestMicAndRun { viewModel.startVoiceListening() }
                        }
                    }
                )

                SoundWaveStrip(
                    active = orbVisualState == OrbVisualState.LISTENING || orbVisualState == OrbVisualState.SPEAKING,
                    rmsLevel = speechState.rmsLevel,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(22.dp)
                )

                val wakePreview = viewModel.effectiveWakePhrases(profile).take(2).joinToString("\", \"")
                val statusText = when {
                    speechState.phase == ListeningPhase.LISTENING ->
                        speechState.partialTranscript.ifBlank { "Listening… speak naturally" }
                    backgroundWakeStatus.isRunning ->
                        "Always Ready (Lock Screen) • Say \"$wakePreview\""
                    speechState.phase == ListeningPhase.WAKE_STANDBY ->
                        "Mic active • Say \"$wakePreview\""
                    isProcessing ->
                        if (isOnline) "Thinking with Gemini AI…" else "Running offline command…"
                    isSpeaking -> "Speaking • Tap orb to interrupt"
                    !isOnline -> "Offline Mode • Device controls & timers ready"
                    else -> "Tap the orb or enable Always-Ready Wake-Up"
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (orbVisualState == OrbVisualState.LISTENING || orbVisualState == OrbVisualState.WAKE_STANDBY) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showWakeCommandsDialog = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // --- QUICK ACTION CHIPS ---
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    val isWakeHighlighted = speechState.phase == ListeningPhase.WAKE_STANDBY || backgroundWakeStatus.isRunning
                    QuickActionPill(
                        icon = Icons.Filled.Hearing,
                        label = if (backgroundWakeStatus.isRunning) "Always Ready" else if (speechState.phase == ListeningPhase.WAKE_STANDBY) "Wake ON" else "Wake-Up",
                        highlighted = isWakeHighlighted,
                        testTag = "quick_wake_commands",
                        onClick = { showWakeCommandsDialog = true }
                    )
                }
                item {
                    QuickActionPill(
                        icon = if (flashlightOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                        label = if (flashlightOn) "Torch ON" else "Flashlight",
                        highlighted = flashlightOn,
                        testTag = "quick_flashlight",
                        onClick = {
                            viewModel.triggerQuickDeviceAction {
                                viewModel.deviceControl.setFlashlight(!flashlightOn)
                            }
                        }
                    )
                }
                item {
                    QuickActionPill(
                        icon = Icons.Filled.WbSunny,
                        label = "Weather",
                        testTag = "quick_weather",
                        onClick = { viewModel.fetchWeatherNow() }
                    )
                }
                item {
                    QuickActionPill(
                        icon = Icons.Filled.Alarm,
                        label = "7 AM Alarm",
                        testTag = "quick_alarm",
                        onClick = { viewModel.submitUserInput("Set an alarm for 7 AM", speakReply = true) }
                    )
                }
                item {
                    QuickActionPill(
                        icon = Icons.Filled.MenuBook,
                        label = "Study Mode",
                        testTag = "quick_study_mode",
                        onClick = { viewModel.submitUserInput("Start Study Mode", speakReply = true) }
                    )
                }
                item {
                    QuickActionPill(
                        icon = Icons.Filled.BatteryChargingFull,
                        label = "Battery",
                        testTag = "quick_battery",
                        onClick = { viewModel.submitUserInput("Check battery status", speakReply = true) }
                    )
                }
            }

            // --- CONVERSATION HISTORY ---
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                if (messages.isEmpty()) {
                    EmptyConversationSuggestions(
                        assistantName = profile.assistantName,
                        isOnline = isOnline,
                        onSuggestionClick = { viewModel.submitUserInput(it, speakReply = true) }
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(messages, key = { it.id.ifBlank { "${it.role}_${it.text.hashCode()}" } }) { msg ->
                            ConversationBubble(
                                message = msg,
                                onSpeak = { viewModel.speakText(msg.text, msg.language) },
                                onShare = {
                                    viewModel.triggerQuickDeviceAction {
                                        viewModel.deviceControl.shareText(msg.text)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // --- BOTTOM TEXT & VOICE COMPOSER ---
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        placeholder = {
                            Text(
                                text = "Ask ${profile.assistantName} (EN / हिन्दी / मराठी)…",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (textInput.isNotBlank()) {
                                    val query = textInput
                                    textInput = ""
                                    viewModel.submitUserInput(query, speakReply = true)
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("assistant_text_input")
                    )

                    if (textInput.isNotBlank()) {
                        IconButton(
                            onClick = {
                                val query = textInput
                                textInput = ""
                                viewModel.submitUserInput(query, speakReply = true)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .testTag("send_message_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send command",
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (orbVisualState == OrbVisualState.LISTENING || orbVisualState == OrbVisualState.SPEAKING) {
                                    viewModel.stopVoiceAndSpeech()
                                } else {
                                    requestMicAndRun { viewModel.startVoiceListening() }
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (orbVisualState == OrbVisualState.LISTENING) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    }
                                )
                                .testTag("mic_composer_button")
                        ) {
                            Icon(
                                imageVector = if (orbVisualState == OrbVisualState.LISTENING || orbVisualState == OrbVisualState.SPEAKING) {
                                    Icons.Filled.Stop
                                } else {
                                    Icons.Filled.Mic
                                },
                                contentDescription = "Voice input",
                                tint = if (orbVisualState == OrbVisualState.LISTENING) {
                                    MaterialTheme.colorScheme.onError
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusDotPill(text: String, dotColor: Color) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    testTag: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .testTag(testTag)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ConversationBubble(
    message: ConversationMessage,
    onSpeak: () -> Unit,
    onShare: () -> Unit
) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 20.dp
            ),
            border = BorderStroke(
                1.dp,
                if (isUser) {
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outline
                }
            ),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                if (!isUser && (message.actionSummary.isNotBlank() || message.mode != "online")) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        if (message.mode == "offline") {
                            MetaTag("OFFLINE", AmberGlow)
                        } else if (message.mode == "vision") {
                            MetaTag("VISION", MaterialTheme.colorScheme.tertiary)
                        } else if (message.mode == "routine") {
                            MetaTag("ROUTINE", EmeraldPulse)
                        }
                        if (message.actionSummary.isNotBlank()) {
                            MetaTag(message.actionSummary, MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!isUser) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onSpeak,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VolumeUp,
                                contentDescription = "Read response aloud",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Share response",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaTag(label: String, tint: Color) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun EmptyConversationSuggestions(
    assistantName: String,
    isOnline: Boolean,
    onSuggestionClick: (String) -> Unit
) {
    val suggestions = if (isOnline) {
        listOf(
            "Wake up $assistantName",
            "Wake me up at 7 AM",
            "What's the weather today?",
            "मराठीमध्ये आजचे हवामान सांगा",
            "हिंदी में एक अध्ययन योजना बनाओ"
        )
    } else {
        listOf(
            "Wake me up at 7 AM",
            "Check battery status",
            "Turn on flashlight",
            "Set a timer for 5 minutes"
        )
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                Icon(
                    imageVector = if (isOnline) Icons.Filled.AutoAwesome else Icons.Filled.WifiOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isOnline) "Try asking $assistantName" else "Offline Commands Available",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(suggestions) { prompt ->
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSuggestionClick(prompt) }
            ) {
                Text(
                    text = "“$prompt”",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WakeUpCommandsDialog(
    assistantName: String,
    wakeActive: Boolean,
    backgroundWakeRunning: Boolean,
    lockScreenEnabled: Boolean,
    wakePhrases: List<String>,
    wakeUpAction: String,
    wakeGreeting: String,
    newPhraseInput: String,
    onNewPhraseChange: (String) -> Unit,
    onAddPhrase: () -> Unit,
    onRemovePhrase: (String) -> Unit,
    onToggleStandby: () -> Unit,
    onToggleBackgroundWake: (Boolean) -> Unit,
    onToggleLockScreen: (Boolean) -> Unit,
    onOpenDefaultAssistant: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSelectAction: (String) -> Unit,
    onGreetingChange: (String) -> Unit,
    onSaveGreeting: () -> Unit,
    onTestWakeUp: () -> Unit,
    onSetWakeAlarm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Hearing,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text("Wake-Up & Lock Screen", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    Surface(
                        color = if (backgroundWakeRunning) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (backgroundWakeRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Background & Lock-Screen Mode", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = if (backgroundWakeRunning) {
                                            "Active! $assistantName listens & replies even when app is closed or screen is locked."
                                        } else {
                                            "Run foreground service so $assistantName works on the lock screen."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = backgroundWakeRunning,
                                    onCheckedChange = onToggleBackgroundWake,
                                    modifier = Modifier.testTag("wake_dialog_background_switch")
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Show Over Lock Screen", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = "Open $assistantName directly over lock screen via notification or Quick Tile.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = lockScreenEnabled,
                                    onCheckedChange = onToggleLockScreen,
                                    modifier = Modifier.testTag("wake_dialog_lock_screen_switch")
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = onOpenDefaultAssistant,
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text("Default Assistant", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = onOpenBatterySettings,
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text("Battery Unrestricted", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("In-App Wake Listening", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (wakeActive) "Listening while app is open" else "Listen only while $assistantName is open",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = wakeActive,
                                onCheckedChange = { onToggleStandby() },
                                modifier = Modifier.testTag("wake_dialog_standby_switch")
                            )
                        }
                    }
                }

                item {
                    Text("Active Wake-Up Phrases (${wakePhrases.size}/10)", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        wakePhrases.forEach { phrase ->
                            InputChip(
                                selected = true,
                                onClick = { if (wakePhrases.size > 1) onRemovePhrase(phrase) },
                                label = { Text(phrase) },
                                trailingIcon = if (wakePhrases.size > 1) {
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
                }

                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = newPhraseInput,
                            onValueChange = onNewPhraseChange,
                            label = { Text("Add wake phrase") },
                            placeholder = { Text("e.g., Yo $assistantName") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_wake_phrase_input")
                        )
                        IconButton(
                            onClick = onAddPhrase,
                            enabled = newPhraseInput.isNotBlank() && wakePhrases.size < 10,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("add_wake_phrase_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add wake phrase")
                        }
                    }
                }

                item {
                    Text("When $assistantName Wakes Up", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(
                            listOf(
                                "listen" to "Listen Immediately",
                                "morning_briefing" to "Morning Briefing",
                                "good_morning_routine" to "Good Morning Routine"
                            )
                        ) { (key, label) ->
                            FilterChip(
                                selected = wakeUpAction == key,
                                onClick = { onSelectAction(key) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("wake_action_$key")
                            )
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = wakeGreeting,
                        onValueChange = onGreetingChange,
                        label = { Text("Wake-Up Greeting") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wake_greeting_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onSaveGreeting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save Greeting")
                        }
                        OutlinedButton(
                            onClick = onSetWakeAlarm,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Alarm, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("7 AM Alarm")
                        }
                    }
                }

                item {
                    Button(
                        onClick = onTestWakeUp,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("test_wake_up_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Trigger Wake-Up Now")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}
