package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.ActionHistoryItem
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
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
        ActionHistoryItem::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun memoryDao(): MemoryDao
    abstract fun conversationDao(): ConversationDao
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun actionHistoryDao(): ActionHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "yuzin_database"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
