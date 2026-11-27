package moe.okay.cosmd.hooks.systemui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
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

/**
 * ColorOS 17 port of COUI Expressive `VolumeDialogOldHook` / segmented L-size vertical slider:
 * Draws Material 3 Expressive segmented vertical volume bars on `OplusVolumeSeekBar`
 * (20dp outer / 4dp inner track segments, 5dp gap, 4dp->2dp press-animated pill stop indicator
 * with +1.5dp horizontal overhang) using Monet RRO colors, while preserving ColorOS native
 * icon & container layout.
 *
 * Strictly zero `androidx.*` imports.
 */
object VolumeDialogHook {

    private data class BarRuntimeState(
        var initialized: Boolean = false,
        var pressed: Boolean = false,
        var pressProgress: Float = 0f,
        var targetProgress: Float = Float.NaN,
        var animator: ValueAnimator? = null
    )

    private const val LARGE_RADIUS_DP = 20f
    private const val SMALL_RADIUS_DP = 4f
    private const val HORIZONTAL_INSET_DP = 2f
    private const val SEPARATOR_GAP_DP = 5f
    private const val SEPARATOR_HEIGHT_DP = 4f
    private const val SEPARATOR_PRESSED_HEIGHT_DP = 2f
    private const val SEPARATOR_OVERHANG_DP = 1.5f
    private const val PRESS_ANIM_MS = 180L

