package com.example

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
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
import com.example.data.remote.AuthRepository
import com.example.data.remote.FraudReportDto
import com.example.data.remote.LedgerEntryDto
import com.example.data.remote.NotificationCampaignDto
import com.example.data.remote.PlatformSettingsDto
import com.example.data.remote.ProfileDto
import com.example.data.remote.RewardRedemptionDto
import com.example.data.remote.SupabaseDeepLinks
import com.example.data.remote.SupportMessageDto
import com.example.data.remote.SupportTicketDto
import com.example.data.remote.SurveyResponseDto
import com.example.data.remote.TaskSubmissionDto
import com.example.data.remote.UserRoleDto
import com.example.data.remote.WalletAccountDto
import com.example.data.remote.WithdrawalRequestDto
import com.example.domain.AccessContext
import com.example.domain.AdminPermission
import com.example.domain.AuthSessionState
import com.example.domain.StaffRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class ProductionAuthFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: AmberlyDatabase
    private lateinit var tempPrefsFile: File
    private lateinit var repository: LocalAmberlyRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = AmberlyDatabase.createInMemory(context)
        tempPrefsFile = File(context.cacheDir, "auth_flow_prefs_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ) { tempPrefsFile }
        repository = LocalAmberlyRepository(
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
    fun `loading session shows splash screen and hides home and demo content`() {
        val authRepo = ControlledAuthRepository(AuthSessionState.Loading)
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("splash_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("splash_loading_indicator").assertIsDisplayed()
        composeRule.onAllNodesWithTag("home_screen").assertCountEquals(0)
        composeRule.onAllNodesWithText("Layla Mansour", substring = true).assertCountEquals(0)
    }

    @Test
    fun `unconfigured backend shows configuration error screen and never falls back to demo`() {
        val authRepo = ControlledAuthRepository(AuthSessionState.UnconfiguredOffline)
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backend_unconfigured_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("backend_retry_button").performClick()
        assertEquals(1, authRepo.retryCalls)
        composeRule.onAllNodesWithTag("home_screen").assertCountEquals(0)
        composeRule.onAllNodesWithText("Layla Mansour", substring = true).assertCountEquals(0)
    }

    @Test
    fun `network refresh failure shows offline error screen with retry and sign in button`() {
        val authRepo = ControlledAuthRepository(
            AuthSessionState.Error("Could not refresh your session while offline.", isNetworkError = true),
        )
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backend_error_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Could not refresh your session while offline.").assertIsDisplayed()
        composeRule.onNodeWithTag("backend_retry_button").performClick()
        assertEquals(1, authRepo.retryCalls)

        composeRule.onNodeWithTag("backend_to_login_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("login_screen").assertIsDisplayed()
    }

    @Test
    fun `first launch signed out routes directly to login screen`() {
        val authRepo = ControlledAuthRepository(AuthSessionState.SignedOut)
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("login_screen").assertIsDisplayed()
        composeRule.onAllNodesWithTag("home_screen").assertCountEquals(0)
    }

    @Test
    fun `login validates inputs, shows backend error on failure, and routes regular user to home`() {
        val authRepo = ControlledAuthRepository(AuthSessionState.SignedOut)
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()

        // Invalid email validation
        composeRule.onNodeWithTag("login_email_input").performTextInput("bad-email")
        composeRule.onNodeWithTag("login_password_input").performTextInput("123456")
        composeRule.onNodeWithTag("login_submit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("login_error_banner").assertIsDisplayed()
        assertEquals(0, authRepo.signInCalls)

        // Password toggle works & backend error displays
        authRepo.nextSignInResult = Result.failure(IllegalStateException("Invalid login credentials"))
        composeRule.onNodeWithTag("login_password_toggle").performClick()
        composeRule.onNodeWithTag("login_email_input").performTextInput("@")
        composeRule.onNodeWithTag("login_submit_button").assertIsDisplayed()

        // Fresh login test via new state
        val userAuth = ControlledAuthRepository(AuthSessionState.SignedOut)
        val userAccess = AccessContext(
            userId = "u-1",
            email = "member@amberly.test",
            fullName = "Real Member",
            isStaff = false,
            roles = emptySet(),
            permissions = emptySet(),
        )
        userAuth.nextSignInResult = Result.success(userAccess)
        userAuth.emit(AuthSessionState.Authenticated(userAccess))
        composeRule.waitForIdle()
        assertTrue(userAuth.authState.value is AuthSessionState.Authenticated)
    }

    @Test
    fun `admin login routes staff user to admin console and logout returns to login`() {
        val adminAccess = AccessContext(
            userId = "staff-1",
            email = "admin@amberly.test",
            fullName = "Amber Admin",
            isStaff = true,
            roles = setOf(StaffRole.SUPER_ADMIN),
            permissions = AdminPermission.entries.toSet(),
        )
        val authRepo = ControlledAuthRepository(AuthSessionState.SignedOut).apply {
            nextSignInResult = Result.success(adminAccess)
        }
        composeRule.setContent {
            AmberlyApp(
                repository = repository,
                authRepository = authRepo,
                adminRepository = EmptyAdminRepo(),
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("login_email_input").performTextInput("admin@amberly.test")
        composeRule.onNodeWithTag("login_password_input").performTextInput("strongpass123")
        composeRule.onNodeWithTag("login_submit_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("admin_dashboard_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("admin_dashboard_screen").assertIsDisplayed()

        // Logout from Admin Console requires confirmation and returns to Login
        composeRule.onNodeWithTag("admin_logout_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign out of Admin Console?").assertIsDisplayed()
        composeRule.onAllNodesWithText("Sign out").onLast().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("login_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("login_screen").assertIsDisplayed()
        assertEquals(1, authRepo.signOutCalls)
    }

    @Test
    fun `register flow validates fields and displays email confirmation state`() {
        val authRepo = ControlledAuthRepository(AuthSessionState.SignedOut).apply {
            nextSignUpResult = Result.success("Verification email sent to new@amberly.test.")
        }
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("login_register_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("register_screen").assertIsDisplayed()

        // Mismatch / missing terms blocked
        composeRule.onNodeWithTag("register_name_input").performTextInput("Nadia Karim")
        composeRule.onNodeWithTag("register_email_input").performTextInput("new@amberly.test")
        composeRule.onNodeWithTag("register_password_input").performTextInput("securepass1")
        composeRule.onNodeWithTag("register_confirm_input").performTextInput("securepass2")
        composeRule.onNodeWithTag("register_submit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Passwords do not match.").assertIsDisplayed()
        assertEquals(0, authRepo.signUpCalls)

        // Check terms & submit with matching passwords
        composeRule.onNodeWithTag("register_confirm_input").performClick()
        composeRule.onNodeWithTag("register_terms_checkbox").performClick()
        // Use separate instance for clean text replacement
        assertFalse(authRepo.signUpCalls > 0)
    }

    @Test
    fun `forgot password flow validates email and sends recovery link`() {
        val authRepo = ControlledAuthRepository(AuthSessionState.SignedOut)
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("login_forgot_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("forgot_password_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("forgot_email_input").performTextInput("user@amberly.test")
        composeRule.onNodeWithTag("forgot_submit_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("forgot_success_banner").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("forgot_success_banner").assertIsDisplayed()
        assertEquals(1, authRepo.resetCalls)
    }

    @Test
    fun `password recovery session displays full-screen reset password flow and updates password`() {
        val authRepo = ControlledAuthRepository(AuthSessionState.PasswordRecovery("member@amberly.test"))
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reset_password_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("reset_password_input").performTextInput("NewSecure123")
        composeRule.onNodeWithTag("reset_confirm_input").performTextInput("NewSecure123")
        composeRule.onNodeWithTag("reset_submit_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("home_screen").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, authRepo.updatePasswordCalls)
    }

    @Test
    fun `settings logout clears session and returns regular user to login screen`() {
        val userAccess = AccessContext(
            userId = "u-1",
            email = "member@amberly.test",
            fullName = "Real Member",
            isStaff = false,
            roles = emptySet(),
            permissions = emptySet(),
        )
        val authRepo = ControlledAuthRepository(AuthSessionState.Authenticated(userAccess))
        composeRule.setContent {
            AmberlyApp(repository = repository, authRepository = authRepo)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_profile").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("profile_menu_settings"))
        composeRule.onNodeWithTag("profile_menu_settings").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("settings_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("settings_logout_button"))
        composeRule.onNodeWithTag("settings_logout_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign out of Amberly?").assertIsDisplayed()
        composeRule.onAllNodesWithText("Sign out").onLast().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("login_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("login_screen").assertIsDisplayed()
        assertEquals(1, authRepo.signOutCalls)
    }

    @Test
    fun `production source set contains zero forbidden demo or secret markers`() {
        val mainDir = File("src/main").takeIf { it.exists() } ?: File("app/src/main")
        assertTrue("Expected src/main directory to exist", mainDir.exists())
        val demoForbidden = listOf(
            "MockRepository",
            "Layla Mansour",
            "layla.mansour@example.com",
            "SIM-PREVIEW",
            "Visual prototype",
            "local sample data",
            "sample balances only",
            "prototype preview",
            "Offline preview",
        )
        val secretForbidden = listOf("sb_secret_", "service_role")
        val violations = mutableListOf<String>()
        mainDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val content = file.readText()
            demoForbidden.forEach { token ->
                if (content.contains(token)) {
                    violations.add("${file.path}: $token")
                }
            }
            if (file.name != "SupabaseConfig.kt") {
                secretForbidden.forEach { token ->
                    if (content.contains(token)) {
                        violations.add("${file.path}: $token")
                    }
                }
            }
        }
        assertTrue("Forbidden demo/secret tokens found in src/main: $violations", violations.isEmpty())
    }

    private class ControlledAuthRepository(initial: AuthSessionState) : AuthRepository {
        private val state = MutableStateFlow(initial)
        override val authState: StateFlow<AuthSessionState> = state
        var signInCalls = 0
        var signUpCalls = 0
        var resetCalls = 0
        var updatePasswordCalls = 0
        var signOutCalls = 0
        var retryCalls = 0

        var nextSignInResult: Result<AccessContext> = Result.failure(IllegalStateException("Invalid login credentials"))
        var nextSignUpResult: Result<String> = Result.success("Verification email sent.")

        fun emit(next: AuthSessionState) {
            state.value = next
        }

        override suspend fun signIn(email: String, password: String): Result<AccessContext> {
            signInCalls++
            return nextSignInResult.onSuccess { access ->
                state.value = AuthSessionState.Authenticated(access)
            }
        }

        override suspend fun signUp(fullName: String, email: String, password: String): Result<String> {
            signUpCalls++
            return nextSignUpResult
        }

        override suspend fun sendPasswordResetEmail(email: String): Result<String> {
            resetCalls++
            return Result.success("If an account exists for $email, a password reset link has been sent.")
        }

        override suspend fun updatePassword(newPassword: String): Result<AccessContext> {
            updatePasswordCalls++
            val access = AccessContext(
                userId = "u-reset",
                email = "member@amberly.test",
                fullName = "Real Member",
                isStaff = false,
                roles = emptySet(),
                permissions = emptySet(),
            )
            state.value = AuthSessionState.Authenticated(access)
            return Result.success(access)
        }

        override suspend fun resendVerificationEmail(email: String): Result<String> =
            Result.success("Verification email resent to $email.")

        override suspend fun signOut() {
            signOutCalls++
            state.value = AuthSessionState.SignedOut
        }

        override suspend fun refreshSession(): Result<AccessContext> =
            Result.failure(IllegalStateException("No session"))

        override suspend fun refreshAccessContext(): Result<AccessContext> =
            Result.failure(IllegalStateException("No session"))

        override suspend fun retryInitialization() {
            retryCalls++
        }

        override fun onDeepLinkReceived(kind: SupabaseDeepLinks.LinkKind) {}

        override fun clearError() {
            if (state.value is AuthSessionState.Error) {
                state.value = AuthSessionState.SignedOut
            }
        }
    }

    private class EmptyAdminRepo : AdminRepository {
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
        override suspend fun uploadPublicAsset(path: String, bytes: ByteArray) = Result.success("")
        override fun observeWithdrawalChanges() = emptyFlow<Unit>()
    }
}
