package com.example.data.remote

import androidx.room.withTransaction
import com.example.R
import com.example.data.AppCatalogDefaults
import com.example.data.AppNotification
import com.example.data.AppSettings
import com.example.data.NotificationCategory
import com.example.data.PaymentMethod
import com.example.data.QuestionType
import com.example.data.RewardCategory
import com.example.data.RewardItem
import com.example.data.RewardRedemptionRecord
import com.example.data.RewardTask
import com.example.data.SurveyQuestion
import com.example.data.TaskCategory
import com.example.data.TaskDifficulty
import com.example.data.TransactionStatus
import com.example.data.TransactionType
import com.example.data.WalletTransaction
import com.example.data.local.AmberlyDatabase
import com.example.data.local.AmberlyRepository
import com.example.data.local.NotificationEntity
import com.example.data.local.PersistedSurveyDraft
import com.example.data.local.PersistedWalletData
import com.example.data.local.RedemptionEntity
import com.example.data.local.TaskProgressEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.WalletSnapshotEntity
import com.example.data.local.WithdrawalExecutionResult
import com.example.domain.FinancialCalculator
import com.example.domain.LedgerOperationResult
import com.example.domain.RewardGrantType
import com.example.domain.SurveyDraftAnswers
import com.example.domain.TaskAvailability
import com.example.domain.WalletLedgerSnapshot
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

sealed interface CloudSyncStatus {
    data object Idle : CloudSyncStatus
    data object Syncing : CloudSyncStatus
    data class Synced(val timestampMillis: Long) : CloudSyncStatus
    data class Error(val message: String) : CloudSyncStatus
}

/**
 * Dual-mode repository with strict cloud/local separation:
 * - When Supabase is NOT configured (`remote == null`): explicit offline local Room + DataStore mode.
 * - When Supabase IS configured (`remote != null`): Supabase is the sole source of truth.
 *   * Never seeds or displays demo user "Layla Mansour", fake balances, fake transactions, or mock rewards.
 *   * Hydrates real published tasks, surveys, survey_questions, rewards_catalog, platform_settings,
 *     wallet, ledger, redemptions, notifications, and support tickets from Supabase.
 *   * Financial RPCs (`complete_task_atomic`, `submit_survey_atomic`, `redeem_reward_atomic`,
 *     `request_withdrawal_atomic`) NEVER fall back to local mutations.
 *   * Timeout / uncertain RPC outcomes are reconciled by idempotency key before returning a result.
 *   * `clearUserCache()` clears user-specific Room records on sign-out to prevent cross-account leakage.
 */
