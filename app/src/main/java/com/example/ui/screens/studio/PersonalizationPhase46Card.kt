package com.example.ui.screens.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.personalization.GoalHabitRecord
import com.example.domain.personalization.GovernedProactiveSuggestion
import com.example.domain.personalization.PersonalizationDiagnosticsSnapshot
import com.example.domain.personalization.PersonalizationEvalReport
import com.example.domain.personalization.PersonalizationFeedbackKind
import com.example.domain.personalization.ProactiveGovernancePrefs
import com.example.domain.personalization.UserPreferenceRecord
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalizationPhase46Card(
    diagnostics: PersonalizationDiagnosticsSnapshot,
    preferences: List<UserPreferenceRecord>,
    governancePrefs: ProactiveGovernancePrefs,
    suggestions: List<GovernedProactiveSuggestion>,
    goals: List<GoalHabitRecord>,
    devEval: PersonalizationEvalReport?,
    heldOutEval: PersonalizationEvalReport?,
    onRefresh: () -> Unit,
    onUpdateGovernance: (ProactiveGovernancePrefs) -> Unit,
    onDismissSuggestion: (String) -> Unit,
    onSnoozeSuggestion: (String) -> Unit,
    onFeedback: (PersonalizationFeedbackKind, String?, String?) -> Unit,
    onRunEvaluations: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val activeSuggestions = suggestions.filter { it.suppressedReason == null }

    YuzinSurfaceCard(
        modifier = modifier.testTag("phase46_personalization_card")
    ) {
        YuzinSectionHeader(
            title = "Personalization & Proactive",
            subtitle = "User-controlled preferences, governed suggestions, goals & privacy safeguards",
            actionLabel = "Refresh",
            onActionClick = onRefresh
        )

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YuzinBadge(
                label = "Room v16 Reused",
                selected = !diagnostics.duplicateMemoryStoreCreated && diagnostics.roomSchemaPreservedV16,
                icon = Icons.Outlined.CheckCircle
            )
            YuzinBadge(
                label = if (governancePrefs.enabled) "Suggestions On" else "Suggestions Off",
                selected = governancePrefs.enabled,
                icon = Icons.Outlined.NotificationsActive
            )
            YuzinBadge(
                label = "No Background AI",
                selected = !diagnostics.backgroundAiJobsEnabled,
                icon = Icons.Outlined.Shield
            )
            YuzinBadge(
                label = "Calendar: Not Connected",
                selected = false,
                icon = Icons.Outlined.Block
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Current message instructions always override stored preferences. Repeated behavior stays unconfirmed until you approve it, and private chats are never used for training.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            P46MetricTile("Prefs", "${diagnostics.activePreferencesCount} (${diagnostics.confirmedPreferencesCount} conf.)", Modifier.weight(1f))
            P46MetricTile("Active Sug.", "${diagnostics.activeSuggestionsCount}", Modifier.weight(1f))
            P46MetricTile("Goals", "${diagnostics.trackedGoalsCount}", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            P46MetricTile("Dismissed", "${diagnostics.dismissedSuggestionsCount}", Modifier.weight(1f))
            P46MetricTile("Blocked Sens.", "${diagnostics.sensitiveBlockedCount}", Modifier.weight(1f))
            P46MetricTile("Feedback", "${diagnostics.feedbackEventsCount}", Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Enable proactive suggestions", style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = governancePrefs.enabled,
                onCheckedChange = { onUpdateGovernance(governancePrefs.copy(enabled = it)) },
                modifier = Modifier.testTag("phase46_proactive_toggle")
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Respect Quiet Hours (${governancePrefs.quietStartHour}:00–${governancePrefs.quietEndHour}:00)", style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = governancePrefs.quietHoursEnabled,
                onCheckedChange = { onUpdateGovernance(governancePrefs.copy(quietHoursEnabled = it)) },
                modifier = Modifier.testTag("phase46_quiet_hours_toggle")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text("Quick Feedback (updates preferences locally, never model weights)", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = false,
                onClick = { onFeedback(PersonalizationFeedbackKind.HELPFUL, null, null) },
                label = { Text("Helpful") },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("phase46_fb_helpful")
            )
            FilterChip(
                selected = false,
                onClick = { onFeedback(PersonalizationFeedbackKind.TOO_DETAILED, null, null) },
                label = { Text("Too detailed") },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("phase46_fb_too_detailed")
            )
            FilterChip(
                selected = false,
                onClick = { onFeedback(PersonalizationFeedbackKind.TOO_BRIEF, null, null) },
                label = { Text("Too brief") },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("phase46_fb_too_brief")
            )
            FilterChip(
                selected = false,
                onClick = { onFeedback(PersonalizationFeedbackKind.IRRELEVANT, null, null) },
                label = { Text("Irrelevant") },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("phase46_fb_irrelevant")
            )
        }

        if (activeSuggestions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text("Active Governed Suggestions (${activeSuggestions.size})", style = MaterialTheme.typography.labelMedium)
            Spacer(modifier = Modifier.height(6.dp))
            activeSuggestions.take(3).forEach { sug ->
                YuzinSurfaceCard(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth().testTag("phase46_sug_${sug.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sug.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(sug.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "Why: ${sug.reasonForSuggestion} (${sug.sourceContext})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            IconButton(
                                onClick = { onSnoozeSuggestion(sug.id) },
                                modifier = Modifier.testTag("phase46_snooze_${sug.id}")
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = "Snooze suggestion", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onDismissSuggestion(sug.id) },
                                modifier = Modifier.testTag("phase46_dismiss_${sug.id}")
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Dismiss suggestion", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onRunEvaluations,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("phase46_run_evals_btn")
            ) {
                Icon(Icons.Outlined.Assessment, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Run Phase 46 Eval")
            }
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("phase46_refresh_btn")
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh personalization diagnostics", modifier = Modifier.size(18.dp))
            }
        }

        if (devEval != null || heldOutEval != null) {
            Spacer(modifier = Modifier.height(8.dp))
            devEval?.let { r ->
                Text("DEV Split: ${r.passedCases}/${r.totalCases} passed", style = MaterialTheme.typography.bodySmall)
            }
            heldOutEval?.let { r ->
                Text("HELD-OUT Split: ${r.passedCases}/${r.totalCases} passed (isolated)", style = MaterialTheme.typography.bodySmall)
                Text(r.honestDisclosure, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        TextButton(
            onClick = { showDetails = !showDetails },
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("phase46_toggle_details_btn")
        ) {
            Icon(
                imageVector = if (showDetails) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (showDetails) "Hide personalization details" else "Show personalization details",
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(if (showDetails) "Hide Prefs & Goals (${preferences.size}/${goals.size})" else "Show Prefs & Goals (${preferences.size}/${goals.size})")
        }

        if (showDetails) {
            if (preferences.isEmpty() && goals.isEmpty()) {
                Text(
                    text = "No stored preferences or active tracked goals yet. Yuzin will adapt only as you approve preferences or add goals.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                preferences.take(6).forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.PersonOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = "${p.category.displayLabel}: ${p.value} · ${p.provenance.displayLabel}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                goals.take(5).forEach { g ->
                    Text(
                        text = "• [${g.kind.displayLabel}/${g.status.displayLabel}] ${g.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun P46MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
