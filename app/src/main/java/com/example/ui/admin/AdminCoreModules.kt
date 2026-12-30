package com.example.ui.admin

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Poll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.data.remote.AdminRewardDto
import com.example.data.remote.AdminSurveyDto
import com.example.data.remote.AdminSurveyQuestionDto
import com.example.data.remote.AdminTaskDto
import com.example.data.remote.ProfileDto
import com.example.domain.AccessContext
import com.example.domain.AdminModule
import com.example.domain.AdminPermission
import com.example.ui.components.BadgeTone
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.PrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular
import java.util.UUID

// --- 1. OVERVIEW ---
@Composable
internal fun AdminOverviewModule(
    state: AdminUiState,
    onOpenModule: (AdminModule) -> Unit,
) {
    val metrics = state.overview
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AdminSimulatedNotice() }
        if (metrics == null) {
            item {
                AdminSectionCard {
                    Text("No metrics loaded yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Connect Supabase with SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY to inspect live platform KPIs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard("Total Users", metrics.totalUsers.toString(), "${metrics.activeUsers} active", Modifier.weight(1f)) {
                        onOpenModule(AdminModule.USERS)
                    }
                    KpiCard("Published Tasks", metrics.publishedTasks.toString(), "${metrics.pendingSubmissions} awaiting review", Modifier.weight(1f)) {
                        onOpenModule(AdminModule.TASKS)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard(
                        "Pending Payouts",
                        metrics.pendingWithdrawals.toString(),
                        CurrencyFormatter.formatCents(metrics.pendingWithdrawalCents, AppCurrency.USD),
                        Modifier.weight(1f),
                    ) { onOpenModule(AdminModule.WALLET) }
                    KpiCard(
                        "Open Support",
                        metrics.openTickets.toString(),
                        "${metrics.openFraudReports} fraud reports",
                        Modifier.weight(1f),
                    ) { onOpenModule(AdminModule.SUPPORT) }
                }
            }
            item {
                AdminSectionCard {
                    Text("Ledger Totals (Integer Minor Units)", style = MaterialTheme.typography.titleMedium)
                    MetricRow("Outstanding Points", CurrencyFormatter.formatPoints(metrics.totalPointsOutstanding.toInt()))
                    MetricRow("Outstanding Cash", CurrencyFormatter.formatCents(metrics.totalCashOutstandingCents, AppCurrency.USD))
                    MetricRow("Total Redemptions", metrics.totalRedemptions.toString())
                    MetricRow("Immutable Ledger Rows", metrics.totalLedgerEntries.toString())
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    AdminSectionCard(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.headlineMedium.tabular(), color = MaterialTheme.colorScheme.onSurface)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp)) {
            Text("Inspect")
        }
    }
}

@Composable
internal fun MetricRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.tabular().copy(fontWeight = FontWeight.SemiBold))
    }
}

