package com.example.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.ui.components.AmberlyBrandHeader
import com.example.ui.components.AmberlyLogo
import com.example.ui.components.NotificationBellButton
import com.example.ui.components.UserMonogramAvatar
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

/**
 * Adaptive navigation shell supporting:
 * - Compact (< 600.dp): fixed bottom NavigationBar with 5 primary tabs
 * - Medium (600..839.dp): NavigationRail for foldables / portrait tablets
 * - Expanded (>= 840.dp): collapsible left sidebar + top desktop header
 */
@Composable
fun AdaptiveAppShell(
    currentRoute: String?,
    availableBalanceCents: Long,
    currency: AppCurrency,
    userInitials: String,
    unreadNotifications: Int,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (String) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
    content: @Composable (isWideLayout: Boolean) -> Unit,
) {
    val showTopLevelNav = currentRoute in PrimaryTabRoutes
    var sidebarCollapsed by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val isExpanded = maxWidth >= 840.dp
        val isMedium = maxWidth in 600.dp..839.dp

        when {
            isExpanded && showTopLevelNav -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    CollapsibleDesktopSidebar(
                        currentRoute = currentRoute,
                        collapsed = sidebarCollapsed,
                        onToggleCollapse = { sidebarCollapsed = !sidebarCollapsed },
                        onSelectTab = onSelectTab,
                    )
                    VerticalDivider(color = AmberlyThemeDefaults.colors.border, thickness = 1.dp)
                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.background,
                        snackbarHost = { AmberlySnackbarHost(snackbarHostState) },
                        topBar = {
                            DesktopTopHeader(
                                availableBalanceCents = availableBalanceCents,
                                currency = currency,
                                userInitials = userInitials,
                                unreadNotifications = unreadNotifications,
                                onOpenNotifications = onOpenNotifications,
                                onOpenProfile = onOpenProfile,
                            )
                        },
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 1040.dp),
                            ) {
                                content(true)
                            }
                        }
                    }
                }
            }

            isMedium && showTopLevelNav -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    AmberlyNavigationRail(
                        currentRoute = currentRoute,
                        onSelectTab = onSelectTab,
                    )
                    VerticalDivider(color = AmberlyThemeDefaults.colors.border, thickness = 1.dp)
                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.background,
                        snackbarHost = { AmberlySnackbarHost(snackbarHostState) },
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 760.dp),
                            ) {
                                content(true)
                            }
                        }
                    }
                }
            }

            else -> {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.statusBars,
                    snackbarHost = { AmberlySnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (showTopLevelNav) {
                            AmberlyBottomBar(
                                currentRoute = currentRoute,
                                onSelectTab = onSelectTab,
                            )
                        }
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .then(
                                if (!showTopLevelNav) {
                                    Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = if (isExpanded) 860.dp else 640.dp),
                        ) {
                            content(isExpanded || isMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AmberlySnackbarHost(snackbarHostState: SnackbarHostState) {
    SnackbarHost(hostState = snackbarHostState) { data ->
        Snackbar(
            snackbarData = data,
            containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun AmberlyBottomBar(
    currentRoute: String?,
    onSelectTab: (String) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    Column {
        HorizontalDivider(color = ext.border, thickness = 1.dp)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars,
        ) {
            PrimaryTabs.forEach { tab ->
                val selected = currentRoute == tab.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab.route) },
                    modifier = Modifier.testTag(tab.testTag),
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    },
                    alwaysShowLabel = true,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.secondary,
                        indicatorColor = ext.accentSoft,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

@Composable
private fun AmberlyNavigationRail(
    currentRoute: String?,
    onSelectTab: (String) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        header = {
            Box(modifier = Modifier.padding(top = 12.dp, bottom = 16.dp)) {
                AmberlyLogo(size = 32.dp)
            }
        },
    ) {
        PrimaryTabs.forEach { tab ->
            val selected = currentRoute == tab.route
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab.route) },
                modifier = Modifier.testTag(tab.testTag),
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        modifier = Modifier.size(22.dp),
                    )
                },
                label = {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.secondary,
                    indicatorColor = ext.accentSoft,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun CollapsibleDesktopSidebar(
    currentRoute: String?,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    onSelectTab: (String) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val targetWidth by animateDpAsState(
        targetValue = if (collapsed) 78.dp else 232.dp,
        animationSpec = tween(220),
        label = "sidebar_width",
    )
    Column(
        modifier = Modifier
            .width(targetWidth)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.SpaceBetween,
        ) {
            if (collapsed) {
                AmberlyLogo(size = 32.dp)
            } else {
                AmberlyBrandHeader(showTagline = true)
            }
        }
        Spacer(Modifier.height(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PrimaryTabs.forEach { tab ->
                val selected = currentRoute == tab.route
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) ext.accentSoft else MaterialTheme.colorScheme.surface)
                        .clickable { onSelectTab(tab.route) }
                        .padding(horizontal = 12.dp)
                        .testTag(tab.testTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start,
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                    AnimatedVisibility(visible = !collapsed) {
                        Row {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (selected) ext.onAccentSoft else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        HorizontalDivider(color = ext.border, thickness = 1.dp)
        Spacer(Modifier.height(8.dp))
        IconButton(
            onClick = onToggleCollapse,
            modifier = Modifier.align(if (collapsed) Alignment.CenterHorizontally else Alignment.End),
        ) {
            Icon(
                imageVector = if (collapsed) Icons.Outlined.ChevronRight else Icons.Outlined.ChevronLeft,
                contentDescription = if (collapsed) "Expand sidebar" else "Collapse sidebar",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DesktopTopHeader(
    availableBalanceCents: Long,
    currency: AppCurrency,
    userInitials: String,
    unreadNotifications: Int,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Cash",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = CurrencyFormatter.formatCents(availableBalanceCents, currency),
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            NotificationBellButton(unreadCount = unreadNotifications, onClick = onOpenNotifications)
            Spacer(Modifier.width(4.dp))
            UserMonogramAvatar(initials = userInitials, onClick = onOpenProfile)
        }
        HorizontalDivider(color = ext.border, thickness = 1.dp)
    }
}
