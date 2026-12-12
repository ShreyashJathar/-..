package com.example.offline

import com.example.ai.AssistantTurnResult
import com.example.data.model.AutomationRoutine
import com.example.data.model.CustomCommand

class OfflineCommandEngine {
    fun parseLocalCommand(
        rawInput: String,
        routines: List<AutomationRoutine>,
        customCommands: List<CustomCommand>
    ): AssistantTurnResult {
        val text = rawInput.trim()
        val lower = text.lowercase()

        // 1. Check exact/partial Custom Commands first
        val matchedCommand = customCommands.firstOrNull {
            lower.contains(it.triggerPhrase.trim().lowercase())
        }
        if (matchedCommand != null) {
            return when (matchedCommand.actionType) {
                "open_app" -> AssistantTurnResult(
                    replyText = "Running custom command: opening ${matchedCommand.actionTarget}.",
                    detectedLanguage = "en",
                    actionType = "OPEN_APP",
                    actionTarget = matchedCommand.actionTarget,
                    actionPayload = "",
                    requiresConfirmation = false
                )
                "device_action" -> parseBasicDeviceIntent(matchedCommand.actionTarget)
                else -> AssistantTurnResult(
                    replyText = "Custom command \"${matchedCommand.triggerPhrase}\" requires an internet connection for online AI or web execution.",
                    detectedLanguage = "en",
                    actionType = "NONE",
                    actionTarget = "",
                    actionPayload = "",
                    requiresConfirmation = false
                )
            }
        }

        // 2. Check saved Routines
        val matchedRoutine = routines.firstOrNull { routine ->
            routine.enabled && (
                lower.contains(routine.triggerPhrase.lowercase()) ||
                    lower.contains(routine.name.lowercase())
                )
        }
        if (matchedRoutine != null) {
            return AssistantTurnResult(
                replyText = "Running your offline-capable steps for ${matchedRoutine.name}.",
                detectedLanguage = "en",
                actionType = "RUN_ROUTINE",
                actionTarget = matchedRoutine.name,
                actionPayload = "",
                requiresConfirmation = false
            )
        }

        return parseBasicDeviceIntent(text)
    }

    private fun parseBasicDeviceIntent(text: String): AssistantTurnResult {
        val lower = text.lowercase()

        // Flashlight
        if (lower.contains("flashlight") || lower.contains("torch") || lower.contains("टॉर्च") || lower.contains("फ्लॅशलाइट")) {
            val turnOn = !(lower.contains("off") || lower.contains("बंद"))
            return AssistantTurnResult(
                replyText = if (turnOn) "Turning on the flashlight offline." else "Turning off the flashlight offline.",
                detectedLanguage = detectLocalLang(text),
                actionType = "TOGGLE_FLASHLIGHT",
                actionTarget = "flashlight",
                actionPayload = if (turnOn) "on" else "off",
                requiresConfirmation = false
            )
        }

        // Open App (English, Hindi, Marathi)
        val openPrefixes = listOf("open ", "launch ", "start ", "खोलो ", "उघड ")
        val matchedPrefix = openPrefixes.firstOrNull { lower.startsWith(it) }
        if (matchedPrefix != null) {
            val appName = text.substring(matchedPrefix.length).trim()
            if (appName.isNotEmpty()) {
                return AssistantTurnResult(
                    replyText = "Opening $appName offline.",
                    detectedLanguage = detectLocalLang(text),
                    actionType = "OPEN_APP",
                    actionTarget = appName,
                    actionPayload = "",
                    requiresConfirmation = false
                )
            }
        }

        // Timer
        if (lower.contains("timer") || lower.contains("टायमर") || lower.contains("टाइमर")) {
            val numberMatch = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 5
            val seconds = if (lower.contains("sec") || lower.contains("सेकंद")) numberMatch else numberMatch * 60
            return AssistantTurnResult(
                replyText = "Setting a local timer for $numberMatch ${if (lower.contains("sec")) "seconds" else "minutes"}.",
                detectedLanguage = detectLocalLang(text),
                actionType = "SET_TIMER",
                actionTarget = "Offline Timer",
                actionPayload = seconds.toString(),
                requiresConfirmation = false
            )
        }

        // Alarm / Wake me up at <time>
        if (lower.contains("alarm") || lower.contains("wake me up") || lower.contains("अलार्म") || lower.contains("उठव") || lower.contains("जगाओ")) {
            val match = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(lower)
            var hour = match?.groupValues?.get(1)?.toIntOrNull() ?: 7
            val minute = match?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val amPm = match?.groupValues?.get(3).orEmpty()
            if (amPm == "pm" && hour in 1..11) hour += 12
            if (amPm == "am" && hour == 12) hour = 0
            val formatted = String.format("%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            return AssistantTurnResult(
                replyText = "Opening wake-up alarm setup for $formatted.",
                detectedLanguage = detectLocalLang(text),
                actionType = "SET_ALARM",
                actionTarget = "Sam Wake-Up Alarm",
                actionPayload = formatted,
                requiresConfirmation = false
            )
        }

        // Battery / Storage
        if (lower.contains("battery") || lower.contains("बैटरी") || lower.contains("बॅटरी")) {
            return AssistantTurnResult(
                replyText = "Checking your local battery status.",
                detectedLanguage = detectLocalLang(text),
                actionType = "CHECK_BATTERY",
                actionTarget = "battery",
                actionPayload = "",
                requiresConfirmation = false
            )
        }
        if (lower.contains("storage") || lower.contains("स्टोरेज")) {
            return AssistantTurnResult(
                replyText = "Checking device storage.",
                detectedLanguage = detectLocalLang(text),
                actionType = "CHECK_STORAGE",
                actionTarget = "storage",
                actionPayload = "",
                requiresConfirmation = false
            )
        }

        // Settings
        val settingKeywords = listOf("wifi", "wi-fi", "bluetooth", "sound", "volume", "display", "location", "dnd", "do not disturb", "settings")
        val settingMatch = settingKeywords.firstOrNull { lower.contains(it) }
        if (settingMatch != null) {
            return AssistantTurnResult(
                replyText = "Opening $settingMatch settings offline.",
                detectedLanguage = detectLocalLang(text),
                actionType = "OPEN_SETTING",
                actionTarget = settingMatch,
                actionPayload = "",
                requiresConfirmation = false
            )
        }

        // Media
        if (lower.contains("pause") || lower.contains("play music") || lower.contains("next track") || lower.contains("previous track")) {
            return AssistantTurnResult(
                replyText = "Adjusting local media playback.",
                detectedLanguage = detectLocalLang(text),
                actionType = "MEDIA_CONTROL",
                actionTarget = lower,
                actionPayload = "",
                requiresConfirmation = false
            )
        }

        // Clear offline notice when internet is required
        return AssistantTurnResult(
            replyText = "You're currently in Offline Mode. I can open installed apps, toggle the flashlight, set local timers and alarms, check battery/storage, or open settings offline. Connect to the internet for Gemini AI conversations, live weather, translation, and AI Vision.",
            detectedLanguage = detectLocalLang(text),
            actionType = "NONE",
            actionTarget = "",
            actionPayload = "",
            requiresConfirmation = false
        )
    }

    private fun detectLocalLang(text: String): String {
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        if (!hasDevanagari) return "en"
        val marathiMarkers = listOf("उघड", "बॅटरी", "टायमर", "मराठी", "आहे")
        return if (marathiMarkers.any { text.contains(it) }) "mr" else "hi"
    }
}
