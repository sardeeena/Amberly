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
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.CurrencyFormatter
import com.example.data.WithdrawalState
import com.example.ui.components.PaymentMethodCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.PrototypeBanner
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SubScreenHeader
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun WithdrawScreen(
    state: RewardsUiState,
    onBack: () -> Unit,
    onSelectMethod: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onSelectQuickAmount: (Double) -> Unit,
    onSubmit: (simulateFailure: Boolean) -> Unit,
    onResetState: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val method = state.selectedPaymentMethod
    val parsedAmount = state.withdrawalAmountInput.toDoubleOrNull() ?: 0.0
    val totalDebit = if (parsedAmount > 0) parsedAmount + method.feeUsd else 0.0
    val currency = state.settings.currency

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("withdraw_screen"),
    ) {
        SubScreenHeader(
            title = "Withdraw Funds",
            subtitle = "Simulated payout preview",
            onBack = {
                onResetState()
                onBack()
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
                            modifier = Modifier.padding(24.dp),
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = "Previewing payout request...",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "Simulating ${method.name} summary check. No real payment is processed.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                is WithdrawalState.Success -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp)
                            .testTag("withdraw_success_view"),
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
                                contentDescription = "Request simulated",
                                tint = ext.success,
                                modifier = Modifier.size(42.dp),
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "Request preview created",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "A simulated ${CurrencyFormatter.formatMoney(wdState.amountUsd, currency)} request via ${wdState.methodName} was logged as Pending.",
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
                                text = "Reference ${wdState.referenceCode} · Prototype only",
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
                            text = "Make another preview",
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
                            .testTag("withdraw_failed_view"),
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
                            text = "Request couldn't complete",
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
                            text = "Try again",
                            onClick = onResetState,
                            modifier = Modifier.fillMaxWidth(),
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
                            PrototypeBanner(
                                text = "Visual prototype only · No real money transfers or payment processing occur.",
                            )
                        }

                        // Available balance card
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
                                            text = "Available balance",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = CurrencyFormatter.formatMoney(state.availableBalanceUsd, currency),
                                            style = MaterialTheme.typography.headlineMedium.tabular(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "Minimum",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = CurrencyFormatter.formatMoney(method.minWithdrawalUsd, currency),
                                            style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }

                        // Validation alert banners
                        if (wdState is WithdrawalState.InvalidAmount) {
                            item {
                                InlineStateBanner(
                                    message = wdState.message,
                                    isError = true,
                                )
                            }
                        }
                        if (wdState is WithdrawalState.InsufficientBalance) {
                            item {
                                InlineStateBanner(
                                    message = "Insufficient sample balance (${CurrencyFormatter.formatMoney(wdState.availableUsd, currency)} available, ${CurrencyFormatter.formatMoney(wdState.requestedUsd, currency)} needed incl. fees).",
                                    isError = true,
                                )
                            }
                        }

                        // Payment method selector
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Payment method",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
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

                        // Amount Selector & Input
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Withdrawal amount (USD base)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf(5.0, 10.0, 15.0, 25.0).forEach { preset ->
                                        val isSelected = kotlin.math.abs(parsedAmount - preset) < 0.01
                                        Surface(
                                            onClick = { onSelectQuickAmount(preset) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                                            border = if (isSelected) null else BorderStroke(1.dp, ext.border),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "$${preset.toInt()}",
                                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                                    color = if (isSelected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        onClick = { onSelectQuickAmount(state.availableBalanceUsd) },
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
                                    label = { Text("Custom amount") },
                                    prefix = { Text("$ ") },
                                    singleLine = true,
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

                        // Summary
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
                                    SummaryRow("Requested amount", CurrencyFormatter.formatMoney(parsedAmount, currency))
                                    SummaryRow(
                                        "Applicable fee",
                                        if (method.feeUsd > 0) CurrencyFormatter.formatMoney(method.feeUsd, currency) else "Free",
                                    )
                                    SummaryRow("Expected processing", method.processingTime)
                                    HorizontalDivider(color = ext.border, thickness = 1.dp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "Total deducted",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = CurrencyFormatter.formatMoney(totalDebit, currency),
                                            style = MaterialTheme.typography.titleMedium.tabular().copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }

                        // Confirm buttons
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                PrimaryButton(
                                    text = "Confirm Prototype Request",
                                    onClick = { onSubmit(false) },
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "confirm_withdrawal_button",
                                )
                                TextButton(
                                    onClick = { onSubmit(true) },
                                    modifier = Modifier.testTag("simulate_failure_button"),
                                ) {
                                    Text(
                                        text = "Preview failed state",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        modifier = Modifier.fillMaxWidth(),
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
                contentDescription = null,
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
