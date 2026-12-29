package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import com.example.data.remote.TaskSubmissionDto
import com.example.data.remote.UserRoleDto
import com.example.data.remote.WalletAccountDto
import com.example.data.remote.WithdrawalRequestDto
import com.example.domain.AccessContext
import com.example.domain.AdminPermission
import com.example.domain.AuthSessionState
import com.example.domain.StaffRole
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.theme.AmberlyTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h900dp-xxhdpi")
class AdminDashboardUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `regular user sees access denied screen when navigating to admin dashboard`() {
        val regularAccess = AccessContext(
            userId = "u1",
            email = "user@example.com",
            fullName = "Regular User",
            isStaff = false,
            roles = emptySet(),
            permissions = emptySet(),
        )
        val vm = AdminViewModel(FakeAdminRepository())
        composeRule.setContent {
            AmberlyTheme {
                AdminDashboardScreen(
                    authState = AuthSessionState.Authenticated(regularAccess),
                    viewModel = vm,
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("admin_access_denied").assertIsDisplayed()
        composeRule.onNodeWithText("Administrator Access Required").assertIsDisplayed()
    }

    @Test
    fun `super admin sees live overview KPIs and can switch to wallet module`() {
        val adminAccess = AccessContext(
            userId = "s1",
            email = "admin@example.com",
            fullName = "Super Admin",
            isStaff = true,
            roles = setOf(StaffRole.SUPER_ADMIN),
            permissions = AdminPermission.entries.toSet(),
        )
        val vm = AdminViewModel(FakeAdminRepository())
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
        composeRule.onNodeWithTag("admin_dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithText("42").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_nav_wallet").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("AMB-000101 · PayPal").assertIsDisplayed()
    }

    private class FakeAdminRepository : AdminRepository {
        override val isConnected: Boolean = true
        override suspend fun getOverviewMetrics() = Result.success(
            AdminOverviewMetricsDto(totalUsers = 42, activeUsers = 39, publishedTasks = 8, pendingWithdrawals = 1, pendingWithdrawalCents = 1500),
        )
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
        override suspend fun listWithdrawals() = Result.success(
            listOf(
                WithdrawalRequestDto(
                    id = "wd-1",
                    referenceCode = "AMB-000101",
                    userId = "u1",
                    methodId = "pm_paypal",
                    methodName = "PayPal",
                    amountCents = 1500,
                    feeCents = 0,
                    totalDebitCents = 1500,
                    status = "PENDING",
                ),
            ),
        )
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
        override fun observeWithdrawalChanges(): Flow<Unit> = emptyFlow()
    }
}
