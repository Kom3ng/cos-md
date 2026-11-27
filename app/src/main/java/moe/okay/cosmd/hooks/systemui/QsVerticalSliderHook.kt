package moe.okay.cosmd.hooks.systemui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.ImageView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * ColorOS 17 port of COUI Expressive `QsVerticalSliderHook`:
 * Draws Material 3 Expressive segmented vertical brightness & volume sliders on
 * `OplusQsVerticalSeekBar` (20dp outer / 4dp inner segments, 5dp gaps, 4dp->2dp press-animated
 * pill separator with +1.5dp horizontal overhang) using native RRO colors, and dynamically
 * adapts icon contrast (onPrimary <-> onSurfaceVariant) when progress drops below 32.7%.
 *
 * Strictly zero `androidx.*` imports.
 */
object QsVerticalSliderHook {

    private data class SliderRuntimeState(
        var initialized: Boolean = false,
        var pointerPressed: Boolean = false,
        var separatorPressProgress: Float = 0f,
        var separatorPressTarget: Float = Float.NaN,
        var separatorAnimator: ValueAnimator? = null
    )

    private data class IconMotionState(
        var initialized: Boolean = false,
        var floatProgress: Float = 0f,
        var targetFloatProgress: Float = Float.NaN,
        var animator: ValueAnimator? = null
    )

    private const val LARGE_RADIUS_DP = 20f
    private const val SMALL_RADIUS_DP = 4f
    private const val HORIZONTAL_INSET_DP = 2f
    private const val SEPARATOR_GAP_DP = 5f
    private const val SEPARATOR_HEIGHT_DP = 4f
    private const val SEPARATOR_PRESSED_HEIGHT_DP = 2f
    private const val SEPARATOR_OVERHANG_DP = 1.5f
    private const val ICON_FLOAT_DISTANCE_DP = 4f
    private const val PRESS_ANIM_DURATION_MS = 180L
    private const val ICON_FLOAT_ANIM_DURATION_MS = 200L
    private const val LOW_PROGRESS_THRESHOLD = 0.327f

