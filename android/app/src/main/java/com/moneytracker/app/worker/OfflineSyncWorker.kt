package com.moneytracker.app.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneytracker.app.MainActivity
import com.moneytracker.app.MoneyTrackerApp
import com.moneytracker.app.R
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
                outcome.requiresAuth -> {
                    val count = outcome.remainingCount.coerceAtLeast(
                        repository.offlineQueueStore.pendingCountFlow.value
                    )
                    postAuthRequiredNotification(applicationContext, count)
                    Result.failure()
                }
                outcome.hitTransientError -> Result.retry()
                else -> Result.success()
            }
        }.getOrElse {
            Result.retry()
        }
    }

    private fun postAuthRequiredNotification(context: Context, queuedCount: Int) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return

        createNotificationChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            AUTH_NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val entryWord = if (queuedCount == 1) "entry" else "entries"
        val text = if (queuedCount > 0) {
            "Sign in to sync $queuedCount queued $entryWord"
        } else {
            "Sign in to sync your queued entries"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bill)
            .setContentTitle("Sync paused — sign in required")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            manager.notify(AUTH_NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val WORK_NAME = "offline_tx_sync"
        const val CHANNEL_ID = "money_tracker_sync"
        private const val AUTH_NOTIFICATION_ID = 9101

        private fun createNotificationChannel(context: Context) {
            val manager = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Offline Queue Sync",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when queued offline entries require signing in to sync."
            }
            manager.createNotificationChannel(channel)
        }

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
