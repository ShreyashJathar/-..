package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.AetherAiEngine
import com.example.core.network.NetworkMonitor
import com.example.data.local.LocalPreferencesStore
import com.example.data.model.DEFAULT_WAKE_PHRASES
import com.example.data.model.UserProfile
import com.example.data.weather.WeatherAndWebhookService
import com.example.device.DeviceControlModule
import com.example.offline.OfflineCommandEngine
import com.example.voice.SpeechRecognitionManager
import com.example.voice.TextToSpeechManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "SamBackgroundWakeSvc"

data class BackgroundWakeStatus(
    val isRunning: Boolean = false,
    val statusLine: String = "Off",
    val lastCommand: String = "",
    val lastReply: String = ""
)

object SamBackgroundWakeState {
    private val _status = MutableStateFlow(BackgroundWakeStatus())
    val status: StateFlow<BackgroundWakeStatus> = _status.asStateFlow()

    internal fun update(transform: (BackgroundWakeStatus) -> BackgroundWakeStatus) {
        _status.value = transform(_status.value)
    }
}

class SamBackgroundWakeService : Service() {

    companion object {
        const val CHANNEL_ID = "sam_background_wake_channel"
        const val NOTIFICATION_ID = 4109

        const val ACTION_START = "com.example.sam.action.START_BACKGROUND_WAKE"
        const val ACTION_STOP = "com.example.sam.action.STOP_BACKGROUND_WAKE"
        const val ACTION_LISTEN_NOW = "com.example.sam.action.LISTEN_NOW"
        const val ACTION_REFRESH_CONFIG = "com.example.sam.action.REFRESH_CONFIG"

        const val EXTRA_AUTO_LISTEN = "com.example.sam.extra.AUTO_LISTEN"
        const val EXTRA_FROM_LOCK_SCREEN = "com.example.sam.extra.FROM_LOCK_SCREEN"

        fun startService(context: Context): Result<Unit> {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                return Result.failure(SecurityException("Microphone permission is required for background wake listening."))
            }
            return runCatching {
                val intent = Intent(context, SamBackgroundWakeService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, SamBackgroundWakeService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
                .onFailure { context.stopService(Intent(context, SamBackgroundWakeService::class.java)) }
        }

        fun refreshIfRunning(context: Context) {
            if (!SamBackgroundWakeState.status.value.isRunning) return
            val intent = Intent(context, SamBackgroundWakeService::class.java).apply {
                action = ACTION_REFRESH_CONFIG
            }
            runCatching { context.startService(intent) }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var localPrefs: LocalPreferencesStore
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var speechManager: SpeechRecognitionManager
    private lateinit var ttsManager: TextToSpeechManager
    private lateinit var deviceControl: DeviceControlModule
    private val offlineEngine = OfflineCommandEngine()
    private val aiEngine = AetherAiEngine()
    private val weatherService = WeatherAndWebhookService()

    private var cachedProfile: UserProfile = UserProfile()
    private var activeCommandJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isStopping = false

    override fun onCreate() {
        super.onCreate()
        localPrefs = LocalPreferencesStore(applicationContext)
        networkMonitor = NetworkMonitor(applicationContext)
        speechManager = SpeechRecognitionManager(applicationContext)
        ttsManager = TextToSpeechManager(applicationContext)
        deviceControl = DeviceControlModule(applicationContext)

        createNotificationChannel()

        serviceScope.launch {
            localPrefs.observeCachedProfile().collect { prof ->
                cachedProfile = prof
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isStopping = true
                serviceScope.launch {
                    localPrefs.setBackgroundWakeEnabled(false)
                }
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_LISTEN_NOW -> {
                if (!promoteToForeground("Listening now…")) {
                    stopSelfCleanly()
                    return START_NOT_STICKY
                }
                acquireBriefWakeLock()
                ttsManager.stop()
                startDirectCommandListening()
                return START_STICKY
            }
            ACTION_REFRESH_CONFIG -> {
                serviceScope.launch {
                    cachedProfile = localPrefs.observeCachedProfile().first()
                    if (SamBackgroundWakeState.status.value.isRunning) {
                        restartWakeStandby()
                    }
                }
                return START_STICKY
            }
            else -> {
                isStopping = false
                if (!promoteToForeground("Preparing wake-up listening…")) {
                    stopSelfCleanly()
                    return START_NOT_STICKY
                }
                serviceScope.launch {
                    cachedProfile = localPrefs.observeCachedProfile().first()
                    localPrefs.setBackgroundWakeEnabled(true)
                    restartWakeStandby()
                }
                return START_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isStopping = true
        activeCommandJob?.cancel()
        releaseWakeLock()
        speechManager.destroy()
        ttsManager.shutdown()
        serviceScope.cancel()
        SamBackgroundWakeState.update {
            it.copy(isRunning = false, statusLine = "Off")
        }
        super.onDestroy()
    }

    private fun promoteToForeground(statusText: String): Boolean {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Log.w(TAG, "Cannot start microphone foreground service without RECORD_AUDIO")
            return false
        }
        return try {
            val notification = buildNotification(statusText)
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            SamBackgroundWakeState.update {
                it.copy(isRunning = true, statusLine = statusText)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Foreground service start failed: ${e.message}", e)
            false
        }
    }

    private fun effectiveWakePhrases(prof: UserProfile): List<String> {
        val combined = buildList {
            if (prof.wakePhrase.isNotBlank()) add(prof.wakePhrase.trim())
            prof.wakePhrases.forEach { p ->
                val clean = p.trim()
                if (clean.isNotEmpty()) add(clean)
            }
        }.distinctBy { it.lowercase() }
        return combined.ifEmpty { DEFAULT_WAKE_PHRASES }
    }

    private fun restartWakeStandby() {
        if (isStopping) return
        val prof = cachedProfile
        val phrases = effectiveWakePhrases(prof)
        val preview = phrases.take(2).joinToString("\", \"")
        val statusMsg = "Say \"$preview\" (works on lock screen)"
        updateNotification(statusMsg)
        SamBackgroundWakeState.update {
            it.copy(isRunning = true, statusLine = statusMsg)
        }
        speechManager.startWakeStandby(
            wakePhrases = phrases,
            languageCode = prof.preferredLanguage,
            preferOffline = !networkMonitor.isCurrentlyOnline()
        ) { matchedPhrase, remainder ->
            acquireBriefWakeLock()
            if (remainder.isNotBlank()) {
                handleBackgroundCommand(remainder, matchedPhrase)
            } else {
                handleWakePhraseOnly(matchedPhrase)
            }
        }
    }

    private fun handleWakePhraseOnly(matchedPhrase: String) {
        val prof = cachedProfile
        updateNotification("Woke up on \"$matchedPhrase\"")
        when (prof.wakeUpAction) {
            "morning_briefing", "good_morning_routine" -> {
                activeCommandJob?.cancel()
                activeCommandJob = serviceScope.launch {
                    val summary = buildMorningBriefingText(prof)
                    deliverBackgroundReply(
                        command = matchedPhrase,
                        reply = summary,
                        languageCode = prof.preferredLanguage
                    )
                }
            }
            else -> {
                val greeting = prof.wakeGreeting.ifBlank { "Yes, I'm here!" }
                speakWithProfile(greeting, prof.preferredLanguage) {
                    startDirectCommandListening()
                }
            }
        }
    }

    private fun startDirectCommandListening() {
        if (isStopping) return
        val prof = cachedProfile
        updateNotification("Listening for your command…")
        SamBackgroundWakeState.update {
            it.copy(statusLine = "Listening for command…")
        }
        speechManager.startListening(
            languageCode = prof.preferredLanguage,
            preferOffline = !networkMonitor.isCurrentlyOnline()
        ) { transcript ->
            if (transcript.isNotBlank()) {
                handleBackgroundCommand(transcript, "Voice")
            } else {
                resumeStandbySoon()
            }
        }
    }

    private fun handleBackgroundCommand(commandText: String, triggerSource: String) {
        activeCommandJob?.cancel()
        activeCommandJob = serviceScope.launch {
            val prof = cachedProfile
            val online = networkMonitor.isCurrentlyOnline()
            val locked = deviceControl.isDeviceLocked()
            updateNotification("Processing: \"$commandText\"")
            SamBackgroundWakeState.update {
                it.copy(statusLine = "Thinking…", lastCommand = commandText)
            }

            try {
                // Fast local check first for instant hardware actions (flashlight, battery, storage, media, alarms)
                val localParsed = offlineEngine.parseLocalCommand(commandText, emptyList(), emptyList())
                val isDirectLocalAction = localParsed.actionType != "NONE"

                val turn = if (isDirectLocalAction || !online) {
                    localParsed
                } else {
                    aiEngine.processAssistantTurn(
                        userText = commandText,
                        profile = prof,
                        recentHistory = emptyList(),
                        memories = emptyList(),
                        routines = emptyList(),
                        smartDevices = emptyList(),
                        batteryPercent = deviceControl.getTelemetry().batteryPercent
                    )
                }

                val reply = executeBackgroundSafeAction(turn, online, locked)
                deliverBackgroundReply(
                    command = "$triggerSource: $commandText",
                    reply = reply,
                    languageCode = turn.detectedLanguage
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Background command execution failed", e)
                deliverBackgroundReply(
                    command = commandText,
                    reply = "Sorry, I couldn't complete that right now: ${e.localizedMessage ?: "error"}",
                    languageCode = prof.preferredLanguage
                )
            }
        }
    }

    private suspend fun executeBackgroundSafeAction(
        turn: com.example.ai.AssistantTurnResult,
        online: Boolean,
        isLocked: Boolean
    ): String {
        return when (turn.actionType) {
            "TOGGLE_FLASHLIGHT" -> {
                val enable = !turn.actionPayload.equals("off", ignoreCase = true)
                deviceControl.setFlashlight(enable).message
            }
            "CHECK_BATTERY" -> {
                val t = deviceControl.getTelemetry()
                val state = if (t.isCharging) "charging" else "on battery"
                "Your battery is at ${t.batteryPercent} percent, currently $state."
            }
            "CHECK_STORAGE" -> {
                val t = deviceControl.getTelemetry()
                String.format(
                    Locale.US,
                    "You have %.1f gigabytes free out of %.1f gigabytes.",
                    t.freeStorageGb,
                    t.totalStorageGb
                )
            }
            "MEDIA_CONTROL" -> {
                deviceControl.controlMedia(turn.actionTarget.ifBlank { turn.actionPayload }).message
            }
            "WEATHER" -> {
                if (!online) {
                    "Live weather requires an internet connection."
                } else {
                    val city = turn.actionTarget.ifBlank { cachedProfile.homeCity.ifBlank { "Pune" } }
                    weatherService.fetchLiveWeather(city).fold(
                        onSuccess = { it.toSummaryString() },
                        onFailure = { "Unable to fetch weather right now." }
                    )
                }
            }
            "SET_ALARM" -> {
                if (isLocked) {
                    "Please unlock your phone to confirm setting your alarm."
                } else {
                    val parts = turn.actionPayload.split(":")
                    val hour = parts.getOrNull(0)?.toIntOrNull() ?: 7
                    val min = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    deviceControl.setAlarm(hour, min, turn.actionTarget.ifBlank { "Sam Alarm" }).message
                }
            }
            "SET_TIMER" -> {
                if (isLocked) {
                    "Please unlock your phone to confirm starting your timer."
                } else {
                    val secs = turn.actionPayload.toIntOrNull()?.coerceIn(5, 86400) ?: 300
                    deviceControl.setSystemTimer(secs, turn.actionTarget.ifBlank { "Sam Timer" }).message
                }
            }
            "OPEN_APP", "OPEN_SETTING", "NAVIGATE", "ADD_CALENDAR_EVENT" -> {
                if (isLocked) {
                    "For your security, please unlock your phone to open apps or settings."
                } else {
                    when (turn.actionType) {
                        "OPEN_APP" -> deviceControl.launchAppByName(turn.actionTarget).message
                        "OPEN_SETTING" -> deviceControl.openSystemSetting(turn.actionTarget).message
                        "NAVIGATE" -> deviceControl.openNavigation(turn.actionTarget).message
                        else -> deviceControl.openCalendar(turn.actionTarget).message
                    }
                }
            }
            "CALL_CONTACT", "SEND_SMS", "WHATSAPP", "SEND_EMAIL" -> {
                "For your security, calls and messages require unlocking your phone and confirming in Sam."
            }
            else -> turn.replyText
        }
    }

    private suspend fun buildMorningBriefingText(prof: UserProfile): String {
        val now = SimpleDateFormat("EEEE, h:mm a", Locale.getDefault()).format(Date())
        val battery = deviceControl.getTelemetry()
        val parts = mutableListOf(
            prof.wakeGreeting.ifBlank { "Good morning! ${prof.assistantName} is awake." },
            "It is $now. Your battery is at ${battery.batteryPercent} percent."
        )
        if (networkMonitor.isCurrentlyOnline()) {
            weatherService.fetchLiveWeather(prof.homeCity.ifBlank { "Pune" }).onSuccess { report ->
                parts.add(report.toSummaryString())
            }
        }
        return parts.joinToString(" ")
    }

    private fun deliverBackgroundReply(command: String, reply: String, languageCode: String) {
        updateNotification(reply)
        SamBackgroundWakeState.update {
            it.copy(
                statusLine = "Speaking response…",
                lastCommand = command,
                lastReply = reply
            )
        }
        speakWithProfile(reply, languageCode) {
            releaseWakeLock()
            resumeStandbySoon()
        }
    }

    private fun speakWithProfile(text: String, languageCode: String, onDone: () -> Unit) {
        val prof = cachedProfile
        ttsManager.speak(
            text = text,
            languageCode = languageCode,
            speed = prof.voiceSpeed.toFloat(),
            pitch = prof.voicePitch.toFloat(),
            preferredVoiceName = prof.preferredVoiceName,
            onDone = onDone
        )
    }

    private fun resumeStandbySoon() {
        serviceScope.launch {
            delay(450L)
            if (!isStopping) {
                restartWakeStandby()
            }
        }
    }

    private fun acquireBriefWakeLock() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Sam:BackgroundWakeTurn").apply {
                    setReferenceCounted(false)
                }
            }
            wakeLock?.acquire(15_000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun stopSelfCleanly() {
        isStopping = true
        activeCommandJob?.cancel()
        speechManager.stopListening()
        ttsManager.stop()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        SamBackgroundWakeState.update {
            it.copy(isRunning = false, statusLine = "Off")
        }
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.bg_wake_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.bg_wake_channel_desc)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openSamIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_AUTO_LISTEN, true)
            putExtra(EXTRA_FROM_LOCK_SCREEN, true)
        }
        val openPending = PendingIntent.getActivity(
            this,
            101,
            openSamIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val listenNowIntent = Intent(this, SamBackgroundWakeService::class.java).apply {
            action = ACTION_LISTEN_NOW
        }
        val listenNowPending = PendingIntent.getService(
            this,
            102,
            listenNowIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SamBackgroundWakeService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            103,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${cachedProfile.assistantName} is Always Ready")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_btn_speak_now, "Speak Now", listenNowPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPending)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(contentText))
    }
}
