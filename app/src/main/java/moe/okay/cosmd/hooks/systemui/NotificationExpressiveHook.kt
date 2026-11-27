package moe.okay.cosmd.hooks.systemui

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findFieldOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.hooks.setFieldValue
import moe.okay.cosmd.theme.M3ColorScheme
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max

/**
 * Full Material 3 Expressive notification & QS detail styling on ColorOS 17:
 * 1) Forces light/dark Monet card contrast & suppresses ColorOS notification blur proxy in opaque mode.
 * 2) Hides flat hairline dividers in `OplusQSDetail` / `QSDetailContainerBinder`.
 * 3) Renders segmented M3 Expressive notification card surfaces (24dp outer / 4dp inner corners)
 *    with swipe & group-expansion corner morphing plus crisp press ripples.
 * 4) Suppresses parent outline clipping & native dark click overlays on `ExpandableOutlineView`.
 * 5) Applies tight 2dp gaps between grouped & stacked notifications and clears group header blur.
 * 6) Invalidates neighbor corners dynamically during swipe & group expand/collapse/removal.
 * 7) Styles `NotificationExpandButton` pills and `action0` buttons in M3 Expressive style.
 *
 * Strictly zero `androidx.*` imports.
 */
object NotificationExpressiveHook {

    private enum class Segment(val hasPrevious: Boolean, val hasNext: Boolean) {
        ISOLATED(false, false),
        FIRST(false, true),
        MIDDLE(true, true),
        LAST(true, false);

        companion object {
            fun from(hasPrevious: Boolean, hasNext: Boolean): Segment = when {
                hasPrevious && hasNext -> MIDDLE
                hasPrevious -> LAST
                hasNext -> FIRST
                else -> ISOLATED
            }
        }
    }

    private class DrawState {
        val bounds = RectF()
        val radii = FloatArray(8)
        val path = Path()
        var left = Float.NaN
        var right = Float.NaN
        var bottom = Float.NaN
        var topRadius = Float.NaN
        var bottomRadius = Float.NaN

        fun updateIfNeeded(l: Float, r: Float, b: Float, topR: Float, botR: Float) {
            if (left == l && right == r && bottom == b && topRadius == topR && bottomRadius == botR) {
                return
            }
            bounds.set(l, 0f, r, b)
            radii[0] = topR; radii[1] = topR; radii[2] = topR; radii[3] = topR
            radii[4] = botR; radii[5] = botR; radii[6] = botR; radii[7] = botR
            path.rewind()
            path.addRoundRect(bounds, radii, Path.Direction.CW)
            left = l
            right = r
            bottom = b
            topRadius = topR
            bottomRadius = botR
        }
    }

    private class SurfaceMaskDrawable : Drawable() {
        private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val maskPath = Path()

        fun updateShape(srcPath: Path) {
            maskPath.set(srcPath)
        }

