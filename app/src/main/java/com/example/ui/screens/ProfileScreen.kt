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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WorkspacePremium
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.BrandConfig
import com.example.domain.AuthSessionState
import com.example.domain.TaskAvailability
import com.example.ui.components.AmberlyLogo
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateView
import com.example.ui.components.InfoNoticeBanner
import com.example.ui.components.StatusBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.TransactionRow
import com.example.ui.components.UserMonogramAvatar
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun ProfileScreen(
    state: RewardsUiState,
    onOpenMyActivity: () -> Unit,
    onOpenPaymentHistory: () -> Unit,
    onOpenRewardsStore: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelpSupport: () -> Unit,
    onOpenAbout: () -> Unit,
    authState: AuthSessionState = AuthSessionState.UnconfiguredOffline,
    onOpenAuth: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onOpenAdmin: () -> Unit = {},
) {
    val ext = AmberlyThemeDefaults.colors
    val user = state.user

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("profile_screen"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Text(
                text = "Profile",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Personal Identity Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        UserMonogramAvatar(initials = user.initials, size = 62.dp)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = user.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = user.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StatusBadge(label = user.membershipLevel, tone = BadgeTone.ACCENT)
                                Text(
                                    text = "Since ${user.memberSince}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = ext.border, thickness = 1.dp)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        ProfileStatColumn(
                            value = String.format(java.util.Locale.US, "%,d", state.ledger.availablePoints),
                            label = "Points",
                            modifier = Modifier.weight(1f),
                        )
                        ProfileStatColumn(
                            value = user.completedTasks.toString(),
                            label = "Tasks",
                            modifier = Modifier.weight(1f),
                        )
                        ProfileStatColumn(
                            value = user.completedSurveys.toString(),
                            label = "Surveys",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Menu Group
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Column {
                    ProfileMenuRow(
                        icon = Icons.Outlined.History,
                        title = "My Activity",
                        subtitle = "Active & completed tasks",
                        onClick = onOpenMyActivity,
                        testTag = "profile_menu_activity",
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    ProfileMenuRow(
                        icon = Icons.Outlined.AccountBalanceWallet,
                        title = "Payment History",
                        subtitle = "Earnings, bonuses & withdrawals",
                        onClick = onOpenPaymentHistory,
                        testTag = "profile_menu_wallet",
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    ProfileMenuRow(
                        icon = Icons.Outlined.CardGiftcard,
                        title = "Rewards Store",
                        subtitle = "Gift cards & cash redemptions",
                        onClick = onOpenRewardsStore,
                        testTag = "profile_menu_rewards",
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    ProfileMenuRow(
                        icon = Icons.Outlined.Settings,
                        title = "Settings",
                        subtitle = "Language, currency & preferences",
                        onClick = onOpenSettings,
                        testTag = "profile_menu_settings",
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    ProfileMenuRow(
                        icon = Icons.AutoMirrored.Outlined.HelpOutline,
                        title = "Help & Support",
                        subtitle = "FAQs & contact options",
                        onClick = onOpenHelpSupport,
                        testTag = "profile_menu_support",
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    ProfileMenuRow(
                        icon = Icons.Outlined.Info,
                        title = "About ${BrandConfig.APP_NAME}",
                        subtitle = "Version ${BrandConfig.APP_VERSION}",
                        onClick = onOpenAbout,
                        testTag = "profile_menu_about",
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    when (val auth = authState) {
                        is AuthSessionState.Authenticated -> ProfileMenuRow(
                            icon = Icons.Outlined.Lock,
                            title = "Sign out (${auth.access.email})",
                            subtitle = "Active Supabase session · ${auth.access.primaryRoleLabel}",
                            onClick = onSignOut,
                            testTag = "profile_menu_signout",
                        )
                        is AuthSessionState.Error -> ProfileMenuRow(
                            icon = Icons.Outlined.Lock,
                            title = "Account error — Tap to retry",
                            subtitle = auth.message,
                            onClick = onOpenAuth,
                            testTag = "profile_menu_auth_error",
                        )
                        is AuthSessionState.UnconfiguredOffline -> ProfileMenuRow(
                            icon = Icons.Outlined.Lock,
                            title = "Cloud account & sync",
                            subtitle = "Offline cache mode · Supabase setup info",
                            onClick = onOpenAuth,
                            testTag = "profile_menu_auth",
                        )
                        else -> ProfileMenuRow(
                            icon = Icons.Outlined.Lock,
                            title = "Sign in / Create account",
                            subtitle = "Connect your Amberly Supabase account",
                            onClick = onOpenAuth,
                            testTag = "profile_menu_auth",
                        )
                    }
                    // Strictly hidden from regular users; shown only after server-verified staff RBAC.
                    if (authState.canAccessAdmin) {
                        HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        ProfileMenuRow(
                            icon = Icons.Outlined.AdminPanelSettings,
                            title = "Admin Console",
                            subtitle = "Role: ${authState.currentAccess?.primaryRoleLabel ?: "Staff"}",
                            onClick = onOpenAdmin,
                            testTag = "profile_menu_admin",
                        )
                    }
                }
            }
        }

        // Next Membership Tier Preview
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = ext.accentSoft,
                border = BorderStroke(1.dp, ext.accentMuted),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WorkspacePremium,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Next tier: ${user.nextLevelName}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = ext.onAccentSoft,
                        )
                        Text(
                            text = "Keep earning points to unlock priority surveys and fee-free transfers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.onAccentSoft.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatColumn(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.tabular().copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProfileMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(ext.secondaryBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = ext.mutedText,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun MyActivityScreen(
    state: RewardsUiState,
    onBack: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val activeOrCompleted = state.tasks.filter {
        it.availability == TaskAvailability.IN_PROGRESS || it.availability == TaskAvailability.COMPLETED
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SubScreenHeader(
            title = "My Activity",
            subtitle = "${activeOrCompleted.size} tracked items",
            onBack = onBack,
        )
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (activeOrCompleted.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Outlined.History,
                        title = "No recent activity",
                        message = "Start a task or survey to track your progress right here.",
                    )
                }
            } else {
                items(activeOrCompleted, key = { it.id }) { task ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ext.border),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${task.category.label} · ${task.partnerName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "+${task.rewardPoints} pts",
                                    style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                StatusBadge(
                                    label = task.availability.label,
                                    tone = if (task.availability == TaskAvailability.COMPLETED) BadgeTone.SUCCESS else BadgeTone.ACCENT,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Recent credits",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.border),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        state.transactions.take(5).forEachIndexed { idx, tx ->
                            TransactionRow(transaction = tx, currency = state.settings.currency)
                            if (idx < minOf(4, state.transactions.lastIndex)) {
                                HorizontalDivider(color = ext.border, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    isCloudMode: Boolean = false,
) {
    val ext = AmberlyThemeDefaults.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SubScreenHeader(title = "About ${BrandConfig.APP_NAME}", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AmberlyLogo(size = 64.dp)
            Text(
                text = BrandConfig.APP_NAME,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Version ${BrandConfig.APP_VERSION} · Warm Modern Rewards",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Text(
                    text = "${BrandConfig.APP_NAME} is an original consumer rewards interface designed around calm warmth, clear financial legibility, and effortless task discovery. Data syncs through Supabase when configured, backed by Room and DataStore offline caches.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(18.dp),
                )
            }
            InfoNoticeBanner(
                text = if (isCloudMode) {
                    "Supabase connected · External payouts remain locked off pending payment provider activation."
                } else {
                    "Offline cache mode · External payouts remain locked off."
                },
            )
        }
    }
}
