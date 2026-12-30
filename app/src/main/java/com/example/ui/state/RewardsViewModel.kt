package com.example.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppCatalogDefaults
import com.example.data.AppCurrency
import com.example.data.AppNotification
import com.example.data.AppSettings
import com.example.data.NotificationCategory
import com.example.data.PaymentMethod
import com.example.data.RewardCategory
import com.example.data.RewardItem
import com.example.data.RewardMilestone
import com.example.data.RewardRedemptionRecord
import com.example.data.RewardTask
import com.example.data.TaskCategory
import com.example.data.TaskDifficulty
import com.example.data.TaskSortOption
import com.example.data.TransactionType
import com.example.data.UserProfile
import com.example.data.WalletTransaction
import com.example.data.WithdrawalState
import com.example.data.local.AmberlyRepository
import com.example.data.local.PendingOperationEntity
import com.example.data.local.PersistedSurveyDraft
import com.example.data.remote.AccountDeletionRequestDto
import com.example.data.remote.CloudSyncStatus
import com.example.data.remote.PlatformSettingsDto
import com.example.data.remote.SupportTicketDto
import com.example.data.remote.SyncingAmberlyRepository
import com.example.domain.AccessContext
import com.example.domain.ExactCurrencyFormatter
import com.example.domain.FinancialCalculator
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import com.example.domain.WalletLedgerSnapshot
import com.example.domain.WithdrawalValidationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class RewardsUiState(
    val user: UserProfile = AppCatalogDefaults.guestProfile,
    val ledger: WalletLedgerSnapshot = WalletLedgerSnapshot(),
    val tasks: List<RewardTask> = emptyList(),
    val rewards: List<RewardItem> = emptyList(),
    val milestones: List<RewardMilestone> = AppCatalogDefaults.milestones,
    val transactions: List<WalletTransaction> = emptyList(),
    val redemptions: List<RewardRedemptionRecord> = emptyList(),
    val paymentMethods: List<PaymentMethod> = emptyList(),
    val paymentMethodsError: String? = null,
    val pendingOperations: List<PendingOperationEntity> = emptyList(),
    val syncWarnings: List<String> = emptyList(),
    val latestDeletionRequest: AccountDeletionRequestDto? = null,
    val notifications: List<AppNotification> = emptyList(),
    val surveyDrafts: Map<String, PersistedSurveyDraft> = emptyMap(),
    val supportTickets: List<SupportTicketDto> = emptyList(),
    val platformSettings: PlatformSettingsDto = AppCatalogDefaults.defaultPlatformSettings,
    val accountStatus: String = "ACTIVE",
    val syncStatus: CloudSyncStatus = CloudSyncStatus.Idle,
    val isCloudMode: Boolean = false,
    val isAuthenticated: Boolean = false,
    val settings: AppSettings = AppSettings(),
    // Tasks screen filters
    val taskSearchQuery: String = "",
    val selectedTaskCategory: TaskCategory = TaskCategory.ALL,
    val selectedDifficulty: TaskDifficulty? = null,
    val selectedSort: TaskSortOption = TaskSortOption.RECOMMENDED,
    val isTasksLoading: Boolean = false,
    // Rewards screen filters
    val selectedRewardCategory: RewardCategory = RewardCategory.ALL,
    // Wallet filters
    val selectedTransactionType: TransactionType = TransactionType.ALL,
    // Notifications filters
    val selectedNotificationCategory: NotificationCategory = NotificationCategory.ALL,
    // Withdrawal flow
    val selectedPaymentMethodId: String = "",
    val withdrawalAmountInput: String = "15.00",
    val withdrawalState: WithdrawalState = WithdrawalState.Idle,
    val isWithdrawalInFlight: Boolean = false,
    // Transient feedback
    val snackbarMessage: String? = null,
    val isInitialized: Boolean = false,
) {
    val unreadNotificationCount: Int
        get() = notifications.count { it.isUnread }

    val redeemedRewardIds: Set<String>
        get() = redemptions.map { it.rewardId }.toSet()

    val nextMilestone: RewardMilestone
        get() = milestones.firstOrNull { ledger.availablePoints < it.targetPoints } ?: milestones.last()

    val selectedPaymentMethod: PaymentMethod?
        get() = paymentMethods.firstOrNull { it.id == selectedPaymentMethodId } ?: paymentMethods.firstOrNull()

    val hasPendingReconciliation: Boolean
        get() = pendingOperations.isNotEmpty()

    val isAccountRestricted: Boolean
        get() = accountStatus != "ACTIVE"

    val filteredTasks: List<RewardTask>
        get() {
            val query = taskSearchQuery.trim().lowercase()
            val base = tasks.filter { task ->
                val matchesCat = selectedTaskCategory == TaskCategory.ALL || task.category == selectedTaskCategory
                val matchesDiff = selectedDifficulty == null || task.difficulty == selectedDifficulty
                val matchesQuery = query.isEmpty() ||
                    task.title.lowercase().contains(query) ||
                    task.subtitle.lowercase().contains(query) ||
                    task.partnerName.lowercase().contains(query)
                matchesCat && matchesDiff && matchesQuery
            }
            return when (selectedSort) {
                TaskSortOption.RECOMMENDED -> base.sortedWith(
                    compareByDescending<RewardTask> { it.isFeatured }
                        .thenByDescending { it.isRecommended }
                        .thenBy { it.availability.isTerminalSuccess }
                        .thenBy { it.addedOrder }
                )
                TaskSortOption.HIGHEST_REWARD -> base.sortedWith(
                    compareByDescending<RewardTask> { it.rewardCashCents }
                        .thenByDescending { it.rewardPoints }
                )
                TaskSortOption.SHORTEST_TIME -> base.sortedBy { it.estimatedMinutes }
                TaskSortOption.NEWEST -> base.sortedByDescending { it.addedOrder }
            }
        }

    val filteredRewards: List<RewardItem>
        get() = rewards.filter { item ->
            when (selectedRewardCategory) {
                RewardCategory.ALL -> true
                RewardCategory.FEATURED -> item.isFeatured
                else -> item.category == selectedRewardCategory
            }
        }

    val filteredTransactions: List<WalletTransaction>
        get() = transactions.filter { tx ->
            selectedTransactionType == TransactionType.ALL || tx.type == selectedTransactionType
        }

    val filteredNotifications: List<AppNotification>
        get() = notifications.filter { n ->
            selectedNotificationCategory == NotificationCategory.ALL || n.category == selectedNotificationCategory
        }
}