        override fun draw(canvas: Canvas) {
            if (!maskPath.isEmpty) {
                canvas.drawPath(maskPath, maskPaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            maskPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            maskPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class SurfaceRippleState(
        val mask: SurfaceMaskDrawable,
        val ripple: RippleDrawable,
        var color: Int
    )

    private data class StyledButtonState(
        val styleKey: Int,
        val background: Drawable
    )

    private const val CLASS_MAT_COLOR = "com.oplus.systemui.notification.row.material.NotificationMaterialColorExImpl"
    private const val CLASS_MAT_APPLIER = "com.oplus.systemui.notification.row.material.MaterialColorApplier"
    private const val CLASS_MAT_MODE = "com.oplus.systemui.notification.row.material.MaterialColorMode"
    private const val CLASS_BG_EXT = "com.oplus.systemui.statusbar.notification.row.NotificationBackgroundViewExtImp"
    private const val CLASS_BG_VIEW = "com.android.systemui.statusbar.notification.row.NotificationBackgroundView"
    private const val CLASS_ROW = "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"
    private const val CLASS_ACTIVATABLE = "com.android.systemui.statusbar.notification.row.ActivatableNotificationView"
    private const val CLASS_OUTLINE_VIEW = "com.android.systemui.statusbar.notification.row.ExpandableOutlineView"
    private const val CLASS_OPLUS_OUTLINE_EXT = "com.oplus.systemui.statusbar.notification.row.OplusExpandableOutlineViewExImpl"
    private const val CLASS_STACK = "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"
    private const val CLASS_STACK_ALGO = "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm"
    private const val CLASS_CHILDREN = "com.android.systemui.statusbar.notification.stack.NotificationChildrenContainer"
    private const val CLASS_CHILDREN_EXT = "com.oplus.systemui.statusbar.notification.stack.NotificationChildrenContainerExtImp"
    private const val CLASS_CONTENT_VIEW = "com.android.systemui.statusbar.notification.row.NotificationContentView"
    private const val CLASS_EXPAND_BUTTON = "com.android.internal.widget.NotificationExpandButton"
    private const val CLASS_EMPHASIZED_BUTTON = "com.android.internal.widget.EmphasizedNotificationButton"

    private const val OUTER_RADIUS_DP = 24f
    private const val INNER_RADIUS_DP = 4f
    private const val CARD_GAP_DP = 2f
    private const val SWIPE_ROUNDNESS_DISTANCE_DP = 32f
    private const val LIGHT_RIPPLE_ALPHA = 42
    private const val DARK_RIPPLE_ALPHA = 50
    private const val ALPHA_EPSILON = 0.001f

    private val RIPPLE_ENABLED_STATE = intArrayOf(android.R.attr.state_enabled)

    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val drawStates = WeakHashMap<View, DrawState>()
    private val rippleStates = WeakHashMap<View, SurfaceRippleState>()
    private val lastSwipeTranslations = WeakHashMap<View, Float>()
    private val styledButtons = WeakHashMap<View, StyledButtonState>()

    @Volatile
    private var rowClsCached: Class<*>? = null
    @Volatile
    private var bgViewClsCached: Class<*>? = null
    @Volatile
    private var entryNameCache = HashMap<Int, String>()

    fun install(registry: HookRegistry, cl: ClassLoader) {
        rowClsCached = cl.findClassOrNull(CLASS_ROW)
        bgViewClsCached = cl.findClassOrNull(CLASS_BG_VIEW)

        hookNotificationMaterialColor(registry, cl)
        hookNotificationBlurProxy(registry, cl)
        hookQsDetailHairlineDividers(registry, cl)
        hookNotificationBackgroundSurface(registry, cl)
        hookParentClipSuppression(registry, cl)
        hookStackAndGroupSpacing(registry, cl)
        hookDynamicInteractionInvalidation(registry)
        hookNotificationButtons(registry, cl)
        registry.logInfo("NotificationExpressiveHook installed")
    }

    private fun hookNotificationMaterialColor(registry: HookRegistry, cl: ClassLoader) {
        val matColorCls = cl.findClassOrNull(CLASS_MAT_COLOR)
        val companionCls = cl.findClassOrNull("$CLASS_MAT_COLOR\$Companion")
        val modeEnumCls = cl.findClassOrNull(CLASS_MAT_MODE)
        val rowCls = rowClsCached
        val applierCls = cl.findClassOrNull(CLASS_MAT_APPLIER)

        val resolveNormalMode: (Context, Class<*>) -> Any? = { ctx, enumCls ->
            val targetName = if (M3ColorScheme.from(ctx).isNight) "NORMAL_DARK" else "NORMAL_LIGHT"
            runCatching { enumCls.findFieldOrNull(targetName)?.get(null) }.getOrNull()
        }

        val isSupportedMethods = listOfNotNull(
            matColorCls?.findMethodOrNull("isSupported", Context::class.java),
            companionCls?.findMethodOrNull("isSupported", Context::class.java)
        )
        registry.registerAll("notif_exp_mat_supported", isSupportedMethods) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableNotificationShade && !cfg.useTranslucentBlur) {
                false
            } else {
                chain.proceed()
            }
        }

        if (matColorCls != null && rowCls != null) {
            registry.register(
                "notif_exp_row_mode",
                matColorCls.findMethodOrNull("getColorModeForRow", rowCls)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableNotificationShade || cfg.useTranslucentBlur) {
                    return@register res
                }
                val enumRes = res as? Enum<*> ?: return@register res
                if (enumRes.name == "MATERIAL") {
                    val rowView = chain.getArg(0) as? View
                    val ctx = rowView?.context
                        ?: chain.thisObject?.getFieldValue<Context>("context")
                        ?: return@register res
                    resolveNormalMode(ctx, enumRes.javaClass) ?: res
                } else {
                    res
                }
            }
        }

        if (applierCls != null && rowCls != null && modeEnumCls != null) {
            registry.register(
                "notif_exp_apply_mode",
                applierCls.findMethodOrNull("applyColorMode", Context::class.java, rowCls, modeEnumCls)
            ) { chain ->
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableNotificationShade || cfg.useTranslucentBlur) {
                    return@register chain.proceed()
                }
                val ctx = chain.getArg(0) as? Context
                val mode = chain.getArg(2) as? Enum<*>
                if (mode?.name == "MATERIAL" && ctx != null) {
                    val swapped = resolveNormalMode(ctx, mode.javaClass)
                    if (swapped != null) {
                        val args = chain.args.toTypedArray()
                        args[2] = swapped
                        return@register chain.proceed(args)
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun hookNotificationBlurProxy(registry: HookRegistry, cl: ClassLoader) {
        val bgExtCls = cl.findClassOrNull(CLASS_BG_EXT) ?: return
        registry.registerAll(
            "notif_exp_blur_proxy",
            bgExtCls.findAllMethodsNamed("setViewBlurProxy")
        ) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableNotificationShade && !cfg.useTranslucentBlur) {
                return@registerAll null
            }
            chain.proceed()
        }
    }

    private fun hookQsDetailHairlineDividers(registry: HookRegistry, cl: ClassLoader) {
        val detailCls = cl.findClassOrNull("com.oplus.systemui.qs.detail.OplusQSDetail")
        if (detailCls != null) {
            val hooks = listOfNotNull(detailCls.findMethodOrNull("onFinishInflate")) +
                detailCls.findAllMethodsNamed("setupDetailFooter")
            registry.registerAll("qs_detail_hide_divider", hooks) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val detail = chain.thisObject as? View
                if (detail != null && cfg.enabled && cfg.enableControlCenter) {
                    detail.getFieldValue<View>("mButtonDivider")?.let { div ->
                        div.setBackgroundColor(Color.TRANSPARENT)
                        div.alpha = 0f
                    }
                }
                res
            }
        }

        val binderCls = cl.findClassOrNull("com.oplus.systemui.qs.detail.binder.QSDetailContainerBinder")
        if (binderCls != null) {
            registry.registerAll("qs_sep_detail_hide_divider", binderCls.findAllMethodsNamed("bind")) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val root = chain.getArg(0) as? View
                if (root != null && cfg.enabled && cfg.enableControlCenter) {
                    root.post {
                        val divId = root.resources.getIdentifier(
                            "qs_detail_button_divider",
                            "id",
                            root.context.packageName
                        )
                        if (divId != 0) {
                            root.findViewById<View>(divId)?.let { div ->
                                div.setBackgroundColor(Color.TRANSPARENT)
                                div.alpha = 0f
                            }
                        }
                    }
                }
                res
            }
        }
    }

    private fun hookNotificationBackgroundSurface(registry: HookRegistry, cl: ClassLoader) {
        val bgCls = bgViewClsCached ?: return

        registry.register(
            "notif_exp_bg_draw",
            bgCls.findMethodOrNull("onDraw", Canvas::class.java)
        ) { chain ->
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            val canvas = chain.getArg(0) as? Canvas
            if (view != null && canvas != null && cfg.enabled && cfg.enableNotificationShade) {
                drawExpressiveBackground(view, canvas)
                return@register null
            }
            chain.proceed()
        }

        registry.register(
            "notif_exp_bg_hotspot",
            bgCls.findMethodOrNull(
                "drawableHotspotChanged",
                Float::class.javaPrimitiveType!!,
                Float::class.javaPrimitiveType!!
            )
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableNotificationShade) {
                val x = chain.getArg(0) as? Float ?: 0f
                val y = chain.getArg(1) as? Float ?: 0f
                synchronized(rippleStates) {
                    rippleStates[view]?.ripple?.setHotspot(x, y)
                }
            }
            res
        }

