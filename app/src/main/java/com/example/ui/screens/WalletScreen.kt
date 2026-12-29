package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TrendingUp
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
import com.example.ui.components.PrototypeBanner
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
                    text = "Track your available, pending, and withdrawn earnings",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Main Available Balance Card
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
                                text = "Available to withdraw",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = CurrencyFormatter.formatMoney(
                                    state.availableBalanceUsd,
                                    state.settings.currency,
                                ),
                                style = MaterialTheme.typography.displayLarge.tabular(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = CurrencyFormatter.formatPoints(state.availablePoints),
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = MaterialTheme.colorScheme.secondary,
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
                                imageVector = Icons.Outlined.TrendingUp,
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

        // Pending & Lifetime Distinctions
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WalletSummaryMetricCard(
                    label = "Pending",
                    amount = CurrencyFormatter.formatMoney(
                        state.pendingBalanceUsd,
                        state.settings.currency,
                    ),
                    helper = "Under review",
                    icon = Icons.Outlined.Schedule,
                    containerColor = ext.warningSoft,
                    accentColor = ext.onWarningSoft,
                    modifier = Modifier.weight(1f),
                )
                WalletSummaryMetricCard(
                    label = "Lifetime earned",
                    amount = CurrencyFormatter.formatMoney(
                        state.user.lifetimeEarningsUsd,
                        state.settings.currency,
                    ),
                    helper = "Since ${state.user.memberSince}",
                    icon = Icons.Outlined.TrendingUp,
                    containerColor = ext.secondaryBackground,
                    accentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Transaction Filter Chips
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

        // Transactions Ledger
        item {
            if (transactions.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.ReceiptLong,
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
                                currency = state.settings.currency,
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
            PrototypeBanner(
                text = "Visual prototype · Financial figures and payouts are illustrative sample data",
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
