package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.ActionHistoryItem
import com.example.data.model.ActiveTimer
import com.example.data.model.BehaviourConsentEntity
import com.example.data.model.BehaviourDatasetEntity
import com.example.data.model.BehaviourExampleEntity
import com.example.data.model.ConversationFeedbackEntity
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.KnowledgeChunkEntity
import com.example.data.model.KnowledgeDocumentEntity
import com.example.data.model.KnowledgeIngestionJobEntity
import com.example.data.model.LiveInfoSourceEntity
import com.example.data.model.MemoryItem
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.RegisteredModelEntity
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncConflictEntity
import com.example.data.model.TrainingAuditEventEntity
import com.example.data.model.TrainingBudgetPolicyEntity
import com.example.data.model.TrainingDatasetEntity
import com.example.data.model.TrainingJobEntity
import com.example.data.model.UserNote
import com.example.data.model.UserProfile
import com.example.data.model.UserTask

@Database(
    entities = [
        UserProfile::class,
        MemoryItem::class,
        ConversationMessage::class,
        ConversationSession::class,
        UserNote::class,
        UserTask::class,
        ActionHistoryItem::class,
        ScheduledReminder::class,
        ActiveTimer::class,
        ProactiveFollowUp::class,
        OwnerProfileSnapshot::class,
        SyncConflictEntity::class,
        TrainingDatasetEntity::class,
        RegisteredModelEntity::class,
        TrainingJobEntity::class,
        TrainingBudgetPolicyEntity::class,
        TrainingAuditEventEntity::class,
        KnowledgeDocumentEntity::class,
        KnowledgeChunkEntity::class,
        KnowledgeIngestionJobEntity::class,
        LiveInfoSourceEntity::class,
        ConversationFeedbackEntity::class,
        BehaviourExampleEntity::class,
        BehaviourDatasetEntity::class,
        BehaviourConsentEntity::class
    ],
    version = 16,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun memoryDao(): MemoryDao
    abstract fun conversationDao(): ConversationDao
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun timerDao(): TimerDao
    abstract fun actionHistoryDao(): ActionHistoryDao
    abstract fun reminderDao(): ReminderDao
    abstract fun followUpDao(): ProactiveFollowUpDao
    abstract fun accountSyncDao(): AccountSyncDao
    abstract fun trainingLabDao(): TrainingLabDao
    abstract fun knowledgeStudioDao(): KnowledgeStudioDao
    abstract fun behaviourTrainingDao(): BehaviourTrainingDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN humor REAL NOT NULL DEFAULT 0.7")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN sarcasm REAL NOT NULL DEFAULT 0.5")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN darkHumor REAL NOT NULL DEFAULT 0.3")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN directness REAL NOT NULL DEFAULT 0.7")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN debate REAL NOT NULL DEFAULT 0.6")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN emotionalSupport REAL NOT NULL DEFAULT 0.7")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN verbosity REAL NOT NULL DEFAULT 0.45")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN formality REAL NOT NULL DEFAULT 0.1")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN curiosity REAL NOT NULL DEFAULT 0.8")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN adaptivePacing TEXT NOT NULL DEFAULT 'Balanced'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN conversationTone TEXT NOT NULL DEFAULT 'Playful & Witty'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN codeSwitchingStyle TEXT NOT NULL DEFAULT 'Natural'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN inferredShortMessageCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN inferredLongMessageCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN inferredHindiCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN inferredEnglishCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN researchMode TEXT NOT NULL DEFAULT 'AUTO'")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS user_notes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        content TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )""".trimIndent()
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS user_tasks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        isCompleted INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )""".trimIndent()
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS action_history (
                        id TEXT PRIMARY KEY NOT NULL,
                        actionType TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        parametersJson TEXT NOT NULL,
                        status TEXT NOT NULL,
                        resultMessage TEXT NOT NULL,
                        requiresConfirmation INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL
                    )""".trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS scheduled_reminders (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL,
                        dueTimeEpochMillis INTEGER NOT NULL,
                        isCompleted INTEGER NOT NULL,
                        isSnoozed INTEGER NOT NULL,
                        snoozeCount INTEGER NOT NULL,
                        snoozeUntilEpochMillis INTEGER,
                        recurrenceRule TEXT NOT NULL,
                        category TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        deliveredAt INTEGER,
                        status TEXT NOT NULL
                    )""".trimIndent()
                )
                db.execSQL("ALTER TABLE user_profile ADD COLUMN proactiveEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN checkInsEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN checkInFrequency TEXT NOT NULL DEFAULT 'ONCE_DAILY'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN checkInTimeHour INTEGER NOT NULL DEFAULT 14")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN checkInTimeMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN dailySummaryEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN morningSummaryHour INTEGER NOT NULL DEFAULT 8")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN morningSummaryMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN eveningSummaryHour INTEGER NOT NULL DEFAULT 20")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN eveningSummaryMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN dailySummaryPreference TEXT NOT NULL DEFAULT 'MORNING'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN quietHoursEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN quietHoursStartHour INTEGER NOT NULL DEFAULT 22")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN quietHoursStartMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN quietHoursEndHour INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN quietHoursEndMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN allowUrgentDuringQuietHours INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN globalNotificationsPaused INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN hasRequestedNotificationPermission INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN notificationPermissionDenied INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN conversationGear TEXT NOT NULL DEFAULT 'ADAPTIVE'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN themeMode TEXT NOT NULL DEFAULT 'SYSTEM'")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversation_messages ADD COLUMN isLiveGemini INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE conversation_messages ADD COLUMN aiDiagnosticJson TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN voiceConversationEnabled INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_notes ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL("ALTER TABLE user_tasks ADD COLUMN dueTimeEpochMillis INTEGER")
                db.execSQL("ALTER TABLE user_tasks ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL("ALTER TABLE action_history ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS active_timers (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        label TEXT NOT NULL,
                        durationMillis INTEGER NOT NULL,
                        startedAtEpochMillis INTEGER NOT NULL,
                        endTimeEpochMillis INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        ownerId TEXT NOT NULL DEFAULT 'local_user'
                    )""".trimIndent()
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN contactLookupUri TEXT")
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN contactDisplayName TEXT")
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN contactPhoneNumber TEXT")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN autoListenOnOpen INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN notificationShortcutEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN backgroundListeningEnabled INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS proactive_follow_ups (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        normalizedKey TEXT NOT NULL,
                        contextSnippet TEXT NOT NULL,
                        category TEXT NOT NULL,
                        suggestedTimeEpochMillis INTEGER,
                        sourceSessionId TEXT NOT NULL,
                        sourceTurnTimestamp INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        isUserApproved INTEGER NOT NULL,
                        followUpAttempts INTEGER NOT NULL,
                        lastFollowedUpAt INTEGER,
                        snoozeUntilEpochMillis INTEGER,
                        convertedReminderId INTEGER,
                        convertedTaskId INTEGER,
                        notificationDeliveredAt INTEGER,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        ownerId TEXT NOT NULL DEFAULT 'local_user'
                    )""".trimIndent()
                )
                db.execSQL("ALTER TABLE user_profile ADD COLUMN reminderNotificationsEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN followUpNotificationsEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN briefingNotificationsEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN calendarAccessForBriefingEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN lastCheckInDeliveredEpochMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN lastDailyBriefingDeliveredDateKey TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN profileUpdatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN lastSyncedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN updatedByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN migratedGuestToUid TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE conversation_sessions ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL("ALTER TABLE conversation_sessions ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE conversation_sessions ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversation_sessions ADD COLUMN updatedByDeviceId TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE conversation_messages ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE conversation_messages ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL("ALTER TABLE conversation_messages ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversation_messages ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE conversation_messages ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversation_messages ADD COLUMN updatedByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE conversation_messages SET updatedAt = timestamp WHERE updatedAt = 0")
                db.execSQL("UPDATE conversation_messages SET cloudId = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6))) WHERE cloudId = ''")

                db.execSQL("ALTER TABLE memories ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE memories ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL("ALTER TABLE memories ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE memories ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE memories ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE memories ADD COLUMN updatedByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE memories SET updatedAt = timestamp WHERE updatedAt = 0")
                db.execSQL("UPDATE memories SET cloudId = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6))) WHERE cloudId = ''")

                db.execSQL("ALTER TABLE user_notes ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_notes ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE user_notes ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_notes ADD COLUMN updatedByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE user_notes SET cloudId = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6))) WHERE cloudId = ''")

                db.execSQL("ALTER TABLE user_tasks ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_tasks ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_tasks ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE user_tasks ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_tasks ADD COLUMN updatedByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE user_tasks SET updatedAt = createdAt WHERE updatedAt = 0")
                db.execSQL("UPDATE user_tasks SET cloudId = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6))) WHERE cloudId = ''")

                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN deliveredByDeviceId TEXT")
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE scheduled_reminders ADD COLUMN updatedByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE scheduled_reminders SET updatedAt = createdAt WHERE updatedAt = 0")
                db.execSQL("UPDATE scheduled_reminders SET cloudId = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6))) WHERE cloudId = ''")

                db.execSQL("ALTER TABLE proactive_follow_ups ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE proactive_follow_ups ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE proactive_follow_ups ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE proactive_follow_ups ADD COLUMN updatedByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE proactive_follow_ups SET cloudId = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6))) WHERE cloudId = ''")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS owner_profiles (
                        ownerId TEXT PRIMARY KEY NOT NULL,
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
                        voiceConversationEnabled INTEGER NOT NULL,
                        interruptWhileSpeaking INTEGER NOT NULL,
                        isOnboardingCompleted INTEGER NOT NULL,
                        currentPresetName TEXT NOT NULL,
                        interests TEXT NOT NULL,
                        wakeWordPhrase TEXT NOT NULL,
                        memoryEnabled INTEGER NOT NULL,
                        ttsEngineMode TEXT NOT NULL,
                        humor REAL NOT NULL,
                        sarcasm REAL NOT NULL,
                        darkHumor REAL NOT NULL,
                        directness REAL NOT NULL,
                        debate REAL NOT NULL,
                        emotionalSupport REAL NOT NULL,
                        verbosity REAL NOT NULL,
                        formality REAL NOT NULL,
                        curiosity REAL NOT NULL,
                        adaptivePacing TEXT NOT NULL,
                        conversationTone TEXT NOT NULL,
                        codeSwitchingStyle TEXT NOT NULL,
                        researchMode TEXT NOT NULL,
                        conversationGear TEXT NOT NULL,
                        proactiveEnabled INTEGER NOT NULL,
                        checkInsEnabled INTEGER NOT NULL,
                        checkInFrequency TEXT NOT NULL,
                        checkInTimeHour INTEGER NOT NULL,
                        checkInTimeMinute INTEGER NOT NULL,
                        dailySummaryEnabled INTEGER NOT NULL,
                        morningSummaryHour INTEGER NOT NULL,
                        morningSummaryMinute INTEGER NOT NULL,
                        eveningSummaryHour INTEGER NOT NULL,
                        eveningSummaryMinute INTEGER NOT NULL,
                        dailySummaryPreference TEXT NOT NULL,
                        quietHoursEnabled INTEGER NOT NULL,
                        quietHoursStartHour INTEGER NOT NULL,
                        quietHoursStartMinute INTEGER NOT NULL,
                        quietHoursEndHour INTEGER NOT NULL,
                        quietHoursEndMinute INTEGER NOT NULL,
                        allowUrgentDuringQuietHours INTEGER NOT NULL,
                        profileUpdatedAt INTEGER NOT NULL,
                        lastSyncedAt INTEGER NOT NULL,
                        updatedByDeviceId TEXT NOT NULL,
                        migratedGuestToUid TEXT NOT NULL
                    )""".trimIndent()
                )

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS sync_conflicts (
                        conflictId TEXT PRIMARY KEY NOT NULL,
                        ownerId TEXT NOT NULL,
                        entityType TEXT NOT NULL,
                        cloudId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        localSummary TEXT NOT NULL,
                        cloudSummary TEXT NOT NULL,
                        localUpdatedAt INTEGER NOT NULL,
                        cloudUpdatedAt INTEGER NOT NULL,
                        cloudPayloadJson TEXT NOT NULL,
                        isDeleteConflict INTEGER NOT NULL,
                        detectedAt INTEGER NOT NULL
                    )""".trimIndent()
                )
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN spokenRemindersEnabled INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS training_datasets (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL,
                        ownerId TEXT NOT NULL,
                        subject TEXT NOT NULL,
                        domain TEXT NOT NULL,
                        datasetType TEXT NOT NULL,
                        language TEXT NOT NULL,
                        source TEXT NOT NULL,
                        provenance TEXT NOT NULL,
                        license TEXT NOT NULL,
                        fileFormat TEXT NOT NULL,
                        storageReference TEXT NOT NULL,
                        fileSizeBytes INTEGER NOT NULL,
                        recordCount INTEGER NOT NULL,
                        version TEXT NOT NULL,
                        checksumSha256 TEXT NOT NULL,
                        privacyClassification TEXT NOT NULL,
                        validationStatus TEXT NOT NULL,
                        validationNotes TEXT NOT NULL,
                        lifecycleStatus TEXT NOT NULL,
                        privateConversationOptInConfirmed INTEGER NOT NULL,
                        ingestionPreparationJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'
                    )""".trimIndent()
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS training_models (
                        modelKey TEXT PRIMARY KEY NOT NULL,
                        modelId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        provider TEXT NOT NULL,
                        architecture TEXT NOT NULL,
                        parameterCount TEXT NOT NULL,
                        modelFormat TEXT NOT NULL,
                        quantization TEXT NOT NULL,
                        contextWindow INTEGER NOT NULL,
                        supportedLanguagesJson TEXT NOT NULL,
                        license TEXT NOT NULL,
                        sourceRepository TEXT NOT NULL,
                        version TEXT NOT NULL,
                        parentModelId TEXT,
                        parentModelVersion TEXT,
                        trainingDatasetRefsJson TEXT NOT NULL,
                        fineTuningMethod TEXT NOT NULL,
                        evaluationResultsJson TEXT NOT NULL,
                        deploymentEndpointRef TEXT NOT NULL,
                        lifecycleStatus TEXT NOT NULL,
                        ownerId TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'
                    )""".trimIndent()
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS training_jobs (
                        jobId TEXT PRIMARY KEY NOT NULL,
                        jobName TEXT NOT NULL,
                        ownerId TEXT NOT NULL,
                        baseModelId TEXT NOT NULL,
                        baseModelVersion TEXT NOT NULL,
                        datasetRefsJson TEXT NOT NULL,
                        trainingMethod TEXT NOT NULL,
                        hyperparametersJson TEXT NOT NULL,
                        hardwareProfile TEXT NOT NULL,
                        estimatedDurationMinutes INTEGER NOT NULL,
                        estimatedCostUsd REAL NOT NULL,
                        actualCostUsd REAL,
                        actualBillingSource TEXT NOT NULL,
                        status TEXT NOT NULL,
                        statusReason TEXT NOT NULL,
                        workerEndpointConfigured INTEGER NOT NULL,
                        logsJson TEXT NOT NULL,
                        outputArtifactRef TEXT NOT NULL,
                        outputModelVersion TEXT NOT NULL,
                        evaluationResultJson TEXT NOT NULL,
                        userConfirmedBillableAction INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        startedAt INTEGER,
                        completedAt INTEGER,
                        syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'
                    )""".trimIndent()
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS training_budget_policies (
                        ownerId TEXT PRIMARY KEY NOT NULL,
                        trainingExecutionEnabled INTEGER NOT NULL,
                        monthlyBudgetUsd REAL NOT NULL,
                        monthlySpentUsd REAL NOT NULL,
                        perJobSpendLimitUsd REAL NOT NULL,
                        maxGpuDurationMinutes INTEGER NOT NULL,
                        maxConcurrentJobs INTEGER NOT NULL,
                        jobTimeoutMinutes INTEGER NOT NULL,
                        requireExplicitBillableConfirmation INTEGER NOT NULL,
                        allowPrivateConversationTrainingOptIn INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )""".trimIndent()
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS training_audit_events (
                        eventId TEXT PRIMARY KEY NOT NULL,
                        actorUid TEXT NOT NULL,
                        actorRole TEXT NOT NULL,
                        action TEXT NOT NULL,
                        targetType TEXT NOT NULL,
                        targetId TEXT NOT NULL,
                        outcome TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        timestampMillis INTEGER NOT NULL
                    )""".trimIndent()
                )
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS knowledge_documents (
                        docId TEXT PRIMARY KEY NOT NULL,
                        ownerId TEXT NOT NULL,
                        datasetId TEXT NOT NULL,
                        datasetVersion TEXT NOT NULL,
                        title TEXT NOT NULL,
                        source TEXT NOT NULL,
                        authorOrPublisher TEXT,
                        publicationDate TEXT,
                        importDateMillis INTEGER NOT NULL,
                        language TEXT NOT NULL,
                        domainTitle TEXT NOT NULL,
                        mappedKnowledgeDomain TEXT NOT NULL,
                        topic TEXT NOT NULL,
                        license TEXT NOT NULL,
                        provenance TEXT NOT NULL,
                        fileFormat TEXT NOT NULL,
                        fileName TEXT NOT NULL,
                        fileSizeBytes INTEGER NOT NULL,
                        contentHashSha256 TEXT NOT NULL,
                        extractedCharCount INTEGER NOT NULL,
                        chunkCount INTEGER NOT NULL,
                        qualityScore REAL NOT NULL,
                        reliabilityTier TEXT NOT NULL,
                        validationIssuesJson TEXT NOT NULL,
                        approvalStatus TEXT NOT NULL,
                        latestStage TEXT NOT NULL,
                        pipelineStatus TEXT NOT NULL,
                        errorMessage TEXT,
                        privacyClassification TEXT NOT NULL,
                        privateConversationOptInConfirmed INTEGER NOT NULL,
                        duplicateOfDocId TEXT,
                        duplicateSimilarity REAL NOT NULL,
                        trainingExportEligible INTEGER NOT NULL,
                        summaryExcerpt TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'
                    )""".trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_documents_ownerId_approvalStatus ON knowledge_documents(ownerId, approvalStatus)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_documents_ownerId_contentHashSha256 ON knowledge_documents(ownerId, contentHashSha256)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS knowledge_chunks (
                        chunkId TEXT PRIMARY KEY NOT NULL,
                        docId TEXT NOT NULL,
                        ownerId TEXT NOT NULL,
                        datasetId TEXT NOT NULL,
                        datasetVersion TEXT NOT NULL,
                        ordinal INTEGER NOT NULL,
                        sectionTitle TEXT NOT NULL,
                        content TEXT NOT NULL,
                        contentHashSha256 TEXT NOT NULL,
                        domainTitle TEXT NOT NULL,
                        mappedKnowledgeDomain TEXT NOT NULL,
                        language TEXT NOT NULL,
                        sourceLabel TEXT NOT NULL,
                        authorOrPublisher TEXT,
                        publicationDate TEXT,
                        importDateMillis INTEGER NOT NULL,
                        keywordsJson TEXT NOT NULL,
                        confidenceScore REAL NOT NULL,
                        reliabilityScore REAL NOT NULL,
                        approvalStatus TEXT NOT NULL,
                        isPublishedToIndex INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )""".trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_chunks_ownerId_isPublishedToIndex ON knowledge_chunks(ownerId, isPublishedToIndex)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_chunks_docId ON knowledge_chunks(docId)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS knowledge_ingestion_jobs (
                        jobId TEXT PRIMARY KEY NOT NULL,
                        ownerId TEXT NOT NULL,
                        docId TEXT NOT NULL,
                        datasetId TEXT NOT NULL,
                        fileName TEXT NOT NULL,
                        fileFormat TEXT NOT NULL,
                        fileSizeBytes INTEGER NOT NULL,
                        currentStage TEXT NOT NULL,
                        stageStatusesJson TEXT NOT NULL,
                        progressPercent INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        errorMessage TEXT,
                        retryCount INTEGER NOT NULL,
                        startedAt INTEGER NOT NULL,
                        completedAt INTEGER,
                        updatedAt INTEGER NOT NULL
                    )""".trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_ingestion_jobs_ownerId_updatedAt ON knowledge_ingestion_jobs(ownerId, updatedAt)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS live_info_sources (
                        sourceId TEXT PRIMARY KEY NOT NULL,
                        ownerId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        category TEXT NOT NULL,
                        endpointBaseUrl TEXT NOT NULL,
                        licenseAndTerms TEXT NOT NULL,
                        refreshIntervalMinutes INTEGER NOT NULL,
                        rateLimitPerHour INTEGER NOT NULL,
                        freshnessSlaMinutes INTEGER NOT NULL,
                        requiresApiKey INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        statusNote TEXT NOT NULL,
                        lastSyncAttemptAt INTEGER,
                        updateHistoryJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'
                    )""".trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_live_info_sources_ownerId_updatedAt ON live_info_sources(ownerId, updatedAt)")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS conversation_feedback (
                        feedbackId TEXT PRIMARY KEY NOT NULL,
                        ownerId TEXT NOT NULL,
                        sessionId TEXT NOT NULL,
                        messageId INTEGER NOT NULL,
                        messageTimestamp INTEGER NOT NULL,
                        userPromptRedacted TEXT NOT NULL,
                        assistantReplyRedacted TEXT NOT NULL,
                        rating TEXT NOT NULL,
                        reasonCodesJson TEXT NOT NULL,
                        userCorrectionRedacted TEXT NOT NULL,
                        writtenNoteRedacted TEXT NOT NULL,
                        language TEXT NOT NULL,
                        taskCategory TEXT NOT NULL,
                        optedInForTraining INTEGER NOT NULL,
                        promotedExampleId TEXT,
                        createdAt INTEGER NOT NULL
                    )""".trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversation_feedback_ownerId_createdAt ON conversation_feedback(ownerId, createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversation_feedback_ownerId_messageId ON conversation_feedback(ownerId, messageId)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS behaviour_examples (
                        exampleId TEXT PRIMARY KEY NOT NULL,
                        ownerId TEXT NOT NULL,
                        datasetId TEXT NOT NULL,
                        datasetVersion TEXT NOT NULL,
                        sourceFeedbackId TEXT,
                        conversationContextJson TEXT NOT NULL,
                        userInstruction TEXT NOT NULL,
                        assistantResponse TEXT NOT NULL,
                        preferredCorrectedResponse TEXT NOT NULL,
                        language TEXT NOT NULL,
                        behaviourCategory TEXT NOT NULL,
                        taskCategory TEXT NOT NULL,
                        expectedCharacteristicsJson TEXT NOT NULL,
                        qualityNotes TEXT NOT NULL,
                        qualityScore REAL NOT NULL,
                        duplicateOfExampleId TEXT,
                        duplicateSimilarity REAL NOT NULL,
                        provenance TEXT NOT NULL,
                        license TEXT NOT NULL,
                        privacyClassification TEXT NOT NULL,
                        explicitConsentConfirmed INTEGER NOT NULL,
                        piiDetected INTEGER NOT NULL,
                        piiRedacted INTEGER NOT NULL,
                        reviewStatus TEXT NOT NULL,
                        reviewNotes TEXT NOT NULL,
                        exportEligible INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )""".trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_behaviour_examples_ownerId_reviewStatus ON behaviour_examples(ownerId, reviewStatus)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_behaviour_examples_ownerId_datasetId ON behaviour_examples(ownerId, datasetId)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS behaviour_datasets (
                        datasetId TEXT PRIMARY KEY NOT NULL,
                        ownerId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL,
                        version TEXT NOT NULL,
                        targetMethod TEXT NOT NULL,
                        languageScope TEXT NOT NULL,
                        domainMixingValidated INTEGER NOT NULL,
                        lifecycleStatus TEXT NOT NULL,
                        exampleCount INTEGER NOT NULL,
                        approvedCount INTEGER NOT NULL,
                        piiBlockedCount INTEGER NOT NULL,
                        provenance TEXT NOT NULL,
                        license TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )""".trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_behaviour_datasets_ownerId_updatedAt ON behaviour_datasets(ownerId, updatedAt)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS behaviour_privacy_consent (
                        ownerId TEXT PRIMARY KEY NOT NULL,
                        allowFeedbackCollection INTEGER NOT NULL,
                        allowPrivateConversationTrainingOptIn INTEGER NOT NULL,
                        autoRedactPiiOnCreate INTEGER NOT NULL,
                        allowMultiTurnContextExamples INTEGER NOT NULL,
                        allowCloudUploadOnFuturePhase29 INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )""".trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "yuzin_database"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16
                    )
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
