package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Poll
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material.icons.outlined.Stars
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.data.PaymentMethod
import com.example.data.RewardItem
import com.example.data.RewardMilestone
import com.example.data.RewardTask
import com.example.data.TaskAvailability
import com.example.data.TransactionStatus
import com.example.data.TransactionType
import com.example.data.WalletTransaction
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun TaskCard(
    task: RewardTask,
    currency: AppCurrency,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    val isCompleted = task.availability == TaskAvailability.COMPLETED

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                TaskThumbnail(
                    imageRes = task.imageRes,
                    contentDescription = task.title,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = task.category.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText,
                        )
                        Text(
                            text = task.difficulty.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        if (isCompleted) {
                            StatusBadge(label = "Done", tone = BadgeTone.SUCCESS)
                        } else if (task.availability == TaskAvailability.LIMITED) {
                            StatusBadge(label = "${task.spotsLeft ?: 5} left", tone = BadgeTone.WARNING)
                        } else if (task.availability == TaskAvailability.IN_PROGRESS) {
                            StatusBadge(label = "Active", tone = BadgeTone.ACCENT)
                        }
                    }

                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Text(
                        text = task.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "${task.estimatedMinutes} min",
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = CurrencyFormatter.formatMoney(task.rewardCashUsd, currency),
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = ext.success,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "+${task.rewardPoints} pts",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = if (isCompleted) ext.mutedText else MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = ext.mutedText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            if (task.progressPercent > 0f && !isCompleted) {
                AmberlyProgressBar(
                    progress = task.progressPercent,
                    height = 4.dp,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
fun FeaturedOpportunityCard(
    task: RewardTask,
    currency: AppCurrency,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        onClick = onClick,
        modifier = modifier.width(256.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column {
            Box {
                TaskThumbnail(
                    imageRes = task.imageRes,
                    contentDescription = task.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                ) {
                    Text(
                        text = task.category.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = "+${task.rewardPoints} pts",
                        style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${task.estimatedMinutes} min · ${task.difficulty.label}",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = CurrencyFormatter.formatMoney(task.rewardCashUsd, currency),
                        style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                        color = ext.success,
                    )
                }
            }
        }
    }
}

@Composable
fun RewardCard(
    reward: RewardItem,
    userPoints: Int,
    currency: AppCurrency,
    isRedeemed: Boolean,
    onRedeemClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    val canAfford = userPoints >= reward.requiredPoints
    val icon = rewardIconForKey(reward.iconKey)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reward_card_${reward.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (reward.isFeatured) ext.accentSoft else ext.secondaryBackground),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (reward.isFeatured) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = reward.provider,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (reward.tag != null) {
                            StatusBadge(label = reward.tag, tone = BadgeTone.ACCENT)
                        }
                    }
                    Text(
                        text = reward.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = reward.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(color = ext.border, thickness = 1.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = CurrencyFormatter.formatPoints(reward.requiredPoints),
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Est. value ${CurrencyFormatter.formatMoney(reward.valueUsd, currency)}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    isRedeemed -> StatusBadge(label = "Redeemed (preview)", tone = BadgeTone.SUCCESS)
                    canAfford -> PrimaryButton(
                        text = "Redeem",
                        onClick = onRedeemClick,
                        modifier = Modifier.height(48.dp),
                        testTag = "redeem_button_${reward.id}",
                    )
                    else -> StatusBadge(
                        label = "${reward.requiredPoints - userPoints} pts away",
                        tone = BadgeTone.NEUTRAL,
                    )
                }
            }
        }
    }
}

@Composable
fun TransactionRow(
    transaction: WalletTransaction,
    currency: AppCurrency,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    val isPositive = transaction.amountUsd >= 0
    val icon = when (transaction.type) {
        TransactionType.SURVEY -> Icons.Outlined.Poll
        TransactionType.TASK -> Icons.Outlined.Assignment
        TransactionType.BONUS -> Icons.Outlined.Stars
        TransactionType.WITHDRAWAL -> Icons.Outlined.NorthEast
        TransactionType.ADJUSTMENT -> Icons.Outlined.Tune
        TransactionType.ALL -> Icons.Outlined.SouthWest
    }
    val iconBg = when {
        transaction.status == TransactionStatus.PENDING -> ext.warningSoft
        isPositive -> ext.successSoft
        else -> ext.secondaryBackground
    }
    val iconTint = when {
        transaction.status == TransactionStatus.PENDING -> ext.onWarningSoft
        isPositive -> ext.success
        else -> MaterialTheme.colorScheme.onSurface
    }
    val statusTone = when (transaction.status) {
        TransactionStatus.COMPLETED -> BadgeTone.SUCCESS
        TransactionStatus.PENDING -> BadgeTone.WARNING
        TransactionStatus.FAILED -> BadgeTone.ERROR
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = transaction.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${transaction.subtitle} · ${transaction.dateLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = CurrencyFormatter.formatMoney(transaction.amountUsd, currency, showSign = true),
                style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                color = when {
                    transaction.status == TransactionStatus.PENDING -> ext.onWarningSoft
                    isPositive -> ext.success
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            StatusBadge(label = transaction.status.label, tone = statusTone)
        }
    }
}

@Composable
fun PaymentMethodCard(
    method: PaymentMethod,
    currency: AppCurrency,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    val icon = when (method.iconKey) {
        "paypal" -> Icons.Outlined.AccountBalanceWallet
        "bank" -> Icons.Outlined.AccountBalance
        "gift" -> Icons.Outlined.CardGiftcard
        else -> Icons.Outlined.CreditCard
    }
    Surface(
        onClick = onSelect,
        modifier = modifier
            .fillMaxWidth()
            .testTag("payment_method_${method.id}"),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) ext.accentSoft else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else ext.border,
        ),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) MaterialTheme.colorScheme.surface else ext.secondaryBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = method.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${method.processingTime} · Min ${CurrencyFormatter.formatMoney(method.minWithdrawalUsd, currency)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    imageVector = if (selected) Icons.Outlined.RadioButtonChecked else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (selected) "Selected" else "Not selected",
                    tint = if (selected) MaterialTheme.colorScheme.primary else ext.mutedText,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = method.feeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (method.feeLabel == "Free") ext.success else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun MilestoneCard(
    milestone: RewardMilestone,
    currentPoints: Int,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    val progress = (currentPoints.toFloat() / milestone.targetPoints.toFloat()).coerceIn(0f, 1f)
    val remaining = (milestone.targetPoints - currentPoints).coerceAtLeast(0)
    val unlocked = currentPoints >= milestone.targetPoints

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = milestone.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = milestone.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (unlocked) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Unlocked",
                        tint = ext.success,
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    StatusBadge(label = "+${milestone.bonusPoints} bonus", tone = BadgeTone.ACCENT)
                }
            }
            AmberlyProgressBar(progress = progress)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${CurrencyFormatter.formatPoints(currentPoints.coerceAtMost(milestone.targetPoints))} / ${CurrencyFormatter.formatPoints(milestone.targetPoints)}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (unlocked) "Milestone reached" else "${CurrencyFormatter.formatPoints(remaining)} to go",
                    style = MaterialTheme.typography.labelSmall.tabular().copy(fontWeight = FontWeight.SemiBold),
                    color = if (unlocked) ext.success else MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

private fun rewardIconForKey(key: String): ImageVector = when (key) {
    "cash" -> Icons.Outlined.AccountBalanceWallet
    "coffee" -> Icons.Outlined.Coffee
    "gift" -> Icons.Outlined.CardGiftcard
    "bolt" -> Icons.Outlined.Bolt
    "dining" -> Icons.Outlined.Restaurant
    "bank" -> Icons.Outlined.AccountBalance
    else -> Icons.Outlined.CardGiftcard
}