        registry.register(
            "notif_exp_bg_state",
            bgCls.findMethodOrNull("setState", IntArray::class.java)
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            val state = chain.getArg(0) as? IntArray
            if (view != null && state != null && cfg.enabled && cfg.enableNotificationShade) {
                val r = synchronized(rippleStates) { rippleStates[view]?.ripple }
                if (r != null) {
                    r.setState(state)
                    view.invalidate()
                }
            }
            res
        }

        val bgExtCls = cl.findClassOrNull(CLASS_BG_EXT)
        if (bgExtCls != null) {
            registry.registerAll(
                "notif_exp_no_click_overlay",
                bgExtCls.findAllMethodsNamed("setClickEffectAlpha")
            ) { chain ->
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableNotificationShade) {
                    val args = chain.args.toTypedArray()
                    if (args.isNotEmpty()) {
                        args[0] = 0
                        return@registerAll chain.proceed(args)
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun hookParentClipSuppression(registry: HookRegistry, cl: ClassLoader) {
        val bgCls = bgViewClsCached ?: return
        val outlineTargets = listOfNotNull(
            cl.findClassOrNull(CLASS_OUTLINE_VIEW),
            cl.findClassOrNull(CLASS_ACTIVATABLE),
            rowClsCached
        )
        for (cls in outlineTargets) {
            registry.registerAll(
                "notif_exp_clip_${cls.simpleName}",
                cls.findAllMethodsNamed("childNeedsClipping")
            ) { chain ->
                val cfg = ModuleConfig.current
                val child = runCatching { chain.getArg(0) as? View }.getOrNull()
                if (cfg.enabled && cfg.enableNotificationShade && child != null && bgCls.isInstance(child)) {
                    false
                } else {
                    chain.proceed()
                }
            }
        }

        val outlineExtCls = cl.findClassOrNull(CLASS_OPLUS_OUTLINE_EXT)
        if (outlineExtCls != null) {
            registry.registerAll(
                "notif_exp_no_clip_bg",
                outlineExtCls.findAllMethodsNamed("shouldClipBackgroundView")
            ) { chain ->
                val cfg = ModuleConfig.current
                val child = runCatching { chain.getArg(0) as? View }.getOrNull()
                if (cfg.enabled && cfg.enableNotificationShade && child != null && bgCls.isInstance(child)) {
                    false
                } else {
                    chain.proceed()
                }
            }
            registry.registerAll(
                "notif_exp_no_clip_path",
                outlineExtCls.findAllMethodsNamed("noChangeClipPath")
            ) { chain ->
                val cfg = ModuleConfig.current
                val child = runCatching { chain.getArg(0) as? View }.getOrNull()
                if (cfg.enabled && cfg.enableNotificationShade && child != null && bgCls.isInstance(child)) {
                    false
                } else {
                    chain.proceed()
                }
            }
        }

        val outlineCls = cl.findClassOrNull(CLASS_OUTLINE_VIEW)
        if (outlineCls != null) {
            registry.registerAll(
                "notif_exp_no_outline_clip",
                outlineCls.findAllMethodsNamed("applyRoundnessAndInvalidate")
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val view = chain.thisObject as? View
                val rowCls = rowClsCached
                if (view != null && cfg.enabled && cfg.enableNotificationShade &&
                    (rowCls == null || rowCls.isInstance(view))
                ) {
                    if (view.clipToOutline) view.clipToOutline = false
                }
                res
            }
        }
    }

    private fun hookStackAndGroupSpacing(registry: HookRegistry, cl: ClassLoader) {
        val stackCls = cl.findClassOrNull(CLASS_STACK)
        if (stackCls != null) {
            val spacingHooks = stackCls.findAllMethodsNamed("initView") +
                stackCls.findAllMethodsNamed("onMeasure")
            registry.registerAll("notif_exp_stack_spacing", spacingHooks) { chain ->
                val cfg = ModuleConfig.current
                val stack = chain.thisObject as? View
                if (stack != null && cfg.enabled && cfg.enableNotificationShade) {
                    applyTightStackSpacing(stack)
                }
                val res = chain.proceed()
                if (stack != null && cfg.enabled && cfg.enableNotificationShade) {
                    applyTightStackSpacing(stack)
                }
                res
            }

            registry.registerAll(
                "notif_exp_stack_remove",
                stackCls.findAllMethodsNamed("onViewRemovedInternal")
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val stack = chain.thisObject as? ViewGroup
                if (stack != null && cfg.enabled && cfg.enableNotificationShade) {
                    stack.post { invalidateAllRowsInStack(stack) }
                }
                res
            }
        }

        val algoCls = cl.findClassOrNull(CLASS_STACK_ALGO)
        if (algoCls != null) {
            registry.registerAll(
                "notif_exp_algo_spacing",
                algoCls.findAllMethodsNamed("initView")
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val algo = chain.thisObject
                val ctx = runCatching { chain.getArg(0) as? Context }.getOrNull()
                if (algo != null && ctx != null && cfg.enabled && cfg.enableNotificationShade) {
                    val gapPx = (CARD_GAP_DP * ctx.resources.displayMetrics.density).coerceAtLeast(1f)
                    setNumericFieldIfDifferent(algo, "mPaddingBetweenElements", gapPx)
                }
                res
            }
        }

        val childrenCls = cl.findClassOrNull(CLASS_CHILDREN)
        if (childrenCls != null) {
            val dimenHooks = childrenCls.declaredMethods
                .filter { it.name.startsWith("initDimens") || it.name == "onConfigurationChanged" || it.name == "onMeasure" }
                .onEach { it.isAccessible = true }
            registry.registerAll("notif_exp_group_spacing", dimenHooks) { chain ->
                val cfg = ModuleConfig.current
                val container = chain.thisObject as? View
                if (container != null && cfg.enabled && cfg.enableNotificationShade) {
                    applyTightGroupSpacing(container)
                }
                val res = chain.proceed()
                if (container != null && cfg.enabled && cfg.enableNotificationShade) {
                    applyTightGroupSpacing(container)
                }
                res
            }

            registry.registerAll(
                "notif_exp_group_remove",
                childrenCls.findAllMethodsNamed("removeNotification")
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val container = chain.thisObject as? View
                if (container != null && cfg.enabled && cfg.enableNotificationShade) {
                    container.post { invalidateGroupChildren(container) }
                }
                res
            }
        }

        val childrenExtCls = cl.findClassOrNull(CLASS_CHILDREN_EXT)
        if (childrenExtCls != null) {
            registry.registerAll(
                "notif_exp_group_hdr_no_blur",
                childrenExtCls.findAllMethodsNamed("updateSummaryHeaderBlurRadius")
            ) { chain ->
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableNotificationShade && !cfg.useTranslucentBlur) {
                    val hdr = chain.thisObject?.getFieldValue<View>("oplusExpandHeader")
                    hdr?.setRenderEffect(null)
                    return@registerAll null
                }
                chain.proceed()
            }
        }
    }

    private fun hookDynamicInteractionInvalidation(registry: HookRegistry) {
        val rowCls = rowClsCached ?: return
        registry.register(
            "notif_exp_row_swipe",
            rowCls.findMethodOrNull("setTranslation", Float::class.javaPrimitiveType!!)
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val row = chain.thisObject as? View
            if (row != null && cfg.enabled && cfg.enableNotificationShade) {
                val tx = resolveRowTranslation(row)
                val changed = synchronized(lastSwipeTranslations) {
                    val prev = lastSwipeTranslations.put(row, tx)
                    prev == null || prev != tx
                }
                if (changed) {
                    syncBackgroundSwipeTranslation(row, tx)
                    invalidateRowAndNeighbors(row)
                }
            }
            res
        }

        registry.registerAll(
            "notif_exp_row_group_expand",
            rowCls.findAllMethodsNamed("setChildrenExpanded")
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val row = chain.thisObject as? View
            if (row != null && cfg.enabled && cfg.enableNotificationShade) {
                invalidateRowAndNeighbors(row)
            }
            res
        }
    }

    private fun hookNotificationButtons(registry: HookRegistry, cl: ClassLoader) {
        val expandBtnCls = cl.findClassOrNull(CLASS_EXPAND_BUTTON)
        if (expandBtnCls != null) {
            val hooks = expandBtnCls.findAllMethodsNamed("onFinishInflate") +
                expandBtnCls.findAllMethodsNamed("setExpanded") +
                expandBtnCls.findAllMethodsNamed("setNumber")
            registry.registerAll("notif_exp_expand_btn", hooks) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val v = chain.thisObject as? View
                if (v != null && cfg.enabled && cfg.enableNotificationShade) {
                    styleNotificationSubtree(v)
                }
                res
            }
        }

        val contentCls = cl.findClassOrNull(CLASS_CONTENT_VIEW)
        if (contentCls != null) {
            val childSetters = contentCls.findAllMethodsNamed("setContractedChild") +
                contentCls.findAllMethodsNamed("setExpandedChild") +
                contentCls.findAllMethodsNamed("setHeadsUpChild")
            registry.registerAll("notif_exp_content_btns", childSetters) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val child = runCatching { chain.getArg(0) as? View }.getOrNull()
                if (child != null && cfg.enabled && cfg.enableNotificationShade) {
                    styleNotificationSubtree(child)
                }
                res
            }
        }
    }

