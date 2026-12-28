package com.mark.checklist.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mark.checklist.R
import com.mark.checklist.data.AlarmScheduleCalculator
import com.mark.checklist.data.ChecklistItem
import com.mark.checklist.data.Priority
import com.mark.checklist.data.RepeatRule
import com.mark.checklist.ui.Ui.tabularNums

sealed class ListRow {
    data class Task(val item: ChecklistItem, val listName: String, val showListTag: Boolean) : ListRow()
    data class CompletedHeader(val count: Int, val expanded: Boolean) : ListRow()
    data class SectionLabel(val title: String, val trailing: String? = null) : ListRow()
}

class TaskAdapter(
    private val context: Context,
    private var palette: Palette,
    private val onToggleComplete: (ChecklistItem, Boolean) -> Unit,
    private val onToggleAlarm: (ChecklistItem, Boolean) -> Unit,
    private val onItemClick: (ChecklistItem) -> Unit,
    private val onToggleCompletedSection: () -> Unit,
    private val onClearCompleted: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var rows: List<ListRow> = emptyList()

    fun updatePalette(palette: Palette) {
        this.palette = palette
        notifyDataSetChanged()
    }

    fun submit(newRows: List<ListRow>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is ListRow.Task -> TYPE_TASK
        is ListRow.CompletedHeader -> TYPE_COMPLETED_HEADER
        is ListRow.SectionLabel -> TYPE_SECTION_LABEL
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        when (viewType) {
            TYPE_TASK -> TaskVH(buildTaskRowView(parent.context))
            TYPE_COMPLETED_HEADER -> HeaderVH(buildCompletedHeaderView(parent.context))
            else -> SectionVH(buildSectionLabelView(parent.context))
        }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is ListRow.Task -> (holder as TaskVH).bind(row)
            is ListRow.CompletedHeader -> (holder as HeaderVH).bind(row)
            is ListRow.SectionLabel -> (holder as SectionVH).bind(row)
        }
    }

    private fun buildTaskRowView(ctx: Context): LinearLayout {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(Ui.dpPx(ctx, 8), Ui.dpPx(ctx, 11), Ui.dpPx(ctx, 10), Ui.dpPx(ctx, 11))
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = Ui.dpPx(ctx, 8)
            }
        }

        val checkbox = MacCheckboxView(ctx, palette).apply {
            tag = "checkbox"
        }
        card.addView(checkbox, LinearLayout.LayoutParams(
            Ui.dpPx(ctx, 40),
            Ui.dpPx(ctx, 40)
        ).apply {
            topMargin = Ui.dpPx(ctx, -6)
        })

        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            tag = "textCol"
        }

        val title = TextView(ctx).apply {
            tag = "title"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.2f)
            typeface = Ui.FONT_MEDIUM
            letterSpacing = -0.01f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        textCol.addView(title)

        val notes = TextView(ctx).apply {
            tag = "notes"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Ui.FONT_REGULAR
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, Ui.dpPx(ctx, 2), 0, 0)
        }
        textCol.addView(notes)

        val metaRow = LinearLayout(ctx).apply {
            tag = "metaRow"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dpPx(ctx, 7), 0, 0)
        }

        // Alarm pill
        val alarmPill = LinearLayout(ctx).apply {
            tag = "alarmPill"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(ctx, 7), Ui.dpPx(ctx, 3.5f), Ui.dpPx(ctx, 8), Ui.dpPx(ctx, 3.5f))
        }
        val alarmIcon = ImageView(ctx).apply {
            tag = "alarmIcon"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        alarmPill.addView(alarmIcon, LinearLayout.LayoutParams(Ui.dpPx(ctx, 12), Ui.dpPx(ctx, 12)))
        val alarmText = TextView(ctx).apply {
            tag = "alarmText"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Ui.FONT_MEDIUM
            tabularNums()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(Ui.dpPx(ctx, 4), 0, 0, 0)
        }
        alarmPill.addView(alarmText)
        metaRow.addView(alarmPill, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = Ui.dpPx(ctx, 6) })

        // Subtask counter pill
        val subtaskPill = LinearLayout(ctx).apply {
            tag = "subtaskPill"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(ctx, 7), Ui.dpPx(ctx, 3.5f), Ui.dpPx(ctx, 7), Ui.dpPx(ctx, 3.5f))
        }
        val subtaskIcon = ImageView(ctx).apply {
            tag = "subtaskIcon"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        subtaskPill.addView(subtaskIcon, LinearLayout.LayoutParams(Ui.dpPx(ctx, 12), Ui.dpPx(ctx, 12)))
        val subtaskText = TextView(ctx).apply {
            tag = "subtaskText"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Ui.FONT_MEDIUM
            tabularNums()
            setPadding(Ui.dpPx(ctx, 4), 0, 0, 0)
        }
        subtaskPill.addView(subtaskText)
        metaRow.addView(subtaskPill, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = Ui.dpPx(ctx, 6) })

        // List name pill
        val listText = TextView(ctx).apply {
            tag = "listText"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f)
            typeface = Ui.FONT_REGULAR
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        metaRow.addView(listText)

        textCol.addView(metaRow)
        card.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = Ui.dpPx(ctx, 2)
            marginEnd = Ui.dpPx(ctx, 6)
        })

        // Right quick bell action
        val bellBtn = ImageView(ctx).apply {
            tag = "bellBtn"
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            isClickable = true
            isFocusable = true
            val p = Ui.dpPx(ctx, 9)
            setPadding(p, p, p, p)
        }
        card.addView(bellBtn, LinearLayout.LayoutParams(Ui.dpPx(ctx, 36), Ui.dpPx(ctx, 36)).apply {
            topMargin = Ui.dpPx(ctx, -4)
        })

        return card
    }

    private fun buildCompletedHeaderView(ctx: Context): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(ctx, 4), Ui.dpPx(ctx, 18), Ui.dpPx(ctx, 4), Ui.dpPx(ctx, 10))
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val chevron = ImageView(ctx).apply { tag = "chevron" }
        row.addView(chevron, LinearLayout.LayoutParams(Ui.dpPx(ctx, 16), Ui.dpPx(ctx, 16)))

        val label = TextView(ctx).apply {
            tag = "label"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Ui.FONT_MEDIUM
            tabularNums()
            setPadding(Ui.dpPx(ctx, 6), 0, 0, 0)
        }
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val clearBtn = TextView(ctx).apply {
            tag = "clearBtn"
            text = "Clear"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Ui.FONT_MEDIUM
            setPadding(Ui.dpPx(ctx, 10), Ui.dpPx(ctx, 4), Ui.dpPx(ctx, 10), Ui.dpPx(ctx, 4))
            isClickable = true
            isFocusable = true
        }
        row.addView(clearBtn)
        return row
    }

    private fun buildSectionLabelView(ctx: Context): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(ctx, 4), Ui.dpPx(ctx, 10), Ui.dpPx(ctx, 4), Ui.dpPx(ctx, 8))
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(TextView(ctx).apply {
            tag = "label"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Ui.FONT_MEDIUM
            letterSpacing = 0.02f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(ctx).apply {
            tag = "trailing"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            tabularNums()
        })
        return row
    }

    private inner class TaskVH(private val card: LinearLayout) : RecyclerView.ViewHolder(card) {
        private val checkbox = card.findViewWithTag<MacCheckboxView>("checkbox")
        private val title = card.findViewWithTag<TextView>("title")
        private val notes = card.findViewWithTag<TextView>("notes")
        private val metaRow = card.findViewWithTag<LinearLayout>("metaRow")
        private val alarmPill = card.findViewWithTag<LinearLayout>("alarmPill")
        private val alarmIcon = card.findViewWithTag<ImageView>("alarmIcon")
        private val alarmText = card.findViewWithTag<TextView>("alarmText")
        private val subtaskPill = card.findViewWithTag<LinearLayout>("subtaskPill")
        private val subtaskIcon = card.findViewWithTag<ImageView>("subtaskIcon")
        private val subtaskText = card.findViewWithTag<TextView>("subtaskText")
        private val listText = card.findViewWithTag<TextView>("listText")
        private val bellBtn = card.findViewWithTag<ImageView>("bellBtn")

        fun bind(row: ListRow.Task) {
            val item = row.item
            val now = System.currentTimeMillis()
            val is24h = Ui.is24Hour(context)

            card.background = Ui.rippleRounded(
                context,
                fill = palette.surface,
                rippleColor = palette.surfacePressed,
                radiusDp = 14f,
                strokeColor = palette.hairline,
                strokeWidthDp = 0.75f
            )
            card.alpha = if (item.isCompleted) 0.68f else 1f
            card.setOnClickListener { onItemClick(item) }

            // Priority ring accent subtly reflects urgency without violating 60-30-10
            val ringOverride = if (item.isCompleted) {
                null
            } else {
                when (item.priority) {
                    Priority.HIGH -> palette.priorityHigh
                    Priority.MEDIUM -> palette.priorityMedium
                    Priority.LOW -> palette.priorityLow
                    Priority.NONE -> null
                }
            }
            checkbox.updatePalette(palette)
            checkbox.setRingColorOverride(ringOverride)
            checkbox.onToggle = null
            checkbox.setChecked(item.isCompleted, animate = false)
            checkbox.onToggle = { checked -> onToggleComplete(item, checked) }

            title.text = item.title
            title.setTextColor(if (item.isCompleted) palette.inkTertiary else palette.inkPrimary)
            title.paintFlags = if (item.isCompleted) {
                title.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                title.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }

            if (item.notes.isNotBlank() && !item.isCompleted) {
                notes.visibility = View.VISIBLE
                notes.text = item.notes
                notes.setTextColor(palette.inkSecondary)
            } else {
                notes.visibility = View.GONE
            }

            var hasMeta = false

            // Alarm chip
            val trigger = item.effectiveTriggerMillis()
            if (item.alarmEnabled && !item.isCompleted && trigger != null) {
                hasMeta = true
                val overdue = AlarmScheduleCalculator.isOverdue(item, now)
                val pillFill = if (overdue) palette.dangerSoft else palette.accentSoft
                val pillStroke = if (overdue) palette.danger else palette.accentBorder
                val pillInk = if (overdue) palette.danger else palette.accent
                alarmPill.visibility = View.VISIBLE
                alarmPill.background = Ui.rounded(context, pillFill, 7f, pillStroke, 0.6f)
                alarmIcon.setImageDrawable(Ui.tintedIcon(context, R.drawable.ic_bell_active, pillInk))

                val baseLabel = if (item.snoozedUntilMillis != null) {
                    "Snoozed ${AlarmScheduleCalculator.formatTime(trigger, is24h)}"
                } else {
                    AlarmScheduleCalculator.formatCompactDateTime(trigger, now, is24h)
                }
                val suffix = when {
                    overdue -> " · ${AlarmScheduleCalculator.formatCountdown(trigger, now)}"
                    item.repeatRule != RepeatRule.ONCE -> " · ${AlarmScheduleCalculator.repeatSummary(item.repeatRule, item.repeatDaysMask)}"
                    else -> " · ${AlarmScheduleCalculator.formatCountdown(trigger, now)}"
                }
                alarmText.text = baseLabel + suffix
                alarmText.setTextColor(pillInk)
            } else {
                alarmPill.visibility = View.GONE
            }

            // Subtask chip
            if (item.subtasks.isNotEmpty()) {
                hasMeta = true
                val doneCount = item.subtasks.count { it.isCompleted }
                subtaskPill.visibility = View.VISIBLE
                subtaskPill.background = Ui.rounded(context, palette.surfaceSubtle, 7f)
                subtaskIcon.setImageDrawable(Ui.tintedIcon(context, R.drawable.ic_subtasks, palette.inkSecondary))
                subtaskText.text = "$doneCount/${item.subtasks.size}"
                subtaskText.setTextColor(palette.inkSecondary)
            } else {
                subtaskPill.visibility = View.GONE
            }

            // List name subtle text
            if (row.showListTag && !item.isCompleted) {
                hasMeta = true
                listText.visibility = View.VISIBLE
                listText.text = row.listName
                listText.setTextColor(palette.inkTertiary)
            } else {
                listText.visibility = View.GONE
            }

            metaRow.visibility = if (hasMeta) View.VISIBLE else View.GONE

            // Right quick bell toggle
            val bellActive = item.alarmEnabled && !item.isCompleted
            bellBtn.visibility = if (item.isCompleted) View.INVISIBLE else View.VISIBLE
            bellBtn.background = Ui.rippleRounded(
                context,
                fill = if (bellActive) palette.accentSoft else 0x00000000,
                rippleColor = palette.surfacePressed,
                radiusDp = 10f
            )
            bellBtn.setImageDrawable(
                Ui.tintedIcon(
                    context,
                    if (bellActive) R.drawable.ic_bell_active else R.drawable.ic_bell,
                    if (bellActive) palette.accent else palette.inkTertiary
                )
            )
            bellBtn.contentDescription = if (bellActive) "Turn off alarm" else "Enable alarm"
            bellBtn.setOnClickListener {
                Ui.run { it.tickHaptic() }
                onToggleAlarm(item, !bellActive)
            }
        }
    }

    private inner class HeaderVH(private val row: LinearLayout) : RecyclerView.ViewHolder(row) {
        private val chevron = row.findViewWithTag<ImageView>("chevron")
        private val label = row.findViewWithTag<TextView>("label")
        private val clearBtn = row.findViewWithTag<TextView>("clearBtn")

        fun bind(data: ListRow.CompletedHeader) {
            chevron.setImageDrawable(
                Ui.tintedIcon(
                    context,
                    if (data.expanded) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right,
                    palette.inkSecondary
                )
            )
            label.text = "Completed  ·  ${data.count}"
            label.setTextColor(palette.inkSecondary)
            clearBtn.setTextColor(palette.accent)
            clearBtn.background = Ui.rippleRounded(context, 0x00000000, palette.surfacePressed, 8f)
            clearBtn.visibility = if (data.count > 0) View.VISIBLE else View.GONE
            clearBtn.setOnClickListener { onClearCompleted() }
            row.setOnClickListener { onToggleCompletedSection() }
        }
    }

    private inner class SectionVH(private val row: LinearLayout) : RecyclerView.ViewHolder(row) {
        private val label = row.findViewWithTag<TextView>("label")
        private val trailing = row.findViewWithTag<TextView>("trailing")

        fun bind(data: ListRow.SectionLabel) {
            label.text = data.title
            label.setTextColor(palette.inkSecondary)
            trailing.text = data.trailing.orEmpty()
            trailing.setTextColor(palette.inkTertiary)
        }
    }

    companion object {
        private const val TYPE_TASK = 0
        private const val TYPE_COMPLETED_HEADER = 1
        private const val TYPE_SECTION_LABEL = 2
    }
}
