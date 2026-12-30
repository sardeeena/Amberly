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
import androidx.compose.material3.FilterChip
import com.example.data.remote.WithdrawalRequestDto
import com.example.ui.components.BadgeTone
import com.example.ui.components.ConfirmActionDialog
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
    var pendingWithdrawalReview by remember { mutableStateOf<Pair<WithdrawalRequestDto, Boolean>?>(null) }
    var pendingLedgerAdjust by remember { mutableStateOf<Triple<String, Pair<Long, Long>, String>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AdminLedgerNotice() }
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
                    message = "Member payout requests will appear here for staff review.",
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
                        label = when (req.status) {
                            "APPROVED_SIMULATED" -> "Approved (Internal)"
                            else -> req.status
                        },
                        tone = when (req.status) {
                            "APPROVED_SIMULATED", "APPROVED" -> BadgeTone.SUCCESS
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
                        Button(onClick = { pendingWithdrawalReview = req to true }) {
                            Text("Approve (Internal Ledger)")
                        }
                        OutlinedButton(onClick = { pendingWithdrawalReview = req to false }) {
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
                    if (state.users.isNotEmpty()) {
                        Text("Quick pick user", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.users.take(6).forEach { user ->
                                FilterChip(
                                    selected = targetUserId == user.id,
                                    onClick = { targetUserId = user.id; adjustError = null },
                                    label = { Text(user.fullName.substringBefore(" ").ifBlank { user.email.take(10) }) },
                                )
                            }
                        }
                    }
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
                            pendingLedgerAdjust = Triple(uid, pts to cents, reason)
                            showAdjust = false
                        }
                    }
                }) { Text("Review & Post") }
            },
            dismissButton = { TextButton(onClick = { showAdjust = false }) { Text("Cancel") } },
        )
    }

    pendingWithdrawalReview?.let { (req, approve) ->
        ConfirmActionDialog(
            title = if (approve) "Approve ${req.referenceCode}?" else "Reject & refund ${req.referenceCode}?",
            body = if (approve) {
                "Marks ${CurrencyFormatter.formatCents(req.amountCents, AppCurrency.USD)} as approved in the internal ledger. External payout rails remain locked off."
            } else {
                "Rejects the request and refunds ${CurrencyFormatter.formatCents(req.amountCents + req.feeCents, AppCurrency.USD)} back to the member's available cash balance."
            },
            confirmLabel = if (approve) "Approve" else "Reject & Refund",
            destructive = !approve,
            onConfirm = {
                viewModel.reviewWithdrawal(
                    req.id,
                    approve,
                    if (approve) "Approved in internal ledger (external payout inactive)" else "Rejected — refunded to ledger",
                )
                pendingWithdrawalReview = null
            },
            onDismiss = { pendingWithdrawalReview = null },
        )
    }

    pendingLedgerAdjust?.let { (uid, deltas, reason) ->
        val (pts, cents) = deltas
        ConfirmActionDialog(
            title = "Post audited ledger adjustment?",
            body = "User ${uid.take(8)}… · Points: $pts · Cash: ${CurrencyFormatter.formatCents(cents, AppCurrency.USD, showSign = true)} · Reason: $reason. Ledger rows are append-only.",
            confirmLabel = "Post Adjustment",
            onConfirm = {
                viewModel.adjustLedger(userId = uid, pointsDelta = pts, cashDeltaCents = cents, reason = reason)
                targetUserId = ""
                pointsDelta = "0"
                cashDeltaCents = "0"
                adjustReason = ""
                pendingLedgerAdjust = null
            },
            onDismiss = { pendingLedgerAdjust = null },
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
    var pendingBroadcast by remember { mutableStateOf<Pair<String, String>?>(null) }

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
                                pendingBroadcast = title.trim() to body.trim()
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

    pendingBroadcast?.let { (t, b) ->
        ConfirmActionDialog(
            title = "Broadcast announcement now?",
            body = "Sends \"$t\" to all active member inboxes immediately. External push delivery requires FCM configuration.",
            confirmLabel = "Broadcast Now",
            onConfirm = {
                viewModel.createCampaign(NotificationCampaignDto(title = t, body = b), sendNow = true)
                title = ""
                body = ""
                pendingBroadcast = null
            },
            onDismiss = { pendingBroadcast = null },
        )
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
    var statusFilter by remember { mutableStateOf("ALL") }
    var pendingStatusUpdate by remember { mutableStateOf<Pair<String, String>?>(null) }
    val filteredTickets = remember(state.tickets, statusFilter) {
        state.tickets.filter { statusFilter == "ALL" || it.status == statusFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL", "OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED").forEach { st ->
                    FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
                }
            }
        }
        if (filteredTickets.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.SupportAgent,
                    title = if (state.tickets.isEmpty()) "No support tickets" else "No matching tickets",
                    message = if (state.tickets.isEmpty()) "When users submit support requests, threads will appear here for staff triage." else "Adjust the status filter to view other tickets.",
                )
            }
        }
        itemsIndexed(
            items = filteredTickets,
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
                        if (ticket.status == "RESOLVED" || ticket.status == "CLOSED") {
                            OutlinedButton(onClick = { viewModel.updateTicketStatus(ticketId, "OPEN") }) { Text("Reopen") }
                        } else {
                            OutlinedButton(onClick = { pendingStatusUpdate = ticketId to "RESOLVED" }) { Text("Resolve") }
                            OutlinedButton(onClick = { pendingStatusUpdate = ticketId to "CLOSED" }) { Text("Close") }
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

    pendingStatusUpdate?.let { (ticketId, nextStatus) ->
        ConfirmActionDialog(
            title = "Mark ticket $nextStatus?",
            body = "Updates the ticket status and writes an immutable audit entry.",
            confirmLabel = "Mark $nextStatus",
            destructive = nextStatus == "CLOSED",
            onConfirm = {
                viewModel.updateTicketStatus(ticketId, nextStatus)
                pendingStatusUpdate = null
            },
            onDismiss = { pendingStatusUpdate = null },
        )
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
    var statusFilter by remember { mutableStateOf("ALL") }
    var pendingFraudAction by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    val filteredReports = remember(state.fraudReports, statusFilter) {
        state.fraudReports.filter { statusFilter == "ALL" || it.status == statusFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL", "OPEN", "INVESTIGATING", "RESOLVED", "DISMISSED").forEach { st ->
                    FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
                }
            }
        }
        if (filteredReports.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.ReportProblem,
                    title = if (state.fraudReports.isEmpty()) "No fraud reports" else "No matching reports",
                    message = if (state.fraudReports.isEmpty()) "Automated risk alerts and flagged activity reports will appear here." else "Adjust the status filter to inspect other reports.",
                )
            }
        }
        items(filteredReports, key = { it.id }) { report ->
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
                        Button(onClick = { pendingFraudAction = Triple(report.id, "RESOLVED", "Closed after review") }) { Text("Resolve") }
                        OutlinedButton(onClick = { pendingFraudAction = Triple(report.id, "DISMISSED", "No risk detected") }) { Text("Dismiss") }
                    }
                }
            }
        }
    }

    pendingFraudAction?.let { (id, status, note) ->
        ConfirmActionDialog(
            title = "Mark fraud report $status?",
            body = "Resolution note: $note. This action is recorded in the audit log.",
            confirmLabel = "Confirm $status",
            destructive = status == "DISMISSED",
            onConfirm = {
                viewModel.updateFraudReport(id, status, note)
                pendingFraudAction = null
            },
            onDismiss = { pendingFraudAction = null },
        )
    }
}