    // ---- Surface Drawing ----

    private fun drawExpressiveBackground(bgView: View, canvas: Canvas) {
        val row = findContainingRow(bgView)
        if (row != null && row.clipToOutline) {
            row.clipToOutline = false
        }

        val clipTop: Float
        val clipBottom: Float
        val expandRunning = bgView.getFieldValue<Boolean>("mExpandAnimationRunning") == true

        val segment = resolveSegment(row)
        val drawState = computeSurfaceDrawState(bgView, row, segment, expandRunning)
        if (drawState.bounds.isEmpty) return

        if (expandRunning) {
            clipTop = 0f
            clipBottom = drawState.bounds.bottom
        } else {
            val clipTopAmt = max(
                bgView.getFieldValue<Int>("mClipTopAmount") ?: 0,
                bgView.getFieldValue<Int>("mTopOverlap") ?: 0
            ).coerceAtLeast(0)
            val clipBotAmt = max(
                bgView.getFieldValue<Int>("mClipBottomAmount") ?: 0,
                bgView.getFieldValue<Int>("mBottomOverlap") ?: 0
            ).coerceAtLeast(0)
            clipTop = clipTopAmt.toFloat()
            clipBottom = max(clipTop, drawState.bounds.bottom - clipBotAmt.toFloat())
        }
        if (clipBottom <= clipTop) return

        val surfaceColor = resolveSurfaceColor(bgView, row)
        val drawableAlpha = if (expandRunning) {
            val customBg = bgView.getFieldValue<Drawable>("mBackground")
            customBg?.alpha ?: 255
        } else {
            (bgView.getFieldValue<Int>("mDrawableAlpha") ?: 255).coerceIn(0, 255)
        }

        surfacePaint.color = surfaceColor
        surfacePaint.alpha = ((Color.alpha(surfaceColor) * drawableAlpha) / 255f).toInt().coerceIn(0, 255)

        canvas.save()
        canvas.clipRect(drawState.bounds.left, clipTop, drawState.bounds.right, clipBottom)
        canvas.drawPath(drawState.path, surfacePaint)
        drawSurfaceRipple(bgView, canvas, drawState)
        if (expandRunning) {
            val ext = bgView.getFieldValue<Any>("mExt")
            if (ext != null) {
                runCatching {
                    ext.javaClass.findMethodOrNull(
                        "calculateAndDrawIcon",
                        bgView.javaClass,
                        Canvas::class.java
                    )?.invoke(ext, bgView, canvas)
                }
            }
        }
        canvas.restore()
    }

