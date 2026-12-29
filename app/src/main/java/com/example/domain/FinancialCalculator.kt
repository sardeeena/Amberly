package com.example.domain

import com.example.data.AppCurrency
import com.example.data.BrandConfig
import com.example.data.PaymentMethod
import com.example.data.RewardCategory
import com.example.data.RewardItem
import com.example.data.RewardTask
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Pure, deterministic financial calculation and accounting utility.
 * All monetary amounts use integer minor units (USD cents) to eliminate rounding errors.
 */
object FinancialCalculator {

    private val MAX_INPUT_CENTS = 100_000_00L // $100,000.00 safety ceiling for prototype validation

    /**
     * Parses a user-entered USD decimal string into exact integer cents.
     * Rejects blanks, non-numeric characters, negative numbers, >2 fractional digits, and overflow.
     */
    fun parseUsdToCents(rawInput: String): Long? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.matches(Regex("^\\d+(\\.\\d{1,2})?$"))) return null
        return try {
            val bd = BigDecimal(trimmed)
                .multiply(BigDecimal(100))
                .setScale(0, RoundingMode.UNNECESSARY)
            val cents = bd.longValueExact()
            if (cents > MAX_INPUT_CENTS) null else cents
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Formats integer cents as a plain editable USD decimal string (e.g., 1550 -> "15.50").
     */
    fun centsToEditableUsd(cents: Long): String {
        val safe = cents.coerceAtLeast(0L)
        return String.format(Locale.US, "%d.%02d", safe / 100L, safe % 100L)
    }

    /**
     * Computes withdrawal fee once based on payment method rules.
     */
    fun calculateWithdrawalFeeCents(amountCents: Long, method: PaymentMethod): Long {
        if (amountCents <= 0L) return 0L
        return if (method.underThresholdCents > 0L && amountCents < method.underThresholdCents) {
            method.underThresholdFeeCents
        } else {
            method.flatFeeCents
        }
    }

    /**
     * Validates a withdrawal request against method rules and available cash balance.
     */
    fun validateWithdrawal(
        rawAmountInput: String,
        method: PaymentMethod,
        availableCashCents: Long,
    ): WithdrawalValidationResult {
        val amountCents = parseUsdToCents(rawAmountInput)
            ?: return WithdrawalValidationResult.InvalidAmount(
                "Enter a valid amount with up to two decimal places."
            )
        if (amountCents <= 0L) {
            return WithdrawalValidationResult.InvalidAmount("Enter an amount greater than zero.")
        }
        if (amountCents < method.minWithdrawalCents) {
            return WithdrawalValidationResult.BelowMinimum(
                minCents = method.minWithdrawalCents,
                message = "Minimum withdrawal for ${method.name} is ${ExactCurrencyFormatter.formatCents(method.minWithdrawalCents, AppCurrency.USD)}.",
            )
        }
        if (amountCents > method.maxWithdrawalCents) {
            return WithdrawalValidationResult.AboveMaximum(
                maxCents = method.maxWithdrawalCents,
                message = "Maximum single withdrawal for ${method.name} is ${ExactCurrencyFormatter.formatCents(method.maxWithdrawalCents, AppCurrency.USD)}.",
            )
        }
        val feeCents = calculateWithdrawalFeeCents(amountCents, method)
        val totalDebitCents = try {
            Math.addExact(amountCents, feeCents)
        } catch (_: ArithmeticException) {
            return WithdrawalValidationResult.InvalidAmount("Amount exceeds supported limit.")
        }
        if (totalDebitCents > availableCashCents) {
            return WithdrawalValidationResult.InsufficientBalance(
                availableCents = availableCashCents,
                requiredCents = totalDebitCents,
                message = "Insufficient available cash. You have ${ExactCurrencyFormatter.formatCents(availableCashCents, AppCurrency.USD)}, and need ${ExactCurrencyFormatter.formatCents(totalDebitCents, AppCurrency.USD)} including fees.",
            )
        }
        return WithdrawalValidationResult.Valid(
            amountCents = amountCents,
            feeCents = feeCents,
            totalDebitCents = totalDebitCents,
        )
    }

    /**
     * Explicit conversion rule: 100 points = $1.00 USD (1 point = 1 cent).
     */
    fun convertPointsToCashCents(
        points: Int,
        pointsPerDollar: Int = BrandConfig.POINTS_PER_DOLLAR,
    ): Long {
        if (points <= 0 || pointsPerDollar <= 0) return 0L
        return BigDecimal(points)
            .multiply(BigDecimal(100))
            .divide(BigDecimal(pointsPerDollar), 0, RoundingMode.DOWN)
            .longValueExact()
    }

    /**
     * Applies task reward grant using strict separation between points and cash.
     * Prevents duplicate crediting when taskId is already credited.
     */
    fun applyTaskCompletion(
        snapshot: WalletLedgerSnapshot,
        task: RewardTask,
        alreadyCredited: Boolean,
    ): LedgerOperationResult<WalletLedgerSnapshot> {
        if (alreadyCredited || task.availability.isTerminalSuccess) {
            return LedgerOperationResult.DuplicateIgnored("Task reward already credited.")
        }

        val pointsAwarded = when (task.grantType) {
            RewardGrantType.POINTS_ONLY, RewardGrantType.POINTS_AND_CASH -> task.rewardPoints.coerceAtLeast(0)
            RewardGrantType.CASH_ONLY -> 0
        }
        val cashAwardedCents = when (task.grantType) {
            RewardGrantType.CASH_ONLY, RewardGrantType.POINTS_AND_CASH -> task.rewardCashCents.coerceAtLeast(0L)
            RewardGrantType.POINTS_ONLY -> 0L
        }

        return LedgerOperationResult.Success(
            snapshot.copy(
                availablePoints = snapshot.availablePoints + pointsAwarded,
                lifetimePoints = snapshot.lifetimePoints + pointsAwarded,
                availableCashCents = snapshot.availableCashCents + cashAwardedCents,
                lifetimeEarningsCents = snapshot.lifetimeEarningsCents + cashAwardedCents,
            )
        )
    }

    /**
     * Applies reward redemption strictly:
     * - Gift card / promotion redemptions deduct POINTS ONLY (cash balance stays untouched).
     * - Cash redemptions deduct POINTS and explicitly credit converted USD cents to available cash.
     */
    fun applyRewardRedemption(
        snapshot: WalletLedgerSnapshot,
        reward: RewardItem,
        alreadyRedeemed: Boolean,
    ): LedgerOperationResult<Pair<WalletLedgerSnapshot, Long>> {
        if (!reward.isAvailable) {
            return LedgerOperationResult.ValidationFailed("This reward is currently unavailable.")
        }
        if (alreadyRedeemed) {
            return LedgerOperationResult.DuplicateIgnored("This reward was already redeemed with this key.")
        }
        if (snapshot.availablePoints < reward.requiredPoints) {
            val missing = reward.requiredPoints - snapshot.availablePoints
            return LedgerOperationResult.InsufficientBalance(
                availableLabel = ExactCurrencyFormatter.formatPoints(snapshot.availablePoints),
                requiredLabel = ExactCurrencyFormatter.formatPoints(reward.requiredPoints),
                message = "You need ${ExactCurrencyFormatter.formatPoints(missing)} more to redeem this reward.",
            )
        }

        val convertedCashCents = if (reward.category == RewardCategory.CASH) {
            convertPointsToCashCents(reward.requiredPoints)
        } else {
            0L
        }

        val updated = snapshot.copy(
            availablePoints = snapshot.availablePoints - reward.requiredPoints,
            redeemedPoints = snapshot.redeemedPoints + reward.requiredPoints,
            availableCashCents = snapshot.availableCashCents + convertedCashCents,
            lifetimeEarningsCents = snapshot.lifetimeEarningsCents + convertedCashCents,
        )
        return LedgerOperationResult.Success(updated to convertedCashCents)
    }

    /**
     * Reserves a pending withdrawal from available cash. Fee is accounted for exactly once.
     */
    fun reservePendingWithdrawal(
        snapshot: WalletLedgerSnapshot,
        validation: WithdrawalValidationResult.Valid,
    ): WalletLedgerSnapshot = snapshot.copy(
        availableCashCents = snapshot.availableCashCents - validation.totalDebitCents,
        pendingCashCents = snapshot.pendingCashCents + validation.amountCents,
        pendingWithdrawalsCents = snapshot.pendingWithdrawalsCents + validation.amountCents,
        totalFeesCents = snapshot.totalFeesCents + validation.feeCents,
    )

    /**
     * Rolls back a pending withdrawal cleanly when a failure occurs — no permanent deduction!
     */
    fun rollbackFailedWithdrawal(
        snapshot: WalletLedgerSnapshot,
        amountCents: Long,
        feeCents: Long,
    ): WalletLedgerSnapshot {
        val totalRestored = amountCents + feeCents
        return snapshot.copy(
            availableCashCents = snapshot.availableCashCents + totalRestored,
            pendingCashCents = (snapshot.pendingCashCents - amountCents).coerceAtLeast(0L),
            pendingWithdrawalsCents = (snapshot.pendingWithdrawalsCents - amountCents).coerceAtLeast(0L),
            totalFeesCents = (snapshot.totalFeesCents - feeCents).coerceAtLeast(0L),
            failedWithdrawalsCents = snapshot.failedWithdrawalsCents + amountCents,
        )
    }

    /**
     * Moves a pending withdrawal to completed status without charging the user a second time.
     */
    fun settlePendingWithdrawal(
        snapshot: WalletLedgerSnapshot,
        amountCents: Long,
    ): WalletLedgerSnapshot = snapshot.copy(
        pendingCashCents = (snapshot.pendingCashCents - amountCents).coerceAtLeast(0L),
        pendingWithdrawalsCents = (snapshot.pendingWithdrawalsCents - amountCents).coerceAtLeast(0L),
        completedWithdrawalsCents = snapshot.completedWithdrawalsCents + amountCents,
    )

    /**
     * Computes deterministic reference code from an idempotency seed or sequence number.
     */
    fun formatWithdrawalReference(sequenceNumber: Long): String {
        val normalized = (kotlin.math.abs(sequenceNumber) % 900_000L) + 100_000L
        return "AMB-$normalized"
    }
}

/**
 * Safe currency & points formatting using BigDecimal from integer minor units.
 */
object ExactCurrencyFormatter {
    fun formatCents(
        amountCents: Long,
        currency: AppCurrency,
        showSign: Boolean = false,
    ): String {
        val rate = BigDecimal.valueOf(currency.rateFromUsd)
        val converted = BigDecimal.valueOf(amountCents, 2)
            .multiply(rate)
            .setScale(2, RoundingMode.HALF_UP)
        val absValue = converted.abs()
        val formatted = String.format(Locale.US, "%,.2f", absValue)
        val sign = when {
            converted.signum() < 0 -> "-"
            showSign && converted.signum() > 0 -> "+"
            else -> ""
        }
        return "$sign${currency.symbol}$formatted"
    }

    fun formatPoints(points: Int, showSign: Boolean = false): String {
        val formatted = String.format(Locale.US, "%,d", kotlin.math.abs(points.toLong()))
        val sign = when {
            points < 0 -> "-"
            showSign && points > 0 -> "+"
            else -> ""
        }
        return "$sign$formatted pts"
    }
}
