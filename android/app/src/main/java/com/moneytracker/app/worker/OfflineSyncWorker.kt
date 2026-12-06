package com.moneytracker.app.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneytracker.app.MoneyTrackerApp
import com.moneytracker.app.data.local.BillReminderStore
import com.moneytracker.app.data.local.OfflineQueueStore
import com.moneytracker.app.data.local.SessionStore
import com.moneytracker.app.data.local.WidgetSnapshotStore
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.data.repository.MoneyRepository
import java.util.concurrent.TimeUnit

class OfflineSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = (applicationContext as? MoneyTrackerApp)?.container?.repository
            ?: run {
                val sessionStore = SessionStore(applicationContext)
                val widgetStore = WidgetSnapshotStore(applicationContext)
                val supabase = SupabaseClient(sessionStore)
                MoneyRepository(
                    context = applicationContext,
                    sessionStore = sessionStore,
                    widgetSnapshotStore = widgetStore,
                    supabase = supabase,
                    offlineQueueStore = OfflineQueueStore(applicationContext),
                    billReminderStore = BillReminderStore(applicationContext)
                )
            }

        return runCatching {
            val outcome = repository.syncOfflineQueue()
            when {
                outcome.requiresAuth -> Result.retry()
                outcome.hitTransientError -> Result.retry()
                else -> Result.success()
            }
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "offline_tx_sync"

        fun enqueueSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<OfflineSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }
}
