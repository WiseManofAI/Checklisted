package com.mark.checklist.ui

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import com.mark.checklist.R
import com.mark.checklist.data.AlarmScheduleCalculator
import com.mark.checklist.data.AppPrefs
import com.mark.checklist.data.ChecklistItem
import com.mark.checklist.data.Priority
import com.mark.checklist.data.RepeatRule
import com.mark.checklist.data.SubTask
import com.mark.checklist.data.TaskList
import com.mark.checklist.ui.Ui.enablePressFeedback
import com.mark.checklist.ui.Ui.tabularNums
import java.util.Calendar

object TaskEditorSheet {

    fun show(
        context: Context,
        palette: Palette,
        prefs: AppPrefs,
        lists: List<TaskList>,
        defaultListId: Long,
        existing: ChecklistItem?,
        startWithAlarmExpanded: Boolean = false,
        onPickSound: (currentUri: String?, callback: (String?, String) -> Unit) -> Unit,
        onSave: (ChecklistItem) -> Unit,
        onDelete: ((ChecklistItem) -> Unit)? = null
    ) {
        val isEditing = existing != null
        val is24h = Ui.is24Hour(context)

        // Editable draft state
        var selectedListId = existing?.listId ?: defaultListId
        var selectedPriority = existing?.priority ?: Priority.NONE
        val subtasks = (existing?.subtasks ?: emptyList()).toMutableList()

        val defaultCal = Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, 1)
            set(Calendar.MINUTE, (get(Calendar.MINUTE) / 5) * 5)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var alarmEnabled = existing?.alarmEnabled ?: startWithAlarmExpanded
        var alarmHour = existing?.alarmHour ?: defaultCal.get(Calendar.HOUR_OF_DAY)
        var alarmMinute = existing?.alarmMinute ?: defaultCal.get(Calendar.MINUTE)
        var selectedDateMillis = existing?.alarmTimeMillis ?: defaultCal.timeInMillis
        var repeatRule = existing?.repeatRule ?: RepeatRule.ONCE
        var repeatDaysMask = existing?.repeatDaysMask ?: 0
        var soundUri = existing?.alarmSoundUri ?: prefs.defaultAlarmSoundUri
        var soundTitle = existing?.alarmSoundTitle ?: prefs.defaultAlarmSoundTitle
        var vibrate = existing?.vibrate ?: prefs.defaultVibrate
        var snoozeMinutes = existing?.snoozeMinutes ?: prefs.defaultSnoozeMinutes
        var gentleWake = existing?.gentleWake ?: prefs.defaultGentleWake
        var autoComplete = existing?.autoCompleteOnDismiss ?: false

        var previewRingtone: Ringtone? = null
        var previewPlaying = false

