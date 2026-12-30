package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppCatalogDefaults
import com.example.data.local.AmberlyDatabase
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import com.example.data.local.PendingOperationEntity
import com.example.data.push.PushNotificationManager
import com.example.data.remote.AccountDeletionRequestDto
import com.example.data.remote.AmberlyRemoteDataSource
import com.example.data.remote.AttachmentValidator
import com.example.data.remote.LedgerEntryDto
import com.example.data.remote.PaymentMethodDto
import com.example.data.remote.ProfileDto
import com.example.data.remote.RewardRedemptionDto
import com.example.data.remote.ServerSyncPayload
import com.example.data.remote.SyncingAmberlyRepository
import com.example.data.remote.SyncingAmberlyRepository.Companion.toDomain
import com.example.data.remote.WalletAccountDto
import com.example.data.remote.WithdrawalRequestDto
import com.example.domain.FinancialCalculator
import com.example.domain.LedgerOperationResult
import com.example.ui.state.RewardsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.SocketTimeoutException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductionCompletionTest {

    @Test
    fun `pending_operations table survives database close and reopen`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "amberly_persist_test_${System.nanoTime()}.db"
        try {
            val db1 = Room.databaseBuilder(context, AmberlyDatabase::class.java, dbName)
                .addMigrations(AmberlyDatabase.MIGRATION_1_2)
                .allowMainThreadQueries()
                .build()
            db1.pendingOperationDao().upsert(
                PendingOperationEntity(
                    idempotencyKey = "wd_persist_1",
                    userId = "user-1",
                    operationType = "WITHDRAWAL",
                    targetId = "pm_paypal",
                    amountCents = 1500L,
                    methodId = "pm_paypal",
                    status = "PENDING_RECONCILIATION",
                    errorMessage = "Timed out",
                    createdAtMillis = 1000L,
                    lastCheckedAtMillis = 2000L,
                ),
            )
            db1.close()

            val db2 = Room.databaseBuilder(context, AmberlyDatabase::class.java, dbName)
                .addMigrations(AmberlyDatabase.MIGRATION_1_2)
                .allowMainThreadQueries()
                .build()
            val loaded = db2.pendingOperationDao().getByKey("wd_persist_1")
            assertNotNull(loaded)
            assertEquals("PENDING_RECONCILIATION", loaded?.status)
            assertEquals(1500L, loaded?.amountCents)
            assertEquals("pm_paypal", loaded?.methodId)
            db2.close()
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `MIGRATION_1_2 creates pending_operations table and composite index`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "amberly_mig_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `dummy_v1` (`id` INTEGER PRIMARY KEY)")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    },
                )
                .build(),
        )
        try {
            val writable = helper.writableDatabase
            AmberlyDatabase.MIGRATION_1_2.migrate(writable)
            writable.query("SELECT name FROM sqlite_master WHERE type='table' AND name='pending_operations'").use { c ->
                assertTrue("pending_operations table must exist after MIGRATION_1_2", c.moveToFirst())
            }
            writable.query(
                "SELECT name FROM sqlite_master WHERE type='index' AND name='index_pending_operations_userId_operationType_targetId'",
            ).use { c ->
                assertTrue("Composite index must exist after MIGRATION_1_2", c.moveToFirst())
            }
            helper.close()
        } finally {
            context.deleteDatabase(dbName)
            SQLiteDatabase.deleteDatabase(context.getDatabasePath(dbName))
        }
    }

    @Test
    fun `retrying uncertain withdrawal reconciles against server before re-sending RPC`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AmberlyDatabase.createInMemory(context)
        val prefsFile = File(context.cacheDir, "completion_prefs_${System.nanoTime()}.preferences_pb")
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            ) { prefsFile }
            val local = LocalAmberlyRepository(db, DataStoreSettingsRepository(dataStore))
            local.ensureSeeded()
            val remote = CompletionFakeRemote(userId = "uid-1").apply {
                withdrawalError = SocketTimeoutException("Network dropped after commit")
            }
            val repo = SyncingAmberlyRepository(local, remote, db)
            val method = AppCatalogDefaults.paymentMethods.first()

            val first = repo.submitWithdrawal(method, "12.00", "wd_retry_key")
            assertTrue(first is LedgerOperationResult.PendingReconciliation)
            assertEquals(1, remote.withdrawalCalls)
            assertNotNull(db.pendingOperationDao().getByKey("wd_retry_key"))

            // Simulate server having actually committed the withdrawal before the timeout.
            remote.withdrawalError = null
            remote.serverWithdrawals = listOf(
                WithdrawalRequestDto(
                    id = "srv-wd-retry",
                    idempotencyKey = "wd_retry_key",
                    referenceCode = "AMB-000099",
                    userId = "uid-1",
                    methodId = method.id,
                    methodName = method.name,
                    amountCents = 1200L,
                    feeCents = 0L,
                    totalDebitCents = 1200L,
                    status = "PENDING",
                    isSimulated = false,
                ),
            )
            remote.serverWallet = WalletAccountDto(userId = "uid-1", availableCashCents = 800L, pendingWithdrawalsCents = 1200L)

            val second = repo.submitWithdrawal(method, "12.00", "wd_retry_key")
            assertTrue("Expected reconciled Success, got $second", second is LedgerOperationResult.Success)
            assertEquals("Must reconcile server record instead of re-sending RPC", 1, remote.withdrawalCalls)
            assertEquals("AMB-000099", (second as LedgerOperationResult.Success).value.referenceCode)
        } finally {
            db.close()
            prefsFile.delete()
        }
    }

    @Test
    fun `PaymentMethodDto maps fee rules accurately and disabled methods are excluded`() {
        val bankDto = PaymentMethodDto(
            id = "pm_bank",
            displayName = "Bank Transfer",
            description = "ACH/SEPA payout",
            processingTime = "2-4 business days",
            currency = "USD",
            enabled = true,
            flatFeeCents = 0L,
            underThresholdCents = 2500L,
            underThresholdFeeCents = 50L,
            minWithdrawalCents = 1000L,
            maxWithdrawalCents = 50000L,
            iconKey = "bank",
        )
        val mapped = bankDto.toDomain()
        assertEquals("pm_bank", mapped.id)
        assertEquals("USD", mapped.currency)
        assertTrue(mapped.enabled)
        assertTrue(mapped.feeLabel.contains("$25.00"))
        assertTrue(mapped.feeLabel.contains("$0.50"))
        assertEquals(50L, FinancialCalculator.calculateWithdrawalFeeCents(1500L, mapped))
        assertEquals(0L, FinancialCalculator.calculateWithdrawalFeeCents(2500L, mapped))

        val disabled = bankDto.copy(id = "pm_disabled", enabled = false).toDomain()
        assertFalse(disabled.enabled)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `RewardsViewModel uses database payment methods and handles empty enabled catalog safely`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AmberlyDatabase.createInMemory(context)
        val prefsFile = File(context.cacheDir, "pm_prefs_${System.nanoTime()}.preferences_pb")
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            ) { prefsFile }
            val local = LocalAmberlyRepository(db, DataStoreSettingsRepository(dataStore))
            val remote = CompletionFakeRemote(userId = "uid-1").apply {
                paymentMethods = listOf(
                    PaymentMethodDto(id = "pm_disabled", displayName = "Disabled Rail", enabled = false),
                )
            }
            val repo = SyncingAmberlyRepository(local, remote, db)
            repo.syncFromServer()
            val vm = RewardsViewModel(repo)
            val state = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    vm.uiState.first { it.isInitialized }
                }
            }
            assertTrue(state.paymentMethods.isEmpty())
            assertEquals(null, state.selectedPaymentMethod)
        } finally {
            Dispatchers.resetMain()
            db.close()
            prefsFile.delete()
        }
    }

    @Test
    fun `AttachmentValidator enforces MIME allowlist, size limit, and owner-prefixed paths`() {
        assertTrue(AttachmentValidator.validate("image/jpeg", 1024L).isSuccess)
        assertTrue(AttachmentValidator.validate("image/png", AttachmentValidator.MAX_SIZE_BYTES).isSuccess)
        assertTrue(AttachmentValidator.validate("image/webp", 2048L).isSuccess)
        assertTrue(AttachmentValidator.validate("application/pdf", 4096L).isSuccess)

        assertTrue(AttachmentValidator.validate("application/x-msdownload", 1024L).isFailure)
        assertTrue(AttachmentValidator.validate("text/html", 100L).isFailure)
        assertTrue(AttachmentValidator.validate("image/png", 0L).isFailure)
        assertTrue(AttachmentValidator.validate("image/png", AttachmentValidator.MAX_SIZE_BYTES + 1L).isFailure)

        val safePath = AttachmentValidator.buildOwnerStoragePath("user-1", "ticket-9", "../../evil name?.png")
        assertEquals("user-1/ticket-9/evil_name_.png", safePath)

        var threwTraversal = false
        try {
            AttachmentValidator.buildOwnerStoragePath("../other", "ticket-9", "a.png")
        } catch (_: IllegalArgumentException) {
            threwTraversal = true
        }
        assertTrue("Path traversal in userId must be rejected", threwTraversal)
    }

    @Test
    fun `executeAccountDeletion preserves REQUESTED separately from COMPLETED`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AmberlyDatabase.createInMemory(context)
        val prefsFile = File(context.cacheDir, "del_prefs_${System.nanoTime()}.preferences_pb")
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            ) { prefsFile }
            val local = LocalAmberlyRepository(db, DataStoreSettingsRepository(dataStore))
            val remote = CompletionFakeRemote(userId = "uid-1").apply {
                deleteResponse = buildJsonObject {
                    put("status", "REQUESTED")
                    put("request_id", "req-1")
                }
            }
            val repo = SyncingAmberlyRepository(local, remote, db)
            val res = repo.executeAccountDeletion("DELETE MY ACCOUNT", "Moving on")
            assertTrue(res.isSuccess)
            assertEquals("REQUESTED", res.getOrThrow().status)
            assertEquals("RESTRICTED", repo.accountStatusFlow.value)

            remote.deleteResponse = buildJsonObject {
                put("status", "COMPLETED")
                put("request_id", "req-2")
                put("completed_at", "2026-12-30T10:00:00Z")
            }
            val completed = repo.executeAccountDeletion("DELETE MY ACCOUNT", "Moving on")
            assertTrue(completed.isSuccess)
            assertEquals("COMPLETED", completed.getOrThrow().status)
            assertEquals("2026-12-30T10:00:00Z", completed.getOrThrow().completedAt)
        } finally {
            db.close()
            prefsFile.delete()
        }
    }

    @Test
    fun `PushNotificationManager maps channels and reports missing google-services honestly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(PushNotificationManager.CHANNEL_PAYOUTS, PushNotificationManager.channelForCategory("WITHDRAWALS"))
        assertEquals(PushNotificationManager.CHANNEL_PAYOUTS, PushNotificationManager.channelForCategory("PAYOUTS"))
        assertEquals(PushNotificationManager.CHANNEL_ACCOUNT, PushNotificationManager.channelForCategory("SUPPORT"))
        assertEquals(PushNotificationManager.CHANNEL_ACCOUNT, PushNotificationManager.channelForCategory("ACCOUNT"))
        assertEquals(PushNotificationManager.CHANNEL_REWARDS, PushNotificationManager.channelForCategory("OFFERS"))
        assertFalse(PushNotificationManager.isFirebaseConfigured(context))
    }

    private class CompletionFakeRemote(
        private val userId: String?,
    ) : AmberlyRemoteDataSource {
        var withdrawalCalls = 0
        var withdrawalError: Throwable? = null
        var serverWallet: WalletAccountDto? = WalletAccountDto(userId = userId ?: "anon", availableCashCents = 2000L)
        var serverWithdrawals: List<WithdrawalRequestDto> = emptyList()
        var paymentMethods: List<PaymentMethodDto> = listOf(
            PaymentMethodDto(
                id = "pm_paypal",
                displayName = "PayPal",
                enabled = true,
                minWithdrawalCents = 500L,
                maxWithdrawalCents = 50000L,
            ),
        )
        var deleteResponse: JsonObject = buildJsonObject { put("status", "REQUESTED") }

        override fun currentUserId(): String? = userId

        override suspend fun fetchSyncPayload(userId: String, pageSize: Long, offset: Long): ServerSyncPayload =
            ServerSyncPayload(
                profile = ProfileDto(id = userId, email = "test@amberly.app"),
                wallet = serverWallet,
                ledger = emptyList(),
                submissions = emptyList(),
                redemptions = emptyList(),
                notifications = emptyList(),
                paymentMethods = paymentMethods,
            )

        override suspend fun fetchPaymentMethods(): List<PaymentMethodDto> = paymentMethods

        override suspend fun findLedgerEntryByIdempotencyKey(userId: String, idempotencyKey: String): LedgerEntryDto? = null

        override suspend fun findWithdrawalByIdempotencyKey(userId: String, idempotencyKey: String): WithdrawalRequestDto? =
            serverWithdrawals.firstOrNull { it.idempotencyKey == idempotencyKey }

        override suspend fun findRedemptionByIdempotencyKey(userId: String, idempotencyKey: String): RewardRedemptionDto? = null

        override suspend fun callCompleteTaskAtomic(taskId: String, idempotencyKey: String): JsonObject =
            buildJsonObject { put("status", "SUCCESS") }

        override suspend fun callRedeemRewardAtomic(rewardId: String, idempotencyKey: String): JsonObject =
            buildJsonObject { put("status", "SUCCESS") }

        override suspend fun callRequestWithdrawalAtomic(
            methodId: String,
            methodName: String,
            amountCents: Long,
            idempotencyKey: String,
        ): JsonObject {
            withdrawalCalls++
            withdrawalError?.let { throw it }
            return buildJsonObject { put("status", "SUCCESS") }
        }

        override suspend fun callCreateSupportTicketAtomic(
            subject: String,
            message: String,
            category: String,
            priority: String,
        ): JsonObject = buildJsonObject { put("status", "CREATED") }

        override suspend fun callDeleteAccountEdgeFunction(confirmPhrase: String, reason: String): JsonObject =
            deleteResponse

        override suspend fun fetchLatestDeletionRequest(userId: String): AccountDeletionRequestDto? = null
        override suspend fun markNotificationRead(id: String) = Unit
        override suspend fun markAllNotificationsRead(userId: String) = Unit
    }
}
