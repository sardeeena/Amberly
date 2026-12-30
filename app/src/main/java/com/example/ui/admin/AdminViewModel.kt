package com.example.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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
import com.example.data.remote.PaymentMethodDto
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
import com.example.domain.AdminModule
import com.example.domain.AdminPermission
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminUiState(
    val selectedModule: AdminModule = AdminModule.OVERVIEW,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    // Data loaded strictly from Supabase (zero fake stats!)
    val overview: AdminOverviewMetricsDto? = null,
    val analytics: AdminAnalyticsSeriesDto? = null,
    val users: List<ProfileDto> = emptyList(),
    val tasks: List<AdminTaskDto> = emptyList(),
    val taskSubmissions: List<TaskSubmissionDto> = emptyList(),
    val surveys: List<AdminSurveyDto> = emptyList(),
    val selectedSurveyQuestions: List<AdminSurveyQuestionDto> = emptyList(),
    val selectedSurveyId: String? = null,
    val surveyResponses: List<SurveyResponseDto> = emptyList(),
    val rewards: List<AdminRewardDto> = emptyList(),
    val redemptions: List<RewardRedemptionDto> = emptyList(),
    val wallets: List<WalletAccountDto> = emptyList(),
    val withdrawals: List<WithdrawalRequestDto> = emptyList(),
    val ledgerEntries: List<LedgerEntryDto> = emptyList(),
    val campaigns: List<NotificationCampaignDto> = emptyList(),
    val tickets: List<SupportTicketDto> = emptyList(),
    val selectedTicketId: String? = null,
    val selectedTicketMessages: List<SupportMessageDto> = emptyList(),
    val fraudReports: List<FraudReportDto> = emptyList(),
    val staffRoles: List<UserRoleDto> = emptyList(),
    val platformSettings: PlatformSettingsDto? = null,
    val paymentMethods: List<PaymentMethodDto> = emptyList(),
    val auditLogs: List<AuditLogDto> = emptyList(),
    // Search & filter inputs
    val userSearch: String = "",
    val auditSearch: String = "",
    val analyticsDays: Int = 7,
)

