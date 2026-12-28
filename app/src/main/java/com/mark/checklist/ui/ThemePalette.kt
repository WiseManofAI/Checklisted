package com.mark.checklist.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.mark.checklist.data.ThemeMode

/**
 * Strict 60-30-10 macOS-inspired design token palette.
 *  - 60% Dominant: [canvas]
 *  - 30% Secondary: [surface], [surfaceSubtle], [hairline], [inkPrimary], [inkSecondary]
 *  - 10% Accent: [accent] (used strictly for primary CTAs, active controls, armed alarms, checks)
 */
data class Palette(
    val isDark: Boolean,
    val canvas: Int,
    val surface: Int,
    val surfaceElevated: Int,
    val surfaceSubtle: Int,
    val surfacePressed: Int,
    val hairline: Int,
    val inkPrimary: Int,
    val inkSecondary: Int,
    val inkTertiary: Int,
    val scrim: Int,
    val accent: Int,
    val accentPressed: Int,
    val accentSoft: Int,
    val accentBorder: Int,
    val onAccent: Int,
    val danger: Int,
    val dangerSoft: Int,
    val priorityHigh: Int,
    val priorityMedium: Int,
    val priorityLow: Int,
    val switchOffTrack: Int,
    val shadowColor: Int
) {
    companion object {
        fun of(context: Context, mode: ThemeMode): Palette {
            val isSystemDark =
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            return if (dark) DARK else LIGHT
        }

        val LIGHT = Palette(
            isDark = false,
            canvas = Color.parseColor("#F5F5F7"),          // 60% Dominant alabaster canvas
            surface = Color.parseColor("#FFFFFF"),         // 30% Secondary pure white card
            surfaceElevated = Color.parseColor("#FFFFFF"),
            surfaceSubtle = Color.parseColor("#ECECF1"),   // Recessed track / input well
            surfacePressed = Color.parseColor("#E3E3EA"),
            hairline = Color.parseColor("#E2E2E8"),        // Crisp macOS 1px divider
            inkPrimary = Color.parseColor("#1D1D1F"),      // Refined macOS charcoal
            inkSecondary = Color.parseColor("#6E6E73"),
            inkTertiary = Color.parseColor("#98989F"),
            scrim = Color.parseColor("#54000000"),
            accent = Color.parseColor("#007AFF"),          // 10% Accent macOS System Blue
            accentPressed = Color.parseColor("#0062CC"),
            accentSoft = Color.parseColor("#16007AFF"),
            accentBorder = Color.parseColor("#42007AFF"),
            onAccent = Color.WHITE,
            danger = Color.parseColor("#C93400"),
            dangerSoft = Color.parseColor("#14C93400"),
            priorityHigh = Color.parseColor("#D70015"),
            priorityMedium = Color.parseColor("#B25000"),
            priorityLow = Color.parseColor("#636369"),
            switchOffTrack = Color.parseColor("#D2D2D8"),
            shadowColor = Color.parseColor("#14000000")
        )

        val DARK = Palette(
            isDark = true,
            canvas = Color.parseColor("#161618"),          // 60% Dominant deep graphite
            surface = Color.parseColor("#222226"),         // 30% Secondary matte surface
            surfaceElevated = Color.parseColor("#2A2A2F"),
            surfaceSubtle = Color.parseColor("#303036"),
            surfacePressed = Color.parseColor("#393941"),
            hairline = Color.parseColor("#34343C"),
            inkPrimary = Color.parseColor("#F5F5F7"),
            inkSecondary = Color.parseColor("#9E9EA6"),
            inkTertiary = Color.parseColor("#6E6E76"),
            scrim = Color.parseColor("#8C000000"),
            accent = Color.parseColor("#0A84FF"),          // 10% Accent macOS Dark Blue
            accentPressed = Color.parseColor("#369BFF"),
            accentSoft = Color.parseColor("#260A84FF"),
            accentBorder = Color.parseColor("#5E0A84FF"),
            onAccent = Color.WHITE,
            danger = Color.parseColor("#FF6961"),
            dangerSoft = Color.parseColor("#26FF6961"),
            priorityHigh = Color.parseColor("#FF6961"),
            priorityMedium = Color.parseColor("#FF9F0A"),
            priorityLow = Color.parseColor("#8E8E93"),
            switchOffTrack = Color.parseColor("#44444B"),
            shadowColor = Color.parseColor("#40000000")
        )
    }
}

object Ui {
    val FONT_REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val FONT_MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val FONT_BOLD: Typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)

    fun dp(context: Context, value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics)

    fun dpPx(context: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()

    fun dpPx(context: Context, value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

    fun dialogTheme(palette: Palette): Int =
        if (palette.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert

    fun is24Hour(context: Context): Boolean = DateFormat.is24HourFormat(context)

    fun applySystemBars(activity: Activity, palette: Palette) {
        val window = activity.window
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !palette.isDark
        controller.isAppearanceLightNavigationBars = !palette.isDark
    }

    fun rounded(
        context: Context,
        fill: Int,
        radiusDp: Float,
        strokeColor: Int? = null,
        strokeWidthDp: Float = 0.75f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, radiusDp)
        setColor(fill)
        if (strokeColor != null && strokeWidthDp > 0f) {
            setStroke(dp(context, strokeWidthDp).toInt().coerceAtLeast(1), strokeColor)
        }
    }

    fun roundedTop(
        context: Context,
        fill: Int,
        topRadiusDp: Float
    ): GradientDrawable = GradientDrawable().apply {
        val r = dp(context, topRadiusDp)
        shape = GradientDrawable.RECTANGLE
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        setColor(fill)
    }

    fun rippleRounded(
        context: Context,
        fill: Int,
        rippleColor: Int,
        radiusDp: Float,
        strokeColor: Int? = null,
        strokeWidthDp: Float = 0.75f
    ): Drawable {
        val content = rounded(context, fill, radiusDp, strokeColor, strokeWidthDp)
        val mask = rounded(context, Color.WHITE, radiusDp)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    fun tintedIcon(context: Context, resId: Int, color: Int): Drawable? =
        ContextCompat.getDrawable(context, resId)?.mutate()?.apply { setTint(color) }

    fun makeIconView(context: Context, resId: Int, color: Int, sizeDp: Int = 20): ImageView =
        ImageView(context).apply {
            setImageDrawable(tintedIcon(context, resId, color))
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val s = dpPx(context, sizeDp)
            layoutParams = android.widget.LinearLayout.LayoutParams(s, s)
        }

    fun TextView.tabularNums() {
        fontFeatureSettings = "tnum"
    }

    fun View.enablePressFeedback(scaleDown: Float = 0.975f) {
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(scaleDown).scaleY(scaleDown).setDuration(90).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                }
            }
            false
        }
    }

    fun View.tickHaptic() {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}
