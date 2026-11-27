package moe.okay.cosmd.hooks.systemui

import android.animation.ValueAnimator
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.ImageView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findConstructorOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.theme.M3ExpressiveTokens
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.min

/**
 * ColorOS 17 port of COUI Expressive `QsHighlightCornerHook` + `QsThreeStageCornerHook`:
 * Animates corners (`active -> 16dp / 20dp` rounded square, `inactive -> pill/circle`) strictly
 * via ColorOS's native `TileDrawableWrapper.setBlockPathProvider(RoundRectOutlineProvider)` and
 * inner `GradientDrawable.setCornerRadius`, NEVER replacing `TileDrawableWrapper` or fighting RRO colors.
 *
 * Strictly zero `androidx.*` imports.
 */
object QsHighlightCornerHook {

    private val currentRadii = WeakHashMap<View, Float>()
    private val activeAnimators = WeakHashMap<View, ValueAnimator>()
    private val MORPH_INTERPOLATOR = PathInterpolator(0.38f, 1.21f, 0.22f, 1f)

    private var roundRectCtor: Constructor<*>? = null
    private var setBlockPathMethod: Method? = null
    private var setPathProviderMethod: Method? = null
    private var getInnerDrawableMethod: Method? = null

    fun install(registry: HookRegistry, cl: ClassLoader) {
        initOutlineHelpers(cl)
        hookSplitResizeableTiles(registry, cl)
        hookClassicBaseTiles(registry, cl)
        hookIconView(registry, cl)
        hookThreeStageLayout(registry, cl)
        registry.logInfo("QsHighlightCornerHook installed")
    }

    private fun initOutlineHelpers(cl: ClassLoader) {
        val rrCls = cl.findClassOrNull("com.oplusos.systemui.common.outline.RoundRectOutlineProvider")
        roundRectCtor = rrCls?.findConstructorOrNull(
            Float::class.javaPrimitiveType!!,
            Float::class.javaObjectType
        )
        val coCls = cl.findClassOrNull("com.oplusos.systemui.common.outline.CornerOutlineProvider")
        val wrapperCls = cl.findClassOrNull("com.oplus.systemui.qs.base.res.drawable.TileDrawableWrapper")
        if (wrapperCls != null && coCls != null) {
            setBlockPathMethod = wrapperCls.findMethodOrNull("setBlockPathProvider", coCls)
            setPathProviderMethod = wrapperCls.findMethodOrNull("setPathProvider", coCls)
            getInnerDrawableMethod = wrapperCls.findMethodOrNull("getDrawable")
        }
    }

    private fun hookSplitResizeableTiles(registry: HookRegistry, cl: ClassLoader) {
        val baseClass = cl.findClassOrNull(
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableTileView"
        ) ?: return
        val tileStateClass = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State")

        if (tileStateClass != null) {
            registry.register(
                "qs_corner_sep_state",
                baseClass.findMethodOrNull("access\$handleStateChanged", baseClass, tileStateClass)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val tileView = chain.getArg(0) as? View
                if (tileView != null && cfg.enabled && cfg.enableControlCenter && cfg.enableQsCornerMorph) {
                    val stateInt = chain.getArg(1)?.getFieldValue<Int>("state")
                        ?: tileView.getFieldValue<Any>("tileState")?.getFieldValue<Int>("state")
                        ?: 1
                    applySplitTileCorner(tileView, stateInt, animate = cfg.enableSpringMorph)
                }
                res
            }
        }

        val subNames = listOf(
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableTileViewOneXOne",
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableTileViewTwoXOne",
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableTileViewTwoXTwo",
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSResizeableThreeStageView"
        )
        for (name in subNames) {
            val subCls = cl.findClassOrNull(name) ?: continue
            val short = name.substringAfterLast('.')
            registry.register(
                "qs_corner_sep_draw_$short",
                subCls.findMethodOrNull("onDrawableUpdate", List::class.java, Boolean::class.javaPrimitiveType!!)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val tileView = chain.thisObject as? View
                if (tileView != null && cfg.enabled && cfg.enableControlCenter && cfg.enableQsCornerMorph) {
                    val stateInt = tileView.getFieldValue<Any>("tileState")?.getFieldValue<Int>("state") ?: 1
                    applySplitTileCorner(tileView, stateInt, animate = false)
                }
                res
            }
        }
    }

