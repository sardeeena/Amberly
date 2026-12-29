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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.SupportAgent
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
import com.example.ui.components.EmptyStateView
import com.example.ui.components.PrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.theme.tabular

// --- 6. WALLET & WITHDRAWALS ---
@OptIn(ExperimentalLayoutApi::class)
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
    var adjustError by remember { mutableStateOf<String?>(null) }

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
                    onClick = {
                        adjustError = null
                        showAdjust = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item { Text("Withdrawal Requests (${state.withdrawals.size})", style = MaterialTheme.typography.titleMedium) }
        if (state.withdrawals.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.AccountBalanceWallet,
                    title = "No withdrawal requests",
                    message = "Simulated member payout requests will appear here for staff review.",
                )
            }
        }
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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
        if (state.ledgerEntries.isEmpty()) {
            item {
                Text(
                    "No ledger entries loaded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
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
                    OutlinedTextField(targetUserId, { targetUserId = it; adjustError = null }, label = { Text("User UUID (required)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(pointsDelta, { pointsDelta = it; adjustError = null }, label = { Text("Points delta (+/-)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(cashDeltaCents, { cashDeltaCents = it; adjustError = null }, label = { Text("Cash delta cents (+/-)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(adjustReason, { adjustReason = it; adjustError = null }, label = { Text("Required audit reason") }, modifier = Modifier.fillMaxWidth())
                    adjustError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val uid = targetUserId.trim()
                    val pts = pointsDelta.trim().toLongOrNull()
                    val cents = cashDeltaCents.trim().toLongOrNull()
                    val reason = adjustReason.trim()
                    when {
                        uid.isEmpty() -> adjustError = "Enter a valid user UUID."
                        pts == null || cents == null -> adjustError = "Enter valid integer values for points and cash deltas."
                        pts == 0L && cents == 0L -> adjustError = "At least one delta must be non-zero."
                        reason.isEmpty() -> adjustError = "An audit reason is required."
                        else -> {
                            viewModel.adjustLedger(
                                userId = uid,
                                pointsDelta = pts,
                                cashDeltaCents = cents,
                                reason = reason,
                            )
                            targetUserId = ""
                            pointsDelta = "0"
                            cashDeltaCents = "0"
                            adjustReason = ""
                            showAdjust = false
                        }
                    }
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
    var formError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access.hasPermission(AdminPermission.CAMPAIGNS_MANAGE)) {
            item {
                AdminSectionCard {
                    Text("New Announcement / Promotion", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        title,
                        { title = it; formError = null },
                        label = { Text("Headline (required)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        body,
                        { body = it; formError = null },
                        label = { Text("Message body (required)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    formError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (title.isBlank() || body.isBlank()) {
                                formError = "Enter both a headline and message body."
                            } else {
                                viewModel.createCampaign(
                                    NotificationCampaignDto(title = title.trim(), body = body.trim()),
                                    sendNow = true,
                                )
                                title = ""
                                body = ""
                            }
                        }) { Text("Broadcast Now") }
                        OutlinedButton(onClick = {
                            if (title.isBlank() || body.isBlank()) {
                                formError = "Enter both a headline and message body."
                            } else {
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
        if (state.campaigns.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.Campaign,
                    title = "No campaigns yet",
                    message = "Draft or broadcast announcements to notify Amberly members.",
                )
            }
        }
        itemsIndexed(
            items = state.campaigns,
            key = { index, camp -> camp.id ?: "draft_${index}_${camp.createdAt}" },
        ) { _, camp ->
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminSupportModule(
    state: AdminUiState,
    access: AccessContext,
    viewModel: AdminViewModel,
) {
    var replyDrafts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.tickets.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.SupportAgent,
                    title = "No support tickets",
                    message = "When users submit support requests, threads will appear here for staff triage.",
                )
            }
        }
        itemsIndexed(
            items = state.tickets,
            key = { index, ticket -> ticket.id ?: "ticket_${index}_${ticket.createdAt}" },
        ) { _, ticket ->
            val ticketId = ticket.id ?: return@itemsIndexed
            val draft = replyDrafts[ticketId].orEmpty()
            AdminSectionCard(modifier = Modifier.animateContentSize()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ticket.subject, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text("${ticket.category} · Priority ${ticket.priority}", style = MaterialTheme.typography.labelSmall)
                    }
                    StatusBadge(ticket.status, if (ticket.status == "RESOLVED") BadgeTone.SUCCESS else BadgeTone.WARNING)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = { viewModel.openTicket(ticketId) }) { Text("Thread") }
                    if (access.hasPermission(AdminPermission.SUPPORT_MANAGE)) {
                        if (ticket.status == "RESOLVED") {
                            OutlinedButton(onClick = { viewModel.updateTicketStatus(ticketId, "OPEN") }) { Text("Reopen") }
                        } else {
                            OutlinedButton(onClick = { viewModel.updateTicketStatus(ticketId, "RESOLVED") }) { Text("Resolve") }
                        }
                    }
                }
                if (state.selectedTicketId == ticketId) {
                    if (state.selectedTicketMessages.isEmpty()) {
                        Text("No messages in this thread yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    state.selectedTicketMessages.forEach { msg ->
                        Text(
                            "${if (msg.isStaffReply) "Staff" else "User"}: ${msg.body}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (access.hasPermission(AdminPermission.SUPPORT_MANAGE)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { next -> replyDrafts = replyDrafts + (ticketId to next) },
                                label = { Text("Staff reply") },
                                modifier = Modifier.weight(1f),
                            )
                            Button(onClick = {
                                if (draft.isBlank()) {
                                    viewModel.setValidationError("Enter a reply message before sending.")
                                } else {
                                    viewModel.replyToTicket(ticketId, draft.trim())
                                    replyDrafts = replyDrafts - ticketId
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
@OptIn(ExperimentalLayoutApi::class)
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
        if (state.fraudReports.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.ReportProblem,
                    title = "No fraud reports",
                    message = "Automated risk alerts and flagged activity reports will appear here.",
                )
            }
        }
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { viewModel.updateFraudReport(report.id, "INVESTIGATING", "Under review") }) { Text("Investigate") }
                        Button(onClick = { viewModel.updateFraudReport(report.id, "RESOLVED", "Closed after review") }) { Text("Resolve") }
                        OutlinedButton(onClick = { viewModel.updateFraudReport(report.id, "DISMISSED", "No risk detected") }) { Text("Dismiss") }
                    }
                }
            }
        }
    }
}
