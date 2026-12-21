package com.moneytracker.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.moneytracker.app.MoneyTrackerApp

class WalletGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WalletGlanceWidget()
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val app = context.applicationContext as? MoneyTrackerApp
        if (app != null) {
            runCatching { app.container.repository.refreshWidgetSnapshot() }
        } else {
            WidgetSyncWorker.enqueueImmediateSync(context)
        }
        WalletGlanceWidget().updateAll(context)
    }
}
