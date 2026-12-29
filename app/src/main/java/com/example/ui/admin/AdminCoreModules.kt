package com.example.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
@Composable
internal fun AdminUsersModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var selectedUser by remember { mutableStateOf<ProfileDto?>(null) }
    var statusReason by remember { mutableStateOf("") }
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { selectedUser = user; statusReason = user.statusReason.orEmpty() }) {
                            Text("Manage Status")
                        }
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
                        onValueChange = { statusReason = it },
                        label = { Text("Audit reason") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = {
                            viewModel.updateUserStatus(target.id, "ACTIVE", statusReason)
                            selectedUser = null
                        }) { Text("Activate") }
                        OutlinedButton(onClick = {
                            viewModel.updateUserStatus(target.id, "RESTRICTED", statusReason)
                            selectedUser = null
                        }) { Text("Restrict") }
                        OutlinedButton(onClick = {
                            viewModel.updateUserStatus(target.id, "SUSPENDED", statusReason)
                            selectedUser = null
                        }) { Text("Suspend") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedUser = null }) { Text("Close") } },
        )
    }
}

// --- 3. TASKS & OFFERS ---
@Composable
internal fun AdminTasksModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var showCreate by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var partner by remember { mutableStateOf("Amberly") }
    var points by remember { mutableStateOf("150") }
    var cashCents by remember { mutableStateOf("0") }
    val ext = AmberlyThemeDefaults.colors

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access.hasPermission(AdminPermission.TASKS_MANAGE)) {
            item {
                PrimaryButton(text = "Create Task / Offer", onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth())
            }
        }
        items(state.tasks, key = { it.id }) { task ->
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.setTaskStatus(task.id, "PUBLISHED") }) { Text("Publish") }
                        OutlinedButton(onClick = { viewModel.setTaskStatus(task.id, "PAUSED") }) { Text("Pause") }
                    }
                }
            }
        }
        item {
            HorizontalDivider(color = ext.border)
            Text("Pending Submissions (${state.taskSubmissions.size})", style = MaterialTheme.typography.titleMedium)
        }
        items(state.taskSubmissions, key = { it.id }) { sub ->
            AdminSectionCard {
                Text("Task: ${sub.taskId} · User: ${sub.userId.take(8)}…", style = MaterialTheme.typography.titleSmall)
                Text("Status: ${sub.status} · Credited: ${sub.rewardCredited}", style = MaterialTheme.typography.bodySmall)
                if (access.hasPermission(AdminPermission.TASKS_MANAGE) && !sub.rewardCredited) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.reviewSubmission(sub.id, true, "Verified by staff") }) { Text("Approve") }
                        OutlinedButton(onClick = { viewModel.reviewSubmission(sub.id, false, "Proof incomplete") }) { Text("Reject") }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New Task / Offer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(partner, { partner = it }, label = { Text("Partner name") }, singleLine = true)
                    OutlinedTextField(points, { points = it.filter(Char::isDigit) }, label = { Text("Reward points") }, singleLine = true)
                    OutlinedTextField(cashCents, { cashCents = it.filter(Char::isDigit) }, label = { Text("Cash cents (integer)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val pts = points.toIntOrNull() ?: 0
                    val cents = cashCents.toLongOrNull() ?: 0L
                    val grant = when {
                        pts > 0 && cents > 0L -> "POINTS_AND_CASH"
                        cents > 0L -> "CASH_ONLY"
                        else -> "POINTS_ONLY"
                    }
                    viewModel.saveTask(
                        AdminTaskDto(
                            id = "task_${UUID.randomUUID().toString().take(8)}",
                            title = title.trim().ifBlank { "Untitled Task" },
                            partnerName = partner.trim().ifBlank { "Amberly" },
                            grantType = grant,
                            rewardPoints = pts,
                            rewardCashCents = cents,
                            status = "DRAFT",
                        ),
                    )
                    showCreate = false
                }) { Text("Save Draft") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }
}

