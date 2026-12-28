package com.mark.checklist.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.mark.checklist.R
import com.mark.checklist.data.AppPrefs
import com.mark.checklist.data.ChecklistItem
import com.mark.checklist.data.ChecklistRepository
import com.mark.checklist.data.TaskList
import com.mark.checklist.ui.Ui.tabularNums

object ListsSheet {

    fun show(
        context: Context,
        palette: Palette,
        repository: ChecklistRepository,
        selectedListId: Long,
        onSelectList: (Long) -> Unit
    ) {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundedTop(context, palette.canvas, 22f)
            setPadding(Ui.dpPx(context, 18), Ui.dpPx(context, 10), Ui.dpPx(context, 18), Ui.dpPx(context, 24))
        }

        // Drag handle
        val handle = View(context).apply {
            background = Ui.rounded(context, palette.hairline, 999f)
        }
        sheet.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, Ui.dpPx(context, 14))
            addView(handle, LinearLayout.LayoutParams(Ui.dpPx(context, 38), Ui.dpPx(context, 4)))
        })

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 2), 0, Ui.dpPx(context, 2), Ui.dpPx(context, 14))
        }
        header.addView(TextView(context).apply {
            text = "Lists"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Ui.FONT_MEDIUM
            letterSpacing = -0.02f
            setTextColor(palette.inkPrimary)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        header.addView(TextView(context).apply {
            text = "+ New List"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 10), Ui.dpPx(context, 6), Ui.dpPx(context, 10), Ui.dpPx(context, 6))
            background = Ui.rippleRounded(context, palette.accentSoft, palette.surfacePressed, 9f)
            setOnClickListener {
                promptListName(context, palette, "New List", "") { name ->
                    val created = repository.createList(name)
                    onSelectList(created.id)
                    dialog.dismiss()
                }
            }
        })
        sheet.addView(header)

        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(context, palette.surface, 14f, palette.hairline, 0.75f)
        }

        val items: List<ChecklistItem> = repository.getAllItems()
        val activeTotal = items.count { !it.isCompleted }

        fun addRow(
            title: String,
            count: Int,
            isSelected: Boolean,
            list: TaskList?,
            isLast: Boolean
        ) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 14), Ui.dpPx(context, 14), Ui.dpPx(context, 14))
                background = Ui.rippleRounded(
                    context,
                    if (isSelected) palette.accentSoft else 0x00000000,
                    palette.surfacePressed,
                    0f
                )
                setOnClickListener {
                    onSelectList(list?.id ?: AppPrefs.ALL_LISTS_ID)
                    dialog.dismiss()
                }
                if (list != null && !list.isDefault) {
                    setOnLongClickListener {
                        showListActions(context, palette, repository, list) {
                            dialog.dismiss()
                            show(context, palette, repository, selectedListId, onSelectList)
                        }
                        true
                    }
                }
            }

            if (isSelected) {
                row.addView(Ui.makeIconView(context, R.drawable.ic_check, palette.accent, 17).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = Ui.dpPx(context, 10)
                })
            } else {
                row.addView(View(context), LinearLayout.LayoutParams(Ui.dpPx(context, 27), Ui.dpPx(context, 1)))
            }

            row.addView(TextView(context).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = if (isSelected) Ui.FONT_MEDIUM else Ui.FONT_REGULAR
                setTextColor(if (isSelected) palette.accent else palette.inkPrimary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            row.addView(TextView(context).apply {
                text = count.toString()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                tabularNums()
                setTextColor(if (isSelected) palette.accent else palette.inkTertiary)
            })

            if (list != null && !list.isDefault) {
                row.addView(Ui.makeIconView(context, R.drawable.ic_trash, palette.inkTertiary, 16).apply {
                    val p = Ui.dpPx(context, 6)
                    setPadding(p, p, p, p)
                    layoutParams = LinearLayout.LayoutParams(Ui.dpPx(context, 28), Ui.dpPx(context, 28)).apply {
                        marginStart = Ui.dpPx(context, 8)
                    }
                    setOnClickListener {
                        confirmDeleteList(context, palette, repository, list) {
                            if (selectedListId == list.id) onSelectList(AppPrefs.ALL_LISTS_ID)
                            dialog.dismiss()
                        }
                    }
                })
            }

            card.addView(row)
            if (!isLast) {
                card.addView(View(context).apply { setBackgroundColor(palette.hairline) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dpPx(context, 1)).apply {
                        marginStart = Ui.dpPx(context, 42)
                    })
            }
        }

        val lists = repository.getLists()
        addRow("All Lists", activeTotal, selectedListId == AppPrefs.ALL_LISTS_ID, null, lists.isEmpty())
        lists.forEachIndexed { idx, list ->
            val count = items.count { it.listId == list.id && !it.isCompleted }
            addRow(list.name, count, selectedListId == list.id, list, idx == lists.lastIndex)
        }

        scroll.addView(card)
        sheet.addView(scroll)

        sheet.addView(TextView(context).apply {
            text = "Long-press a custom list to rename or remove it."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.inkTertiary)
            setPadding(Ui.dpPx(context, 4), Ui.dpPx(context, 12), 0, 0)
        })

        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.42f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
    }

    private fun showListActions(
        context: Context,
        palette: Palette,
        repository: ChecklistRepository,
        list: TaskList,
        onDone: () -> Unit
    ) {
        val options = arrayOf("Rename", "Delete List")
        AlertDialog.Builder(context, Ui.dialogTheme(palette))
            .setTitle(list.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> promptListName(context, palette, "Rename List", list.name) { newName ->
                        repository.renameList(list.id, newName)
                        onDone()
                    }
                    1 -> confirmDeleteList(context, palette, repository, list, onDone)
                }
            }
            .show()
    }

    private fun confirmDeleteList(
        context: Context,
        palette: Palette,
        repository: ChecklistRepository,
        list: TaskList,
        onDeleted: () -> Unit
    ) {
        AlertDialog.Builder(context, Ui.dialogTheme(palette))
            .setTitle("Delete \"${list.name}\"?")
            .setMessage("Items and alarms in this list will be permanently removed.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                repository.deleteList(list.id)
                onDeleted()
            }
            .show()
    }

    private fun promptListName(
        context: Context,
        palette: Palette,
        title: String,
        initial: String,
        onSave: (String) -> Unit
    ) {
        val input = EditText(context).apply {
            hint = "List name"
            setText(initial)
            setSelection(initial.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = Ui.rounded(context, palette.surfaceSubtle, 10f)
            setTextColor(palette.inkPrimary)
            setHintTextColor(palette.inkTertiary)
            setPadding(Ui.dpPx(context, 14), Ui.dpPx(context, 12), Ui.dpPx(context, 14), Ui.dpPx(context, 12))
        }
        val wrap = LinearLayout(context).apply {
            setPadding(Ui.dpPx(context, 20), Ui.dpPx(context, 12), Ui.dpPx(context, 20), Ui.dpPx(context, 4))
            addView(input, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        AlertDialog.Builder(context, Ui.dialogTheme(palette))
            .setTitle(title)
            .setView(wrap)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) onSave(text)
            }
            .show()
    }
}
