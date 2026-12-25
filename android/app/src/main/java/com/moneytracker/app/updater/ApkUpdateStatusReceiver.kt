package com.moneytracker.app.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import com.moneytracker.app.MoneyTrackerApp

class ApkUpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE
        )
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val confirmIntent = IntentCompat.getParcelableExtra(
            intent,
            Intent.EXTRA_INTENT,
            Intent::class.java
        )
        (context.applicationContext as? MoneyTrackerApp)
            ?.container
            ?.appUpdateManager
            ?.onPackageInstallerStatus(
                context = context,
                status = status,
                statusMessage = statusMessage,
                confirmIntent = confirmIntent
            )
    }
}
