package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "SpeechRecognitionMgr"

enum class ListeningPhase {
    IDLE,
    LISTENING,
    WAKE_STANDBY
}

data class SpeechRecognitionState(
    val phase: ListeningPhase = ListeningPhase.IDLE,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val errorMessage: String? = null,
    val isAvailable: Boolean = true
)

class SpeechRecognitionManager(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow(
        SpeechRecognitionState(
            isAvailable = SpeechRecognizer.isRecognitionAvailable(context.applicationContext)
        )
    )
    val state: StateFlow<SpeechRecognitionState> = _state.asStateFlow()

    private var onFinalResultCallback: ((String) -> Unit)? = null
    private var onWakeDetectedCallback: ((matchedPhrase: String, remainder: String) -> Unit)? = null
    private var activeWakePhrases: List<String> = listOf("hey sam", "okay sam", "wake up sam")
    private var activeLanguage: String = "auto"
    private var activePreferOffline: Boolean = false
    private var inWakeStandby: Boolean = false

    fun startListening(
        languageCode: String,
        preferOffline: Boolean,
        onFinalResult: (String) -> Unit
    ) {
        inWakeStandby = false
        activeLanguage = languageCode
        activePreferOffline = preferOffline
        onFinalResultCallback = onFinalResult
        onWakeDetectedCallback = null

        mainHandler.post {
            launchRecognizerInternal(ListeningPhase.LISTENING)
        }
    }

    fun startWakeStandby(
        wakePhrases: List<String>,
        languageCode: String,
        preferOffline: Boolean,
        onCommandAfterWake: (matchedPhrase: String, remainder: String) -> Unit
    ) {
        inWakeStandby = true
        activeWakePhrases = wakePhrases
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("hey sam") }
        activeLanguage = languageCode
        activePreferOffline = preferOffline
        onWakeDetectedCallback = onCommandAfterWake
        onFinalResultCallback = null

        mainHandler.post {
            launchRecognizerInternal(ListeningPhase.WAKE_STANDBY)
        }
    }

    fun stopListening() {
        inWakeStandby = false
        mainHandler.post {
            runCatching {
                recognizer?.stopListening()
                recognizer?.cancel()
            }
            _state.value = _state.value.copy(
                phase = ListeningPhase.IDLE,
                partialTranscript = "",
                rmsLevel = 0f
            )
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    fun destroy() {
        inWakeStandby = false
        mainHandler.post {
            runCatching {
                recognizer?.cancel()
                recognizer?.destroy()
            }
            recognizer = null
            _state.value = _state.value.copy(
                phase = ListeningPhase.IDLE,
                partialTranscript = "",
                rmsLevel = 0f
            )
        }
    }

    private fun launchRecognizerInternal(targetPhase: ListeningPhase) {
        if (!SpeechRecognizer.isRecognitionAvailable(context.applicationContext)) {
            _state.value = _state.value.copy(
                phase = ListeningPhase.IDLE,
                isAvailable = false,
                errorMessage = "Speech recognition service is not available on this device. You can type commands below."
            )
            return
        }

        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }

        val sr = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = _state.value.copy(
                    phase = targetPhase,
                    partialTranscript = "",
                    errorMessage = null
                )
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                // Normalize typical speech RMS (-2..10 dB) into 0f..1f for visualizer
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _state.value = _state.value.copy(rmsLevel = normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _state.value = _state.value.copy(rmsLevel = 0.08f)
            }

            override fun onError(error: Int) {
                val message = mapSpeechError(error)
                Log.w(TAG, "SpeechRecognizer error=$error ($message)")
                if (inWakeStandby && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                    // Transparently continue wake-word standby while user keeps it enabled
                    mainHandler.postDelayed({
                        if (inWakeStandby) launchRecognizerInternal(ListeningPhase.WAKE_STANDBY)
                    }, 350L)
                    return
                }
                inWakeStandby = false
                _state.value = _state.value.copy(
                    phase = ListeningPhase.IDLE,
                    rmsLevel = 0f,
                    errorMessage = if (error == SpeechRecognizer.ERROR_CLIENT) null else message
                )
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = matches?.firstOrNull()?.trim().orEmpty()
                _state.value = _state.value.copy(
                    partialTranscript = transcript,
                    rmsLevel = 0f
                )

                if (inWakeStandby) {
                    val lower = transcript.lowercase()
                    val matched = activeWakePhrases
                        .sortedByDescending { it.length }
                        .firstOrNull { lower.contains(it) }
                    if (matched != null) {
                        val wakeIdx = lower.indexOf(matched)
                        val remainder = transcript.substring(wakeIdx + matched.length)
                            .trimStart(',', ' ', ':', '-', '!')
                            .trim()
                        inWakeStandby = false
                        _state.value = _state.value.copy(phase = ListeningPhase.IDLE)
                        onWakeDetectedCallback?.invoke(matched, remainder)
                    } else {
                        mainHandler.postDelayed({
                            if (inWakeStandby) launchRecognizerInternal(ListeningPhase.WAKE_STANDBY)
                        }, 300L)
                    }
                } else {
                    _state.value = _state.value.copy(phase = ListeningPhase.IDLE)
                    if (transcript.isNotEmpty()) {
                        onFinalResultCallback?.invoke(transcript)
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _state.value = _state.value.copy(partialTranscript = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val localeTag = when (activeLanguage) {
            "hi" -> "hi-IN"
            "mr" -> "mr-IN"
            "en" -> "en-IN"
            else -> "en-IN"
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (activePreferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }

        _state.value = _state.value.copy(
            phase = targetPhase,
            partialTranscript = "",
            errorMessage = null
        )
        runCatching {
            sr.startListening(intent)
        }.onFailure { e ->
            Log.e(TAG, "Failed to start listening", e)
            inWakeStandby = false
            _state.value = _state.value.copy(
                phase = ListeningPhase.IDLE,
                errorMessage = e.localizedMessage ?: "Unable to start speech recognition."
            )
        }
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio recording error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition network error. Try offline mode or type your command."
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the orb to speak again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Please try again."
        SpeechRecognizer.ERROR_SERVER -> "Speech service unavailable right now."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap to speak."
        else -> "Speech recognition unavailable (code $code)."
    }
}
