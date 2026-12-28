package com.mark.checklist

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mark.checklist.alarm.AlarmScheduler
import com.mark.checklist.data.AlarmScheduleCalculator
import com.mark.checklist.data.AppPrefs
import com.mark.checklist.data.ChecklistItem
import com.mark.checklist.data.SmartFilter
import com.mark.checklist.data.ThemeMode
import com.mark.checklist.ui.ListRow
import com.mark.checklist.ui.ListsSheet
import com.mark.checklist.ui.MacSegmentedControl
import com.mark.checklist.ui.Palette
import com.mark.checklist.ui.ProgressRingView
import com.mark.checklist.ui.SettingsSheet
import com.mark.checklist.ui.TaskAdapter
import com.mark.checklist.ui.TaskEditorSheet
import com.mark.checklist.ui.Ui
import com.mark.checklist.ui.Ui.enablePressFeedback
import com.mark.checklist.ui.Ui.tabularNums

class MainActivity : ComponentActivity() {

    private lateinit var app: MarkApplication
    private lateinit var palette: Palette

    private var activeFilter: SmartFilter = SmartFilter.ALL
    private var selectedListId: Long = AppPrefs.ALL_LISTS_ID
    private var searchQuery: String = ""
    private var searchExpanded: Boolean = false

    private var pendingSoundCallback: ((String?, String) -> Unit)? = null
    private var undoAction: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())

    // Key UI refs
    private lateinit var rootFrame: FrameLayout
    private lateinit var listTitleText: TextView
    private lateinit var listSubtitleText: TextView
    private lateinit var searchWrap: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var permissionBanner: LinearLayout
    private lateinit var permissionBannerText: TextView
    private lateinit var progressRing: ProgressRingView
    private lateinit var progressHeadline: TextView
    private lateinit var progressSubtext: TextView
    private lateinit var nextAlarmPill: LinearLayout
    private lateinit var nextAlarmText: TextView
    private lateinit var segmented: MacSegmentedControl
    private lateinit var recycler: RecyclerView
    private lateinit var emptyState: LinearLayout
    private lateinit var emptyTitle: TextView
    private lateinit var emptySubtitle: TextView
    private lateinit var emptyCta: TextView
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView
    private lateinit var adapter: TaskAdapter

    private val repoListener: () -> Unit = {
        runOnUiThread { render() }
    }

    private val countdownTick = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 30_000L)
        }
    }

    private val hideUndoRunnable = Runnable {
        undoBar.animate().alpha(0f).translationY(Ui.dp(this, 16f)).setDuration(180L).withEndAction {
            undoBar.visibility = View.GONE
            undoAction = null
        }.start()
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { renderPermissionBanner() }

    private val ringtonePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            val title = if (uri == null) {
                "Silent"
            } else {
                runCatching { RingtoneManager.getRingtone(this, uri)?.getTitle(this) }
                    .getOrNull() ?: "Custom Alarm"
            }
            pendingSoundCallback?.invoke(uri?.toString(), title)
        }
        pendingSoundCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as MarkApplication
        selectedListId = app.prefs.selectedListId
        palette = Palette.of(this, app.prefs.themeMode)
        Ui.applySystemBars(this, palette)

        buildScreen()
        app.repository.addListener(repoListener)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
        handler.removeCallbacks(countdownTick)
        handler.postDelayed(countdownTick, 30_000L)
    }

    override fun onPause() {
        handler.removeCallbacks(countdownTick)
        super.onPause()
    }

    override fun onDestroy() {
        app.repository.removeListener(repoListener)
        handler.removeCallbacks(countdownTick)
        handler.removeCallbacks(hideUndoRunnable)
        super.onDestroy()
    }

    private fun buildScreen() {
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(palette.canvas)
        }

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val baseH = Ui.dpPx(this, 18)
        val fabRef = arrayOfNulls<View>(1)
        val undoRef = arrayOfNulls<View>(1)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            mainCol.setPadding(bars.left, bars.top + Ui.dpPx(this, 8), bars.right, 0)
            recycler.setPadding(
                baseH,
                Ui.dpPx(this, 6),
                baseH,
                bars.bottom + Ui.dpPx(this, 96)
            )
            fabRef[0]?.let { fab ->
                val lp = fab.layoutParams as FrameLayout.LayoutParams
                lp.bottomMargin = bars.bottom + Ui.dpPx(this, 20)
                lp.marginEnd = bars.right + Ui.dpPx(this, 20)
                fab.layoutParams = lp
            }
            undoRef[0]?.let { bar ->
                val lp = bar.layoutParams as FrameLayout.LayoutParams
                lp.bottomMargin = bars.bottom + Ui.dpPx(this, 22)
                lp.marginStart = bars.left + Ui.dpPx(this, 18)
                lp.marginEnd = bars.right + Ui.dpPx(this, 118)
                bar.layoutParams = lp
            }
            insets
        }

        // === TOP MACOS HEADER ===
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(baseH, Ui.dpPx(context, 8), Ui.dpPx(context, 12), Ui.dpPx(context, 8))
        }

        val titleBtn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rippleRounded(context, 0x00000000, palette.surfacePressed, 10f)
            setPadding(Ui.dpPx(context, 4), Ui.dpPx(context, 4), Ui.dpPx(context, 10), Ui.dpPx(context, 4))
            setOnClickListener {
                ListsSheet.show(
                    context = this@MainActivity,
                    palette = palette,
                    repository = app.repository,
                    selectedListId = selectedListId
                ) { chosenId ->
                    selectedListId = chosenId
                    app.prefs.selectedListId = chosenId
                    render()
                }
            }
        }
        val titleLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listTitleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Ui.FONT_MEDIUM
            letterSpacing = -0.03f
            setTextColor(palette.inkPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleLine.addView(listTitleText)
        titleLine.addView(Ui.makeIconView(this, R.drawable.ic_chevron_down, palette.inkSecondary, 18).apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = Ui.dpPx(this@MainActivity, 4)
                topMargin = Ui.dpPx(this@MainActivity, 2)
            }
        })
        titleBtn.addView(titleLine)

        listSubtitleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            tabularNums()
            setTextColor(palette.inkSecondary)
            setPadding(Ui.dpPx(context, 1), Ui.dpPx(context, 1), 0, 0)
        }
        titleBtn.addView(listSubtitleText)
        topBar.addView(titleBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        fun iconBtn(resId: Int, desc: String, onClick: () -> Unit): ImageView = ImageView(this).apply {
            setImageDrawable(Ui.tintedIcon(context, resId, palette.inkPrimary))
            contentDescription = desc
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val p = Ui.dpPx(context, 10)
            setPadding(p, p, p, p)
            background = Ui.rippleRounded(context, palette.surface, palette.surfacePressed, 11f, palette.hairline, 0.75f)
            enablePressFeedback(0.94f)
            setOnClickListener { onClick() }
        }

        topBar.addView(iconBtn(R.drawable.ic_search, "Search") { toggleSearch() },
            LinearLayout.LayoutParams(Ui.dpPx(this, 40), Ui.dpPx(this, 40)).apply {
                marginEnd = Ui.dpPx(this@MainActivity, 8)
            })
        topBar.addView(iconBtn(R.drawable.ic_settings, "Preferences") { openSettings() },
            LinearLayout.LayoutParams(Ui.dpPx(this, 40), Ui.dpPx(this, 40)))
        mainCol.addView(topBar)

        // === COLLAPSIBLE SEARCH BAR ===
        searchWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = Ui.rounded(context, palette.surfaceSubtle, 11f)
            setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 2), Ui.dpPx(context, 6), Ui.dpPx(context, 2))
        }
        searchWrap.addView(Ui.makeIconView(this, R.drawable.ic_search, palette.inkTertiary, 16))
        searchInput = EditText(this).apply {
            hint = "Search checklists or notes"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(palette.inkPrimary)
            setHintTextColor(palette.inkTertiary)
            background = null
            maxLines = 1
            isSingleLine = true
            setPadding(Ui.dpPx(context, 8), Ui.dpPx(context, 9), Ui.dpPx(context, 8), Ui.dpPx(context, 9))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty()
                    render()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        searchWrap.addView(searchInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        searchWrap.addView(Ui.makeIconView(this, R.drawable.ic_close, palette.inkTertiary, 16).apply {
            val p = Ui.dpPx(context, 8)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(Ui.dpPx(context, 32), Ui.dpPx(context, 32))
            setOnClickListener {
                searchInput.setText("")
                toggleSearch(forceClose = true)
            }
        })
        mainCol.addView(searchWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(baseH, Ui.dpPx(this@MainActivity, 2), baseH, Ui.dpPx(this@MainActivity, 8))
        })

        // === OPTIONAL PERMISSION BANNER (ONLY IF ARMED ALARM + PERMISSION MISSING) ===
        permissionBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = Ui.rounded(context, palette.accentSoft, 12f, palette.accentBorder, 0.75f)
            setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 9), Ui.dpPx(context, 10), Ui.dpPx(context, 9))
        }
        permissionBanner.addView(Ui.makeIconView(this, R.drawable.ic_bell_active, palette.accent, 15).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = Ui.dpPx(context, 8)
        })
        permissionBannerText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.inkPrimary)
        }
        permissionBanner.addView(permissionBannerText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        permissionBanner.addView(TextView(this).apply {
            text = "Allow"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 10), Ui.dpPx(context, 4), Ui.dpPx(context, 6), Ui.dpPx(context, 4))
            setOnClickListener { fixMissingAlarmPermission() }
        })
        mainCol.addView(permissionBanner, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(baseH, 0, baseH, Ui.dpPx(this@MainActivity, 10))
        })

        // === SUMMARY PROGRESS & NEXT ALARM CARD ===
        val summaryCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(context, palette.surface, 16f, palette.hairline, 0.75f)
            setPadding(Ui.dpPx(context, 14), Ui.dpPx(context, 13), Ui.dpPx(context, 14), Ui.dpPx(context, 13))
        }
        progressRing = ProgressRingView(this, palette)
        summaryCard.addView(progressRing, LinearLayout.LayoutParams(Ui.dpPx(this, 48), Ui.dpPx(this, 48)))

        val summaryMid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dpPx(context, 12), 0, Ui.dpPx(context, 8), 0)
        }
        progressHeadline = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Ui.FONT_MEDIUM
            tabularNums()
            setTextColor(palette.inkPrimary)
        }
        progressSubtext = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
            tabularNums()
            setTextColor(palette.inkSecondary)
            setPadding(0, Ui.dpPx(context, 2), 0, 0)
        }
        summaryMid.addView(progressHeadline)
        summaryMid.addView(progressSubtext)
        summaryCard.addView(summaryMid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        nextAlarmPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleRounded(context, palette.accentSoft, palette.surfacePressed, 10f, palette.accentBorder, 0.75f)
            setPadding(Ui.dpPx(context, 9), Ui.dpPx(context, 6), Ui.dpPx(context, 10), Ui.dpPx(context, 6))
            setOnClickListener {
                activeFilter = SmartFilter.ALARMS
                segmented.setSelectedIndex(SmartFilter.ALARMS.ordinal, animate = true)
                render()
            }
        }
        nextAlarmPill.addView(Ui.makeIconView(this, R.drawable.ic_bell_active, palette.accent, 13))
        nextAlarmText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Ui.FONT_MEDIUM
            tabularNums()
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 5), 0, 0, 0)
        }
        nextAlarmPill.addView(nextAlarmText)
        summaryCard.addView(nextAlarmPill)

        mainCol.addView(summaryCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(baseH, Ui.dpPx(this@MainActivity, 2), baseH, Ui.dpPx(this@MainActivity, 12))
        })

        // === MACOS SEGMENTED FILTER BAR ===
        segmented = MacSegmentedControl(
            this,
            palette,
            SmartFilter.entries.map { it.label },
            activeFilter.ordinal
        ).apply {
            onSelect = { idx ->
                activeFilter = SmartFilter.entries[idx]
                render()
            }
        }
        mainCol.addView(segmented, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Ui.dpPx(this, 36)
        ).apply {
            setMargins(baseH, 0, baseH, Ui.dpPx(this@MainActivity, 10))
        })

        // === CHECKLIST LIST + EMPTY STATE ===
        val listHost = FrameLayout(this)

        adapter = TaskAdapter(
            context = this,
            palette = palette,
            onToggleComplete = { item, checked ->
                app.repository.setCompleted(item.id, checked)
                if (checked) {
                    showUndo("Completed \"${item.title.take(24)}\"") {
                        app.repository.setCompleted(item.id, false)
                    }
                }
            },
            onToggleAlarm = { item, enabled ->
                if (enabled) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    // Open editor focused on alarm if never configured, else toggle directly!
                    if (item.alarmTimeMillis == null) {
                        openEditor(existing = item, expandAlarm = true)
                    } else {
                        val updated = app.repository.toggleAlarmEnabled(item.id, true)
                        val trigger = updated?.effectiveTriggerMillis()
                        if (trigger != null) {
                            showUndo("Alarm set for ${AlarmScheduleCalculator.formatCompactDateTime(trigger, is24Hour = Ui.is24Hour(this))}") {
                                app.repository.toggleAlarmEnabled(item.id, false)
                            }
                        }
                    }
                } else {
                    app.repository.toggleAlarmEnabled(item.id, false)
                    showUndo("Alarm turned off") {
                        app.repository.toggleAlarmEnabled(item.id, true)
                    }
                }
            },
            onItemClick = { item -> openEditor(existing = item, expandAlarm = false) },
            onToggleCompletedSection = {
                app.prefs.completedExpanded = !app.prefs.completedExpanded
                render()
            },
            onClearCompleted = { confirmClearCompleted() }
        )

        recycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            this.adapter = this@MainActivity.adapter
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        listHost.addView(recycler, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        emptyState = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(Ui.dpPx(context, 40), Ui.dpPx(context, 24), Ui.dpPx(context, 40), Ui.dpPx(context, 90))
        }
        val emptyIconWrap = FrameLayout(this).apply {
            background = Ui.rounded(context, palette.surface, 18f, palette.hairline, 0.75f)
            val iv = Ui.makeIconView(context, R.drawable.ic_check, palette.inkTertiary, 24)
            addView(iv, FrameLayout.LayoutParams(Ui.dpPx(context, 24), Ui.dpPx(context, 24), Gravity.CENTER))
        }
        emptyState.addView(emptyIconWrap, LinearLayout.LayoutParams(Ui.dpPx(this, 56), Ui.dpPx(this, 56)))
        emptyTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.inkPrimary)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dpPx(context, 16), 0, Ui.dpPx(context, 6))
        }
        emptySubtitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(palette.inkSecondary)
            gravity = Gravity.CENTER
            setLineSpacing(Ui.dp(context, 2f), 1f)
        }
        emptyCta = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.accent)
            background = Ui.rippleRounded(context, palette.accentSoft, palette.surfacePressed, 10f, palette.accentBorder, 0.75f)
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 9), Ui.dpPx(context, 16), Ui.dpPx(context, 9))
            setOnClickListener {
                openEditor(existing = null, expandAlarm = activeFilter == SmartFilter.ALARMS)
            }
        }
        emptyState.addView(emptyTitle)
        emptyState.addView(emptySubtitle)
        emptyState.addView(emptyCta, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dpPx(this@MainActivity, 16) })
        listHost.addView(emptyState, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        mainCol.addView(listHost, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        rootFrame.addView(mainCol, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // === UNDO TOAST BAR ===
        undoBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            alpha = 0f
            background = Ui.rounded(context, if (palette.isDark) palette.surfaceElevated else palette.inkPrimary, 12f)
            elevation = Ui.dp(context, 6f)
            setPadding(Ui.dpPx(context, 14), Ui.dpPx(context, 11), Ui.dpPx(context, 10), Ui.dpPx(context, 11))
        }
        undoText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(if (palette.isDark) palette.inkPrimary else 0xFFFFFFFF.toInt())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        undoBar.addView(undoText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        undoBar.addView(TextView(this).apply {
            text = "Undo"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 2), Ui.dpPx(context, 6), Ui.dpPx(context, 2))
            setOnClickListener {
                handler.removeCallbacks(hideUndoRunnable)
                undoAction?.invoke()
                undoAction = null
                undoBar.visibility = View.GONE
            }
        })
        undoRef[0] = undoBar
        rootFrame.addView(undoBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            marginStart = Ui.dpPx(this@MainActivity, 18)
            marginEnd = Ui.dpPx(this@MainActivity, 118)
            bottomMargin = Ui.dpPx(this@MainActivity, 22)
        })

        // === PRIMARY 10% ACCENT CTA PILL (+ New) ===
        val fab = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleRounded(context, palette.accent, 0x33FFFFFF, 16f)
            elevation = Ui.dp(context, 5f)
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 14), Ui.dpPx(context, 19), Ui.dpPx(context, 14))
            enablePressFeedback(0.95f)
            setOnClickListener {
                Ui.run { it.tickHaptic() }
                openEditor(existing = null, expandAlarm = activeFilter == SmartFilter.ALARMS)
            }
            addView(Ui.makeIconView(context, R.drawable.ic_plus, palette.onAccent, 18))
            addView(TextView(context).apply {
                text = "New"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Ui.FONT_MEDIUM
                setTextColor(palette.onAccent)
                setPadding(Ui.dpPx(context, 6), 0, 0, 0)
            })
        }
        fabRef[0] = fab
        rootFrame.addView(fab, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END
        ).apply {
            marginEnd = Ui.dpPx(this@MainActivity, 20)
            bottomMargin = Ui.dpPx(this@MainActivity, 20)
        })

        setContentView(rootFrame)
    }

    private fun render() {
        val lists = app.repository.getLists()
        val listMap = lists.associateBy { it.id }

        // Ensure selectedListId still exists
        if (selectedListId != AppPrefs.ALL_LISTS_ID && !listMap.containsKey(selectedListId)) {
            selectedListId = AppPrefs.ALL_LISTS_ID
            app.prefs.selectedListId = selectedListId
        }

        val allItems = app.repository.getAllItems()
        val scopedItems = if (selectedListId == AppPrefs.ALL_LISTS_ID) {
            allItems
        } else {
            allItems.filter { it.listId == selectedListId }
        }

        val query = searchQuery.trim().lowercase()
        val matchingItems = if (query.isEmpty()) {
            scopedItems
        } else {
            scopedItems.filter {
                it.title.lowercase().contains(query) ||
                    it.notes.lowercase().contains(query) ||
                    it.subtasks.any { st -> st.title.lowercase().contains(query) }
            }
        }

        val totalCount = scopedItems.size
        val doneCount = scopedItems.count { it.isCompleted }
        val activeCount = totalCount - doneCount
        val armedItems = scopedItems
            .filter { it.alarmEnabled && !it.isCompleted && it.effectiveTriggerMillis() != null }
            .sortedBy { it.effectiveTriggerMillis() }

        // Header
        listTitleText.text = if (selectedListId == AppPrefs.ALL_LISTS_ID) {
            "All Lists"
        } else {
            listMap[selectedListId]?.name ?: "All Lists"
        }
        listSubtitleText.text = when {
            activeCount == 0 && doneCount == 0 -> "No items yet"
            armedItems.isNotEmpty() -> "$activeCount open · ${armedItems.size} alarm${if (armedItems.size == 1) "" else "s"}"
            else -> "$activeCount open · $doneCount done"
        }

        // Summary Card
        progressRing.setProgress(doneCount, totalCount, animate = true)
        progressHeadline.text = when {
            totalCount == 0 -> "Clean slate"
            doneCount == totalCount -> "All caught up"
            else -> "$doneCount of $totalCount completed"
        }
        val now = System.currentTimeMillis()
        val nextAlarm = armedItems.firstOrNull { (it.effectiveTriggerMillis() ?: 0L) >= now - 60_000L }
            ?: armedItems.firstOrNull()
        if (nextAlarm != null) {
            val trigger = nextAlarm.effectiveTriggerMillis()!!
            val timeStr = AlarmScheduleCalculator.formatTime(trigger, Ui.is24Hour(this))
            progressSubtext.text = "Next: ${nextAlarm.title.take(26)}"
            nextAlarmPill.visibility = View.VISIBLE
            nextAlarmText.text = timeStr
        } else {
            progressSubtext.text = if (activeCount > 0) "No alarms armed" else "Tap + New to add a checklist"
            nextAlarmPill.visibility = View.GONE
        }

        // Build rows by active segment
        val showListTag = selectedListId == AppPrefs.ALL_LISTS_ID
        val rows = mutableListOf<ListRow>()

        when (activeFilter) {
            SmartFilter.ALL -> {
                val active = matchingItems.filter { !it.isCompleted }
                    .sortedWith(compareByDescending<ChecklistItem> { it.alarmEnabled }.thenBy { it.effectiveTriggerMillis() ?: Long.MAX_VALUE }.thenByDescending { it.priority.level }.thenByDescending { it.createdAt })
                val done = matchingItems.filter { it.isCompleted }
                    .sortedByDescending { it.completedAt ?: 0L }

                active.forEach {
                    rows.add(ListRow.Task(it, listMap[it.listId]?.name ?: "Inbox", showListTag))
                }
                if (done.isNotEmpty()) {
                    val expanded = app.prefs.completedExpanded || query.isNotEmpty()
                    rows.add(ListRow.CompletedHeader(done.size, expanded))
                    if (expanded) {
                        done.forEach {
                            rows.add(ListRow.Task(it, listMap[it.listId]?.name ?: "Inbox", showListTag))
                        }
                    }
                }
            }

            SmartFilter.TODAY -> {
                val today = matchingItems.filter {
                    !it.isCompleted && (AlarmScheduleCalculator.isTodayOrOverdue(it, now) || !it.alarmEnabled)
                }.sortedWith(
                    compareBy<ChecklistItem> { !AlarmScheduleCalculator.isTodayOrOverdue(it, now) }
                        .thenBy { it.effectiveTriggerMillis() ?: Long.MAX_VALUE }
                        .thenByDescending { it.priority.level }
                )
                val scheduledToday = today.filter { AlarmScheduleCalculator.isTodayOrOverdue(it, now) }
                val flexible = today.filter { !AlarmScheduleCalculator.isTodayOrOverdue(it, now) }
                if (scheduledToday.isNotEmpty()) {
                    rows.add(ListRow.SectionLabel("DUE TODAY", scheduledToday.size.toString()))
                    scheduledToday.forEach {
                        rows.add(ListRow.Task(it, listMap[it.listId]?.name ?: "Inbox", showListTag))
                    }
                }
                if (flexible.isNotEmpty()) {
                    rows.add(ListRow.SectionLabel("ANYTIME", flexible.size.toString()))
                    flexible.forEach {
                        rows.add(ListRow.Task(it, listMap[it.listId]?.name ?: "Inbox", showListTag))
                    }
                }
            }

            SmartFilter.ALARMS -> {
                val armed = matchingItems
                    .filter { !it.isCompleted && it.alarmEnabled && it.effectiveTriggerMillis() != null }
                    .sortedBy { it.effectiveTriggerMillis() }
                if (armed.isNotEmpty()) {
                    rows.add(ListRow.SectionLabel("SCHEDULED ALARMS", armed.size.toString()))
                    armed.forEach {
                        rows.add(ListRow.Task(it, listMap[it.listId]?.name ?: "Inbox", showListTag))
                    }
                }
            }

            SmartFilter.DONE -> {
                val done = matchingItems.filter { it.isCompleted }
                    .sortedByDescending { it.completedAt ?: 0L }
                if (done.isNotEmpty()) {
                    rows.add(ListRow.CompletedHeader(done.size, true))
                    done.forEach {
                        rows.add(ListRow.Task(it, listMap[it.listId]?.name ?: "Inbox", showListTag))
                    }
                }
            }
        }

        adapter.submit(rows)

        // Empty state
        if (rows.isEmpty()) {
            emptyState.visibility = View.VISIBLE
            recycler.visibility = View.GONE
            when {
                query.isNotEmpty() -> {
                    emptyTitle.text = "No matches"
                    emptySubtitle.text = "Nothing matches \"$searchQuery\"."
                    emptyCta.visibility = View.GONE
                }
                activeFilter == SmartFilter.ALARMS -> {
                    emptyTitle.text = "No alarms scheduled"
                    emptySubtitle.text = "Attach a custom time, repeat schedule, and tone to any checklist item."
                    emptyCta.text = "New Alarm Item"
                    emptyCta.visibility = View.VISIBLE
                }
                activeFilter == SmartFilter.DONE -> {
                    emptyTitle.text = "Nothing completed yet"
                    emptySubtitle.text = "Finished checklist items will collect cleanly here."
                    emptyCta.visibility = View.GONE
                }
                else -> {
                    emptyTitle.text = "Quiet and clear"
                    emptySubtitle.text = "Add a checklist item with optional subtasks and a custom alarm."
                    emptyCta.text = "Create Item"
                    emptyCta.visibility = View.VISIBLE
                }
            }
        } else {
            emptyState.visibility = View.GONE
            recycler.visibility = View.VISIBLE
        }

        renderPermissionBanner()
    }

    private fun renderPermissionBanner() {
        val hasArmedAlarm = app.repository.getActiveAlarmItems().isNotEmpty()
        if (!hasArmedAlarm) {
            permissionBanner.visibility = View.GONE
            return
        }
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        val exactOk = AlarmScheduler.canScheduleExactAlarms(this)

        when {
            !notifOk -> {
                permissionBanner.visibility = View.VISIBLE
                permissionBannerText.text = "Allow notifications so alarms can wake your screen."
            }
            !exactOk -> {
                permissionBanner.visibility = View.VISIBLE
                permissionBannerText.text = "Allow Exact Alarms for on-the-second ring timing."
            }
            else -> permissionBanner.visibility = View.GONE
        }
    }

    private fun fixMissingAlarmPermission() {
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        if (!notifOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!AlarmScheduler.canScheduleExactAlarms(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) }
        }
    }

    private fun toggleSearch(forceClose: Boolean = false) {
        searchExpanded = if (forceClose) false else !searchExpanded
        searchWrap.visibility = if (searchExpanded) View.VISIBLE else View.GONE
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        if (searchExpanded) {
            searchInput.requestFocus()
            imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        } else {
            searchInput.setText("")
            searchQuery = ""
            imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
            render()
        }
    }

    private fun openEditor(existing: ChecklistItem?, expandAlarm: Boolean) {
        val lists = app.repository.getLists()
        val defaultList = if (selectedListId != AppPrefs.ALL_LISTS_ID) selectedListId else app.repository.getDefaultListId()
        TaskEditorSheet.show(
            context = this,
            palette = palette,
            prefs = app.prefs,
            lists = lists,
            defaultListId = defaultList,
            existing = existing,
            startWithAlarmExpanded = expandAlarm,
            onPickSound = { currentUri, callback -> launchSoundPicker(currentUri, callback) },
            onSave = { item ->
                val saved = app.repository.saveItem(item)
                if (saved.alarmEnabled && saved.effectiveTriggerMillis() != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    val t = saved.effectiveTriggerMillis()!!
                    showUndo("Alarm set · ${AlarmScheduleCalculator.formatCompactDateTime(t, is24Hour = Ui.is24Hour(this))}") {
                        app.repository.toggleAlarmEnabled(saved.id, false)
                    }
                }
            },
            onDelete = { item ->
                app.repository.deleteItem(item.id)
                showUndo("Deleted \"${item.title.take(22)}\"") {
                    app.repository.restoreItem(item)
                }
            }
        )
    }

    private fun openSettings() {
        SettingsSheet.show(
            context = this,
            palette = palette,
            prefs = app.prefs,
            repository = app.repository,
            onThemeChanged = { _: ThemeMode ->
                recreate()
            },
            onPickDefaultSound = { callback ->
                launchSoundPicker(app.prefs.defaultAlarmSoundUri, callback)
            },
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onClearCompleted = { confirmClearCompleted() }
        )
    }

    private fun launchSoundPicker(currentUri: String?, callback: (String?, String) -> Unit) {
        pendingSoundCallback = callback
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose Alarm Tone")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            val existingUri = currentUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
        }
        ringtonePickerLauncher.launch(intent)
    }

    private fun confirmClearCompleted() {
        val count = app.repository.getAllItems().count {
            it.isCompleted && (selectedListId == AppPrefs.ALL_LISTS_ID || it.listId == selectedListId)
        }
        if (count == 0) return
        AlertDialog.Builder(this, Ui.dialogTheme(palette))
            .setTitle("Clear $count completed item${if (count == 1) "" else "s"}?")
            .setMessage("Completed items in this view will be permanently removed.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear") { _, _ ->
                app.repository.clearCompleted(selectedListId)
            }
            .show()
    }

    private fun showUndo(message: String, action: () -> Unit) {
        handler.removeCallbacks(hideUndoRunnable)
        undoAction = action
        undoText.text = message
        undoBar.visibility = View.VISIBLE
        undoBar.translationY = Ui.dp(this, 16f)
        undoBar.animate().alpha(1f).translationY(0f).setDuration(180L).start()
        handler.postDelayed(hideUndoRunnable, 4200L)
    }
}
