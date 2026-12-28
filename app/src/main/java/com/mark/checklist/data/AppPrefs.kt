package com.mark.checklist.data

import android.content.Context
import android.content.SharedPreferences

class AppPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.key))
        set(value) = prefs.edit().putString(KEY_THEME, value.key).apply()

    var defaultSnoozeMinutes: Int
        get() = prefs.getInt(KEY_DEFAULT_SNOOZE, 10)
        set(value) = prefs.edit().putInt(KEY_DEFAULT_SNOOZE, value).apply()

    var defaultAlarmSoundUri: String?
        get() = prefs.getString(KEY_DEFAULT_SOUND_URI, null)
        set(value) = prefs.edit().putString(KEY_DEFAULT_SOUND_URI, value).apply()

    var defaultAlarmSoundTitle: String
        get() = prefs.getString(KEY_DEFAULT_SOUND_TITLE, "Default Alarm") ?: "Default Alarm"
        set(value) = prefs.edit().putString(KEY_DEFAULT_SOUND_TITLE, value).apply()

    var defaultVibrate: Boolean
        get() = prefs.getBoolean(KEY_DEFAULT_VIBRATE, true)
        set(value) = prefs.edit().putBoolean(KEY_DEFAULT_VIBRATE, value).apply()

    var defaultGentleWake: Boolean
        get() = prefs.getBoolean(KEY_DEFAULT_GENTLE_WAKE, false)
        set(value) = prefs.edit().putBoolean(KEY_DEFAULT_GENTLE_WAKE, value).apply()

    var selectedListId: Long
        get() = prefs.getLong(KEY_SELECTED_LIST, ALL_LISTS_ID)
        set(value) = prefs.edit().putLong(KEY_SELECTED_LIST, value).apply()

    var completedExpanded: Boolean
        get() = prefs.getBoolean(KEY_COMPLETED_EXPANDED, false)
        set(value) = prefs.edit().putBoolean(KEY_COMPLETED_EXPANDED, value).apply()

    var permissionBannerDismissed: Boolean
        get() = prefs.getBoolean(KEY_PERM_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_PERM_DISMISSED, value).apply()

    companion object {
        const val ALL_LISTS_ID = -1L
        private const val PREFS_NAME = "mark_prefs"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_DEFAULT_SNOOZE = "default_snooze"
        private const val KEY_DEFAULT_SOUND_URI = "default_sound_uri"
        private const val KEY_DEFAULT_SOUND_TITLE = "default_sound_title"
        private const val KEY_DEFAULT_VIBRATE = "default_vibrate"
        private const val KEY_DEFAULT_GENTLE_WAKE = "default_gentle_wake"
        private const val KEY_SELECTED_LIST = "selected_list_id"
        private const val KEY_COMPLETED_EXPANDED = "completed_expanded"
        private const val KEY_PERM_DISMISSED = "permission_banner_dismissed"
    }
}
