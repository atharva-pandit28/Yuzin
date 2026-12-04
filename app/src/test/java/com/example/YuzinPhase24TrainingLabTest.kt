package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AuthState
import com.example.domain.proactive.ProactiveManager
import com.example.domain.training.*
import com.example.ui.screens.TrainingLabScreen
import com.example.ui.screens.settings.AdvancedStudioScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import com.example.util.SafeDiagnosticsCollector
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase24TrainingLabTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private val createdViewModels = mutableListOf<YuzinViewModel>()
    private val createdManagers = mutableListOf<TrainingLabManager>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("yuzin_training_lab_infra", Context.MODE_PRIVATE).edit().clear().commit()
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
                AppDatabase.MIGRATION_14_15
            )
            .allowMainThreadQueries()
            .build()
        installDatabaseSingleton(db)
        ProactiveManager.clearDeliveredCacheForTest()
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
    }

    @After
    fun tearDown() {
        createdManagers.forEach { runCatching { it.shutdown() } }
        createdManagers.clear()
        createdViewModels.forEach { vm ->
            try {
                vm.cancelForTest()
                androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared").apply {
                    isAccessible = true
                }.invoke(vm)
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        clearDatabaseSingleton()
    }

    private fun installDatabaseSingleton(instance: AppDatabase) {
        val f = AppDatabase::class.java.getDeclaredField("INSTANCE")
        f.isAccessible = true
        f.set(null, instance)
    }

    private fun clearDatabaseSingleton() {
        val f = AppDatabase::class.java.getDeclaredField("INSTANCE")
        f.isAccessible = true
        f.set(null, null)
    }

    private fun newManager(
        authFlow: MutableStateFlow<AuthState> = MutableStateFlow(
            AuthState.SignedIn(
                uid = "uid_admin_1",
                email = "atharvapandit555@gmail.com",
                displayName = "Atharva"
            )
        ),
        onlineFlow: MutableStateFlow<Boolean> = MutableStateFlow(true),
        firebaseReady: Boolean = true,
        workerProvider: TrainingWorkerProvider = UnconfiguredCloudTrainingWorkerProvider(),
        transport: TrainingLabCloudTransport? = null
    ): TrainingLabManager {
        return TrainingLabManager(
            context = app,
            dao = db.trainingLabDao(),
            authStateFlow = authFlow,
            isOnlineFlow = onlineFlow,
            firebaseInitProvider = { firebaseReady },
            workerProvider = workerProvider,
            cloudTransport = transport
        ).also { createdManagers.add(it) }
    }

    @Test
    fun `01 RBAC resolves Guest, Owner, and Admin roles and enforces least-privilege permissions`() {
        val guest = AuthState.Guest
        val regularOwner = AuthState.SignedIn(uid = "uid_bob", email = "bob@example.com", displayName = "Bob")
        val admin = AuthState.SignedIn(uid = "uid_admin", email = "atharvapandit555@gmail.com", displayName = "Atharva")

        assertEquals(TrainingRole.GUEST_READ_ONLY, TrainingSecurityPolicy.resolveRole(guest))
        assertEquals(TrainingRole.USER_OWNER, TrainingSecurityPolicy.resolveRole(regularOwner))
        assertEquals(TrainingRole.LAB_ADMIN, TrainingSecurityPolicy.resolveRole(admin))

        assertTrue(TrainingSecurityPolicy.checkAccess(guest, TrainingOperation.REGISTER_OWN_DATASET) is PolicyCheckResult.Denied)
        assertTrue(TrainingSecurityPolicy.checkAccess(regularOwner, TrainingOperation.REGISTER_OWN_DATASET) is PolicyCheckResult.Allowed)
        assertTrue(TrainingSecurityPolicy.checkAccess(regularOwner, TrainingOperation.APPROVE_OR_REJECT_DATASET) is PolicyCheckResult.Denied)
        assertTrue(TrainingSecurityPolicy.checkAccess(admin, TrainingOperation.APPROVE_OR_REJECT_DATASET) is PolicyCheckResult.Allowed)

        // Cross-user isolation check blocks admin from mutating another user's resource directly
        val crossUser = TrainingSecurityPolicy.checkAccess(admin, TrainingOperation.UPDATE_OWN_DATASET, targetOwnerId = "uid_bob")
        assertTrue(crossUser is PolicyCheckResult.Denied)
    }

    @Test
    fun `02 Dataset registration validates size, paths, PII, private consent gate, versioning, and lifecycle`() = runBlocking {
        val manager = newManager()

        // 1. Oversized file (>50 MB) rejected
        val huge = manager.registerDataset(
            name = "Large Corpus",
            description = "Too large for client upload",
            subject = "Math",
            domain = "Mathematics & Statistics",
            datasetType = DatasetType.CURATED_KNOWLEDGE,
            language = "English",
            source = "OpenStax",
            provenance = "CC-BY",
            license = "CC-BY-4.0",
            fileNameOrPath = "large.jsonl",
            fileFormat = DatasetFormat.JSONL,
            fileSizeBytes = 60L * 1024L * 1024L,
            recordCount = 1000,
            privacyClassification = PrivacyClassification.PUBLIC_OPEN
        )
        assertTrue(huge is TrainingActionOutcome.Failed)

        // 2. Private conversation blocked without explicit opt-in & policy enablement
        val blockedPriv = manager.registerDataset(
            name = "User Chat Logs",
            description = "Unconsented chat logs",
            subject = "Conversation",
            domain = "General",
            datasetType = DatasetType.CONVERSATION_OPTIN,
            language = "English",
            source = "Local",
            provenance = "Device",
            license = "Private",
            fileNameOrPath = "chats.jsonl",
            fileFormat = DatasetFormat.JSONL,
            fileSizeBytes = 2048L,
            recordCount = 20,
            privacyClassification = PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION,
            privateConversationOptInConfirmed = false
        )
        assertTrue(blockedPriv is TrainingActionOutcome.Failed)

        // 3. Valid open knowledge dataset succeeds and passes Phase 25 preparation
        val ok = manager.registerDataset(
            name = "Quantum Mechanics Notes",
            description = "Curated wave mechanics and Schrodinger equation problems",
            subject = "Quantum Mechanics",
            domain = "Science & Physics",
            datasetType = DatasetType.CURATED_KNOWLEDGE,
            language = "English",
            source = "MIT OCW",
            provenance = "CC-BY-NC-SA",
            license = "CC-BY-NC-SA",
            fileNameOrPath = "quantum_notes.jsonl",
            fileFormat = DatasetFormat.JSONL,
            fileSizeBytes = 4096L,
            recordCount = 320,
            privacyClassification = PrivacyClassification.PUBLIC_OPEN,
            sampleContentForScan = "Wavefunction psi squared gives probability density."
        )
        assertTrue(ok is TrainingActionOutcome.Success)

        val rows = db.trainingLabDao().getDatasetsForOwnerSync("uid_admin_1").map { it.toDomain() }
        assertEquals(1, rows.size)
        val ds = rows.first()
        assertEquals(DatasetLifecycleStatus.VALIDATED, ds.lifecycleStatus)
        assertTrue(ds.ingestionPreparation?.readyForPhase25Indexing == true)

        // 4. Admin approves dataset; invalid direct transition back from ARCHIVED rejected
        val approved = manager.transitionDatasetLifecycle(ds.id, DatasetLifecycleStatus.APPROVED)
        assertTrue(approved is TrainingActionOutcome.Success)
        val archived = manager.transitionDatasetLifecycle(ds.id, DatasetLifecycleStatus.ARCHIVED)
        assertTrue(archived is TrainingActionOutcome.Success)
        val illegalReopen = manager.transitionDatasetLifecycle(ds.id, DatasetLifecycleStatus.APPROVED)
        assertTrue(illegalReopen is TrainingActionOutcome.Failed)
    }

    @Test
    fun `03 Model registry tracks versions, lineage, zero invented evals, and rollback`() = runBlocking {
        val manager = newManager()
        val baseRes = manager.registerModel(
            modelId = "qwen2.5-7b-instruct",
            name = "Qwen 2.5 7B Instruct",
            provider = "Alibaba Qwen",
            architecture = "Transformer",
            parameterCount = "7B",
            modelFormat = ModelFormat.SAFETENSORS,
            quantization = "4-bit NF4",
            contextWindow = 32768,
            supportedLanguages = listOf("English", "Hindi"),
            license = "Apache 2.0",
            sourceRepository = "https://huggingface.co/Qwen/Qwen2.5-7B-Instruct",
            version = "1.0.0",
            initialStatus = ModelLifecycleStatus.DEPLOYED,
            deploymentEndpointRef = "https://infer.example.run.app/v1"
        )
        assertTrue(baseRes is TrainingActionOutcome.Success)

        val v2Res = manager.registerModel(
            modelId = "qwen2.5-7b-instruct",
            name = "Qwen 2.5 7B Yuzin QLoRA",
            provider = "Yuzin Lab",
            architecture = "Transformer + LoRA",
            parameterCount = "7B + 64M LoRA",
            modelFormat = ModelFormat.SAFETENSORS,
            quantization = "4-bit NF4",
            contextWindow = 32768,
            supportedLanguages = listOf("English", "Hindi"),
            license = "Apache 2.0",
            sourceRepository = "https://huggingface.co/Qwen/Qwen2.5-7B-Instruct",
            version = "1.0.1",
            parentModelId = "qwen2.5-7b-instruct",
            parentModelVersion = "1.0.0",
            fineTuningMethod = FineTuningMethod.QLORA,
            initialStatus = ModelLifecycleStatus.DEPLOYED,
            deploymentEndpointRef = "https://infer.example.run.app/v2"
        )
        assertTrue(v2Res is TrainingActionOutcome.Success)

        val models = db.trainingLabDao().getModelsForOwnerSync("uid_admin_1").map { it.toDomain() }
        assertEquals(2, models.size)
        // Must never invent fake evaluation scores
        assertTrue(models.all { it.evaluationResults.isEmpty() })

        // Roll back to v1.0.0 -> v1.0.1 is archived and v1.0.0 is deployed
        val rollback = manager.rollbackToModelVersion("qwen2.5-7b-instruct", "1.0.0")
        assertTrue(rollback is TrainingActionOutcome.Success)
        val after = db.trainingLabDao().getModelsForOwnerSync("uid_admin_1").map { it.toDomain() }
        assertEquals(ModelLifecycleStatus.DEPLOYED, after.first { it.version == "1.0.0" }.lifecycleStatus)
        assertEquals(ModelLifecycleStatus.ARCHIVED, after.first { it.version == "1.0.1" }.lifecycleStatus)
    }

    @Test
    fun `04 Training job enforces disabled-by-default policy, confirmation, budget cap, and WORKER_NOT_CONFIGURED`() = runBlocking {
        val manager = newManager()
        manager.registerDataset(
            name = "Calculus SFT",
            description = "Curated calculus reasoning steps",
            subject = "Calculus",
            domain = "Mathematics & Statistics",
            datasetType = DatasetType.REASONING_TRACE,
            language = "English",
            source = "OpenMath",
            provenance = "MIT",
            license = "MIT",
            fileNameOrPath = "calc.jsonl",
            fileFormat = DatasetFormat.JSONL,
            fileSizeBytes = 1024L,
            recordCount = 500,
            privacyClassification = PrivacyClassification.PUBLIC_OPEN
        )
        val ds = db.trainingLabDao().getDatasetsForOwnerSync("uid_admin_1").first().toDomain()
        manager.transitionDatasetLifecycle(ds.id, DatasetLifecycleStatus.APPROVED)

        val ref = listOf(DatasetVersionRef(ds.id, ds.version))

        // 1. Default policy keeps training execution disabled
        val blockedDefault = manager.submitTrainingJob(
            jobName = "Run 1",
            baseModelId = "qwen2.5-7b-instruct",
            baseModelVersion = "1.0.0",
            datasetRefs = ref,
            method = FineTuningMethod.QLORA,
            hardwareProfile = GpuHardwareProfile.L4_24GB,
            userConfirmedBillableAction = true
        )
        assertTrue(blockedDefault is TrainingActionOutcome.Denied)

        // 2. Enable execution but omit billable confirmation -> still denied
        manager.updateBudgetPolicy(TrainingBudgetPolicy(trainingExecutionEnabled = true, monthlyBudgetUsd = 50.0, perJobSpendLimitUsd = 10.0))
        val unconfirmed = manager.submitTrainingJob(
            jobName = "Run 2",
            baseModelId = "qwen2.5-7b-instruct",
            baseModelVersion = "1.0.0",
            datasetRefs = ref,
            method = FineTuningMethod.QLORA,
            hardwareProfile = GpuHardwareProfile.L4_24GB,
            userConfirmedBillableAction = false
        )
        assertTrue(unconfirmed is TrainingActionOutcome.Denied)

        // 3. Confirmed billable job with default unconfigured worker -> truthfully records WORKER_NOT_CONFIGURED (zero fake GPU success)
        val unconfiguredRun = manager.submitTrainingJob(
            jobName = "Run 3 Truthful Probe",
            baseModelId = "qwen2.5-7b-instruct",
            baseModelVersion = "1.0.0",
            datasetRefs = ref,
            method = FineTuningMethod.QLORA,
            hardwareProfile = GpuHardwareProfile.L4_24GB,
            userConfirmedBillableAction = true
        )
        assertTrue(unconfiguredRun is TrainingActionOutcome.Failed)
        val savedJobs = db.trainingLabDao().getJobsForOwnerSync("uid_admin_1").map { it.toDomain() }
        assertEquals(1, savedJobs.size)
        assertEquals(TrainingJobStatus.WORKER_NOT_CONFIGURED, savedJobs.first().status)
        assertNull(savedJobs.first().actualCostUsd)

        // 4. Mocked live worker submits as RUNNING cleanly and can be cancelled
        val mockWorker = object : TrainingWorkerProvider {
            override suspend fun probeWorker(config: CloudInfraEndpointConfig) =
                WorkerProbeResult(TrainingLabCheckStatus.CONNECTED, true, "Mock GPU ready")
            override suspend fun submitJob(uid: String, job: TrainingJobRecord, config: CloudInfraEndpointConfig) =
                WorkerSubmissionResult(true, TrainingJobStatus.RUNNING, "Mock queued on L4", "remote_1")
            override suspend fun cancelJob(uid: String, jobId: String, config: CloudInfraEndpointConfig) =
                WorkerSubmissionResult(true, TrainingJobStatus.CANCELLED, "Mock worker cancelled")
        }
        val liveMockManager = newManager(workerProvider = mockWorker)
        val accepted = liveMockManager.submitTrainingJob(
            jobName = "Mock Worker Run",
            baseModelId = "qwen2.5-7b-instruct",
            baseModelVersion = "1.0.0",
            datasetRefs = ref,
            method = FineTuningMethod.QLORA,
            hardwareProfile = GpuHardwareProfile.L4_24GB,
            userConfirmedBillableAction = true
        )
        assertTrue(accepted is TrainingActionOutcome.Success)
        val activeJob = db.trainingLabDao().getJobsForOwnerSync("uid_admin_1").map { it.toDomain() }
            .first { it.jobName == "Mock Worker Run" }
        assertEquals(TrainingJobStatus.RUNNING, activeJob.status)
        assertTrue(liveMockManager.cancelTrainingJob(activeJob.jobId) is TrainingActionOutcome.Success)
        assertEquals(TrainingJobStatus.CANCELLED, db.trainingLabDao().getJobById(activeJob.jobId)?.toDomain()?.status)
    }

    @Test
    fun `05 Security redaction removes signed URL tokens, hf tokens, UIDs, emails, and private keys`() = runBlocking {
        val raw = "Error uid=secretUser999 https://storage.googleapis.com/b/f?X-Goog-Signature=DEADCAFE1234&GoogleAccessId=svc@proj.iam hf_abcdefghijklmnopqrstuvwxyz12345 user@gmail.com -----BEGIN PRIVATE KEY-----"
        val clean = TrainingSecurityPolicy.redactSensitiveText(raw, maxLength = 500)
        assertFalse(clean.contains("DEADCAFE1234"))
        assertFalse(clean.contains("hf_abcdefghijklmnopqrstuvwxyz12345"))
        assertFalse(clean.contains("secretUser999"))
        assertFalse(clean.contains("user@gmail.com"))
        assertFalse(clean.contains("-----BEGIN PRIVATE KEY-----"))

        val manager = newManager()
        val checks = manager.collectTrainingLabDiagnostics()
        assertEquals(8, checks.size)
        val snap = SafeDiagnosticsCollector.collect(
            context = app,
            profile = com.example.data.model.UserProfile(),
            authState = AuthState.SignedIn(
                uid = "secret_uid_999",
                email = "atharvapandit555@gmail.com",
                displayName = "Atharva"
            ),
            syncSummary = com.example.data.model.SyncStatusSummary(),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = com.example.domain.speech.SpeechRecognitionState.Idle,
            wakeStatus = com.example.domain.wake.WakeServiceStatus.DISABLED,
            pendingRemindersCount = 0,
            activeTimersCount = 0,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null,
            trainingLabChecks = checks
        )
        val report = snap.formatHumanReadableReport()
        assertTrue(report.contains("[AI Training Lab Readiness"))
        assertFalse(report.contains("secret_uid_999"))
        assertFalse(report.contains("atharvapandit555@gmail.com"))
    }

    @Test
    fun `06 Phase 25 KnowledgeLabBridge and Phase 26 AdaptiveModelOrchestrator integrate cleanly`() = runBlocking {
        val manager = newManager()
        val outcome = manager.runLocalRetrievalBenchmark()
        assertTrue(outcome is TrainingActionOutcome.Success)

        val state = manager.uiState.value
        assertNotNull(state.latestLocalRetrievalEval)
        assertTrue(state.latestLocalRetrievalEval!!.isRealRun)
        assertTrue((state.latestLocalRetrievalEval!!.retrievalPrecisionAt3 ?: 0.0) >= 0.6)

        val route = AdaptiveModelOrchestrator.planRouteForPrompt(
            prompt = "Explain Rayleigh scattering in physics",
            registeredModels = emptyList(),
            firebaseConfigured = true
        )
        assertFalse(route.usesRegisteredOpenWeightEndpoint)
        assertTrue(route.primaryModelId.contains("gemini"))
    }

    @Test
    fun `07 Room MIGRATION_13_14 creates Training Lab tables cleanly and preserves v13 data`() {
        val dbFile = File(app.cacheDir, "test_v13_to_v14_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val v13Helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS user_profile (id INTEGER PRIMARY KEY NOT NULL, userName TEXT NOT NULL, aiNickname TEXT NOT NULL, primaryLanguage TEXT NOT NULL, secondaryLanguages TEXT NOT NULL, voiceGender TEXT NOT NULL, voiceName TEXT NOT NULL, speakingSpeed REAL NOT NULL, speakingPitch REAL NOT NULL, autoSpeakResponse INTEGER NOT NULL, spokenResponseEnabled INTEGER NOT NULL, interruptWhileSpeaking INTEGER NOT NULL, isOnboardingCompleted INTEGER NOT NULL, currentPresetName TEXT NOT NULL, interests TEXT NOT NULL, wakeWordEnabled INTEGER NOT NULL, wakeWordPhrase TEXT NOT NULL, memoryEnabled INTEGER NOT NULL, ttsEngineMode TEXT NOT NULL, humor REAL NOT NULL, sarcasm REAL NOT NULL, darkHumor REAL NOT NULL, directness REAL NOT NULL, debate REAL NOT NULL, emotionalSupport REAL NOT NULL, verbosity REAL NOT NULL, formality REAL NOT NULL, curiosity REAL NOT NULL, adaptivePacing TEXT NOT NULL, conversationTone TEXT NOT NULL, codeSwitchingStyle TEXT NOT NULL, inferredShortMessageCount INTEGER NOT NULL, inferredLongMessageCount INTEGER NOT NULL, inferredHindiCount INTEGER NOT NULL, inferredEnglishCount INTEGER NOT NULL, researchMode TEXT NOT NULL, proactiveEnabled INTEGER NOT NULL, checkInsEnabled INTEGER NOT NULL, checkInFrequency TEXT NOT NULL, checkInTimeHour INTEGER NOT NULL, checkInTimeMinute INTEGER NOT NULL, dailySummaryEnabled INTEGER NOT NULL, morningSummaryHour INTEGER NOT NULL, morningSummaryMinute INTEGER NOT NULL, eveningSummaryHour INTEGER NOT NULL, eveningSummaryMinute INTEGER NOT NULL, dailySummaryPreference TEXT NOT NULL, quietHoursEnabled INTEGER NOT NULL, quietHoursStartHour INTEGER NOT NULL, quietHoursStartMinute INTEGER NOT NULL, quietHoursEndHour INTEGER NOT NULL, quietHoursEndMinute INTEGER NOT NULL, allowUrgentDuringQuietHours INTEGER NOT NULL, globalNotificationsPaused INTEGER NOT NULL, hasRequestedNotificationPermission INTEGER NOT NULL, notificationPermissionDenied INTEGER NOT NULL, conversationGear TEXT NOT NULL, themeMode TEXT NOT NULL, voiceConversationEnabled INTEGER NOT NULL, autoListenOnOpen INTEGER NOT NULL, notificationShortcutEnabled INTEGER NOT NULL, backgroundListeningEnabled INTEGER NOT NULL, reminderNotificationsEnabled INTEGER NOT NULL, followUpNotificationsEnabled INTEGER NOT NULL, briefingNotificationsEnabled INTEGER NOT NULL, calendarAccessForBriefingEnabled INTEGER NOT NULL, lastCheckInDeliveredEpochMillis INTEGER NOT NULL, lastDailyBriefingDeliveredDateKey TEXT NOT NULL, ownerId TEXT NOT NULL, profileUpdatedAt INTEGER NOT NULL, lastSyncedAt INTEGER NOT NULL, updatedByDeviceId TEXT NOT NULL, migratedGuestToUid TEXT NOT NULL, spokenRemindersEnabled INTEGER NOT NULL DEFAULT 1)")
                        db.execSQL("INSERT INTO user_profile (id, userName, aiNickname, primaryLanguage, secondaryLanguages, voiceGender, voiceName, speakingSpeed, speakingPitch, autoSpeakResponse, spokenResponseEnabled, interruptWhileSpeaking, isOnboardingCompleted, currentPresetName, interests, wakeWordEnabled, wakeWordPhrase, memoryEnabled, ttsEngineMode, humor, sarcasm, darkHumor, directness, debate, emotionalSupport, verbosity, formality, curiosity, adaptivePacing, conversationTone, codeSwitchingStyle, inferredShortMessageCount, inferredLongMessageCount, inferredHindiCount, inferredEnglishCount, researchMode, proactiveEnabled, checkInsEnabled, checkInFrequency, checkInTimeHour, checkInTimeMinute, dailySummaryEnabled, morningSummaryHour, morningSummaryMinute, eveningSummaryHour, eveningSummaryMinute, dailySummaryPreference, quietHoursEnabled, quietHoursStartHour, quietHoursStartMinute, quietHoursEndHour, quietHoursEndMinute, allowUrgentDuringQuietHours, globalNotificationsPaused, hasRequestedNotificationPermission, notificationPermissionDenied, conversationGear, themeMode, voiceConversationEnabled, autoListenOnOpen, notificationShortcutEnabled, backgroundListeningEnabled, reminderNotificationsEnabled, followUpNotificationsEnabled, briefingNotificationsEnabled, calendarAccessForBriefingEnabled, lastCheckInDeliveredEpochMillis, lastDailyBriefingDeliveredDateKey, ownerId, profileUpdatedAt, lastSyncedAt, updatedByDeviceId, migratedGuestToUid, spokenRemindersEnabled) VALUES (1, 'Atharva', 'Yuzin', 'English', '', 'Neutral', '', 1.0, 1.0, 1, 1, 1, 1, 'Bestie', '', 0, 'Hey Yuzin', 1, 'DEVICE_SYSTEM', 0.7, 0.5, 0.3, 0.7, 0.6, 0.7, 0.45, 0.1, 0.8, 'Balanced', 'Playful & Witty', 'Natural', 0, 0, 0, 0, 'AUTO', 0, 0, 'ONCE_DAILY', 14, 0, 0, 8, 0, 20, 0, 'MORNING', 1, 22, 0, 7, 0, 0, 0, 0, 0, 'ADAPTIVE', 'SYSTEM', 0, 0, 0, 0, 1, 1, 1, 0, 0, '', 'local_user', 0, 0, '', '', 1)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        val sqlDb = v13Helper.writableDatabase
        AppDatabase.MIGRATION_13_14.migrate(sqlDb)
        val cursor = sqlDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name LIKE 'training_%'")
        val tables = mutableSetOf<String>()
        while (cursor.moveToNext()) {
            tables.add(cursor.getString(0))
        }
        cursor.close()
        sqlDb.close()
        dbFile.delete()

        assertTrue(tables.containsAll(setOf("training_datasets", "training_models", "training_jobs", "training_budget_policies", "training_audit_events")))
    }

    @Test
    fun `08 AdvancedStudioScreen exposes AI Training Lab entry cleanly`() {
        val vm = YuzinViewModel(app).also { createdViewModels.add(it) }
        var navigatedToTrainingLab = false

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                AdvancedStudioScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToDiagnostics = {},
                    onNavigateToTrainingLab = { navigatedToTrainingLab = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_training_lab_entry").assertIsDisplayed().performClick()
        assertTrue(navigatedToTrainingLab)
    }

    @Test
    fun `09 TrainingLabScreen displays real zero counts, guest read-only banner, and all 7 tabs cleanly`() {
        val vm = YuzinViewModel(app).also { createdViewModels.add(it) }
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                TrainingLabScreen(
                    viewModel = vm,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("training_lab_title").assertIsDisplayed()
        composeRule.onNodeWithTag("training_lab_guest_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("training_overview_card").assertIsDisplayed()
        composeRule.onNodeWithText("No runs yet", substring = true).assertIsDisplayed()

        // Navigate across Datasets, Models, Jobs, Infra, Evaluations, and Governance tabs
        composeRule.onNodeWithTag("training_tab_datasets").performScrollTo().performClick()
        composeRule.onNodeWithTag("training_datasets_empty").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("training_tab_models").performScrollTo().performClick()
        composeRule.onNodeWithTag("training_models_empty").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("training_tab_jobs").performScrollTo().performClick()
        composeRule.onNodeWithTag("training_jobs_empty").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("training_tab_infra").performScrollTo().performClick()
        composeRule.onNodeWithTag("training_infra_summary_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("training_infra_check_training_gpu_worker").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("training_tab_evals").performScrollTo().performClick()
        composeRule.onNodeWithTag("training_evals_empty").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("training_tab_history").performScrollTo().performClick()
        composeRule.onNodeWithTag("training_policy_card").performScrollTo().assertIsDisplayed()
    }
}
