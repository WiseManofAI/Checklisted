package com.mark.checklist.data

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class SmartFilter(val label: String) {
    ALL("All"),
    TODAY("Today"),
    ALARMS("Alarms"),
    DONE("Done")
}

enum class Priority(val level: Int, val label: String) {
    NONE(0, "None"),
    LOW(1, "Low"),
    MEDIUM(2, "Med"),
    HIGH(3, "High");

    companion object {
        fun fromLevel(level: Int): Priority =
            entries.firstOrNull { it.level == level } ?: NONE
    }
}

enum class RepeatRule(val key: String, val label: String) {
    ONCE("once", "Once"),
    DAILY("daily", "Daily"),
    WEEKDAYS("weekdays", "Weekdays"),
    WEEKENDS("weekends", "Weekends"),
    WEEKLY("weekly", "Weekly"),
    CUSTOM("custom", "Custom");

    companion object {
        const val MASK_MON = 1 shl 0
        const val MASK_TUE = 1 shl 1
        const val MASK_WED = 1 shl 2
        const val MASK_THU = 1 shl 3
        const val MASK_FRI = 1 shl 4
        const val MASK_SAT = 1 shl 5
        const val MASK_SUN = 1 shl 6
        const val MASK_WEEKDAYS = MASK_MON or MASK_TUE or MASK_WED or MASK_THU or MASK_FRI
        const val MASK_WEEKENDS = MASK_SAT or MASK_SUN
        const val MASK_ALL = MASK_WEEKDAYS or MASK_WEEKENDS

        fun fromKey(key: String?): RepeatRule =
            entries.firstOrNull { it.key == key } ?: ONCE
    }
}

data class TaskList(
    val id: Long = 0L,
    val name: String,
    val sortOrder: Int = 0,
    val isDefault: Boolean = false
)

data class SubTask(
    val id: Long = 0L,
    val itemId: Long = 0L,
    val title: String,
    val isCompleted: Boolean = false,
    val sortOrder: Int = 0
)

data class ChecklistItem(
    val id: Long = 0L,
    val listId: Long = 1L,
    val title: String,
    val notes: String = "",
    val isCompleted: Boolean = false,
    val priority: Priority = Priority.NONE,
    val alarmEnabled: Boolean = false,
    /** Next scheduled trigger time in epoch millis (UTC), or null when no alarm date/time set. */
    val alarmTimeMillis: Long? = null,
    val alarmHour: Int = 9,
    val alarmMinute: Int = 0,
    val repeatRule: RepeatRule = RepeatRule.ONCE,
    /** Bitmask Mon=bit0..Sun=bit6 used when repeatRule == CUSTOM. */
    val repeatDaysMask: Int = 0,
    val alarmSoundUri: String? = null,
    val alarmSoundTitle: String = "Default Alarm",
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    val gentleWake: Boolean = false,
    val autoCompleteOnDismiss: Boolean = false,
    val snoozedUntilMillis: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val subtasks: List<SubTask> = emptyList()
) {
    /** Effective ring timestamp considering active snooze. */
    fun effectiveTriggerMillis(): Long? {
        if (!alarmEnabled || isCompleted) return null
        return snoozedUntilMillis ?: alarmTimeMillis
    }
}
