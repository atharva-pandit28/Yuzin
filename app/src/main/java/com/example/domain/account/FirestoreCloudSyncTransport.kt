package com.example.domain.account

import android.content.Context
import com.example.R
import com.example.data.model.ConnectedDeviceInfo
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncRecordStatus
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class FirestoreCloudSyncTransport(
    private val context: Context
) : CloudSyncTransport {

    private fun firestoreOrNull(): FirebaseFirestore? {
        return try {
            val dbId = context.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun fetchUserBundle(uid: String): Result<RemoteUserBundle> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val userDoc = db.collection("users").document(uid)
        return try {
            val accountSnap = userDoc.get().await()
            val settingsSnaps = userDoc.collection("settings").get().await().documents
            val sessionsSnaps = userDoc.collection("sessions").get().await().documents
            val messagesSnaps = userDoc.collection("messages").get().await().documents
            val memoriesSnaps = userDoc.collection("memories").get().await().documents
            val notesSnaps = userDoc.collection("notes").get().await().documents
            val tasksSnaps = userDoc.collection("tasks").get().await().documents
            val remindersSnaps = userDoc.collection("reminders").get().await().documents
            val followUpsSnaps = userDoc.collection("follow_ups").get().await().documents
            val devicesSnaps = userDoc.collection("devices").get().await().documents

            val prefDoc = settingsSnaps.firstOrNull { it.id == "preferences" }
            val persDoc = settingsSnaps.firstOrNull { it.id == "personality" }
            val proDoc = settingsSnaps.firstOrNull { it.id == "proactive" }

            Result.success(
                RemoteUserBundle(
                    hasAccountDoc = accountSnap.exists(),
                    preferences = prefDoc?.let { parsePreferences(it) },
                    personality = persDoc?.let { parsePersonality(it) },
                    proactive = proDoc?.let { parseProactive(it) },
                    sessions = sessionsSnaps.mapNotNull { parseSession(uid, it) },
                    messages = messagesSnaps.mapNotNull { parseMessage(uid, it) },
                    memories = memoriesSnaps.mapNotNull { parseMemory(uid, it) },
                    notes = notesSnaps.mapNotNull { parseNote(uid, it) },
                    tasks = tasksSnaps.mapNotNull { parseTask(uid, it) },
                    reminders = remindersSnaps.mapNotNull { parseReminder(uid, it) },
                    followUps = followUpsSnaps.mapNotNull { parseFollowUp(uid, it) },
                    devices = devicesSnaps.mapNotNull { parseDevice(it) }
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val report = FirestoreErrorHandler.handleFirestoreError(e, OperationType.GET, "users/$uid")
            Result.failure(IllegalStateException(report.userMessage, e))
        }
    }

    override suspend fun upsertRootAccount(
        uid: String,
        displayName: String,
        email: String,
        authProvider: String,
        activeNotificationDeviceId: String?
    ): Result<Unit> {
        val path = "users/$uid"
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val ref = db.collection("users").document(uid)
        val commonFields = mutableMapOf<String, Any>(
            "displayName" to displayName.take(120),
            "authProvider" to authProvider.ifBlank { "google.com" }.take(40),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (email.isNotBlank()) commonFields["email"] = email.take(254)
        if (!activeNotificationDeviceId.isNullOrBlank()) {
            commonFields["activeNotificationDeviceId"] = activeNotificationDeviceId.take(128)
        }
        return writeWithServerTimestamps(ref, path, mapOf("userId" to uid), commonFields)
    }

    override suspend fun upsertProfileSettings(
        uid: String,
        snapshot: OwnerProfileSnapshot,
        deviceId: String
    ): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val cleanDevice = sanitizeDocId(deviceId)
        val settingsRef = db.collection("users").document(uid).collection("settings")

        val prefFields = mutableMapOf<String, Any>(
            "userName" to snapshot.userName.take(80),
            "aiNickname" to snapshot.aiNickname.take(80),
            "primaryLanguage" to snapshot.primaryLanguage.take(40),
            "secondaryLanguages" to snapshot.secondaryLanguages.take(200),
            "voiceGender" to snapshot.voiceGender.take(30),
            "voiceName" to snapshot.voiceName.take(100),
            "speakingSpeed" to snapshot.speakingSpeed.toDouble(),
            "speakingPitch" to snapshot.speakingPitch.toDouble(),
            "autoSpeakResponse" to snapshot.autoSpeakResponse,
            "spokenResponseEnabled" to snapshot.spokenResponseEnabled,
            "voiceConversationEnabled" to snapshot.voiceConversationEnabled,
            "interruptWhileSpeaking" to snapshot.interruptWhileSpeaking,
            "onboardingCompleted" to snapshot.isOnboardingCompleted,
            "currentPresetName" to snapshot.currentPresetName.take(100),
            "interests" to snapshot.interests.take(500),
            "wakeWordPhrase" to snapshot.wakeWordPhrase.take(80),
            "memoryEnabled" to snapshot.memoryEnabled,
            "ttsEngineMode" to snapshot.ttsEngineMode.take(30),
            "adaptivePacing" to snapshot.adaptivePacing.take(40),
            "conversationTone" to snapshot.conversationTone.take(60),
            "codeSwitchingStyle" to snapshot.codeSwitchingStyle.take(40),
            "researchMode" to snapshot.researchMode.take(20),
            "conversationGear" to snapshot.conversationGear.take(30),
            "clientUpdatedAt" to snapshot.profileUpdatedAt.coerceAtLeast(0L),
            "updatedByDeviceId" to cleanDevice,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        writeWithServerTimestamps(
            settingsRef.document("preferences"),
            "users/$uid/settings/preferences",
            mapOf("userId" to uid),
            prefFields
        ).onFailure { return Result.failure(it) }

        val persFields = mapOf<String, Any>(
            "humor" to snapshot.humor.toDouble(),
            "sarcasm" to snapshot.sarcasm.toDouble(),
            "darkHumor" to snapshot.darkHumor.toDouble(),
            "directness" to snapshot.directness.toDouble(),
            "debate" to snapshot.debate.toDouble(),
            "emotionalSupport" to snapshot.emotionalSupport.toDouble(),
            "verbosity" to snapshot.verbosity.toDouble(),
            "formality" to snapshot.formality.toDouble(),
            "curiosity" to snapshot.curiosity.toDouble(),
            "clientUpdatedAt" to snapshot.profileUpdatedAt.coerceAtLeast(0L),
            "updatedByDeviceId" to cleanDevice,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        writeWithServerTimestamps(
            settingsRef.document("personality"),
            "users/$uid/settings/personality",
            mapOf("userId" to uid),
            persFields
        ).onFailure { return Result.failure(it) }

        val proFields = mapOf<String, Any>(
            "proactiveEnabled" to snapshot.proactiveEnabled,
            "checkInsEnabled" to snapshot.checkInsEnabled,
            "checkInFrequency" to snapshot.checkInFrequency.take(30),
            "checkInTimeHour" to snapshot.checkInTimeHour.coerceIn(0, 23),
            "checkInTimeMinute" to snapshot.checkInTimeMinute.coerceIn(0, 59),
            "dailySummaryEnabled" to snapshot.dailySummaryEnabled,
            "morningSummaryHour" to snapshot.morningSummaryHour.coerceIn(0, 23),
            "morningSummaryMinute" to snapshot.morningSummaryMinute.coerceIn(0, 59),
            "eveningSummaryHour" to snapshot.eveningSummaryHour.coerceIn(0, 23),
            "eveningSummaryMinute" to snapshot.eveningSummaryMinute.coerceIn(0, 59),
            "dailySummaryPreference" to snapshot.dailySummaryPreference.take(30),
            "quietHoursEnabled" to snapshot.quietHoursEnabled,
            "quietHoursStartHour" to snapshot.quietHoursStartHour.coerceIn(0, 23),
            "quietHoursStartMinute" to snapshot.quietHoursStartMinute.coerceIn(0, 59),
            "quietHoursEndHour" to snapshot.quietHoursEndHour.coerceIn(0, 23),
            "quietHoursEndMinute" to snapshot.quietHoursEndMinute.coerceIn(0, 59),
            "allowUrgentDuringQuietHours" to snapshot.allowUrgentDuringQuietHours,
            "clientUpdatedAt" to snapshot.profileUpdatedAt.coerceAtLeast(0L),
            "updatedByDeviceId" to cleanDevice,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(
            settingsRef.document("proactive"),
            "users/$uid/settings/proactive",
            mapOf("userId" to uid),
            proFields
        )
    }

    override suspend fun upsertSession(uid: String, session: ConversationSession, deviceId: String): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(session.sessionId)
        val path = "users/$uid/sessions/$docId"
        val updateFields = mapOf<String, Any>(
            "title" to session.title.take(200),
            "summary" to session.summary.take(2000),
            "lastUpdated" to session.lastUpdated.coerceAtLeast(0L),
            "deleted" to session.isDeleted,
            "updatedByDeviceId" to sanitizeDocId(deviceId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(
            db.collection("users").document(uid).collection("sessions").document(docId),
            path,
            mapOf("userId" to uid),
            updateFields
        )
    }

    override suspend fun upsertMessage(uid: String, message: ConversationMessage, deviceId: String): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(message.cloudId)
        val path = "users/$uid/messages/$docId"
        val sender = if (message.sender == "user") "user" else "yuzin"
        val createOnly = mapOf<String, Any>(
            "userId" to uid,
            "sessionId" to sanitizeDocId(message.sessionId),
            "sender" to sender,
            "timestamp" to message.timestamp.coerceAtLeast(0L),
            "researched" to message.isResearched,
            "researchSourcesJson" to message.researchSourcesJson.take(16000),
            "researchStatus" to message.researchStatus.take(40),
            "liveGemini" to message.isLiveGemini
        )
        val mutableFields = mapOf<String, Any>(
            "text" to message.text.take(32000),
            "memoryExtracted" to message.memoryExtracted.take(500),
            "clientUpdatedAt" to message.updatedAt.coerceAtLeast(0L),
            "deleted" to message.isDeleted,
            "updatedByDeviceId" to sanitizeDocId(deviceId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(
            db.collection("users").document(uid).collection("messages").document(docId),
            path,
            createOnly,
            mutableFields
        )
    }

    override suspend fun upsertMemory(uid: String, memory: MemoryItem, deviceId: String): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(memory.cloudId)
        val path = "users/$uid/memories/$docId"
        val createOnly = mapOf<String, Any>(
            "userId" to uid,
            "timestamp" to memory.timestamp.coerceAtLeast(0L)
        )
        val mutableFields = mapOf<String, Any>(
            "category" to memory.category.ifBlank { "Fact" }.take(80),
            "content" to memory.content.take(2000),
            "confidence" to memory.confidence.take(30),
            "layer" to memory.layer.take(30),
            "sourceContext" to memory.sourceContext.take(500),
            "lastAccessedAt" to memory.lastAccessedAt.coerceAtLeast(0L),
            "clientUpdatedAt" to memory.updatedAt.coerceAtLeast(0L),
            "deleted" to memory.isDeleted,
            "updatedByDeviceId" to sanitizeDocId(deviceId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(
            db.collection("users").document(uid).collection("memories").document(docId),
            path,
            createOnly,
            mutableFields
        )
    }

    override suspend fun upsertNote(uid: String, note: UserNote, deviceId: String): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(note.cloudId)
        val path = "users/$uid/notes/$docId"
        val createOnly = mapOf<String, Any>(
            "userId" to uid,
            "noteCreatedAt" to note.createdAt.coerceAtLeast(0L)
        )
        val mutableFields = mapOf<String, Any>(
            "title" to note.title.take(200),
            "content" to note.content.take(20000),
            "clientUpdatedAt" to note.updatedAt.coerceAtLeast(0L),
            "deleted" to note.isDeleted,
            "updatedByDeviceId" to sanitizeDocId(deviceId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(
            db.collection("users").document(uid).collection("notes").document(docId),
            path,
            createOnly,
            mutableFields
        )
    }

    override suspend fun upsertTask(uid: String, task: UserTask, deviceId: String): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(task.cloudId)
        val path = "users/$uid/tasks/$docId"
        val createOnly = mapOf<String, Any>(
            "userId" to uid,
            "taskCreatedAt" to task.createdAt.coerceAtLeast(0L)
        )
        val mutableFields = mutableMapOf<String, Any>(
            "title" to task.title.take(500),
            "completed" to task.isCompleted,
            "clientUpdatedAt" to task.updatedAt.coerceAtLeast(0L),
            "deleted" to task.isDeleted,
            "updatedByDeviceId" to sanitizeDocId(deviceId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        task.dueTimeEpochMillis?.takeIf { it >= 0L }?.let {
            mutableFields["dueTimeEpochMillis"] = it
        }
        return writeWithServerTimestamps(
            db.collection("users").document(uid).collection("tasks").document(docId),
            path,
            createOnly,
            mutableFields
        )
    }

    override suspend fun upsertReminder(uid: String, reminder: ScheduledReminder, deviceId: String): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(reminder.cloudId)
        val path = "users/$uid/reminders/$docId"
        val createOnly = mapOf<String, Any>(
            "userId" to uid,
            "reminderCreatedAt" to reminder.createdAt.coerceAtLeast(0L)
        )
        val mutableFields = mutableMapOf<String, Any>(
            "title" to reminder.title.take(300),
            "description" to reminder.description.take(1000),
            "dueTimeEpochMillis" to reminder.dueTimeEpochMillis.coerceAtLeast(0L),
            "completed" to reminder.isCompleted,
            "snoozed" to reminder.isSnoozed,
            "snoozeCount" to reminder.snoozeCount.coerceIn(0, 1000),
            "recurrenceRule" to reminder.recurrenceRule.take(40),
            "category" to reminder.category.take(40),
            "status" to reminder.status.take(40),
            "clientUpdatedAt" to reminder.updatedAt.coerceAtLeast(0L),
            "deleted" to reminder.isDeleted,
            "updatedByDeviceId" to sanitizeDocId(deviceId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        reminder.snoozeUntilEpochMillis?.takeIf { it >= 0L }?.let { mutableFields["snoozeUntilEpochMillis"] = it }
        reminder.deliveredAt?.takeIf { it >= 0L }?.let { mutableFields["deliveredAt"] = it }
        reminder.deliveredByDeviceId?.takeIf { it.isNotBlank() }?.let { mutableFields["deliveredByDeviceId"] = sanitizeDocId(it) }
        reminder.contactDisplayName?.takeIf { it.isNotBlank() }?.let { mutableFields["contactDisplayName"] = it.take(120) }
        reminder.contactPhoneNumber?.takeIf { it.isNotBlank() }?.let { mutableFields["contactPhoneNumber"] = it.take(40) }

        return writeWithServerTimestamps(
            db.collection("users").document(uid).collection("reminders").document(docId),
            path,
            createOnly,
            mutableFields
        )
    }

    override suspend fun upsertFollowUp(uid: String, followUp: ProactiveFollowUp, deviceId: String): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(followUp.cloudId)
        val path = "users/$uid/follow_ups/$docId"
        val createOnly = mutableMapOf<String, Any>(
            "userId" to uid,
            "followUpCreatedAt" to followUp.createdAt.coerceAtLeast(0L)
        )
        if (followUp.sourceSessionId.isNotBlank()) {
            createOnly["sourceSessionId"] = sanitizeDocId(followUp.sourceSessionId)
        }
        if (followUp.sourceTurnTimestamp >= 0L) {
            createOnly["sourceTurnTimestamp"] = followUp.sourceTurnTimestamp
        }

        val mutableFields = mutableMapOf<String, Any>(
            "title" to followUp.title.take(300),
            "normalizedKey" to followUp.normalizedKey.take(200),
            "contextSnippet" to followUp.contextSnippet.take(300),
            "category" to followUp.category.take(40),
            "status" to followUp.status.take(40),
            "userApproved" to followUp.isUserApproved,
            "followUpAttempts" to followUp.followUpAttempts.coerceIn(0, 100),
            "clientUpdatedAt" to followUp.updatedAt.coerceAtLeast(0L),
            "deleted" to followUp.isDeleted,
            "updatedByDeviceId" to sanitizeDocId(deviceId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        followUp.suggestedTimeEpochMillis?.takeIf { it >= 0L }?.let { mutableFields["suggestedTimeEpochMillis"] = it }
        followUp.lastFollowedUpAt?.takeIf { it >= 0L }?.let { mutableFields["lastFollowedUpAt"] = it }
        followUp.snoozeUntilEpochMillis?.takeIf { it >= 0L }?.let { mutableFields["snoozeUntilEpochMillis"] = it }
        followUp.notificationDeliveredAt?.takeIf { it >= 0L }?.let { mutableFields["notificationDeliveredAt"] = it }

        return writeWithServerTimestamps(
            db.collection("users").document(uid).collection("follow_ups").document(docId),
            path,
            createOnly,
            mutableFields
        )
    }

    override suspend fun registerDevice(uid: String, device: ConnectedDeviceInfo): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(device.deviceId)
        val path = "users/$uid/devices/$docId"
        val mutableFields = mapOf<String, Any>(
            "deviceName" to device.deviceName.ifBlank { "Android Device" }.take(120),
            "platform" to device.platform.ifBlank { "android" }.take(30),
            "appVersion" to device.appVersion.take(40),
            "notificationsActive" to device.notificationsActive,
            "lastSeenAt" to device.lastSeenAt.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(
            db.collection("users").document(uid).collection("devices").document(docId),
            path,
            mapOf("userId" to uid),
            mutableFields
        )
    }

    override suspend fun fetchDevices(uid: String): Result<List<ConnectedDeviceInfo>> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snaps = db.collection("users").document(uid).collection("devices").get().await().documents
            Result.success(snaps.mapNotNull { parseDevice(it) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val report = FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "users/$uid/devices")
            Result.failure(IllegalStateException(report.userMessage, e))
        }
    }

    override suspend fun removeDevice(uid: String, deviceId: String): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(deviceId)
        val path = "users/$uid/devices/$docId"
        return try {
            db.collection("users").document(uid).collection("devices").document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val report = FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(IllegalStateException(report.userMessage, e))
        }
    }

    override suspend fun deleteAllUserCloudData(uid: String): CloudDeletionReport {
        val db = firestoreOrNull() ?: return CloudDeletionReport(
            deletedDocumentsCount = 0,
            failedCollections = listOf("firestore"),
            errorMessage = "Firestore service is unavailable."
        )

        val subcollections = listOf(
            "messages",
            "sessions",
            "memories",
            "notes",
            "tasks",
            "reminders",
            "follow_ups",
            "settings",
            "devices"
        )

        var deletedCount = 0
        val failedCollections = mutableListOf<String>()
        var firstError: String? = null

        val userRef = db.collection("users").document(uid)

        for (colName in subcollections) {
            try {
                while (true) {
                    val snaps = userRef.collection(colName).limit(400).get().await().documents
                    if (snaps.isEmpty()) break
                    val batch = db.batch()
                    snaps.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                    deletedCount += snaps.size
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val report = FirestoreErrorHandler.handleFirestoreError(
                    e,
                    OperationType.DELETE,
                    "users/$uid/$colName"
                )
                failedCollections.add(colName)
                if (firstError == null) firstError = report.userMessage
            }
        }

        try {
            val rootSnap = userRef.get().await()
            if (rootSnap.exists()) {
                userRef.delete().await()
                deletedCount += 1
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val report = FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            failedCollections.add("users_root")
            if (firstError == null) firstError = report.userMessage
        }

        return CloudDeletionReport(
            deletedDocumentsCount = deletedCount,
            failedCollections = failedCollections,
            errorMessage = firstError
        )
    }

    override fun observeUserChanges(
        uid: String,
        onRemoteChange: () -> Unit,
        onListenerError: (String) -> Unit
    ): CloudSyncListenerRegistration {
        val db = firestoreOrNull() ?: return object : CloudSyncListenerRegistration {
            override fun remove() {}
        }
        val userRef = db.collection("users").document(uid)
        val watchedCollections = listOf("settings", "sessions", "messages", "memories", "notes", "tasks", "reminders", "follow_ups", "devices")
        val registrations = mutableListOf<ListenerRegistration>()
        val initialLoadSkip = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

        watchedCollections.forEach { col ->
            val reg = userRef.collection(col).addSnapshotListener { snap, error ->
                if (error != null) {
                    val report = FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "users/$uid/$col")
                    onListenerError(report.userMessage)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    if (!initialLoadSkip.add(col)) {
                        if (!snap.metadata.hasPendingWrites()) {
                            onRemoteChange()
                        }
                    }
                }
            }
            registrations.add(reg)
        }

        return object : CloudSyncListenerRegistration {
            override fun remove() {
                registrations.forEach { reg ->
                    try {
                        reg.remove()
                    } catch (_: Exception) {
                    }
                }
                registrations.clear()
            }
        }
    }

    private suspend fun writeWithServerTimestamps(
        docRef: com.google.firebase.firestore.DocumentReference,
        path: String,
        createOnlyFields: Map<String, Any>,
        mutableFields: Map<String, Any>
    ): Result<Unit> {
        return try {
            val exists = docRef.get().await().exists()
            if (!exists) {
                val createPayload = HashMap<String, Any>(createOnlyFields.size + mutableFields.size + 1)
                createPayload.putAll(createOnlyFields)
                createPayload.putAll(mutableFields)
                createPayload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(createPayload).await()
            } else {
                docRef.update(mutableFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = OperationType.WRITE
            val report = FirestoreErrorHandler.handleFirestoreError(e, op, path)
            Result.failure(IllegalStateException(report.userMessage, e))
        }
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return cleaned.ifBlank { java.util.UUID.randomUUID().toString() }
    }

    private fun parsePreferences(doc: DocumentSnapshot): RemotePreferencesBundle {
        return RemotePreferencesBundle(
            userName = doc.getString("userName") ?: "Friend",
            aiNickname = doc.getString("aiNickname") ?: "Yuzin",
            primaryLanguage = doc.getString("primaryLanguage") ?: "English",
            secondaryLanguages = doc.getString("secondaryLanguages") ?: "Hindi, Spanish",
            voiceGender = doc.getString("voiceGender") ?: "Neutral",
            voiceName = doc.getString("voiceName") ?: "",
            speakingSpeed = (doc.getDouble("speakingSpeed") ?: 1.0).toFloat().coerceIn(0.25f, 3.0f),
            speakingPitch = (doc.getDouble("speakingPitch") ?: 1.0).toFloat().coerceIn(0.25f, 3.0f),
            autoSpeakResponse = doc.getBoolean("autoSpeakResponse") ?: false,
            spokenResponseEnabled = doc.getBoolean("spokenResponseEnabled") ?: true,
            voiceConversationEnabled = doc.getBoolean("voiceConversationEnabled") ?: false,
            interruptWhileSpeaking = doc.getBoolean("interruptWhileSpeaking") ?: true,
            onboardingCompleted = doc.getBoolean("onboardingCompleted") ?: false,
            currentPresetName = doc.getString("currentPresetName") ?: "The Sarcastic Best Friend",
            interests = doc.getString("interests") ?: "",
            wakeWordPhrase = doc.getString("wakeWordPhrase") ?: "Hey Yuzin",
            memoryEnabled = doc.getBoolean("memoryEnabled") ?: true,
            ttsEngineMode = doc.getString("ttsEngineMode") ?: "NEURAL_CLOUD",
            adaptivePacing = doc.getString("adaptivePacing") ?: "Balanced",
            conversationTone = doc.getString("conversationTone") ?: "Playful & Witty",
            codeSwitchingStyle = doc.getString("codeSwitchingStyle") ?: "Natural",
            researchMode = doc.getString("researchMode") ?: "AUTO",
            conversationGear = doc.getString("conversationGear") ?: "ADAPTIVE",
            clientUpdatedAt = (doc.getLong("clientUpdatedAt") ?: 0L).coerceAtLeast(0L),
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parsePersonality(doc: DocumentSnapshot): RemotePersonalityBundle {
        return RemotePersonalityBundle(
            humor = (doc.getDouble("humor") ?: 0.7).toFloat().coerceIn(0f, 1f),
            sarcasm = (doc.getDouble("sarcasm") ?: 0.5).toFloat().coerceIn(0f, 1f),
            darkHumor = (doc.getDouble("darkHumor") ?: 0.3).toFloat().coerceIn(0f, 1f),
            directness = (doc.getDouble("directness") ?: 0.7).toFloat().coerceIn(0f, 1f),
            debate = (doc.getDouble("debate") ?: 0.6).toFloat().coerceIn(0f, 1f),
            emotionalSupport = (doc.getDouble("emotionalSupport") ?: 0.7).toFloat().coerceIn(0f, 1f),
            verbosity = (doc.getDouble("verbosity") ?: 0.45).toFloat().coerceIn(0f, 1f),
            formality = (doc.getDouble("formality") ?: 0.1).toFloat().coerceIn(0f, 1f),
            curiosity = (doc.getDouble("curiosity") ?: 0.8).toFloat().coerceIn(0f, 1f),
            clientUpdatedAt = (doc.getLong("clientUpdatedAt") ?: 0L).coerceAtLeast(0L),
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseProactive(doc: DocumentSnapshot): RemoteProactiveBundle {
        return RemoteProactiveBundle(
            proactiveEnabled = doc.getBoolean("proactiveEnabled") ?: false,
            checkInsEnabled = doc.getBoolean("checkInsEnabled") ?: false,
            checkInFrequency = doc.getString("checkInFrequency") ?: "LOW",
            checkInTimeHour = (doc.getLong("checkInTimeHour") ?: 14L).toInt().coerceIn(0, 23),
            checkInTimeMinute = (doc.getLong("checkInTimeMinute") ?: 0L).toInt().coerceIn(0, 59),
            dailySummaryEnabled = doc.getBoolean("dailySummaryEnabled") ?: false,
            morningSummaryHour = (doc.getLong("morningSummaryHour") ?: 8L).toInt().coerceIn(0, 23),
            morningSummaryMinute = (doc.getLong("morningSummaryMinute") ?: 0L).toInt().coerceIn(0, 59),
            eveningSummaryHour = (doc.getLong("eveningSummaryHour") ?: 20L).toInt().coerceIn(0, 23),
            eveningSummaryMinute = (doc.getLong("eveningSummaryMinute") ?: 0L).toInt().coerceIn(0, 59),
            dailySummaryPreference = doc.getString("dailySummaryPreference") ?: "MORNING",
            quietHoursEnabled = doc.getBoolean("quietHoursEnabled") ?: true,
            quietHoursStartHour = (doc.getLong("quietHoursStartHour") ?: 22L).toInt().coerceIn(0, 23),
            quietHoursStartMinute = (doc.getLong("quietHoursStartMinute") ?: 0L).toInt().coerceIn(0, 59),
            quietHoursEndHour = (doc.getLong("quietHoursEndHour") ?: 7L).toInt().coerceIn(0, 23),
            quietHoursEndMinute = (doc.getLong("quietHoursEndMinute") ?: 0L).toInt().coerceIn(0, 59),
            allowUrgentDuringQuietHours = doc.getBoolean("allowUrgentDuringQuietHours") ?: false,
            clientUpdatedAt = (doc.getLong("clientUpdatedAt") ?: 0L).coerceAtLeast(0L),
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseSession(uid: String, doc: DocumentSnapshot): ConversationSession? {
        return ConversationSession(
            sessionId = doc.id,
            title = doc.getString("title") ?: "Conversation",
            summary = doc.getString("summary") ?: "",
            lastUpdated = doc.getLong("lastUpdated") ?: 0L,
            ownerId = uid,
            syncStatus = SyncRecordStatus.SYNCED,
            isDeleted = doc.getBoolean("deleted") ?: false,
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseMessage(uid: String, doc: DocumentSnapshot): ConversationMessage? {
        val sessionId = doc.getString("sessionId") ?: return null
        return ConversationMessage(
            id = 0,
            sessionId = sessionId,
            sender = doc.getString("sender") ?: "yuzin",
            text = doc.getString("text") ?: "",
            timestamp = doc.getLong("timestamp") ?: 0L,
            memoryExtracted = doc.getString("memoryExtracted") ?: "",
            isResearched = doc.getBoolean("researched") ?: false,
            researchSourcesJson = doc.getString("researchSourcesJson") ?: "",
            researchStatus = doc.getString("researchStatus") ?: "NOT_ATTEMPTED",
            isLiveGemini = doc.getBoolean("liveGemini") ?: true,
            cloudId = doc.id,
            ownerId = uid,
            updatedAt = doc.getLong("clientUpdatedAt") ?: (doc.getLong("timestamp") ?: 0L),
            syncStatus = SyncRecordStatus.SYNCED,
            isDeleted = doc.getBoolean("deleted") ?: false,
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseMemory(uid: String, doc: DocumentSnapshot): MemoryItem? {
        return MemoryItem(
            id = 0,
            category = doc.getString("category") ?: "Fact",
            content = doc.getString("content") ?: return null,
            confidence = doc.getString("confidence") ?: "Confirmed",
            layer = doc.getString("layer") ?: "SEMANTIC",
            timestamp = doc.getLong("timestamp") ?: 0L,
            sourceContext = doc.getString("sourceContext") ?: "",
            lastAccessedAt = doc.getLong("lastAccessedAt") ?: 0L,
            cloudId = doc.id,
            ownerId = uid,
            updatedAt = doc.getLong("clientUpdatedAt") ?: 0L,
            syncStatus = SyncRecordStatus.SYNCED,
            isDeleted = doc.getBoolean("deleted") ?: false,
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseNote(uid: String, doc: DocumentSnapshot): UserNote? {
        return UserNote(
            id = 0,
            title = doc.getString("title") ?: "Untitled Note",
            content = doc.getString("content") ?: "",
            createdAt = doc.getLong("noteCreatedAt") ?: 0L,
            updatedAt = doc.getLong("clientUpdatedAt") ?: 0L,
            ownerId = uid,
            cloudId = doc.id,
            syncStatus = SyncRecordStatus.SYNCED,
            isDeleted = doc.getBoolean("deleted") ?: false,
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseTask(uid: String, doc: DocumentSnapshot): UserTask? {
        val created = doc.getLong("taskCreatedAt") ?: 0L
        return UserTask(
            id = 0,
            title = doc.getString("title") ?: return null,
            isCompleted = doc.getBoolean("completed") ?: false,
            createdAt = created,
            dueTimeEpochMillis = doc.getLong("dueTimeEpochMillis"),
            ownerId = uid,
            cloudId = doc.id,
            updatedAt = doc.getLong("clientUpdatedAt") ?: created,
            syncStatus = SyncRecordStatus.SYNCED,
            isDeleted = doc.getBoolean("deleted") ?: false,
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseReminder(uid: String, doc: DocumentSnapshot): ScheduledReminder? {
        val created = doc.getLong("reminderCreatedAt") ?: 0L
        return ScheduledReminder(
            id = 0,
            title = doc.getString("title") ?: return null,
            description = doc.getString("description") ?: "",
            dueTimeEpochMillis = doc.getLong("dueTimeEpochMillis") ?: return null,
            isCompleted = doc.getBoolean("completed") ?: false,
            isSnoozed = doc.getBoolean("snoozed") ?: false,
            snoozeCount = (doc.getLong("snoozeCount") ?: 0L).toInt(),
            snoozeUntilEpochMillis = doc.getLong("snoozeUntilEpochMillis"),
            recurrenceRule = doc.getString("recurrenceRule") ?: "NONE",
            category = doc.getString("category") ?: "GENERAL",
            createdAt = created,
            deliveredAt = doc.getLong("deliveredAt"),
            status = doc.getString("status") ?: "SCHEDULED",
            ownerId = uid,
            contactDisplayName = doc.getString("contactDisplayName"),
            contactPhoneNumber = doc.getString("contactPhoneNumber"),
            cloudId = doc.id,
            updatedAt = doc.getLong("clientUpdatedAt") ?: created,
            deliveredByDeviceId = doc.getString("deliveredByDeviceId"),
            syncStatus = SyncRecordStatus.SYNCED,
            isDeleted = doc.getBoolean("deleted") ?: false,
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseFollowUp(uid: String, doc: DocumentSnapshot): ProactiveFollowUp? {
        val created = doc.getLong("followUpCreatedAt") ?: 0L
        return ProactiveFollowUp(
            id = 0,
            title = doc.getString("title") ?: return null,
            normalizedKey = doc.getString("normalizedKey") ?: "",
            contextSnippet = doc.getString("contextSnippet") ?: "",
            category = doc.getString("category") ?: "GENERAL",
            suggestedTimeEpochMillis = doc.getLong("suggestedTimeEpochMillis"),
            sourceSessionId = doc.getString("sourceSessionId") ?: "",
            sourceTurnTimestamp = doc.getLong("sourceTurnTimestamp") ?: created,
            status = doc.getString("status") ?: "APPROVED",
            isUserApproved = doc.getBoolean("userApproved") ?: true,
            followUpAttempts = (doc.getLong("followUpAttempts") ?: 0L).toInt(),
            lastFollowedUpAt = doc.getLong("lastFollowedUpAt"),
            snoozeUntilEpochMillis = doc.getLong("snoozeUntilEpochMillis"),
            notificationDeliveredAt = doc.getLong("notificationDeliveredAt"),
            createdAt = created,
            updatedAt = doc.getLong("clientUpdatedAt") ?: created,
            ownerId = uid,
            cloudId = doc.id,
            syncStatus = SyncRecordStatus.SYNCED,
            isDeleted = doc.getBoolean("deleted") ?: false,
            updatedByDeviceId = doc.getString("updatedByDeviceId") ?: ""
        )
    }

    private fun parseDevice(doc: DocumentSnapshot): ConnectedDeviceInfo {
        return ConnectedDeviceInfo(
            deviceId = doc.id,
            deviceName = doc.getString("deviceName") ?: "Android Device",
            platform = doc.getString("platform") ?: "android",
            appVersion = doc.getString("appVersion") ?: "1.0",
            notificationsActive = doc.getBoolean("notificationsActive") ?: false,
            lastSeenAt = doc.getLong("lastSeenAt") ?: 0L
        )
    }
}