// --- 2. USERS ---
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminUsersModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var selectedUser by remember { mutableStateOf<ProfileDto?>(null) }
    var statusReason by remember { mutableStateOf("") }
    var statusValidationError by remember { mutableStateOf<String?>(null) }
    var pendingStatusChange by remember { mutableStateOf<Triple<ProfileDto, String, String>?>(null) }
    val filtered = state.users.filter {
        val q = state.userSearch.trim().lowercase()
        q.isEmpty() || it.email.lowercase().contains(q) || it.fullName.lowercase().contains(q)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = state.userSearch,
                onValueChange = viewModel::updateUserSearch,
                label = { Text("Search users by name or email") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.Group,
                    title = if (state.userSearch.isBlank()) "No users loaded" else "No matching users",
                    message = if (state.userSearch.isBlank()) {
                        "Registered Amberly accounts will appear here once synced from Supabase."
                    } else {
                        "Try clearing the search query to view all accounts."
                    },
                )
            }
        }
        items(filtered, key = { it.id }) { user ->
            AdminSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(user.fullName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Tasks: ${user.completedTasksCount} · Surveys: ${user.completedSurveysCount} · Streak: ${user.streakDays}d",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusBadge(
                        label = user.accountStatus,
                        tone = when (user.accountStatus) {
                            "ACTIVE" -> BadgeTone.SUCCESS
                            "RESTRICTED" -> BadgeTone.WARNING
                            else -> BadgeTone.ERROR
                        },
                    )
                }
                if (access.hasPermission(AdminPermission.USERS_MANAGE)) {
                    OutlinedButton(onClick = {
                        selectedUser = user
                        statusReason = user.statusReason.orEmpty()
                        statusValidationError = null
                    }) {
                        Text("Manage Status")
                    }
                }
            }
        }
    }

    selectedUser?.let { target ->
        AlertDialog(
            onDismissRequest = { selectedUser = null },
            title = { Text("Account Status: ${target.fullName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = statusReason,
                        onValueChange = {
                            statusReason = it
                            statusValidationError = null
                        },
                        label = { Text("Audit reason (required)") },
                        isError = statusValidationError != null,
                        supportingText = statusValidationError?.let { msg -> { Text(msg) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        fun applyStatus(nextStatus: String) {
                            if (statusReason.trim().isEmpty()) {
                                statusValidationError = "Enter an audit reason before changing status."
                                return
                            }
                            if (nextStatus == "ACTIVE") {
                                viewModel.updateUserStatus(target.id, nextStatus, statusReason.trim())
                                selectedUser = null
                            } else {
                                pendingStatusChange = Triple(target, nextStatus, statusReason.trim())
                                selectedUser = null
                            }
                        }
                        Button(onClick = { applyStatus("ACTIVE") }) { Text("Activate") }
                        OutlinedButton(onClick = { applyStatus("RESTRICTED") }) { Text("Restrict") }
                        OutlinedButton(onClick = { applyStatus("SUSPENDED") }) { Text("Suspend") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedUser = null }) { Text("Close") } },
        )
    }

    pendingStatusChange?.let { (target, nextStatus, reason) ->
        ConfirmActionDialog(
            title = "Mark ${target.fullName} as $nextStatus?",
            body = "Reason: $reason. Restricted and suspended accounts cannot claim tasks, redeem rewards, or request withdrawals.",
            confirmLabel = "Confirm $nextStatus",
            destructive = nextStatus == "SUSPENDED",
            onConfirm = {
                viewModel.updateUserStatus(target.id, nextStatus, reason)
                pendingStatusChange = null
            },
            onDismiss = { pendingStatusChange = null },
        )
    }
}

// --- 3. TASKS & OFFERS ---
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminTasksModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var editingTask by remember { mutableStateOf<AdminTaskDto?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var partner by remember { mutableStateOf("Amberly") }
    var category by remember { mutableStateOf("TASKS") }
    var points by remember { mutableStateOf("150") }
    var cashCents by remember { mutableStateOf("0") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var pendingSubReview by remember { mutableStateOf<Pair<com.example.data.remote.TaskSubmissionDto, Boolean>?>(null) }
    val ext = AmberlyThemeDefaults.colors
    val filteredTasks = remember(state.tasks, searchQuery, statusFilter) {
        val q = searchQuery.trim().lowercase()
        state.tasks.filter { task ->
            val matchesQ = q.isEmpty() || task.title.lowercase().contains(q) || task.partnerName.lowercase().contains(q)
            val matchesStatus = statusFilter == "ALL" || task.status == statusFilter
            matchesQ && matchesStatus
        }
    }

    fun openCreate() {
        editingTask = null
        title = ""
        description = ""
        partner = "Amberly"
        category = "TASKS"
        points = "150"
        cashCents = "0"
        validationError = null
        showDialog = true
    }

    fun openEdit(task: AdminTaskDto) {
        editingTask = task
        title = task.title
        description = task.description
        partner = task.partnerName
        category = task.category
        points = task.rewardPoints.toString()
        cashCents = task.rewardCashCents.toString()
        validationError = null
        showDialog = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access.hasPermission(AdminPermission.TASKS_MANAGE)) {
            item {
                PrimaryButton(text = "Create Task / Offer", onClick = ::openCreate, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search tasks or partners") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ALL", "PUBLISHED", "DRAFT", "PAUSED").forEach { st ->
                        FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
                    }
                }
            }
        }
        if (filteredTasks.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.AutoMirrored.Outlined.Assignment,
                    title = if (state.tasks.isEmpty()) "No tasks yet" else "No matching tasks",
                    message = if (state.tasks.isEmpty()) "Create a task or offer above to populate the catalog." else "Adjust your search or status filter.",
                )
            }
        }
        items(filteredTasks, key = { it.id }) { task ->
            AdminSectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(task.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text(
                            "${task.category} · ${task.rewardPoints} pts · ${CurrencyFormatter.formatCents(task.rewardCashCents, AppCurrency.USD)}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusBadge(
                        label = task.status,
                        tone = if (task.status == "PUBLISHED") BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                    )
                }
                if (access.hasPermission(AdminPermission.TASKS_MANAGE)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { openEdit(task) }) { Text("Edit") }
                        if (task.status != "PUBLISHED") {
                            OutlinedButton(onClick = { viewModel.setTaskStatus(task.id, "PUBLISHED") }) { Text("Publish") }
                        } else {
                            OutlinedButton(onClick = { viewModel.setTaskStatus(task.id, "PAUSED") }) { Text("Pause") }
                        }
                    }
                }
            }
        }
        item {
            HorizontalDivider(color = ext.border)
            Text("Submissions (${state.taskSubmissions.size})", style = MaterialTheme.typography.titleMedium)
        }
        if (state.taskSubmissions.isEmpty()) {
            item {
                Text(
                    "No task submissions awaiting review.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(state.taskSubmissions, key = { it.id }) { sub ->
            AdminSectionCard {
                Text("Task: ${sub.taskId} · User: ${sub.userId.take(8)}…", style = MaterialTheme.typography.titleSmall)
                Text("Status: ${sub.status} · Credited: ${sub.rewardCredited}", style = MaterialTheme.typography.bodySmall)
                if (access.hasPermission(AdminPermission.TASKS_MANAGE) && !sub.rewardCredited) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pendingSubReview = sub to true }) { Text("Approve") }
                        OutlinedButton(onClick = { pendingSubReview = sub to false }) { Text("Reject") }
                    }
                }
            }
        }
    }

    pendingSubReview?.let { (sub, approve) ->
        ConfirmActionDialog(
            title = if (approve) "Approve & credit submission?" else "Reject submission?",
            body = if (approve) {
                "Credits the task reward to user ${sub.userId.take(8)}… and records an immutable ledger entry."
            } else {
                "Declines task submission for user ${sub.userId.take(8)}… without crediting points or cash."
            },
            confirmLabel = if (approve) "Approve & Credit" else "Reject",
            destructive = !approve,
            onConfirm = {
                viewModel.reviewSubmission(
                    sub.id,
                    approve,
                    if (approve) "Verified by staff" else "Proof incomplete",
                )
                pendingSubReview = null
            },
            onDismiss = { pendingSubReview = null },
        )
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editingTask == null) "New Task / Offer" else "Edit Task / Offer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it; validationError = null }, label = { Text("Title (required)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(partner, { partner = it; validationError = null }, label = { Text("Partner name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("TASKS", "OFFERS", "CHALLENGES").forEach { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    OutlinedTextField(points, { points = it.filter(Char::isDigit); validationError = null }, label = { Text("Reward points") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(cashCents, { cashCents = it.filter(Char::isDigit); validationError = null }, label = { Text("Cash cents (integer)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    validationError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanTitle = title.trim()
                    val pts = points.toIntOrNull() ?: 0
                    val cents = cashCents.toLongOrNull() ?: 0L
                    when {
                        cleanTitle.isEmpty() -> validationError = "Enter a task title."
                        pts <= 0 && cents <= 0L -> validationError = "Enter positive reward points or cash cents."
                        else -> {
                            val grant = when {
                                pts > 0 && cents > 0L -> "POINTS_AND_CASH"
                                cents > 0L -> "CASH_ONLY"
                                else -> "POINTS_ONLY"
                            }
                            val base = editingTask
                            viewModel.saveTask(
                                if (base != null) {
                                    base.copy(
                                        title = cleanTitle,
                                        description = description.trim(),
                                        partnerName = partner.trim().ifBlank { "Amberly" },
                                        category = category,
                                        grantType = grant,
                                        rewardPoints = pts,
                                        rewardCashCents = cents,
                                    )
                                } else {
                                    AdminTaskDto(
                                        id = "task_${UUID.randomUUID().toString().take(8)}",
                                        title = cleanTitle,
                                        description = description.trim(),
                                        partnerName = partner.trim().ifBlank { "Amberly" },
                                        category = category,
                                        grantType = grant,
                                        rewardPoints = pts,
                                        rewardCashCents = cents,
                                        status = "DRAFT",
                                    )
                                },
                            )
                            showDialog = false
                        }
                    }
                }) { Text(if (editingTask == null) "Save Draft" else "Save Changes") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } },
        )
    }
}

