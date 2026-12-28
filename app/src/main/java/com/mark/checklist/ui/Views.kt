package com.mark.checklist.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/**
 * Crisp macOS Reminders-style circular checkbox with animated stroke check & haptic tick.
 */
class MacCheckboxView(context: Context, private var palette: Palette) : View(context) {

    var isChecked: Boolean = false
        private set

    var onToggle: ((Boolean) -> Unit)? = null

    private var progress: Float = 0f
    private var animator: ValueAnimator? = null
    private var ringColorOverride: Int? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val checkPath = Path()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            Ui.run { tickHaptic() }
            setChecked(!isChecked, animate = true)
            onToggle?.invoke(isChecked)
        }
    }

    fun updatePalette(palette: Palette) {
        this.palette = palette
        invalidate()
    }

    fun setRingColorOverride(color: Int?) {
        ringColorOverride = color
        invalidate()
    }

    fun setChecked(checked: Boolean, animate: Boolean = false) {
        if (isChecked == checked && !animate) {
            progress = if (checked) 1f else 0f
            invalidate()
            return
        }
        isChecked = checked
        animator?.cancel()
        if (!animate) {
            progress = if (checked) 1f else 0f
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(progress, if (checked) 1f else 0f).apply {
            duration = if (checked) 220L else 150L
            interpolator = if (checked) OvershootInterpolator(1.3f) else DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = Ui.dpPx(context, 40)
        setMeasuredDimension(
            resolveSize(desired, widthMeasureSpec),
            resolveSize(desired, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = Ui.dp(context, 10.5f)
        val stroke = Ui.dp(context, 1.65f)
        val clamped = progress.coerceIn(0f, 1f)

        // Outer ring
        ringPaint.strokeWidth = stroke
        ringPaint.color = if (clamped > 0.05f) {
            blend(ringColorOverride ?: palette.inkTertiary, palette.accent, clamped)
        } else {
            ringColorOverride ?: palette.inkTertiary
        }
        canvas.drawCircle(cx, cy, radius, ringPaint)

        // Subtle inner blue fill scaling smoothly
        if (clamped > 0.01f) {
            fillPaint.color = palette.accent
            fillPaint.alpha = (clamped * 255).toInt()
            val fillR = (radius + stroke * 0.45f) * (0.45f + 0.55f * clamped)
            canvas.drawCircle(cx, cy, fillR, fillPaint)
        }

        // Crisp check stroke drawn progressively
        if (clamped > 0.25f) {
            val t = ((clamped - 0.25f) / 0.75f).coerceIn(0f, 1f)
            checkPaint.color = palette.onAccent
            checkPaint.strokeWidth = Ui.dp(context, 2.0f)

            val x1 = cx - radius * 0.44f
            val y1 = cy + radius * 0.02f
            val x2 = cx - radius * 0.12f
            val y2 = cy + radius * 0.34f
            val x3 = cx + radius * 0.46f
            val y3 = cy - radius * 0.30f

            checkPath.reset()
            checkPath.moveTo(x1, y1)
            if (t <= 0.42f) {
                val seg = t / 0.42f
                checkPath.lineTo(x1 + (x2 - x1) * seg, y1 + (y2 - y1) * seg)
            } else {
                val seg = (t - 0.42f) / 0.58f
                checkPath.lineTo(x2, y2)
                checkPath.lineTo(x2 + (x3 - x2) * seg, y2 + (y3 - y2) * seg)
            }
            canvas.drawPath(checkPath, checkPaint)
        }
    }

    private fun blend(from: Int, to: Int, ratio: Float): Int {
        val inv = 1f - ratio
        return Color.argb(
            (Color.alpha(from) * inv + Color.alpha(to) * ratio).toInt(),
            (Color.red(from) * inv + Color.red(to) * ratio).toInt(),
            (Color.green(from) * inv + Color.green(to) * ratio).toInt(),
            (Color.blue(from) * inv + Color.blue(to) * ratio).toInt()
        )
    }
}

/**
 * Authentic macOS Sequoia pill toggle switch.
 */
class MacSwitchView(context: Context, private var palette: Palette) : View(context) {

    var isChecked: Boolean = false
        private set

    var onCheckedChange: ((Boolean) -> Unit)? = null

    private var position: Float = 0f
    private var animator: ValueAnimator? = null
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()

    init {
        isClickable = true
        isFocusable = true
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        setOnClickListener {
            Ui.run { tickHaptic() }
            setChecked(!isChecked, animate = true)
            onCheckedChange?.invoke(isChecked)
        }
    }

    fun updatePalette(palette: Palette) {
        this.palette = palette
        invalidate()
    }

    fun setChecked(checked: Boolean, animate: Boolean = false) {
        isChecked = checked
        animator?.cancel()
        if (!animate) {
            position = if (checked) 1f else 0f
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(position, if (checked) 1f else 0f).apply {
            duration = 190L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                position = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(Ui.dpPx(context, 46), widthMeasureSpec),
            resolveSize(Ui.dpPx(context, 28), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = Ui.dp(context, 44f)
        val h = Ui.dp(context, 26f)
        val left = (width - w) / 2f
        val top = (height - h) / 2f
        trackRect.set(left, top, left + w, top + h)

        val p = position.coerceIn(0f, 1f)
        trackPaint.color = blend(palette.switchOffTrack, palette.accent, p)
        canvas.drawRoundRect(trackRect, h / 2f, h / 2f, trackPaint)

        val pad = Ui.dp(context, 2.5f)
        val thumbR = (h - pad * 2f) / 2f
        val startX = left + pad + thumbR
        val endX = left + w - pad - thumbR
        val cx = startX + (endX - startX) * p
        val cy = top + h / 2f

        thumbPaint.color = Color.WHITE
        thumbPaint.setShadowLayer(Ui.dp(context, 2.0f), 0f, Ui.dp(context, 0.8f), palette.shadowColor)
        canvas.drawCircle(cx, cy, thumbR, thumbPaint)
        thumbPaint.clearShadowLayer()
    }

    private fun blend(from: Int, to: Int, ratio: Float): Int {
        val inv = 1f - ratio
        return Color.argb(
            (Color.alpha(from) * inv + Color.alpha(to) * ratio).toInt(),
            (Color.red(from) * inv + Color.red(to) * ratio).toInt(),
            (Color.green(from) * inv + Color.green(to) * ratio).toInt(),
            (Color.blue(from) * inv + Color.blue(to) * ratio).toInt()
        )
    }
}

/**
 * Refined thin-stroke circular progress ring for summary card (macOS Activity/Reminders restraint).
 */
class ProgressRingView(context: Context, private var palette: Palette) : View(context) {

    private var targetFraction: Float = 0f
    private var displayedFraction: Float = 0f
    private var centerText: String = "0%"
    private var animator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Ui.FONT_MEDIUM
        fontFeatureSettings = "tnum"
    }
    private val oval = RectF()

    fun updatePalette(palette: Palette) {
        this.palette = palette
        invalidate()
    }

    fun setProgress(completed: Int, total: Int, animate: Boolean = true) {
        val fraction = if (total <= 0) 0f else (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        centerText = "${(fraction * 100).toInt()}%"
        targetFraction = fraction
        animator?.cancel()
        if (!animate) {
            displayedFraction = fraction
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(displayedFraction, fraction).apply {
            duration = 320L
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener {
                displayedFraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = Ui.dpPx(context, 48)
        setMeasuredDimension(resolveSize(size, widthMeasureSpec), resolveSize(size, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = Ui.dp(context, 3.6f)
        val pad = stroke / 2f + Ui.dp(context, 2f)
        val dim = min(width, height).toFloat()
        val left = (width - dim) / 2f + pad
        val top = (height - dim) / 2f + pad
        oval.set(left, top, left + dim - pad * 2f, top + dim - pad * 2f)

        trackPaint.strokeWidth = stroke
        trackPaint.color = palette.surfaceSubtle
        canvas.drawOval(oval, trackPaint)

        if (displayedFraction > 0.002f) {
            progressPaint.strokeWidth = stroke
            progressPaint.color = palette.accent
            canvas.drawArc(oval, -90f, 360f * displayedFraction, false, progressPaint)
        }

        textPaint.color = palette.inkPrimary
        textPaint.textSize = Ui.dp(context, 11.5f)
        val fm = textPaint.fontMetrics
        val baseline = height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(centerText, width / 2f, baseline, textPaint)
    }
}

/**
 * macOS segmented control with smooth sliding white/elevated capsule thumb.
 */
class MacSegmentedControl(
    context: Context,
    private var palette: Palette,
    labels: List<String>,
    initialIndex: Int = 0
) : FrameLayout(context) {

    var selectedIndex: Int = initialIndex
        private set

    var onSelect: ((Int) -> Unit)? = null

    private val thumb = View(context)
    private val row = LinearLayout(context)
    private val tabs = mutableListOf<TextView>()
    private var thumbWidth = 0

    init {
        val pad = Ui.dpPx(context, 3)
        setPadding(pad, pad, pad, pad)
        background = Ui.rounded(context, palette.surfaceSubtle, 11f)

        addView(thumb, LayoutParams(0, LayoutParams.MATCH_PARENT))
        thumb.background = Ui.rounded(
            context,
            if (palette.isDark) palette.surfaceElevated else palette.surface,
            8.5f,
            if (palette.isDark) palette.hairline else null,
            0.5f
        )
        thumb.elevation = if (palette.isDark) 0f else Ui.dp(context, 1.5f)

        row.orientation = LinearLayout.HORIZONTAL
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        labels.forEachIndexed { idx, label ->
            val tv = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f)
                typeface = if (idx == initialIndex) Ui.FONT_MEDIUM else Ui.FONT_REGULAR
                setTextColor(if (idx == initialIndex) palette.inkPrimary else palette.inkSecondary)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (selectedIndex != idx) {
                        Ui.run { tickHaptic() }
                        setSelectedIndex(idx, animate = true)
                        onSelect?.invoke(idx)
                    }
                }
            }
            tabs.add(tv)
            row.addView(tv, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
    }

    fun updatePalette(palette: Palette) {
        this.palette = palette
        background = Ui.rounded(context, palette.surfaceSubtle, 11f)
        thumb.background = Ui.rounded(
            context,
            if (palette.isDark) palette.surfaceElevated else palette.surface,
            8.5f,
            if (palette.isDark) palette.hairline else null,
            0.5f
        )
        thumb.elevation = if (palette.isDark) 0f else Ui.dp(context, 1.5f)
        refreshTextStyles()
    }

    fun setSelectedIndex(index: Int, animate: Boolean = false) {
        val clamped = index.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        selectedIndex = clamped
        refreshTextStyles()
        positionThumb(animate)
    }

    fun setLabel(index: Int, text: String) {
        tabs.getOrNull(index)?.text = text
    }

    private fun refreshTextStyles() {
        tabs.forEachIndexed { idx, tv ->
            val active = idx == selectedIndex
            tv.typeface = if (active) Ui.FONT_MEDIUM else Ui.FONT_REGULAR
            tv.setTextColor(if (active) palette.inkPrimary else palette.inkSecondary)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (tabs.isNotEmpty()) {
            val innerW = w - paddingLeft - paddingRight
            thumbWidth = innerW / tabs.size
            val lp = thumb.layoutParams as LayoutParams
            lp.width = thumbWidth
            lp.height = h - paddingTop - paddingBottom
            thumb.layoutParams = lp
            positionThumb(animate = false)
        }
    }

    private fun positionThumb(animate: Boolean) {
        if (thumbWidth <= 0) return
        val targetX = (selectedIndex * thumbWidth).toFloat()
        if (animate) {
            thumb.animate()
                .translationX(targetX)
                .setDuration(200L)
                .setInterpolator(DecelerateInterpolator(1.7f))
                .start()
        } else {
            thumb.translationX = targetX
        }
    }
}
