package moe.okay.cosmd.hooks

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.TextView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.theme.ExpressiveMorphDrawable
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import java.util.WeakHashMap

/**
 * Transforms ColorOS 17 Control Center secondary/detail dialogs (WLAN, Bluetooth, DND,
 * Media Detail, Media Output, Privacy, User, Flashlight, Scenario) into Material 3 Expressive.
 */
object QsDetailHook {

    private val detailMorphs = WeakHashMap<View, ExpressiveMorphDrawable>()
    private var sysUiClassLoader: ClassLoader? = null

    fun install(registry: HookRegistry, cl: ClassLoader) {
        sysUiClassLoader = cl
        hookUnifiedDialogBackgrounds(registry, cl)
        hookExpressiveHeaderSwitch(registry, cl)
        hookOplusQsDetail(registry, cl)
        hookSplitDetailContainerBinder(registry, cl)
        hookDetailItemsAdapter(registry, cl)
        hookMediaDetailDialog(registry, cl)
        hookMediaOutputAdapter(registry, cl)
        hookTransitionLaunchRadii(registry, cl)
        registry.logInfo("QsDetailHook installed")
    }

    private fun buildDetailSurfaceDrawable(
        ctx: Context,
        cfg: ModuleConfig,
        cornerDp: Float = M3ExpressiveTokens.CORNER_EXTRA_LARGE
    ): GradientDrawable {
        val scheme = M3ColorScheme.from(ctx)
        val fill = M3ExpressiveTokens.applySurfaceAlpha(scheme.surfaceContainerHigh, cfg.useTranslucentBlur)
        val radiusPx = M3ExpressiveTokens.dpToPx(ctx, cornerDp)
        val strokePx = M3ExpressiveTokens.dpToPxInt(ctx, 1f).coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fill)
            setStroke(strokePx, M3ExpressiveTokens.withAlpha(scheme.outlineVariant, 0.40f))
        }
    }

    private fun ensureDetailSurfaceDrawable(
        view: View,
        cfg: ModuleConfig,
        cornerDp: Float = M3ExpressiveTokens.CORNER_EXTRA_LARGE
    ) {
        val ctx = view.context
        val surface = buildDetailSurfaceDrawable(ctx, cfg, cornerDp)
        val existingBg = view.background
        if (existingBg != null && existingBg.javaClass.name.endsWith("TileDrawableWrapper")) {
            runCatching {
                existingBg.javaClass.findMethodOrNull("setDrawable", Drawable::class.java)
                    ?.invoke(existingBg, surface)
            }.onFailure {
                view.background = surface
            }
            val cl = sysUiClassLoader ?: existingBg.javaClass.classLoader
            val roundRectProviderCls = cl?.findClassOrNull(
                "com.oplusos.systemui.common.outline.RoundRectOutlineProvider"
            )
            val cornerOutlineCls = cl?.findClassOrNull(
                "com.oplusos.systemui.common.outline.CornerOutlineProvider"
            )
            val provider = roundRectProviderCls?.findConstructorOrNull(
                Float::class.javaPrimitiveType!!,
                Float::class.javaObjectType
            )?.let { ctor ->
                runCatching { ctor.newInstance(M3ExpressiveTokens.dpToPx(ctx, cornerDp), null) }.getOrNull()
            }
            if (provider != null && cornerOutlineCls != null) {
                runCatching {
                    existingBg.javaClass.findMethodOrNull("setPathProvider", cornerOutlineCls)
                        ?.invoke(existingBg, provider)
                }
            }
        } else {
            view.background = surface
        }
    }

    // -------------------------------------------------------------------------
    // Unified Detail Dialog Blur & Background Providers
    // -------------------------------------------------------------------------

    private fun hookUnifiedDialogBackgrounds(registry: HookRegistry, cl: ClassLoader) {
        val builderKtClass = cl.findClassOrNull("com.oplus.systemui.qs.base.res.model.QSDrawableBuilderKt")
        val builderClass = cl.findClassOrNull("com.oplus.systemui.qs.base.res.model.QSDrawableBuilder")
        if (builderKtClass != null && builderClass != null) {
            registry.register(
                "qs_detail_dialog_build",
                builderKtClass.findMethodOrNull(
                    "dialogBuild",
                    builderClass,
                    View::class.java,
                    Boolean::class.javaPrimitiveType!!
                )
            ) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.getArg(1) as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    buildDetailSurfaceDrawable(view.context, cfg)
                } else {
                    chain.proceed()
                }
            }
        }

        val bgUtilsClass = cl.findClassOrNull("com.oplus.systemui.qs.detail.utils.QsDetailBackgroundUtils")
        if (bgUtilsClass != null) {
            registry.register(
                "qs_detail_support_blur_mix",
                bgUtilsClass.findMethodOrNull("isSupportBlurMix", Context::class.java)
            ) { chain ->
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableControlCenter && !cfg.useTranslucentBlur) {
                    false
                } else {
                    chain.proceed()
                }
            }

            registry.register(
                "qs_detail_provide_blur_4",
                bgUtilsClass.findMethodOrNull(
                    "provideBlurBackground",
                    View::class.java,
                    Drawable::class.java,
                    Float::class.javaObjectType,
                    Boolean::class.javaPrimitiveType!!
                )
            ) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.getArg(0) as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    buildDetailSurfaceDrawable(view.context, cfg)
                } else {
                    chain.proceed()
                }
            }

            registry.register(
                "qs_detail_provide_blur_1",
                bgUtilsClass.findMethodOrNull("provideBlurBackground", View::class.java)
            ) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.getArg(0) as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    buildDetailSurfaceDrawable(view.context, cfg)
                } else {
                    chain.proceed()
                }
            }
        }

        val dialogBlurExClass = cl.findClassOrNull(
            "com.oplus.systemui.common.dialog.OplusQsDialogBlurBackgroundExImp"
        )
        if (dialogBlurExClass != null) {
            registry.register(
                "qs_dialog_blur_ex_provide",
                dialogBlurExClass.findMethodOrNull(
                    "provideBlurBackground",
                    View::class.java,
                    Drawable::class.java,
                    Int::class.javaObjectType,
                    Float::class.javaObjectType
                )
            ) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.getArg(0) as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    buildDetailSurfaceDrawable(view.context, cfg)
                } else {
                    chain.proceed()
                }
            }

            registry.register(
                "qs_dialog_privacy_ex_provide",
                dialogBlurExClass.findMethodOrNull(
                    "providePrivacyBackground",
                    View::class.java,
                    Drawable::class.java
                )
            ) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.getArg(0) as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter) {
                    buildDetailSurfaceDrawable(view.context, cfg)
                } else {
                    chain.proceed()
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // M3 Expressive Header Switch (COUISwitch tagged in QS Detail dialogs)
    // -------------------------------------------------------------------------

    private fun hookExpressiveHeaderSwitch(registry: HookRegistry, cl: ClassLoader) {
        val switchClass = cl.findClassOrNull("com.coui.appcompat.couiswitch.COUISwitch") ?: return
        registry.register(
            "qs_detail_coui_switch_draw",
            switchClass.findMethodOrNull("onDraw", Canvas::class.java)
        ) { chain ->
            val cfg = ModuleConfig.current
            val sw = chain.thisObject as? View
            val canvas = chain.getArg(0) as? Canvas
            if (sw != null && canvas != null && cfg.enabled && cfg.enableControlCenter &&
                M3DetailStyleHelper.isExpressiveSwitch(sw)
            ) {
                M3DetailStyleHelper.drawExpressiveSwitch(sw, canvas)
                return@register null
            }
            chain.proceed()
        }
    }

    // -------------------------------------------------------------------------
    // OplusQSDetail (Classic & Shared Dialog Frame)
    // -------------------------------------------------------------------------

    private fun hookOplusQsDetail(registry: HookRegistry, cl: ClassLoader) {
        val detailClass = cl.findClassOrNull("com.oplus.systemui.qs.detail.OplusQSDetail") ?: return
        val adapterClass = cl.findClassOrNull("com.android.systemui.plugins.qs.DetailAdapter")

        registry.register("qs_detail_update_bg", detailClass.findMethodOrNull("updateBackground")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val detail = chain.thisObject as? View
            if (detail != null && cfg.enabled && cfg.enableControlCenter) {
                val frame = detail.getFieldValue<View>("mDetailFrame") ?: detail
                ensureDetailSurfaceDrawable(frame, cfg)
                detail.setFieldValue("mBlurProxy", null)
            }
            res
        }

        registry.register("qs_detail_inflate", detailClass.findMethodOrNull("onFinishInflate")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val detail = chain.thisObject as? View
            if (detail != null && cfg.enabled && cfg.enableControlCenter) {
                styleOplusQsDetailChrome(detail, cfg)
            }
            res
        }

        if (adapterClass != null) {
            registry.register(
                "qs_detail_setup_header",
                detailClass.findMethodOrNull("setupDetailHeader", adapterClass)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val detail = chain.thisObject as? View
                if (detail != null && cfg.enabled && cfg.enableControlCenter) {
                    styleOplusQsDetailChrome(detail, cfg)
                }
                res
            }
            registry.register(
                "qs_detail_setup_footer",
                detailClass.findMethodOrNull("setupDetailFooter", adapterClass)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val detail = chain.thisObject as? View
                if (detail != null && cfg.enabled && cfg.enableControlCenter) {
                    styleOplusQsDetailChrome(detail, cfg)
                }
                res
            }
        }
    }

    private fun styleOplusQsDetailChrome(detail: View, cfg: ModuleConfig) {
        val scheme = M3ColorScheme.from(detail.context)
        detail.getFieldValue<TextView>("mQsDetailHeaderTitle")?.let { tv ->
            tv.setTextColor(scheme.onSurface)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
            }
        }
        detail.getFieldValue<View>("mQsDetailHeaderSwitch")?.let { sw ->
            M3DetailStyleHelper.tagExpressiveSwitch(sw)
            sw.invalidate()
        }
        detail.getFieldValue<View>("mButtonDivider")?.let { div ->
            div.setBackgroundColor(Color.TRANSPARENT)
            div.alpha = 0f
        }
        detail.getFieldValue<TextView>("mDetailSettingsButton")?.let { tv ->
            M3DetailStyleHelper.styleTonalPillButton(
                button = tv,
                cfg = cfg,
                scheme = scheme,
                isFooterButton = true
            )
        }
        detail.getFieldValue<TextView>("mDetailHintTextView")?.setTextColor(scheme.onSurfaceVariant)
    }

    // -------------------------------------------------------------------------
    // Split Control Center Detail Binder (WLAN, Bluetooth, DND, etc.)
    // -------------------------------------------------------------------------

    private fun hookSplitDetailContainerBinder(registry: HookRegistry, cl: ClassLoader) {
        val binderClass = cl.findClassOrNull("com.oplus.systemui.qs.detail.binder.QSDetailContainerBinder")
        if (binderClass != null) {
            registry.registerAll("qs_sep_detail_binder", binderClass.findAllMethodsNamed("bind")) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val root = chain.getArg(0) as? View
                if (root != null && cfg.enabled && cfg.enableControlCenter) {
                    root.post { styleSplitDetailChrome(root, cfg) }
                }
                res
            }
        }

        val headerTitleCollector = cl.findClassOrNull(
            "com.oplus.systemui.qs.detail.binder.QSDetailHeaderBinder\$collectTitleState\$2"
        )
        if (headerTitleCollector != null) {
            registry.registerAll("qs_sep_detail_header_title", headerTitleCollector.findAllMethodsNamed("emit")) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val tv = chain.thisObject?.getFieldValue<TextView>("\$headerTitle")
                if (tv != null && cfg.enabled && cfg.enableControlCenter) {
                    val scheme = M3ColorScheme.from(tv.context)
                    tv.setTextColor(scheme.onSurface)
                    if (cfg.enableEmphasizedType) {
                        tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
                    }
                }
                res
            }
        }

        val footerBtnCollector = cl.findClassOrNull(
            "com.oplus.systemui.qs.detail.binder.QSDetailFooterBinder\$collectSettingsBtnState\$3"
        )
        if (footerBtnCollector != null) {
            registry.registerAll("qs_sep_detail_footer_btn", footerBtnCollector.findAllMethodsNamed("emit")) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val collector = chain.thisObject
                val target = collector?.getFieldValue<View>("\$settingsButton")
                if (target != null && cfg.enabled && cfg.enableControlCenter) {
                    val classId = collector.getFieldValue<Int>("\$r8\$classId") ?: 0
                    val scheme = M3ColorScheme.from(target.context)
                    if (classId == 0 && target is TextView) {
                        M3DetailStyleHelper.styleTonalPillButton(
                            button = target,
                            cfg = cfg,
                            scheme = scheme,
                            isFooterButton = true
                        )
                    } else if (classId == 2) {
                        target.setBackgroundColor(Color.TRANSPARENT)
                        target.alpha = 0f
                    }
                }
                res
            }
        }
    }

    private fun styleSplitDetailChrome(root: View, cfg: ModuleConfig) {
        val ctx = root.context
        val scheme = M3ColorScheme.from(ctx)
        val res = root.resources
        val pkg = ctx.packageName

        val containerId = res.getIdentifier("detail_container", "id", pkg)
        val container = (if (containerId != 0) root.findViewById<View>(containerId) else null) ?: root
        ensureDetailSurfaceDrawable(container, cfg)

        container.findViewById<TextView>(android.R.id.title)?.let { tv ->
            tv.setTextColor(scheme.onSurface)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
            }
        }

        val switchId = res.getIdentifier("detail_switch", "id", pkg)
        if (switchId != 0) {
            container.findViewById<View>(switchId)?.let { sw ->
                M3DetailStyleHelper.tagExpressiveSwitch(sw)
                sw.invalidate()
            }
        }

        val dividerId = res.getIdentifier("qs_detail_button_divider", "id", pkg)
        if (dividerId != 0) {
            container.findViewById<View>(dividerId)?.let { div ->
                div.setBackgroundColor(Color.TRANSPARENT)
                div.alpha = 0f
            }
        }

        container.findViewById<TextView>(android.R.id.button2)?.let { tv ->
            M3DetailStyleHelper.styleTonalPillButton(
                button = tv,
                cfg = cfg,
                scheme = scheme,
                isFooterButton = true
            )
        }

        val hintId = res.getIdentifier("detail_hint_textview", "id", pkg)
        if (hintId != 0) {
            container.findViewById<TextView>(hintId)?.setTextColor(scheme.onSurfaceVariant)
        }
    }

    // -------------------------------------------------------------------------
    // Detail List Items (WLAN / BT / ScreenRecord / Screenshot items)
    // -------------------------------------------------------------------------

    private fun hookDetailItemsAdapter(registry: HookRegistry, cl: ClassLoader) {
        val baseHolderClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.dialog.OplusQSDetailItems\$BaseHolder"
        )
        if (baseHolderClass != null) {
            registry.register(
                "qs_detail_items_no_divider",
                baseHolderClass.findMethodOrNull("drawDivider")
            ) { chain ->
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableControlCenter) {
                    false
                } else {
                    chain.proceed()
                }
            }
        }

        val adapterClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.base.dialog.OplusQSDetailItems\$Adapter"
        ) ?: return
        registry.registerAll("qs_detail_items_bind", adapterClass.findAllMethodsNamed("onBindViewHolder")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableControlCenter) return@registerAll res
            val holder = chain.getArg(0) ?: return@registerAll res
            val itemView = holder.getFieldValue<View>("itemView") ?: return@registerAll res
            val holderName = holder.javaClass.name
            styleDetailItemHolder(itemView, holder, holderName, cfg)
            res
        }
    }

    private fun styleDetailItemHolder(itemView: View, holder: Any, holderName: String, cfg: ModuleConfig) {
        val ctx = itemView.context
        val scheme = M3ColorScheme.from(ctx)
        val res = itemView.resources
        val pkg = ctx.packageName

        if (holderName.endsWith("TitleHolder") || holderName.endsWith("TitleWithRefreshHolder")) {
            val titleTv = holder.getFieldValue<TextView>("mTitleView")
            val refreshTv = holder.getFieldValue<TextView>("mRefreshView")
            titleTv?.let { tv ->
                tv.setTextColor(scheme.primary)
                if (cfg.enableEmphasizedType) {
                    tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
                }
            }
            refreshTv?.let { tv ->
                tv.setTextColor(scheme.primary)
                if (cfg.enableEmphasizedType) {
                    tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
                }
            }
            if (titleTv == null) {
                fun tintHeaderText(v: View) {
                    when (v) {
                        is TextView -> v.setTextColor(scheme.primary)
                        is ImageView -> v.imageTintList = ColorStateList.valueOf(scheme.primary)
                        is ViewGroup -> for (i in 0 until v.childCount) tintHeaderText(v.getChildAt(i))
                    }
                }
                tintHeaderText(itemView)
            }
            return
        }

        if (holderName.endsWith("TintHolder")) {
            (holder.getFieldValue<TextView>("mTitleView") ?: itemView.findViewById(android.R.id.title))
                ?.setTextColor(scheme.onSurfaceVariant)
            return
        }

        val posInGroup = holder.getFieldValue<Int>("mPositionInGroup") ?: 4
        val radio = holder.getFieldValue<RadioButton>("mRadioButton")
        val actionId = res.getIdentifier("action_btn", "id", pkg)
        val actionBtn = holder.getFieldValue<TextView>("mActionBtn")
            ?: if (actionId != 0) itemView.findViewById(actionId) else null
        val isActive = (radio?.isChecked == true) ||
            (actionBtn?.visibility == View.VISIBLE) ||
            itemView.isSelected ||
            itemView.isActivated

        M3DetailStyleHelper.styleSegmentedListCard(
            itemView = itemView,
            positionInGroup = posInGroup,
            isActive = isActive,
            cfg = cfg,
            scheme = scheme,
            applyMargins = true
        )

        val primaryTextCol = if (isActive) scheme.onPrimaryContainer else scheme.onSurface
        val secondaryTextCol = if (isActive) {
            M3ExpressiveTokens.withAlpha(scheme.onPrimaryContainer, 0.80f)
        } else {
            scheme.onSurfaceVariant
        }

        val titleView = holder.getFieldValue<TextView>("mTitle")
            ?: holder.getFieldValue<TextView>("mTitleView")
            ?: itemView.findViewById(android.R.id.title)
        titleView?.let { tv ->
            tv.setTextColor(primaryTextCol)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(
                    tv.typeface,
                    bold = isActive || holderName.contains("TitleCheck")
                )
            }
        }

        val summaryView = holder.getFieldValue<TextView>("mSummary")
            ?: itemView.findViewById(android.R.id.summary)
        summaryView?.setTextColor(secondaryTextCol)
        holder.getFieldValue<TextView>("mSecondSummary")?.setTextColor(secondaryTextCol)

        val iconView = holder.getFieldValue<ImageView>("mImageView")
            ?: holder.getFieldValue<ImageView>("mIcon")
            ?: itemView.findViewById(android.R.id.icon)
        iconView?.let { iv ->
            if (iv.imageTintList != null || isActive) {
                iv.imageTintList = ColorStateList.valueOf(
                    if (isActive) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                )
            }
        }

        val freqId = res.getIdentifier("frequency_tag", "id", pkg)
        val freqView = holder.getFieldValue<TextView>("mFrequency")
            ?: if (freqId != 0) itemView.findViewById(freqId) else null
        freqView?.let { tv ->
            M3DetailStyleHelper.styleBadgePill(tv, scheme, onActiveCard = isActive)
        }

        actionBtn?.let { btn ->
            if (btn.visibility == View.VISIBLE) {
                M3DetailStyleHelper.styleTonalPillButton(
                    button = btn,
                    cfg = cfg,
                    scheme = scheme,
                    fillColor = if (isActive) scheme.primary else scheme.secondaryContainer,
                    contentColor = if (isActive) scheme.onPrimary else scheme.onSecondaryContainer,
                    isFooterButton = false
                )
                val padH = M3ExpressiveTokens.dpToPxInt(ctx, 12f)
                val padV = M3ExpressiveTokens.dpToPxInt(ctx, 4f)
                btn.setPadding(padH, padV, padH, padV)
            }
        }

        radio?.buttonTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(scheme.primary, scheme.outline)
        )
    }

    // -------------------------------------------------------------------------
    // Expanded Media Detail Panel & "媒体切换" Output Pill
    // -------------------------------------------------------------------------

    private fun hookMediaDetailDialog(registry: HookRegistry, cl: ClassLoader) {
        val outputProxyClass = cl.findClassOrNull("com.oplus.systemui.qs.media.OutPutBackgroundProxy")
        if (outputProxyClass != null) {
            registry.register(
                "qs_media_output_proxy_bg",
                outputProxyClass.findMethodOrNull("applyBackgroundStyle")
            ) { chain ->
                val cfg = ModuleConfig.current
                val proxy = chain.thisObject
                val container = proxy?.getFieldValue<View>("containerView")
                if (container != null && cfg.enabled && cfg.enableControlCenter) {
                    styleMediaOutputPill(container, cfg)
                    return@register null
                }
                chain.proceed()
            }
        }

        val holderClass = cl.findClassOrNull(
            "com.oplus.systemui.qs.media.OplusMediaViewPagerAdapter\$OplusMediaViewHolder"
        ) ?: return

        registry.register(
            "qs_media_dialog_view_color",
            holderClass.findMethodOrNull("updateViewColor\$1")
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val holder = chain.thisObject
            if (holder != null && cfg.enabled && cfg.enableControlCenter) {
                styleMediaDialogHolder(holder, cfg)
            }
            res
        }

        registry.registerAll("qs_media_dialog_bind", holderClass.findAllMethodsNamed("bind")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val holder = chain.thisObject
            if (holder != null && cfg.enabled && cfg.enableControlCenter) {
                styleMediaDialogHolder(holder, cfg)
            }
            res
        }
    }

    private fun styleMediaOutputPill(container: View, cfg: ModuleConfig) {
        val ctx = container.context
        val scheme = M3ColorScheme.from(ctx)
        val fill = M3ExpressiveTokens.applySurfaceAlpha(scheme.secondaryContainer, cfg.useTranslucentBlur)
        val pillPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE_INCREASED)
        val morph = detailMorphs[container] ?: ExpressiveMorphDrawable(fill, pillPx).also {
            detailMorphs[container] = it
        }
        morph.setTargetColor(fill, animate = false)
        morph.setTargetCornerRadius(
            topPx = pillPx,
            bottomPx = pillPx,
            topFull = true,
            bottomFull = true,
            animate = false
        )
        container.clipToOutline = false
        container.background = morph
        M3DetailStyleHelper.attachPressMorph(
            container,
            morph,
            M3DetailStyleHelper.CornerState(pillPx, pillPx, topFull = true, bottomFull = true),
            M3ExpressiveTokens.withAlpha(scheme.onSecondaryContainer, 0.12f)
        )

        if (container is ViewGroup) {
            for (i in 0 until container.childCount) {
                when (val child = container.getChildAt(i)) {
                    is ImageView -> {
                        child.imageTintList = ColorStateList.valueOf(scheme.onSecondaryContainer)
                        child.setColorFilter(scheme.onSecondaryContainer, PorterDuff.Mode.SRC_IN)
                    }
                    is TextView -> {
                        child.setTextColor(scheme.onSecondaryContainer)
                        if (cfg.enableEmphasizedType) {
                            child.typeface = M3ExpressiveTokens.emphasizedTypeface(child.typeface, bold = true)
                        }
                    }
                }
            }
        }
    }

    private fun styleMediaDialogHolder(holder: Any, cfg: ModuleConfig) {
        val container = holder.getFieldValue<View>("mContainerView") ?: return
        val ctx = container.context
        val scheme = M3ColorScheme.from(ctx)

        ensureDetailSurfaceDrawable(container, cfg)
        holder.setFieldValue("viewBlurProxy", null)

        holder.getFieldValue<TextView>("mTitle")?.let { tv ->
            tv.setTextColor(scheme.onSurface)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
            }
        }
        holder.getFieldValue<TextView>("mDefaultTip")?.let { tv ->
            tv.setTextColor(scheme.onSurface)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = false)
            }
        }
        holder.getFieldValue<TextView>("mText")?.setTextColor(scheme.onSurfaceVariant)
        holder.getFieldValue<TextView>("mCurrentTime")?.setTextColor(scheme.onSurfaceVariant)
        holder.getFieldValue<TextView>("mTotalTime")?.setTextColor(scheme.onSurfaceVariant)

        for (field in arrayOf("mPreBtn", "mNextBtn", "mLocalFavoriteButton", "mLocalLyricBtn")) {
            holder.getFieldValue<ImageView>(field)?.let { btn ->
                M3DetailStyleHelper.styleTonalIconButton(btn, cfg, scheme, onActiveCard = false)
            }
        }

        val btnStateList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_enabled), intArrayOf(-android.R.attr.state_enabled)),
            intArrayOf(scheme.onSurface, M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.38f))
        )
        for (field in arrayOf("mBtnAction1", "mBtnAction2")) {
            holder.getFieldValue<ImageView>(field)?.let { btn ->
                btn.clearColorFilter()
                btn.imageTintList = btnStateList
            }
        }

        holder.getFieldValue<ImageView>("mPlayOrPauseBtn")?.let { playBtn ->
            val mediaData = holder.getFieldValue<Any>("mediaData")
            val isPlaying = runCatching {
                mediaData?.javaClass?.findMethodOrNull("isPlaying")?.invoke(mediaData) as? Boolean
            }.getOrNull() ?: false
            val radiusPx = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE)
            val btnMorph = detailMorphs[playBtn] ?: ExpressiveMorphDrawable(scheme.primary, radiusPx).also {
                detailMorphs[playBtn] = it
            }
            btnMorph.setTargetColor(scheme.primary, animate = cfg.enableSpringMorph)
            btnMorph.setTargetCornerRadius(
                topPx = radiusPx,
                bottomPx = radiusPx,
                topFull = !isPlaying,
                bottomFull = !isPlaying,
                animate = cfg.enableSpringMorph,
                spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
            )
            playBtn.background = btnMorph
            playBtn.imageTintList = ColorStateList.valueOf(scheme.onPrimary)
            playBtn.setColorFilter(scheme.onPrimary, PorterDuff.Mode.SRC_IN)
            M3DetailStyleHelper.attachPressMorph(
                playBtn,
                btnMorph,
                M3DetailStyleHelper.CornerState(radiusPx, radiusPx, topFull = !isPlaying, bottomFull = !isPlaying),
                M3ExpressiveTokens.withAlpha(scheme.onPrimary, 0.16f)
            )
        }

        holder.getFieldValue<ImageView>("mVolumeMin")?.let { iv ->
            iv.clearColorFilter()
            iv.imageTintList = ColorStateList.valueOf(scheme.onSurfaceVariant)
        }
        holder.getFieldValue<ImageView>("mVolumeMax")?.let { iv ->
            iv.clearColorFilter()
            iv.imageTintList = ColorStateList.valueOf(scheme.onSurfaceVariant)
        }
        holder.getFieldValue<SeekBar>("mVolumeSeekBar")?.let { sb ->
            sb.progressBackgroundTintList = ColorStateList.valueOf(scheme.surfaceContainerHighest)
            sb.progressTintList = ColorStateList.valueOf(scheme.primary)
            sb.thumbTintList = ColorStateList.valueOf(scheme.primary)
        }

        holder.getFieldValue<View>("mSeekBar")?.let { sb ->
            runCatching {
                sb.javaClass.findMethodOrNull(
                    "setSeekBarColors",
                    ColorStateList::class.java,
                    ColorStateList::class.java,
                    ColorStateList::class.java
                )?.invoke(
                    sb,
                    ColorStateList.valueOf(scheme.surfaceContainerHighest),
                    ColorStateList.valueOf(scheme.primary),
                    null
                )
            }
        }

        holder.getFieldValue<View>("mMediaOutputBtnContainer")?.let { pill ->
            styleMediaOutputPill(pill, cfg)
        }

        holder.getFieldValue<ImageView>("mPhotoCover")?.let { photo ->
            val mediaData = holder.getFieldValue<Any>("mediaData")
            val artwork = runCatching {
                mediaData?.javaClass?.findMethodOrNull("getArtwork")?.invoke(mediaData)
            }.getOrNull()
            if (artwork == null) {
                photo.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = M3ExpressiveTokens.dpToPx(ctx, M3ExpressiveTokens.CORNER_LARGE_INCREASED)
                    setColor(scheme.primaryContainer)
                }
                photo.setColorFilter(scheme.onPrimaryContainer, PorterDuff.Mode.SRC_IN)
            } else {
                photo.background = null
                photo.clearColorFilter()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Media Output Switcher Rows (OplusMediaOutputAdapter)
    // -------------------------------------------------------------------------

    private fun hookMediaOutputAdapter(registry: HookRegistry, cl: ClassLoader) {
        val holderClass = cl.findClassOrNull(
            "com.oplus.systemui.media.output.OplusMediaOutputAdapter\$MediaDeviceViewHolder"
        ) ?: return
        registry.registerAll("qs_media_output_render", holderClass.findAllMethodsNamed("renderDeviceItem")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableControlCenter) return@registerAll res
            val holder = chain.thisObject ?: return@registerAll res
            val mainContent = holder.getFieldValue<View>("mainContent") ?: return@registerAll res
            val connectionState = chain.getArg(1)
            val isConnected = connectionState?.toString() == "CONNECTED"
            val scheme = M3ColorScheme.from(mainContent.context)

            M3DetailStyleHelper.styleSegmentedListCard(
                itemView = mainContent,
                positionInGroup = 4,
                isActive = isConnected,
                cfg = cfg,
                scheme = scheme,
                applyMargins = false
            )

            holder.getFieldValue<TextView>("titleText")?.let { tv ->
                tv.setTextColor(if (isConnected) scheme.onPrimaryContainer else scheme.onSurface)
                if (cfg.enableEmphasizedType) {
                    tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = isConnected)
                }
            }
            holder.getFieldValue<TextView>("subTitleText")?.setTextColor(
                if (isConnected) M3ExpressiveTokens.withAlpha(scheme.onPrimaryContainer, 0.80f)
                else scheme.onSurfaceVariant
            )
            holder.getFieldValue<ImageView>("titleIcon")?.imageTintList = ColorStateList.valueOf(
                if (isConnected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
            )
            res
        }
    }

    // -------------------------------------------------------------------------
    // Transition Animator Corner Radius Synchronization
    // -------------------------------------------------------------------------

    private fun hookTransitionLaunchRadii(registry: HookRegistry, cl: ClassLoader) {
        val ghostCtrlClass = cl.findClassOrNull(
            "com.android.systemui.animation.GhostedViewTransitionAnimatorController"
        ) ?: return
        val stateClass = cl.findClassOrNull(
            "com.android.systemui.animation.TransitionAnimator\$State"
        )

        if (stateClass != null) {
            registry.register(
                "qs_ghost_transition_progress",
                ghostCtrlClass.findMethodOrNull(
                    "onTransitionAnimationProgress",
                    stateClass,
                    Float::class.javaPrimitiveType!!,
                    Float::class.javaPrimitiveType!!
                )
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val ctrl = chain.thisObject
                val state = chain.getArg(0)
                if (ctrl != null && state != null && cfg.enabled && cfg.enableControlCenter) {
                    val topR = runCatching {
                        state.javaClass.findMethodOrNull("getTopCornerRadius")?.invoke(state) as? Float
                    }.getOrNull()
                    val botR = runCatching {
                        state.javaClass.findMethodOrNull("getBottomCornerRadius")?.invoke(state) as? Float
                    }.getOrNull() ?: topR
                    if (topR != null) {
                        syncGhostControllerMorphRadii(ctrl, topR, botR)
                    }
                }
                res
            }
        }

        val endMethods = listOfNotNull(
            ghostCtrlClass.findMethodOrNull("onTransitionAnimationEnd", Boolean::class.javaPrimitiveType!!),
            ghostCtrlClass.findMethodOrNull("onTransitionAnimationCancelled", Boolean::class.javaObjectType)
        )
        registry.registerAll("qs_ghost_transition_end", endMethods) { chain ->
            val res = chain.proceed()
            val ctrl = chain.thisObject
            if (ctrl != null) {
                syncGhostControllerMorphRadii(ctrl, null, null)
            }
            res
        }
    }

    private fun syncGhostControllerMorphRadii(ctrl: Any, topPx: Float?, botPx: Float?) {
        val rawBg = ctrl.getFieldValue<Drawable>("background")
        applyTransitionRadiusToDrawableTree(rawBg, topPx, botPx)
        val wrappedBg = ctrl.getFieldValue<Any>("backgroundDrawable")?.getFieldValue<Drawable>("wrapped")
        if (wrappedBg !== rawBg) {
            applyTransitionRadiusToDrawableTree(wrappedBg, topPx, botPx)
        }
    }

    private fun applyTransitionRadiusToDrawableTree(drawable: Drawable?, topPx: Float?, botPx: Float?) {
        when (drawable) {
            null -> return
            is ExpressiveMorphDrawable -> drawable.setTransitionCornerRadius(topPx, botPx)
            is DrawableWrapper -> applyTransitionRadiusToDrawableTree(drawable.drawable, topPx, botPx)
            is LayerDrawable -> {
                for (i in 0 until drawable.numberOfLayers) {
                    applyTransitionRadiusToDrawableTree(drawable.getDrawable(i), topPx, botPx)
                }
            }
        }
    }
}
