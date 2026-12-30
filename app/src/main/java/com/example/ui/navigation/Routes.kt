package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.ui.graphics.vector.ImageVector

object AppRoutes {
    const val SPLASH = "splash"
    const val BACKEND_ERROR = "backend_error"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val FORGOT_PASSWORD = "forgot_password"
    const val RESET_PASSWORD = "reset_password"

    const val HOME = "home"
    const val TASKS = "tasks"
    const val REWARDS = "rewards"
    const val WALLET = "wallet"
    const val PROFILE = "profile"

    const val TASK_DETAIL = "task_detail/{taskId}"
    const val SURVEY = "survey/{taskId}"
    const val WITHDRAW = "withdraw"
    const val NOTIFICATIONS = "notifications"
    const val SETTINGS = "settings"
    const val HELP_SUPPORT = "help_support"
    const val MY_ACTIVITY = "my_activity"
    const val ABOUT = "about"
    const val ADMIN = "admin"

    fun taskDetail(taskId: String) = "task_detail/$taskId"
    fun survey(taskId: String) = "survey/$taskId"
}

data class TopLevelTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

val PrimaryTabs = listOf(
    TopLevelTab(
        route = AppRoutes.HOME,
        label = "Home",
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home",
    ),
    TopLevelTab(
        route = AppRoutes.TASKS,
        label = "Tasks",
        selectedIcon = Icons.Filled.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        testTag = "nav_tasks",
    ),
    TopLevelTab(
        route = AppRoutes.REWARDS,
        label = "Rewards",
        selectedIcon = Icons.Filled.CardGiftcard,
        unselectedIcon = Icons.Outlined.CardGiftcard,
        testTag = "nav_rewards",
    ),
    TopLevelTab(
        route = AppRoutes.WALLET,
        label = "Wallet",
        selectedIcon = Icons.Filled.AccountBalanceWallet,
        unselectedIcon = Icons.Outlined.AccountBalanceWallet,
        testTag = "nav_wallet",
    ),
    TopLevelTab(
        route = AppRoutes.PROFILE,
        label = "Profile",
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_profile",
    ),
)

val PrimaryTabRoutes: Set<String> = PrimaryTabs.map { it.route }.toSet()