    private val PRESS_INTERPOLATOR = PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f)
    private val barStates = WeakHashMap<View, BarRuntimeState>()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun install(registry: HookRegistry, cl: ClassLoader) {
        val seekBarCls = cl.findClassOrNull("com.oplus.systemui.volume.OplusVolumeSeekBar")
        if (seekBarCls != null) {
            registry.register(
                "vol_seekbar_touch",
                seekBarCls.findMethodOrNull("onTouchEvent", MotionEvent::class.java)
            ) { chain ->
                val cfg = ModuleConfig.current
                val bar = chain.thisObject as? View
                val ev = chain.getArg(0) as? MotionEvent
                if (bar != null && ev != null && cfg.enabled && cfg.enableVolumePanel) {
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> setPressed(bar, true)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> setPressed(bar, false)
                    }
                }
                val res = chain.proceed()
                if (bar != null && ev != null && (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL)) {
                    setPressed(bar, false)
                }
                res
            }

            registry.register(
                "vol_seekbar_draw",
                seekBarCls.findMethodOrNull("onDraw", Canvas::class.java)
            ) { chain ->
                val cfg = ModuleConfig.current
                val bar = chain.thisObject as? View
                val canvas = chain.getArg(0) as? Canvas
                if (bar != null && canvas != null && cfg.enabled && cfg.enableVolumePanel) {
                    if (bar.width > 0 && bar.height > 0) {
                        drawSegmentedVolumeSlider(bar, canvas)
                    }
                    return@register null
                }
                chain.proceed()
            }
        }

        val dialogImplCls = cl.findClassOrNull("com.oplus.systemui.volume.OplusVolumeDialogImpl")
        if (dialogImplCls != null) {
            val rowHooks = dialogImplCls.findAllMethodsNamed("initRow") +
                dialogImplCls.findAllMethodsNamed("updateRowsH")
            registry.registerAll("vol_dialog_rows", rowHooks) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableVolumePanel) {
                    val row = chain.getArg(0)
                    val slider = row?.getFieldValue<View>("slider")
                    if (slider != null) {
                        disableAncestorClipping(slider)
                    }
                }
                res
            }
        }

        registry.logInfo("VolumeDialogHook installed")
    }

    private fun drawSegmentedVolumeSlider(view: View, canvas: Canvas) {
        disableAncestorClipping(view)
        val trackRect = resolveTrackRect(view)
        if (trackRect.width() <= 0f || trackRect.height() <= 0f) return

        val segRect = RectF(trackRect).apply {
            inset(dp(view, HORIZONTAL_INSET_DP), 0f)
        }
        if (segRect.width() <= 0f || segRect.height() <= 0f) return

        val fraction = resolveProgressFraction(view)
        val ctx: Context = view.context
        val scheme = M3ColorScheme.from(ctx)
        val inactiveCol = scheme.secondaryContainer
        val activeCol = scheme.primary

        val pressFrac = stepSeparatorPress(view, isPressedOrDragging(view))
        val restH = dp(view, SEPARATOR_HEIGHT_DP)
        val pressH = dp(view, SEPARATOR_PRESSED_HEIGHT_DP).coerceIn(1f, restH)
        val sepH = restH + (pressH - restH) * pressFrac
        val gap = dp(view, SEPARATOR_GAP_DP)
        val overhang = dp(view, SEPARATOR_OVERHANG_DP)

        val centerY = (trackRect.bottom - trackRect.height() * fraction)
            .coerceIn(trackRect.top, trackRect.bottom)
        val sepTop = (centerY - sepH / 2f).coerceIn(trackRect.top, trackRect.bottom - sepH)
        val sepRect = RectF(
            trackRect.left - overhang,
            sepTop,
            trackRect.right + overhang,
            sepTop + sepH
        )

        val topSegBottom = (sepRect.top - gap).coerceIn(trackRect.top, trackRect.bottom)
        val botSegTop = (sepRect.bottom + gap).coerceIn(trackRect.top, trackRect.bottom)

        bgPaint.color = inactiveCol
        activePaint.color = activeCol
        sepPaint.color = activeCol

        val largeR = dp(view, LARGE_RADIUS_DP)
        val smallR = dp(view, SMALL_RADIUS_DP)

        if (topSegBottom > trackRect.top + 1f) {
            val r = RectF(segRect.left, trackRect.top, segRect.right, topSegBottom)
            val (topC, botC) = fitSegmentRadii(r, largeR, smallR, isTopSegment = true)
            canvas.drawPath(roundRectPath(r, topC, topC, botC, botC), bgPaint)
        }
        if (fraction > 0.001f && botSegTop < trackRect.bottom - 1f) {
            val r = RectF(segRect.left, botSegTop, segRect.right, trackRect.bottom)
            val (topC, botC) = fitSegmentRadii(r, largeR, smallR, isTopSegment = false)
            canvas.drawPath(roundRectPath(r, topC, topC, botC, botC), activePaint)
        }
        if (sepRect.height() > 0.5f) {
            val sepR = sepRect.height() / 2f
            canvas.drawRoundRect(sepRect, sepR, sepR, sepPaint)
        }
    }

    private fun resolveTrackRect(view: View): RectF {
        val rect = view.getFieldValue<Rect>("mBackgroundRect")
        if (rect != null && rect.width() > 0 && rect.height() > 0) {
            return RectF(rect)
        }
        return RectF(
            view.paddingLeft.toFloat(),
            view.paddingTop.toFloat(),
            (view.width - view.paddingRight).toFloat(),
            (view.height - view.paddingBottom).toFloat()
        )
    }

    private fun resolveProgressFraction(view: View): Float {
        val minVal = runCatching {
            view.javaClass.findMethodOrNull("getMin")?.invoke(view) as? Int
        }.getOrNull() ?: 0
        val maxVal = runCatching {
            view.javaClass.findMethodOrNull("getMax")?.invoke(view) as? Int
        }.getOrNull() ?: 100
        val progress = runCatching {
            view.javaClass.findMethodOrNull("getProgress")?.invoke(view) as? Int
        }.getOrNull() ?: 0
        if (maxVal <= minVal) return 0f
        return ((progress - minVal).toFloat() / (maxVal - minVal).toFloat()).coerceIn(0f, 1f)
    }

    private fun isPressedOrDragging(view: View): Boolean {
        val st = barStates[view]
        if (st?.pressed == true || view.isPressed) return true
        return view.getFieldValue<Boolean>("mIsDragging") == true ||
            view.getFieldValue<Boolean>("mStartDragging") == true
    }

    private fun setPressed(view: View, pressed: Boolean) {
        val st = barStates[view] ?: BarRuntimeState().also { barStates[view] = it }
        if (st.pressed != pressed) {
            st.pressed = pressed
            view.postInvalidateOnAnimation()
        }
    }

    private fun stepSeparatorPress(view: View, pressed: Boolean): Float {
        val st = barStates[view] ?: BarRuntimeState().also { barStates[view] = it }
        val target = if (pressed) 1f else 0f
        if (!st.initialized) {
            st.initialized = true
            st.pressProgress = target
            st.targetProgress = target
            return target
        }
        if (st.targetProgress == target) return st.pressProgress
        st.animator?.cancel()
        st.targetProgress = target
        st.animator = ValueAnimator.ofFloat(st.pressProgress, target).apply {
            duration = PRESS_ANIM_MS
            interpolator = PRESS_INTERPOLATOR
            addUpdateListener { anim ->
                st.pressProgress = (anim.animatedValue as Float).coerceIn(0f, 1f)
                view.postInvalidateOnAnimation()
            }
            start()
        }
        return st.pressProgress
    }

    private fun fitSegmentRadii(
        rect: RectF,
        outerR: Float,
        innerR: Float,
        isTopSegment: Boolean
    ): Pair<Float, Float> {
        val h = max(0f, rect.height())
        val halfW = rect.width() / 2f
        if (h <= 0f || halfW <= 0f) return 0f to 0f
        val safeInner = innerR.coerceIn(0f, halfW)
        if (h < safeInner * 2f) {
            val capped = min(h / 2f, halfW)
            return capped to capped
        }
        val availOuter = max(0f, h - safeInner)
        val safeOuter = min(min(outerR.coerceAtLeast(0f), halfW), availOuter)
        return if (isTopSegment) safeOuter to safeInner else safeInner to safeOuter
    }

    private fun roundRectPath(rect: RectF, tl: Float, tr: Float, br: Float, bl: Float): Path {
        val maxR = rect.width() / 2f
        val radii = floatArrayOf(
            tl.coerceIn(0f, maxR), tl.coerceIn(0f, maxR),
            tr.coerceIn(0f, maxR), tr.coerceIn(0f, maxR),
            br.coerceIn(0f, maxR), br.coerceIn(0f, maxR),
            bl.coerceIn(0f, maxR), bl.coerceIn(0f, maxR)
        )
        return Path().apply { addRoundRect(rect, radii, Path.Direction.CW) }
    }

    private fun disableAncestorClipping(view: View) {
        var parent = view.parent
        var depth = 0
        while (parent is ViewGroup && depth < 8) {
            parent.clipChildren = false
            parent.clipToPadding = false
            parent = parent.parent
            depth++
        }
    }

    private fun dp(view: View, dpVal: Float): Float =
        dpVal * view.resources.displayMetrics.density
}