    private val PRESS_INTERPOLATOR = PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f)
    private val sliderStates = WeakHashMap<View, SliderRuntimeState>()
    private val iconMotionStates = WeakHashMap<View, IconMotionState>()
    private val iconOverrideColors = WeakHashMap<View, Int>()
    private val applyingIconColor = ThreadLocal<Boolean>()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun install(registry: HookRegistry, cl: ClassLoader) {
        val seekBarCls = cl.findClassOrNull("com.oplus.systemui.qs.base.seek.OplusQsVerticalSeekBar")
            ?: return

        hookTouchState(registry, cl, seekBarCls)
        hookOnDraw(registry, seekBarCls)
        hookRefreshPoints(registry, cl, seekBarCls)
        hookIconColorEnforcers(registry, cl)
        registry.logInfo("QsVerticalSliderHook installed")
    }

    private fun hookTouchState(registry: HookRegistry, cl: ClassLoader, seekBarCls: Class<*>) {
        val couiSeekCls = cl.findClassOrNull("com.coui.appcompat.seekbar.COUIVerticalSeekBar") ?: return
        registry.register(
            "qs_vslider_touch",
            couiSeekCls.findMethodOrNull("onTouchEvent", MotionEvent::class.java)
        ) { chain ->
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            val ev = chain.getArg(0) as? MotionEvent
            if (view != null && ev != null && cfg.enabled && cfg.enableControlCenter &&
                seekBarCls.isInstance(view)
            ) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> setPointerPressed(view, true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> setPointerPressed(view, false)
                }
            }
            val res = chain.proceed()
            if (view != null && ev != null && seekBarCls.isInstance(view)) {
                if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                    setPointerPressed(view, false)
                }
            }
            res
        }
    }

    private fun hookOnDraw(registry: HookRegistry, seekBarCls: Class<*>) {
        registry.register(
            "qs_vslider_draw",
            seekBarCls.findMethodOrNull("onDraw", Canvas::class.java)
        ) { chain ->
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            val canvas = chain.getArg(0) as? Canvas
            if (view != null && canvas != null && cfg.enabled && cfg.enableControlCenter) {
                if (view.width > 0 && view.height > 0) {
                    drawSplitSlider(view, canvas, cfg.useTranslucentBlur)
                }
                return@register null
            }
            chain.proceed()
        }
    }

    private fun hookRefreshPoints(registry: HookRegistry, cl: ClassLoader, seekBarCls: Class<*>) {
        registry.registerAll("qs_vslider_update_color", seekBarCls.findAllMethodsNamed("updateColor")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                view.invalidate()
            }
            res
        }

        val toggleLayoutCls = cl.findClassOrNull(
            "com.oplus.systemui.plugins.qs.widget.OplusQsToggleSliderLayout"
        )
        if (toggleLayoutCls != null) {
            val capsuleMethods = toggleLayoutCls.findAllMethodsNamed("updateCapsuleLayout\$1") +
                toggleLayoutCls.findAllMethodsNamed("updateCapsuleLayout")
            registry.registerAll("qs_vslider_capsule", capsuleMethods) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val layout = chain.thisObject ?: return@registerAll res
                if (cfg.enabled && cfg.enableControlCenter) {
                    val slider = runCatching {
                        layout.javaClass.findMethodOrNull("getSlider")?.invoke(layout) as? View
                    }.getOrNull()
                    if (slider != null) {
                        disableAncestorClipping(slider)
                        slider.invalidate()
                    }
                }
                res
            }
        }
    }

    private fun hookIconColorEnforcers(registry: HookRegistry, cl: ClassLoader) {
        val iconClasses = listOf(
            "com.oplus.systemui.qs.base.seek.ClipBrightnessView",
            "com.oplus.systemui.qs.base.seek.OplusQsVolumeIconView",
            "com.oplus.systemui.plugins.qs.widget.OplusQsVolumeIconView"
        )
        val iconMutators = listOf(
            "updateIconColor",
            "setIconDrawable",
            "setIconColorFilter",
            "disableTheme",
            "setImageDrawable",
            "updateRotation",
            "updateRotationAnimation"
        )
        for (clsName in iconClasses) {
            val cls = cl.findClassOrNull(clsName) ?: continue
            val short = cls.simpleName
            registry.registerAll("qs_vslider_icon_draw_$short", cls.findAllMethodsNamed("onDraw")) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.thisObject as? View
                if (view != null && cls.isInstance(view) && cfg.enabled && cfg.enableControlCenter) {
                    enforceIconColorIfNeeded(view)
                }
                chain.proceed()
            }
            for (mName in iconMutators) {
                val methods = cls.findAllMethodsNamed(mName)
                if (methods.isEmpty()) continue
                registry.registerAll("qs_vslider_icon_${short}_$mName", methods) { chain ->
                    val res = chain.proceed()
                    val cfg = ModuleConfig.current
                    val view = chain.thisObject as? View
                    if (view != null && cls.isInstance(view) && cfg.enabled && cfg.enableControlCenter &&
                        applyingIconColor.get() != true
                    ) {
                        enforceIconColorIfNeeded(view)
                    }
                    res
                }
            }
        }
    }

    private fun drawSplitSlider(view: View, canvas: Canvas, useTranslucentBlur: Boolean) {
        disableAncestorClipping(view)
        val trackRect = resolveTrackRect(view)
        if (trackRect.width() <= 0f || trackRect.height() <= 0f) return

        val segRect = RectF(trackRect).apply {
            inset(dp(view, HORIZONTAL_INSET_DP), 0f)
        }
        if (segRect.width() <= 0f || segRect.height() <= 0f) return

        val fraction = resolveProgressFraction(view)
        val (bgColor, activeColor) = resolveSliderColors(view, useTranslucentBlur)

        val pressFrac = resolveSeparatorPressProgress(view, isPressedOrDragging(view))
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

        trackPaint.color = bgColor
        activePaint.color = activeColor
        sepPaint.color = activeColor

        val largeR = dp(view, LARGE_RADIUS_DP)
        val smallR = dp(view, SMALL_RADIUS_DP)

        if (topSegBottom > trackRect.top + 1f) {
            val r = RectF(segRect.left, trackRect.top, segRect.right, topSegBottom)
            val (topC, botC) = fitSegmentRadii(r, largeR, smallR, isTopSegment = true)
            val path = roundRectPath(r, topC, topC, botC, botC)
            val inactiveDrawable = if (useTranslucentBlur) view.getFieldValue<Drawable>("mInactiveTrackDrawable") else null
            if (inactiveDrawable != null) {
                canvas.save()
                canvas.clipPath(path)
                inactiveDrawable.draw(canvas)
                canvas.restore()
            } else {
                canvas.drawPath(path, trackPaint)
            }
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

        updateSiblingToggleIcon(view, fraction, sepRect.top, activeColor, bgColor)
    }

    private fun updateSiblingToggleIcon(
        slider: View,
        fraction: Float,
        sepTopY: Float,
        activeColor: Int,
        bgColor: Int
    ) {
        val parent = slider.parent as? ViewGroup ?: return
        val toggleView = runCatching {
            parent.javaClass.findMethodOrNull("getToggleView")?.invoke(parent) as? View
        }.getOrNull() ?: return

        if (toggleView.width <= 0 || toggleView.height <= 0) {
            toggleView.post { slider.postInvalidateOnAnimation() }
            return
        }

        disableAncestorClipping(toggleView)
        val isLow = fraction <= LOW_PROGRESS_THRESHOLD
        val floatOffsetY = (((slider.top + sepTopY) - dp(slider, ICON_FLOAT_DISTANCE_DP)) -
            toggleView.height) - toggleView.top
        val floatFrac = resolveIconFloatProgress(toggleView, slider, isLow)
        val targetTranslationY = floatOffsetY * floatFrac
        if (toggleView.translationY != targetTranslationY) {
            toggleView.translationY = targetTranslationY
        }

        val ctx = toggleView.context
        val normalColor = if (Color.luminance(activeColor) > 0.52f) {
            resolveAndroidColor(ctx, "system_accent1_800", Color.rgb(37, 49, 73))
        } else {
            resolveAndroidColor(ctx, "system_accent1_0", Color.WHITE)
        }
        val lowColor = if (Color.luminance(bgColor) > 0.52f) {
            resolveAndroidColor(ctx, "system_neutral1_800", Color.rgb(45, 48, 56))
        } else {
            resolveAndroidColor(ctx, "system_neutral1_50", Color.rgb(248, 249, 255))
        }
        val targetColor = ArgbEvaluator().evaluate(floatFrac, normalColor, lowColor) as Int
        val prev = iconOverrideColors[toggleView]
        if (prev != targetColor) {
            iconOverrideColors[toggleView] = targetColor
            enforceIconColor(toggleView, targetColor)
        }
    }

    private fun resolveIconFloatProgress(toggleView: View, slider: View, isLow: Boolean): Float {
        val st = iconMotionStates[toggleView] ?: IconMotionState().also { iconMotionStates[toggleView] = it }
        val target = if (isLow) 1f else 0f
        if (!st.initialized) {
            st.initialized = true
            st.targetFloatProgress = target
            st.floatProgress = target
            return target
        }
        if (st.targetFloatProgress == target) return st.floatProgress
        st.animator?.cancel()
        st.targetFloatProgress = target
        st.animator = ValueAnimator.ofFloat(st.floatProgress, target).apply {
            duration = ICON_FLOAT_ANIM_DURATION_MS
            interpolator = PRESS_INTERPOLATOR
            addUpdateListener { anim ->
                st.floatProgress = (anim.animatedValue as Float).coerceIn(0f, 1f)
                slider.postInvalidateOnAnimation()
            }
            start()
        }
        return st.floatProgress
    }

    private fun enforceIconColorIfNeeded(view: View) {
        if (applyingIconColor.get() == true) return
        val overrideCol = iconOverrideColors[view] ?: return
        enforceIconColor(view, overrideCol)
    }

    private fun enforceIconColor(view: View, color: Int) {
        applyingIconColor.set(true)
        try {
            val appliedTwoArg = runCatching {
                val m = view.javaClass.findMethodOrNull(
                    "setIconColorFilter",
                    Int::class.javaPrimitiveType!!,
                    PorterDuff.Mode::class.java
                ) ?: return@runCatching false
                m.invoke(view, color, PorterDuff.Mode.SRC_IN)
                true
            }.getOrDefault(false)

            val appliedOneArg = if (!appliedTwoArg) {
                runCatching {
                    val m = view.javaClass.findMethodOrNull(
                        "setIconColorFilter",
                        Int::class.javaPrimitiveType!!
                    ) ?: return@runCatching false
                    m.invoke(view, color)
                    true
                }.getOrDefault(false)
            } else {
                false
            }

            if (!appliedTwoArg && !appliedOneArg) {
                if (view is ImageView) {
                    view.setColorFilter(color, PorterDuff.Mode.SRC_IN)
                }
                var cls: Class<*>? = view.javaClass
                while (cls != null && cls != View::class.java) {
                    for (f in cls.declaredFields) {
                        if (!Modifier.isStatic(f.modifiers) && Drawable::class.java.isAssignableFrom(f.type)) {
                            runCatching {
                                f.isAccessible = true
                                val d = f.get(view) as? Drawable ?: return@runCatching
                                d.setColorFilter(color, PorterDuff.Mode.SRC_IN)
                            }
                        }
                    }
                    cls = cls.superclass
                }
            }
            view.invalidate()
        } finally {
            applyingIconColor.set(false)
        }
    }

    private fun resolveSliderColors(view: View, useTranslucentBlur: Boolean): Pair<Int, Int> {
        val ctx = view.context
        val isNight = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        var bgCol = if (isNight) {
            resolveAndroidColor(ctx, "system_neutral1_800", Color.rgb(46, 48, 55))
        } else {
            resolveAndroidColor(ctx, "system_neutral1_100", Color.rgb(239, 240, 248))
        }
        var activeCol = if (isNight) {
            resolveAndroidColor(ctx, "system_accent1_300", Color.rgb(170, 190, 255))
        } else {
            resolveAndroidColor(ctx, "system_accent1_600", Color.rgb(88, 94, 146))
        }

        if (!useTranslucentBlur) {
            val progResId = ctx.resources.getIdentifier(
                "status_bar_qs_brightness_slider_progress_color",
                "color",
                ctx.packageName
            )
            if (progResId != 0) {
                val resColor = runCatching { ctx.getColor(progResId) }.getOrNull()
                if (resColor != null && Color.alpha(resColor) == 255 &&
                    (isNight || Color.luminance(resColor) < 0.85f)
                ) {
                    activeCol = resColor
                }
            }
            return bgCol to activeCol
        }

        val nativeBg = view.getFieldValue<Int>("mBackgroundColor")
        if (nativeBg != null && Color.alpha(nativeBg) > 0) bgCol = nativeBg
        val nativeActive = view.getFieldValue<Int>("mProgressColor")
        if (nativeActive != null && Color.alpha(nativeActive) > 0) activeCol = nativeActive
        return bgCol to activeCol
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

    private fun setPointerPressed(view: View, pressed: Boolean) {
        val st = sliderStates[view] ?: SliderRuntimeState().also { sliderStates[view] = it }
        if (st.pointerPressed != pressed) {
            st.pointerPressed = pressed
            view.postInvalidateOnAnimation()
        }
    }

    private fun isPressedOrDragging(view: View): Boolean {
        val st = sliderStates[view]
        if (st?.pointerPressed == true || view.isPressed) return true
        return view.getFieldValue<Boolean>("mIsDragging") == true ||
            view.getFieldValue<Boolean>("mStartDragging") == true
    }

    private fun resolveSeparatorPressProgress(view: View, pressed: Boolean): Float {
        val st = sliderStates[view] ?: SliderRuntimeState().also { sliderStates[view] = it }
        val target = if (pressed) 1f else 0f
        if (!st.initialized) {
            st.initialized = true
            st.separatorPressProgress = target
            st.separatorPressTarget = target
            return target
        }
        if (st.separatorPressTarget == target) return st.separatorPressProgress
        st.separatorAnimator?.cancel()
        st.separatorPressTarget = target
        st.separatorAnimator = ValueAnimator.ofFloat(st.separatorPressProgress, target).apply {
            duration = PRESS_ANIM_DURATION_MS
            interpolator = PRESS_INTERPOLATOR
            addUpdateListener { anim ->
                st.separatorPressProgress = (anim.animatedValue as Float).coerceIn(0f, 1f)
                view.postInvalidateOnAnimation()
            }
            start()
        }
        return st.separatorPressProgress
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

    private fun resolveAndroidColor(ctx: Context, name: String, fallback: Int): Int {
        val id = ctx.resources.getIdentifier(name, "color", "android")
        if (id == 0) return fallback
        return runCatching { ctx.getColor(id) }.getOrDefault(fallback)
    }

    private fun dp(view: View, dpVal: Float): Float =
        dpVal * view.resources.displayMetrics.density
}
