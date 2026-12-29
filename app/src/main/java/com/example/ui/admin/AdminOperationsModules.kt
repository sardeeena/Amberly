package com.example.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.data.remote.NotificationCampaignDto
import com.example.domain.AccessContext
import com.example.domain.AdminPermission
import com.example.ui.components.BadgeTone
import com.example.ui.components.PrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.theme.tabular

// --- 6. WALLET & WITHDRAWALS ---
@Composable
internal fun AdminWalletModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var showAdjust by remember { mutableStateOf(false) }
    var targetUserId by remember { mutableStateOf("") }
    var pointsDelta by remember { mutableStateOf("0") }
    var cashDeltaCents by remember { mutableStateOf("0") }
    var adjustReason by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AdminSimulatedNotice() }
        if (access.hasPermission(AdminPermission.WITHDRAWALS_REVIEW)) {
            item {
                PrimaryButton(
                    text = "Record Audited Ledger Adjustment",
                    onClick = { showAdjust = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item { Text("Withdrawal Requests (${state.withdrawals.size})", style = MaterialTheme.typography.titleMedium) }
        items(state.withdrawals, key = { it.id }) { req ->
            AdminSectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${req.referenceCode} · ${req.methodName}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text(
                            "Amount: ${CurrencyFormatter.formatCents(req.amountCents, AppCurrency.USD)} · Fee: ${CurrencyFormatter.formatCents(req.feeCents, AppCurrency.USD)}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                        )
                    }
                    StatusBadge(
                        label = req.status,
                        tone = when (req.status) {
                            "APPROVED_SIMULATED" -> BadgeTone.SUCCESS
                            "PENDING" -> BadgeTone.WARNING
                            else -> BadgeTone.ERROR
                        },
                    )
                }
                if (req.status == "PENDING" && access.hasPermission(AdminPermission.WITHDRAWALS_REVIEW)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.reviewWithdrawal(req.id, true, "Simulated approval") }) {
                            Text("Approve (Simulated)")
                        }
                        OutlinedButton(onClick = { viewModel.reviewWithdrawal(req.id, false, "Rejected — refunded to ledger") }) {
                            Text("Reject & Refund")
                        }
                    }
                }
            }
        }
        item { Text("Recent Ledger Entries (${state.ledgerEntries.size})", style = MaterialTheme.typography.titleMedium) }
        items(state.ledgerEntries.take(25), key = { it.id }) { entry ->
            AdminSectionCard {
                MetricRow(entry.title, CurrencyFormatter.formatCents(entry.amountCents, AppCurrency.USD, showSign = true))
                Text(
                    "${entry.entryType} · ${entry.status} · ${entry.pointsDelta} pts",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showAdjust) {
        AlertDialog(
            onDismissRequest = { showAdjust = false },
            title = { Text("Audited Ledger Adjustment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(targetUserId, { targetUserId = it }, label = { Text("User UUID") }, singleLine = true)
                    OutlinedTextField(pointsDelta, { pointsDelta = it }, label = { Text("Points delta (+/-)") }, singleLine = true)
                    OutlinedTextField(cashDeltaCents, { cashDeltaCents = it }, label = { Text("Cash delta cents (+/-)") }, singleLine = true)
                    OutlinedTextField(adjustReason, { adjustReason = it }, label = { Text("Required audit reason") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.adjustLedger(
                        userId = targetUserId.trim(),
                        pointsDelta = pointsDelta.toLongOrNull() ?: 0L,
                        cashDeltaCents = cashDeltaCents.toLongOrNull() ?: 0L,
                        reason = adjustReason,
                    )
                    showAdjust = false
                }) { Text("Post Entry") }
            },
            dismissButton = { TextButton(onClick = { showAdjust = false }) { Text("Cancel") } },
        )
    }
}

// --- 7. NOTIFICATIONS & CAMPAIGNS ---
@Composable
internal fun AdminCampaignsModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access.hasPermission(AdminPermission.CAMPAIGNS_MANAGE)) {
            item {
                AdminSectionCard {
                    Text("New Announcement / Promotion", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(title, { title = it }, label = { Text("Headline") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(body, { body = it }, label = { Text("Message body") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (title.isNotBlank() && body.isNotBlank()) {
                                viewModel.createCampaign(
                                    NotificationCampaignDto(title = title.trim(), body = body.trim()),
                                    sendNow = true,
                                )
                                title = ""
                                body = ""
                            }
                        }) { Text("Broadcast Now") }
                        OutlinedButton(onClick = {
                            if (title.isNotBlank() && body.isNotBlank()) {
                                viewModel.createCampaign(
                                    NotificationCampaignDto(title = title.trim(), body = body.trim()),
                                    sendNow = false,
                                )
                                title = ""
                                body = ""
                            }
                        }) { Text("Save Draft") }
                    }
                }
            }
        }
        items(state.campaigns, key = { it.id ?: it.title }) { camp ->
            AdminSectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(camp.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                    StatusBadge(camp.status, if (camp.status == "SENT") BadgeTone.SUCCESS else BadgeTone.NEUTRAL)
                }
                Text(camp.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// --- 8. SUPPORT TICKETS ---
@Composable
internal fun AdminSupportModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var replyText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.tickets, key = { it.id ?: it.subject }) { ticket ->
            val ticketId = ticket.id ?: return@items
            AdminSectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ticket.subject, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text("${ticket.category} · Priority ${ticket.priority}", style = MaterialTheme.typography.labelSmall)
                    }
                    StatusBadge(ticket.status, if (ticket.status == "RESOLVED") BadgeTone.SUCCESS else BadgeTone.WARNING)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.openTicket(ticketId) }) { Text("Thread") }
                    if (access.hasPermission(AdminPermission.SUPPORT_MANAGE)) {
                        OutlinedButton(onClick = { viewModel.updateTicketStatus(ticketId, "RESOLVED") }) { Text("Resolve") }
                    }
                }
                if (state.selectedTicketId == ticketId) {
                    state.selectedTicketMessages.forEach { msg ->
                        Text(
                            "${if (msg.isStaffReply) "Staff" else "User"}: ${msg.body}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (access.hasPermission(AdminPermission.SUPPORT_MANAGE)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(replyText, { replyText = it }, label = { Text("Staff reply") }, modifier = Modifier.weight(1f))
                            Button(onClick = {
                                if (replyText.isNotBlank()) {
                                    viewModel.replyToTicket(ticketId, replyText)
                                    replyText = ""
                                }
                            }) { Text("Send") }
                        }
                    }
                }
            }
        }
    }
}

// --- 9. FRAUD & REPORTS ---
@Composable
internal fun AdminFraudModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.fraudReports, key = { it.id }) { report ->
            AdminSectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(report.reportType, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                    StatusBadge(
                        label = report.severity,
                        tone = if (report.severity == "CRITICAL" || report.severity == "HIGH") BadgeTone.ERROR else BadgeTone.WARNING,
                    )
                }
                Text(report.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Status: ${report.status}", style = MaterialTheme.typography.labelSmall)
                if (access.hasPermission(AdminPermission.FRAUD_MANAGE)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.updateFraudReport(report.id, "INVESTIGATING", "Under review") }) { Text("Investigate") }
                        Button(onClick = { viewModel.updateFraudReport(report.id, "RESOLVED", "Closed after review") }) { Text("Resolve") }
                        OutlinedButton(onClick = { viewModel.updateFraudReport(report.id, "DISMISSED", "No risk detected") }) { Text("Dismiss") }
                    }
                }
            }
        }
    }
}
