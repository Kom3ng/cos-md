package moe.okay.cosmd.theme

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * M3 Expressive drawable supporting spring-based shape morphing (corners) and non-overshooting
 * effects-spring color transitions, plus optional subtle outlineVariant border and pressed state layer.
 */
class ExpressiveMorphDrawable(
    initialColor: Int = Color.TRANSPARENT,
    initialRadiusPx: Float = 0f
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = initialColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0f
        color = Color.TRANSPARENT
    }
    private val stateLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.TRANSPARENT
    }

    private val rectF = RectF()
    private val path = Path()
    private val radii = FloatArray(8)

    private var topRadiusTargetPx: Float = initialRadiusPx
    private var bottomRadiusTargetPx: Float = initialRadiusPx
    private var topIsFull: Boolean = false
    private var bottomIsFull: Boolean = false

    private var currentTopRadiusPx: Float = initialRadiusPx
    private var currentBottomRadiusPx: Float = initialRadiusPx
    private var transitionTopRadiusPx: Float? = null
    private var transitionBottomRadiusPx: Float? = null

    private var startColor: Int = initialColor
    private var targetColor: Int = initialColor
    private var stateLayerColor: Int = Color.TRANSPARENT
    private var isPressedState: Boolean = false

    private val topRadiusSpring = SpringValueAnimator(initialRadiusPx) { v ->
        currentTopRadiusPx = v.coerceAtLeast(0f)
        invalidateSelf()
    }
    private val bottomRadiusSpring = SpringValueAnimator(initialRadiusPx) { v ->
        currentBottomRadiusPx = v.coerceAtLeast(0f)
        invalidateSelf()
    }
    private val colorSpring = SpringValueAnimator(1f, M3ExpressiveTokens.SPRING_DEFAULT_EFFECTS) { t ->
        fillPaint.color = lerpArgb(startColor, targetColor, t.coerceIn(0f, 1f))
        invalidateSelf()
    }

    fun setStroke(widthPx: Float, color: Int) {
        if (strokePaint.strokeWidth != widthPx || strokePaint.color != color) {
            strokePaint.strokeWidth = widthPx
            strokePaint.color = color
            invalidateSelf()
        }
    }

    fun setStateLayerColor(color: Int) {
        if (stateLayerColor != color) {
            stateLayerColor = color
            if (isPressedState) invalidateSelf()
        }
    }

    fun setPressedLayer(pressed: Boolean) {
        if (isPressedState != pressed) {
            isPressedState = pressed
            invalidateSelf()
        }
    }

    fun setTargetColor(color: Int, animate: Boolean) {
        if (targetColor == color && fillPaint.color == color) return
        if (!animate) {
            colorSpring.stop()
            startColor = color
            targetColor = color
            fillPaint.color = color
            invalidateSelf()
            return
        }
        startColor = fillPaint.color
        targetColor = color
        colorSpring.snapTo(0f)
        colorSpring.animateTo(1f, M3ExpressiveTokens.SPRING_DEFAULT_EFFECTS)
    }

    fun setTargetCornerRadius(
        topPx: Float,
        bottomPx: Float = topPx,
        topFull: Boolean = false,
        bottomFull: Boolean = topFull,
        animate: Boolean = true,
        spec: SpringSpec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
    ) {
        topIsFull = topFull
        bottomIsFull = bottomFull
        val resolvedTop = resolveFullIfNeeded(topPx, topFull)
        val resolvedBottom = resolveFullIfNeeded(bottomPx, bottomFull)
        topRadiusTargetPx = resolvedTop
        bottomRadiusTargetPx = resolvedBottom

        if (!animate) {
            topRadiusSpring.snapTo(resolvedTop)
            bottomRadiusSpring.snapTo(resolvedBottom)
            return
        }
        topRadiusSpring.animateTo(resolvedTop, spec)
        bottomRadiusSpring.animateTo(resolvedBottom, spec)
    }

    fun setTransitionCornerRadius(topPx: Float?, bottomPx: Float? = topPx) {
        if (transitionTopRadiusPx != topPx || transitionBottomRadiusPx != bottomPx) {
            transitionTopRadiusPx = topPx
            transitionBottomRadiusPx = bottomPx
            if (topPx == null && bottomPx == null) {
                onBoundsChange(bounds)
            }
            invalidateSelf()
        }
    }

    private fun resolveFullIfNeeded(explicitPx: Float, isFull: Boolean): Float {
        if (!isFull) return explicitPx.coerceAtLeast(0f)
        val b = bounds
        val minDim = min(b.width(), b.height())
        return if (minDim > 0) minDim / 2f else explicitPx.coerceAtLeast(0f)
    }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        if (topIsFull && transitionTopRadiusPx == null) {
            val full = resolveFullIfNeeded(topRadiusTargetPx, true)
            topRadiusTargetPx = full
            topRadiusSpring.snapTo(full)
        }
        if (bottomIsFull && transitionBottomRadiusPx == null) {
            val full = resolveFullIfNeeded(bottomRadiusTargetPx, true)
            bottomRadiusTargetPx = full
            bottomRadiusSpring.snapTo(full)
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return

        val inset = if (strokePaint.strokeWidth > 0f) strokePaint.strokeWidth / 2f else 0f
        rectF.set(
            b.left + inset,
            b.top + inset,
            b.right - inset,
            b.bottom - inset
        )

        val maxR = min(rectF.width(), rectF.height()) / 2f
        val topR = (transitionTopRadiusPx ?: currentTopRadiusPx).coerceIn(0f, maxR)
        val botR = (transitionBottomRadiusPx ?: currentBottomRadiusPx).coerceIn(0f, maxR)

        radii[0] = topR
        radii[1] = topR
        radii[2] = topR
        radii[3] = topR
        radii[4] = botR
        radii[5] = botR
        radii[6] = botR
        radii[7] = botR

        path.reset()
        path.addRoundRect(rectF, radii, Path.Direction.CW)

        canvas.drawPath(path, fillPaint)
        if (isPressedState && Color.alpha(stateLayerColor) > 0) {
            stateLayerPaint.color = stateLayerColor
            canvas.drawPath(path, stateLayerPaint)
        }
        if (strokePaint.strokeWidth > 0f && Color.alpha(strokePaint.color) > 0) {
            canvas.drawPath(path, strokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun lerpArgb(start: Int, end: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(start) + (Color.alpha(end) - Color.alpha(start)) * f).roundToInt()
        val r = (Color.red(start) + (Color.red(end) - Color.red(start)) * f).roundToInt()
        val g = (Color.green(start) + (Color.green(end) - Color.green(start)) * f).roundToInt()
        val b = (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * f).roundToInt()
        return Color.argb(a.coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }
}
