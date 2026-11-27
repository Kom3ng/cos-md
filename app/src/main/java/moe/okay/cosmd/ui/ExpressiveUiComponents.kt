package moe.okay.cosmd.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import moe.okay.cosmd.theme.ExpressiveMorphDrawable
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import moe.okay.cosmd.theme.SpringValueAnimator
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Geometric vector glyphs drawn directly on Android Canvas (zero androidx/vector-compat deps).
 */
enum class UiGlyph {
    STATUS_OK,
    STATUS_WARN,
    SPARKLE,
    NOTIFICATION,
    CONTROL_CENTER,
    VOLUME,
    FOLDER,
    BLUR,
    SPRING,
    TYPOGRAPHY,
    SCRIM,
    WIDGETS,
    CORNER_MORPH,
    VECTOR,
    SCOPE,
    RESET,
    CHECK_SMALL
}

enum class ExpressiveButtonStyle {
    FILLED,
    TONAL
}

enum class SegmentPosition {
    SINGLE,
    TOP,
    MIDDLE,
    BOTTOM
}

/**
 * Pure Canvas 24x24 geometric icon view with anti-aliased rounded strokes.
 */
class ExpressiveIconView(
    context: Context,
    private var glyph: UiGlyph,
    initialColor: Int,
    private val iconSizeDp: Float = 22f
) : View(context) {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = initialColor
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = initialColor
    }

    private val path = Path()
    private val rectF = RectF()

    fun setIconColor(color: Int) {
        if (strokePaint.color != color || fillPaint.color != color) {
            strokePaint.color = color
            fillPaint.color = color
            invalidate()
        }
    }

    fun setGlyph(newGlyph: UiGlyph) {
        if (glyph != newGlyph) {
            glyph = newGlyph
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = M3ExpressiveTokens.dpToPxInt(context, iconSizeDp)
        setMeasuredDimension(
            resolveSize(desired + paddingLeft + paddingRight, widthMeasureSpec),
            resolveSize(desired + paddingTop + paddingBottom, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val availW = (width - paddingLeft - paddingRight).toFloat()
        val availH = (height - paddingTop - paddingBottom).toFloat()
        val size = min(availW, availH)
        if (size <= 0f) return

        val left = paddingLeft + (availW - size) / 2f
        val top = paddingTop + (availH - size) / 2f
        val scale = size / 24f

        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        strokePaint.strokeWidth = 2.0f

        when (glyph) {
            UiGlyph.STATUS_OK -> {
                canvas.drawCircle(12f, 12f, 9f, strokePaint)
                path.reset()
                path.moveTo(8.2f, 12.2f)
                path.lineTo(10.8f, 14.8f)
                path.lineTo(16.0f, 9.4f)
                canvas.drawPath(path, strokePaint)
            }
            UiGlyph.STATUS_WARN -> {
                path.reset()
                path.moveTo(12f, 3.6f)
                path.lineTo(20.6f, 19.2f)
                path.lineTo(3.4f, 19.2f)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(12f, 9.6f, 12f, 13.8f, strokePaint)
                canvas.drawCircle(12f, 16.5f, 1.0f, fillPaint)
            }
            UiGlyph.SPARKLE -> {
                path.reset()
                path.moveTo(12f, 2.8f)
                path.quadTo(12.6f, 11.4f, 21.2f, 12f)
                path.quadTo(12.6f, 12.6f, 12f, 21.2f)
                path.quadTo(11.4f, 12.6f, 2.8f, 12f)
                path.quadTo(11.4f, 11.4f, 12f, 2.8f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawCircle(18.6f, 5.4f, 1.3f, fillPaint)
            }
            UiGlyph.NOTIFICATION -> {
                path.reset()
                path.moveTo(6.5f, 15.5f)
                path.lineTo(6.5f, 10.5f)
                path.cubicTo(6.5f, 6.8f, 8.9f, 4.5f, 12f, 4.5f)
                path.cubicTo(15.1f, 4.5f, 17.5f, 6.8f, 17.5f, 10.5f)
                path.lineTo(17.5f, 15.5f)
                path.lineTo(19.2f, 17.5f)
                path.lineTo(4.8f, 17.5f)
                path.close()
                canvas.drawPath(path, strokePaint)
                rectF.set(9.8f, 17.8f, 14.2f, 20.6f)
                canvas.drawArc(rectF, 0f, 180f, false, strokePaint)
            }
            UiGlyph.CONTROL_CENTER -> {
                rectF.set(4f, 4f, 10.5f, 10.5f)
                canvas.drawRoundRect(rectF, 2.6f, 2.6f, fillPaint)
                rectF.set(13.5f, 4f, 20f, 10.5f)
                canvas.drawRoundRect(rectF, 2.6f, 2.6f, strokePaint)
                rectF.set(4f, 13.5f, 10.5f, 20f)
                canvas.drawRoundRect(rectF, 2.6f, 2.6f, strokePaint)
                rectF.set(13.5f, 13.5f, 20f, 20f)
                canvas.drawRoundRect(rectF, 3.25f, 3.25f, strokePaint)
            }
            UiGlyph.VOLUME -> {
                path.reset()
                path.moveTo(4.5f, 9.5f)
                path.lineTo(8.5f, 9.5f)
                path.lineTo(13.5f, 5.5f)
                path.lineTo(13.5f, 18.5f)
                path.lineTo(8.5f, 14.5f)
                path.lineTo(4.5f, 14.5f)
                path.close()
                canvas.drawPath(path, strokePaint)
                rectF.set(13.5f, 8.2f, 17.8f, 15.8f)
                canvas.drawArc(rectF, -55f, 110f, false, strokePaint)
                rectF.set(14.5f, 5.5f, 21.0f, 18.5f)
                canvas.drawArc(rectF, -55f, 110f, false, strokePaint)
            }
            UiGlyph.FOLDER -> {
                path.reset()
                path.moveTo(3.8f, 7.2f)
                path.quadTo(3.8f, 5.5f, 5.5f, 5.5f)
                path.lineTo(9.6f, 5.5f)
                path.lineTo(11.4f, 7.6f)
                path.lineTo(18.5f, 7.6f)
                path.quadTo(20.2f, 7.6f, 20.2f, 9.3f)
                path.lineTo(20.2f, 16.8f)
                path.quadTo(20.2f, 18.5f, 18.5f, 18.5f)
                path.lineTo(5.5f, 18.5f)
                path.quadTo(3.8f, 18.5f, 3.8f, 16.8f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            UiGlyph.BLUR -> {
                path.reset()
                path.moveTo(12f, 3.5f)
                path.cubicTo(16.2f, 8.3f, 18.2f, 11.4f, 18.2f, 14.3f)
                path.cubicTo(18.2f, 17.8f, 15.4f, 20.4f, 12f, 20.4f)
                path.cubicTo(8.6f, 20.4f, 5.8f, 17.8f, 5.8f, 14.3f)
                path.cubicTo(5.8f, 11.4f, 7.8f, 8.3f, 12f, 3.5f)
                path.close()
                canvas.drawPath(path, strokePaint)
                rectF.set(8.6f, 11.5f, 15.4f, 17.4f)
                canvas.drawArc(rectF, 15f, 130f, false, strokePaint)
            }
            UiGlyph.SPRING -> {
                path.reset()
                path.moveTo(3.5f, 15.5f)
                path.cubicTo(6.2f, 15.5f, 6.2f, 7.5f, 9.2f, 7.5f)
                path.cubicTo(12.0f, 7.5f, 12.0f, 16.5f, 14.8f, 16.5f)
                path.cubicTo(17.6f, 16.5f, 17.6f, 9.5f, 20.5f, 11.2f)
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(20.5f, 11.2f, 1.4f, fillPaint)
            }
            UiGlyph.TYPOGRAPHY -> {
                canvas.drawLine(5.5f, 6f, 18.5f, 6f, strokePaint)
                canvas.drawLine(12f, 6f, 12f, 18.8f, strokePaint)
                canvas.drawLine(9.5f, 18.8f, 14.5f, 18.8f, strokePaint)
                canvas.drawLine(5.5f, 6f, 5.5f, 8.2f, strokePaint)
                canvas.drawLine(18.5f, 6f, 18.5f, 8.2f, strokePaint)
            }
            UiGlyph.SCRIM -> {
                rectF.set(4.2f, 4.2f, 15.8f, 15.8f)
                canvas.drawRoundRect(rectF, 3f, 3f, strokePaint)
                rectF.set(8.2f, 8.2f, 19.8f, 19.8f)
                canvas.drawRoundRect(rectF, 3f, 3f, fillPaint)
            }
            UiGlyph.WIDGETS -> {
                rectF.set(4f, 4.5f, 20f, 10.5f)
                canvas.drawRoundRect(rectF, 3f, 3f, strokePaint)
                rectF.set(4f, 13.5f, 20f, 19.5f)
                canvas.drawRoundRect(rectF, 3f, 3f, strokePaint)
                canvas.drawCircle(7.5f, 7.5f, 1.2f, fillPaint)
                canvas.drawCircle(7.5f, 16.5f, 1.2f, fillPaint)
                canvas.drawLine(11f, 7.5f, 17f, 7.5f, strokePaint)
                canvas.drawLine(11f, 16.5f, 17f, 16.5f, strokePaint)
            }
            UiGlyph.CORNER_MORPH -> {
                rectF.set(4.5f, 4.5f, 19.5f, 19.5f)
                canvas.drawRoundRect(rectF, 5.5f, 5.5f, strokePaint)
                rectF.set(8.8f, 8.8f, 15.2f, 15.2f)
                canvas.drawRoundRect(rectF, 2f, 2f, fillPaint)
            }
            UiGlyph.VECTOR -> {
                path.reset()
                path.moveTo(12f, 4.2f)
                path.lineTo(19.2f, 11.4f)
                path.lineTo(15.6f, 19.2f)
                path.lineTo(8.4f, 19.2f)
                path.lineTo(4.8f, 11.4f)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(12f, 11.8f, 1.6f, fillPaint)
            }
            UiGlyph.SCOPE -> {
                path.reset()
                path.moveTo(12f, 3.6f)
                path.lineTo(19.2f, 6.6f)
                path.lineTo(19.2f, 11.6f)
                path.cubicTo(19.2f, 16.1f, 16.1f, 19.5f, 12f, 20.8f)
                path.cubicTo(7.9f, 19.5f, 4.8f, 16.1f, 4.8f, 11.6f)
                path.lineTo(4.8f, 6.6f)
                path.close()
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(9.0f, 12.1f)
                path.lineTo(11.1f, 14.2f)
                path.lineTo(15.2f, 9.8f)
                canvas.drawPath(path, strokePaint)
            }
            UiGlyph.RESET -> {
                rectF.set(5f, 5f, 19f, 19f)
                canvas.drawArc(rectF, -45f, 275f, false, strokePaint)
                path.reset()
                path.moveTo(15.2f, 3.8f)
                path.lineTo(18.5f, 6.8f)
                path.lineTo(14.8f, 8.6f)
                canvas.drawPath(path, strokePaint)
            }
            UiGlyph.CHECK_SMALL -> {
                strokePaint.strokeWidth = 2.4f
                path.reset()
                path.moveTo(6.2f, 12.4f)
                path.lineTo(10.3f, 16.5f)
                path.lineTo(18.0f, 8.2f)
                canvas.drawPath(path, strokePaint)
            }
        }
        canvas.restore()
    }
}

/**
 * Pure M3 Expressive Switch (52x32dp pill track, 16->24->28dp spring-morphing handle, checkmark).
 */
class ExpressiveSwitchView(
    context: Context,
    private val scheme: M3ColorScheme
) : View(context) {

    var isChecked: Boolean = false
        private set

    var onCheckedChangeListener: ((Boolean) -> Unit)? = null

    private var isPressedVisual: Boolean = false
    private var progressPct: Float = 0f
    private var colorPct: Float = 0f
    private var handleDiameterDp: Float = UNCHECKED_HANDLE_DP

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trackRect = RectF()
    private val checkPath = Path()

    private val progressSpring = SpringValueAnimator(0f, M3ExpressiveTokens.SPRING_FAST_SPATIAL) { v ->
        progressPct = v
        invalidate()
    }
    private val handleSizeSpring = SpringValueAnimator(UNCHECKED_HANDLE_DP, M3ExpressiveTokens.SPRING_FAST_SPATIAL) { v ->
        handleDiameterDp = v.coerceAtLeast(10f)
        invalidate()
    }
    private val colorSpring = SpringValueAnimator(0f, M3ExpressiveTokens.SPRING_DEFAULT_EFFECTS) { v ->
        colorPct = v.coerceIn(0f, 100f)
        invalidate()
    }

    init {
        setOnClickListener {
            toggleWithAnimation()
        }
    }

    fun setChecked(checked: Boolean, animate: Boolean = true) {
        if (isChecked == checked && animate) return
        isChecked = checked
        val targetPct = if (checked) 100f else 0f
        val targetSizeDp = resolveTargetHandleDp()
        if (!animate) {
            progressSpring.snapTo(targetPct)
            colorSpring.snapTo(targetPct)
            handleSizeSpring.snapTo(targetSizeDp)
        } else {
            progressSpring.animateTo(targetPct, M3ExpressiveTokens.SPRING_FAST_SPATIAL)
            colorSpring.animateTo(targetPct, M3ExpressiveTokens.SPRING_DEFAULT_EFFECTS)
            handleSizeSpring.animateTo(targetSizeDp, M3ExpressiveTokens.SPRING_FAST_SPATIAL)
        }
    }

    fun toggleWithAnimation() {
        val next = !isChecked
        setChecked(next, animate = true)
        onCheckedChangeListener?.invoke(next)
    }

    fun setPressedVisual(pressed: Boolean) {
        if (isPressedVisual == pressed) return
        isPressedVisual = pressed
        handleSizeSpring.animateTo(resolveTargetHandleDp(), M3ExpressiveTokens.SPRING_FAST_SPATIAL)
    }

    private fun resolveTargetHandleDp(): Float = when {
        isPressedVisual -> PRESSED_HANDLE_DP
        isChecked -> CHECKED_HANDLE_DP
        else -> UNCHECKED_HANDLE_DP
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isClickable) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> setPressedVisual(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> setPressedVisual(false)
        }
        return super.onTouchEvent(event)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = M3ExpressiveTokens.dpToPxInt(context, TRACK_WIDTH_DP)
        val h = M3ExpressiveTokens.dpToPxInt(context, TARGET_HEIGHT_DP)
        setMeasuredDimension(
            resolveSize(w, widthMeasureSpec),
            resolveSize(h, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val trackW = M3ExpressiveTokens.dpToPx(context, TRACK_WIDTH_DP)
        val trackH = M3ExpressiveTokens.dpToPx(context, TRACK_HEIGHT_DP)
        val left = (width - trackW) / 2f
        val top = (height - trackH) / 2f
        val trackRadius = trackH / 2f
        val outlineW = M3ExpressiveTokens.dpToPx(context, 2f)

        val tColor = (colorPct / 100f).coerceIn(0f, 1f)
        val tPos = progressPct / 100f

        // Track fill + outline
        trackRect.set(left, top, left + trackW, top + trackH)
        trackPaint.color = lerpArgb(scheme.surfaceContainerHighest, scheme.primary, tColor)
        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackPaint)

        val outlineAlpha = ((1f - tColor) * 255f).roundToInt().coerceIn(0, 255)
        if (outlineAlpha > 0) {
            outlinePaint.strokeWidth = outlineW
            outlinePaint.color = Color.argb(
                outlineAlpha,
                Color.red(scheme.outline),
                Color.green(scheme.outline),
                Color.blue(scheme.outline)
            )
            val halfOutline = outlineW / 2f
            trackRect.set(left + halfOutline, top + halfOutline, left + trackW - halfOutline, top + trackH - halfOutline)
            canvas.drawRoundRect(trackRect, trackRadius - halfOutline, trackRadius - halfOutline, outlinePaint)
        }

        // Handle position & radius
        val startCx = left + trackH / 2f
        val endCx = left + trackW - trackH / 2f
        val cx = startCx + (endCx - startCx) * tPos
        val cy = top + trackH / 2f
        val handleRadius = M3ExpressiveTokens.dpToPx(context, handleDiameterDp) / 2f

        handlePaint.color = lerpArgb(scheme.outline, scheme.onPrimary, tColor)
        canvas.drawCircle(cx, cy, handleRadius, handlePaint)

        // Checkmark on checked handle
        if (tColor > 0.15f) {
            val checkAlpha = (((tColor - 0.15f) / 0.85f).coerceIn(0f, 1f) * 255f).roundToInt()
            checkPaint.color = Color.argb(
                checkAlpha,
                Color.red(scheme.primary),
                Color.green(scheme.primary),
                Color.blue(scheme.primary)
            )
            val s = M3ExpressiveTokens.dpToPx(context, 14f) * tColor.coerceIn(0.6f, 1f)
            checkPaint.strokeWidth = M3ExpressiveTokens.dpToPx(context, 1.9f)
            checkPath.reset()
            checkPath.moveTo(cx - s * 0.28f, cy + s * 0.03f)
            checkPath.lineTo(cx - s * 0.05f, cy + s * 0.25f)
            checkPath.lineTo(cx + s * 0.32f, cy - s * 0.20f)
            canvas.drawPath(checkPath, checkPaint)
        }
    }

    private fun lerpArgb(start: Int, end: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(start) + (Color.alpha(end) - Color.alpha(start)) * f).roundToInt()
        val r = (Color.red(start) + (Color.red(end) - Color.red(start)) * f).roundToInt()
        val g = (Color.green(start) + (Color.green(end) - Color.green(start)) * f).roundToInt()
        val b = (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * f).roundToInt()
        return Color.argb(a.coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    companion object {
        private const val TRACK_WIDTH_DP = 52f
        private const val TRACK_HEIGHT_DP = 32f
        private const val TARGET_HEIGHT_DP = 48f
        private const val UNCHECKED_HANDLE_DP = 16f
        private const val CHECKED_HANDLE_DP = 24f
        private const val PRESSED_HANDLE_DP = 28f
    }
}

/**
 * M3 Expressive pill action button (40dp min height, Full->12dp press spring corner morph).
 */
class ExpressivePillButton(
    context: Context,
    scheme: M3ColorScheme,
    style: ExpressiveButtonStyle,
    label: String,
    glyph: UiGlyph? = null
) : LinearLayout(context) {

    private val morphDrawable: ExpressiveMorphDrawable

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        minimumHeight = M3ExpressiveTokens.dpToPxInt(context, 40f)
        val padH = M3ExpressiveTokens.dpToPxInt(context, 16f)
        val padV = M3ExpressiveTokens.dpToPxInt(context, 10f)
        setPadding(padH, padV, padH, padV)

        val (bgColor, fgColor) = when (style) {
            ExpressiveButtonStyle.FILLED -> scheme.primary to scheme.onPrimary
            ExpressiveButtonStyle.TONAL -> scheme.secondaryContainer to scheme.onSecondaryContainer
        }

        val pressedRadiusPx = M3ExpressiveTokens.dpToPx(context, M3ExpressiveTokens.CORNER_MEDIUM)
        morphDrawable = ExpressiveMorphDrawable(bgColor, pressedRadiusPx).apply {
            setTargetCornerRadius(pressedRadiusPx, topFull = true, animate = false)
            setStateLayerColor(M3ExpressiveTokens.withAlpha(fgColor, 0.10f))
        }
        background = morphDrawable

        if (glyph != null) {
            addView(
                ExpressiveIconView(context, glyph, fgColor, iconSizeDp = 18f),
                LayoutParams(
                    M3ExpressiveTokens.dpToPxInt(context, 18f),
                    M3ExpressiveTokens.dpToPxInt(context, 18f)
                ).apply {
                    marginEnd = M3ExpressiveTokens.dpToPxInt(context, 8f)
                }
            )
        }

        addView(TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(fgColor)
            maxLines = 1
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
        })

        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    morphDrawable.setPressedLayer(true)
                    morphDrawable.setTargetCornerRadius(
                        pressedRadiusPx,
                        topFull = false,
                        animate = true,
                        spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                    )
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    morphDrawable.setPressedLayer(false)
                    morphDrawable.setTargetCornerRadius(
                        pressedRadiusPx,
                        topFull = true,
                        animate = true,
                        spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                    )
                }
            }
            false
        }
    }
}

fun buildSegmentedRowDrawable(
    fillColor: Int,
    rippleColor: Int,
    outerRadiusPx: Float,
    innerRadiusPx: Float,
    position: SegmentPosition
): Drawable {
    val radii = when (position) {
        SegmentPosition.SINGLE -> floatArrayOf(
            outerRadiusPx, outerRadiusPx, outerRadiusPx, outerRadiusPx,
            outerRadiusPx, outerRadiusPx, outerRadiusPx, outerRadiusPx
        )
        SegmentPosition.TOP -> floatArrayOf(
            outerRadiusPx, outerRadiusPx, outerRadiusPx, outerRadiusPx,
            innerRadiusPx, innerRadiusPx, innerRadiusPx, innerRadiusPx
        )
        SegmentPosition.MIDDLE -> floatArrayOf(
            innerRadiusPx, innerRadiusPx, innerRadiusPx, innerRadiusPx,
            innerRadiusPx, innerRadiusPx, innerRadiusPx, innerRadiusPx
        )
        SegmentPosition.BOTTOM -> floatArrayOf(
            innerRadiusPx, innerRadiusPx, innerRadiusPx, innerRadiusPx,
            outerRadiusPx, outerRadiusPx, outerRadiusPx, outerRadiusPx
        )
    }

    val content = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadii = radii
        setColor(fillColor)
    }
    val mask = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadii = radii
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
}

