package moe.okay.cosmd.hooks.systemui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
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
import moe.okay.cosmd.hooks.findConstructorOrNull
import moe.okay.cosmd.hooks.findFieldOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.hooks.setFieldValue
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Material 3 Expressive segmented vertical volume slider & dynamic icon contrast hook for
 * ColorOS 17 (`OplusVolumeSeekBar` in both the compact side volume bar and expanded panel).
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

    private data class IconMotionState(
        var initialized: Boolean = false,
        var floatProgress: Float = 0f,
        var targetFloatProgress: Float = Float.NaN,
        var animator: ValueAnimator? = null
    )

    private class LottieBridge(
        val keyPathStarStar: Any,
        val colorFilterProp: Any,
        val simpleColorFilterCtor: Constructor<*>,
        val valueCallbackCtor: Constructor<*>,
        val setValueMethod: Method,
        val addValueCallbackMethod: Method
    )

    private const val CLASS_SEEKBAR = "com.oplus.systemui.volume.OplusVolumeSeekBar"
    private const val CLASS_MATERIAL_HOST = "com.oplus.systemui.volume.utils.material.OplusVolumeBarMaterialHost"
    private const val CLASS_VOLUME_ROW = "com.oplus.systemui.volume.view.OplusVolumeRow"
    private const val CLASS_VOLUME_DIALOG_VIEW = "com.oplus.systemui.volume.view.OplusVolumeDialogView"
    private const val CLASS_EFF_ANIM_VIEW = "com.oplus.anim.EffectiveAnimationView"
    private const val CLASS_OPLUS_EFF_ANIM_VIEW = "com.oplus.systemui.volume.OplusEffectiveAnimationView"

    private const val LARGE_RADIUS_DP = 20f
    private const val SMALL_RADIUS_DP = 4f
    private const val HORIZONTAL_INSET_DP = 2f
    private const val SEPARATOR_GAP_DP = 5f
    private const val SEPARATOR_HEIGHT_DP = 4f
    private const val SEPARATOR_PRESSED_HEIGHT_DP = 2f
    private const val SEPARATOR_OVERHANG_DP = 1.5f
    private const val PRESS_ANIM_MS = 180L

    private const val LOW_PROGRESS_THRESHOLD = 0.33f
    private const val ICON_FLOAT_GAP_ABOVE_SEP_DP = 12f
    private const val ICON_TOP_MARGIN_DP = 8f
    private const val ICON_FLOAT_ANIM_MS = 200L

    private val PRESS_INTERPOLATOR = PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f)
    private val barStates = WeakHashMap<View, BarRuntimeState>()
    private val iconMotionStates = WeakHashMap<View, IconMotionState>()
    private val iconTintCache = WeakHashMap<View, Int>()
    private val lottieCallbacks = WeakHashMap<View, Any>()

    private val clearingBackground = ThreadLocal<Boolean>()
    private val applyingIconTint = ThreadLocal<Boolean>()

    @Volatile
    private var lottieBridgeAttempted = false
    @Volatile
    private var cachedLottieBridge: LottieBridge? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun install(registry: HookRegistry, cl: ClassLoader) {
        hookSeekBar(registry, cl)
        hookMaterialHost(registry, cl)
        hookVolumeContainers(registry, cl)
        hookVolumeIcons(registry, cl)
        registry.logInfo("VolumeDialogHook installed")
    }

    private fun hookSeekBar(registry: HookRegistry, cl: ClassLoader) {
        val seekBarCls = cl.findClassOrNull(CLASS_SEEKBAR) ?: return

        registry.register(
            "vol_seekbar_set_bg",
            seekBarCls.findMethodOrNull("setBackground", Drawable::class.java)
        ) { chain ->
            val cfg = ModuleConfig.current
            val bar = chain.thisObject as? View
            if (bar != null && cfg.enabled && cfg.enableVolumePanel &&
                clearingBackground.get() != true && chain.getArg(0) != null
            ) {
                val res = chain.proceed(arrayOf<Any?>(null))
                clearElevationAndOutline(bar, clearBg = false)
                return@register res
            }
            chain.proceed()
        }

        registry.register(
            "vol_seekbar_no_prog_blur",
            seekBarCls.findMethodOrNull("ensureProgressPlatformBlur")
        ) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableVolumePanel) {
                return@register null
            }
            chain.proceed()
        }

        registry.register(
            "vol_seekbar_attach",
            seekBarCls.findMethodOrNull("onAttachedToWindow")
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val bar = chain.thisObject as? View
            if (bar != null && cfg.enabled && cfg.enableVolumePanel) {
                stripNativeSeekBarChrome(bar)
                bar.invalidate()
            }
            res
        }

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
            if (bar != null && ev != null &&
                (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL)
            ) {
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
                stripNativeSeekBarChrome(bar)
                if (bar.width > 0 && bar.height > 0) {
                    drawSegmentedVolumeSlider(bar, canvas, cl)
                }
                return@register null
            }
            chain.proceed()
        }
    }

    private fun hookMaterialHost(registry: HookRegistry, cl: ClassLoader) {
        val materialHostCls = cl.findClassOrNull(CLASS_MATERIAL_HOST) ?: return
        registry.register(
            "vol_material_no_outline",
            materialHostCls.findMethodOrNull("syncElevationAndOutline")
        ) { chain ->
            val cfg = ModuleConfig.current
            val host = chain.thisObject
            if (host != null && cfg.enabled && cfg.enableVolumePanel) {
                val hostView = host.getFieldValue<View>("context")
                if (hostView != null) {
                    clearElevationAndOutline(hostView, clearBg = true)
                }
                host.setFieldValue("hasSetOutline", false)
                return@register null
            }
            chain.proceed()
        }
    }

    private fun hookVolumeContainers(registry: HookRegistry, cl: ClassLoader) {
        val rowCls = cl.findClassOrNull(CLASS_VOLUME_ROW)
        if (rowCls != null) {
            registry.register("vol_row_init", rowCls.findMethodOrNull("initRow")) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val row = chain.thisObject
                if (row != null && cfg.enabled && cfg.enableVolumePanel) {
                    stripRowViews(row)
                }
                res
            }
        }

        val dialogViewCls = cl.findClassOrNull(CLASS_VOLUME_DIALOG_VIEW)
        if (dialogViewCls != null) {
            registry.registerAll(
                "vol_dialog_view_rows",
                dialogViewCls.findAllMethodsNamed("updateRowsH")
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableVolumePanel) {
                    val row = runCatching { chain.getArg(0) }.getOrNull()
                    if (row != null && row.javaClass.name == CLASS_VOLUME_ROW) {
                        stripRowViews(row)
                    }
                }
                res
            }
        }
    }

    private fun hookVolumeIcons(registry: HookRegistry, cl: ClassLoader) {
        val effAnimCls = cl.findClassOrNull(CLASS_EFF_ANIM_VIEW) ?: return
        val oplusIconCls = cl.findClassOrNull(CLASS_OPLUS_EFF_ANIM_VIEW) ?: return
        val mutators = listOf("setAnimation", "setComposition", "setImageDrawable", "setImageResource")
        for (mName in mutators) {
            val methods = effAnimCls.findAllMethodsNamed(mName)
            if (methods.isEmpty()) continue
            registry.registerAll("vol_icon_$mName", methods) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val view = chain.thisObject as? ImageView
                if (view != null && oplusIconCls.isInstance(view) &&
                    cfg.enabled && cfg.enableVolumePanel && applyingIconTint.get() != true
                ) {
                    val rowObj = findRowForView(view)
                    if (rowObj?.getFieldValue<Boolean>("isMultiMediaVolume") == true) {
                        iconTintCache.remove(view)
                        clearIconTint(view, cl)
                    } else {
                        val cached = iconTintCache[view]
                        if (cached != null) {
                            applyIconTint(view, cached, cl, reattachLottie = true)
                        }
                    }
                }
                res
            }
        }
    }

    private fun stripRowViews(row: Any) {
        val sliderFrame = row.getFieldValue<View>("sliderFrame")
        if (sliderFrame != null) {
            clearElevationAndOutline(sliderFrame, clearBg = true)
        }
        val slider = row.getFieldValue<View>("slider")
        if (slider != null) {
            stripNativeSeekBarChrome(slider)
            slider.invalidate()
        }
    }

    private fun stripNativeSeekBarChrome(bar: View) {
        clearElevationAndOutline(bar, clearBg = true)
        bar.setFieldValue("mIsSupportDeformation", false)
        val parent = bar.parent as? View
        if (parent != null) {
            clearElevationAndOutline(parent, clearBg = true)
        }
        disableAncestorClipping(bar)
    }

    private fun clearElevationAndOutline(view: View, clearBg: Boolean) {
        if (clearBg && view.background != null) {
            clearingBackground.set(true)
            try {
                view.background = null
            } finally {
                clearingBackground.set(false)
            }
        }
        if (view.foreground != null) {
            view.foreground = null
        }
        if (view.elevation != 0f) view.elevation = 0f
        if (view.translationZ != 0f) view.translationZ = 0f
        if (view.stateListAnimator != null) view.stateListAnimator = null
        if (view.outlineProvider != null) view.outlineProvider = null
        if (view.clipToOutline) view.clipToOutline = false
    }

    private fun drawSegmentedVolumeSlider(view: View, canvas: Canvas, cl: ClassLoader) {
        val trackRect = resolveTrackRect(view)
        if (trackRect.width() <= 0f || trackRect.height() <= 0f) return

        val segRect = RectF(trackRect).apply {
            inset(dp(view, HORIZONTAL_INSET_DP), 0f)
        }
        if (segRect.width() <= 0f || segRect.height() <= 0f) return

        val fraction = resolveProgressFraction(view)
        val (inactiveCol, activeCol) = resolveSliderColors(view.context)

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

        updateRowIcon(view, cl, trackRect, fraction, sepRect.top, activeCol, inactiveCol)
    }

    private fun resolveSliderColors(ctx: Context): Pair<Int, Int> {
        val isNight = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val inactiveCol = if (isNight) {
            resolveAndroidColor(ctx, "system_neutral1_800", Color.rgb(46, 48, 55))
        } else {
            resolveAndroidColor(ctx, "system_neutral1_100", Color.rgb(239, 240, 248))
        }
        val activeCol = if (isNight) {
            resolveAndroidColor(ctx, "system_accent1_300", Color.rgb(170, 190, 255))
        } else {
            resolveAndroidColor(ctx, "system_accent1_600", Color.rgb(88, 94, 146))
        }
        return inactiveCol to activeCol
    }

    private fun updateRowIcon(
        slider: View,
        cl: ClassLoader,
        trackRect: RectF,
        fraction: Float,
        sepTopY: Float,
        activeCol: Int,
        inactiveCol: Int
    ) {
        val rowObj = findRowForView(slider)
        val icon = slider.getFieldValue<ImageView>("mIcon")
            ?: rowObj?.getFieldValue<ImageView>("icon")
            ?: return

        if (icon.width <= 0 || icon.height <= 0) {
            icon.post { slider.postInvalidateOnAnimation() }
            return
        }
        disableAncestorClipping(icon)

        val sliderTopInIconParent = resolveOffsetTopInAncestor(slider, icon.parent as? View)
        if (sliderTopInIconParent != null) {
            val isLow = fraction <= LOW_PROGRESS_THRESHOLD
            val desiredBottom = sliderTopInIconParent + sepTopY - dp(slider, ICON_FLOAT_GAP_ABOVE_SEP_DP)
            val minTop = sliderTopInIconParent + trackRect.top + dp(slider, ICON_TOP_MARGIN_DP)
            val desiredTop = max(minTop, desiredBottom - icon.height)
            val floatOffsetY = desiredTop - icon.top
            val floatFrac = resolveIconFloatProgress(icon, slider, isLow)
            val targetTranslationY = floatOffsetY * floatFrac
            if (abs(icon.translationY - targetTranslationY) > 0.5f) {
                icon.translationY = targetTranslationY
            }

            if (rowObj?.getFieldValue<Boolean>("isMultiMediaVolume") == true) {
                if (iconTintCache.remove(icon) != null) {
                    clearIconTint(icon, cl)
                }
                return
            }

            val ctx = icon.context
            val normalColor = if (Color.luminance(activeCol) > 0.52f) {
                resolveAndroidColor(ctx, "system_accent1_800", Color.rgb(37, 49, 73))
            } else {
                resolveAndroidColor(ctx, "system_accent1_0", Color.WHITE)
            }
            val lowColor = if (Color.luminance(inactiveCol) > 0.52f) {
                resolveAndroidColor(ctx, "system_neutral1_800", Color.rgb(45, 48, 56))
            } else {
                resolveAndroidColor(ctx, "system_neutral1_50", Color.rgb(248, 249, 255))
            }
            val targetColor = ArgbEvaluator().evaluate(floatFrac, normalColor, lowColor) as Int
            if (iconTintCache[icon] != targetColor) {
                iconTintCache[icon] = targetColor
                applyIconTint(icon, targetColor, cl, reattachLottie = false)
            }
        }
    }

    private fun resolveOffsetTopInAncestor(view: View, ancestor: View?): Float? {
        if (ancestor == null) return null
        var topSum = 0f
        var current: View? = view
        var depth = 0
        while (current != null && current !== ancestor && depth < 8) {
            topSum += current.top.toFloat()
            current = current.parent as? View
            depth++
        }
        return if (current === ancestor) topSum else null
    }

    private fun resolveIconFloatProgress(icon: View, slider: View, isLow: Boolean): Float {
        val st = iconMotionStates[icon] ?: IconMotionState().also { iconMotionStates[icon] = it }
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
            duration = ICON_FLOAT_ANIM_MS
            interpolator = PRESS_INTERPOLATOR
            addUpdateListener { anim ->
                st.floatProgress = (anim.animatedValue as Float).coerceIn(0f, 1f)
                slider.postInvalidateOnAnimation()
            }
            start()
        }
        return st.floatProgress
    }

    private fun applyIconTint(
        icon: ImageView,
        color: Int,
        cl: ClassLoader,
        reattachLottie: Boolean
    ) {
        applyingIconTint.set(true)
        try {
            if (icon.alpha != 1f) icon.alpha = 1f
            icon.imageTintList = ColorStateList.valueOf(color)
            icon.setColorFilter(color, PorterDuff.Mode.SRC_IN)
            syncLottieColorFilter(icon, color, cl, reattach = reattachLottie)
            icon.invalidate()
        } finally {
            applyingIconTint.set(false)
        }
    }

    private fun clearIconTint(icon: ImageView, cl: ClassLoader) {
        applyingIconTint.set(true)
        try {
            icon.imageTintList = null
            icon.clearColorFilter()
            val bridge = resolveLottieBridge(cl)
            val existingCb = lottieCallbacks[icon]
            if (bridge != null && existingCb != null) {
                runCatching { bridge.setValueMethod.invoke(existingCb, null) }
            }
            icon.invalidate()
        } finally {
            applyingIconTint.set(false)
        }
    }

    private fun syncLottieColorFilter(
        icon: ImageView,
        color: Int,
        cl: ClassLoader,
        reattach: Boolean
    ) {
        val bridge = resolveLottieBridge(cl) ?: return
        val effDrawable = icon.getFieldValue<Any>("effectiveDrawable") ?: return
        runCatching {
            val simpleFilter = bridge.simpleColorFilterCtor.newInstance(color)
            val existingCb = lottieCallbacks[icon]
            if (existingCb == null) {
                val cb = bridge.valueCallbackCtor.newInstance(simpleFilter)
                lottieCallbacks[icon] = cb
                bridge.addValueCallbackMethod.invoke(
                    effDrawable,
                    bridge.keyPathStarStar,
                    bridge.colorFilterProp,
                    cb
                )
            } else {
                bridge.setValueMethod.invoke(existingCb, simpleFilter)
                if (reattach) {
                    bridge.addValueCallbackMethod.invoke(
                        effDrawable,
                        bridge.keyPathStarStar,
                        bridge.colorFilterProp,
                        existingCb
                    )
                }
            }
        }
    }

    private fun resolveLottieBridge(cl: ClassLoader): LottieBridge? {
        if (lottieBridgeAttempted) return cachedLottieBridge
        lottieBridgeAttempted = true
        cachedLottieBridge = runCatching {
            val keyPathCls = cl.findClassOrNull("com.oplus.anim.model.KeyPath") ?: return@runCatching null
            val propCls = cl.findClassOrNull("com.oplus.anim.EffectiveAnimationProperty") ?: return@runCatching null
            val simpleCfCls = cl.findClassOrNull("com.oplus.anim.SimpleColorFilter") ?: return@runCatching null
            val valueCbCls = cl.findClassOrNull("com.oplus.anim.value.EffectiveValueCallback") ?: return@runCatching null
            val drawableCls = cl.findClassOrNull("com.oplus.anim.EffectiveAnimationDrawable") ?: return@runCatching null

            val keyPathCtor = keyPathCls.findConstructorOrNull(Array<String>::class.java) ?: return@runCatching null
            val keyPathStarStar = keyPathCtor.newInstance(arrayOf("**"))
            val colorFilterField = propCls.findFieldOrNull("COLOR_FILTER") ?: return@runCatching null
            val colorFilterProp = colorFilterField.get(null) ?: return@runCatching null
            val simpleCfCtor = simpleCfCls.findConstructorOrNull(Int::class.javaPrimitiveType!!) ?: return@runCatching null
            val valueCbCtor = valueCbCls.findConstructorOrNull(Any::class.java) ?: return@runCatching null
            val setValueMethod = valueCbCls.findMethodOrNull("setValue", Any::class.java) ?: return@runCatching null
            val addValueCbMethod = drawableCls.findMethodOrNull(
                "addValueCallback",
                keyPathCls,
                Any::class.java,
                valueCbCls
            ) ?: return@runCatching null

            LottieBridge(
                keyPathStarStar = keyPathStarStar,
                colorFilterProp = colorFilterProp,
                simpleColorFilterCtor = simpleCfCtor,
                valueCallbackCtor = valueCbCtor,
                setValueMethod = setValueMethod,
                addValueCallbackMethod = addValueCbMethod
            )
        }.getOrNull()
        return cachedLottieBridge
    }

    private fun findRowForView(view: View): Any? {
        var cur: View? = view
        var depth = 0
        while (cur != null && depth < 6) {
            val tag = cur.tag
            if (tag != null && tag.javaClass.name == CLASS_VOLUME_ROW) {
                return tag
            }
            cur = cur.parent as? View
            depth++
        }
        return null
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

    private fun resolveAndroidColor(ctx: Context, name: String, fallback: Int): Int {
        val id = ctx.resources.getIdentifier(name, "color", "android")
        if (id == 0) return fallback
        return runCatching { ctx.getColor(id) }.getOrDefault(fallback)
    }

    private fun dp(view: View, dpVal: Float): Float =
        dpVal * view.resources.displayMetrics.density
}
