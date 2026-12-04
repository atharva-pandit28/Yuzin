package com.example

import android.app.AlarmManager
import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import java.io.File
import com.example.data.model.AuthState
import com.example.data.model.MemoryItem
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ReminderReceiver
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.wake.WakePhraseManager
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckStatusTracker
import com.example.util.SafeDiagnosticsCollector
import com.example.util.configureAppCheck
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase16AcceptanceAndDiagnosticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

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
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15,
                AppDatabase.MIGRATION_15_16
            )
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
        WakePhraseManager.updateStatus(WakeServiceStatus.DISABLED)
    }

    @After
    fun tearDown() {
        WakePhraseManager.updateStatus(WakeServiceStatus.DISABLED)
        createdViewModels.forEach { vm ->
            try {
                vm.cancelForTest()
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
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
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
    fun `safe diagnostics report includes required health fields and never leaks PII or secrets`() = runBlocking<Unit> {
        val vm = createVm()
        repeat(20) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.currentSessionId.value.isNotBlank()) return@repeat
            delay(40)
        }
        val sessionId = vm.currentSessionId.value

        // Seed sensitive user data across messages, memories, contact-linked reminders, and error text
        repository.insertMessage(sessionId, "user", "Meet Dr. Mehta at 42 Baker Street tomorrow")
        repository.addMemory(MemoryItem(category = "Private", content = "Bank PIN hint: 9981 Baker Street"))
        repository.addReminder(
            title = "Call Rahul Sharma",
            dueTimeEpochMillis = System.currentTimeMillis() + 600_000L,
            ownerId = repository.activeOwnerId,
            contactDisplayName = "Rahul Sharma",
            contactPhoneNumber = "0189928637"
        )

        // Simulate an error containing sensitive PII to verify strict category-only classification
        val errorField = YuzinViewModel::class.java.getDeclaredField("_errorMessage")
        errorField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val errorFlow = errorField.get(vm) as MutableStateFlow<String?>
        errorFlow.value = "Network failure contacting server for alice@example.com token AIzaSyFakeSecret999 uid_secret_42"

        // Wait for live Room reminder & error observer emissions
        vm.refreshSafeDiagnostics()
        repeat(30) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.safeDiagnostics.value.pendingRemindersCount == 1 &&
                vm.safeDiagnostics.value.lastErrorCategory == "NETWORK_UNAVAILABLE"
            ) return@repeat
            delay(40)
            vm.refreshSafeDiagnostics()
        }

        val snapshot = vm.safeDiagnostics.value
        val report = vm.buildSafeDiagnosticsReport()

        assertEquals(BuildConfig.APPLICATION_ID, snapshot.packageId)
        assertEquals(BuildConfig.VERSION_NAME, snapshot.appVersionName)
        assertEquals(BuildConfig.VERSION_CODE, snapshot.appVersionCode)
        assertEquals(1, snapshot.pendingRemindersCount)
        assertEquals("NETWORK_UNAVAILABLE", snapshot.lastErrorCategory)
        assertNotNull(snapshot.lastErrorTimestampMillis)

        // Required diagnostic headings present
        assertTrue(report.contains("=== YUZIN SAFE DEVICE DIAGNOSTICS ==="))
        assertTrue(report.contains("[Permissions & Notifications]"))
        assertTrue(report.contains("[Voice & Wake Service]"))
        assertTrue(report.contains("[Reminders & Timers]"))
        assertTrue(report.contains("[Firebase, App Check & Sync]"))
        assertTrue(report.contains("[Last Error Summary]"))
        assertTrue(report.contains("Category: NETWORK_UNAVAILABLE"))

        // Sensitive strings strictly absent
        listOf(
            "Dr. Mehta",
            "Baker Street",
            "9981",
            "Rahul Sharma",
            "0189928637",
            "alice@example.com",
            "AIzaSyFakeSecret999",
            "uid_secret_42"
        ).forEach { forbidden ->
            assertFalse("Safe diagnostics leaked sensitive content: $forbidden", report.contains(forbidden))
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h891dp")
    fun `diagnostics screen renders safe diagnostics card and copy button exports redacted report`() = runBlocking<Unit> {
        val vm = createVm()
        delay(150)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                DiagnosticsScreen(viewModel = vm, onBack = {})
            }
        }

        composeRule.onNodeWithTag("safe_diagnostics_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("copy_safe_diagnostics_btn").performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()

        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copied.contains("=== YUZIN SAFE DEVICE DIAGNOSTICS ==="))
        assertTrue(copied.contains(BuildConfig.APPLICATION_ID))
    }

    @Test
    fun `due call reminder never auto-dials and requires explicit user confirmation`() = runBlocking<Unit> {
        val vm = createVm()
        delay(100)

        val reminderId = repository.addReminder(
            title = "Call Rahul Sharma",
            dueTimeEpochMillis = System.currentTimeMillis() - 1000L,
            category = "CALL",
            ownerId = repository.activeOwnerId,
            contactLookupUri = null,
            contactDisplayName = "Rahul Sharma",
            contactPhoneNumber = "0189928637"
        )

        Shadows.shadowOf(app).clearNextStartedActivities()
        vm.triggerDueReminderPrompt(reminderId)
        repeat(25) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.dueCallReminderPrompt.value != null) return@repeat
            delay(40)
        }

        // Prompt shown, ZERO dial/call intent fired automatically
        assertNotNull(vm.dueCallReminderPrompt.value)
        assertNull("Reminder must never auto-dial without confirmation", Shadows.shadowOf(app).peekNextStartedActivity())

        // Explicit user confirmation opens ACTION_DIAL (reviewable before call), never silent ACTION_CALL
        vm.confirmDueCallNow()
        var dialIntent: Intent? = null
        repeat(40) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            dialIntent = Shadows.shadowOf(app).peekNextStartedActivity()
            if (dialIntent != null && vm.dueCallReminderPrompt.value == null) return@repeat
            delay(40)
        }
        assertNotNull(dialIntent)
        assertEquals(Intent.ACTION_DIAL, dialIntent!!.action)
        assertEquals("tel:0189928637", dialIntent!!.dataString)
    }

    @Test
    fun `boot rescheduling deduplicates reminders and preserves owner isolation`() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        // Owner A active reminder
        val ownerAId = "uid_owner_a"
        repository.switchActiveOwner(ownerAId, defaultDisplayName = "Owner A", markNewAccountOnboarded = true)
        val activeReminderId = repository.addReminder(
            title = "Owner A active reminder",
            dueTimeEpochMillis = now + 300_000L,
            ownerId = ownerAId
        )
        // Owner A completed reminder (should NOT be scheduled)
        val completedId = db.reminderDao().insertReminder(
            ScheduledReminder(
                ownerId = ownerAId,
                title = "Owner A completed",
                dueTimeEpochMillis = now + 400_000L,
                isCompleted = true,
                status = "COMPLETED"
            )
        )
        // Owner B active reminder (isolated from Owner A)
        val otherOwnerId = repository.addReminder(
            title = "Owner B private reminder",
            dueTimeEpochMillis = now + 500_000L,
            ownerId = "uid_owner_b"
        )

        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm: ShadowAlarmManager = Shadows.shadowOf(alarmManager)

        // Simulate repeated system broadcasts (BOOT_COMPLETED then MY_PACKAGE_REPLACED)
        ReminderReceiver.handleSystemBroadcast(app, repository, Intent.ACTION_BOOT_COMPLETED)
        ReminderReceiver.handleSystemBroadcast(app, repository, Intent.ACTION_MY_PACKAGE_REPLACED)

        val scheduledIds = shadowAlarm.scheduledAlarms.mapNotNull { alarm ->
            Shadows.shadowOf(alarm.operation).savedIntent?.getLongExtra(ProactiveManager.EXTRA_REMINDER_ID, -1L)
        }
        assertEquals("Active reminder must appear exactly once after repeated boot/replace", 1, scheduledIds.count { it == activeReminderId })
        assertFalse("Completed reminder must not be scheduled", scheduledIds.contains(completedId))
        assertFalse("Other owner's reminder must not be scheduled", scheduledIds.contains(otherOwnerId))
    }

    @Test
    fun `app check status tracker never exposes raw debug tokens and separates debug provider`() {
        val secretIntent = Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", "SUPER_SECRET_DEBUG_TOKEN_12345")
        configureAppCheck(app, secretIntent)

        val status = AppCheckStatusTracker.latestStatus
        assertTrue(status.configuredAtMillis > 0L)

        val snapshot = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(),
            authState = AuthState.SignedIn("secret_uid_999", "Secret User", "secret@example.com", "google.com"),
            syncSummary = SyncStatusSummary(),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.DISABLED,
            pendingRemindersCount = 0,
            activeTimersCount = 0,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null
        )
        val report = snapshot.formatHumanReadableReport()
        assertFalse(report.contains("SUPER_SECRET_DEBUG_TOKEN_12345"))
        assertFalse(report.contains("secret_uid_999"))
        assertFalse(report.contains("secret@example.com"))
        assertTrue(report.contains("Auth Mode: SIGNED_IN"))
    }

    @Test
    fun `room migration chain covers versions 1 through 16 sequentially and preserves existing data`() = runBlocking<Unit> {
        val migrations = listOf(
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
        assertEquals(15, migrations.size)
        for (i in migrations.indices) {
            assertEquals(i + 1, migrations[i].startVersion)
            assertEquals(i + 2, migrations[i].endVersion)
        }
        val writableDb = db.openHelper.writableDatabase
        assertEquals(16, writableDb.version)

        // Verify fresh Room database creation via AppDatabase.getInstance works at v16
        clearAppDatabaseSingleton()
        val prodDb = AppDatabase.getInstance(app)
        try {
            assertEquals(16, prodDb.openHelper.readableDatabase.version)
            val prodTables = mutableSetOf<String>()
            prodDb.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
                while (c.moveToNext()) prodTables.add(c.getString(0))
            }
            assertTrue("memories" in prodTables)
            assertTrue("knowledge_documents" in prodTables)
            assertTrue("behaviour_examples" in prodTables)
            assertTrue("conversation_feedback" in prodTables)
        } finally {
            prodDb.close()
            clearAppDatabaseSingleton()
            installDatabaseSingletonForTests(db)
        }

        // Verify v15 -> v16 upgrade preserves existing rows and creates Phase 27 tables + indexes
        val dbFile = File(app.cacheDir, "phase16_v15_to_v16_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                    override fun onCreate(sqlDb: SupportSQLiteDatabase) {
                        sqlDb.execSQL("CREATE TABLE IF NOT EXISTS memories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, category TEXT NOT NULL, content TEXT NOT NULL, createdAt INTEGER NOT NULL, ownerId TEXT NOT NULL DEFAULT 'local_user', cloudId TEXT NOT NULL DEFAULT '', syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY', isDeleted INTEGER NOT NULL DEFAULT 0, updatedAt INTEGER NOT NULL DEFAULT 0, updatedByDeviceId TEXT NOT NULL DEFAULT '')")
                        sqlDb.execSQL("INSERT INTO memories (category, content, createdAt, ownerId) VALUES ('Identity', 'Prefers concise answers', 12345, 'uid_mig')")
                    }
                    override fun onUpgrade(sqlDb: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        try {
            val legacyDb = helper.writableDatabase
            AppDatabase.MIGRATION_15_16.migrate(legacyDb)
            val tables = mutableSetOf<String>()
            legacyDb.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
                while (c.moveToNext()) tables.add(c.getString(0))
            }
            assertTrue("conversation_feedback" in tables)
            assertTrue("behaviour_examples" in tables)
            assertTrue("behaviour_datasets" in tables)
            assertTrue("behaviour_privacy_consent" in tables)
            legacyDb.query("SELECT content FROM memories WHERE ownerId = 'uid_mig'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Prefers concise answers", c.getString(0))
            }
            legacyDb.close()
        } finally {
            helper.close()
            if (dbFile.exists()) dbFile.delete()
        }
    }
}
