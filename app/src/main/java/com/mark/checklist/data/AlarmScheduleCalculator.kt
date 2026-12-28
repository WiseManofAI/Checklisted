package com.mark.checklist.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Pure Kotlin alarm date/time calculation & formatting helpers.
 * Free of Android framework dependencies so it can be unit tested directly on the JVM.
 */
object AlarmScheduleCalculator {

    private val DAY_LABELS = arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val DAY_SHORT_LABELS = arrayOf("M", "T", "W", "T", "F", "S", "S")

    fun calendarDayToMask(calendarDayOfWeek: Int): Int = when (calendarDayOfWeek) {
        Calendar.MONDAY -> RepeatRule.MASK_MON
        Calendar.TUESDAY -> RepeatRule.MASK_TUE
        Calendar.WEDNESDAY -> RepeatRule.MASK_WED
        Calendar.THURSDAY -> RepeatRule.MASK_THU
        Calendar.FRIDAY -> RepeatRule.MASK_FRI
        Calendar.SATURDAY -> RepeatRule.MASK_SAT
        Calendar.SUNDAY -> RepeatRule.MASK_SUN
        else -> 0
    }

    /**
     * Resolves the effective day bitmask for repeating rules.
     */
    fun effectiveDayMask(rule: RepeatRule, customMask: Int): Int = when (rule) {
        RepeatRule.DAILY -> RepeatRule.MASK_ALL
        RepeatRule.WEEKDAYS -> RepeatRule.MASK_WEEKDAYS
        RepeatRule.WEEKENDS -> RepeatRule.MASK_WEEKENDS
        RepeatRule.CUSTOM -> if (customMask != 0) customMask else RepeatRule.MASK_ALL
        RepeatRule.ONCE, RepeatRule.WEEKLY -> 0
    }

