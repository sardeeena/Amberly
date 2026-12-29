package com.example.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ServerSyncPayload(
    val profile: ProfileDto?,
    val wallet: WalletAccountDto?,
    val ledger: List<LedgerEntryDto>,
    val submissions: List<TaskSubmissionDto>,
    val redemptions: List<RewardRedemptionDto>,
    val notifications: List<NotificationDto>,
)

/**
 * Abstraction over Supabase remote operations so SyncingAmberlyRepository can be tested
 * deterministically without live credentials or silent local fallbacks.
 */
interface AmberlyRemoteDataSource {
    fun currentUserId(): String?

    suspend fun fetchSyncPayload(userId: String): ServerSyncPayload

    suspend fun findLedgerEntryByIdempotencyKey(userId: String, idempotencyKey: String): LedgerEntryDto?

    suspend fun findWithdrawalByIdempotencyKey(userId: String, idempotencyKey: String): WithdrawalRequestDto?

    suspend fun findRedemptionByIdempotencyKey(userId: String, idempotencyKey: String): RewardRedemptionDto?

    suspend fun callCompleteTaskAtomic(taskId: String, idempotencyKey: String): JsonObject

    suspend fun callRedeemRewardAtomic(rewardId: String, idempotencyKey: String): JsonObject

    suspend fun callRequestWithdrawalAtomic(
        methodId: String,
        methodName: String,
        amountCents: Long,
        idempotencyKey: String,
    ): JsonObject

    suspend fun callCreateSupportTicketAtomic(
        subject: String,
        message: String,
        category: String = "GENERAL",
        priority: String = "NORMAL",
    ): JsonObject

    suspend fun markNotificationRead(id: String)

    suspend fun markAllNotificationsRead(userId: String)
}

class SupabaseAmberlyRemoteDataSource(
    private val client: SupabaseClient,
) : AmberlyRemoteDataSource {

    override fun currentUserId(): String? = client.auth.currentUserOrNull()?.id

    override suspend fun fetchSyncPayload(userId: String): ServerSyncPayload {
        val profile = client.postgrest.from("profiles")
            .select { filter { eq("id", userId) } }
            .decodeSingleOrNull<ProfileDto>()

        val wallet = client.postgrest.from("wallet_accounts")
            .select { filter { eq("user_id", userId) } }
            .decodeSingleOrNull<WalletAccountDto>()

        val ledger = client.postgrest.from("wallet_ledger_entries")
            .select {
                filter { eq("user_id", userId) }
                order("created_at", Order.DESCENDING)
                limit(50)
            }
            .decodeList<LedgerEntryDto>()

        val submissions = client.postgrest.from("task_submissions")
            .select { filter { eq("user_id", userId) } }
            .decodeList<TaskSubmissionDto>()

        val redemptions = client.postgrest.from("reward_redemptions")
            .select {
                filter { eq("user_id", userId) }
                order("created_at", Order.DESCENDING)
                limit(50)
            }
            .decodeList<RewardRedemptionDto>()

        val notifications = client.postgrest.from("notifications")
            .select {
                filter { eq("user_id", userId) }
                order("created_at", Order.DESCENDING)
                limit(40)
            }
            .decodeList<NotificationDto>()

        return ServerSyncPayload(
            profile = profile,
            wallet = wallet,
            ledger = ledger,
            submissions = submissions,
            redemptions = redemptions,
            notifications = notifications,
        )
    }

    override suspend fun findLedgerEntryByIdempotencyKey(
        userId: String,
        idempotencyKey: String,
    ): LedgerEntryDto? = client.postgrest.from("wallet_ledger_entries")
        .select {
            filter {
                eq("user_id", userId)
                eq("idempotency_key", idempotencyKey)
            }
        }
        .decodeSingleOrNull<LedgerEntryDto>()

    override suspend fun findWithdrawalByIdempotencyKey(
        userId: String,
        idempotencyKey: String,
    ): WithdrawalRequestDto? = client.postgrest.from("withdrawal_requests")
        .select {
            filter {
                eq("user_id", userId)
                eq("idempotency_key", idempotencyKey)
            }
        }
        .decodeSingleOrNull<WithdrawalRequestDto>()

    override suspend fun findRedemptionByIdempotencyKey(
        userId: String,
        idempotencyKey: String,
    ): RewardRedemptionDto? = client.postgrest.from("reward_redemptions")
        .select {
            filter {
                eq("user_id", userId)
                eq("idempotency_key", idempotencyKey)
            }
        }
        .decodeSingleOrNull<RewardRedemptionDto>()

    override suspend fun callCompleteTaskAtomic(
        taskId: String,
        idempotencyKey: String,
    ): JsonObject = client.postgrest.rpc(
        function = "complete_task_atomic",
        parameters = buildJsonObject {
            put("p_task_id", taskId)
            put("p_idempotency_key", idempotencyKey)
        },
    ).decodeAs<JsonObject>()

    override suspend fun callRedeemRewardAtomic(
        rewardId: String,
        idempotencyKey: String,
    ): JsonObject = client.postgrest.rpc(
        function = "redeem_reward_atomic",
        parameters = buildJsonObject {
            put("p_reward_id", rewardId)
            put("p_idempotency_key", idempotencyKey)
        },
    ).decodeAs<JsonObject>()

    override suspend fun callRequestWithdrawalAtomic(
        methodId: String,
        methodName: String,
        amountCents: Long,
        idempotencyKey: String,
    ): JsonObject = client.postgrest.rpc(
        function = "request_withdrawal_atomic",
        parameters = buildJsonObject {
            put("p_method_id", methodId)
            put("p_method_name", methodName)
            put("p_amount_cents", amountCents)
            put("p_idempotency_key", idempotencyKey)
        },
    ).decodeAs<JsonObject>()

    override suspend fun callCreateSupportTicketAtomic(
        subject: String,
        message: String,
        category: String,
        priority: String,
    ): JsonObject = client.postgrest.rpc(
        function = "create_support_ticket_atomic",
        parameters = buildJsonObject {
            put("p_subject", subject.trim())
            put("p_message", message.trim())
            put("p_category", category)
            put("p_priority", priority)
        },
    ).decodeAs<JsonObject>()

    override suspend fun markNotificationRead(id: String) {
        client.postgrest.from("notifications").update(
            buildJsonObject { put("is_unread", false) },
        ) { filter { eq("id", id) } }
    }

    override suspend fun markAllNotificationsRead(userId: String) {
        client.postgrest.from("notifications").update(
            buildJsonObject { put("is_unread", false) },
        ) { filter { eq("user_id", userId) } }
    }
}