    private fun computeSurfaceDrawState(
        bgView: View,
        row: View?,
        segment: Segment,
        expandRunning: Boolean
    ): DrawState {
        val outerR = dp(bgView, OUTER_RADIUS_DP)
        val innerR = dp(bgView, INNER_RADIUS_DP)

        var topR = if (segment.hasPrevious) innerR else outerR
        var botR = if (segment.hasNext) innerR else outerR

        if (row != null) {
            val inGroup = isChildInGroup(row)
            val prevNeighbor = findNeighborRow(row, -1, inGroup)
            val nextNeighbor = findNeighborRow(row, 1, inGroup)

            val prevSwipe = prevNeighbor?.let { swipeRoundnessFraction(it) } ?: 0f
            val nextSwipe = nextNeighbor?.let { swipeRoundnessFraction(it) } ?: 0f
            val selfSwipe = swipeRoundnessFraction(row)

            val topMorph = max(selfSwipe, prevSwipe)
            val botMorph = max(selfSwipe, nextSwipe)
            if (topMorph > 0f) topR += (outerR - topR) * topMorph
            if (botMorph > 0f) botR += (outerR - botR) * botMorph

            if (!inGroup) {
                val expandTop = groupBoundaryRoundnessFraction(row, prevNeighbor, outerR, topR)
                if (expandTop != null) topR = expandTop
                val expandBot = groupBoundaryRoundnessFraction(row, nextNeighbor, outerR, botR)
                if (expandBot != null) botR = expandBot
            }
        }

        if (expandRunning) {
            val rowEx = row?.getFieldValue<Any>("mRowEx")
            val isZoom = rowEx?.getFieldValue<Boolean>("isZoomAnimating") == true
            if (isZoom) {
                topR = rowEx?.getFieldValue<Float>("zoomTopRadius") ?: topR
                botR = rowEx?.getFieldValue<Float>("zoomBottomRadius") ?: botR
            } else {
                val radii = bgView.getFieldValue<FloatArray>("mCornerRadii")
                if (radii != null && radii.size >= 8) {
                    topR = radii[0]
                    botR = radii[4]
                }
            }
        }

        val actualW = invokeIntMethod(bgView, "getActualWidth", bgView.width)
        val actualH = invokeIntMethod(bgView, "getActualHeight", bgView.height)
        val w = if (expandRunning) actualW.coerceAtLeast(0) else actualW.coerceIn(0, bgView.width.coerceAtLeast(0))
        val h = if (expandRunning) actualH.coerceAtLeast(0) else actualH.coerceIn(0, bgView.height.coerceAtLeast(0))

        val left = if (expandRunning) {
            (bgView.width - w) / 2f
        } else {
            val alignedRight = runCatching {
                bgView.javaClass.findMethodOrNull("isAlignedToRight")?.invoke(bgView) as? Boolean
            }.getOrNull() ?: (bgView.layoutDirection == View.LAYOUT_DIRECTION_RTL)
            if (alignedRight) (bgView.width - w).toFloat() else 0f
        }
        val right = left + w.toFloat()
        val bottom = h.toFloat()

        val st = synchronized(drawStates) {
            drawStates[bgView] ?: DrawState().also { drawStates[bgView] = it }
        }
        st.updateIfNeeded(left, right, bottom, topR, botR)
        return st
    }

    private fun drawSurfaceRipple(bgView: View, canvas: Canvas, drawState: DrawState) {
        val ctx = bgView.context
        val rippleColor = adaptiveRippleColor(ctx, isNightMode(ctx))

        val st = synchronized(rippleStates) {
            var existing = rippleStates[bgView]
            if (existing == null) {
                val mask = SurfaceMaskDrawable()
                val ripple = RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask)
                ripple.callback = bgView
                existing = SurfaceRippleState(mask, ripple, rippleColor)
                rippleStates[bgView] = existing
            }
            if (existing.color != rippleColor) {
                existing.color = rippleColor
                existing.ripple.setColor(ColorStateList.valueOf(rippleColor))
            }
            existing
        }
        st.mask.updateShape(drawState.path)
        val b = drawState.bottom.toInt().coerceAtLeast(0)
        st.ripple.setBounds(0, 0, bgView.width, b)
        st.ripple.setHotspotBounds(drawState.left.toInt(), 0, drawState.right.toInt(), b)
        val drawableState = bgView.drawableState
        if (drawableState.isNotEmpty()) {
            st.ripple.setState(drawableState)
        } else {
            st.ripple.setState(RIPPLE_ENABLED_STATE)
        }
        st.ripple.setVisible(bgView.isShown, false)
        st.ripple.draw(canvas)
    }

    private fun resolveSurfaceColor(bgView: View, row: View?): Int {
        val ctx = bgView.context
        val isNight = isNightMode(ctx)
        val normalColor = bgView.getFieldValue<Int>("mNormalColor") ?: 0
        val rowTint = row?.getFieldValue<Int>("mCurrentBackgroundTint") ?: 0
        val bgTint = bgView.getFieldValue<Int>("mTintColor") ?: 0
        val customTint = when {
            rowTint != 0 && rowTint != normalColor -> rowTint
            bgTint != 0 && bgTint != normalColor -> bgTint
            else -> 0
        }
        if (customTint != 0) {
            return customTint
        }
        return if (isNight) {
            resolveAndroidColor(
                ctx,
                "system_surface_container_high_dark",
                resolveAndroidColor(ctx, "system_neutral1_800", Color.rgb(40, 42, 50))
            )
        } else {
            resolveAndroidColor(
                ctx,
                "system_surface_container_low_light",
                resolveAndroidColor(ctx, "system_neutral1_50", Color.rgb(245, 245, 252))
            )
        }
    }

