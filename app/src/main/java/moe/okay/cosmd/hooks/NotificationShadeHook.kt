package moe.okay.cosmd.hooks

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.service.notification.StatusBarNotification
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.theme.ExpressiveMorphDrawable
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.min

/**
 * Transforms ColorOS 17 notification cards, grouping corners, clear/close buttons,
 * notification titles, and shade scrim into Material 3 Expressive style.
 */
object NotificationShadeHook {

    private val resNameCache = ConcurrentHashMap<Int, String>()
    private val morphDrawables = WeakHashMap<View, ExpressiveMorphDrawable>()
    private val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun install(registry: HookRegistry, cl: ClassLoader) {
        hookNotificationBackground(registry, cl)
        hookNotificationOutline(registry, cl)
        hookNotificationDimensions(registry)
        hookNotificationTypography(registry, cl)
        hookClearAndCloseButtons(registry, cl)
        hookSpotLightSuppression(registry, cl)
        hookShadeScrim(registry, cl)
        registry.logInfo("NotificationShadeHook installed")
    }

    private fun hookNotificationBackground(registry: HookRegistry, cl: ClassLoader) {
        val extClass = cl.findClassOrNull(
            "com.oplus.systemui.statusbar.notification.row.NotificationBackgroundViewExtImp"
        ) ?: return

        val getBgViewMethod = extClass.findMethodOrNull("getBgView")
        val noColorizedMethod = extClass.findMethodOrNull("noColorized")
        val getOnDrawListenerMethod = extClass.findMethodOrNull("getOnDrawListener")
        val drawClickEffectMethod = extClass.findMethodOrNull(
            "drawClickEffectIfNeed",
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Canvas::class.java
        )
        val calcAndDrawIconMethod = extClass.findMethodOrNull(
            "calculateAndDrawIcon",
            cl.findClassOrNull("com.android.systemui.statusbar.notification.row.NotificationBackgroundView")
                ?: View::class.java,
            Canvas::class.java
        )

        val drawMethod = extClass.findMethodOrNull("draw", Canvas::class.java, Drawable::class.java)
        registry.register("notif_bg_draw", drawMethod, deoptimizeTarget = true) { chain ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableNotificationShade) {
                return@register chain.proceed()
            }

            val ext = chain.thisObject ?: return@register chain.proceed()
            val canvas = chain.getArg(0) as? Canvas ?: return@register chain.proceed()
            val bgView = runCatching { getBgViewMethod?.invoke(ext) as? View }.getOrNull()
                ?: return@register chain.proceed()

            val noColorized = runCatching { (noColorizedMethod?.invoke(ext) as? Boolean) ?: true }
                .getOrDefault(true)
            val customColor = if (!noColorized) extractNotificationColor(ext) else 0

            // Invoke original onDrawListener if attached so SystemUI animations stay in sync
            runCatching {
                @Suppress("UNCHECKED_CAST")
                val listener = getOnDrawListenerMethod?.invoke(ext) as? Function0<*>
                listener?.invoke()
            }

            val ctx = bgView.context
            val scheme = M3ColorScheme.from(ctx)
            val width = bgView.width
            val actualHeight = runCatching {
                bgView.javaClass.findMethodOrNull("getActualHeight")?.invoke(bgView) as? Int
            }.getOrNull()
                ?: bgView.getFieldValue<Int>("mActualHeight")
                ?: bgView.getFieldValue<Int>("actualHeight")
                ?: bgView.height
            val actualWidth = runCatching {
                bgView.javaClass.findMethodOrNull("getActualWidth")?.invoke(bgView) as? Int
            }.getOrNull()
                ?: bgView.getFieldValue<Int>("mActualWidth")
                ?: bgView.getFieldValue<Int>("actualWidth")
                ?: width
            if (width <= 0 || actualHeight <= 0 || actualWidth <= 0) {
                return@register null
            }

            val clipTopAmount = bgView.getFieldValue<Int>("mClipTopAmount") ?: 0
            val clipBottomAmount = bgView.getFieldValue<Int>("mClipBottomAmount") ?: 0
            val bottomClips = bgView.getFieldValue<Boolean>("mBottomAmountClips") ?: false
            val expandRunning = bgView.getFieldValue<Boolean>("mExpandAnimationRunning") ?: false

            val left = ((width - actualWidth) / 2f).coerceAtLeast(0f)
            val right = (left + actualWidth).coerceAtMost(width.toFloat())
            val top = clipTopAmount.toFloat().coerceAtLeast(0f)
            val rawBottom = if (bottomClips && !expandRunning) {
                (actualHeight - clipBottomAmount).toFloat()
            } else {
                actualHeight.toFloat()
            }
            val bottom = rawBottom.coerceAtLeast(top)
            if (bottom - top <= 1f || right - left <= 1f) {
                return@register null
            }

            val rawTopR = ext.getFieldValue<Float>("clipTopRadius") ?: 0f
            val rawBotR = ext.getFieldValue<Float>("clipBottomRadius") ?: 0f
            val topR = mapNotificationRadiusPx(ctx, rawTopR)
            val botR = mapNotificationRadiusPx(ctx, rawBotR)

            val baseFill = if (!noColorized && customColor != 0) {
                blendColor(scheme.surfaceContainerHigh, customColor, 0.24f)
            } else {
                scheme.surfaceContainerHigh
            }
            val fillColor = M3ExpressiveTokens.applySurfaceAlpha(baseFill, cfg.useTranslucentBlur)

            val rect = RectF(left, top, right, bottom)
            val maxR = min(rect.width(), rect.height()) / 2f
            val clampedTop = topR.coerceIn(0f, maxR)
            val clampedBot = botR.coerceIn(0f, maxR)
            val radii = floatArrayOf(
                clampedTop, clampedTop, clampedTop, clampedTop,
                clampedBot, clampedBot, clampedBot, clampedBot
            )

            val path = Path().apply { addRoundRect(rect, radii, Path.Direction.CW) }

            cardFillPaint.color = fillColor
            canvas.drawPath(path, cardFillPaint)

            val strokeWidth = M3ExpressiveTokens.dpToPx(ctx, 0.8f)
            cardStrokePaint.strokeWidth = strokeWidth
            cardStrokePaint.color = M3ExpressiveTokens.withAlpha(scheme.outlineVariant, 0.35f)
            canvas.drawPath(path, cardStrokePaint)

            // Preserve ColorOS zoom icon & click feedback inside card bounds
            runCatching {
                drawClickEffectMethod?.invoke(
                    ext,
                    left.toInt(),
                    top.toInt(),
                    right.toInt(),
                    bottom.toInt(),
                    canvas
                )
                calcAndDrawIconMethod?.invoke(ext, bgView, canvas)
            }
            null
        }

