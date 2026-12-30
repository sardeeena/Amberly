package com.example.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.map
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
    val tasks: List<AdminTaskDto> = emptyList(),
    val surveys: List<AdminSurveyDto> = emptyList(),
    val surveyQuestions: List<AdminSurveyQuestionDto> = emptyList(),
    val rewards: List<AdminRewardDto> = emptyList(),
    val platformSettings: PlatformSettingsDto? = null,
    val supportTickets: List<SupportTicketDto> = emptyList(),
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

    suspend fun callSubmitSurveyAtomic(
        surveyId: String,
        answers: JsonObject,
        idempotencyKey: String,
    ): JsonObject = error("Survey submission RPC not implemented")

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

    suspend fun fetchMySupportTickets(userId: String): List<SupportTicketDto> = emptyList()

    suspend fun fetchMyTicketMessages(ticketId: String): List<SupportMessageDto> = emptyList()

    suspend fun callReplySupportTicketUser(ticketId: String, body: String): JsonObject =
        error("Support reply RPC not implemented")

    suspend fun callUpdateMyProfile(fullName: String): JsonObject =
        error("Profile update RPC not implemented")

    suspend fun callRequestAccountDeletion(reason: String): JsonObject =
        error("Account deletion request RPC not implemented")

    suspend fun markNotificationRead(id: String)

    suspend fun markAllNotificationsRead(userId: String)

    suspend fun fetchPublishedCatalog(): ServerSyncPayload = ServerSyncPayload(
        profile = null,
        wallet = null,
        ledger = emptyList(),
        submissions = emptyList(),
        redemptions = emptyList(),
        notifications = emptyList(),
    )

    fun observeUserRealtimeTables(userId: String): Flow<String> = emptyFlow()

    suspend fun unsubscribeRealtime() {}
}

