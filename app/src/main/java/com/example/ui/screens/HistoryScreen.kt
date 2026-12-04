package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.history.ConversationHistoryContent
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onSessionSelected: () -> Unit
) {
    BackHandler(onBack = onBack)

    val historyUiState by viewModel.historyUiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = "Conversation History",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("history_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.startNewChat()
                            viewModel.clearHistorySearch()
                            onSessionSelected()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("history_start_new_chat")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New Chat",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            ConversationHistoryContent(
                uiState = historyUiState,
                onSearchQueryChange = { viewModel.updateHistorySearch(it) },
                onClearSearch = { viewModel.clearHistorySearch() },
                onSelectSession = { sessionId ->
                    viewModel.selectSession(sessionId)
                    onSessionSelected()
                },
                onTogglePin = { sessionId -> viewModel.togglePinSession(sessionId) },
                onRenameSession = { sessionId, title -> viewModel.renameSession(sessionId, title) },
                onDeleteSession = { sessionId -> viewModel.deleteSession(sessionId) },
                onNewChat = {
                    viewModel.startNewChat()
                    viewModel.clearHistorySearch()
                    onSessionSelected()
                },
                searchInputTestTag = "history_search_input",
                searchClearTestTag = "history_search_clear_btn",
                modifier = Modifier
                    .widthIn(max = YuzinTheme.spacing.expandedReadingMaxWidth)
                    .padding(horizontal = YuzinTheme.spacing.md, vertical = YuzinTheme.spacing.sm)
            )
        }
    }
}