        val updateRadiusMethod = extClass.findMethodOrNull(
            "updateRadius",
            Float::class.javaPrimitiveType!!,
            Float::class.javaPrimitiveType!!
        )
        registry.register("notif_bg_update_radius", updateRadiusMethod) { chain ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableNotificationShade) {
                return@register chain.proceed()
            }
            val ext = chain.thisObject ?: return@register chain.proceed()
            val bgView = runCatching { getBgViewMethod?.invoke(ext) as? View }.getOrNull()
                ?: return@register chain.proceed()
            val args = chain.args.toTypedArray()
            val top = (args[0] as? Float) ?: 0f
            val bottom = (args[1] as? Float) ?: 0f
            args[0] = mapNotificationRadiusPx(bgView.context, top)
            args[1] = mapNotificationRadiusPx(bgView.context, bottom)
            chain.proceed(args)
        }
    }

    private fun hookNotificationOutline(registry: HookRegistry, cl: ClassLoader) {
        val outlineExClass = cl.findClassOrNull(
            "com.oplus.systemui.statusbar.notification.row.OplusExpandableOutlineViewExImpl"
        ) ?: return

        val getPathMethod = outlineExClass.findMethodOrNull(
            "getRoundedRectPath",
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            FloatArray::class.java,
            Path::class.java,
            Boolean::class.javaPrimitiveType!!
        )
        registry.register("notif_outline_path", getPathMethod) { chain ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableNotificationShade) {
                return@register chain.proceed()
            }
            val ext = chain.thisObject
            val ctx = ext?.getFieldValue<Context>("context")
            val left = chain.getArg(0) as Int
            val top = chain.getArg(1) as Int
            val right = chain.getArg(2) as Int
            val bottom = chain.getArg(3) as Int
            val radii = chain.getArg(4) as? FloatArray
            val path = chain.getArg(5) as? Path
            if (ctx != null && radii != null && radii.size >= 8 && path != null) {
                val mappedTop = mapNotificationRadiusPx(ctx, radii[0])
                val mappedBot = mapNotificationRadiusPx(ctx, radii[4])
                val rect = RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
                val maxR = min(rect.width(), rect.height()) / 2f
                val t = mappedTop.coerceIn(0f, maxR)
                val b = mappedBot.coerceIn(0f, maxR)
                path.reset()
                path.addRoundRect(
                    rect,
                    floatArrayOf(t, t, t, t, b, b, b, b),
                    Path.Direction.CW
                )
                return@register null
            }
            chain.proceed()
        }
    }

    private fun hookNotificationDimensions(registry: HookRegistry) {
        val getDimenPxMethod = Resources::class.java.findMethodOrNull(
            "getDimensionPixelSize",
            Int::class.javaPrimitiveType!!
        )
        registry.register("notif_res_dimen_px", getDimenPxMethod) { chain ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableNotificationShade) {
                return@register chain.proceed()
            }
            val res = chain.thisObject as Resources
            val id = chain.getArg(0) as Int
            val name = resolveResEntryName(res, id)
            val overrideDp = when (name) {
                "notification_corner_radius" -> M3ExpressiveTokens.CORNER_EXTRA_LARGE
                "notification_corner_radius_small" -> M3ExpressiveTokens.CORNER_EXTRA_SMALL
                "notification_divider_height" -> 6f
                else -> null
            }
            if (overrideDp != null) {
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    overrideDp,
                    res.displayMetrics
                ).toInt()
            } else {
                chain.proceed()
            }
        }
    }

    private fun hookNotificationTypography(registry: HookRegistry, cl: ClassLoader) {
        val headerWrapperClass = cl.findClassOrNull(
            "com.android.systemui.statusbar.notification.row.wrapper.NotificationHeaderViewWrapper"
        ) ?: return
        val rowClass = cl.findClassOrNull(
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"
        ) ?: return

        val onContentUpdated = headerWrapperClass.findMethodOrNull("onContentUpdated", rowClass)
        registry.register("notif_header_typography", onContentUpdated) { chain ->
            val result = chain.proceed()
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableNotificationShade || !cfg.enableEmphasizedType) {
                return@register result
            }
            val wrapper = chain.thisObject ?: return@register result
            val view = wrapper.getFieldValue<View>("mView") ?: return@register result
            val scheme = M3ColorScheme.from(view.context)
            val titleView = wrapper.getFieldValue<TextView>("mHeaderText")
                ?: view.findViewById<TextView>(android.R.id.title)
            titleView?.let { tv ->
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
                tv.setTextColor(scheme.onSurface)
            }
            val textId = view.resources.getIdentifier("text", "id", "android")
            val textView = if (textId != 0) view.findViewById<TextView>(textId) else null
            textView?.setTextColor(scheme.onSurfaceVariant)
            result
        }
    }

    private fun hookClearAndCloseButtons(registry: HookRegistry, cl: ClassLoader) {
        val clearAllClass = cl.findClassOrNull(
            "com.oplus.systemui.notification.clearall.OplusClearAllButton"
        )
        if (clearAllClass != null) {
            val onDraw = clearAllClass.findMethodOrNull("onDraw", Canvas::class.java)
            registry.register("notif_clear_all_draw", onDraw) { chain ->
                val view = chain.thisObject as? ImageView
                val cfg = ModuleConfig.current
                if (view != null && cfg.enabled && cfg.enableNotificationShade) {
                    val scheme = M3ColorScheme.from(view.context)
                    val morph = ensureMorphButtonDrawable(view, scheme, animate = cfg.enableSpringMorph)
                    morph.setTargetColor(
                        M3ExpressiveTokens.applySurfaceAlpha(scheme.secondaryContainer, cfg.useTranslucentBlur),
                        animate = false
                    )
                    view.imageTintList = ColorStateList.valueOf(scheme.onSecondaryContainer)
                }
                chain.proceed()
            }

            val onTouch = clearAllClass.findMethodOrNull("onTouchEvent", MotionEvent::class.java)
            registry.register("notif_clear_all_touch", onTouch) { chain ->
                val view = chain.thisObject as? View
                val ev = chain.getArg(0) as? MotionEvent
                val cfg = ModuleConfig.current
                if (view != null && ev != null && cfg.enabled && cfg.enableNotificationShade) {
                    handlePillMorphTouch(view, ev, cfg.enableSpringMorph)
                }
                chain.proceed()
            }
        }

        val closeAllClass = cl.findClassOrNull(
            "com.oplus.systemui.statusbar.notification.view.OplusCloseAllButton"
        )
        if (closeAllClass != null) {
            val draw = closeAllClass.findMethodOrNull("draw", Canvas::class.java)
            registry.register("notif_close_all_draw", draw) { chain ->
                val view = chain.thisObject as? TextView
                val cfg = ModuleConfig.current
                if (view != null && cfg.enabled && cfg.enableNotificationShade) {
                    val scheme = M3ColorScheme.from(view.context)
                    val morph = ensureMorphButtonDrawable(view, scheme, animate = cfg.enableSpringMorph)
                    morph.setTargetColor(
                        M3ExpressiveTokens.applySurfaceAlpha(scheme.secondaryContainer, cfg.useTranslucentBlur),
                        animate = false
                    )
                    view.setTextColor(scheme.onSecondaryContainer)
                    if (cfg.enableEmphasizedType) {
                        view.typeface = M3ExpressiveTokens.emphasizedTypeface(view.typeface, bold = true)
                    }
                }
                chain.proceed()
            }

            val onTouch = closeAllClass.findMethodOrNull("onTouchEvent", MotionEvent::class.java)
            registry.register("notif_close_all_touch", onTouch) { chain ->
                val view = chain.thisObject as? View
                val ev = chain.getArg(0) as? MotionEvent
                val cfg = ModuleConfig.current
                if (view != null && ev != null && cfg.enabled && cfg.enableNotificationShade) {
                    handlePillMorphTouch(view, ev, cfg.enableSpringMorph)
                }
                chain.proceed()
            }
        }
    }

    private fun hookSpotLightSuppression(registry: HookRegistry, cl: ClassLoader) {
        val spotLightClass = cl.findClassOrNull(
            "com.oplus.systemui.notification.material.NotificationSpotLightDelegate"
        ) ?: return
        val drawMethods = spotLightClass.findAllMethodsNamed("draw")
        registry.registerAll("notif_spotlight_suppress", drawMethods) { chain ->
            val cfg = ModuleConfig.current
            val targetView = chain.getArg(0) as? View
            if (cfg.enabled && cfg.enableNotificationShade && targetView != null) {
                val clsName = targetView.javaClass.name
                if (clsName.endsWith("OplusClearAllButton") || clsName.endsWith("OplusCloseAllButton")) {
                    return@registerAll null
                }
            }
            chain.proceed()
        }
    }

    private fun hookShadeScrim(registry: HookRegistry, cl: ClassLoader) {
        val scrimExClass = cl.findClassOrNull("com.oplus.systemui.scrim.ScrimViewExImp") ?: return
        val setColor = scrimExClass.findMethodOrNull(
            "setColor",
            Int::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!
        )
        registry.register("notif_scrim_color", setColor) { chain ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableNotificationShade || !cfg.enableScrimTint) {
                return@register chain.proceed()
            }
            val scrimEx = chain.thisObject ?: return@register chain.proceed()
            val ctx = scrimEx.getFieldValue<Context>("context")
                ?: scrimEx.getFieldValue<Context>("mContext")
                ?: return@register chain.proceed()

            val args = chain.args.toTypedArray()
            val originalColor = args[0] as Int
            val alpha = Color.alpha(originalColor)
            if (alpha > 0) {
                val scheme = M3ColorScheme.from(ctx)
                val baseSurface = if (scheme.isNight) scheme.surfaceDim else scheme.surfaceContainerLowest
                val tinted = blendColor(originalColor, baseSurface, 0.45f)
                args[0] = Color.argb(alpha, Color.red(tinted), Color.green(tinted), Color.blue(tinted))
            }
            chain.proceed(args)
        }
    }

    private fun ensureMorphButtonDrawable(
        view: View,
        scheme: M3ColorScheme,
        animate: Boolean
    ): ExpressiveMorphDrawable {
        val existing = morphDrawables[view]
        if (existing != null && view.background === existing) {
            existing.setStateLayerColor(M3ExpressiveTokens.withAlpha(scheme.onSecondaryContainer, 0.10f))
            return existing
        }
        val drawable = existing ?: ExpressiveMorphDrawable(
            initialColor = scheme.secondaryContainer,
            initialRadiusPx = (min(view.width, view.height) / 2f).coerceAtLeast(
                M3ExpressiveTokens.dpToPx(view.context, M3ExpressiveTokens.CORNER_LARGE_INCREASED)
            )
        ).apply {
            setTargetCornerRadius(
                topPx = M3ExpressiveTokens.dpToPx(view.context, M3ExpressiveTokens.CORNER_LARGE_INCREASED),
                topFull = true,
                animate = animate
            )
        }
        drawable.setStateLayerColor(M3ExpressiveTokens.withAlpha(scheme.onSecondaryContainer, 0.10f))
        morphDrawables[view] = drawable
        view.clipToOutline = false
        view.background = drawable
        return drawable
    }

    private fun handlePillMorphTouch(view: View, event: MotionEvent, animate: Boolean) {
        val drawable = morphDrawables[view] ?: return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                drawable.setPressedLayer(true)
                val pressedPx = M3ExpressiveTokens.dpToPx(view.context, M3ExpressiveTokens.CORNER_MEDIUM)
                drawable.setTargetCornerRadius(
                    topPx = pressedPx,
                    topFull = false,
                    animate = animate,
                    spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                )
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                drawable.setPressedLayer(false)
                drawable.setTargetCornerRadius(
                    topPx = M3ExpressiveTokens.dpToPx(view.context, M3ExpressiveTokens.CORNER_LARGE_INCREASED),
                    topFull = true,
                    animate = animate,
                    spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                )
            }
        }
    }

    private fun mapNotificationRadiusPx(context: Context, currentPx: Float): Float {
        if (currentPx <= 0.5f) return 0f
        val smallThresholdPx = M3ExpressiveTokens.dpToPx(context, 7f)
        return if (currentPx <= smallThresholdPx) {
            M3ExpressiveTokens.dpToPx(context, M3ExpressiveTokens.CORNER_EXTRA_SMALL)
        } else {
            M3ExpressiveTokens.dpToPx(context, M3ExpressiveTokens.CORNER_EXTRA_LARGE)
        }
    }

    private fun extractNotificationColor(ext: Any): Int {
        val entry = ext.getFieldValue<Any>("entry") ?: return 0
        val sbn = runCatching {
            entry.javaClass.findMethodOrNull("getSbn")?.invoke(entry) as? StatusBarNotification
        }.getOrNull() ?: return 0
        return sbn.notification?.color ?: 0
    }

    private fun resolveResEntryName(res: Resources, id: Int): String {
        if (id == 0) return ""
        return resNameCache.computeIfAbsent(id) {
            runCatching { res.getResourceEntryName(it) }.getOrDefault("")
        }
    }

    private fun blendColor(from: Int, to: Int, ratio: Float): Int {
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * ratio).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(from), r, g, b)
    }
}
