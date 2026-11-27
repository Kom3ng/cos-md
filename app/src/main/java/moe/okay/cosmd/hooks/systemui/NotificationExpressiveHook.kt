package moe.okay.cosmd.hooks.systemui

import android.content.Context
import android.graphics.Color
import android.view.View
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findFieldOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.theme.M3ColorScheme

/**
 * Surgical ColorOS 17 notification & QS detail contrast helper working in tandem with RRO overlays:
 * 1) Disables ColorOS 17 `MATERIAL` blur-text mode when `useTranslucentBlur = false` so dark text
 *    on light Monet RRO notification cards remains high-contrast.
 * 2) Suppresses `NotificationBackgroundViewExtImp` blur proxy creation in opaque Monet mode so RRO
 *    notification backgrounds (`notification_material_background_color_compass`) render crisply.
 * 3) Hides flat hairline button dividers in `OplusQSDetail` / `QSDetailContainerBinder` while
 *    leaving all dialog surfaces and typography to ColorOS 17 RROs + `CouiSwitchHook`.
 *
 * Strictly zero `androidx.*` imports.
 */
object NotificationExpressiveHook {

    fun install(registry: HookRegistry, cl: ClassLoader) {
        hookNotificationMaterialColor(registry, cl)
        hookNotificationBlurProxy(registry, cl)
        hookQsDetailHairlineDividers(registry, cl)
        registry.logInfo("NotificationExpressiveHook installed")
    }

    private fun hookNotificationMaterialColor(registry: HookRegistry, cl: ClassLoader) {
        val matColorCls = cl.findClassOrNull(
            "com.oplus.systemui.notification.row.material.NotificationMaterialColorExImpl"
        )
        val companionCls = cl.findClassOrNull(
            "com.oplus.systemui.notification.row.material.NotificationMaterialColorExImpl\$Companion"
        )
        val modeEnumCls = cl.findClassOrNull(
            "com.oplus.systemui.notification.row.material.MaterialColorMode"
        )
        val rowCls = cl.findClassOrNull(
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"
        )
        val applierCls = cl.findClassOrNull(
            "com.oplus.systemui.notification.row.material.MaterialColorApplier"
        )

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
        val bgExtCls = cl.findClassOrNull(
            "com.oplus.systemui.statusbar.notification.row.NotificationBackgroundViewExtImp"
        ) ?: return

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
}