    /**
     * Computes the next trigger timestamp strictly in the future relative to [nowMillis].
     *
     * For [RepeatRule.ONCE], respects [selectedDateMillis] (year/month/day) if provided;
     * if that combined date+time is already in the past, moves it to the next occurrence of
     * hour:minute (today if still ahead, otherwise tomorrow).
     *
     * For [RepeatRule.WEEKLY], preserves the weekday from [selectedDateMillis] and advances
     * by whole weeks until strictly after [nowMillis].
     *
     * For day-mask rules ([RepeatRule.DAILY], [RepeatRule.WEEKDAYS], [RepeatRule.WEEKENDS],
     * [RepeatRule.CUSTOM]), finds the earliest matching day at [hour]:[minute] strictly after
     * [nowMillis].
     */
    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        repeatRule: RepeatRule,
        repeatDaysMask: Int,
        selectedDateMillis: Long?,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)

        return when (repeatRule) {
            RepeatRule.ONCE -> {
                val cal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = selectedDateMillis ?: nowMillis
                    set(Calendar.HOUR_OF_DAY, safeHour)
                    set(Calendar.MINUTE, safeMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (cal.timeInMillis <= nowMillis) {
                    // Roll forward to next valid occurrence if user picked a past time/date
                    cal.timeInMillis = nowMillis
                    cal.set(Calendar.HOUR_OF_DAY, safeHour)
                    cal.set(Calendar.MINUTE, safeMinute)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    if (cal.timeInMillis <= nowMillis) {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                cal.timeInMillis
            }

            RepeatRule.WEEKLY -> {
                val cal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = selectedDateMillis ?: nowMillis
                    set(Calendar.HOUR_OF_DAY, safeHour)
                    set(Calendar.MINUTE, safeMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                while (cal.timeInMillis <= nowMillis) {
                    cal.add(Calendar.WEEK_OF_YEAR, 1)
                }
                cal.timeInMillis
            }

            RepeatRule.DAILY, RepeatRule.WEEKDAYS, RepeatRule.WEEKENDS, RepeatRule.CUSTOM -> {
                val mask = effectiveDayMask(repeatRule, repeatDaysMask)
                val base = Calendar.getInstance(timeZone).apply {
                    timeInMillis = selectedDateMillis?.takeIf { it > nowMillis } ?: nowMillis
                    set(Calendar.HOUR_OF_DAY, safeHour)
                    set(Calendar.MINUTE, safeMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                // Check up to 14 days ahead to handle DST transitions and sparse masks safely.
                for (offset in 0..14) {
                    val candidate = base.clone() as Calendar
                    candidate.add(Calendar.DAY_OF_YEAR, offset)
                    val bit = calendarDayToMask(candidate.get(Calendar.DAY_OF_WEEK))
                    if ((mask and bit) != 0 && candidate.timeInMillis > nowMillis) {
                        return candidate.timeInMillis
                    }
                }
                // Fallback: tomorrow same time
                val fallback = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowMillis
                    set(Calendar.HOUR_OF_DAY, safeHour)
                    set(Calendar.MINUTE, safeMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    add(Calendar.DAY_OF_YEAR, 1)
                }
                fallback.timeInMillis
            }
        }
    }

    /**
     * Computes the next ring occurrence AFTER a repeating alarm has just triggered.
     * Returns null for [RepeatRule.ONCE].
     */
    fun computeNextOccurrenceAfterTrigger(
        item: ChecklistItem,
        triggeredAtMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        if (item.repeatRule == RepeatRule.ONCE) return null
        return computeNextTriggerMillis(
            hour = item.alarmHour,
            minute = item.alarmMinute,
            repeatRule = item.repeatRule,
            repeatDaysMask = item.repeatDaysMask,
            selectedDateMillis = triggeredAtMillis + 60_000L,
            nowMillis = triggeredAtMillis,
            timeZone = timeZone
        )
    }

    fun isSameDay(
        aMillis: Long,
        bMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val a = Calendar.getInstance(timeZone).apply { timeInMillis = aMillis }
        val b = Calendar.getInstance(timeZone).apply { timeInMillis = bMillis }
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    fun isTomorrow(
        targetMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val tomorrow = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return isSameDay(targetMillis, tomorrow.timeInMillis, timeZone)
    }

    fun isTodayOrOverdue(
        item: ChecklistItem,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val trigger = item.effectiveTriggerMillis() ?: return false
        return isSameDay(trigger, nowMillis, timeZone) || trigger < nowMillis
    }

    fun isOverdue(
        item: ChecklistItem,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val trigger = item.effectiveTriggerMillis() ?: return false
        return trigger < nowMillis - 60_000L
    }

    fun repeatSummary(rule: RepeatRule, customMask: Int): String = when (rule) {
        RepeatRule.ONCE -> "Once"
        RepeatRule.DAILY -> "Daily"
        RepeatRule.WEEKDAYS -> "Weekdays"
        RepeatRule.WEEKENDS -> "Weekends"
        RepeatRule.WEEKLY -> "Weekly"
        RepeatRule.CUSTOM -> {
            if (customMask == 0 || customMask == RepeatRule.MASK_ALL) {
                "Daily"
            } else if (customMask == RepeatRule.MASK_WEEKDAYS) {
                "Weekdays"
            } else if (customMask == RepeatRule.MASK_WEEKENDS) {
                "Weekends"
            } else {
                DAY_LABELS.indices
                    .filter { (customMask and (1 shl it)) != 0 }
                    .joinToString(" ") { DAY_LABELS[it] }
            }
        }
    }

    fun formatTime(
        millis: Long,
        is24Hour: Boolean = false,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        return SimpleDateFormat(pattern, locale).apply { this.timeZone = timeZone }
            .format(Date(millis))
    }

    fun formatHourMinute(
        hour: Int,
        minute: Int,
        is24Hour: Boolean = false,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val cal = Calendar.getInstance(timeZone).apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return formatTime(cal.timeInMillis, is24Hour, locale, timeZone)
    }

    fun formatCompactDateTime(
        millis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        is24Hour: Boolean = false,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val time = formatTime(millis, is24Hour, locale, timeZone)
        return when {
            isSameDay(millis, nowMillis, timeZone) -> "Today, $time"
            isTomorrow(millis, nowMillis, timeZone) -> "Tomorrow, $time"
            else -> {
                val nowYear = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }.get(Calendar.YEAR)
                val targetYear = Calendar.getInstance(timeZone).apply { timeInMillis = millis }.get(Calendar.YEAR)
                val datePattern = if (nowYear == targetYear) "EEE, d MMM" else "d MMM yyyy"
                val date = SimpleDateFormat(datePattern, locale).apply { this.timeZone = timeZone }
                    .format(Date(millis))
                "$date, $time"
            }
        }
    }

    fun formatDateLabel(
        millis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String = when {
        isSameDay(millis, nowMillis, timeZone) -> "Today"
        isTomorrow(millis, nowMillis, timeZone) -> "Tomorrow"
        else -> SimpleDateFormat("EEE, d MMM", locale).apply { this.timeZone = timeZone }
            .format(Date(millis))
    }

    fun formatCountdown(targetMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = targetMillis - nowMillis
        if (diff <= 0L) {
            val overdueMins = abs(diff) / 60_000L
            return when {
                overdueMins < 1L -> "now"
                overdueMins < 60L -> "${overdueMins}m overdue"
                overdueMins < 1440L -> "${overdueMins / 60L}h overdue"
                else -> "${overdueMins / 1440L}d overdue"
            }
        }
        val totalMinutes = (diff + 59_999L) / 60_000L
        val days = totalMinutes / 1440L
        val hours = (totalMinutes % 1440L) / 60L
        val minutes = totalMinutes % 60L
        return when {
            days > 0L -> if (hours > 0L) "in ${days}d ${hours}h" else "in ${days}d"
            hours > 0L -> if (minutes > 0L) "in ${hours}h ${minutes}m" else "in ${hours}h"
            totalMinutes <= 1L -> "in < 1m"
            else -> "in ${minutes}m"
        }
    }
}
