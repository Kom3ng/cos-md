package moe.okay.cosmd.hooks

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
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.StateSet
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
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.min

/**
 * Transforms Classic QS and Split Control Center tiles, highlight tiles, 2x2/3-stage tiles,
 * quick-entrance/edit buttons, detail tiles, brightness/volume sliders, and media panel
 * into Material 3 Expressive style.
 */
object ControlCenterHook {

    private val tileMorphDrawables = WeakHashMap<View, ExpressiveMorphDrawable>()
    private val tilePressedStates = WeakHashMap<View, Boolean>()
    private val tileViewOwners = WeakHashMap<View, View>() // bgView -> owner tileView
    private val sliderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun install(registry: HookRegistry, cl: ClassLoader) {
        QsDrawableRefreshHook.install(registry, cl)
        hookQsColorUtilFlags(registry, cl)
        hookBaseTiles(registry, cl)
        hookTileLabels(registry, cl)
        hookHighlightTiles(registry, cl)
        hookSplitResizeableTiles(registry, cl)
        hookSplitTileLabelsAndIcons(registry, cl)
        hookQuickEntranceAndEditButtons(registry, cl)
        hookDetailAndScenarioTiles(registry, cl)
        hookUniversalPressMorph(registry, cl)
        hookResPoolsAndSpotlight(registry, cl)
        hookQsSliders(registry, cl)
        hookMediaPanel(registry, cl)
        QsCornerMorphHook.install(registry, cl)
        QsDetailHook.install(registry, cl)
        registry.logInfo("ControlCenterHook installed")
    }

