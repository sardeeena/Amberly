package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppCurrency
import com.example.data.MockRepository
import com.example.data.TransactionStatus
import com.example.data.local.AmberlyDatabase
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalRepositoryTest {

    private lateinit var database: AmberlyDatabase
    private lateinit var tempPrefsFile: File
    private lateinit var repository: LocalAmberlyRepository
    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = AmberlyDatabase.createInMemory(context)
        tempPrefsFile = File(context.cacheDir, "test_prefs_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = testScope) { tempPrefsFile }
        val settingsStore = DataStoreSettingsRepository(dataStore)
        repository = LocalAmberlyRepository(
            database = database,
            settingsStore = settingsStore,
            clock = { 1_735_500_000_000L },
        )
    }

    @After
    fun tearDown() {
        database.close()
        tempPrefsFile.delete()
    }

    @Test
    fun `seeding is idempotent and separates initial points and cash`() = runTest {
        repository.ensureSeeded()
        repository.ensureSeeded()

        val wallet = repository.walletFlow.first()
        assertEquals(MockRepository.initialLedger.availablePoints, wallet.ledger.availablePoints)
        assertEquals(MockRepository.initialLedger.availableCashCents, wallet.ledger.availableCashCents)
        assertEquals(MockRepository.initialTransactions.size, repository.transactionsFlow.first().size)
    }

    @Test
    fun `task completion credits once and blocks duplicates`() = runTest {
        repository.ensureSeeded()
        val before = repository.walletFlow.first().ledger

        val first = repository.completeTask("t_daily_streak")
        assertTrue(first is LedgerOperationResult.Success)
        val after = repository.walletFlow.first().ledger
        assertEquals(before.availablePoints + 150, after.availablePoints)
        assertEquals(before.availableCashCents, after.availableCashCents) // POINTS_ONLY task must not create cash

        val duplicate = repository.completeTask("t_daily_streak")
        assertTrue(duplicate is LedgerOperationResult.DuplicateIgnored)
        assertEquals(after.availablePoints, repository.walletFlow.first().ledger.availablePoints)
    }

    @Test
    fun `reward redemption separates gift cards from cash conversion and blocks duplicates`() = runTest {
        repository.ensureSeeded()
        val before = repository.walletFlow.first().ledger

        val gift = repository.redeemReward("r_coffee_card", "idemp_gift_1")
        assertTrue(gift is LedgerOperationResult.Success)
        val afterGift = repository.walletFlow.first().ledger
        assertEquals(before.availablePoints - 1400, afterGift.availablePoints)
        assertEquals(before.availableCashCents, afterGift.availableCashCents) // Gift card must NOT alter cash

        val dupGift = repository.redeemReward("r_coffee_card", "idemp_gift_2")
        assertTrue(dupGift is LedgerOperationResult.DuplicateIgnored)

        val cashConv = repository.redeemReward("r_cash_10", "idemp_cash_1")
        assertTrue(cashConv is LedgerOperationResult.Success)
        val afterCash = repository.walletFlow.first().ledger
        assertEquals(afterGift.availablePoints - 1000, afterCash.availablePoints)
        assertEquals(afterGift.availableCashCents + 1000L, afterCash.availableCashCents)
    }

    @Test
    fun `withdrawal lifecycle protects duplicates and rolls back failures cleanly`() = runTest {
        repository.ensureSeeded()
        val paypal = MockRepository.paymentMethods.first { it.id == "pm_paypal" }
        val bank = MockRepository.paymentMethods.first { it.id == "pm_bank" }
        val start = repository.walletFlow.first().ledger

        // Valid pending withdrawal ($10.00 via bank -> $0.50 fee under $25)
        val ok = repository.submitWithdrawal(bank, "10.00", "wd_key_1", simulateFailure = false)
        assertTrue(ok is LedgerOperationResult.Success)
        val afterPending = repository.walletFlow.first().ledger
        assertEquals(start.availableCashCents - 1050L, afterPending.availableCashCents)
        assertEquals(start.pendingCashCents + 1000L, afterPending.pendingCashCents)
        assertEquals(50L, afterPending.totalFeesCents)

        // Duplicate idempotency key blocked
        val dup = repository.submitWithdrawal(bank, "10.00", "wd_key_1", simulateFailure = false)
        assertTrue(dup is LedgerOperationResult.DuplicateIgnored)

        // Simulated failure rolls back cleanly (zero permanent deduction)
        val beforeFail = repository.walletFlow.first().ledger
        val fail = repository.submitWithdrawal(paypal, "5.00", "wd_key_fail", simulateFailure = true)
        assertTrue(fail is LedgerOperationResult.Success)
        val afterFail = repository.walletFlow.first().ledger
        assertEquals(beforeFail.availableCashCents, afterFail.availableCashCents)
        assertEquals(beforeFail.totalFeesCents, afterFail.totalFeesCents)
        assertEquals(beforeFail.failedWithdrawalsCents + 500L, afterFail.failedWithdrawalsCents)
        val failedTx = repository.transactionsFlow.first().first { it.idempotencyKey == "wd_key_fail" }
        assertEquals(TransactionStatus.FAILED, failedTx.status)
        assertEquals(0L, failedTx.amountCents)
    }

    @Test
    fun `survey draft persists and clears on task completion`() = runTest {
        repository.ensureSeeded()
        val draft = SurveyDraftAnswers(
            singleAnswers = mapOf("q1" to "Almost every weekday"),
            multiAnswers = mapOf("q2" to setOf("Fast pickup or delivery")),
        )
        repository.saveSurveyDraft("t_coffee_survey", 2, draft)

        val saved = repository.surveyDraftsFlow.first()["t_coffee_survey"]
        assertNotNull(saved)
        assertEquals(2, saved?.currentStepIndex)
        assertEquals(draft, saved?.answers)

        repository.completeTask("t_coffee_survey")
        assertTrue("t_coffee_survey" !in repository.surveyDraftsFlow.first())
    }

    @Test
    fun `notifications and datastore preferences persist properly`() = runTest {
        repository.ensureSeeded()
        assertTrue(repository.notificationsFlow.first().any { it.isUnread })

        repository.markAllNotificationsRead()
        assertFalse(repository.notificationsFlow.first().any { it.isUnread })

        repository.updateSettings { it.copy(currency = AppCurrency.EUR, darkMode = true) }
        val settings = repository.settingsFlow.first()
        assertEquals(AppCurrency.EUR, settings.currency)
        assertTrue(settings.darkMode)
    }
}
