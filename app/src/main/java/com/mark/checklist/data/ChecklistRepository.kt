package com.mark.checklist.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.mark.checklist.alarm.AlarmScheduler
import java.util.concurrent.CopyOnWriteArraySet

class ChecklistRepository(
    context: Context,
    private val dbHelper: ChecklistDbHelper = ChecklistDbHelper(context)
) {
    private val appContext = context.applicationContext
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private val lock = Any()

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyChanged() {
        listeners.forEach { it() }
    }

    fun getLists(): List<TaskList> = synchronized(lock) {
        val db = dbHelper.readableDatabase
        val result = mutableListOf<TaskList>()
        db.rawQuery(
            "SELECT id, name, sort_order, is_default FROM lists ORDER BY is_default DESC, sort_order ASC, id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    TaskList(
                        id = c.getLong(0),
                        name = c.getString(1),
                        sortOrder = c.getInt(2),
                        isDefault = c.getInt(3) == 1
                    )
                )
            }
        }
        result
    }

    fun getDefaultListId(): Long = synchronized(lock) {
        getLists().firstOrNull { it.isDefault }?.id ?: getLists().firstOrNull()?.id ?: 1L
    }

    fun createList(name: String): TaskList = synchronized(lock) {
        val clean = name.trim().ifEmpty { "List" }
        val db = dbHelper.writableDatabase
        val maxSort = db.rawQuery("SELECT COALESCE(MAX(sort_order), 0) FROM lists", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val cv = ContentValues().apply {
            put("name", clean)
            put("sort_order", maxSort + 1)
            put("is_default", 0)
        }
        val id = db.insertOrThrow("lists", null, cv)
        val created = TaskList(id = id, name = clean, sortOrder = maxSort + 1, isDefault = false)
        notifyChanged()
        created
    }

    fun renameList(listId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply { put("name", clean) }
            db.update("lists", cv, "id = ?", arrayOf(listId.toString()))
        }
        notifyChanged()
    }

    fun deleteList(listId: Long) {
        val cancelledIds = mutableListOf<Long>()
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            db.rawQuery("SELECT id FROM items WHERE list_id = ? AND alarm_enabled = 1", arrayOf(listId.toString()))
                .use { c ->
                    while (c.moveToNext()) cancelledIds.add(c.getLong(0))
                }
            db.delete("lists", "id = ? AND is_default = 0", arrayOf(listId.toString()))
        }
        cancelledIds.forEach { AlarmScheduler.cancel(appContext, it) }
        notifyChanged()
    }

    fun getAllItems(): List<ChecklistItem> = synchronized(lock) {
        val db = dbHelper.readableDatabase
        val subtasksByItem = loadAllSubtasks(db)
        val items = mutableListOf<ChecklistItem>()
        db.rawQuery(
            """
            SELECT id, list_id, title, notes, is_completed, priority,
                   alarm_enabled, alarm_time_millis, alarm_hour, alarm_minute,
                   repeat_rule, repeat_days_mask, alarm_sound_uri, alarm_sound_title,
                   vibrate, snooze_minutes, gentle_wake, auto_complete_on_dismiss,
                   snoozed_until_millis, created_at, completed_at
            FROM items
            ORDER BY is_completed ASC, created_at DESC, id DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                items.add(readItem(c, subtasksByItem[id].orEmpty()))
            }
        }
        items
    }

    fun getItemById(itemId: Long): ChecklistItem? = synchronized(lock) {
        val db = dbHelper.readableDatabase
        val subtasks = loadSubtasksForItem(db, itemId)
        db.rawQuery(
            """
            SELECT id, list_id, title, notes, is_completed, priority,
                   alarm_enabled, alarm_time_millis, alarm_hour, alarm_minute,
                   repeat_rule, repeat_days_mask, alarm_sound_uri, alarm_sound_title,
                   vibrate, snooze_minutes, gentle_wake, auto_complete_on_dismiss,
                   snoozed_until_millis, created_at, completed_at
            FROM items
            WHERE id = ?
            """.trimIndent(),
            arrayOf(itemId.toString())
        ).use { c ->
            if (c.moveToFirst()) readItem(c, subtasks) else null
        }
    }

    fun getActiveAlarmItems(): List<ChecklistItem> = synchronized(lock) {
        getAllItems().filter { it.alarmEnabled && !it.isCompleted && it.effectiveTriggerMillis() != null }
    }

    fun saveItem(item: ChecklistItem): ChecklistItem {
        val saved: ChecklistItem
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            val normalized = normalizeAlarmFields(item)
            db.beginTransaction()
            try {
                val cv = toContentValues(normalized)
                val finalId = if (normalized.id <= 0L) {
                    db.insertOrThrow("items", null, cv)
                } else {
                    db.update("items", cv, "id = ?", arrayOf(normalized.id.toString()))
                    normalized.id
                }
                db.delete("subtasks", "item_id = ?", arrayOf(finalId.toString()))
                val savedSubtasks = mutableListOf<SubTask>()
                normalized.subtasks.forEachIndexed { idx, sub ->
                    val trimmed = sub.title.trim()
                    if (trimmed.isNotEmpty()) {
                        val scv = ContentValues().apply {
                            put("item_id", finalId)
                            put("title", trimmed)
                            put("is_completed", if (sub.isCompleted) 1 else 0)
                            put("sort_order", idx)
                        }
                        val sid = db.insertOrThrow("subtasks", null, scv)
                        savedSubtasks.add(sub.copy(id = sid, itemId = finalId, title = trimmed, sortOrder = idx))
                    }
                }
                db.setTransactionSuccessful()
                saved = normalized.copy(id = finalId, subtasks = savedSubtasks)
            } finally {
                db.endTransaction()
            }
        }
        syncAlarm(saved)
        notifyChanged()
        return saved
    }

    fun restoreItem(item: ChecklistItem): ChecklistItem {
        return saveItem(item.copy(id = 0L))
    }

    fun setCompleted(itemId: Long, completed: Boolean): ChecklistItem? {
        val updated = synchronized(lock) {
            val existing = getItemById(itemId) ?: return null
            val next = existing.copy(
                isCompleted = completed,
                completedAt = if (completed) System.currentTimeMillis() else null,
                snoozedUntilMillis = if (completed) null else existing.snoozedUntilMillis
            )
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("is_completed", if (next.isCompleted) 1 else 0)
                if (next.completedAt != null) put("completed_at", next.completedAt) else putNull("completed_at")
                if (next.snoozedUntilMillis != null) put("snoozed_until_millis", next.snoozedUntilMillis) else putNull("snoozed_until_millis")
            }
            db.update("items", cv, "id = ?", arrayOf(itemId.toString()))
            next
        }
        syncAlarm(updated)
        notifyChanged()
        return updated
    }

    fun toggleSubtask(subtaskId: Long, completed: Boolean) {
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply { put("is_completed", if (completed) 1 else 0) }
            db.update("subtasks", cv, "id = ?", arrayOf(subtaskId.toString()))
        }
        notifyChanged()
    }

    fun toggleAlarmEnabled(itemId: Long, enabled: Boolean): ChecklistItem? {
        val updated = synchronized(lock) {
            val existing = getItemById(itemId) ?: return null
            val trigger = if (enabled) {
                AlarmScheduleCalculator.computeNextTriggerMillis(
                    hour = existing.alarmHour,
                    minute = existing.alarmMinute,
                    repeatRule = existing.repeatRule,
                    repeatDaysMask = existing.repeatDaysMask,
                    selectedDateMillis = existing.alarmTimeMillis?.takeIf { it > System.currentTimeMillis() }
                )
            } else {
                existing.alarmTimeMillis
            }
            val next = existing.copy(
                alarmEnabled = enabled,
                alarmTimeMillis = trigger,
                snoozedUntilMillis = null,
                isCompleted = if (enabled) false else existing.isCompleted,
                completedAt = if (enabled) null else existing.completedAt
            )
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("alarm_enabled", if (next.alarmEnabled) 1 else 0)
                if (next.alarmTimeMillis != null) put("alarm_time_millis", next.alarmTimeMillis) else putNull("alarm_time_millis")
                putNull("snoozed_until_millis")
                put("is_completed", if (next.isCompleted) 1 else 0)
                if (next.completedAt != null) put("completed_at", next.completedAt) else putNull("completed_at")
            }
            db.update("items", cv, "id = ?", arrayOf(itemId.toString()))
            next
        }
        syncAlarm(updated)
        notifyChanged()
        return updated
    }

    fun handleAlarmTriggered(itemId: Long, triggeredAtMillis: Long = System.currentTimeMillis()) {
        val nextScheduled = synchronized(lock) {
            val existing = getItemById(itemId) ?: return
            if (existing.repeatRule != RepeatRule.ONCE && existing.alarmEnabled && !existing.isCompleted) {
                val nextTime = AlarmScheduleCalculator.computeNextOccurrenceAfterTrigger(existing, triggeredAtMillis)
                val db = dbHelper.writableDatabase
                val cv = ContentValues().apply {
                    if (nextTime != null) put("alarm_time_millis", nextTime) else putNull("alarm_time_millis")
                    putNull("snoozed_until_millis")
                }
                db.update("items", cv, "id = ?", arrayOf(itemId.toString()))
                existing.copy(alarmTimeMillis = nextTime, snoozedUntilMillis = null)
            } else {
                // Keep alarmEnabled true until user dismisses/snoozes or clears snooze flag.
                val db = dbHelper.writableDatabase
                val cv = ContentValues().apply { putNull("snoozed_until_millis") }
                db.update("items", cv, "id = ?", arrayOf(itemId.toString()))
                null
            }
        }
        if (nextScheduled != null) {
            AlarmScheduler.schedule(appContext, nextScheduled)
        }
        notifyChanged()
    }

    fun handleAlarmDismissed(itemId: Long, forceComplete: Boolean = false) {
        val updated = synchronized(lock) {
            val existing = getItemById(itemId) ?: return
            val shouldComplete = forceComplete || existing.autoCompleteOnDismiss
            val keepRepeating = existing.repeatRule != RepeatRule.ONCE && !shouldComplete
            val nextTime = if (keepRepeating) {
                val existingTime = existing.alarmTimeMillis
                if (existingTime != null && existingTime > System.currentTimeMillis()) {
                    existingTime
                } else {
                    AlarmScheduleCalculator.computeNextOccurrenceAfterTrigger(existing)
                }
            } else {
                existing.alarmTimeMillis
            }
            val next = existing.copy(
                alarmEnabled = keepRepeating,
                alarmTimeMillis = nextTime,
                snoozedUntilMillis = null,
                isCompleted = if (shouldComplete) true else existing.isCompleted,
                completedAt = if (shouldComplete) System.currentTimeMillis() else existing.completedAt
            )
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("alarm_enabled", if (next.alarmEnabled) 1 else 0)
                if (next.alarmTimeMillis != null) put("alarm_time_millis", next.alarmTimeMillis) else putNull("alarm_time_millis")
                putNull("snoozed_until_millis")
                put("is_completed", if (next.isCompleted) 1 else 0)
                if (next.completedAt != null) put("completed_at", next.completedAt) else putNull("completed_at")
            }
            db.update("items", cv, "id = ?", arrayOf(itemId.toString()))
            next
        }
        syncAlarm(updated)
        notifyChanged()
    }

    fun snoozeItem(itemId: Long, snoozeMinutes: Int): Long? {
        val targetMillis = System.currentTimeMillis() + snoozeMinutes.coerceAtLeast(1) * 60_000L
        val updated = synchronized(lock) {
            val existing = getItemById(itemId) ?: return null
            val next = existing.copy(
                alarmEnabled = true,
                snoozedUntilMillis = targetMillis,
                isCompleted = false,
                completedAt = null
            )
            val db = dbHelper.writableDatabase
            val cv = ContentValues().apply {
                put("alarm_enabled", 1)
                put("snoozed_until_millis", targetMillis)
                put("is_completed", 0)
                putNull("completed_at")
            }
            db.update("items", cv, "id = ?", arrayOf(itemId.toString()))
            next
        }
        AlarmScheduler.schedule(appContext, updated)
        notifyChanged()
        return targetMillis
    }

    fun deleteItem(itemId: Long) {
        synchronized(lock) {
            val db = dbHelper.writableDatabase
            db.delete("items", "id = ?", arrayOf(itemId.toString()))
        }
        AlarmScheduler.cancel(appContext, itemId)
        notifyChanged()
    }

    fun clearCompleted(listId: Long? = null): Int {
        val deletedIds = mutableListOf<Long>()
        val count = synchronized(lock) {
            val db = dbHelper.writableDatabase
            val where = if (listId != null && listId != AppPrefs.ALL_LISTS_ID) {
                "is_completed = 1 AND list_id = ?"
            } else {
                "is_completed = 1"
            }
            val args = if (listId != null && listId != AppPrefs.ALL_LISTS_ID) {
                arrayOf(listId.toString())
            } else null
            db.rawQuery("SELECT id FROM items WHERE $where", args).use { c ->
                while (c.moveToNext()) deletedIds.add(c.getLong(0))
            }
            db.delete("items", where, args)
        }
        deletedIds.forEach { AlarmScheduler.cancel(appContext, it) }
        notifyChanged()
        return count
    }

    fun rescheduleAllAlarms() {
        val now = System.currentTimeMillis()
        getActiveAlarmItems().forEach { item ->
            val effective = item.effectiveTriggerMillis() ?: return@forEach
            if (effective <= now && item.repeatRule != RepeatRule.ONCE) {
                val rolled = AlarmScheduleCalculator.computeNextTriggerMillis(
                    hour = item.alarmHour,
                    minute = item.alarmMinute,
                    repeatRule = item.repeatRule,
                    repeatDaysMask = item.repeatDaysMask,
                    selectedDateMillis = null,
                    nowMillis = now
                )
                val updated = item.copy(alarmTimeMillis = rolled, snoozedUntilMillis = null)
                synchronized(lock) {
                    val db = dbHelper.writableDatabase
                    val cv = ContentValues().apply {
                        put("alarm_time_millis", rolled)
                        putNull("snoozed_until_millis")
                    }
                    db.update("items", cv, "id = ?", arrayOf(item.id.toString()))
                }
                AlarmScheduler.schedule(appContext, updated)
            } else if (effective > now) {
                AlarmScheduler.schedule(appContext, item)
            }
        }
    }

    private fun normalizeAlarmFields(item: ChecklistItem): ChecklistItem {
        if (!item.alarmEnabled || item.isCompleted) {
            return item.copy(snoozedUntilMillis = null)
        }
        val now = System.currentTimeMillis()
        val trigger = AlarmScheduleCalculator.computeNextTriggerMillis(
            hour = item.alarmHour,
            minute = item.alarmMinute,
            repeatRule = item.repeatRule,
            repeatDaysMask = item.repeatDaysMask,
            selectedDateMillis = item.alarmTimeMillis,
            nowMillis = now
        )
        return item.copy(alarmTimeMillis = trigger, snoozedUntilMillis = null)
    }

    private fun syncAlarm(item: ChecklistItem) {
        if (item.alarmEnabled && !item.isCompleted && item.effectiveTriggerMillis() != null) {
            AlarmScheduler.schedule(appContext, item)
        } else {
            AlarmScheduler.cancel(appContext, item.id)
        }
    }

    private fun toContentValues(item: ChecklistItem): ContentValues = ContentValues().apply {
        put("list_id", item.listId)
        put("title", item.title.trim())
        put("notes", item.notes.trim())
        put("is_completed", if (item.isCompleted) 1 else 0)
        put("priority", item.priority.level)
        put("alarm_enabled", if (item.alarmEnabled) 1 else 0)
        if (item.alarmTimeMillis != null) put("alarm_time_millis", item.alarmTimeMillis) else putNull("alarm_time_millis")
        put("alarm_hour", item.alarmHour)
        put("alarm_minute", item.alarmMinute)
        put("repeat_rule", item.repeatRule.key)
        put("repeat_days_mask", item.repeatDaysMask)
        if (item.alarmSoundUri != null) put("alarm_sound_uri", item.alarmSoundUri) else putNull("alarm_sound_uri")
        put("alarm_sound_title", item.alarmSoundTitle)
        put("vibrate", if (item.vibrate) 1 else 0)
        put("snooze_minutes", item.snoozeMinutes)
        put("gentle_wake", if (item.gentleWake) 1 else 0)
        put("auto_complete_on_dismiss", if (item.autoCompleteOnDismiss) 1 else 0)
        if (item.snoozedUntilMillis != null) put("snoozed_until_millis", item.snoozedUntilMillis) else putNull("snoozed_until_millis")
        put("created_at", item.createdAt)
        if (item.completedAt != null) put("completed_at", item.completedAt) else putNull("completed_at")
    }

    private fun loadAllSubtasks(db: SQLiteDatabase): Map<Long, List<SubTask>> {
        val map = mutableMapOf<Long, MutableList<SubTask>>()
        db.rawQuery(
            "SELECT id, item_id, title, is_completed, sort_order FROM subtasks ORDER BY sort_order ASC, id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val itemId = c.getLong(1)
                val list = map.getOrPut(itemId) { mutableListOf() }
                list.add(
                    SubTask(
                        id = c.getLong(0),
                        itemId = itemId,
                        title = c.getString(2),
                        isCompleted = c.getInt(3) == 1,
                        sortOrder = c.getInt(4)
                    )
                )
            }
        }
        return map
    }

    private fun loadSubtasksForItem(db: SQLiteDatabase, itemId: Long): List<SubTask> {
        val list = mutableListOf<SubTask>()
        db.rawQuery(
            "SELECT id, item_id, title, is_completed, sort_order FROM subtasks WHERE item_id = ? ORDER BY sort_order ASC, id ASC",
            arrayOf(itemId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    SubTask(
                        id = c.getLong(0),
                        itemId = c.getLong(1),
                        title = c.getString(2),
                        isCompleted = c.getInt(3) == 1,
                        sortOrder = c.getInt(4)
                    )
                )
            }
        }
        return list
    }

    private fun readItem(c: Cursor, subtasks: List<SubTask>): ChecklistItem = ChecklistItem(
        id = c.getLong(0),
        listId = c.getLong(1),
        title = c.getString(2),
        notes = c.getString(3),
        isCompleted = c.getInt(4) == 1,
        priority = Priority.fromLevel(c.getInt(5)),
        alarmEnabled = c.getInt(6) == 1,
        alarmTimeMillis = if (c.isNull(7)) null else c.getLong(7),
        alarmHour = c.getInt(8),
        alarmMinute = c.getInt(9),
        repeatRule = RepeatRule.fromKey(c.getString(10)),
        repeatDaysMask = c.getInt(11),
        alarmSoundUri = if (c.isNull(12)) null else c.getString(12),
        alarmSoundTitle = c.getString(13) ?: "Default Alarm",
        vibrate = c.getInt(14) == 1,
        snoozeMinutes = c.getInt(15),
        gentleWake = c.getInt(16) == 1,
        autoCompleteOnDismiss = c.getInt(17) == 1,
        snoozedUntilMillis = if (c.isNull(18)) null else c.getLong(18),
        createdAt = c.getLong(19),
        completedAt = if (c.isNull(20)) null else c.getLong(20),
        subtasks = subtasks
    )
}
