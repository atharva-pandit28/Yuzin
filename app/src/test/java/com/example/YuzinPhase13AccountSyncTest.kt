package com.example

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.*
import com.example.data.repository.YuzinRepository
import com.example.domain.account.*
import com.example.domain.proactive.ProactiveManager
import com.example.ui.screens.AccountAndSyncSection
import com.example.ui.screens.GuestMigrationDialog
import com.example.ui.screens.SyncConflictsDialog
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase13AccountSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    private class FakeCloudSyncTransport : CloudSyncTransport {
        var bundle = RemoteUserBundle()
        var failSyncWith: Exception? = null
        var deletionReportOverride: CloudDeletionReport? = null
        val uploadedNotes = mutableListOf<UserNote>()
        val uploadedMemories = mutableListOf<MemoryItem>()
        val uploadedReminders = mutableListOf<ScheduledReminder>()
        val uploadedSessions = mutableListOf<ConversationSession>()
        val uploadedMessages = mutableListOf<ConversationMessage>()
        val uploadedTasks = mutableListOf<UserTask>()
        val uploadedFollowUps = mutableListOf<ProactiveFollowUp>()
        val removedDevices = mutableListOf<String>()
        var deletedAllCalled = false

        override suspend fun fetchUserBundle(uid: String): Result<RemoteUserBundle> {
            failSyncWith?.let { return Result.failure(it) }
            return Result.success(bundle)
        }

        override suspend fun upsertRootAccount(
            uid: String,
            displayName: String,
            email: String,
            authProvider: String,
            activeNotificationDeviceId: String?
        ): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            return Result.success(Unit)
        }

        override suspend fun upsertProfileSettings(
            uid: String,
            snapshot: OwnerProfileSnapshot,
            deviceId: String
        ): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            return Result.success(Unit)
        }

        override suspend fun upsertSession(uid: String, session: ConversationSession, deviceId: String): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            uploadedSessions.add(session)
            return Result.success(Unit)
        }

        override suspend fun upsertMessage(uid: String, message: ConversationMessage, deviceId: String): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            uploadedMessages.add(message)
            return Result.success(Unit)
        }

        override suspend fun upsertMemory(uid: String, memory: MemoryItem, deviceId: String): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            uploadedMemories.add(memory)
            return Result.success(Unit)
        }

        override suspend fun upsertNote(uid: String, note: UserNote, deviceId: String): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            uploadedNotes.add(note)
            return Result.success(Unit)
        }

        override suspend fun upsertTask(uid: String, task: UserTask, deviceId: String): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            uploadedTasks.add(task)
            return Result.success(Unit)
        }

        override suspend fun upsertReminder(uid: String, reminder: ScheduledReminder, deviceId: String): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            uploadedReminders.add(reminder)
            return Result.success(Unit)
        }

        override suspend fun upsertFollowUp(uid: String, followUp: ProactiveFollowUp, deviceId: String): Result<Unit> {
            failSyncWith?.let { return Result.failure(it) }
            uploadedFollowUps.add(followUp)
            return Result.success(Unit)
        }

        override suspend fun registerDevice(uid: String, device: ConnectedDeviceInfo): Result<Unit> = Result.success(Unit)
        override suspend fun fetchDevices(uid: String): Result<List<ConnectedDeviceInfo>> = Result.success(bundle.devices)
        override suspend fun removeDevice(uid: String, deviceId: String): Result<Unit> {
            removedDevices.add(deviceId)
            return Result.success(Unit)
        }

        override suspend fun deleteAllUserCloudData(uid: String): CloudDeletionReport {
            deletedAllCalled = true
            return deletionReportOverride ?: CloudDeletionReport(deletedDocumentsCount = 12, failedCollections = emptyList())
        }

        override fun observeUserChanges(
            uid: String,
            onRemoteChange: () -> Unit,
            onListenerError: (String) -> Unit
        ): CloudSyncListenerRegistration = object : CloudSyncListenerRegistration {
            override fun remove() {}
        }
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
    fun `guest mode works offline without forced sign in and isolates per user data`() = runBlocking {
        repository.addMemory(MemoryItem(category = "Fact", content = "Guest loves stargazing"))
        repository.addNote("Guest Note", "Local-only draft")

        assertEquals("local_user", repository.activeOwnerId)
        assertEquals(1, repository.getAllMemoriesSync().size)
        assertEquals(1, repository.getAllNotesSync().size)
        assertEquals(SyncRecordStatus.LOCAL_ONLY, repository.getAllMemoriesSync().first().syncStatus)

        // Switch to signed-in user Alice -> guest records are NOT mixed in
        repository.switchActiveOwner("uid_alice", defaultDisplayName = "Alice", markNewAccountOnboarded = true)
        assertEquals(0, repository.getAllMemoriesSync().size)
        assertEquals(0, repository.getAllNotesSync().size)

        repository.addNote("Alice Note", "Cloud note")
        assertEquals(1, repository.getAllNotesSync().size)

        // Switch to Bob -> Alice's records are completely isolated
        repository.switchActiveOwner("uid_bob", defaultDisplayName = "Bob", markNewAccountOnboarded = true)
        assertEquals(0, repository.getAllNotesSync().size)

        // Switch back to Guest -> original guest data remains untouched
        repository.switchActiveOwner("local_user")
        assertEquals(1, repository.getAllMemoriesSync().size)
        assertEquals("Guest loves stargazing", repository.getAllMemoriesSync().first().content)
    }

    @Test
    fun `guest migration detects duplicates preserves relationships and is idempotent`() = runBlocking {
        val guestProfile = UserProfile(
            ownerId = "local_user",
            userName = "Atharva",
            aiNickname = "Zee",
            primaryLanguage = "Hinglish",
            isOnboardingCompleted = true
        )
        repository.saveUserProfile(guestProfile, markDirty = false)

        val sessId = repository.createNewSession("Guest Session", ownerId = "local_user")
        repository.insertMessage(sessId, "user", "Remind me to finish thesis", ownerId = "local_user")
        repository.addMemory(MemoryItem(category = "Goal", content = "Finish thesis", ownerId = "local_user"))
        repository.addNote("Duplicate Note", "Already in cloud", ownerId = "local_user")
        repository.addNote("Unique Guest Note", "Only local", ownerId = "local_user")
        val taskId = repository.addTask("Submit thesis PDF", ownerId = "local_user")
        val fuRes = repository.addFollowUp(
            title = "Check thesis advisor feedback",
            sourceSessionId = sessId,
            isUserApproved = true,
            ownerId = "local_user"
        )
        repository.markFollowUpConvertedToTask(fuRes.id, taskId)

        val fakeTransport = FakeCloudSyncTransport().apply {
            bundle = RemoteUserBundle(
                hasAccountDoc = true,
                preferences = RemotePreferencesBundle(
                    userName = "CloudAtharva",
                    aiNickname = "Yuzin",
                    primaryLanguage = "English",
                    onboardingCompleted = true,
                    clientUpdatedAt = 5000L,
                    updatedByDeviceId = "other_device"
                ),
                notes = listOf(
                    UserNote(
                        title = "Duplicate Note",
                        content = "Already in cloud",
                        ownerId = "uid_alice",
                        cloudId = "cloud_dup_note"
                    )
                )
            )
        }

        val engine = CloudSyncEngine(app, repository, fakeTransport, kotlinx.coroutines.CoroutineScope(kotlin.coroutines.EmptyCoroutineContext))
        val user = AuthState.SignedIn(uid = "uid_alice", email = "alice@example.com", displayName = "Alice")
        val summary = engine.analyzeGuestMigration(user).getOrThrow()

        assertTrue(summary.hasProfileConflict)
        assertEquals(1, summary.duplicateCount)
        assertEquals(2, summary.guestNotesCount)

        // Run migration keeping cloud profile via CloudSyncEngine (cloud-aware deduplication)
        val migrated1 = engine.executeGuestMigration(
            user = user,
            strategy = MigrationStrategy.MERGE_KEEP_CLOUD_PROFILE
        )
        assertTrue(migrated1 >= 6) // session, message, memory, unique note, task, follow-up (duplicate note skipped)

        // Verify duplicate note was skipped and relationships updated
        val aliceNotes = repository.getNotesRawSync("uid_alice")
        assertEquals(1, aliceNotes.size)
        assertEquals("Unique Guest Note", aliceNotes.first().title)

        val aliceFollowUps = repository.getFollowUpsRawSync("uid_alice")
        assertEquals(1, aliceFollowUps.size)
        assertTrue(aliceFollowUps.first().sourceSessionId.startsWith("guest_uid_alic_"))
        assertNotNull(aliceFollowUps.first().convertedTaskId)

        // Run migration a second time -> idempotent (0 new items)
        val migrated2 = engine.executeGuestMigration(
            user = user,
            strategy = MigrationStrategy.MERGE_KEEP_CLOUD_PROFILE
        )
        assertEquals(0, migrated2)
        engine.shutdown()
    }

    @Test
    fun `offline edits queue cleanly and sync automatically when online`() = runBlocking {
        repository.switchActiveOwner("uid_alice", markNewAccountOnboarded = true)
        val fakeTransport = FakeCloudSyncTransport()
        val engine = CloudSyncEngine(app, repository, fakeTransport, kotlinx.coroutines.CoroutineScope(kotlin.coroutines.EmptyCoroutineContext))
        engine.setNetworkOnlineForTest(false)

        repository.addNote("Offline Idea", "Written on airplane")
        val user = AuthState.SignedIn(uid = "uid_alice", email = "alice@example.com", displayName = "Alice")

        val offlineSummary = engine.syncForAccount(user).getOrThrow()
        assertEquals(CloudSyncState.OFFLINE, offlineSummary.state)
        assertEquals(1, offlineSummary.pendingChangesCount)
        assertEquals(0, fakeTransport.uploadedNotes.size)

        // Network returns
        engine.setNetworkOnlineForTest(true)
        val onlineSummary = engine.syncForAccount(user).getOrThrow()
        assertEquals(CloudSyncState.SYNCED, onlineSummary.state)
        assertEquals(0, onlineSummary.pendingChangesCount)
        assertEquals(1, fakeTransport.uploadedNotes.size)
        assertEquals("Offline Idea", fakeTransport.uploadedNotes.first().title)
        engine.shutdown()
    }

    @Test
    fun `conflict detection persists conflict and resolves keep local or keep cloud`() = runBlocking {
        repository.switchActiveOwner("uid_alice", markNewAccountOnboarded = true)
        val cloudId = "note_shared_1"
        repository.upsertSyncedNote(
            UserNote(
                title = "Initial Title",
                content = "Base content",
                createdAt = 1000L,
                updatedAt = 2000L,
                ownerId = "uid_alice",
                cloudId = cloudId,
                syncStatus = SyncRecordStatus.SYNCED,
                updatedByDeviceId = "dev_a"
            )
        )
        // Local edit makes it PENDING_UPLOAD
        val localNote = repository.getNotesRawSync("uid_alice").first()
        repository.updateNote(localNote.copy(title = "Local Phone Title", content = "Edited on phone"))

        // Another device edited the same note in cloud
        val fakeTransport = FakeCloudSyncTransport().apply {
            bundle = RemoteUserBundle(
                notes = listOf(
                    UserNote(
                        title = "Tablet Cloud Title",
                        content = "Edited on tablet",
                        createdAt = 1000L,
                        updatedAt = 9000L,
                        ownerId = "uid_alice",
                        cloudId = cloudId,
                        syncStatus = SyncRecordStatus.SYNCED,
                        updatedByDeviceId = "other_tablet_device"
                    )
                )
            )
        }
        val engine = CloudSyncEngine(app, repository, fakeTransport, kotlinx.coroutines.CoroutineScope(kotlin.coroutines.EmptyCoroutineContext))
        engine.setNetworkOnlineForTest(true)
        val user = AuthState.SignedIn(uid = "uid_alice", email = "alice@example.com", displayName = "Alice")

        engine.syncForAccount(user).getOrThrow()
        val conflicts = repository.getConflictsSync("uid_alice")
        assertEquals(1, conflicts.size)
        assertEquals("NOTE", conflicts.first().entityType)

        // Resolve keeping cloud
        engine.resolveConflict(conflicts.first(), ConflictChoice.KEEP_CLOUD, user).getOrThrow()
        assertTrue(repository.getConflictsSync("uid_alice").isEmpty())
        val resolvedNote = repository.getNotesRawSync("uid_alice").first()
        assertEquals("Tablet Cloud Title", resolvedNote.title)
        assertEquals("Edited on tablet", resolvedNote.content)
        engine.shutdown()
    }

    @Test
    fun `multi device reminder convergence skips duplicate alarm when already delivered on another device`() = runBlocking {
        repository.switchActiveOwner("uid_alice", markNewAccountOnboarded = true)
        val futureDue = System.currentTimeMillis() + 3_600_000L
        val remId = "rem_shared_1"
        repository.upsertSyncedReminder(
            ScheduledReminder(
                title = "Take vitamins",
                dueTimeEpochMillis = futureDue,
                ownerId = "uid_alice",
                cloudId = remId,
                syncStatus = SyncRecordStatus.SYNCED
            )
        )

        val fakeTransport = FakeCloudSyncTransport().apply {
            bundle = RemoteUserBundle(
                reminders = listOf(
                    ScheduledReminder(
                        title = "Take vitamins",
                        dueTimeEpochMillis = futureDue,
                        deliveredAt = System.currentTimeMillis() - 1000L,
                        deliveredByDeviceId = "other_device_xyz",
                        status = "DELIVERED",
                        ownerId = "uid_alice",
                        cloudId = remId,
                        updatedAt = System.currentTimeMillis(),
                        syncStatus = SyncRecordStatus.SYNCED,
                        updatedByDeviceId = "other_device_xyz"
                    )
                )
            )
        }
        val engine = CloudSyncEngine(app, repository, fakeTransport, kotlinx.coroutines.CoroutineScope(kotlin.coroutines.EmptyCoroutineContext))
        engine.setNetworkOnlineForTest(true)
        val user = AuthState.SignedIn(uid = "uid_alice", email = "alice@example.com", displayName = "Alice")
        engine.syncForAccount(user).getOrThrow()

        val converged = repository.getRemindersRawSync("uid_alice").first()
        assertNotNull(converged.deliveredAt)
        val alarmResult = ProactiveManager.scheduleReminderAlarm(app, converged)
        assertFalse(alarmResult.scheduled)
        engine.shutdown()
    }

    @Test
    fun `account deletion handles partial cloud failure safely and succeeds cleanly when complete`() = runBlocking {
        val vm = createVm()
        val fakeTransport = FakeCloudSyncTransport()
        vm.cloudSyncEngine.transport = fakeTransport
        val signedIn = AuthState.SignedIn(uid = "uid_del_1", email = "del@example.com", displayName = "Del User")
        vm.authManager.setSignedInForTest(signedIn)
        vm.repository.switchActiveOwner(signedIn.uid, markNewAccountOnboarded = true)
        vm.repository.addNote("User Note", "Should be purged on deletion", ownerId = signedIn.uid)

        // 1. Simulate partial cloud failure -> must surface PartialFailure and NOT wipe auth state
        fakeTransport.deletionReportOverride = CloudDeletionReport(
            deletedDocumentsCount = 4,
            failedCollections = listOf("memories"),
            errorMessage = "Network dropped on memories"
        )
        vm.deleteAccountAndData(null)
        kotlinx.coroutines.delay(150)
        assertTrue(vm.accountDeletionState.value is AccountDeletionState.PartialFailure)
        assertTrue(vm.authState.value is AuthState.SignedIn)

        // 2. Retry complete deletion (with mocked auth deletion via reflection on authManager backend)
        fakeTransport.deletionReportOverride = CloudDeletionReport(deletedDocumentsCount = 5, failedCollections = emptyList())
        val backendField = AuthManager::class.java.getDeclaredField("backend")
        backendField.isAccessible = true
        backendField.set(vm.authManager, object : AuthBackend {
            override fun currentSignedInUser(): AuthState.SignedIn? = null
            override suspend fun signInWithGoogleIdToken(idToken: String) = AuthActionResult.Cancelled
            override suspend fun reauthenticateWithGoogleIdToken(idToken: String) = FirebaseDeleteResult.Deleted
            override suspend fun signOutFirebase() {}
            override suspend fun deleteCurrentFirebaseUser() = FirebaseDeleteResult.Deleted
        })

        vm.deleteAccountAndData(null)
        val deadline = System.currentTimeMillis() + 4000L
        while (vm.accountDeletionState.value !is AccountDeletionState.Completed && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            kotlinx.coroutines.delay(50)
        }
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(AccountDeletionState.Completed, vm.accountDeletionState.value)
        assertEquals(AuthState.Guest, vm.authState.value)
        assertEquals("local_user", vm.repository.activeOwnerId)
        assertTrue(vm.repository.getNotesRawSync("uid_del_1").isEmpty())
    }

    @Test
    fun `room migration 11 to 12 preserves all existing guest records with sync metadata`() {
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory()
            .create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(app)
                    .name(null)
                    .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE user_profile (id INTEGER PRIMARY KEY NOT NULL, userName TEXT NOT NULL DEFAULT 'Friend', aiNickname TEXT NOT NULL DEFAULT 'Yuzin', primaryLanguage TEXT NOT NULL DEFAULT 'English', secondaryLanguages TEXT NOT NULL DEFAULT '', voiceGender TEXT NOT NULL DEFAULT 'Neutral', voiceName TEXT NOT NULL DEFAULT '', speakingSpeed REAL NOT NULL DEFAULT 1.0, speakingPitch REAL NOT NULL DEFAULT 1.0, autoSpeakResponse INTEGER NOT NULL DEFAULT 1, spokenResponseEnabled INTEGER NOT NULL DEFAULT 1, interruptWhileSpeaking INTEGER NOT NULL DEFAULT 1, isOnboardingCompleted INTEGER NOT NULL DEFAULT 0, currentPresetName TEXT NOT NULL DEFAULT '', interests TEXT NOT NULL DEFAULT '', wakeWordEnabled INTEGER NOT NULL DEFAULT 0, wakeWordPhrase TEXT NOT NULL DEFAULT 'Hey Yuzin', memoryEnabled INTEGER NOT NULL DEFAULT 1, ttsEngineMode TEXT NOT NULL DEFAULT 'NEURAL_CLOUD')")
                            db.execSQL("CREATE TABLE conversation_sessions (sessionId TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, summary TEXT NOT NULL, lastUpdated INTEGER NOT NULL)")
                            db.execSQL("CREATE TABLE conversation_messages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sessionId TEXT NOT NULL, sender TEXT NOT NULL, text TEXT NOT NULL, timestamp INTEGER NOT NULL, memoryExtracted TEXT NOT NULL DEFAULT '', isResearched INTEGER NOT NULL DEFAULT 0, researchSourcesJson TEXT NOT NULL DEFAULT '', researchStatus TEXT NOT NULL DEFAULT 'NONE')")
                            db.execSQL("CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, category TEXT NOT NULL, content TEXT NOT NULL, confidence TEXT NOT NULL, layer TEXT NOT NULL, timestamp INTEGER NOT NULL, sourceContext TEXT NOT NULL DEFAULT '', lastAccessedAt INTEGER NOT NULL)")
                            db.execSQL("INSERT INTO user_profile (id, userName, isOnboardingCompleted) VALUES (1, 'LegacyUser', 1)")
                            db.execSQL("INSERT INTO conversation_sessions (sessionId, title, summary, lastUpdated) VALUES ('s1', 'Legacy Chat', '', 12345)")
                            db.execSQL("INSERT INTO conversation_messages (sessionId, sender, text, timestamp) VALUES ('s1', 'user', 'Hello Yuzin', 12345)")
                            db.execSQL("INSERT INTO memories (category, content, confidence, layer, timestamp, lastAccessedAt) VALUES ('Fact', 'Likes tea', 'Confirmed', 'SEMANTIC', 12345, 12345)")
                        }
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                    })
                    .build()
            )
        val rawDb = helper.writableDatabase
        AppDatabase.MIGRATION_1_2.migrate(rawDb)
        AppDatabase.MIGRATION_2_3.migrate(rawDb)
        AppDatabase.MIGRATION_3_4.migrate(rawDb)
        AppDatabase.MIGRATION_4_5.migrate(rawDb)
        AppDatabase.MIGRATION_5_6.migrate(rawDb)
        AppDatabase.MIGRATION_6_7.migrate(rawDb)
        AppDatabase.MIGRATION_7_8.migrate(rawDb)
        AppDatabase.MIGRATION_8_9.migrate(rawDb)
        AppDatabase.MIGRATION_9_10.migrate(rawDb)
        AppDatabase.MIGRATION_10_11.migrate(rawDb)
        AppDatabase.MIGRATION_11_12.migrate(rawDb)

        rawDb.query("SELECT userName, ownerId FROM user_profile WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("LegacyUser", c.getString(0))
            assertEquals("local_user", c.getString(1))
        }
        rawDb.query("SELECT cloudId, ownerId, syncStatus, isDeleted FROM memories").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.getString(0).isNotBlank())
            assertEquals("local_user", c.getString(1))
            assertEquals("LOCAL_ONLY", c.getString(2))
            assertEquals(0, c.getInt(3))
        }
        rawDb.query("SELECT count(*) FROM owner_profiles").use { c ->
            assertTrue(c.moveToFirst())
        }
        rawDb.query("SELECT count(*) FROM sync_conflicts").use { c ->
            assertTrue(c.moveToFirst())
        }
        rawDb.close()
    }

    @Test
    fun `ui guest mode account section and migration and conflict dialogs respond accurately`() {
        var clickedSignIn = false
        var selectedStrategy: MigrationStrategy? = null
        var selectedConflictChoice: ConflictChoice? = null

        val sampleMigration = GuestMigrationSummary(
            targetUid = "uid_123",
            targetEmail = "user@example.com",
            targetDisplayName = "Test User",
            guestSessionsCount = 2,
            guestMessagesCount = 5,
            guestMemoriesCount = 3,
            guestNotesCount = 1,
            guestTasksCount = 1,
            guestRemindersCount = 1,
            guestFollowUpsCount = 0,
            cloudExistingRecordsCount = 4,
            duplicateCount = 1,
            hasProfileConflict = true,
            localProfileSummary = "Atharva • Zee",
            cloudProfileSummary = "Atharva • Yuzin"
        )

        val sampleConflict = SyncConflictEntity(
            conflictId = "notes:n1",
            ownerId = "uid_123",
            entityType = "NOTE",
            cloudId = "n1",
            title = "Note: Shopping List",
            localSummary = "Milk, Bread",
            cloudSummary = "Milk, Coffee",
            localUpdatedAt = 5000L,
            cloudUpdatedAt = 6000L,
            cloudPayloadJson = "{}"
        )

        val showMigrationDialog = mutableStateOf(false)
        val showConflictsDialog = mutableStateOf(false)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                AccountAndSyncSection(
                    authState = AuthState.Guest,
                    syncSummary = SyncStatusSummary(state = CloudSyncState.LOCAL_ONLY),
                    connectedDevices = emptyList(),
                    conflicts = emptyList(),
                    accountStatusMessage = null,
                    isNetworkOnline = true,
                    onSignInWithGoogle = { clickedSignIn = true },
                    onSyncNow = {},
                    onReviewGuestMigration = {},
                    onReviewConflicts = {},
                    onRemoveDevice = {},
                    onExportAccountJson = {},
                    onRequestSignOut = {},
                    onRequestDeleteAccount = {},
                    onDismissStatusMessage = {}
                )
                if (showMigrationDialog.value) {
                    GuestMigrationDialog(
                        summary = sampleMigration,
                        isMigrating = false,
                        onSelectStrategy = { selectedStrategy = it }
                    )
                }
                if (showConflictsDialog.value) {
                    SyncConflictsDialog(
                        conflicts = listOf(sampleConflict),
                        onResolveConflict = { _, choice -> selectedConflictChoice = choice },
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account_google_signin_btn").assertIsDisplayed().performClick()
        assertTrue(clickedSignIn)

        showMigrationDialog.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Merge Guest Data?").assertIsDisplayed()
        composeRule.onNodeWithTag("migrate_keep_cloud_profile_btn").performScrollTo().performClick()
        assertEquals(MigrationStrategy.MERGE_KEEP_CLOUD_PROFILE, selectedStrategy)

        showMigrationDialog.value = false
        showConflictsDialog.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("conflict_keep_cloud_notes:n1").performClick()
        assertEquals(ConflictChoice.KEEP_CLOUD, selectedConflictChoice)
    }
}
