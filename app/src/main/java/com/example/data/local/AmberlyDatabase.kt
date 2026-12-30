package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WalletSnapshotEntity::class,
        TransactionEntity::class,
        TaskProgressEntity::class,
        SurveyDraftEntity::class,
        NotificationEntity::class,
        RedemptionEntity::class,
        PendingOperationEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AmberlyDatabase : RoomDatabase() {
    abstract fun walletDao(): WalletDao
    abstract fun transactionDao(): TransactionDao
    abstract fun taskProgressDao(): TaskProgressDao
    abstract fun surveyDraftDao(): SurveyDraftDao
    abstract fun notificationDao(): NotificationDao
    abstract fun redemptionDao(): RedemptionDao
    abstract fun pendingOperationDao(): PendingOperationDao

    companion object {
        private const val DATABASE_NAME = "amberly_local_prototype.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_operations` (
                        `idempotencyKey` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `operationType` TEXT NOT NULL,
                        `targetId` TEXT NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        `methodId` TEXT,
                        `status` TEXT NOT NULL,
                        `errorMessage` TEXT,
                        `createdAtMillis` INTEGER NOT NULL,
                        `lastCheckedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`idempotencyKey`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pending_operations_userId_operationType_targetId` " +
                        "ON `pending_operations` (`userId`, `operationType`, `targetId`)",
                )
            }
        }

        @Volatile
        private var instance: AmberlyDatabase? = null

        fun getInstance(context: Context): AmberlyDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AmberlyDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }

        /** Creates an isolated in-memory database for deterministic unit & integration tests. */
        fun createInMemory(context: Context): AmberlyDatabase =
            Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                AmberlyDatabase::class.java,
            )
                .allowMainThreadQueries()
                .build()
    }
}

