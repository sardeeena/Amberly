package com.example.data.remote

import androidx.room.withTransaction
import com.example.data.AppNotification
import com.example.data.AppSettings
import com.example.data.MockRepository
import com.example.data.NotificationCategory
import com.example.data.PaymentMethod
import com.example.data.RewardRedemptionRecord
import com.example.data.RewardTask
import com.example.data.TransactionStatus
import com.example.data.TransactionType
import com.example.data.WalletTransaction
import com.example.data.local.AmberlyDatabase
import com.example.data.local.AmberlyRepository
import com.example.data.local.NotificationEntity
import com.example.data.local.PersistedSurveyDraft
import com.example.data.local.PersistedWalletData
import com.example.data.local.RedemptionEntity
import com.example.data.local.TaskProgressEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.WalletSnapshotEntity
import com.example.data.local.WithdrawalExecutionResult
import com.example.domain.FinancialCalculator
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import com.example.domain.WalletLedgerSnapshot
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Dual-mode repository with strict cloud/local separation:
 * - When Supabase is NOT configured (`remote == null`): explicitly offline local Room + DataStore mode.
 * - When Supabase IS configured (`remote != null`): Supabase is the sole financial source of truth.
 *   * Financial RPCs (`complete_task_atomic`, `redeem_reward_atomic`, `request_withdrawal_atomic`)
 *     NEVER trigger a second local Room financial mutation after succeeding.
 *   * Failed or unauthenticated RPCs NEVER fall back to local financial mutations.
 *   * Timeout / uncertain RPC outcomes are reconciled by idempotency key before returning a result.
 *   * `syncFromServer()` reconciles authoritative server state into Room safely (updating mutable
 *     fields without dropping status changes or duplicating idempotency keys).
 */
