package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AutomationRoutine
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryFact
import com.example.data.model.SmartDevice
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AetherAiEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AssistantTurnResult(
    val replyText: String,
    val detectedLanguage: String, // en, hi, mr
    val actionType: String,
    val actionTarget: String,
    val actionPayload: String,
    val requiresConfirmation: Boolean
)

data class GeneratedRoutineSpec(
    val name: String,
    val triggerPhrase: String,
    val description: String,
    val iconKey: String,
    val steps: List<String>
)

class AetherAiEngine {

    private val assistantTurnSchema = Schema.obj(
        properties = mapOf(
            "replyText" to Schema.string(
                description = "Helpful, concise, natural response in the user's language (English, Hindi, or Marathi)."
            ),
            "detectedLanguage" to Schema.enumeration(
                values = listOf("en", "hi", "mr"),
                description = "Language code of the response."
            ),
            "actionType" to Schema.enumeration(
                values = listOf(
                    "NONE",
                    "OPEN_APP",
                    "SET_ALARM",
                    "SET_TIMER",
                    "TOGGLE_FLASHLIGHT",
                    "OPEN_SETTING",
                    "CALL_CONTACT",
                    "SEND_SMS",
                    "WHATSAPP",
                    "SEND_EMAIL",
                    "CREATE_REMINDER",
                    "ADD_CALENDAR_EVENT",
                    "MEDIA_CONTROL",
                    "NAVIGATE",
                    "WEATHER",
                    "CHECK_BATTERY",
                    "CHECK_STORAGE",
                    "RUN_ROUTINE",
                    "SMART_HOME",
                    "SAVE_MEMORY"
                ),
                description = "Device or assistant action to execute, or NONE for pure Q&A/conversation."
            ),
            "actionTarget" to Schema.string(
                description = "Primary target such as app name, city, setting name, phone/contact, device name, routine name, or empty string."
            ),
            "actionPayload" to Schema.string(
                description = "Secondary payload such as HH:mm for alarm, seconds for timer, on/off for flashlight/smart home, message body, memory fact, or empty string."
            ),
            "requiresConfirmation" to Schema.boolean(
                description = "True for sensitive actions like phone calls, SMS, WhatsApp, or emails."
            )
        )
    )

