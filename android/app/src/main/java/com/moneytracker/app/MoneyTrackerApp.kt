package com.moneytracker.app

import android.app.Application
import com.moneytracker.app.viewmodel.AppContainer
import com.moneytracker.app.widget.WidgetSyncWorker
import com.moneytracker.app.worker.BillReminderWorker
import com.moneytracker.app.worker.OfflineSyncWorker

class MoneyTrackerApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appUpdateManager.initialize(this)
        BillReminderWorker.createNotificationChannel(this)
        WidgetSyncWorker.schedulePeriodicSync(this)
        BillReminderWorker.scheduleOrCancel(this, container.billReminderStore.getSettings())
        if (container.offlineQueueStore.getAll().isNotEmpty()) {
            OfflineSyncWorker.enqueueSync(this)
        }
    }
}
