package com.mark.checklist.ui

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.mark.checklist.BuildConfig
import com.mark.checklist.R
import com.mark.checklist.alarm.AlarmScheduler
import com.mark.checklist.data.AppPrefs
import com.mark.checklist.data.ChecklistRepository
import com.mark.checklist.data.ThemeMode
import com.mark.checklist.ui.Ui.tabularNums

object SettingsSheet {

    fun show(
        context: Context,
        palette: Palette,
        prefs: AppPrefs,
        repository: ChecklistRepository,
        onThemeChanged: (ThemeMode) -> Unit,
        onPickDefaultSound: ((String?, String) -> Unit) -> Unit,
        onRequestNotificationPermission: () -> Unit,
        onClearCompleted: () -> Unit
    ) {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundedTop(context, palette.canvas, 22f)
            setPadding(Ui.dpPx(context, 18), Ui.dpPx(context, 10), Ui.dpPx(context, 18), Ui.dpPx(context, 24))
        }

        // Drag handle
        root.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, Ui.dpPx(context, 12))
            addView(View(context).apply {
                background = Ui.rounded(context, palette.hairline, 999f)
            }, LinearLayout.LayoutParams(Ui.dpPx(context, 38), Ui.dpPx(context, 4)))
        })

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 2), 0, Ui.dpPx(context, 2), Ui.dpPx(context, 14))
        }
        header.addView(TextView(context).apply {
            text = "Preferences"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Ui.FONT_MEDIUM
            letterSpacing = -0.02f
            setTextColor(palette.inkPrimary)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(context).apply {
            text = "Done"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Ui.FONT_MEDIUM
            setTextColor(palette.accent)
            setPadding(Ui.dpPx(context, 10), Ui.dpPx(context, 6), Ui.dpPx(context, 6), Ui.dpPx(context, 6))
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(header)

        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        fun sectionHeader(label: String) {
            content.addView(TextView(context).apply {
                text = label.uppercase()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f)
                typeface = Ui.FONT_MEDIUM
                letterSpacing = 0.06f
                setTextColor(palette.inkSecondary)
                setPadding(Ui.dpPx(context, 4), Ui.dpPx(context, 14), 0, Ui.dpPx(context, 7))
            })
        }

        fun card(): LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(context, palette.surface, 14f, palette.hairline, 0.75f)
        }

        fun divider(parent: LinearLayout) {
            parent.addView(View(context).apply { setBackgroundColor(palette.hairline) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dpPx(context, 1)).apply {
                    marginStart = Ui.dpPx(context, 16)
                })
        }

        // Appearance
        sectionHeader("Appearance")
        val themeCard = card().apply {
            setPadding(Ui.dpPx(context, 12), Ui.dpPx(context, 12), Ui.dpPx(context, 12), Ui.dpPx(context, 12))
        }
        val modes = ThemeMode.entries
        val themeSegment = MacSegmentedControl(
            context,
            palette,
            modes.map { it.label },
            modes.indexOf(prefs.themeMode).coerceAtLeast(0)
        ).apply {
            onSelect = { idx ->
                val selected = modes[idx]
                prefs.themeMode = selected
                dialog.dismiss()
                onThemeChanged(selected)
            }
        }
        themeCard.addView(themeSegment, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Ui.dpPx(context, 38)
        ))
        content.addView(themeCard)

        // Alarm Defaults
        sectionHeader("Alarm Defaults")
        val alarmCard = card()

        // Default snooze
        val snoozeRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 12), Ui.dpPx(context, 16), Ui.dpPx(context, 12))
        }
        snoozeRow.addView(TextView(context).apply {
            text = "Default Snooze"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(palette.inkPrimary)
            setPadding(0, 0, 0, Ui.dpPx(context, 8))
        })
        val snoozeOptions = listOf(5, 10, 15, 30)
        val snoozeSeg = MacSegmentedControl(
            context,
            palette,
            snoozeOptions.map { "${it} min" },
            snoozeOptions.indexOf(prefs.defaultSnoozeMinutes).coerceAtLeast(1)
        ).apply {
            onSelect = { idx -> prefs.defaultSnoozeMinutes = snoozeOptions[idx] }
        }
        snoozeRow.addView(snoozeSeg, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dpPx(context, 34)))
        alarmCard.addView(snoozeRow)
        divider(alarmCard)

        // Default sound
        val soundTitleView = TextView(context).apply {
            text = prefs.defaultAlarmSoundTitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(palette.inkSecondary)
            maxLines = 1
        }
        val soundRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 13), Ui.dpPx(context, 14), Ui.dpPx(context, 13))
            background = Ui.rippleRounded(context, 0x00000000, palette.surfacePressed, 0f)
            setOnClickListener {
                onPickDefaultSound { uri, title ->
                    prefs.defaultAlarmSoundUri = uri
                    prefs.defaultAlarmSoundTitle = title
                    soundTitleView.text = title
                }
            }
        }
        soundRow.addView(TextView(context).apply {
            text = "Default Tone"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(palette.inkPrimary)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        soundRow.addView(soundTitleView)
        soundRow.addView(Ui.makeIconView(context, R.drawable.ic_chevron_right, palette.inkTertiary, 16).apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = Ui.dpPx(context, 6)
        })
        alarmCard.addView(soundRow)
        divider(alarmCard)

        // Vibrate toggle
        alarmCard.addView(makeSwitchRow(context, palette, "Vibrate by default", prefs.defaultVibrate) {
            prefs.defaultVibrate = it
        })
        divider(alarmCard)

        // Gentle wake toggle
        alarmCard.addView(makeSwitchRow(context, palette, "Gentle wake (15s fade-in)", prefs.defaultGentleWake) {
            prefs.defaultGentleWake = it
        })
        divider(alarmCard)

        // Test alarm button
        alarmCard.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 13), Ui.dpPx(context, 16), Ui.dpPx(context, 13))
            background = Ui.rippleRounded(context, 0x00000000, palette.surfacePressed, 0f)
            setOnClickListener {
                val ok = AlarmScheduler.scheduleTestAlarm(
                    context = context,
                    delaySeconds = 5,
                    soundUri = prefs.defaultAlarmSoundUri,
                    vibrate = prefs.defaultVibrate,
                    gentleWake = prefs.defaultGentleWake,
                    snoozeMinutes = prefs.defaultSnoozeMinutes
                )
                dialog.dismiss()
                val msg = if (ok) {
                    "Preview alarm set for 5 seconds from now"
                } else {
                    "Preview alarm scheduled (enable Exact Alarms for precision)"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            addView(Ui.makeIconView(context, R.drawable.ic_bell_active, palette.accent, 17).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = Ui.dpPx(context, 10)
            })
            addView(TextView(context).apply {
                text = "Test alarm in 5 seconds"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                typeface = Ui.FONT_MEDIUM
                setTextColor(palette.accent)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = "Preview"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.inkTertiary)
            })
        })
        content.addView(alarmCard)

        // System Permissions
        sectionHeader("Alarm Reliability")
        val permCard = card()

        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true

        permCard.addView(makeStatusRow(
            context, palette,
            "Notifications",
            if (notifGranted) "Allowed" else "Enable",
            !notifGranted
        ) {
            if (!notifGranted) {
                dialog.dismiss()
                onRequestNotificationPermission()
            }
        })
        divider(permCard)

        val exactGranted = AlarmScheduler.canScheduleExactAlarms(context)
        permCard.addView(makeStatusRow(
            context, palette,
            "Exact Alarms",
            if (exactGranted) "Allowed" else "Allow",
            !exactGranted
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                }
            }
        })
        divider(permCard)

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)
        permCard.addView(makeStatusRow(
            context, palette,
            "Battery Optimization",
            if (ignoringBattery) "Unrestricted" else "Review",
            !ignoringBattery
        ) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })
        content.addView(permCard)

        // Maintenance
        sectionHeader("Data")
        val dataCard = card()
        val doneCount = repository.getAllItems().count { it.isCompleted }
        dataCard.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 13), Ui.dpPx(context, 16), Ui.dpPx(context, 13))
            background = Ui.rippleRounded(context, 0x00000000, palette.surfacePressed, 0f)
            setOnClickListener {
                dialog.dismiss()
                onClearCompleted()
            }
            addView(TextView(context).apply {
                text = "Clear Completed Items"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(if (doneCount > 0) palette.danger else palette.inkTertiary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = doneCount.toString()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                tabularNums()
                setTextColor(palette.inkTertiary)
            })
        })
        divider(dataCard)
        dataCard.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 13), Ui.dpPx(context, 16), Ui.dpPx(context, 13))
            addView(TextView(context).apply {
                text = "Mark"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(palette.inkPrimary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = "v${BuildConfig.VERSION_NAME} · Offline-first"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                tabularNums()
                setTextColor(palette.inkTertiary)
            })
        })
        content.addView(dataCard)

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.42f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
    }

    private fun makeSwitchRow(
        context: Context,
        palette: Palette,
        label: String,
        initial: Boolean,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        val sw = MacSwitchView(context, palette).apply {
            setChecked(initial, animate = false)
            onCheckedChange = onChange
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 10), Ui.dpPx(context, 14), Ui.dpPx(context, 10))
            addView(TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(palette.inkPrimary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(sw)
            setOnClickListener {
                sw.setChecked(!sw.isChecked, animate = true)
                onChange(sw.isChecked)
            }
        }
    }

    private fun makeStatusRow(
        context: Context,
        palette: Palette,
        label: String,
        badge: String,
        needsAction: Boolean,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(Ui.dpPx(context, 16), Ui.dpPx(context, 13), Ui.dpPx(context, 16), Ui.dpPx(context, 13))
        background = Ui.rippleRounded(context, 0x00000000, palette.surfacePressed, 0f)
        setOnClickListener { onClick() }
        addView(TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(palette.inkPrimary)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(context).apply {
            text = badge
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = if (needsAction) Ui.FONT_MEDIUM else Ui.FONT_REGULAR
            setTextColor(if (needsAction) palette.accent else palette.inkSecondary)
        })
    }
}
