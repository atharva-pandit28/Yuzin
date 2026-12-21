package com.example.data.local

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * DataStore-backed store for conversation organization preferences (pinned session IDs and drawer UI state)
 * so Room Database v16 stays completely unmodified without schema migrations.
 */
class ConversationPreferencesStore private constructor(
    private val dataStore: DataStore<Preferences>
) {

    fun pinnedSessionIds(ownerId: String): Flow<Set<String>> {
        val key = pinnedKeyFor(ownerId)
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { prefs -> prefs[key].orEmpty() }
    }

    val isExpandedDrawerVisible: Flow<Boolean> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs[KEY_EXPANDED_DRAWER_VISIBLE] ?: true }

    suspend fun setExpandedDrawerVisible(visible: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_EXPANDED_DRAWER_VISIBLE] = visible
        }
    }

    suspend fun togglePin(sessionId: String, ownerId: String): Boolean {
        if (sessionId.isBlank()) return false
        var nowPinned = false
        val key = pinnedKeyFor(ownerId)
        dataStore.edit { prefs ->
            val current = prefs[key].orEmpty().toMutableSet()
            nowPinned = if (current.contains(sessionId)) {
                current.remove(sessionId)
                false
            } else {
                current.add(sessionId)
                true
            }
            if (current.isEmpty()) {
                prefs.remove(key)
            } else {
                prefs[key] = current
            }
        }
        return nowPinned
    }

    suspend fun setPinned(sessionId: String, pinned: Boolean, ownerId: String) {
        if (sessionId.isBlank()) return
        val key = pinnedKeyFor(ownerId)
        dataStore.edit { prefs ->
            val current = prefs[key].orEmpty().toMutableSet()
            if (pinned) {
                current.add(sessionId)
            } else {
                current.remove(sessionId)
            }
            if (current.isEmpty()) {
                prefs.remove(key)
            } else {
                prefs[key] = current
            }
        }
    }

    suspend fun removePinnedSession(sessionId: String, ownerId: String) {
        if (sessionId.isBlank()) return
        val key = pinnedKeyFor(ownerId)
        dataStore.edit { prefs ->
            val existing = prefs[key] ?: return@edit
            val updated = existing.toMutableSet().apply { remove(sessionId) }
            if (updated.isEmpty()) {
                prefs.remove(key)
            } else {
                prefs[key] = updated
            }
        }
    }

    fun spokenResponseBehavior(ownerId: String): Flow<com.example.domain.speech.SpokenResponseBehavior> {
        val key = spokenBehaviorKeyFor(ownerId)
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { prefs -> com.example.domain.speech.SpokenResponseBehavior.fromName(prefs[key]) }
    }

    suspend fun setSpokenResponseBehavior(
        behavior: com.example.domain.speech.SpokenResponseBehavior,
        ownerId: String
    ) {
        val key = spokenBehaviorKeyFor(ownerId)
        dataStore.edit { prefs ->
            prefs[key] = behavior.name
        }
    }

    suspend fun clearOwnerPreferences(ownerId: String) {
        val key = pinnedKeyFor(ownerId)
        val speechKey = spokenBehaviorKeyFor(ownerId)
        dataStore.edit { prefs ->
            prefs.remove(key)
            prefs.remove(speechKey)
        }
    }

    @VisibleForTesting
    suspend fun clearAllForTest() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }

    companion object {
        private const val STORE_FILE_NAME = "yuzin_conversation_prefs"
        private val KEY_EXPANDED_DRAWER_VISIBLE = booleanPreferencesKey("expanded_drawer_visible")
        private val instances = ConcurrentHashMap<String, ConversationPreferencesStore>()

        private fun pinnedKeyFor(ownerId: String): Preferences.Key<Set<String>> {
            val sanitized = ownerId.ifBlank { "local_user" }
                .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            return stringSetPreferencesKey("pinned_sessions_$sanitized")
        }

        private fun spokenBehaviorKeyFor(ownerId: String): Preferences.Key<String> {
            val sanitized = ownerId.ifBlank { "local_user" }
                .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            return stringPreferencesKey("spoken_behavior_$sanitized")
        }

        fun getInstance(context: Context): ConversationPreferencesStore {
            val appCtx = context.applicationContext ?: context
            val file = appCtx.preferencesDataStoreFile(STORE_FILE_NAME)
            val pathKey = file.absolutePath
            return instances[pathKey] ?: synchronized(this) {
                instances[pathKey] ?: ConversationPreferencesStore(
                    PreferenceDataStoreFactory.create(
                        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                        produceFile = { file }
                    )
                ).also { created ->
                    instances[pathKey] = created
                }
            }
        }
    }
}
