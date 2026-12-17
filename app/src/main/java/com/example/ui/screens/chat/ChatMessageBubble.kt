package com.example.ui.screens.chat

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.research.SourceEvaluationEngine
import com.example.domain.training.behaviour.FeedbackRating
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
fun ChatMessageBubble(
    item: ChatMessageItemUi,
    yuzinName: String,
    isWideLayout: Boolean,
    onPositiveFeedback: () -> Unit,
    onNegativeFeedback: () -> Unit,
    onRetry: (() -> Unit)?,
    onReplay: () -> Unit,
    onCopy: () -> Unit,
    onProposeResearchKnowledge: ((ChatMessageItemUi) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val message = item.message
    if (item.isUser) {
        UserMessageBubble(
            item = item,
            maxBubbleWidth = if (isWideLayout) 440.dp else 300.dp,
            modifier = modifier
        )
    } else {
        AssistantMessageBlock(
            item = item,
            yuzinName = yuzinName,
            onPositiveFeedback = onPositiveFeedback,
            onNegativeFeedback = onNegativeFeedback,
            onRetry = onRetry,
            onReplay = onReplay,
            onCopy = onCopy,
            onProposeResearchKnowledge = onProposeResearchKnowledge,
            modifier = modifier
        )
    }
}

@Composable
private fun UserMessageBubble(
    item: ChatMessageItemUi,
    maxBubbleWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val message = item.message
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("message_bubble_${message.id}"),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = YuzinComponentShapes.UserBubble,
            border = BorderStroke(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            ),
            modifier = Modifier.widthIn(max = maxBubbleWidth)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (item.formattedTime.isNotBlank()) {
                    Text(
                        text = item.formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantMessageBlock(
    item: ChatMessageItemUi,
    yuzinName: String,
    onPositiveFeedback: () -> Unit,
    onNegativeFeedback: () -> Unit,
    onRetry: (() -> Unit)?,
    onReplay: () -> Unit,
    onCopy: () -> Unit,
    onProposeResearchKnowledge: ((ChatMessageItemUi) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val message = item.message
    val semantic = YuzinTheme.colors
    val context = LocalContext.current
    var showCitationDetails by remember(message.id) { mutableStateOf(false) }
    var expandAllSources by remember(message.id) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("message_bubble_${message.id}"),
        horizontalAlignment = Alignment.Start
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = YuzinComponentShapes.AssistantCard,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header attribution & honest state badge (never internal codes/model IDs)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = yuzinName.ifBlank { "Yuzin" },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    when {
                        message.isResearched && message.researchStatus == "VERIFIED" -> {
                            AssistantContextChip(
                                icon = Icons.Rounded.Public,
                                label = "Web grounded",
                                tint = semantic.secondary
                            )
                        }
                        message.researchStatus == "UNAVAILABLE" || message.researchStatus == "NO_RESULTS" -> {
                            AssistantContextChip(
                                icon = Icons.Rounded.CloudOff,
                                label = "Unverified / Unavailable",
                                tint = semantic.warning
                            )
                        }
                        message.researchStatus == "DEVICE_ACTION" -> {
                            AssistantContextChip(
                                icon = Icons.Rounded.Bolt,
                                label = "Action",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        !message.isLiveGemini -> {
                            AssistantContextChip(
                                icon = Icons.Rounded.CloudOff,
                                label = "Local reply",
                                tint = semantic.warning
                            )
                        }
                    }
                }

                // Rich Markdown Body
                MarkdownMessageRenderer(
                    text = message.text,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    baseTextStyle = MaterialTheme.typography.bodyLarge
                )

                // Memory Learned Pill
                if (message.memoryExtracted.isNotBlank()) {
                    Surface(
                        color = semantic.secondary.copy(alpha = 0.12f),
                        shape = YuzinComponentShapes.Chip
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = semantic.secondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Saved: ${message.memoryExtracted}",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.secondary
                            )
                        }
                    }
                }

                // Grounded Web Sources (only validated http/https URLs)
                if (item.safeSources.isNotEmpty()) {
                    val displayedSources = if (expandAllSources) item.safeSources else item.safeSources.take(2)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Sources (${item.safeSources.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.safeSources.size > 2) {
                                TextButton(
                                    onClick = { expandAllSources = !expandAllSources },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("chat_sources_expand_btn_${message.id}")
                                ) {
                                    Text(if (expandAllSources) "Show fewer" else "View all (${item.safeSources.size})")
                                }
                            }
                        }
                        displayedSources.forEach { src ->
                            val metaTag = buildString {
                                if (src.domain.isNotBlank()) append(src.domain)
                                if (!src.publicationDate.isNullOrBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append(src.publicationDate)
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = YuzinComponentShapes.Chip,
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(YuzinComponentShapes.Chip)
                                    .clickable {
                                        if (SourceEvaluationEngine.isSafeOpenableUrl(src.url)) {
                                            try {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(src.url))
                                                )
                                            } catch (_: Throwable) {
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Link,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = src.title.ifBlank { src.domain },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (metaTag.isNotBlank()) {
                                            Text(
                                                text = "$metaTag • ${src.authorityTier.label}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (onProposeResearchKnowledge != null) {
                            OutlinedButton(
                                onClick = { onProposeResearchKnowledge(item) },
                                shape = YuzinComponentShapes.Chip,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag(
                                        if (item.isLatestAssistant) "chat_save_research_knowledge_btn"
                                        else "chat_save_research_knowledge_btn_${message.id}"
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.LibraryBooks,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Save to Knowledge Library",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                // Approved Knowledge Library Citations (tappable to inspect full sources)
                if (item.knowledgeCitations.isNotEmpty() || !item.knowledgeGapSummary.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = YuzinComponentShapes.Chip,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(YuzinComponentShapes.Chip)
                            .then(
                                if (item.knowledgeCitations.isNotEmpty()) {
                                    Modifier.clickable { showCitationDetails = true }
                                } else {
                                    Modifier
                                }
                            )
                            .testTag("chat_knowledge_citations_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (item.knowledgeCitations.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.LibraryBooks,
                                            contentDescription = "Approved Knowledge Library Sources",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Knowledge sources (${item.knowledgeCitations.size})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "Inspect",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                item.knowledgeCitations.take(4).forEach { citationLine ->
                                    Text(
                                        text = "• $citationLine",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!item.knowledgeGapSummary.isNullOrBlank()) {
                                Text(
                                    text = "Note: ${item.knowledgeGapSummary}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (showCitationDetails && item.knowledgeCitations.isNotEmpty()) {
                    YuzinBoundedDialog(
                        onDismissRequest = { showCitationDetails = false },
                        title = "Retrieved Knowledge Citations",
                        subtitle = "Verified passages retrieved from your approved Knowledge Library.",
                        confirmButton = {
                            TextButton(
                                onClick = { showCitationDetails = false },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("chat_citations_close_btn")
                            ) {
                                Text("Close")
                            }
                        }
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_citations_detail_dialog")
                        ) {
                            item.knowledgeCitations.forEachIndexed { idx, citation ->
                                Surface(
                                    shape = YuzinComponentShapes.Chip,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${idx + 1}. $citation",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            if (!item.knowledgeGapSummary.isNullOrBlank()) {
                                Text(
                                    text = "Retrieval Note: ${item.knowledgeGapSummary}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Fallback retry affordance when online reply wasn't used
                if (onRetry != null) {
                    if (!item.fallbackReason.isNullOrBlank()) {
                        Text(
                            text = item.fallbackReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onRetry,
                        shape = YuzinComponentShapes.Chip,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("retry_message_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Retry response",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Timestamp + Action Row (48dp touch targets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = item.formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onReplay,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("replay_speech_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Speak response aloud",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onCopy,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("copy_message_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy response",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onPositiveFeedback,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("feedback_pos_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbUp,
                                contentDescription = "Helpful response",
                                tint = if (item.feedbackRating == FeedbackRating.POSITIVE) {
                                    semantic.success
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onNegativeFeedback,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("feedback_neg_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbDown,
                                contentDescription = "Report issue with response",
                                tint = if (item.feedbackRating == FeedbackRating.NEGATIVE) {
                                    semantic.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantContextChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = YuzinComponentShapes.Pill
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}