fun buildIconBadge(
    context: Context,
    glyph: UiGlyph,
    containerColor: Int,
    iconColor: Int,
    sizeDp: Float = 40f,
    cornerRadiusDp: Float = 20f
): FrameLayout {
    val containerPx = M3ExpressiveTokens.dpToPxInt(context, sizeDp)
    val iconPx = M3ExpressiveTokens.dpToPxInt(context, (sizeDp * 0.52f).coerceIn(18f, 24f))
    return FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(containerPx, containerPx)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = M3ExpressiveTokens.dpToPx(context, cornerRadiusDp)
            setColor(containerColor)
        }
        val iconView = ExpressiveIconView(context, glyph, iconColor, iconSizeDp = sizeDp * 0.52f)
        addView(
            iconView,
            FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
        )
    }
}

fun buildScopeChip(
    context: Context,
    scheme: M3ColorScheme,
    label: String,
    granted: Boolean
): LinearLayout {
    val radiusPx = M3ExpressiveTokens.dpToPx(context, M3ExpressiveTokens.CORNER_SMALL)
    val padH = M3ExpressiveTokens.dpToPxInt(context, 10f)
    val padV = M3ExpressiveTokens.dpToPxInt(context, 5f)
    val bgColor = if (granted) scheme.secondaryContainer else scheme.surfaceContainerHighest
    val fgColor = if (granted) scheme.onSecondaryContainer else scheme.onSurfaceVariant

    return LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(padH, padV, padH, padV)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(bgColor)
            if (!granted) {
                setStroke(M3ExpressiveTokens.dpToPxInt(context, 1f), scheme.outlineVariant)
            }
        }
        if (granted) {
            val iconPx = M3ExpressiveTokens.dpToPxInt(context, 14f)
            addView(
                ExpressiveIconView(context, UiGlyph.CHECK_SMALL, fgColor, iconSizeDp = 14f),
                LinearLayout.LayoutParams(iconPx, iconPx).apply {
                    marginEnd = M3ExpressiveTokens.dpToPxInt(context, 4f)
                }
            )
        }
        addView(TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(fgColor)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = granted)
        })
    }
}
