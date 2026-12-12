package com.example.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "TextToSpeechMgr"

data class TtsVoiceOption(
    val name: String,
    val label: String,
    val localeTag: String
)

class TextToSpeechManager(context: Context) {
    private var tts: TextToSpeech? = null
    private var isInitialized = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    private var onSpeechCompleted: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        onSpeechCompleted?.invoke()
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                    }
                })
                loadAvailableVoices()
            } else {
                Log.w(TAG, "TextToSpeech initialization failed with status=$status")
            }
        }
    }

    private fun loadAvailableVoices() {
        val voices = runCatching { tts?.voices }.getOrNull().orEmpty()
        val filtered = voices
            .filter { voice ->
                val lang = voice.locale.language.lowercase()
                lang in setOf("en", "hi", "mr")
            }
            .sortedWith(compareBy({ it.locale.language }, { it.name }))
            .take(18)
            .map { voice ->
                val displayLocale = voice.locale.getDisplayName(Locale.ENGLISH)
                TtsVoiceOption(
                    name = voice.name,
                    label = "$displayLocale (${voice.name.takeLast(12)})",
                    localeTag = voice.locale.toLanguageTag()
                )
            }
        _availableVoices.value = filtered
    }

    fun speak(
        text: String,
        languageCode: String = "auto",
        speed: Float = 1.0f,
        pitch: Float = 1.0f,
        preferredVoiceName: String = "",
        onDone: (() -> Unit)? = null
    ) {
        val engine = tts
        if (engine == null || !isInitialized) {
            onDone?.invoke()
            return
        }
        val cleanText = text
            .replace(Regex("[*#`_]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanText.isEmpty()) {
            onDone?.invoke()
            return
        }

        onSpeechCompleted = onDone

        val targetLocale = resolveLocale(cleanText, languageCode)
        runCatching {
            if (preferredVoiceName.isNotBlank()) {
                val chosen = engine.voices?.firstOrNull { it.name == preferredVoiceName }
                if (chosen != null && chosen.locale.language == targetLocale.language) {
                    engine.voice = chosen
                } else {
                    engine.language = targetLocale
                }
            } else {
                engine.language = targetLocale
            }
            engine.setSpeechRate(speed.coerceIn(0.5f, 2.0f))
            engine.setPitch(pitch.coerceIn(0.5f, 2.0f))
            val utteranceId = UUID.randomUUID().toString()
            engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }.onFailure { e ->
            Log.e(TAG, "TTS speak error", e)
            _isSpeaking.value = false
        }
    }

    fun stop() {
        onSpeechCompleted = null
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    fun shutdown() {
        onSpeechCompleted = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _isSpeaking.value = false
    }

    private fun resolveLocale(text: String, languageCode: String): Locale {
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        return when {
            languageCode == "mr" -> Locale.forLanguageTag("mr-IN")
            languageCode == "hi" -> Locale.forLanguageTag("hi-IN")
            languageCode == "en" && !hasDevanagari -> Locale.forLanguageTag("en-IN")
            hasDevanagari -> {
                // Distinguish Marathi markers (आहे, तुम्ही, मला, कृपया) vs Hindi
                val marathiHints = listOf("आहे", "तुम्ही", "मला", "मराठी", "करतो", "करते", "झाले")
                if (marathiHints.any { text.contains(it) }) {
                    Locale.forLanguageTag("mr-IN")
                } else {
                    Locale.forLanguageTag("hi-IN")
                }
            }
            else -> Locale.forLanguageTag("en-IN")
        }
    }
}
