package moe.okay.cosmd.hooks.systemui

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.widget.TextView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue

/**
 * ColorOS 17 port of COUI Expressive `ShadeHeaderForegroundHook`:
 * Ensures status bar icons, battery icon, and carrier text in Light Mode switch cleanly to dark
 * foreground tones (`light_mode_qs_icon_color_single_tone` / `system_on_surface_light`) when
 * light Monet scrims are active.
 *
 * Strictly zero `androidx.*` imports.
 */
object ShadeHeaderForegroundHook {

    private var dependencyCls: Class<*>? = null
    private var darkDispatcherIfCls: Class<*>? = null
    private var darkDispatcherObj: Any? = null
    private var fakeTintContext: Context? = null
    private var lastRequestedDarkIntensity: Float = 0f
    private var forcingOfficialTint: Boolean = false
    private var officialDarkTintApplied: Boolean = false
    private var simpleFakeBound: Boolean = false
    private var qsFakeBound: Boolean = false

    fun install(registry: HookRegistry, cl: ClassLoader) {
        dependencyCls = cl.findClassOrNull("com.android.systemui.Dependency")
        darkDispatcherIfCls = cl.findClassOrNull("com.android.systemui.plugins.DarkIconDispatcher")

        hookExpandedQsHeaderIcons(registry, cl)
        hookFakeSystemIcons(registry, cl)
        hookSecondCarrierText(registry, cl)
        registry.logInfo("ShadeHeaderForegroundHook installed")
    }

    private fun hookExpandedQsHeaderIcons(registry: HookRegistry, cl: ClassLoader) {
        val headerCls = cl.findClassOrNull("com.oplus.systemui.qs.OplusQuickStatusBarHeader") ?: return
        registry.registerAll(
            "qs_header_apply_darkness",
            headerCls.findAllMethodsNamed("applyIconDarkness")
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val header = chain.thisObject as? View
            if (header != null && cfg.enabled && cfg.enableControlCenter) {
                applyOfficialQsIconDarkness(header)
            }
            res
        }
    }

    private fun applyOfficialQsIconDarkness(header: View) {
        val ctx = header.context
        if (isNightMode(ctx)) return
        val tintMgr = header.getFieldValue<Any>("mTintedIconManager") ?: return
        val fgColor = systemForegroundColor(ctx, night = false)
        val prevFg = tintMgr.getFieldValue<Int>("mForegroundColor") ?: fgColor
        runCatching {
            tintMgr.javaClass.findMethodOrNull(
                "setTint",
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!
            )?.invoke(tintMgr, fgColor, prevFg)
        }
        val battery = header.getFieldValue<Any>("mBatteryView") ?: return
        runCatching {
            battery.javaClass.findAllMethodsNamed("onDarkChanged", includeSuperclasses = true).firstOrNull()
                ?.invoke(battery, ArrayList<Any>(), 0.0f, fgColor)
        }
    }