class AdminViewModel(
    private val adminRepository: AdminRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AdminUiState())
    val state: StateFlow<AdminUiState> = _state.asStateFlow()

    private var currentAccess: AccessContext? = null
    private var realtimeJob: Job? = null

    fun bindAccessContext(access: AccessContext?) {
        currentAccess = access
        if (access?.canAccessAdmin == true) {
            val allowed = access.visibleModules()
            if (allowed.isNotEmpty() && _state.value.selectedModule !in allowed) {
                _state.update { it.copy(selectedModule = allowed.first()) }
            }
            loadModule(_state.value.selectedModule)
            if (realtimeJob == null && adminRepository.isConnected && access.hasPermission(AdminPermission.WALLET_VIEW)) {
                realtimeJob = viewModelScope.launch {
                    adminRepository.observeWithdrawalChanges().collect {
                        if (_state.value.selectedModule == AdminModule.WALLET || _state.value.selectedModule == AdminModule.OVERVIEW) {
                            loadModule(_state.value.selectedModule)
                        }
                    }
                }
            }
        } else {
            realtimeJob?.cancel()
            realtimeJob = null
            _state.value = AdminUiState()
        }
    }

    fun selectModule(module: AdminModule) {
        val access = currentAccess
        if (access == null || !access.hasPermission(module.requiredPermission)) {
            _state.update { it.copy(errorMessage = "You do not have permission to view ${module.title}.") }
            return
        }
        _state.update { it.copy(selectedModule = module, errorMessage = null) }
        loadModule(module)
    }

    fun refreshCurrentModule() = loadModule(_state.value.selectedModule)

    fun loadModule(module: AdminModule) {
        val access = currentAccess ?: return
        if (!access.hasPermission(module.requiredPermission)) return
        if (!adminRepository.isConnected) {
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "Supabase backend is not configured yet. Add SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets.",
                )
            }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            when (module) {
                AdminModule.OVERVIEW -> {
                    adminRepository.getOverviewMetrics()
                        .onSuccess { m -> _state.update { it.copy(overview = m, isLoading = false) } }
                        .onFailure(::handleError)
                }
                AdminModule.USERS -> {
                    adminRepository.listUsers()
                        .onSuccess { list -> _state.update { it.copy(users = list, isLoading = false) } }
                        .onFailure(::handleError)
                }
                AdminModule.TASKS -> {
                    val tRes = adminRepository.listTasks()
                    val sRes = adminRepository.listTaskSubmissions()
                    _state.update {
                        it.copy(
                            tasks = tRes.getOrDefault(it.tasks),
                            taskSubmissions = sRes.getOrDefault(it.taskSubmissions),
                            isLoading = false,
                            errorMessage = tRes.exceptionOrNull()?.message ?: sRes.exceptionOrNull()?.message,
                        )
                    }
                }
                AdminModule.SURVEYS -> {
                    val sRes = adminRepository.listSurveys()
                    val rRes = adminRepository.listSurveyResponses()
                    _state.update {
                        it.copy(
                            surveys = sRes.getOrDefault(it.surveys),
                            surveyResponses = rRes.getOrDefault(it.surveyResponses),
                            isLoading = false,
                            errorMessage = sRes.exceptionOrNull()?.message ?: rRes.exceptionOrNull()?.message,
                        )
                    }
                }
                AdminModule.REWARDS -> {
                    val rwRes = adminRepository.listRewards()
                    val rdRes = adminRepository.listRedemptions()
                    _state.update {
                        it.copy(
                            rewards = rwRes.getOrDefault(it.rewards),
                            redemptions = rdRes.getOrDefault(it.redemptions),
                            isLoading = false,
                            errorMessage = rwRes.exceptionOrNull()?.message ?: rdRes.exceptionOrNull()?.message,
                        )
                    }
                }
                AdminModule.WALLET -> {
                    val wRes = adminRepository.listWallets()
                    val wdRes = adminRepository.listWithdrawals()
                    val lRes = adminRepository.listLedgerEntries()
                    _state.update {
                        it.copy(
                            wallets = wRes.getOrDefault(it.wallets),
                            withdrawals = wdRes.getOrDefault(it.withdrawals),
                            ledgerEntries = lRes.getOrDefault(it.ledgerEntries),
                            isLoading = false,
                            errorMessage = wRes.exceptionOrNull()?.message ?: wdRes.exceptionOrNull()?.message ?: lRes.exceptionOrNull()?.message,
                        )
                    }
                }
                AdminModule.CAMPAIGNS -> {
                    adminRepository.listCampaigns()
                        .onSuccess { c -> _state.update { it.copy(campaigns = c, isLoading = false) } }
                        .onFailure(::handleError)
                }
                AdminModule.SUPPORT -> {
                    adminRepository.listSupportTickets()
                        .onSuccess { t -> _state.update { it.copy(tickets = t, isLoading = false) } }
                        .onFailure(::handleError)
                }
                AdminModule.FRAUD -> {
                    adminRepository.listFraudReports()
                        .onSuccess { f -> _state.update { it.copy(fraudReports = f, isLoading = false) } }
                        .onFailure(::handleError)
                }
                AdminModule.ANALYTICS -> {
                    adminRepository.getAnalyticsSeries(_state.value.analyticsDays)
                        .onSuccess { a -> _state.update { it.copy(analytics = a, isLoading = false) } }
                        .onFailure(::handleError)
                }
                AdminModule.STAFF -> {
                    val uRes = adminRepository.listUsers()
                    val rRes = adminRepository.listStaffRoles()
                    _state.update {
                        it.copy(
                            users = uRes.getOrDefault(it.users),
                            staffRoles = rRes.getOrDefault(it.staffRoles),
                            isLoading = false,
                            errorMessage = uRes.exceptionOrNull()?.message ?: rRes.exceptionOrNull()?.message,
                        )
                    }
                }
                AdminModule.SETTINGS -> {
                    val sRes = adminRepository.getPlatformSettings()
                    val pmRes = adminRepository.listPaymentMethods()
                    _state.update {
                        it.copy(
                            platformSettings = sRes.getOrDefault(it.platformSettings),
                            paymentMethods = pmRes.getOrDefault(it.paymentMethods),
                            isLoading = false,
                            errorMessage = sRes.exceptionOrNull()?.message ?: pmRes.exceptionOrNull()?.message,
                        )
                    }
                }
                AdminModule.AUDIT -> {
                    adminRepository.listAuditLogs()
                        .onSuccess { l -> _state.update { it.copy(auditLogs = l, isLoading = false) } }
                        .onFailure(::handleError)
                }
            }
        }
    }

    fun updateUserSearch(q: String) = _state.update { it.copy(userSearch = q) }
    fun updateAuditSearch(q: String) = _state.update { it.copy(auditSearch = q) }
    fun setAnalyticsDays(days: Int) {
        _state.update { it.copy(analyticsDays = days) }
        loadModule(AdminModule.ANALYTICS)
    }

    fun clearMessages() = _state.update { it.copy(errorMessage = null, statusMessage = null) }

    fun setValidationError(message: String) = _state.update { it.copy(errorMessage = message) }

    // --- Admin Actions (every one guarded by permission + backed by Supabase RPC/RLS) ---
    fun updateUserStatus(userId: String, status: String, reason: String) = runAction(
        permission = AdminPermission.USERS_MANAGE,
        successMsg = "Account updated to $status.",
        afterReload = AdminModule.USERS,
    ) { adminRepository.updateUserStatus(userId, status, reason) }

    fun saveTask(task: AdminTaskDto) = runAction(
        permission = AdminPermission.TASKS_MANAGE,
        successMsg = "Task saved.",
        afterReload = AdminModule.TASKS,
    ) { adminRepository.upsertTask(task) }

    fun setTaskStatus(taskId: String, status: String) = runAction(
        permission = AdminPermission.TASKS_MANAGE,
        successMsg = "Task marked $status.",
        afterReload = AdminModule.TASKS,
    ) { adminRepository.updateTaskStatus(taskId, status) }

    fun reviewSubmission(submissionId: String, approve: Boolean, note: String) = runAction(
        permission = AdminPermission.TASKS_MANAGE,
        successMsg = if (approve) "Submission approved & credited." else "Submission rejected.",
        afterReload = AdminModule.TASKS,
    ) { adminRepository.reviewTaskSubmission(submissionId, approve, note) }

    fun saveSurvey(survey: AdminSurveyDto) = runAction(
        permission = AdminPermission.SURVEYS_MANAGE,
        successMsg = "Survey saved.",
        afterReload = AdminModule.SURVEYS,
    ) { adminRepository.upsertSurvey(survey) }

    fun openSurveyQuestions(surveyId: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    selectedSurveyId = surveyId,
                    selectedSurveyQuestions = if (it.selectedSurveyId == surveyId) it.selectedSurveyQuestions else emptyList(),
                    isLoading = true,
                    errorMessage = null,
                )
            }
            adminRepository.listSurveyQuestions(surveyId)
                .onSuccess { qs -> _state.update { it.copy(selectedSurveyQuestions = qs, isLoading = false) } }
                .onFailure(::handleError)
        }
    }

    fun addSurveyQuestion(question: AdminSurveyQuestionDto) = runAction(
        permission = AdminPermission.SURVEYS_MANAGE,
        successMsg = "Question added.",
        afterReload = AdminModule.SURVEYS,
    ) {
        val res = adminRepository.addSurveyQuestion(question)
        if (res.isSuccess) openSurveyQuestions(question.surveyId)
        res
    }

    fun reviewSurveyResponse(responseId: String, approve: Boolean, note: String) = runAction(
        permission = AdminPermission.SURVEYS_MANAGE,
        successMsg = if (approve) "Response approved & credited." else "Response rejected.",
        afterReload = AdminModule.SURVEYS,
    ) { adminRepository.reviewSurveyResponse(responseId, approve, note) }

    fun saveReward(reward: AdminRewardDto) = runAction(
        permission = AdminPermission.REWARDS_MANAGE,
        successMsg = "Reward catalog item saved.",
        afterReload = AdminModule.REWARDS,
    ) { adminRepository.upsertReward(reward) }

    fun reviewWithdrawal(requestId: String, approve: Boolean, note: String) = runAction(
        permission = AdminPermission.WITHDRAWALS_REVIEW,
        successMsg = if (approve) "Withdrawal approved in internal ledger (external payout inactive)." else "Withdrawal rejected & balance refunded.",
        afterReload = AdminModule.WALLET,
    ) { adminRepository.reviewWithdrawal(requestId, approve, note) }

    fun adjustLedger(userId: String, pointsDelta: Long, cashDeltaCents: Long, reason: String) = runAction(
        permission = AdminPermission.WITHDRAWALS_REVIEW,
        successMsg = "Audited ledger adjustment recorded.",
        afterReload = AdminModule.WALLET,
    ) { adminRepository.adjustWalletLedger(userId, pointsDelta, cashDeltaCents, reason) }

    fun createCampaign(campaign: NotificationCampaignDto, sendNow: Boolean) = runAction(
        permission = AdminPermission.CAMPAIGNS_MANAGE,
        successMsg = if (sendNow) "Campaign broadcast queued." else "Campaign saved as draft.",
        afterReload = AdminModule.CAMPAIGNS,
    ) { adminRepository.createAndSendCampaign(campaign, sendNow).map { Unit } }

    fun openTicket(ticketId: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    selectedTicketId = ticketId,
                    selectedTicketMessages = if (it.selectedTicketId == ticketId) it.selectedTicketMessages else emptyList(),
                    isLoading = true,
                    errorMessage = null,
                )
            }
            adminRepository.listTicketMessages(ticketId)
                .onSuccess { msgs -> _state.update { it.copy(selectedTicketMessages = msgs, isLoading = false) } }
                .onFailure(::handleError)
        }
    }

    fun replyToTicket(ticketId: String, body: String) = runAction(
        permission = AdminPermission.SUPPORT_MANAGE,
        successMsg = "Reply posted.",
        afterReload = AdminModule.SUPPORT,
    ) {
        val res = adminRepository.replyToTicket(ticketId, body)
        if (res.isSuccess) openTicket(ticketId)
        res
    }

    fun updateTicketStatus(ticketId: String, status: String) = runAction(
        permission = AdminPermission.SUPPORT_MANAGE,
        successMsg = "Ticket marked $status.",
        afterReload = AdminModule.SUPPORT,
    ) { adminRepository.updateTicketStatus(ticketId, status) }

    fun updateFraudReport(reportId: String, status: String, note: String) = runAction(
        permission = AdminPermission.FRAUD_MANAGE,
        successMsg = "Fraud report updated.",
        afterReload = AdminModule.FRAUD,
    ) { adminRepository.updateFraudReport(reportId, status, note) }

    fun assignStaffRole(userId: String, roleCode: String, grant: Boolean) = runAction(
        permission = AdminPermission.STAFF_MANAGE,
        successMsg = if (grant) "Role $roleCode granted." else "Role $roleCode revoked.",
        afterReload = AdminModule.STAFF,
    ) { adminRepository.assignStaffRole(userId, roleCode, grant) }

    fun savePlatformSettings(settings: PlatformSettingsDto) = runAction(
        permission = AdminPermission.SETTINGS_MANAGE,
        successMsg = "Platform settings saved (real payments remain locked off).",
        afterReload = AdminModule.SETTINGS,
    ) { adminRepository.updatePlatformSettings(settings) }

    fun savePaymentMethod(method: com.example.data.remote.PaymentMethodDto) = runAction(
        permission = AdminPermission.SETTINGS_MANAGE,
        successMsg = "Payment method ${method.displayName} updated.",
        afterReload = AdminModule.SETTINGS,
    ) { adminRepository.upsertPaymentMethod(method) }

    private fun runAction(
        permission: AdminPermission,
        successMsg: String,
        afterReload: AdminModule,
        block: suspend () -> Result<Unit>,
    ) {
        val access = currentAccess
        if (access == null || !access.hasPermission(permission)) {
            _state.update { it.copy(errorMessage = "Permission denied: ${permission.code}") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            block()
                .onSuccess {
                    _state.update { it.copy(statusMessage = successMsg, isLoading = false) }
                    loadModule(afterReload)
                }
                .onFailure(::handleError)
        }
    }

    private fun handleError(err: Throwable) {
        _state.update {
            it.copy(
                isLoading = false,
                errorMessage = err.message ?: "Request failed. Check connection and permissions.",
            )
        }
    }

    class Factory(private val repository: AdminRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(AdminViewModel::class.java))
            return AdminViewModel(repository) as T
        }
    }
}
