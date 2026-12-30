package com.example

import android.content.Intent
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.example.data.NotificationCategory
import com.example.data.local.AmberlyDatabase
import com.example.data.local.AmberlyRepository
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import com.example.data.remote.AdminRepository
import com.example.data.remote.AuthRepository
import com.example.data.remote.SupabaseAdminRepository
import com.example.data.remote.SupabaseAuthRepository
import com.example.data.remote.SupabaseClientProvider
import com.example.data.remote.SupabaseDeepLinks
import com.example.data.remote.SyncingAmberlyRepository
import com.example.domain.AuthSessionState
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.navigation.AdaptiveAppShell
import com.example.ui.navigation.AppRoutes
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.HelpSupportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MyActivityScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.PasswordRecoveryDialog
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RewardsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SupabaseAuthDialog
import com.example.ui.screens.SurveyScreen
import com.example.ui.screens.TaskDetailScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.screens.WalletScreen
import com.example.ui.screens.WithdrawScreen
import com.example.ui.state.RewardsViewModel
import com.example.ui.theme.AmberlyTheme
import io.github.jan.supabase.auth.handleDeeplinks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var authRepositoryRef: SupabaseAuthRepository? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val supabaseClient = SupabaseClientProvider.getOrNull()
        val authRepository = SupabaseAuthRepository(supabaseClient)
        authRepositoryRef = authRepository
        handleIncomingAuthIntent(intent, supabaseClient, authRepository)

        setContent {
            val context = LocalContext.current.applicationContext
            val database = remember(context) { AmberlyDatabase.getInstance(context) }
            val adminRepository = remember(supabaseClient) { SupabaseAdminRepository(supabaseClient) }
            val repository = remember(context, supabaseClient, database) {
                SyncingAmberlyRepository(
                    local = LocalAmberlyRepository(
                        database = database,
                        settingsStore = DataStoreSettingsRepository(context),
                    ),
                    client = supabaseClient,
                    database = database,
                )
            }
            AmberlyApp(
                repository = repository,
                authRepository = authRepository,
                adminRepository = adminRepository,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val supabaseClient = SupabaseClientProvider.getOrNull()
        authRepositoryRef?.let { handleIncomingAuthIntent(intent, supabaseClient, it) }
    }

    private fun handleIncomingAuthIntent(
        intent: Intent?,
        supabaseClient: io.github.jan.supabase.SupabaseClient?,
        authRepository: SupabaseAuthRepository,
    ) {
        val data = intent?.data ?: return
        val kind = SupabaseDeepLinks.classify(data.scheme, data.host, data.path)
        if (kind == SupabaseDeepLinks.LinkKind.UNRECOGNIZED) return
        if (supabaseClient != null) {
            runCatching { supabaseClient.handleDeeplinks(intent) }
                .onSuccess { authRepository.onDeepLinkReceived(kind) }
                .onFailure { err -> authRepository.onDeepLinkFailed(err) }
        }
    }
}

