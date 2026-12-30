package com.example.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Backend repository interface powering all 13 Amberly Admin Dashboard modules.
 * Every operation delegates directly to RLS-protected Supabase PostgREST tables,
 * SECURITY DEFINER RPCs, Realtime streams, and Storage buckets.
 */
interface AdminRepository {
    val isConnected: Boolean

    suspend fun getOverviewMetrics(): Result<AdminOverviewMetricsDto>
    suspend fun getAnalyticsSeries(days: Int = 7): Result<AdminAnalyticsSeriesDto>

    // Users
    suspend fun listUsers(): Result<List<ProfileDto>>
    suspend fun updateUserStatus(userId: String, status: String, reason: String): Result<Unit>

    // Tasks & Submissions
    suspend fun listTasks(): Result<List<AdminTaskDto>>
    suspend fun upsertTask(task: AdminTaskDto): Result<Unit>
    suspend fun updateTaskStatus(taskId: String, status: String): Result<Unit>
    suspend fun listTaskSubmissions(): Result<List<TaskSubmissionDto>>
    suspend fun reviewTaskSubmission(submissionId: String, approve: Boolean, note: String): Result<Unit>

    // Surveys & Responses
    suspend fun listSurveys(): Result<List<AdminSurveyDto>>
    suspend fun upsertSurvey(survey: AdminSurveyDto): Result<Unit>
    suspend fun listSurveyQuestions(surveyId: String): Result<List<AdminSurveyQuestionDto>>
    suspend fun addSurveyQuestion(question: AdminSurveyQuestionDto): Result<Unit>
    suspend fun listSurveyResponses(): Result<List<SurveyResponseDto>>
    suspend fun reviewSurveyResponse(responseId: String, approve: Boolean, note: String): Result<Unit>

    // Rewards & Redemptions
    suspend fun listRewards(): Result<List<AdminRewardDto>>
    suspend fun upsertReward(reward: AdminRewardDto): Result<Unit>
    suspend fun listRedemptions(): Result<List<RewardRedemptionDto>>

    // Wallets & Withdrawals (Internal Ledger Review — Real Payouts Disabled)
    suspend fun listWallets(): Result<List<WalletAccountDto>>
    suspend fun listWithdrawals(): Result<List<WithdrawalRequestDto>>
    suspend fun listLedgerEntries(userId: String? = null): Result<List<LedgerEntryDto>>
    suspend fun reviewWithdrawal(requestId: String, approve: Boolean, note: String): Result<Unit>
    suspend fun adjustWalletLedger(
        userId: String,
        pointsDelta: Long,
        cashDeltaCents: Long,
        reason: String,
    ): Result<Unit>

    // Campaigns
    suspend fun listCampaigns(): Result<List<NotificationCampaignDto>>
    suspend fun createAndSendCampaign(campaign: NotificationCampaignDto, sendNow: Boolean): Result<Int>

    // Support
    suspend fun listSupportTickets(): Result<List<SupportTicketDto>>
    suspend fun listTicketMessages(ticketId: String): Result<List<SupportMessageDto>>
    suspend fun replyToTicket(ticketId: String, body: String): Result<Unit>
    suspend fun updateTicketStatus(ticketId: String, status: String): Result<Unit>

    // Fraud
    suspend fun listFraudReports(): Result<List<FraudReportDto>>
    suspend fun updateFraudReport(reportId: String, status: String, note: String): Result<Unit>

    // Staff & Permissions
    suspend fun listStaffRoles(): Result<List<UserRoleDto>>
    suspend fun assignStaffRole(userId: String, roleCode: String, grant: Boolean): Result<Unit>

    // Platform Settings & Payment Methods
    suspend fun getPlatformSettings(): Result<PlatformSettingsDto>
    suspend fun updatePlatformSettings(settings: PlatformSettingsDto): Result<Unit>
    suspend fun listPaymentMethods(): Result<List<PaymentMethodDto>> = Result.success(emptyList())
    suspend fun upsertPaymentMethod(method: PaymentMethodDto): Result<Unit> =
        Result.failure(UnsupportedOperationException("Payment method updates require Supabase backend."))

    // Audit Logs
    suspend fun listAuditLogs(): Result<List<AuditLogDto>>

    // Storage (public task/reward banners)
    suspend fun uploadPublicAsset(path: String, bytes: ByteArray): Result<String>

    // Realtime queue notification trigger
    fun observeWithdrawalChanges(): Flow<Unit>
}

