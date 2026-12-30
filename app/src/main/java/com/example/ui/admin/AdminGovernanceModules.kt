package com.example.ui.admin

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.AccessContext
import com.example.domain.StaffRole
import com.example.ui.components.BadgeTone
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.PrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.theme.tabular

// --- 10. ANALYTICS ---
@Composable
internal fun AdminAnalyticsModule(
    state: AdminUiState,
    viewModel: AdminViewModel,
) {
    val series = state.analytics
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 14, 30).forEach { days ->
                    if (state.analyticsDays == days) {
                        Button(onClick = { viewModel.setAnalyticsDays(days) }) { Text("${days}d") }
                    } else {
                        OutlinedButton(onClick = { viewModel.setAnalyticsDays(days) }) { Text("${days}d") }
                    }
                }
            }
        }
        if (series == null) {
            item {
                AdminSectionCard {
                    Text("Analytics unavailable", style = MaterialTheme.typography.titleMedium)
                    Text("Connect Supabase to aggregate live growth, engagement, and ledger metrics.")
                }
            }
        } else {
            item {
                AdminSectionCard {
                    Text("Daily New Users (${series.days}d)", style = MaterialTheme.typography.titleMedium)
                    val counts = series.dailySignups.map { it.count.toFloat() }
                    SimpleBarChart(values = counts, barColor = primaryColor)
                }
            }
            item {
                AdminSectionCard {
                    Text("Daily Cash Credited (${series.days}d, USD)", style = MaterialTheme.typography.titleMedium)
                    val values = series.dailyCashCreditedCents.map { it.cents.toFloat() }
                    SimpleBarChart(values = values, barColor = secondaryColor)
                }
            }
            item {
                AdminSectionCard {
                    Text("Redemptions by Category", style = MaterialTheme.typography.titleMedium)
                    if (series.redemptionsByCategory.isEmpty()) {
                        Text(
                            "No redemptions recorded in this period.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        series.redemptionsByCategory.forEach { cat ->
                            MetricRow(cat.category, cat.count.toString())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleBarChart(
    values: List<Float>,
    barColor: androidx.compose.ui.graphics.Color,
) {
    var revealed by remember(values) { mutableStateOf(false) }
    LaunchedEffect(values) { revealed = true }
    val growth by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "bar_chart_growth",
    )
    val max = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
    ) {
        if (values.isEmpty()) return@Canvas
        val spacing = 8.dp.toPx()
        val barWidth = ((size.width - spacing * (values.size - 1)) / values.size).coerceAtLeast(4f)
        values.forEachIndexed { idx, value ->
            val ratio = (value / max).coerceIn(0f, 1f) * growth
            val barHeight = (size.height * ratio).coerceAtLeast(4f)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(idx * (barWidth + spacing), size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
    }
}

// --- 11. STAFF & PERMISSIONS ---
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminStaffModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    val rolesByUser = remember(state.staffRoles) { state.staffRoles.groupBy { it.userId } }
    var searchQuery by remember { mutableStateOf("") }
    var pendingRoleChange by remember { mutableStateOf<Triple<com.example.data.remote.ProfileDto, StaffRole, Boolean>?>(null) }
    val callerIsSuperAdmin = access.roles.contains(StaffRole.SUPER_ADMIN)
    val assignableRoles = remember(callerIsSuperAdmin) {
        buildList {
            if (callerIsSuperAdmin) add(StaffRole.SUPER_ADMIN)
            add(StaffRole.ADMIN)
            add(StaffRole.FINANCE_MANAGER)
            add(StaffRole.SUPPORT_MANAGER)
            add(StaffRole.CONTENT_MANAGER)
        }
    }
    val filteredUsers = remember(state.users, searchQuery) {
        val q = searchQuery.trim().lowercase()
        state.users.filter { q.isEmpty() || it.fullName.lowercase().contains(q) || it.email.lowercase().contains(q) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AdminSectionCard {
                Text("Role Definitions", style = MaterialTheme.typography.titleMedium)
                StaffRole.entries.forEach { role ->
                    Column {
                        Text(role.displayName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text(role.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search accounts by name or email") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (filteredUsers.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.AdminPanelSettings,
                    title = if (state.users.isEmpty()) "No accounts loaded" else "No matching accounts",
                    message = if (state.users.isEmpty()) "Sync with Supabase to manage staff role assignments." else "Adjust your search filter.",
                )
            }
        }
        items(filteredUsers, key = { it.id }) { user ->
            val assigned = rolesByUser[user.id].orEmpty().map { it.roleCode }.toSet()
            AdminSectionCard {
                Text(user.fullName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (assigned.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        assigned.forEach { code ->
                            StatusBadge(code, BadgeTone.ACCENT)
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    assignableRoles.forEach { role ->
                        val has = role.code in assigned
                        OutlinedButton(onClick = { pendingRoleChange = Triple(user, role, !has) }) {
                            Text(if (has) "− ${role.displayName}" else "+ ${role.displayName}")
                        }
                    }
                }
            }
        }
    }

    pendingRoleChange?.let { (user, role, grant) ->
        ConfirmActionDialog(
            title = if (grant) "Grant ${role.displayName}?" else "Revoke ${role.displayName}?",
            body = if (grant) {
                "Grants ${role.displayName} permissions to ${user.fullName} (${user.email}). Enforced server-side and logged in audit_logs."
            } else {
                "Revokes ${role.displayName} permissions from ${user.fullName} (${user.email})."
            },
            confirmLabel = if (grant) "Grant Role" else "Revoke Role",
            destructive = !grant,
            onConfirm = {
                viewModel.assignStaffRole(user.id, role.code, grant)
                pendingRoleChange = null
            },
            onDismiss = { pendingRoleChange = null },
        )
    }
}

// --- 12. PLATFORM SETTINGS ---
@Composable
internal fun AdminPlatformSettingsModule(
    state: AdminUiState,
    viewModel: AdminViewModel,
) {
    val current = state.platformSettings
    var pointsPerUsd by remember(current) { mutableStateOf(current?.pointsPerUsd?.toString() ?: "100") }
    var minWithdrawalCents by remember(current) { mutableStateOf(current?.minWithdrawalCents?.toString() ?: "500") }
    var maxWithdrawalCents by remember(current) { mutableStateOf(current?.maxWithdrawalCents?.toString() ?: "50000") }
    var feeThresholdCents by remember(current) { mutableStateOf(current?.bankFeeThresholdCents?.toString() ?: "2500") }
    var underThresholdFeeCents by remember(current) { mutableStateOf(current?.bankUnderThresholdFeeCents?.toString() ?: "50") }
    var maintenance by remember(current) { mutableStateOf(current?.maintenanceMode ?: false) }
    var validationError by remember(current) { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AdminLedgerNotice() }
        if (current == null) {
            item {
                AdminSectionCard {
                    Text("Platform settings unavailable", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Connect Supabase with SETTINGS_MANAGE permission to load and edit live platform rules.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = viewModel::refreshCurrentModule) {
                        Text("Retry")
                    }
                }
            }
        } else {
            item {
                AdminSectionCard {
                    Text("Rewards & Ledger Rules", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(pointsPerUsd, { pointsPerUsd = it.filter(Char::isDigit); validationError = null }, label = { Text("Points per $1.00 USD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(minWithdrawalCents, { minWithdrawalCents = it.filter(Char::isDigit); validationError = null }, label = { Text("Min withdrawal (cents)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(maxWithdrawalCents, { maxWithdrawalCents = it.filter(Char::isDigit); validationError = null }, label = { Text("Max withdrawal (cents)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(feeThresholdCents, { feeThresholdCents = it.filter(Char::isDigit); validationError = null }, label = { Text("Bank fee threshold (cents)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(underThresholdFeeCents, { underThresholdFeeCents = it.filter(Char::isDigit); validationError = null }, label = { Text("Bank fee below threshold (cents)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    validationError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Maintenance mode", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = maintenance, onCheckedChange = { maintenance = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Real payouts (Locked OFF)", style = MaterialTheme.typography.bodyMedium)
                            Text("Disabled by policy & database CHECK constraint", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = false, onCheckedChange = {}, enabled = false)
                    }
                    PrimaryButton(
                        text = "Save Platform Settings",
                        onClick = {
                            val ppu = pointsPerUsd.toIntOrNull() ?: 0
                            val minC = minWithdrawalCents.toLongOrNull() ?: 0L
                            val maxC = maxWithdrawalCents.toLongOrNull() ?: 0L
                            val thresh = feeThresholdCents.toLongOrNull() ?: 0L
                            val fee = underThresholdFeeCents.toLongOrNull() ?: 0L
                            when {
                                ppu <= 0 -> validationError = "Points per USD must be greater than 0."
                                minC <= 0L -> validationError = "Minimum withdrawal must be greater than 0 cents."
                                maxC < minC -> validationError = "Maximum withdrawal must be at least the minimum."
                                else -> viewModel.savePlatformSettings(
                                    current.copy(
                                        pointsPerUsd = ppu,
                                        minWithdrawalCents = minC,
                                        maxWithdrawalCents = maxC,
                                        bankFeeThresholdCents = thresh,
                                        bankUnderThresholdFeeCents = fee,
                                        maintenanceMode = maintenance,
                                        realPaymentsEnabled = false,
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item {
            AdminSectionCard {
                Text("Payment Method Catalog (${state.paymentMethods.size})", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Enabled methods and server-enforced fees/limits are loaded dynamically by the Android app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.paymentMethods.isEmpty()) {
                    Text(
                        "No payment methods loaded from Supabase yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.paymentMethods.forEach { method ->
                        var enabled by remember(method.id, method.enabled) { mutableStateOf(method.enabled) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${method.displayName} (${method.currency})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                )
                                Text(
                                    "Limits: $${method.minWithdrawalCents / 100}–$${method.maxWithdrawalCents / 100} · Flat fee: ${method.flatFeeCents}¢",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { checked ->
                                    enabled = checked
                                    viewModel.savePaymentMethod(method.copy(enabled = checked))
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

// --- 13. AUDIT LOGS ---
@Composable
internal fun AdminAuditLogsModule(
    state: AdminUiState,
    viewModel: AdminViewModel,
) {
    val filtered = state.auditLogs.filter {
        val q = state.auditSearch.trim().lowercase()
        q.isEmpty() || it.action.lowercase().contains(q) || (it.actorEmail?.lowercase()?.contains(q) == true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = state.auditSearch,
                onValueChange = viewModel::updateAuditSearch,
                label = { Text("Filter by action or staff email") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.History,
                    title = if (state.auditSearch.isBlank()) "No audit logs yet" else "No matching logs",
                    message = if (state.auditSearch.isBlank()) {
                        "Immutable staff actions will be logged here automatically."
                    } else {
                        "Try adjusting your search filter."
                    },
                )
            }
        }
        items(filtered, key = { it.id }) { log ->
            AdminSectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(log.action, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                    StatusBadge(log.targetType, BadgeTone.NEUTRAL)
                }
                Text(
                    "Actor: ${log.actorEmail ?: "system"} · Target: ${log.targetId ?: "—"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    log.createdAt.take(19).replace("T", " "),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
