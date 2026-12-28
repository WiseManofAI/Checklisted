package com.mark.checklist.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class AlarmService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())

    private var currentItemId: Long = -1L
    private var currentTitle: String = "Checklist Alarm"
    private var currentIsTest: Boolean = false
    private var rampStep: Int = 0

    private val autoSilenceRunnable = Runnable {
        if (!currentIsTest && currentItemId > 0L) {
            NotificationHelper.postMissedNotification(this, currentItemId, currentTitle)
        }
        sendBroadcast(Intent(ACTION_FINISH_ALARM_UI).setPackage(packageName))
        stopAlarm()
        stopSelf()
    }

    private val volumeRampRunnable = object : Runnable {
        override fun run() {
            val mp = mediaPlayer ?: return
            rampStep++
            val fraction = (rampStep / RAMP_STEPS.toFloat()).coerceIn(0.08f, 1f)
            try {
                mp.setVolume(fraction, fraction)
            } catch (_: IllegalStateException) {
                return
            }
            if (rampStep < RAMP_STEPS) {
                handler.postDelayed(this, RAMP_INTERVAL_MS)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlarm()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val itemId = intent?.getLongExtra(AlarmScheduler.EXTRA_ITEM_ID, -1L) ?: -1L
                val title = intent?.getStringExtra(AlarmScheduler.EXTRA_ITEM_TITLE) ?: "Checklist Alarm"
                val notes = intent?.getStringExtra(AlarmScheduler.EXTRA_ITEM_NOTES) ?: ""
                val soundUriStr = intent?.getStringExtra(AlarmScheduler.EXTRA_SOUND_URI)
                val vibrate = intent?.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true) ?: true
                val gentleWake = intent?.getBooleanExtra(AlarmScheduler.EXTRA_GENTLE_WAKE, false) ?: false
                val snoozeMinutes = intent?.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, 10) ?: 10
                val isTest = intent?.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false) ?: false

                currentItemId = itemId
                currentTitle = title
                currentIsTest = isTest

                val notification = NotificationHelper.buildRingingNotification(
                    context = this,
                    itemId = itemId,
                    title = title,
                    notes = notes,
                    snoozeMinutes = snoozeMinutes,
                    isTest = isTest
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NotificationHelper.NOTIFICATION_ID_RINGING,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NotificationHelper.NOTIFICATION_ID_RINGING, notification)
                }

                acquireWakeLock()
                stopMediaAndVibration()
                startPlayback(soundUriStr, gentleWake)
                if (vibrate) startVibration()

                handler.removeCallbacks(autoSilenceRunnable)
                handler.postDelayed(autoSilenceRunnable, AUTO_SILENCE_MS)

                // Attempt direct launch for unlocked / foreground cases; fullScreenIntent handles lockscreen.
                val uiIntent = Intent(this, AlarmActivity::class.java).apply {
                    this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(AlarmScheduler.EXTRA_ITEM_ID, itemId)
                    putExtra(AlarmScheduler.EXTRA_ITEM_TITLE, title)
                    putExtra(AlarmScheduler.EXTRA_ITEM_NOTES, notes)
                    putExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                    putExtra(AlarmScheduler.EXTRA_IS_TEST, isTest)
                }
                try {
                    startActivity(uiIntent)
                } catch (_: Exception) {
                    // Android 14+ BAL restriction may rely solely on full-screen intent notification.
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock?.isHeld != true) {
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Mark:AlarmWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(AUTO_SILENCE_MS + 30_000L)
            }
        }
    }

    private fun startPlayback(customUriStr: String?, gentleWake: Boolean) {
        val candidates = buildList<Uri> {
            if (!customUriStr.isNullOrBlank()) {
                runCatching { Uri.parse(customUriStr) }.getOrNull()?.let { add(it) }
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { add(it) }
        }

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        for (uri in candidates) {
            val mp = MediaPlayer()
            try {
                mp.setAudioAttributes(audioAttrs)
                mp.setDataSource(this, uri)
                mp.isLooping = true
                if (gentleWake) {
                    mp.setVolume(0.08f, 0.08f)
                } else {
                    mp.setVolume(1f, 1f)
                }
                mp.prepare()
                mp.start()
                mediaPlayer = mp
                if (gentleWake) {
                    rampStep = 0
                    handler.removeCallbacks(volumeRampRunnable)
                    handler.postDelayed(volumeRampRunnable, RAMP_INTERVAL_MS)
                }
                return
            } catch (_: Exception) {
                runCatching { mp.release() }
            }
        }
    }

    private fun startVibration() {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        val pattern = longArrayOf(0, 550, 350, 550, 900)
        val effect = VibrationEffect.createWaveform(pattern, 0)
        vibrator?.vibrate(effect)
    }

    private fun stopMediaAndVibration() {
        handler.removeCallbacks(volumeRampRunnable)
        mediaPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
        vibrator?.let { v -> runCatching { v.cancel() } }
        vibrator = null
    }

    private fun stopAlarm() {
        handler.removeCallbacks(autoSilenceRunnable)
        stopMediaAndVibration()
        wakeLock?.let { wl ->
            runCatching { if (wl.isHeld) wl.release() }
        }
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopAlarm()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.mark.checklist.service.START"
        const val ACTION_STOP = "com.mark.checklist.service.STOP"
        const val ACTION_FINISH_ALARM_UI = "com.mark.checklist.ACTION_FINISH_ALARM_UI"

        private const val AUTO_SILENCE_MS = 10 * 60 * 1000L
        private const val RAMP_STEPS = 30
        private const val RAMP_INTERVAL_MS = 500L // 15 seconds gentle fade-in
    }
}
