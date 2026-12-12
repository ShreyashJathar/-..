package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.DEFAULT_WAKE_PHRASES
import com.example.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aetherDataStore by preferencesDataStore(name = "sam_local_prefs")

class LocalPreferencesStore(private val context: Context) {
    private object Keys {
        val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        val WAKE_PHRASE = stringPreferencesKey("wake_phrase")
        val WAKE_PHRASES_JOINED = stringPreferencesKey("wake_phrases_joined")
        val WAKE_GREETING = stringPreferencesKey("wake_greeting")
        val WAKE_UP_ACTION = stringPreferencesKey("wake_up_action")
        val LANGUAGE = stringPreferencesKey("preferred_language")
        val VOICE_SPEED = doublePreferencesKey("voice_speed")
        val VOICE_PITCH = doublePreferencesKey("voice_pitch")
        val VOICE_NAME = stringPreferencesKey("preferred_voice_name")
        val CONTINUOUS = booleanPreferencesKey("continuous_mode")
        val THEME_MODE = stringPreferencesKey("dark_theme_mode")
        val HOME_CITY = stringPreferencesKey("home_city")
        val BACKGROUND_WAKE_ENABLED = booleanPreferencesKey("background_wake_enabled")
        val LOCK_SCREEN_ENABLED = booleanPreferencesKey("lock_screen_enabled")
    }

    fun observeBackgroundWakeEnabled(): Flow<Boolean> =
        context.aetherDataStore.data.map { it[Keys.BACKGROUND_WAKE_ENABLED] ?: false }

    fun observeLockScreenEnabled(): Flow<Boolean> =
        context.aetherDataStore.data.map { it[Keys.LOCK_SCREEN_ENABLED] ?: true }

    suspend fun setBackgroundWakeEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[Keys.BACKGROUND_WAKE_ENABLED] = enabled }
    }

    suspend fun setLockScreenEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[Keys.LOCK_SCREEN_ENABLED] = enabled }
    }

    fun observeCachedProfile(): Flow<UserProfile> = context.aetherDataStore.data.map { prefs ->
        val storedPhrases = prefs[Keys.WAKE_PHRASES_JOINED]
            ?.split("||")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_WAKE_PHRASES

        UserProfile(
            assistantName = prefs[Keys.ASSISTANT_NAME] ?: "Sam",
            wakePhrase = prefs[Keys.WAKE_PHRASE] ?: "Hey Sam",
            wakePhrases = storedPhrases,
            wakeGreeting = prefs[Keys.WAKE_GREETING] ?: "Yes, I'm here! How can I help?",
            wakeUpAction = prefs[Keys.WAKE_UP_ACTION] ?: "listen",
            preferredLanguage = prefs[Keys.LANGUAGE] ?: "auto",
            voiceSpeed = prefs[Keys.VOICE_SPEED] ?: 1.0,
            voicePitch = prefs[Keys.VOICE_PITCH] ?: 1.0,
            preferredVoiceName = prefs[Keys.VOICE_NAME] ?: "",
            continuousMode = prefs[Keys.CONTINUOUS] ?: false,
            darkThemeMode = prefs[Keys.THEME_MODE] ?: "dark",
            homeCity = prefs[Keys.HOME_CITY] ?: "Pune"
        )
    }

    suspend fun cacheProfile(profile: UserProfile) {
        context.aetherDataStore.edit { prefs ->
            prefs[Keys.ASSISTANT_NAME] = profile.assistantName
            prefs[Keys.WAKE_PHRASE] = profile.wakePhrase
            prefs[Keys.WAKE_PHRASES_JOINED] = profile.wakePhrases.joinToString("||")
            prefs[Keys.WAKE_GREETING] = profile.wakeGreeting
            prefs[Keys.WAKE_UP_ACTION] = profile.wakeUpAction
            prefs[Keys.LANGUAGE] = profile.preferredLanguage
            prefs[Keys.VOICE_SPEED] = profile.voiceSpeed
            prefs[Keys.VOICE_PITCH] = profile.voicePitch
            prefs[Keys.VOICE_NAME] = profile.preferredVoiceName
            prefs[Keys.CONTINUOUS] = profile.continuousMode
            prefs[Keys.THEME_MODE] = profile.darkThemeMode
            prefs[Keys.HOME_CITY] = profile.homeCity
        }
    }
}