class SyncingAmberlyRepository internal constructor(
    private val local: AmberlyRepository,
    private val remoteDataSource: AmberlyRemoteDataSource?,
    private val database: AmberlyDatabase? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AmberlyRepository {

    private val remote: AmberlyRemoteDataSource? get() = remoteDataSource

    constructor(
        local: AmberlyRepository,
        client: SupabaseClient?,
        database: AmberlyDatabase? = null,
    ) : this(
        local = local,
        remoteDataSource = client?.let { SupabaseAmberlyRemoteDataSource(it) },
        database = database,
        clock = { System.currentTimeMillis() },
    )

    val isCloudConfigured: Boolean get() = remote != null

    private val _catalogTasks = MutableStateFlow<List<RewardTask>>(emptyList())
    private val _catalogRewards = MutableStateFlow<List<RewardItem>>(emptyList())
    private val _platformSettings = MutableStateFlow(AppCatalogDefaults.defaultPlatformSettings)
    private val _accountStatus = MutableStateFlow("ACTIVE")
    private val _supportTickets = MutableStateFlow<List<SupportTicketDto>>(emptyList())
    private val _syncStatus = MutableStateFlow<CloudSyncStatus>(CloudSyncStatus.Idle)
    private val _surveyIdByTaskId = mutableMapOf<String, String>()
    private val _taskProgressOverrides = MutableStateFlow<Map<String, TaskSubmissionDto>>(emptyMap())

    val rewardsFlow: StateFlow<List<RewardItem>> = _catalogRewards.asStateFlow()
    val platformSettingsFlow: StateFlow<PlatformSettingsDto> = _platformSettings.asStateFlow()
    val accountStatusFlow: StateFlow<String> = _accountStatus.asStateFlow()
    val supportTicketsFlow: StateFlow<List<SupportTicketDto>> = _supportTickets.asStateFlow()
    val syncStatusFlow: StateFlow<CloudSyncStatus> = _syncStatus.asStateFlow()

    // In cloud mode, if no snapshot exists in Room yet (signed out or fresh user), show zeroed ledger — NEVER demo data.
    override val walletFlow: Flow<PersistedWalletData> =
        if (remote != null && database != null) {
            database.walletDao().observeSnapshot().map { entity ->
                if (entity == null) {
                    PersistedWalletData(
                        ledger = WalletLedgerSnapshot(),
                        completedTasksCount = 0,
                        completedSurveysCount = 0,
                        streakDays = 0,
                        withdrawalSequence = 1L,
                    )
                } else {
                    PersistedWalletData(
                        ledger = WalletLedgerSnapshot(
                            availablePoints = entity.availablePoints,
                            lifetimePoints = entity.lifetimePoints,
                            pendingPoints = entity.pendingPoints,
                            redeemedPoints = entity.redeemedPoints,
                            availableCashCents = entity.availableCashCents,
                            pendingCashCents = entity.pendingCashCents,
                            lifetimeEarningsCents = entity.lifetimeEarningsCents,
                            totalFeesCents = entity.totalFeesCents,
                            completedWithdrawalsCents = entity.completedWithdrawalsCents,
                            pendingWithdrawalsCents = entity.pendingWithdrawalsCents,
                            failedWithdrawalsCents = entity.failedWithdrawalsCents,
                        ),
                        completedTasksCount = entity.completedTasksCount,
                        completedSurveysCount = entity.completedSurveysCount,
                        streakDays = entity.streakDays,
                        withdrawalSequence = entity.withdrawalSequence,
                    )
                }
            }
        } else {
            local.walletFlow
        }

    override val transactionsFlow: Flow<List<WalletTransaction>> = local.transactionsFlow

    // In cloud mode, emit ONLY real Supabase published tasks combined with server submission statuses.
    override val tasksFlow: Flow<List<RewardTask>> =
        if (remote != null) {
            combine(_catalogTasks, _taskProgressOverrides) { catalog, submissions ->
                catalog.map { task ->
                    val sub = submissions[task.id]
                    if (sub != null) {
                        val status = TaskAvailability.entries.firstOrNull { it.name == sub.status }
                            ?: if (sub.rewardCredited) TaskAvailability.COMPLETED else task.availability
                        task.copy(
                            availability = status,
                            progressPercent = sub.progressPercent,
                            rewardCredited = sub.rewardCredited,
                        )
                    } else {
                        task
                    }
                }
            }
        } else {
            local.tasksFlow
        }

    override val surveyDraftsFlow: Flow<Map<String, PersistedSurveyDraft>> = local.surveyDraftsFlow
    override val notificationsFlow: Flow<List<AppNotification>> = local.notificationsFlow
    override val redemptionsFlow: Flow<List<RewardRedemptionRecord>> = local.redemptionsFlow
    override val settingsFlow: Flow<AppSettings> = local.settingsFlow

    private fun activeUserId(): String? = remote?.currentUserId()

    /**
     * Pulls authoritative user state AND published catalog from Supabase.
     * In cloud mode, empty server tables remain legitimately empty — never replaced with demo fixtures.
     */
    suspend fun syncFromServer(): Result<Unit> = runCatching {
        val r = remote ?: return@runCatching
        val uid = r.currentUserId() ?: return@runCatching
        val db = database ?: return@runCatching

        _syncStatus.value = CloudSyncStatus.Syncing
        try {
            val payload = r.fetchSyncPayload(uid)
            val now = clock()

            applyCatalogPayload(payload)
            _accountStatus.value = payload.profile?.accountStatus ?: "ACTIVE"
            _supportTickets.value = payload.supportTickets
            _taskProgressOverrides.value = payload.submissions.associateBy { it.taskId }

            db.withTransaction {
                val wallet = payload.wallet
                val profile = payload.profile
                db.walletDao().upsertSnapshot(
                    WalletSnapshotEntity(
                        id = 1,
                        availablePoints = (wallet?.availablePoints ?: 0L).toInt(),
                        lifetimePoints = (wallet?.lifetimePoints ?: 0L).toInt(),
                        pendingPoints = (wallet?.pendingPoints ?: 0L).toInt(),
                        redeemedPoints = (wallet?.redeemedPoints ?: 0L).toInt(),
                        availableCashCents = wallet?.availableCashCents ?: 0L,
                        pendingCashCents = wallet?.pendingCashCents ?: 0L,
                        lifetimeEarningsCents = wallet?.lifetimeEarningsCents ?: 0L,
                        totalFeesCents = wallet?.totalFeesCents ?: 0L,
                        completedWithdrawalsCents = wallet?.completedWithdrawalsCents ?: 0L,
                        pendingWithdrawalsCents = wallet?.pendingWithdrawalsCents ?: 0L,
                        failedWithdrawalsCents = wallet?.failedWithdrawalsCents ?: 0L,
                        completedTasksCount = profile?.completedTasksCount ?: 0,
                        completedSurveysCount = profile?.completedSurveysCount ?: 0,
                        streakDays = profile?.streakDays ?: 0,
                        withdrawalSequence = wallet?.withdrawalSequence ?: 1L,
                    ),
                )

                val txDao = db.transactionDao()
                payload.ledger.forEachIndexed { idx, entry ->
                    val safeType = mapEntryType(entry.entryType).name
                    val safeStatus = mapServerTransactionStatus(entry.status).name
                    val dateLabel = entry.createdAt.take(10).ifBlank { "Synced" }
                    val parsedCreatedAt = parseIsoTimestampMillis(entry.createdAt) ?: (now - idx)

                    val existingById = txDao.getById(entry.id)
                    val existingByKey = txDao.getByIdempotencyKey(entry.idempotencyKey)

                    when {
                        existingById != null -> {
                            txDao.updateMutableFields(
                                id = existingById.id,
                                newStatus = safeStatus,
                                newSubtitle = entry.subtitle,
                                newDateLabel = dateLabel,
                            )
                        }
                        existingByKey != null -> {
                            txDao.deleteById(existingByKey.id)
                            txDao.insertStrict(
                                TransactionEntity(
                                    id = entry.id,
                                    idempotencyKey = entry.idempotencyKey,
                                    title = entry.title,
                                    subtitle = entry.subtitle,
                                    dateLabel = dateLabel,
                                    amountCents = entry.amountCents,
                                    feeCents = entry.feeCents,
                                    pointsDelta = entry.pointsDelta.toInt(),
                                    type = safeType,
                                    status = safeStatus,
                                    createdAtMillis = parsedCreatedAt,
                                ),
                            )
                        }
                        else -> {
                            txDao.insertStrict(
                                TransactionEntity(
                                    id = entry.id,
                                    idempotencyKey = entry.idempotencyKey,
                                    title = entry.title,
                                    subtitle = entry.subtitle,
                                    dateLabel = dateLabel,
                                    amountCents = entry.amountCents,
                                    feeCents = entry.feeCents,
                                    pointsDelta = entry.pointsDelta.toInt(),
                                    type = safeType,
                                    status = safeStatus,
                                    createdAtMillis = parsedCreatedAt,
                                ),
                            )
                        }
                    }
                }

                payload.submissions.forEach { sub ->
                    db.taskProgressDao().upsert(
                        TaskProgressEntity(
                            taskId = sub.taskId,
                            lifecycleStatus = sub.status,
                            progressPercent = sub.progressPercent,
                            rewardCredited = sub.rewardCredited,
                            updatedAtMillis = now,
                        ),
                    )
                }

                val redemptionDao = db.redemptionDao()
                val catalogById = _catalogRewards.value.associateBy { it.id }
                payload.redemptions.forEachIndexed { idx, red ->
                    val catalog = catalogById[red.rewardId]
                    val existing = redemptionDao.getByIdempotencyKey(red.idempotencyKey)
                    if (existing != null && existing.id != red.id) {
                        redemptionDao.deleteById(existing.id)
                    }
                    redemptionDao.upsert(
                        RedemptionEntity(
                            id = red.id,
                            idempotencyKey = red.idempotencyKey,
                            rewardId = red.rewardId,
                            title = catalog?.title ?: existing?.title ?: red.rewardId,
                            provider = catalog?.provider ?: existing?.provider ?: "Amberly",
                            pointsSpent = red.pointsSpent,
                            cashConvertedCents = red.cashConvertedCents,
                            dateLabel = red.createdAt.take(10).ifBlank { "Synced" },
                            createdAtMillis = parseIsoTimestampMillis(red.createdAt) ?: (now - idx),
                        ),
                    )
                }

                db.notificationDao().upsertAll(
                    payload.notifications.mapIndexed { idx, n ->
                        val safeCat = NotificationCategory.entries.firstOrNull { it.name == n.category }?.name
                            ?: NotificationCategory.ACCOUNT.name
                        NotificationEntity(
                            id = n.id,
                            category = safeCat,
                            title = n.title,
                            description = n.description,
                            timestampLabel = n.createdAt.take(10).ifBlank { "Recent" },
                            isUnread = n.isUnread,
                            createdAtMillis = parseIsoTimestampMillis(n.createdAt) ?: (now - idx),
                        )
                    },
                )
            }
            _syncStatus.value = CloudSyncStatus.Synced(now)
        } catch (err: Throwable) {
            _syncStatus.value = CloudSyncStatus.Error(err.message ?: "Cloud sync failed")
            throw err
        }
    }

    suspend fun refreshPublicCatalog(): Result<Unit> = runCatching {
        val r = remote ?: return@runCatching
        val payload = r.fetchPublishedCatalog()
        applyCatalogPayload(payload)
    }

    private fun applyCatalogPayload(payload: ServerSyncPayload) {
        payload.platformSettings?.let { _platformSettings.value = it }

        val questionsBySurveyId = payload.surveyQuestions
            .sortedBy { it.position }
            .groupBy { it.surveyId }

        val surveyByTaskId = payload.surveys
            .mapNotNull { s -> s.taskId?.let { taskId -> taskId to s } }
            .toMap()

        _surveyIdByTaskId.clear()
        payload.surveys.forEach { s ->
            s.taskId?.let { _surveyIdByTaskId[it] = s.id }
        }

        _catalogTasks.value = payload.tasks.mapIndexed { index, dto ->
            val category = TaskCategory.entries.firstOrNull { it.name == dto.category.uppercase(Locale.US) }
                ?: TaskCategory.TASKS
            val grantType = RewardGrantType.entries.firstOrNull { it.name == dto.grantType.uppercase(Locale.US) }
                ?: RewardGrantType.POINTS_ONLY
            val difficulty = TaskDifficulty.entries.firstOrNull { it.name == dto.difficulty.uppercase(Locale.US) }
                ?: TaskDifficulty.EASY
            val linkedSurvey = surveyByTaskId[dto.id]
            val questions = linkedSurvey?.let { questionsBySurveyId[it.id].orEmpty() }
                ?.mapIndexed { qIdx, q ->
                    SurveyQuestion(
                        id = q.id ?: "${linkedSurvey.id}_q$qIdx",
                        prompt = q.prompt,
                        helperText = q.helperText,
                        type = QuestionType.entries.firstOrNull { it.name == q.questionType.uppercase(Locale.US) }
                            ?: QuestionType.SINGLE_CHOICE,
                        options = q.options,
                        required = q.isRequired,
                    )
                }.orEmpty()

            RewardTask(
                id = dto.id,
                title = dto.title,
                subtitle = dto.subtitle,
                description = dto.description,
                category = category,
                grantType = grantType,
                rewardPoints = dto.rewardPoints,
                rewardCashCents = dto.rewardCashCents,
                estimatedMinutes = dto.estimatedMinutes,
                difficulty = difficulty,
                availability = if (dto.spotsLeft != null && dto.spotsLeft in 1..10) {
                    TaskAvailability.LIMITED
                } else {
                    TaskAvailability.AVAILABLE
                },
                isFeatured = dto.isFeatured,
                isRecommended = dto.isRecommended,
                partnerName = dto.partnerName,
                imageRes = drawableForCategory(category),
                requirements = listOf("Active verified Amberly account"),
                instructions = listOf(dto.description.ifBlank { "Complete this activity and submit for reward verification." }),
                eligibility = if (dto.spotsLeft != null) "${dto.spotsLeft} spots remaining" else "Open to all verified accounts",
                spotsLeft = dto.spotsLeft,
                surveyQuestions = questions,
                addedOrder = index,
            )
        }

        _catalogRewards.value = payload.rewards.map { dto ->
            val category = RewardCategory.entries.firstOrNull { it.name == dto.category.uppercase(Locale.US) }
                ?: RewardCategory.GIFT_CARDS
            RewardItem(
                id = dto.id,
                title = dto.title,
                provider = dto.provider,
                category = category,
                description = dto.description,
                requiredPoints = dto.requiredPoints,
                valueCents = dto.valueCents,
                isAvailable = dto.isAvailable && (dto.inventoryCount == null || dto.inventoryCount > 0),
                isFeatured = dto.isFeatured,
                tag = dto.tag,
                iconKey = dto.iconKey,
            )
        }
    }

    suspend fun submitSupportTicket(
        subject: String,
        message: String,
        category: String = "GENERAL",
        priority: String = "NORMAL",
    ): Result<String> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        if (r.currentUserId() == null) error("Sign in to submit a support ticket.")

        val cleanSubject = subject.trim()
        val cleanMessage = message.trim()
        if (cleanSubject.isEmpty()) error("Please enter a subject.")
        if (cleanMessage.isEmpty()) error("Please enter a message.")

        val response = r.callCreateSupportTicketAtomic(
            subject = cleanSubject,
            message = cleanMessage,
            category = category,
            priority = priority,
        )
        val status = response["status"]?.jsonPrimitive?.contentOrNull
        if (status != "CREATED") {
            error("Support ticket creation did not return a confirmed status.")
        }
        val ticketId = response["ticket_id"]?.jsonPrimitive?.contentOrNull
            ?: error("Support ticket creation returned no ticket ID.")
        val messageId = response["message_id"]?.jsonPrimitive?.contentOrNull
            ?: error("Support ticket creation returned no message ID.")
        refreshMySupportTickets()
        "Support ticket created (#${ticketId.take(8)}, msg #${messageId.take(6)})."
    }

    suspend fun refreshMySupportTickets(): Result<List<SupportTicketDto>> = runCatching {
        val r = remote ?: return@runCatching emptyList()
        val uid = r.currentUserId() ?: return@runCatching emptyList()
        val tickets = r.fetchMySupportTickets(uid)
        _supportTickets.value = tickets
        tickets
    }

    suspend fun fetchMyTicketMessages(ticketId: String): Result<List<SupportMessageDto>> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        if (r.currentUserId() == null) error("Sign in to view ticket messages.")
        r.fetchMyTicketMessages(ticketId)
    }

    suspend fun replySupportTicket(ticketId: String, body: String): Result<Unit> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        if (r.currentUserId() == null) error("Sign in to reply to support.")
        val trimmed = body.trim()
        if (trimmed.isEmpty()) error("Please enter a reply.")
        r.callReplySupportTicketUser(ticketId, trimmed)
        refreshMySupportTickets()
    }

    suspend fun updateProfileName(fullName: String): Result<String> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        if (r.currentUserId() == null) error("Sign in to update your profile.")
        val trimmed = fullName.trim()
        if (trimmed.length < 2) error("Full name must be at least 2 characters.")
        val resp = r.callUpdateMyProfile(trimmed)
        resp["full_name"]?.jsonPrimitive?.contentOrNull ?: trimmed
    }

    suspend fun requestAccountDeletion(reason: String): Result<String> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        if (r.currentUserId() == null) error("Sign in to request account deletion.")
        val resp = r.callRequestAccountDeletion(reason.trim().ifBlank { "User requested account deletion" })
        _accountStatus.value = "RESTRICTED"
        val ticketId = resp["ticket_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        refreshMySupportTickets()
        if (ticketId.isNotBlank()) "Account deletion requested (ticket #${ticketId.take(8)})." else "Account deletion requested."
    }

    fun observeUserRealtimeUpdates(): Flow<String> {
        val r = remote ?: return emptyFlow()
        val uid = r.currentUserId() ?: return emptyFlow()
        return r.observeUserRealtimeTables(uid)
    }

    suspend fun stopRealtimeUpdates() {
        remote?.unsubscribeRealtime()
    }

    /**
     * Persists survey answers atomically via `submit_survey_atomic` before crediting/queuing.
     */
    suspend fun submitSurveyResponse(
        taskId: String,
        answers: SurveyDraftAnswers,
    ): LedgerOperationResult<WalletLedgerSnapshot> {
        val r = remote ?: return local.completeTask(taskId)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to submit surveys.",
        )
        val surveyId = _surveyIdByTaskId[taskId]
        if (surveyId == null) {
            return completeTask(taskId)
        }
        val answersJson = buildJsonObject {
            answers.singleAnswers.forEach { (q, v) -> put(q, JsonPrimitive(v)) }
            answers.multiAnswers.forEach { (q, list) -> put(q, JsonArray(list.map { JsonPrimitive(it) })) }
            answers.ratingAnswers.forEach { (q, v) -> put(q, JsonPrimitive(v)) }
            answers.textAnswers.forEach { (q, v) -> put(q, JsonPrimitive(v)) }
        }
        val idempotencyKey = "survey_${uid}_$surveyId"
        val rpcResult = runCatching {
            r.callSubmitSurveyAtomic(surveyId = surveyId, answers = answersJson, idempotencyKey = idempotencyKey)
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            return LedgerOperationResult.ValidationFailed(
                error?.message ?: "Unable to submit survey response.",
            )
        }
        val status = rpcResult.getOrThrow()["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                syncFromServer()
                LedgerOperationResult.DuplicateIgnored("Survey response already submitted.")
            }
            "SUBMITTED" -> {
                clearSurveyDraft(taskId)
                syncFromServer()
                LedgerOperationResult.Success(currentCachedLedgerSnapshot())
            }
            else -> LedgerOperationResult.ValidationFailed("Unexpected survey status: ${status ?: "missing"}")
        }
    }

    override suspend fun ensureSeeded() {
        // In cloud mode, NEVER seed demo Layla Mansour balances/tasks/notifications.
        if (remote != null) return
        local.ensureSeeded()
    }

    override suspend fun clearUserCache() {
        _accountStatus.value = "ACTIVE"
        _supportTickets.value = emptyList()
        _taskProgressOverrides.value = emptyMap()
        _syncStatus.value = CloudSyncStatus.Idle
        remote?.unsubscribeRealtime()
        local.clearUserCache()
    }

    override suspend fun startTask(taskId: String) {
        if (remote != null) return
        local.startTask(taskId)
    }

    override suspend fun completeTask(taskId: String): LedgerOperationResult<WalletLedgerSnapshot> {
        val r = remote ?: return local.completeTask(taskId)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to complete tasks and earn rewards.",
        )
        val idempotencyKey = "task_${uid}_$taskId"

        val rpcResult = runCatching {
            r.callCompleteTaskAtomic(taskId = taskId, idempotencyKey = idempotencyKey)
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching {
                    r.findLedgerEntryByIdempotencyKey(uid, idempotencyKey)
                }.getOrNull()
                if (reconciled != null) {
                    syncFromServer()
                    val snapshot = currentCachedLedgerSnapshot()
                    return LedgerOperationResult.Success(snapshot)
                }
                return LedgerOperationResult.PendingReconciliation(
                    message = "Connection timed out before confirmation. Refresh your wallet to verify whether this task was already credited before retrying.",
                    idempotencyKey = idempotencyKey,
                )
            }
            return LedgerOperationResult.ValidationFailed(
                error?.message ?: "Unable to verify task completion on server.",
            )
        }

        val body = rpcResult.getOrThrow()
        val status = body["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                syncFromServer()
                LedgerOperationResult.DuplicateIgnored("Task reward already credited on server.")
            }
            "SUCCESS" -> {
                val syncResult = syncFromServer()
                val baseSnapshot = currentCachedLedgerSnapshot()
                val authoritativeSnapshot = if (syncResult.isSuccess) {
                    baseSnapshot
                } else {
                    val awardedPoints = body["points_awarded"]?.jsonPrimitive?.intOrNull ?: 0
                    val awardedCash = body["cash_cents_awarded"]?.jsonPrimitive?.longOrNull ?: 0L
                    baseSnapshot.copy(
                        availablePoints = baseSnapshot.availablePoints + awardedPoints,
                        lifetimePoints = baseSnapshot.lifetimePoints + awardedPoints,
                        availableCashCents = baseSnapshot.availableCashCents + awardedCash,
                        lifetimeEarningsCents = baseSnapshot.lifetimeEarningsCents + awardedCash,
                    )
                }
                LedgerOperationResult.Success(authoritativeSnapshot)
            }
            else -> LedgerOperationResult.ValidationFailed(
                "Server returned an unrecognized task status (${status ?: "missing"}).",
            )
        }
    }

    override suspend fun saveSurveyDraft(taskId: String, stepIndex: Int, answers: SurveyDraftAnswers) {
        local.saveSurveyDraft(taskId, stepIndex, answers)
    }

    override suspend fun clearSurveyDraft(taskId: String) {
        local.clearSurveyDraft(taskId)
    }

    override suspend fun redeemReward(
        rewardId: String,
        idempotencyKey: String,
    ): LedgerOperationResult<RewardRedemptionRecord> {
        val r = remote ?: return local.redeemReward(rewardId, idempotencyKey)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to redeem rewards.",
        )

        val rpcResult = runCatching {
            r.callRedeemRewardAtomic(rewardId = rewardId, idempotencyKey = idempotencyKey)
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching {
                    r.findRedemptionByIdempotencyKey(uid, idempotencyKey)
                }.getOrNull()
                if (reconciled != null) {
                    syncFromServer()
                    val catalog = _catalogRewards.value.firstOrNull { it.id == rewardId }
                    return LedgerOperationResult.Success(
                        RewardRedemptionRecord(
                            id = reconciled.id,
                            rewardId = reconciled.rewardId,
                            title = catalog?.title ?: rewardId,
                            provider = catalog?.provider ?: "Amberly",
                            pointsSpent = reconciled.pointsSpent,
                            cashConvertedCents = reconciled.cashConvertedCents,
                            dateLabel = reconciled.createdAt.take(10).ifBlank { "Synced" },
                            createdAtMillis = parseIsoTimestampMillis(reconciled.createdAt) ?: clock(),
                        ),
                    )
                }
                return LedgerOperationResult.PendingReconciliation(
                    message = "Redemption status could not be confirmed yet. Refresh your wallet before trying again.",
                    idempotencyKey = idempotencyKey,
                )
            }
            val msg = error?.message ?: "Server rejected redemption."
            if (msg.contains("insufficient", ignoreCase = true)) {
                return LedgerOperationResult.InsufficientBalance(
                    availableLabel = "${currentCachedLedgerSnapshot().availablePoints} pts",
                    requiredLabel = "Required",
                    message = msg,
                )
            }
            return LedgerOperationResult.ValidationFailed(msg)
        }

        val body = rpcResult.getOrThrow()
        val status = body["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                syncFromServer()
                LedgerOperationResult.DuplicateIgnored("Duplicate redemption blocked by server.")
            }
            "SUCCESS" -> {
                syncFromServer()
                val catalog = _catalogRewards.value.firstOrNull { it.id == rewardId }
                val redemptionId = body["redemption_id"]?.jsonPrimitive?.contentOrNull
                    ?: return LedgerOperationResult.ValidationFailed("Server redemption response missing redemption_id.")
                val pointsSpent = body["points_spent"]?.jsonPrimitive?.intOrNull
                    ?: catalog?.requiredPoints
                    ?: 0
                val cashConvertedCents = body["cash_converted_cents"]?.jsonPrimitive?.longOrNull ?: 0L
                LedgerOperationResult.Success(
                    RewardRedemptionRecord(
                        id = redemptionId,
                        rewardId = rewardId,
                        title = catalog?.title ?: rewardId,
                        provider = catalog?.provider ?: "Amberly",
                        pointsSpent = pointsSpent,
                        cashConvertedCents = cashConvertedCents,
                        dateLabel = "Just now",
                        createdAtMillis = clock(),
                    ),
                )
            }
            else -> LedgerOperationResult.ValidationFailed(
                "Server returned an unrecognized redemption status (${status ?: "missing"}).",
            )
        }
    }

    override suspend fun submitWithdrawal(
        method: PaymentMethod,
        rawAmountInput: String,
        idempotencyKey: String,
        simulateFailure: Boolean,
    ): LedgerOperationResult<WithdrawalExecutionResult> {
        val r = remote ?: return local.submitWithdrawal(method, rawAmountInput, idempotencyKey, simulateFailure)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to submit a withdrawal request.",
        )

        if (simulateFailure) {
            return LedgerOperationResult.ValidationFailed(
                "Failure simulation is disabled in production cloud mode.",
            )
        }

        val amountCents = FinancialCalculator.parseUsdToCents(rawAmountInput)
            ?: return LedgerOperationResult.ValidationFailed("Enter a valid positive amount.")

        val rpcResult = runCatching {
            r.callRequestWithdrawalAtomic(
                methodId = method.id,
                methodName = method.name,
                amountCents = amountCents,
                idempotencyKey = idempotencyKey,
            )
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching {
                    r.findWithdrawalByIdempotencyKey(uid, idempotencyKey)
                }.getOrNull()
                if (reconciled != null) {
                    syncFromServer()
                    return LedgerOperationResult.Success(
                        WithdrawalExecutionResult(
                            referenceCode = reconciled.referenceCode,
                            amountCents = reconciled.amountCents,
                            feeCents = reconciled.feeCents,
                            methodName = reconciled.methodName,
                            simulatedFailure = reconciled.status == "FAILED" || reconciled.status == "REJECTED",
                        ),
                    )
                }
                return LedgerOperationResult.PendingReconciliation(
                    message = "Withdrawal status could not be confirmed yet. Refresh your wallet before retrying so this request is not duplicated.",
                    idempotencyKey = idempotencyKey,
                )
            }
            val msg = error?.message ?: "Withdrawal request rejected by server."
            if (msg.contains("insufficient", ignoreCase = true)) {
                return LedgerOperationResult.InsufficientBalance(
                    availableLabel = "$${currentCachedLedgerSnapshot().availableCashCents / 100}",
                    requiredLabel = rawAmountInput,
                    message = msg,
                )
            }
            return LedgerOperationResult.ValidationFailed(msg)
        }

        val body = rpcResult.getOrThrow()
        val status = body["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                syncFromServer()
                LedgerOperationResult.DuplicateIgnored("Duplicate withdrawal blocked by server.")
            }
            "SUCCESS" -> {
                val serverRef = body["reference_code"]?.jsonPrimitive?.contentOrNull
                    ?: return LedgerOperationResult.ValidationFailed("Server withdrawal response missing reference_code.")
                val serverAmount = body["amount_cents"]?.jsonPrimitive?.longOrNull ?: amountCents
                val serverFee = body["fee_cents"]?.jsonPrimitive?.longOrNull ?: 0L
                syncFromServer()
                LedgerOperationResult.Success(
                    WithdrawalExecutionResult(
                        referenceCode = serverRef,
                        amountCents = serverAmount,
                        feeCents = serverFee,
                        methodName = method.name,
                        simulatedFailure = false,
                    ),
                )
            }
            else -> LedgerOperationResult.ValidationFailed(
                "Server returned an unrecognized withdrawal status (${status ?: "missing"}).",
            )
        }
    }

    override suspend fun markNotificationRead(id: String) {
        val r = remote
        if (r != null && activeUserId() != null) {
            runCatching { r.markNotificationRead(id) }
        }
        local.markNotificationRead(id)
    }

    override suspend fun markAllNotificationsRead() {
        val r = remote
        val uid = activeUserId()
        if (r != null && uid != null) {
            runCatching { r.markAllNotificationsRead(uid) }
        }
        local.markAllNotificationsRead()
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        local.updateSettings(transform)
    }

    private suspend fun currentCachedLedgerSnapshot(): WalletLedgerSnapshot =
        if (database != null && remote != null) {
            val e = database.walletDao().getSnapshot()
            if (e == null) WalletLedgerSnapshot()
            else WalletLedgerSnapshot(
                availablePoints = e.availablePoints,
                lifetimePoints = e.lifetimePoints,
                pendingPoints = e.pendingPoints,
                redeemedPoints = e.redeemedPoints,
                availableCashCents = e.availableCashCents,
                pendingCashCents = e.pendingCashCents,
                lifetimeEarningsCents = e.lifetimeEarningsCents,
                totalFeesCents = e.totalFeesCents,
                completedWithdrawalsCents = e.completedWithdrawalsCents,
                pendingWithdrawalsCents = e.pendingWithdrawalsCents,
                failedWithdrawalsCents = e.failedWithdrawalsCents,
            )
        } else {
            local.walletFlow.firstOrNull()?.ledger ?: WalletLedgerSnapshot()
        }

    companion object {
        private fun drawableForCategory(category: TaskCategory): Int = when (category) {
            TaskCategory.SURVEYS -> R.drawable.img_task_survey
            TaskCategory.GAMES -> R.drawable.img_task_games
            TaskCategory.OFFERS, TaskCategory.CHALLENGES -> R.drawable.img_task_shopping
            else -> R.drawable.img_balance_reward
        }

        internal fun isUncertainOutcome(error: Throwable?): Boolean {
            if (error == null) return false
            if (error is TimeoutCancellationException ||
                error is SocketTimeoutException ||
                error is InterruptedIOException ||
                error is IOException
            ) {
                return true
            }
            val msg = error.message.orEmpty().lowercase(Locale.US)
            return msg.contains("timeout") ||
                msg.contains("timed out") ||
                msg.contains("connection reset") ||
                msg.contains("connection abort") ||
                msg.contains("unexpected end of stream") ||
                msg.contains("broken pipe")
        }

        internal fun mapEntryType(raw: String): TransactionType =
            TransactionType.entries.firstOrNull { it.name == raw.uppercase(Locale.US) } ?: TransactionType.TASK

        internal fun mapServerTransactionStatus(raw: String): TransactionStatus =
            when (raw.uppercase(Locale.US)) {
                "COMPLETED", "APPROVED", "APPROVED_SIMULATED" -> TransactionStatus.COMPLETED
                "PENDING", "UNDER_REVIEW", "IN_PROGRESS" -> TransactionStatus.PENDING
                "FAILED", "REJECTED", "REVERSED", "CANCELLED" -> TransactionStatus.FAILED
                else -> TransactionStatus.PENDING
            }

        internal fun parseIsoTimestampMillis(raw: String): Long? {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) return null
            val normalized = cleaned
                .replace(Regex("\\.(\\d{3})\\d+"), ".$1")
                .let { if (it.endsWith("+00:00")) it.removeSuffix("+00:00") + "Z" else it }
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd",
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                        isLenient = false
                    }.parse(normalized)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return null
        }
    }
}
