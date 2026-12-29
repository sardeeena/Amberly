package com.example.ui.admin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.domain.StaffRole
import com.example.ui.components.BadgeTone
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
                    series.redemptionsByCategory.forEach { cat ->
                        MetricRow(cat.category, cat.count.toString())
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
            val ratio = (value / max).coerceIn(0f, 1f)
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
@Composable
internal fun AdminStaffModule(
    state: AdminUiState,
    viewModel: AdminViewModel,
) {
    val rolesByUser = remember(state.staffRoles) { state.staffRoles.groupBy { it.userId } }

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
        items(state.users, key = { it.id }) { user ->
            val assigned = rolesByUser[user.id].orEmpty().map { it.roleCode }.toSet()
            AdminSectionCard {
                Text(user.fullName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    assigned.forEach { code ->
                        StatusBadge(code, BadgeTone.ACCENT)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(StaffRole.ADMIN, StaffRole.FINANCE_MANAGER, StaffRole.SUPPORT_MANAGER).forEach { role ->
                        val has = role.code in assigned
                        OutlinedButton(onClick = { viewModel.assignStaffRole(user.id, role.code, !has) }) {
                            Text(if (has) "− ${role.displayName}" else "+ ${role.displayName}")
                        }
                    }
                }
            }
        }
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AdminSimulatedNotice() }
        item {
            AdminSectionCard {
                Text("Rewards & Ledger Rules", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(pointsPerUsd, { pointsPerUsd = it.filter(Char::isDigit) }, label = { Text("Points per $1.00 USD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(minWithdrawalCents, { minWithdrawalCents = it.filter(Char::isDigit) }, label = { Text("Min withdrawal (cents)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(maxWithdrawalCents, { maxWithdrawalCents = it.filter(Char::isDigit) }, label = { Text("Max withdrawal (cents)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(feeThresholdCents, { feeThresholdCents = it.filter(Char::isDigit) }, label = { Text("Bank fee threshold (cents)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(underThresholdFeeCents, { underThresholdFeeCents = it.filter(Char::isDigit) }, label = { Text("Bank fee below threshold (cents)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                if (current != null) {
                    PrimaryButton(
                        text = "Save Platform Settings",
                        onClick = {
                            viewModel.savePlatformSettings(
                                current.copy(
                                    pointsPerUsd = pointsPerUsd.toIntOrNull() ?: current.pointsPerUsd,
                                    minWithdrawalCents = minWithdrawalCents.toLongOrNull() ?: current.minWithdrawalCents,
                                    maxWithdrawalCents = maxWithdrawalCents.toLongOrNull() ?: current.maxWithdrawalCents,
                                    bankFeeThresholdCents = feeThresholdCents.toLongOrNull() ?: current.bankFeeThresholdCents,
                                    bankUnderThresholdFeeCents = underThresholdFeeCents.toLongOrNull() ?: current.bankUnderThresholdFeeCents,
                                    maintenanceMode = maintenance,
                                    realPaymentsEnabled = false,
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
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