class SupabaseAmberlyRemoteDataSource(
    private val client: SupabaseClient,
) : AmberlyRemoteDataSource {

    private var activeChannelName: String? = null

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

        val tasks = runCatching {
            client.postgrest.from("tasks")
                .select { filter { eq("status", "PUBLISHED") } }
                .decodeList<AdminTaskDto>()
        }.getOrDefault(emptyList())

        val surveys = runCatching {
            client.postgrest.from("surveys")
                .select { filter { eq("status", "PUBLISHED") } }
                .decodeList<AdminSurveyDto>()
        }.getOrDefault(emptyList())

        val surveyQuestions = if (surveys.isNotEmpty()) {
            runCatching {
                client.postgrest.from("survey_questions")
                    .select { order("position", Order.ASCENDING) }
                    .decodeList<AdminSurveyQuestionDto>()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val rewards = runCatching {
            client.postgrest.from("rewards_catalog")
                .select { filter { eq("is_available", true) } }
                .decodeList<AdminRewardDto>()
        }.getOrDefault(emptyList())

        val platformSettings = runCatching {
            client.postgrest.from("platform_settings")
                .select { filter { eq("id", 1) } }
                .decodeSingleOrNull<PlatformSettingsDto>()
        }.getOrNull()

        val supportTickets = runCatching {
            fetchMySupportTickets(userId)
        }.getOrDefault(emptyList())

        return ServerSyncPayload(
            profile = profile,
            wallet = wallet,
            ledger = ledger,
            submissions = submissions,
            redemptions = redemptions,
            notifications = notifications,
            tasks = tasks,
            surveys = surveys,
            surveyQuestions = surveyQuestions,
            rewards = rewards,
            platformSettings = platformSettings,
            supportTickets = supportTickets,
        )
    }

    override suspend fun fetchPublishedCatalog(): ServerSyncPayload {
        val tasks = runCatching {
            client.postgrest.from("tasks")
                .select { filter { eq("status", "PUBLISHED") } }
                .decodeList<AdminTaskDto>()
        }.getOrDefault(emptyList())

        val surveys = runCatching {
            client.postgrest.from("surveys")
                .select { filter { eq("status", "PUBLISHED") } }
                .decodeList<AdminSurveyDto>()
        }.getOrDefault(emptyList())

        val surveyQuestions = if (surveys.isNotEmpty()) {
            runCatching {
                client.postgrest.from("survey_questions")
                    .select { order("position", Order.ASCENDING) }
                    .decodeList<AdminSurveyQuestionDto>()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val rewards = runCatching {
            client.postgrest.from("rewards_catalog")
                .select { filter { eq("is_available", true) } }
                .decodeList<AdminRewardDto>()
        }.getOrDefault(emptyList())

        val platformSettings = runCatching {
            client.postgrest.from("platform_settings")
                .select { filter { eq("id", 1) } }
                .decodeSingleOrNull<PlatformSettingsDto>()
        }.getOrNull()

        return ServerSyncPayload(
            profile = null,
            wallet = null,
            ledger = emptyList(),
            submissions = emptyList(),
            redemptions = emptyList(),
            notifications = emptyList(),
            tasks = tasks,
            surveys = surveys,
            surveyQuestions = surveyQuestions,
            rewards = rewards,
            platformSettings = platformSettings,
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

    override suspend fun callSubmitSurveyAtomic(
        surveyId: String,
        answers: JsonObject,
        idempotencyKey: String,
    ): JsonObject = client.postgrest.rpc(
        function = "submit_survey_atomic",
        parameters = buildJsonObject {
            put("p_survey_id", surveyId)
            put("p_answers", answers)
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

    override suspend fun fetchMySupportTickets(userId: String): List<SupportTicketDto> =
        client.postgrest.from("support_tickets")
            .select {
                filter { eq("user_id", userId) }
                order("created_at", Order.DESCENDING)
                limit(30)
            }
            .decodeList<SupportTicketDto>()

    override suspend fun fetchMyTicketMessages(ticketId: String): List<SupportMessageDto> =
        client.postgrest.from("support_messages")
            .select {
                filter { eq("ticket_id", ticketId) }
                order("created_at", Order.ASCENDING)
            }
            .decodeList<SupportMessageDto>()

    override suspend fun callReplySupportTicketUser(ticketId: String, body: String): JsonObject =
        client.postgrest.rpc(
            function = "reply_support_ticket_user",
            parameters = buildJsonObject {
                put("p_ticket_id", ticketId)
                put("p_body", body.trim())
            },
        ).decodeAs<JsonObject>()

    override suspend fun callUpdateMyProfile(fullName: String): JsonObject =
        client.postgrest.rpc(
            function = "update_my_profile",
            parameters = buildJsonObject {
                put("p_full_name", fullName.trim())
            },
        ).decodeAs<JsonObject>()

    override suspend fun callRequestAccountDeletion(reason: String): JsonObject =
        client.postgrest.rpc(
            function = "request_account_deletion",
            parameters = buildJsonObject {
                put("p_reason", reason.trim())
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

    override fun observeUserRealtimeTables(userId: String): Flow<String> {
        val channelName = "amberly-user-$userId"
        activeChannelName = channelName
        val channel = client.channel(channelName)
        val walletFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "wallet_accounts"
        }.map { "wallet_accounts" }
        val notifFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "notifications"
        }.map { "notifications" }
        val wdFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "withdrawal_requests"
        }.map { "withdrawal_requests" }
        val msgFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "support_messages"
        }.map { "support_messages" }
        return kotlinx.coroutines.flow.flow {
            runCatching { channel.subscribe() }
            merge(walletFlow, notifFlow, wdFlow, msgFlow).collect { tableName ->
                emit(tableName)
            }
        }
    }

    override suspend fun unsubscribeRealtime() {
        val name = activeChannelName ?: return
        activeChannelName = null
        runCatching {
            client.channel(name).unsubscribe()
        }
    }
}
