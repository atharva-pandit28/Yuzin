package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.ActionHistoryItem
import com.example.data.model.ActiveTimer
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncConflictEntity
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
        SyncConflictEntity::class
    ],
    version = 13,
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
                        MIGRATION_12_13
                    )
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
