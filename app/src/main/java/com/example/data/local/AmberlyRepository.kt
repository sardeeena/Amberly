package com.example.data.local

import androidx.room.withTransaction
import com.example.data.AppNotification
import com.example.data.AppSettings
import com.example.data.NotificationCategory
import com.example.data.PaymentMethod
import com.example.data.RewardRedemptionRecord
import com.example.data.RewardTask
import com.example.data.TransactionStatus
import com.example.data.TransactionType
import com.example.data.WalletTransaction
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import com.example.domain.WalletLedgerSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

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

/**
 * Local Room + DataStore cache implementation for Amberly.
 * NEVER seeds demo users, sample balances, sample tasks, sample transactions, or mock rewards.
 * All authoritative financial mutations and catalog records come from Supabase via [SyncingAmberlyRepository].
 */
class LocalAmberlyRepository(
    private val database: AmberlyDatabase,
    private val settingsStore: SettingsStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AmberlyRepository {

    private val walletDao = database.walletDao()
    private val txDao = database.transactionDao()
    private val draftDao = database.surveyDraftDao()
    private val notificationDao = database.notificationDao()
    private val redemptionDao = database.redemptionDao()
    private val taskDao = database.taskProgressDao()

    override val walletFlow: Flow<PersistedWalletData> =
        walletDao.observeSnapshot().map { entity ->
            if (entity == null) {
                PersistedWalletData(
                    ledger = WalletLedgerSnapshot(),
                    completedTasksCount = 0,
                    completedSurveysCount = 0,
                    streakDays = 0,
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

    override val tasksFlow: Flow<List<RewardTask>> = flowOf(emptyList())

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
        // Production rule: never seed demo/sample user data, balances, tasks, or transactions.
    }

    override suspend fun startTask(taskId: String) {
        // Authoritative task lifecycle transitions require an authenticated Supabase session.
    }

    override suspend fun completeTask(taskId: String): LedgerOperationResult<WalletLedgerSnapshot> =
        LedgerOperationResult.ValidationFailed("Sign in and connect to Amberly backend to complete tasks.")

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
    ): LedgerOperationResult<RewardRedemptionRecord> =
        LedgerOperationResult.ValidationFailed("Sign in and connect to Amberly backend to redeem rewards.")

    override suspend fun submitWithdrawal(
        method: PaymentMethod,
        rawAmountInput: String,
        idempotencyKey: String,
        simulateFailure: Boolean,
    ): LedgerOperationResult<WithdrawalExecutionResult> =
        LedgerOperationResult.ValidationFailed("Sign in and connect to Amberly backend to submit withdrawals.")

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
}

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

private fun NotificationEntity.toModel() = AppNotification(
    id = id,
    category = NotificationCategory.entries.firstOrNull { it.name == category } ?: NotificationCategory.ACCOUNT,
    title = title,
    description = description,
    timestamp = timestampLabel,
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
