package moe.okay.cosmd.hooks

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Path
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.theme.ExpressiveMorphDrawable
import moe.okay.cosmd.theme.ExpressiveSpringPhysics
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import moe.okay.cosmd.theme.SpringValueAnimator
import java.util.WeakHashMap
import kotlin.math.min

/**
 * Transforms ColorOS 17 Volume SeekBars, side accessory buttons, settings button,
 * and expanded volume panel into Material 3 Expressive style.
 */
object VolumePanelHook {

    private val buttonMorphs = WeakHashMap<View, ExpressiveMorphDrawable>()
    private val buttonPressed = WeakHashMap<View, Boolean>()
    private val seekBarHandleThickness = WeakHashMap<View, Float>()
    private val seekBarAnimators = WeakHashMap<View, SpringValueAnimator>()
    private val seekPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun install(registry: HookRegistry, cl: ClassLoader) {
        hookVolumeBlurAndSpotlight(registry, cl)
        hookVolumeSeekBar(registry, cl)
        hookVolumeSideAccessoryButton(registry, cl)
        hookVolumeSettingsButton(registry, cl)
        hookVolumeDialogView(registry, cl)
        registry.logInfo("VolumePanelHook installed")
    }

    private fun hookVolumeBlurAndSpotlight(registry: HookRegistry, cl: ClassLoader) {
        val blurManagerClass = cl.findClassOrNull(
            "com.oplus.systemui.volume.utils.material.VolumeBlurManager"
        )
        if (blurManagerClass != null) {
            val applyBarMethod = blurManagerClass.findMethodOrNull(
                "applyVolumeBarPanelBottomAmount",
                View::class.java,
                Float::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!
            )
            registry.register("vol_blur_apply_bar", applyBarMethod) { chain ->
                val cfg = ModuleConfig.current
                val target = chain.getArg(0) as? View
                if (cfg.enabled && cfg.enableVolumePanel && target != null) {
                    val cls = target.javaClass.name
                    if (cls.endsWith("OplusVolumeSideAccessoryButton") ||
                        cls.endsWith("OplusVolumeSettingsButton") ||
                        cls.endsWith("OplusVolumeSeekBar")
                    ) {
                        return@register null
                    }
                }
                chain.proceed()
            }

            val applySettingsMethod = blurManagerClass.findMethodOrNull(
                "applySettingsButtonMixColors",
                View::class.java
            )
            registry.register("vol_blur_apply_settings", applySettingsMethod) { chain ->
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableVolumePanel) {
                    return@register null
                }
                chain.proceed()
            }
        }

