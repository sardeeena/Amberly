package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Exact integer minor-unit currency representation (USD cents).
 * Prevents IEEE-754 floating-point drift across wallet ledger arithmetic.
 */
@JvmInline
value class MoneyCents(val value: Long) {
    operator fun plus(other: MoneyCents): MoneyCents = MoneyCents(Math.addExact(value, other.value))
    operator fun minus(other: MoneyCents): MoneyCents = MoneyCents(Math.subtractExact(value, other.value))
    operator fun compareTo(other: MoneyCents): Int = value.compareTo(other.value)
    val isNegative: Boolean get() = value < 0L
    val isPositive: Boolean get() = value > 0L

    fun toUsdBigDecimal(): BigDecimal = BigDecimal.valueOf(value, 2)

    companion object {
        val ZERO = MoneyCents(0L)
        fun ofDollars(dollars: Long): MoneyCents = MoneyCents(Math.multiplyExact(dollars, 100L))
    }
}

/**
 * Explicitly specifies what kind of reward a task or survey grants.
 * Ensures earning points never silently fabricates cash, and vice versa.
 */
enum class RewardGrantType(val label: String) {
    POINTS_ONLY("Points"),
    CASH_ONLY("Cash"),
    POINTS_AND_CASH("Points + Cash"),
}

/**
 * Complete accounting snapshot keeping points and cash balances strictly separated.
 */
data class WalletLedgerSnapshot(
    val availablePoints: Int = 0,
    val lifetimePoints: Int = 0,
    val pendingPoints: Int = 0,
    val redeemedPoints: Int = 0,
    val availableCashCents: Long = 0L,
    val pendingCashCents: Long = 0L,
    val lifetimeEarningsCents: Long = 0L,
    val totalFeesCents: Long = 0L,
    val completedWithdrawalsCents: Long = 0L,
    val pendingWithdrawalsCents: Long = 0L,
    val failedWithdrawalsCents: Long = 0L,
)

/**
 * Strict lifecycle state machine for tasks and surveys.
 */
enum class TaskAvailability(val label: String) {
    AVAILABLE("Available"),
    STARTED("Started"),
    IN_PROGRESS("In progress"),
    SUBMITTED("Submitted"),
    UNDER_REVIEW("Under review"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    COMPLETED("Completed"),
    LIMITED("Limited spots");

    val isTerminalSuccess: Boolean
        get() = this == COMPLETED || this == APPROVED

    val canStart: Boolean
        get() = this == AVAILABLE || this == LIMITED

    val canComplete: Boolean
        get() = this == STARTED || this == IN_PROGRESS || this == SUBMITTED || this == AVAILABLE || this == LIMITED
}

sealed interface LedgerOperationResult<out T> {
    data class Success<T>(val value: T) : LedgerOperationResult<T>
    data class DuplicateIgnored(val reason: String) : LedgerOperationResult<Nothing>
    data class ValidationFailed(val reason: String) : LedgerOperationResult<Nothing>
    data class InsufficientBalance(
        val availableLabel: String,
        val requiredLabel: String,
        val message: String,
    ) : LedgerOperationResult<Nothing>
    data class PendingReconciliation(
        val message: String,
        val idempotencyKey: String? = null,
    ) : LedgerOperationResult<Nothing>
}

sealed interface WithdrawalValidationResult {
    data class Valid(
        val amountCents: Long,
        val feeCents: Long,
        val totalDebitCents: Long,
    ) : WithdrawalValidationResult

    data class InvalidAmount(val message: String) : WithdrawalValidationResult
    data class BelowMinimum(val minCents: Long, val message: String) : WithdrawalValidationResult
    data class AboveMaximum(val maxCents: Long, val message: String) : WithdrawalValidationResult
    data class InsufficientBalance(
        val availableCents: Long,
        val requiredCents: Long,
        val message: String,
    ) : WithdrawalValidationResult
}
