package com.moneytracker.app.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneytracker.app.MainActivity
import com.moneytracker.app.MoneyTrackerApp
import com.moneytracker.app.R
import com.moneytracker.app.data.local.BillReminderStore
import com.moneytracker.app.data.local.OfflineQueueStore
import com.moneytracker.app.data.local.SessionStore
import com.moneytracker.app.data.local.WidgetSnapshotStore
import com.moneytracker.app.data.model.BillReminderSettings
import com.moneytracker.app.data.model.UpcomingBillReminder
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.data.repository.MoneyRepository
import com.moneytracker.app.domain.FinanceMath
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.concurrent.TimeUnit

class BillReminderWorker(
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

        val settings = repository.billReminderStore.getSettings()
        if (!settings.enabled) {
            return Result.success()
        }

        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) {
            return Result.success()
        }

        val session = repository.sessionStore.getSession() ?: return Result.success()
        val userId = session.user.id

        return runCatching {
            val today = LocalDate.now()
            val todayYmd = today.format(FinanceMath.ISO_DATE)
            val currentYm = YearMonth.of(today.year, today.monthValue)
            val lookbackStart = currentYm.minusMonths(2).atDay(1).format(FinanceMath.ISO_DATE)
            val monthStart = currentYm.atDay(1).format(FinanceMath.ISO_DATE)
            val monthEnd = currentYm.atEndOfMonth().format(FinanceMath.ISO_DATE)

            val (recurring, paymentMethods, recentExpenses, variableBillMonths) = coroutineScope {
                val recDef = async { repository.supabase.getRecurring(userId, activeOnly = true) }
                val pmDef = async { repository.supabase.getPaymentMethods(userId) }
                val expDef = async {
                    repository.supabase.getExpenses(
                        userId = userId,
                        startDate = lookbackStart,
                        endDate = monthEnd
                    )
                }
                val vbmDef = async {
                    runCatching {
                        repository.supabase.getVariableBillMonths(userId, today.year, today.monthValue)
                    }.getOrDefault(emptyList())
                }
                BillReminderFetchBundle(
                    recurring = recDef.await(),
                    paymentMethods = pmDef.await(),
                    expenses = expDef.await(),
                    variableBillMonths = vbmDef.await()
                )
            }

            val monthExpenses = recentExpenses.filter {
                val d = it.expenseDate.take(10)
                d >= monthStart && d <= monthEnd
            }

            val reminders = FinanceMath.computeUpcomingBillReminders(
                recurring = recurring,
                paymentMethods = paymentMethods,
                monthExpenses = monthExpenses,
                allExpenses = recentExpenses,
                variableBillMonths = variableBillMonths,
                today = today,
                leadDays = settings.leadDays,
                includeFlexible = settings.includeFlexible
            )

            createNotificationChannel(applicationContext)
            val notificationManager = NotificationManagerCompat.from(applicationContext)

            for (reminder in reminders) {
                if (repository.billReminderStore.wasNotifiedOnDate(reminder.id, todayYmd)) {
                    continue
                }
                postReminderNotification(notificationManager, reminder)
                repository.billReminderStore.markNotified(reminder.id, todayYmd)
            }

            repository.billReminderStore.pruneNotifiedBefore(
                today.minusDays(7).format(FinanceMath.ISO_DATE)
            )
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    private fun postReminderNotification(
        notificationManager: NotificationManagerCompat,
        reminder: UpcomingBillReminder
    ) {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            reminder.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dueText = when {
            reminder.daysUntilDue < 0 -> "Past due (${reminder.dueDateYmd})"
            reminder.daysUntilDue == 0 -> "Due today"
            reminder.daysUntilDue == 1 -> "Due tomorrow"
            else -> "Due in ${reminder.daysUntilDue} days (${reminder.dueDateYmd})"
        }
        val amountText = if (reminder.amount > 0.0) {
            " · ${FinanceMath.formatPhpCurrency(reminder.amount)}"
        } else {
            ""
        }
        val contentTitle = when (reminder.kind) {
            "credit_card_due" -> "Card Payment Due: ${reminder.title}"
            "variable_bill" -> "Variable Bill Reminder: ${reminder.title}"
            "flexible_expense" -> "Monthly Bill Reminder: ${reminder.title}"
            else -> "Upcoming Bill: ${reminder.title}"
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(contentTitle)
            .setContentText("$dueText$amountText")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            notificationManager.notify(reminder.id.hashCode(), notification)
        }
    }

    private data class BillReminderFetchBundle(
        val recurring: List<com.moneytracker.app.data.model.RecurringTransaction>,
        val paymentMethods: List<com.moneytracker.app.data.model.PaymentMethod>,
        val expenses: List<com.moneytracker.app.data.model.Expense>,
        val variableBillMonths: List<com.moneytracker.app.data.model.VariableBillMonth>
    )

    companion object {
        const val CHANNEL_ID = "money_tracker_bills"
        const val WORK_NAME = "money_tracker_bill_reminders"

        fun createNotificationChannel(context: Context) {
            val manager = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Upcoming Bills & Card Due Dates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Reminders for upcoming recurring bills, variable bills, and credit card due dates."
            }
            manager.createNotificationChannel(channel)
        }

        fun scheduleOrCancel(context: Context, settings: BillReminderSettings) {
            val workManager = WorkManager.getInstance(context.applicationContext)
            if (!settings.enabled) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }

            val now = LocalDateTime.now()
            var target = now
                .withHour(settings.hourOfDay.coerceIn(0, 23))
                .withMinute(settings.minute.coerceIn(0, 59))
                .withSecond(0)
                .withNano(0)
            if (!target.isAfter(now)) {
                target = target.plusDays(1)
            }
            val initialDelayMinutes = Duration.between(now, target).toMinutes().coerceAtLeast(1L)

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<BillReminderWorker>(12, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