    private fun hookQsColorUtilFlags(registry: HookRegistry, cl: ClassLoader) {
        val colorUtilClass = cl.findClassOrNull("com.oplus.systemui.qs.base.util.QsColorUtil") ?: return
        registry.register(
            "qs_color_util_dark_theme",
            colorUtilClass.findMethodOrNull(
                "isNeedDarkThemeColor",
                Context::class.java,
                Boolean::class.javaPrimitiveType!!
            )
        ) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableControlCenter) false else chain.proceed()
        }
        registry.register(
            "qs_color_util_media_light",
            colorUtilClass.findMethodOrNull(
                "isMediaIconNeedUseLightColor",
                Context::class.java,
                Boolean::class.javaPrimitiveType!!
            )
        ) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableControlCenter) false else chain.proceed()
        }
    }

    // -------------------------------------------------------------------------
    // Classic QS 1x1 & 2x1 Tiles
    // -------------------------------------------------------------------------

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
                val stateInt = chain.getArg(0)?.getFieldValue<Int>("state")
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
                val stateInt = chain.getArg(0)?.getFieldValue<Int>("state")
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
        setDrawableMethod: Method?,
        animate: Boolean,
        overrideState: Int? = null
    ) {
        val ctx = tileView.context
        val scheme = M3ColorScheme.from(ctx)
        val cfg = ModuleConfig.current
        val stateInt = overrideState ?: tileView.getFieldValue<Int>("mTileIconState") ?: 1

        val bgView = tileView.getFieldValue<ImageView>("mBg") ?: return
        val bgWrapper = tileView.getFieldValue<Drawable>("mBgDrawable")
        tileViewOwners[bgView] = tileView
        val morph = ensureMorphForBg(bgView, bgWrapper, setDrawableMethod, scheme)

        val (bgColor, iconColor, isSquare) = resolveTileStateColors(scheme, cfg, stateInt, inactiveUsesVariant = true)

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
        setDrawableMethod: Method?,
        animate: Boolean,
        overrideState: Int? = null
    ) {
        val ctx = tileView.context
        val scheme = M3ColorScheme.from(ctx)
        val cfg = ModuleConfig.current
        val stateInt = overrideState ?: tileView.getFieldValue<Int>("mTileIconState") ?: 1

        val bgView = tileView.getFieldValue<View>("mBg") ?: return
        val bgWrapper = tileView.getFieldValue<Drawable>("mBgDrawable")
        tileViewOwners[bgView] = tileView
        val morph = ensureMorphForBg(bgView, bgWrapper, setDrawableMethod, scheme)

        val (bgColor, fgColor, isSquare) = resolveTileStateColors(scheme, cfg, stateInt, inactiveUsesVariant = false)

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
        styleTextSwitcher(labelSwitcher, fgColor, bold = cfg.enableEmphasizedType && stateInt == 2)
        tileView.getFieldValue<ImageView>("mExpandIndicator")?.imageTintList =
            ColorStateList.valueOf(if (stateInt == 1) scheme.onSurfaceVariant else fgColor)
    }

    // -------------------------------------------------------------------------
    // Split Control Center Resizeable Tiles (1x1, 2x1, 2x2, 3-Stage)
    // -------------------------------------------------------------------------

    private fun hookSplitResizeableTiles(registry: HookRegistry, cl: ClassLoader) {
        val baseClass = cl.findClassOrNull(
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableTileView"
        ) ?: return
        val tileStateClass = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State")
        val wrapperClass = cl.findClassOrNull("com.oplus.systemui.qs.base.res.drawable.TileDrawableWrapper")
        val setDrawableMethod = wrapperClass?.findMethodOrNull("setDrawable", Drawable::class.java)
        val transitionClass = cl.findClassOrNull("com.oplus.systemui.qs.base.res.drawable.TileTransitionDrawable")
        val setTransAlphaMethod = transitionClass?.findMethodOrNull("setTransitionAlpha", Int::class.javaPrimitiveType!!)

        registry.register("qs_sep_attached", baseClass.findMethodOrNull("onAttachedToWindow")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                applySplitTileVisuals(view, setDrawableMethod, setTransAlphaMethod, animate = false)
            }
            res
        }

        registry.register(
            "qs_sep_theme_applied",
            baseClass.findMethodOrNull("onThemeApplied", Boolean::class.javaPrimitiveType!!)
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                applySplitTileVisuals(view, setDrawableMethod, setTransAlphaMethod, animate = false)
            }
            res
        }

        registry.register(
            "qs_sep_config_changed",
            baseClass.findMethodOrNull("onConfigurationChanged", Configuration::class.java)
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter) {
                applySplitTileVisuals(view, setDrawableMethod, setTransAlphaMethod, animate = false)
            }
            res
        }

        if (tileStateClass != null) {
            registry.register(
                "qs_sep_color_state_changed",
                baseClass.findMethodOrNull("onQsColorStateChanged", tileStateClass)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val view = chain.thisObject as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    applySplitTileVisuals(view, setDrawableMethod, setTransAlphaMethod, animate = false)
                }
                res
            }

            registry.register(
                "qs_sep_handle_state",
                baseClass.findMethodOrNull("access\$handleStateChanged", baseClass, tileStateClass)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val view = chain.getArg(0) as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    val stateInt = chain.getArg(1)?.getFieldValue<Int>("state")
                    applySplitTileVisuals(
                        view,
                        setDrawableMethod,
                        setTransAlphaMethod,
                        animate = cfg.enableSpringMorph,
                        overrideState = stateInt
                    )
                }
                res
            }
        }

        val subclasses = listOf(
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableTileViewOneXOne",
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableTileViewTwoXOne",
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableTileViewTwoXTwo",
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableThreeStageView"
        )
        for (subName in subclasses) {
            val subClass = cl.findClassOrNull(subName) ?: continue
            val short = subName.substringAfterLast('.')
            val onDrawableUpdate = subClass.findMethodOrNull(
                "onDrawableUpdate",
                List::class.java,
                Boolean::class.javaPrimitiveType!!
            )
            registry.register("qs_sep_drawable_$short", onDrawableUpdate) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val view = chain.thisObject as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    applySplitTileVisuals(view, setDrawableMethod, setTransAlphaMethod, animate = false)
                }
                res
            }
        }
    }

    private fun applySplitTileVisuals(
        tileView: View,
        setDrawableMethod: Method?,
        setTransAlphaMethod: Method?,
        animate: Boolean,
        overrideState: Int? = null
    ) {
        val ctx = tileView.context
        val scheme = M3ColorScheme.from(ctx)
        val cfg = ModuleConfig.current
        val clsName = tileView.javaClass.name

        val stateObj = tileView.getFieldValue<Any>("tileState")
        val stateInt = overrideState ?: stateObj?.getFieldValue<Int>("state") ?: 1

        val bgView = runCatching {
            tileView.javaClass.findMethodOrNull("getBg")?.invoke(tileView) as? View
        }.getOrNull() ?: return
        val bgWrapper = runCatching {
            tileView.javaClass.findMethodOrNull("getBgDrawable")?.invoke(tileView) as? Drawable
        }.getOrNull()
        val themeWrapper = runCatching {
            tileView.javaClass.findMethodOrNull("getThemeDrawable")?.invoke(tileView) as? Drawable
        }.getOrNull()
        val transitionDrawable = runCatching {
            tileView.javaClass.findMethodOrNull("getTransitionDrawable")?.invoke(tileView)
        }.getOrNull()

        tileViewOwners[bgView] = tileView
        val morph = ensureMorphForBgDual(
            bgView = bgView,
            bgWrapper = bgWrapper,
            themeWrapper = themeWrapper,
            transitionDrawable = transitionDrawable,
            setDrawableMethod = setDrawableMethod,
            setTransAlphaMethod = setTransAlphaMethod,
            scheme = scheme
        )

        val isOneXOne = clsName.endsWith("OneXOne")
        val isThreeStage = clsName.endsWith("ThreeStageView")
        val isTwoXTwo = clsName.endsWith("TwoXTwo")

        val pressed = tilePressedStates[tileView] == true
        val (bgColor, fgPrimary, fgSecondary) = when {
            isThreeStage -> Triple(
                M3ExpressiveTokens.applySurfaceAlpha(scheme.surfaceContainerHigh, cfg.useTranslucentBlur),
                scheme.onSurface,
                scheme.onSurfaceVariant
            )
            stateInt == 2 -> Triple(
                M3ExpressiveTokens.applySurfaceAlpha(scheme.primary, cfg.useTranslucentBlur),
                scheme.onPrimary,
                M3ExpressiveTokens.withAlpha(scheme.onPrimary, 0.85f)
            )
            stateInt == 0 || stateInt == 101 -> Triple(
                M3ExpressiveTokens.withAlpha(scheme.surfaceContainer, 0.38f),
                M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f),
                M3ExpressiveTokens.withAlpha(scheme.onSurfaceVariant, 0.38f)
            )
            else -> Triple(
                M3ExpressiveTokens.applySurfaceAlpha(scheme.surfaceContainerHigh, cfg.useTranslucentBlur),
                scheme.onSurface,
                scheme.onSurfaceVariant
            )
        }

        val isActive = stateInt == 2 && !isThreeStage
        val (targetDp, useFull) = when {
            pressed -> M3ExpressiveTokens.CORNER_MEDIUM to false
            isThreeStage -> M3ExpressiveTokens.CORNER_LARGE_INCREASED to false
            isOneXOne -> (if (isActive) M3ExpressiveTokens.CORNER_LARGE else M3ExpressiveTokens.CORNER_LARGE_INCREASED) to !isActive
            isTwoXTwo -> (if (isActive) M3ExpressiveTokens.CORNER_LARGE_INCREASED else M3ExpressiveTokens.CORNER_EXTRA_LARGE) to false
            else -> (if (isActive) M3ExpressiveTokens.CORNER_LARGE_INCREASED else M3ExpressiveTokens.CORNER_EXTRA_LARGE) to !isActive
        }

        morph.setStateLayerColor(
            M3ExpressiveTokens.withAlpha(if (isActive) scheme.onPrimary else scheme.onSurface, 0.10f)
        )
        morph.setTargetColor(bgColor, animate = animate)
        morph.setTargetCornerRadius(
            topPx = M3ExpressiveTokens.dpToPx(ctx, targetDp),
            topFull = useFull,
            animate = animate,
            spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
        )

        if (!isOneXOne) {
            val labelTitle = tileView.getFieldValue<TextSwitcher>("labelTitle")
            val labelDesc = tileView.getFieldValue<TextSwitcher>("labelDesc")
            styleTextSwitcher(labelTitle, fgPrimary, bold = cfg.enableEmphasizedType && isActive)
            styleTextSwitcher(labelDesc, fgSecondary, bold = false)
        }
    }

    private fun hookSplitTileLabelsAndIcons(registry: HookRegistry, cl: ClassLoader) {
        val tileStateClass = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State")

        // 2x1 & 2x2 inner label color manager
        val hlLabelMgrClass = cl.findClassOrNull(
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSHighlightTileViewLabelColorManager"
        )
        if (hlLabelMgrClass != null && tileStateClass != null) {
            val getColorMethod = hlLabelMgrClass.findMethodOrNull(
                "getColorByTileState",
                Context::class.java,
                tileStateClass
            )
            val pairCtor = getColorMethod?.returnType?.findConstructorOrNull(
                Any::class.java,
                Any::class.java
            )
            registry.register("qs_sep_hl_label_colors", getColorMethod) { chain ->
                val cfg = ModuleConfig.current
                val ctx = chain.getArg(0) as? Context
                if (!cfg.enabled || !cfg.enableControlCenter || ctx == null || pairCtor == null) {
                    return@register chain.proceed()
                }
                val scheme = M3ColorScheme.from(ctx)
                val stateInt = chain.getArg(1)?.getFieldValue<Int>("state") ?: 1
                val (primaryFg, secondaryFg) = when (stateInt) {
                    2 -> scheme.onPrimary to M3ExpressiveTokens.withAlpha(scheme.onPrimary, 0.85f)
                    0, 101 -> {
                        val dis = M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
                        dis to dis
                    }
                    else -> scheme.onSurface to scheme.onSurfaceVariant
                }
                runCatching {
                    pairCtor.newInstance(
                        ColorStateList.valueOf(primaryFg),
                        ColorStateList.valueOf(secondaryFg)
                    )
                }.getOrNull() ?: chain.proceed()
            }
        }

        // Split QS icon view (icon tint + optional circular badge behind icon on 2x1 / 2x2)
        val qsIconViewClass = cl.findClassOrNull(
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSIconView"
        )
        if (qsIconViewClass != null) {
            val getBgDrawableMethod = qsIconViewClass.findMethodOrNull("getBgDrawable")
            val getThemeDrawableMethod = qsIconViewClass.findMethodOrNull("getThemeDrawable")
            val setDrawableMethod = cl.findClassOrNull(
                "com.oplus.systemui.qs.base.res.drawable.TileDrawableWrapper"
            )?.findMethodOrNull("setDrawable", Drawable::class.java)

            registry.register(
                "qs_sep_icon_drawable",
                qsIconViewClass.findMethodOrNull("onIconDrawableUpdate", Boolean::class.javaPrimitiveType!!)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val iconView = chain.thisObject as? View
                if (iconView != null && cfg.enabled && cfg.enableControlCenter) {
                    applyM3IconBg(iconView, getBgDrawableMethod, getThemeDrawableMethod, setDrawableMethod, cl)
                }
                res
            }

            registry.register(
                "qs_sep_icon_attached",
                qsIconViewClass.findMethodOrNull("onAttachedToWindow")
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val iconView = chain.thisObject as? View
                if (iconView != null && cfg.enabled && cfg.enableControlCenter) {
                    applyM3IconBg(iconView, getBgDrawableMethod, getThemeDrawableMethod, setDrawableMethod, cl)
                }
                res
            }

            registry.register(
                "qs_sep_icon_tint",
                qsIconViewClass.findMethodOrNull("onIconTintUpdate")
            ) { chain ->
                val cfg = ModuleConfig.current
                val iconView = chain.thisObject as? View
                if (iconView == null || !cfg.enabled || !cfg.enableControlCenter) {
                    return@register chain.proceed()
                }
                val proxy = iconView.getFieldValue<Any>("iconViewProxy")
                    ?: return@register chain.proceed()
                val setTintMethod = proxy.javaClass.findMethodOrNull("setTintList", ColorStateList::class.java)
                    ?: return@register chain.proceed()
                val csl = buildTileIconColorStateList(iconView.context, cl)
                runCatching { setTintMethod.invoke(proxy, csl) }
                null
            }
        }

        // Outer 1x1 tile label under icon
        val qsLabelClass = cl.findClassOrNull(
            "com.oplus.systemui.plugins.qs.customize.view.tile.QsLabelView"
        )
        if (qsLabelClass != null) {
            val updateColorMethod = qsLabelClass.findMethodOrNull(
                "updateColor",
                Int::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!
            )
            registry.register("qs_sep_outer_label_color", updateColorMethod) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val labelView = chain.thisObject as? View
                if (labelView != null && cfg.enabled && cfg.enableControlCenter) {
                    val qsColorState = chain.getArg(0) as? Int ?: 1
                    val unavailable = chain.getArg(1) as? Boolean ?: false
                    val tv = labelView.getFieldValue<TextView>("textView") ?: return@register res
                    val ind = labelView.getFieldValue<ImageView>("indicatorView")
                    val scheme = M3ColorScheme.from(labelView.context)

                    val useLightOnDarkScrim = isTextNeedLightWhenLight(labelView.context, qsColorState, cl)
                    val color = when {
                        useLightOnDarkScrim && unavailable -> Color.parseColor("#61FFFFFF")
                        useLightOnDarkScrim -> Color.parseColor("#F2FFFFFF")
                        unavailable -> M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
                        else -> scheme.onSurface
                    }
                    tv.setTextColor(color)
                    if (cfg.enableEmphasizedType) {
                        tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = false)
                    }
                    ind?.imageTintList = ColorStateList.valueOf(color)
                }
                res
            }
        }
    }

    private fun applyM3IconBg(
        iconView: View,
        getBgDrawableMethod: Method?,
        getThemeDrawableMethod: Method?,
        setDrawableMethod: Method?,
        cl: ClassLoader
    ) {
        val showIconBg = iconView.getFieldValue<Boolean>("showIconBg") ?: false
        if (!showIconBg || setDrawableMethod == null) return

        val scheme = M3ColorScheme.from(iconView.context)
        val activeFlag = resolveTileViewFlagArray(cl, "Active")
        val stateDrawable = StateListDrawable().apply {
            if (activeFlag != null) {
                addState(
                    activeFlag,
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(M3ExpressiveTokens.withAlpha(scheme.onPrimary, 0.18f))
                    }
                )
            }
            addState(
                StateSet.WILD_CARD,
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(scheme.surfaceContainerHighest)
                }
            )
        }

        runCatching {
            getBgDrawableMethod?.invoke(iconView)?.let { setDrawableMethod.invoke(it, stateDrawable) }
            getThemeDrawableMethod?.invoke(iconView)?.let { setDrawableMethod.invoke(it, stateDrawable) }
        }
    }

    // -------------------------------------------------------------------------
    // Top Quick Entrance, Settings, Multi-User & Edit-Mode Buttons
    // -------------------------------------------------------------------------

    private fun hookQuickEntranceAndEditButtons(registry: HookRegistry, cl: ClassLoader) {
        val setDrawableMethod = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.res.drawable.TileDrawableWrapper"
        )?.findMethodOrNull("setDrawable", Drawable::class.java)

        val proxyNames = listOf(
            "com.oplus.systemui.qs.base.background.BaseBackgroundProxy",
            "com.oplus.systemui.plugins.qs.quickentrance.QuickEntranceItemViewBackgroundProxy"
        )
        for (proxyName in proxyNames) {
            val proxyClass = cl.findClassOrNull(proxyName) ?: continue
            val short = proxyName.substringAfterLast('.')
            val refreshMethod = proxyClass.findMethodOrNull("refreshViewBackground")
            registry.register("qs_btn_proxy_$short", refreshMethod) { chain ->
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableControlCenter) {
                    return@register chain.proceed()
                }
                val proxy = chain.thisObject ?: return@register chain.proceed()
                val bgView = proxy.getFieldValue<View>("bgView") ?: return@register chain.proceed()
                val bgWrapper = proxy.getFieldValue<Drawable>("bgDrawable")
                val scheme = M3ColorScheme.from(bgView.context)

                val morph = ensureMorphForBg(bgView, bgWrapper, setDrawableMethod, scheme)
                bgView.background = bgWrapper ?: morph
                bgView.clipToOutline = false
                morph.setStateLayerColor(M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.10f))
                morph.setTargetColor(
                    M3ExpressiveTokens.applySurfaceAlpha(scheme.surfaceContainerHigh, cfg.useTranslucentBlur),
                    animate = false
                )
                morph.setTargetCornerRadius(
                    topPx = M3ExpressiveTokens.dpToPx(bgView.context, M3ExpressiveTokens.CORNER_LARGE_INCREASED),
                    topFull = true,
                    animate = false
                )

                when (bgView) {
                    is ImageView -> bgView.imageTintList = ColorStateList.valueOf(scheme.onSurface)
                    is TextView -> {
                        bgView.setTextColor(scheme.onSurface)
                        if (cfg.enableEmphasizedType) {
                            bgView.typeface = M3ExpressiveTokens.emphasizedTypeface(bgView.typeface, bold = true)
                        }
                    }
                    is ViewGroup -> {
                        for (i in 0 until bgView.childCount) {
                            when (val child = bgView.getChildAt(i)) {
                                is TextView -> {
                                    child.setTextColor(scheme.onSurface)
                                    if (cfg.enableEmphasizedType) {
                                        child.typeface = M3ExpressiveTokens.emphasizedTypeface(child.typeface, bold = true)
                                    }
                                }
                                is ImageView -> child.imageTintList = ColorStateList.valueOf(scheme.onSurface)
                            }
                        }
                    }
                }
                null
            }
        }
    }

    // -------------------------------------------------------------------------
    // Detail & Scenario Tiles
    // -------------------------------------------------------------------------

    private fun hookDetailAndScenarioTiles(registry: HookRegistry, cl: ClassLoader) {
        val detailBaseClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.slider.detail.widget.QsDetailTileBaseView"
        ) ?: return
        val tileStateClass = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State")
        val setDrawableMethod = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.res.drawable.TileDrawableWrapper"
        )?.findMethodOrNull("setDrawable", Drawable::class.java)

        if (tileStateClass != null) {
            registry.register(
                "qs_detail_handle_state",
                detailBaseClass.findMethodOrNull("access\$handleStateChanged", detailBaseClass, tileStateClass)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val view = chain.getArg(0) as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    val stateInt = chain.getArg(1)?.getFieldValue<Int>("state")
                    styleDetailTile(view, setDrawableMethod, animate = cfg.enableSpringMorph, overrideState = stateInt, cl = cl)
                }
                res
            }
        }

        val detailClasses = listOf(
            "com.oplus.systemui.qs.slider.detail.widget.SepQsDetailTileView",
            "com.oplus.systemui.qs.slider.detail.widget.StdQsDetailTileView",
            "com.oplus.systemui.qs.scenario.ui.template.ScenarioTileViewBase"
        )
        for (clsName in detailClasses) {
            val cls = cl.findClassOrNull(clsName) ?: continue
            val short = clsName.substringAfterLast('.')
            registry.register("qs_detail_drawable_$short", cls.findMethodOrNull("onDrawableUpdate")) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val view = chain.thisObject as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    styleDetailTile(view, setDrawableMethod, animate = false, overrideState = null, cl = cl)
                }
                res
            }
            registry.register("qs_detail_tint_$short", cls.findMethodOrNull("updateIconTint")) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.thisObject as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    val proxy = view.getFieldValue<Any>("iconViewProxy")
                    val setTint = proxy?.javaClass?.findMethodOrNull("setTintList", ColorStateList::class.java)
                    if (proxy != null && setTint != null) {
                        runCatching { setTint.invoke(proxy, buildTileIconColorStateList(view.context, cl)) }
                        return@register null
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun styleDetailTile(
        tileView: View,
        setDrawableMethod: Method?,
        animate: Boolean,
        overrideState: Int?,
        cl: ClassLoader
    ) {
        val ctx = tileView.context
        val scheme = M3ColorScheme.from(ctx)
        val cfg = ModuleConfig.current
        val ivBg = tileView.getFieldValue<View>("ivBg") ?: return
        val bgWrapper = tileView.getFieldValue<Drawable>("bgDrawable")
        val stateInt = overrideState
            ?: tileView.getFieldValue<Any>("state")?.getFieldValue<Int>("state")
            ?: tileView.getFieldValue<Int>("tileIconState")
            ?: 1

        tileViewOwners[ivBg] = tileView
        val morph = ensureMorphForBg(ivBg, bgWrapper, setDrawableMethod, scheme)
        val (bgColor, _, isSquare) = resolveTileStateColors(scheme, cfg, stateInt, inactiveUsesVariant = true)

        morph.setStateLayerColor(
            M3ExpressiveTokens.withAlpha(if (stateInt == 2) scheme.onPrimary else scheme.onSurface, 0.10f)
        )
        morph.setTargetColor(bgColor, animate = animate)
        morph.setTargetCornerRadius(
            topPx = M3ExpressiveTokens.dpToPx(
                ctx,
                if (tilePressedStates[tileView] == true) M3ExpressiveTokens.CORNER_MEDIUM
                else if (isSquare) M3ExpressiveTokens.CORNER_LARGE
                else M3ExpressiveTokens.CORNER_LARGE_INCREASED
            ),
            topFull = tilePressedStates[tileView] != true && !isSquare,
            animate = animate,
            spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
        )

        val proxy = tileView.getFieldValue<Any>("iconViewProxy")
        val setTint = proxy?.javaClass?.findMethodOrNull("setTintList", ColorStateList::class.java)
        if (proxy != null && setTint != null) {
            runCatching { setTint.invoke(proxy, buildTileIconColorStateList(ctx, cl)) }
        }
    }

    // -------------------------------------------------------------------------
    // Universal Press Shape Morphing via PressFeedbackHelper
    // -------------------------------------------------------------------------

    private fun hookUniversalPressMorph(registry: HookRegistry, cl: ClassLoader) {
        val feedbackClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.tile.PressFeedbackHelper\$QsTilePressFeedback"
        ) ?: return
        val onTouch = feedbackClass.findMethodOrNull("onTouch", View::class.java, MotionEvent::class.java)
        registry.register("qs_universal_press_morph", onTouch) { chain ->
            val cfg = ModuleConfig.current
            val touchedView = chain.getArg(0) as? View
            val event = chain.getArg(1) as? MotionEvent
            if (touchedView != null && event != null && cfg.enabled && cfg.enableControlCenter) {
                dispatchUniversalMorphForView(touchedView, event, cfg.enableSpringMorph)
            }
            chain.proceed()
        }
    }

    private fun dispatchUniversalMorphForView(touchedView: View, event: MotionEvent, animate: Boolean) {
        val action = event.actionMasked
        if (action != MotionEvent.ACTION_DOWN &&
            action != MotionEvent.ACTION_UP &&
            action != MotionEvent.ACTION_CANCEL
        ) {
            return
        }

        // Case 1: direct background-registered button (e.g. QuickEntrance / Edit buttons)
        val directMorph = tileMorphDrawables[touchedView]
        if (directMorph != null && tileViewOwners[touchedView] == null) {
            val isDown = action == MotionEvent.ACTION_DOWN
            directMorph.setPressedLayer(isDown)
            directMorph.setTargetCornerRadius(
                topPx = M3ExpressiveTokens.dpToPx(
                    touchedView.context,
                    if (isDown) M3ExpressiveTokens.CORNER_SMALL else M3ExpressiveTokens.CORNER_LARGE_INCREASED
                ),
                topFull = !isDown,
                animate = animate,
                spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
            )
            return
        }

        // Case 2: Split QS Resizeable tile or Detail tile
        var current: View? = touchedView
        while (current != null) {
            val name = current.javaClass.name
            if (name.contains("OplusQSResizeable")) {
                val bgView = runCatching {
                    current.javaClass.findMethodOrNull("getBg")?.invoke(current) as? View
                }.getOrNull() ?: return
                val morph = tileMorphDrawables[bgView] ?: return
                val stateInt = current.getFieldValue<Any>("tileState")?.getFieldValue<Int>("state") ?: 1
                val isThreeStage = name.endsWith("ThreeStageView")
                val isTwoXTwo = name.endsWith("TwoXTwo")
                val isOneXOne = name.endsWith("OneXOne")
                val isActive = stateInt == 2 && !isThreeStage
                val isDown = action == MotionEvent.ACTION_DOWN
                tilePressedStates[current] = isDown
                morph.setPressedLayer(isDown)
                val (restDp, restFull) = when {
                    isThreeStage -> M3ExpressiveTokens.CORNER_LARGE_INCREASED to false
                    isOneXOne -> (if (isActive) M3ExpressiveTokens.CORNER_LARGE else M3ExpressiveTokens.CORNER_LARGE_INCREASED) to !isActive
                    isTwoXTwo -> (if (isActive) M3ExpressiveTokens.CORNER_LARGE_INCREASED else M3ExpressiveTokens.CORNER_EXTRA_LARGE) to false
                    else -> (if (isActive) M3ExpressiveTokens.CORNER_LARGE_INCREASED else M3ExpressiveTokens.CORNER_EXTRA_LARGE) to !isActive
                }
                morph.setTargetCornerRadius(
                    topPx = M3ExpressiveTokens.dpToPx(
                        current.context,
                        if (isDown) M3ExpressiveTokens.CORNER_MEDIUM else restDp
                    ),
                    topFull = !isDown && restFull,
                    animate = animate,
                    spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                )
                return
            }
            if (name.contains("QsDetailTile") || name.contains("ScenarioTile")) {
                val ivBg = current.getFieldValue<View>("ivBg") ?: return
                val morph = tileMorphDrawables[ivBg] ?: return
                val stateInt = current.getFieldValue<Any>("state")?.getFieldValue<Int>("state") ?: 1
                val isActive = stateInt == 2
                val isDown = action == MotionEvent.ACTION_DOWN
                tilePressedStates[current] = isDown
                morph.setPressedLayer(isDown)
                morph.setTargetCornerRadius(
                    topPx = M3ExpressiveTokens.dpToPx(
                        current.context,
                        if (isDown) M3ExpressiveTokens.CORNER_MEDIUM
                        else if (isActive) M3ExpressiveTokens.CORNER_LARGE
                        else M3ExpressiveTokens.CORNER_LARGE_INCREASED
                    ),
                    topFull = !isDown && !isActive,
                    animate = animate,
                    spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                )
                return
            }
            current = current.parent as? View
        }
    }

    // -------------------------------------------------------------------------
    // Resource Pools & Spotlight Suppression
    // -------------------------------------------------------------------------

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
                val buildIconColorState = { activeColor: Int, inactiveColor: Int, unavailableColor: Int ->
                    runCatching {
                        colorStateCtor.newInstance(activeColor, inactiveColor, unavailableColor, false)
                    }.getOrNull()
                }

                if (shortName == "SepQSResPool") {
                    val updateIconStateDual = poolClass.findMethodOrNull(
                        "updateTileIconColorState",
                        colorStateClass,
                        colorStateClass
                    )
                    registry.register("qs_pool_icon_color_SepQSResPool", updateIconStateDual) { chain ->
                        val cfg = ModuleConfig.current
                        if (!cfg.enabled || !cfg.enableControlCenter) {
                            return@register chain.proceed()
                        }
                        val appCtx = getAppContextSafe() ?: return@register chain.proceed()
                        val scheme = M3ColorScheme.from(appCtx)
                        val unavailable = M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
                        val stdState = buildIconColorState(scheme.onPrimary, scheme.onSurfaceVariant, unavailable)
                            ?: return@register chain.proceed()
                        val threeStageState = buildIconColorState(scheme.onSurface, scheme.onSurfaceVariant, unavailable)
                            ?: return@register chain.proceed()
                        val args = chain.args.toTypedArray()
                        args[0] = stdState
                        args[1] = threeStageState
                        chain.proceed(args)
                    }

                    val updateThemeIconState = poolClass.findMethodOrNull(
                        "updateTileIconThemeColorState",
                        colorStateClass
                    )
                    registry.register("qs_pool_theme_icon_color_SepQSResPool", updateThemeIconState) { chain ->
                        val cfg = ModuleConfig.current
                        if (!cfg.enabled || !cfg.enableControlCenter) {
                            return@register chain.proceed()
                        }
                        val appCtx = getAppContextSafe() ?: return@register chain.proceed()
                        val scheme = M3ColorScheme.from(appCtx)
                        val newState = buildIconColorState(
                            scheme.onPrimary,
                            scheme.onSurfaceVariant,
                            M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
                        ) ?: return@register chain.proceed()
                        val args = chain.args.toTypedArray()
                        args[0] = newState
                        chain.proceed(args)
                    }
                } else {
                    val updateIconState = poolClass.findMethodOrNull("updateTileIconColorState", colorStateClass)
                    registry.register("qs_pool_icon_color_$shortName", updateIconState) { chain ->
                        val cfg = ModuleConfig.current
                        if (!cfg.enabled || !cfg.enableControlCenter) {
                            return@register chain.proceed()
                        }
                        val appCtx = getAppContextSafe() ?: return@register chain.proceed()
                        val scheme = M3ColorScheme.from(appCtx)
                        val newState = buildIconColorState(
                            scheme.onPrimary,
                            scheme.onSurfaceVariant,
                            M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
                        ) ?: return@register chain.proceed()
                        val args = chain.args.toTypedArray()
                        args[0] = newState
                        chain.proceed(args)
                    }
                }

                val updateDetailIconState = poolClass.findMethodOrNull(
                    "updateDetailTileIconColorState",
                    colorStateClass
                )
                registry.register("qs_pool_detail_icon_color_$shortName", updateDetailIconState) { chain ->
                    val cfg = ModuleConfig.current
                    if (!cfg.enabled || !cfg.enableControlCenter) {
                        return@register chain.proceed()
                    }
                    val appCtx = getAppContextSafe() ?: return@register chain.proceed()
                    val scheme = M3ColorScheme.from(appCtx)
                    val newState = buildIconColorState(
                        scheme.onPrimary,
                        scheme.onSurfaceVariant,
                        M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
                    ) ?: return@register chain.proceed()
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

    // -------------------------------------------------------------------------
    // Brightness & Volume Sliders
    // -------------------------------------------------------------------------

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

        // Brightness & Volume Slider icon views
        val volIconClass = cl.findClassOrNull("com.oplus.systemui.qs.base.seek.OplusQsVolumeIconView")
        if (volIconClass != null) {
            registry.register("qs_vol_icon_mute_color", volIconClass.findMethodOrNull("getMuteIconColor")) { chain ->
                val cfg = ModuleConfig.current
                val v = chain.thisObject as? View
                if (v != null && cfg.enabled && cfg.enableControlCenter) {
                    M3ColorScheme.from(v.context).onSecondaryContainer
                } else {
                    chain.proceed()
                }
            }
            registry.register("qs_vol_icon_unmute_color", volIconClass.findMethodOrNull("getUnMuteIconColor")) { chain ->
                val cfg = ModuleConfig.current
                val v = chain.thisObject as? View
                if (v != null && cfg.enabled && cfg.enableControlCenter) {
                    M3ColorScheme.from(v.context).onPrimary
                } else {
                    chain.proceed()
                }
            }
            registry.register(
                "qs_vol_icon_update_color",
                volIconClass.findMethodOrNull(
                    "updateIconColor",
                    Boolean::class.javaPrimitiveType!!,
                    Boolean::class.javaPrimitiveType!!
                )
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val v = chain.thisObject as? View
                if (v != null && cfg.enabled && cfg.enableControlCenter) {
                    val scheme = M3ColorScheme.from(v.context)
                    val aboveThreshold = chain.getArg(1) as? Boolean ?: false
                    val color = if (aboveThreshold) scheme.onPrimary else scheme.onSecondaryContainer
                    v.alpha = 1f
                    (v as? ImageView)?.setColorFilter(color, PorterDuff.Mode.SRC_IN)
                }
                res
            }
        }

        val brightnessIconClass = cl.findClassOrNull("com.oplus.systemui.qs.base.seek.ClipBrightnessView")
        if (brightnessIconClass != null) {
            registry.register(
                "qs_brightness_icon_update_color",
                brightnessIconClass.findMethodOrNull("updateIconColor")
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val v = chain.thisObject as? View
                if (v != null && cfg.enabled && cfg.enableControlCenter) {
                    val scheme = M3ColorScheme.from(v.context)
                    val aboveFieldObj = v.getFieldValue<Any>("aboveThreshold")
                    val aboveThreshold = runCatching {
                        aboveFieldObj?.javaClass?.findMethodOrNull("get")?.invoke(aboveFieldObj) as? Boolean
                    }.getOrNull() ?: false
                    val color = if (aboveThreshold) scheme.onPrimary else scheme.onSecondaryContainer
                    runCatching {
                        v.javaClass.findMethodOrNull(
                            "setIconColorFilter",
                            Int::class.javaPrimitiveType!!,
                            PorterDuff.Mode::class.java
                        )?.invoke(v, color, PorterDuff.Mode.SRC_IN)
                    }
                    v.invalidate()
                }
                res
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
                tintSliderToggleView(toggleView, iconColor)
                return
            }
            parent = parent.parent
        }
    }

    private fun tintSliderToggleView(view: View, color: Int) {
        if (view.javaClass.name.endsWith("ClipBrightnessView")) {
            runCatching {
                view.javaClass.findMethodOrNull(
                    "setIconColorFilter",
                    Int::class.javaPrimitiveType!!,
                    PorterDuff.Mode::class.java
                )?.invoke(view, color, PorterDuff.Mode.SRC_IN)
            }
            view.invalidate()
            return
        }
        when (view) {
            is ImageView -> {
                view.alpha = 1f
                view.imageTintList = ColorStateList.valueOf(color)
                view.setColorFilter(color, PorterDuff.Mode.SRC_IN)
            }
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    tintSliderToggleView(view.getChildAt(i), color)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Media Panel
    // -------------------------------------------------------------------------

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

        val noArgHooks = mapOf(
            "qs_media_color" to baseMediaClass.findMethodOrNull("updateColor"),
            "qs_media_btn_color" to baseMediaClass.findMethodOrNull("setBtnColor"),
            "qs_media_attached" to baseMediaClass.findMethodOrNull("onAttachedToWindow")
        )
        for ((id, method) in noArgHooks) {
            registry.register(id, method) { chain ->
                val result = chain.proceed()
                val cfg = ModuleConfig.current
                val panel = chain.thisObject as? View
                if (panel != null && cfg.enabled && cfg.enableControlCenter) {
                    styleMediaPanel(panel, setDrawableMethod, cfg)
                }
                result
            }
        }

        registry.registerAll("qs_media_cover", baseMediaClass.findAllMethodsNamed("bindCoverImg")) { chain ->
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
        setDrawableMethod: Method?,
        cfg: ModuleConfig
    ) {
        val ctx = panel.context
        val scheme = M3ColorScheme.from(ctx)
        val bgView = panel.getFieldValue<View>("bg")
        val bgWrapper = panel.getFieldValue<Drawable>("bgDrawable")
        val themeWrapper = panel.getFieldValue<Drawable>("themeBgDrawable")
        val transitionDrawable = panel.getFieldValue<Any>("transitionDrawable")
        val setTransAlphaMethod = transitionDrawable?.javaClass
            ?.findMethodOrNull("setTransitionAlpha", Int::class.javaPrimitiveType!!)

        if (bgView != null) {
            val morph = ensureMorphForBgDual(
                bgView = bgView,
                bgWrapper = bgWrapper,
                themeWrapper = themeWrapper,
                transitionDrawable = transitionDrawable,
                setDrawableMethod = setDrawableMethod,
                setTransAlphaMethod = setTransAlphaMethod,
                scheme = scheme
            )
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
        setColorTargetValue(panel.getFieldValue("titleColorProperty"), scheme.onSurface)
        setColorTargetValue(panel.getFieldValue("textColorProperty"), scheme.onSurfaceVariant)
        setColorTargetValue(panel.getFieldValue("defaultTipColorProperty"), scheme.onSurfaceVariant)

        panel.getFieldValue<ImageView>("coverImg")?.let { img ->
            val defaultCover = panel.getFieldValue<Boolean>("defaultCover") ?: false
            if (defaultCover) {
                val radiusPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE)
                img.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusPx
                    setColor(scheme.surfaceContainerHighest)
                }
                img.setColorFilter(scheme.onSurfaceVariant, PorterDuff.Mode.SRC_IN)
            } else {
                img.clearColorFilter()
                img.background = null
            }
        }

        panel.getFieldValue<View>("playOrPauseBtn")?.let { btn ->
            val isPauseAction = panel.getFieldValue<Boolean>("isCurPauseAction") ?: false
            val btnMorph = tileMorphDrawables[btn] ?: ExpressiveMorphDrawable(
                initialColor = scheme.primary,
                initialRadiusPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE)
            ).also {
                tileMorphDrawables[btn] = it
                btn.background = it
            }
            if (btn.background !== btnMorph) {
                btn.background = btnMorph
            }
            if (btn.paddingLeft == 0 && btn.paddingTop == 0) {
                val pad = M3ExpressiveTokens.dpToPxInt(ctx, 6f)
                btn.setPadding(pad, pad, pad, pad)
            }
            btnMorph.setTargetColor(scheme.primary, animate = cfg.enableSpringMorph)
            btnMorph.setTargetCornerRadius(
                topPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE),
                topFull = !isPauseAction,
                animate = cfg.enableSpringMorph,
                spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
            )
            setColorTargetValue(panel.getFieldValue("playOrPauseBtnColorProperty"), scheme.onPrimary)
            styleMediaLottieButton(btn, scheme.onPrimary)
        }

        panel.getFieldValue<View>("preBtn")?.let { btn ->
            val c = if (btn.isEnabled) scheme.onSurface else M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
            setColorTargetValue(panel.getFieldValue("preBtnColorProperty"), c)
            styleMediaLottieButton(btn, c)
        }
        panel.getFieldValue<View>("nextBtn")?.let { btn ->
            val c = if (btn.isEnabled) scheme.onSurface else M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f)
            setColorTargetValue(panel.getFieldValue("nextBtnColorProperty"), c)
            styleMediaLottieButton(btn, c)
        }
        panel.getFieldValue<ImageView>("mediaOutputBtn")?.let { btn ->
            setColorTargetValue(panel.getFieldValue("mediaOutputBtnColorProperty"), scheme.primary)
            btn.imageTintList = ColorStateList.valueOf(scheme.primary)
            btn.setColorFilter(scheme.primary, PorterDuff.Mode.SRC_IN)
        }
    }

    private fun setColorTargetValue(target: Any?, color: Int) {
        if (target == null) return
        runCatching {
            target.javaClass.findMethodOrNull("set", Int::class.javaPrimitiveType!!)?.invoke(target, color)
        }
    }

    private fun styleMediaLottieButton(btn: View, color: Int) {
        runCatching {
            btn.javaClass.findMethodOrNull("setLottieColorFilter", Int::class.javaPrimitiveType!!)?.invoke(btn, color)
        }
        val iv = runCatching {
            btn.javaClass.findMethodOrNull("getImageView")?.invoke(btn) as? ImageView
        }.getOrNull()
        if (iv != null) {
            iv.imageTintList = ColorStateList.valueOf(color)
            iv.setColorFilter(color, PorterDuff.Mode.SRC_IN)
        } else {
            tintViewTree(btn, color)
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun resolveTileStateColors(
        scheme: M3ColorScheme,
        cfg: ModuleConfig,
        stateInt: Int,
        inactiveUsesVariant: Boolean
    ): Triple<Int, Int, Boolean> = when (stateInt) {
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
            if (inactiveUsesVariant) scheme.onSurfaceVariant else scheme.onSurface,
            false
        )
    }

    private fun ensureMorphForBg(
        bgView: View,
        bgWrapper: Drawable?,
        setDrawableMethod: Method?,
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

    private fun ensureMorphForBgDual(
        bgView: View,
        bgWrapper: Drawable?,
        themeWrapper: Drawable?,
        transitionDrawable: Any?,
        setDrawableMethod: Method?,
        setTransAlphaMethod: Method?,
        scheme: M3ColorScheme
    ): ExpressiveMorphDrawable {
        val morph = ensureMorphForBg(bgView, bgWrapper, setDrawableMethod, scheme)
        if (themeWrapper != null && setDrawableMethod != null) {
            runCatching {
                val wrapped = themeWrapper.javaClass.findMethodOrNull("getDrawable")?.invoke(themeWrapper)
                if (wrapped !== morph) {
                    setDrawableMethod.invoke(themeWrapper, morph)
                }
            }
        }
        if (transitionDrawable != null && setTransAlphaMethod != null) {
            runCatching { setTransAlphaMethod.invoke(transitionDrawable, 255) }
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

    private fun buildTileIconColorStateList(ctx: Context, cl: ClassLoader): ColorStateList {
        val scheme = M3ColorScheme.from(ctx)
        val active = resolveTileViewFlagArray(cl, "Active") ?: intArrayOf(android.R.attr.state_active)
        val inoperable = resolveTileViewFlagArray(cl, "Inoperable") ?: intArrayOf(android.R.attr.state_enabled)
        val inactive = resolveTileViewFlagArray(cl, "Inactive") ?: intArrayOf(-android.R.attr.state_active)
        val unavailable = resolveTileViewFlagArray(cl, "Unavailable") ?: intArrayOf(-android.R.attr.state_enabled)

        return ColorStateList(
            arrayOf(active, inoperable, inactive, unavailable, StateSet.WILD_CARD),
            intArrayOf(
                scheme.onPrimary,
                M3ExpressiveTokens.withAlpha(scheme.onPrimary, 0.50f),
                scheme.onSurfaceVariant,
                M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f),
                scheme.onSurfaceVariant
            )
        )
    }

    private fun resolveTileViewFlagArray(cl: ClassLoader, entryName: String): IntArray? {
        return runCatching {
            val flagClass = cl.findClassOrNull("com.oplus.systemui.qs.base.res.model.TileViewFlag")
                ?: return null
            val entry = flagClass.findFieldOrNull(entryName)?.get(null) ?: return null
            flagClass.findMethodOrNull("getFlag")?.invoke(entry) as? IntArray
        }.getOrNull()
    }

    private fun isTextNeedLightWhenLight(ctx: Context, qsColorState: Int, cl: ClassLoader): Boolean {
        return runCatching {
            val utilClass = cl.findClassOrNull("com.oplus.systemui.qs.base.util.QsColorUtil")
                ?: return false
            val m = utilClass.findMethodOrNull(
                "isTextNeedUseLightColorWhenLight",
                Context::class.java,
                Int::class.javaPrimitiveType!!
            ) ?: return false
            (m.invoke(null, ctx, qsColorState) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    private fun styleTextSwitcher(switcher: TextSwitcher?, color: Int, bold: Boolean) {
        if (switcher == null) return
        for (i in 0 until switcher.childCount) {
            val tv = switcher.getChildAt(i) as? TextView ?: continue
            tv.setTextColor(color)
            tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = bold)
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
