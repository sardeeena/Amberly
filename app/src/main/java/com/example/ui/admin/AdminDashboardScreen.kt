package com.example.ui.admin

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Poll
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.AdminModule
import com.example.domain.AuthSessionState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.PrimaryButton
import com.example.ui.components.PrototypeBanner
import com.example.ui.theme.AmberlyThemeDefaults

@Composable
fun AdminDashboardScreen(
    authState: AuthSessionState,
    viewModel: AdminViewModel,
    onBack: () -> Unit,
    onSignOut: (() -> Unit)? = null,
) {
    val ext = AmberlyThemeDefaults.colors
    val access = authState.currentAccess
    var showSignOutConfirm by remember { mutableStateOf(false) }

    // Hard UI RBAC gate (backend RPC + RLS always enforce independently).
    if (access == null || !access.canAccessAdmin) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp)
                .testTag("admin_access_denied"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "Access denied",
                tint = ext.error,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Administrator Access Required",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "This area is restricted to authenticated Amberly staff accounts with server-verified permissions.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            PrimaryButton(
                text = "Return to Amberly",
                onClick = onBack,
                testTag = "admin_denied_back_button",
            )
        }
        return
    }

    LaunchedEffect(access.userId, access.permissions) {
        viewModel.bindAccessContext(access)
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val visibleModules = access.visibleModules()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("admin_dashboard_screen"),
    ) {
        val isWide = maxWidth >= 760.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar matching Warm Modern Rewards header aesthetic
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back to app",
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Admin Console",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = "${access.primaryRoleLabel} · ${access.email}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = viewModel::refreshCurrentModule,
                        modifier = Modifier.testTag("admin_refresh_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh module data",
                        )
                    }
                    if (onSignOut != null) {
                        IconButton(
                            onClick = { showSignOutConfirm = true },
                            modifier = Modifier.testTag("admin_logout_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = "Sign out",
                                tint = ext.error,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = ext.border, thickness = 1.dp)

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (isWide) {
                    // Tablet/Expanded persistent module rail
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .width(224.dp)
                            .fillMaxHeight(),
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(visibleModules, key = { it.id }) { mod ->
                                val selected = state.selectedModule == mod
                                Surface(
                                    onClick = { viewModel.selectModule(mod) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) ext.accentSoft else MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_nav_${mod.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = mod.icon(),
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp),
                                        )
                                        Text(
                                            text = mod.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            ),
                                            color = if (selected) ext.onAccentSoft else MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(ext.border),
                    )
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (!isWide) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(visibleModules, key = { it.id }) { mod ->
                                val selected = state.selectedModule == mod
                                Surface(
                                    onClick = { viewModel.selectModule(mod) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                                    border = if (selected) null else BorderStroke(1.dp, ext.border),
                                    modifier = Modifier.testTag("admin_chip_${mod.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = mod.icon(),
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = mod.shortTitle,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Global status/error banners
                    if (state.isLoading) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Syncing with Supabase...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    AnimatedVisibility(visible = state.errorMessage != null) {
                        state.errorMessage?.let { err ->
                            Surface(
                                color = ext.errorSoft,
                                border = BorderStroke(1.dp, ext.error.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .testTag("admin_error_banner")
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.ErrorOutline, contentDescription = "Error", tint = ext.error, modifier = Modifier.size(18.dp))
                                    Text(err, style = MaterialTheme.typography.bodySmall, color = ext.onErrorSoft, modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = viewModel::clearMessages,
                                        modifier = Modifier.testTag("admin_error_dismiss_button"),
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss error", tint = ext.onErrorSoft, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    AnimatedVisibility(visible = state.statusMessage != null) {
                        state.statusMessage?.let { msg ->
                            Surface(
                                color = ext.successSoft,
                                border = BorderStroke(1.dp, ext.success.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .testTag("admin_status_banner")
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(msg, style = MaterialTheme.typography.bodySmall, color = ext.onSuccessSoft, modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = viewModel::clearMessages,
                                        modifier = Modifier.testTag("admin_status_dismiss_button"),
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss status", tint = ext.onSuccessSoft, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Active Module Content
                    AnimatedContent(
                        targetState = state.selectedModule,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(110)) },
                        label = "admin_module_transition",
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) { activeModule ->
                        when (activeModule) {
                            AdminModule.OVERVIEW -> AdminOverviewModule(state, viewModel::selectModule)
                            AdminModule.USERS -> AdminUsersModule(state, access, viewModel)
                            AdminModule.TASKS -> AdminTasksModule(state, access, viewModel)
                            AdminModule.SURVEYS -> AdminSurveysModule(state, access, viewModel)
                            AdminModule.REWARDS -> AdminRewardsModule(state, access, viewModel)
                            AdminModule.WALLET -> AdminWalletModule(state, access, viewModel)
                            AdminModule.CAMPAIGNS -> AdminCampaignsModule(state, access, viewModel)
                            AdminModule.SUPPORT -> AdminSupportModule(state, access, viewModel)
                            AdminModule.FRAUD -> AdminFraudModule(state, access, viewModel)
                            AdminModule.ANALYTICS -> AdminAnalyticsModule(state, viewModel)
                            AdminModule.STAFF -> AdminStaffModule(state, access, viewModel)
                            AdminModule.SETTINGS -> AdminPlatformSettingsModule(state, viewModel)
                            AdminModule.AUDIT -> AdminAuditLogsModule(state, viewModel)
                        }
                    }
                }
            }
        }
    }

    if (showSignOutConfirm && onSignOut != null) {
        ConfirmActionDialog(
            title = "Sign out of Admin Console?",
            body = "Your staff session and locally cached records will be cleared from this device.",
            confirmLabel = "Sign out",
            destructive = true,
            onConfirm = {
                showSignOutConfirm = false
                onSignOut()
            },
            onDismiss = { showSignOutConfirm = false },
        )
    }
}

private fun AdminModule.icon(): ImageVector = when (this) {
    AdminModule.OVERVIEW -> Icons.Outlined.Dashboard
    AdminModule.USERS -> Icons.Outlined.Group
    AdminModule.TASKS -> Icons.AutoMirrored.Outlined.Assignment
    AdminModule.SURVEYS -> Icons.Outlined.Poll
    AdminModule.REWARDS -> Icons.Outlined.CardGiftcard
    AdminModule.WALLET -> Icons.Outlined.AccountBalanceWallet
    AdminModule.CAMPAIGNS -> Icons.Outlined.Campaign
    AdminModule.SUPPORT -> Icons.Outlined.SupportAgent
    AdminModule.FRAUD -> Icons.Outlined.ReportProblem
    AdminModule.ANALYTICS -> Icons.Outlined.Analytics
    AdminModule.STAFF -> Icons.Outlined.AdminPanelSettings
    AdminModule.SETTINGS -> Icons.Outlined.Settings
    AdminModule.AUDIT -> Icons.Outlined.History
}

@Composable
internal fun AdminSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
        }
    }
}

@Composable
internal fun AdminSimulatedNotice() {
    PrototypeBanner(text = "Live Supabase Admin Console · External payouts locked off pending payment provider activation.")
}
