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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BrandConfig
import com.example.data.CurrencyFormatter
import com.example.data.RewardCategory
import com.example.data.RewardItem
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
    val equivalentUsd = state.availablePoints.toDouble() / BrandConfig.POINTS_PER_DOLLAR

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
                    text = "Turn your earned points into gift cards, cash, or perks",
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
                            text = CurrencyFormatter.formatPoints(state.availablePoints),
                            style = MaterialTheme.typography.displayMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Approx. ${CurrencyFormatter.formatMoney(equivalentUsd, state.settings.currency)} value available",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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

        // Category Filter Row
        item {
            CategoryChipRow(
                items = RewardCategory.entries,
                selectedItem = state.selectedRewardCategory,
                labelProvider = { it.label },
                onSelect = onSelectCategory,
            )
        }

        // Reward Items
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
                            userPoints = state.availablePoints,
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
                    userPoints = state.availablePoints,
                    currency = state.settings.currency,
                    isRedeemed = reward.id in state.redeemedRewardIds,
                    onRedeemClick = { pendingReward = reward },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        // Reward Milestones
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
                            currentPoints = state.availablePoints,
                            modifier = Modifier.width(280.dp),
                        )
                    }
                }
            }
        }

        item {
            PrototypeBanner(
                text = "Preview catalog · Redemptions only adjust sample points inside this app",
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }

    pendingReward?.let { reward ->
        ConfirmActionDialog(
            title = "Redeem ${reward.title}?",
            body = "This preview action will deduct ${CurrencyFormatter.formatPoints(reward.requiredPoints)} from your sample balance. No real voucher or cash is issued.",
            confirmLabel = "Confirm preview",
            onConfirm = {
                onRedeemReward(reward.id)
                pendingReward = null
            },
            onDismiss = { pendingReward = null },
        )
    }
}
