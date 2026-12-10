package com.example.ui.screens.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize

@Composable
fun DiagnosticsCategoriesSection(
    categories: List<DiagnosticCategoryModel>,
    windowSize: YuzinWindowSize,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("diagnostics_categories_section"),
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
    ) {
        YuzinSectionHeader(
            title = "Categorized System Health",
            subtitle = "8 domain diagnostics with privacy-safe status & actionable next steps"
        )

        if (windowSize == YuzinWindowSize.COMPACT) {
            categories.forEach { category ->
                DiagnosticCategoryCard(category = category)
            }
        } else {
            categories.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
                ) {
                    pair.forEach { category ->
                        DiagnosticCategoryCard(
                            category = category,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticCategoryCard(
    category: DiagnosticCategoryModel,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    YuzinSurfaceCard(
        modifier = modifier.testTag("diag_category_${category.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            StudioHealthBadge(state = category.state)
        }
        Text(
            text = category.summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        category.details.forEach { line ->
            Text(
                text = "• $line",
                style = YuzinTheme.typography.technical,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        category.guidance?.takeIf { it.isNotBlank() }?.let { guide ->
            Text(
                text = "Next: $guide",
                style = MaterialTheme.typography.bodySmall,
                color = if (category.state == StudioHealthState.UNAVAILABLE) semantic.error else MaterialTheme.colorScheme.primary
            )
        }
    }
}
