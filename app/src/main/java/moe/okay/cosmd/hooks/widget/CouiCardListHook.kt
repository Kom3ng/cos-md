package moe.okay.cosmd.hooks.widget

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.hooks.setFieldValue
import moe.okay.cosmd.theme.ExpressiveMorphDrawable
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import java.util.WeakHashMap

/**
 * Global Material 3 Expressive segmented card, divider suppression, preference folding,
 * and Wi-Fi operate pill styling for COUI apps (`com.android.settings`,
 * `com.oplus.wirelesssettings`, `com.oplus.notificationmanager`, `com.oplus.battery`, etc.).
 *
 * Strictly zero `androidx.*` imports.
 */
object CouiCardListHook {

    private data class CardMeta(
        var effectivePosition: Int = 4,
        var rippleMask: GradientDrawable? = null,
        var lastRadii: FloatArray? = null
    )

    private const val LARGE_RADIUS_DP = 20f
    private const val SMALL_RADIUS_DP = 4f
    private const val CARD_GAP_DP = 2f

    private val cardMetaMap = WeakHashMap<View, CardMeta>()
    private val operateMorphs = WeakHashMap<View, ExpressiveMorphDrawable>()

    fun install(registry: HookRegistry, cl: ClassLoader) {
        hookCardListLayout(registry, cl)
        hookDividerSuppression(registry, cl)
        hookPreferenceMeasure(registry, cl)
        hookWifiOperateItemView(registry, cl)
        registry.logInfo("CouiCardListHook installed")
    }

