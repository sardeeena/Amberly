package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WalletDao {
    @Query("SELECT * FROM wallet_snapshot WHERE id = 1")
    fun observeSnapshot(): Flow<WalletSnapshotEntity?>

    @Query("SELECT * FROM wallet_snapshot WHERE id = 1")
    suspend fun getSnapshot(): WalletSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(snapshot: WalletSnapshotEntity)

    @Query("DELETE FROM wallet_snapshot")
    suspend fun deleteAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions WHERE idempotencyKey = :key")
    suspend fun countByIdempotencyKey(key: String): Int

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getByIdempotencyKey(key: String): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStrict(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(transaction: TransactionEntity): Long

    @Query("UPDATE transactions SET status = :newStatus, subtitle = :newSubtitle WHERE id = :id")
    suspend fun updateStatus(id: String, newStatus: String, newSubtitle: String)

    @Query(
        "UPDATE transactions " +
            "SET status = :newStatus, subtitle = :newSubtitle, dateLabel = :newDateLabel " +
            "WHERE id = :id"
    )
    suspend fun updateMutableFields(
        id: String,
        newStatus: String,
        newSubtitle: String,
        newDateLabel: String,
    )

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface TaskProgressDao {
    @Query("SELECT * FROM task_progress")
    fun observeAll(): Flow<List<TaskProgressEntity>>

    @Query("SELECT * FROM task_progress WHERE taskId = :taskId")
    suspend fun getById(taskId: String): TaskProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: TaskProgressEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(progress: TaskProgressEntity)

    @Query("DELETE FROM task_progress")
    suspend fun deleteAll()
}

@Dao
interface SurveyDraftDao {
    @Query("SELECT * FROM survey_drafts")
    fun observeAll(): Flow<List<SurveyDraftEntity>>

    @Query("SELECT * FROM survey_drafts WHERE taskId = :taskId")
    suspend fun getDraft(taskId: String): SurveyDraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: SurveyDraftEntity)

    @Query("DELETE FROM survey_drafts WHERE taskId = :taskId")
    suspend fun deleteDraft(taskId: String)

    @Query("DELETE FROM survey_drafts")
    suspend fun deleteAll()
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<NotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(items: List<NotificationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: NotificationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<NotificationEntity>)

    @Query("UPDATE notifications SET isUnread = 0 WHERE id = :id")
    suspend fun markRead(id: String)

    @Query("UPDATE notifications SET isUnread = 0")
    suspend fun markAllRead()

    @Query("DELETE FROM notifications")
    suspend fun deleteAll()
}

@Dao
interface RedemptionDao {
    @Query("SELECT * FROM redemptions ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<RedemptionEntity>>

    @Query("SELECT COUNT(*) FROM redemptions WHERE rewardId = :rewardId")
    suspend fun countByRewardId(rewardId: String): Int

    @Query("SELECT * FROM redemptions WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getByIdempotencyKey(key: String): RedemptionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStrict(record: RedemptionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: RedemptionEntity)

    @Query("DELETE FROM redemptions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM redemptions")
    suspend fun deleteAll()
}

@Dao
interface PendingOperationDao {
    @Query("SELECT * FROM pending_operations ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<PendingOperationEntity>>

    @Query("SELECT * FROM pending_operations WHERE userId = :userId ORDER BY createdAtMillis DESC")
    fun observeByUser(userId: String): Flow<List<PendingOperationEntity>>

    @Query("SELECT * FROM pending_operations WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getByKey(key: String): PendingOperationEntity?

    @Query(
        "SELECT * FROM pending_operations " +
            "WHERE userId = :userId AND operationType = :operationType AND targetId = :targetId " +
            "ORDER BY createdAtMillis DESC LIMIT 1"
    )
    suspend fun findLatestForTarget(userId: String, operationType: String, targetId: String): PendingOperationEntity?

    @Query("SELECT * FROM pending_operations WHERE userId = :userId ORDER BY createdAtMillis DESC")
    suspend fun listByUser(userId: String): List<PendingOperationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PendingOperationEntity)

    @Query(
        "UPDATE pending_operations " +
            "SET status = :status, errorMessage = :errorMessage, lastCheckedAtMillis = :checkedAtMillis " +
            "WHERE idempotencyKey = :key"
    )
    suspend fun updateStatus(key: String, status: String, errorMessage: String?, checkedAtMillis: Long)

    @Query("DELETE FROM pending_operations WHERE idempotencyKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM pending_operations")
    suspend fun deleteAll()
}

