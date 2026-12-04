package com.example.ui.screens.chat

import androidx.compose.runtime.Immutable
import com.example.data.model.AuthState
import com.example.data.model.CloudSyncState
import com.example.data.model.ConversationMessage
import com.example.data.model.SyncConflictEntity
import com.example.data.model.SyncStatusSummary
import com.example.domain.ai.AiDiagnostic
import com.example.domain.research.ResearchSource
import com.example.domain.research.SourceEvaluationEngine
import com.example.domain.training.behaviour.ConversationFeedbackRecord
import com.example.domain.training.behaviour.FeedbackRating
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
data class ChatMessageItemUi(
    val message: ConversationMessage,
    val isUser: Boolean,
    val isLatestAssistant: Boolean,
    val formattedTime: String,
    val precedingUserPrompt: String?,
    val feedbackRating: FeedbackRating?,
    val persistedDiagnostic: AiDiagnostic?,
    val fallbackReason: String?,
    val safeSources: List<ResearchSource>,
    val knowledgeCitations: List<String>,
    val knowledgeGapSummary: String?,
    val canRetry: Boolean
)

enum class ChatAiStatusTone {
    THINKING,
    LIVE,
    READY,
    OFFLINE,
    LIMITED
}

@Immutable
data class ChatAiStatusUi(
    val label: String,
    val tone: ChatAiStatusTone
)

enum class ChatSyncStatusTone {
    GUEST,
    SYNCED,
    SYNCING,
    OFFLINE,
    WARNING,
    ERROR
}

@Immutable
data class ChatSyncStatusUi(
    val label: String,
    val tone: ChatSyncStatusTone,
    val opensConflictResolver: Boolean
)

enum class ChatBannerKind {
    ERROR,
    SYNC_CONFLICT,
    ACCOUNT_STATUS,
    VOICE_NOTICE
}

@Immutable
data class ChatBannerModel(
    val kind: ChatBannerKind,
    val message: String,
    val queuedNoticeCount: Int = 0
)

private val chatTimeFormatter: DateTimeFormatter by lazy {
    DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
}

fun formatChatTimestamp(epochMillis: Long): String {
    if (epochMillis <= 0L) return ""
    return try {
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .format(chatTimeFormatter)
    } catch (_: Throwable) {
        ""
    }
}

fun buildChatMessageUiItems(
    messages: List<ConversationMessage>,
    feedbackList: List<ConversationFeedbackRecord>,
    latestDiagnostic: AiDiagnostic?,
    isThinking: Boolean
): List<ChatMessageItemUi> {
    if (messages.isEmpty()) return emptyList()

    val feedbackByMessageId = HashMap<Long, FeedbackRating>(feedbackList.size.coerceAtLeast(4))
    for (item in feedbackList) {
        feedbackByMessageId[item.messageId] = item.rating
    }

    val lastAssistantId = messages.lastOrNull { it.sender == "yuzin" }?.id
    var latestUserPrompt: String? = null

    return messages.map { message ->
        val isUser = message.sender == "user"
        if (isUser) {
            latestUserPrompt = message.text.trim()
        }
        val isLatestAssistant = !isUser && message.id == lastAssistantId
        val isDeviceAction = message.researchStatus == "DEVICE_ACTION"
        val parsedDiag = if (!isUser && message.aiDiagnosticJson.isNotBlank()) {
            AiDiagnostic.fromJson(message.aiDiagnosticJson)
        } else {
            null
        }
        val fallbackReason = if (!isUser && !message.isLiveGemini && !isDeviceAction) {
            parsedDiag?.takeIf { !it.isLiveGemini }?.summary
                ?: if (isLatestAssistant) latestDiagnostic?.takeIf { !it.isLiveGemini }?.summary else null
        } else {
            null
        }
        val safeSources = if (!isUser && message.researchSourcesJson.isNotBlank()) {
            ResearchSource.fromJsonArray(message.researchSourcesJson)
                .filter { SourceEvaluationEngine.isSafeOpenableUrl(it.url) }
        } else {
            emptyList()
        }
        ChatMessageItemUi(
            message = message,
            isUser = isUser,
            isLatestAssistant = isLatestAssistant,
            formattedTime = formatChatTimestamp(message.timestamp),
            precedingUserPrompt = if (isUser) null else latestUserPrompt,
            feedbackRating = if (isUser) null else feedbackByMessageId[message.id],
            persistedDiagnostic = parsedDiag,
            fallbackReason = fallbackReason,
            safeSources = safeSources,
            knowledgeCitations = parsedDiag?.knowledgeCitations.orEmpty(),
            knowledgeGapSummary = parsedDiag?.knowledgeGapSummary,
            canRetry = isLatestAssistant && !message.isLiveGemini && !isDeviceAction && !isThinking
        )
    }
}

