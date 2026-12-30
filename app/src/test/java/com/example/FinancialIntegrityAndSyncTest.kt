package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppNotification
import com.example.data.AppSettings
import com.example.data.MockRepository
import com.example.data.PaymentMethod
import com.example.data.RewardRedemptionRecord
import com.example.data.RewardTask
import com.example.data.TransactionStatus
import com.example.data.WalletTransaction
import com.example.data.local.AmberlyDatabase
import com.example.data.local.AmberlyRepository
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import com.example.data.local.PersistedSurveyDraft
import com.example.data.local.PersistedWalletData
import com.example.data.local.TransactionEntity
import com.example.data.local.WithdrawalExecutionResult
import com.example.data.remote.AmberlyRemoteDataSource
import com.example.data.remote.LedgerEntryDto
import com.example.data.remote.ProfileDto
import com.example.data.remote.RewardRedemptionDto
import com.example.data.remote.ServerSyncPayload
import com.example.data.remote.SyncingAmberlyRepository
import com.example.data.remote.WalletAccountDto
import com.example.data.remote.WithdrawalRequestDto
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import com.example.domain.WalletLedgerSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.SocketTimeoutException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinancialIntegrityAndSyncTest {

    private lateinit var database: AmberlyDatabase
    private lateinit var tempPrefsFile: File
    private lateinit var baseLocalRepo: LocalAmberlyRepository
    private lateinit var spyLocalRepo: SpyAmberlyRepository

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = AmberlyDatabase.createInMemory(context)
        tempPrefsFile = File(context.cacheDir, "integrity_prefs_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ) { tempPrefsFile }
        baseLocalRepo = LocalAmberlyRepository(
            database = database,
            settingsStore = DataStoreSettingsRepository(dataStore),
        )
        baseLocalRepo.ensureSeeded()
        spyLocalRepo = SpyAmberlyRepository(baseLocalRepo)
    }

    @After
    fun tearDown() {
        database.close()
        tempPrefsFile.delete()
    }

    @Test
    fun `cloud completeTask calls server RPC once and never mutates local Room directly`() = runBlocking {
        val remote = FakeRemoteDataSource(userId = "uid-1").apply {
            serverWallet = WalletAccountDto(
                userId = "uid-1",
                availablePoints = 2000L,
                lifetimePoints = 3000L,
                availableCashCents = 2500L,
                lifetimeEarningsCents = 2500L,
            )
            serverLedger = listOf(
                LedgerEntryDto(
                    id = "srv-tx-task-1",
                    userId = "uid-1",
                    idempotencyKey = "task_uid-1_t_coffee_survey",
                    entryType = "SURVEY",
                    status = "COMPLETED",
                    title = "Coffee Habits",
                    subtitle = "Server credited",
                    pointsDelta = 150L,
                    amountCents = 0L,
                    createdAt = "2026-12-29T18:10:00.123456+00:00",
                ),
            )
        }
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remote, database = database)

        val result = repo.completeTask("t_coffee_survey")
        assertTrue("Expected Success, got $result", result is LedgerOperationResult.Success)
        assertEquals(1, remote.completeTaskCalls)
        assertEquals("Must never execute local completeTask in cloud mode", 0, spyLocalRepo.completeTaskCalls)
        assertEquals(1, remote.syncFetchCalls)

        val cached = repo.walletFlow.first()
        assertEquals(2000, cached.ledger.availablePoints)
        assertEquals(2500L, cached.ledger.availableCashCents)
        val cachedTx = database.transactionDao().getById("srv-tx-task-1")
        assertEquals("COMPLETED", cachedTx?.status)
    }

    @Test
    fun `cloud redeemReward calls server RPC once and never mutates local Room directly`() = runBlocking {
        val key = "redeem_key_1"
        val remote = FakeRemoteDataSource(userId = "uid-1").apply {
            serverWallet = WalletAccountDto(userId = "uid-1", availablePoints = 700L, redeemedPoints = 500L)
            serverRedemptions = listOf(
                RewardRedemptionDto(
                    id = "srv-red-1",
                    idempotencyKey = key,
                    userId = "uid-1",
                    rewardId = "r_amazon_5",
                    pointsSpent = 500,
                    cashConvertedCents = 0L,
                    createdAt = "2026-12-29T18:15:00Z",
                ),
            )
        }
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remote, database = database)

        val result = repo.redeemReward("r_amazon_5", key)
        assertTrue("Expected Success, got $result", result is LedgerOperationResult.Success)
        assertEquals("srv-red-1", (result as LedgerOperationResult.Success).value.id)
        assertEquals(1, remote.redeemRewardCalls)
        assertEquals("Must never execute local redeemReward in cloud mode", 0, spyLocalRepo.redeemRewardCalls)
        assertEquals(1, remote.syncFetchCalls)
        assertEquals(700, repo.walletFlow.first().ledger.availablePoints)
    }

    @Test
    fun `cloud submitWithdrawal calls server RPC once and never mutates local Room directly`() = runBlocking {
        val method = MockRepository.paymentMethods.first()
        val remote = FakeRemoteDataSource(userId = "uid-1").apply {
            serverWallet = WalletAccountDto(
                userId = "uid-1",
                availableCashCents = 1000L,
                pendingWithdrawalsCents = 1500L,
                withdrawalSequence = 42L,
            )
            serverLedger = listOf(
                LedgerEntryDto(
                    id = "srv-wd-1",
                    userId = "uid-1",
                    idempotencyKey = "wd_key_41",
                    entryType = "WITHDRAWAL",
                    status = "PENDING",
                    title = "PayPal Withdrawal Request",
                    subtitle = "Ref AMB-000041 · Simulated pending",
                    amountCents = -1500L,
                    feeCents = 0L,
                    createdAt = "2026-12-29T18:20:00Z",
                ),
            )
        }
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remote, database = database)

        val result = repo.submitWithdrawal(method, "15.00", "wd_key_41")
        assertTrue("Expected Success, got $result", result is LedgerOperationResult.Success)
        assertEquals("AMB-000041", (result as LedgerOperationResult.Success).value.referenceCode)
        assertEquals(1, remote.withdrawalCalls)
        assertEquals("Must never execute local submitWithdrawal in cloud mode", 0, spyLocalRepo.submitWithdrawalCalls)
        assertEquals(1, remote.syncFetchCalls)
        assertEquals(1000L, repo.walletFlow.first().ledger.availableCashCents)
    }

    @Test
    fun `duplicate server responses return DuplicateIgnored with zero local mutation`() = runBlocking {
        val remote = FakeRemoteDataSource(userId = "uid-1").apply {
            completeTaskResponse = buildJsonObject { put("status", "DUPLICATE_IGNORED") }
            redeemRewardResponse = buildJsonObject { put("status", "DUPLICATE_IGNORED") }
            withdrawalResponse = buildJsonObject { put("status", "DUPLICATE_IGNORED") }
        }
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remote, database = database)

        assertTrue(repo.completeTask("t_coffee_survey") is LedgerOperationResult.DuplicateIgnored)
        assertTrue(repo.redeemReward("r_amazon_5", "dup_r") is LedgerOperationResult.DuplicateIgnored)
        assertTrue(
            repo.submitWithdrawal(MockRepository.paymentMethods.first(), "15.00", "dup_w")
                is LedgerOperationResult.DuplicateIgnored,
        )
        assertEquals(0, spyLocalRepo.completeTaskCalls)
        assertEquals(0, spyLocalRepo.redeemRewardCalls)
        assertEquals(0, spyLocalRepo.submitWithdrawalCalls)
    }

    @Test
    fun `deterministic RPC failure never falls back to local financial mutations`() = runBlocking {
        val before = spyLocalRepo.walletFlow.first().ledger
        val remote = FakeRemoteDataSource(userId = "uid-1").apply {
            completeTaskError = IllegalStateException("Task is not available.")
            redeemRewardError = IllegalStateException("Insufficient points balance.")
            withdrawalError = IllegalStateException("Withdrawals are paused for this account status.")
        }
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remote, database = database)

        assertTrue(repo.completeTask("t_coffee_survey") is LedgerOperationResult.ValidationFailed)
        assertTrue(repo.redeemReward("r_amazon_5", "fail_r") is LedgerOperationResult.InsufficientBalance)
        assertTrue(
            repo.submitWithdrawal(MockRepository.paymentMethods.first(), "15.00", "fail_w")
                is LedgerOperationResult.ValidationFailed,
        )
        assertEquals(0, spyLocalRepo.completeTaskCalls)
        assertEquals(0, spyLocalRepo.redeemRewardCalls)
        assertEquals(0, spyLocalRepo.submitWithdrawalCalls)
        assertEquals(before, spyLocalRepo.walletFlow.first().ledger)
    }

    @Test
    fun `timeout RPC outcome reconciles against server before returning result`() = runBlocking {
        val remoteFound = FakeRemoteDataSource(userId = "uid-1").apply {
            completeTaskError = SocketTimeoutException("Read timed out")
            serverWallet = WalletAccountDto(userId = "uid-1", availablePoints = 1800L)
            serverLedger = listOf(
                LedgerEntryDto(
                    id = "srv-reconciled-1",
                    userId = "uid-1",
                    idempotencyKey = "task_uid-1_t_coffee_survey",
                    entryType = "SURVEY",
                    status = "COMPLETED",
                    title = "Coffee Habits",
                    pointsDelta = 150L,
                    createdAt = "2026-12-29T18:30:00Z",
                ),
            )
        }
        val repoFound = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remoteFound, database = database)
        val reconciled = repoFound.completeTask("t_coffee_survey")
        assertTrue("Expected reconciled Success, got $reconciled", reconciled is LedgerOperationResult.Success)
        assertEquals(1800, (reconciled as LedgerOperationResult.Success).value.availablePoints)
        assertEquals(0, spyLocalRepo.completeTaskCalls)

        val remoteUnknown = FakeRemoteDataSource(userId = "uid-1").apply {
            withdrawalError = SocketTimeoutException("Connection timed out")
        }
        val repoUnknown = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remoteUnknown, database = database)
        val pending = repoUnknown.submitWithdrawal(MockRepository.paymentMethods.first(), "15.00", "wd_uncertain")
        assertTrue("Expected PendingReconciliation, got $pending", pending is LedgerOperationResult.PendingReconciliation)
        assertEquals("wd_uncertain", (pending as LedgerOperationResult.PendingReconciliation).idempotencyKey)
        assertEquals(0, spyLocalRepo.submitWithdrawalCalls)
    }

    @Test
    fun `sync failure after successful RPC returns PendingReconciliation without fabricating balance or retrying RPC`() = runBlocking {
        val before = spyLocalRepo.walletFlow.first().ledger
        val remote = FakeRemoteDataSource(userId = "uid-1").apply {
            syncError = IllegalStateException("Temporary sync outage")
        }
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remote, database = database)

        val result = repo.completeTask("t_coffee_survey")
        assertTrue(
            "Expected PendingReconciliation when post-RPC sync fails, got $result",
            result is LedgerOperationResult.PendingReconciliation,
        )
        assertEquals(1, remote.completeTaskCalls)
        assertEquals(0, spyLocalRepo.completeTaskCalls)
        assertEquals("Cached balance must not be mutated without server sync", before, spyLocalRepo.walletFlow.first().ledger)
    }

    @Test
    fun `unconfigured offline mode fails closed without demo task completion`() = runBlocking {
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = null, database = database)
        val result = repo.completeTask("t_coffee_survey")
        assertTrue(result is LedgerOperationResult.ValidationFailed)
        assertEquals(1, spyLocalRepo.completeTaskCalls)
    }

    @Test
    fun `cloud withdrawal fails closed when unauthenticated or method disabled without mutating Room`() = runBlocking {
        val unauthRemote = FakeRemoteDataSource(userId = null)
        val unauthRepo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = unauthRemote, database = database)
        assertTrue(
            unauthRepo.submitWithdrawal(MockRepository.paymentMethods.first(), "15.00", "wd_unauth")
                is LedgerOperationResult.ValidationFailed,
        )

        val before = spyLocalRepo.walletFlow.first()
        val authRemote = FakeRemoteDataSource(userId = "uid-1")
        val authRepo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = authRemote, database = database)
        val disabledMethod = MockRepository.paymentMethods.first().copy(enabled = false)
        val disabledResult = authRepo.submitWithdrawal(disabledMethod, "15.00", "wd_disabled")
        assertTrue(disabledResult is LedgerOperationResult.ValidationFailed)
        assertEquals(0, authRemote.withdrawalCalls)
        assertEquals(0, spyLocalRepo.submitWithdrawalCalls)
        assertEquals(before.ledger, spyLocalRepo.walletFlow.first().ledger)
        assertEquals(before.withdrawalSequence, spyLocalRepo.walletFlow.first().withdrawalSequence)
    }

    @Test
    fun `syncFromServer updates mutable status without dropping changes and reconciles stale local id`() = runBlocking {
        // Seed a synthetic local row sharing the same idempotencyKey as the authoritative server row.
        database.transactionDao().insertStrict(
            TransactionEntity(
                id = "local_synthetic_wd_9",
                idempotencyKey = "wd_sync_9",
                title = "PayPal Prototype Request",
                subtitle = "Local stale pending",
                dateLabel = "Just now",
                amountCents = -1500L,
                feeCents = 0L,
                pointsDelta = 0,
                type = "WITHDRAWAL",
                status = "PENDING",
                createdAtMillis = 1_000L,
            ),
        )

        val remote = FakeRemoteDataSource(userId = "uid-1").apply {
            serverLedger = listOf(
                LedgerEntryDto(
                    id = "srv_wd_9",
                    userId = "uid-1",
                    idempotencyKey = "wd_sync_9",
                    entryType = "WITHDRAWAL",
                    status = "PENDING",
                    title = "PayPal Withdrawal Request",
                    subtitle = "Ref AMB-000009 · Pending",
                    amountCents = -1500L,
                    feeCents = 0L,
                    createdAt = "2026-12-29T12:00:00.123456+00:00",
                ),
            )
        }
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remote, database = database)

        assertTrue(repo.syncFromServer().isSuccess)
        assertEquals(null, database.transactionDao().getById("local_synthetic_wd_9"))
        val syncedPending = database.transactionDao().getById("srv_wd_9")!!
        assertEquals("PENDING", syncedPending.status)
        val originalCreatedAt = syncedPending.createdAtMillis

        // Server transitions status from PENDING -> APPROVED_SIMULATED (mapped to COMPLETED)
        remote.serverLedger = listOf(
            remote.serverLedger.first().copy(
                status = "APPROVED_SIMULATED",
                subtitle = "Ref AMB-000009 · Approved (simulated)",
            ),
        )
        assertTrue(repo.syncFromServer().isSuccess)
        val syncedCompleted = database.transactionDao().getById("srv_wd_9")!!
        assertEquals("COMPLETED", syncedCompleted.status)
        assertEquals("Ref AMB-000009 · Approved (simulated)", syncedCompleted.subtitle)
        assertEquals("Immutable amount must remain intact", -1500L, syncedCompleted.amountCents)
        assertEquals("Immutable timestamp must remain intact", originalCreatedAt, syncedCompleted.createdAtMillis)

        // Repeated sync must remain strictly idempotent (single row for key)
        assertTrue(repo.syncFromServer().isSuccess)
        assertEquals(1, database.transactionDao().countByIdempotencyKey("wd_sync_9"))

        // REVERSED status maps cleanly to FAILED
        assertEquals(TransactionStatus.FAILED, SyncingAmberlyRepository.mapServerTransactionStatus("REVERSED"))
    }

    @Test
    fun `submitSupportTicket uses atomic RPC, validates inputs, fails closed on auth or RPC error`() = runBlocking {
        val unauthRepo = SyncingAmberlyRepository(
            local = spyLocalRepo,
            remoteDataSource = FakeRemoteDataSource(userId = null),
            database = database,
        )
        assertTrue(unauthRepo.submitSupportTicket("Help", "Need help").isFailure)

        val remote = FakeRemoteDataSource(userId = "uid-1")
        val repo = SyncingAmberlyRepository(local = spyLocalRepo, remoteDataSource = remote, database = database)

        // Client validation rejects blank subject/message before RPC
        assertTrue(repo.submitSupportTicket("   ", "Body").isFailure)
        assertEquals(0, remote.supportTicketCalls)

        // Atomic RPC success returns both ticket and message references
        val ok = repo.submitSupportTicket("Missing reward", "Task completed earlier")
        assertTrue(ok.isSuccess)
        assertEquals(1, remote.supportTicketCalls)
        assertTrue(ok.getOrThrow().contains("tkt-1234"))

        // Atomic RPC failure propagates cleanly (no partial ticket creation client-side)
        remote.supportTicketError = IllegalStateException("Message insert rolled back")
        val failed = repo.submitSupportTicket("Another issue", "Details")
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull()?.message?.contains("rolled back") == true)
    }

    private class SpyAmberlyRepository(
        private val delegate: AmberlyRepository,
    ) : AmberlyRepository {
        var completeTaskCalls = 0
        var redeemRewardCalls = 0
        var submitWithdrawalCalls = 0

        override val walletFlow: Flow<PersistedWalletData> = delegate.walletFlow
        override val transactionsFlow: Flow<List<WalletTransaction>> = delegate.transactionsFlow
        override val tasksFlow: Flow<List<RewardTask>> = delegate.tasksFlow
        override val surveyDraftsFlow: Flow<Map<String, PersistedSurveyDraft>> = delegate.surveyDraftsFlow
        override val notificationsFlow: Flow<List<AppNotification>> = delegate.notificationsFlow
        override val redemptionsFlow: Flow<List<RewardRedemptionRecord>> = delegate.redemptionsFlow
        override val settingsFlow: Flow<AppSettings> = delegate.settingsFlow

        override suspend fun ensureSeeded() = delegate.ensureSeeded()
        override suspend fun startTask(taskId: String) = delegate.startTask(taskId)
        override suspend fun completeTask(taskId: String): LedgerOperationResult<WalletLedgerSnapshot> {
            completeTaskCalls++
            return delegate.completeTask(taskId)
        }
        override suspend fun saveSurveyDraft(taskId: String, stepIndex: Int, answers: SurveyDraftAnswers) =
            delegate.saveSurveyDraft(taskId, stepIndex, answers)
        override suspend fun clearSurveyDraft(taskId: String) = delegate.clearSurveyDraft(taskId)
        override suspend fun redeemReward(rewardId: String, idempotencyKey: String): LedgerOperationResult<RewardRedemptionRecord> {
            redeemRewardCalls++
            return delegate.redeemReward(rewardId, idempotencyKey)
        }
        override suspend fun submitWithdrawal(
            method: PaymentMethod,
            rawAmountInput: String,
            idempotencyKey: String,
        ): LedgerOperationResult<WithdrawalExecutionResult> {
            submitWithdrawalCalls++
            return delegate.submitWithdrawal(method, rawAmountInput, idempotencyKey)
        }
        override suspend fun markNotificationRead(id: String) = delegate.markNotificationRead(id)
        override suspend fun markAllNotificationsRead() = delegate.markAllNotificationsRead()
        override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) = delegate.updateSettings(transform)
    }

    private class FakeRemoteDataSource(
        private val userId: String?,
    ) : AmberlyRemoteDataSource {
        var completeTaskCalls = 0
        var redeemRewardCalls = 0
        var withdrawalCalls = 0
        var supportTicketCalls = 0
        var syncFetchCalls = 0

        var serverWallet: WalletAccountDto? = WalletAccountDto(userId = userId ?: "anon")
        var serverLedger: List<LedgerEntryDto> = emptyList()
        var serverRedemptions: List<RewardRedemptionDto> = emptyList()
        var serverWithdrawals: List<WithdrawalRequestDto> = emptyList()

        var syncError: Throwable? = null
        var completeTaskError: Throwable? = null
        var redeemRewardError: Throwable? = null
        var withdrawalError: Throwable? = null
        var supportTicketError: Throwable? = null

        var completeTaskResponse: JsonObject = buildJsonObject {
            put("status", "SUCCESS")
            put("points_awarded", 150)
            put("cash_cents_awarded", 0)
        }
        var redeemRewardResponse: JsonObject = buildJsonObject {
            put("status", "SUCCESS")
            put("redemption_id", "srv-red-1")
            put("points_spent", 500)
            put("cash_converted_cents", 0)
        }
        var withdrawalResponse: JsonObject = buildJsonObject {
            put("status", "SUCCESS")
            put("request_id", "srv-req-41")
            put("reference_code", "AMB-000041")
            put("amount_cents", 1500)
            put("fee_cents", 0)
        }
        var supportTicketResponse: JsonObject = buildJsonObject {
            put("status", "CREATED")
            put("ticket_id", "tkt-12345678")
            put("message_id", "msg-abcdef12")
        }

        override fun currentUserId(): String? = userId

        override suspend fun fetchSyncPayload(userId: String, pageSize: Long, offset: Long): ServerSyncPayload {
            syncFetchCalls++
            syncError?.let { throw it }
            return ServerSyncPayload(
                profile = ProfileDto(id = userId, email = "member@example.com"),
                wallet = serverWallet,
                ledger = serverLedger,
                submissions = emptyList(),
                redemptions = serverRedemptions,
                notifications = emptyList(),
            )
        }

        override suspend fun findLedgerEntryByIdempotencyKey(userId: String, idempotencyKey: String): LedgerEntryDto? =
            serverLedger.firstOrNull { it.idempotencyKey == idempotencyKey }

        override suspend fun findWithdrawalByIdempotencyKey(userId: String, idempotencyKey: String): WithdrawalRequestDto? =
            serverWithdrawals.firstOrNull { it.idempotencyKey == idempotencyKey }

        override suspend fun findRedemptionByIdempotencyKey(userId: String, idempotencyKey: String): RewardRedemptionDto? =
            serverRedemptions.firstOrNull { it.idempotencyKey == idempotencyKey }

        override suspend fun callCompleteTaskAtomic(taskId: String, idempotencyKey: String): JsonObject {
            completeTaskCalls++
            completeTaskError?.let { throw it }
            return completeTaskResponse
        }

        override suspend fun callRedeemRewardAtomic(rewardId: String, idempotencyKey: String): JsonObject {
            redeemRewardCalls++
            redeemRewardError?.let { throw it }
            return redeemRewardResponse
        }

        override suspend fun callRequestWithdrawalAtomic(
            methodId: String,
            methodName: String,
            amountCents: Long,
            idempotencyKey: String,
        ): JsonObject {
            withdrawalCalls++
            withdrawalError?.let { throw it }
            return withdrawalResponse
        }

        override suspend fun callCreateSupportTicketAtomic(
            subject: String,
            message: String,
            category: String,
            priority: String,
        ): JsonObject {
            supportTicketCalls++
            supportTicketError?.let { throw it }
            return supportTicketResponse
        }

        override suspend fun markNotificationRead(id: String) = Unit
        override suspend fun markAllNotificationsRead(userId: String) = Unit
    }
}