    // ---- Segment & Neighbor Logic ----

    private fun resolveSegment(row: View?): Segment {
        if (row == null || row.getFieldValue<Boolean>("mIsHeadsUp") == true) {
            return Segment.ISOLATED
        }
        if (isChildInGroup(row)) {
            val container = findGroupChildrenContainer(row)
            val children = container?.getFieldValue<List<*>>("mAttachedChildren") ?: return Segment.ISOLATED
            val idx = children.indexOfFirst { it === row }
            if (idx < 0) return Segment.ISOLATED
            var hasPrev = false
            for (i in idx - 1 downTo 0) {
                val c = children[i] as? View ?: continue
                if (c.visibility == View.VISIBLE && isRow(c)) {
                    hasPrev = true
                    break
                }
            }
            var hasNext = false
            for (i in idx + 1 until children.size) {
                val c = children[i] as? View ?: continue
                if (c.visibility == View.VISIBLE && isRow(c)) {
                    hasNext = true
                    break
                }
            }
            return Segment.from(hasPrev, hasNext)
        }

        val stack = row.parent as? ViewGroup
        if (stack == null || !stack.javaClass.name.endsWith("NotificationStackScrollLayout")) {
            return Segment.ISOLATED
        }
        val idx = stack.indexOfChild(row)
        if (idx < 0) return Segment.ISOLATED
        val prev = nearestVisibleChild(stack, idx, -1)
        val next = nearestVisibleChild(stack, idx, 1)
        val hasPrev = isRow(prev) && !isExpandedGroupBoundary(row, prev)
        val hasNext = isRow(next) && !isExpandedGroupBoundary(row, next)
        return Segment.from(hasPrev, hasNext)
    }

    private fun findNeighborRow(row: View, dir: Int, inGroup: Boolean): View? {
        if (inGroup) {
            val container = findGroupChildrenContainer(row)
            val children = container?.getFieldValue<List<*>>("mAttachedChildren") ?: return null
            var idx = children.indexOfFirst { it === row }
            if (idx < 0) return null
            while (true) {
                idx += dir
                if (idx < 0 || idx >= children.size) return null
                val c = children[idx] as? View ?: continue
                if (c.visibility == View.VISIBLE && isRow(c)) return c
            }
        }
        val stack = row.parent as? ViewGroup ?: return null
        if (!stack.javaClass.name.endsWith("NotificationStackScrollLayout")) return null
        val idx = stack.indexOfChild(row)
        if (idx < 0) return null
        val neighbor = nearestVisibleChild(stack, idx, dir) ?: return null
        return if (isRow(neighbor) && !isExpandedGroupBoundary(row, neighbor)) neighbor else null
    }

    private fun nearestVisibleChild(group: ViewGroup, startIdx: Int, step: Int): View? {
        var i = startIdx + step
        while (i >= 0 && i < group.childCount) {
            val c = group.getChildAt(i)
            if (c.visibility == View.VISIBLE) return c
            i += step
        }
        return null
    }

    private fun isExpandedGroupBoundary(row: View, neighbor: View?): Boolean {
        if (neighbor == null) return false
        return isExpandedGroupSummary(row) || isExpandedGroupSummary(neighbor)
    }

    private fun isExpandedGroupSummary(row: View): Boolean {
        if (row.getFieldValue<Boolean>("mIsSummaryWithChildren") != true) return false
        return runCatching {
            row.javaClass.findMethodOrNull("isGroupExpanded")?.invoke(row) as? Boolean
        }.getOrNull() == true
    }

    private fun groupBoundaryRoundnessFraction(
        row: View,
        neighbor: View?,
        outerR: Float,
        baseR: Float
    ): Float? {
        val selfSummary = row.getFieldValue<Boolean>("mIsSummaryWithChildren") == true
        val neighSummary = neighbor?.getFieldValue<Boolean>("mIsSummaryWithChildren") == true
        if (!selfSummary && !neighSummary) return null
        if (neighbor == null) return outerR

        val selfProg = groupExpansionProgress(row)
        val neighProg = groupExpansionProgress(neighbor)
        val prog = max(selfProg, neighProg).coerceIn(0f, 1f)
        if (prog <= ALPHA_EPSILON) return null
        return baseR + (outerR - baseR) * prog
    }

    private fun groupExpansionProgress(row: View): Float {
        if (row.getFieldValue<Boolean>("mIsSummaryWithChildren") != true) return 0f
        val rowEx = row.getFieldValue<Any>("mRowEx")
        val animating = rowEx?.getFieldValue<Boolean>("isChildrenExpandedAnimating") == true
        if (!animating) {
            return if (isExpandedGroupSummary(row)) 1f else 0f
        }
        return (rowEx?.getFieldValue<Float>("groupExpansionProgress") ?: 0f).coerceIn(0f, 1f)
    }

    private fun swipeRoundnessFraction(row: View): Float {
        val tx = abs(resolveRowTranslation(row))
        if (tx <= ALPHA_EPSILON) return 0f
        return (tx / dp(row, SWIPE_ROUNDNESS_DISTANCE_DP)).coerceIn(0f, 1f)
    }

    private fun resolveRowTranslation(row: View): Float {
        return runCatching {
            row.javaClass.findMethodOrNull("getTranslation")?.invoke(row) as? Float
        }.getOrNull() ?: row.translationX
    }

    // ---- Spacing & Invalidation ----

    private fun applyTightStackSpacing(stack: View) {
        val targetF = dp(stack, CARD_GAP_DP).coerceAtLeast(1f)
        var changed = setNumericFieldIfDifferent(stack, "mPaddingBetweenElements", targetF)
        val algo = stack.getFieldValue<Any>("mStackScrollAlgorithm")
        if (algo != null && setNumericFieldIfDifferent(algo, "mPaddingBetweenElements", targetF)) {
            changed = true
        }
        if (changed) {
            stack.requestLayout()
        }
    }

