package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AetherAiEngine
import com.example.ai.AssistantTurnResult
import com.example.core.network.NetworkMonitor
import com.example.data.local.LocalPreferencesStore
import com.example.data.model.AutomationRoutine
import com.example.data.model.ConversationMessage
import com.example.data.model.CustomCommand
import com.example.data.model.DEFAULT_WAKE_PHRASES
import com.example.data.model.MemoryFact
import com.example.data.model.SmartDevice
import com.example.data.model.SmartReminder
import com.example.data.model.UserProfile
import com.example.data.repository.AetherRepository
import com.example.data.weather.LiveWeatherReport
import com.example.data.weather.WeatherAndWebhookService
import com.example.device.DeviceActionResult
import com.example.device.DeviceControlModule
import com.example.device.DeviceTelemetry
import com.example.device.InstalledAppInfo
import com.example.offline.OfflineCommandEngine
import com.example.service.BackgroundWakeStatus
import com.example.service.SamBackgroundWakeService
import com.example.service.SamBackgroundWakeState
import com.example.voice.ListeningPhase
import com.example.voice.SpeechRecognitionManager
import com.example.voice.SpeechRecognitionState
import com.example.voice.TextToSpeechManager
import com.example.voice.TtsVoiceOption
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "AetherViewModel"

sealed interface StreamState<out T> {
    data object Loading : StreamState<Nothing>
    data class Success<T>(val data: T) : StreamState<T>
    data class Error(val message: String) : StreamState<Nothing>
}

data class PendingConfirmation(
    val actionType: String,
    val title: String,
    val description: String,
    val target: String,
    val payload: String
)

data class ActiveCountdownTimer(
    val label: String,
    val remainingSeconds: Int,
    val totalSeconds: Int
)

data class VisionUiState(
    val selectedMode: String = "general", // general, document, screenshot, qr
    val isAnalyzing: Boolean = false,
    val streamedResult: String = "",
    val errorMessage: String? = null
)