@Composable
fun AmberlyApp(
    repository: AmberlyRepository,
    viewModel: RewardsViewModel = viewModel(factory = RewardsViewModel.Factory(repository)),
    authRepository: AuthRepository? = null,
    adminRepository: AdminRepository? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val authState by (authRepository?.authState ?: remember { MutableStateFlow<AuthSessionState>(AuthSessionState.UnconfiguredOffline) })
        .collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val scope = rememberCoroutineScope()
    var showAuthDialog by remember { mutableStateOf(false) }

    val syncingRepo = repository as? SyncingAmberlyRepository
    val isCloudMode = syncingRepo?.isCloudConfigured == true ||
        authState !is AuthSessionState.UnconfiguredOffline

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Bind authenticated profile, sync from Supabase, and manage lifecycle-scoped Realtime updates.
    LaunchedEffect(authState) {
        viewModel.bindAuthenticatedUser(authState.currentAccess)
        if (authState is AuthSessionState.Authenticated && syncingRepo != null && syncingRepo.isCloudConfigured) {
            syncingRepo.syncFromServer().onFailure { err ->
                viewModel.showMessage("Cloud sync failed: ${err.message ?: "Check your connection and retry."}")
            }
            // Collect Realtime updates for wallet, notifications, withdrawals, and support replies.
            try {
                syncingRepo.observeUserRealtimeUpdates().collect { _ ->
                    syncingRepo.syncFromServer()
                }
            } finally {
                syncingRepo.stopRealtimeUpdates()
            }
        } else if (authState is AuthSessionState.SignedOut && syncingRepo != null && syncingRepo.isCloudConfigured) {
            syncingRepo.stopRealtimeUpdates()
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

    val handleSignOut: () -> Unit = {
        scope.launch {
            syncingRepo?.stopRealtimeUpdates()
            authRepository?.signOut()
            if (isCloudMode) {
                viewModel.clearUserSessionState()
            }
            viewModel.showMessage("Signed out")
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
                        authState = authState,
                        onOpenAuth = { showAuthDialog = true },
                        onSignOut = handleSignOut,
                        onOpenAdmin = {
                            if (authState.canAccessAdmin) {
                                navController.navigate(AppRoutes.ADMIN)
                            }
                        },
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
                        isCloudMode = isCloudMode,
                        onBack = { navController.popBackStack() },
                        onStartSurvey = { id ->
                            viewModel.startTask(id)
                            navController.navigate(AppRoutes.survey(id))
                        },
                        onStartTask = { id ->
                            viewModel.startTask(id)
                            viewModel.showMessage("Task started — submit completion when ready")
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
                        isCloudMode = isCloudMode,
                        onSaveDraft = viewModel::saveSurveyDraft,
                        onClearDraft = viewModel::clearSurveyDraft,
                        onBack = { navController.popBackStack() },
                        onCompleteSurvey = viewModel::completeTaskAndAwait,
                        onSubmitSurveyAnswers = viewModel::submitSurveyAndAwait,
                        onGoToWallet = {
                            navController.popBackStack(AppRoutes.HOME, inclusive = false)
                            navigateToTopLevel(AppRoutes.WALLET)
                        },
                    )
                }

                composable(AppRoutes.WITHDRAW) {
                    WithdrawScreen(
                        state = state,
                        isCloudMode = isCloudMode,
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
                        onOpenNotificationCategory = { category ->
                            when (category) {
                                NotificationCategory.WITHDRAWALS -> navigateToTopLevel(AppRoutes.WALLET)
                                NotificationCategory.TASKS, NotificationCategory.OFFERS -> navigateToTopLevel(AppRoutes.TASKS)
                                NotificationCategory.REWARDS -> navigateToTopLevel(AppRoutes.REWARDS)
                                NotificationCategory.ACCOUNT, NotificationCategory.ACHIEVEMENTS -> navigateToTopLevel(AppRoutes.PROFILE)
                                NotificationCategory.ALL -> Unit
                            }
                        },
                    )
                }

                composable(AppRoutes.SETTINGS) {
                    SettingsScreen(
                        state = state,
                        authState = authState,
                        onBack = { navController.popBackStack() },
                        onUpdateCurrency = viewModel::updateCurrency,
                        onUpdateLanguage = viewModel::updateLanguage,
                        onUpdateSettings = viewModel::updateSettings,
                        onShowMessage = viewModel::showMessage,
                        onOpenAuth = { showAuthDialog = true },
                        onSignOut = handleSignOut,
                        onUpdateProfileName = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                            { newName ->
                                syncingRepo.updateProfileName(newName).onSuccess {
                                    authRepository?.refreshAccessContext()
                                }
                            }
                        } else null,
                        onRequestAccountDeletion = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                            { reason ->
                                syncingRepo.requestAccountDeletion(reason)
                            }
                        } else null,
                    )
                }

                composable(AppRoutes.HELP_SUPPORT) {
                    val isAuthed = authState is AuthSessionState.Authenticated
                    HelpSupportScreen(
                        onBack = { navController.popBackStack() },
                        onShowMessage = viewModel::showMessage,
                        isCloudAuthenticated = isAuthed,
                        isCloudMode = isCloudMode,
                        onSubmitSupportTicket = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                            { subject, body -> syncingRepo.submitSupportTicket(subject, body) }
                        } else null,
                        myTickets = state.supportTickets,
                        onLoadTicketMessages = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                            { ticketId -> syncingRepo.fetchMyTicketMessages(ticketId) }
                        } else null,
                        onReplySupportTicket = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                            { ticketId, body -> syncingRepo.replySupportTicket(ticketId, body) }
                        } else null,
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
                        isCloudMode = isCloudMode,
                    )
                }

                composable(AppRoutes.ADMIN) {
                    val safeAdminRepo = remember(adminRepository) { adminRepository ?: SupabaseAdminRepository(null) }
                    val adminViewModel: AdminViewModel = viewModel(factory = AdminViewModel.Factory(safeAdminRepo))
                    AdminDashboardScreen(
                        authState = authState,
                        viewModel = adminViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }

        if (showAuthDialog && authRepository != null) {
            SupabaseAuthDialog(
                authRepository = authRepository,
                onDismiss = { showAuthDialog = false },
                onSuccessMessage = viewModel::showMessage,
            )
        }

        val recovery = authState
        if (recovery is AuthSessionState.PasswordRecovery && authRepository != null) {
            PasswordRecoveryDialog(
                email = recovery.email,
                authRepository = authRepository,
                onCompleted = { msg -> viewModel.showMessage(msg) },
                onCancel = handleSignOut,
            )
        }
    }
}