fun resolveChatAiStatusUi(
    isThinking: Boolean,
    isNetworkOnline: Boolean,
    latestDiagnostic: AiDiagnostic?
): ChatAiStatusUi = when {
    isThinking -> ChatAiStatusUi("Thinking", ChatAiStatusTone.THINKING)
    !isNetworkOnline -> ChatAiStatusUi("Offline", ChatAiStatusTone.OFFLINE)
    latestDiagnostic == null -> ChatAiStatusUi("Ready", ChatAiStatusTone.READY)
    latestDiagnostic.isLiveGemini -> ChatAiStatusUi("Online", ChatAiStatusTone.LIVE)
    else -> ChatAiStatusUi("Local", ChatAiStatusTone.LIMITED)
}

fun resolveChatSyncStatusUi(
    authState: AuthState,
    syncConflicts: List<SyncConflictEntity>,
    isNetworkOnline: Boolean,
    syncSummary: SyncStatusSummary
): ChatSyncStatusUi = when {
    syncConflicts.isNotEmpty() -> ChatSyncStatusUi("Conflict", ChatSyncStatusTone.WARNING, opensConflictResolver = true)
    authState !is AuthState.SignedIn -> ChatSyncStatusUi("Guest", ChatSyncStatusTone.GUEST, opensConflictResolver = false)
    !isNetworkOnline || syncSummary.state == CloudSyncState.OFFLINE ->
        ChatSyncStatusUi("Offline", ChatSyncStatusTone.OFFLINE, opensConflictResolver = false)
    syncSummary.state == CloudSyncState.SYNCING ->
        ChatSyncStatusUi("Syncing", ChatSyncStatusTone.SYNCING, opensConflictResolver = false)
    syncSummary.state == CloudSyncState.SYNC_ERROR ->
        ChatSyncStatusUi("Sync issue", ChatSyncStatusTone.ERROR, opensConflictResolver = false)
    else -> ChatSyncStatusUi("Synced", ChatSyncStatusTone.SYNCED, opensConflictResolver = false)
}

fun resolveActiveChatBanner(
    errorMessage: String?,
    syncConflicts: List<SyncConflictEntity>,
    accountStatusMessage: String?,
    statusNotice: String?
): ChatBannerModel? {
    val active = buildList {
        if (!errorMessage.isNullOrBlank()) {
            add(ChatBannerModel(ChatBannerKind.ERROR, errorMessage))
        }
        if (syncConflicts.isNotEmpty()) {
            add(
                ChatBannerModel(
                    kind = ChatBannerKind.SYNC_CONFLICT,
                    message = "${syncConflicts.size} sync conflict(s) need review"
                )
            )
        }
        if (!accountStatusMessage.isNullOrBlank()) {
            add(ChatBannerModel(ChatBannerKind.ACCOUNT_STATUS, accountStatusMessage))
        }
        if (!statusNotice.isNullOrBlank()) {
            add(ChatBannerModel(ChatBannerKind.VOICE_NOTICE, statusNotice))
        }
    }
    val top = active.firstOrNull() ?: return null
    return top.copy(queuedNoticeCount = (active.size - 1).coerceAtLeast(0))
}
