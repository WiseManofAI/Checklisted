package com.mark.checklist.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.mark.checklist.MarkApplication

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as MarkApplication
        val itemId = intent.getLongExtra(AlarmScheduler.EXTRA_ITEM_ID, -1L)
        val isTest = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)

        when (action) {
            AlarmScheduler.ACTION_ALARM_TRIGGER -> {
                val item = if (!isTest && itemId > 0L) app.repository.getItemById(itemId) else null
                if (!isTest && (item == null || !item.alarmEnabled || item.isCompleted)) {
                    return
                }
                val title = item?.title ?: intent.getStringExtra(AlarmScheduler.EXTRA_ITEM_TITLE) ?: "Checklist Alarm"
                val notes = item?.notes ?: intent.getStringExtra(AlarmScheduler.EXTRA_ITEM_NOTES) ?: ""
                val soundUri = item?.alarmSoundUri ?: intent.getStringExtra(AlarmScheduler.EXTRA_SOUND_URI)
                val vibrate = item?.vibrate ?: intent.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true)
                val gentleWake = item?.gentleWake ?: intent.getBooleanExtra(AlarmScheduler.EXTRA_GENTLE_WAKE, false)
                val snoozeMinutes = item?.snoozeMinutes ?: intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, 10)

                if (!isTest && itemId > 0L) {
                    app.repository.handleAlarmTriggered(itemId)
                }

                val serviceIntent = Intent(context, AlarmService::class.java).apply {
                    this.action = AlarmService.ACTION_START
                    putExtra(AlarmScheduler.EXTRA_ITEM_ID, itemId)
                    putExtra(AlarmScheduler.EXTRA_ITEM_TITLE, title)
                    putExtra(AlarmScheduler.EXTRA_ITEM_NOTES, notes)
                    putExtra(AlarmScheduler.EXTRA_SOUND_URI, soundUri)
                    putExtra(AlarmScheduler.EXTRA_VIBRATE, vibrate)
                    putExtra(AlarmScheduler.EXTRA_GENTLE_WAKE, gentleWake)
                    putExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                    putExtra(AlarmScheduler.EXTRA_IS_TEST, isTest)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            }

            AlarmScheduler.ACTION_ALARM_DISMISS -> {
                if (!isTest && itemId > 0L) {
                    app.repository.handleAlarmDismissed(itemId, forceComplete = false)
                }
                stopService(context)
            }

            AlarmScheduler.ACTION_ALARM_COMPLETE -> {
                if (!isTest && itemId > 0L) {
                    app.repository.handleAlarmDismissed(itemId, forceComplete = true)
                }
                stopService(context)
            }

            AlarmScheduler.ACTION_ALARM_SNOOZE -> {
                val mins = intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, app.prefs.defaultSnoozeMinutes)
                if (isTest) {
                    AlarmScheduler.scheduleTestAlarm(
                        context = context,
                        delaySeconds = 10,
                        soundUri = app.prefs.defaultAlarmSoundUri,
                        vibrate = app.prefs.defaultVibrate,
                        gentleWake = app.prefs.defaultGentleWake,
                        snoozeMinutes = mins
                    )
                } else if (itemId > 0L) {
                    app.repository.snoozeItem(itemId, mins)
                }
                stopService(context)
            }
        }
    }

    private fun stopService(context: Context) {
        context.stopService(Intent(context, AlarmService::class.java))
        context.sendBroadcast(Intent(AlarmService.ACTION_FINISH_ALARM_UI).setPackage(context.packageName))
    }
}
