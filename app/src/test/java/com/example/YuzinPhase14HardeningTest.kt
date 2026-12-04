package com.example

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AuthState
import com.example.data.model.ConflictChoice
import com.example.data.model.ConnectedDeviceInfo
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncConflictEntity
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import com.example.data.repository.YuzinRepository
import com.example.domain.account.CloudDeletionReport
import com.example.domain.account.CloudSyncEngine
import com.example.domain.account.CloudSyncListenerRegistration
import com.example.domain.account.CloudSyncTransport
import com.example.domain.account.FirestoreErrorHandler
import com.example.domain.account.OperationType
import com.example.domain.account.RemoteUserBundle
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.GeminiApiService
import com.example.domain.contacts.ContactLookupService
import com.example.domain.contacts.ContactVerificationResult
import com.example.domain.memory.MemoryPrivacyFilter
import com.example.domain.proactive.BootAndTimeReceiver
import com.example.domain.proactive.DailySummary
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ReminderReceiver
import com.example.domain.wake.QuickActivationReceiver
import com.example.domain.wake.WakePhraseManager
import com.example.ui.viewmodel.DueCallReminderPrompt
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase14HardeningTest {

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    private class FakeTransport : CloudSyncTransport {
        override suspend fun fetchUserBundle(uid: String) = Result.success(RemoteUserBundle())
        override suspend fun upsertRootAccount(uid: String, displayName: String, email: String, authProvider: String, activeNotificationDeviceId: String?) = Result.success(Unit)
        override suspend fun upsertProfileSettings(uid: String, snapshot: OwnerProfileSnapshot, deviceId: String) = Result.success(Unit)
        override suspend fun upsertSession(uid: String, session: ConversationSession, deviceId: String) = Result.success(Unit)
        override suspend fun upsertMessage(uid: String, message: ConversationMessage, deviceId: String) = Result.success(Unit)
        override suspend fun upsertMemory(uid: String, memory: MemoryItem, deviceId: String) = Result.success(Unit)
        override suspend fun upsertNote(uid: String, note: UserNote, deviceId: String) = Result.success(Unit)
        override suspend fun upsertTask(uid: String, task: UserTask, deviceId: String) = Result.success(Unit)
        override suspend fun upsertReminder(uid: String, reminder: ScheduledReminder, deviceId: String) = Result.success(Unit)
        override suspend fun upsertFollowUp(uid: String, followUp: ProactiveFollowUp, deviceId: String) = Result.success(Unit)
        override suspend fun registerDevice(uid: String, device: ConnectedDeviceInfo) = Result.success(Unit)
        override suspend fun fetchDevices(uid: String) = Result.success(emptyList<ConnectedDeviceInfo>())
        override suspend fun removeDevice(uid: String, deviceId: String) = Result.success(Unit)
        override suspend fun deleteAllUserCloudData(uid: String) = CloudDeletionReport(deletedDocumentsCount = 1, failedCollections = emptyList())
        override fun observeUserChanges(uid: String, onRemoteChange: () -> Unit, onListenerError: (String) -> Unit) =
            object : CloudSyncListenerRegistration { override fun remove() {} }
    }

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        clearAppDatabaseSingleton()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12
            )
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared").apply {
                    isAccessible = true
                }.invoke(vm)
                vm.cloudSyncEngine.shutdown()
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
        db.close()
        clearAppDatabaseSingleton()
        FirebaseApp.getApps(app).toList().forEach {
            try { it.delete() } catch (_: Exception) {}
        }
    }

    private fun installDatabaseSingletonForTests(instance: AppDatabase) {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, instance)
    }

    private fun clearAppDatabaseSingleton() {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, null)
    }

    private fun createVm(): YuzinViewModel = YuzinViewModel(app).also { createdViewModels.add(it) }

    @Test
    fun `room migrations v1 through v12 preserve user rows and upgrade schema cleanly`() {
        val dbFile = File(app.cacheDir, "migration_test_v1_to_v12.db").apply {
            if (exists()) delete()
        }

        // Create authentic v1 SQLite schema & insert v1 data
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(app)
            .name(dbFile.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """CREATE TABLE IF NOT EXISTS user_profile (
                            id INTEGER NOT NULL PRIMARY KEY,
                            userName TEXT NOT NULL,
                            aiNickname TEXT NOT NULL,
                            primaryLanguage TEXT NOT NULL,
                            secondaryLanguages TEXT NOT NULL,
                            voiceGender TEXT NOT NULL,
                            voiceName TEXT NOT NULL,
                            speakingSpeed REAL NOT NULL,
                            speakingPitch REAL NOT NULL,
                            autoSpeakResponse INTEGER NOT NULL,
                            spokenResponseEnabled INTEGER NOT NULL,
                            interruptWhileSpeaking INTEGER NOT NULL,
                            isOnboardingCompleted INTEGER NOT NULL,
                            currentPresetName TEXT NOT NULL,
                            interests TEXT NOT NULL,
                            wakeWordEnabled INTEGER NOT NULL,
                            wakeWordPhrase TEXT NOT NULL,
                            memoryEnabled INTEGER NOT NULL,
                            ttsEngineMode TEXT NOT NULL
                        )"""
                    )
                    db.execSQL(
                        """CREATE TABLE IF NOT EXISTS memories (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            category TEXT NOT NULL,
                            content TEXT NOT NULL,
                            confidence TEXT NOT NULL,
                            layer TEXT NOT NULL,
                            timestamp INTEGER NOT NULL,
                            sourceContext TEXT NOT NULL,
                            lastAccessedAt INTEGER NOT NULL
                        )"""
                    )
                    db.execSQL(
                        """CREATE TABLE IF NOT EXISTS conversation_sessions (
                            sessionId TEXT PRIMARY KEY NOT NULL,
                            title TEXT NOT NULL,
                            summary TEXT NOT NULL,
                            lastUpdated INTEGER NOT NULL
                        )"""
                    )
                    db.execSQL(
                        """CREATE TABLE IF NOT EXISTS conversation_messages (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            sessionId TEXT NOT NULL,
                            sender TEXT NOT NULL,
                            text TEXT NOT NULL,
                            timestamp INTEGER NOT NULL,
                            speechPlayed INTEGER NOT NULL,
                            memoryExtracted TEXT NOT NULL,
                            isResearched INTEGER NOT NULL,
                            researchSourcesJson TEXT NOT NULL,
                            researchStatus TEXT NOT NULL
                        )"""
                    )
                    db.execSQL(
                        "INSERT INTO user_profile VALUES (1, 'Atharva', 'Yuzin', 'Hinglish', 'Hindi', 'Neutral', '', 1.0, 1.0, 0, 1, 1, 1, 'Playful', 'Space', 0, 'Hey Yuzin', 1, 'NEURAL_CLOUD')"
                    )
                    db.execSQL(
                        "INSERT INTO memories (category, content, confidence, layer, timestamp, sourceContext, lastAccessedAt) VALUES ('Goal', 'Ship Yuzin safely', 'Confirmed', 'PROJECT', 1000, 'Chat', 1000)"
                    )
                    db.execSQL(
                        "INSERT INTO conversation_sessions VALUES ('s_v1', 'Legacy Chat', '', 1000)"
                    )
                    db.execSQL(
                        "INSERT INTO conversation_messages (sessionId, sender, text, timestamp, speechPlayed, memoryExtracted, isResearched, researchSourcesJson, researchStatus) VALUES ('s_v1', 'user', 'Hello legacy v1', 1000, 0, '', 0, '', 'NOT_ATTEMPTED')"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        FrameworkSQLiteOpenHelperFactory().create(helperConfig).writableDatabase.close()

        val upgradedDb = Room.databaseBuilder(app, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15,
                AppDatabase.MIGRATION_15_16
            )
            .allowMainThreadQueries()
            .build()

        try {
            val profile = runBlocking { upgradedDb.userProfileDao().getUserProfileSync() }
            assertNotNull(profile)
            assertEquals("Atharva", profile!!.userName)
            assertEquals("local_user", profile.ownerId)

            val memories = runBlocking { upgradedDb.memoryDao().getMemoriesForOwnerSync("local_user") }
            assertEquals(1, memories.size)
            assertEquals("Ship Yuzin safely", memories.first().content)

            val msgs = runBlocking { upgradedDb.conversationDao().getMessagesForOwnerSync("local_user") }
            assertEquals(1, msgs.size)
            assertEquals("Hello legacy v1", msgs.first().text)
        } finally {
            upgradedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `owner-scoped reminder duplicate detection and conflictId isolation prevent cross-account collisions`() = runBlocking {
        val due = System.currentTimeMillis() + 3600_000L
        val idA = repository.addReminder("Standup Call", due, ownerId = "uid_alpha")
        val idB = repository.addReminder("Standup Call", due, ownerId = "uid_beta")
        assertTrue(idA != idB)
        assertEquals("uid_alpha", repository.getReminderById(idA)?.ownerId)
        assertEquals("uid_beta", repository.getReminderById(idB)?.ownerId)

        // Same owner with near-identical time deduplicates safely
        val dupA = repository.addReminder("Standup Call", due + 10_000L, ownerId = "uid_alpha")
        assertEquals(idA, dupA)

        // SyncConflictEntity isolation across accounts
        val conflictA = SyncConflictEntity(
            conflictId = "uid_alpha:notes:shared_cloud_id",
            ownerId = "uid_alpha",
            entityType = "NOTE",
            cloudId = "shared_cloud_id",
            title = "Note A",
            localSummary = "Local A",
            cloudSummary = "Cloud A",
            localUpdatedAt = 100L,
            cloudUpdatedAt = 200L,
            cloudPayloadJson = "{}"
        )
        val conflictB = conflictA.copy(
            conflictId = "uid_beta:notes:shared_cloud_id",
            ownerId = "uid_beta",
            title = "Note B"
        )
        repository.upsertConflict(conflictA)
        repository.upsertConflict(conflictB)
        assertEquals(1, repository.getConflictsSync("uid_alpha").size)
        assertEquals(1, repository.getConflictsSync("uid_beta").size)

        // Cross-owner conflict resolution fails safely
        val engine = CloudSyncEngine(app, repository, FakeTransport(), CoroutineScope(kotlin.coroutines.EmptyCoroutineContext))
        val wrongUser = AuthState.SignedIn(uid = "uid_beta", email = "beta@example.com")
        val res = engine.resolveConflict(conflictA, ConflictChoice.KEEP_LOCAL, wrongUser)
        assertTrue(res.isFailure)
        assertEquals(1, repository.getConflictsSync("uid_alpha").size)
        engine.shutdown()
    }

    @Test
    fun `manifest receiver exports follow least privilege and BootAndTimeReceiver ignores spoofed reminder actions`() {
        val pm = app.packageManager
        val reminderInfo = pm.getReceiverInfo(ComponentName(app, ReminderReceiver::class.java), 0)
        assertFalse("ReminderReceiver must not be exported", reminderInfo.exported)

        val quickInfo = pm.getReceiverInfo(ComponentName(app, QuickActivationReceiver::class.java), 0)
        assertFalse("QuickActivationReceiver must not be exported", quickInfo.exported)

        val bootInfo = pm.getReceiverInfo(ComponentName(app, BootAndTimeReceiver::class.java), 0)
        assertTrue("BootAndTimeReceiver handles OS broadcasts", bootInfo.exported)

        // Attempt invoking BootAndTimeReceiver with spoofed internal reminder action
        val due = System.currentTimeMillis() + 600_000L
        val remId = runBlocking { repository.addReminder("Secret Reminder", due, ownerId = "local_user") }
        BootAndTimeReceiver().onReceive(
            app,
            Intent(ProactiveManager.ACTION_TRIGGER_REMINDER).apply {
                putExtra(ProactiveManager.EXTRA_REMINDER_ID, remId)
            }
        )
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        runBlocking { delay(150) }

        val afterSpoof = runBlocking { repository.getReminderById(remId) }
        assertNull("Spoofed action to BootAndTimeReceiver must not deliver reminder", afterSpoof?.deliveredAt)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(Shadows.shadowOf(nm).allNotifications.isEmpty())
    }

    @Test
    fun `signOut cancels outgoing alarms clears due prompts and blocks stale triggers`() = runBlocking {
        val vm = createVm()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val userA = AuthState.SignedIn(uid = "uid_alice_14", email = "alice@example.com", displayName = "Alice")
        vm.authManager.setSignedInForTest(userA)
        vm.cloudSyncEngine.transport = FakeTransport()
        vm.onAuthenticatedUserEntered(userA, promptGuestMigration = false)

        val futureTime = System.currentTimeMillis() + 3_600_000L
        val aliceRemId = repository.addReminder(
            title = "Call Mom",
            dueTimeEpochMillis = futureTime,
            ownerId = "uid_alice_14",
            contactDisplayName = "Mom",
            contactPhoneNumber = "555-0199"
        )
        val aliceReminder = repository.getReminderById(aliceRemId)!!
        val schedRes = ProactiveManager.scheduleReminderAlarm(app, aliceReminder)
        assertTrue(schedRes.scheduled)

        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        assertFalse(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())

        // Sign out cleanly -> switches to local_user and cancels uid_alice_14 alarms
        vm.signOut()
        repeat(40) {
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            if (vm.repository.activeOwnerId == "local_user" &&
                Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty()
            ) {
                return@repeat
            }
            delay(25)
        }
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertEquals("local_user", vm.repository.activeOwnerId)
        assertNull(vm.dueCallReminderPrompt.value)
        val remainingAlarms = Shadows.shadowOf(alarmManager).scheduledAlarms
        assertEquals(
            "Expected 0 scheduled alarms after signOut, found: ${remainingAlarms.map { it.triggerAtTime to it.operation }}",
            0,
            remainingAlarms.size
        )

        // Attempting to trigger Alice's reminder while Guest is active must be ignored
        vm.triggerDueReminderPrompt(aliceRemId)
        assertNull(vm.dueCallReminderPrompt.value)
    }

    @Test
    fun `rapid sendMessage followed by signOut does not leak AI reply into guest database`() = runBlocking {
        val vm = createVm()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val userA = AuthState.SignedIn(uid = "uid_alice_race", email = "alice@example.com", displayName = "Alice")
        vm.authManager.setSignedInForTest(userA)
        vm.cloudSyncEngine.transport = FakeTransport()
        vm.onAuthenticatedUserEntered(userA, promptGuestMigration = false)

        val guestSessionBefore = vm.currentSessionId.value
        assertTrue(guestSessionBefore.isNotBlank())

        vm.sendMessage("Tell me a quick joke about Kotlin coroutines")
        // Immediately sign out before/during async response pipeline
        vm.signOut()
        repeat(20) {
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            delay(25)
        }
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertEquals("local_user", vm.repository.activeOwnerId)
        val guestMsgs = vm.repository.getMessagesRawSync("local_user")
        assertTrue(
            "Guest DB must never contain Alice's in-flight message or AI reply",
            guestMsgs.none { it.text.contains("Kotlin coroutines", ignoreCase = true) || it.sender == "yuzin" }
        )
    }

    @Test
    fun `proactive notifications conceal sensitive contact numbers on lock screen publicVersion`() {
        ProactiveManager.postReminderNotification(
            context = app,
            reminderId = 42L,
            title = "Call Rahul Sharma",
            contactDisplayName = "Rahul Sharma",
            contactPhoneNumber = "9876543210"
        )
        ProactiveManager.postDailyBriefingNotification(
            context = app,
            summary = DailySummary(
                title = "Good Morning",
                dateFormatted = "Monday",
                summaryBody = "Private interview notes and personal tasks",
                reminders = emptyList(),
                tasks = emptyList(),
                followUps = emptyList(),
                calendarEvents = emptyList()
            )
        )

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifications = Shadows.shadowOf(nm).allNotifications
        assertEquals(2, notifications.size)

        val reminderNotif = notifications.first { it.extras.getString(Notification.EXTRA_TITLE)?.contains("Rahul") == true }
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, reminderNotif.visibility)
        assertNotNull(reminderNotif.publicVersion)
        val publicText = reminderNotif.publicVersion.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertFalse("Public lock-screen notification must hide phone number", publicText.contains("9876543210"))
        assertFalse("Public lock-screen notification must hide contact name", publicText.contains("Rahul"))
    }

    @Test
    fun `error diagnostics and privacy filter redact tokens API keys JWTs and emails`() {
        val rawErr = "HTTP 403 failed with Authorization: Bearer ya29.a0AfH6SM_secretToken123 key=AIzaSySecretKey_1234567890 jwt=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.sig user=alice@example.com"
        val redacted = MemoryPrivacyFilter.redactTechnicalError(rawErr)
        assertFalse(redacted.contains("ya29."))
        assertFalse(redacted.contains("AIzaSy"))
        assertFalse(redacted.contains("eyJhbGciOi"))
        assertFalse(redacted.contains("alice@example.com"))

        val aiDiag = GeminiApiService.classifyException(
            RuntimeException("429 quota exceeded for https://generativelanguage.googleapis.com/?key=AIzaSyAbcdef123456 token ya29.secret_oauth email=bob@test.org")
        )
        assertEquals(AiDiagnosticCode.QUOTA_EXCEEDED, aiDiag.code)
        assertFalse(aiDiag.technicalDetails.contains("AIzaSy"))
        assertFalse(aiDiag.technicalDetails.contains("ya29.secret_oauth"))
        assertFalse(aiDiag.technicalDetails.contains("bob@test.org"))

        val fsReport = FirestoreErrorHandler.handleFirestoreError(
            RuntimeException("Request failed with Bearer eyJaaa.bbb.ccc from user@domain.com"),
            OperationType.WRITE,
            "users/u1/notes/n1"
        )
        assertFalse(fsReport.structuredJson.contains("eyJaaa"))
        assertFalse(fsReport.structuredJson.contains("user@domain.com"))
    }

    @Test
    fun `call safety blocks dialer without contact verification and wake stop persists`() = runBlocking {
        // Without READ_CONTACTS permission, verifyContactStillAvailable returns PermissionRevoked
        val rem = ScheduledReminder(
            id = 99L,
            title = "Call Rahul",
            dueTimeEpochMillis = System.currentTimeMillis() + 60_000L,
            contactLookupUri = "content://contacts/lookup/abc/1",
            contactDisplayName = "Rahul",
            contactPhoneNumber = "9876543210"
        )
        val result = ContactLookupService.verifyContactStillAvailable(app, rem)
        assertTrue(result is ContactVerificationResult.PermissionRevoked)

        // Confirming due call without verification never opens ACTION_DIAL
        val vm = createVm()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val persistedRemId = repository.addReminder(
            title = "Call Rahul",
            dueTimeEpochMillis = System.currentTimeMillis() + 60_000L,
            ownerId = "local_user",
            contactLookupUri = "content://contacts/lookup/abc/1",
            contactDisplayName = "Rahul",
            contactPhoneNumber = "9876543210"
        )
        vm.triggerDueReminderPrompt(persistedRemId)
        val prompt = vm.dueCallReminderPrompt.value
        assertNotNull(prompt)
        assertFalse(prompt!!.isContactAvailable)

        vm.confirmDueCallNow()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val startedActivity = Shadows.shadowOf(app).nextStartedActivity
        assertNull("Must not fire ACTION_DIAL without verified contact & permission", startedActivity)

        // WakePhraseManager explicit stop persists and blocks auto-restart
        WakePhraseManager.setUserExplicitlyStopped(app, true)
        assertTrue(WakePhraseManager.isUserExplicitlyStopped(app))
        assertFalse(WakePhraseManager.startWakeService(app, userInitiated = false))
    }
}
