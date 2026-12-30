package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Stars
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.CurrencyFormatter
import com.example.data.TransactionType
import com.example.ui.components.CategoryChipRow
import com.example.ui.components.EmptyStateView
import com.example.ui.components.PrimaryButton
import com.example.ui.components.InfoNoticeBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.TransactionRow
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun WalletScreen(
    state: RewardsUiState,
    onSelectTransactionType: (TransactionType) -> Unit,
    onOpenWithdraw: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val transactions = state.filteredTransactions
    val ledger = state.ledger
    val currency = state.settings.currency

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("wallet_screen"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Wallet",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = if (state.isCloudMode) {
                        "Separate cash and points ledgers synced with Supabase"
                    } else {
                        "Separate cash and points ledgers saved locally"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Main Available Cash Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Available cash",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = CurrencyFormatter.formatCents(ledger.availableCashCents, currency),
                                style = MaterialTheme.typography.displayLarge.tabular(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Withdrawable cash balance",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.success,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(ext.successSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.TrendingUp,
                                contentDescription = null,
                                tint = ext.success,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    PrimaryButton(
                        text = "Withdraw funds",
                        onClick = onOpenWithdraw,
                        icon = Icons.Outlined.NorthEast,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "wallet_withdraw_button",
                    )
                }
            }
        }

        // Pending Cash & Lifetime Earnings
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WalletSummaryMetricCard(
                    label = "Pending cash",
                    amount = CurrencyFormatter.formatCents(ledger.pendingCashCents, currency),
                    helper = "In review / payout",
                    icon = Icons.Outlined.Schedule,
                    containerColor = ext.warningSoft,
                    accentColor = ext.onWarningSoft,
                    modifier = Modifier.weight(1f),
                )
                WalletSummaryMetricCard(
                    label = "Lifetime earnings",
                    amount = CurrencyFormatter.formatCents(ledger.lifetimeEarningsCents, currency),
                    helper = "Since ${state.user.memberSince}",
                    icon = Icons.AutoMirrored.Outlined.TrendingUp,
                    containerColor = ext.secondaryBackground,
                    accentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Separated Points Ledger Breakdown
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Stars,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Points ledger",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        LedgerMiniStat("Available", CurrencyFormatter.formatPoints(ledger.availablePoints), Modifier.weight(1f))
                        LedgerMiniStat("Pending", CurrencyFormatter.formatPoints(ledger.pendingPoints), Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        LedgerMiniStat("Lifetime", CurrencyFormatter.formatPoints(ledger.lifetimePoints), Modifier.weight(1f))
                        LedgerMiniStat("Redeemed", CurrencyFormatter.formatPoints(ledger.redeemedPoints), Modifier.weight(1f))
                    }
                }
            }
        }

        // Withdrawal Totals Breakdown
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(16.dp),
                color = ext.secondaryBackground,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Withdrawal accounting",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AccountingRow("Completed withdrawals", CurrencyFormatter.formatCents(ledger.completedWithdrawalsCents, currency))
                    AccountingRow("Pending withdrawals", CurrencyFormatter.formatCents(ledger.pendingWithdrawalsCents, currency))
                    AccountingRow("Failed attempts (no debit)", CurrencyFormatter.formatCents(ledger.failedWithdrawalsCents, currency))
                    AccountingRow("Total fees", CurrencyFormatter.formatCents(ledger.totalFeesCents, currency))
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Transaction history",
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                CategoryChipRow(
                    items = TransactionType.entries,
                    selectedItem = state.selectedTransactionType,
                    labelProvider = { it.label },
                    onSelect = onSelectTransactionType,
                )
            }
        }

        item {
            if (transactions.isEmpty()) {
                EmptyStateView(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    title = "No transactions here",
                    message = "Select another filter to view your wallet history.",
                )
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.border),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        transactions.forEachIndexed { index, tx ->
                            TransactionRow(
                                transaction = tx,
                                currency = currency,
                            )
                            if (index < transactions.lastIndex) {
                                HorizontalDivider(color = ext.border, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }

        item {
            InfoNoticeBanner(
                text = if (state.isCloudMode) {
                    "Internal ledger synced with Supabase · External payouts remain locked off"
                } else {
                    "Backend unavailable · Reconnect to refresh verified wallet records"
                },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun WalletSummaryMetricCard(
    label: String,
    amount: String,
    helper: String,
    icon: ImageVector,
    containerColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accentColor,
                )
            }
            Text(
                text = amount,
                style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = helper,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LedgerMiniStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun AccountingRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.tabular().copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
