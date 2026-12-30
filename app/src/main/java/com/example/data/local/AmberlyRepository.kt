package com.example.data.local

import androidx.room.withTransaction
import com.example.data.AppNotification
import com.example.data.AppSettings
import com.example.data.MockRepository
import com.example.data.NotificationCategory
import com.example.data.PaymentMethod
import com.example.data.RewardCategory
import com.example.data.RewardItem
import com.example.data.RewardRedemptionRecord
import com.example.data.RewardTask
import com.example.data.TaskCategory
import com.example.data.TransactionStatus
import com.example.data.TransactionType
import com.example.data.WalletTransaction
import com.example.domain.ExactCurrencyFormatter
import com.example.domain.FinancialCalculator
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import com.example.domain.TaskAvailability
import com.example.domain.WalletLedgerSnapshot
import com.example.domain.WithdrawalValidationResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

data class PersistedSurveyDraft(
    val taskId: String,
    val currentStepIndex: Int,
    val answers: SurveyDraftAnswers,
)

data class PersistedWalletData(
    val ledger: WalletLedgerSnapshot,
    val completedTasksCount: Int,
    val completedSurveysCount: Int,
    val streakDays: Int,
    val withdrawalSequence: Long,
)

data class WithdrawalExecutionResult(
    val referenceCode: String,
    val amountCents: Long,
    val feeCents: Long,
    val methodName: String,
    val simulatedFailure: Boolean,
)

interface AmberlyRepository {
    val walletFlow: Flow<PersistedWalletData>
    val transactionsFlow: Flow<List<WalletTransaction>>
    val tasksFlow: Flow<List<RewardTask>>
    val surveyDraftsFlow: Flow<Map<String, PersistedSurveyDraft>>
    val notificationsFlow: Flow<List<AppNotification>>
    val redemptionsFlow: Flow<List<RewardRedemptionRecord>>
    val settingsFlow: Flow<AppSettings>

    suspend fun ensureSeeded()
    suspend fun startTask(taskId: String)
    suspend fun completeTask(taskId: String): LedgerOperationResult<WalletLedgerSnapshot>
    suspend fun saveSurveyDraft(taskId: String, stepIndex: Int, answers: SurveyDraftAnswers)
    suspend fun clearSurveyDraft(taskId: String)
    suspend fun redeemReward(rewardId: String, idempotencyKey: String): LedgerOperationResult<RewardRedemptionRecord>
    suspend fun submitWithdrawal(
        method: PaymentMethod,
        rawAmountInput: String,
        idempotencyKey: String,
        simulateFailure: Boolean,
    ): LedgerOperationResult<WithdrawalExecutionResult>

    suspend fun markNotificationRead(id: String)
    suspend fun markAllNotificationsRead()
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings)
    suspend fun clearUserCache() {}
}

