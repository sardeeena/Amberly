package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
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
    val paymentMethods: List<PaymentMethodDto> = emptyList(),
    val platformSettings: PlatformSettingsDto? = null,
    val supportTickets: List<SupportTicketDto> = emptyList(),
    val syncWarnings: List<String> = emptyList(),
)

/**
 * Abstraction over Supabase remote operations so SyncingAmberlyRepository can be tested
 * deterministically without live credentials or silent local fallbacks.
 */
interface AmberlyRemoteDataSource {
    fun currentUserId(): String?

    fun currentAccessToken(): String? = null

    suspend fun fetchSyncPayload(userId: String, pageSize: Long = 50L, offset: Long = 0L): ServerSyncPayload

    suspend fun fetchLedgerPage(userId: String, limit: Long = 50L, offset: Long = 0L): List<LedgerEntryDto> =
        emptyList()

    suspend fun fetchRedemptionsPage(userId: String, limit: Long = 50L, offset: Long = 0L): List<RewardRedemptionDto> =
        emptyList()

    suspend fun fetchNotificationsPage(userId: String, limit: Long = 40L, offset: Long = 0L): List<NotificationDto> =
        emptyList()

    suspend fun fetchPaymentMethods(): List<PaymentMethodDto> = emptyList()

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

    suspend fun fetchMySupportTickets(userId: String, limit: Long = 30L, offset: Long = 0L): List<SupportTicketDto> =
        emptyList()

    suspend fun fetchMyTicketMessages(ticketId: String): List<SupportMessageDto> = emptyList()

    suspend fun fetchSupportAttachments(ticketId: String): List<SupportAttachmentDto> = emptyList()

    suspend fun insertSupportAttachment(attachment: SupportAttachmentDto): SupportAttachmentDto =
        error("Support attachment persistence not implemented")

    suspend fun deleteSupportAttachmentRecord(attachmentId: String): Unit =
        error("Support attachment deletion not implemented")

    suspend fun callReplySupportTicketUser(ticketId: String, body: String): JsonObject =
        error("Support reply RPC not implemented")

    suspend fun callUpdateMyProfile(fullName: String): JsonObject =
        error("Profile update RPC not implemented")

    suspend fun callRequestAccountDeletion(reason: String): JsonObject =
        error("Account deletion request RPC not implemented")

    suspend fun callDeleteAccountEdgeFunction(confirmPhrase: String, reason: String): JsonObject =
        error("Account deletion Edge Function not implemented")

    suspend fun callSendPushNotificationEdgeFunction(payload: JsonObject): JsonObject =
        error("Push notification Edge Function not implemented")

    suspend fun upsertDeviceToken(userId: String, token: String, appVersion: String) {}

    suspend fun deactivateDeviceToken(userId: String, token: String?) {}

    suspend fun fetchLatestDeletionRequest(userId: String): AccountDeletionRequestDto? = null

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
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient by lazy { HttpClient(OkHttp) }

    override fun currentUserId(): String? = client.auth.currentUserOrNull()?.id

    override fun currentAccessToken(): String? = client.auth.currentAccessTokenOrNull()

