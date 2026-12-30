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
import com.example.data.local.PendingOperationEntity
import com.example.data.local.PersistedSurveyDraft
import com.example.data.local.PersistedWalletData
import com.example.data.local.RedemptionEntity
import com.example.data.local.TaskProgressEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.WalletSnapshotEntity
import com.example.data.local.WithdrawalExecutionResult
import com.example.domain.ExactCurrencyFormatter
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
import kotlinx.coroutines.flow.flowOf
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
    data class Synced(val timestampMillis: Long, val warnings: List<String> = emptyList()) : CloudSyncStatus
    data class Error(val message: String) : CloudSyncStatus
}

object PendingOpType {
    const val TASK = "TASK"
    const val SURVEY = "SURVEY"
    const val REDEMPTION = "REDEMPTION"
    const val WITHDRAWAL = "WITHDRAWAL"
}

object PendingOpStatus {
    const val IN_FLIGHT = "IN_FLIGHT"
    const val AWAITING_SYNC = "AWAITING_SYNC"
    const val UNKNOWN_OUTCOME = "UNKNOWN_OUTCOME"
}

/**
 * Dual-mode repository with strict cloud/local separation and authoritative financial reconciliation:
 * - When Supabase is NOT configured (`remote == null`): explicit offline local Room + DataStore mode.
 * - When Supabase IS configured (`remote != null`): Supabase is the sole source of truth.
 *   * Never seeds or displays demo users, fake balances, fake transactions, or mock rewards.
 *   * Persists idempotency keys in Room (`pending_operations`) before every financial RPC.
 *   * Reconciles uncertain outcomes against the server before retrying.
 *   * Never fabricates wallet balance deltas or reports authoritative `Success` if `syncFromServer()` fails.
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
    private val _paymentMethods = MutableStateFlow<List<PaymentMethod>>(emptyList())
    private val _paymentMethodsError = MutableStateFlow<String?>(null)
    private val _platformSettings = MutableStateFlow(AppCatalogDefaults.defaultPlatformSettings)
    private val _accountStatus = MutableStateFlow("ACTIVE")
    private val _latestDeletionRequest = MutableStateFlow<AccountDeletionRequestDto?>(null)
    private val _supportTickets = MutableStateFlow<List<SupportTicketDto>>(emptyList())
    private val _syncWarnings = MutableStateFlow<List<String>>(emptyList())
    private val _syncStatus = MutableStateFlow<CloudSyncStatus>(CloudSyncStatus.Idle)
    private val _surveyIdByTaskId = mutableMapOf<String, String>()
    private val _taskProgressOverrides = MutableStateFlow<Map<String, TaskSubmissionDto>>(emptyMap())

    val rewardsFlow: StateFlow<List<RewardItem>> = _catalogRewards.asStateFlow()
    val paymentMethodsFlow: StateFlow<List<PaymentMethod>> = _paymentMethods.asStateFlow()
    val paymentMethodsErrorFlow: StateFlow<String?> = _paymentMethodsError.asStateFlow()
    val platformSettingsFlow: StateFlow<PlatformSettingsDto> = _platformSettings.asStateFlow()
    val accountStatusFlow: StateFlow<String> = _accountStatus.asStateFlow()
    val latestDeletionRequestFlow: StateFlow<AccountDeletionRequestDto?> = _latestDeletionRequest.asStateFlow()
    val supportTicketsFlow: StateFlow<List<SupportTicketDto>> = _supportTickets.asStateFlow()
    val syncWarningsFlow: StateFlow<List<String>> = _syncWarnings.asStateFlow()
    val syncStatusFlow: StateFlow<CloudSyncStatus> = _syncStatus.asStateFlow()

    val pendingOperationsFlow: Flow<List<PendingOperationEntity>> =
        database?.pendingOperationDao()?.observeAll() ?: flowOf(emptyList())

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

    suspend fun syncFromServer(pageSize: Long = 50L, offset: Long = 0L): Result<Unit> = runCatching {
        val r = remote ?: return@runCatching
        val uid = r.currentUserId() ?: return@runCatching
        val db = database ?: return@runCatching

        _syncStatus.value = CloudSyncStatus.Syncing
        try {
            val payload = r.fetchSyncPayload(uid, pageSize = pageSize, offset = offset)
            val now = clock()

            applyCatalogPayload(payload)
            _accountStatus.value = payload.profile?.accountStatus ?: "ACTIVE"
            _supportTickets.value = payload.supportTickets
            _syncWarnings.value = payload.syncWarnings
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

                // Clear pending ops that are now confirmed present in the authoritative ledger/redemptions.
                val ledgerKeys = payload.ledger.map { it.idempotencyKey }.toSet()
                val redemptionKeys = payload.redemptions.map { it.idempotencyKey }.toSet()
                val submittedTaskIds = payload.submissions.map { it.taskId }.toSet()
                val pendingOps = db.pendingOperationDao().listByUser(uid)
                pendingOps.forEach { op ->
                    val confirmed = when (op.operationType) {
                        PendingOpType.TASK -> op.idempotencyKey in ledgerKeys || op.targetId in submittedTaskIds
                        PendingOpType.SURVEY -> op.idempotencyKey in ledgerKeys
                        PendingOpType.REDEMPTION -> op.idempotencyKey in redemptionKeys || op.idempotencyKey in ledgerKeys
                        PendingOpType.WITHDRAWAL -> op.idempotencyKey in ledgerKeys
                        else -> false
                    }
                    if (confirmed) {
                        db.pendingOperationDao().deleteByKey(op.idempotencyKey)
                    }
                }
            }

            _latestDeletionRequest.value = runCatching { r.fetchLatestDeletionRequest(uid) }.getOrNull()
            _syncStatus.value = CloudSyncStatus.Synced(now, payload.syncWarnings)
        } catch (err: Throwable) {
            _syncStatus.value = CloudSyncStatus.Error(err.message ?: "Cloud sync failed")
            throw err
        }
    }

    suspend fun refreshPublicCatalog(): Result<Unit> = runCatching {
        val r = remote ?: return@runCatching
        val payload = r.fetchPublishedCatalog()
        applyCatalogPayload(payload)
        _syncWarnings.value = payload.syncWarnings
    }

    suspend fun refreshPaymentMethods(): Result<List<PaymentMethod>> = runCatching {
        val r = remote ?: return@runCatching emptyList()
        try {
            val dtos = r.fetchPaymentMethods()
            val mapped = dtos.filter { it.enabled }.sortedBy { it.sortOrder }.map { it.toDomain() }
            _paymentMethods.value = mapped
            _paymentMethodsError.value = null
            mapped
        } catch (err: Throwable) {
            val message = err.message ?: "Unable to load payment methods from server."
            _paymentMethodsError.value = message
            throw err
        }
    }

    private fun applyCatalogPayload(payload: ServerSyncPayload) {
        payload.platformSettings?.let { _platformSettings.value = it }

        val pmWarning = payload.syncWarnings.firstOrNull { it.startsWith("Payment methods:") }
        if (payload.paymentMethods.isNotEmpty()) {
            _paymentMethods.value = payload.paymentMethods
                .filter { it.enabled }
                .sortedBy { it.sortOrder }
                .map { it.toDomain() }
            _paymentMethodsError.value = null
        } else if (pmWarning != null) {
            _paymentMethodsError.value = pmWarning
        } else {
            _paymentMethods.value = emptyList()
            _paymentMethodsError.value = null
        }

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

    /**
     * Reconciles all persisted pending operations against Supabase and refreshes the wallet snapshot.
     * Returns the count of pending operations that were resolved and removed.
     */
    suspend fun reconcilePendingOperations(): Result<Int> = runCatching {
        val r = remote ?: return@runCatching 0
        val uid = r.currentUserId() ?: return@runCatching 0
        val db = database ?: return@runCatching 0
        val ops = db.pendingOperationDao().listByUser(uid)
        if (ops.isEmpty()) {
            syncFromServer().getOrThrow()
            return@runCatching 0
        }

        var resolvedCount = 0
        val now = clock()
        for (op in ops) {
            val found = when (op.operationType) {
                PendingOpType.TASK, PendingOpType.SURVEY ->
                    r.findLedgerEntryByIdempotencyKey(uid, op.idempotencyKey) != null
                PendingOpType.REDEMPTION ->
                    r.findRedemptionByIdempotencyKey(uid, op.idempotencyKey) != null
                PendingOpType.WITHDRAWAL ->
                    r.findWithdrawalByIdempotencyKey(uid, op.idempotencyKey) != null
                else -> false
            }
            if (found) {
                resolvedCount++
                db.pendingOperationDao().updateStatus(
                    key = op.idempotencyKey,
                    status = PendingOpStatus.AWAITING_SYNC,
                    errorMessage = null,
                    checkedAtMillis = now,
                )
            } else {
                db.pendingOperationDao().updateStatus(
                    key = op.idempotencyKey,
                    status = op.status,
                    errorMessage = op.errorMessage ?: "Awaiting server confirmation",
                    checkedAtMillis = now,
                )
            }
        }

        syncFromServer().getOrThrow()
        for (op in ops) {
            val stillThere = db.pendingOperationDao().getByKey(op.idempotencyKey)
            if (stillThere != null && stillThere.status == PendingOpStatus.AWAITING_SYNC) {
                db.pendingOperationDao().deleteByKey(op.idempotencyKey)
            }
        }
        resolvedCount
    }

    suspend fun getActivePendingWithdrawal(userId: String? = activeUserId()): PendingOperationEntity? {
        val uid = userId ?: return null
        val db = database ?: return null
        return db.pendingOperationDao()
            .listByUser(uid)
            .firstOrNull { it.operationType == PendingOpType.WITHDRAWAL }
    }

    suspend fun clearPendingWithdrawalIfUnconfirmed(idempotencyKey: String) {
        val db = database ?: return
        val op = db.pendingOperationDao().getByKey(idempotencyKey) ?: return
        if (op.status != PendingOpStatus.AWAITING_SYNC) {
            db.pendingOperationDao().deleteByKey(idempotencyKey)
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
        ticketId
    }

    suspend fun refreshMySupportTickets(limit: Long = 30L, offset: Long = 0L): Result<List<SupportTicketDto>> =
        runCatching {
            val r = remote ?: return@runCatching emptyList()
            val uid = r.currentUserId() ?: return@runCatching emptyList()
            val tickets = r.fetchMySupportTickets(uid, limit = limit, offset = offset)
            _supportTickets.value = tickets
            tickets
        }

    suspend fun fetchMyTicketMessages(ticketId: String): Result<List<SupportMessageDto>> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        if (r.currentUserId() == null) error("Sign in to view ticket messages.")
        r.fetchMyTicketMessages(ticketId)
    }

    suspend fun fetchSupportAttachments(ticketId: String): Result<List<SupportAttachmentDto>> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        if (r.currentUserId() == null) error("Sign in to view attachments.")
        r.fetchSupportAttachments(ticketId)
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
        if (ticketId.isNotBlank()) "Deletion request logged (ticket #${ticketId.take(8)}). Your account is restricted pending completion."
        else "Deletion request logged. Your account is restricted pending completion."
    }

    suspend fun executeAccountDeletion(
        confirmPhrase: String,
        reason: String,
    ): Result<AccountDeletionRequestDto> = runCatching {
        val r = remote ?: error("Supabase is not configured.")
        val uid = r.currentUserId() ?: error("Sign in to delete your account.")
        val resp = r.callDeleteAccountEdgeFunction(
            confirmPhrase = confirmPhrase.trim(),
            reason = reason.trim().ifBlank { "User requested account deletion" },
        )
        val status = resp["status"]?.jsonPrimitive?.contentOrNull ?: "REQUESTED"
        val dto = AccountDeletionRequestDto(
            id = resp["request_id"]?.jsonPrimitive?.contentOrNull,
            userId = uid,
            status = status,
            reason = reason.trim(),
            errorMessage = resp["error"]?.jsonPrimitive?.contentOrNull,
            requestedAt = resp["requested_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            completedAt = resp["completed_at"]?.jsonPrimitive?.contentOrNull,
        )
        _latestDeletionRequest.value = dto
        if (status != "COMPLETED") {
            _accountStatus.value = "RESTRICTED"
        }
        dto
    }

    suspend fun syncPushToken(token: String, appVersion: String): Result<Unit> = runCatching {
        val r = remote ?: return@runCatching
        val uid = r.currentUserId() ?: return@runCatching
        if (token.isBlank()) return@runCatching
        r.upsertDeviceToken(uid, token, appVersion)
    }

    suspend fun deactivatePushToken(token: String?): Result<Unit> = runCatching {
        val r = remote ?: return@runCatching
        val uid = r.currentUserId() ?: return@runCatching
        r.deactivateDeviceToken(uid, token)
    }

    fun observeUserRealtimeUpdates(): Flow<String> {
        val r = remote ?: return emptyFlow()
        val uid = r.currentUserId() ?: return emptyFlow()
        return r.observeUserRealtimeTables(uid)
    }

    suspend fun stopRealtimeUpdates() {
        remote?.unsubscribeRealtime()
    }

    suspend fun submitSurveyResponse(
        taskId: String,
        answers: SurveyDraftAnswers,
    ): LedgerOperationResult<WalletLedgerSnapshot> {
        val r = remote ?: return local.completeTask(taskId)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to submit surveys.",
        )
        val surveyId = _surveyIdByTaskId[taskId] ?: return completeTask(taskId)

        val existingOp = database?.pendingOperationDao()?.findLatestForTarget(uid, PendingOpType.SURVEY, surveyId)
        val idempotencyKey = existingOp?.idempotencyKey ?: "survey_${uid}_$surveyId"

        // Reconcile first if a previous attempt had an uncertain or awaiting-sync outcome.
        if (existingOp != null) {
            val reconciled = runCatching { r.findLedgerEntryByIdempotencyKey(uid, idempotencyKey) }.getOrNull()
            if (reconciled != null) {
                return finishLedgerSyncOrPending(
                    idempotencyKey = idempotencyKey,
                    pendingMessage = "Survey submission confirmed on server, but wallet sync failed. Refresh to update your balance.",
                )
            }
        }

        persistPendingOp(
            idempotencyKey = idempotencyKey,
            userId = uid,
            operationType = PendingOpType.SURVEY,
            targetId = surveyId,
            status = PendingOpStatus.IN_FLIGHT,
        )

        val answersJson = buildJsonObject {
            answers.singleAnswers.forEach { (q, v) -> put(q, JsonPrimitive(v)) }
            answers.multiAnswers.forEach { (q, list) -> put(q, JsonArray(list.map { JsonPrimitive(it) })) }
            answers.ratingAnswers.forEach { (q, v) -> put(q, JsonPrimitive(v)) }
            answers.textAnswers.forEach { (q, v) -> put(q, JsonPrimitive(v)) }
        }
        val rpcResult = runCatching {
            r.callSubmitSurveyAtomic(surveyId = surveyId, answers = answersJson, idempotencyKey = idempotencyKey)
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching { r.findLedgerEntryByIdempotencyKey(uid, idempotencyKey) }.getOrNull()
                if (reconciled != null) {
                    clearSurveyDraft(taskId)
                    return finishLedgerSyncOrPending(
                        idempotencyKey = idempotencyKey,
                        pendingMessage = "Survey confirmed on server, but wallet sync failed. Refresh to view updated balance.",
                    )
                }
                updatePendingOp(idempotencyKey, PendingOpStatus.UNKNOWN_OUTCOME, error?.message)
                return LedgerOperationResult.PendingReconciliation(
                    message = "Connection timed out before survey confirmation. Refresh to verify status before retrying.",
                    idempotencyKey = idempotencyKey,
                )
            }
            deletePendingOp(idempotencyKey)
            return LedgerOperationResult.ValidationFailed(error?.message ?: "Unable to submit survey response.")
        }

        val status = rpcResult.getOrThrow()["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                val syncResult = syncFromServer()
                if (syncResult.isSuccess) {
                    deletePendingOp(idempotencyKey)
                    LedgerOperationResult.DuplicateIgnored("Survey response already submitted.")
                } else {
                    updatePendingOp(idempotencyKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
                    LedgerOperationResult.PendingReconciliation(
                        message = "Survey was already submitted, but wallet sync failed. Refresh to update your balance.",
                        idempotencyKey = idempotencyKey,
                    )
                }
            }
            "SUBMITTED" -> {
                clearSurveyDraft(taskId)
                finishLedgerSyncOrPending(
                    idempotencyKey = idempotencyKey,
                    pendingMessage = "Survey submitted on server, but wallet sync failed. Refresh to confirm your balance.",
                )
            }
            else -> {
                deletePendingOp(idempotencyKey)
                LedgerOperationResult.ValidationFailed("Unexpected survey status: ${status ?: "missing"}")
            }
        }
    }

    override suspend fun ensureSeeded() {
        if (remote != null) return
        local.ensureSeeded()
    }

    override suspend fun clearUserCache() {
        _accountStatus.value = "ACTIVE"
        _latestDeletionRequest.value = null
        _supportTickets.value = emptyList()
        _syncWarnings.value = emptyList()
        _taskProgressOverrides.value = emptyMap()
        _paymentMethodsError.value = null
        _syncStatus.value = CloudSyncStatus.Idle
        remote?.unsubscribeRealtime()
        database?.pendingOperationDao()?.deleteAll()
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

        val existingOp = database?.pendingOperationDao()?.findLatestForTarget(uid, PendingOpType.TASK, taskId)
        val idempotencyKey = existingOp?.idempotencyKey ?: "task_${uid}_$taskId"

        if (existingOp != null) {
            val reconciled = runCatching { r.findLedgerEntryByIdempotencyKey(uid, idempotencyKey) }.getOrNull()
            if (reconciled != null) {
                return finishLedgerSyncOrPending(
                    idempotencyKey = idempotencyKey,
                    pendingMessage = "Task credit confirmed on server, but wallet sync failed. Refresh to view your updated balance.",
                )
            }
        }

        persistPendingOp(
            idempotencyKey = idempotencyKey,
            userId = uid,
            operationType = PendingOpType.TASK,
            targetId = taskId,
            status = PendingOpStatus.IN_FLIGHT,
        )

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
                    return finishLedgerSyncOrPending(
                        idempotencyKey = idempotencyKey,
                        pendingMessage = "Task credit confirmed on server, but wallet sync failed. Refresh to view your updated balance.",
                    )
                }
                updatePendingOp(idempotencyKey, PendingOpStatus.UNKNOWN_OUTCOME, error?.message)
                return LedgerOperationResult.PendingReconciliation(
                    message = "Connection timed out before confirmation. Refresh your wallet to verify whether this task was already credited before retrying.",
                    idempotencyKey = idempotencyKey,
                )
            }
            deletePendingOp(idempotencyKey)
            return LedgerOperationResult.ValidationFailed(
                error?.message ?: "Unable to verify task completion on server.",
            )
        }

        val body = rpcResult.getOrThrow()
        val status = body["status"]?.jsonPrimitive?.contentOrNull
        return when (status) {
            "DUPLICATE_IGNORED" -> {
                val syncResult = syncFromServer()
                if (syncResult.isSuccess) {
                    deletePendingOp(idempotencyKey)
                    LedgerOperationResult.DuplicateIgnored("Task reward already credited on server.")
                } else {
                    updatePendingOp(idempotencyKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
                    LedgerOperationResult.PendingReconciliation(
                        message = "Task was already credited on server, but wallet sync failed. Refresh to update your balance.",
                        idempotencyKey = idempotencyKey,
                    )
                }
            }
            "SUCCESS" -> finishLedgerSyncOrPending(
                idempotencyKey = idempotencyKey,
                pendingMessage = "Task reward recorded on server, but wallet sync failed. Refresh your wallet to view the authoritative balance.",
            )
            else -> {
                deletePendingOp(idempotencyKey)
                LedgerOperationResult.ValidationFailed(
                    "Server returned an unrecognized task status (${status ?: "missing"}).",
                )
            }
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

        val existingOp = database?.pendingOperationDao()?.findLatestForTarget(uid, PendingOpType.REDEMPTION, rewardId)
        val resolvedKey = existingOp?.idempotencyKey ?: idempotencyKey

        if (existingOp != null) {
            val reconciled = runCatching { r.findRedemptionByIdempotencyKey(uid, resolvedKey) }.getOrNull()
            if (reconciled != null) {
                return finishRedemptionSyncOrPending(resolvedKey, rewardId, reconciled)
            }
        }

        persistPendingOp(
            idempotencyKey = resolvedKey,
            userId = uid,
            operationType = PendingOpType.REDEMPTION,
            targetId = rewardId,
            status = PendingOpStatus.IN_FLIGHT,
        )

        val rpcResult = runCatching {
            r.callRedeemRewardAtomic(rewardId = rewardId, idempotencyKey = resolvedKey)
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching {
                    r.findRedemptionByIdempotencyKey(uid, resolvedKey)
                }.getOrNull()
                if (reconciled != null) {
                    return finishRedemptionSyncOrPending(resolvedKey, rewardId, reconciled)
                }
                updatePendingOp(resolvedKey, PendingOpStatus.UNKNOWN_OUTCOME, error?.message)
                return LedgerOperationResult.PendingReconciliation(
                    message = "Redemption status could not be confirmed yet. Refresh your wallet before trying again.",
                    idempotencyKey = resolvedKey,
                )
            }
            deletePendingOp(resolvedKey)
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
                val syncResult = syncFromServer()
                if (syncResult.isSuccess) {
                    deletePendingOp(resolvedKey)
                    LedgerOperationResult.DuplicateIgnored("Duplicate redemption blocked by server.")
                } else {
                    updatePendingOp(resolvedKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
                    LedgerOperationResult.PendingReconciliation(
                        message = "Redemption already exists on server, but wallet sync failed. Refresh to update your balance.",
                        idempotencyKey = resolvedKey,
                    )
                }
            }
            "SUCCESS" -> {
                val syncResult = syncFromServer()
                if (syncResult.isFailure) {
                    updatePendingOp(resolvedKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
                    return LedgerOperationResult.PendingReconciliation(
                        message = "Redemption recorded on server, but wallet sync failed. Refresh to confirm your balance.",
                        idempotencyKey = resolvedKey,
                    )
                }
                deletePendingOp(resolvedKey)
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
            else -> {
                deletePendingOp(resolvedKey)
                LedgerOperationResult.ValidationFailed(
                    "Server returned an unrecognized redemption status (${status ?: "missing"}).",
                )
            }
        }
    }

    override suspend fun submitWithdrawal(
        method: PaymentMethod,
        rawAmountInput: String,
        idempotencyKey: String,
    ): LedgerOperationResult<WithdrawalExecutionResult> {
        val r = remote ?: return local.submitWithdrawal(method, rawAmountInput, idempotencyKey)
        val uid = r.currentUserId() ?: return LedgerOperationResult.ValidationFailed(
            "Sign in to your Amberly account to submit a withdrawal request.",
        )

        if (!method.enabled) {
            return LedgerOperationResult.ValidationFailed(
                "${method.name} is currently unavailable for withdrawals.",
            )
        }

        val amountCents = FinancialCalculator.parseUsdToCents(rawAmountInput)
            ?: return LedgerOperationResult.ValidationFailed("Enter a valid positive amount.")

        val existingByKey = database?.pendingOperationDao()?.getByKey(idempotencyKey)
        val resolvedKey = existingByKey?.idempotencyKey ?: idempotencyKey

        if (existingByKey != null) {
            val reconciled = runCatching { r.findWithdrawalByIdempotencyKey(uid, resolvedKey) }.getOrNull()
            if (reconciled != null) {
                return finishWithdrawalSyncOrPending(resolvedKey, reconciled)
            }
        }

        persistPendingOp(
            idempotencyKey = resolvedKey,
            userId = uid,
            operationType = PendingOpType.WITHDRAWAL,
            targetId = method.id,
            amountCents = amountCents,
            methodId = method.id,
            status = PendingOpStatus.IN_FLIGHT,
        )

        val rpcResult = runCatching {
            r.callRequestWithdrawalAtomic(
                methodId = method.id,
                methodName = method.name,
                amountCents = amountCents,
                idempotencyKey = resolvedKey,
            )
        }
        if (rpcResult.isFailure) {
            val error = rpcResult.exceptionOrNull()
            if (isUncertainOutcome(error)) {
                val reconciled = runCatching {
                    r.findWithdrawalByIdempotencyKey(uid, resolvedKey)
                }.getOrNull()
                if (reconciled != null) {
                    return finishWithdrawalSyncOrPending(resolvedKey, reconciled)
                }
                updatePendingOp(resolvedKey, PendingOpStatus.UNKNOWN_OUTCOME, error?.message)
                return LedgerOperationResult.PendingReconciliation(
                    message = "Withdrawal status could not be confirmed yet. Refresh & reconcile before retrying so this request is not duplicated.",
                    idempotencyKey = resolvedKey,
                )
            }
            deletePendingOp(resolvedKey)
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
                val syncResult = syncFromServer()
                if (syncResult.isSuccess) {
                    deletePendingOp(resolvedKey)
                    LedgerOperationResult.DuplicateIgnored("Duplicate withdrawal blocked by server.")
                } else {
                    updatePendingOp(resolvedKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
                    LedgerOperationResult.PendingReconciliation(
                        message = "Withdrawal already exists on server, but wallet sync failed. Refresh to update your balance.",
                        idempotencyKey = resolvedKey,
                    )
                }
            }
            "SUCCESS" -> {
                val serverRef = body["reference_code"]?.jsonPrimitive?.contentOrNull
                    ?: return LedgerOperationResult.ValidationFailed("Server withdrawal response missing reference_code.")
                val serverAmount = body["amount_cents"]?.jsonPrimitive?.longOrNull ?: amountCents
                val serverFee = body["fee_cents"]?.jsonPrimitive?.longOrNull ?: 0L
                val syncResult = syncFromServer()
                if (syncResult.isFailure) {
                    updatePendingOp(resolvedKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
                    return LedgerOperationResult.PendingReconciliation(
                        message = "Withdrawal $serverRef recorded on server, but wallet sync failed. Refresh to verify your balance.",
                        idempotencyKey = resolvedKey,
                    )
                }
                deletePendingOp(resolvedKey)
                LedgerOperationResult.Success(
                    WithdrawalExecutionResult(
                        referenceCode = serverRef,
                        amountCents = serverAmount,
                        feeCents = serverFee,
                        methodName = method.name,
                        rejectedByServer = false,
                    ),
                )
            }
            else -> {
                deletePendingOp(resolvedKey)
                LedgerOperationResult.ValidationFailed(
                    "Server returned an unrecognized withdrawal status (${status ?: "missing"}).",
                )
            }
        }
    }

    private suspend fun finishLedgerSyncOrPending(
        idempotencyKey: String,
        pendingMessage: String,
    ): LedgerOperationResult<WalletLedgerSnapshot> {
        val syncResult = syncFromServer()
        if (syncResult.isFailure) {
            updatePendingOp(idempotencyKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
            return LedgerOperationResult.PendingReconciliation(
                message = pendingMessage,
                idempotencyKey = idempotencyKey,
            )
        }
        deletePendingOp(idempotencyKey)
        return LedgerOperationResult.Success(currentCachedLedgerSnapshot())
    }

    private suspend fun finishRedemptionSyncOrPending(
        idempotencyKey: String,
        rewardId: String,
        reconciled: RewardRedemptionDto,
    ): LedgerOperationResult<RewardRedemptionRecord> {
        val syncResult = syncFromServer()
        if (syncResult.isFailure) {
            updatePendingOp(idempotencyKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
            return LedgerOperationResult.PendingReconciliation(
                message = "Redemption confirmed on server, but wallet sync failed. Refresh to view your updated balance.",
                idempotencyKey = idempotencyKey,
            )
        }
        deletePendingOp(idempotencyKey)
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

    private suspend fun finishWithdrawalSyncOrPending(
        idempotencyKey: String,
        reconciled: WithdrawalRequestDto,
    ): LedgerOperationResult<WithdrawalExecutionResult> {
        val syncResult = syncFromServer()
        if (syncResult.isFailure) {
            updatePendingOp(idempotencyKey, PendingOpStatus.AWAITING_SYNC, syncResult.exceptionOrNull()?.message)
            return LedgerOperationResult.PendingReconciliation(
                message = "Withdrawal ${reconciled.referenceCode} confirmed on server, but wallet sync failed. Refresh to view your updated balance.",
                idempotencyKey = idempotencyKey,
            )
        }
        deletePendingOp(idempotencyKey)
        return LedgerOperationResult.Success(
            WithdrawalExecutionResult(
                referenceCode = reconciled.referenceCode,
                amountCents = reconciled.amountCents,
                feeCents = reconciled.feeCents,
                methodName = reconciled.methodName,
                rejectedByServer = reconciled.status == "FAILED" || reconciled.status == "REJECTED",
            ),
        )
    }

    private suspend fun persistPendingOp(
        idempotencyKey: String,
        userId: String,
        operationType: String,
        targetId: String,
        amountCents: Long = 0L,
        methodId: String? = null,
        status: String,
    ) {
        val dao = database?.pendingOperationDao() ?: return
        val now = clock()
        dao.upsert(
            PendingOperationEntity(
                idempotencyKey = idempotencyKey,
                userId = userId,
                operationType = operationType,
                targetId = targetId,
                amountCents = amountCents,
                methodId = methodId,
                status = status,
                errorMessage = null,
                createdAtMillis = now,
                lastCheckedAtMillis = now,
            ),
        )
    }

    private suspend fun updatePendingOp(key: String, status: String, errorMessage: String?) {
        database?.pendingOperationDao()?.updateStatus(key, status, errorMessage, clock())
    }

    private suspend fun deletePendingOp(key: String) {
        database?.pendingOperationDao()?.deleteByKey(key)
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
        internal fun PaymentMethodDto.toDomain(): PaymentMethod {
            val computedFeeLabel = when {
                flatFeeCents > 0L -> "${ExactCurrencyFormatter.formatCents(flatFeeCents, com.example.data.AppCurrency.USD)} flat fee"
                underThresholdCents > 0L && underThresholdFeeCents > 0L ->
                    "No fee above ${ExactCurrencyFormatter.formatCents(underThresholdCents, com.example.data.AppCurrency.USD)} (${ExactCurrencyFormatter.formatCents(underThresholdFeeCents, com.example.data.AppCurrency.USD)} under)"
                else -> "No fee"
            }
            return PaymentMethod(
                id = id,
                name = displayName,
                description = description,
                processingTime = processingTime,
                feeLabel = computedFeeLabel,
                flatFeeCents = flatFeeCents,
                underThresholdCents = underThresholdCents,
                underThresholdFeeCents = underThresholdFeeCents,
                minWithdrawalCents = minWithdrawalCents,
                maxWithdrawalCents = maxWithdrawalCents,
                iconKey = iconKey,
                currency = currency,
                enabled = enabled,
            )
        }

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
