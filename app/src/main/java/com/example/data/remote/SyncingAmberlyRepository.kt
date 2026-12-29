package com.example.data.remote

import com.example.data.AppNotification
import com.example.data.AppSettings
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
import com.example.data.local.TaskProgressEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.WalletSnapshotEntity
import com.example.data.local.WithdrawalExecutionResult
import com.example.domain.FinancialCalculator
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import com.example.domain.WalletLedgerSnapshot
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Dual-mode repository:
 * - Room + DataStore provide fast offline caching and seamless UI reactivity.
 * - When Supabase is configured AND a user session is active, server reads (`syncFromServer`)
 *   and atomic PostgreSQL RPC writes (`complete_task_atomic`, `redeem_reward_atomic`,
 *   `request_withdrawal_atomic`) act as the source of truth.
 */
class SyncingAmberlyRepository(
    private val local: AmberlyRepository,
    private val client: SupabaseClient?,
    private val database: AmberlyDatabase? = null,
) : AmberlyRepository {

    override val walletFlow: Flow<PersistedWalletData> = local.walletFlow
    override val transactionsFlow: Flow<List<WalletTransaction>> = local.transactionsFlow
    override val tasksFlow: Flow<List<RewardTask>> = local.tasksFlow
    override val surveyDraftsFlow: Flow<Map<String, PersistedSurveyDraft>> = local.surveyDraftsFlow
    override val notificationsFlow: Flow<List<AppNotification>> = local.notificationsFlow
    override val redemptionsFlow: Flow<List<RewardRedemptionRecord>> = local.redemptionsFlow
    override val settingsFlow: Flow<AppSettings> = local.settingsFlow

    private fun hasActiveSession(): Boolean =
        client != null && client.auth.currentUserOrNull() != null

    /**
     * Pulls the authenticated user's profile counters, wallet snapshot, ledger entries,
     * task submissions, and notifications from Supabase into Room cache.
     * Failures never wipe cached local data.
     */
    suspend fun syncFromServer(): Result<Unit> = runCatching {
        val sb = client ?: return@runCatching
        val uid = sb.auth.currentUserOrNull()?.id ?: return@runCatching
        val db = database ?: return@runCatching

        val profile = sb.postgrest.from("profiles")
            .select { filter { eq("id", uid) } }
            .decodeSingleOrNull<ProfileDto>()

        val wallet = sb.postgrest.from("wallet_accounts")
            .select { filter { eq("user_id", uid) } }
            .decodeSingleOrNull<WalletAccountDto>()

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

        val ledger = sb.postgrest.from("wallet_ledger_entries")
            .select {
                filter { eq("user_id", uid) }
                order("created_at", Order.DESCENDING)
                limit(50)
            }
            .decodeList<LedgerEntryDto>()

        val now = System.currentTimeMillis()
        ledger.forEachIndexed { idx, entry ->
            val safeType = TransactionType.entries.firstOrNull { it.name == entry.entryType }?.name ?: TransactionType.TASK.name
            val safeStatus = TransactionStatus.entries.firstOrNull { it.name == entry.status }?.name ?: TransactionStatus.COMPLETED.name
            db.transactionDao().insertIgnore(
                TransactionEntity(
                    id = entry.id,
                    idempotencyKey = entry.idempotencyKey,
                    title = entry.title,
                    subtitle = entry.subtitle,
                    dateLabel = entry.createdAt.take(10).ifBlank { "Synced" },
                    amountCents = entry.amountCents,
                    feeCents = entry.feeCents,
                    pointsDelta = entry.pointsDelta.toInt(),
                    type = safeType,
                    status = safeStatus,
                    createdAtMillis = now - idx,
                ),
            )
        }

        val submissions = sb.postgrest.from("task_submissions")
            .select { filter { eq("user_id", uid) } }
            .decodeList<TaskSubmissionDto>()

        submissions.forEach { sub ->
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

        val remoteNotifications = sb.postgrest.from("notifications")
            .select {
                filter { eq("user_id", uid) }
                order("created_at", Order.DESCENDING)
                limit(40)
            }
            .decodeList<NotificationDto>()

        if (remoteNotifications.isNotEmpty()) {
            db.notificationDao().upsertAll(
                remoteNotifications.mapIndexed { idx, n ->
                    val safeCat = NotificationCategory.entries.firstOrNull { it.name == n.category }?.name
                        ?: NotificationCategory.ACCOUNT.name
                    NotificationEntity(
                        id = n.id,
                        category = safeCat,
                        title = n.title,
                        description = n.description,
                        timestampLabel = n.createdAt.take(10).ifBlank { "Recent" },
                        isUnread = n.isUnread,
                        createdAtMillis = now - idx,
                    )
                },
            )
        }
    }

    /**
     * Submits a real support ticket + initial message to Supabase when authenticated.
     */
    suspend fun submitSupportTicket(subject: String, message: String): Result<String> = runCatching {
        val sb = client ?: error("Supabase is not configured.")
        val uid = sb.auth.currentUserOrNull()?.id ?: error("Sign in to submit a support ticket.")
        val inserted = sb.postgrest.from("support_tickets")
            .insert(
                buildJsonObject {
                    put("user_id", uid)
                    put("subject", subject.trim())
                    put("category", "GENERAL")
                    put("priority", "NORMAL")
                    put("status", "OPEN")
                },
            ) { select() }
            .decodeSingle<SupportTicketDto>()
        val ticketId = inserted.id ?: error("Ticket creation returned no ID.")
        sb.postgrest.from("support_messages").insert(
            buildJsonObject {
                put("ticket_id", ticketId)
                put("sender_id", uid)
                put("is_staff_reply", false)
                put("body", message.trim())
            },
        )
        "Support ticket created (#${ticketId.take(8)})."
    }

    override suspend fun ensureSeeded() {
        local.ensureSeeded()
    }

    override suspend fun startTask(taskId: String) {
        local.startTask(taskId)
    }

    override suspend fun completeTask(taskId: String): LedgerOperationResult<WalletLedgerSnapshot> {
        val sb = client
        if (sb != null) {
            if (!hasActiveSession()) {
                return LedgerOperationResult.ValidationFailed(
                    "Sign in to your Amberly account to complete tasks and earn rewards.",
                )
            }
            val rpcResult = runCatching {
                sb.postgrest.rpc(
                    function = "complete_task_atomic",
                    parameters = buildJsonObject {
                        put("p_task_id", taskId)
                        put("p_idempotency_key", "task_${sb.auth.currentUserOrNull()?.id}_$taskId")
                    },
                ).decodeAs<JsonObject>()
            }
            if (rpcResult.isFailure) {
                return LedgerOperationResult.ValidationFailed(
                    rpcResult.exceptionOrNull()?.message ?: "Unable to verify task completion on server.",
                )
            }
            val status = rpcResult.getOrNull()?.get("status")?.jsonPrimitive?.contentOrNull
            if (status == "DUPLICATE_IGNORED") {
                syncFromServer()
                return LedgerOperationResult.DuplicateIgnored("Task reward already credited on server.")
            }
            val localResult = local.completeTask(taskId)
            syncFromServer()
            return localResult
        }
        return local.completeTask(taskId)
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
        val sb = client
        if (sb != null) {
            if (!hasActiveSession()) {
                return LedgerOperationResult.ValidationFailed(
                    "Sign in to your Amberly account to redeem rewards.",
                )
            }
            val rpcResult = runCatching {
                sb.postgrest.rpc(
                    function = "redeem_reward_atomic",
                    parameters = buildJsonObject {
                        put("p_reward_id", rewardId)
                        put("p_idempotency_key", idempotencyKey)
                    },
                ).decodeAs<JsonObject>()
            }
            if (rpcResult.isFailure) {
                return LedgerOperationResult.ValidationFailed(
                    rpcResult.exceptionOrNull()?.message ?: "Server rejected redemption.",
                )
            }
            val status = rpcResult.getOrNull()?.get("status")?.jsonPrimitive?.contentOrNull
            if (status == "DUPLICATE_IGNORED") {
                syncFromServer()
                return LedgerOperationResult.DuplicateIgnored("Duplicate redemption blocked by server.")
            }
            val localResult = local.redeemReward(rewardId, idempotencyKey)
            syncFromServer()
            return localResult
        }
        return local.redeemReward(rewardId, idempotencyKey)
    }

    override suspend fun submitWithdrawal(
        method: PaymentMethod,
        rawAmountInput: String,
        idempotencyKey: String,
        simulateFailure: Boolean,
    ): LedgerOperationResult<WithdrawalExecutionResult> {
        val sb = client
        if (sb != null) {
            if (!simulateFailure) {
                if (!hasActiveSession()) {
                    return LedgerOperationResult.ValidationFailed(
                        "Sign in to your Amberly account to submit a withdrawal request.",
                    )
                }
                val amountCents = FinancialCalculator.parseUsdToCents(rawAmountInput)
                    ?: return LedgerOperationResult.ValidationFailed("Enter a valid positive amount.")
                val rpcResult = runCatching {
                    sb.postgrest.rpc(
                        function = "request_withdrawal_atomic",
                        parameters = buildJsonObject {
                            put("p_method_id", method.id)
                            put("p_method_name", method.name)
                            put("p_amount_cents", amountCents)
                            put("p_idempotency_key", idempotencyKey)
                        },
                    ).decodeAs<JsonObject>()
                }
                if (rpcResult.isFailure) {
                    return LedgerOperationResult.ValidationFailed(
                        rpcResult.exceptionOrNull()?.message ?: "Withdrawal request rejected by server.",
                    )
                }
                val body = rpcResult.getOrNull()
                val status = body?.get("status")?.jsonPrimitive?.contentOrNull
                if (status == "DUPLICATE_IGNORED") {
                    syncFromServer()
                    return LedgerOperationResult.DuplicateIgnored("Duplicate withdrawal blocked by server.")
                }
                val localResult = local.submitWithdrawal(method, rawAmountInput, idempotencyKey, false)
                syncFromServer()
                if (localResult is LedgerOperationResult.Success) {
                    val serverRef = body?.get("reference_code")?.jsonPrimitive?.contentOrNull
                    val serverFee = body?.get("fee_cents")?.jsonPrimitive?.longOrNull
                    return LedgerOperationResult.Success(
                        localResult.value.copy(
                            referenceCode = serverRef ?: localResult.value.referenceCode,
                            feeCents = serverFee ?: localResult.value.feeCents,
                        ),
                    )
                }
                return localResult
            }
        }
        return local.submitWithdrawal(method, rawAmountInput, idempotencyKey, simulateFailure)
    }

    override suspend fun markNotificationRead(id: String) {
        val sb = client
        if (sb != null && hasActiveSession()) {
            runCatching {
                sb.postgrest.from("notifications").update(
                    buildJsonObject { put("is_unread", false) },
                ) { filter { eq("id", id) } }
            }
        }
        local.markNotificationRead(id)
    }

    override suspend fun markAllNotificationsRead() {
        val sb = client
        if (sb != null && hasActiveSession()) {
            val uid = sb.auth.currentUserOrNull()?.id
            if (uid != null) {
                runCatching {
                    sb.postgrest.from("notifications").update(
                        buildJsonObject { put("is_unread", false) },
                    ) { filter { eq("user_id", uid) } }
                }
            }
        }
        local.markAllNotificationsRead()
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        local.updateSettings(transform)
    }
}