    private fun hookCardListLayout(registry: HookRegistry, cl: ClassLoader) {
        val cardClass = cl.findClassOrNull(
            "com.coui.appcompat.cardlist.COUICardListSelectedItemLayout"
        ) ?: return

        registry.register(
            "coui_card_set_pos",
            cardClass.findMethodOrNull("setPositionInGroup", Int::class.javaPrimitiveType!!)
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            val pos = chain.getArg(0) as? Int ?: 4
            if (view != null && cfg.enabled && cfg.enableCouiWidgets) {
                val meta = cardMetaMap[view] ?: CardMeta().also { cardMetaMap[view] = it }
                meta.effectivePosition = pos

                applySegmentedGap(view, pos)
                applyRippleMaskIfNeeded(view, meta)

                if (view.foreground != null) {
                    view.foreground = null
                }
                runCatching {
                    cardClass.findMethodOrNull("updatePath")?.invoke(view)
                }
                view.invalidate()
            }
            res
        }

        registry.register(
            "coui_card_update_path",
            cardClass.findMethodOrNull("updatePath")
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableCouiWidgets) {
                updateExpressiveCardPath(view)
            }
            res
        }
    }

    private fun applySegmentedGap(view: View, pos: Int) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val targetBottom = if (pos == 1 || pos == 2) {
            M3ExpressiveTokens.dpToPxInt(view.context, CARD_GAP_DP)
        } else {
            0
        }
        if (lp.bottomMargin != targetBottom) {
            lp.bottomMargin = targetBottom
            view.layoutParams = lp
        }
    }

    private fun applyRippleMaskIfNeeded(view: View, meta: CardMeta) {
        val bg = view.background as? LayerDrawable ?: return
        if (!bg.javaClass.name.contains("COUIStateEffectDrawable")) return
        if (bg.numberOfLayers <= 0) return

        val base = bg.getDrawable(0)
        if (base is RippleDrawable) return

        val ctx = view.context
        val scheme = M3ColorScheme.from(ctx)
        val rippleColor = ColorStateList.valueOf(
            M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.14f)
        )
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
        }
        val hMargin = view.getFieldValue<Int>("mHorizontalMargin") ?: 0
        val insetMask = InsetDrawable(mask, hMargin, 0, hMargin, 0)
        val ripple = RippleDrawable(rippleColor, base, insetMask)

        val setBgOk = runCatching {
            bg.javaClass.findMethodOrNull("setViewBackground", Drawable::class.java)
                ?.invoke(bg, ripple)
            true
        }.getOrDefault(false)

        if (setBgOk) {
            for (i in 1 until bg.numberOfLayers) {
                bg.setDrawable(i, ColorDrawable(Color.TRANSPARENT))
            }
            meta.rippleMask = mask
        }
    }

    private fun updateExpressiveCardPath(view: View) {
        val meta = cardMetaMap[view]
        val pos = meta?.effectivePosition

        val topRounded = if (pos != null) {
            pos == 1 || pos == 4
        } else {
            view.getFieldValue<Boolean>("mTopRounded") ?: true
        }
        val bottomRounded = if (pos != null) {
            pos == 3 || pos == 4
        } else {
            view.getFieldValue<Boolean>("mBottomRounded") ?: true
        }

        val ctx = view.context
        val activityName = findActivityName(ctx)
        val isSavedWlan = activityName?.contains("SavedWlanActivity") == true
        val largeR = M3ExpressiveTokens.dpToPx(ctx, LARGE_RADIUS_DP)
        val smallR = if (isSavedWlan) 0f else M3ExpressiveTokens.dpToPx(ctx, SMALL_RADIUS_DP)

        val path = view.getFieldValue<Path>("mPath") ?: return
        val rect = view.getFieldValue<RectF>("mCardRect") ?: return
        val hMargin = (view.getFieldValue<Int>("mHorizontalMargin") ?: 0).toFloat()

        val topR = if (topRounded) largeR else smallR
        val botR = if (bottomRounded) largeR else smallR

        var radii = view.getFieldValue<FloatArray>("mRadii")
        if (radii == null || radii.size != 8) {
            radii = FloatArray(8)
            view.setFieldValue("mRadii", radii)
        }
        radii[0] = topR
        radii[1] = topR
        radii[2] = topR
        radii[3] = topR
        radii[4] = botR
        radii[5] = botR
        radii[6] = botR
        radii[7] = botR

        path.reset()
        rect.set(hMargin, 0f, view.width - hMargin, view.height.toFloat())
        path.addRoundRect(rect, radii, Path.Direction.CCW)

        val mask = meta?.rippleMask
        if (mask != null) {
            val prev = meta.lastRadii
            if (prev == null || !prev.contentEquals(radii)) {
                val copy = radii.copyOf()
                meta.lastRadii = copy
                mask.cornerRadii = copy
            }
        }
    }

    private fun hookDividerSuppression(registry: HookRegistry, cl: ClassLoader) {
        val couiPrefClass = cl.findClassOrNull("com.coui.appcompat.preference.COUIPreference") ?: return
        registry.register(
            "coui_pref_no_divider",
            couiPrefClass.findMethodOrNull("drawDivider")
        ) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableCouiWidgets) false else chain.proceed()
        }
    }

    private fun hookPreferenceMeasure(registry: HookRegistry, cl: ClassLoader) {
        val prefLayoutClass = cl.findClassOrNull(
            "com.coui.appcompat.preference.COUICustomLinearLayoutForPreference"
        ) ?: return

        registry.register(
            "coui_pref_measure",
            prefLayoutClass.findMethodOrNull(
                "onMeasure",
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!
            )
        ) { chain ->
            val cfg = ModuleConfig.current
            val group = chain.thisObject as? ViewGroup
            if (group != null && cfg.enabled && cfg.enableCouiWidgets) {
                stylePreferenceRowOrCategory(group, cfg)
            }
            chain.proceed()
        }
    }

    private fun stylePreferenceRowOrCategory(group: ViewGroup, cfg: ModuleConfig) {
        val ctx = group.context
        val res = ctx.resources
        val pkg = ctx.packageName
        val scheme = M3ColorScheme.from(ctx)

        var insideCard = false
        var p = group.parent
        while (p != null) {
            if (p.javaClass.name.contains("ListSelected")) {
                insideCard = true
                break
            }
            p = p.parent
        }

        val titleView = group.findViewById<TextView>(android.R.id.title)
        if (!insideCard && titleView != null) {
            titleView.setTextColor(scheme.primary)
            if (cfg.enableEmphasizedType) {
                titleView.typeface = M3ExpressiveTokens.emphasizedTypeface(titleView.typeface, bold = true)
            }
        }

        val activityName = findActivityName(ctx)
        if (activityName?.contains("Settings\$StorageDashboardActivity") == true) return

        val assignmentId = res.getIdentifier("assignment", "id", pkg)
        if (assignmentId == 0) return
        val assignmentView = group.findViewById<TextView>(assignmentId) ?: return
        val summaryView = group.findViewById<TextView>(android.R.id.summary) ?: return
        val msgLayoutId = res.getIdentifier("messageLayout", "id", pkg)
        val msgLayout = if (msgLayoutId != 0) group.findViewById<View>(msgLayoutId) else null

        val assignmentText = assignmentView.text
        if (!TextUtils.isEmpty(assignmentText) && assignmentView.visibility == View.VISIBLE) {
            summaryView.text = assignmentText
            assignmentView.textColors?.let { summaryView.setTextColor(it) }
            summaryView.visibility = View.VISIBLE
            msgLayout?.visibility = View.VISIBLE
            assignmentView.text = ""
            assignmentView.visibility = View.GONE
        }
    }

    private fun hookWifiOperateItemView(registry: HookRegistry, cl: ClassLoader) {
        val operateClass = cl.findClassOrNull(
            "com.oplus.wirelesssettings.wifi.detail.WifiOperateItemView"
        ) ?: return

        val targets = operateClass.findAllMethodsNamed("initAnimation") +
            operateClass.findAllMethodsNamed("setTitle") +
            operateClass.findAllMethodsNamed("setEnabled")

        registry.registerAll("ws_wifi_operate_style", targets) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val view = chain.thisObject as? View
            if (view != null && cfg.enabled && cfg.enableCouiWidgets) {
                val scheme = M3ColorScheme.from(view.context)
                val fill = if (view.isEnabled) {
                    scheme.secondaryContainer
                } else {
                    M3ExpressiveTokens.withAlpha(scheme.surfaceContainerHigh, 0.38f)
                }
                val radiusPx = M3ExpressiveTokens.dpToPx(view.context, M3ExpressiveTokens.CORNER_LARGE)
                val morph = operateMorphs[view] ?: ExpressiveMorphDrawable(fill, radiusPx).also {
                    operateMorphs[view] = it
                }
                morph.setTargetColor(fill, animate = false)
                morph.setTargetCornerRadius(topPx = radiusPx, bottomPx = radiusPx, animate = false)
                morph.setStateLayerColor(M3ExpressiveTokens.withAlpha(scheme.onSecondaryContainer, 0.12f))
                view.clipToOutline = false
                view.background = morph

                val fg = if (view.isEnabled) {
                    scheme.onSecondaryContainer
                } else {
                    M3ExpressiveTokens.withAlpha(scheme.onSecondaryContainer, 0.38f)
                }
                view.getFieldValue<TextView>("a")?.let { tv ->
                    tv.setTextColor(fg)
                    if (cfg.enableEmphasizedType) {
                        tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
                    }
                }
                if (view is ViewGroup) {
                    for (i in 0 until view.childCount) {
                        val child = view.getChildAt(i)
                        if (child is ImageView) {
                            child.imageTintList = ColorStateList.valueOf(fg)
                        }
                    }
                }
            }
            res
        }
    }

    private fun findActivityName(context: Context): String? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx.javaClass.name
            ctx = ctx.baseContext
        }
        return if (ctx is Activity) ctx.javaClass.name else null
    }
}
