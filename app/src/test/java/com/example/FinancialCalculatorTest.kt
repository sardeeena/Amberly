package com.example

import com.example.data.AppCurrency
import com.example.data.MockRepository
import com.example.data.RewardCategory
import com.example.data.TaskCategory
import com.example.data.TaskDifficulty
import com.example.domain.ExactCurrencyFormatter
import com.example.domain.FinancialCalculator
import com.example.domain.LedgerOperationResult
import com.example.domain.MoneyCents
import com.example.domain.RewardGrantType
import com.example.domain.TaskAvailability
import com.example.domain.WalletLedgerSnapshot
import com.example.domain.WithdrawalValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinancialCalculatorTest {

    private val bankMethod = MockRepository.paymentMethods.first { it.id == "pm_bank" }
    private val paypalMethod = MockRepository.paymentMethods.first { it.id == "pm_paypal" }
    private val virtualCard = MockRepository.paymentMethods.first { it.id == "pm_virtual" }

    @Test
    fun `parseUsdToCents parses valid decimals and rejects invalid inputs`() {
        assertEquals(0L, FinancialCalculator.parseUsdToCents("0"))
        assertEquals(1500L, FinancialCalculator.parseUsdToCents("15"))
        assertEquals(1550L, FinancialCalculator.parseUsdToCents("15.5"))
        assertEquals(1599L, FinancialCalculator.parseUsdToCents("15.99"))
        assertNull(FinancialCalculator.parseUsdToCents(""))
        assertNull(FinancialCalculator.parseUsdToCents("abc"))
        assertNull(FinancialCalculator.parseUsdToCents("-5.00"))
        assertNull(FinancialCalculator.parseUsdToCents("12.345"))
        assertNull(FinancialCalculator.parseUsdToCents("999999.00"))
    }

    @Test
    fun `moneyCents addition and subtraction are exact without floating point drift`() {
        val total = MoneyCents(10L) + MoneyCents(20L)
        assertEquals(MoneyCents(30L), total)
        assertEquals(MoneyCents(1999L), MoneyCents(2000L) - MoneyCents(1L))
    }

    @Test
    fun `bank withdrawal fee applies conditionally under 25 dollars only`() {
        assertEquals(50L, FinancialCalculator.calculateWithdrawalFeeCents(1000L, bankMethod))
        assertEquals(50L, FinancialCalculator.calculateWithdrawalFeeCents(2499L, bankMethod))
        assertEquals(0L, FinancialCalculator.calculateWithdrawalFeeCents(2500L, bankMethod))
        assertEquals(0L, FinancialCalculator.calculateWithdrawalFeeCents(5000L, bankMethod))
    }

    @Test
    fun `validateWithdrawal catches zero, below minimum, above maximum, and insufficient balance including fee`() {
        val zero = FinancialCalculator.validateWithdrawal("0", paypalMethod, 5000L)
        assertTrue(zero is WithdrawalValidationResult.InvalidAmount)

        val belowMin = FinancialCalculator.validateWithdrawal("4.99", paypalMethod, 5000L)
        assertTrue(belowMin is WithdrawalValidationResult.BelowMinimum)

        val aboveMax = FinancialCalculator.validateWithdrawal("600.00", paypalMethod, 100_000L)
        assertTrue(aboveMax is WithdrawalValidationResult.AboveMaximum)

        // $15.00 + $0.75 virtual card fee = $15.75 > $15.50 available
        val insufficientWithFee = FinancialCalculator.validateWithdrawal("15.00", virtualCard, 1550L)
        assertTrue(insufficientWithFee is WithdrawalValidationResult.InsufficientBalance)

        // Exactly enough including fee succeeds
        val exactValid = FinancialCalculator.validateWithdrawal("15.00", virtualCard, 1575L)
        assertTrue(exactValid is WithdrawalValidationResult.Valid)
        val valid = exactValid as WithdrawalValidationResult.Valid
        assertEquals(1500L, valid.amountCents)
        assertEquals(75L, valid.feeCents)
        assertEquals(1575L, valid.totalDebitCents)
    }

    @Test
    fun `points only task never creates cash and cash only task never creates points`() {
        val start = WalletLedgerSnapshot(
            availablePoints = 1000,
            lifetimePoints = 1000,
            availableCashCents = 500L,
            lifetimeEarningsCents = 500L,
        )
        val pointsTask = MockRepository.initialTasks.first { it.grantType == RewardGrantType.POINTS_ONLY }
        val cashTask = MockRepository.initialTasks.first { it.grantType == RewardGrantType.CASH_ONLY }
        val dualTask = MockRepository.initialTasks.first { it.grantType == RewardGrantType.POINTS_AND_CASH }

        val afterPoints = (FinancialCalculator.applyTaskCompletion(start, pointsTask, alreadyCredited = false) as LedgerOperationResult.Success).value
        assertEquals(1000 + pointsTask.rewardPoints, afterPoints.availablePoints)
        assertEquals(500L, afterPoints.availableCashCents)

        val afterCash = (FinancialCalculator.applyTaskCompletion(afterPoints, cashTask, alreadyCredited = false) as LedgerOperationResult.Success).value
        assertEquals(afterPoints.availablePoints, afterCash.availablePoints)
        assertEquals(500L + cashTask.rewardCashCents, afterCash.availableCashCents)

        val afterDual = (FinancialCalculator.applyTaskCompletion(afterCash, dualTask, alreadyCredited = false) as LedgerOperationResult.Success).value
        assertEquals(afterCash.availablePoints + dualTask.rewardPoints, afterDual.availablePoints)
        assertEquals(afterCash.availableCashCents + dualTask.rewardCashCents, afterDual.availableCashCents)
    }

    @Test
    fun `duplicate task completion is blocked`() {
        val task = MockRepository.initialTasks.first().copy(availability = TaskAvailability.IN_PROGRESS)
        val result = FinancialCalculator.applyTaskCompletion(WalletLedgerSnapshot(), task, alreadyCredited = true)
        assertTrue(result is LedgerOperationResult.DuplicateIgnored)
    }

    @Test
    fun `gift card redemption deducts points only and leaves cash untouched`() {
        val start = WalletLedgerSnapshot(availablePoints = 2000, availableCashCents = 1000L, lifetimeEarningsCents = 1000L)
        val giftCard = MockRepository.initialRewards.first { it.category == RewardCategory.GIFT_CARDS }

        val res = FinancialCalculator.applyRewardRedemption(start, giftCard, alreadyRedeemed = false)
        assertTrue(res is LedgerOperationResult.Success)
        val (updated, convertedCash) = (res as LedgerOperationResult.Success).value
        assertEquals(0L, convertedCash)
        assertEquals(2000 - giftCard.requiredPoints, updated.availablePoints)
        assertEquals(giftCard.requiredPoints, updated.redeemedPoints)
        assertEquals(1000L, updated.availableCashCents)
    }

    @Test
    fun `cash reward redemption converts points to cash using explicit rule`() {
        val start = WalletLedgerSnapshot(availablePoints = 1500, availableCashCents = 500L, lifetimeEarningsCents = 500L)
        val cashReward = MockRepository.initialRewards.first { it.id == "r_cash_10" }

        val res = FinancialCalculator.applyRewardRedemption(start, cashReward, alreadyRedeemed = false)
        assertTrue(res is LedgerOperationResult.Success)
        val (updated, convertedCash) = (res as LedgerOperationResult.Success).value
        assertEquals(1000L, convertedCash)
        assertEquals(500, updated.availablePoints)
        assertEquals(1000, updated.redeemedPoints)
        assertEquals(1500L, updated.availableCashCents)
        assertEquals(1500L, updated.lifetimeEarningsCents)
    }

    @Test
    fun `reward redemption rejects insufficient points and duplicates`() {
        val giftCard = MockRepository.initialRewards.first { it.category == RewardCategory.GIFT_CARDS }
        val lowPoints = WalletLedgerSnapshot(availablePoints = 100)
        assertTrue(
            FinancialCalculator.applyRewardRedemption(lowPoints, giftCard, alreadyRedeemed = false)
                is LedgerOperationResult.InsufficientBalance
        )
        val enoughPoints = WalletLedgerSnapshot(availablePoints = 5000)
        assertTrue(
            FinancialCalculator.applyRewardRedemption(enoughPoints, giftCard, alreadyRedeemed = true)
                is LedgerOperationResult.DuplicateIgnored
        )
    }

    @Test
    fun `reserve rollback and settle handle withdrawal fees exactly once`() {
        val start = WalletLedgerSnapshot(availableCashCents = 3000L)
        val valid = FinancialCalculator.validateWithdrawal("15.00", virtualCard, 3000L) as WithdrawalValidationResult.Valid

        val reserved = FinancialCalculator.reservePendingWithdrawal(start, valid)
        assertEquals(1425L, reserved.availableCashCents)
        assertEquals(1500L, reserved.pendingCashCents)
        assertEquals(1500L, reserved.pendingWithdrawalsCents)
        assertEquals(75L, reserved.totalFeesCents)

        // Rollback restores exact amount + fee
        val rolledBack = FinancialCalculator.rollbackFailedWithdrawal(reserved, valid.amountCents, valid.feeCents)
        assertEquals(3000L, rolledBack.availableCashCents)
        assertEquals(0L, rolledBack.pendingCashCents)
        assertEquals(0L, rolledBack.totalFeesCents)
        assertEquals(1500L, rolledBack.failedWithdrawalsCents)

        // Settle moves pending to completed without charging fee twice
        val settled = FinancialCalculator.settlePendingWithdrawal(reserved, valid.amountCents)
        assertEquals(1425L, settled.availableCashCents)
        assertEquals(0L, settled.pendingCashCents)
        assertEquals(1500L, settled.completedWithdrawalsCents)
        assertEquals(75L, settled.totalFeesCents)
    }

    @Test
    fun `currency formatter formats cents cleanly across currencies`() {
        assertEquals("$42.80", ExactCurrencyFormatter.formatCents(4280L, AppCurrency.USD))
        assertEquals("+$10.00", ExactCurrencyFormatter.formatCents(1000L, AppCurrency.USD, showSign = true))
        assertEquals("-$25.00", ExactCurrencyFormatter.formatCents(-2500L, AppCurrency.USD))
        assertEquals("€9.20", ExactCurrencyFormatter.formatCents(1000L, AppCurrency.EUR))
        assertEquals("£7.90", ExactCurrencyFormatter.formatCents(1000L, AppCurrency.GBP))
        assertEquals("AED 36.70", ExactCurrencyFormatter.formatCents(1000L, AppCurrency.AED))
        assertEquals("4,280 pts", ExactCurrencyFormatter.formatPoints(4280))
        assertEquals("+280 pts", ExactCurrencyFormatter.formatPoints(280, showSign = true))
    }

    @Test
    fun `deterministic reference code formatting produces valid AMB code`() {
        assertEquals("AMB-100001", FinancialCalculator.formatWithdrawalReference(1L))
        assertEquals("AMB-100042", FinancialCalculator.formatWithdrawalReference(42L))
    }
}
