package moe.okay.cosmd.hooks

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.TextView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.theme.ExpressiveMorphDrawable
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import java.util.WeakHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shared Material 3 Expressive styling helpers for Control Center secondary/detail dialogs
 * across both `com.android.systemui` and `com.oplus.wirelesssettings`.
 *
 * Strictly zero `androidx.*` imports so cross-process hooks never hit ClassNotFoundException.
 */
object M3DetailStyleHelper {

    data class CornerState(
        val topPx: Float,
        val bottomPx: Float,
        val topFull: Boolean = false,
        val bottomFull: Boolean = false
    )

    private val morphs = WeakHashMap<View, ExpressiveMorphDrawable>()
    private val cornerStates = WeakHashMap<View, CornerState>()
    private val touchAttached = WeakHashMap<View, Boolean>()
    private val taggedSwitches = WeakHashMap<View, Boolean>()

    // Reusable drawing primitives on main UI thread for COUISwitch M3 Expressive rendering
    private val switchTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val switchOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val switchThumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val switchCheckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val switchTrackRect = RectF()
    private val switchCheckPath = Path()

    @SuppressLint("ClickableViewAccessibility")
    fun attachPressMorph(
        view: View,
        morph: ExpressiveMorphDrawable,
        restingState: CornerState,
        stateLayerColor: Int
    ) {
        cornerStates[view] = restingState
        morph.setStateLayerColor(stateLayerColor)
        if (touchAttached[view] == true) return
        touchAttached[view] = true

        view.setOnTouchListener { v, event ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableControlCenter) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    morph.setPressedLayer(true)
                    if (cfg.enableSpringMorph) {
                        val pressedPx = M3ExpressiveTokens.dpToPx(v.context, M3ExpressiveTokens.CORNER_MEDIUM)
                        morph.setTargetCornerRadius(
                            topPx = pressedPx,
                            bottomPx = pressedPx,
                            topFull = false,
                            bottomFull = false,
                            animate = true,
                            spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                        )
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    morph.setPressedLayer(false)
                    val rest = cornerStates[v]
                    if (rest != null) {
                        morph.setTargetCornerRadius(
                            topPx = rest.topPx,
                            bottomPx = rest.bottomPx,
                            topFull = rest.topFull,
                            bottomFull = rest.bottomFull,
                            animate = cfg.enableSpringMorph,
                            spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                        )
                    }
                }
            }
            false
        }
    }

    fun styleSegmentedListCard(
        itemView: View,
        positionInGroup: Int,
        isActive: Boolean,
        cfg: ModuleConfig,
        scheme: M3ColorScheme,
        applyMargins: Boolean = true
    ) {
        val ctx = itemView.context
        val radiiDp = M3ExpressiveTokens.segmentedCardRadiiDp(positionInGroup, isActive)
        val topPx = M3ExpressiveTokens.dpToPx(ctx, radiiDp[0])
        val botPx = M3ExpressiveTokens.dpToPx(ctx, radiiDp[1])

        val baseFill = when {
            isActive -> scheme.primaryContainer
            scheme.isNight -> scheme.surfaceContainerHighest
            else -> scheme.surfaceContainerLowest
        }
        val fill = M3ExpressiveTokens.applySurfaceAlpha(baseFill, cfg.useTranslucentBlur)

        val morph = morphs[itemView] ?: ExpressiveMorphDrawable(fill, topPx).also {
            morphs[itemView] = it
        }
        morph.setTargetColor(fill, animate = false)
        morph.setTargetCornerRadius(
            topPx = topPx,
            bottomPx = botPx,
            topFull = false,
            bottomFull = false,
            animate = false
        )
        if (isActive) {
            morph.setStroke(0f, Color.TRANSPARENT)
        } else {
            val strokePx = M3ExpressiveTokens.dpToPx(ctx, 1f).coerceAtLeast(1f)
            morph.setStroke(strokePx, M3ExpressiveTokens.withAlpha(scheme.outlineVariant, 0.25f))
        }

        itemView.clipToOutline = false
        itemView.background = morph
        val stateLayer = M3ExpressiveTokens.withAlpha(
            if (isActive) scheme.onPrimaryContainer else scheme.onSurface,
            0.10f
        )
        attachPressMorph(itemView, morph, CornerState(topPx, botPx), stateLayer)

        if (applyMargins) {
            val lp = itemView.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                val hMargin = M3ExpressiveTokens.dpToPxInt(ctx, 12f)
                val topMargin = M3ExpressiveTokens.dpToPxInt(
                    ctx,
                    if (positionInGroup == 2 || positionInGroup == 3) 1.5f else 3f
                )
                val bottomMargin = M3ExpressiveTokens.dpToPxInt(
                    ctx,
                    if (positionInGroup == 1 || positionInGroup == 2) 1.5f else 3f
                )
                if (lp.marginStart != hMargin ||
                    lp.marginEnd != hMargin ||
                    lp.topMargin != topMargin ||
                    lp.bottomMargin != bottomMargin
                ) {
                    lp.marginStart = hMargin
                    lp.marginEnd = hMargin
                    lp.topMargin = topMargin
                    lp.bottomMargin = bottomMargin
                    itemView.layoutParams = lp
                }
            }
        }
    }

    fun styleTonalPillButton(
        button: TextView,
        cfg: ModuleConfig,
        scheme: M3ColorScheme,
        fillColor: Int = scheme.secondaryContainer,
        contentColor: Int = scheme.onSecondaryContainer,
        isFooterButton: Boolean = false
    ) {
        val ctx = button.context
        val pillPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_EXTRA_LARGE)
        val morph = morphs[button] ?: ExpressiveMorphDrawable(fillColor, pillPx).also {
            morphs[button] = it
        }
        morph.setTargetColor(fillColor, animate = false)
        morph.setTargetCornerRadius(
            topPx = pillPx,
            bottomPx = pillPx,
            topFull = true,
            bottomFull = true,
            animate = false
        )
        val strokePx = M3ExpressiveTokens.dpToPx(ctx, 1f).coerceAtLeast(1f)
        morph.setStroke(strokePx, M3ExpressiveTokens.withAlpha(scheme.outlineVariant, 0.25f))

        button.clipToOutline = false
        button.background = morph
        button.setTextColor(contentColor)
        if (cfg.enableEmphasizedType) {
            button.typeface = M3ExpressiveTokens.emphasizedTypeface(button.typeface, bold = true)
        }
        attachPressMorph(
            button,
            morph,
            CornerState(pillPx, pillPx, topFull = true, bottomFull = true),
            M3ExpressiveTokens.withAlpha(contentColor, 0.12f)
        )

        if (isFooterButton) {
            button.gravity = Gravity.CENTER
            val targetMinH = M3ExpressiveTokens.dpToPxInt(ctx, 44f)
            if (button.minimumHeight != targetMinH) {
                button.minimumHeight = targetMinH
            }
            val padH = M3ExpressiveTokens.dpToPxInt(ctx, 24f)
            val padV = M3ExpressiveTokens.dpToPxInt(ctx, 10f)
            if (button.paddingLeft != padH || button.paddingTop != padV ||
                button.paddingRight != padH || button.paddingBottom != padV
            ) {
                button.setPadding(padH, padV, padH, padV)
            }
            val lp = button.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                val mH = M3ExpressiveTokens.dpToPxInt(ctx, 16f)
                val mTop = M3ExpressiveTokens.dpToPxInt(ctx, 8f)
                val mBot = M3ExpressiveTokens.dpToPxInt(ctx, 12f)
                if (lp.marginStart != mH || lp.marginEnd != mH || lp.topMargin != mTop || lp.bottomMargin != mBot) {
                    lp.marginStart = mH
                    lp.marginEnd = mH
                    lp.topMargin = mTop
                    lp.bottomMargin = mBot
                    button.layoutParams = lp
                }
            }
        }
    }

    fun styleBadgePill(
        badge: TextView,
        scheme: M3ColorScheme,
        onActiveCard: Boolean = false
    ) {
        val ctx = badge.context
        val fill = if (onActiveCard) scheme.primary else scheme.tertiaryContainer
        val textCol = if (onActiveCard) scheme.onPrimary else scheme.onTertiaryContainer
        badge.setTextColor(textCol)
        badge.typeface = M3ExpressiveTokens.emphasizedTypeface(badge.typeface, bold = true)
        badge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = M3ExpressiveTokens.dpToPx(ctx, 999f)
            setColor(fill)
        }
        val padH = M3ExpressiveTokens.dpToPxInt(ctx, 7f)
        val padV = M3ExpressiveTokens.dpToPxInt(ctx, 2f)
        if (badge.paddingLeft != padH || badge.paddingTop != padV ||
            badge.paddingRight != padH || badge.paddingBottom != padV
        ) {
            badge.setPadding(padH, padV, padH, padV)
        }
    }

    fun styleTonalIconButton(
        iv: ImageView,
        cfg: ModuleConfig,
        scheme: M3ColorScheme,
        onActiveCard: Boolean = false
    ) {
        val ctx = iv.context
        val fill = if (onActiveCard) {
            M3ExpressiveTokens.withAlpha(scheme.onPrimaryContainer, 0.14f)
        } else {
            scheme.secondaryContainer
        }
        val contentColor = if (onActiveCard) scheme.onPrimaryContainer else scheme.onSecondaryContainer
        val pillPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE)
        val morph = morphs[iv] ?: ExpressiveMorphDrawable(fill, pillPx).also {
            morphs[iv] = it
        }
        morph.setTargetColor(fill, animate = false)
        morph.setTargetCornerRadius(
            topPx = pillPx,
            bottomPx = pillPx,
            topFull = true,
            bottomFull = true,
            animate = false
        )

        iv.clipToOutline = false
        iv.background = morph
        iv.clearColorFilter()
        iv.imageTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_enabled), intArrayOf(-android.R.attr.state_enabled)),
            intArrayOf(contentColor, M3ExpressiveTokens.withAlpha(contentColor, 0.38f))
        )
        attachPressMorph(
            iv,
            morph,
            CornerState(pillPx, pillPx, topFull = true, bottomFull = true),
            M3ExpressiveTokens.withAlpha(contentColor, 0.14f)
        )
    }

    fun tagExpressiveSwitch(sw: View) {
        taggedSwitches[sw] = true
    }

    fun isExpressiveSwitch(sw: View): Boolean = taggedSwitches[sw] == true

    fun drawExpressiveSwitch(sw: View, canvas: Canvas) {
        val w = sw.width
        val h = sw.height
        if (w <= 0 || h <= 0) return

        val ctx = sw.context
        val scheme = M3ColorScheme.from(ctx)

        val circleTrans = sw.getFieldValue<Int>("mCircleTranslation") ?: 0
        val defaultTrans = sw.getFieldValue<Int>("mDefaultTranslation") ?: 0
        val isChecked = (sw as? CompoundButton)?.isChecked == true
        val fraction = if (defaultTrans > 0) {
            (circleTrans.toFloat() / defaultTrans.toFloat()).coerceIn(0f, 1f)
        } else {
            if (isChecked) 1f else 0f
        }

        val targetTrackW = M3ExpressiveTokens.dpToPx(ctx, 52f)
        val targetTrackH = M3ExpressiveTokens.dpToPx(ctx, 32f)
        val trackW = min(w.toFloat(), targetTrackW)
        val trackH = min(h.toFloat(), targetTrackH)
        if (trackW <= 0f || trackH <= 0f) return

        val left = (w - trackW) / 2f
        val top = (h - trackH) / 2f
        val right = left + trackW
        val bottom = top + trackH
        val trackRadius = trackH / 2f

        val saveCount = if (!sw.isEnabled) {
            canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (255 * 0.38f).roundToInt())
        } else {
            canvas.save()
        }

        // 1. Track fill (surfaceContainerHighest -> primary)
        switchTrackPaint.color = lerpArgb(scheme.surfaceContainerHighest, scheme.primary, fraction)
        switchTrackRect.set(left, top, right, bottom)
        canvas.drawRoundRect(switchTrackRect, trackRadius, trackRadius, switchTrackPaint)

        // 2. Track outline when unchecked (fades out as switch turns on)
        val strokeAlpha = 1f - fraction
        if (strokeAlpha > 0.01f) {
            val strokeW = M3ExpressiveTokens.dpToPx(ctx, 2f)
            switchOutlinePaint.strokeWidth = strokeW
            switchOutlinePaint.color = M3ExpressiveTokens.withAlpha(scheme.outline, strokeAlpha)
            val half = strokeW / 2f
            switchTrackRect.set(left + half, top + half, right - half, bottom - half)
            val strokeR = (trackH - strokeW) / 2f
            canvas.drawRoundRect(switchTrackRect, strokeR, strokeR, switchOutlinePaint)
        }

        // 3. Thumb diameter: 16dp off -> 24dp on (28dp pressed)
        val offDiam = M3ExpressiveTokens.dpToPx(ctx, 16f)
        val onDiam = M3ExpressiveTokens.dpToPx(ctx, 24f)
        val pressedDiam = M3ExpressiveTokens.dpToPx(ctx, 28f)
        val maxThumbDiam = (trackH - M3ExpressiveTokens.dpToPx(ctx, 4f)).coerceAtLeast(offDiam)
        val thumbDiam = (if (sw.isPressed) pressedDiam else lerp(offDiam, onDiam, fraction))
            .coerceAtMost(maxThumbDiam)
        val thumbR = thumbDiam / 2f

        val isRtl = sw.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val startCx = left + trackH / 2f
        val endCx = right - trackH / 2f
        val effectiveFraction = if (isRtl) 1f - fraction else fraction
        val cx = lerp(startCx, endCx, effectiveFraction)
        val cy = top + trackH / 2f

        switchThumbPaint.color = lerpArgb(scheme.outline, scheme.onPrimary, fraction)
        canvas.drawCircle(cx, cy, thumbR, switchThumbPaint)

        // 4. Optional loading spinner or M3 checkmark inside thumb
        val isLoading = sw.getFieldValue<Boolean>("mIsLoading") == true
        val loadingDrawable = if (isLoading) sw.getFieldValue<Drawable>("mLoadingDrawable") else null
        if (isLoading && loadingDrawable != null) {
            val iconHalf = (thumbR * 0.65f).roundToInt()
            val rot = sw.getFieldValue<Float>("mLoadingRotation") ?: 0f
            val alpha = sw.getFieldValue<Float>("mLoadingAlpha") ?: 1f
            canvas.save()
            canvas.rotate(rot, cx, cy)
            loadingDrawable.setBounds(
                (cx - iconHalf).roundToInt(),
                (cy - iconHalf).roundToInt(),
                (cx + iconHalf).roundToInt(),
                (cy + iconHalf).roundToInt()
            )
            loadingDrawable.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
            loadingDrawable.draw(canvas)
            canvas.restore()
        } else if (fraction > 0.45f) {
            val checkAlpha = ((fraction - 0.45f) / 0.55f).coerceIn(0f, 1f)
            switchCheckPaint.color = M3ExpressiveTokens.withAlpha(scheme.primary, checkAlpha)
            switchCheckPaint.strokeWidth = M3ExpressiveTokens.dpToPx(ctx, 2.0f)
            val u = thumbR * 0.45f
            switchCheckPath.reset()
            switchCheckPath.moveTo(cx - u * 0.95f, cy + u * 0.05f)
            switchCheckPath.lineTo(cx - u * 0.20f, cy + u * 0.80f)
            switchCheckPath.lineTo(cx + u * 1.00f, cy - u * 0.65f)
            canvas.drawPath(switchCheckPath, switchCheckPaint)
        }

        canvas.restoreToCount(saveCount)
    }

    private fun lerp(start: Float, end: Float, fraction: Float): Float =
        start + (end - start) * fraction.coerceIn(0f, 1f)

    private fun lerpArgb(start: Int, end: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(start) + (Color.alpha(end) - Color.alpha(start)) * f).roundToInt()
        val r = (Color.red(start) + (Color.red(end) - Color.red(start)) * f).roundToInt()
        val g = (Color.green(start) + (Color.green(end) - Color.green(start)) * f).roundToInt()
        val b = (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * f).roundToInt()
        return Color.argb(a.coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }
}