    private val routineBuilderSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Short routine title under 40 chars."),
            "triggerPhrase" to Schema.string(description = "Voice trigger phrase."),
            "description" to Schema.string(description = "Brief summary of what this routine does."),
            "iconKey" to Schema.enumeration(
                values = listOf("wb_sunny", "menu_book", "bedtime", "explore", "bolt", "home", "fitness"),
                description = "Icon identifier."
            ),
            "steps" to Schema.array(
                items = Schema.string(
                    description = "One of: SPEAK_TIME, WEATHER_BRIEFING, SHOW_REMINDERS, OPEN_CALENDAR, DND_SETTINGS, DISPLAY_SETTINGS, BATTERY_CHECK, FLASHLIGHT_OFF, FLASHLIGHT_ON, MEDIA_PAUSE, OPEN_MAPS, START_TIMER:<minutes>, OPEN_APP:<AppName>, SMART_HOME_OFF:<DeviceName>, SMART_HOME_ON:<DeviceName>, CUSTOM_PROMPT:<prompt>"
                ),
                description = "1 to 6 ordered routine action steps."
            )
        )
    )

    private fun structuredAssistantConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = assistantTurnSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun routineConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = routineBuilderSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun freeformConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryStructuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = structuredAssistantConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackStructuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = structuredAssistantConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryVisionAndChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = freeformConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackVisionAndChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = freeformConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryRoutineModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = routineConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackRoutineModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = routineConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun processAssistantTurn(
        userText: String,
        profile: UserProfile,
        recentHistory: List<ConversationMessage>,
        memories: List<MemoryFact>,
        routines: List<AutomationRoutine>,
        smartDevices: List<SmartDevice>,
        batteryPercent: Int
    ): AssistantTurnResult {
        val contextPrompt = buildString {
            appendLine("You are ${profile.assistantName}, a futuristic, warm, ultra-capable personal AI voice assistant on Android.")
            appendLine("Multilingual capability: Fluent in English (en), Hindi (hi - Devanagari), and Marathi (mr - Devanagari).")
            appendLine("Preferred language setting: ${profile.preferredLanguage}. If 'auto', detect the user's language (English, Hindi, or Marathi) and respond naturally in that exact same language.")
            appendLine("Home city: ${profile.homeCity}. Current device battery: $batteryPercent%.")
            if (memories.isNotEmpty()) {
                appendLine("User-approved personal memories:")
                memories.take(10).forEach { appendLine("- [${it.category}] ${it.fact}") }
            }
            if (routines.isNotEmpty()) {
                appendLine("User routines: ${routines.joinToString(", ") { "${it.name} (trigger: ${it.triggerPhrase})" }}")
            }
            if (smartDevices.isNotEmpty()) {
                appendLine("Smart home devices: ${smartDevices.joinToString(", ") { "${it.name} in ${it.room} (${it.deviceType}, currently ${it.powerState})" }}")
            }
            appendLine("Action routing rules:")
            appendLine("- Open app -> OPEN_APP, target=AppName")
            appendLine("- Set alarm -> SET_ALARM, target=label, payload=HH:mm (24h format, e.g. 07:00)")
            appendLine("- Set timer -> SET_TIMER, target=label, payload=seconds (integer as string, e.g. 300)")
            appendLine("- Flashlight -> TOGGLE_FLASHLIGHT, payload='on' or 'off'")
            appendLine("- Settings (wifi/bluetooth/sound/display/battery/storage/network/location/dnd) -> OPEN_SETTING, target=settingName")
            appendLine("- Call -> CALL_CONTACT, target=numberOrName, requiresConfirmation=true")
            appendLine("- SMS -> SEND_SMS, target=numberOrName, payload=messageBody, requiresConfirmation=true")
            appendLine("- WhatsApp -> WHATSAPP, target=numberOrName, payload=messageBody, requiresConfirmation=true")
            appendLine("- Email -> SEND_EMAIL, target=emailOrRecipient, payload=subject|body, requiresConfirmation=true")
            appendLine("- Reminder -> CREATE_REMINDER, target=title, payload=dueLabel")
            appendLine("- Calendar -> ADD_CALENDAR_EVENT, target=eventTitle")
            appendLine("- Media (play/pause/next/previous/volume up/volume down/mute) -> MEDIA_CONTROL, target=command")
            appendLine("- Navigation -> NAVIGATE, target=destination")
            appendLine("- Weather -> WEATHER, target=cityName (or '${profile.homeCity}' if unspecified)")
            appendLine("- Battery / Storage info -> CHECK_BATTERY or CHECK_STORAGE")
            appendLine("- Routine -> RUN_ROUTINE, target=routineName")
            appendLine("- Smart home -> SMART_HOME, target=deviceName, payload='on' or 'off'")
            appendLine("- Remember personal fact -> SAVE_MEMORY, target=category(preference/profile/routine/note), payload=fact")
            appendLine("- Pure knowledge, math, coding, translation, writing, summarization -> NONE, and provide a rich helpful answer in replyText.")
            if (recentHistory.isNotEmpty()) {
                appendLine("\nRecent conversation:")
                recentHistory.takeLast(8).forEach { msg ->
                    val speaker = if (msg.role == "user") "User" else profile.assistantName
                    appendLine("$speaker: ${msg.text.take(400)}")
                }
            }
            appendLine("\nCurrent user message: $userText")
        }

        val jsonString = runWithFallback(
            primary = primaryStructuredModel,
            fallback = fallbackStructuredModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(contextPrompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI model returned an empty response.")
        }

        val obj = JSONObject(jsonString)
        val actionType = obj.optString("actionType", "NONE")
        val sensitive = actionType in setOf("CALL_CONTACT", "SEND_SMS", "WHATSAPP", "SEND_EMAIL")
        return AssistantTurnResult(
            replyText = obj.optString("replyText", "I am ready to help."),
            detectedLanguage = obj.optString("detectedLanguage", "en").ifBlank { "en" },
            actionType = actionType,
            actionTarget = obj.optString("actionTarget", ""),
            actionPayload = obj.optString("actionPayload", ""),
            requiresConfirmation = sensitive || obj.optBoolean("requiresConfirmation", false)
        )
    }

    suspend fun analyzeImageStream(
        bitmap: Bitmap,
        prompt: String,
        visionMode: String,
        preferredLanguage: String,
        onPartialUpdate: (String) -> Unit
    ): String {
        val langDirective = when (preferredLanguage) {
            "hi" -> "Respond in Hindi (Devanagari)."
            "mr" -> "Respond in Marathi (Devanagari)."
            "en" -> "Respond in English."
            else -> "Respond in the same language as the user's question (default English)."
        }
        val modeDirective = when (visionMode) {
            "document" -> "Extract key text, structure, and give a concise executive summary of this document."
            "screenshot" -> "Analyze this screenshot, explain what is shown, and suggest actionable next steps."
            "qr" -> "Inspect the image for any QR codes, barcodes, URLs, or reference numbers. Transcribe them clearly and explain what they point to."
            else -> "Identify objects, scenes, text, and answer the user's question accurately and helpfully."
        }
        val finalPrompt = "$modeDirective $langDirective\nUser request: ${prompt.ifBlank { "Describe and analyze this image." }}"

        val inputContent = content {
            image(bitmap)
            text(finalPrompt)
        }

        val fullText = runWithFallback(
            primary = primaryVisionAndChatModel,
            fallback = fallbackVisionAndChatModel
        ) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onPartialUpdate(accumulated.toString())
                }
            }
            accumulated.toString()
        }
        if (fullText.isBlank()) {
            throw IllegalStateException("Vision model returned an empty analysis.")
        }
        return fullText
    }

    suspend fun generateRoutineFromNaturalLanguage(
        descriptionPrompt: String
    ): GeneratedRoutineSpec {
        val instruction = """
            Convert the user's natural language request into a practical Android voice assistant routine.
            Use ONLY supported step tokens:
            - SPEAK_TIME
            - WEATHER_BRIEFING
            - SHOW_REMINDERS
            - OPEN_CALENDAR
            - DND_SETTINGS
            - DISPLAY_SETTINGS
            - BATTERY_CHECK
            - FLASHLIGHT_OFF
            - FLASHLIGHT_ON
            - MEDIA_PAUSE
            - OPEN_MAPS
            - START_TIMER:<minutes>
            - OPEN_APP:<AppName>
            - SMART_HOME_OFF:<DeviceName>
            - SMART_HOME_ON:<DeviceName>
            - CUSTOM_PROMPT:<prompt>
            
            User request: $descriptionPrompt
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = primaryRoutineModel,
            fallback = fallbackRoutineModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (jsonString.isBlank()) {
            throw IllegalStateException("Routine builder returned empty JSON.")
        }
        val obj = JSONObject(jsonString)
        val stepsArr = obj.getJSONArray("steps")
        val steps = (0 until stepsArr.length())
            .map { stepsArr.getString(it).trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("SPEAK_TIME", "SHOW_REMINDERS") }

        return GeneratedRoutineSpec(
            name = obj.optString("name", "Custom Routine").take(80),
            triggerPhrase = obj.optString("triggerPhrase", "run routine").take(100),
            description = obj.optString("description", descriptionPrompt).take(300),
            iconKey = obj.optString("iconKey", "bolt").take(40),
            steps = steps.take(12)
        )
    }
}
