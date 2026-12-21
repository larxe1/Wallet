package com.moneytracker.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import com.moneytracker.app.MoneyTrackerApp
import com.moneytracker.app.data.local.BillReminderStore
import com.moneytracker.app.data.local.OfflineQueueStore
import com.moneytracker.app.data.local.SessionStore
import com.moneytracker.app.data.local.WidgetSnapshotStore
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.data.repository.MoneyRepository
import com.moneytracker.app.domain.FinanceMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class BillReminderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID)?.trim().orEmpty()
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val appContext = context.applicationContext

        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                val repository = resolveRepository(appContext)
                when (action) {
                    ACTION_SNOOZE_1_DAY -> {
                        if (reminderId.isNotEmpty()) {
                            val tomorrowYmd = LocalDate.now().plusDays(1).format(FinanceMath.ISO_DATE)
                            repository.billReminderStore.snoozeReminderUntil(reminderId, tomorrowYmd)
                        }
                        if (notificationId != 0) {
                            NotificationManagerCompat.from(appContext).cancel(notificationId)
                        }
                        showToast(appContext, "Reminder snoozed for 1 day")
                    }

                    ACTION_MARK_PAID -> {
                        val recurringId = intent.getStringExtra(EXTRA_RECURRING_ID)?.trim().orEmpty()
                        val dueDateYmd = intent.getStringExtra(EXTRA_DUE_DATE_YMD)?.trim()?.takeIf { it.isNotEmpty() }
                        val userId = repository.sessionStore.getSession()?.user?.id
                        if (recurringId.isEmpty() || userId.isNullOrBlank()) {
                            showToast(appContext, "Sign in to mark this bill paid")
                            return@launch
                        }

                        runCatching {
                            val activeRules = repository.supabase.getRecurring(userId, activeOnly = true)
                            val rule = activeRules.firstOrNull { it.id == recurringId }
                                ?: throw IllegalStateException("Recurring rule not found")
                            val todayYmd = LocalDate.now().format(FinanceMath.ISO_DATE)
                            repository.markRecurringPaid(
                                rule = rule,
                                paidDate = todayYmd,
                                amount = rule.amount,
                                paymentMethodId = rule.paymentMethodId,
                                occurrenceDate = dueDateYmd
                            )
                        }.onSuccess { didInsert ->
                            if (notificationId != 0) {
                                NotificationManagerCompat.from(appContext).cancel(notificationId)
                            }
                            showToast(
                                appContext,
                                if (didInsert) "Bill marked paid" else "Bill was already marked paid"
                            )
                        }.onFailure {
                            showToast(appContext, "Could not mark paid — open app to retry")
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun resolveRepository(appContext: Context): MoneyRepository {
        return (appContext as? MoneyTrackerApp)?.container?.repository
            ?: run {
                val sessionStore = SessionStore(appContext)
                val widgetStore = WidgetSnapshotStore(appContext)
                val supabase = SupabaseClient(sessionStore)
                MoneyRepository(
                    context = appContext,
                    sessionStore = sessionStore,
                    widgetSnapshotStore = widgetStore,
                    supabase = supabase,
                    offlineQueueStore = OfflineQueueStore(appContext),
                    billReminderStore = BillReminderStore(appContext)
                )
            }
    }

    private suspend fun showToast(context: Context, message: String) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val ACTION_SNOOZE_1_DAY = "com.moneytracker.app.action.BILL_SNOOZE_1_DAY"
        const val ACTION_MARK_PAID = "com.moneytracker.app.action.BILL_MARK_PAID"

        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_RECURRING_ID = "recurring_id"
        const val EXTRA_DUE_DATE_YMD = "due_date_ymd"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