        val spotGateClass = cl.findClassOrNull(
            "com.oplus.systemui.volume.utils.effect.OplusVolumeSpotLightGate"
        )
        val isSpotEnabled = spotGateClass?.findMethodOrNull(
            "isVolumeSpotLightEnabled",
            Context::class.java,
            Boolean::class.javaPrimitiveType!!
        )
        registry.register("vol_spotlight_gate", isSpotEnabled) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableVolumePanel) false else chain.proceed()
        }
    }

    private fun hookVolumeSeekBar(registry: HookRegistry, cl: ClassLoader) {
        val seekClass = cl.findClassOrNull("com.oplus.systemui.volume.OplusVolumeSeekBar") ?: return

        val ensureBlur = seekClass.findMethodOrNull("ensureProgressPlatformBlur")
        registry.register("vol_seek_ensure_blur", ensureBlur) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableVolumePanel) {
                return@register null
            }
            chain.proceed()
        }

        val onDraw = seekClass.findMethodOrNull("onDraw", Canvas::class.java)
        registry.register("vol_seek_ondraw", onDraw, deoptimizeTarget = true) { chain ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableVolumePanel) {
                return@register chain.proceed()
            }
            val bar = chain.thisObject as? View ?: return@register chain.proceed()
            val canvas = chain.getArg(0) as? Canvas ?: return@register chain.proceed()
            drawM3VolumeSeekBar(bar, canvas, cfg, cl)
            null
        }

        val onTouch = seekClass.findMethodOrNull("onTouchEvent", MotionEvent::class.java)
        registry.register("vol_seek_touch", onTouch) { chain ->
            val cfg = ModuleConfig.current
            val bar = chain.thisObject as? View
            val ev = chain.getArg(0) as? MotionEvent
            if (bar != null && ev != null && cfg.enabled && cfg.enableVolumePanel) {
                val anim = seekBarAnimators.getOrPut(bar) {
                    SpringValueAnimator(4f, M3ExpressiveTokens.SPRING_FAST_SPATIAL) { value ->
                        seekBarHandleThickness[bar] = value
                        bar.invalidate()
                    }
                }
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (cfg.enableSpringMorph) {
                            anim.animateTo(6f, M3ExpressiveTokens.SPRING_FAST_SPATIAL)
                        } else {
                            anim.snapTo(6f)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (cfg.enableSpringMorph) {
                            anim.animateTo(4f, M3ExpressiveTokens.SPRING_FAST_SPATIAL)
                        } else {
                            anim.snapTo(4f)
                        }
                    }
                }
            }
            chain.proceed()
        }
    }

    private fun drawM3VolumeSeekBar(
        bar: View,
        canvas: Canvas,
        cfg: ModuleConfig,
        cl: ClassLoader
    ) {
        val ctx = bar.context
        val scheme = M3ColorScheme.from(ctx)

        // Ensure native COUI/Oplus background drawable doesn't double-paint behind us
        if (bar.background != null) {
            bar.background = null
        }

        val bgRect = bar.getFieldValue<Rect>("mBackgroundRect")
        val rect = if (bgRect != null && !bgRect.isEmpty) {
            RectF(bgRect)
        } else {
            RectF(
                bar.paddingLeft.toFloat(),
                bar.paddingTop.toFloat(),
                (bar.width - bar.paddingRight).toFloat(),
                (bar.height - bar.paddingBottom).toFloat()
            )
        }
        if (rect.width() <= 1f || rect.height() <= 1f) return

        val progress = runCatching {
            bar.javaClass.findMethodOrNull("getProgress")?.invoke(bar) as? Int
        }.getOrNull() ?: 0
        val max = runCatching {
            bar.javaClass.findMethodOrNull("getMax")?.invoke(bar) as? Int
        }.getOrNull() ?: 100
        val minVal = runCatching {
            bar.javaClass.findMethodOrNull("getMin")?.invoke(bar) as? Int
        }.getOrNull() ?: 0
        val isDisabled = bar.getFieldValue<Boolean>("mIsDisabled") ?: false
        val isSuperVolume = bar.getFieldValue<Boolean>("mIsSuperVolumeOn") ?: false

        val range = (max - minVal).coerceAtLeast(1)
        val fraction = ((progress - minVal).toFloat() / range.toFloat()).coerceIn(0f, 1f)

        val outerRadius = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE)
            .coerceAtMost(min(rect.width(), rect.height()) / 2f)

        // Inactive track
        val inactiveBase = if (isDisabled || fraction == 0f) {
            scheme.surfaceContainerHighest
        } else {
            scheme.secondaryContainer
        }
        seekPaint.color = M3ExpressiveTokens.applySurfaceAlpha(inactiveBase, cfg.useTranslucentBlur)
        canvas.drawRoundRect(rect, outerRadius, outerRadius, seekPaint)

        val activeTop = rect.bottom - rect.height() * fraction
        val activeColor = when {
            isDisabled -> M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
            isSuperVolume -> scheme.tertiary
            else -> scheme.primary
        }

        if (fraction > 0.01f) {
            val activeRect = RectF(rect.left, activeTop, rect.right, rect.bottom)
            val innerRadius = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_EXTRA_SMALL)
                .coerceAtMost(activeRect.height() / 2f)
            val activePath = Path().apply {
                addRoundRect(
                    activeRect,
                    floatArrayOf(
                        innerRadius, innerRadius, innerRadius, innerRadius,
                        outerRadius, outerRadius, outerRadius, outerRadius
                    ),
                    Path.Direction.CW
                )
            }
            val outerPath = Path().apply { addRoundRect(rect, outerRadius, outerRadius, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(outerPath)
            seekPaint.color = activeColor
            canvas.drawPath(activePath, seekPaint)
            canvas.restore()
        }

        // M3 Expressive handle bar
        val handleDp = seekBarHandleThickness[bar] ?: 4f
        val handlePx = M3ExpressiveTokens.dpToPx(ctx, handleDp)
        val handleInset = M3ExpressiveTokens.dpToPx(ctx, 8f)
        val handleY = activeTop.coerceIn(rect.top + handlePx, rect.bottom - handlePx)
        val handleRect = RectF(
            rect.left + handleInset,
            handleY - handlePx / 2f,
            rect.right - handleInset,
            handleY + handlePx / 2f
        )
        if (handleRect.width() > 4f) {
            seekPaint.color = when {
                fraction > 0.16f -> if (isSuperVolume) scheme.onTertiary else scheme.onPrimary
                else -> activeColor
            }
            canvas.drawRoundRect(handleRect, handlePx / 2f, handlePx / 2f, seekPaint)
        }

        // Top stop indicator dot
        if (fraction < 0.92f) {
            val dotR = M3ExpressiveTokens.dpToPx(ctx, 2f)
            val dotCy = rect.top + M3ExpressiveTokens.dpToPx(ctx, 10f)
            seekPaint.color = scheme.onSecondaryContainer
            canvas.drawCircle(rect.centerX(), dotCy, dotR, seekPaint)
        }

        // Sync inset EffectiveAnimationView icon color
        val iconView = bar.getFieldValue<View>("mIcon")
        if (iconView != null) {
            val iconColor = when {
                isDisabled -> M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
                fraction >= 0.22f -> if (isSuperVolume) scheme.onTertiary else scheme.onPrimary
                else -> scheme.onSecondaryContainer
            }
            applyTintToIconOrLottie(iconView, iconColor, cl)
        }
    }

    private fun hookVolumeSideAccessoryButton(registry: HookRegistry, cl: ClassLoader) {
        val sideBtnClass = cl.findClassOrNull(
            "com.oplus.systemui.volume.view.OplusVolumeSideAccessoryButton"
        ) ?: return

        val refreshState = sideBtnClass.findMethodOrNull(
            "refreshBlurLightEnableState",
            Boolean::class.javaPrimitiveType!!
        )
        registry.register("vol_side_btn_refresh", refreshState) { chain ->
            val cfg = ModuleConfig.current
            val btn = chain.thisObject as? View
            if (btn != null && cfg.enabled && cfg.enableVolumePanel) {
                styleSideAccessoryButton(btn, cfg, cl, animate = false)
                return@register null
            }
            chain.proceed()
        }

        val onAttached = sideBtnClass.findMethodOrNull("onAttachedToWindow")
        registry.register("vol_side_btn_attached", onAttached) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val btn = chain.thisObject as? View
            if (btn != null && cfg.enabled && cfg.enableVolumePanel) {
                styleSideAccessoryButton(btn, cfg, cl, animate = false)
            }
            result
        }

        val refreshIcon = sideBtnClass.findMethodOrNull("refreshIconTintForPlatformBlur")
        registry.register("vol_side_btn_icon", refreshIcon) { chain ->
            val cfg = ModuleConfig.current
            val btn = chain.thisObject as? View
            if (btn != null && cfg.enabled && cfg.enableVolumePanel) {
                styleSideAccessoryButton(btn, cfg, cl, animate = false)
                return@register null
            }
            chain.proceed()
        }

        val dispatchTouch = sideBtnClass.findMethodOrNull("dispatchTouchEvent", MotionEvent::class.java)
        registry.register("vol_side_btn_touch", dispatchTouch) { chain ->
            val cfg = ModuleConfig.current
            val btn = chain.thisObject as? View
            val ev = chain.getArg(0) as? MotionEvent
            if (btn != null && ev != null && cfg.enabled && cfg.enableVolumePanel) {
                val active = isButtonActivated(btn)
                handleIconButtonTouch(
                    btn = btn,
                    ev = ev,
                    restingFull = !active,
                    restingSquareDp = M3ExpressiveTokens.CORNER_LARGE,
                    animate = cfg.enableSpringMorph
                )
            }
            chain.proceed()
        }
    }

    private fun styleSideAccessoryButton(
        btn: View,
        cfg: ModuleConfig,
        cl: ClassLoader,
        animate: Boolean
    ) {
        val ctx = btn.context
        val scheme = M3ColorScheme.from(ctx)
        val active = isButtonActivated(btn)
        val pressed = buttonPressed[btn] == true

        val bgColor = if (active) {
            M3ExpressiveTokens.applySurfaceAlpha(scheme.primaryContainer, cfg.useTranslucentBlur)
        } else {
            M3ExpressiveTokens.applySurfaceAlpha(scheme.surfaceContainerHigh, cfg.useTranslucentBlur)
        }
        val iconColor = if (active) scheme.onPrimaryContainer else scheme.onSurface

        val morph = ensureButtonMorph(btn, bgColor, scheme.onSurface)
        morph.setTargetColor(bgColor, animate = animate)

        val targetDp = when {
            pressed -> M3ExpressiveTokens.CORNER_SMALL
            active -> M3ExpressiveTokens.CORNER_LARGE
            else -> M3ExpressiveTokens.CORNER_EXTRA_LARGE
        }
        morph.setTargetCornerRadius(
            topPx = M3ExpressiveTokens.dpToPx(ctx, targetDp),
            topFull = !pressed && !active,
            animate = animate,
            spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
        )

        if (btn is ViewGroup) {
            for (i in 0 until btn.childCount) {
                applyTintToIconOrLottie(btn.getChildAt(i), iconColor, cl)
            }
        }
    }

    private fun hookVolumeSettingsButton(registry: HookRegistry, cl: ClassLoader) {
        val settingsBtnClass = cl.findClassOrNull(
            "com.oplus.systemui.volume.view.OplusVolumeSettingsButton"
        ) ?: return

        val refreshState = settingsBtnClass.findMethodOrNull(
            "refreshBlurLightEnableState",
            Boolean::class.javaPrimitiveType!!
        )
        registry.register("vol_settings_btn_refresh", refreshState) { chain ->
            val cfg = ModuleConfig.current
            val btn = chain.thisObject as? ImageView
            if (btn != null && cfg.enabled && cfg.enableVolumePanel) {
                styleSettingsButton(btn, cfg, animate = false)
                return@register null
            }
            chain.proceed()
        }

        val onAttached = settingsBtnClass.findMethodOrNull("onAttachedToWindow")
        registry.register("vol_settings_btn_attached", onAttached) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val btn = chain.thisObject as? ImageView
            if (btn != null && cfg.enabled && cfg.enableVolumePanel) {
                styleSettingsButton(btn, cfg, animate = false)
            }
            result
        }

        val refreshIcon = settingsBtnClass.findMethodOrNull("refreshIconTintForPlatformBlur")
        registry.register("vol_settings_btn_icon", refreshIcon) { chain ->
            val cfg = ModuleConfig.current
            val btn = chain.thisObject as? ImageView
            if (btn != null && cfg.enabled && cfg.enableVolumePanel) {
                styleSettingsButton(btn, cfg, animate = false)
                return@register null
            }
            chain.proceed()
        }

        val onTouch = settingsBtnClass.findMethodOrNull("onTouchEvent", MotionEvent::class.java)
        registry.register("vol_settings_btn_touch", onTouch) { chain ->
            val cfg = ModuleConfig.current
            val btn = chain.thisObject as? View
            val ev = chain.getArg(0) as? MotionEvent
            if (btn != null && ev != null && cfg.enabled && cfg.enableVolumePanel) {
                handleIconButtonTouch(
                    btn = btn,
                    ev = ev,
                    restingFull = true,
                    restingSquareDp = M3ExpressiveTokens.CORNER_LARGE,
                    animate = cfg.enableSpringMorph
                )
            }
            chain.proceed()
        }
    }

    private fun styleSettingsButton(btn: ImageView, cfg: ModuleConfig, animate: Boolean) {
        val ctx = btn.context
        val scheme = M3ColorScheme.from(ctx)
        val bgColor = M3ExpressiveTokens.applySurfaceAlpha(
            scheme.secondaryContainer,
            cfg.useTranslucentBlur
        )
        val morph = ensureButtonMorph(btn, bgColor, scheme.onSecondaryContainer)
        morph.setTargetColor(bgColor, animate = animate)
        morph.setTargetCornerRadius(
            topPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE),
            topFull = buttonPressed[btn] != true,
            animate = animate,
            spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
        )
        btn.imageTintList = ColorStateList.valueOf(scheme.onSecondaryContainer)
    }

    private fun hookVolumeDialogView(registry: HookRegistry, cl: ClassLoader) {
        val dialogViewClass = cl.findClassOrNull(
            "com.oplus.systemui.volume.view.OplusVolumeDialogView"
        ) ?: return

        val initDialog = dialogViewClass.findMethodOrNull("initDialog")
        registry.register("vol_dialog_init", initDialog) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val host = chain.thisObject
            if (host != null && cfg.enabled && cfg.enableVolumePanel) {
                styleVolumeDialogContainer(host, cfg)
            }
            result
        }
    }

    private fun styleVolumeDialogContainer(host: Any, cfg: ModuleConfig) {
        val dialogGroup = host.getFieldValue<ViewGroup>("mDialogView") ?: return
        val ctx = dialogGroup.context
        val scheme = M3ColorScheme.from(ctx)

        host.getFieldValue<TextView>("mVolumePanelTitleText")?.let { tv ->
            tv.setTextColor(scheme.onSurface)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
            }
        }
        host.getFieldValue<TextView>("mVolumeSettingText")?.let { tv ->
            tv.setTextColor(scheme.onSurfaceVariant)
        }
    }

    private fun ensureButtonMorph(
        btn: View,
        initialColor: Int,
        stateLayerBaseColor: Int
    ): ExpressiveMorphDrawable {
        val existing = buttonMorphs[btn]
        if (existing != null && btn.background === existing) {
            existing.setStateLayerColor(M3ExpressiveTokens.withAlpha(stateLayerBaseColor, 0.10f))
            return existing
        }
        val fallbackR = M3ExpressiveTokens.dpToPx(btn.context, M3ExpressiveTokens.CORNER_LARGE)
        val morph = existing ?: ExpressiveMorphDrawable(initialColor, fallbackR)
        morph.setStateLayerColor(M3ExpressiveTokens.withAlpha(stateLayerBaseColor, 0.10f))
        buttonMorphs[btn] = morph
        btn.clipToOutline = false
        btn.elevation = 0f
        btn.background = morph
        return morph
    }

    private fun handleIconButtonTouch(
        btn: View,
        ev: MotionEvent,
        restingFull: Boolean,
        restingSquareDp: Float,
        animate: Boolean
    ) {
        val morph = buttonMorphs[btn] ?: return
        val ctx = btn.context
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                buttonPressed[btn] = true
                morph.setPressedLayer(true)
                morph.setTargetCornerRadius(
                    topPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_SMALL),
                    topFull = false,
                    animate = animate,
                    spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                )
                if (animate) {
                    btn.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90L).start()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                buttonPressed[btn] = false
                morph.setPressedLayer(false)
                morph.setTargetCornerRadius(
                    topPx = M3ExpressiveTokens.dpToPx(ctx, restingSquareDp),
                    topFull = restingFull,
                    animate = animate,
                    spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                )
                if (animate) {
                    btn.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
                }
            }
        }
    }

    private fun isButtonActivated(btn: View): Boolean {
        if (btn.isActivated || btn.isSelected) return true
        if (btn is ViewGroup) {
            for (i in 0 until btn.childCount) {
                val child = btn.getChildAt(i)
                if (child.isActivated || child.isSelected) return true
                val captionsEnabled = child.getFieldValue<Boolean>("mCaptionsEnabled")
                if (captionsEnabled == true) return true
            }
        }
        return false
    }

    private fun applyTintToIconOrLottie(view: View, color: Int, cl: ClassLoader) {
        if (view.javaClass.name == "com.oplus.anim.EffectiveAnimationView") {
            runCatching {
                val effectiveDrawable = view.getFieldValue<Any>("effectiveDrawable") ?: return
                val keyPathClass = cl.findClassOrNull("com.oplus.anim.model.KeyPath") ?: return
                val propClass = cl.findClassOrNull("com.oplus.anim.EffectiveAnimationProperty") ?: return
                val callbackClass = cl.findClassOrNull("com.oplus.anim.value.EffectiveValueCallback") ?: return
                val filterProp = propClass.findFieldOrNull("COLOR_FILTER")?.get(null) ?: return
                val keyPath = keyPathClass.getConstructor(Array<String>::class.java)
                    .newInstance(arrayOf("**") as Any)
                val colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_ATOP)
                val callback = callbackClass.getConstructor(Any::class.java).newInstance(colorFilter)
                effectiveDrawable.javaClass.findMethodOrNull(
                    "addValueCallback",
                    keyPathClass,
                    ColorFilter::class.java,
                    callbackClass
                )?.invoke(effectiveDrawable, keyPath, filterProp, callback)
            }
            return
        }
        if (view is ImageView) {
            view.imageTintList = ColorStateList.valueOf(color)
        }
    }
}
