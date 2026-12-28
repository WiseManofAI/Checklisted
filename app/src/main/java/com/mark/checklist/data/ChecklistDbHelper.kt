package com.mark.checklist.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ChecklistDbHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE lists (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                is_default INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                list_id INTEGER NOT NULL,
                title TEXT NOT NULL,
                notes TEXT NOT NULL DEFAULT '',
                is_completed INTEGER NOT NULL DEFAULT 0,
                priority INTEGER NOT NULL DEFAULT 0,
                alarm_enabled INTEGER NOT NULL DEFAULT 0,
                alarm_time_millis INTEGER,
                alarm_hour INTEGER NOT NULL DEFAULT 9,
                alarm_minute INTEGER NOT NULL DEFAULT 0,
                repeat_rule TEXT NOT NULL DEFAULT 'once',
                repeat_days_mask INTEGER NOT NULL DEFAULT 0,
                alarm_sound_uri TEXT,
                alarm_sound_title TEXT NOT NULL DEFAULT 'Default Alarm',
                vibrate INTEGER NOT NULL DEFAULT 1,
                snooze_minutes INTEGER NOT NULL DEFAULT 10,
                gentle_wake INTEGER NOT NULL DEFAULT 0,
                auto_complete_on_dismiss INTEGER NOT NULL DEFAULT 0,
                snoozed_until_millis INTEGER,
                created_at INTEGER NOT NULL,
                completed_at INTEGER,
                FOREIGN KEY(list_id) REFERENCES lists(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE subtasks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                item_id INTEGER NOT NULL,
                title TEXT NOT NULL,
                is_completed INTEGER NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(item_id) REFERENCES items(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX idx_items_list ON items(list_id)")
        db.execSQL("CREATE INDEX idx_items_alarm ON items(alarm_enabled, is_completed)")
        db.execSQL("CREATE INDEX idx_subtasks_item ON subtasks(item_id)")

        seedInitialData(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema v1 — future migrations go here.
    }

    private fun seedInitialData(db: SQLiteDatabase) {
        val inboxId = insertList(db, "Inbox", 0, true)
        val personalId = insertList(db, "Personal", 1, false)
        insertList(db, "Work", 2, false)
        insertList(db, "Errands", 3, false)

        val now = System.currentTimeMillis()
        // Calm, helpful starter items with NO unsolicited ringing alarm armed.
        val welcomeId = insertItem(
            db = db,
            listId = inboxId,
            title = "Outline today's top three priorities",
            notes = "Tap to edit notes, add subtasks, or toggle a custom alarm.",
            priority = Priority.MEDIUM.level,
            isCompleted = false,
            alarmHour = 9,
            alarmMinute = 0,
            createdAt = now
        )
        insertSubtask(db, welcomeId, "Review calendar and messages", true, 0)
        insertSubtask(db, welcomeId, "Pick one focus block", false, 1)
        insertSubtask(db, welcomeId, "Set a reminder alarm if needed", false, 2)

        insertItem(
            db = db,
            listId = personalId,
            title = "Evening wind-down checklist",
            notes = "Enable the bell on this row to pick a custom time, repeat schedule, and tone.",
            priority = Priority.NONE.level,
            isCompleted = false,
            alarmHour = 21,
            alarmMinute = 30,
            createdAt = now - 60_000L
        )

        insertItem(
            db = db,
            listId = inboxId,
            title = "Tap the circle to mark items complete",
            notes = "Completed items tuck away neatly below.",
            priority = Priority.LOW.level,
            isCompleted = true,
            alarmHour = 9,
            alarmMinute = 0,
            createdAt = now - 120_000L,
            completedAt = now - 30_000L
        )
    }

    private fun insertList(db: SQLiteDatabase, name: String, sortOrder: Int, isDefault: Boolean): Long {
        val cv = ContentValues().apply {
            put("name", name)
            put("sort_order", sortOrder)
            put("is_default", if (isDefault) 1 else 0)
        }
        return db.insert("lists", null, cv)
    }

    private fun insertItem(
        db: SQLiteDatabase,
        listId: Long,
        title: String,
        notes: String,
        priority: Int,
        isCompleted: Boolean,
        alarmHour: Int,
        alarmMinute: Int,
        createdAt: Long,
        completedAt: Long? = null
    ): Long {
        val cv = ContentValues().apply {
            put("list_id", listId)
            put("title", title)
            put("notes", notes)
            put("is_completed", if (isCompleted) 1 else 0)
            put("priority", priority)
            put("alarm_enabled", 0)
            putNull("alarm_time_millis")
            put("alarm_hour", alarmHour)
            put("alarm_minute", alarmMinute)
            put("repeat_rule", RepeatRule.ONCE.key)
            put("repeat_days_mask", 0)
            put("alarm_sound_title", "Default Alarm")
            put("vibrate", 1)
            put("snooze_minutes", 10)
            put("gentle_wake", 0)
            put("auto_complete_on_dismiss", 0)
            put("created_at", createdAt)
            if (completedAt != null) put("completed_at", completedAt) else putNull("completed_at")
        }
        return db.insert("items", null, cv)
    }

    private fun insertSubtask(
        db: SQLiteDatabase,
        itemId: Long,
        title: String,
        isCompleted: Boolean,
        sortOrder: Int
    ) {
        val cv = ContentValues().apply {
            put("item_id", itemId)
            put("title", title)
            put("is_completed", if (isCompleted) 1 else 0)
            put("sort_order", sortOrder)
        }
        db.insert("subtasks", null, cv)
    }

    companion object {
        private const val DB_NAME = "mark_checklist.db"
        private const val DB_VERSION = 1
    }
}
