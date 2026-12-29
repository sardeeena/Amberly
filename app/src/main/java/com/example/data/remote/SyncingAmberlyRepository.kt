package com.example.data.remote

import com.example.data.AppNotification
import com.example.data.AppSettings
import com.example.data.PaymentMethod
import com.example.data.RewardRedemptionRecord
import com.example.data.RewardTask
import com.example.data.WalletTransaction
import com.example.data.local.AmberlyRepository
import com.example.data.local.PersistedSurveyDraft
import com.example.data.local.PersistedWalletData
import com.example.data.local.WithdrawalExecutionResult
import com.example.domain.FinancialCalculator
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import com.example.domain.WalletLedgerSnapshot
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Dual-mode repository:
 * - Always keeps Room + DataStore as the local offline cache for immediate rendering.
 * - When Supabase is configured AND a user session is active, privileged ledger operations
 *   execute through atomic PostgreSQL SECURITY DEFINER RPCs (`complete_task_atomic`,
 *   `redeem_reward_atomic`, `request_withdrawal_atomic`).
 */
class SyncingAmberlyRepository(
    private val local: AmberlyRepository,
    private val client: SupabaseClient?,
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

    override suspend fun ensureSeeded() {
        local.ensureSeeded()
    }

    override suspend fun startTask(taskId: String) {
        local.startTask(taskId)
    }

    override suspend fun completeTask(taskId: String): LedgerOperationResult<WalletLedgerSnapshot> {
        val sb = client
        if (sb != null && hasActiveSession()) {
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
                return LedgerOperationResult.DuplicateIgnored("Task reward already credited on server.")
            }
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
        if (sb != null && hasActiveSession()) {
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
                return LedgerOperationResult.DuplicateIgnored("Duplicate redemption blocked by server.")
            }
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
        if (sb != null && hasActiveSession() && !simulateFailure) {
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
                return LedgerOperationResult.DuplicateIgnored("Duplicate withdrawal blocked by server.")
            }
            // Mirror locally so cached wallet reflects pending state immediately.
            val localResult = local.submitWithdrawal(method, rawAmountInput, idempotencyKey, false)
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
