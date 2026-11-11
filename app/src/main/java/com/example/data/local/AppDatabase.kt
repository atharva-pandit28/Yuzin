package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.ActionHistoryItem
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.ScheduledReminder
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
        ScheduledReminder::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun memoryDao(): MemoryDao
    abstract fun conversationDao(): ConversationDao
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun actionHistoryDao(): ActionHistoryDao
    abstract fun reminderDao(): ReminderDao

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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "yuzin_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
