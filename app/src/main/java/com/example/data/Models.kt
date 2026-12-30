package com.example.data

import androidx.annotation.DrawableRes
import com.example.R
import com.example.domain.ExactCurrencyFormatter
import com.example.domain.RewardGrantType
import com.example.domain.TaskAvailability

object BrandConfig {
    const val APP_NAME = "Amberly"
    const val APP_VERSION = "1.1.0"
    const val POINTS_PER_DOLLAR = 100
    const val SUPPORT_EMAIL = "hello@amberly.example"
}

enum class TaskCategory(val label: String) {
    ALL("All"),
    SURVEYS("Surveys"),
    TASKS("Tasks"),
    OFFERS("Offers"),
    GAMES("Games"),
    CHALLENGES("Challenges"),
}

enum class TaskDifficulty(val label: String) {
    EASY("Easy"),
    MEDIUM("Medium"),
    HARD("Advanced"),
}

enum class TaskSortOption(val label: String) {
    RECOMMENDED("Recommended"),
    HIGHEST_REWARD("Highest reward"),
    SHORTEST_TIME("Shortest time"),
    NEWEST("Newest"),
}

enum class QuestionType {
    SINGLE_CHOICE,
    MULTI_CHOICE,
    RATING_SCALE,
    SHORT_TEXT,
}

data class SurveyQuestion(
    val id: String,
    val prompt: String,
    val helperText: String? = null,
    val type: QuestionType,
    val options: List<String> = emptyList(),
    val required: Boolean = type != QuestionType.SHORT_TEXT,
)

data class RewardTask(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val category: TaskCategory,
    val grantType: RewardGrantType,
    val rewardPoints: Int,
    val rewardCashCents: Long,
    val estimatedMinutes: Int,
    val difficulty: TaskDifficulty,
    val availability: TaskAvailability,
    val isFeatured: Boolean = false,
    val isRecommended: Boolean = false,
    val partnerName: String,
    @param:DrawableRes val imageRes: Int,
    val requirements: List<String>,
    val instructions: List<String>,
    val eligibility: String,
    val progressPercent: Float = 0f,
    val spotsLeft: Int? = null,
    val surveyQuestions: List<SurveyQuestion> = emptyList(),
    val addedOrder: Int = 0,
    val rewardCredited: Boolean = false,
)

enum class RewardCategory(val label: String) {
    ALL("All"),
    FEATURED("Featured"),
    GIFT_CARDS("Gift cards"),
    CASH("Cash"),
    PROMOTIONS("Promotions"),
}

data class RewardItem(
    val id: String,
    val title: String,
    val provider: String,
    val category: RewardCategory,
    val description: String,
    val requiredPoints: Int,
    val valueCents: Long,
    val isAvailable: Boolean = true,
    val isFeatured: Boolean = false,
    val tag: String? = null,
    val iconKey: String,
)

data class RewardMilestone(
    val id: String,
    val title: String,
    val subtitle: String,
    val targetPoints: Int,
    val bonusPoints: Int,
)

enum class TransactionType(val label: String) {
    ALL("All"),
    TASK("Task"),
    SURVEY("Survey"),
    BONUS("Bonus"),
    REDEMPTION("Redemption"),
    WITHDRAWAL("Withdrawal"),
    ADJUSTMENT("Adjustment"),
}

enum class TransactionStatus(val label: String) {
    COMPLETED("Completed"),
    PENDING("Pending"),
    FAILED("Failed"),
}

data class WalletTransaction(
    val id: String,
    val idempotencyKey: String,
    val title: String,
    val subtitle: String,
    val dateLabel: String,
    val amountCents: Long,
    val feeCents: Long = 0L,
    val pointsDelta: Int,
    val type: TransactionType,
    val status: TransactionStatus,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class RewardRedemptionRecord(
    val id: String,
    val rewardId: String,
    val title: String,
    val provider: String,
    val pointsSpent: Int,
    val cashConvertedCents: Long,
    val dateLabel: String,
    val createdAtMillis: Long,
)

data class PaymentMethod(
    val id: String,
    val name: String,
    val description: String,
    val processingTime: String,
    val feeLabel: String,
    val flatFeeCents: Long,
    val underThresholdCents: Long = 0L,
    val underThresholdFeeCents: Long = 0L,
    val minWithdrawalCents: Long,
    val maxWithdrawalCents: Long,
    val iconKey: String,
    val currency: String = "USD",
    val enabled: Boolean = true,
)

sealed interface WithdrawalState {
    data object Idle : WithdrawalState
    data class Confirming(
        val methodId: String,
        val methodName: String,
        val amountCents: Long,
        val feeCents: Long,
        val totalDebitCents: Long,
        val processingTime: String,
    ) : WithdrawalState

    data class InvalidAmount(val message: String) : WithdrawalState
    data class InsufficientBalance(
        val availableCents: Long,
        val requestedCents: Long,
        val message: String,
    ) : WithdrawalState

    data object Pending : WithdrawalState
    data class PendingReconciliation(
        val message: String,
        val idempotencyKey: String,
        val methodId: String,
        val amountInput: String,
    ) : WithdrawalState

    data class Success(
        val amountCents: Long,
        val feeCents: Long,
        val methodName: String,
        val referenceCode: String,
    ) : WithdrawalState

    data class Failed(
        val reason: String,
        val methodId: String,
        val amountInput: String,
    ) : WithdrawalState
}

enum class NotificationCategory(val label: String) {
    ALL("All"),
    REWARDS("Rewards"),
    TASKS("Tasks"),
    OFFERS("Offers"),
    WITHDRAWALS("Withdrawals"),
    ACCOUNT("Account"),
    ACHIEVEMENTS("Achievements"),
}

data class AppNotification(
    val id: String,
    val category: NotificationCategory,
    val title: String,
    val description: String,
    val timestamp: String,
    val isUnread: Boolean,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class UserProfile(
    val name: String,
    val initials: String,
    val email: String,
    val membershipLevel: String,
    val memberSince: String,
    val nextLevelName: String,
    val completedTasks: Int,
    val completedSurveys: Int,
    val streakDays: Int,
)

data class FaqItem(
    val id: String,
    val topic: String,
    val question: String,
    val answer: String,
)

enum class AppCurrency(val code: String, val symbol: String, val rateFromUsd: Double) {
    USD("USD", "$", 1.0),
    EUR("EUR", "€", 0.92),
    GBP("GBP", "£", 0.79),
    AED("AED", "AED ", 3.67),
}

data class AppSettings(
    val currency: AppCurrency = AppCurrency.USD,
    val language: String = "English",
    val notifyNewSurveys: Boolean = true,
    val notifyPayouts: Boolean = true,
    val notifyWeeklyDigest: Boolean = false,
    val notifySpecialOffers: Boolean = true,
    val biometricLock: Boolean = true,
    val personalizedMatches: Boolean = true,
    val darkMode: Boolean = false,
)

/**
 * Compatibility facade delegating to ExactCurrencyFormatter (integer cents + BigDecimal).
 */
object CurrencyFormatter {
    fun formatCents(amountCents: Long, currency: AppCurrency, showSign: Boolean = false): String =
        ExactCurrencyFormatter.formatCents(amountCents, currency, showSign)

    fun formatPoints(points: Int, showSign: Boolean = false): String =
        ExactCurrencyFormatter.formatPoints(points, showSign)
}