// --- 4. SURVEYS ---
@Composable
internal fun AdminSurveysModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var showCreate by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var rewardPts by remember { mutableStateOf("200") }
    var newQuestionPrompt by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access.hasPermission(AdminPermission.SURVEYS_MANAGE)) {
            item {
                PrimaryButton(text = "Create Survey", onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth())
            }
        }
        items(state.surveys, key = { it.id }) { survey ->
            AdminSectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(survey.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text("${survey.rewardPoints} pts · ${survey.estimatedMinutes} min", style = MaterialTheme.typography.bodySmall.tabular())
                    }
                    StatusBadge(survey.status, if (survey.status == "PUBLISHED") BadgeTone.SUCCESS else BadgeTone.NEUTRAL)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.openSurveyQuestions(survey.id) }) { Text("Questions") }
                    if (access.hasPermission(AdminPermission.SURVEYS_MANAGE)) {
                        OutlinedButton(onClick = { viewModel.saveSurvey(survey.copy(status = "PUBLISHED")) }) { Text("Publish") }
                    }
                }
                if (state.selectedSurveyId == survey.id) {
                    state.selectedSurveyQuestions.forEachIndexed { idx, q ->
                        Text("${idx + 1}. ${q.prompt} (${q.questionType})", style = MaterialTheme.typography.bodySmall)
                    }
                    if (access.hasPermission(AdminPermission.SURVEYS_MANAGE)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                newQuestionPrompt,
                                { newQuestionPrompt = it },
                                label = { Text("Add question prompt") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                            )
                            Button(onClick = {
                                if (newQuestionPrompt.isNotBlank()) {
                                    viewModel.addSurveyQuestion(
                                        AdminSurveyQuestionDto(
                                            surveyId = survey.id,
                                            position = state.selectedSurveyQuestions.size + 1,
                                            prompt = newQuestionPrompt.trim(),
                                            questionType = "SHORT_TEXT",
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
        items(state.surveyResponses, key = { it.id }) { resp ->
            AdminSectionCard {
                Text("Survey: ${resp.surveyId} · User: ${resp.userId.take(8)}…", style = MaterialTheme.typography.titleSmall)
                Text("Status: ${resp.status} · Credited: ${resp.rewardCredited}", style = MaterialTheme.typography.bodySmall)
                if (access.hasPermission(AdminPermission.SURVEYS_MANAGE) && !resp.rewardCredited) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.reviewSurveyResponse(resp.id, true, "Approved") }) { Text("Approve Reward") }
                        OutlinedButton(onClick = { viewModel.reviewSurveyResponse(resp.id, false, "Low quality") }) { Text("Reject") }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New Survey") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Survey title") }, singleLine = true)
                    OutlinedTextField(rewardPts, { rewardPts = it.filter(Char::isDigit) }, label = { Text("Reward points") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveSurvey(
                        AdminSurveyDto(
                            id = "srv_${UUID.randomUUID().toString().take(8)}",
                            title = title.trim().ifBlank { "Untitled Survey" },
                            rewardPoints = rewardPts.toIntOrNull() ?: 100,
                            status = "DRAFT",
                        ),
                    )
                    showCreate = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }
}

// --- 5. REWARDS CATALOG ---
@Composable
internal fun AdminRewardsModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var showCreate by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf("Amberly") }
    var requiredPoints by remember { mutableStateOf("500") }
    var valueCents by remember { mutableStateOf("500") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access.hasPermission(AdminPermission.REWARDS_MANAGE)) {
            item {
                PrimaryButton(text = "Add Catalog Reward", onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth())
            }
        }
        items(state.rewards, key = { it.id }) { reward ->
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
                    OutlinedButton(onClick = { viewModel.saveReward(reward.copy(isAvailable = !reward.isAvailable)) }) {
                        Text(if (reward.isAvailable) "Pause Reward" else "Enable Reward")
                    }
                }
            }
        }
        item { Text("Recent Redemptions (${state.redemptions.size})", style = MaterialTheme.typography.titleMedium) }
        items(state.redemptions, key = { it.id }) { red ->
            AdminSectionCard {
                MetricRow("${red.rewardId} · ${red.userId.take(8)}…", "${red.pointsSpent} pts")
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Add Reward Item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(provider, { provider = it }, label = { Text("Provider") }, singleLine = true)
                    OutlinedTextField(requiredPoints, { requiredPoints = it.filter(Char::isDigit) }, label = { Text("Required points") }, singleLine = true)
                    OutlinedTextField(valueCents, { valueCents = it.filter(Char::isDigit) }, label = { Text("Value cents") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveReward(
                        AdminRewardDto(
                            id = "rw_${UUID.randomUUID().toString().take(8)}",
                            title = title.trim().ifBlank { "New Reward" },
                            provider = provider.trim().ifBlank { "Amberly" },
                            category = "GIFT_CARDS",
                            requiredPoints = requiredPoints.toIntOrNull() ?: 500,
                            valueCents = valueCents.toLongOrNull() ?: 500L,
                        ),
                    )
                    showCreate = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }
}
