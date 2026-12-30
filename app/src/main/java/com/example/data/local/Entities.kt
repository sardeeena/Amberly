package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "wallet_snapshot")
data class WalletSnapshotEntity(
    @PrimaryKey val id: Int = 1,
    val availablePoints: Int,
    val lifetimePoints: Int,
    val pendingPoints: Int,
    val redeemedPoints: Int,
    val availableCashCents: Long,
    val pendingCashCents: Long,
    val lifetimeEarningsCents: Long,
    val totalFeesCents: Long,
    val completedWithdrawalsCents: Long,
    val pendingWithdrawalsCents: Long,
    val failedWithdrawalsCents: Long,
    val completedTasksCount: Int,
    val completedSurveysCount: Int,
    val streakDays: Int,
    val withdrawalSequence: Long = 1L,
)

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["idempotencyKey"], unique = true)],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val title: String,
    val subtitle: String,
    val dateLabel: String,
    val amountCents: Long,
    val feeCents: Long,
    val pointsDelta: Int,
    val type: String,
    val status: String,
    val createdAtMillis: Long,
)

@Entity(tableName = "task_progress")
data class TaskProgressEntity(
    @PrimaryKey val taskId: String,
    val lifecycleStatus: String,
    val progressPercent: Float,
    val rewardCredited: Boolean,
    val updatedAtMillis: Long,
)

@Entity(tableName = "survey_drafts")
data class SurveyDraftEntity(
    @PrimaryKey val taskId: String,
    val currentStepIndex: Int,
    val answersJson: String,
    val updatedAtMillis: Long,
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val category: String,
    val title: String,
    val description: String,
    val timestampLabel: String,
    val isUnread: Boolean,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "redemptions",
    indices = [Index(value = ["idempotencyKey"], unique = true)],
)
data class RedemptionEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val rewardId: String,
    val title: String,
    val provider: String,
    val pointsSpent: Int,
    val cashConvertedCents: Long,
    val dateLabel: String,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "pending_operations",
    indices = [Index(value = ["userId", "operationType", "targetId"])],
)
data class PendingOperationEntity(
    @PrimaryKey val idempotencyKey: String,
    val userId: String,
    val operationType: String,
    val targetId: String,
    val amountCents: Long = 0L,
    val methodId: String? = null,
    val status: String,
    val errorMessage: String? = null,
    val createdAtMillis: Long,
    val lastCheckedAtMillis: Long,
)

