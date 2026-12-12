package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

val DEFAULT_WAKE_PHRASES = listOf(
    "Hey Sam",
    "Okay Sam",
    "Wake up Sam",
    "Hi Sam",
    "हे सैम",
    "हे सॅम"
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val assistantName: String = "Sam",
    val wakePhrase: String = "Hey Sam",
    val wakePhrases: List<String> = DEFAULT_WAKE_PHRASES,
    val wakeGreeting: String = "Yes, I'm here! How can I help?",
    val wakeUpAction: String = "listen", // listen, morning_briefing, good_morning_routine
    val preferredLanguage: String = "auto", // auto, en, hi, mr
    val voiceSpeed: Double = 1.0,
    val voicePitch: Double = 1.0,
    val preferredVoiceName: String = "",
    val continuousMode: Boolean = false,
    val darkThemeMode: String = "dark", // system, dark, light
    val homeCity: String = "Pune",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConversationMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user", // user, assistant
    val text: String = "",
    val language: String = "en", // auto, en, hi, mr
    val mode: String = "online", // online, offline, vision, routine
    val actionSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AutomationRoutine(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val triggerPhrase: String = "",
    val description: String = "",
    val iconKey: String = "bolt",
    val steps: List<String> = emptyList(),
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SmartReminder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val notes: String = "",
    val dueLabel: String = "",
    val completed: Boolean = false,
    val priority: String = "normal", // low, normal, high
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomCommand(
    @DocumentId val id: String = "",
    val userId: String = "",
    val triggerPhrase: String = "",
    val actionType: String = "ai_prompt", // ai_prompt, open_app, open_url, device_action
    val actionTarget: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MemoryFact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "preference", // preference, profile, routine, note
    val fact: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SmartDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val room: String = "",
    val deviceType: String = "light", // light, plug, thermostat, appliance, tv
    val powerState: String = "off", // on, off
    val targetValue: Long = 75L,
    val webhookEndpoint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