        fun stopPreview(icon: ImageView? = null, label: TextView? = null) {
            runCatching { previewRingtone?.stop() }
            previewRingtone = null
            previewPlaying = false
            icon?.setImageDrawable(Ui.tintedIcon(context, R.drawable.ic_play, palette.accent))
            label?.text = "Preview"
        }

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setOnDismissListener { stopPreview() }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundedTop(context, palette.canvas, 22f)
            setPadding(0, Ui.dpPx(context, 10), 0, 0)
        }

        // Drag handle
        root.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, Ui.dpPx(context, 10))
            addView(View(context).apply {
                background = Ui.rounded(context, palette.hairline, 999f)
            }, LinearLayout.LayoutParams(Ui.dpPx(context, 38), Ui.dpPx(context, 4)))
        })

        // Sheet header: Cancel | New Item | Save
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 2), Ui.dpPx(context, 16), Ui.dpPx(context, 12))
        }
        val cancelBtn = TextView(context).apply {
            text = "Cancel"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTextColor(palette.inkSecondary)
            setPadding(Ui.dpPx(context, 4), Ui.dpPx(context, 6), Ui.dpPx(context, 10), Ui.dpPx(context, 6))
            setOnClickListener { dialog.dismiss() }
        }
        val sheetTitle = TextView(context).apply {
            text = if (isEditing) "Edit Item" else "New Item"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Ui.FONT_MEDIUM
            letterSpacing = -0.01f
            setTextColor(palette.inkPrimary)
        }
        val saveBtn = TextView(context).apply {
            text = "Save"
            gravity = Gravity.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 6), Ui.dpPx(context, 4), Ui.dpPx(context, 6))
        }
        header.addView(cancelBtn)
        header.addView(sheetTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(saveBtn)
        root.addView(header)

        // Subtle top divider
        root.addView(View(context).apply { setBackgroundColor(palette.hairline) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dpPx(context, 1)))

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = false
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 14), Ui.dpPx(context, 16), Ui.dpPx(context, 28))
        }

        fun makeCard(): LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(context, palette.surface, 14f, palette.hairline, 0.75f)
        }

        fun sectionLabel(text: String) {
            body.addView(TextView(context).apply {
                this.text = text.uppercase()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f)
                typeface = Ui.FONT_MEDIUM
                letterSpacing = 0.06f
                setTextColor(palette.inkSecondary)
                setPadding(Ui.dpPx(context, 4), Ui.dpPx(context, 16), 0, Ui.dpPx(context, 7))
            })
        }

        fun addDivider(parent: LinearLayout, startDp: Int = 16) {
            parent.addView(View(context).apply { setBackgroundColor(palette.hairline) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dpPx(context, 1)).apply {
                    marginStart = Ui.dpPx(context, startDp)
                })
        }

        // === TITLE & NOTES CARD ===
        val textCard = makeCard()
        val titleInput = EditText(context).apply {
            hint = "What needs to get done?"
            setText(existing?.title.orEmpty())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.inkPrimary)
            setHintTextColor(palette.inkTertiary)
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 3
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 14), Ui.dpPx(context, 16), Ui.dpPx(context, 10))
        }
        val notesInput = EditText(context).apply {
            hint = "Add notes or details"
            setText(existing?.notes.orEmpty())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Ui.FONT_REGULAR
            setTextColor(palette.inkSecondary)
            setHintTextColor(palette.inkTertiary)
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 1
            maxLines = 4
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 8), Ui.dpPx(context, 16), Ui.dpPx(context, 14))
        }
        textCard.addView(titleInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addDivider(textCard)
        textCard.addView(notesInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        body.addView(textCard)

        // === CUSTOM ALARM CARD ===
        sectionLabel("Custom Alarm")
        val alarmCard = makeCard()

        val livePreview = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Ui.FONT_MEDIUM
            tabularNums()
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 16), 0, Ui.dpPx(context, 16), Ui.dpPx(context, 12))
        }

        val dateLabelView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.inkPrimary)
        }

        val dateChipViews = mutableListOf<Pair<String, TextView>>()
        val timeChipViews = mutableListOf<Pair<String, TextView>>()
        val repeatChipViews = mutableListOf<Pair<RepeatRule, TextView>>()
        val dayToggleViews = mutableListOf<Pair<Int, TextView>>()
        val customDaysRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 14), Ui.dpPx(context, 6), Ui.dpPx(context, 14), Ui.dpPx(context, 12))
        }

        var hourPicker: NumberPicker? = null
        var minPicker: NumberPicker? = null
        var amPmPicker: NumberPicker? = null

        fun refreshAlarmPreview() {
            if (!alarmEnabled) {
                livePreview.visibility = View.GONE
                return
            }
            livePreview.visibility = View.VISIBLE
            val nextMillis = AlarmScheduleCalculator.computeNextTriggerMillis(
                hour = alarmHour,
                minute = alarmMinute,
                repeatRule = repeatRule,
                repeatDaysMask = repeatDaysMask,
                selectedDateMillis = selectedDateMillis
            )
            val dateText = AlarmScheduleCalculator.formatCompactDateTime(nextMillis, is24Hour = is24h)
            val countdown = AlarmScheduleCalculator.formatCountdown(nextMillis)
            val repeatText = if (repeatRule != RepeatRule.ONCE) {
                " · ${AlarmScheduleCalculator.repeatSummary(repeatRule, repeatDaysMask)}"
            } else ""
            livePreview.text = "Rings $dateText ($countdown)$repeatText"
            dateLabelView.text = AlarmScheduleCalculator.formatDateLabel(selectedDateMillis)
        }

        fun styleChip(tv: TextView, selected: Boolean) {
            tv.background = Ui.rounded(
                context,
                if (selected) palette.accentSoft else palette.surfaceSubtle,
                9f,
                if (selected) palette.accentBorder else null,
                0.75f
            )
            tv.setTextColor(if (selected) palette.accent else palette.inkSecondary)
            tv.typeface = if (selected) Ui.FONT_MEDIUM else Ui.FONT_REGULAR
        }

        fun refreshDateChipStyles() {
            val now = System.currentTimeMillis()
            val isToday = AlarmScheduleCalculator.isSameDay(selectedDateMillis, now)
            val isTomorrow = AlarmScheduleCalculator.isTomorrow(selectedDateMillis, now)
            dateChipViews.forEach { (key, tv) ->
                val active = when (key) {
                    "today" -> isToday
                    "tomorrow" -> isTomorrow
                    else -> !isToday && !isTomorrow
                }
                styleChip(tv, active)
            }
            dateLabelView.text = AlarmScheduleCalculator.formatDateLabel(selectedDateMillis)
        }

        fun refreshRepeatStyles() {
            repeatChipViews.forEach { (rule, tv) -> styleChip(tv, rule == repeatRule) }
            customDaysRow.visibility = if (repeatRule == RepeatRule.CUSTOM) View.VISIBLE else View.GONE
            dayToggleViews.forEach { (bit, tv) ->
                val active = (repeatDaysMask and bit) != 0
                tv.background = Ui.rounded(
                    context,
                    if (active) palette.accent else palette.surfaceSubtle,
                    999f
                )
                tv.setTextColor(if (active) palette.onAccent else palette.inkSecondary)
                tv.typeface = if (active) Ui.FONT_MEDIUM else Ui.FONT_REGULAR
            }
        }

        fun syncPickersFromState() {
            if (is24h) {
                hourPicker?.value = alarmHour
            } else {
                val h12 = when {
                    alarmHour == 0 -> 12
                    alarmHour > 12 -> alarmHour - 12
                    else -> alarmHour
                }
                hourPicker?.value = h12
                amPmPicker?.value = if (alarmHour >= 12) 1 else 0
            }
            minPicker?.value = alarmMinute
        }

        val alarmDetailsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (alarmEnabled) View.VISIBLE else View.GONE
        }

        val alarmSwitch = MacSwitchView(context, palette).apply {
            setChecked(alarmEnabled, animate = false)
            onCheckedChange = { checked ->
                alarmEnabled = checked
                alarmDetailsContainer.visibility = if (checked) View.VISIBLE else View.GONE
                if (!checked) stopPreview()
                refreshAlarmPreview()
            }
        }
        val alarmToggleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 12), Ui.dpPx(context, 14), Ui.dpPx(context, 12))
            addView(Ui.makeIconView(context, R.drawable.ic_bell_active, palette.accent, 18).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = Ui.dpPx(context, 10)
            })
            addView(TextView(context).apply {
                text = "Set Alarm"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Ui.FONT_MEDIUM
                setTextColor(palette.inkPrimary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(alarmSwitch)
            setOnClickListener {
                alarmSwitch.setChecked(!alarmSwitch.isChecked, animate = true)
                alarmEnabled = alarmSwitch.isChecked
                alarmDetailsContainer.visibility = if (alarmEnabled) View.VISIBLE else View.GONE
                if (!alarmEnabled) stopPreview()
                refreshAlarmPreview()
            }
        }
        alarmCard.addView(alarmToggleRow)
        alarmCard.addView(livePreview)

        // Details when alarm is ON
        addDivider(alarmDetailsContainer)

        // Inline macOS Clock NumberPicker wheel
        val wheelLabelRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 12), Ui.dpPx(context, 16), Ui.dpPx(context, 4))
        }
        wheelLabelRow.addView(TextView(context).apply {
            text = "Time"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.inkSecondary)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // Quick preset time chips
        fun makeQuickChip(label: String, onTap: () -> Unit): TextView = TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            tabularNums()
            setPadding(Ui.dpPx(context, 9), Ui.dpPx(context, 4.5f), Ui.dpPx(context, 9), Ui.dpPx(context, 4.5f))
            background = Ui.rippleRounded(context, palette.surfaceSubtle, palette.surfacePressed, 8f)
            setTextColor(palette.inkSecondary)
            setOnClickListener {
                Ui.run { it.tickHaptic() }
                onTap()
            }
        }

        val quickTimes = listOf(
            "+15m" to {
                val c = Calendar.getInstance().apply { add(Calendar.MINUTE, 15) }
                selectedDateMillis = c.timeInMillis
                alarmHour = c.get(Calendar.HOUR_OF_DAY)
                alarmMinute = c.get(Calendar.MINUTE)
            },
            "+1h" to {
                val c = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1) }
                selectedDateMillis = c.timeInMillis
                alarmHour = c.get(Calendar.HOUR_OF_DAY)
                alarmMinute = c.get(Calendar.MINUTE)
            },
            "09:00" to {
                alarmHour = 9
                alarmMinute = 0
            },
            "21:00" to {
                alarmHour = 21
                alarmMinute = 0
            }
        )
        quickTimes.forEachIndexed { idx, (label, action) ->
            val chip = makeQuickChip(label) {
                action()
                syncPickersFromState()
                refreshDateChipStyles()
                refreshAlarmPreview()
            }
            timeChipViews.add(label to chip)
            wheelLabelRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (idx > 0) marginStart = Ui.dpPx(context, 5)
            })
        }
        alarmDetailsContainer.addView(wheelLabelRow)

        val pickerContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.rounded(context, palette.surfaceSubtle, 12f)
            setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 4), Ui.dpPx(context, 12), Ui.dpPx(context, 4))
        }

        fun updateTimeFromPickers() {
            val h = hourPicker?.value ?: 9
            val m = minPicker?.value ?: 0
            alarmHour = if (is24h) {
                h
            } else {
                val isPm = (amPmPicker?.value ?: 0) == 1
                when {
                    h == 12 && !isPm -> 0
                    h == 12 && isPm -> 12
                    isPm -> h + 12
                    else -> h
                }
            }
            alarmMinute = m
            refreshAlarmPreview()
        }

        hourPicker = NumberPicker(context).apply {
            minValue = if (is24h) 0 else 1
            maxValue = if (is24h) 23 else 12
            wrapSelectorWheel = true
            descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            setFormatter { String.format("%02d", it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                textColor = palette.inkPrimary
                textSize = Ui.dp(context, 21f)
            }
            setOnValueChangedListener { _, _, _ -> updateTimeFromPickers() }
        }
        minPicker = NumberPicker(context).apply {
            minValue = 0
            maxValue = 59
            wrapSelectorWheel = true
            descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            setFormatter { String.format("%02d", it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                textColor = palette.inkPrimary
                textSize = Ui.dp(context, 21f)
            }
            setOnValueChangedListener { _, _, _ -> updateTimeFromPickers() }
        }

        pickerContainer.addView(hourPicker, LinearLayout.LayoutParams(Ui.dpPx(context, 68), Ui.dpPx(context, 126)))
        pickerContainer.addView(TextView(context).apply {
            text = ":"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.inkPrimary)
            setPadding(Ui.dpPx(context, 4), 0, Ui.dpPx(context, 4), Ui.dpPx(context, 2))
        })
        pickerContainer.addView(minPicker, LinearLayout.LayoutParams(Ui.dpPx(context, 68), Ui.dpPx(context, 126)))

        if (!is24h) {
            amPmPicker = NumberPicker(context).apply {
                minValue = 0
                maxValue = 1
                displayedValues = arrayOf("AM", "PM")
                wrapSelectorWheel = false
                descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    textColor = palette.inkPrimary
                    textSize = Ui.dp(context, 16f)
                }
                setOnValueChangedListener { _, _, _ -> updateTimeFromPickers() }
            }
            pickerContainer.addView(amPmPicker, LinearLayout.LayoutParams(Ui.dpPx(context, 64), Ui.dpPx(context, 126)).apply {
                marginStart = Ui.dpPx(context, 8)
            })
        }
        syncPickersFromState()

        alarmDetailsContainer.addView(LinearLayout(context).apply {
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 6), Ui.dpPx(context, 16), Ui.dpPx(context, 14))
            addView(pickerContainer, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        })
        addDivider(alarmDetailsContainer)

        // Date selector row
        val dateRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 11), Ui.dpPx(context, 16), Ui.dpPx(context, 11))
        }
        dateRow.addView(Ui.makeIconView(context, R.drawable.ic_calendar, palette.inkSecondary, 16).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = Ui.dpPx(context, 8)
        })
        dateRow.addView(dateLabelView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val dateChips = listOf(
            "today" to "Today",
            "tomorrow" to "Tomorrow",
            "pick" to "Pick…"
        )
        dateChips.forEachIndexed { idx, (key, label) ->
            val chip = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
                setPadding(Ui.dpPx(context, 10), Ui.dpPx(context, 5.5f), Ui.dpPx(context, 10), Ui.dpPx(context, 5.5f))
                setOnClickListener {
                    when (key) {
                        "today" -> {
                            selectedDateMillis = System.currentTimeMillis()
                            refreshDateChipStyles()
                            refreshAlarmPreview()
                        }
                        "tomorrow" -> {
                            selectedDateMillis = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, 1)
                            }.timeInMillis
                            refreshDateChipStyles()
                            refreshAlarmPreview()
                        }
                        "pick" -> {
                            val cal = Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
                            DatePickerDialog(
                                context,
                                Ui.dialogTheme(palette),
                                { _, year, month, dayOfMonth ->
                                    selectedDateMillis = Calendar.getInstance().apply {
                                        set(year, month, dayOfMonth, alarmHour, alarmMinute, 0)
                                        set(Calendar.MILLISECOND, 0)
                                    }.timeInMillis
                                    refreshDateChipStyles()
                                    refreshAlarmPreview()
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).apply {
                                datePicker.minDate = System.currentTimeMillis() - 60_000L
                            }.show()
                        }
                    }
                }
            }
            dateChipViews.add(key to chip)
            dateRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { if (idx > 0) marginStart = Ui.dpPx(context, 6) })
        }
        refreshDateChipStyles()
        alarmDetailsContainer.addView(dateRow)
        addDivider(alarmDetailsContainer)

        // Repeat selector
        val repeatHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 11), Ui.dpPx(context, 16), Ui.dpPx(context, 6))
        }
        repeatHeader.addView(Ui.makeIconView(context, R.drawable.ic_repeat, palette.inkSecondary, 15).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = Ui.dpPx(context, 8)
        })
        repeatHeader.addView(TextView(context).apply {
            text = "Repeat"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.inkPrimary)
        })
        alarmDetailsContainer.addView(repeatHeader)

        val repeatScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 2), Ui.dpPx(context, 16), Ui.dpPx(context, 10))
            clipToPadding = false
        }
        val repeatRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        RepeatRule.entries.forEachIndexed { idx, rule ->
            val chip = TextView(context).apply {
                text = rule.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(Ui.dpPx(context, 11), Ui.dpPx(context, 6), Ui.dpPx(context, 11), Ui.dpPx(context, 6))
                setOnClickListener {
                    repeatRule = rule
                    if (rule == RepeatRule.CUSTOM && repeatDaysMask == 0) {
                        repeatDaysMask = RepeatRule.MASK_WEEKDAYS
                    }
                    refreshRepeatStyles()
                    refreshAlarmPreview()
                }
            }
            repeatChipViews.add(rule to chip)
            repeatRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { if (idx > 0) marginStart = Ui.dpPx(context, 6) })
        }
        repeatScroll.addView(repeatRow)
        alarmDetailsContainer.addView(repeatScroll)

        // Custom day toggles M T W T F S S
        AlarmScheduleCalculator.DAY_SHORT_LABELS.forEachIndexed { idx, letter ->
            val bit = 1 shl idx
            val pill = TextView(context).apply {
                text = letter
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setOnClickListener {
                    val toggled = repeatDaysMask xor bit
                    if (toggled != 0) repeatDaysMask = toggled
                    refreshRepeatStyles()
                    refreshAlarmPreview()
                }
            }
            dayToggleViews.add(bit to pill)
            customDaysRow.addView(pill, LinearLayout.LayoutParams(0, Ui.dpPx(context, 34), 1f).apply {
                if (idx > 0) marginStart = Ui.dpPx(context, 5)
            })
        }
        alarmDetailsContainer.addView(customDaysRow)
        refreshRepeatStyles()
        addDivider(alarmDetailsContainer)

        // Alarm Sound row + live Preview button
        val soundNameView = TextView(context).apply {
            text = soundTitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(palette.inkSecondary)
            maxLines = 1
        }
        val previewIcon = Ui.makeIconView(context, R.drawable.ic_play, palette.accent, 13)
        val previewText = TextView(context).apply {
            text = "Preview"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 4), 0, 0, 0)
        }
        val previewBtn = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleRounded(context, palette.accentSoft, palette.surfacePressed, 8f)
            setPadding(Ui.dpPx(context, 9), Ui.dpPx(context, 5.5f), Ui.dpPx(context, 10), Ui.dpPx(context, 5.5f))
            addView(previewIcon)
            addView(previewText)
            setOnClickListener {
                if (previewPlaying) {
                    stopPreview(previewIcon, previewText)
                } else {
                    val uri = soundUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    if (uri != null) {
                        val rt = RingtoneManager.getRingtone(context, uri)
                        rt?.audioAttributes = AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                        runCatching { rt?.play() }
                        previewRingtone = rt
                        previewPlaying = true
                        previewIcon.setImageDrawable(Ui.tintedIcon(context, R.drawable.ic_stop, palette.accent))
                        previewText.text = "Stop"
                    }
                }
            }
        }
        val soundRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 11), Ui.dpPx(context, 14), Ui.dpPx(context, 11))
            background = Ui.rippleRounded(context, 0x00000000, palette.surfacePressed, 0f)
            setOnClickListener {
                stopPreview(previewIcon, previewText)
                onPickSound(soundUri) { newUri, newTitle ->
                    soundUri = newUri
                    soundTitle = newTitle
                    soundNameView.text = newTitle
                }
            }
            val left = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = "Alarm Tone"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTextColor(palette.inkPrimary)
                })
                addView(soundNameView)
            }
            addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dpPx(context, 10)
            })
            addView(previewBtn)
        }
        alarmDetailsContainer.addView(soundRow)
        addDivider(alarmDetailsContainer)

        // Snooze selector
        val snoozeOptions = listOf(5, 10, 15, 30)
        val snoozeWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 10), Ui.dpPx(context, 16), Ui.dpPx(context, 12))
            addView(TextView(context).apply {
                text = "Snooze Duration"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTextColor(palette.inkSecondary)
                setPadding(0, 0, 0, Ui.dpPx(context, 7))
            })
            addView(MacSegmentedControl(
                context,
                palette,
                snoozeOptions.map { "${it}m" },
                snoozeOptions.indexOf(snoozeMinutes).coerceAtLeast(1)
            ).apply {
                onSelect = { idx -> snoozeMinutes = snoozeOptions[idx] }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dpPx(context, 34)))
        }
        alarmDetailsContainer.addView(snoozeWrap)
        addDivider(alarmDetailsContainer)

        fun addSwitchOption(label: String, initial: Boolean, onChange: (Boolean) -> Unit) {
            val sw = MacSwitchView(context, palette).apply {
                setChecked(initial, animate = false)
                onCheckedChange = onChange
            }
            alarmDetailsContainer.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 9), Ui.dpPx(context, 14), Ui.dpPx(context, 9))
                addView(TextView(context).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(palette.inkPrimary)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(sw)
                setOnClickListener {
                    sw.setChecked(!sw.isChecked, animate = true)
                    onChange(sw.isChecked)
                }
            })
        }

        addSwitchOption("Vibrate", vibrate) { vibrate = it }
        addDivider(alarmDetailsContainer)
        addSwitchOption("Gentle wake (fade in 15s)", gentleWake) { gentleWake = it }
        addDivider(alarmDetailsContainer)
        addSwitchOption("Auto-complete on dismiss", autoComplete) { autoComplete = it }

        alarmCard.addView(alarmDetailsContainer)
        body.addView(alarmCard)
        refreshAlarmPreview()

        // === SUBTASKS CARD ===
        sectionLabel("Checklist Steps")
        val subtasksCard = makeCard()
        val subtasksList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        fun renderSubtasks() {
            subtasksList.removeAllViews()
            subtasks.forEachIndexed { idx, sub ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(Ui.dpPx(context, 8), Ui.dpPx(context, 5), Ui.dpPx(context, 10), Ui.dpPx(context, 5))
                }
                val label = TextView(context).apply {
                    text = sub.title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTextColor(if (sub.isCompleted) palette.inkTertiary else palette.inkPrimary)
                    if (sub.isCompleted) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                }
                val cb = MacCheckboxView(context, palette).apply {
                    setChecked(sub.isCompleted, animate = false)
                    onToggle = { checked ->
                        subtasks[idx] = subtasks[idx].copy(isCompleted = checked)
                        label.setTextColor(if (checked) palette.inkTertiary else palette.inkPrimary)
                        label.paintFlags = if (checked) {
                            label.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                        } else {
                            label.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
                        }
                    }
                }
                val removeBtn = Ui.makeIconView(context, R.drawable.ic_close, palette.inkTertiary, 15).apply {
                    val p = Ui.dpPx(context, 8)
                    setPadding(p, p, p, p)
                    layoutParams = LinearLayout.LayoutParams(Ui.dpPx(context, 32), Ui.dpPx(context, 32))
                    setOnClickListener {
                        subtasks.removeAt(idx)
                        renderSubtasks()
                    }
                }
                row.addView(cb)
                row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(removeBtn)
                subtasksList.addView(row)
                addDivider(subtasksList, 44)
            }
        }
        renderSubtasks()
        subtasksCard.addView(subtasksList)

        val addSubInput = EditText(context).apply {
            hint = "Add a step…"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.inkPrimary)
            setHintTextColor(palette.inkTertiary)
            background = null
            imeOptions = EditorInfo.IME_ACTION_DONE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 12), Ui.dpPx(context, 10), Ui.dpPx(context, 12))
        }
        fun addPendingSubtask() {
            val txt = addSubInput.text.toString().trim()
            if (txt.isNotEmpty()) {
                subtasks.add(SubTask(title = txt, sortOrder = subtasks.size))
                addSubInput.setText("")
                renderSubtasks()
            }
        }
        addSubInput.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                addPendingSubtask()
                true
            } else false
        }
        val addSubRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(addSubInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = "Add"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Ui.FONT_MEDIUM
                setTextColor(palette.accent)
                setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 10), Ui.dpPx(context, 16), Ui.dpPx(context, 10))
                setOnClickListener { addPendingSubtask() }
            })
        }
        subtasksCard.addView(addSubRow)
        body.addView(subtasksCard)

        // === ORGANIZE CARD (LIST & PRIORITY) ===
        sectionLabel("Organize")
        val orgCard = makeCard()
        val listScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(Ui.dpPx(context, 14), Ui.dpPx(context, 12), Ui.dpPx(context, 14), Ui.dpPx(context, 12))
            clipToPadding = false
        }
        val listRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val listChips = mutableListOf<Pair<Long, TextView>>()
        lists.forEachIndexed { idx, list ->
            val chip = TextView(context).apply {
                text = list.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 6.5f), Ui.dpPx(context, 12), Ui.dpPx(context, 6.5f))
                setOnClickListener {
                    selectedListId = list.id
                    listChips.forEach { (id, tv) -> styleChip(tv, id == selectedListId) }
                }
            }
            styleChip(chip, list.id == selectedListId)
            listChips.add(list.id to chip)
            listRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { if (idx > 0) marginStart = Ui.dpPx(context, 7) })
        }
        listScroll.addView(listRow)
        orgCard.addView(listScroll)
        addDivider(orgCard)

        val priorityWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dpPx(context, 14), Ui.dpPx(context, 10), Ui.dpPx(context, 14), Ui.dpPx(context, 12))
            addView(TextView(context).apply {
                text = "Priority"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(palette.inkSecondary)
                setPadding(Ui.dpPx(context, 2), 0, 0, Ui.dpPx(context, 7))
            })
            val pList = Priority.entries
            addView(MacSegmentedControl(
                context,
                palette,
                pList.map { it.label },
                pList.indexOf(selectedPriority).coerceAtLeast(0)
            ).apply {
                onSelect = { idx -> selectedPriority = pList[idx] }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dpPx(context, 34)))
        }
        orgCard.addView(priorityWrap)
        body.addView(orgCard)

        // Delete button when editing
        if (isEditing && existing != null && onDelete != null) {
            val delBtn = TextView(context).apply {
                text = "Delete Item"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Ui.FONT_MEDIUM
                setTextColor(palette.danger)
                minimumHeight = Ui.dpPx(context, 48)
                background = Ui.rippleRounded(context, palette.surface, palette.dangerSoft, 14f, palette.hairline, 0.75f)
                enablePressFeedback(0.985f)
                setOnClickListener {
                    AlertDialog.Builder(context, Ui.dialogTheme(palette))
                        .setTitle("Delete item?")
                        .setMessage("This removes \"${existing.title}\" and cancels any scheduled alarm.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            onDelete(existing)
                            dialog.dismiss()
                        }
                        .show()
                }
            }
            body.addView(delBtn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dpPx(context, 18) })
        }

        // Save handler
        saveBtn.setOnClickListener {
            addPendingSubtask()
            val cleanTitle = titleInput.text.toString().trim()
            if (cleanTitle.isEmpty()) {
                titleInput.error = "Enter a title"
                titleInput.requestFocus()
                return@setOnClickListener
            }
            val triggerMillis = if (alarmEnabled) {
                AlarmScheduleCalculator.computeNextTriggerMillis(
                    hour = alarmHour,
                    minute = alarmMinute,
                    repeatRule = repeatRule,
                    repeatDaysMask = repeatDaysMask,
                    selectedDateMillis = selectedDateMillis
                )
            } else null

            val item = (existing ?: ChecklistItem(title = cleanTitle)).copy(
                listId = selectedListId,
                title = cleanTitle,
                notes = notesInput.text.toString().trim(),
                priority = selectedPriority,
                alarmEnabled = alarmEnabled,
                alarmTimeMillis = triggerMillis,
                alarmHour = alarmHour,
                alarmMinute = alarmMinute,
                repeatRule = repeatRule,
                repeatDaysMask = repeatDaysMask,
                alarmSoundUri = soundUri,
                alarmSoundTitle = soundTitle,
                vibrate = vibrate,
                snoozeMinutes = snoozeMinutes,
                gentleWake = gentleWake,
                autoCompleteOnDismiss = autoComplete,
                isCompleted = if (alarmEnabled) false else (existing?.isCompleted ?: false),
                completedAt = if (alarmEnabled) null else existing?.completedAt,
                subtasks = subtasks.toList()
            )
            onSave(item)
            dialog.dismiss()
        }

        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            val maxHeight = (context.resources.displayMetrics.heightPixels * 0.90f).toInt()
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxHeight)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setDimAmount(0.45f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
        if (!isEditing) {
            titleInput.requestFocus()
        }
    }
}
