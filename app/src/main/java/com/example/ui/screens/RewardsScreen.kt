package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CurrencyFormatter
import com.example.data.RewardCategory
import com.example.data.RewardItem
import com.example.domain.FinancialCalculator
import com.example.ui.components.BadgeTone
import com.example.ui.components.CategoryChipRow
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MilestoneCard
import com.example.ui.components.PrototypeBanner
import com.example.ui.components.RewardCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.TaskThumbnail
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun RewardsScreen(
    state: RewardsUiState,
    isWideLayout: Boolean,
    onSelectCategory: (RewardCategory) -> Unit,
    onRedeemReward: (String) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    var pendingReward by remember { mutableStateOf<RewardItem?>(null) }
    val filtered = state.filteredRewards
    val equivalentCents = FinancialCalculator.convertPointsToCashCents(state.ledger.availablePoints)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("rewards_screen"),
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
                    text = "Rewards Center",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Points are separate from cash until you convert them",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Points Balance Banner
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusBadge(label = "100 pts = $1.00 USD", tone = BadgeTone.ACCENT)
                        Text(
                            text = CurrencyFormatter.formatPoints(state.ledger.availablePoints),
                            style = MaterialTheme.typography.displayMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Conversion value: ${CurrencyFormatter.formatCents(equivalentCents, state.settings.currency)}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Lifetime redeemed: ${CurrencyFormatter.formatPoints(state.ledger.redeemedPoints)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    TaskThumbnail(
                        imageRes = R.drawable.img_task_shopping,
                        contentDescription = "Rewards gift box illustration",
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                }
            }
        }

        item {
            CategoryChipRow(
                items = RewardCategory.entries,
                selectedItem = state.selectedRewardCategory,
                labelProvider = { it.label },
                onSelect = onSelectCategory,
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.CardGiftcard,
                    title = "No rewards in this category",
                    message = "Check back soon or explore another category to redeem your points.",
                )
            }
        } else if (isWideLayout) {
            items(filtered.chunked(2)) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { reward ->
                        RewardCard(
                            reward = reward,
                            userPoints = state.ledger.availablePoints,
                            currency = state.settings.currency,
                            isRedeemed = reward.id in state.redeemedRewardIds,
                            onRedeemClick = { pendingReward = reward },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { reward ->
                RewardCard(
                    reward = reward,
                    userPoints = state.ledger.availablePoints,
                    currency = state.settings.currency,
                    isRedeemed = reward.id in state.redeemedRewardIds,
                    onRedeemClick = { pendingReward = reward },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        if (state.redemptions.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SectionHeader(title = "Redemption history")
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ext.border),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            state.redemptions.forEachIndexed { idx, record ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = record.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "${record.provider} · ${record.dateLabel}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = CurrencyFormatter.formatPoints(-record.pointsSpent),
                                            style = MaterialTheme.typography.labelLarge.tabular(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        if (record.cashConvertedCents > 0L) {
                                            Text(
                                                text = CurrencyFormatter.formatCents(record.cashConvertedCents, state.settings.currency, showSign = true),
                                                style = MaterialTheme.typography.labelSmall.tabular(),
                                                color = ext.success,
                                            )
                                        }
                                    }
                                }
                                if (idx < state.redemptions.lastIndex) {
                                    HorizontalDivider(color = ext.border, thickness = 1.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = "Reward milestones",
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.milestones, key = { it.id }) { milestone ->
                        MilestoneCard(
                            milestone = milestone,
                            currentPoints = state.ledger.availablePoints,
                            modifier = Modifier.width(280.dp),
                        )
                    }
                }
            }
        }

        item {
            PrototypeBanner(
                text = if (state.isCloudMode) {
                    "Gift cards deduct points only; cash conversions credit your Amberly wallet cash balance"
                } else {
                    "Offline preview · Gift cards deduct points only; cash conversions credit local wallet cash"
                },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }

    pendingReward?.let { reward ->
        val effectNote = if (reward.category == RewardCategory.CASH) {
            val converted = FinancialCalculator.convertPointsToCashCents(reward.requiredPoints)
            "Deducts ${CurrencyFormatter.formatPoints(reward.requiredPoints)} and adds ${CurrencyFormatter.formatCents(converted, state.settings.currency)} to your ${if (state.isCloudMode) "Amberly" else "local"} cash wallet."
        } else {
            "Deducts ${CurrencyFormatter.formatPoints(reward.requiredPoints)} only. Your cash balance will not change."
        }
        val extraNote = if (state.isCloudMode) {
            "Recorded atomically in your Amberly ledger."
        } else {
            "Offline preview — no real voucher or funds are issued."
        }
        ConfirmActionDialog(
            title = "Redeem ${reward.title}?",
            body = "$effectNote $extraNote",
            confirmLabel = "Confirm redemption",
            onConfirm = {
                onRedeemReward(reward.id)
                pendingReward = null
            },
            onDismiss = { pendingReward = null },
        )
    }
}
