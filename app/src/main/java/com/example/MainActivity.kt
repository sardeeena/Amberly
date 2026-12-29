package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.local.AmberlyDatabase
import com.example.data.local.AmberlyRepository
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import com.example.ui.navigation.AdaptiveAppShell
import com.example.ui.navigation.AppRoutes
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.HelpSupportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MyActivityScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RewardsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SurveyScreen
import com.example.ui.screens.TaskDetailScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.screens.WalletScreen
import com.example.ui.screens.WithdrawScreen
import com.example.ui.state.RewardsViewModel
import com.example.ui.theme.AmberlyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current.applicationContext
            val repository = remember(context) {
                LocalAmberlyRepository(
                    database = AmberlyDatabase.getInstance(context),
                    settingsStore = DataStoreSettingsRepository(context),
                )
            }
            AmberlyApp(repository = repository)
        }
    }
}

@Composable
fun AmberlyApp(
    repository: AmberlyRepository,
    viewModel: RewardsViewModel = viewModel(factory = RewardsViewModel.Factory(repository)),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val navigateToTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    AmberlyTheme(darkTheme = state.settings.darkMode) {
        AdaptiveAppShell(
            currentRoute = currentRoute,
            availableBalanceCents = state.ledger.availableCashCents,
            currency = state.settings.currency,
            userInitials = state.user.initials,
            unreadNotifications = state.unreadNotificationCount,
            snackbarHostState = snackbarHostState,
            onSelectTab = navigateToTopLevel,
            onOpenNotifications = { navController.navigate(AppRoutes.NOTIFICATIONS) },
            onOpenProfile = { navigateToTopLevel(AppRoutes.PROFILE) },
        ) { isWideLayout ->
            NavHost(
                navController = navController,
                startDestination = AppRoutes.HOME,
                enterTransition = { fadeIn(animationSpec = tween(180)) },
                exitTransition = { fadeOut(animationSpec = tween(140)) },
                popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                popExitTransition = { fadeOut(animationSpec = tween(140)) },
            ) {
                composable(AppRoutes.HOME) {
                    HomeScreen(
                        state = state,
                        isWideLayout = isWideLayout,
                        onOpenNotifications = { navController.navigate(AppRoutes.NOTIFICATIONS) },
                        onOpenProfile = { navigateToTopLevel(AppRoutes.PROFILE) },
                        onOpenWithdraw = { navController.navigate(AppRoutes.WITHDRAW) },
                        onQuickCategoryClick = { category ->
                            viewModel.selectTaskCategory(category)
                            navigateToTopLevel(AppRoutes.TASKS)
                        },
                        onOpenTask = { taskId -> navController.navigate(AppRoutes.taskDetail(taskId)) },
                        onOpenWallet = { navigateToTopLevel(AppRoutes.WALLET) },
                        onSeeAllTasks = { navigateToTopLevel(AppRoutes.TASKS) },
                    )
                }

                composable(AppRoutes.TASKS) {
                    TasksScreen(
                        state = state,
                        isWideLayout = isWideLayout,
                        onSearchChange = viewModel::updateTaskSearch,
                        onSelectCategory = viewModel::selectTaskCategory,
                        onSelectDifficulty = viewModel::selectTaskDifficulty,
                        onSelectSort = viewModel::selectTaskSort,
                        onClearFilters = viewModel::clearTaskFilters,
                        onOpenTask = { taskId -> navController.navigate(AppRoutes.taskDetail(taskId)) },
                    )
                }

                composable(AppRoutes.REWARDS) {
                    RewardsScreen(
                        state = state,
                        isWideLayout = isWideLayout,
                        onSelectCategory = viewModel::selectRewardCategory,
                        onRedeemReward = viewModel::redeemReward,
                    )
                }

                composable(AppRoutes.WALLET) {
                    WalletScreen(
                        state = state,
                        onSelectTransactionType = viewModel::selectTransactionType,
                        onOpenWithdraw = { navController.navigate(AppRoutes.WITHDRAW) },
                    )
                }

                composable(AppRoutes.PROFILE) {
                    ProfileScreen(
                        state = state,
                        onOpenMyActivity = { navController.navigate(AppRoutes.MY_ACTIVITY) },
                        onOpenPaymentHistory = { navigateToTopLevel(AppRoutes.WALLET) },
                        onOpenRewardsStore = { navigateToTopLevel(AppRoutes.REWARDS) },
                        onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) },
                        onOpenHelpSupport = { navController.navigate(AppRoutes.HELP_SUPPORT) },
                        onOpenAbout = { navController.navigate(AppRoutes.ABOUT) },
                    )
                }

                composable(
                    route = AppRoutes.TASK_DETAIL,
                    arguments = listOf(navArgument("taskId") { type = NavType.StringType }),
                ) { entry ->
                    val taskId = entry.arguments?.getString("taskId").orEmpty()
                    TaskDetailScreen(
                        task = state.tasks.firstOrNull { it.id == taskId },
                        currency = state.settings.currency,
                        onBack = { navController.popBackStack() },
                        onStartSurvey = { id ->
                            viewModel.startTask(id)
                            navController.navigate(AppRoutes.survey(id))
                        },
                        onStartTask = { id ->
                            viewModel.startTask(id)
                            viewModel.showMessage("Task started — submit demo completion when ready")
                        },
                        onCompleteTask = viewModel::completeTask,
                    )
                }

                composable(
                    route = AppRoutes.SURVEY,
                    arguments = listOf(navArgument("taskId") { type = NavType.StringType }),
                ) { entry ->
                    val taskId = entry.arguments?.getString("taskId").orEmpty()
                    SurveyScreen(
                        task = state.tasks.firstOrNull { it.id == taskId },
                        currency = state.settings.currency,
                        savedDraft = state.surveyDrafts[taskId],
                        onSaveDraft = viewModel::saveSurveyDraft,
                        onClearDraft = viewModel::clearSurveyDraft,
                        onBack = { navController.popBackStack() },
                        onCompleteSurvey = viewModel::completeTask,
                        onGoToWallet = {
                            navController.popBackStack(AppRoutes.HOME, inclusive = false)
                            navigateToTopLevel(AppRoutes.WALLET)
                        },
                    )
                }

                composable(AppRoutes.WITHDRAW) {
                    WithdrawScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onSelectMethod = viewModel::selectPaymentMethod,
                        onAmountChange = viewModel::updateWithdrawalAmount,
                        onSelectQuickAmountCents = viewModel::setQuickWithdrawalAmountCents,
                        onReviewWithdrawal = viewModel::requestWithdrawalReview,
                        onConfirmWithdrawal = viewModel::confirmWithdrawal,
                        onRetry = viewModel::retryWithdrawal,
                        onResetState = viewModel::resetWithdrawalState,
                    )
                }

                composable(AppRoutes.NOTIFICATIONS) {
                    NotificationsScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onSelectCategory = viewModel::selectNotificationCategory,
                        onMarkRead = viewModel::markNotificationRead,
                        onMarkAllRead = viewModel::markAllNotificationsRead,
                    )
                }

                composable(AppRoutes.SETTINGS) {
                    SettingsScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onUpdateCurrency = viewModel::updateCurrency,
                        onUpdateLanguage = viewModel::updateLanguage,
                        onUpdateSettings = viewModel::updateSettings,
                        onShowMessage = viewModel::showMessage,
                    )
                }

                composable(AppRoutes.HELP_SUPPORT) {
                    HelpSupportScreen(
                        onBack = { navController.popBackStack() },
                        onShowMessage = viewModel::showMessage,
                    )
                }

                composable(AppRoutes.MY_ACTIVITY) {
                    MyActivityScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(AppRoutes.ABOUT) {
                    AboutScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}
