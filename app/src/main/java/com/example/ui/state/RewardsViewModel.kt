package com.example.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppCurrency
import com.example.data.AppNotification
import com.example.data.AppSettings
import com.example.data.BrandConfig
import com.example.data.MockRepository
import com.example.data.NotificationCategory
import com.example.data.PaymentMethod
import com.example.data.RewardCategory
import com.example.data.RewardItem
import com.example.data.RewardMilestone
import com.example.data.RewardTask
import com.example.data.TaskAvailability
import com.example.data.TaskCategory
import com.example.data.TaskDifficulty
import com.example.data.TaskSortOption
import com.example.data.TransactionStatus
import com.example.data.TransactionType
import com.example.data.UserProfile
import com.example.data.WalletTransaction
import com.example.data.WithdrawalState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

data class RewardsUiState(
    val user: UserProfile = MockRepository.initialUser,
    val availableBalanceUsd: Double = 42.80,
    val pendingBalanceUsd: Double = 12.40,
    val availablePoints: Int = 4_280,
    val tasks: List<RewardTask> = MockRepository.initialTasks,
    val rewards: List<RewardItem> = MockRepository.initialRewards,
    val milestones: List<RewardMilestone> = MockRepository.initialMilestones,
    val transactions: List<WalletTransaction> = MockRepository.initialTransactions,
    val paymentMethods: List<PaymentMethod> = MockRepository.paymentMethods,
    val notifications: List<AppNotification> = MockRepository.initialNotifications,
    val settings: AppSettings = AppSettings(),
    // Tasks screen filters
    val taskSearchQuery: String = "",
    val selectedTaskCategory: TaskCategory = TaskCategory.ALL,
    val selectedDifficulty: TaskDifficulty? = null,
    val selectedSort: TaskSortOption = TaskSortOption.RECOMMENDED,
    val isTasksLoading: Boolean = false,
    // Rewards screen filters
    val selectedRewardCategory: RewardCategory = RewardCategory.ALL,
    val redeemedRewardIds: Set<String> = emptySet(),
    // Wallet filters
    val selectedTransactionType: TransactionType = TransactionType.ALL,
    // Notifications filters
    val selectedNotificationCategory: NotificationCategory = NotificationCategory.ALL,
    // Withdrawal flow
    val selectedPaymentMethodId: String = MockRepository.paymentMethods.first().id,
    val withdrawalAmountInput: String = "15.00",
    val withdrawalState: WithdrawalState = WithdrawalState.Idle,
    // Active toast/snackbar feedback
    val snackbarMessage: String? = null,
) {
    val unreadNotificationCount: Int
        get() = notifications.count { it.isUnread }

    val nextMilestone: RewardMilestone
        get() = milestones.firstOrNull { availablePoints < it.targetPoints } ?: milestones.last()

    val selectedPaymentMethod: PaymentMethod
        get() = paymentMethods.firstOrNull { it.id == selectedPaymentMethodId } ?: paymentMethods.first()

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
                        .thenBy { it.availability == TaskAvailability.COMPLETED }
                        .thenBy { it.addedOrder }
                )
                TaskSortOption.HIGHEST_REWARD -> base.sortedByDescending { it.rewardPoints }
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

class RewardsViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(RewardsUiState())
    val uiState: StateFlow<RewardsUiState> = _uiState.asStateFlow()

    fun getTaskById(taskId: String): RewardTask? =
        _uiState.value.tasks.firstOrNull { it.id == taskId }

    fun updateTaskSearch(query: String) {
        _uiState.update { it.copy(taskSearchQuery = query) }
    }

    fun selectTaskCategory(category: TaskCategory, simulateLoading: Boolean = false) {
        _uiState.update { it.copy(selectedTaskCategory = category) }
        if (simulateLoading) {
            triggerTasksSkeleton()
        }
    }

    fun selectTaskDifficulty(difficulty: TaskDifficulty?) {
        _uiState.update { it.copy(selectedDifficulty = difficulty) }
    }

    fun selectTaskSort(sort: TaskSortOption) {
        _uiState.update { it.copy(selectedSort = sort) }
    }

    fun clearTaskFilters() {
        _uiState.update {
            it.copy(
                taskSearchQuery = "",
                selectedTaskCategory = TaskCategory.ALL,
                selectedDifficulty = null,
                selectedSort = TaskSortOption.RECOMMENDED,
            )
        }
    }

    fun triggerTasksSkeleton() {
        viewModelScope.launch {
            _uiState.update { it.copy(isTasksLoading = true) }
            delay(450)
            _uiState.update { it.copy(isTasksLoading = false) }
        }
    }

    fun startTask(taskId: String) {
        _uiState.update { state ->
            val updated = state.tasks.map { task ->
                if (task.id == taskId && task.availability != TaskAvailability.COMPLETED) {
                    task.copy(
                        availability = TaskAvailability.IN_PROGRESS,
                        progressPercent = max(task.progressPercent, 0.35f),
                    )
                } else {
                    task
                }
            }
            state.copy(tasks = updated)
        }
    }

    fun completeTask(taskId: String) {
        _uiState.update { state ->
            val task = state.tasks.firstOrNull { it.id == taskId } ?: return@update state
            if (task.availability == TaskAvailability.COMPLETED) return@update state

            val isSurvey = task.category == TaskCategory.SURVEYS
            val txType = if (isSurvey) TransactionType.SURVEY else TransactionType.TASK
            val newTx = WalletTransaction(
                id = "tx_${System.currentTimeMillis()}",
                title = task.title,
                subtitle = "${task.partnerName} · Prototype credit",
                dateLabel = "Just now",
                amountUsd = task.rewardCashUsd,
                pointsDelta = task.rewardPoints,
                type = txType,
                status = TransactionStatus.COMPLETED,
            )
            val newNotification = AppNotification(
                id = "n_${System.currentTimeMillis()}",
                category = NotificationCategory.REWARDS,
                title = "You earned +${task.rewardPoints} pts",
                description = "${task.title} completed in prototype mode.",
                timestamp = "Just now",
                isUnread = true,
            )
            val updatedTasks = state.tasks.map {
                if (it.id == taskId) {
                    it.copy(
                        availability = TaskAvailability.COMPLETED,
                        progressPercent = 1f,
                    )
                } else {
                    it
                }
            }
            state.copy(
                tasks = updatedTasks,
                availableBalanceUsd = state.availableBalanceUsd + task.rewardCashUsd,
                availablePoints = state.availablePoints + task.rewardPoints,
                user = state.user.copy(
                    completedTasks = state.user.completedTasks + if (isSurvey) 0 else 1,
                    completedSurveys = state.user.completedSurveys + if (isSurvey) 1 else 0,
                    streakDays = if (taskId == "t_daily_streak") state.user.streakDays + 1 else state.user.streakDays,
                    lifetimePoints = state.user.lifetimePoints + task.rewardPoints,
                    lifetimeEarningsUsd = state.user.lifetimeEarningsUsd + task.rewardCashUsd,
                ),
                transactions = listOf(newTx) + state.transactions,
                notifications = listOf(newNotification) + state.notifications,
                snackbarMessage = "Added +${task.rewardPoints} demo points to your wallet",
            )
        }
    }

    fun selectRewardCategory(category: RewardCategory) {
        _uiState.update { it.copy(selectedRewardCategory = category) }
    }

    fun redeemReward(rewardId: String) {
        _uiState.update { state ->
            val reward = state.rewards.firstOrNull { it.id == rewardId } ?: return@update state
            if (state.availablePoints < reward.requiredPoints) {
                return@update state.copy(
                    snackbarMessage = "You need ${reward.requiredPoints - state.availablePoints} more points for this reward."
                )
            }
            val cashDelta = reward.requiredPoints.toDouble() / BrandConfig.POINTS_PER_DOLLAR
            val newTx = WalletTransaction(
                id = "tx_red_${System.currentTimeMillis()}",
                title = "Redeemed: ${reward.title}",
                subtitle = "${reward.provider} · Prototype voucher",
                dateLabel = "Just now",
                amountUsd = -cashDelta,
                pointsDelta = -reward.requiredPoints,
                type = TransactionType.WITHDRAWAL,
                status = TransactionStatus.COMPLETED,
            )
            val newNotification = AppNotification(
                id = "n_red_${System.currentTimeMillis()}",
                category = NotificationCategory.REWARDS,
                title = "Reward redeemed (preview)",
                description = "${reward.title} was reserved using ${reward.requiredPoints} demo points.",
                timestamp = "Just now",
                isUnread = true,
            )
            state.copy(
                availablePoints = state.availablePoints - reward.requiredPoints,
                availableBalanceUsd = max(0.0, state.availableBalanceUsd - cashDelta),
                redeemedRewardIds = state.redeemedRewardIds + rewardId,
                transactions = listOf(newTx) + state.transactions,
                notifications = listOf(newNotification) + state.notifications,
                snackbarMessage = "Preview redemption confirmed for ${reward.title}",
            )
        }
    }

    fun selectTransactionType(type: TransactionType) {
        _uiState.update { it.copy(selectedTransactionType = type) }
    }

    fun selectPaymentMethod(methodId: String) {
        _uiState.update {
            it.copy(
                selectedPaymentMethodId = methodId,
                withdrawalState = WithdrawalState.Idle,
            )
        }
    }

    fun updateWithdrawalAmount(rawInput: String) {
        val cleaned = rawInput.filter { it.isDigit() || it == '.' }
        if (cleaned.count { it == '.' } > 1) return
        _uiState.update {
            it.copy(
                withdrawalAmountInput = cleaned,
                withdrawalState = WithdrawalState.Idle,
            )
        }
    }

    fun setQuickWithdrawalAmount(amountUsd: Double) {
        val formatted = String.format(java.util.Locale.US, "%.2f", amountUsd)
        _uiState.update {
            it.copy(
                withdrawalAmountInput = formatted,
                withdrawalState = WithdrawalState.Idle,
            )
        }
    }

    fun submitWithdrawal(simulateFailure: Boolean = false) {
        val snapshot = _uiState.value
        val method = snapshot.selectedPaymentMethod
        val parsed = snapshot.withdrawalAmountInput.toDoubleOrNull()

        if (parsed == null || parsed <= 0.0) {
            _uiState.update {
                it.copy(withdrawalState = WithdrawalState.InvalidAmount("Enter a valid payout amount."))
            }
            return
        }
        if (parsed < method.minWithdrawalUsd) {
            _uiState.update {
                it.copy(
                    withdrawalState = WithdrawalState.InvalidAmount(
                        "Minimum withdrawal for ${method.name} is $${String.format(java.util.Locale.US, "%.2f", method.minWithdrawalUsd)}."
                    )
                )
            }
            return
        }
        val totalDebit = parsed + method.feeUsd
        if (totalDebit > snapshot.availableBalanceUsd) {
            _uiState.update {
                it.copy(
                    withdrawalState = WithdrawalState.InsufficientBalance(
                        availableUsd = snapshot.availableBalanceUsd,
                        requestedUsd = totalDebit,
                    )
                )
            }
            return
        }

        _uiState.update { it.copy(withdrawalState = WithdrawalState.Pending) }
        viewModelScope.launch {
            delay(900)
            if (simulateFailure) {
                _uiState.update {
                    it.copy(
                        withdrawalState = WithdrawalState.Failed(
                            "Simulated network issue. No prototype balance was deducted."
                        )
                    )
                }
            } else {
                val reference = "AMB-${(100000..999999).random()}"
                val pointsDebit = (totalDebit * BrandConfig.POINTS_PER_DOLLAR).roundToInt()
                val newTx = WalletTransaction(
                    id = "tx_wd_${System.currentTimeMillis()}",
                    title = "${method.name} Prototype Request",
                    subtitle = "Ref $reference · Simulated only",
                    dateLabel = "Just now",
                    amountUsd = -totalDebit,
                    pointsDelta = -pointsDebit,
                    type = TransactionType.WITHDRAWAL,
                    status = TransactionStatus.PENDING,
                )
                val newNotif = AppNotification(
                    id = "n_wd_${System.currentTimeMillis()}",
                    category = NotificationCategory.WITHDRAWALS,
                    title = "Withdrawal request previewed",
                    description = "Simulated request for $${String.format(java.util.Locale.US, "%.2f", parsed)} via ${method.name} ($reference).",
                    timestamp = "Just now",
                    isUnread = true,
                )
                _uiState.update { state ->
                    state.copy(
                        availableBalanceUsd = max(0.0, state.availableBalanceUsd - totalDebit),
                        availablePoints = max(0, state.availablePoints - pointsDebit),
                        pendingBalanceUsd = state.pendingBalanceUsd + parsed,
                        transactions = listOf(newTx) + state.transactions,
                        notifications = listOf(newNotif) + state.notifications,
                        withdrawalState = WithdrawalState.Success(
                            amountUsd = parsed,
                            methodName = method.name,
                            referenceCode = reference,
                        ),
                    )
                }
            }
        }
    }

    fun resetWithdrawalState() {
        _uiState.update { it.copy(withdrawalState = WithdrawalState.Idle) }
    }

    fun selectNotificationCategory(category: NotificationCategory) {
        _uiState.update { it.copy(selectedNotificationCategory = category) }
    }

    fun markNotificationRead(id: String) {
        _uiState.update { state ->
            state.copy(
                notifications = state.notifications.map { n ->
                    if (n.id == id) n.copy(isUnread = false) else n
                }
            )
        }
    }

    fun markAllNotificationsRead() {
        _uiState.update { state ->
            state.copy(
                notifications = state.notifications.map { it.copy(isUnread = false) },
                snackbarMessage = "All notifications marked as read",
            )
        }
    }

    fun updateCurrency(currency: AppCurrency) {
        _uiState.update {
            it.copy(
                settings = it.settings.copy(currency = currency),
                snackbarMessage = "Display currency updated to ${currency.code}",
            )
        }
    }

    fun updateLanguage(language: String) {
        _uiState.update {
            it.copy(
                settings = it.settings.copy(language = language),
                snackbarMessage = "Language set to $language (preview)",
            )
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _uiState.update { it.copy(settings = transform(it.settings)) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
