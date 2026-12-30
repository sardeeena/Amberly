package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppCatalogDefaults
import com.example.data.AppSettings
import com.example.data.QuestionType
import com.example.data.local.AmberlyDatabase
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import com.example.data.remote.AdminAnalyticsSeriesDto
import com.example.data.remote.AdminOverviewMetricsDto
import com.example.data.remote.AdminRepository
import com.example.data.remote.AdminRewardDto
import com.example.data.remote.AdminSurveyDto
import com.example.data.remote.AdminSurveyQuestionDto
import com.example.data.remote.AdminTaskDto
import com.example.data.remote.AmberlyRemoteDataSource
import com.example.data.remote.AuditLogDto
import com.example.data.remote.FraudReportDto
import com.example.data.remote.LedgerEntryDto
import com.example.data.remote.NotificationCampaignDto
import com.example.data.remote.NotificationDto
import com.example.data.remote.PlatformSettingsDto
import com.example.data.remote.ProfileDto
import com.example.data.remote.RewardRedemptionDto
import com.example.data.remote.ServerSyncPayload
import com.example.data.remote.SupportMessageDto
import com.example.data.remote.SupportTicketDto
import com.example.data.remote.SurveyResponseDto
import com.example.data.remote.SyncingAmberlyRepository
import com.example.data.remote.TaskSubmissionDto
import com.example.data.remote.UserRoleDto
import com.example.data.remote.WalletAccountDto
import com.example.data.remote.WithdrawalRequestDto
import com.example.domain.AccessContext
import com.example.domain.AdminPermission
import com.example.domain.AuthSessionState
import com.example.domain.LedgerOperationResult
import com.example.domain.StaffRole
import com.example.domain.SurveyDraftAnswers
import com.example.domain.WalletLedgerSnapshot
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.screens.HelpSupportScreen
import com.example.ui.screens.WithdrawScreen
import com.example.ui.state.RewardsUiState
import com.example.ui.state.RewardsViewModel
import com.example.ui.theme.AmberlyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductionReadinessTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: AmberlyDatabase
    private lateinit var localRepo: LocalAmberlyRepository
    private lateinit var tempPrefsFile: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, AmberlyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempPrefsFile = File(context.cacheDir, "prod_prefs_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ) { tempPrefsFile }
        localRepo = LocalAmberlyRepository(db, DataStoreSettingsRepository(dataStore))
    }

    @After
    fun tearDown() {
        db.close()
        if (::tempPrefsFile.isInitialized) tempPrefsFile.delete()
    }

    @Test
    fun `cloud mode signed-out state never shows demo profile or fake balances`() = runTest {
        val remote = FakeRemoteDataSource(userId = null)
        val syncing = SyncingAmberlyRepository(localRepo, remote, db)
        syncing.ensureSeeded()

        val wallet = syncing.walletFlow.first()
        val tasks = syncing.tasksFlow.first()
        val txs = syncing.transactionsFlow.first()
        val notifications = syncing.notificationsFlow.first()
        val vm = RewardsViewModel(syncing)
        val uiState = vm.uiState.first()

        assertEquals(0, wallet.ledger.availablePoints)
        assertEquals(0L, wallet.ledger.availableCashCents)
        assertTrue(tasks.isEmpty())
        assertTrue(txs.isEmpty())
        assertTrue(notifications.isEmpty())
        assertNotEquals("Layla Mansour", uiState.user.name)
        assertEquals(AppCatalogDefaults.guestProfile.name, uiState.user.name)
        assertTrue(uiState.isCloudMode)
        assertFalse(uiState.isAuthenticated)
    }

    @Test
    fun `syncFromServer hydrates real catalog, settings, tickets and preserves empty lists`() = runTest {
        val remote = FakeRemoteDataSource(
            userId = "user-123",
            payload = ServerSyncPayload(
                profile = ProfileDto(
                    id = "user-123",
                    email = "sam@amberly.app",
                    fullName = "Samira Patel",
                    accountStatus = "ACTIVE",
                    completedTasksCount = 3,
                    completedSurveysCount = 1,
                    streakDays = 4,
                ),
                wallet = WalletAccountDto(
                    userId = "user-123",
                    availablePoints = 450,
                    lifetimePoints = 700,
                    availableCashCents = 1250,
                ),
                ledger = listOf(
                    LedgerEntryDto(
                        id = "l1",
                        idempotencyKey = "k1",
                        userId = "user-123",
                        entryType = "TASK",
                        status = "COMPLETED",
                        title = "Verified App Review",
                        subtitle = "Partner",
                        pointsDelta = 250,
                        amountCents = 0,
                        createdAt = "2026-12-20T10:00:00Z",
                    ),
                ),
                submissions = emptyList(),
                redemptions = emptyList(),
                notifications = listOf(
                    NotificationDto(
                        id = "n1",
                        userId = "user-123",
                        category = "WALLET",
                        title = "Points credited",
                        description = "250 pts added",
                        isUnread = true,
                        createdAt = "2026-12-20T10:01:00Z",
                    ),
                ),
                tasks = listOf(
                    AdminTaskDto(
                        id = "srv_task_1",
                        title = "Product Pulse Survey",
                        subtitle = "3 min",
                        description = "Share feedback",
                        category = "SURVEYS",
                        grantType = "POINTS_ONLY",
                        rewardPoints = 200,
                        estimatedMinutes = 3,
                        status = "PUBLISHED",
                    ),
                ),
                surveys = listOf(
                    AdminSurveyDto(
                        id = "survey_1",
                        taskId = "srv_task_1",
                        title = "Product Pulse Survey",
                        rewardPoints = 200,
                        status = "PUBLISHED",
                    ),
                ),
                surveyQuestions = listOf(
                    AdminSurveyQuestionDto(
                        id = "q1",
                        surveyId = "survey_1",
                        position = 1,
                        prompt = "How satisfied are you?",
                        questionType = QuestionType.RATING_SCALE.name,
                    ),
                ),
                rewards = emptyList(),
                platformSettings = PlatformSettingsDto(
                    pointsPerUsd = 100,
                    minWithdrawalCents = 1000,
                    maxWithdrawalCents = 25000,
                    bankFeeThresholdCents = 3000,
                    bankUnderThresholdFeeCents = 75,
                    maintenanceMode = false,
                    realPaymentsEnabled = false,
                ),
                supportTickets = listOf(
                    SupportTicketDto(
                        id = "t1",
                        userId = "user-123",
                        subject = "Withdrawal ETA",
                        category = "PAYMENTS",
                        priority = "NORMAL",
                        status = "OPEN",
                    ),
                ),
            ),
        )
        val syncing = SyncingAmberlyRepository(localRepo, remote, db)
        val res = syncing.syncFromServer()
        assertTrue(res.isSuccess)

        val tasks = syncing.tasksFlow.first()
        assertEquals(1, tasks.size)
        assertEquals("srv_task_1", tasks.first().id)
        assertEquals(1, tasks.first().surveyQuestions.size)
        assertTrue(syncing.rewardsFlow.value.isEmpty())
        assertEquals(1000L, syncing.platformSettingsFlow.value.minWithdrawalCents)
        assertEquals(1, syncing.supportTicketsFlow.value.size)
    }

    @Test
    fun `submitSurveyResponse calls submit_survey_atomic, clears draft, and handles duplicates`() = runTest {
        val remote = FakeRemoteDataSource(
            userId = "user-123",
            payload = ServerSyncPayload(
                profile = ProfileDto(id = "user-123", email = "sam@amberly.app", fullName = "Sam"),
                wallet = WalletAccountDto(userId = "user-123"),
                ledger = emptyList(),
                submissions = emptyList(),
                redemptions = emptyList(),
                notifications = emptyList(),
                tasks = listOf(AdminTaskDto(id = "srv_task_1", title = "Survey Task", category = "SURVEYS", rewardPoints = 150, status = "PUBLISHED")),
                surveys = listOf(AdminSurveyDto(id = "survey_1", taskId = "srv_task_1", title = "Survey Task", rewardPoints = 150, status = "PUBLISHED")),
            ),
        )
        val syncing = SyncingAmberlyRepository(localRepo, remote, db)
        syncing.syncFromServer()
        syncing.saveSurveyDraft(
            taskId = "srv_task_1",
            stepIndex = 1,
            answers = SurveyDraftAnswers(
                singleAnswers = mapOf("q1" to "Yes"),
                multiAnswers = mapOf("q2" to setOf("A", "B")),
                ratingAnswers = mapOf("q3" to 5),
                textAnswers = mapOf("q4" to "Great experience"),
            ),
        )

        val firstRes = syncing.submitSurveyResponse(
            taskId = "srv_task_1",
            answers = SurveyDraftAnswers(
                singleAnswers = mapOf("q1" to "Yes"),
                multiAnswers = mapOf("q2" to setOf("A", "B")),
                ratingAnswers = mapOf("q3" to 5),
                textAnswers = mapOf("q4" to "Great experience"),
            ),
        )
        assertTrue(firstRes is LedgerOperationResult.Success)
        assertEquals(1, remote.surveySubmitCalls)
        assertTrue(syncing.surveyDraftsFlow.first().isEmpty())

        remote.nextSurveyStatus = "DUPLICATE_IGNORED"
        val dupRes = syncing.submitSurveyResponse("srv_task_1", SurveyDraftAnswers(textAnswers = mapOf("q4" to "Again")))
        assertTrue(dupRes is LedgerOperationResult.DuplicateIgnored)
    }

    @Test
    fun `submitWithdrawal rejects disabled payment method in cloud mode`() = runTest {
        val remote = FakeRemoteDataSource(userId = "user-123")
        val syncing = SyncingAmberlyRepository(localRepo, remote, db)
        val disabledMethod = AppCatalogDefaults.paymentMethods.first().copy(enabled = false)
        val res = syncing.submitWithdrawal(
            method = disabledMethod,
            rawAmountInput = "10.00",
            idempotencyKey = "wd_key_1",
        )
        assertTrue(res is LedgerOperationResult.ValidationFailed)
        assertEquals(0, remote.withdrawalCalls)
    }

    @Test
    fun `clearUserCache wipes user Room tables completely on sign out`() = runTest {
        val remote = FakeRemoteDataSource(
            userId = "user-123",
            payload = ServerSyncPayload(
                profile = ProfileDto(id = "user-123", email = "sam@amberly.app", fullName = "Sam"),
                wallet = WalletAccountDto(userId = "user-123", availablePoints = 500, availableCashCents = 2500),
                ledger = listOf(
                    LedgerEntryDto("l1", "k1", "user-123", "TASK", "COMPLETED", "T1", "S1", 500, 0, createdAt = "2026-12-20T00:00:00Z"),
                ),
                submissions = emptyList(),
                redemptions = emptyList(),
                notifications = listOf(
                    NotificationDto(
                        id = "n1",
                        userId = "user-123",
                        category = "ACCOUNT",
                        title = "Hi",
                        description = "Welcome",
                        isUnread = true,
                        createdAt = "2026-12-20T00:00:00Z",
                    ),
                ),
                supportTickets = listOf(SupportTicketDto("t1", "user-123", "Help", status = "OPEN")),
            ),
        )
        val syncing = SyncingAmberlyRepository(localRepo, remote, db)
        syncing.syncFromServer()
        syncing.saveSurveyDraft("srv_1", 0, SurveyDraftAnswers(textAnswers = mapOf("q1" to "draft")))

        syncing.clearUserCache()

        assertEquals(0, syncing.walletFlow.first().ledger.availablePoints)
        assertTrue(syncing.transactionsFlow.first().isEmpty())
        assertTrue(syncing.notificationsFlow.first().isEmpty())
        assertTrue(syncing.surveyDraftsFlow.first().isEmpty())
        assertTrue(syncing.supportTicketsFlow.value.isEmpty())
    }

    @Test
    fun `profile update, account deletion, and support reply validate inputs and invoke RPCs`() = runTest {
        val remote = FakeRemoteDataSource(userId = "user-123")
        val syncing = SyncingAmberlyRepository(localRepo, remote, db)

        assertTrue(syncing.updateProfileName("A").isFailure)
        assertEquals("Amina Noor", syncing.updateProfileName("  Amina Noor  ").getOrNull())
        assertEquals("Amina Noor", remote.lastProfileName)

        assertTrue(syncing.replySupportTicket("t1", "   ").isFailure)
        assertTrue(syncing.replySupportTicket("t1", "Following up").isSuccess)
        assertEquals("Following up", remote.lastTicketReply)

        val delRes = syncing.requestAccountDeletion("No longer needed")
        assertTrue(delRes.isSuccess)
        assertEquals("RESTRICTED", syncing.accountStatusFlow.value)
        assertEquals("No longer needed", remote.lastDeletionReason)
    }

    @Test
    fun `WithdrawScreen hides failure simulation in cloud mode and blocks review when restricted`() {
        composeRule.setContent {
            AmberlyTheme {
                WithdrawScreen(
                    state = RewardsUiState(
                        isCloudMode = true,
                        isAuthenticated = true,
                        accountStatus = "RESTRICTED",
                        ledger = WalletLedgerSnapshot(availableCashCents = 5000),
                        withdrawalAmountInput = "10.00",
                    ),
                    isCloudMode = true,
                    onBack = {},
                    onSelectMethod = {},
                    onAmountChange = {},
                    onSelectQuickAmountCents = {},
                    onReviewWithdrawal = {},
                    onConfirmWithdrawal = {},
                    onReconcilePending = {},
                    onRetry = {},
                    onResetState = {},
                )
            }
        }
        composeRule.onNodeWithTag("simulate_failure_button").assertDoesNotExist()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("review_withdrawal_button"))
        composeRule.onNodeWithTag("review_withdrawal_button").assertIsNotEnabled()
    }

    @Test
    fun `HelpSupportScreen shows live ticket thread for authenticated cloud user`() {
        val ticket = SupportTicketDto(
            id = "ticket-001",
            userId = "user-123",
            subject = "Bonus points missing",
            category = "TASKS",
            priority = "NORMAL",
            status = "OPEN",
        )
        composeRule.setContent {
            AmberlyTheme {
                HelpSupportScreen(
                    onBack = {},
                    onShowMessage = {},
                    isCloudAuthenticated = true,
                    isCloudMode = true,
                    myTickets = listOf(ticket),
                    onLoadTicketMessages = {
                        Result.success(
                            listOf(
                                SupportMessageDto("m1", "ticket-001", "staff-1", true, "We credited your bonus points."),
                            ),
                        )
                    },
                    onReplySupportTicket = { _, _ -> Result.success(Unit) },
                )
            }
        }
        composeRule.onNodeWithText("Bonus points missing").assertIsDisplayed()
        composeRule.onNodeWithText("View replies").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("We credited your bonus points.").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h900dp-xxhdpi")
    fun `AdminStaffModule gates super_admin toggle strictly to super admins`() {
        val nonSuperAdmin = AccessContext(
            userId = "staff-1",
            email = "admin@amberly.app",
            fullName = "Regular Admin",
            isStaff = true,
            roles = setOf(StaffRole.ADMIN),
            permissions = setOf(AdminPermission.STAFF_MANAGE),
        )
        val vm = AdminViewModel(FakeStaffAdminRepository())
        composeRule.setContent {
            AmberlyTheme {
                AdminDashboardScreen(
                    authState = AuthSessionState.Authenticated(nonSuperAdmin),
                    viewModel = vm,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("+ Content Manager").assertIsDisplayed()
        composeRule.onNodeWithText("+ Super Admin").assertDoesNotExist()
    }

    private class FakeRemoteDataSource(
        private val userId: String?,
        private val payload: ServerSyncPayload = ServerSyncPayload(
            profile = null,
            wallet = null,
            ledger = emptyList(),
            submissions = emptyList(),
            redemptions = emptyList(),
            notifications = emptyList(),
        ),
    ) : AmberlyRemoteDataSource {
        var surveySubmitCalls = 0
        var withdrawalCalls = 0
        var nextSurveyStatus = "SUBMITTED"
        var lastProfileName: String? = null
        var lastTicketReply: String? = null
        var lastDeletionReason: String? = null

        override fun currentUserId(): String? = userId
        override suspend fun fetchSyncPayload(userId: String, pageSize: Long, offset: Long): ServerSyncPayload = payload
        override suspend fun findLedgerEntryByIdempotencyKey(userId: String, idempotencyKey: String): LedgerEntryDto? = null
        override suspend fun findWithdrawalByIdempotencyKey(userId: String, idempotencyKey: String): WithdrawalRequestDto? = null
        override suspend fun findRedemptionByIdempotencyKey(userId: String, idempotencyKey: String): RewardRedemptionDto? = null
        override suspend fun callCompleteTaskAtomic(taskId: String, idempotencyKey: String): JsonObject = buildJsonObject { put("status", "SUCCESS") }
        override suspend fun callSubmitSurveyAtomic(surveyId: String, answers: JsonObject, idempotencyKey: String): JsonObject {
            surveySubmitCalls++
            return buildJsonObject { put("status", nextSurveyStatus) }
        }
        override suspend fun callRedeemRewardAtomic(rewardId: String, idempotencyKey: String): JsonObject = buildJsonObject { put("status", "SUCCESS") }
        override suspend fun callRequestWithdrawalAtomic(methodId: String, methodName: String, amountCents: Long, idempotencyKey: String): JsonObject {
            withdrawalCalls++
            return buildJsonObject { put("status", "SUCCESS") }
        }
        override suspend fun callCreateSupportTicketAtomic(subject: String, message: String, category: String, priority: String): JsonObject =
            buildJsonObject {
                put("status", "CREATED")
                put("ticket_id", "t_new")
                put("message_id", "m_new")
            }
        override suspend fun callReplySupportTicketUser(ticketId: String, body: String): JsonObject {
            lastTicketReply = body
            return buildJsonObject { put("status", "SENT") }
        }
        override suspend fun callUpdateMyProfile(fullName: String): JsonObject {
            lastProfileName = fullName
            return buildJsonObject {
                put("status", "UPDATED")
                put("full_name", fullName)
            }
        }
        override suspend fun callRequestAccountDeletion(reason: String): JsonObject {
            lastDeletionReason = reason
            return buildJsonObject {
                put("status", "REQUESTED")
                put("ticket_id", "del_ticket_1")
            }
        }
        override suspend fun markNotificationRead(id: String) {}
        override suspend fun markAllNotificationsRead(userId: String) {}
    }

    private class FakeStaffAdminRepository : AdminRepository {
        override val isConnected: Boolean = true
        override suspend fun getOverviewMetrics() = Result.success(AdminOverviewMetricsDto())
        override suspend fun getAnalyticsSeries(days: Int) = Result.success(AdminAnalyticsSeriesDto(days = days))
        override suspend fun listUsers() = Result.success(
            listOf(ProfileDto(id = "u2", email = "member@amberly.app", fullName = "Member Two")),
        )
        override suspend fun updateUserStatus(userId: String, status: String, reason: String) = Result.success(Unit)
        override suspend fun listTasks() = Result.success(emptyList<AdminTaskDto>())
        override suspend fun upsertTask(task: AdminTaskDto) = Result.success(Unit)
        override suspend fun updateTaskStatus(taskId: String, status: String) = Result.success(Unit)
        override suspend fun listTaskSubmissions() = Result.success(emptyList<TaskSubmissionDto>())
        override suspend fun reviewTaskSubmission(submissionId: String, approve: Boolean, note: String) = Result.success(Unit)
        override suspend fun listSurveys() = Result.success(emptyList<AdminSurveyDto>())
        override suspend fun upsertSurvey(survey: AdminSurveyDto) = Result.success(Unit)
        override suspend fun listSurveyQuestions(surveyId: String) = Result.success(emptyList<AdminSurveyQuestionDto>())
        override suspend fun addSurveyQuestion(question: AdminSurveyQuestionDto) = Result.success(Unit)
        override suspend fun listSurveyResponses() = Result.success(emptyList<SurveyResponseDto>())
        override suspend fun reviewSurveyResponse(responseId: String, approve: Boolean, note: String) = Result.success(Unit)
        override suspend fun listRewards() = Result.success(emptyList<AdminRewardDto>())
        override suspend fun upsertReward(reward: AdminRewardDto) = Result.success(Unit)
        override suspend fun listRedemptions() = Result.success(emptyList<RewardRedemptionDto>())
        override suspend fun listWallets() = Result.success(emptyList<WalletAccountDto>())
        override suspend fun listWithdrawals() = Result.success(emptyList<WithdrawalRequestDto>())
        override suspend fun listLedgerEntries(userId: String?) = Result.success(emptyList<LedgerEntryDto>())
        override suspend fun reviewWithdrawal(requestId: String, approve: Boolean, note: String) = Result.success(Unit)
        override suspend fun adjustWalletLedger(userId: String, pointsDelta: Long, cashDeltaCents: Long, reason: String) = Result.success(Unit)
        override suspend fun listCampaigns() = Result.success(emptyList<NotificationCampaignDto>())
        override suspend fun createAndSendCampaign(campaign: NotificationCampaignDto, sendNow: Boolean) = Result.success(0)
        override suspend fun listSupportTickets() = Result.success(emptyList<SupportTicketDto>())
        override suspend fun listTicketMessages(ticketId: String) = Result.success(emptyList<SupportMessageDto>())
        override suspend fun replyToTicket(ticketId: String, body: String) = Result.success(Unit)
        override suspend fun updateTicketStatus(ticketId: String, status: String) = Result.success(Unit)
        override suspend fun listFraudReports() = Result.success(emptyList<FraudReportDto>())
        override suspend fun updateFraudReport(reportId: String, status: String, note: String) = Result.success(Unit)
        override suspend fun listStaffRoles() = Result.success(emptyList<UserRoleDto>())
        override suspend fun assignStaffRole(userId: String, roleCode: String, grant: Boolean) = Result.success(Unit)
        override suspend fun getPlatformSettings() = Result.success(PlatformSettingsDto())
        override suspend fun updatePlatformSettings(settings: PlatformSettingsDto) = Result.success(Unit)
        override suspend fun listAuditLogs() = Result.success(emptyList<AuditLogDto>())
        override suspend fun uploadPublicAsset(path: String, bytes: ByteArray) = Result.success("https://example.com/a.png")
        override fun observeWithdrawalChanges() = emptyFlow<Unit>()
    }
}