// --- 4. SURVEYS ---
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminSurveysModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var editingSurvey by remember { mutableStateOf<AdminSurveyDto?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var rewardPts by remember { mutableStateOf("200") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var newQuestionPrompt by remember { mutableStateOf("") }
    var newQuestionType by remember { mutableStateOf("SHORT_TEXT") }
    var surveySearch by remember { mutableStateOf("") }
    var surveyStatusFilter by remember { mutableStateOf("ALL") }
    var pendingRespReview by remember { mutableStateOf<Pair<com.example.data.remote.SurveyResponseDto, Boolean>?>(null) }
    val filteredSurveys = remember(state.surveys, surveySearch, surveyStatusFilter) {
        val q = surveySearch.trim().lowercase()
        state.surveys.filter { s ->
            val matchesQ = q.isEmpty() || s.title.lowercase().contains(q)
            val matchesStatus = surveyStatusFilter == "ALL" || s.status == surveyStatusFilter
            matchesQ && matchesStatus
        }
    }

    fun openCreate() {
        editingSurvey = null
        title = ""
        rewardPts = "200"
        validationError = null
        showDialog = true
    }

    fun openEdit(survey: AdminSurveyDto) {
        editingSurvey = survey
        title = survey.title
        rewardPts = survey.rewardPoints.toString()
        validationError = null
        showDialog = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access.hasPermission(AdminPermission.SURVEYS_MANAGE)) {
            item {
                PrimaryButton(text = "Create Survey", onClick = ::openCreate, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = surveySearch,
                    onValueChange = { surveySearch = it },
                    label = { Text("Search surveys") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ALL", "PUBLISHED", "DRAFT", "PAUSED").forEach { st ->
                        FilterChip(selected = surveyStatusFilter == st, onClick = { surveyStatusFilter = st }, label = { Text(st) })
                    }
                }
            }
        }
        if (filteredSurveys.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.Poll,
                    title = if (state.surveys.isEmpty()) "No surveys yet" else "No matching surveys",
                    message = if (state.surveys.isEmpty()) "Create a survey above and add questions to start collecting responses." else "Adjust your search or status filter.",
                )
            }
        }
        items(filteredSurveys, key = { it.id }) { survey ->
            AdminSectionCard(modifier = Modifier.animateContentSize()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(survey.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text("${survey.rewardPoints} pts · ${survey.estimatedMinutes} min", style = MaterialTheme.typography.bodySmall.tabular())
                    }
                    StatusBadge(survey.status, if (survey.status == "PUBLISHED") BadgeTone.SUCCESS else BadgeTone.NEUTRAL)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = { viewModel.openSurveyQuestions(survey.id) }) { Text("Questions") }
                    if (access.hasPermission(AdminPermission.SURVEYS_MANAGE)) {
                        OutlinedButton(onClick = { openEdit(survey) }) { Text("Edit") }
                        if (survey.status != "PUBLISHED") {
                            OutlinedButton(onClick = { viewModel.saveSurvey(survey.copy(status = "PUBLISHED")) }) { Text("Publish") }
                        } else {
                            OutlinedButton(onClick = { viewModel.saveSurvey(survey.copy(status = "PAUSED")) }) { Text("Pause") }
                        }
                    }
                }
                if (state.selectedSurveyId == survey.id) {
                    if (state.selectedSurveyQuestions.isEmpty()) {
                        Text("No questions added yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    state.selectedSurveyQuestions.forEachIndexed { idx, q ->
                        Text("${idx + 1}. ${q.prompt} (${q.questionType})", style = MaterialTheme.typography.bodySmall)
                    }
                    if (access.hasPermission(AdminPermission.SURVEYS_MANAGE)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("SHORT_TEXT", "SINGLE_CHOICE", "RATING_SCALE").forEach { qt ->
                                FilterChip(
                                    selected = newQuestionType == qt,
                                    onClick = { newQuestionType = qt },
                                    label = { Text(qt.replace("_", " ")) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                newQuestionPrompt,
                                { newQuestionPrompt = it },
                                label = { Text("Add question prompt") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                            )
                            Button(onClick = {
                                val prompt = newQuestionPrompt.trim()
                                if (prompt.isEmpty()) {
                                    viewModel.setValidationError("Enter a question prompt before adding.")
                                } else {
                                    viewModel.addSurveyQuestion(
                                        AdminSurveyQuestionDto(
                                            surveyId = survey.id,
                                            position = state.selectedSurveyQuestions.size + 1,
                                            prompt = prompt,
                                            questionType = newQuestionType,
                                        ),
                                    )
                                    newQuestionPrompt = ""
                                }
                            }) { Text("Add") }
                        }
                    }
                }
            }
        }
        item { Text("Submitted Responses (${state.surveyResponses.size})", style = MaterialTheme.typography.titleMedium) }
        if (state.surveyResponses.isEmpty()) {
            item {
                Text(
                    "No survey responses submitted yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(state.surveyResponses, key = { it.id }) { resp ->
            AdminSectionCard {
                Text("Survey: ${resp.surveyId} · User: ${resp.userId.take(8)}…", style = MaterialTheme.typography.titleSmall)
                Text("Status: ${resp.status} · Credited: ${resp.rewardCredited}", style = MaterialTheme.typography.bodySmall)
                if (access.hasPermission(AdminPermission.SURVEYS_MANAGE) && !resp.rewardCredited) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pendingRespReview = resp to true }) { Text("Approve Reward") }
                        OutlinedButton(onClick = { pendingRespReview = resp to false }) { Text("Reject") }
                    }
                }
            }
        }
    }

    pendingRespReview?.let { (resp, approve) ->
        ConfirmActionDialog(
            title = if (approve) "Approve survey reward?" else "Reject survey response?",
            body = if (approve) {
                "Credits the survey reward to user ${resp.userId.take(8)}… and sends a notification."
            } else {
                "Declines the survey response for user ${resp.userId.take(8)}… without crediting rewards."
            },
            confirmLabel = if (approve) "Approve Reward" else "Reject",
            destructive = !approve,
            onConfirm = {
                viewModel.reviewSurveyResponse(resp.id, approve, if (approve) "Approved" else "Low quality")
                pendingRespReview = null
            },
            onDismiss = { pendingRespReview = null },
        )
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editingSurvey == null) "New Survey" else "Edit Survey") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it; validationError = null }, label = { Text("Survey title (required)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(rewardPts, { rewardPts = it.filter(Char::isDigit); validationError = null }, label = { Text("Reward points") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    validationError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanTitle = title.trim()
                    val pts = rewardPts.toIntOrNull() ?: 0
                    when {
                        cleanTitle.isEmpty() -> validationError = "Enter a survey title."
                        pts <= 0 -> validationError = "Enter reward points greater than 0."
                        else -> {
                            val base = editingSurvey
                            viewModel.saveSurvey(
                                if (base != null) {
                                    base.copy(title = cleanTitle, rewardPoints = pts)
                                } else {
                                    AdminSurveyDto(
                                        id = "srv_${UUID.randomUUID().toString().take(8)}",
                                        title = cleanTitle,
                                        rewardPoints = pts,
                                        status = "DRAFT",
                                    )
                                },
                            )
                            showDialog = false
                        }
                    }
                }) { Text(if (editingSurvey == null) "Create" else "Save Changes") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } },
        )
    }
}

