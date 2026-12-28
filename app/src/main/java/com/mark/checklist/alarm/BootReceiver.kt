package com.mark.checklist.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mark.checklist.MarkApplication

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val app = context.applicationContext as MarkApplication
                app.repository.rescheduleAllAlarms()
            }
        }
    }
}
