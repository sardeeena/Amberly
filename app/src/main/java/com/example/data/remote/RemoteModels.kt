package com.example.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class AccessContextDto(
    @SerialName("user_id") val userId: String,
    @SerialName("is_staff") val isStaff: Boolean = false,
    val roles: List<String> = emptyList(),
    val permissions: List<String> = emptyList(),
)

@Serializable
data class ProfileDto(
    val id: String,
    val email: String,
    @SerialName("full_name") val fullName: String = "Amberly Member",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("membership_level") val membershipLevel: String = "Amber",
    @SerialName("account_status") val accountStatus: String = "ACTIVE",
    @SerialName("status_reason") val statusReason: String? = null,
    @SerialName("completed_tasks_count") val completedTasksCount: Int = 0,
    @SerialName("completed_surveys_count") val completedSurveysCount: Int = 0,
    @SerialName("streak_days") val streakDays: Int = 0,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class UserRoleDto(
    @SerialName("user_id") val userId: String,
    @SerialName("role_code") val roleCode: String,
    @SerialName("assigned_at") val assignedAt: String = "",
)

@Serializable
data class WalletAccountDto(
    @SerialName("user_id") val userId: String,
    @SerialName("available_points") val availablePoints: Long = 0L,
    @SerialName("lifetime_points") val lifetimePoints: Long = 0L,
    @SerialName("pending_points") val pendingPoints: Long = 0L,
    @SerialName("redeemed_points") val redeemedPoints: Long = 0L,
    @SerialName("available_cash_cents") val availableCashCents: Long = 0L,
    @SerialName("pending_cash_cents") val pendingCashCents: Long = 0L,
    @SerialName("lifetime_earnings_cents") val lifetimeEarningsCents: Long = 0L,
    @SerialName("total_fees_cents") val totalFeesCents: Long = 0L,
    @SerialName("completed_withdrawals_cents") val completedWithdrawalsCents: Long = 0L,
    @SerialName("pending_withdrawals_cents") val pendingWithdrawalsCents: Long = 0L,
    @SerialName("failed_withdrawals_cents") val failedWithdrawalsCents: Long = 0L,
    @SerialName("withdrawal_sequence") val withdrawalSequence: Long = 1L,
)

@Serializable
data class LedgerEntryDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
    @SerialName("entry_type") val entryType: String,
    val status: String,
    val title: String,
    val subtitle: String = "",
    @SerialName("points_delta") val pointsDelta: Long = 0L,
    @SerialName("amount_cents") val amountCents: Long = 0L,
    @SerialName("fee_cents") val feeCents: Long = 0L,
    @SerialName("reference_code") val referenceCode: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AdminTaskDto(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val description: String = "",
    val category: String = "TASKS",
    @SerialName("grant_type") val grantType: String = "POINTS_ONLY",
    @SerialName("reward_points") val rewardPoints: Int = 0,
    @SerialName("reward_cash_cents") val rewardCashCents: Long = 0L,
    @SerialName("estimated_minutes") val estimatedMinutes: Int = 5,
    val difficulty: String = "EASY",
    val status: String = "DRAFT",
    @SerialName("partner_name") val partnerName: String = "Amberly",
    @SerialName("spots_left") val spotsLeft: Int? = null,
    @SerialName("is_featured") val isFeatured: Boolean = false,
    @SerialName("is_recommended") val isRecommended: Boolean = false,
)

@Serializable
data class TaskSubmissionDto(
    val id: String,
    @SerialName("task_id") val taskId: String,
    @SerialName("user_id") val userId: String,
    val status: String,
    @SerialName("progress_percent") val progressPercent: Float = 0f,
    @SerialName("proof_note") val proofNote: String? = null,
    @SerialName("review_note") val reviewNote: String? = null,
    @SerialName("reward_credited") val rewardCredited: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AdminSurveyDto(
    val id: String,
    @SerialName("task_id") val taskId: String? = null,
    val title: String,
    val description: String = "",
    @SerialName("reward_points") val rewardPoints: Int = 0,
    @SerialName("reward_cash_cents") val rewardCashCents: Long = 0L,
    @SerialName("estimated_minutes") val estimatedMinutes: Int = 5,
    val status: String = "DRAFT",
)

@Serializable
data class AdminSurveyQuestionDto(
    val id: String? = null,
    @SerialName("survey_id") val surveyId: String,
    val position: Int = 0,
    val prompt: String,
    @SerialName("helper_text") val helperText: String? = null,
    @SerialName("question_type") val questionType: String = "SINGLE_CHOICE",
    val options: List<String> = emptyList(),
    @SerialName("is_required") val isRequired: Boolean = true,
)

@Serializable
data class SurveyResponseDto(
    val id: String,
    @SerialName("survey_id") val surveyId: String,
    @SerialName("user_id") val userId: String,
    val answers: JsonObject = JsonObject(emptyMap()),
    val status: String = "SUBMITTED",
    @SerialName("review_note") val reviewNote: String? = null,
    @SerialName("reward_credited") val rewardCredited: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AdminRewardDto(
    val id: String,
    val title: String,
    val provider: String,
    val category: String,
    val description: String = "",
    @SerialName("required_points") val requiredPoints: Int,
    @SerialName("value_cents") val valueCents: Long,
    @SerialName("inventory_count") val inventoryCount: Int? = null,
    @SerialName("is_available") val isAvailable: Boolean = true,
    @SerialName("is_featured") val isFeatured: Boolean = false,
    val tag: String? = null,
    @SerialName("icon_key") val iconKey: String = "gift",
)

@Serializable
data class RewardRedemptionDto(
    val id: String,
    @SerialName("idempotency_key") val idempotencyKey: String = "",
    @SerialName("user_id") val userId: String,
    @SerialName("reward_id") val rewardId: String,
    @SerialName("points_spent") val pointsSpent: Int,
    @SerialName("cash_converted_cents") val cashConvertedCents: Long = 0L,
    val status: String = "COMPLETED",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class WithdrawalRequestDto(
    val id: String,
    @SerialName("idempotency_key") val idempotencyKey: String = "",
    @SerialName("reference_code") val referenceCode: String,
    @SerialName("user_id") val userId: String,
    @SerialName("method_id") val methodId: String,
    @SerialName("method_name") val methodName: String,
    @SerialName("amount_cents") val amountCents: Long,
    @SerialName("fee_cents") val feeCents: Long = 0L,
    @SerialName("total_debit_cents") val totalDebitCents: Long,
    val status: String,
    @SerialName("is_simulated") val isSimulated: Boolean = true,
    @SerialName("review_note") val reviewNote: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class NotificationCampaignDto(
    val id: String? = null,
    val title: String,
    val body: String,
    val category: String = "OFFERS",
    @SerialName("target_audience") val targetAudience: String = "ALL",
    val status: String = "DRAFT",
    @SerialName("sent_at") val sentAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class NotificationDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    val category: String = "ACCOUNT",
    val title: String,
    val description: String,
    @SerialName("is_unread") val isUnread: Boolean = true,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class SupportTicketDto(
    val id: String? = null,
    @SerialName("user_id") val userId: String,
    val subject: String,
    val category: String = "GENERAL",
    val priority: String = "NORMAL",
    val status: String = "OPEN",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class SupportMessageDto(
    val id: String? = null,
    @SerialName("ticket_id") val ticketId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("is_staff_reply") val isStaffReply: Boolean = false,
    val body: String,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class FraudReportDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("report_type") val reportType: String,
    val severity: String = "MEDIUM",
    val status: String = "OPEN",
    val summary: String,
    @SerialName("resolution_note") val resolutionNote: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class PlatformSettingsDto(
    val id: Int = 1,
    @SerialName("points_per_usd") val pointsPerUsd: Int = 100,
    @SerialName("min_withdrawal_cents") val minWithdrawalCents: Long = 500L,
    @SerialName("max_withdrawal_cents") val maxWithdrawalCents: Long = 50000L,
    @SerialName("bank_fee_threshold_cents") val bankFeeThresholdCents: Long = 2500L,
    @SerialName("bank_under_threshold_fee_cents") val bankUnderThresholdFeeCents: Long = 50L,
    @SerialName("enabled_currencies") val enabledCurrencies: List<String> = listOf("USD", "EUR", "GBP", "AED"),
    @SerialName("maintenance_mode") val maintenanceMode: Boolean = false,
    @SerialName("real_payments_enabled") val realPaymentsEnabled: Boolean = false,
)

@Serializable
data class AuditLogDto(
    val id: String,
    @SerialName("actor_id") val actorId: String? = null,
    @SerialName("actor_email") val actorEmail: String? = null,
    val action: String,
    @SerialName("target_type") val targetType: String,
    @SerialName("target_id") val targetId: String? = null,
    val details: JsonElement? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AdminOverviewMetricsDto(
    @SerialName("total_users") val totalUsers: Long = 0L,
    @SerialName("active_users") val activeUsers: Long = 0L,
    @SerialName("published_tasks") val publishedTasks: Long = 0L,
    @SerialName("pending_submissions") val pendingSubmissions: Long = 0L,
    @SerialName("pending_withdrawals") val pendingWithdrawals: Long = 0L,
    @SerialName("pending_withdrawal_cents") val pendingWithdrawalCents: Long = 0L,
    @SerialName("open_tickets") val openTickets: Long = 0L,
    @SerialName("open_fraud_reports") val openFraudReports: Long = 0L,
    @SerialName("total_points_outstanding") val totalPointsOutstanding: Long = 0L,
    @SerialName("total_cash_outstanding_cents") val totalCashOutstandingCents: Long = 0L,
    @SerialName("total_redemptions") val totalRedemptions: Long = 0L,
    @SerialName("total_ledger_entries") val totalLedgerEntries: Long = 0L,
)

@Serializable
data class DailyCountPointDto(
    val day: String,
    val count: Long = 0L,
)

@Serializable
data class DailyCashPointDto(
    val day: String,
    val cents: Long = 0L,
)

@Serializable
data class CategoryCountDto(
    val category: String,
    val count: Long = 0L,
)

@Serializable
data class AdminAnalyticsSeriesDto(
    val days: Int = 7,
    @SerialName("daily_signups") val dailySignups: List<DailyCountPointDto> = emptyList(),
    @SerialName("daily_cash_credited_cents") val dailyCashCreditedCents: List<DailyCashPointDto> = emptyList(),
    @SerialName("redemptions_by_category") val redemptionsByCategory: List<CategoryCountDto> = emptyList(),
)

@Serializable
data class PaymentMethodDto(
    val id: String,
    @SerialName("display_name") val displayName: String,
    val description: String = "",
    @SerialName("processing_time") val processingTime: String = "1-3 business days",
    val currency: String = "USD",
    val enabled: Boolean = true,
    @SerialName("flat_fee_cents") val flatFeeCents: Long = 0L,
    @SerialName("under_threshold_cents") val underThresholdCents: Long = 0L,
    @SerialName("under_threshold_fee_cents") val underThresholdFeeCents: Long = 0L,
    @SerialName("min_withdrawal_cents") val minWithdrawalCents: Long = 500L,
    @SerialName("max_withdrawal_cents") val maxWithdrawalCents: Long = 50000L,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("icon_key") val iconKey: String = "bank",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class DeviceTokenDto(
    val id: String? = null,
    @SerialName("user_id") val userId: String,
    val token: String,
    val platform: String = "ANDROID",
    @SerialName("app_version") val appVersion: String = "1.1.0",
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("last_seen_at") val lastSeenAt: String = "",
)

@Serializable
data class NotificationDeliveryDto(
    val id: String? = null,
    @SerialName("campaign_id") val campaignId: String? = null,
    @SerialName("user_id") val userId: String,
    @SerialName("token_id") val tokenId: String? = null,
    val status: String,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_message") val errorMessage: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class SupportAttachmentDto(
    val id: String? = null,
    @SerialName("ticket_id") val ticketId: String,
    @SerialName("user_id") val userId: String,
    @SerialName("storage_path") val storagePath: String,
    @SerialName("file_name") val fileName: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("size_bytes") val sizeBytes: Long,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AccountDeletionRequestDto(
    val id: String? = null,
    @SerialName("user_id") val userId: String? = null,
    val status: String = "REQUESTED",
    val reason: String = "",
    @SerialName("error_message") val errorMessage: String? = null,
    @SerialName("requested_at") val requestedAt: String = "",
    @SerialName("completed_at") val completedAt: String? = null,
)

