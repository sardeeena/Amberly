package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppCurrency
import com.example.data.MockRepository
import com.example.data.local.AmberlyDatabase
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import com.example.data.local.NotificationEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.WalletSnapshotEntity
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
    fun `ensureSeeded never inserts demo balances, tasks, transactions, or notifications`() = runTest {
        repository.ensureSeeded()
        repository.ensureSeeded()

        val wallet = repository.walletFlow.first()
        assertEquals(0, wallet.ledger.availablePoints)
        assertEquals(0L, wallet.ledger.availableCashCents)
        assertEquals(0, wallet.completedTasksCount)
        assertTrue(repository.transactionsFlow.first().isEmpty())
        assertTrue(repository.tasksFlow.first().isEmpty())
        assertTrue(repository.notificationsFlow.first().isEmpty())
        assertTrue(repository.redemptionsFlow.first().isEmpty())
    }

    @Test
    fun `financial mutations fail closed in local cache without backend session`() = runTest {
        val taskRes = repository.completeTask("t_daily_streak")
        assertTrue(taskRes is LedgerOperationResult.ValidationFailed)

        val rewardRes = repository.redeemReward("r_coffee_card", "idemp_gift_1")
        assertTrue(rewardRes is LedgerOperationResult.ValidationFailed)

        val paypal = MockRepository.paymentMethods.first { it.id == "pm_paypal" }
        val withdrawRes = repository.submitWithdrawal(paypal, "10.00", "wd_key_1", simulateFailure = false)
        assertTrue(withdrawRes is LedgerOperationResult.ValidationFailed)
    }

    @Test
    fun `survey draft persists locally and clears explicitly`() = runTest {
        val draft = SurveyDraftAnswers(
            singleAnswers = mapOf("q1" to "Almost every weekday"),
            multiAnswers = mapOf("q2" to setOf("Fast pickup or delivery")),
        )
        repository.saveSurveyDraft("t_coffee_survey", 2, draft)

        val saved = repository.surveyDraftsFlow.first()["t_coffee_survey"]
        assertNotNull(saved)
        assertEquals(2, saved?.currentStepIndex)
        assertEquals(draft, saved?.answers)

        repository.clearSurveyDraft("t_coffee_survey")
        assertTrue("t_coffee_survey" !in repository.surveyDraftsFlow.first())
    }

    @Test
    fun `notifications read state, clearUserCache, and datastore preferences persist properly`() = runTest {
        database.walletDao().upsertSnapshot(
            WalletSnapshotEntity(
                id = 1,
                availablePoints = 500,
                lifetimePoints = 500,
                pendingPoints = 0,
                redeemedPoints = 0,
                availableCashCents = 1200L,
                pendingCashCents = 0L,
                lifetimeEarningsCents = 1200L,
                totalFeesCents = 0L,
                completedWithdrawalsCents = 0L,
                pendingWithdrawalsCents = 0L,
                failedWithdrawalsCents = 0L,
                completedTasksCount = 1,
                completedSurveysCount = 0,
                streakDays = 1,
                withdrawalSequence = 1L,
            )
        )
        database.transactionDao().insertIgnore(
            TransactionEntity(
                id = "tx_1",
                idempotencyKey = "k_1",
                title = "Synced Reward",
                subtitle = "Verified",
                dateLabel = "Today",
                amountCents = 1200L,
                feeCents = 0L,
                pointsDelta = 500,
                type = "TASK",
                status = "COMPLETED",
                createdAtMillis = 1_735_500_000_000L,
            )
        )
        database.notificationDao().insert(
            NotificationEntity(
                id = "n_1",
                category = "REWARDS",
                title = "Reward synced",
                description = "Added from server",
                timestampLabel = "Now",
                isUnread = true,
                createdAtMillis = 1_735_500_000_000L,
            )
        )
        assertTrue(repository.notificationsFlow.first().any { it.isUnread })

        repository.markAllNotificationsRead()
        assertFalse(repository.notificationsFlow.first().any { it.isUnread })

        repository.updateSettings { it.copy(currency = AppCurrency.EUR, darkMode = true) }
        val settings = repository.settingsFlow.first()
        assertEquals(AppCurrency.EUR, settings.currency)
        assertTrue(settings.darkMode)

        repository.clearUserCache()
        assertEquals(0, repository.walletFlow.first().ledger.availablePoints)
        assertTrue(repository.transactionsFlow.first().isEmpty())
        assertTrue(repository.notificationsFlow.first().isEmpty())
    }
}
