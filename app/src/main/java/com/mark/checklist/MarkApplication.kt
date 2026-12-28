package com.mark.checklist

import android.app.Application
import com.mark.checklist.alarm.NotificationHelper
import com.mark.checklist.data.AppPrefs
import com.mark.checklist.data.ChecklistRepository

class MarkApplication : Application() {

    lateinit var prefs: AppPrefs
        private set

    lateinit var repository: ChecklistRepository
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = AppPrefs(this)
        repository = ChecklistRepository(this)
        NotificationHelper.ensureChannels(this)
    }
}
