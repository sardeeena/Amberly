package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.TaskCategory
import com.example.data.TaskDifficulty
import com.example.data.TaskSortOption
import com.example.ui.components.AmberlySearchBar
import com.example.ui.components.CategoryChipRow
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FeaturedOpportunityCard
import com.example.ui.components.LoadingSkeletonCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TaskCard
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    state: RewardsUiState,
    isWideLayout: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (TaskCategory) -> Unit,
    onSelectDifficulty: (TaskDifficulty?) -> Unit,
    onSelectSort: (TaskSortOption) -> Unit,
    onClearFilters: () -> Unit,
    onOpenTask: (String) -> Unit,
) {
    var showFilterSheet by remember { mutableStateOf(false) }
    val ext = AmberlyThemeDefaults.colors
    val tasks = state.filteredTasks
    val showFeaturedStrip = state.selectedTaskCategory == TaskCategory.ALL &&
        state.taskSearchQuery.isBlank() &&
        state.selectedDifficulty == null
    val featured = state.tasks.filter { it.isFeatured }
    val activeFilterCount = (if (state.selectedDifficulty != null) 1 else 0) +
        (if (state.selectedSort != TaskSortOption.RECOMMENDED) 1 else 0)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("tasks_screen"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tasks & Surveys",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "${tasks.size} opportunities matched for you",
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        onClick = { showFilterSheet = true },
                        shape = RoundedCornerShape(12.dp),
                        color = if (activeFilterCount > 0) ext.accentSoft else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else ext.border,
                        ),
                        modifier = Modifier.testTag("tasks_filter_button"),
                    ) {
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FilterList,
                                contentDescription = "Filter and sort",
                                tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (activeFilterCount > 0) "Sort ($activeFilterCount)" else "Sort",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (activeFilterCount > 0) ext.onAccentSoft else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                AmberlySearchBar(
                    query = state.taskSearchQuery,
                    onQueryChange = onSearchChange,
                    placeholder = "Search surveys, brands, or games",
                )
            }
        }

        item {
            CategoryChipRow(
                items = TaskCategory.entries,
                selectedItem = state.selectedTaskCategory,
                labelProvider = { it.label },
                onSelect = onSelectCategory,
            )
        }

        if (state.isTasksLoading) {
            items(4) {
                LoadingSkeletonCard(modifier = Modifier.padding(horizontal = 20.dp))
            }
        } else if (tasks.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.SearchOff,
                    title = "No matching tasks",
                    message = "Try adjusting your search phrase, category, or difficulty filter.",
                    actionLabel = "Reset filters",
                    onAction = onClearFilters,
                )
            }
        } else {
            if (showFeaturedStrip) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Featured opportunities",
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(featured, key = { "feat_${it.id}" }) { task ->
                                FeaturedOpportunityCard(
                                    task = task,
                                    currency = state.settings.currency,
                                    onClick = { onOpenTask(task.id) },
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = if (state.selectedTaskCategory == TaskCategory.ALL) "All opportunities" else state.selectedTaskCategory.label,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }

            if (isWideLayout) {
                items(tasks.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { task ->
                            TaskCard(
                                task = task,
                                currency = state.settings.currency,
                                onClick = { onOpenTask(task.id) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    TaskCard(
                        task = task,
                        currency = state.settings.currency,
                        onClick = { onOpenTask(task.id) },
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }
    }

    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Sort & Filter",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    TextButton(
                        onClick = {
                            onClearFilters()
                            showFilterSheet = false
                        },
                    ) {
                        Text("Reset all", color = MaterialTheme.colorScheme.secondary)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Sort by",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TaskSortOption.entries.forEach { option ->
                        val selected = option == state.selectedSort
                        Surface(
                            onClick = { onSelectSort(option) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) ext.accentSoft else MaterialTheme.colorScheme.background,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else ext.border,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                    color = if (selected) ext.onAccentSoft else MaterialTheme.colorScheme.onSurface,
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Difficulty",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf<TaskDifficulty?>(null) + TaskDifficulty.entries.map { it }
                            .forEach { diff ->
                                val selected = state.selectedDifficulty == diff
                                Surface(
                                    onClick = { onSelectDifficulty(diff) },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.background,
                                    border = if (selected) null else BorderStroke(1.dp, ext.border),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .padding(vertical = 4.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = diff?.label ?: "Any",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                    }
                }
            }
        }
    }
}
