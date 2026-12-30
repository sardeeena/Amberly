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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Stars
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppNotification
import com.example.data.NotificationCategory
import com.example.ui.components.CategoryChipRow
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SubScreenHeader
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults

@Composable
fun NotificationsScreen(
    state: RewardsUiState,
    onBack: () -> Unit,
    onSelectCategory: (NotificationCategory) -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onOpenNotificationCategory: ((NotificationCategory) -> Unit)? = null,
) {
    val itemsList = state.filteredNotifications

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("notifications_screen"),
    ) {
        SubScreenHeader(
            title = "Notifications",
            subtitle = if (state.unreadNotificationCount > 0) "${state.unreadNotificationCount} unread" else "All caught up",
            onBack = onBack,
            trailing = {
                if (state.unreadNotificationCount > 0) {
                    TextButton(
                        onClick = onMarkAllRead,
                        modifier = Modifier.testTag("mark_all_read_button"),
                    ) {
                        Text(
                            text = "Mark all read",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            },
        )

        CategoryChipRow(
            items = NotificationCategory.entries,
            selectedItem = state.selectedNotificationCategory,
            labelProvider = { it.label },
            onSelect = onSelectCategory,
            modifier = Modifier.padding(vertical = 8.dp),
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (itemsList.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Outlined.NotificationsNone,
                        title = "No notifications here",
                        message = "Updates in this category will appear as you complete activities.",
                    )
                }
            } else {
                items(itemsList, key = { it.id }) { notification ->
                    NotificationRowCard(
                        notification = notification,
                        onClick = {
                            onMarkRead(notification.id)
                            onOpenNotificationCategory?.invoke(notification.category)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationRowCard(
    notification: AppNotification,
    onClick: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val icon = when (notification.category) {
        NotificationCategory.REWARDS -> Icons.Outlined.Stars
        NotificationCategory.TASKS -> Icons.AutoMirrored.Outlined.Assignment
        NotificationCategory.OFFERS -> Icons.Outlined.LocalOffer
        NotificationCategory.WITHDRAWALS -> Icons.Outlined.AccountBalanceWallet
        NotificationCategory.ACHIEVEMENTS -> Icons.Outlined.EmojiEvents
        NotificationCategory.ACCOUNT, NotificationCategory.ALL -> Icons.Outlined.Person
    }

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (notification.isUnread) ext.accentSoft.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (notification.isUnread) ext.accentMuted else ext.border,
        ),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (notification.isUnread) MaterialTheme.colorScheme.surface else ext.secondaryBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (notification.isUnread) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = notification.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (notification.isUnread) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = notification.timestamp,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (notification.isUnread) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
                Text(
                    text = notification.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = notification.category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}
