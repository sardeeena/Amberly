package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.ErrorOutline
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.data.PaymentMethod
import com.example.data.RewardItem
import com.example.data.RewardMilestone
import com.example.data.RewardTask
import com.example.data.TransactionStatus
import com.example.data.TransactionType
import com.example.data.WalletTransaction
import com.example.domain.RewardGrantType
import com.example.domain.TaskAvailability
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
    val isCompleted = task.availability.isTerminalSuccess

    val rewardLabel = when (task.grantType) {
        RewardGrantType.POINTS_ONLY -> "+${task.rewardPoints} pts"
        RewardGrantType.CASH_ONLY -> CurrencyFormatter.formatCents(task.rewardCashCents, currency, showSign = true)
        RewardGrantType.POINTS_AND_CASH -> "+${task.rewardPoints} pts · ${CurrencyFormatter.formatCents(task.rewardCashCents, currency)}"
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}")
            .semantics {
                contentDescription = "${task.title}, ${task.category.label}, ${task.availability.label}, reward $rewardLabel, ${task.estimatedMinutes} minutes"
            },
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
                        when (task.availability) {
                            TaskAvailability.COMPLETED, TaskAvailability.APPROVED ->
                                StatusBadge(label = "Completed", tone = BadgeTone.SUCCESS)
                            TaskAvailability.UNDER_REVIEW, TaskAvailability.SUBMITTED ->
                                StatusBadge(label = "In review", tone = BadgeTone.WARNING)
                            TaskAvailability.REJECTED ->
                                StatusBadge(label = "Rejected", tone = BadgeTone.ERROR)
                            TaskAvailability.LIMITED ->
                                StatusBadge(label = "${task.spotsLeft ?: 5} left", tone = BadgeTone.WARNING)
                            TaskAvailability.IN_PROGRESS, TaskAvailability.STARTED ->
                                StatusBadge(label = "Active", tone = BadgeTone.ACCENT)
                            TaskAvailability.AVAILABLE -> Unit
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            StatusBadge(label = task.grantType.label, tone = BadgeTone.NEUTRAL)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = rewardLabel,
                                style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                                color = when {
                                    isCompleted -> ext.mutedText
                                    task.grantType == RewardGrantType.CASH_ONLY -> ext.success
                                    else -> MaterialTheme.colorScheme.secondary
                                },
                                maxLines = 1,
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
    val badgeText = when (task.grantType) {
        RewardGrantType.POINTS_ONLY -> "+${task.rewardPoints} pts"
        RewardGrantType.CASH_ONLY -> CurrencyFormatter.formatCents(task.rewardCashCents, currency, showSign = true)
        RewardGrantType.POINTS_AND_CASH -> "+${task.rewardPoints} pts"
    }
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
                    color = if (task.grantType == RewardGrantType.CASH_ONLY) ext.success else MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = badgeText,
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
                        text = if (task.grantType == RewardGrantType.POINTS_AND_CASH) {
                            "+${CurrencyFormatter.formatCents(task.rewardCashCents, currency)} bonus"
                        } else {
                            task.grantType.label
                        },
                        style = MaterialTheme.typography.labelSmall.tabular().copy(fontWeight = FontWeight.SemiBold),
                        color = if (task.grantType == RewardGrantType.POINTS_ONLY) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            ext.success
                        },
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
                        text = "Est. value ${CurrencyFormatter.formatCents(reward.valueCents, currency)}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    isRedeemed -> StatusBadge(label = "Redeemed", tone = BadgeTone.SUCCESS)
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
    val hasCash = transaction.amountCents != 0L
    val hasPoints = transaction.pointsDelta != 0
    val isPositiveCash = transaction.amountCents > 0L

    val icon = when (transaction.status) {
        TransactionStatus.FAILED -> Icons.Outlined.ErrorOutline
        TransactionStatus.PENDING -> Icons.Outlined.Schedule
        TransactionStatus.COMPLETED -> when (transaction.type) {
            TransactionType.SURVEY -> Icons.Outlined.Poll
            TransactionType.TASK -> Icons.AutoMirrored.Outlined.Assignment
            TransactionType.BONUS -> Icons.Outlined.Stars
            TransactionType.REDEMPTION -> Icons.Outlined.CardGiftcard
            TransactionType.WITHDRAWAL -> Icons.Outlined.NorthEast
            TransactionType.ADJUSTMENT -> Icons.Outlined.Tune
            TransactionType.ALL -> Icons.Outlined.SouthWest
        }
    }
    val iconBg = when {
        transaction.status == TransactionStatus.FAILED -> ext.errorSoft
        transaction.status == TransactionStatus.PENDING -> ext.warningSoft
        isPositiveCash || transaction.pointsDelta > 0 -> ext.successSoft
        else -> ext.secondaryBackground
    }
    val iconTint = when {
        transaction.status == TransactionStatus.FAILED -> ext.error
        transaction.status == TransactionStatus.PENDING -> ext.onWarningSoft
        isPositiveCash || transaction.pointsDelta > 0 -> ext.success
        else -> MaterialTheme.colorScheme.onSurface
    }
    val statusTone = when (transaction.status) {
        TransactionStatus.COMPLETED -> BadgeTone.SUCCESS
        TransactionStatus.PENDING -> BadgeTone.WARNING
        TransactionStatus.FAILED -> BadgeTone.ERROR
    }

    val amountLabel = when {
        transaction.status == TransactionStatus.FAILED -> "$0.00"
        hasCash -> CurrencyFormatter.formatCents(transaction.amountCents, currency, showSign = true)
        hasPoints -> CurrencyFormatter.formatPoints(transaction.pointsDelta, showSign = true)
        else -> "$0.00"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .semantics {
                contentDescription = "${transaction.title}, ${transaction.status.label}, $amountLabel, ${transaction.dateLabel}"
            },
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
                contentDescription = transaction.status.label,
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
            if (hasCash && hasPoints) {
                Text(
                    text = CurrencyFormatter.formatPoints(transaction.pointsDelta, showSign = true),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = amountLabel,
                style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                color = when {
                    transaction.status == TransactionStatus.FAILED -> ext.error
                    transaction.status == TransactionStatus.PENDING -> ext.onWarningSoft
                    isPositiveCash || (!hasCash && transaction.pointsDelta > 0) -> ext.success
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
            .testTag("payment_method_${method.id}")
            .semantics {
                contentDescription = "${method.name}, ${method.processingTime}, minimum ${CurrencyFormatter.formatCents(method.minWithdrawalCents, currency)}, fee ${method.feeLabel}, ${if (selected) "selected" else "not selected"}"
            },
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
                    text = "${method.processingTime} · Min ${CurrencyFormatter.formatCents(method.minWithdrawalCents, currency)}",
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
                        contentDescription = "Milestone reached",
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
