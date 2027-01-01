package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AmberlyDatabase
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Manages an isolated in-memory [AmberlyDatabase] and DataStore preferences file for Compose
 * Robolectric tests. Pair as the outer rule in a [org.junit.rules.RuleChain] around
 * `createComposeRule()` so the Activity, Compose tree, and ViewModelStore are torn down and all
 * in-flight Room executor tasks finish before [AmberlyDatabase.close] closes the SQLite pool.
 */
class AmberlyDatabaseTestRule(
    private val prefsPrefix: String,
) : ExternalResource() {

    lateinit var database: AmberlyDatabase
        private set
    lateinit var tempPrefsFile: File
        private set
    lateinit var repository: LocalAmberlyRepository
        private set

    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var queryExecutor: ExecutorService
    private lateinit var transactionExecutor: ExecutorService

    override fun before() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        queryExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "amberly-test-query-$prefsPrefix").apply { isDaemon = true }
        }
        transactionExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "amberly-test-tx-$prefsPrefix").apply { isDaemon = true }
        }
        database = Room.inMemoryDatabaseBuilder(
            context.applicationContext,
            AmberlyDatabase::class.java,
        )
            .allowMainThreadQueries()
            .setQueryExecutor(queryExecutor)
            .setTransactionExecutor(transactionExecutor)
            .build()
        tempPrefsFile = File(context.cacheDir, "${prefsPrefix}_${System.nanoTime()}.preferences_pb")
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { tempPrefsFile }
        repository = LocalAmberlyRepository(
            database = database,
            settingsStore = DataStoreSettingsRepository(dataStore),
        )
    }

    override fun after() {
        // Cancel DataStore IO before deleting the backing file.
        if (::dataStoreScope.isInitialized) {
            runBlocking {
                dataStoreScope.coroutineContext[Job]?.cancelAndJoin()
            }
        }
        // Drain dedicated Room executors before closing the SQLiteConnectionPool so no background
        // Room Flow query or trigger-sync task can race into SQLiteConnectionPool.throwIfClosedLocked().
        if (::queryExecutor.isInitialized) {
            drainExecutor(queryExecutor)
        }
        if (::transactionExecutor.isInitialized) {
            drainExecutor(transactionExecutor)
        }
        if (::database.isInitialized) {
            database.close()
        }
        if (::tempPrefsFile.isInitialized) {
            tempPrefsFile.delete()
        }
    }

    private fun drainExecutor(executor: ExecutorService) {
        executor.shutdown()
        if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
            executor.shutdownNow()
            executor.awaitTermination(2, TimeUnit.SECONDS)
        }
    }
}
