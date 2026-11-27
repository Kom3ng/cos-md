package moe.okay.cosmd.hooks

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextSwitcher
import android.widget.TextView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.theme.ExpressiveMorphDrawable
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import java.lang.reflect.Constructor
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Transforms Classic QS and Split Control Center tiles, highlight tiles,
 * brightness/volume sliders, and media panel into Material 3 Expressive style.
 */
object ControlCenterHook {

    private val tileMorphDrawables = WeakHashMap<View, ExpressiveMorphDrawable>()
    private val tilePressedStates = WeakHashMap<View, Boolean>()
    private val sliderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun install(registry: HookRegistry, cl: ClassLoader) {
        hookBaseTiles(registry, cl)
        hookTileLabels(registry, cl)
        hookHighlightTiles(registry, cl)
        hookResPoolsAndSpotlight(registry, cl)
        hookQsSliders(registry, cl)
        hookMediaPanel(registry, cl)
        registry.logInfo("ControlCenterHook installed")
    }

    private fun hookBaseTiles(registry: HookRegistry, cl: ClassLoader) {
        val baseTileClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.tile.OplusQSTileBaseView"
        ) ?: return
        val tileStateClass = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State")
        val setDrawableMethod = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.res.drawable.TileDrawableWrapper"
        )?.findMethodOrNull("setDrawable", Drawable::class.java)

        val onDrawableUpdate = baseTileClass.findMethodOrNull(
            "onDrawableUpdate",
            List::class.java,
            Boolean::class.javaPrimitiveType!!
        )
        registry.register("qs_base_tile_drawable", onDrawableUpdate) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                applyBaseTileVisuals(view, setDrawableMethod, animate = false)
            }
            result
        }

        val handleStateChanged = tileStateClass?.let {
            baseTileClass.findMethodOrNull("handleStateChanged", it)
        }
        registry.register("qs_base_tile_state", handleStateChanged) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                val stateObj = chain.getArg(0)
                val stateInt = stateObj?.getFieldValue<Int>("state")
                    ?: view.getFieldValue<Int>("mTileIconState")
                    ?: 1
                applyBaseTileVisuals(view, setDrawableMethod, animate = cfg.enableSpringMorph, overrideState = stateInt)
            }
            result
        }

        val handleColorChanged = tileStateClass?.let {
            baseTileClass.findMethodOrNull("handleQsColorStateChanged\$1", it)
        }
        registry.register("qs_base_tile_color", handleColorChanged) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                val stateObj = chain.getArg(0)
                val stateInt = stateObj?.getFieldValue<Int>("state")
                    ?: view.getFieldValue<Int>("mTileIconState")
                    ?: 1
                applyBaseTileVisuals(view, setDrawableMethod, animate = false, overrideState = stateInt)
            }
            result
        }

        val dispatchTouch = baseTileClass.findMethodOrNull("dispatchTouchEvent", MotionEvent::class.java)
        registry.register("qs_base_tile_touch", dispatchTouch) { chain ->
            val view = chain.thisObject as? View
            val event = chain.getArg(0) as? MotionEvent
            val cfg = ModuleConfig.current
            if (view != null && event != null && cfg.enabled && cfg.enableControlCenter) {
                val stateInt = view.getFieldValue<Int>("mTileIconState") ?: 1
                handleTileTouchMorph(
                    tileView = view,
                    event = event,
                    isActive = stateInt == 2,
                    activeDp = M3ExpressiveTokens.CORNER_LARGE,
                    animate = cfg.enableSpringMorph
                )
            }
            chain.proceed()
        }
    }

    private fun applyBaseTileVisuals(
        tileView: View,
        setDrawableMethod: java.lang.reflect.Method?,
        animate: Boolean,
        overrideState: Int? = null
    ) {
        val ctx = tileView.context
        val scheme = M3ColorScheme.from(ctx)
        val cfg = ModuleConfig.current
        val stateInt = overrideState ?: tileView.getFieldValue<Int>("mTileIconState") ?: 1

        val bgView = tileView.getFieldValue<ImageView>("mBg") ?: return
        val bgWrapper = tileView.getFieldValue<Drawable>("mBgDrawable")
        val morph = ensureMorphForBg(bgView, bgWrapper, setDrawableMethod, scheme)

        val (bgColor, iconColor, isSquare) = when (stateInt) {
            2 -> Triple(
                M3ExpressiveTokens.applySurfaceAlpha(scheme.primary, cfg.useTranslucentBlur),
                scheme.onPrimary,
                true
            )
            0, 101 -> Triple(
                M3ExpressiveTokens.withAlpha(scheme.surfaceContainer, 0.38f),
                M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f),
                false
            )
            else -> Triple(
                M3ExpressiveTokens.applySurfaceAlpha(scheme.surfaceContainerHigh, cfg.useTranslucentBlur),
                scheme.onSurfaceVariant,
                false
            )
        }

        morph.setStateLayerColor(
            M3ExpressiveTokens.withAlpha(if (stateInt == 2) scheme.onPrimary else scheme.onSurface, 0.10f)
        )
        morph.setTargetColor(bgColor, animate = animate)

        val pressed = tilePressedStates[tileView] == true
        val targetRadiusDp = when {
            pressed -> M3ExpressiveTokens.CORNER_MEDIUM
            isSquare -> M3ExpressiveTokens.CORNER_LARGE
            else -> M3ExpressiveTokens.CORNER_LARGE_INCREASED
        }
        morph.setTargetCornerRadius(
            topPx = M3ExpressiveTokens.dpToPx(ctx, targetRadiusDp),
            topFull = !pressed && !isSquare,
            animate = animate,
            spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
        )

        val iconView = tileView.getFieldValue<View>("mIcon")
        tintViewTree(iconView, iconColor)
    }

    private fun hookTileLabels(registry: HookRegistry, cl: ClassLoader) {
        val tileImplClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.tileimpl.OplusQSTileViewImpl"
        ) ?: return
        val tileStateClass = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State") ?: return

        val handleStateChanged = tileImplClass.findMethodOrNull("handleStateChanged", tileStateClass)
        registry.register("qs_tile_impl_state", handleStateChanged) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                val stateInt = (chain.getArg(0)?.getFieldValue<Int>("state"))
                    ?: view.getFieldValue<Int>("mState")
                    ?: 1
                styleTileLabels(view, stateInt, cfg.enableEmphasizedType)
            }
            result
        }

        val handleColorChanged = tileImplClass.findMethodOrNull("handleQsColorStateChanged\$1", tileStateClass)
        registry.register("qs_tile_impl_color", handleColorChanged) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                val stateInt = (chain.getArg(0)?.getFieldValue<Int>("state"))
                    ?: view.getFieldValue<Int>("mState")
                    ?: 1
                styleTileLabels(view, stateInt, cfg.enableEmphasizedType)
            }
            result
        }
    }

    private fun styleTileLabels(tileView: View, stateInt: Int, emphasized: Boolean) {
        val scheme = M3ColorScheme.from(tileView.context)
        val unavailable = stateInt == 0 || stateInt == 101
        val labelColor = if (unavailable) {
            M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
        } else {
            scheme.onSurface
        }
        val secondColor = if (unavailable) {
            M3ExpressiveTokens.withAlpha(scheme.onSurfaceVariant, 0.38f)
        } else {
            scheme.onSurfaceVariant
        }

        tileView.getFieldValue<TextView>("mLabel")?.let { tv ->
            tv.setTextColor(labelColor)
            if (emphasized) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = stateInt == 2)
            }
        }
        tileView.getFieldValue<TextView>("mSecondLine")?.setTextColor(secondColor)
        tileView.getFieldValue<ImageView>("mExpandIndicator")?.imageTintList =
            ColorStateList.valueOf(secondColor)
    }

    private fun hookHighlightTiles(registry: HookRegistry, cl: ClassLoader) {
        val hlClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.tile.OplusQSHighlightTileView"
        ) ?: return
        val tileStateClass = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State")
        val setDrawableMethod = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.res.drawable.TileDrawableWrapper"
        )?.findMethodOrNull("setDrawable", Drawable::class.java)

        val onDrawableUpdate = hlClass.findMethodOrNull(
            "onDrawableUpdate",
            List::class.java,
            Boolean::class.javaPrimitiveType!!
        )
        registry.register("qs_hl_tile_drawable", onDrawableUpdate) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                applyHighlightTileVisuals(view, setDrawableMethod, animate = false)
            }
            result
        }

        val handleStateChanged = tileStateClass?.let {
            hlClass.findMethodOrNull("handleStateChanged", it)
        }
        registry.register("qs_hl_tile_state", handleStateChanged) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                val stateInt = chain.getArg(0)?.getFieldValue<Int>("state")
                    ?: view.getFieldValue<Int>("mTileIconState")
                    ?: 1
                applyHighlightTileVisuals(view, setDrawableMethod, animate = cfg.enableSpringMorph, overrideState = stateInt)
            }
            result
        }

        val colorCallback = tileStateClass?.let {
            hlClass.findMethodOrNull("access\$handleQsColorStateChanged", hlClass, it)
        }
        registry.register("qs_hl_tile_color", colorCallback) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.getArg(0) as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                val stateInt = chain.getArg(1)?.getFieldValue<Int>("state")
                    ?: view.getFieldValue<Int>("mTileIconState")
                    ?: 1
                applyHighlightTileVisuals(view, setDrawableMethod, animate = false, overrideState = stateInt)
            }
            result
        }

        val dispatchTouch = hlClass.findMethodOrNull("dispatchTouchEvent", MotionEvent::class.java)
        registry.register("qs_hl_tile_touch", dispatchTouch) { chain ->
            val view = chain.thisObject as? View
            val event = chain.getArg(0) as? MotionEvent
            val cfg = ModuleConfig.current
            if (view != null && event != null && cfg.enabled && cfg.enableControlCenter) {
                val stateInt = view.getFieldValue<Int>("mTileIconState") ?: 1
                handleTileTouchMorph(
                    tileView = view,
                    event = event,
                    isActive = stateInt == 2,
                    activeDp = M3ExpressiveTokens.CORNER_LARGE_INCREASED,
                    animate = cfg.enableSpringMorph
                )
            }
            chain.proceed()
        }
    }

    private fun applyHighlightTileVisuals(
        tileView: View,
        setDrawableMethod: java.lang.reflect.Method?,
        animate: Boolean,
        overrideState: Int? = null
    ) {
        val ctx = tileView.context
        val scheme = M3ColorScheme.from(ctx)
        val cfg = ModuleConfig.current
        val stateInt = overrideState ?: tileView.getFieldValue<Int>("mTileIconState") ?: 1

        val bgView = tileView.getFieldValue<View>("mBg") ?: return
        val bgWrapper = tileView.getFieldValue<Drawable>("mBgDrawable")
        val morph = ensureMorphForBg(bgView, bgWrapper, setDrawableMethod, scheme)

        val (bgColor, fgColor, isSquare) = when (stateInt) {
            2 -> Triple(
                M3ExpressiveTokens.applySurfaceAlpha(scheme.primary, cfg.useTranslucentBlur),
                scheme.onPrimary,
                true
            )
            0, 101 -> Triple(
                M3ExpressiveTokens.withAlpha(scheme.surfaceContainer, 0.38f),
                M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f),
                false
            )
            else -> Triple(
                M3ExpressiveTokens.applySurfaceAlpha(scheme.surfaceContainerHigh, cfg.useTranslucentBlur),
                scheme.onSurface,
                false
            )
        }

        morph.setStateLayerColor(
            M3ExpressiveTokens.withAlpha(if (stateInt == 2) scheme.onPrimary else scheme.onSurface, 0.10f)
        )
        morph.setTargetColor(bgColor, animate = animate)

        val pressed = tilePressedStates[tileView] == true
        val targetRadiusDp = when {
            pressed -> M3ExpressiveTokens.CORNER_MEDIUM
            isSquare -> M3ExpressiveTokens.CORNER_LARGE_INCREASED
            else -> M3ExpressiveTokens.CORNER_EXTRA_LARGE
        }
        morph.setTargetCornerRadius(
            topPx = M3ExpressiveTokens.dpToPx(ctx, targetRadiusDp),
            topFull = !pressed && !isSquare,
            animate = animate,
            spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
        )

        val iconView = tileView.getFieldValue<View>("iconView")
        val iconColor = if (stateInt == 1) scheme.onSurfaceVariant else fgColor
        tintViewTree(iconView, iconColor)

        val labelSwitcher = tileView.getFieldValue<TextSwitcher>("mLabel")
        if (labelSwitcher != null) {
            for (i in 0 until labelSwitcher.childCount) {
                val tv = labelSwitcher.getChildAt(i) as? TextView ?: continue
                tv.setTextColor(fgColor)
                if (cfg.enableEmphasizedType) {
                    tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = stateInt == 2)
                }
            }
        }
        tileView.getFieldValue<ImageView>("mExpandIndicator")?.imageTintList =
            ColorStateList.valueOf(if (stateInt == 1) scheme.onSurfaceVariant else fgColor)
    }

    private fun hookResPoolsAndSpotlight(registry: HookRegistry, cl: ClassLoader) {
        val colorStateClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.res.model.TileIconColorState"
        )
        val colorStateCtor: Constructor<*>? = colorStateClass?.findConstructorOrNull(
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!
        )

        val poolNames = listOf(
            "com.oplus.systemui.qs.base.res.StdQSResPool",
            "com.oplus.systemui.qs.base.res.SepQSResPool"
        )
        for (poolName in poolNames) {
            val poolClass = cl.findClassOrNull(poolName) ?: continue
            val shortName = poolName.substringAfterLast('.')

            val isSpotLight = poolClass.findMethodOrNull("isSupportSpotLight")
            registry.register("qs_pool_spotlight_$shortName", isSpotLight) { chain ->
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableControlCenter) false else chain.proceed()
            }

            if (colorStateClass != null && colorStateCtor != null) {
                val updateIconState = poolClass.findMethodOrNull("updateTileIconColorState", colorStateClass)
                registry.register("qs_pool_icon_color_$shortName", updateIconState) { chain ->
                    val cfg = ModuleConfig.current
                    if (!cfg.enabled || !cfg.enableControlCenter) {
                        return@register chain.proceed()
                    }
                    val appCtx = getAppContextSafe() ?: return@register chain.proceed()
                    val scheme = M3ColorScheme.from(appCtx)
                    val newState = runCatching {
                        colorStateCtor.newInstance(
                            scheme.onPrimary,
                            scheme.onSurfaceVariant,
                            M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f),
                            false
                        )
                    }.getOrNull() ?: return@register chain.proceed()
                    val args = chain.args.toTypedArray()
                    args[0] = newState
                    chain.proceed(args)
                }
            }
        }

        val spotLightClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.spotlight.SharedSpotLightEffect"
        )
        val spotDraw = spotLightClass?.findMethodOrNull("draw", View::class.java, Canvas::class.java)
        registry.register("qs_shared_spotlight_draw", spotDraw) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableControlCenter) {
                return@register null
            }
            chain.proceed()
        }
    }

    private fun hookQsSliders(registry: HookRegistry, cl: ClassLoader) {
        val baseLayoutClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.seek.OplusQsBaseToggleSliderLayout"
        )
        val toggleLayoutClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.widget.OplusQsToggleSliderLayout"
        )
        val getRadiusMethods = listOfNotNull(
            baseLayoutClass?.findMethodOrNull("getRadius"),
            toggleLayoutClass?.findMethodOrNull("getRadius")
        )
        registry.registerAll("qs_slider_radius", getRadiusMethods) { chain ->
            val cfg = ModuleConfig.current
            val layout = chain.thisObject as? View
            if (layout != null && cfg.enabled && cfg.enableControlCenter) {
                M3ExpressiveTokens.dpToPx(layout.context, M3ExpressiveTokens.CORNER_LARGE)
            } else {
                chain.proceed()
            }
        }

        val seekBarClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.seek.OplusQsVerticalSeekBar"
        ) ?: return
        val onDraw = seekBarClass.findMethodOrNull("onDraw", Canvas::class.java)
        registry.register("qs_seekbar_ondraw", onDraw, deoptimizeTarget = true) { chain ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableControlCenter) {
                return@register chain.proceed()
            }
            val bar = chain.thisObject as? View ?: return@register chain.proceed()
            val canvas = chain.getArg(0) as? Canvas ?: return@register chain.proceed()
            drawM3ExpressiveVerticalSlider(bar, canvas, cfg)
            syncToggleIconTint(bar)
            null
        }
    }

    private fun drawM3ExpressiveVerticalSlider(bar: View, canvas: Canvas, cfg: ModuleConfig) {
        val ctx = bar.context
        val scheme = M3ColorScheme.from(ctx)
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

        val radius = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE)
            .coerceAtMost(min(rect.width(), rect.height()) / 2f)

        // Inactive track
        sliderPaint.color = M3ExpressiveTokens.applySurfaceAlpha(
            scheme.secondaryContainer,
            cfg.useTranslucentBlur
        )
        canvas.drawRoundRect(rect, radius, radius, sliderPaint)

        val progress = runCatching {
            bar.javaClass.findMethodOrNull("getProgress")?.invoke(bar) as? Int
        }.getOrNull() ?: 0
        val max = runCatching {
            bar.javaClass.findMethodOrNull("getMax")?.invoke(bar) as? Int
        }.getOrNull() ?: 100
        val minVal = runCatching {
            bar.javaClass.findMethodOrNull("getMin")?.invoke(bar) as? Int
        }.getOrNull() ?: 0

        val range = (max - minVal).coerceAtLeast(1)
        val fraction = ((progress - minVal).toFloat() / range.toFloat()).coerceIn(0f, 1f)
        val activeTop = rect.bottom - rect.height() * fraction

        if (fraction > 0.01f) {
            val activeRect = RectF(rect.left, activeTop, rect.right, rect.bottom)
            val innerR = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_EXTRA_SMALL)
                .coerceAtMost(activeRect.height() / 2f)
            val activePath = Path().apply {
                addRoundRect(
                    activeRect,
                    floatArrayOf(innerR, innerR, innerR, innerR, radius, radius, radius, radius),
                    Path.Direction.CW
                )
            }
            canvas.save()
            val outerPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
            canvas.clipPath(outerPath)
            sliderPaint.color = scheme.primary
            canvas.drawPath(activePath, sliderPaint)
            canvas.restore()
        }

        // M3 handle indicator (4dp pill) near progress top
        val handleHeight = M3ExpressiveTokens.dpToPx(ctx, 4f)
        val handleMargin = M3ExpressiveTokens.dpToPx(ctx, 8f)
        val handleY = activeTop.coerceIn(rect.top + handleHeight, rect.bottom - handleHeight)
        val handleRect = RectF(
            rect.left + handleMargin,
            handleY - handleHeight / 2f,
            rect.right - handleMargin,
            handleY + handleHeight / 2f
        )
        if (handleRect.width() > 4f) {
            sliderPaint.color = if (fraction > 0.15f) scheme.onPrimary else scheme.primary
            canvas.drawRoundRect(handleRect, handleHeight / 2f, handleHeight / 2f, sliderPaint)
        }

        // Top end stop indicator (3:1 contrast anchor per M3 accessibility spec)
        if (fraction < 0.92f) {
            val dotRadius = M3ExpressiveTokens.dpToPx(ctx, 2f)
            val dotCy = rect.top + M3ExpressiveTokens.dpToPx(ctx, 10f)
            sliderPaint.color = scheme.onSecondaryContainer
            canvas.drawCircle(rect.centerX(), dotCy, dotRadius, sliderPaint)
        }
    }

    private fun syncToggleIconTint(seekBar: View) {
        var parent: Any? = seekBar.parent
        while (parent is View) {
            if (parent.javaClass.name.contains("ToggleSliderLayout")) {
                val toggleView = parent.getFieldValue<View>("toggleView") ?: return
                val scheme = M3ColorScheme.from(seekBar.context)
                val progress = runCatching {
                    seekBar.javaClass.findMethodOrNull("getProgress")?.invoke(seekBar) as? Int
                }.getOrNull() ?: 0
                val max = runCatching {
                    seekBar.javaClass.findMethodOrNull("getMax")?.invoke(seekBar) as? Int
                }.getOrNull() ?: 100
                val ratio = if (max > 0) progress.toFloat() / max.toFloat() else 0f
                val iconColor = if (ratio >= 0.22f) scheme.onPrimary else scheme.onSecondaryContainer
                tintViewTree(toggleView, iconColor)
                return
            }
            parent = parent.parent
        }
    }

    private fun hookMediaPanel(registry: HookRegistry, cl: ClassLoader) {
        val baseMediaClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.media.OplusQsBaseMediaPanelView"
        ) ?: return
        val setDrawableMethod = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.res.drawable.TileDrawableWrapper"
        )?.findMethodOrNull("setDrawable", Drawable::class.java)

        val onDrawableUpdate = baseMediaClass.findMethodOrNull(
            "onDrawableUpdate",
            Boolean::class.javaPrimitiveType!!
        )
        registry.register("qs_media_drawable", onDrawableUpdate) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val panel = chain.thisObject as? View
            if (panel != null && cfg.enabled && cfg.enableControlCenter) {
                styleMediaPanel(panel, setDrawableMethod, cfg)
            }
            result
        }

        val updateColor = baseMediaClass.findMethodOrNull("updateColor")
        registry.register("qs_media_color", updateColor) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            val panel = chain.thisObject as? View
            if (panel != null && cfg.enabled && cfg.enableControlCenter) {
                styleMediaPanel(panel, setDrawableMethod, cfg)
            }
            result
        }
    }

    private fun styleMediaPanel(
        panel: View,
        setDrawableMethod: java.lang.reflect.Method?,
        cfg: ModuleConfig
    ) {
        val ctx = panel.context
        val scheme = M3ColorScheme.from(ctx)
        val bgView = panel.getFieldValue<View>("bg")
        val bgWrapper = panel.getFieldValue<Drawable>("bgDrawable")
        if (bgView != null) {
            val morph = ensureMorphForBg(bgView, bgWrapper, setDrawableMethod, scheme)
            morph.setTargetColor(
                M3ExpressiveTokens.applySurfaceAlpha(scheme.surfaceContainerHigh, cfg.useTranslucentBlur),
                animate = false
            )
            morph.setTargetCornerRadius(
                topPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_EXTRA_LARGE),
                topFull = false,
                animate = false
            )
            morph.setStroke(
                M3ExpressiveTokens.dpToPx(ctx, 0.8f),
                M3ExpressiveTokens.withAlpha(scheme.outlineVariant, 0.35f)
            )
        }

        panel.getFieldValue<TextView>("title")?.let { tv ->
            tv.setTextColor(scheme.onSurface)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
            }
        }
        panel.getFieldValue<TextView>("text")?.setTextColor(scheme.onSurfaceVariant)
        panel.getFieldValue<TextView>("defaultTip")?.setTextColor(scheme.onSurfaceVariant)

        panel.getFieldValue<View>("playOrPauseBtn")?.let { btn ->
            val isPauseAction = panel.getFieldValue<Boolean>("isCurPauseAction") ?: false
            val btnMorph = tileMorphDrawables[btn] ?: ExpressiveMorphDrawable(
                initialColor = scheme.primary,
                initialRadiusPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE)
            ).also {
                tileMorphDrawables[btn] = it
                btn.background = it
            }
            btnMorph.setTargetColor(scheme.primary, animate = cfg.enableSpringMorph)
            btnMorph.setTargetCornerRadius(
                topPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE),
                topFull = !isPauseAction,
                animate = cfg.enableSpringMorph,
                spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
            )
            tintViewTree(btn, scheme.onPrimary)
        }
        tintViewTree(panel.getFieldValue("preBtn"), scheme.onSurfaceVariant)
        tintViewTree(panel.getFieldValue("nextBtn"), scheme.onSurfaceVariant)
        tintViewTree(panel.getFieldValue("mediaOutputBtn"), scheme.primary)
    }

    private fun ensureMorphForBg(
        bgView: View,
        bgWrapper: Drawable?,
        setDrawableMethod: java.lang.reflect.Method?,
        scheme: M3ColorScheme
    ): ExpressiveMorphDrawable {
        val existing = tileMorphDrawables[bgView]
        if (existing != null) {
            if (bgWrapper != null && setDrawableMethod != null) {
                runCatching {
                    val wrapped = bgWrapper.javaClass.findMethodOrNull("getDrawable")?.invoke(bgWrapper)
                    if (wrapped !== existing) {
                        setDrawableMethod.invoke(bgWrapper, existing)
                    }
                }
            } else if (bgView.background !== existing) {
                bgView.background = existing
            }
            return existing
        }

        val initialRadius = M3ExpressiveTokens.dpToPx(bgView.context, M3ExpressiveTokens.CORNER_LARGE)
        val morph = ExpressiveMorphDrawable(scheme.surfaceContainerHigh, initialRadius)
        tileMorphDrawables[bgView] = morph
        if (bgWrapper != null && setDrawableMethod != null) {
            runCatching { setDrawableMethod.invoke(bgWrapper, morph) }
                .onFailure { bgView.background = morph }
        } else {
            bgView.background = morph
        }
        return morph
    }

    private fun handleTileTouchMorph(
        tileView: View,
        event: MotionEvent,
        isActive: Boolean,
        activeDp: Float,
        animate: Boolean
    ) {
        val bgView = tileView.getFieldValue<View>("mBg") ?: return
        val morph = tileMorphDrawables[bgView] ?: return
        val ctx = tileView.context
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tilePressedStates[tileView] = true
                morph.setPressedLayer(true)
                morph.setTargetCornerRadius(
                    topPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_MEDIUM),
                    topFull = false,
                    animate = animate,
                    spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                )
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tilePressedStates[tileView] = false
                morph.setPressedLayer(false)
                val targetDp = if (isActive) activeDp else M3ExpressiveTokens.CORNER_LARGE_INCREASED
                morph.setTargetCornerRadius(
                    topPx = M3ExpressiveTokens.dpToPx(ctx, targetDp),
                    topFull = !isActive,
                    animate = animate,
                    spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                )
            }
        }
    }

    private fun tintViewTree(view: View?, color: Int) {
        if (view == null) return
        when (view) {
            is ImageView -> view.imageTintList = ColorStateList.valueOf(color)
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    tintViewTree(view.getChildAt(i), color)
                }
            }
        }
    }

    private fun getAppContextSafe(): Context? {
        return runCatching {
            val at = Class.forName("android.app.ActivityThread")
            at.getMethod("currentApplication").invoke(null) as? Context
        }.getOrNull()
    }
}
