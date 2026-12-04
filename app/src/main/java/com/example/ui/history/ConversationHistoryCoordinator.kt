package com.example.ui.history

import com.example.data.local.ConversationPreferencesStore
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

/**
 * Focused coordinator extracted out of YuzinViewModel to handle asynchronous debounced conversation
 * search, DataStore pinned sessions, and grouped history UI state projection off the main thread.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ConversationHistoryCoordinator(
    private val repository: YuzinRepository,
    private val preferencesStore: ConversationPreferencesStore,
    private val currentSessionIdFlow: StateFlow<String>,
    scope: CoroutineScope,
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    val pinnedSessionIds: Flow<Set<String>> = repository.activeOwnerIdFlow
        .flatMapLatest { owner -> preferencesStore.pinnedSessionIds(owner) }

    val isExpandedDrawerVisible: StateFlow<Boolean> = preferencesStore.isExpandedDrawerVisible
        .stateIn(scope, SharingStarted.Eagerly, true)

    private val filteredSessionsFlow: Flow<Pair<String, List<com.example.data.model.ConversationSession>>> =
        _searchQuery
            .map { it.trim() }
            .distinctUntilChanged()
            .debounce { trimmed -> if (trimmed.isEmpty()) 0L else 220L }
            .flatMapLatest { trimmed ->
                repository.searchSessions(trimmed).map { sessions -> trimmed to sessions }
            }
            .flowOn(Dispatchers.IO)

    val historyUiState: StateFlow<ConversationHistoryUiState> = combine(
        _searchQuery,
        currentSessionIdFlow,
        pinnedSessionIds,
        filteredSessionsFlow,
        repository.allSessions
    ) { rawQuery, activeId, pinned, resolvedSearch, allSessions ->
        val trimmedQuery = rawQuery.trim()
        val (resolvedQuery, matchingSessions) = resolvedSearch
        val searching = trimmedQuery.isNotEmpty() && resolvedQuery != trimmedQuery
        _isSearching.value = searching

        ConversationHistoryUiState(
            query = rawQuery,
            isSearching = searching,
            activeSessionId = activeId,
            groups = ConversationHistoryOrganizer.organize(
                sessions = matchingSessions,
                pinnedSessionIds = pinned,
                nowMillis = nowMillisProvider()
            ),
            totalSessionCount = allSessions.count { !it.isDeleted }
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ConversationHistoryUiState()
        )

    fun updateSearchQuery(query: String) {
        val trimmed = query.trim()
        val prevTrimmed = _searchQuery.value.trim()
        if (trimmed.isEmpty()) {
            _isSearching.value = false
        } else if (trimmed != prevTrimmed) {
            _isSearching.value = true
        }
        _searchQuery.value = query
    }

    fun clearSearch() {
        _isSearching.value = false
        _searchQuery.value = ""
    }

    suspend fun togglePin(sessionId: String): Boolean {
        return preferencesStore.togglePin(sessionId, repository.activeOwnerId)
    }

    suspend fun setExpandedDrawerVisible(visible: Boolean) {
        preferencesStore.setExpandedDrawerVisible(visible)
    }

    suspend fun onSessionDeleted(sessionId: String) {
        preferencesStore.removePinnedSession(sessionId, repository.activeOwnerId)
    }

    suspend fun onOwnerDataCleared(ownerId: String) {
        preferencesStore.clearOwnerPreferences(ownerId)
    }
}
