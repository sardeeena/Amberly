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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Poll
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CurrencyFormatter
import com.example.data.TaskCategory
import com.example.data.TransactionStatus
import com.example.ui.components.AmberlyBrandHeader
import com.example.ui.components.FeaturedOpportunityCard
import com.example.ui.components.MilestoneCard
import com.example.ui.components.NotificationBellButton
import com.example.ui.components.PrimaryButton
import com.example.ui.components.InfoNoticeBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.StreakPill
import com.example.ui.components.TaskCard
import com.example.ui.components.TaskThumbnail
import com.example.ui.components.TransactionRow
import com.example.ui.components.UserMonogramAvatar
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun HomeScreen(
    state: RewardsUiState,
    isWideLayout: Boolean,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenWithdraw: () -> Unit,
    onQuickCategoryClick: (TaskCategory) -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenWallet: () -> Unit,
    onSeeAllTasks: () -> Unit,
) {
    val firstName = state.user.name.substringBefore(" ")
    val featured = state.tasks.filter { it.isFeatured }
    val recommended = state.tasks.filter { it.isRecommended }.take(3)
    val recentCompleted = state.transactions
        .filter { it.status == TransactionStatus.COMPLETED && (it.amountCents > 0L || it.pointsDelta > 0) }
        .take(3)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Header
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!isWideLayout) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        AmberlyBrandHeader()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            NotificationBellButton(
                                unreadCount = state.unreadNotificationCount,
                                onClick = onOpenNotifications,
                            )
                            UserMonogramAvatar(
                                initials = state.user.initials,
                                onClick = onOpenProfile,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Good morning, $firstName",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Ready to earn a little extra today?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StreakPill(days = state.user.streakDays)
                }
            }
        }

        // Balance Hero Card
        item {
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                HomeBalanceHeroCard(
                    availableBalanceFormatted = CurrencyFormatter.formatCents(
                        state.ledger.availableCashCents,
                        state.settings.currency,
                    ),
                    pointsFormatted = CurrencyFormatter.formatPoints(state.ledger.availablePoints),
                    pendingFormatted = CurrencyFormatter.formatCents(
                        state.ledger.pendingCashCents,
                        state.settings.currency,
                    ),
                    onWithdrawClick = onOpenWithdraw,
                )
            }
        }

        // Quick Actions
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Quick actions",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickActionTile(
                        label = "Take\nSurveys",
                        icon = Icons.Outlined.Poll,
                        onClick = { onQuickCategoryClick(TaskCategory.SURVEYS) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_action_surveys",
                    )
                    QuickActionTile(
                        label = "Complete\nTasks",
                        icon = Icons.Outlined.AssignmentTurnedIn,
                        onClick = { onQuickCategoryClick(TaskCategory.TASKS) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_action_tasks",
                    )
                    QuickActionTile(
                        label = "Play\nGames",
                        icon = Icons.Outlined.SportsEsports,
                        onClick = { onQuickCategoryClick(TaskCategory.GAMES) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_action_games",
                    )
                    QuickActionTile(
                        label = "Special\nOffers",
                        icon = Icons.Outlined.LocalOffer,
                        onClick = { onQuickCategoryClick(TaskCategory.OFFERS) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_action_offers",
                    )
                }
            }
        }

        // Featured carousel
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = "Featured picks",
                    actionLabel = "See all",
                    onActionClick = onSeeAllTasks,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(featured, key = { it.id }) { task ->
                        FeaturedOpportunityCard(
                            task = task,
                            currency = state.settings.currency,
                            onClick = { onOpenTask(task.id) },
                        )
                    }
                }
            }
        }

        // Milestone Progress
        item {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionHeader(title = "Next reward milestone")
                MilestoneCard(
                    milestone = state.nextMilestone,
                    currentPoints = state.ledger.availablePoints,
                )
            }
        }

        // Recommended for you list
        item {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionHeader(
                    title = "Recommended for you",
                    actionLabel = "Explore",
                    onActionClick = onSeeAllTasks,
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    recommended.forEach { task ->
                        TaskCard(
                            task = task,
                            currency = state.settings.currency,
                            onClick = { onOpenTask(task.id) },
                        )
                    }
                }
            }
        }

        // Recently completed activities
        item {
            val ext = AmberlyThemeDefaults.colors
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionHeader(
                    title = "Recent activity",
                    actionLabel = "Wallet",
                    onActionClick = onOpenWallet,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.border),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        recentCompleted.forEachIndexed { index, tx ->
                            TransactionRow(transaction = tx, currency = state.settings.currency)
                            if (index < recentCompleted.lastIndex) {
                                HorizontalDivider(color = ext.border, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }

        // Subtle environment/payout disclosure
        item {
            InfoNoticeBanner(
                text = if (state.isCloudMode) {
                    "Synced with Amberly · External payouts locked off pending provider activation"
                } else {
                    "Backend unavailable · Reconnect to sync your live account balance"
                },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun HomeBalanceHeroCard(
    availableBalanceFormatted: String,
    pointsFormatted: String,
    pendingFormatted: String,
    onWithdrawClick: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Available earnings",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = availableBalanceFormatted,
                        style = MaterialTheme.typography.displayLarge.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = ext.accentSoft,
                        ) {
                            Text(
                                text = pointsFormatted,
                                style = MaterialTheme.typography.labelSmall.tabular().copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = ext.onAccentSoft,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            text = "$pendingFormatted pending",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                TaskThumbnail(
                    imageRes = R.drawable.img_balance_reward,
                    contentDescription = "Stacked reward coins illustration",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface),
                )
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = ext.border, thickness = 1.dp)
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ready to cash out?",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "PayPal, bank, or gift cards",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                PrimaryButton(
                    text = "Withdraw",
                    onClick = onWithdrawClick,
                    icon = Icons.Outlined.NorthEast,
                    testTag = "home_withdraw_button",
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        onClick = onClick,
        modifier = modifier.testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ext.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
