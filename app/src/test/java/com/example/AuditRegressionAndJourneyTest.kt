package com.example

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppCurrency
import com.example.data.MockRepository
import com.example.data.QuestionType
import com.example.data.RewardTask
import com.example.domain.RewardGrantType
import com.example.data.SurveyQuestion
import com.example.data.TaskCategory
import com.example.data.TaskDifficulty
import com.example.data.local.AmberlyDatabase
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import com.example.data.remote.AdminAnalyticsSeriesDto
import com.example.data.remote.AdminOverviewMetricsDto
import com.example.data.remote.AdminRepository
import com.example.data.remote.AdminRewardDto
import com.example.data.remote.AdminSurveyDto
import com.example.data.remote.AdminSurveyQuestionDto
import com.example.data.remote.AdminTaskDto
import com.example.data.remote.AuditLogDto
import com.example.data.remote.FraudReportDto
import com.example.data.remote.LedgerEntryDto
import com.example.data.remote.NotificationCampaignDto
import com.example.data.remote.PlatformSettingsDto
import com.example.data.remote.ProfileDto
import com.example.data.remote.RewardRedemptionDto
import com.example.data.remote.SupportMessageDto
import com.example.data.remote.SupportTicketDto
import com.example.data.remote.SurveyResponseDto
import com.example.data.remote.SyncingAmberlyRepository
import com.example.data.remote.TaskSubmissionDto
import com.example.data.remote.UserRoleDto
import com.example.data.remote.WalletAccountDto
import com.example.data.remote.WithdrawalRequestDto
import com.example.domain.AccessContext
import com.example.domain.AdminModule
import com.example.domain.AdminPermission
import com.example.domain.AuthSessionState
import com.example.domain.LedgerOperationResult
import com.example.domain.StaffRole
import com.example.domain.TaskAvailability
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.screens.HelpSupportScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SurveyScreen
import com.example.ui.state.RewardsUiState
import com.example.ui.state.RewardsViewModel
import com.example.ui.theme.AmberlyTheme
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class AuditRegressionAndJourneyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: AmberlyDatabase
    private lateinit var tempPrefsFile: File
    private lateinit var localRepo: LocalAmberlyRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = AmberlyDatabase.createInMemory(context)
        tempPrefsFile = File(context.cacheDir, "audit_prefs_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ) { tempPrefsFile }
        localRepo = LocalAmberlyRepository(
            database = database,
            settingsStore = DataStoreSettingsRepository(dataStore),
        )
    }

    @After
    fun tearDown() {
        database.close()
        tempPrefsFile.delete()
    }

    @Test
    fun `syncing repository unconfigured mode executes local task completion cleanly`() = runBlocking {
        localRepo.ensureSeeded()
        val repo = SyncingAmberlyRepository(local = localRepo, client = null, database = database)
        val result = repo.completeTask("t_coffee_survey")
        assertTrue("Expected Success in offline unconfigured mode, got $result", result is LedgerOperationResult.Success)
    }

    @Test
    fun `syncing repository fails closed when supabase configured without session`() = runBlocking {
        localRepo.ensureSeeded()
        val client = createSupabaseClient(
            supabaseUrl = "https://example.supabase.co",
            supabaseKey = "sb_publishable_1234567890abcdef123456",
        ) {
            httpEngine = OkHttp.create()
            install(Auth) {
                flowType = FlowType.PKCE
                autoLoadFromStorage = false
                alwaysAutoRefresh = false
                sessionManager = MemorySessionManager()
                codeVerifierCache = MemoryCodeVerifierCache()
            }
            install(Postgrest)
        }
        try {
            val repo = SyncingAmberlyRepository(local = localRepo, client = client, database = database)
            val beforeWallet = localRepo.walletFlow.first()

            val taskResult = repo.completeTask("t_coffee_survey")
            assertTrue("completeTask must fail closed, got $taskResult", taskResult is LedgerOperationResult.ValidationFailed)

            val rewardResult = repo.redeemReward("r_amazon_5", UUID.randomUUID().toString())
            assertTrue("redeemReward must fail closed, got $rewardResult", rewardResult is LedgerOperationResult.ValidationFailed)

            val withdrawResult = repo.submitWithdrawal(
                method = MockRepository.paymentMethods.first(),
                rawAmountInput = "15.00",
                idempotencyKey = UUID.randomUUID().toString(),
                simulateFailure = false,
            )
            assertTrue("submitWithdrawal must fail closed, got $withdrawResult", withdrawResult is LedgerOperationResult.ValidationFailed)

            val afterWallet = localRepo.walletFlow.first()
            assertEquals("Local points must remain unchanged on fail-closed", beforeWallet.ledger.availablePoints, afterWallet.ledger.availablePoints)
            assertEquals("Local cash must remain unchanged on fail-closed", beforeWallet.ledger.availableCashCents, afterWallet.ledger.availableCashCents)
        } finally {
            client.close()
        }
    }

    @Test
    fun `rewards view model binds authenticated user and restores fallback on clear`() {
        runBlocking { localRepo.ensureSeeded() }
        val vm = RewardsViewModel(localRepo)
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            AmberlyTheme {
                Text(if (state.isInitialized) "READY:${state.user.name}:${state.user.initials}:${state.user.email}" else "INIT")
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("READY:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(MockRepository.initialUser.email, substring = true).assertIsDisplayed()

        val access = AccessContext(
            userId = "u-123",
            email = "alex.rivera@example.com",
            fullName = "Alex Rivera",
            isStaff = true,
            roles = setOf(StaffRole.SUPPORT_MANAGER),
            permissions = setOf(AdminPermission.SUPPORT_VIEW),
        )
        vm.bindAuthenticatedUser(access)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("READY:Alex Rivera:AR:alex.rivera@example.com").fetchSemanticsNodes().isNotEmpty()
        }

        vm.bindAuthenticatedUser(null)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(MockRepository.initialUser.email, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `rewards view model completeTaskAndAwait returns success then duplicate ignored`() {
        runBlocking { localRepo.ensureSeeded() }
        val vm = RewardsViewModel(localRepo)
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            AmberlyTheme {
                Text(if (state.isInitialized) "READY" else "INIT")
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("READY").fetchSemanticsNodes().isNotEmpty()
        }

        val first = runBlocking { vm.completeTaskAndAwait("t_coffee_survey") }
        assertTrue("Expected Success on first completion, got $first", first is LedgerOperationResult.Success)

        val second = runBlocking { vm.completeTaskAndAwait("t_coffee_survey") }
        assertTrue("Expected DuplicateIgnored on second completion, got $second", second is LedgerOperationResult.DuplicateIgnored)
    }

    @Test
    fun `admin view model enforces permissions, validation errors, clears stale threads, and resets on revocation`() = runBlocking {
        val fakeRepo = EmptyOrStatefulAdminRepository()
        val vm = AdminViewModel(fakeRepo)

        val supportOnly = AccessContext(
            userId = "st-1",
            email = "support@example.com",
            fullName = "Support Agent",
            isStaff = true,
            roles = setOf(StaffRole.SUPPORT_MANAGER),
            permissions = setOf(AdminPermission.SUPPORT_VIEW, AdminPermission.SURVEYS_VIEW),
        )
        vm.bindAccessContext(supportOnly)

        vm.selectModule(AdminModule.WALLET)
        assertTrue(vm.state.value.errorMessage?.contains("permission", ignoreCase = true) == true)

        vm.setValidationError("Custom validation failure")
        assertEquals("Custom validation failure", vm.state.value.errorMessage)
        vm.clearMessages()
        assertNull(vm.state.value.errorMessage)

        vm.openSurveyQuestions("sv-1")
        withTimeout(5_000) { vm.state.first { it.selectedSurveyQuestions.isNotEmpty() } }
        assertEquals("sv-1", vm.state.value.selectedSurveyId)

        vm.openSurveyQuestions("sv-empty")
        withTimeout(5_000) { vm.state.first { it.selectedSurveyId == "sv-empty" && !it.isLoading } }
        assertTrue("Stale survey questions must be cleared on switch", vm.state.value.selectedSurveyQuestions.isEmpty())

        vm.openTicket("tk-1")
        withTimeout(5_000) { vm.state.first { it.selectedTicketMessages.isNotEmpty() } }
        vm.openTicket("tk-empty")
        withTimeout(5_000) { vm.state.first { it.selectedTicketId == "tk-empty" && !it.isLoading } }
        assertTrue("Stale ticket messages must be cleared on switch", vm.state.value.selectedTicketMessages.isEmpty())

        vm.bindAccessContext(null)
        assertTrue(vm.state.value.selectedTicketMessages.isEmpty())
        assertNull(vm.state.value.selectedSurveyId)
    }

    @Test
    fun `help support screen validates blank input, preserves inputs on failure, and clears on success`() {
        var shouldSucceed = false
        composeRule.setContent {
            AmberlyTheme {
                HelpSupportScreen(
                    onBack = {},
                    onShowMessage = {},
                    isCloudAuthenticated = true,
                    onSubmitSupportTicket = { _, _ ->
                        if (shouldSucceed) Result.success("Ticket #AMB-99 created")
                        else Result.failure(IllegalStateException("Network unavailable"))
                    },
                )
            }
        }

        // Scroll the vertical LazyColumn (first scrollable) to the support form
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("support_send_button"))
        composeRule.onNodeWithTag("support_send_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("support_error_banner").assertIsDisplayed()

        // Fill inputs and fail -> keep inputs and show error, NO success banner
        composeRule.onNodeWithTag("support_subject_input").performTextInput("Missing points")
        composeRule.onNodeWithTag("support_message_input").performTextInput("Completed task yesterday")
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("support_send_button"))
        composeRule.onNodeWithTag("support_send_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("support_error_banner").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Network unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Missing points").assertIsDisplayed()
        composeRule.onAllNodesWithTag("support_success_banner").assertCountEquals(0)

        // Retry with success -> re-scroll in case error banner shifted button, then verify success banner
        shouldSucceed = true
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("support_send_button"))
        composeRule.onNodeWithTag("support_send_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("support_success_banner").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Ticket #AMB-99 created").assertIsDisplayed()
    }

    @Test
    fun `survey screen stays on survey when submit fails and completes on success`() {
        val sampleSurvey = RewardTask(
            id = "sv_test",
            title = "Quick Pulse Survey",
            subtitle = "1 question",
            description = "Test survey",
            category = TaskCategory.SURVEYS,
            grantType = RewardGrantType.POINTS_ONLY,
            rewardPoints = 100,
            rewardCashCents = 0L,
            estimatedMinutes = 1,
            difficulty = TaskDifficulty.EASY,
            availability = TaskAvailability.AVAILABLE,
            partnerName = "Amberly",
            imageRes = R.drawable.img_task_survey,
            requirements = emptyList(),
            instructions = emptyList(),
            eligibility = "All",
            surveyQuestions = listOf(
                SurveyQuestion(
                    id = "q1",
                    prompt = "How often do you use rewards apps?",
                    type = QuestionType.SINGLE_CHOICE,
                    options = listOf("Daily", "Weekly"),
                    required = true,
                ),
            ),
        )
        var shouldSucceed = false
        composeRule.setContent {
            AmberlyTheme {
                SurveyScreen(
                    task = sampleSurvey,
                    currency = AppCurrency.USD,
                    savedDraft = null,
                    isCloudMode = true,
                    onSaveDraft = { _, _, _ -> },
                    onClearDraft = {},
                    onBack = {},
                    onCompleteSurvey = {
                        if (shouldSucceed) {
                            LedgerOperationResult.Success(MockRepository.initialLedger)
                        } else {
                            LedgerOperationResult.ValidationFailed("Sign in to your Amberly account to complete tasks.")
                        }
                    },
                    onGoToWallet = {},
                )
            }
        }

        composeRule.onNodeWithText("Daily").performClick()
        composeRule.onNodeWithTag("survey_next_button").performClick()
        composeRule.waitForIdle()

        // Failure keeps user on survey_screen with error text
        composeRule.onNodeWithTag("survey_screen").assertIsDisplayed()
        composeRule.onAllNodesWithTag("survey_complete_screen").assertCountEquals(0)
        composeRule.onNodeWithText("Sign in to your Amberly account to complete tasks.").assertIsDisplayed()

        // Success transitions to survey_complete_screen
        shouldSucceed = true
        composeRule.onNodeWithTag("survey_next_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("survey_complete_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("survey_complete_screen").assertIsDisplayed()
    }

    @Test
    fun `settings screen authenticated sign out invokes real callback`() {
        var signedOut = false
        val access = AccessContext(
            userId = "u1",
            email = "member@example.com",
            fullName = "Member",
            isStaff = false,
            roles = emptySet(),
            permissions = emptySet(),
        )
        composeRule.setContent {
            AmberlyTheme {
                SettingsScreen(
                    state = RewardsUiState(),
                    onBack = {},
                    onUpdateCurrency = {},
                    onUpdateLanguage = {},
                    onUpdateSettings = { transform -> transform(RewardsUiState().settings) },
                    onShowMessage = {},
                    authState = AuthSessionState.Authenticated(access),
                    onOpenAuth = {},
                    onSignOut = { signedOut = true },
                )
            }
        }

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("settings_logout_button"))
        composeRule.onNodeWithTag("settings_logout_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign out of Amberly?").assertIsDisplayed()
        composeRule.onAllNodesWithText("Sign out").onLast().performClick()
        composeRule.waitForIdle()
        assertTrue("Expected real onSignOut callback to be invoked", signedOut)
    }

    @Test
    fun `admin dashboard dismisses error banner and renders empty states`() {
        val adminAccess = AccessContext(
            userId = "s1",
            email = "admin@example.com",
            fullName = "Admin",
            isStaff = true,
            roles = setOf(StaffRole.SUPER_ADMIN),
            permissions = AdminPermission.entries.toSet(),
        )
        val vm = AdminViewModel(EmptyOrStatefulAdminRepository())
        composeRule.setContent {
            AmberlyTheme {
                AdminDashboardScreen(
                    authState = AuthSessionState.Authenticated(adminAccess),
                    viewModel = vm,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        vm.setValidationError("Sample admin error")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("admin_error_banner").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("admin_error_dismiss_button").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("admin_error_banner").assertCountEquals(0)

        composeRule.onNodeWithTag("admin_chip_users").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No users loaded", substring = true).assertIsDisplayed()
    }

    private class EmptyOrStatefulAdminRepository : AdminRepository {
        override val isConnected: Boolean = true
        override suspend fun getOverviewMetrics() = Result.success(AdminOverviewMetricsDto())
        override suspend fun getAnalyticsSeries(days: Int) = Result.success(AdminAnalyticsSeriesDto(days = days))
        override suspend fun listUsers() = Result.success(emptyList<ProfileDto>())
        override suspend fun updateUserStatus(userId: String, status: String, reason: String) = Result.success(Unit)
        override suspend fun listTasks() = Result.success(emptyList<AdminTaskDto>())
        override suspend fun upsertTask(task: AdminTaskDto) = Result.success(Unit)
        override suspend fun updateTaskStatus(taskId: String, status: String) = Result.success(Unit)
        override suspend fun listTaskSubmissions() = Result.success(emptyList<TaskSubmissionDto>())
        override suspend fun reviewTaskSubmission(submissionId: String, approve: Boolean, note: String) = Result.success(Unit)
        override suspend fun listSurveys() = Result.success(emptyList<AdminSurveyDto>())
        override suspend fun upsertSurvey(survey: AdminSurveyDto) = Result.success(Unit)
        override suspend fun listSurveyQuestions(surveyId: String) = Result.success(
            if (surveyId == "sv-1") listOf(AdminSurveyQuestionDto(id = "q-1", surveyId = "sv-1", prompt = "Q1"))
            else emptyList(),
        )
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
        override suspend fun listTicketMessages(ticketId: String) = Result.success(
            if (ticketId == "tk-1") listOf(SupportMessageDto(id = "m-1", ticketId = "tk-1", senderId = "u-1", body = "Hello"))
            else emptyList(),
        )
        override suspend fun replyToTicket(ticketId: String, body: String) = Result.success(Unit)
        override suspend fun updateTicketStatus(ticketId: String, status: String) = Result.success(Unit)
        override suspend fun listFraudReports() = Result.success(emptyList<FraudReportDto>())
        override suspend fun updateFraudReport(reportId: String, status: String, note: String) = Result.success(Unit)
        override suspend fun listStaffRoles() = Result.success(emptyList<UserRoleDto>())
        override suspend fun assignStaffRole(userId: String, roleCode: String, grant: Boolean) = Result.success(Unit)
        override suspend fun getPlatformSettings() = Result.success(PlatformSettingsDto())
        override suspend fun updatePlatformSettings(settings: PlatformSettingsDto) = Result.success(Unit)
        override suspend fun listAuditLogs() = Result.success(emptyList<AuditLogDto>())
        override suspend fun uploadPublicAsset(path: String, bytes: ByteArray) = Result.success("")
        override fun observeWithdrawalChanges(): Flow<Unit> = emptyFlow()
    }
}
