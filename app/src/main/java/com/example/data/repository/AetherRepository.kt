package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.model.AutomationRoutine
import com.example.data.model.ConversationMessage
import com.example.data.model.CustomCommand
import com.example.data.model.DEFAULT_WAKE_PHRASES
import com.example.data.model.MemoryFact
import com.example.data.model.SmartDevice
import com.example.data.model.SmartReminder
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AetherRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun <T> Flow<T>.logFirestoreErrors(
        uid: String,
        operationType: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    // --- USER PROFILE ---

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Mismatched userId for profile observation." }
        val path = "users/$uid"
        emitAll(
            userDoc(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    suspend fun ensureInitialProfileAndRoutines(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val profileSnap = userDoc(uid).get().await()
            if (!profileSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "assistantName" to "Sam",
                    "wakePhrase" to "Hey Sam",
                    "wakePhrases" to DEFAULT_WAKE_PHRASES,
                    "wakeGreeting" to "Yes, I'm here! How can I help?",
                    "wakeUpAction" to "listen",
                    "preferredLanguage" to "auto",
                    "voiceSpeed" to 1.0,
                    "voicePitch" to 1.0,
                    "preferredVoiceName" to "",
                    "continuousMode" to false,
                    "darkThemeMode" to "dark",
                    "homeCity" to "Pune",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDoc(uid).set(payload).await()
            }

            // Seed default automation routines on first run if empty
            val routinesSnap = userDoc(uid).collection("routines").limit(1).get().await()
            if (routinesSnap.isEmpty) {
                seedDefaultRoutines(uid)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun seedDefaultRoutines(uid: String) {
        val defaults = listOf(
            Triple(
                "routine_good_morning",
                "Good Morning",
                mapOf(
                    "userId" to uid,
                    "name" to "Good Morning",
                    "triggerPhrase" to "good morning",
                    "description" to "Speaks current time, fetches live weather, opens calendar, and reads pending reminders.",
                    "iconKey" to "wb_sunny",
                    "steps" to listOf("SPEAK_TIME", "WEATHER_BRIEFING", "SHOW_REMINDERS", "OPEN_CALENDAR"),
                    "enabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ),
            Triple(
                "routine_study_mode",
                "Study Mode",
                mapOf(
                    "userId" to uid,
                    "name" to "Study Mode",
                    "triggerPhrase" to "study mode",
                    "description" to "Opens Do Not Disturb settings, starts a 25-minute focus timer, and reviews study tasks.",
                    "iconKey" to "menu_book",
                    "steps" to listOf("DND_SETTINGS", "START_TIMER:25", "SHOW_REMINDERS"),
                    "enabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ),
            Triple(
                "routine_sleep_mode",
                "Sleep Mode",
                mapOf(
                    "userId" to uid,
                    "name" to "Sleep Mode",
                    "triggerPhrase" to "sleep mode",
                    "description" to "Turns off flashlight, opens display & quiet settings, and creates a morning wakeup check.",
                    "iconKey" to "bedtime",
                    "steps" to listOf("FLASHLIGHT_OFF", "DND_SETTINGS", "DISPLAY_SETTINGS"),
                    "enabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ),
            Triple(
                "routine_travel_mode",
                "Travel Mode",
                mapOf(
                    "userId" to uid,
                    "name" to "Travel Mode",
                    "triggerPhrase" to "travel mode",
                    "description" to "Checks battery & weather briefing and opens Maps navigation.",
                    "iconKey" to "explore",
                    "steps" to listOf("BATTERY_CHECK", "WEATHER_BRIEFING", "OPEN_MAPS"),
                    "enabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        )
        defaults.forEach { (docId, _, data) ->
            userDoc(uid).collection("routines").document(docId).set(data).await()
        }
    }

    suspend fun updateProfile(
        assistantName: String,
        wakePhrase: String,
        wakePhrases: List<String>,
        wakeGreeting: String,
        wakeUpAction: String,
        preferredLanguage: String,
        voiceSpeed: Double,
        voicePitch: Double,
        preferredVoiceName: String,
        continuousMode: Boolean,
        darkThemeMode: String,
        homeCity: String
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val cleanName = assistantName.trim().take(40).ifBlank { "Sam" }
            val cleanWake = wakePhrase.trim().take(60).ifBlank { "Hey Sam" }
            val cleanPhrases = wakePhrases
                .map { it.trim().take(60) }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .take(10)
                .ifEmpty { listOf(cleanWake) }
            val cleanGreeting = wakeGreeting.trim().take(120)
            val cleanWakeAction = wakeUpAction.takeIf {
                it in setOf("listen", "morning_briefing", "good_morning_routine")
            } ?: "listen"
            val cleanLang = preferredLanguage.takeIf { it in setOf("auto", "en", "hi", "mr") } ?: "auto"
            val cleanTheme = darkThemeMode.takeIf { it in setOf("system", "dark", "light") } ?: "dark"
            val cleanSpeed = voiceSpeed.coerceIn(0.5, 2.0)
            val cleanPitch = voicePitch.coerceIn(0.5, 2.0)
            val cleanVoice = preferredVoiceName.trim().take(120)
            val cleanCity = homeCity.trim().take(80)

            val docRef = userDoc(uid)
            val exists = docRef.get().await().exists()
            if (exists) {
                docRef.update(
                    mapOf(
                        "assistantName" to cleanName,
                        "wakePhrase" to cleanWake,
                        "wakePhrases" to cleanPhrases,
                        "wakeGreeting" to cleanGreeting,
                        "wakeUpAction" to cleanWakeAction,
                        "preferredLanguage" to cleanLang,
                        "voiceSpeed" to cleanSpeed,
                        "voicePitch" to cleanPitch,
                        "preferredVoiceName" to cleanVoice,
                        "continuousMode" to continuousMode,
                        "darkThemeMode" to cleanTheme,
                        "homeCity" to cleanCity,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "assistantName" to cleanName,
                        "wakePhrase" to cleanWake,
                        "wakePhrases" to cleanPhrases,
                        "wakeGreeting" to cleanGreeting,
                        "wakeUpAction" to cleanWakeAction,
                        "preferredLanguage" to cleanLang,
                        "voiceSpeed" to cleanSpeed,
                        "voicePitch" to cleanPitch,
                        "preferredVoiceName" to cleanVoice,
                        "continuousMode" to continuousMode,
                        "darkThemeMode" to cleanTheme,
                        "homeCity" to cleanCity,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- CONVERSATION MESSAGES ---

    fun observeMessages(userId: String): Flow<List<ConversationMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Mismatched userId for messages." }
        val path = "users/$uid/messages"
        emitAll(
            userDoc(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(80)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ConversationMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun addMessage(
        role: String,
        text: String,
        language: String,
        mode: String,
        actionSummary: String? = null
    ): Result<Unit> {
        var path = "users/unknown/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(8000)
            require(cleanText.isNotEmpty()) { "Message text cannot be empty." }
            val cleanRole = role.takeIf { it in setOf("user", "assistant") } ?: "user"
            val cleanLang = language.takeIf { it in setOf("auto", "en", "hi", "mr") } ?: "en"
            val cleanMode = mode.takeIf { it in setOf("online", "offline", "vision", "routine") } ?: "online"
            val docRef = userDoc(uid).collection("messages").document()
            path = docRef.path
            val rawMap = mutableMapOf<String, Any?>(
                "userId" to uid,
                "role" to cleanRole,
                "text" to cleanText,
                "language" to cleanLang,
                "mode" to cleanMode,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!actionSummary.isNullOrBlank()) {
                rawMap["actionSummary"] = actionSummary.trim().take(300)
            }
            @Suppress("UNCHECKED_CAST")
            val payload = rawMap.filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearConversationHistory(): Result<Unit> {
        var path = "users/unknown/messages"
        return try {
            val uid = requireUserId()
            path = "users/$uid/messages"
            val docs = userDoc(uid).collection("messages").get().await().documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- AUTOMATION ROUTINES ---

    fun observeRoutines(userId: String): Flow<List<AutomationRoutine>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Mismatched userId for routines." }
        val path = "users/$uid/routines"
        emitAll(
            userDoc(uid).collection("routines")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AutomationRoutine::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.name.lowercase() }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun addRoutine(
        name: String,
        triggerPhrase: String,
        description: String,
        iconKey: String,
        steps: List<String>
    ): Result<Unit> {
        var path = "users/unknown/routines"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            val cleanTrigger = triggerPhrase.trim().take(100)
            val cleanSteps = steps.map { it.trim().take(240) }.filter { it.isNotEmpty() }.take(12)
            require(cleanName.isNotEmpty()) { "Routine name is required." }
            require(cleanTrigger.isNotEmpty()) { "Trigger phrase is required." }
            require(cleanSteps.isNotEmpty()) { "Routine needs at least one step." }
            val docRef = userDoc(uid).collection("routines").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "triggerPhrase" to cleanTrigger,
                    "description" to description.trim().take(300),
                    "iconKey" to iconKey.trim().take(40).ifBlank { "bolt" },
                    "steps" to cleanSteps,
                    "enabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleRoutineEnabled(routineId: String, enabled: Boolean): Result<Unit> {
        var path = "users/unknown/routines/$routineId"
        return try {
            val uid = requireUserId()
            require(routineId.isNotBlank()) { "Routine ID required." }
            val docRef = userDoc(uid).collection("routines").document(routineId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "enabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRoutine(routineId: String): Result<Unit> {
        var path = "users/unknown/routines/$routineId"
        return try {
            val uid = requireUserId()
            require(routineId.isNotBlank())
            val docRef = userDoc(uid).collection("routines").document(routineId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- SMART REMINDERS ---

    fun observeReminders(userId: String): Flow<List<SmartReminder>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Mismatched userId for reminders." }
        val path = "users/$uid/reminders"
        emitAll(
            userDoc(uid).collection("reminders")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SmartReminder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<SmartReminder> { it.completed }
                            .thenByDescending { it.createdAt?.seconds ?: 0L }
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun addReminder(
        title: String,
        notes: String = "",
        dueLabel: String = "Today",
        priority: String = "normal"
    ): Result<Unit> {
        var path = "users/unknown/reminders"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "Reminder title is required." }
            val cleanPriority = priority.takeIf { it in setOf("low", "normal", "high") } ?: "normal"
            val docRef = userDoc(uid).collection("reminders").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "notes" to notes.trim().take(500),
                    "dueLabel" to dueLabel.trim().take(80),
                    "completed" to false,
                    "priority" to cleanPriority,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReminderCompleted(reminderId: String, completed: Boolean): Result<Unit> {
        var path = "users/unknown/reminders/$reminderId"
        return try {
            val uid = requireUserId()
            require(reminderId.isNotBlank())
            val docRef = userDoc(uid).collection("reminders").document(reminderId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "completed" to completed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteReminder(reminderId: String): Result<Unit> {
        var path = "users/unknown/reminders/$reminderId"
        return try {
            val uid = requireUserId()
            require(reminderId.isNotBlank())
            val docRef = userDoc(uid).collection("reminders").document(reminderId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CUSTOM COMMANDS ---

    fun observeCustomCommands(userId: String): Flow<List<CustomCommand>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Mismatched userId for commands." }
        val path = "users/$uid/commands"
        emitAll(
            userDoc(uid).collection("commands")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CustomCommand::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.triggerPhrase.lowercase() }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun addCustomCommand(
        triggerPhrase: String,
        actionType: String,
        actionTarget: String
    ): Result<Unit> {
        var path = "users/unknown/commands"
        return try {
            val uid = requireUserId()
            val cleanTrigger = triggerPhrase.trim().take(100)
            val cleanTarget = actionTarget.trim().take(400)
            require(cleanTrigger.isNotEmpty() && cleanTarget.isNotEmpty()) {
                "Trigger phrase and target are required."
            }
            val cleanType = actionType.takeIf {
                it in setOf("ai_prompt", "open_app", "open_url", "device_action")
            } ?: "ai_prompt"
            val docRef = userDoc(uid).collection("commands").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "triggerPhrase" to cleanTrigger,
                    "actionType" to cleanType,
                    "actionTarget" to cleanTarget,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomCommand(commandId: String): Result<Unit> {
        var path = "users/unknown/commands/$commandId"
        return try {
            val uid = requireUserId()
            require(commandId.isNotBlank())
            val docRef = userDoc(uid).collection("commands").document(commandId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- PERSONAL MEMORY FACTS ---

    fun observeMemories(userId: String): Flow<List<MemoryFact>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Mismatched userId for memories." }
        val path = "users/$uid/memories"
        emitAll(
            userDoc(uid).collection("memories")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemoryFact::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun addMemory(category: String, fact: String): Result<Unit> {
        var path = "users/unknown/memories"
        return try {
            val uid = requireUserId()
            val cleanFact = fact.trim().take(400)
            require(cleanFact.isNotEmpty()) { "Memory text is required." }
            val cleanCat = category.takeIf { it in setOf("preference", "profile", "routine", "note") }
                ?: "preference"
            val docRef = userDoc(uid).collection("memories").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "category" to cleanCat,
                    "fact" to cleanFact,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> {
        var path = "users/unknown/memories/$memoryId"
        return try {
            val uid = requireUserId()
            require(memoryId.isNotBlank())
            val docRef = userDoc(uid).collection("memories").document(memoryId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- SMART HOME DEVICES ---

    fun observeSmartDevices(userId: String): Flow<List<SmartDevice>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Mismatched userId for smart devices." }
        val path = "users/$uid/smart_devices"
        emitAll(
            userDoc(uid).collection("smart_devices")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SmartDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.room.lowercase() + it.name.lowercase() }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun addSmartDevice(
        name: String,
        room: String,
        deviceType: String,
        targetValue: Long = 75L,
        webhookEndpoint: String = ""
    ): Result<Unit> {
        var path = "users/unknown/smart_devices"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            val cleanRoom = room.trim().take(60)
            require(cleanName.isNotEmpty() && cleanRoom.isNotEmpty()) {
                "Device name and room are required."
            }
            val cleanType = deviceType.takeIf {
                it in setOf("light", "plug", "thermostat", "appliance", "tv")
            } ?: "light"
            val docRef = userDoc(uid).collection("smart_devices").document()
            path = docRef.path
            val rawMap = mutableMapOf<String, Any?>(
                "userId" to uid,
                "name" to cleanName,
                "room" to cleanRoom,
                "deviceType" to cleanType,
                "powerState" to "off",
                "targetValue" to targetValue.coerceIn(0L, 100L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (webhookEndpoint.isNotBlank()) {
                rawMap["webhookEndpoint"] = webhookEndpoint.trim().take(300)
            }
            @Suppress("UNCHECKED_CAST")
            val payload = rawMap.filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSmartDevicePower(deviceId: String, powerOn: Boolean): Result<Unit> {
        var path = "users/unknown/smart_devices/$deviceId"
        return try {
            val uid = requireUserId()
            require(deviceId.isNotBlank())
            val docRef = userDoc(uid).collection("smart_devices").document(deviceId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "powerState" to if (powerOn) "on" else "off",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSmartDeviceValue(deviceId: String, value: Long): Result<Unit> {
        var path = "users/unknown/smart_devices/$deviceId"
        return try {
            val uid = requireUserId()
            require(deviceId.isNotBlank())
            val docRef = userDoc(uid).collection("smart_devices").document(deviceId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "targetValue" to value.coerceIn(0L, 100L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSmartDevice(deviceId: String): Result<Unit> {
        var path = "users/unknown/smart_devices/$deviceId"
        return try {
            val uid = requireUserId()
            require(deviceId.isNotBlank())
            val docRef = userDoc(uid).collection("smart_devices").document(deviceId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- PRIVACY: DELETE ALL STORED PERSONAL DATA ---

    suspend fun deleteAllPersonalData(): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val collections = listOf("messages", "routines", "reminders", "commands", "memories", "smart_devices")
            for (col in collections) {
                val docs = userDoc(uid).collection(col).get().await().documents
                docs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
