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
import com.example.data.push.PushNotificationManager
import com.example.data.remote.AdminRepository
import com.example.data.remote.AuthRepository
import com.example.data.remote.SupabaseAdminRepository
import com.example.data.remote.SupabaseAmberlyRemoteDataSource
import com.example.data.remote.SupabaseAuthRepository
import com.example.data.remote.SupabaseClientProvider
import com.example.data.remote.SupabaseDeepLinks
import com.example.data.remote.SupabaseStorageRepository
import com.example.data.remote.SyncingAmberlyRepository
import com.example.domain.AccessContext
import com.example.domain.AuthSessionState
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.navigation.AdaptiveAppShell
import com.example.ui.navigation.AppRoutes
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AmberlySplashScreen
import com.example.ui.screens.BackendUnavailableScreen
import com.example.ui.screens.ForgotPasswordScreen
import com.example.ui.screens.HelpSupportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.MyActivityScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.screens.ResetPasswordScreen
import com.example.ui.screens.RewardsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SurveyScreen
import com.example.ui.screens.TaskDetailScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.screens.WalletScreen
import com.example.ui.screens.WithdrawScreen
import com.example.ui.state.RewardsViewModel
import com.example.ui.theme.AmberlyTheme
import io.github.jan.supabase.auth.handleDeeplinks
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var authRepositoryRef: SupabaseAuthRepository? = null
    private val pendingNotificationRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val supabaseClient = SupabaseClientProvider.getOrNull()
        val authRepository = SupabaseAuthRepository(supabaseClient)
        authRepositoryRef = authRepository
        pendingNotificationRoute.value = intent?.getStringExtra(PushNotificationManager.EXTRA_NOTIFICATION_ROUTE)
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
            val storageRepository = remember(supabaseClient) {
                SupabaseStorageRepository(
                    client = supabaseClient,
                    remoteDataSource = supabaseClient?.let { SupabaseAmberlyRemoteDataSource(it) },
                )
            }
            AmberlyApp(
                repository = repository,
                authRepository = authRepository,
                adminRepository = adminRepository,
                storageRepository = storageRepository,
                initialNotificationRoute = pendingNotificationRoute.value,
                onNotificationRouteHandled = { pendingNotificationRoute.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val notificationRoute = intent.getStringExtra(PushNotificationManager.EXTRA_NOTIFICATION_ROUTE)
        if (!notificationRoute.isNullOrBlank()) {
            pendingNotificationRoute.value = notificationRoute
        }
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
    storageRepository: SupabaseStorageRepository? = null,
    initialNotificationRoute: String? = null,
    onNotificationRouteHandled: () -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val effectiveAuthRepository = authRepository ?: remember {
        SupabaseAuthRepository(client = null)
    }
    val authState by effectiveAuthRepository.authState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var preferAdminOnNextAuth by remember { mutableStateOf(false) }
    var recoveryLinkExpired by remember { mutableStateOf(false) }
    var pushStatusDetail by remember { mutableStateOf<String?>(null) }

    val syncingRepo = repository as? SyncingAmberlyRepository
    val isCloudMode = syncingRepo?.isCloudConfigured == true ||
        authState !is AuthSessionState.UnconfiguredOffline

    // Bind authenticated profile, sync from Supabase, sync FCM token, and manage Realtime updates.
    LaunchedEffect(authState) {
        viewModel.bindAuthenticatedUser(authState.currentAccess)
        when (authState) {
            is AuthSessionState.Authenticated -> {
                recoveryLinkExpired = false
                if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                    syncingRepo.syncFromServer().onFailure { err ->
                        viewModel.showMessage("Cloud sync failed: ${err.message ?: "Check your connection and retry."}")
                    }
                    val pushStatus = PushNotificationManager.syncDeviceTokenIfPossible(context, syncingRepo)
                    pushStatusDetail = pushStatus.statusDetail
                    try {
                        syncingRepo.observeUserRealtimeUpdates().collect { _ ->
                            syncingRepo.syncFromServer()
                        }
                    } finally {
                        syncingRepo.stopRealtimeUpdates()
                    }
                }
            }
            is AuthSessionState.SignedOut -> {
                preferAdminOnNextAuth = false
                pushStatusDetail = null
                syncingRepo?.stopRealtimeUpdates()
            }
            is AuthSessionState.Error -> {
                val msg = (authState as AuthSessionState.Error).message
                if (msg.contains("expired", ignoreCase = true) || msg.contains("recovery", ignoreCase = true)) {
                    recoveryLinkExpired = true
                }
            }
            else -> Unit
        }
    }

    val handleSignOut: () -> Unit = {
        scope.launch {
            preferAdminOnNextAuth = false
            syncingRepo?.let { repo ->
                if (repo.isCloudConfigured) {
                    PushNotificationManager.deactivateTokenOnLogout(context, repo)
                }
                repo.stopRealtimeUpdates()
            }
            effectiveAuthRepository.signOut()
            viewModel.clearUserSessionState()
            viewModel.showMessage("Signed out")
        }
    }

    AmberlyTheme(darkTheme = state.settings.darkMode) {
        when (val session = authState) {
            is AuthSessionState.Loading -> {
                AmberlySplashScreen(statusMessage = "Restoring your session...")
            }

            is AuthSessionState.UnconfiguredOffline -> {
                BackendUnavailableScreen(
                    isConfigurationMissing = true,
                    errorMessage = null,
                    onRetry = {
                        scope.launch { effectiveAuthRepository.retryInitialization() }
                    },
                )
            }

            is AuthSessionState.Error -> {
                if (session.isNetworkError) {
                    BackendUnavailableScreen(
                        isConfigurationMissing = false,
                        errorMessage = session.message,
                        onRetry = {
                            scope.launch { effectiveAuthRepository.retryInitialization() }
                        },
                        onContinueToSignIn = { effectiveAuthRepository.clearError() },
                    )
                } else {
                    UnauthenticatedNavHost(
                        authRepository = effectiveAuthRepository,
                        initialLoginError = session.message,
                        recoveryLinkExpired = recoveryLinkExpired,
                        onClearRecoveryExpired = { recoveryLinkExpired = false },
                        onAuthenticated = { access ->
                            preferAdminOnNextAuth = access.canAccessAdmin
                        },
                    )
                }
            }

            is AuthSessionState.PasswordRecovery -> {
                ResetPasswordScreen(
                    email = session.email,
                    hasValidSession = true,
                    authRepository = effectiveAuthRepository,
                    onCompleted = { access ->
                        preferAdminOnNextAuth = access.canAccessAdmin
                        viewModel.showMessage("Password updated successfully.")
                    },
                    onRequestNewLink = {
                        scope.launch {
                            effectiveAuthRepository.signOut()
                            recoveryLinkExpired = false
                        }
                    },
                    onCancelToLogin = handleSignOut,
                )
            }

            is AuthSessionState.SignedOut -> {
                UnauthenticatedNavHost(
                    authRepository = effectiveAuthRepository,
                    initialLoginError = null,
                    recoveryLinkExpired = recoveryLinkExpired,
                    onClearRecoveryExpired = { recoveryLinkExpired = false },
                    onAuthenticated = { access ->
                        preferAdminOnNextAuth = access.canAccessAdmin
                    },
                )
            }

            is AuthSessionState.Authenticated -> {
                val navController = rememberNavController()
                val snackbarHostState = remember { SnackbarHostState() }
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route
                val startRoute = remember(session.access.userId) {
                    if (preferAdminOnNextAuth && session.access.canAccessAdmin) {
                        AppRoutes.ADMIN
                    } else {
                        AppRoutes.HOME
                    }
                }

                LaunchedEffect(initialNotificationRoute) {
                    if (!initialNotificationRoute.isNullOrBlank()) {
                        val allowed = setOf(
                            AppRoutes.HOME,
                            AppRoutes.TASKS,
                            AppRoutes.REWARDS,
                            AppRoutes.WALLET,
                            AppRoutes.NOTIFICATIONS,
                            AppRoutes.HELP_SUPPORT,
                            AppRoutes.WITHDRAW,
                        )
                        if (initialNotificationRoute in allowed) {
                            navController.navigate(initialNotificationRoute) {
                                launchSingleTop = true
                            }
                        }
                        onNotificationRouteHandled()
                    }
                }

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
                        startDestination = startRoute,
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
                                authState = session,
                                onOpenAuth = {},
                                onSignOut = handleSignOut,
                                onOpenAdmin = {
                                    if (session.canAccessAdmin) {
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
                                onReconcilePending = viewModel::reconcilePendingOperations,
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
                                authState = session,
                                onBack = { navController.popBackStack() },
                                onUpdateCurrency = viewModel::updateCurrency,
                                onUpdateLanguage = viewModel::updateLanguage,
                                onUpdateSettings = viewModel::updateSettings,
                                onShowMessage = viewModel::showMessage,
                                onOpenAuth = {},
                                onSignOut = handleSignOut,
                                onUpdateProfileName = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                                    { newName ->
                                        syncingRepo.updateProfileName(newName).onSuccess {
                                            effectiveAuthRepository.refreshAccessContext()
                                        }
                                    }
                                } else null,
                                onRequestAccountDeletion = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                                    { confirmPhrase, reason ->
                                        syncingRepo.executeAccountDeletion(confirmPhrase, reason)
                                    }
                                } else null,
                                onSyncPushToken = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                                    {
                                        scope.launch {
                                            val st = PushNotificationManager.syncDeviceTokenIfPossible(context, syncingRepo)
                                            pushStatusDetail = st.statusDetail
                                            viewModel.showMessage(st.statusDetail)
                                        }
                                    }
                                } else null,
                                pushStatusDetail = pushStatusDetail,
                            )
                        }

                        composable(AppRoutes.HELP_SUPPORT) {
                            HelpSupportScreen(
                                onBack = { navController.popBackStack() },
                                onShowMessage = viewModel::showMessage,
                                isCloudAuthenticated = true,
                                isCloudMode = isCloudMode,
                                onSubmitSupportTicket = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                                    { subject, body ->
                                        syncingRepo.submitSupportTicket(subject, body)
                                            .map { tid -> "Support ticket created (#${tid.take(8)})." }
                                    }
                                } else null,
                                myTickets = state.supportTickets,
                                onLoadTicketMessages = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                                    { ticketId -> syncingRepo.fetchMyTicketMessages(ticketId) }
                                } else null,
                                onReplySupportTicket = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                                    { ticketId, body -> syncingRepo.replySupportTicket(ticketId, body) }
                                } else null,
                                onLoadTicketAttachments = if (syncingRepo != null && syncingRepo.isCloudConfigured) {
                                    { ticketId -> syncingRepo.fetchSupportAttachments(ticketId) }
                                } else null,
                                onUploadTicketAttachment = if (storageRepository?.isConfigured == true) {
                                    { ticketId, fileName, mimeType, bytes ->
                                        storageRepository.uploadSupportAttachment(ticketId, fileName, mimeType, bytes)
                                    }
                                } else null,
                                onDeleteTicketAttachment = if (storageRepository?.isConfigured == true) {
                                    { att -> storageRepository.deleteSupportAttachment(att) }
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
                                authState = session,
                                viewModel = adminViewModel,
                                onBack = {
                                    if (!navController.popBackStack()) {
                                        preferAdminOnNextAuth = false
                                        navController.navigate(AppRoutes.HOME) {
                                            popUpTo(AppRoutes.ADMIN) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                onSignOut = handleSignOut,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnauthenticatedNavHost(
    authRepository: AuthRepository,
    initialLoginError: String?,
    recoveryLinkExpired: Boolean,
    onClearRecoveryExpired: () -> Unit,
    onAuthenticated: (AccessContext) -> Unit,
) {
    val authNavController = rememberNavController()

    LaunchedEffect(recoveryLinkExpired) {
        if (recoveryLinkExpired) {
            authNavController.navigate(AppRoutes.RESET_PASSWORD) {
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = authNavController,
        startDestination = AppRoutes.LOGIN,
        enterTransition = { fadeIn(animationSpec = tween(180)) },
        exitTransition = { fadeOut(animationSpec = tween(140)) },
    ) {
        composable(AppRoutes.LOGIN) {
            LoginScreen(
                authRepository = authRepository,
                initialError = initialLoginError,
                onNavigateToRegister = {
                    authRepository.clearError()
                    authNavController.navigate(AppRoutes.REGISTER)
                },
                onNavigateToForgotPassword = {
                    authRepository.clearError()
                    authNavController.navigate(AppRoutes.FORGOT_PASSWORD)
                },
                onAuthenticated = onAuthenticated,
            )
        }

        composable(AppRoutes.REGISTER) {
            RegisterScreen(
                authRepository = authRepository,
                onBackToLogin = { authNavController.popBackStack() },
                onAuthenticated = {},
            )
        }

        composable(AppRoutes.FORGOT_PASSWORD) {
            ForgotPasswordScreen(
                authRepository = authRepository,
                onBackToLogin = { authNavController.popBackStack() },
            )
        }

        composable(AppRoutes.RESET_PASSWORD) {
            ResetPasswordScreen(
                email = "",
                hasValidSession = false,
                authRepository = authRepository,
                onCompleted = { _ -> },
                onRequestNewLink = {
                    onClearRecoveryExpired()
                    authRepository.clearError()
                    authNavController.navigate(AppRoutes.FORGOT_PASSWORD) {
                        popUpTo(AppRoutes.LOGIN)
                        launchSingleTop = true
                    }
                },
                onCancelToLogin = {
                    onClearRecoveryExpired()
                    authRepository.clearError()
                    authNavController.popBackStack(AppRoutes.LOGIN, inclusive = false)
                },
            )
        }
    }
}
