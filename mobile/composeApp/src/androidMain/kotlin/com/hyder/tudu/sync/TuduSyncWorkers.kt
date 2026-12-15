package com.hyder.tudu.sync

import android.content.Context
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hyder.tudu.app.AndroidKeystoreTokenStore
import com.hyder.tudu.app.AndroidPreferencesStore
import com.hyder.tudu.data.local.AndroidDatabaseFactory
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.shared.Temporal
import com.hyder.tudu.shared.sync.SyncAuthException
import com.hyder.tudu.shared.sync.SyncOrchestrator
import com.hyder.tudu.shared.sync.TuduSyncApiClient
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Background outbox push + gapless delta pull worker.
 * Uses NetworkType.CONNECTED (safe with Tailscale/VPN active on Android without blocking on unmetered/non-roaming).
 */
class TuduSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val tokenStore = AndroidKeystoreTokenStore(applicationContext)
        if (tokenStore.getBaseUrl().isNullOrBlank() || tokenStore.getApiToken().isNullOrBlank()) {
            return Result.success()
        }

        val db = AndroidDatabaseFactory.getInstance(applicationContext)
        val prefs = AndroidPreferencesStore(applicationContext)
        val api = TuduSyncApiClient(endpointProvider = tokenStore, tokenStore = tokenStore)
        return try {
            val clientId = "android-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
            val localStore = RoomSyncLocalStore(db, defaultClientId = clientId)
            val orchestrator = SyncOrchestrator(api = api, store = localStore)
            val nowUtc = System.currentTimeMillis()
            val cutoffHour = prefs.load().logicalDayCutoffHour
            val today = Temporal.computeLogicalDate(nowUtc, TimeZone.getDefault().id, cutoffHour)
            orchestrator.syncNow(todayLogicalDate = today, nowUtc = nowUtc)
            Result.success()
        } catch (_: SyncAuthException) {
            Result.failure()
        } catch (_: Exception) {
            Result.retry()
        } finally {
            api.close()
        }
    }
}

/**
 * Nightly 95-day local eviction worker enforcing the 5-check safety gate and
 * strictly bypassing sync_outbox so local pruning never sends deletes to labserver.
 */
class TuduEvictionWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = AndroidDatabaseFactory.getInstance(applicationContext)
        val prefs = AndroidPreferencesStore(applicationContext)
        return try {
            val clientId = "android-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
            val localStore = RoomSyncLocalStore(db, defaultClientId = clientId)
            val cutoffHour = prefs.load().logicalDayCutoffHour
            val today = Temporal.computeLogicalDate(System.currentTimeMillis(), TimeZone.getDefault().id, cutoffHour)
            localStore.runNightlyEviction(todayLogicalDate = today, retentionDays = 95)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object TuduWorkScheduler {
    private const val PERIODIC_SYNC_NAME = "tudu_periodic_sync"
    private const val IMMEDIATE_SYNC_NAME = "tudu_immediate_sync"
    private const val NIGHTLY_EVICTION_NAME = "tudu_nightly_eviction"

    fun scheduleBackgroundWork(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)

        val syncConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val periodicSync = PeriodicWorkRequestBuilder<TuduSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(syncConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        wm.enqueueUniquePeriodicWork(
            PERIODIC_SYNC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodicSync,
        )

        val evictionConstraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val nightlyEviction = PeriodicWorkRequestBuilder<TuduEvictionWorker>(24, TimeUnit.HOURS)
            .setConstraints(evictionConstraints)
            .build()

        wm.enqueueUniquePeriodicWork(
            NIGHTLY_EVICTION_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            nightlyEviction,
        )
    }

    fun requestImmediateSync(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val syncConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<TuduSyncWorker>()
            .setConstraints(syncConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        wm.enqueueUniqueWork(IMMEDIATE_SYNC_NAME, ExistingWorkPolicy.REPLACE, request)
    }
}