    private fun setNumericFieldIfDifferent(target: Any, name: String, floatVal: Float): Boolean {
        val field = target.javaClass.findFieldOrNull(name) ?: return false
        return runCatching {
            val type = field.type
            if (type == Float::class.javaPrimitiveType || type == Float::class.javaObjectType) {
                val cur = (field.get(target) as? Number)?.toFloat()
                if (cur == null || abs(cur - floatVal) > 0.25f) {
                    field.set(target, floatVal)
                    true
                } else {
                    false
                }
            } else {
                val intVal = floatVal.toInt().coerceAtLeast(1)
                val cur = (field.get(target) as? Number)?.toInt()
                if (cur != intVal) {
                    field.set(target, intVal)
                    true
                } else {
                    false
                }
            }
        }.getOrDefault(false)
    }

    private fun syncBackgroundSwipeTranslation(row: View, tx: Float) {
        val bgNormal = row.getFieldValue<View>("mBackgroundNormal") ?: return
        val effectiveTx = if (row.getFieldValue<Boolean>("mDismissUsingRowTranslationX") == true) {
            0f
        } else {
            tx
        }
        if (bgNormal.translationX != effectiveTx) {
            bgNormal.translationX = effectiveTx
        }
    }

    private fun applyTightGroupSpacing(container: View) {
        val target = dp(container, CARD_GAP_DP).toInt().coerceAtLeast(1)
        if (container.getFieldValue<Int>("mChildPadding") != target) {
            container.setFieldValue("mChildPadding", target)
        }
        if (container.getFieldValue<Int>("mDividerHeight") != target) {
            container.setFieldValue("mDividerHeight", target)
        }
    }

    private fun invalidateRowBackground(row: View?) {
        if (row == null) return
        row.getFieldValue<View>("mBackgroundNormal")?.invalidate()
    }

    private fun invalidateRowAndNeighbors(row: View) {
        invalidateRowBackground(row)
        val inGroup = isChildInGroup(row)
        invalidateRowBackground(findNeighborRow(row, -1, inGroup))
        invalidateRowBackground(findNeighborRow(row, 1, inGroup))
    }

    private fun invalidateAllRowsInStack(stack: ViewGroup) {
        for (i in 0 until stack.childCount) {
            val child = stack.getChildAt(i)
            if (isRow(child)) {
                invalidateRowBackground(child)
                invalidateGroupChildren(child.getFieldValue<View>("mChildrenContainer"))
            }
        }
    }

    private fun invalidateGroupChildren(container: View?) {
        val children = container?.getFieldValue<List<*>>("mAttachedChildren") ?: return
        for (c in children) {
            invalidateRowBackground(c as? View)
        }
    }

    // ---- Expand Pill & Action Button Styling ----

