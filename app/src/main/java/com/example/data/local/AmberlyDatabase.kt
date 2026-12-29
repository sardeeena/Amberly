package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WalletSnapshotEntity::class,
        TransactionEntity::class,
        TaskProgressEntity::class,
        SurveyDraftEntity::class,
        NotificationEntity::class,
        RedemptionEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AmberlyDatabase : RoomDatabase() {
    abstract fun walletDao(): WalletDao
    abstract fun transactionDao(): TransactionDao
    abstract fun taskProgressDao(): TaskProgressDao
    abstract fun surveyDraftDao(): SurveyDraftDao
    abstract fun notificationDao(): NotificationDao
    abstract fun redemptionDao(): RedemptionDao

    companion object {
        private const val DATABASE_NAME = "amberly_local_prototype.db"

        @Volatile
        private var instance: AmberlyDatabase? = null

        fun getInstance(context: Context): AmberlyDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AmberlyDatabase::class.java,
                    DATABASE_NAME,
                )
                    .fallbackToDestructiveMigration(dropAllTables = false)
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