// --- 5. REWARDS CATALOG ---
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminRewardsModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var editingReward by remember { mutableStateOf<AdminRewardDto?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf("Amberly") }
    var requiredPoints by remember { mutableStateOf("500") }
    var valueCents by remember { mutableStateOf("500") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var rewardSearch by remember { mutableStateOf("") }
    var availabilityFilter by remember { mutableStateOf("ALL") }
    val filteredRewards = remember(state.rewards, rewardSearch, availabilityFilter) {
        val q = rewardSearch.trim().lowercase()
        state.rewards.filter { r ->
            val matchesQ = q.isEmpty() || r.title.lowercase().contains(q) || r.provider.lowercase().contains(q)
            val matchesAvail = when (availabilityFilter) {
                "ACTIVE" -> r.isAvailable
                "HIDDEN" -> !r.isAvailable
                else -> true
            }
            matchesQ && matchesAvail
        }
    }

    fun openCreate() {
        editingReward = null
        title = ""
        provider = "Amberly"
        requiredPoints = "500"
        valueCents = "500"
        validationError = null
        showDialog = true
    }

    fun openEdit(reward: AdminRewardDto) {
        editingReward = reward
        title = reward.title
        provider = reward.provider
        requiredPoints = reward.requiredPoints.toString()
        valueCents = reward.valueCents.toString()
        validationError = null
        showDialog = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access.hasPermission(AdminPermission.REWARDS_MANAGE)) {
            item {
                PrimaryButton(text = "Add Catalog Reward", onClick = ::openCreate, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rewardSearch,
                    onValueChange = { rewardSearch = it },
                    label = { Text("Search rewards or providers") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ALL", "ACTIVE", "HIDDEN").forEach { st ->
                        FilterChip(selected = availabilityFilter == st, onClick = { availabilityFilter = st }, label = { Text(st) })
                    }
                }
            }
        }
        if (filteredRewards.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.CardGiftcard,
                    title = if (state.rewards.isEmpty()) "No catalog rewards" else "No matching rewards",
                    message = if (state.rewards.isEmpty()) "Add a reward item above so members can redeem earned points." else "Adjust your search or availability filter.",
                )
            }
        }
        items(filteredRewards, key = { it.id }) { reward ->
            AdminSectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(reward.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text(
                            "${reward.provider} · ${reward.requiredPoints} pts · ${CurrencyFormatter.formatCents(reward.valueCents, AppCurrency.USD)} · Stock: ${reward.inventoryCount ?: "Unlimited"}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusBadge(if (reward.isAvailable) "Active" else "Hidden", if (reward.isAvailable) BadgeTone.SUCCESS else BadgeTone.NEUTRAL)
                }
                if (access.hasPermission(AdminPermission.REWARDS_MANAGE)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { openEdit(reward) }) { Text("Edit") }
                        OutlinedButton(onClick = { viewModel.saveReward(reward.copy(isAvailable = !reward.isAvailable)) }) {
                            Text(if (reward.isAvailable) "Pause Reward" else "Enable Reward")
                        }
                    }
                }
            }
        }
        item { Text("Recent Redemptions (${state.redemptions.size})", style = MaterialTheme.typography.titleMedium) }
        if (state.redemptions.isEmpty()) {
            item {
                Text(
                    "No reward redemptions recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(state.redemptions, key = { it.id }) { red ->
            AdminSectionCard {
                MetricRow("${red.rewardId} · ${red.userId.take(8)}…", "${red.pointsSpent} pts")
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editingReward == null) "Add Reward Item" else "Edit Reward Item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it; validationError = null }, label = { Text("Title (required)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(provider, { provider = it; validationError = null }, label = { Text("Provider (required)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(requiredPoints, { requiredPoints = it.filter(Char::isDigit); validationError = null }, label = { Text("Required points") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(valueCents, { valueCents = it.filter(Char::isDigit); validationError = null }, label = { Text("Value cents") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    validationError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanTitle = title.trim()
                    val cleanProvider = provider.trim()
                    val pts = requiredPoints.toIntOrNull() ?: 0
                    val cents = valueCents.toLongOrNull() ?: 0L
                    when {
                        cleanTitle.isEmpty() || cleanProvider.isEmpty() ->
                            validationError = "Enter both a title and provider."
                        pts <= 0 || cents <= 0L ->
                            validationError = "Points and value cents must both be greater than 0."
                        else -> {
                            val base = editingReward
                            viewModel.saveReward(
                                if (base != null) {
                                    base.copy(
                                        title = cleanTitle,
                                        provider = cleanProvider,
                                        requiredPoints = pts,
                                        valueCents = cents,
                                    )
                                } else {
                                    AdminRewardDto(
                                        id = "rw_${UUID.randomUUID().toString().take(8)}",
                                        title = cleanTitle,
                                        provider = cleanProvider,
                                        category = "GIFT_CARDS",
                                        requiredPoints = pts,
                                        valueCents = cents,
                                    )
                                },
                            )
                            showDialog = false
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } },
        )
    }
}
