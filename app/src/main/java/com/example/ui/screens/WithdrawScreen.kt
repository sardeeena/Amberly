package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.data.WithdrawalState
import com.example.domain.FinancialCalculator
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.InfoNoticeBanner
import com.example.ui.components.PaymentMethodCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SubScreenHeader
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun WithdrawScreen(
    state: RewardsUiState,
    isCloudMode: Boolean = false,
    onBack: () -> Unit,
    onSelectMethod: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onSelectQuickAmountCents: (Long) -> Unit,
    onReviewWithdrawal: () -> Unit,
    onConfirmWithdrawal: () -> Unit,
    onReconcilePending: () -> Unit,
    onRetry: () -> Unit,
    onResetState: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val method = state.selectedPaymentMethod
    val currency = state.settings.currency
    val parsedCents = FinancialCalculator.parseUsdToCents(state.withdrawalAmountInput) ?: 0L
    val feeCents = if (method != null) FinancialCalculator.calculateWithdrawalFeeCents(parsedCents, method) else 0L
    val totalDebitCents = parsedCents + feeCents

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("withdraw_screen"),
    ) {
        SubScreenHeader(
            title = "Withdraw Funds",
            subtitle = if (isCloudMode) {
                "Ledger request review · External payouts paused"
            } else {
                "Backend connection required to submit requests"
            },
            onBack = {
                if (!state.isWithdrawalInFlight) {
                    if (state.withdrawalState !is WithdrawalState.PendingReconciliation) {
                        onResetState()
                    }
                    onBack()
                }
            },
        )

        AnimatedContent(
            targetState = state.withdrawalState,
            label = "withdrawal_state",
            modifier = Modifier.weight(1f),
        ) { wdState ->
            when (wdState) {
                is WithdrawalState.Pending -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier
                                .padding(24.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = "Submitting withdrawal request...",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "Recording your withdrawal request safely in your Amberly ledger. External payouts remain locked off pending provider activation.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                is WithdrawalState.PendingReconciliation -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp)
                            .testTag("withdraw_pending_reconciliation_view")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .background(ext.warningSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Sync,
                                contentDescription = "Awaiting confirmation",
                                tint = ext.onWarningSoft,
                                modifier = Modifier.size(40.dp),
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "Awaiting confirmation",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = wdState.message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.secondaryBackground,
                            border = BorderStroke(1.dp, ext.border),
                        ) {
                            Text(
                                text = "Idempotency key: ${wdState.idempotencyKey.take(18)}...",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        PrimaryButton(
                            text = "Refresh & Reconcile",
                            onClick = onReconcilePending,
                            enabled = !state.isWithdrawalInFlight,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "withdraw_reconcile_button",
                        )
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            text = "Back to Wallet",
                            onClick = onBack,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                is WithdrawalState.Success -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp)
                            .testTag("withdraw_success_view")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .background(ext.successSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Withdrawal request saved",
                                tint = ext.success,
                                modifier = Modifier.size(42.dp),
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "Pending request saved",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Your request for ${CurrencyFormatter.formatCents(wdState.amountCents, currency)} via ${wdState.methodName} (fee ${CurrencyFormatter.formatCents(wdState.feeCents, currency)}) is saved as Pending in your Amberly ledger for staff review. External transfers remain paused.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.secondaryBackground,
                            border = BorderStroke(1.dp, ext.border),
                        ) {
                            Text(
                                text = "Ref ${wdState.referenceCode}",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                        Spacer(Modifier.height(28.dp))
                        PrimaryButton(
                            text = "Back to Wallet",
                            onClick = {
                                onResetState()
                                onBack()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            text = "New withdrawal request",
                            onClick = onResetState,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                is WithdrawalState.Failed -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp)
                            .testTag("withdraw_failed_view")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .background(ext.errorSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = "Request failed",
                                tint = ext.error,
                                modifier = Modifier.size(42.dp),
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "Withdrawal request rejected",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = wdState.reason,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(24.dp))
                        PrimaryButton(
                            text = "Retry request",
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "withdraw_retry_button",
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        item {
                            InfoNoticeBanner(
                                text = "External payment provider transfers remain locked off pending approval. Withdrawal requests are tracked in your Supabase ledger for staff review.",
                            )
                        }
                        if (isCloudMode && state.pendingOperations.isNotEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = ext.warningSoft,
                                    border = BorderStroke(1.dp, ext.warning.copy(alpha = 0.4f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "${state.pendingOperations.size} pending operation(s) awaiting sync",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.onWarningSoft,
                                            modifier = Modifier.weight(1f),
                                        )
                                        SecondaryButton(
                                            text = "Reconcile",
                                            onClick = onReconcilePending,
                                            enabled = !state.isWithdrawalInFlight,
                                        )
                                    }
                                }
                            }
                        }
                        if (isCloudMode && state.isAccountRestricted) {
                            item {
                                InlineStateBanner(
                                    message = "Withdrawals are paused because your account status is ${state.accountStatus}. Contact Support for assistance.",
                                    isError = true,
                                )
                            }
                        } else if (isCloudMode && state.platformSettings.maintenanceMode) {
                            item {
                                InlineStateBanner(
                                    message = "Platform maintenance is active. New withdrawal requests are temporarily paused.",
                                    isError = false,
                                )
                            }
                        }

                        if (!state.paymentMethodsError.isNullOrBlank()) {
                            item {
                                InlineStateBanner(
                                    message = "Payment methods could not be loaded: ${state.paymentMethodsError}",
                                    isError = true,
                                )
                            }
                        }

                        // Available cash card
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, ext.border),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(
                                            text = "Available cash",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = CurrencyFormatter.formatCents(state.ledger.availableCashCents, currency),
                                            style = MaterialTheme.typography.headlineMedium.tabular(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    if (method != null) {
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "Limits (${method.currency})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = "${CurrencyFormatter.formatCents(method.minWithdrawalCents, AppCurrency.USD)} – ${CurrencyFormatter.formatCents(method.maxWithdrawalCents, AppCurrency.USD)}",
                                                style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (wdState is WithdrawalState.InvalidAmount) {
                            item {
                                InlineStateBanner(message = wdState.message, isError = true)
                            }
                        }
                        if (wdState is WithdrawalState.InsufficientBalance) {
                            item {
                                InlineStateBanner(message = wdState.message, isError = true)
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Payment method",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                if (state.paymentMethods.isEmpty()) {
                                    InlineStateBanner(
                                        message = state.paymentMethodsError
                                            ?: "No payout methods are currently enabled by the administrator.",
                                        isError = state.paymentMethodsError != null,
                                    )
                                } else {
                                    state.paymentMethods.forEach { pm ->
                                        PaymentMethodCard(
                                            method = pm,
                                            currency = currency,
                                            selected = pm.id == state.selectedPaymentMethodId,
                                            onSelect = { onSelectMethod(pm.id) },
                                        )
                                    }
                                }
                            }
                        }

                        if (method != null) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Withdrawal amount (${method.currency} base)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        listOf(500L, 1000L, 1500L, 2500L).forEach { presetCents ->
                                            val isSelected = parsedCents == presetCents
                                            Surface(
                                                onClick = { onSelectQuickAmountCents(presetCents) },
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                                                border = if (isSelected) null else BorderStroke(1.dp, ext.border),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = "$${presetCents / 100}",
                                                        style = MaterialTheme.typography.labelLarge.tabular(),
                                                        color = if (isSelected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }
                                        }
                                        Surface(
                                            onClick = { onSelectQuickAmountCents(state.ledger.availableCashCents) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = ext.accentSoft,
                                            border = BorderStroke(1.dp, ext.accentMuted),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "Max",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = ext.onAccentSoft,
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = state.withdrawalAmountInput,
                                        onValueChange = onAmountChange,
                                        label = { Text("Custom amount (${method.currency})") },
                                        prefix = { Text("$ ") },
                                        singleLine = true,
                                        isError = wdState is WithdrawalState.InvalidAmount || wdState is WithdrawalState.InsufficientBalance,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = ext.border,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("withdrawal_amount_input"),
                                    )
                                }
                            }

                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, ext.border),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "Withdrawal summary",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        SummaryRow("Method", method.name)
                                        SummaryRow("Requested amount", CurrencyFormatter.formatCents(parsedCents, currency))
                                        SummaryRow(
                                            "Estimated fee (verified on server)",
                                            if (feeCents > 0L) CurrencyFormatter.formatCents(feeCents, currency) else "Free",
                                        )
                                        SummaryRow("Expected processing", method.processingTime)
                                        HorizontalDivider(color = ext.border, thickness = 1.dp)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "Total debited",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = CurrencyFormatter.formatCents(totalDebitCents, currency),
                                                style = MaterialTheme.typography.titleMedium.tabular().copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            PrimaryButton(
                                text = "Review Withdrawal Request",
                                onClick = onReviewWithdrawal,
                                enabled = method != null &&
                                    !state.isWithdrawalInFlight &&
                                    !(isCloudMode && (state.isAccountRestricted || state.platformSettings.maintenanceMode)),
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "review_withdrawal_button",
                            )
                        }
                    }
                }
            }
        }
    }

    val confirmState = state.withdrawalState
    if (confirmState is WithdrawalState.Confirming) {
        ConfirmActionDialog(
            title = "Confirm withdrawal request?",
            body = "Request ${CurrencyFormatter.formatCents(confirmState.amountCents, currency)} via ${confirmState.methodName} (fee ${CurrencyFormatter.formatCents(confirmState.feeCents, currency)}, total debit ${CurrencyFormatter.formatCents(confirmState.totalDebitCents, currency)}). Saved as Pending in your Amberly ledger — real payouts remain disabled until activated.",
            confirmLabel = "Submit request",
            onConfirm = onConfirmWithdrawal,
            onDismiss = onResetState,
        )
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.tabular().copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun InlineStateBanner(
    message: String,
    isError: Boolean,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(12.dp),
        color = if (isError) ext.errorSoft else ext.warningSoft,
        border = BorderStroke(1.dp, if (isError) ext.error.copy(alpha = 0.35f) else ext.warning.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber,
                contentDescription = if (isError) "Error" else "Warning",
                tint = if (isError) ext.error else ext.onWarningSoft,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) ext.onErrorSoft else ext.onWarningSoft,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