    private fun applySplitTileCorner(tileView: View, stateInt: Int, animate: Boolean) {
        val bgView = runCatching {
            tileView.javaClass.findMethodOrNull("getBg")?.invoke(tileView) as? View
        }.getOrNull() ?: return

        val clsName = tileView.javaClass.name
        val isOneXOne = clsName.endsWith("OneXOne")
        val isThreeStage = clsName.endsWith("ThreeStageView")
        val isActive = stateInt == 2 && !isThreeStage

        val w = if (bgView.width > 0) bgView.width else bgView.measuredWidth
        val h = if (bgView.height > 0) bgView.height else bgView.measuredHeight
        val minDim = min(w, h)
        val fullPillPx = if (minDim > 0) {
            minDim / 2f
        } else {
            M3ExpressiveTokens.dpToPx(tileView.context, M3ExpressiveTokens.CORNER_EXTRA_LARGE)
        }

        val targetPx = when {
            isThreeStage -> M3ExpressiveTokens.dpToPx(tileView.context, M3ExpressiveTokens.CORNER_LARGE_INCREASED)
            isActive && isOneXOne -> M3ExpressiveTokens.dpToPx(tileView.context, M3ExpressiveTokens.CORNER_LARGE)
            isActive -> M3ExpressiveTokens.dpToPx(tileView.context, M3ExpressiveTokens.CORNER_LARGE_INCREASED)
            else -> fullPillPx
        }

        val wrappers = ArrayList<Any>(3)
        for (mName in arrayOf("getTransitionDrawable", "getBgDrawable", "getThemeDrawable")) {
            val wObj = runCatching { tileView.javaClass.findMethodOrNull(mName)?.invoke(tileView) }.getOrNull()
            if (wObj != null) wrappers.add(wObj)
        }
        if (wrappers.isEmpty()) return

        animateRadius(tileView, targetPx, animate) { r ->
            val provider = newOutlineProvider(r) ?: return@animateRadius
            for (wrapper in wrappers) {
                applyProviderToWrapper(wrapper, provider, r)
            }
            bgView.invalidate()
        }
    }

    private fun hookClassicBaseTiles(registry: HookRegistry, cl: ClassLoader) {
        val baseTileCls = cl.findClassOrNull("com.oplus.systemui.qs.base.tile.OplusQSTileBaseView") ?: return
        val tileStateCls = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State")

        if (tileStateCls != null) {
            registry.register(
                "qs_corner_classic_state",
                baseTileCls.findMethodOrNull("handleStateChanged", tileStateCls)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val tileView = chain.thisObject as? View
                if (tileView != null && cfg.enabled && cfg.enableControlCenter && cfg.enableQsCornerMorph) {
                    val stateInt = chain.getArg(0)?.getFieldValue<Int>("state")
                        ?: tileView.getFieldValue<Int>("mTileIconState")
                        ?: 1
                    applyClassicTileCorner(tileView, stateInt, animate = cfg.enableSpringMorph)
                }
                res
            }
        }

        registry.register(
            "qs_corner_classic_draw",
            baseTileCls.findMethodOrNull("onDrawableUpdate", List::class.java, Boolean::class.javaPrimitiveType!!)
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val tileView = chain.thisObject as? View
            if (tileView != null && cfg.enabled && cfg.enableControlCenter && cfg.enableQsCornerMorph) {
                val stateInt = tileView.getFieldValue<Int>("mTileIconState") ?: 1
                applyClassicTileCorner(tileView, stateInt, animate = false)
            }
            res
        }
    }

    private fun applyClassicTileCorner(tileView: View, stateInt: Int, animate: Boolean) {
        val bgView = tileView.getFieldValue<View>("mBg") ?: return
        val bgWrapper = tileView.getFieldValue<Any>("mBgDrawable") ?: return
        val w = if (bgView.width > 0) bgView.width else bgView.measuredWidth
        val h = if (bgView.height > 0) bgView.height else bgView.measuredHeight
        val minDim = min(w, h)
        val fullPillPx = if (minDim > 0) {
            minDim / 2f
        } else {
            M3ExpressiveTokens.dpToPx(tileView.context, M3ExpressiveTokens.CORNER_LARGE_INCREASED)
        }
        val targetPx = if (stateInt == 2) {
            M3ExpressiveTokens.dpToPx(tileView.context, M3ExpressiveTokens.CORNER_LARGE)
        } else {
            fullPillPx
        }
        animateRadius(tileView, targetPx, animate) { r ->
            val provider = newOutlineProvider(r) ?: return@animateRadius
            applyProviderToWrapper(bgWrapper, provider, r)
            bgView.invalidate()
        }
    }

