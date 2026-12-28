package com.mark.checklist.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.mark.checklist.MainActivity
import com.mark.checklist.data.ChecklistItem

object AlarmScheduler {

    const val ACTION_ALARM_TRIGGER = "com.mark.checklist.ACTION_ALARM_TRIGGER"
    const val ACTION_ALARM_DISMISS = "com.mark.checklist.ACTION_ALARM_DISMISS"
    const val ACTION_ALARM_COMPLETE = "com.mark.checklist.ACTION_ALARM_COMPLETE"
    const val ACTION_ALARM_SNOOZE = "com.mark.checklist.ACTION_ALARM_SNOOZE"

    const val EXTRA_ITEM_ID = "extra_item_id"
    const val EXTRA_ITEM_TITLE = "extra_item_title"
    const val EXTRA_ITEM_NOTES = "extra_item_notes"
    const val EXTRA_SOUND_URI = "extra_sound_uri"
    const val EXTRA_VIBRATE = "extra_vibrate"
    const val EXTRA_GENTLE_WAKE = "extra_gentle_wake"
    const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
    const val EXTRA_IS_TEST = "extra_is_test"

    const val TEST_ALARM_ID = -999L

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    fun schedule(context: Context, item: ChecklistItem): Boolean {
        val triggerAt = item.effectiveTriggerMillis() ?: return false
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerIntent = buildTriggerIntent(
            context = context,
            itemId = item.id,
            title = item.title,
            notes = item.notes,
            soundUri = item.alarmSoundUri,
            vibrate = item.vibrate,
            gentleWake = item.gentleWake,
            snoozeMinutes = item.snoozeMinutes,
            isTest = false
        )
        val pending = PendingIntent.getBroadcast(
            context,
            requestCodeFor(item.id),
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return scheduleWithManager(context, am, triggerAt, pending)
    }

    fun scheduleTestAlarm(
        context: Context,
        delaySeconds: Int,
        soundUri: String?,
        vibrate: Boolean,
        gentleWake: Boolean,
        snoozeMinutes: Int
    ): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = System.currentTimeMillis() + delaySeconds * 1000L
        val triggerIntent = buildTriggerIntent(
            context = context,
            itemId = TEST_ALARM_ID,
            title = "Preview alarm",
            notes = "Your custom checklist alarm sound and wake screen are working.",
            soundUri = soundUri,
            vibrate = vibrate,
            gentleWake = gentleWake,
            snoozeMinutes = snoozeMinutes,
            isTest = true
        )
        val pending = PendingIntent.getBroadcast(
            context,
            requestCodeFor(TEST_ALARM_ID),
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return scheduleWithManager(context, am, triggerAt, pending)
    }

    private fun scheduleWithManager(
        context: Context,
        am: AlarmManager,
        triggerAt: Long,
        pending: PendingIntent
    ): Boolean {
        return try {
            if (canScheduleExactAlarms(context)) {
                val showIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val showPending = PendingIntent.getActivity(
                    context,
                    0,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val info = AlarmManager.AlarmClockInfo(triggerAt, showPending)
                am.setAlarmClock(info, pending)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
            true
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            false
        }
    }

    fun cancel(context: Context, itemId: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
        }
        val pending = PendingIntent.getBroadcast(
            context,
            requestCodeFor(itemId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            am.cancel(pending)
            pending.cancel()
        }
    }

    fun buildTriggerIntent(
        context: Context,
        itemId: Long,
        title: String,
        notes: String,
        soundUri: String?,
        vibrate: Boolean,
        gentleWake: Boolean,
        snoozeMinutes: Int,
        isTest: Boolean
    ): Intent = Intent(context, AlarmReceiver::class.java).apply {
        action = ACTION_ALARM_TRIGGER
        putExtra(EXTRA_ITEM_ID, itemId)
        putExtra(EXTRA_ITEM_TITLE, title)
        putExtra(EXTRA_ITEM_NOTES, notes)
        putExtra(EXTRA_SOUND_URI, soundUri)
        putExtra(EXTRA_VIBRATE, vibrate)
        putExtra(EXTRA_GENTLE_WAKE, gentleWake)
        putExtra(EXTRA_SNOOZE_MINUTES, snoozeMinutes)
        putExtra(EXTRA_IS_TEST, isTest)
    }

    private fun requestCodeFor(itemId: Long): Int =
        if (itemId == TEST_ALARM_ID) 999_999 else (itemId and 0x7FFFFFFF).toInt()
}
