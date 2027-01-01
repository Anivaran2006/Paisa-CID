package com.paisacid.app

import android.app.Application
import android.content.Context
import androidx.work.*
import com.paisacid.app.core.database.CaseDatabase
import com.paisacid.app.core.network.AuthClient
import com.paisacid.app.core.network.CloudClient
import com.paisacid.app.core.network.CloudError
import com.paisacid.app.core.network.DeviceAccount
import com.paisacid.app.core.network.SupabasePayments
import com.paisacid.app.data.LedgerRepository
import com.paisacid.app.data.SplitRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.IOException
import java.util.concurrent.TimeUnit

class CasebookApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val graph by lazy { scope.async { Services(this@CasebookApp) } }
}

enum class SyncState { WAITING, ACTIVE, SYNCED, RETRYING, FAILED }

class Services(private val context: Context) {
    val auth = AuthClient(context)
    val device = DeviceAccount(context)
    val cloud = CloudClient(auth)
    internal val requests = if (auth.configured) SupabasePayments(auth) else null
    private val database = CaseDatabase.open(context)
    val repo = LedgerRepository(database)
    val splits = SplitRepository(database)
    val prefs = context.getSharedPreferences("casebook", Context.MODE_PRIVATE)
    private val jobs by lazy { WorkManager.getInstance(context) }
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private val states = MutableStateFlow<Map<String, SyncState>>(emptyMap())

    fun status(owner: String) = states.map { it[owner] ?: SyncState.WAITING }.distinctUntilChanged()
    fun mark(owner: String, state: SyncState) = states.update { it + (owner to state) }

    fun schedule(owner: String) {
        if (owner == LedgerRepository.LOCAL) return
        val periodic = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
            .setConstraints(network).setInputData(workDataOf("owner" to owner))
            .addTag("ledger-$owner").build()
        jobs.enqueueUniquePeriodicWork("periodic-$owner", ExistingPeriodicWorkPolicy.KEEP, periodic)
        syncNow(owner)
    }

    fun syncNow(owner: String) {
        if (owner == LedgerRepository.LOCAL || auth.session.value?.id != owner) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network).setInputData(workDataOf("owner" to owner))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag("ledger-$owner").build()
        jobs.enqueueUniqueWork("sync-$owner", ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(owner: String) {
        jobs.cancelAllWorkByTag("ledger-$owner")
        states.update { it - owner }
    }
}

class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val services = (applicationContext as CasebookApp).graph.await()
        val owner = inputData.getString("owner") ?: return Result.failure()
        fun authorized() = services.auth.session.value?.let { it.id == owner && !it.recovering } == true
        if (!authorized()) return Result.success()
        services.mark(owner, SyncState.ACTIVE)
        return try {
            services.repo.sync(owner, services.cloud)
            services.mark(owner, SyncState.SYNCED)
            Result.success()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            if (!authorized()) return Result.success()
            val transient = e is IOException && (e !is CloudError || e.status in setOf(0, 408, 429) || e.status >= 500)
            val retry = transient && runAttemptCount < 7
            services.mark(owner, if (retry) SyncState.RETRYING else SyncState.FAILED)
            if (retry) Result.retry() else Result.failure()
        }
    }
}
