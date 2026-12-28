package com.mark.checklist.alarm

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.mark.checklist.MarkApplication
import com.mark.checklist.R
import com.mark.checklist.data.ChecklistItem
import com.mark.checklist.ui.MacCheckboxView
import com.mark.checklist.ui.Palette
import com.mark.checklist.ui.Ui
import com.mark.checklist.ui.Ui.enablePressFeedback
import com.mark.checklist.ui.Ui.tabularNums
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Calm macOS Clock-inspired full-screen alarm screen over the lock screen.
 * Strictly adheres to the 60-30-10 color palette with zero visual noise.
 */
class AlarmActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var titleView: TextView
    private lateinit var notesView: TextView
    private lateinit var subtasksCard: LinearLayout
    private lateinit var snoozeButton: TextView
    private lateinit var completeButton: TextView
    private lateinit var dismissButton: TextView

    private var itemId: Long = -1L
    private var snoozeMinutes: Int = 10
    private var isTest: Boolean = false
    private lateinit var palette: Palette

    private val finishReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            finish()
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableWakeOverLockScreen()

        val app = application as MarkApplication
        palette = Palette.of(this, app.prefs.themeMode)
        Ui.applySystemBars(this, palette)

        buildUi()
        applyIntent(intent)

        ContextCompat.registerReceiver(
            this,
            finishReceiver,
            IntentFilter(AlarmService.ACTION_FINISH_ALARM_UI),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(tickRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(finishReceiver) }
        handler.removeCallbacks(tickRunnable)
        super.onDestroy()
    }

    private fun enableWakeOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.canvas)
            setPadding(Ui.dpPx(context, 24), Ui.dpPx(context, 20), Ui.dpPx(context, 24), Ui.dpPx(context, 24))
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                Ui.dpPx(this, 24) + bars.left,
                Ui.dpPx(this, 28) + bars.top,
                Ui.dpPx(this, 24) + bars.right,
                Ui.dpPx(this, 24) + bars.bottom
            )
            insets
        }

        // Top subtle bell badge
        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(context, palette.accentSoft, 999f, palette.accentBorder, 0.75f)
            setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 6), Ui.dpPx(context, 14), Ui.dpPx(context, 6))
        }
        badgeRow.addView(Ui.makeIconView(this, R.drawable.ic_bell_active, palette.accent, 14))
        badgeRow.addView(TextView(this).apply {
            text = "Alarm"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 6), 0, 0, 0)
        })
        val badgeWrap = LinearLayout(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(badgeRow)
        }
        root.addView(badgeWrap, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // Large calm tabular clock
        clockView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f)
            typeface = Ui.FONT_REGULAR
            letterSpacing = -0.04f
            tabularNums()
            setTextColor(palette.inkPrimary)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dpPx(context, 36), 0, Ui.dpPx(context, 2))
        }
        root.addView(clockView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        dateView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Ui.FONT_REGULAR
            setTextColor(palette.inkSecondary)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dpPx(context, 32))
        }
        root.addView(dateView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // Scrollable item detail card
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(context, palette.surface, 18f, palette.hairline, 0.75f)
            setPadding(Ui.dpPx(context, 20), Ui.dpPx(context, 20), Ui.dpPx(context, 20), Ui.dpPx(context, 20))
        }
        titleView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Ui.FONT_MEDIUM
            letterSpacing = -0.02f
            setTextColor(palette.inkPrimary)
            setLineSpacing(Ui.dp(context, 3f), 1f)
        }
        card.addView(titleView)

        notesView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Ui.FONT_REGULAR
            setTextColor(palette.inkSecondary)
            setLineSpacing(Ui.dp(context, 3f), 1f)
            setPadding(0, Ui.dpPx(context, 8), 0, 0)
        }
        card.addView(notesView)

        subtasksCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, Ui.dpPx(context, 16), 0, 0)
        }
        card.addView(subtasksCard)

        scroll.addView(card)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        // Action stack (strict 60-30-10 hierarchy)
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dpPx(context, 20), 0, 0)
        }

        completeButton = TextView(this).apply {
            text = "Complete & Dismiss"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.onAccent)
            background = Ui.rippleRounded(context, palette.accent, 0x33FFFFFF, 14f)
            minimumHeight = Ui.dpPx(context, 54)
            enablePressFeedback(0.985f)
            setOnClickListener { sendAction(AlarmScheduler.ACTION_ALARM_COMPLETE) }
        }
        actions.addView(completeButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val secondaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dpPx(context, 10), 0, 0)
        }

        snoozeButton = TextView(this).apply {
            text = "Snooze 10m"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.inkPrimary)
            background = Ui.rippleRounded(
                context,
                palette.surface,
                palette.surfacePressed,
                14f,
                palette.hairline,
                0.75f
            )
            minimumHeight = Ui.dpPx(context, 50)
            enablePressFeedback(0.98f)
            setOnClickListener { sendAction(AlarmScheduler.ACTION_ALARM_SNOOZE) }
        }
        secondaryRow.addView(snoozeButton, LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        ).apply { marginEnd = Ui.dpPx(this@AlarmActivity, 6) })

        dismissButton = TextView(this).apply {
            text = "Dismiss"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.inkSecondary)
            background = Ui.rippleRounded(
                context,
                palette.surfaceSubtle,
                palette.surfacePressed,
                14f
            )
            minimumHeight = Ui.dpPx(context, 50)
            enablePressFeedback(0.98f)
            setOnClickListener { sendAction(AlarmScheduler.ACTION_ALARM_DISMISS) }
        }
        secondaryRow.addView(dismissButton, LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        ).apply { marginStart = Ui.dpPx(this@AlarmActivity, 6) })

        actions.addView(secondaryRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        root.addView(actions, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        setContentView(root)
        updateClock()
    }

    private fun applyIntent(intent: Intent) {
        itemId = intent.getLongExtra(AlarmScheduler.EXTRA_ITEM_ID, -1L)
        isTest = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
        snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, 10)

        val app = application as MarkApplication
        val item: ChecklistItem? = if (!isTest && itemId > 0L) app.repository.getItemById(itemId) else null

        val title = item?.title ?: intent.getStringExtra(AlarmScheduler.EXTRA_ITEM_TITLE) ?: "Checklist Alarm"
        val notes = item?.notes ?: intent.getStringExtra(AlarmScheduler.EXTRA_ITEM_NOTES) ?: ""
        snoozeMinutes = item?.snoozeMinutes ?: snoozeMinutes

        titleView.text = title
        notesView.text = notes
        notesView.visibility = if (notes.isBlank()) View.GONE else View.VISIBLE
        snoozeButton.text = "Snooze ${snoozeMinutes}m"
        completeButton.visibility = if (isTest) View.GONE else View.VISIBLE
        if (isTest) {
            dismissButton.text = "Stop Preview"
            dismissButton.setTextColor(palette.onAccent)
            dismissButton.background = Ui.rippleRounded(this, palette.accent, 0x33FFFFFF, 14f)
            snoozeButton.visibility = View.GONE
            (dismissButton.layoutParams as LinearLayout.LayoutParams).marginStart = 0
        } else {
            dismissButton.text = "Dismiss"
            dismissButton.setTextColor(palette.inkSecondary)
            dismissButton.background = Ui.rippleRounded(this, palette.surfaceSubtle, palette.surfacePressed, 14f)
            snoozeButton.visibility = View.VISIBLE
        }

        // Interactive subtasks right on the alarm screen
        subtasksCard.removeAllViews()
        if (item != null && item.subtasks.isNotEmpty()) {
            subtasksCard.visibility = View.VISIBLE
            subtasksCard.addView(View(this).apply {
                setBackgroundColor(palette.hairline)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dpPx(this, 1)
            ).apply { bottomMargin = Ui.dpPx(this@AlarmActivity, 12) })

            item.subtasks.forEach { sub ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dpPx(context, 4), 0, Ui.dpPx(context, 4))
                }
                val label = TextView(this).apply {
                    text = sub.title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTextColor(if (sub.isCompleted) palette.inkTertiary else palette.inkPrimary)
                    if (sub.isCompleted) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                }
                val cb = MacCheckboxView(this, palette).apply {
                    setChecked(sub.isCompleted, animate = false)
                    onToggle = { checked ->
                        app.repository.toggleSubtask(sub.id, checked)
                        label.setTextColor(if (checked) palette.inkTertiary else palette.inkPrimary)
                        label.paintFlags = if (checked) {
                            label.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                        } else {
                            label.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
                        }
                    }
                }
                row.addView(cb)
                row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = Ui.dpPx(this@AlarmActivity, 6)
                })
                subtasksCard.addView(row)
            }
        } else {
            subtasksCard.visibility = View.GONE
        }
    }

    private fun updateClock() {
        val now = Date()
        val timePattern = if (Ui.is24Hour(this)) "HH:mm" else "h:mm"
        clockView.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)
        dateView.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
    }

    private fun sendAction(action: String) {
        val intent = Intent(this, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmScheduler.EXTRA_ITEM_ID, itemId)
            putExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
            putExtra(AlarmScheduler.EXTRA_IS_TEST, isTest)
        }
        sendBroadcast(intent)
        finish()
    }
}
