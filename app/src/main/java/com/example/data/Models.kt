package com.example.data

import androidx.annotation.DrawableRes
import com.example.R

object BrandConfig {
    const val APP_NAME = "Amberly"
    const val APP_VERSION = "1.0.0"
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

enum class TaskAvailability(val label: String) {
    AVAILABLE("Available"),
    LIMITED("Limited spots"),
    IN_PROGRESS("In progress"),
    COMPLETED("Completed"),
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
)

data class RewardTask(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val category: TaskCategory,
    val rewardPoints: Int,
    val rewardCashUsd: Double,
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
    val valueUsd: Double,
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
    val title: String,
    val subtitle: String,
    val dateLabel: String,
    val amountUsd: Double,
    val pointsDelta: Int,
    val type: TransactionType,
    val status: TransactionStatus,
)

data class PaymentMethod(
    val id: String,
    val name: String,
    val description: String,
    val processingTime: String,
    val feeLabel: String,
    val feeUsd: Double,
    val minWithdrawalUsd: Double,
    val iconKey: String,
)

sealed class WithdrawalState {
    data object Idle : WithdrawalState()
    data class InvalidAmount(val message: String) : WithdrawalState()
    data class InsufficientBalance(val availableUsd: Double, val requestedUsd: Double) : WithdrawalState()
    data object Pending : WithdrawalState()
    data class Success(val amountUsd: Double, val methodName: String, val referenceCode: String) : WithdrawalState()
    data class Failed(val reason: String) : WithdrawalState()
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
    val lifetimePoints: Int,
    val lifetimeEarningsUsd: Double,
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

object CurrencyFormatter {
    fun formatMoney(amountUsd: Double, currency: AppCurrency, showSign: Boolean = false): String {
        val converted = amountUsd * currency.rateFromUsd
        val absVal = kotlin.math.abs(converted)
        val formatted = String.format(java.util.Locale.US, "%,.2f", absVal)
        val sign = when {
            converted < -0.0001 -> "-"
            showSign && converted > 0.0001 -> "+"
            else -> ""
        }
        return "$sign${currency.symbol}$formatted"
    }

    fun formatPoints(points: Int, showSign: Boolean = false): String {
        val formatted = String.format(java.util.Locale.US, "%,d", kotlin.math.abs(points))
        val sign = when {
            points < 0 -> "-"
            showSign && points > 0 -> "+"
            else -> ""
        }
        return "$sign$formatted pts"
    }
}

object TaskImageLookup {
    fun forCategory(category: TaskCategory): Int = when (category) {
        TaskCategory.SURVEYS -> R.drawable.img_task_survey
        TaskCategory.OFFERS, TaskCategory.TASKS -> R.drawable.img_task_shopping
        TaskCategory.GAMES, TaskCategory.CHALLENGES -> R.drawable.img_task_games
        TaskCategory.ALL -> R.drawable.img_balance_reward
    }
}
