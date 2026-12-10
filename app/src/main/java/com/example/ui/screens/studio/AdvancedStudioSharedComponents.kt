package com.example.ui.screens.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.training.TrainingRole
import com.example.ui.components.YuzinBadge
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize
import com.example.ui.theme.resolveYuzinWindowSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioTopAppBar(
    title: String,
    subtitle: String? = null,
    titleTestTag: String,
    backTestTag: String,
    backContentDescription: String = "Back",
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(titleTestTag)
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(backTestTag)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = backContentDescription,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        actions = { actions() }
    )
}

@Composable
fun StudioSectionSwitcherBar(
    activeSection: StudioSection,
    onSelectSection: (StudioSection) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("studio_section_switcher")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = YuzinTheme.spacing.md, vertical = YuzinTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioSection.entries.forEach { section ->
                val selected = section == activeSection
                val icon: ImageVector = when (section) {
                    StudioSection.OVERVIEW -> Icons.Rounded.Tune
                    StudioSection.KNOWLEDGE -> Icons.AutoMirrored.Rounded.LibraryBooks
                    StudioSection.TRAINING -> Icons.Rounded.Science
                    StudioSection.EVALUATION -> Icons.AutoMirrored.Rounded.FactCheck
                    StudioSection.DIAGNOSTICS -> Icons.Rounded.Hub
                }
                FilterChip(
                    selected = selected,
                    onClick = { if (!selected) onSelectSection(section) },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(section.tag)
                )
            }
        }
    }
}

@Composable
fun StudioAdaptiveBody(
    modifier: Modifier = Modifier,
    maxContentWidth: Dp = 920.dp,
    content: @Composable ColumnScope.(windowSize: YuzinWindowSize, horizontalPad: Dp) -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentAlignment = Alignment.TopCenter
    ) {
        val windowSize = resolveYuzinWindowSize(maxWidth)
        val horizontalPad = YuzinTheme.spacing.screenHorizontalPadding(windowSize)
        val resolvedMaxWidth = when (windowSize) {
            YuzinWindowSize.COMPACT -> 640.dp
            YuzinWindowSize.MEDIUM -> 780.dp
            YuzinWindowSize.EXPANDED -> maxContentWidth
        }

        Column(
            modifier = Modifier
                .widthIn(max = resolvedMaxWidth)
                .fillMaxSize()
        ) {
            content(windowSize, horizontalPad)
        }
    }
}

@Composable
fun StudioHealthBadge(
    state: StudioHealthState,
    labelOverride: String? = null,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    val color: Color
    val container: Color
    val icon: ImageVector

    when (state) {
        StudioHealthState.HEALTHY -> {
            color = semantic.success
            container = semantic.successContainer
            icon = Icons.Rounded.CheckCircle
        }
        StudioHealthState.DEGRADED -> {
            color = semantic.warning
            container = semantic.warningContainer
            icon = Icons.Rounded.WarningAmber
        }
        StudioHealthState.UNAVAILABLE -> {
            color = semantic.error
            container = semantic.errorContainer
            icon = Icons.Rounded.ErrorOutline
        }
        StudioHealthState.UNKNOWN -> {
            color = MaterialTheme.colorScheme.onSurfaceVariant
            container = MaterialTheme.colorScheme.surfaceVariant
            icon = Icons.AutoMirrored.Rounded.HelpOutline
        }
    }

    YuzinBadge(
        label = labelOverride ?: state.label,
        containerColor = container,
        contentColor = color,
        icon = icon,
        modifier = modifier
    )
}

@Composable
fun StudioRoleBadge(
    role: TrainingRole,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    val fg = when (role) {
        TrainingRole.LAB_ADMIN -> semantic.success
        TrainingRole.USER_OWNER -> MaterialTheme.colorScheme.primary
        TrainingRole.GUEST_READ_ONLY -> semantic.warning
    }
    YuzinBadge(
        label = AdvancedStudioMapper.roleLabel(role),
        containerColor = fg.copy(alpha = 0.14f),
        contentColor = fg,
        modifier = modifier.testTag(testTag)
    )
}

@Composable
fun StudioBoundaryBanner(
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = YuzinComponentShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
    ) {
        Row(
            modifier = Modifier.padding(YuzinTheme.spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