class LocalAmberlyRepository(
    private val database: AmberlyDatabase,
    private val settingsStore: SettingsStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AmberlyRepository {

    private val walletDao = database.walletDao()
    private val txDao = database.transactionDao()
    private val taskDao = database.taskProgressDao()
    private val draftDao = database.surveyDraftDao()
    private val notificationDao = database.notificationDao()
    private val redemptionDao = database.redemptionDao()

    override val walletFlow: Flow<PersistedWalletData> =
        walletDao.observeSnapshot().map { entity ->
            if (entity == null) {
                PersistedWalletData(
                    ledger = MockRepository.initialLedger,
                    completedTasksCount = MockRepository.initialUser.completedTasks,
                    completedSurveysCount = MockRepository.initialUser.completedSurveys,
                    streakDays = MockRepository.initialUser.streakDays,
                    withdrawalSequence = 1L,
                )
            } else {
                PersistedWalletData(
                    ledger = WalletLedgerSnapshot(
                        availablePoints = entity.availablePoints,
                        lifetimePoints = entity.lifetimePoints,
                        pendingPoints = entity.pendingPoints,
                        redeemedPoints = entity.redeemedPoints,
                        availableCashCents = entity.availableCashCents,
                        pendingCashCents = entity.pendingCashCents,
                        lifetimeEarningsCents = entity.lifetimeEarningsCents,
                        totalFeesCents = entity.totalFeesCents,
                        completedWithdrawalsCents = entity.completedWithdrawalsCents,
                        pendingWithdrawalsCents = entity.pendingWithdrawalsCents,
                        failedWithdrawalsCents = entity.failedWithdrawalsCents,
                    ),
                    completedTasksCount = entity.completedTasksCount,
                    completedSurveysCount = entity.completedSurveysCount,
                    streakDays = entity.streakDays,
                    withdrawalSequence = entity.withdrawalSequence,
                )
            }
        }

    override val transactionsFlow: Flow<List<WalletTransaction>> =
        txDao.observeAll().map { list -> list.map { it.toModel() } }

    override val tasksFlow: Flow<List<RewardTask>> =
        taskDao.observeAll().map { progressList ->
            val progressMap = progressList.associateBy { it.taskId }
            MockRepository.initialTasks.map { base ->
                val saved = progressMap[base.id]
                if (saved != null) {
                    val status = TaskAvailability.entries.firstOrNull { it.name == saved.lifecycleStatus }
                        ?: base.availability
                    base.copy(
                        availability = status,
                        progressPercent = saved.progressPercent,
                        rewardCredited = saved.rewardCredited,
                    )
                } else {
                    base
                }
            }
        }

    override val surveyDraftsFlow: Flow<Map<String, PersistedSurveyDraft>> =
        draftDao.observeAll().map { list ->
            list.associate { entity ->
                entity.taskId to PersistedSurveyDraft(
                    taskId = entity.taskId,
                    currentStepIndex = entity.currentStepIndex,
                    answers = SurveyDraftCodec.decode(entity.answersJson),
                )
            }
        }

    override val notificationsFlow: Flow<List<AppNotification>> =
        notificationDao.observeAll().map { list -> list.map { it.toModel() } }

    override val redemptionsFlow: Flow<List<RewardRedemptionRecord>> =
        redemptionDao.observeAll().map { list -> list.map { it.toModel() } }

    override val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    override suspend fun ensureSeeded() {
        database.withTransaction {
            if (walletDao.getSnapshot() == null) {
                val init = MockRepository.initialLedger
                val user = MockRepository.initialUser
                walletDao.upsertSnapshot(
                    WalletSnapshotEntity(
                        id = 1,
                        availablePoints = init.availablePoints,
                        lifetimePoints = init.lifetimePoints,
                        pendingPoints = init.pendingPoints,
                        redeemedPoints = init.redeemedPoints,
                        availableCashCents = init.availableCashCents,
                        pendingCashCents = init.pendingCashCents,
                        lifetimeEarningsCents = init.lifetimeEarningsCents,
                        totalFeesCents = init.totalFeesCents,
                        completedWithdrawalsCents = init.completedWithdrawalsCents,
                        pendingWithdrawalsCents = init.pendingWithdrawalsCents,
                        failedWithdrawalsCents = init.failedWithdrawalsCents,
                        completedTasksCount = user.completedTasks,
                        completedSurveysCount = user.completedSurveys,
                        streakDays = user.streakDays,
                        withdrawalSequence = 1L,
                    )
                )
                MockRepository.initialTransactions.forEach { tx ->
                    txDao.insertIgnore(tx.toEntity())
                }
                MockRepository.initialTasks.forEach { task ->
                    taskDao.insertIgnore(
                        TaskProgressEntity(
                            taskId = task.id,
                            lifecycleStatus = task.availability.name,
                            progressPercent = task.progressPercent,
                            rewardCredited = task.rewardCredited,
                            updatedAtMillis = clock(),
                        )
                    )
                }
                notificationDao.insertIgnoreAll(
                    MockRepository.initialNotifications.map { it.toEntity() }
                )
            }
        }
    }

    override suspend fun startTask(taskId: String) {
        val baseTask = MockRepository.initialTasks.firstOrNull { it.id == taskId } ?: return
        database.withTransaction {
            val existing = taskDao.getById(taskId)
            val currentStatus = existing?.let {
                TaskAvailability.entries.firstOrNull { e -> e.name == it.lifecycleStatus }
            } ?: baseTask.availability
            if (currentStatus.isTerminalSuccess || currentStatus == TaskAvailability.UNDER_REVIEW) return@withTransaction
            val nextStatus = if (currentStatus.canStart) TaskAvailability.IN_PROGRESS else currentStatus
            val nextProgress = maxOf(existing?.progressPercent ?: baseTask.progressPercent, 0.35f)
            taskDao.upsert(
                TaskProgressEntity(
                    taskId = taskId,
                    lifecycleStatus = nextStatus.name,
                    progressPercent = nextProgress,
                    rewardCredited = existing?.rewardCredited ?: false,
                    updatedAtMillis = clock(),
                )
            )
        }
    }

    override suspend fun completeTask(taskId: String): LedgerOperationResult<WalletLedgerSnapshot> {
        val baseTask = MockRepository.initialTasks.firstOrNull { it.id == taskId }
            ?: return LedgerOperationResult.ValidationFailed("Task not found.")
        val idempotencyKey = "task_credit_$taskId"

        return database.withTransaction {
            val progress = taskDao.getById(taskId)
            val alreadyCredited = (progress?.rewardCredited == true) ||
                (txDao.countByIdempotencyKey(idempotencyKey) > 0)
            val effectiveTask = if (progress != null) {
                baseTask.copy(
                    availability = TaskAvailability.entries.firstOrNull { it.name == progress.lifecycleStatus }
                        ?: baseTask.availability,
                    rewardCredited = progress.rewardCredited,
                )
            } else {
                baseTask
            }

            val walletEntity = walletDao.getSnapshot()
                ?: return@withTransaction LedgerOperationResult.ValidationFailed("Wallet not initialized.")
            val currentLedger = walletEntity.toLedger()

            when (val calc = FinancialCalculator.applyTaskCompletion(currentLedger, effectiveTask, alreadyCredited)) {
                is LedgerOperationResult.Success -> {
                    val updatedLedger = calc.value
                    val isSurvey = baseTask.category == TaskCategory.SURVEYS
                    val awardedPoints = updatedLedger.availablePoints - currentLedger.availablePoints
                    val awardedCashCents = updatedLedger.availableCashCents - currentLedger.availableCashCents
                    val now = clock()

                    walletDao.upsertSnapshot(
                        walletEntity.applyLedger(updatedLedger).copy(
                            completedTasksCount = walletEntity.completedTasksCount + if (isSurvey) 0 else 1,
                            completedSurveysCount = walletEntity.completedSurveysCount + if (isSurvey) 1 else 0,
                            streakDays = if (taskId == "t_daily_streak") walletEntity.streakDays + 1 else walletEntity.streakDays,
                        )
                    )
                    taskDao.upsert(
                        TaskProgressEntity(
                            taskId = taskId,
                            lifecycleStatus = TaskAvailability.COMPLETED.name,
                            progressPercent = 1f,
                            rewardCredited = true,
                            updatedAtMillis = now,
                        )
                    )
                    txDao.insertStrict(
                        TransactionEntity(
                            id = "tx_${UUID.randomUUID()}",
                            idempotencyKey = idempotencyKey,
                            title = baseTask.title,
                            subtitle = "${baseTask.partnerName} · ${baseTask.grantType.label}",
                            dateLabel = "Just now",
                            amountCents = awardedCashCents,
                            feeCents = 0L,
                            pointsDelta = awardedPoints,
                            type = if (isSurvey) TransactionType.SURVEY.name else TransactionType.TASK.name,
                            status = TransactionStatus.COMPLETED.name,
                            createdAtMillis = now,
                        )
                    )
                    notificationDao.insert(
                        NotificationEntity(
                            id = "n_${UUID.randomUUID()}",
                            category = NotificationCategory.REWARDS.name,
                            title = buildRewardTitle(awardedPoints, awardedCashCents),
                            description = "${baseTask.title} completed locally (prototype preview).",
                            timestampLabel = "Just now",
                            isUnread = true,
                            createdAtMillis = now,
                        )
                    )
                    draftDao.deleteDraft(taskId)
                    LedgerOperationResult.Success(updatedLedger)
                }
                else -> calc
            }
        }
    }

    override suspend fun saveSurveyDraft(taskId: String, stepIndex: Int, answers: SurveyDraftAnswers) {
        draftDao.upsert(
            SurveyDraftEntity(
                taskId = taskId,
                currentStepIndex = stepIndex,
                answersJson = SurveyDraftCodec.encode(answers),
                updatedAtMillis = clock(),
            )
        )
    }

    override suspend fun clearSurveyDraft(taskId: String) {
        draftDao.deleteDraft(taskId)
    }

    override suspend fun redeemReward(
        rewardId: String,
        idempotencyKey: String,
    ): LedgerOperationResult<RewardRedemptionRecord> {
        val reward = MockRepository.initialRewards.firstOrNull { it.id == rewardId }
            ?: return LedgerOperationResult.ValidationFailed("Reward not found.")

        return database.withTransaction {
            val alreadyRedeemed = redemptionDao.countByRewardId(rewardId) > 0 ||
                txDao.countByIdempotencyKey(idempotencyKey) > 0
            val walletEntity = walletDao.getSnapshot()
                ?: return@withTransaction LedgerOperationResult.ValidationFailed("Wallet not initialized.")

            when (val calc = FinancialCalculator.applyRewardRedemption(walletEntity.toLedger(), reward, alreadyRedeemed)) {
                is LedgerOperationResult.Success -> {
                    val (updatedLedger, convertedCashCents) = calc.value
                    val now = clock()
                    val recordId = "red_${UUID.randomUUID()}"

                    walletDao.upsertSnapshot(walletEntity.applyLedger(updatedLedger))
                    redemptionDao.insertStrict(
                        RedemptionEntity(
                            id = recordId,
                            idempotencyKey = idempotencyKey,
                            rewardId = reward.id,
                            title = reward.title,
                            provider = reward.provider,
                            pointsSpent = reward.requiredPoints,
                            cashConvertedCents = convertedCashCents,
                            dateLabel = "Just now",
                            createdAtMillis = now,
                        )
                    )
                    val subtitle = if (reward.category == RewardCategory.CASH) {
                        "Converted ${ExactCurrencyFormatter.formatPoints(reward.requiredPoints)} → ${ExactCurrencyFormatter.formatCents(convertedCashCents, com.example.data.AppCurrency.USD)}"
                    } else {
                        "${reward.provider} · Points only (preview)"
                    }
                    txDao.insertStrict(
                        TransactionEntity(
                            id = "tx_${UUID.randomUUID()}",
                            idempotencyKey = idempotencyKey,
                            title = "Redeemed: ${reward.title}",
                            subtitle = subtitle,
                            dateLabel = "Just now",
                            amountCents = convertedCashCents,
                            feeCents = 0L,
                            pointsDelta = -reward.requiredPoints,
                            type = TransactionType.REDEMPTION.name,
                            status = TransactionStatus.COMPLETED.name,
                            createdAtMillis = now,
                        )
                    )
                    notificationDao.insert(
                        NotificationEntity(
                            id = "n_${UUID.randomUUID()}",
                            category = NotificationCategory.REWARDS.name,
                            title = "Reward redeemed (preview)",
                            description = "${reward.title} used ${ExactCurrencyFormatter.formatPoints(reward.requiredPoints)}.",
                            timestampLabel = "Just now",
                            isUnread = true,
                            createdAtMillis = now,
                        )
                    )
                    LedgerOperationResult.Success(
                        RewardRedemptionRecord(
                            id = recordId,
                            rewardId = reward.id,
                            title = reward.title,
                            provider = reward.provider,
                            pointsSpent = reward.requiredPoints,
                            cashConvertedCents = convertedCashCents,
                            dateLabel = "Just now",
                            createdAtMillis = now,
                        )
                    )
                }
                is LedgerOperationResult.DuplicateIgnored -> calc
                is LedgerOperationResult.InsufficientBalance -> calc
                is LedgerOperationResult.ValidationFailed -> calc
                is LedgerOperationResult.PendingReconciliation -> calc
            }
        }
    }

    override suspend fun submitWithdrawal(
        method: PaymentMethod,
        rawAmountInput: String,
        idempotencyKey: String,
        simulateFailure: Boolean,
    ): LedgerOperationResult<WithdrawalExecutionResult> {
        return database.withTransaction {
            if (txDao.countByIdempotencyKey(idempotencyKey) > 0) {
                return@withTransaction LedgerOperationResult.DuplicateIgnored("Duplicate withdrawal request blocked.")
            }

            val walletEntity = walletDao.getSnapshot()
                ?: return@withTransaction LedgerOperationResult.ValidationFailed("Wallet not initialized.")
            val currentLedger = walletEntity.toLedger()

            val validation = FinancialCalculator.validateWithdrawal(
                rawAmountInput = rawAmountInput,
                method = method,
                availableCashCents = currentLedger.availableCashCents,
            )
            when (validation) {
                is WithdrawalValidationResult.InvalidAmount ->
                    return@withTransaction LedgerOperationResult.ValidationFailed(validation.message)
                is WithdrawalValidationResult.BelowMinimum ->
                    return@withTransaction LedgerOperationResult.ValidationFailed(validation.message)
                is WithdrawalValidationResult.AboveMaximum ->
                    return@withTransaction LedgerOperationResult.ValidationFailed(validation.message)
                is WithdrawalValidationResult.InsufficientBalance ->
                    return@withTransaction LedgerOperationResult.InsufficientBalance(
                        availableLabel = ExactCurrencyFormatter.formatCents(validation.availableCents, com.example.data.AppCurrency.USD),
                        requiredLabel = ExactCurrencyFormatter.formatCents(validation.requiredCents, com.example.data.AppCurrency.USD),
                        message = validation.message,
                    )
                is WithdrawalValidationResult.Valid -> {
                    val now = clock()
                    val sequence = walletEntity.withdrawalSequence
                    val referenceCode = FinancialCalculator.formatWithdrawalReference(sequence)
                    val txId = "tx_${UUID.randomUUID()}"

                    // Step 1: Reserve pending withdrawal atomically
                    val reservedLedger = FinancialCalculator.reservePendingWithdrawal(currentLedger, validation)

                    if (simulateFailure) {
                        // Step 2a: Failed withdrawal rolls back cleanly — NO permanent cash or fee deduction!
                        val rolledBackLedger = FinancialCalculator.rollbackFailedWithdrawal(
                            snapshot = reservedLedger,
                            amountCents = validation.amountCents,
                            feeCents = validation.feeCents,
                        )
                        walletDao.upsertSnapshot(
                            walletEntity.applyLedger(rolledBackLedger).copy(withdrawalSequence = sequence + 1L)
                        )
                        txDao.insertStrict(
                            TransactionEntity(
                                id = txId,
                                idempotencyKey = idempotencyKey,
                                title = "${method.name} Request Failed",
                                subtitle = "Ref $referenceCode · No funds deducted",
                                dateLabel = "Just now",
                                amountCents = 0L,
                                feeCents = 0L,
                                pointsDelta = 0,
                                type = TransactionType.WITHDRAWAL.name,
                                status = TransactionStatus.FAILED.name,
                                createdAtMillis = now,
                            )
                        )
                        notificationDao.insert(
                            NotificationEntity(
                                id = "n_${UUID.randomUUID()}",
                                category = NotificationCategory.WITHDRAWALS.name,
                                title = "Simulated payout failed",
                                description = "Request $referenceCode failed. Your available balance is unchanged.",
                                timestampLabel = "Just now",
                                isUnread = true,
                                createdAtMillis = now,
                            )
                        )
                        LedgerOperationResult.Success(
                            WithdrawalExecutionResult(
                                referenceCode = referenceCode,
                                amountCents = validation.amountCents,
                                feeCents = validation.feeCents,
                                methodName = method.name,
                                simulatedFailure = true,
                            )
                        )
                    } else {
                        // Step 2b: Keep as PENDING withdrawal (never mislabeled as completed real payout)
                        walletDao.upsertSnapshot(
                            walletEntity.applyLedger(reservedLedger).copy(withdrawalSequence = sequence + 1L)
                        )
                        txDao.insertStrict(
                            TransactionEntity(
                                id = txId,
                                idempotencyKey = idempotencyKey,
                                title = "${method.name} Prototype Request",
                                subtitle = "Ref $referenceCode · Simulated pending",
                                dateLabel = "Just now",
                                amountCents = -validation.totalDebitCents,
                                feeCents = validation.feeCents,
                                pointsDelta = 0,
                                type = TransactionType.WITHDRAWAL.name,
                                status = TransactionStatus.PENDING.name,
                                createdAtMillis = now,
                            )
                        )
                        notificationDao.insert(
                            NotificationEntity(
                                id = "n_${UUID.randomUUID()}",
                                category = NotificationCategory.WITHDRAWALS.name,
                                title = "Withdrawal preview logged",
                                description = "Simulated request for ${ExactCurrencyFormatter.formatCents(validation.amountCents, com.example.data.AppCurrency.USD)} via ${method.name} ($referenceCode).",
                                timestampLabel = "Just now",
                                isUnread = true,
                                createdAtMillis = now,
                            )
                        )
                        LedgerOperationResult.Success(
                            WithdrawalExecutionResult(
                                referenceCode = referenceCode,
                                amountCents = validation.amountCents,
                                feeCents = validation.feeCents,
                                methodName = method.name,
                                simulatedFailure = false,
                            )
                        )
                    }
                }
            }
        }
    }

    override suspend fun markNotificationRead(id: String) {
        notificationDao.markRead(id)
    }

    override suspend fun markAllNotificationsRead() {
        notificationDao.markAllRead()
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsStore.updateSettings(transform)
    }

    override suspend fun clearUserCache() {
        database.withTransaction {
            walletDao.deleteAll()
            txDao.deleteAll()
            taskDao.deleteAll()
            draftDao.deleteAll()
            notificationDao.deleteAll()
            redemptionDao.deleteAll()
        }
    }

    private fun buildRewardTitle(points: Int, cashCents: Long): String = when {
        points > 0 && cashCents > 0L -> "Earned +$points pts & ${ExactCurrencyFormatter.formatCents(cashCents, com.example.data.AppCurrency.USD)}"
        cashCents > 0L -> "Earned ${ExactCurrencyFormatter.formatCents(cashCents, com.example.data.AppCurrency.USD)} cash"
        else -> "You earned +$points pts"
    }
}

private fun WalletSnapshotEntity.toLedger() = WalletLedgerSnapshot(
    availablePoints = availablePoints,
    lifetimePoints = lifetimePoints,
    pendingPoints = pendingPoints,
    redeemedPoints = redeemedPoints,
    availableCashCents = availableCashCents,
    pendingCashCents = pendingCashCents,
    lifetimeEarningsCents = lifetimeEarningsCents,
    totalFeesCents = totalFeesCents,
    completedWithdrawalsCents = completedWithdrawalsCents,
    pendingWithdrawalsCents = pendingWithdrawalsCents,
    failedWithdrawalsCents = failedWithdrawalsCents,
)

private fun WalletSnapshotEntity.applyLedger(ledger: WalletLedgerSnapshot) = copy(
    availablePoints = ledger.availablePoints,
    lifetimePoints = ledger.lifetimePoints,
    pendingPoints = ledger.pendingPoints,
    redeemedPoints = ledger.redeemedPoints,
    availableCashCents = ledger.availableCashCents,
    pendingCashCents = ledger.pendingCashCents,
    lifetimeEarningsCents = ledger.lifetimeEarningsCents,
    totalFeesCents = ledger.totalFeesCents,
    completedWithdrawalsCents = ledger.completedWithdrawalsCents,
    pendingWithdrawalsCents = ledger.pendingWithdrawalsCents,
    failedWithdrawalsCents = ledger.failedWithdrawalsCents,
)

private fun TransactionEntity.toModel() = WalletTransaction(
    id = id,
    idempotencyKey = idempotencyKey,
    title = title,
    subtitle = subtitle,
    dateLabel = dateLabel,
    amountCents = amountCents,
    feeCents = feeCents,
    pointsDelta = pointsDelta,
    type = TransactionType.entries.firstOrNull { it.name == type } ?: TransactionType.TASK,
    status = TransactionStatus.entries.firstOrNull { it.name == status } ?: TransactionStatus.COMPLETED,
    createdAtMillis = createdAtMillis,
)

private fun WalletTransaction.toEntity() = TransactionEntity(
    id = id,
    idempotencyKey = idempotencyKey,
    title = title,
    subtitle = subtitle,
    dateLabel = dateLabel,
    amountCents = amountCents,
    feeCents = feeCents,
    pointsDelta = pointsDelta,
    type = type.name,
    status = status.name,
    createdAtMillis = createdAtMillis,
)

private fun NotificationEntity.toModel() = AppNotification(
    id = id,
    category = NotificationCategory.entries.firstOrNull { it.name == category } ?: NotificationCategory.ACCOUNT,
    title = title,
    description = description,
    timestamp = timestampLabel,
    isUnread = isUnread,
    createdAtMillis = createdAtMillis,
)

private fun AppNotification.toEntity() = NotificationEntity(
    id = id,
    category = category.name,
    title = title,
    description = description,
    timestampLabel = timestamp,
    isUnread = isUnread,
    createdAtMillis = createdAtMillis,
)

private fun RedemptionEntity.toModel() = RewardRedemptionRecord(
    id = id,
    rewardId = rewardId,
    title = title,
    provider = provider,
    pointsSpent = pointsSpent,
    cashConvertedCents = cashConvertedCents,
    dateLabel = dateLabel,
    createdAtMillis = createdAtMillis,
)