class AetherViewModel(
    appContext: Context,
    private val repository: AetherRepository,
    val currentUserId: String
) : ViewModel() {

    private val appCtx = appContext.applicationContext
    private val localPrefs = LocalPreferencesStore(appCtx)
    private val networkMonitor = NetworkMonitor(appCtx)
    private val aiEngine = AetherAiEngine()
    private val offlineEngine = OfflineCommandEngine()
    private val weatherService = WeatherAndWebhookService()
    val deviceControl = DeviceControlModule(appCtx)
    private val speechManager = SpeechRecognitionManager(appCtx)
    private val ttsManager = TextToSpeechManager(appCtx)

    // --- LIVE SYSTEM & VOICE STATE ---
    val isOnline: StateFlow<Boolean> = networkMonitor.observeOnlineState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), networkMonitor.isCurrentlyOnline())

    val backgroundWakeStatus: StateFlow<BackgroundWakeStatus> = SamBackgroundWakeState.status
    val lockScreenEnabled: StateFlow<Boolean> = localPrefs.observeLockScreenEnabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val speechState: StateFlow<SpeechRecognitionState> = speechManager.state
    val isSpeaking: StateFlow<Boolean> = ttsManager.isSpeaking
    val availableVoices: StateFlow<List<TtsVoiceOption>> = ttsManager.availableVoices
    val flashlightOn: StateFlow<Boolean> = deviceControl.flashlightOn

    private var resumeBgWakeAfterForegroundMic = false

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _activeTimer = MutableStateFlow<ActiveCountdownTimer?>(null)
    val activeTimer: StateFlow<ActiveCountdownTimer?> = _activeTimer.asStateFlow()

    private val _telemetry = MutableStateFlow(deviceControl.getTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _latestWeather = MutableStateFlow<LiveWeatherReport?>(null)
    val latestWeather: StateFlow<LiveWeatherReport?> = _latestWeather.asStateFlow()

    private val _visionState = MutableStateFlow(VisionUiState())
    val visionState: StateFlow<VisionUiState> = _visionState.asStateFlow()

    private val _isBuildingRoutine = MutableStateFlow(false)
    val isBuildingRoutine: StateFlow<Boolean> = _isBuildingRoutine.asStateFlow()

    // --- FIRESTORE REALTIME STREAMS WITH TWO-TIER CANCELLATION UNWRAPPING ---
    private val _profile = MutableStateFlow(UserProfile(userId = currentUserId))
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    val messagesState: StateFlow<StreamState<List<ConversationMessage>>> =
        repository.observeMessages(currentUserId)
            .toStreamState("messages")

    val routinesState: StateFlow<StreamState<List<AutomationRoutine>>> =
        repository.observeRoutines(currentUserId)
            .toStreamState("routines")

    val remindersState: StateFlow<StreamState<List<SmartReminder>>> =
        repository.observeReminders(currentUserId)
            .toStreamState("reminders")

    val commandsState: StateFlow<StreamState<List<CustomCommand>>> =
        repository.observeCustomCommands(currentUserId)
            .toStreamState("commands")

    val memoriesState: StateFlow<StreamState<List<MemoryFact>>> =
        repository.observeMemories(currentUserId)
            .toStreamState("memories")

    val smartDevicesState: StateFlow<StreamState<List<SmartDevice>>> =
        repository.observeSmartDevices(currentUserId)
            .toStreamState("smart_devices")

    private var timerJob: Job? = null
    private var activeTurnJob: Job? = null

    init {
        // Hydrate cached preferences immediately for offline readiness
        viewModelScope.launch {
            localPrefs.observeCachedProfile().collect { cached ->
                if (_profile.value.createdAt == null) {
                    _profile.value = cached.copy(userId = currentUserId)
                }
            }
        }

        // Observe live Firestore profile and mirror to DataStore
        viewModelScope.launch {
            repository.observeProfile(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Profile stream error", firestoreError ?: error)
                }
                .collect { remote ->
                    if (remote != null) {
                        _profile.value = remote
                        localPrefs.cacheProfile(remote)
                    }
                }
        }

        // Bootstrap default profile & routines on first login
        viewModelScope.launch {
            repository.ensureInitialProfileAndRoutines(currentUserId).onFailure { e ->
                Log.w(TAG, "Initial profile bootstrap warning: ${e.message}")
            }
        }

        refreshDeviceInfo()
    }

    private fun <T> kotlinx.coroutines.flow.Flow<T>.toStreamState(label: String): StateFlow<StreamState<T>> {
        return kotlinx.coroutines.flow.flow {
            collect { emit(StreamState.Success(it) as StreamState<T>) }
        }.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing $label", root)
            emit(StreamState.Error(root.message ?: "Failed to load $label"))
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = StreamState.Loading
        )
    }

    fun refreshDeviceInfo() {
        _telemetry.value = deviceControl.getTelemetry()
        viewModelScope.launch {
            _installedApps.value = deviceControl.getInstalledApps()
        }
    }

    fun dismissBanners() {
        _statusBanner.value = null
        _errorBanner.value = null
        speechManager.clearError()
    }

    // --- VOICE INTERACTION CONTROLS ---

    fun startVoiceListening() {
        ttsManager.stop()
        if (SamBackgroundWakeState.status.value.isRunning) {
            resumeBgWakeAfterForegroundMic = true
            SamBackgroundWakeService.stopService(appCtx)
        }
        val lang = _profile.value.preferredLanguage
        speechManager.startListening(
            languageCode = lang,
            preferOffline = !isOnline.value
        ) { transcript ->
            submitUserInput(transcript, speakReply = true)
            if (resumeBgWakeAfterForegroundMic) {
                resumeBgWakeAfterForegroundMic = false
                SamBackgroundWakeService.startService(appCtx)
            }
        }
    }

    fun setBackgroundWakeServiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                // Stop in-app speech session so microphone has exclusive foreground service ownership
                speechManager.stopListening()
                localPrefs.cacheProfile(_profile.value)
                localPrefs.setBackgroundWakeEnabled(true)
                SamBackgroundWakeService.startService(appCtx).onSuccess {
                    _statusBanner.value = "Always-Ready Mode ON — Sam listens even when closed or on the lock screen."
                }.onFailure { err ->
                    localPrefs.setBackgroundWakeEnabled(false)
                    _errorBanner.value = err.localizedMessage
                        ?: "Unable to start background wake listening. Check microphone permission."
                }
            } else {
                resumeBgWakeAfterForegroundMic = false
                localPrefs.setBackgroundWakeEnabled(false)
                SamBackgroundWakeService.stopService(appCtx)
                _statusBanner.value = "Always-Ready background listening stopped."
            }
        }
    }

    fun setLockScreenAccessEnabled(enabled: Boolean) {
        viewModelScope.launch {
            localPrefs.setLockScreenEnabled(enabled)
            _statusBanner.value = if (enabled) {
                "Lock-Screen Access enabled — Sam can appear over the lock screen."
            } else {
                "Lock-Screen overlay disabled."
            }
        }
    }

    fun effectiveWakePhrases(prof: UserProfile = _profile.value): List<String> {
        val combined = buildList {
            if (prof.wakePhrase.isNotBlank()) add(prof.wakePhrase.trim())
            prof.wakePhrases.forEach { phrase ->
                val clean = phrase.trim()
                if (clean.isNotEmpty()) add(clean)
            }
        }.distinctBy { it.lowercase() }
        return combined.ifEmpty { DEFAULT_WAKE_PHRASES }
    }

    fun toggleWakeStandby() {
        if (speechState.value.phase == ListeningPhase.WAKE_STANDBY) {
            speechManager.stopListening()
            _statusBanner.value = "Wake-up listening paused."
        } else {
            ttsManager.stop()
            val prof = _profile.value
            val phrases = effectiveWakePhrases(prof)
            val preview = phrases.take(3).joinToString("\", \"")
            _statusBanner.value = "Listening for \"$preview\"…"
            speechManager.startWakeStandby(
                wakePhrases = phrases,
                languageCode = prof.preferredLanguage,
                preferOffline = !isOnline.value
            ) { matchedPhrase, remainder ->
                if (remainder.isNotBlank()) {
                    _statusBanner.value = "Wake-up triggered: \"$matchedPhrase\""
                    submitUserInput(remainder, speakReply = true)
                } else {
                    handleWakeUpTriggered(matchedPhrase)
                }
            }
        }
    }

    fun triggerWakeUpNow() {
        val primary = effectiveWakePhrases().firstOrNull() ?: "Hey Sam"
        handleWakeUpTriggered(primary)
    }

    private fun handleWakeUpTriggered(matchedPhrase: String) {
        val prof = _profile.value
        _statusBanner.value = "Woke up on \"$matchedPhrase\""
        when (prof.wakeUpAction) {
            "morning_briefing" -> executeMorningWakeUpBriefing(matchedPhrase)
            "good_morning_routine" -> {
                val routines = (routinesState.value as? StreamState.Success)?.data.orEmpty()
                val goodMorning = routines.firstOrNull {
                    it.name.contains("morning", ignoreCase = true) ||
                        it.triggerPhrase.contains("morning", ignoreCase = true)
                }
                if (goodMorning != null) {
                    runRoutine(goodMorning)
                } else {
                    executeMorningWakeUpBriefing(matchedPhrase)
                }
            }
            else -> {
                val greeting = prof.wakeGreeting.ifBlank { "Yes, I'm here! How can I help?" }
                speakText(greeting, prof.preferredLanguage) {
                    startVoiceListening()
                }
            }
        }
    }

    private fun executeMorningWakeUpBriefing(triggerPhrase: String) {
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val prof = _profile.value
                val now = SimpleDateFormat("EEEE, h:mm a", Locale.getDefault()).format(Date())
                val battery = deviceControl.getTelemetry()
                val reminders = (remindersState.value as? StreamState.Success)?.data.orEmpty()
                    .filter { !it.completed }

                val lines = mutableListOf(
                    prof.wakeGreeting.ifBlank { "Good morning! ${prof.assistantName} is awake and ready." },
                    "• Time: $now",
                    "• Battery: ${battery.batteryPercent}% (${if (battery.isCharging) "charging" else "unplugged"})"
                )
                if (isOnline.value) {
                    weatherService.fetchLiveWeather(prof.homeCity.ifBlank { "Pune" }).onSuccess { report ->
                        _latestWeather.value = report
                        lines.add("• Weather: ${report.toSummaryString()}")
                    }
                }
                if (reminders.isEmpty()) {
                    lines.add("• Reminders: No pending tasks.")
                } else {
                    val preview = reminders.take(3).joinToString("; ") { "${it.title} (${it.dueLabel})" }
                    lines.add("• Pending reminders (${reminders.size}): $preview")
                }
                val summary = lines.joinToString("\n")
                repository.addMessage(
                    role = "assistant",
                    text = summary,
                    language = prof.preferredLanguage,
                    mode = if (isOnline.value) "online" else "offline",
                    actionSummary = "Wake-Up: $triggerPhrase"
                )
                speakText(summary, prof.preferredLanguage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.localizedMessage ?: "Wake-up briefing failed."
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun addWakePhrase(phrase: String) {
        val clean = phrase.trim().take(60)
        if (clean.isEmpty()) return
        val prof = _profile.value
        val current = effectiveWakePhrases(prof)
        if (current.any { it.equals(clean, ignoreCase = true) }) {
            _statusBanner.value = "\"$clean\" is already a wake-up phrase."
            return
        }
        val updatedList = (current + clean).take(10)
        saveProfile(
            prof.copy(
                wakePhrase = updatedList.first(),
                wakePhrases = updatedList
            )
        )
    }

    fun removeWakePhrase(phrase: String) {
        val prof = _profile.value
        val current = effectiveWakePhrases(prof)
        if (current.size <= 1) {
            _errorBanner.value = "Keep at least one wake-up phrase enabled."
            return
        }
        val updatedList = current.filterNot { it.equals(phrase, ignoreCase = true) }
        saveProfile(
            prof.copy(
                wakePhrase = updatedList.first(),
                wakePhrases = updatedList
            )
        )
    }

    fun updateWakeUpSettings(greeting: String, action: String) {
        val prof = _profile.value
        saveProfile(
            prof.copy(
                wakeGreeting = greeting.trim().take(120).ifBlank { "Yes, I'm here! How can I help?" },
                wakeUpAction = action
            )
        )
    }

    fun stopVoiceAndSpeech() {
        speechManager.stopListening()
        ttsManager.stop()
        activeTurnJob?.cancel()
        _isProcessing.value = false
        if (resumeBgWakeAfterForegroundMic) {
            resumeBgWakeAfterForegroundMic = false
            SamBackgroundWakeService.startService(appCtx)
        }
    }

    fun speakText(text: String, languageCode: String = _profile.value.preferredLanguage, onDone: (() -> Unit)? = null) {
        val prof = _profile.value
        ttsManager.speak(
            text = text,
            languageCode = languageCode,
            speed = prof.voiceSpeed.toFloat(),
            pitch = prof.voicePitch.toFloat(),
            preferredVoiceName = prof.preferredVoiceName,
            onDone = onDone
        )
    }

    // --- CORE ASSISTANT TURN PIPELINE ---

    fun submitUserInput(rawText: String, speakReply: Boolean = true) {
        val input = rawText.trim()
        if (input.isEmpty()) return

        ttsManager.stop()
        _errorBanner.value = null
        _statusBanner.value = null

        val profSnapshot = _profile.value
        val wakePhrases = effectiveWakePhrases(profSnapshot).sortedByDescending { it.length }
        val normalizedInput = input.lowercase().trimEnd('!', '?', '.', ',')
        val exactWake = wakePhrases.firstOrNull { normalizedInput == it.lowercase() }
        if (exactWake != null) {
            handleWakeUpTriggered(exactWake)
            return
        }
        val prefixWake = wakePhrases.firstOrNull { phrase ->
            val low = phrase.lowercase()
            normalizedInput.startsWith("$low ") ||
                normalizedInput.startsWith("$low,") ||
                normalizedInput.startsWith("$low:")
        }
        val effectiveCommandText = if (prefixWake != null) {
            input.substring(prefixWake.length).trimStart(',', ' ', ':', '-', '!').trim()
                .ifBlank { input }
        } else {
            input
        }

        activeTurnJob?.cancel()
        activeTurnJob = viewModelScope.launch {
            _isProcessing.value = true
            val prof = _profile.value
            val online = isOnline.value
            val currentMode = if (online) "online" else "offline"

            repository.addMessage(
                role = "user",
                text = input,
                language = prof.preferredLanguage,
                mode = currentMode
            )

            try {
                val routines = (routinesState.value as? StreamState.Success)?.data.orEmpty()
                val commands = (commandsState.value as? StreamState.Success)?.data.orEmpty()
                val memories = (memoriesState.value as? StreamState.Success)?.data.orEmpty()
                val devices = (smartDevicesState.value as? StreamState.Success)?.data.orEmpty()
                val history = (messagesState.value as? StreamState.Success)?.data.orEmpty()

                // 1. Check Custom Commands first for instant deterministic shortcuts
                val customMatch = commands.firstOrNull {
                    effectiveCommandText.lowercase().contains(it.triggerPhrase.trim().lowercase())
                }
                if (customMatch != null) {
                    handleCustomCommand(customMatch, speakReply)
                    return@launch
                }

                // 2. Route to Gemini AI (Online) or OfflineCommandEngine (Offline)
                val turnResult: AssistantTurnResult = if (online) {
                    aiEngine.processAssistantTurn(
                        userText = effectiveCommandText,
                        profile = prof,
                        recentHistory = history,
                        memories = memories,
                        routines = routines,
                        smartDevices = devices,
                        batteryPercent = deviceControl.getTelemetry().batteryPercent
                    )
                } else {
                    offlineEngine.parseLocalCommand(effectiveCommandText, routines, commands)
                }

                // 3. Execute or gate requested action
                val actionOutcome = executeAssistantAction(turnResult, routines, devices, online)

                val finalReply = if (actionOutcome.overrideReply != null) {
                    actionOutcome.overrideReply
                } else if (actionOutcome.appendNote.isNotBlank()) {
                    "${turnResult.replyText}\n\n${actionOutcome.appendNote}"
                } else {
                    turnResult.replyText
                }

                repository.addMessage(
                    role = "assistant",
                    text = finalReply,
                    language = turnResult.detectedLanguage,
                    mode = currentMode,
                    actionSummary = actionOutcome.badge
                )

                if (speakReply) {
                    speakText(finalReply, turnResult.detectedLanguage) {
                        if (_profile.value.continuousMode && _pendingConfirmation.value == null) {
                            startVoiceListening()
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI turn timed out", e)
                val msg = "Request timed out while contacting Gemini AI. Please check your connection and try again."
                _errorBanner.value = msg
                repository.addMessage("assistant", msg, prof.preferredLanguage, currentMode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant processing failed", e)
                val msg = e.localizedMessage ?: "Unable to process your request right now."
                _errorBanner.value = msg
                repository.addMessage("assistant", "Error: $msg", prof.preferredLanguage, currentMode)
            } finally {
                _isProcessing.value = false
                refreshDeviceInfo()
            }
        }
    }

    private suspend fun handleCustomCommand(command: CustomCommand, speakReply: Boolean) {
        when (command.actionType) {
            "open_app" -> {
                val res = deviceControl.launchAppByName(command.actionTarget)
                finishCommandMessage(res.message, res.badge, speakReply)
            }
            "open_url" -> {
                val res = deviceControl.openUrl(command.actionTarget)
                finishCommandMessage(res.message, res.badge, speakReply)
            }
            "device_action" -> {
                val parsed = offlineEngine.parseLocalCommand(command.actionTarget, emptyList(), emptyList())
                val outcome = executeAssistantAction(parsed, emptyList(), emptyList(), isOnline.value)
                finishCommandMessage(outcome.overrideReply ?: parsed.replyText, outcome.badge, speakReply)
            }
            else -> {
                // ai_prompt: re-dispatch target prompt to AI
                if (!isOnline.value) {
                    finishCommandMessage(
                        "Custom AI command \"${command.triggerPhrase}\" requires an internet connection.",
                        "Offline",
                        speakReply
                    )
                } else {
                    val routines = (routinesState.value as? StreamState.Success)?.data.orEmpty()
                    val memories = (memoriesState.value as? StreamState.Success)?.data.orEmpty()
                    val devices = (smartDevicesState.value as? StreamState.Success)?.data.orEmpty()
                    val history = (messagesState.value as? StreamState.Success)?.data.orEmpty()
                    val res = aiEngine.processAssistantTurn(
                        userText = command.actionTarget,
                        profile = _profile.value,
                        recentHistory = history,
                        memories = memories,
                        routines = routines,
                        smartDevices = devices,
                        batteryPercent = deviceControl.getTelemetry().batteryPercent
                    )
                    finishCommandMessage(res.replyText, "Shortcut: ${command.triggerPhrase}", speakReply)
                }
            }
        }
    }

    private suspend fun finishCommandMessage(reply: String, badge: String, speakReply: Boolean) {
        repository.addMessage(
            role = "assistant",
            text = reply,
            language = _profile.value.preferredLanguage,
            mode = if (isOnline.value) "online" else "offline",
            actionSummary = badge
        )
        if (speakReply) speakText(reply)
    }

    private data class ActionExecutionOutcome(
        val badge: String = "",
        val appendNote: String = "",
        val overrideReply: String? = null
    )

    private suspend fun executeAssistantAction(
        turn: AssistantTurnResult,
        routines: List<AutomationRoutine>,
        devices: List<SmartDevice>,
        online: Boolean
    ): ActionExecutionOutcome {
        return when (turn.actionType) {
            "OPEN_APP" -> {
                val r = deviceControl.launchAppByName(turn.actionTarget)
                ActionExecutionOutcome(badge = r.badge, appendNote = if (r.success) "" else r.message)
            }
            "SET_ALARM" -> {
                val parts = turn.actionPayload.split(":")
                val hour = parts.getOrNull(0)?.toIntOrNull() ?: 7
                val min = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val r = deviceControl.setAlarm(hour, min, turn.actionTarget.ifBlank { "Sam Alarm" })
                ActionExecutionOutcome(badge = r.badge, appendNote = if (r.success) "" else r.message)
            }
            "SET_TIMER" -> {
                val secs = turn.actionPayload.toIntOrNull()?.coerceIn(5, 86400) ?: 300
                val label = turn.actionTarget.ifBlank { "Sam Timer" }
                startInAppTimer(label, secs)
                val r = deviceControl.setSystemTimer(secs, label)
                ActionExecutionOutcome(badge = r.badge.ifBlank { "Timer ${secs / 60}m" })
            }
            "TOGGLE_FLASHLIGHT" -> {
                val enable = !turn.actionPayload.equals("off", ignoreCase = true)
                val r = deviceControl.setFlashlight(enable)
                ActionExecutionOutcome(badge = r.badge, appendNote = if (r.success) "" else r.message)
            }
            "OPEN_SETTING" -> {
                val r = deviceControl.openSystemSetting(turn.actionTarget)
                ActionExecutionOutcome(badge = r.badge, appendNote = if (r.success) "" else r.message)
            }
            "MEDIA_CONTROL" -> {
                val r = deviceControl.controlMedia(turn.actionTarget.ifBlank { turn.actionPayload })
                ActionExecutionOutcome(badge = r.badge)
            }
            "CHECK_BATTERY" -> {
                val t = deviceControl.getTelemetry()
                val state = if (t.isCharging) "charging" else "on battery"
                ActionExecutionOutcome(
                    badge = "Battery ${t.batteryPercent}%",
                    overrideReply = "Your battery is currently at ${t.batteryPercent}% ($state)."
                )
            }
            "CHECK_STORAGE" -> {
                val t = deviceControl.getTelemetry()
                val formatted = String.format(Locale.US, "%.1f GB free of %.1f GB", t.freeStorageGb, t.totalStorageGb)
                ActionExecutionOutcome(
                    badge = formatted,
                    overrideReply = "Internal storage status: $formatted."
                )
            }
            "CREATE_REMINDER" -> {
                val title = turn.actionTarget.ifBlank { turn.actionPayload }.ifBlank { "New Reminder" }
                val due = turn.actionPayload.ifBlank { "Today" }
                repository.addReminder(title = title, dueLabel = due)
                ActionExecutionOutcome(badge = "Reminder saved")
            }
            "ADD_CALENDAR_EVENT" -> {
                val r = deviceControl.openCalendar(turn.actionTarget)
                ActionExecutionOutcome(badge = r.badge, appendNote = if (r.success) "" else r.message)
            }
            "NAVIGATE" -> {
                val r = deviceControl.openNavigation(turn.actionTarget)
                ActionExecutionOutcome(badge = r.badge, appendNote = if (r.success) "" else r.message)
            }
            "WEATHER" -> {
                if (!online) {
                    ActionExecutionOutcome(
                        badge = "Offline",
                        overrideReply = "Live weather requires an internet connection."
                    )
                } else {
                    val city = turn.actionTarget.ifBlank { _profile.value.homeCity }
                    val weatherResult = weatherService.fetchLiveWeather(city)
                    weatherResult.fold(
                        onSuccess = { report ->
                            _latestWeather.value = report
                            ActionExecutionOutcome(
                                badge = "${report.temperatureC.toInt()}°C ${report.city}",
                                overrideReply = report.toSummaryString()
                            )
                        },
                        onFailure = { e ->
                            ActionExecutionOutcome(
                                badge = "Weather unavailable",
                                appendNote = "Could not fetch live weather: ${e.localizedMessage}"
                            )
                        }
                    )
                }
            }
            "SAVE_MEMORY" -> {
                val fact = turn.actionPayload.ifBlank { turn.actionTarget }
                val category = turn.actionTarget.takeIf {
                    it in setOf("preference", "profile", "routine", "note")
                } ?: "preference"
                if (fact.isNotBlank()) {
                    repository.addMemory(category, fact)
                    ActionExecutionOutcome(badge = "Memory saved")
                } else {
                    ActionExecutionOutcome()
                }
            }
            "RUN_ROUTINE" -> {
                val target = routines.firstOrNull {
                    it.name.equals(turn.actionTarget, ignoreCase = true) ||
                        it.triggerPhrase.contains(turn.actionTarget, ignoreCase = true)
                }
                if (target != null) {
                    val summary = executeRoutineSteps(target)
                    ActionExecutionOutcome(badge = "Routine: ${target.name}", overrideReply = summary)
                } else {
                    ActionExecutionOutcome(appendNote = "Routine \"${turn.actionTarget}\" was not found.")
                }
            }
            "SMART_HOME" -> {
                val dev = devices.firstOrNull {
                    it.name.contains(turn.actionTarget, ignoreCase = true) ||
                        it.room.contains(turn.actionTarget, ignoreCase = true)
                }
                if (dev != null) {
                    val turnOn = !turn.actionPayload.equals("off", ignoreCase = true)
                    val note = toggleSmartDeviceInternal(dev, turnOn)
                    ActionExecutionOutcome(
                        badge = "${dev.name}: ${if (turnOn) "ON" else "OFF"}",
                        appendNote = note
                    )
                } else {
                    ActionExecutionOutcome(
                        appendNote = "No smart home device named \"${turn.actionTarget}\" is configured yet. Add it in the Controls > Smart Home tab."
                    )
                }
            }
            // Sensitive communication actions ALWAYS require explicit confirmation dialog
            "CALL_CONTACT", "SEND_SMS", "WHATSAPP", "SEND_EMAIL" -> {
                val title = when (turn.actionType) {
                    "CALL_CONTACT" -> "Confirm Phone Call"
                    "SEND_SMS" -> "Confirm SMS Composer"
                    "WHATSAPP" -> "Confirm WhatsApp Message"
                    else -> "Confirm Email Composer"
                }
                val desc = buildString {
                    append("Recipient: ${turn.actionTarget.ifBlank { "(choose in app)" }}")
                    if (turn.actionPayload.isNotBlank()) {
                        append("\nMessage: ${turn.actionPayload}")
                    }
                    append("\n\nTap Confirm to open the official app with this prepared action.")
                }
                _pendingConfirmation.value = PendingConfirmation(
                    actionType = turn.actionType,
                    title = title,
                    description = desc,
                    target = turn.actionTarget,
                    payload = turn.actionPayload
                )
                ActionExecutionOutcome(badge = "Awaiting confirmation")
            }
            else -> ActionExecutionOutcome()
        }
    }

    fun confirmPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        val result: DeviceActionResult = when (pending.actionType) {
            "CALL_CONTACT" -> deviceControl.openDialer(pending.target)
            "SEND_SMS" -> deviceControl.composeSms(pending.target, pending.payload)
            "WHATSAPP" -> deviceControl.openWhatsAppMessage(pending.target, pending.payload)
            "SEND_EMAIL" -> {
                val parts = pending.payload.split("|", limit = 2)
                val subject = parts.getOrNull(0).orEmpty().ifBlank { "Message from Sam" }
                val body = parts.getOrNull(1) ?: pending.payload
                deviceControl.composeEmail(pending.target, subject, body)
            }
            else -> DeviceActionResult(false, "Unknown action.")
        }
        _statusBanner.value = result.message
    }

    fun cancelPendingAction() {
        _pendingConfirmation.value = null
        _statusBanner.value = "Action cancelled."
    }

    // --- AUTOMATION ROUTINE EXECUTION & AI BUILDER ---

    fun runRoutine(routine: AutomationRoutine) {
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val summary = executeRoutineSteps(routine)
                repository.addMessage(
                    role = "assistant",
                    text = summary,
                    language = _profile.value.preferredLanguage,
                    mode = "routine",
                    actionSummary = "Routine: ${routine.name}"
                )
                _statusBanner.value = "Executed routine: ${routine.name}"
                speakText(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.localizedMessage ?: "Routine execution failed."
            } finally {
                _isProcessing.value = false
            }
        }
    }

    private suspend fun executeRoutineSteps(routine: AutomationRoutine): String {
        val reportLines = mutableListOf("Running ${routine.name}:")
        val reminders = (remindersState.value as? StreamState.Success)?.data.orEmpty()
            .filter { !it.completed }
        val devices = (smartDevicesState.value as? StreamState.Success)?.data.orEmpty()

        for (rawStep in routine.steps) {
            val step = rawStep.trim()
            when {
                step == "SPEAK_TIME" -> {
                    val now = SimpleDateFormat("EEEE, h:mm a", Locale.getDefault()).format(Date())
                    reportLines.add("• Current time: $now")
                }
                step == "WEATHER_BRIEFING" -> {
                    if (isOnline.value) {
                        val weather = weatherService.fetchLiveWeather(_profile.value.homeCity)
                        weather.onSuccess {
                            _latestWeather.value = it
                            reportLines.add("• Weather: ${it.toSummaryString()}")
                        }.onFailure {
                            reportLines.add("• Weather unavailable (${it.localizedMessage})")
                        }
                    } else {
                        reportLines.add("• Weather skipped (Offline Mode)")
                    }
                }
                step == "SHOW_REMINDERS" -> {
                    if (reminders.isEmpty()) {
                        reportLines.add("• Reminders: You're all caught up!")
                    } else {
                        val preview = reminders.take(4).joinToString("; ") { "${it.title} (${it.dueLabel})" }
                        reportLines.add("• Pending reminders (${reminders.size}): $preview")
                    }
                }
                step == "OPEN_CALENDAR" -> {
                    val r = deviceControl.openCalendar()
                    reportLines.add("• ${r.message}")
                }
                step == "DND_SETTINGS" -> {
                    val r = deviceControl.openSystemSetting("dnd")
                    reportLines.add("• ${r.message}")
                }
                step == "DISPLAY_SETTINGS" -> {
                    val r = deviceControl.openSystemSetting("display")
                    reportLines.add("• ${r.message}")
                }
                step == "BATTERY_CHECK" -> {
                    val t = deviceControl.getTelemetry()
                    reportLines.add("• Battery: ${t.batteryPercent}% (${if (t.isCharging) "charging" else "unplugged"})")
                }
                step == "FLASHLIGHT_OFF" -> {
                    val r = deviceControl.setFlashlight(false)
                    reportLines.add("• ${r.message}")
                }
                step == "FLASHLIGHT_ON" -> {
                    val r = deviceControl.setFlashlight(true)
                    reportLines.add("• ${r.message}")
                }
                step == "MEDIA_PAUSE" -> {
                    val r = deviceControl.controlMedia("pause")
                    reportLines.add("• ${r.message}")
                }
                step == "OPEN_MAPS" -> {
                    val r = deviceControl.openNavigation("")
                    reportLines.add("• ${r.message}")
                }
                step.startsWith("START_TIMER:") -> {
                    val mins = step.removePrefix("START_TIMER:").trim().toIntOrNull() ?: 25
                    startInAppTimer("${routine.name} Timer", mins * 60)
                    reportLines.add("• Started $mins-minute focus timer.")
                }
                step.startsWith("OPEN_APP:") -> {
                    val app = step.removePrefix("OPEN_APP:").trim()
                    val r = deviceControl.launchAppByName(app)
                    reportLines.add("• ${r.message}")
                }
                step.startsWith("SMART_HOME_ON:") || step.startsWith("SMART_HOME_OFF:") -> {
                    val turnOn = step.startsWith("SMART_HOME_ON:")
                    val devName = step.substringAfter(":").trim()
                    val dev = devices.firstOrNull { it.name.contains(devName, ignoreCase = true) }
                    if (dev != null) {
                        val note = toggleSmartDeviceInternal(dev, turnOn)
                        reportLines.add("• ${dev.name} turned ${if (turnOn) "ON" else "OFF"} ($note)")
                    }
                }
                step.startsWith("CUSTOM_PROMPT:") -> {
                    val prompt = step.removePrefix("CUSTOM_PROMPT:").trim()
                    if (isOnline.value && prompt.isNotBlank()) {
                        val res = aiEngine.processAssistantTurn(
                            userText = prompt,
                            profile = _profile.value,
                            recentHistory = emptyList(),
                            memories = emptyList(),
                            routines = emptyList(),
                            smartDevices = emptyList(),
                            batteryPercent = deviceControl.getTelemetry().batteryPercent
                        )
                        reportLines.add("• ${res.replyText}")
                    }
                }
            }
        }
        return reportLines.joinToString("\n")
    }

    fun buildRoutineWithAi(naturalLanguageRequest: String, onSuccess: () -> Unit = {}) {
        if (!isOnline.value) {
            _errorBanner.value = "Internet connection required to generate routines with Gemini AI."
            return
        }
        viewModelScope.launch {
            _isBuildingRoutine.value = true
            _errorBanner.value = null
            try {
                val spec = aiEngine.generateRoutineFromNaturalLanguage(naturalLanguageRequest)
                repository.addRoutine(
                    name = spec.name,
                    triggerPhrase = spec.triggerPhrase,
                    description = spec.description,
                    iconKey = spec.iconKey,
                    steps = spec.steps
                ).onSuccess {
                    _statusBanner.value = "Created AI routine: ${spec.name}"
                    onSuccess()
                }.onFailure { e ->
                    _errorBanner.value = e.localizedMessage ?: "Failed to save routine."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI routine builder failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to build routine with AI."
            } finally {
                _isBuildingRoutine.value = false
            }
        }
    }

    // --- IN-APP LIVE COUNTDOWN TIMER ---

    fun startInAppTimer(label: String, totalSeconds: Int) {
        timerJob?.cancel()
        val safeSec = totalSeconds.coerceIn(5, 86400)
        _activeTimer.value = ActiveCountdownTimer(label, safeSec, safeSec)
        timerJob = viewModelScope.launch {
            var remaining = safeSec
            while (remaining > 0) {
                delay(1000L)
                remaining--
                _activeTimer.value = ActiveCountdownTimer(label, remaining, safeSec)
            }
            _activeTimer.value = null
            _statusBanner.value = "Timer complete: $label"
            speakText("Your timer $label is complete.")
        }
    }

    fun cancelInAppTimer() {
        timerJob?.cancel()
        _activeTimer.value = null
    }

    // --- AI VISION STUDIO ---

    fun setVisionMode(mode: String) {
        _visionState.value = _visionState.value.copy(selectedMode = mode, errorMessage = null)
    }

    fun analyzeVisionBitmap(bitmap: Bitmap, prompt: String) {
        if (!isOnline.value) {
            _visionState.value = _visionState.value.copy(
                errorMessage = "AI Vision requires an active internet connection."
            )
            return
        }
        viewModelScope.launch {
            _visionState.value = _visionState.value.copy(
                isAnalyzing = true,
                streamedResult = "",
                errorMessage = null
            )
            try {
                val mode = _visionState.value.selectedMode
                val fullText = aiEngine.analyzeImageStream(
                    bitmap = bitmap,
                    prompt = prompt,
                    visionMode = mode,
                    preferredLanguage = _profile.value.preferredLanguage
                ) { partial ->
                    _visionState.value = _visionState.value.copy(streamedResult = partial)
                }
                _visionState.value = _visionState.value.copy(
                    isAnalyzing = false,
                    streamedResult = fullText
                )
                repository.addMessage(
                    role = "assistant",
                    text = fullText,
                    language = _profile.value.preferredLanguage,
                    mode = "vision",
                    actionSummary = "Vision ($mode)"
                )
            } catch (e: TimeoutCancellationException) {
                _visionState.value = _visionState.value.copy(
                    isAnalyzing = false,
                    errorMessage = "Vision analysis timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision analysis error", e)
                _visionState.value = _visionState.value.copy(
                    isAnalyzing = false,
                    errorMessage = e.localizedMessage ?: "Vision analysis failed."
                )
            }
        }
    }

    // --- CRUD MUTATIONS FOR ROUTINES, REMINDERS, SMART HOME, COMMANDS, MEMORIES, PROFILE ---

    fun toggleRoutine(routineId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleRoutineEnabled(routineId, enabled).onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to update routine."
            }
        }
    }

    fun deleteRoutine(routineId: String) {
        viewModelScope.launch {
            repository.deleteRoutine(routineId).onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to delete routine."
            }
        }
    }

    fun addReminder(title: String, notes: String, dueLabel: String, priority: String) {
        viewModelScope.launch {
            repository.addReminder(title, notes, dueLabel, priority).onSuccess {
                _statusBanner.value = "Reminder added."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to add reminder."
            }
        }
    }

    fun toggleReminder(reminderId: String, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleReminderCompleted(reminderId, completed).onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to update reminder."
            }
        }
    }

    fun deleteReminder(reminderId: String) {
        viewModelScope.launch {
            repository.deleteReminder(reminderId).onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to delete reminder."
            }
        }
    }

    fun addSmartDevice(name: String, room: String, type: String, targetValue: Long, webhookUrl: String) {
        viewModelScope.launch {
            repository.addSmartDevice(name, room, type, targetValue, webhookUrl).onSuccess {
                _statusBanner.value = "Added $name to Smart Home."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to add smart device."
            }
        }
    }

    fun toggleSmartDevice(device: SmartDevice) {
        viewModelScope.launch {
            val nextOn = device.powerState != "on"
            val note = toggleSmartDeviceInternal(device, nextOn)
            _statusBanner.value = "${device.name} ${if (nextOn) "ON" else "OFF"} — $note"
        }
    }

    private suspend fun toggleSmartDeviceInternal(device: SmartDevice, powerOn: Boolean): String {
        val nextState = if (powerOn) "on" else "off"
        repository.updateSmartDevicePower(device.id, powerOn)
        return if (device.webhookEndpoint.isNotBlank() && isOnline.value) {
            weatherService.triggerSmartHomeWebhook(
                endpointUrl = device.webhookEndpoint,
                deviceName = device.name,
                powerState = nextState,
                targetValue = device.targetValue
            ).fold(
                onSuccess = { it },
                onFailure = { "State synced; webhook error: ${it.localizedMessage}" }
            )
        } else {
            "Synced in cloud (add Home Assistant / Matter webhook URL for live bridge dispatch)"
        }
    }

    fun updateSmartDeviceValue(device: SmartDevice, newValue: Long) {
        viewModelScope.launch {
            repository.updateSmartDeviceValue(device.id, newValue)
            if (device.webhookEndpoint.isNotBlank() && isOnline.value) {
                weatherService.triggerSmartHomeWebhook(
                    endpointUrl = device.webhookEndpoint,
                    deviceName = device.name,
                    powerState = device.powerState,
                    targetValue = newValue
                )
            }
        }
    }

    fun deleteSmartDevice(deviceId: String) {
        viewModelScope.launch {
            repository.deleteSmartDevice(deviceId)
        }
    }

    fun addCustomCommand(trigger: String, type: String, target: String) {
        viewModelScope.launch {
            repository.addCustomCommand(trigger, type, target).onSuccess {
                _statusBanner.value = "Saved custom command \"$trigger\"."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to save custom command."
            }
        }
    }

    fun deleteCustomCommand(commandId: String) {
        viewModelScope.launch {
            repository.deleteCustomCommand(commandId)
        }
    }

    fun addMemory(category: String, fact: String) {
        viewModelScope.launch {
            repository.addMemory(category, fact).onSuccess {
                _statusBanner.value = "Personal memory saved."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to save memory."
            }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            repository.deleteMemory(memoryId)
        }
    }

    fun saveProfile(updated: UserProfile) {
        val syncedPhrases = buildList {
            if (updated.wakePhrase.isNotBlank()) add(updated.wakePhrase.trim())
            updated.wakePhrases.forEach { p ->
                val clean = p.trim()
                if (clean.isNotEmpty()) add(clean)
            }
        }.distinctBy { it.lowercase() }.take(10).ifEmpty { DEFAULT_WAKE_PHRASES }
        val normalized = updated.copy(
            wakePhrase = syncedPhrases.first(),
            wakePhrases = syncedPhrases
        )
        _profile.value = normalized
        viewModelScope.launch {
            localPrefs.cacheProfile(normalized)
            SamBackgroundWakeService.refreshIfRunning(appCtx)
            repository.updateProfile(
                assistantName = normalized.assistantName,
                wakePhrase = normalized.wakePhrase,
                wakePhrases = normalized.wakePhrases,
                wakeGreeting = normalized.wakeGreeting,
                wakeUpAction = normalized.wakeUpAction,
                preferredLanguage = normalized.preferredLanguage,
                voiceSpeed = normalized.voiceSpeed,
                voicePitch = normalized.voicePitch,
                preferredVoiceName = normalized.preferredVoiceName,
                continuousMode = normalized.continuousMode,
                darkThemeMode = normalized.darkThemeMode,
                homeCity = normalized.homeCity
            ).onSuccess {
                _statusBanner.value = "Preferences synced."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Saved locally; cloud sync failed."
            }
        }
    }

    fun setPreferredLanguage(lang: String) {
        saveProfile(_profile.value.copy(preferredLanguage = lang))
    }

    fun clearConversationHistory() {
        viewModelScope.launch {
            repository.clearConversationHistory().onSuccess {
                _statusBanner.value = "Conversation history cleared."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to clear history."
            }
        }
    }

    fun deleteAllPersonalData() {
        viewModelScope.launch {
            repository.deleteAllPersonalData().onSuccess {
                _statusBanner.value = "All personal conversations, memories, routines, and reminders deleted."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to delete stored data."
            }
        }
    }

    fun fetchWeatherNow() {
        if (!isOnline.value) {
            _errorBanner.value = "Weather briefing requires an internet connection."
            return
        }
        viewModelScope.launch {
            val city = _profile.value.homeCity.ifBlank { "Pune" }
            weatherService.fetchLiveWeather(city).onSuccess { report ->
                _latestWeather.value = report
                _statusBanner.value = report.toSummaryString()
                speakText(report.toSummaryString())
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Weather lookup failed."
            }
        }
    }

    fun triggerQuickDeviceAction(action: () -> DeviceActionResult) {
        val res = action()
        if (res.success) {
            _statusBanner.value = res.message
        } else {
            _errorBanner.value = res.message
        }
        refreshDeviceInfo()
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        activeTurnJob?.cancel()
        speechManager.destroy()
        ttsManager.shutdown()
    }
}
