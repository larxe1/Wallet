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
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.UpcomingBillReminder
import com.moneytracker.app.data.model.VariableBillMonth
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

            val bundle = coroutineScope {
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
                val debtsDef = async {
                    runCatching { repository.supabase.getDebts(userId) }.getOrDefault(emptyList())
                }
                BillReminderFetchBundle(
                    recurring = recDef.await(),
                    paymentMethods = pmDef.await(),
                    expenses = expDef.await(),
                    variableBillMonths = vbmDef.await(),
                    debts = debtsDef.await()
                )
            }

            val monthExpenses = bundle.expenses.filter {
                val d = it.expenseDate.take(10)
                d >= monthStart && d <= monthEnd
            }

            val reminders = FinanceMath.computeUpcomingBillReminders(
                recurring = bundle.recurring,
                paymentMethods = bundle.paymentMethods,
                monthExpenses = monthExpenses,
                allExpenses = bundle.expenses,
                variableBillMonths = bundle.variableBillMonths,
                today = today,
                leadDays = settings.leadDays,
                includeFlexible = settings.includeFlexible,
                debts = bundle.debts
            )

            createNotificationChannel(applicationContext)
            val notificationManager = NotificationManagerCompat.from(applicationContext)
            val postedReminders = mutableListOf<UpcomingBillReminder>()

            for (reminder in reminders) {
                if (repository.billReminderStore.isSnoozedOnDate(reminder.id, todayYmd)) {
                    continue
                }
                if (repository.billReminderStore.wasNotifiedOnDate(reminder.id, todayYmd)) {
                    continue
                }
                postReminderNotification(notificationManager, reminder)
                repository.billReminderStore.markNotified(reminder.id, todayYmd)
                postedReminders.add(reminder)
            }

            if (postedReminders.size >= 2) {
                postGroupSummaryNotification(applicationContext, notificationManager, postedReminders)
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
        val notificationId = reminder.id.hashCode()
        val navRoute = when (reminder.kind) {
            "credit_card_due" -> "dashboard"
            "debt_due" -> "debts"
            else -> "recurring"
        }

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_NAV_ROUTE, navRoute)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            notificationId,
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
            "debt_due" -> "Debt Due: ${reminder.title}"
            "variable_bill" -> "Variable Bill Reminder: ${reminder.title}"
            "flexible_expense" -> "Monthly Bill Reminder: ${reminder.title}"
            else -> "Upcoming Bill: ${reminder.title}"
        }

        val snoozeIntent = Intent(applicationContext, BillReminderActionReceiver::class.java).apply {
            action = BillReminderActionReceiver.ACTION_SNOOZE_1_DAY
            putExtra(BillReminderActionReceiver.EXTRA_REMINDER_ID, reminder.id)
            putExtra(BillReminderActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            applicationContext,
            (reminder.id + ":snooze").hashCode(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bill)
            .setContentTitle(contentTitle)
            .setContentText("$dueText$amountText")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY_BILLS)
            .setContentIntent(pendingIntent)
            .addAction(0, "Snooze 1 day", snoozePendingIntent)

        val recurringId = reminder.ruleId
        if (reminder.kind == "recurring_expense" && !recurringId.isNullOrBlank()) {
            val markPaidIntent = Intent(applicationContext, BillReminderActionReceiver::class.java).apply {
                action = BillReminderActionReceiver.ACTION_MARK_PAID
                putExtra(BillReminderActionReceiver.EXTRA_REMINDER_ID, reminder.id)
                putExtra(BillReminderActionReceiver.EXTRA_RECURRING_ID, recurringId)
                putExtra(BillReminderActionReceiver.EXTRA_DUE_DATE_YMD, reminder.dueDateYmd)
                putExtra(BillReminderActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val markPaidPendingIntent = PendingIntent.getBroadcast(
                applicationContext,
                (reminder.id + ":markpaid").hashCode(),
                markPaidIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Mark Paid", markPaidPendingIntent)
        }

        runCatching {
            notificationManager.notify(notificationId, builder.build())
        }
    }

    private data class BillReminderFetchBundle(
        val recurring: List<RecurringTransaction>,
        val paymentMethods: List<PaymentMethod>,
        val expenses: List<Expense>,
        val variableBillMonths: List<VariableBillMonth>,
        val debts: List<Debt>
    )

    companion object {
        const val CHANNEL_ID = "money_tracker_bills"
        const val WORK_NAME = "money_tracker_bill_reminders"
        const val GROUP_KEY_BILLS = "money_tracker_bills_group"
        private const val SUMMARY_NOTIFICATION_ID = 9001
        private const val TEST_NOTIFICATION_ID = 9002

        fun createNotificationChannel(context: Context) {
            val manager = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Upcoming Bills & Card Due Dates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Reminders for upcoming recurring bills, variable bills, debts, and credit card due dates."
            }
            manager.createNotificationChannel(channel)
        }

        private fun postGroupSummaryNotification(
            context: Context,
            notificationManager: NotificationManagerCompat,
            reminders: List<UpcomingBillReminder>
        ) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_NAV_ROUTE, "recurring")
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                SUMMARY_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val inboxStyle = NotificationCompat.InboxStyle()
                .setBigContentTitle("${reminders.size} upcoming bill reminders")
            reminders.take(5).forEach { r ->
                val amt = if (r.amount > 0.0) " · ${FinanceMath.formatPhpCurrency(r.amount)}" else ""
                inboxStyle.addLine("${r.title}$amt")
            }
            if (reminders.size > 5) {
                inboxStyle.setSummaryText("+${reminders.size - 5} more")
            }

            val summary = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bill)
                .setContentTitle("${reminders.size} upcoming bills & due dates")
                .setContentText("Tap to review upcoming bills")
                .setStyle(inboxStyle)
                .setGroup(GROUP_KEY_BILLS)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            runCatching {
                notificationManager.notify(SUMMARY_NOTIFICATION_ID, summary)
            }
        }

        fun postTestNotification(context: Context) {
            val appContext = context.applicationContext
            createNotificationChannel(appContext)
            val manager = NotificationManagerCompat.from(appContext)
            if (!manager.areNotificationsEnabled()) return

            val openIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_NAV_ROUTE, "recurring")
            }
            val contentPendingIntent = PendingIntent.getActivity(
                appContext,
                TEST_NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val snoozeIntent = Intent(appContext, BillReminderActionReceiver::class.java).apply {
                action = BillReminderActionReceiver.ACTION_SNOOZE_1_DAY
                putExtra(BillReminderActionReceiver.EXTRA_REMINDER_ID, "test:reminder:preview")
                putExtra(BillReminderActionReceiver.EXTRA_NOTIFICATION_ID, TEST_NOTIFICATION_ID)
            }
            val snoozePendingIntent = PendingIntent.getBroadcast(
                appContext,
                TEST_NOTIFICATION_ID + 1,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bill)
                .setContentTitle("Test Bill Reminder")
                .setContentText("Notifications are working · Due tomorrow · ₱1,250.00")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(contentPendingIntent)
                .addAction(0, "Snooze 1 day", snoozePendingIntent)
                .build()

            runCatching {
                manager.notify(TEST_NOTIFICATION_ID, notification)
            }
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

            val request = PeriodicWorkRequestBuilder<BillReminderWorker>(24, TimeUnit.HOURS)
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
