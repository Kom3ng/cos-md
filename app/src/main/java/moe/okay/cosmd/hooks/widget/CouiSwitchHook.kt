package moe.okay.cosmd.hooks.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.CompoundButton
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Global Material 3 Expressive renderer for `com.coui.appcompat.couiswitch.COUISwitch`
 * across SystemUI, Settings, WirelessSettings, and scoped COUI system apps.
 *
 * Renders the 52x32dp M3 track, animated 16dp->24dp thumb (28dp pressed), checkmark / subtle
 * cross glyph, and preserves ColorOS async loading spinner (`mIsLoading`).
 *
 * Strictly zero `androidx.*` imports.
 */
object CouiSwitchHook {

    private class DrawState {
        var progress: Float = 0f
        var lastChecked: Boolean? = null
        var animator: ValueAnimator? = null
    }

    private const val SWITCH_WIDTH_DP = 52f
    private const val SWITCH_HEIGHT_DP = 32f
    private const val THUMB_OFF_DP = 16f
    private const val THUMB_ON_DP = 24f
    private const val THUMB_PRESSED_DP = 28f
    private const val TRACK_STROKE_DP = 2f
    private const val ANIM_DURATION_MS = 250L

    private val SWITCH_INTERPOLATOR = PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f)
    private val appliedViews = WeakHashMap<View, Boolean>()
    private val drawStates = WeakHashMap<View, DrawState>()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trackRect = RectF()
    private val glyphPath = Path()

    fun install(registry: HookRegistry, cl: ClassLoader) {
        val switchClass = cl.findClassOrNull("com.coui.appcompat.couiswitch.COUISwitch") ?: return

        registry.registerAll(
            "coui_switch_ctor",
            switchClass.declaredConstructors.toList()
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val sw = chain.thisObject as? View
            if (sw != null && cfg.enabled && (cfg.enableCouiWidgets || cfg.enableControlCenter)) {
                applyMaterialSwitch(sw)
            }
            res
        }

        registry.register(
            "coui_switch_measure",
            switchClass.findMethodOrNull(
                "onMeasure",
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!
            )
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val sw = chain.thisObject as? View
            if (sw != null && cfg.enabled && (cfg.enableCouiWidgets || cfg.enableControlCenter)) {
                val widthSpec = chain.getArg(0) as? Int ?: 0
                val heightSpec = chain.getArg(1) as? Int ?: 0
                ensureSwitchMeasuredSize(sw, widthSpec, heightSpec)
            }
            res
        }

        registry.register(
            "coui_switch_draw",
            switchClass.findMethodOrNull("onDraw", Canvas::class.java)
        ) { chain ->
            val cfg = ModuleConfig.current
            val sw = chain.thisObject as? View
            val canvas = chain.getArg(0) as? Canvas
            if (sw != null && canvas != null && cfg.enabled &&
                (cfg.enableCouiWidgets || cfg.enableControlCenter)
            ) {
                applyMaterialSwitch(sw)
                drawMaterialSwitch(sw, canvas)
                return@register null
            }
            chain.proceed()
        }

        registry.register(
            "coui_switch_detach",
            switchClass.findMethodOrNull("onDetachedFromWindow")
        ) { chain ->
            val res = chain.proceed()
            val sw = chain.thisObject as? View
            if (sw != null && switchClass.isInstance(sw)) {
                drawStates[sw]?.let { st ->
                    st.animator?.cancel()
                    st.animator = null
                    st.lastChecked = null
                }
            }
            res
        }

        registry.logInfo("CouiSwitchHook installed")
    }

    private fun applyMaterialSwitch(view: View) {
        view.isForceDarkAllowed = false
        if (appliedViews[view] == true) return
        appliedViews[view] = true

        val ctx = view.context
        val minW = M3ExpressiveTokens.dpToPxInt(ctx, SWITCH_WIDTH_DP)
        val minH = M3ExpressiveTokens.dpToPxInt(ctx, SWITCH_HEIGHT_DP)
        runCatching {
            view.javaClass.findMethodOrNull("setSwitchMinWidth", Int::class.javaPrimitiveType!!)
                ?.invoke(view, minW)
        }
        runCatching {
            view.javaClass.findMethodOrNull("setShowText", Boolean::class.javaPrimitiveType!!)
                ?.invoke(view, false)
        }
        runCatching {
            view.javaClass.findMethodOrNull("setSplitTrack", Boolean::class.javaPrimitiveType!!)
                ?.invoke(view, false)
        }
        runCatching {
            view.javaClass.findMethodOrNull("setThumbDrawable", Drawable::class.java)
                ?.invoke(view, ColorDrawable(Color.TRANSPARENT))
        }
        view.minimumWidth = max(view.minimumWidth, minW)
        view.minimumHeight = max(view.minimumHeight, minH)
    }

    private fun ensureSwitchMeasuredSize(view: View, widthSpec: Int, heightSpec: Int) {
        val ctx = view.context
        val targetW = M3ExpressiveTokens.dpToPxInt(ctx, SWITCH_WIDTH_DP)
        val targetH = M3ExpressiveTokens.dpToPxInt(ctx, SWITCH_HEIGHT_DP)
        val measuredW = resolveMeasuredSize(view.measuredWidth, targetW, widthSpec)
        val measuredH = resolveMeasuredSize(view.measuredHeight, targetH, heightSpec)
        if (measuredW != view.measuredWidth || measuredH != view.measuredHeight) {
            runCatching {
                View::class.java.getDeclaredMethod(
                    "setMeasuredDimension",
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!
                ).apply { isAccessible = true }.invoke(view, measuredW, measuredH)
            }
        }
    }

    private fun resolveMeasuredSize(current: Int, minTarget: Int, spec: Int): Int {
        val size = View.MeasureSpec.getSize(spec)
        return when (View.MeasureSpec.getMode(spec)) {
            View.MeasureSpec.EXACTLY -> size
            View.MeasureSpec.AT_MOST -> min(max(current, minTarget), size)
            else -> max(current, minTarget)
        }
    }

    private fun drawMaterialSwitch(sw: View, canvas: Canvas) {
        val w = sw.width
        val h = sw.height
        if (w <= 0 || h <= 0) return

        val ctx: Context = sw.context
        val scheme = M3ColorScheme.from(ctx)
        val isChecked = (sw as? CompoundButton)?.isChecked == true

        val state = drawStates[sw] ?: DrawState().also { drawStates[sw] = it }
        syncCheckedProgress(sw, state, isChecked)
        val p = state.progress.coerceIn(0f, 1f)

        val trackW = min(w.toFloat(), M3ExpressiveTokens.dpToPx(ctx, SWITCH_WIDTH_DP))
        val trackH = min(h.toFloat(), M3ExpressiveTokens.dpToPx(ctx, SWITCH_HEIGHT_DP))
        if (trackW <= 0f || trackH <= 0f) return

        val left = (w - trackW) / 2f
        val top = (h - trackH) / 2f
        val right = left + trackW
        val bottom = top + trackH
        val trackR = trackH / 2f

        val saveCount = if (!sw.isEnabled) {
            canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (255 * 0.38f).roundToInt())
        } else {
            canvas.save()
        }

        // 1. Pill track fill (surfaceContainerHighest -> primary)
        trackPaint.color = lerpArgb(scheme.surfaceContainerHighest, scheme.primary, p)
        trackRect.set(left, top, right, bottom)
        canvas.drawRoundRect(trackRect, trackR, trackR, trackPaint)

        // 2. Unchecked 2dp outline stroke fading cleanly on activation
        val outlineAlpha = 1f - p
        if (outlineAlpha > 0.01f) {
            val strokeW = M3ExpressiveTokens.dpToPx(ctx, TRACK_STROKE_DP)
            outlinePaint.strokeWidth = strokeW
            outlinePaint.color = M3ExpressiveTokens.withAlpha(scheme.outline, outlineAlpha)
            val half = strokeW / 2f
            trackRect.set(left + half, top + half, right - half, bottom - half)
            val innerR = (trackH - strokeW) / 2f
            canvas.drawRoundRect(trackRect, innerR, innerR, outlinePaint)
        }

        // 3. Thumb diameter & position (16dp off -> 24dp on, 28dp pressed)
        val offDiam = M3ExpressiveTokens.dpToPx(ctx, THUMB_OFF_DP)
        val onDiam = M3ExpressiveTokens.dpToPx(ctx, THUMB_ON_DP)
        val pressedDiam = M3ExpressiveTokens.dpToPx(ctx, THUMB_PRESSED_DP)
        val maxDiam = (trackH - M3ExpressiveTokens.dpToPx(ctx, 4f)).coerceAtLeast(offDiam)
        val thumbDiam = (if (sw.isPressed) pressedDiam else lerp(offDiam, onDiam, p))
            .coerceAtMost(maxDiam)
        val thumbR = thumbDiam / 2f

        val isRtl = sw.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val startCx = left + trackH / 2f
        val endCx = right - trackH / 2f
        val effectiveP = if (isRtl) 1f - p else p
        val cx = lerp(startCx, endCx, effectiveP)
        val cy = top + trackH / 2f

        thumbPaint.color = lerpArgb(scheme.outline, scheme.onPrimary, p)
        canvas.drawCircle(cx, cy, thumbR, thumbPaint)

        // 4. ColorOS loading spinner, M3 checkmark (on), or subtle cross (off)
        val isLoading = sw.getFieldValue<Boolean>("mIsLoading") == true
        val loadingDrawable = if (isLoading) sw.getFieldValue<Drawable>("mLoadingDrawable") else null
        if (isLoading && loadingDrawable != null) {
            val halfIcon = (thumbR * 0.65f).roundToInt()
            val rot = sw.getFieldValue<Float>("mLoadingRotation") ?: 0f
            val alpha = sw.getFieldValue<Float>("mLoadingAlpha") ?: 1f
            canvas.save()
            canvas.rotate(rot, cx, cy)
            loadingDrawable.setBounds(
                (cx - halfIcon).roundToInt(),
                (cy - halfIcon).roundToInt(),
                (cx + halfIcon).roundToInt(),
                (cy + halfIcon).roundToInt()
            )
            loadingDrawable.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
            loadingDrawable.draw(canvas)
            canvas.restore()
        } else if (p > 0.45f) {
            val checkAlpha = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
            glyphPaint.color = M3ExpressiveTokens.withAlpha(scheme.primary, checkAlpha)
            glyphPaint.strokeWidth = M3ExpressiveTokens.dpToPx(ctx, 2.0f)
            val u = thumbR * 0.45f
            glyphPath.reset()
            glyphPath.moveTo(cx - u * 0.95f, cy + u * 0.05f)
            glyphPath.lineTo(cx - u * 0.20f, cy + u * 0.80f)
            glyphPath.lineTo(cx + u * 1.00f, cy - u * 0.65f)
            canvas.drawPath(glyphPath, glyphPaint)
        } else if (p < 0.45f && thumbDiam >= offDiam * 0.9f) {
            val closeAlpha = (1f - p / 0.45f).coerceIn(0f, 1f)
            glyphPaint.color = M3ExpressiveTokens.withAlpha(scheme.surfaceContainerHighest, closeAlpha)
            glyphPaint.strokeWidth = M3ExpressiveTokens.dpToPx(ctx, 1.6f)
            val u = thumbR * 0.42f
            glyphPath.reset()
            glyphPath.moveTo(cx - u, cy - u)
            glyphPath.lineTo(cx + u, cy + u)
            glyphPath.moveTo(cx + u, cy - u)
            glyphPath.lineTo(cx - u, cy + u)
            canvas.drawPath(glyphPath, glyphPaint)
        }

        canvas.restoreToCount(saveCount)
    }

    private fun syncCheckedProgress(view: View, state: DrawState, isChecked: Boolean) {
        val target = if (isChecked) 1f else 0f
        val prev = state.lastChecked
        if (prev == null) {
            state.lastChecked = isChecked
            state.progress = target
            return
        }
        if (prev == isChecked) return

        state.lastChecked = isChecked
        state.animator?.cancel()
        if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) {
            state.progress = target
            return
        }
        state.animator = ValueAnimator.ofFloat(state.progress, target).apply {
            duration = ANIM_DURATION_MS
            interpolator = SWITCH_INTERPOLATOR
            addUpdateListener { anim ->
                state.progress = (anim.animatedValue as Float).coerceIn(0f, 1f)
                view.invalidate()
            }
            start()
        }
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