    private fun hookFakeSystemIcons(registry: HookRegistry, cl: ClassLoader) {
        val binderCls = cl.findClassOrNull("com.oplus.systemui.seamless.FakeBinder") ?: return
        val dispatcherCls = cl.findClassOrNull("com.android.systemui.statusbar.phone.DarkIconDispatcherImpl")
        if (dispatcherCls != null) {
            registry.registerAll(
                "qs_header_dispatcher_dark",
                dispatcherCls.findAllMethodsNamed("applyDarkIntensity")
            ) { chain ->
                if (!forcingOfficialTint) {
                    darkDispatcherObj = chain.thisObject
                }
                chain.proceed()
            }
        }

        for (mName in arrayOf("bindSimpleFakeView", "unbindSimpleFakeView", "bindQsFakeView", "unbindQsFakeView")) {
            val isBind = mName.startsWith("bind")
            val isSimple = mName.contains("Simple")
            registry.registerAll("qs_header_$mName", binderCls.findAllMethodsNamed(mName)) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableControlCenter) return@registerAll res
                if (!isSimple && (chain.getArg(0) as? Boolean) == true) return@registerAll res

                val binder = chain.thisObject ?: return@registerAll res
                fakeTintContext = extractFakeBinderContext(binder) ?: fakeTintContext
                val wasActive = simpleFakeBound || qsFakeBound
                if (isSimple) simpleFakeBound = isBind else qsFakeBound = isBind
                val nowActive = simpleFakeBound || qsFakeBound

                if (!wasActive && nowActive) {
                    forceOfficialDarkIcons()
                } else if (wasActive && !nowActive) {
                    restoreOfficialDarkIcons()
                }
                res
            }
        }

        registry.registerAll(
            "qs_header_clear_fake",
            binderCls.findAllMethodsNamed("clearFakeView")
        ) { chain ->
            val res = chain.proceed()
            simpleFakeBound = false
            qsFakeBound = false
            restoreOfficialDarkIcons()
            res
        }
    }

    private fun hookSecondCarrierText(registry: HookRegistry, cl: ClassLoader) {
        val carrierCls = cl.findClassOrNull("com.oplus.systemui.qs.widget.OplusSecondCarrierText")
            ?: return
        val targets = carrierCls.findAllMethodsNamed("updateTextColor") +
            carrierCls.findAllMethodsNamed("onAttachedToWindow") +
            carrierCls.findAllMethodsNamed("onConfigurationChanged")

        registry.registerAll("qs_header_carrier_fg", targets) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val tv = chain.thisObject as? TextView
            if (tv != null && carrierCls.isInstance(tv) &&
                cfg.enabled && cfg.enableControlCenter && !isNightMode(tv.context)
            ) {
                val fg = systemForegroundColor(tv.context, night = false)
                if (tv.currentTextColor != fg) {
                    tv.setTextColor(fg)
                }
            }
            res
        }
    }

    private fun forceOfficialDarkIcons() {
        val ctx = fakeTintContext ?: return
        if (isNightMode(ctx)) return
        val dispatcher = resolveDarkDispatcher() ?: return
        lastRequestedDarkIntensity = dispatcher.getFieldValue<Float>("mDarkIntensity")
            ?: lastRequestedDarkIntensity
        forcingOfficialTint = true
        try {
            val transCtrl = dispatcher.javaClass.findMethodOrNull("getTransitionsController")
                ?.invoke(dispatcher) ?: return
            transCtrl.javaClass.findMethodOrNull(
                "setIconsDark",
                Boolean::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!
            )?.invoke(transCtrl, true, false)
            officialDarkTintApplied = true
        } finally {
            forcingOfficialTint = false
        }
    }

    private fun restoreOfficialDarkIcons() {
        if (!officialDarkTintApplied) return
        val dispatcher = resolveDarkDispatcher() ?: return
        forcingOfficialTint = true
        try {
            val transCtrl = dispatcher.javaClass.findMethodOrNull("getTransitionsController")
                ?.invoke(dispatcher) ?: return
            val shouldBeDark = lastRequestedDarkIntensity >= 0.5f
            transCtrl.javaClass.findMethodOrNull(
                "setIconsDark",
                Boolean::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!
            )?.invoke(transCtrl, shouldBeDark, false)
            officialDarkTintApplied = false
        } finally {
            forcingOfficialTint = false
        }
    }

    private fun resolveDarkDispatcher(): Any? {
        darkDispatcherObj?.let { return it }
        val depCls = dependencyCls ?: return null
        val ifCls = darkDispatcherIfCls ?: return null
        val obj = runCatching {
            depCls.findMethodOrNull("get", Class::class.java)?.invoke(null, ifCls)
        }.getOrNull()
        if (obj != null) darkDispatcherObj = obj
        return obj
    }

    private fun extractFakeBinderContext(binder: Any): Context? {
        val frag = binder.getFieldValue<Any>("collapsedStatusBarFragmentExImpl") ?: return null
        val view = runCatching {
            frag.javaClass.findMethodOrNull("getPhoneStatusBarView")?.invoke(frag) as? View
        }.getOrNull()
        return view?.context
    }

    private fun isNightMode(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun systemForegroundColor(ctx: Context, night: Boolean): Int {
        val name = if (night) "dark_mode_qs_icon_color_single_tone" else "light_mode_qs_icon_color_single_tone"
        val resId = ctx.resources.getIdentifier(name, "color", ctx.packageName)
        if (resId != 0) {
            return runCatching { ctx.getColor(resId) }.getOrNull() ?: fallbackFg(ctx, night)
        }
        return fallbackFg(ctx, night)
    }

    private fun fallbackFg(ctx: Context, night: Boolean): Int {
        val sysName = if (night) "system_on_surface_dark" else "system_on_surface_light"
        val id = ctx.resources.getIdentifier(sysName, "color", "android")
        if (id != 0) {
            return runCatching { ctx.getColor(id) }.getOrNull() ?: (if (night) -1 else 0xFF1A1C1E.toInt())
        }
        return if (night) -1 else 0xFF1A1C1E.toInt()
    }
}