private data class TransientUiState(
    val taskSearchQuery: String = "",
    val selectedTaskCategory: TaskCategory = TaskCategory.ALL,
    val selectedDifficulty: TaskDifficulty? = null,
    val selectedSort: TaskSortOption = TaskSortOption.RECOMMENDED,
    val selectedRewardCategory: RewardCategory = RewardCategory.ALL,
    val selectedTransactionType: TransactionType = TransactionType.ALL,
    val selectedNotificationCategory: NotificationCategory = NotificationCategory.ALL,
    val selectedPaymentMethodId: String = AppCatalogDefaults.paymentMethods.first().id,
    val withdrawalAmountInput: String = "15.00",
    val withdrawalState: WithdrawalState = WithdrawalState.Idle,
    val isWithdrawalInFlight: Boolean = false,
    val snackbarMessage: String? = null,
    val isInitialized: Boolean = false,
    val authenticatedAccess: AccessContext? = null,
)

class RewardsViewModel(
    private val repository: AmberlyRepository,
) : ViewModel() {

    private val syncingRepo: SyncingAmberlyRepository? = repository as? SyncingAmberlyRepository
    private val isCloudMode: Boolean = syncingRepo?.isCloudConfigured == true

    private val transient = MutableStateFlow(TransientUiState())

    private var activeWithdrawalKey: String? = null
    private val inFlightTaskIds = mutableSetOf<String>()
    private val inFlightRewardIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            if (isCloudMode) {
                syncingRepo?.refreshPublicCatalog()
            }
            transient.update { it.copy(isInitialized = true) }
        }
    }

    private val rewardsCatalogFlow =
        if (isCloudMode && syncingRepo != null) {
            syncingRepo.rewardsFlow
        } else {
            flowOf(emptyList())
        }

    private val cloudExtraFlow =
        if (isCloudMode && syncingRepo != null) {
            combine(
                syncingRepo.paymentMethodsFlow,
                syncingRepo.paymentMethodsErrorFlow,
                syncingRepo.pendingOperationsFlow,
                syncingRepo.syncWarningsFlow,
                syncingRepo.latestDeletionRequestFlow,
            ) { methods, methodsErr, pendingOps, warnings, deletionReq ->
                CloudExtras(methods, methodsErr, pendingOps, warnings, deletionReq)
            }
        } else {
            flowOf(CloudExtras(AppCatalogDefaults.paymentMethods, null, emptyList(), emptyList(), null))
        }

    private val cloudMetaFlow =
        if (isCloudMode && syncingRepo != null) {
            combine(
                syncingRepo.platformSettingsFlow,
                syncingRepo.accountStatusFlow,
                syncingRepo.supportTicketsFlow,
                syncingRepo.syncStatusFlow,
            ) { settings, status, tickets, syncStatus ->
                Quad(settings, status, tickets, syncStatus)
            }
        } else {
            flowOf(
                Quad(
                    AppCatalogDefaults.defaultPlatformSettings,
                    "ACTIVE",
                    emptyList<SupportTicketDto>(),
                    CloudSyncStatus.Idle,
                ),
            )
        }

    val uiState: StateFlow<RewardsUiState> = combine(
        combine(
            repository.walletFlow,
            repository.tasksFlow,
            repository.transactionsFlow,
            repository.redemptionsFlow,
        ) { wallet, tasks, transactions, redemptions ->
            Quad(wallet, tasks, transactions, redemptions)
        },
        combine(
            repository.surveyDraftsFlow,
            repository.notificationsFlow,
            repository.settingsFlow,
            transient,
        ) { drafts, notifications, settings, ui ->
            Quad(drafts, notifications, settings, ui)
        },
        rewardsCatalogFlow,
        cloudMetaFlow,
        cloudExtraFlow,
    ) { dbPart, uiPart, catalogRewards, cloudMeta, extras ->
        val (wallet, tasks, transactions, redemptions) = dbPart
        val (drafts, notifications, settings, ui) = uiPart
        val (platformSettings, accountStatus, supportTickets, syncStatus) = cloudMeta
        val access = ui.authenticatedAccess

        val baseUser = when {
            access != null -> {
                val resolvedName = access.fullName.ifBlank {
                    access.email.substringBefore("@").ifBlank { "Amberly Member" }
                }
                val initials = resolvedName
                    .trim()
                    .split(Regex("\\s+"))
                    .filter { it.isNotBlank() }
                    .take(2)
                    .map { it.first().uppercaseChar() }
                    .joinToString("")
                    .ifBlank { "AM" }
                AppCatalogDefaults.guestProfile.copy(
                    name = resolvedName,
                    email = access.email,
                    initials = initials,
                    membershipLevel = if (access.isStaff) access.primaryRoleLabel else "Member",
                    memberSince = "Verified",
                )
            }
            else -> AppCatalogDefaults.guestProfile
        }

        val dynamicPaymentMethods = extras.paymentMethods.filter { it.enabled }.map { pm ->
            pm.copy(
                minWithdrawalCents = maxOf(pm.minWithdrawalCents, platformSettings.minWithdrawalCents),
                maxWithdrawalCents = minOf(pm.maxWithdrawalCents, platformSettings.maxWithdrawalCents),
            )
        }
        val effectiveMethodId = dynamicPaymentMethods
            .firstOrNull { it.id == ui.selectedPaymentMethodId }?.id
            ?: dynamicPaymentMethods.firstOrNull()?.id.orEmpty()

        RewardsUiState(
            user = baseUser.copy(
                completedTasks = wallet.completedTasksCount,
                completedSurveys = wallet.completedSurveysCount,
                streakDays = wallet.streakDays,
            ),
            ledger = wallet.ledger,
            tasks = tasks,
            rewards = catalogRewards,
            milestones = AppCatalogDefaults.milestones,
            transactions = transactions,
            redemptions = redemptions,
            paymentMethods = dynamicPaymentMethods,
            paymentMethodsError = extras.paymentMethodsError,
            pendingOperations = extras.pendingOperations,
            syncWarnings = extras.syncWarnings,
            latestDeletionRequest = extras.latestDeletionRequest,
            notifications = notifications,
            surveyDrafts = drafts,
            supportTickets = supportTickets,
            platformSettings = platformSettings,
            accountStatus = accountStatus,
            syncStatus = syncStatus,
            isCloudMode = isCloudMode,
            isAuthenticated = access != null,
            settings = settings,
            taskSearchQuery = ui.taskSearchQuery,
            selectedTaskCategory = ui.selectedTaskCategory,
            selectedDifficulty = ui.selectedDifficulty,
            selectedSort = ui.selectedSort,
            isTasksLoading = isCloudMode && syncStatus is CloudSyncStatus.Syncing && tasks.isEmpty(),
            selectedRewardCategory = ui.selectedRewardCategory,
            selectedTransactionType = ui.selectedTransactionType,
            selectedNotificationCategory = ui.selectedNotificationCategory,
            selectedPaymentMethodId = effectiveMethodId,
            withdrawalAmountInput = ui.withdrawalAmountInput,
            withdrawalState = ui.withdrawalState,
            isWithdrawalInFlight = ui.isWithdrawalInFlight,
            snackbarMessage = ui.snackbarMessage,
            isInitialized = ui.isInitialized,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RewardsUiState(isCloudMode = isCloudMode),
    )

    fun refreshFromServer() {
        val repo = syncingRepo ?: return
        if (!isCloudMode) return
        viewModelScope.launch {
            if (transient.value.authenticatedAccess != null) {
                repo.syncFromServer().onFailure { err ->
                    showMessage("Sync failed: ${err.message ?: "Check connection and retry."}")
                }
            } else {
                repo.refreshPublicCatalog().onFailure { err ->
                    showMessage("Could not load catalog: ${err.message ?: "Check connection and retry."}")
                }
            }
        }
    }

    fun updateTaskSearch(query: String) {
        transient.update { it.copy(taskSearchQuery = query) }
    }

    fun selectTaskCategory(category: TaskCategory) {
        transient.update { it.copy(selectedTaskCategory = category) }
    }

    fun selectTaskDifficulty(difficulty: TaskDifficulty?) {
        transient.update { it.copy(selectedDifficulty = difficulty) }
    }

    fun selectTaskSort(sort: TaskSortOption) {
        transient.update { it.copy(selectedSort = sort) }
    }

    fun clearTaskFilters() {
        transient.update {
            it.copy(
                taskSearchQuery = "",
                selectedTaskCategory = TaskCategory.ALL,
                selectedDifficulty = null,
                selectedSort = TaskSortOption.RECOMMENDED,
            )
        }
    }

    fun startTask(taskId: String) {
        viewModelScope.launch {
            repository.startTask(taskId)
        }
    }

    fun bindAuthenticatedUser(access: AccessContext?) {
        transient.update { it.copy(authenticatedAccess = access) }
        if (access != null && isCloudMode && syncingRepo != null) {
            viewModelScope.launch {
                val pendingWd = syncingRepo.getActivePendingWithdrawal(access.userId)
                if (pendingWd != null) {
                    activeWithdrawalKey = pendingWd.idempotencyKey
                    val amountEditable = if (pendingWd.amountCents > 0L) {
                        FinancialCalculator.centsToEditableUsd(pendingWd.amountCents)
                    } else {
                        transient.value.withdrawalAmountInput
                    }
                    transient.update {
                        it.copy(
                            selectedPaymentMethodId = pendingWd.methodId ?: it.selectedPaymentMethodId,
                            withdrawalAmountInput = amountEditable,
                            withdrawalState = WithdrawalState.PendingReconciliation(
                                message = pendingWd.errorMessage
                                    ?: "A previous withdrawal request is awaiting server confirmation. Refresh & reconcile before submitting again.",
                                idempotencyKey = pendingWd.idempotencyKey,
                                methodId = pendingWd.methodId ?: pendingWd.targetId,
                                amountInput = amountEditable,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun reconcilePendingOperations() {
        val repo = syncingRepo ?: return
        if (!isCloudMode) return
        viewModelScope.launch {
            transient.update { it.copy(isWithdrawalInFlight = true) }
            try {
                val result = repo.reconcilePendingOperations()
                result.onSuccess { resolved ->
                    val stillPending = repo.getActivePendingWithdrawal()
                    if (stillPending == null) {
                        activeWithdrawalKey = null
                        transient.update {
                            it.copy(
                                withdrawalState = if (it.withdrawalState is WithdrawalState.PendingReconciliation) {
                                    WithdrawalState.Idle
                                } else {
                                    it.withdrawalState
                                },
                                snackbarMessage = if (resolved > 0) {
                                    "Reconciled $resolved pending operation(s) with server."
                                } else {
                                    "Wallet refreshed from server."
                                },
                            )
                        }
                    } else {
                        showMessage("A withdrawal operation is still awaiting server confirmation.")
                    }
                }.onFailure { err ->
                    showMessage("Reconciliation failed: ${err.message ?: "Check connection and retry."}")
                }
            } finally {
                transient.update { it.copy(isWithdrawalInFlight = false) }
            }
        }
    }

    fun clearUserSessionState() {
        viewModelScope.launch {
            repository.clearUserCache()
            activeWithdrawalKey = null
            transient.update {
                it.copy(
                    authenticatedAccess = null,
                    withdrawalState = WithdrawalState.Idle,
                    isWithdrawalInFlight = false,
                )
            }
        }
    }

    fun completeTask(taskId: String) {
        viewModelScope.launch {
            completeTaskAndAwait(taskId)
        }
    }

    suspend fun completeTaskAndAwait(taskId: String): LedgerOperationResult<WalletLedgerSnapshot> {
        if (!inFlightTaskIds.add(taskId)) {
            return LedgerOperationResult.DuplicateIgnored("Task submission is already in progress.")
        }
        return try {
            val result = repository.completeTask(taskId)
            when (result) {
                is LedgerOperationResult.Success -> {
                    val task = uiState.value.tasks.firstOrNull { it.id == taskId }
                    val rewardSummary = when {
                        task == null -> "Reward credited"
                        task.rewardPoints > 0 && task.rewardCashCents > 0L ->
                            "Added +${task.rewardPoints} pts & ${ExactCurrencyFormatter.formatCents(task.rewardCashCents, AppCurrency.USD)}"
                        task.rewardCashCents > 0L ->
                            "Added ${ExactCurrencyFormatter.formatCents(task.rewardCashCents, AppCurrency.USD)} cash"
                        else -> "Added +${task.rewardPoints} pts"
                    }
                    showMessage(rewardSummary)
                }
                is LedgerOperationResult.DuplicateIgnored -> showMessage(result.reason)
                is LedgerOperationResult.ValidationFailed -> showMessage(result.reason)
                is LedgerOperationResult.InsufficientBalance -> showMessage(result.message)
                is LedgerOperationResult.PendingReconciliation -> showMessage(result.message)
            }
            result
        } finally {
            inFlightTaskIds.remove(taskId)
        }
    }

    suspend fun submitSurveyAndAwait(
        taskId: String,
        answers: SurveyDraftAnswers,
    ): LedgerOperationResult<WalletLedgerSnapshot> {
        if (!inFlightTaskIds.add(taskId)) {
            return LedgerOperationResult.DuplicateIgnored("Survey submission is already in progress.")
        }
        return try {
            val result = if (isCloudMode && syncingRepo != null) {
                syncingRepo.submitSurveyResponse(taskId, answers)
            } else {
                repository.completeTask(taskId)
            }
            when (result) {
                is LedgerOperationResult.Success -> {
                    val msg = if (isCloudMode) {
                        "Survey submitted for review."
                    } else {
                        "Survey completed locally."
                    }
                    showMessage(msg)
                }
                is LedgerOperationResult.DuplicateIgnored -> showMessage(result.reason)
                is LedgerOperationResult.ValidationFailed -> showMessage(result.reason)
                is LedgerOperationResult.InsufficientBalance -> showMessage(result.message)
                is LedgerOperationResult.PendingReconciliation -> showMessage(result.message)
            }
            result
        } finally {
            inFlightTaskIds.remove(taskId)
        }
    }

    fun saveSurveyDraft(taskId: String, stepIndex: Int, answers: SurveyDraftAnswers) {
        viewModelScope.launch {
            repository.saveSurveyDraft(taskId, stepIndex, answers)
        }
    }

    fun clearSurveyDraft(taskId: String) {
        viewModelScope.launch {
            repository.clearSurveyDraft(taskId)
        }
    }

    fun selectRewardCategory(category: RewardCategory) {
        transient.update { it.copy(selectedRewardCategory = category) }
    }

    fun redeemReward(rewardId: String) {
        if (!inFlightRewardIds.add(rewardId)) return
        viewModelScope.launch {
            try {
                val idempotencyKey = "redeem_${rewardId}_${UUID.randomUUID()}"
                when (val result = repository.redeemReward(rewardId, idempotencyKey)) {
                    is LedgerOperationResult.Success -> {
                        val r = result.value
                        val msg = if (r.cashConvertedCents > 0L) {
                            "Converted ${ExactCurrencyFormatter.formatPoints(r.pointsSpent)} to ${ExactCurrencyFormatter.formatCents(r.cashConvertedCents, AppCurrency.USD)} cash"
                        } else {
                            "Redeemed ${r.title}"
                        }
                        showMessage(msg)
                    }
                    is LedgerOperationResult.DuplicateIgnored -> showMessage(result.reason)
                    is LedgerOperationResult.InsufficientBalance -> showMessage(result.message)
                    is LedgerOperationResult.ValidationFailed -> showMessage(result.reason)
                    is LedgerOperationResult.PendingReconciliation -> showMessage(result.message)
                }
            } finally {
                inFlightRewardIds.remove(rewardId)
            }
        }
    }

    fun selectTransactionType(type: TransactionType) {
        transient.update { it.copy(selectedTransactionType = type) }
    }

    fun selectPaymentMethod(methodId: String) {
        if (transient.value.isWithdrawalInFlight) return
        activeWithdrawalKey = null
        transient.update {
            it.copy(
                selectedPaymentMethodId = methodId,
                withdrawalState = WithdrawalState.Idle,
            )
        }
    }

    fun updateWithdrawalAmount(rawInput: String) {
        if (transient.value.isWithdrawalInFlight) return
        val cleaned = rawInput.filter { it.isDigit() || it == '.' }
        if (cleaned.count { it == '.' } > 1) return
        val dotIndex = cleaned.indexOf('.')
        if (dotIndex >= 0 && cleaned.length - dotIndex - 1 > 2) return
        activeWithdrawalKey = null
        transient.update {
            it.copy(
                withdrawalAmountInput = cleaned,
                withdrawalState = WithdrawalState.Idle,
            )
        }
    }

    fun setQuickWithdrawalAmountCents(amountCents: Long) {
        if (transient.value.isWithdrawalInFlight) return
        activeWithdrawalKey = null
        transient.update {
            it.copy(
                withdrawalAmountInput = FinancialCalculator.centsToEditableUsd(amountCents),
                withdrawalState = WithdrawalState.Idle,
            )
        }
    }

    fun requestWithdrawalReview() {
        if (transient.value.isWithdrawalInFlight) return
        val snapshot = uiState.value
        val method = snapshot.selectedPaymentMethod ?: run {
            transient.update {
                it.copy(
                    withdrawalState = WithdrawalState.InvalidAmount(
                        snapshot.paymentMethodsError ?: "No payment methods are currently enabled.",
                    ),
                )
            }
            return
        }
        when (val validation = FinancialCalculator.validateWithdrawal(
            rawAmountInput = snapshot.withdrawalAmountInput,
            method = method,
            availableCashCents = snapshot.ledger.availableCashCents,
        )) {
            is WithdrawalValidationResult.Valid -> {
                if (activeWithdrawalKey == null) {
                    activeWithdrawalKey = "wd_${UUID.randomUUID()}"
                }
                transient.update {
                    it.copy(
                        withdrawalState = WithdrawalState.Confirming(
                            methodId = method.id,
                            methodName = method.name,
                            amountCents = validation.amountCents,
                            feeCents = validation.feeCents,
                            totalDebitCents = validation.totalDebitCents,
                            processingTime = method.processingTime,
                        )
                    )
                }
            }
            is WithdrawalValidationResult.InvalidAmount ->
                transient.update { it.copy(withdrawalState = WithdrawalState.InvalidAmount(validation.message)) }
            is WithdrawalValidationResult.BelowMinimum ->
                transient.update { it.copy(withdrawalState = WithdrawalState.InvalidAmount(validation.message)) }
            is WithdrawalValidationResult.AboveMaximum ->
                transient.update { it.copy(withdrawalState = WithdrawalState.InvalidAmount(validation.message)) }
            is WithdrawalValidationResult.InsufficientBalance ->
                transient.update {
                    it.copy(
                        withdrawalState = WithdrawalState.InsufficientBalance(
                            availableCents = validation.availableCents,
                            requestedCents = validation.requiredCents,
                            message = validation.message,
                        )
                    )
                }
        }
    }

    fun confirmWithdrawal() {
        if (transient.value.isWithdrawalInFlight) return
        val snapshot = uiState.value
        val method = snapshot.selectedPaymentMethod ?: run {
            transient.update {
                it.copy(
                    withdrawalState = WithdrawalState.InvalidAmount(
                        snapshot.paymentMethodsError ?: "No payment methods are currently enabled.",
                    ),
                )
            }
            return
        }
        val amountInput = snapshot.withdrawalAmountInput
        val idempotencyKey = activeWithdrawalKey ?: "wd_${UUID.randomUUID()}"
        activeWithdrawalKey = idempotencyKey

        transient.update {
            it.copy(
                isWithdrawalInFlight = true,
                withdrawalState = WithdrawalState.Pending,
            )
        }

        viewModelScope.launch {
            try {
                when (
                    val result = repository.submitWithdrawal(
                        method = method,
                        rawAmountInput = amountInput,
                        idempotencyKey = idempotencyKey,
                    )
                ) {
                    is LedgerOperationResult.Success -> {
                        val exec = result.value
                        activeWithdrawalKey = null
                        if (exec.rejectedByServer) {
                            transient.update {
                                it.copy(
                                    isWithdrawalInFlight = false,
                                    withdrawalState = WithdrawalState.Failed(
                                        reason = "Withdrawal request ${exec.referenceCode} was rejected by the server. No cash or fee was deducted.",
                                        methodId = method.id,
                                        amountInput = amountInput,
                                    ),
                                )
                            }
                        } else {
                            transient.update {
                                it.copy(
                                    isWithdrawalInFlight = false,
                                    withdrawalState = WithdrawalState.Success(
                                        amountCents = exec.amountCents,
                                        feeCents = exec.feeCents,
                                        methodName = exec.methodName,
                                        referenceCode = exec.referenceCode,
                                    ),
                                )
                            }
                        }
                    }
                    is LedgerOperationResult.DuplicateIgnored -> {
                        activeWithdrawalKey = null
                        transient.update {
                            it.copy(
                                isWithdrawalInFlight = false,
                                withdrawalState = WithdrawalState.Idle,
                                snackbarMessage = result.reason,
                            )
                        }
                    }
                    is LedgerOperationResult.InsufficientBalance -> {
                        activeWithdrawalKey = null
                        transient.update {
                            it.copy(
                                isWithdrawalInFlight = false,
                                withdrawalState = WithdrawalState.InsufficientBalance(
                                    availableCents = snapshot.ledger.availableCashCents,
                                    requestedCents = 0L,
                                    message = result.message,
                                ),
                            )
                        }
                    }
                    is LedgerOperationResult.ValidationFailed -> {
                        activeWithdrawalKey = null
                        transient.update {
                            it.copy(
                                isWithdrawalInFlight = false,
                                withdrawalState = WithdrawalState.InvalidAmount(result.reason),
                            )
                        }
                    }
                    is LedgerOperationResult.PendingReconciliation -> {
                        val pendingKey = result.idempotencyKey ?: idempotencyKey
                        activeWithdrawalKey = pendingKey
                        transient.update {
                            it.copy(
                                isWithdrawalInFlight = false,
                                snackbarMessage = result.message,
                                withdrawalState = WithdrawalState.PendingReconciliation(
                                    message = result.message,
                                    idempotencyKey = pendingKey,
                                    methodId = method.id,
                                    amountInput = amountInput,
                                ),
                            )
                        }
                    }
                }
            } finally {
                transient.update { it.copy(isWithdrawalInFlight = false) }
            }
        }
    }

    fun retryWithdrawal() {
        val currentState = transient.value.withdrawalState
        if (currentState is WithdrawalState.PendingReconciliation) {
            // Preserve the idempotency key and reconcile first before allowing a fresh request.
            reconcilePendingOperations()
            return
        }
        activeWithdrawalKey = null
        transient.update { it.copy(withdrawalState = WithdrawalState.Idle) }
    }

    fun resetWithdrawalState() {
        if (transient.value.isWithdrawalInFlight) return
        if (transient.value.withdrawalState is WithdrawalState.PendingReconciliation) {
            reconcilePendingOperations()
            return
        }
        activeWithdrawalKey = null
        transient.update { it.copy(withdrawalState = WithdrawalState.Idle) }
    }

    fun selectNotificationCategory(category: NotificationCategory) {
        transient.update { it.copy(selectedNotificationCategory = category) }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            repository.markNotificationRead(id)
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            repository.markAllNotificationsRead()
            showMessage("All notifications marked as read")
        }
    }

    fun updateCurrency(currency: AppCurrency) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(currency = currency) }
            showMessage("Display currency updated to ${currency.code}")
        }
    }

    fun updateLanguage(language: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(language = language) }
            showMessage("Language preference saved: $language")
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    fun showMessage(message: String) {
        transient.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        transient.update { it.copy(snackbarMessage = null) }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class CloudExtras(
        val paymentMethods: List<PaymentMethod>,
        val paymentMethodsError: String?,
        val pendingOperations: List<PendingOperationEntity>,
        val syncWarnings: List<String>,
        val latestDeletionRequest: AccountDeletionRequestDto?,
    )

    class Factory(
        private val repository: AmberlyRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(RewardsViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return RewardsViewModel(repository) as T
        }
    }
}