    override suspend fun fetchSyncPayload(
        userId: String,
        pageSize: Long,
        offset: Long,
    ): ServerSyncPayload {
        val warnings = mutableListOf<String>()

        val profile = client.postgrest.from("profiles")
            .select { filter { eq("id", userId) } }
            .decodeSingleOrNull<ProfileDto>()

        val wallet = client.postgrest.from("wallet_accounts")
            .select { filter { eq("user_id", userId) } }
            .decodeSingleOrNull<WalletAccountDto>()

        val ledger = fetchLedgerPage(userId = userId, limit = pageSize, offset = offset)

        val submissions = client.postgrest.from("task_submissions")
            .select { filter { eq("user_id", userId) } }
            .decodeList<TaskSubmissionDto>()

        val redemptions = fetchRedemptionsPage(userId = userId, limit = pageSize, offset = offset)

        val notifications = fetchNotificationsPage(userId = userId, limit = pageSize, offset = offset)

        val tasks = runCatching {
            client.postgrest.from("tasks")
                .select { filter { eq("status", "PUBLISHED") } }
                .decodeList<AdminTaskDto>()
        }.onFailure { err ->
            Log.w(TAG, "Failed to load tasks during sync", err)
            warnings += "Tasks catalog: ${err.message ?: "unavailable"}"
        }.getOrDefault(emptyList())

        val surveys = runCatching {
            client.postgrest.from("surveys")
                .select { filter { eq("status", "PUBLISHED") } }
                .decodeList<AdminSurveyDto>()
        }.onFailure { err ->
            Log.w(TAG, "Failed to load surveys during sync", err)
            warnings += "Surveys catalog: ${err.message ?: "unavailable"}"
        }.getOrDefault(emptyList())

        val surveyQuestions = if (surveys.isNotEmpty()) {
            runCatching {
                client.postgrest.from("survey_questions")
                    .select { order("position", Order.ASCENDING) }
                    .decodeList<AdminSurveyQuestionDto>()
            }.onFailure { err ->
                Log.w(TAG, "Failed to load survey questions during sync", err)
                warnings += "Survey questions: ${err.message ?: "unavailable"}"
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val rewards = runCatching {
            client.postgrest.from("rewards_catalog")
                .select { filter { eq("is_available", true) } }
                .decodeList<AdminRewardDto>()
        }.onFailure { err ->
            Log.w(TAG, "Failed to load rewards catalog during sync", err)
            warnings += "Rewards catalog: ${err.message ?: "unavailable"}"
        }.getOrDefault(emptyList())

        val paymentMethods = runCatching {
            fetchPaymentMethods()
        }.onFailure { err ->
            Log.w(TAG, "Failed to load payment methods during sync", err)
            warnings += "Payment methods: ${err.message ?: "unavailable"}"
        }.getOrDefault(emptyList())

        val platformSettings = runCatching {
            client.postgrest.from("platform_settings")
                .select { filter { eq("id", 1) } }
                .decodeSingleOrNull<PlatformSettingsDto>()
        }.onFailure { err ->
            Log.w(TAG, "Failed to load platform settings during sync", err)
            warnings += "Platform settings: ${err.message ?: "unavailable"}"
        }.getOrNull()

        val supportTickets = runCatching {
            fetchMySupportTickets(userId)
        }.onFailure { err ->
            Log.w(TAG, "Failed to load support tickets during sync", err)
            warnings += "Support tickets: ${err.message ?: "unavailable"}"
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
            paymentMethods = paymentMethods,
            platformSettings = platformSettings,
            supportTickets = supportTickets,
            syncWarnings = warnings,
        )
    }

    override suspend fun fetchLedgerPage(
        userId: String,
        limit: Long,
        offset: Long,
    ): List<LedgerEntryDto> = client.postgrest.from("wallet_ledger_entries")
        .select {
            filter { eq("user_id", userId) }
            order("created_at", Order.DESCENDING)
            range(offset, offset + limit - 1L)
        }
        .decodeList<LedgerEntryDto>()

    override suspend fun fetchRedemptionsPage(
        userId: String,
        limit: Long,
        offset: Long,
    ): List<RewardRedemptionDto> = client.postgrest.from("reward_redemptions")
        .select {
            filter { eq("user_id", userId) }
            order("created_at", Order.DESCENDING)
            range(offset, offset + limit - 1L)
        }
        .decodeList<RewardRedemptionDto>()

    override suspend fun fetchNotificationsPage(
        userId: String,
        limit: Long,
        offset: Long,
    ): List<NotificationDto> = client.postgrest.from("notifications")
        .select {
            filter { eq("user_id", userId) }
            order("created_at", Order.DESCENDING)
            range(offset, offset + limit - 1L)
        }
        .decodeList<NotificationDto>()

    override suspend fun fetchPaymentMethods(): List<PaymentMethodDto> =
        client.postgrest.from("payment_methods")
            .select {
                filter { eq("enabled", true) }
                order("sort_order", Order.ASCENDING)
            }
            .decodeList<PaymentMethodDto>()

    override suspend fun fetchPublishedCatalog(): ServerSyncPayload {
        val warnings = mutableListOf<String>()

        val tasks = client.postgrest.from("tasks")
            .select { filter { eq("status", "PUBLISHED") } }
            .decodeList<AdminTaskDto>()

        val surveys = client.postgrest.from("surveys")
            .select { filter { eq("status", "PUBLISHED") } }
            .decodeList<AdminSurveyDto>()

        val surveyQuestions = if (surveys.isNotEmpty()) {
            client.postgrest.from("survey_questions")
                .select { order("position", Order.ASCENDING) }
                .decodeList<AdminSurveyQuestionDto>()
        } else {
            emptyList()
        }

        val rewards = client.postgrest.from("rewards_catalog")
            .select { filter { eq("is_available", true) } }
            .decodeList<AdminRewardDto>()

        val paymentMethods = runCatching {
            fetchPaymentMethods()
        }.onFailure { err ->
            Log.w(TAG, "Failed to load payment methods during catalog refresh", err)
            warnings += "Payment methods: ${err.message ?: "unavailable"}"
        }.getOrDefault(emptyList())

        val platformSettings = client.postgrest.from("platform_settings")
            .select { filter { eq("id", 1) } }
            .decodeSingleOrNull<PlatformSettingsDto>()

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
            paymentMethods = paymentMethods,
            platformSettings = platformSettings,
            syncWarnings = warnings,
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

    override suspend fun fetchMySupportTickets(
        userId: String,
        limit: Long,
        offset: Long,
    ): List<SupportTicketDto> = client.postgrest.from("support_tickets")
        .select {
            filter { eq("user_id", userId) }
            order("created_at", Order.DESCENDING)
            range(offset, offset + limit - 1L)
        }
        .decodeList<SupportTicketDto>()

    override suspend fun fetchMyTicketMessages(ticketId: String): List<SupportMessageDto> =
        client.postgrest.from("support_messages")
            .select {
                filter { eq("ticket_id", ticketId) }
                order("created_at", Order.ASCENDING)
            }
            .decodeList<SupportMessageDto>()

    override suspend fun fetchSupportAttachments(ticketId: String): List<SupportAttachmentDto> =
        client.postgrest.from("support_attachments")
            .select {
                filter { eq("ticket_id", ticketId) }
                order("created_at", Order.DESCENDING)
            }
            .decodeList<SupportAttachmentDto>()

    override suspend fun insertSupportAttachment(attachment: SupportAttachmentDto): SupportAttachmentDto =
        client.postgrest.from("support_attachments")
            .insert(
                buildJsonObject {
                    put("ticket_id", attachment.ticketId)
                    put("user_id", attachment.userId)
                    put("storage_path", attachment.storagePath)
                    put("file_name", attachment.fileName)
                    put("mime_type", attachment.mimeType)
                    put("size_bytes", attachment.sizeBytes)
                },
            ) { select() }
            .decodeSingle<SupportAttachmentDto>()

    override suspend fun deleteSupportAttachmentRecord(attachmentId: String) {
        client.postgrest.from("support_attachments").delete {
            filter { eq("id", attachmentId) }
        }
    }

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

    override suspend fun callDeleteAccountEdgeFunction(
        confirmPhrase: String,
        reason: String,
    ): JsonObject = callEdgeFunction(
        functionName = "delete-account",
        payload = buildJsonObject {
            put("confirm_phrase", confirmPhrase)
            put("reason", reason.trim())
        },
    )

    override suspend fun callSendPushNotificationEdgeFunction(payload: JsonObject): JsonObject =
        callEdgeFunction(
            functionName = "send-push-notification",
            payload = payload,
        )

    private suspend fun callEdgeFunction(
        functionName: String,
        payload: JsonObject,
    ): JsonObject {
        require(SupabaseConfig.isConfigured) {
            "Supabase is not configured. Missing valid SUPABASE_URL or SUPABASE_PUBLISHABLE_KEY."
        }
        val baseUrl = SupabaseConfig.url.trimEnd('/')
        val publishableKey = SupabaseConfig.publishableKey
        val accessToken = currentAccessToken()
            ?: error("Sign in required before calling $functionName.")
        val response = httpClient.post("$baseUrl/functions/v1/$functionName") {
            header("apikey", publishableKey)
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        val bodyText = response.bodyAsText()
        if (response.status.value !in 200..299) {
            error("Edge function $functionName failed (${response.status.value}): $bodyText")
        }
        return json.parseToJsonElement(bodyText).jsonObject
    }

    override suspend fun upsertDeviceToken(userId: String, token: String, appVersion: String) {
        client.postgrest.rpc(
            function = "register_device_token",
            parameters = buildJsonObject {
                put("p_token", token)
                put("p_platform", "ANDROID")
                put("p_app_version", appVersion)
            },
        )
    }

    override suspend fun deactivateDeviceToken(userId: String, token: String?) {
        client.postgrest.from("device_tokens").update(
            buildJsonObject { put("is_active", false) },
        ) {
            filter {
                eq("user_id", userId)
                if (!token.isNullOrBlank()) {
                    eq("token", token)
                }
            }
        }
    }

    override suspend fun fetchLatestDeletionRequest(userId: String): AccountDeletionRequestDto? =
        client.postgrest.from("account_deletion_requests")
            .select {
                filter { eq("user_id", userId) }
                order("requested_at", Order.DESCENDING)
                limit(1)
            }
            .decodeSingleOrNull<AccountDeletionRequestDto>()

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
            filter("user_id", FilterOperator.EQ, userId)
        }.map { "wallet_accounts" }
        val notifFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "notifications"
            filter("user_id", FilterOperator.EQ, userId)
        }.map { "notifications" }
        val wdFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "withdrawal_requests"
            filter("user_id", FilterOperator.EQ, userId)
        }.map { "withdrawal_requests" }
        val msgFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "support_messages"
        }.map { "support_messages" }
        return flow {
            channel.subscribe()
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
        }.onFailure { err ->
            Log.w(TAG, "Failed to unsubscribe realtime channel $name", err)
        }
    }

    private companion object {
        const val TAG = "AmberlyRemoteDS"
    }
}