    private fun styleNotificationSubtree(view: View) {
        val entry = entryName(view)
        if (entry == "oplus_expand_button_pill" || entry == "expand_button_pill") {
            styleExpandButtonPill(view)
        } else if (entry == "expand_button_icon" && view is ImageView) {
            styleExpandButtonIcon(view)
        } else if (view is Button && entry == "action0" && !isEmphasizedButton(view)) {
            styleActionButton(view)
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                styleNotificationSubtree(view.getChildAt(i))
            }
        }
    }

    private fun styleExpandButtonPill(pill: View) {
        if (isInsideExpandedGroupHeader(pill)) return
        disableAncestorClipping(pill, depthLimit = 4)

        val ctx = pill.context
        val isNight = isNightMode(ctx)
        val bgCol = if (isNight) {
            resolveAndroidColor(ctx, "system_neutral2_700", Color.rgb(65, 68, 82))
        } else {
            resolveAndroidColor(ctx, "system_accent2_200", Color.rgb(218, 223, 240))
        }
        val rippleCol = adaptiveRippleColor(ctx, isNight)
        val key = bgCol * 31 + rippleCol

        val cached = synchronized(styledButtons) { styledButtons[pill] }
        val hp = dp(pill, 3f).toInt()
        val vp = dp(pill, 2f).toInt()
        var layoutChanged = false
        if (pill.paddingStart != hp || pill.paddingTop != vp || pill.paddingEnd != hp || pill.paddingBottom != vp) {
            pill.setPaddingRelative(hp, vp, hp, vp)
            layoutChanged = true
        }
        val pillW = dp(pill, 28f).toInt()
        val pillH = dp(pill, 20f).toInt()
        val marginStart = dp(pill, 6f).toInt()
        if (pill.minimumWidth != pillW) {
            pill.minimumWidth = pillW
            layoutChanged = true
        }
        if (pill.minimumHeight != pillH) {
            pill.minimumHeight = pillH
            layoutChanged = true
        }
        val lp = pill.layoutParams
        if (lp != null) {
            val mlp = lp as? ViewGroup.MarginLayoutParams
            if (lp.width != pillW || lp.height != pillH || (mlp != null && mlp.marginStart != marginStart)) {
                lp.width = pillW
                lp.height = pillH
                mlp?.marginStart = marginStart
                pill.layoutParams = lp
                layoutChanged = true
            }
        }
        val targetTransY = -dp(pill, 1f)
        if (pill.translationY != targetTransY) {
            pill.translationY = targetTransY
        }

        if (cached == null || cached.styleKey != key || pill.background !== cached.background) {
            val radius = dp(pill, 20f)
            val ripple = buildPillRipple(bgCol, 0, 0, rippleCol, radius)
            pill.background = ripple
            synchronized(styledButtons) {
                styledButtons[pill] = StyledButtonState(key, ripple)
            }
        }
        if (layoutChanged) {
            pill.requestLayout()
        }
    }

    private fun styleExpandButtonIcon(icon: ImageView) {
        if (isInsideExpandedGroupHeader(icon)) return
        val iconSize = dp(icon, 14f).toInt()
        val pad = dp(icon, 2f).toInt()
        var layoutChanged = false
        if (icon.paddingStart != pad || icon.paddingTop != pad || icon.paddingEnd != pad || icon.paddingBottom != pad) {
            icon.setPaddingRelative(pad, pad, pad, pad)
            layoutChanged = true
        }
        if (icon.minimumWidth != 0) icon.minimumWidth = 0
        if (icon.minimumHeight != 0) icon.minimumHeight = 0
        val lp = icon.layoutParams
        if (lp != null) {
            val mlp = lp as? ViewGroup.MarginLayoutParams
            if (lp.width != iconSize || lp.height != iconSize || (mlp != null && (mlp.marginStart != 0 || mlp.marginEnd != 0))) {
                lp.width = iconSize
                lp.height = iconSize
                mlp?.marginStart = 0
                mlp?.marginEnd = 0
                icon.layoutParams = lp
                layoutChanged = true
            }
        }
        val ctx = icon.context
        val isNight = isNightMode(ctx)
        val fgCol = if (isNight) {
            resolveAndroidColor(ctx, "system_accent2_100", Color.rgb(220, 226, 250))
        } else {
            resolveAndroidColor(ctx, "system_accent2_800", Color.rgb(45, 55, 78))
        }
        icon.drawable?.mutate()?.apply {
            setTint(fgCol)
            setColorFilter(fgCol, PorterDuff.Mode.SRC_IN)
        }
        icon.imageTintList = ColorStateList.valueOf(fgCol)
        icon.setColorFilter(fgCol, PorterDuff.Mode.SRC_IN)
        if (layoutChanged) {
            icon.requestLayout()
        }
    }

    private fun styleActionButton(btn: Button) {
        val ctx = btn.context
        val isNight = isNightMode(ctx)
        val primary = if (isNight) {
            resolveAndroidColor(ctx, "system_primary_dark", Color.rgb(190, 205, 255))
        } else {
            resolveAndroidColor(ctx, "system_primary_light", Color.rgb(65, 80, 145))
        }
        val outline = if (isNight) {
            resolveAndroidColor(ctx, "system_outline_dark", Color.rgb(145, 145, 160))
        } else {
            resolveAndroidColor(ctx, "system_outline_light", Color.rgb(120, 120, 138))
        }
        val rippleCol = adaptiveRippleColor(ctx, isNight)
        val key = (primary * 31 + outline) * 31 + rippleCol

        btn.setTextColor(primary)
        if (btn.stateListAnimator != null) btn.stateListAnimator = null
        if (btn.elevation != 0f) btn.elevation = 0f

        val cached = synchronized(styledButtons) { styledButtons[btn] }
        if (cached != null && cached.styleKey == key && btn.background === cached.background) {
            return
        }
        val radius = dp(btn, 20f)
        val strokeW = dp(btn, 1f).toInt().coerceAtLeast(1)
        val ripple = buildPillRipple(Color.TRANSPARENT, outline, strokeW, rippleCol, radius)
        btn.background = ripple
        synchronized(styledButtons) {
            styledButtons[btn] = StyledButtonState(key, ripple)
        }
    }

    private fun buildPillRipple(
        fillColor: Int,
        strokeColor: Int,
        strokeWidthPx: Int,
        rippleColor: Int,
        radiusPx: Float
    ): RippleDrawable {
        val content = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = radiusPx
            if (strokeWidthPx > 0 && strokeColor != 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            cornerRadius = radiusPx
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    // ---- Helpers ----

    private fun findContainingRow(view: View): View? {
        var p = view.parent
        var depth = 0
        while (p is View && depth < 6) {
            if (isRow(p)) return p
            p = p.parent
            depth++
        }
        return null
    }

    private fun isRow(view: View?): Boolean {
        val cls = rowClsCached ?: return false
        return view != null && cls.isInstance(view)
    }

    private fun isChildInGroup(row: View): Boolean =
        row.getFieldValue<Any>("mNotificationParent") != null

    private fun findGroupChildrenContainer(row: View): View? {
        val parentRow = row.getFieldValue<Any>("mNotificationParent") ?: return null
        return parentRow.getFieldValue<View>("mChildrenContainer")
    }

    private fun isInsideExpandedGroupHeader(view: View): Boolean {
        var cur: View? = view
        var depth = 0
        while (cur != null && depth < 8) {
            val name = entryName(cur)
            if (name == "oplus_notification_expand_group_header") return true
            cur = cur.parent as? View
            depth++
        }
        return false
    }

    private fun isEmphasizedButton(view: View): Boolean =
        view.javaClass.name == CLASS_EMPHASIZED_BUTTON

    private fun entryName(view: View): String? {
        val id = view.id
        if (id == View.NO_ID || id == 0) return null
        entryNameCache[id]?.let { return it.ifEmpty { null } }
        val resolved = runCatching { view.resources.getResourceEntryName(id) }.getOrNull().orEmpty()
        if (entryNameCache.size < 256) {
            val next = HashMap(entryNameCache)
            next[id] = resolved
            entryNameCache = next
        }
        return resolved.ifEmpty { null }
    }

    private fun adaptiveRippleColor(ctx: Context, isNight: Boolean): Int {
        val alpha = if (isNight) DARK_RIPPLE_ALPHA else LIGHT_RIPPLE_ALPHA
        val base = if (isNight) Color.WHITE else Color.BLACK
        return Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base))
    }

    private fun invokeIntMethod(target: Any, name: String, fallback: Int): Int {
        val m: Method = target.javaClass.findMethodOrNull(name) ?: return fallback
        return runCatching { m.invoke(target) as? Int }.getOrNull() ?: fallback
    }

    private fun disableAncestorClipping(view: View, depthLimit: Int) {
        var p = view.parent
        var d = 0
        while (p is ViewGroup && d < depthLimit) {
            if (p.clipChildren) p.clipChildren = false
            if (p.clipToPadding) p.clipToPadding = false
            p = p.parent
            d++
        }
    }

    private fun isNightMode(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun resolveAndroidColor(ctx: Context, name: String, fallback: Int): Int {
        val id = ctx.resources.getIdentifier(name, "color", "android")
        if (id == 0) return fallback
        return runCatching { ctx.getColor(id) }.getOrDefault(fallback)
    }

    private fun dp(view: View, dpVal: Float): Float =
        dpVal * view.resources.displayMetrics.density
}