class SupabaseAdminRepository(
    private val client: SupabaseClient?,
) : AdminRepository {

    override val isConnected: Boolean
        get() = client != null

    private fun requireClient(): SupabaseClient =
        client ?: error("Supabase is not configured. Add SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets.")

    override suspend fun getOverviewMetrics(): Result<AdminOverviewMetricsDto> = runCatching {
        requireClient().postgrest.rpc("admin_get_overview_metrics").decodeAs<AdminOverviewMetricsDto>()
    }

    override suspend fun getAnalyticsSeries(days: Int): Result<AdminAnalyticsSeriesDto> = runCatching {
        requireClient().postgrest.rpc(
            function = "admin_get_analytics_series",
            parameters = buildJsonObject { put("p_days", days) },
        ).decodeAs<AdminAnalyticsSeriesDto>()
    }

    override suspend fun listUsers(): Result<List<ProfileDto>> = runCatching {
        requireClient().postgrest.from("profiles")
            .select { order("created_at", Order.DESCENDING) }
            .decodeList<ProfileDto>()
    }

    override suspend fun updateUserStatus(userId: String, status: String, reason: String): Result<Unit> =
        runCatching {
            requireClient().postgrest.rpc(
                function = "admin_update_user_status",
                parameters = buildJsonObject {
                    put("p_user_id", userId)
                    put("p_status", status)
                    put("p_reason", reason.trim())
                },
            )
            Unit
        }

    override suspend fun listTasks(): Result<List<AdminTaskDto>> = runCatching {
        requireClient().postgrest.from("tasks")
            .select { order("updated_at", Order.DESCENDING) }
            .decodeList<AdminTaskDto>()
    }

    override suspend fun upsertTask(task: AdminTaskDto): Result<Unit> = runCatching {
        requireClient().postgrest.from("tasks").upsert(task)
        Unit
    }

    override suspend fun updateTaskStatus(taskId: String, status: String): Result<Unit> = runCatching {
        requireClient().postgrest.from("tasks").update(
            buildJsonObject { put("status", status) },
        ) { filter { eq("id", taskId) } }
        Unit
    }

    override suspend fun listTaskSubmissions(): Result<List<TaskSubmissionDto>> = runCatching {
        requireClient().postgrest.from("task_submissions")
            .select { order("created_at", Order.DESCENDING) }
            .decodeList<TaskSubmissionDto>()
    }

    override suspend fun reviewTaskSubmission(submissionId: String, approve: Boolean, note: String): Result<Unit> =
        runCatching {
            requireClient().postgrest.rpc(
                function = "admin_review_task_submission",
                parameters = buildJsonObject {
                    put("p_submission_id", submissionId)
                    put("p_approve", approve)
                    put("p_note", note.trim())
                },
            )
            Unit
        }

    override suspend fun listSurveys(): Result<List<AdminSurveyDto>> = runCatching {
        requireClient().postgrest.from("surveys")
            .select { order("updated_at", Order.DESCENDING) }
            .decodeList<AdminSurveyDto>()
    }

    override suspend fun upsertSurvey(survey: AdminSurveyDto): Result<Unit> = runCatching {
        requireClient().postgrest.from("surveys").upsert(survey)
        Unit
    }

    override suspend fun listSurveyQuestions(surveyId: String): Result<List<AdminSurveyQuestionDto>> =
        runCatching {
            requireClient().postgrest.from("survey_questions")
                .select {
                    filter { eq("survey_id", surveyId) }
                    order("position", Order.ASCENDING)
                }
                .decodeList<AdminSurveyQuestionDto>()
        }

    override suspend fun addSurveyQuestion(question: AdminSurveyQuestionDto): Result<Unit> = runCatching {
        requireClient().postgrest.from("survey_questions").insert(
            buildJsonObject {
                put("survey_id", question.surveyId)
                put("position", question.position)
                put("prompt", question.prompt.trim())
                if (!question.helperText.isNullOrBlank()) {
                    put("helper_text", question.helperText.trim())
                }
                put("question_type", question.questionType)
                put("options", JsonArray(question.options.map { JsonPrimitive(it) }))
                put("is_required", question.isRequired)
            },
        )
        Unit
    }

    override suspend fun listSurveyResponses(): Result<List<SurveyResponseDto>> = runCatching {
        requireClient().postgrest.from("survey_responses")
            .select { order("created_at", Order.DESCENDING) }
            .decodeList<SurveyResponseDto>()
    }

    override suspend fun reviewSurveyResponse(responseId: String, approve: Boolean, note: String): Result<Unit> =
        runCatching {
            requireClient().postgrest.rpc(
                function = "admin_review_survey_response",
                parameters = buildJsonObject {
                    put("p_response_id", responseId)
                    put("p_approve", approve)
                    put("p_note", note.trim())
                },
            )
            Unit
        }

    override suspend fun listRewards(): Result<List<AdminRewardDto>> = runCatching {
        requireClient().postgrest.from("rewards_catalog")
            .select { order("updated_at", Order.DESCENDING) }
            .decodeList<AdminRewardDto>()
    }

    override suspend fun upsertReward(reward: AdminRewardDto): Result<Unit> = runCatching {
        requireClient().postgrest.from("rewards_catalog").upsert(reward)
        Unit
    }

    override suspend fun listRedemptions(): Result<List<RewardRedemptionDto>> = runCatching {
        requireClient().postgrest.from("reward_redemptions")
            .select { order("created_at", Order.DESCENDING) }
            .decodeList<RewardRedemptionDto>()
    }

    override suspend fun listWallets(): Result<List<WalletAccountDto>> = runCatching {
        requireClient().postgrest.from("wallet_accounts")
            .select { order("updated_at", Order.DESCENDING) }
            .decodeList<WalletAccountDto>()
    }

    override suspend fun listWithdrawals(): Result<List<WithdrawalRequestDto>> = runCatching {
        requireClient().postgrest.from("withdrawal_requests")
            .select { order("created_at", Order.DESCENDING) }
            .decodeList<WithdrawalRequestDto>()
    }

    override suspend fun listLedgerEntries(userId: String?): Result<List<LedgerEntryDto>> = runCatching {
        requireClient().postgrest.from("wallet_ledger_entries")
            .select {
                if (!userId.isNullOrBlank()) {
                    filter { eq("user_id", userId) }
                }
                order("created_at", Order.DESCENDING)
                limit(100)
            }
            .decodeList<LedgerEntryDto>()
    }

    override suspend fun reviewWithdrawal(requestId: String, approve: Boolean, note: String): Result<Unit> =
        runCatching {
            requireClient().postgrest.rpc(
                function = "admin_review_withdrawal",
                parameters = buildJsonObject {
                    put("p_request_id", requestId)
                    put("p_approve", approve)
                    put("p_note", note.trim())
                },
            )
            Unit
        }

    override suspend fun adjustWalletLedger(
        userId: String,
        pointsDelta: Long,
        cashDeltaCents: Long,
        reason: String,
    ): Result<Unit> = runCatching {
        requireClient().postgrest.rpc(
            function = "admin_adjust_wallet_ledger",
            parameters = buildJsonObject {
                put("p_user_id", userId)
                put("p_points_delta", pointsDelta)
                put("p_cash_delta_cents", cashDeltaCents)
                put("p_reason", reason.trim())
                put("p_idempotency_key", "admin_adj_${UUID.randomUUID()}")
            },
        )
        Unit
    }

    override suspend fun listCampaigns(): Result<List<NotificationCampaignDto>> = runCatching {
        requireClient().postgrest.from("notification_campaigns")
            .select { order("created_at", Order.DESCENDING) }
            .decodeList<NotificationCampaignDto>()
    }

    override suspend fun createAndSendCampaign(campaign: NotificationCampaignDto, sendNow: Boolean): Result<Int> =
        runCatching {
            val sb = requireClient()
            val inserted = sb.postgrest.from("notification_campaigns")
                .insert(
                    buildJsonObject {
                        put("title", campaign.title.trim())
                        put("body", campaign.body.trim())
                        put("category", campaign.category)
                        put("target_audience", campaign.targetAudience)
                        put("status", "DRAFT")
                    },
                ) { select() }
                .decodeSingle<NotificationCampaignDto>()
            if (sendNow && inserted.id != null) {
                val res = sb.postgrest.rpc(
                    function = "admin_broadcast_campaign",
                    parameters = buildJsonObject { put("p_campaign_id", inserted.id) },
                ).decodeAs<kotlinx.serialization.json.JsonObject>()
                res["delivered_count"]?.jsonPrimitive?.intOrNull ?: 0
            } else {
                0
            }
        }

    override suspend fun listSupportTickets(): Result<List<SupportTicketDto>> = runCatching {
        requireClient().postgrest.from("support_tickets")
            .select { order("updated_at", Order.DESCENDING) }
            .decodeList<SupportTicketDto>()
    }

    override suspend fun listTicketMessages(ticketId: String): Result<List<SupportMessageDto>> = runCatching {
        requireClient().postgrest.from("support_messages")
            .select {
                filter { eq("ticket_id", ticketId) }
                order("created_at", Order.ASCENDING)
            }
            .decodeList<SupportMessageDto>()
    }

    override suspend fun replyToTicket(ticketId: String, body: String): Result<Unit> = runCatching {
        val cleanBody = body.trim()
        require(cleanBody.isNotEmpty()) { "Reply cannot be empty." }
        requireClient().postgrest.rpc(
            function = "admin_reply_support_ticket",
            parameters = buildJsonObject {
                put("p_ticket_id", ticketId)
                put("p_body", cleanBody)
            },
        )
        Unit
    }

    override suspend fun updateTicketStatus(ticketId: String, status: String): Result<Unit> = runCatching {
        requireClient().postgrest.rpc(
            function = "admin_update_ticket_status",
            parameters = buildJsonObject {
                put("p_ticket_id", ticketId)
                put("p_status", status.trim().uppercase())
            },
        )
        Unit
    }

    override suspend fun listFraudReports(): Result<List<FraudReportDto>> = runCatching {
        requireClient().postgrest.from("fraud_reports")
            .select { order("created_at", Order.DESCENDING) }
            .decodeList<FraudReportDto>()
    }

    override suspend fun updateFraudReport(reportId: String, status: String, note: String): Result<Unit> =
        runCatching {
            requireClient().postgrest.rpc(
                function = "admin_update_fraud_report",
                parameters = buildJsonObject {
                    put("p_report_id", reportId)
                    put("p_status", status.trim().uppercase())
                    put("p_resolution_note", note.trim())
                },
            )
            Unit
        }

    override suspend fun listStaffRoles(): Result<List<UserRoleDto>> = runCatching {
        requireClient().postgrest.from("user_roles")
            .select { order("assigned_at", Order.DESCENDING) }
            .decodeList<UserRoleDto>()
    }

    override suspend fun assignStaffRole(userId: String, roleCode: String, grant: Boolean): Result<Unit> =
        runCatching {
            requireClient().postgrest.rpc(
                function = "admin_assign_staff_role",
                parameters = buildJsonObject {
                    put("p_user_id", userId)
                    put("p_role_code", roleCode)
                    put("p_grant", grant)
                },
            )
            Unit
        }

    override suspend fun getPlatformSettings(): Result<PlatformSettingsDto> = runCatching {
        requireClient().postgrest.from("platform_settings")
            .select { filter { eq("id", 1) } }
            .decodeSingle<PlatformSettingsDto>()
    }

    override suspend fun updatePlatformSettings(settings: PlatformSettingsDto): Result<Unit> = runCatching {
        // Hard-lock real payments disabled in client layer as well as PostgreSQL CHECK constraint.
        requireClient().postgrest.rpc(
            function = "admin_update_platform_settings",
            parameters = buildJsonObject {
                put("p_points_per_usd", settings.pointsPerUsd)
                put("p_min_withdrawal_cents", settings.minWithdrawalCents)
                put("p_max_withdrawal_cents", settings.maxWithdrawalCents)
                put("p_bank_fee_threshold_cents", settings.bankFeeThresholdCents)
                put("p_bank_under_threshold_fee_cents", settings.bankUnderThresholdFeeCents)
                put("p_maintenance_mode", settings.maintenanceMode)
            },
        )
        Unit
    }

    override suspend fun listPaymentMethods(): Result<List<PaymentMethodDto>> = runCatching {
        requireClient().postgrest.from("payment_methods")
            .select { order("sort_order", Order.ASCENDING) }
            .decodeList<PaymentMethodDto>()
    }

    override suspend fun upsertPaymentMethod(method: PaymentMethodDto): Result<Unit> = runCatching {
        requireClient().postgrest.from("payment_methods").upsert(
            buildJsonObject {
                put("id", method.id)
                put("display_name", method.displayName.trim())
                put("description", method.description.trim())
                put("processing_time", method.processingTime.trim())
                put("currency", method.currency.trim().uppercase())
                put("enabled", method.enabled)
                put("flat_fee_cents", method.flatFeeCents)
                put("under_threshold_cents", method.underThresholdCents)
                put("under_threshold_fee_cents", method.underThresholdFeeCents)
                put("min_withdrawal_cents", method.minWithdrawalCents)
                put("max_withdrawal_cents", method.maxWithdrawalCents)
                put("sort_order", method.sortOrder)
                put("icon_key", method.iconKey)
            },
        )
        Unit
    }

    override suspend fun listAuditLogs(): Result<List<AuditLogDto>> = runCatching {
        requireClient().postgrest.from("audit_logs")
            .select {
                order("created_at", Order.DESCENDING)
                limit(150)
            }
            .decodeList<AuditLogDto>()
    }

    override suspend fun uploadPublicAsset(path: String, bytes: ByteArray): Result<String> = runCatching {
        val bucket = requireClient().storage.from("amberly-public-assets")
        bucket.upload(path = path, data = bytes) { upsert = true }
        bucket.publicUrl(path)
    }

    override fun observeWithdrawalChanges(): Flow<Unit> {
        val sb = client ?: return emptyFlow()
        return channelFlow {
            val channel = sb.channel("admin_withdrawals_live_${UUID.randomUUID().toString().take(8)}")
            val changeFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "withdrawal_requests"
            }
            val collectorJob = launch {
                runCatching {
                    changeFlow.collect {
                        trySend(Unit)
                    }
                }
            }
            runCatching { channel.subscribe() }
            awaitClose {
                collectorJob.cancel()
                launch { runCatching { channel.unsubscribe() } }
            }
        }
    }
}