    private fun hookIconView(registry: HookRegistry, cl: ClassLoader) {
        val cls = cl.findClassOrNull(
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSIconView"
        ) ?: return
        val targets = cls.findAllMethodsNamed("onIconDrawableUpdate") +
            cls.findAllMethodsNamed("updateIconBgDrawable")
        registry.registerAll("qs_corner_icon_update", targets) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val iconView = chain.thisObject as? View
            if (iconView != null && cfg.enabled && cfg.enableControlCenter && cfg.enableQsCornerMorph) {
                val showIconBg = iconView.getFieldValue<Boolean>("showIconBg") ?: false
                if (showIconBg) {
                    val radiusPx = M3ExpressiveTokens.dpToPx(iconView.context, M3ExpressiveTokens.CORNER_LARGE)
                    val provider = newOutlineProvider(radiusPx)
                    if (provider != null) {
                        for (mName in arrayOf("getBgDrawable", "getThemeDrawable", "getIconBgDrawable")) {
                            runCatching {
                                iconView.javaClass.findMethodOrNull(mName)?.invoke(iconView)
                            }.getOrNull()?.let { wrapper ->
                                applyProviderToWrapper(wrapper, provider, radiusPx)
                            }
                        }
                    }
                }
            }
            res
        }
    }

    private fun hookThreeStageLayout(registry: HookRegistry, cl: ClassLoader) {
        val cls = cl.findClassOrNull(
            "com.oplus.systemui.plugins.qs.customize.view.tile.OplusQSThreeStageLayout"
        ) ?: return

        registry.registerAll("qs_corner_3s_ctor", cls.declaredConstructors.toList()) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter && cfg.enableQsCornerMorph) {
                applyThreeStageIndicatorRadius(view)
            }
            res
        }

        val targets = cls.findAllMethodsNamed("onIconDrawableUpdate") +
            cls.findAllMethodsNamed("updateIconBgDrawable")
        registry.registerAll("qs_corner_3s_update", targets) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableControlCenter && cfg.enableQsCornerMorph) {
                applyThreeStageIndicatorRadius(view)
            }
            res
        }
    }

    private fun applyThreeStageIndicatorRadius(view: View) {
        val radiusPx = M3ExpressiveTokens.dpToPx(view.context, M3ExpressiveTokens.CORNER_LARGE)
        val provider = newOutlineProvider(radiusPx) ?: return

        listOf("indicatorBackground", "bgDrawable", "themeBgDrawable").forEach { fieldName ->
            view.getFieldValue<Any>(fieldName)?.let { wrapper ->
                applyProviderToWrapper(wrapper, provider, radiusPx)
            }
        }
        view.getFieldValue<ImageView>("indicatorView")?.background?.let { bg ->
            if (bg is GradientDrawable) {
                bg.shape = GradientDrawable.RECTANGLE
                bg.cornerRadius = radiusPx
                bg.invalidateSelf()
            }
        }
    }

    private fun applyProviderToWrapper(wrapper: Any, provider: Any, radiusPx: Float) {
        val ok = runCatching {
            setBlockPathMethod?.invoke(wrapper, provider)
            true
        }.getOrDefault(false)
        if (!ok) {
            runCatching { setPathProviderMethod?.invoke(wrapper, provider) }
        }
        val inner = runCatching { getInnerDrawableMethod?.invoke(wrapper) as? Drawable }.getOrNull()
        if (inner is GradientDrawable) {
            inner.shape = GradientDrawable.RECTANGLE
            inner.cornerRadius = radiusPx
            inner.invalidateSelf()
        }
        if (wrapper is Drawable) {
            wrapper.invalidateSelf()
        }
    }

    private fun newOutlineProvider(radiusPx: Float): Any? =
        runCatching { roundRectCtor?.newInstance(radiusPx, null) }.getOrNull()

    private fun animateRadius(
        view: View,
        targetPx: Float,
        animate: Boolean,
        onStep: (Float) -> Unit
    ) {
        activeAnimators[view]?.cancel()
        val prev = currentRadii[view]
        if (!animate || prev == null || abs(prev - targetPx) < 0.5f) {
            currentRadii[view] = targetPx
            onStep(targetPx)
            return
        }
        activeAnimators[view] = ValueAnimator.ofFloat(prev, targetPx).apply {
            duration = 220L
            interpolator = MORPH_INTERPOLATOR
            addUpdateListener { anim ->
                val v = anim.animatedValue as Float
                currentRadii[view] = v
                onStep(v)
            }
            start()
        }
    }
}