class SyncingAmberlyRepository internal constructor(
    private val local: AmberlyRepository,
    private val remoteDataSource: AmberlyRemoteDataSource?,
    private val database: AmberlyDatabase? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AmberlyRepository {

    private val remote: AmberlyRemoteDataSource? get() = remoteDataSource

    constructor(
        local: AmberlyRepository,
        client: SupabaseClient?,
        database: AmberlyDatabase? = null,
    ) : this(
        local = local,
        remoteDataSource = client?.let { SupabaseAmberlyRemoteDataSource(it) },
        database = database,
        clock = { System.currentTimeMillis() },
    )

    override val walletFlow: Flow<PersistedWalletData> = local.walletFlow
    override val transactionsFlow: Flow<List<WalletTransaction>> = local.transactionsFlow
    override val tasksFlow: Flow<List<RewardTask>> = local.tasksFlow
    override val surveyDraftsFlow: Flow<Map<String, PersistedSurveyDraft>> = local.surveyDraftsFlow
    override val notificationsFlow: Flow<List<AppNotification>> = local.notificationsFlow
    override val redemptionsFlow: Flow<List<RewardRedemptionRecord>> = local.redemptionsFlow
    override val settingsFlow: Flow<AppSettings> = local.settingsFlow

    val isCloudConfigured: Boolean get() = remote != null

    private fun activeUserId(): String? = remote?.currentUserId()

    /**
     * Pulls the authenticated user's authoritative profile counters, wallet snapshot, ledger entries,
     * task submissions, reward redemptions, and notifications from Supabase into Room cache.
     *
     * Ledger synchronization rules:
     * - Existing row with same server `id`: updates ONLY mutable fields (`status`, `subtitle`, `dateLabel`),
     *   preserving immutable identity, type, amount, fee, points delta, and timestamp.
     * - Existing row with same `idempotencyKey` but a different stale/synthetic local `id`: atomically
     *   replaces it with the authoritative server record.
     * - Missing row: inserts the authoritative server record using parsed server `created_at`.
     * Failures never wipe cached local data.
     */
    suspend fun syncFromServer(): Result<Unit> = runCatching {
        val r = remote ?: return@runCatching
        val uid = r.currentUserId() ?: return@runCatching
        val db = database ?: return@runCatching

        val payload = r.fetchSyncPayload(uid)
        val now = clock()

        db.withTransaction {
            val wallet = payload.wallet
            val profile = payload.profile
            if (wallet != null) {
                db.walletDao().upsertSnapshot(
                    WalletSnapshotEntity(
                        id = 1,
                        availablePoints = wallet.availablePoints.toInt(),
                        lifetimePoints = wallet.lifetimePoints.toInt(),
                        pendingPoints = wallet.pendingPoints.toInt(),
                        redeemedPoints = wallet.redeemedPoints.toInt(),
                        availableCashCents = wallet.availableCashCents,
                        pendingCashCents = wallet.pendingCashCents,
                        lifetimeEarningsCents = wallet.lifetimeEarningsCents,
                        totalFeesCents = wallet.totalFeesCents,
                        completedWithdrawalsCents = wallet.completedWithdrawalsCents,
                        pendingWithdrawalsCents = wallet.pendingWithdrawalsCents,
                        failedWithdrawalsCents = wallet.failedWithdrawalsCents,
                        completedTasksCount = profile?.completedTasksCount ?: 0,
                        completedSurveysCount = profile?.completedSurveysCount ?: 0,
                        streakDays = profile?.streakDays ?: 0,
                        withdrawalSequence = wallet.withdrawalSequence,
                    ),
                )
            }

            val txDao = db.transactionDao()
            payload.ledger.forEachIndexed { idx, entry ->
                val safeType = mapEntryType(entry.entryType).name
                val safeStatus = mapServerTransactionStatus(entry.status).name
                val dateLabel = entry.createdAt.take(10).ifBlank { "Synced" }
                val parsedCreatedAt = parseIsoTimestampMillis(entry.createdAt) ?: (now - idx)

                val existingById = txDao.getById(entry.id)
                val existingByKey = txDao.getByIdempotencyKey(entry.idempotencyKey)

                when {
                    existingById != null -> {
                        // Preserve immutable identity, type, amount, fee, pointsDelta, and createdAtMillis;
                        // update only legitimately mutable server fields.
                        txDao.updateMutableFields(
                            id = existingById.id,
                            newStatus = safeStatus,
                            newSubtitle = entry.subtitle,
                            newDateLabel = dateLabel,
                        )
                    }
                    existingByKey != null -> {
                        // Reconcile a stale/synthetic local row sharing the same idempotencyKey with the
                        // authoritative server record.
                        txDao.deleteById(existingByKey.id)
                        txDao.insertStrict(
                            TransactionEntity(
                                id = entry.id,
                                idempotencyKey = entry.idempotencyKey,
                                title = entry.title,
                                subtitle = entry.subtitle,
                                dateLabel = dateLabel,
                                amountCents = entry.amountCents,
                                feeCents = entry.feeCents,
                                pointsDelta = entry.pointsDelta.toInt(),
                                type = safeType,
                                status = safeStatus,
                                createdAtMillis = parsedCreatedAt,
                            ),
                        )
                    }
                    else -> {
                        txDao.insertStrict(
                            TransactionEntity(
                                id = entry.id,
                                idempotencyKey = entry.idempotencyKey,
                                title = entry.title,
                                subtitle = entry.subtitle,
                                dateLabel = dateLabel,
                                amountCents = entry.amountCents,
                                feeCents = entry.feeCents,
                                pointsDelta = entry.pointsDelta.toInt(),
                                type = safeType,
                                status = safeStatus,
                                createdAtMillis = parsedCreatedAt,
                            ),
                        )
                    }
                }
            }

            payload.submissions.forEach { sub ->
                db.taskProgressDao().upsert(
                    TaskProgressEntity(
                        taskId = sub.taskId,
                        lifecycleStatus = sub.status,
                        progressPercent = sub.progressPercent,
                        rewardCredited = sub.rewardCredited,
                        updatedAtMillis = now,
                    ),
                )
            }

            val redemptionDao = db.redemptionDao()
            val catalogById = MockRepository.initialRewards.associateBy { it.id }
            payload.redemptions.forEachIndexed { idx, red ->
                val catalog = catalogById[red.rewardId]
                val existing = redemptionDao.getByIdempotencyKey(red.idempotencyKey)
                if (existing != null && existing.id != red.id) {
                    redemptionDao.deleteById(existing.id)
                }
                redemptionDao.upsert(
                    RedemptionEntity(
                        id = red.id,
                        idempotencyKey = red.idempotencyKey,
                        rewardId = red.rewardId,
                        title = catalog?.title ?: existing?.title ?: red.rewardId,
                        provider = catalog?.provider ?: existing?.provider ?: "Amberly",
                        pointsSpent = red.pointsSpent,
                        cashConvertedCents = red.cashConvertedCents,
                        dateLabel = red.createdAt.take(10).ifBlank { "Synced" },
                        createdAtMillis = parseIsoTimestampMillis(red.createdAt) ?: (now - idx),
                    ),
                )
            }

            if (payload.notifications.isNotEmpty()) {
                db.notificationDao().upsertAll(
                    payload.notifications.mapIndexed { idx, n ->
                        val safeCat = NotificationCategory.entries.firstOrNull { it.name == n.category }?.name
                            ?: NotificationCategory.ACCOUNT.name
                        NotificationEntity(
                            id = n.id,
                            category = safeCat,
                            title = n.title,
                            description = n.description,
                            timestampLabel = n.createdAt.take(10).ifBlank { "Recent" },
                            isUnread = n.isUnread,
                            createdAtMillis = parseIsoTimestampMillis(n.createdAt) ?: (now - idx),
                        )
                    },
                )
            }
        }
    }

    /**
     * Submits a support ticket and its initial message atomically via the transactional
     * `create_support_ticket_atomic` PostgreSQL RPC (no orphaned empty tickets).
     */
    suspend fun submitSupportTicket(
        subject: String,
        message: String,
        category: String = "GENERAL",
        priority: String = "NORMAL",
    ): Result<String> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        if (r.currentUserId() == null) error("Sign in to submit a support ticket.")

        val cleanSubject = subject.trim()
        val cleanMessage = message.trim()
        if (cleanSubject.isEmpty()) error("Please enter a subject.")
        if (cleanMessage.isEmpty()) error("Please enter a message.")

        val response = r.callCreateSupportTicketAtomic(
            subject = cleanSubject,
            message = cleanMessage,
            category = category,
            priority = priority,
        )
        val status = response["status"]?.jsonPrimitive?.contentOrNull
        if (status != "CREATED") {
            error("Support ticket creation did not return a confirmed status.")
        }
        val ticketId = response["ticket_id"]?.jsonPrimitive?.contentOrNull
            ?: error("Support ticket creation returned no ticket ID.")
        val messageId = response["message_id"]?.jsonPrimitive?.contentOrNull
            ?: error("Support ticket creation returned no message ID.")
        "Support ticket created (#${ticketId.take(8)}, msg #${messageId.take(6)})."
    }

    override suspend fun ensureSeeded() {
        local.ensureSeeded()
    }

    override suspend fun startTask(taskId: String) {
        local.startTask(taskId)
    }

    override suspend fun completeTask(taskId: String): LedgerOperationResult<WalletLedgerSnapshot> {
        val r = remote ?: return local.completeTask(taskId)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to complete tasks and earn rewards.",
        )
        val idempotencyKey = "task_${uid}_$taskId"

        val rpcResult = runCatching {
            r.callCompleteTaskAtomic(taskId = taskId, idempotencyKey = idempotencyKey)
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching {
                    r.findLedgerEntryByIdempotencyKey(uid, idempotencyKey)
                }.getOrNull()
                if (reconciled != null) {
                    syncFromServer()
                    val snapshot = currentCachedLedgerSnapshot()
                    return LedgerOperationResult.Success(snapshot)
                }
                return LedgerOperationResult.PendingReconciliation(
                    message = "Connection timed out before confirmation. Refresh your wallet to verify whether this task was already credited before retrying.",
                    idempotencyKey = idempotencyKey,
                )
            }
            return LedgerOperationResult.ValidationFailed(
                error?.message ?: "Unable to verify task completion on server.",
            )
        }

        val body = rpcResult.getOrThrow()
        val status = body["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                syncFromServer()
                LedgerOperationResult.DuplicateIgnored("Task reward already credited on server.")
            }
            "SUCCESS" -> {
                // Never invoke local.completeTask() in cloud mode — synchronize authoritative state only.
                val syncResult = syncFromServer()
                val baseSnapshot = currentCachedLedgerSnapshot()
                val authoritativeSnapshot = if (syncResult.isSuccess) {
                    baseSnapshot
                } else {
                    val awardedPoints = body["points_awarded"]?.jsonPrimitive?.intOrNull ?: 0
                    val awardedCash = body["cash_cents_awarded"]?.jsonPrimitive?.longOrNull ?: 0L
                    baseSnapshot.copy(
                        availablePoints = baseSnapshot.availablePoints + awardedPoints,
                        lifetimePoints = baseSnapshot.lifetimePoints + awardedPoints,
                        availableCashCents = baseSnapshot.availableCashCents + awardedCash,
                        lifetimeEarningsCents = baseSnapshot.lifetimeEarningsCents + awardedCash,
                    )
                }
                LedgerOperationResult.Success(authoritativeSnapshot)
            }
            else -> LedgerOperationResult.ValidationFailed(
                "Server returned an unrecognized task status (${status ?: "missing"}).",
            )
        }
    }

    override suspend fun saveSurveyDraft(taskId: String, stepIndex: Int, answers: SurveyDraftAnswers) {
        local.saveSurveyDraft(taskId, stepIndex, answers)
    }

    override suspend fun clearSurveyDraft(taskId: String) {
        local.clearSurveyDraft(taskId)
    }

    override suspend fun redeemReward(
        rewardId: String,
        idempotencyKey: String,
    ): LedgerOperationResult<RewardRedemptionRecord> {
        val r = remote ?: return local.redeemReward(rewardId, idempotencyKey)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to redeem rewards.",
        )

        val rpcResult = runCatching {
            r.callRedeemRewardAtomic(rewardId = rewardId, idempotencyKey = idempotencyKey)
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching {
                    r.findRedemptionByIdempotencyKey(uid, idempotencyKey)
                }.getOrNull()
                if (reconciled != null) {
                    syncFromServer()
                    val catalog = MockRepository.initialRewards.firstOrNull { it.id == rewardId }
                    return LedgerOperationResult.Success(
                        RewardRedemptionRecord(
                            id = reconciled.id,
                            rewardId = reconciled.rewardId,
                            title = catalog?.title ?: rewardId,
                            provider = catalog?.provider ?: "Amberly",
                            pointsSpent = reconciled.pointsSpent,
                            cashConvertedCents = reconciled.cashConvertedCents,
                            dateLabel = reconciled.createdAt.take(10).ifBlank { "Synced" },
                            createdAtMillis = parseIsoTimestampMillis(reconciled.createdAt) ?: clock(),
                        ),
                    )
                }
                return LedgerOperationResult.PendingReconciliation(
                    message = "Redemption status could not be confirmed yet. Refresh your wallet before trying again.",
                    idempotencyKey = idempotencyKey,
                )
            }
            val msg = error?.message ?: "Server rejected redemption."
            if (msg.contains("insufficient", ignoreCase = true)) {
                return LedgerOperationResult.InsufficientBalance(
                    availableLabel = "${currentCachedLedgerSnapshot().availablePoints} pts",
                    requiredLabel = "Required",
                    message = msg,
                )
            }
            return LedgerOperationResult.ValidationFailed(msg)
        }

        val body = rpcResult.getOrThrow()
        val status = body["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                syncFromServer()
                LedgerOperationResult.DuplicateIgnored("Duplicate redemption blocked by server.")
            }
            "SUCCESS" -> {
                // Never invoke local.redeemReward() in cloud mode — synchronize authoritative state only.
                syncFromServer()
                val catalog = MockRepository.initialRewards.firstOrNull { it.id == rewardId }
                val redemptionId = body["redemption_id"]?.jsonPrimitive?.contentOrNull
                    ?: return LedgerOperationResult.ValidationFailed("Server redemption response missing redemption_id.")
                val pointsSpent = body["points_spent"]?.jsonPrimitive?.intOrNull
                    ?: catalog?.requiredPoints
                    ?: 0
                val cashConvertedCents = body["cash_converted_cents"]?.jsonPrimitive?.longOrNull ?: 0L
                LedgerOperationResult.Success(
                    RewardRedemptionRecord(
                        id = redemptionId,
                        rewardId = rewardId,
                        title = catalog?.title ?: rewardId,
                        provider = catalog?.provider ?: "Amberly",
                        pointsSpent = pointsSpent,
                        cashConvertedCents = cashConvertedCents,
                        dateLabel = "Just now",
                        createdAtMillis = clock(),
                    ),
                )
            }
            else -> LedgerOperationResult.ValidationFailed(
                "Server returned an unrecognized redemption status (${status ?: "missing"}).",
            )
        }
    }

    override suspend fun submitWithdrawal(
        method: PaymentMethod,
        rawAmountInput: String,
        idempotencyKey: String,
        simulateFailure: Boolean,
    ): LedgerOperationResult<WithdrawalExecutionResult> {
        val r = remote ?: return local.submitWithdrawal(method, rawAmountInput, idempotencyKey, simulateFailure)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to submit a withdrawal request.",
        )

        val amountCents = FinancialCalculator.parseUsdToCents(rawAmountInput)
            ?: return LedgerOperationResult.ValidationFailed("Enter a valid positive amount.")

        // In cloud mode, previewing a simulated failure MUST NOT bypass authentication or mutate
        // local Room balances, transaction history, or withdrawal sequence counters.
        if (simulateFailure) {
            return LedgerOperationResult.Success(
                WithdrawalExecutionResult(
                    referenceCode = "SIM-PREVIEW",
                    amountCents = amountCents,
                    feeCents = 0L,
                    methodName = method.name,
                    simulatedFailure = true,
                ),
            )
        }

        val rpcResult = runCatching {
            r.callRequestWithdrawalAtomic(
                methodId = method.id,
                methodName = method.name,
                amountCents = amountCents,
                idempotencyKey = idempotencyKey,
            )
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching {
                    r.findWithdrawalByIdempotencyKey(uid, idempotencyKey)
                }.getOrNull()
                if (reconciled != null) {
                    syncFromServer()
                    return LedgerOperationResult.Success(
                        WithdrawalExecutionResult(
                            referenceCode = reconciled.referenceCode,
                            amountCents = reconciled.amountCents,
                            feeCents = reconciled.feeCents,
                            methodName = reconciled.methodName,
                            simulatedFailure = reconciled.status == "FAILED" || reconciled.status == "REJECTED",
                        ),
                    )
                }
                return LedgerOperationResult.PendingReconciliation(
                    message = "Withdrawal status could not be confirmed yet. Refresh your wallet before retrying so this request is not duplicated.",
                    idempotencyKey = idempotencyKey,
                )
            }
            val msg = error?.message ?: "Withdrawal request rejected by server."
            if (msg.contains("insufficient", ignoreCase = true)) {
                return LedgerOperationResult.InsufficientBalance(
                    availableLabel = "$${currentCachedLedgerSnapshot().availableCashCents / 100}",
                    requiredLabel = rawAmountInput,
                    message = msg,
                )
            }
            return LedgerOperationResult.ValidationFailed(msg)
        }

        val body = rpcResult.getOrThrow()
        val status = body["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                syncFromServer()
                LedgerOperationResult.DuplicateIgnored("Duplicate withdrawal blocked by server.")
            }
            "SUCCESS" -> {
                val serverRef = body["reference_code"]?.jsonPrimitive?.contentOrNull
                    ?: return LedgerOperationResult.ValidationFailed("Server withdrawal response missing reference_code.")
                val serverAmount = body["amount_cents"]?.jsonPrimitive?.longOrNull ?: amountCents
                val serverFee = body["fee_cents"]?.jsonPrimitive?.longOrNull ?: 0L
                // Never invoke local.submitWithdrawal() in cloud mode — synchronize authoritative state only.
                syncFromServer()
                LedgerOperationResult.Success(
                    WithdrawalExecutionResult(
                        referenceCode = serverRef,
                        amountCents = serverAmount,
                        feeCents = serverFee,
                        methodName = method.name,
                        simulatedFailure = false,
                    ),
                )
            }
            else -> LedgerOperationResult.ValidationFailed(
                "Server returned an unrecognized withdrawal status (${status ?: "missing"}).",
            )
        }
    }

    override suspend fun markNotificationRead(id: String) {
        val r = remote
        if (r != null && activeUserId() != null) {
            runCatching { r.markNotificationRead(id) }
        }
        local.markNotificationRead(id)
    }

    override suspend fun markAllNotificationsRead() {
        val r = remote
        val uid = activeUserId()
        if (r != null && uid != null) {
            runCatching { r.markAllNotificationsRead(uid) }
        }
        local.markAllNotificationsRead()
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        local.updateSettings(transform)
    }

    private suspend fun currentCachedLedgerSnapshot(): WalletLedgerSnapshot =
        local.walletFlow.firstOrNull()?.ledger ?: WalletLedgerSnapshot()

    companion object {
        internal fun isUncertainOutcome(error: Throwable?): Boolean {
            if (error == null) return false
            if (error is TimeoutCancellationException ||
                error is SocketTimeoutException ||
                error is InterruptedIOException ||
                error is IOException
            ) {
                return true
            }
            val msg = error.message.orEmpty().lowercase(Locale.US)
            return msg.contains("timeout") ||
                msg.contains("timed out") ||
                msg.contains("connection reset") ||
                msg.contains("connection abort") ||
                msg.contains("unexpected end of stream") ||
                msg.contains("broken pipe")
        }

        internal fun mapEntryType(raw: String): TransactionType =
            TransactionType.entries.firstOrNull { it.name == raw.uppercase(Locale.US) } ?: TransactionType.TASK

        internal fun mapServerTransactionStatus(raw: String): TransactionStatus =
            when (raw.uppercase(Locale.US)) {
                "COMPLETED", "APPROVED", "APPROVED_SIMULATED" -> TransactionStatus.COMPLETED
                "PENDING", "UNDER_REVIEW", "IN_PROGRESS" -> TransactionStatus.PENDING
                "FAILED", "REJECTED", "REVERSED", "CANCELLED" -> TransactionStatus.FAILED
                else -> TransactionStatus.PENDING
            }

        internal fun parseIsoTimestampMillis(raw: String): Long? {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) return null
            // PostgreSQL timestamptz may emit microsecond precision (.123456+00:00); normalize to millis.
            val normalized = cleaned
                .replace(Regex("\\.(\\d{3})\\d+"), ".$1")
                .let { if (it.endsWith("+00:00")) it.removeSuffix("+00:00") + "Z" else it }
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd",
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                        isLenient = false
                    }.parse(normalized)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return null
        }
    }
}
