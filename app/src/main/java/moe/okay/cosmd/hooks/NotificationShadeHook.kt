package moe.okay.cosmd.hooks

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.service.notification.StatusBarNotification
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
import kotlin.math.roundToInt

/**
 * Transforms ColorOS 17 notification cards, grouping corners, clear/close buttons,
 * notification typography/contrast, and shade scrim into Material 3 Expressive style.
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
        hookNotificationColorUtil(registry, cl)
        hookNotificationMaterialColor(registry, cl)
        hookNotificationTypographyAndContrast(registry, cl)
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
            val origDrawable = chain.getArg(1) as? Drawable
            val bgView = runCatching { getBgViewMethod?.invoke(ext) as? View }.getOrNull()
                ?: return@register chain.proceed()

            // Leave colorized / media / custom rows to native rendering so foreground & background contrast never clash
            val noColorized = runCatching { (noColorizedMethod?.invoke(ext) as? Boolean) ?: true }
                .getOrDefault(true)
            val parentName = bgView.parent?.javaClass?.name ?: ""
            if (!noColorized || parentName.endsWith("OplusCustomRow")) {
                return@register chain.proceed()
            }

            runCatching {
                val listener = getOnDrawListenerMethod?.invoke(ext)
                listener?.javaClass?.findMethodOrNull("invoke")?.invoke(listener)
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

            // M3 Card surface: bright surfaceContainerLow in Light mode, surfaceContainerHigh in Dark mode
            val baseFill = if (scheme.isNight) scheme.surfaceContainerHigh else scheme.surfaceContainerLow
            val fillWithBlurPref = M3ExpressiveTokens.applySurfaceAlpha(baseFill, cfg.useTranslucentBlur)
            val drawableAlpha = origDrawable?.alpha ?: 255
            val finalAlpha = ((Color.alpha(fillWithBlurPref) * drawableAlpha) / 255f).roundToInt().coerceIn(0, 255)
            val finalFill = Color.argb(
                finalAlpha,
                Color.red(fillWithBlurPref),
                Color.green(fillWithBlurPref),
                Color.blue(fillWithBlurPref)
            )

            val rect = RectF(left, top, right, bottom)
            val maxR = min(rect.width(), rect.height()) / 2f
            val clampedTop = topR.coerceIn(0f, maxR)
            val clampedBot = botR.coerceIn(0f, maxR)
            val radii = floatArrayOf(
                clampedTop, clampedTop, clampedTop, clampedTop,
                clampedBot, clampedBot, clampedBot, clampedBot
            )

            val path = Path().apply { addRoundRect(rect, radii, Path.Direction.CW) }

            cardFillPaint.color = finalFill
            canvas.drawPath(path, cardFillPaint)

            val strokeWidth = M3ExpressiveTokens.dpToPx(ctx, 0.8f)
            cardStrokePaint.strokeWidth = strokeWidth
            val strokeAlpha = ((255 * 0.35f * drawableAlpha) / 255f).roundToInt().coerceIn(0, 255)
            cardStrokePaint.color = Color.argb(
                strokeAlpha,
                Color.red(scheme.outlineVariant),
                Color.green(scheme.outlineVariant),
                Color.blue(scheme.outlineVariant)
            )
            canvas.drawPath(path, cardStrokePaint)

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

    private fun hookNotificationColorUtil(registry: HookRegistry, cl: ClassLoader) {
        val colorUtilClass = cl.findClassOrNull(
            "com.oplus.systemui.notification.utlils.NotificationColorUtil"
        ) ?: return

        val primaryMethods = listOfNotNull(
            colorUtilClass.findMethodOrNull("getCouiColorPrimaryNeutral", Context::class.java),
            colorUtilClass.findMethodOrNull("getCouiColorLabelPrimary", Context::class.java)
        )
        registry.registerAll("notif_color_util_primary", primaryMethods) { chain ->
            val cfg = ModuleConfig.current
            val ctx = chain.getArg(0) as? Context
            if (cfg.enabled && cfg.enableNotificationShade && ctx != null) {
                M3ColorScheme.from(ctx).onSurface
            } else {
                chain.proceed()
            }
        }

        val secondaryMethods = listOfNotNull(
            colorUtilClass.findMethodOrNull("getCouiColorSecondaryNeutral", Context::class.java),
            colorUtilClass.findMethodOrNull("getCouiColorLabelSecondary", Context::class.java)
        )
        registry.registerAll("notif_color_util_secondary", secondaryMethods) { chain ->
            val cfg = ModuleConfig.current
            val ctx = chain.getArg(0) as? Context
            if (cfg.enabled && cfg.enableNotificationShade && ctx != null) {
                M3ColorScheme.from(ctx).onSurfaceVariant
            } else {
                chain.proceed()
            }
        }
    }

    private fun hookNotificationMaterialColor(registry: HookRegistry, cl: ClassLoader) {
        val matColorClass = cl.findClassOrNull(
            "com.oplus.systemui.notification.row.material.NotificationMaterialColorExImpl"
        )
        val companionClass = cl.findClassOrNull(
            "com.oplus.systemui.notification.row.material.NotificationMaterialColorExImpl\$Companion"
        )
        val modeEnumClass = cl.findClassOrNull(
            "com.oplus.systemui.notification.row.material.MaterialColorMode"
        )
        val rowClass = cl.findClassOrNull(
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"
        )

        val resolveTargetNormalMode = { ctx: Context, enumCls: Class<*> ->
            val targetName = if (M3ColorScheme.from(ctx).isNight) "NORMAL_DARK" else "NORMAL_LIGHT"
            runCatching { enumCls.findFieldOrNull(targetName)?.get(null) }.getOrNull()
        }

        val isSupportedMethods = listOfNotNull(
            matColorClass?.findMethodOrNull("isSupported", Context::class.java),
            companionClass?.findMethodOrNull("isSupported", Context::class.java)
        )
        registry.registerAll("notif_material_supported", isSupportedMethods) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableNotificationShade) false else chain.proceed()
        }

        if (matColorClass != null && rowClass != null) {
            registry.register(
                "notif_material_row_mode",
                matColorClass.findMethodOrNull("getColorModeForRow", rowClass)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableNotificationShade) return@register res
                val enumRes = res as? Enum<*> ?: return@register res
                if (enumRes.name == "MATERIAL") {
                    val rowView = chain.getArg(0) as? View
                    val ctx = rowView?.context
                        ?: chain.thisObject?.getFieldValue<Context>("context")
                        ?: return@register res
                    resolveTargetNormalMode(ctx, enumRes.javaClass) ?: res
                } else {
                    res
                }
            }
        }

        val applierClass = cl.findClassOrNull(
            "com.oplus.systemui.notification.row.material.MaterialColorApplier"
        )
        if (applierClass != null && rowClass != null && modeEnumClass != null) {
            registry.register(
                "notif_material_apply_mode",
                applierClass.findMethodOrNull("applyColorMode", Context::class.java, rowClass, modeEnumClass)
            ) { chain ->
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableNotificationShade) {
                    return@register chain.proceed()
                }
                val ctx = chain.getArg(0) as? Context
                val row = chain.getArg(1) as? View
                val mode = chain.getArg(2) as? Enum<*>
                val res = if (mode?.name == "MATERIAL" && ctx != null) {
                    val swapped = resolveTargetNormalMode(ctx, mode.javaClass)
                    if (swapped != null) {
                        val args = chain.args.toTypedArray()
                        args[2] = swapped
                        chain.proceed(args)
                    } else {
                        chain.proceed()
                    }
                } else {
                    chain.proceed()
                }
                if (row != null && !isRowColorizedOrCustom(row)) {
                    applyM3ContrastToRowTree(row, cfg)
                }
                res
            }
        }
    }

    private fun hookNotificationTypographyAndContrast(registry: HookRegistry, cl: ClassLoader) {
        val rowClass = cl.findClassOrNull(
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"
        ) ?: return
        val customWrapperClass = cl.findClassOrNull(
            "com.android.systemui.statusbar.notification.row.wrapper.NotificationDecoratedCustomViewWrapper"
        )
        val hasCustomViewMethod = customWrapperClass?.findMethodOrNull("hasCustomView", View::class.java)

        val headerWrapperClass = cl.findClassOrNull(
            "com.android.systemui.statusbar.notification.row.wrapper.NotificationHeaderViewWrapper"
        )
        if (headerWrapperClass != null) {
            registry.register(
                "notif_header_typography",
                headerWrapperClass.findMethodOrNull("onContentUpdated", rowClass)
            ) { chain ->
                val result = chain.proceed()
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableNotificationShade) return@register result
                val wrapper = chain.thisObject ?: return@register result
                val row = chain.getArg(0)
                applyM3TextContrastToWrapper(wrapper, row, cfg, hasCustomViewMethod)
                result
            }
        }

        val templateWrapperClass = cl.findClassOrNull(
            "com.android.systemui.statusbar.notification.row.wrapper.NotificationTemplateViewWrapper"
        )
        if (templateWrapperClass != null) {
            registry.register(
                "notif_template_typography",
                templateWrapperClass.findMethodOrNull("onContentUpdated", rowClass)
            ) { chain ->
                val result = chain.proceed()
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableNotificationShade) return@register result
                val wrapper = chain.thisObject ?: return@register result
                val row = chain.getArg(0)
                applyM3TextContrastToWrapper(wrapper, row, cfg, hasCustomViewMethod)
                result
            }
        }

        val bigTextExClass = cl.findClassOrNull(
            "com.oplus.systemui.statusbar.notification.row.wrapper.OplusNotificationBigTextTemplateViewWrapperExImpl"
        )
        if (bigTextExClass != null) {
            registry.register(
                "notif_bigtext_contrast",
                bigTextExClass.findMethodOrNull("resolveTitleAndText")
            ) { chain ->
                val result = chain.proceed()
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableNotificationShade) return@register result
                val ex = chain.thisObject ?: return@register result
                val baseWrapper = runCatching {
                    ex.javaClass.findMethodOrNull("getBase")?.invoke(ex)
                }.getOrNull() ?: return@register result
                val row = baseWrapper.getFieldValue<Any>("mRow")
                applyM3TextContrastToWrapper(baseWrapper, row, cfg, hasCustomViewMethod)
                result
            }
        }
    }

    private fun applyM3TextContrastToWrapper(
        wrapper: Any,
        row: Any?,
        cfg: ModuleConfig,
        hasCustomViewMethod: java.lang.reflect.Method?
    ) {
        val view = wrapper.getFieldValue<View>("mView") ?: return
        val wrapperCls = wrapper.javaClass.name
        if (wrapperCls.contains("CustomView") || wrapperCls.contains("MediaTemplate")) {
            return
        }
        val hasCustom = runCatching {
            (hasCustomViewMethod?.invoke(null, view) as? Boolean) ?: false
        }.getOrDefault(false)
        if (hasCustom) return
        if (isRowColorizedOrCustom(row)) return

        val ctx = view.context
        val scheme = M3ColorScheme.from(ctx)
        val primaryColor = scheme.onSurface
        val secondaryColor = scheme.onSurfaceVariant

        // Primary foreground texts
        val titleView = wrapper.getFieldValue<TextView>("mTitle")
            ?: view.findViewById<TextView>(android.R.id.title)
        titleView?.let { tv ->
            tv.setTextColor(primaryColor)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
            }
        }
        wrapper.getFieldValue<TextView>("mHeaderText")?.setTextColor(primaryColor)
        wrapper.getFieldValue<TextView>("mAppNameText")?.setTextColor(primaryColor)
        wrapper.getFieldValue<TextView>("mAltTitle")?.let { tv ->
            tv.setTextColor(primaryColor)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
            }
        }

        // Secondary foreground texts
        wrapper.getFieldValue<TextView>("mText")?.setTextColor(secondaryColor)

        val res = view.resources
        val primaryNames = arrayOf("title", "app_name_text", "header_text", "conversation_text", "inbox_sender")
        for (name in primaryNames) {
            val id = res.getIdentifier(name, "id", "android")
            if (id != 0) {
                (view.findViewById<View>(id) as? TextView)?.let { tv ->
                    tv.setTextColor(primaryColor)
                    if (cfg.enableEmphasizedType && name == "title") {
                        tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
                    }
                }
            }
        }

        val secondaryNames = arrayOf(
            "text", "big_text", "time", "chronometer", "header_text_secondary",
            "header_text_divider", "time_divider",
            "inbox_text0", "inbox_text1", "inbox_text2", "inbox_text3",
            "inbox_text4", "inbox_text5", "inbox_text6"
        )
        for (name in secondaryNames) {
            val id = res.getIdentifier(name, "id", "android")
            if (id != 0) {
                (view.findViewById<View>(id) as? TextView)?.setTextColor(secondaryColor)
            }
        }

        // Action buttons & messaging subtrees
        val actionsId = res.getIdentifier("actions", "id", "android")
        if (actionsId != 0) {
            styleActionButtons(view.findViewById(actionsId), scheme.primary, cfg.enableEmphasizedType)
        }
        val expandBtnId = res.getIdentifier("expand_button", "id", "android")
        if (expandBtnId != 0) {
            styleExpandButton(view.findViewById(expandBtnId), scheme)
        }
        applyM3ContrastToRowTree(view, cfg)
    }

    private fun applyM3ContrastToRowTree(root: View, cfg: ModuleConfig) {
        val scheme = M3ColorScheme.from(root.context)
        val cardBg = if (scheme.isNight) scheme.surfaceContainerHigh else scheme.surfaceContainerLow
        val cardLum = Color.luminance(cardBg)
        val res = root.resources
        val titleId = android.R.id.title
        val text1Id = android.R.id.text1
        val text2Id = android.R.id.text2
        val secondaryIds = hashSetOf(text1Id, text2Id).apply {
            arrayOf(
                "text", "big_text", "time", "chronometer", "header_text_secondary",
                "header_text_divider", "time_divider",
                "inbox_text0", "inbox_text1", "inbox_text2", "inbox_text3",
                "inbox_text4", "inbox_text5", "inbox_text6"
            ).forEach { name ->
                val id = res.getIdentifier(name, "id", "android")
                if (id != 0) add(id)
            }
        }
        val primaryIds = hashSetOf(titleId).apply {
            arrayOf("title", "app_name_text", "header_text", "conversation_text", "inbox_sender").forEach { name ->
                val id = res.getIdentifier(name, "id", "android")
                if (id != 0) add(id)
            }
        }

        fun walk(v: View) {
            val clsName = v.javaClass.name
            if (clsName.contains("RemoteInputView") ||
                clsName.endsWith("NotificationBackgroundView") ||
                clsName.contains("OplusCustomRow") ||
                clsName.contains("MediaTemplate")
            ) {
                return
            }
            if (clsName.endsWith("NotificationExpandButton")) {
                styleExpandButton(v, scheme)
                return
            }
            when (v) {
                is Button -> {
                    v.setTextColor(scheme.primary)
                    if (cfg.enableEmphasizedType) {
                        v.typeface = M3ExpressiveTokens.emphasizedTypeface(v.typeface, bold = true)
                    }
                }
                is TextView -> {
                    when {
                        clsName.contains("DateTimeView") || secondaryIds.contains(v.id) -> {
                            v.setTextColor(scheme.onSurfaceVariant)
                        }
                        primaryIds.contains(v.id) -> {
                            v.setTextColor(scheme.onSurface)
                            if (cfg.enableEmphasizedType && v.id == titleId) {
                                v.typeface = M3ExpressiveTokens.emphasizedTypeface(v.typeface, bold = true)
                            }
                        }
                        else -> {
                            val lumDiff = abs(Color.luminance(v.currentTextColor) - cardLum)
                            if (lumDiff < 0.35f) {
                                val scaledSp = v.textSize / v.resources.displayMetrics.scaledDensity
                                v.setTextColor(if (scaledSp <= 13f) scheme.onSurfaceVariant else scheme.onSurface)
                            }
                        }
                    }
                }
                is ViewGroup -> {
                    for (i in 0 until v.childCount) {
                        walk(v.getChildAt(i))
                    }
                }
            }
        }

        walk(root)
    }

    private fun styleActionButtons(view: View?, accentColor: Int, emphasized: Boolean) {
        if (view == null) return
        when (view) {
            is Button -> {
                view.setTextColor(accentColor)
                if (emphasized) {
                    view.typeface = M3ExpressiveTokens.emphasizedTypeface(view.typeface, bold = true)
                }
            }
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    styleActionButtons(view.getChildAt(i), accentColor, emphasized)
                }
            }
        }
    }

    private fun styleExpandButton(view: View?, scheme: M3ColorScheme) {
        if (view == null) return
        when (view) {
            is TextView -> view.setTextColor(scheme.onSurfaceVariant)
            is ImageView -> {
                view.imageTintList = ColorStateList.valueOf(scheme.onSurfaceVariant)
                view.setColorFilter(scheme.onSurfaceVariant, PorterDuff.Mode.SRC_IN)
            }
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    styleExpandButton(view.getChildAt(i), scheme)
                }
            }
        }
    }

    private fun isRowColorizedOrCustom(row: Any?): Boolean {
        if (row == null) return false
        if (row.javaClass.name.endsWith("OplusCustomRow")) return true
        val entry = runCatching {
            row.javaClass.findMethodOrNull("getEntry")?.invoke(row)
        }.getOrNull() ?: return false
        val sbn = runCatching {
            entry.javaClass.findMethodOrNull("getSbn")?.invoke(entry) as? StatusBarNotification
        }.getOrNull() ?: return false
        val notif = sbn.notification ?: return false
        val isColorized = (runCatching {
            notif.javaClass.findMethodOrNull("isColorized")?.invoke(notif) as? Boolean
        }.getOrNull() == true) || notif.extras?.getBoolean(android.app.Notification.EXTRA_COLORIZED, false) == true
        @Suppress("DEPRECATION")
        return isColorized || notif.contentView != null || notif.bigContentView != null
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
