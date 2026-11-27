package moe.okay.cosmd.hooks.systemui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.view.View
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap

/**
 * ColorOS 17 port of COUI Expressive `QsDrawableHook`:
 * 1) Clears COUI blur/gradient tags on QS drawables (`GradientTileDrawable$Builder` /
 *    `MixColorTileDrawable$Builder`) when opaque Monet mode is active so RRO Monet colors apply cleanly.
 * 2) Wraps `MutableStateFlow<QSDrawableBuilder>` instances on `StdQSResPool` & `SepQSResPool` in a dynamic
 *    proxy when dark/light mode changes, re-emitting them + triggering official `QSFragmentHelper` /
 *    `ThemeReceiver` refresh so QS tiles dynamically update immediately without SystemUI restart.
 *
 * Strictly zero `androidx.*` imports.
 */
object QsDrawableHook {

    private const val ACTION_FAKE_QS_THEME_REFRESH = "moe.okay.cosmd.action.QS_THEME_REFRESH"
    private const val SYSTEM_UI_PKG = "com.android.systemui"
    private const val EMPTY_BUILDER_CLASS = "com.oplus.systemui.qs.base.res.model.QSDrawableBuilder\$Empty"

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val proxyToOriginal = Collections.synchronizedMap(IdentityHashMap<Any, Any>())
    private val themeChangeListeners = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Any, Boolean>()))
    private val qsConfigRepos = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Any, Boolean>()))
    private val qsSpecialMonitors = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Any, Boolean>()))

    private var appContext: Context? = null
    private var sysUiCl: ClassLoader? = null
    private var lastNightMode: Int = -1
    private var lastRefreshTime: Long = 0L
    private var refreshRunning: Boolean = false
    private var refreshScheduled: Boolean = false

    private var setMixTagMethod: Method? = null
    private var setGradTagMethod: Method? = null

    fun install(registry: HookRegistry, cl: ClassLoader) {
        sysUiCl = cl
        initTagClearer(cl)
        hookAppContextAndConfig(registry, cl)
        hookThemeChangeListenerCapture(registry, cl)
        hookOfficialRefreshInstances(registry, cl)
        hookDrawableBuilders(registry, cl)
        hookResPoolConfigTrigger(registry, cl)
        registry.logInfo("QsDrawableHook installed")
    }

    private fun initTagClearer(cl: ClassLoader) {
        val tagUtils = cl.findClassOrNull("com.oplus.systemui.qs.base.res.util.ViewTagUtils") ?: return
        val mixCls = cl.findClassOrNull("com.oplus.systemui.qs.base.res.drawable.MixColorTileDrawable")
        val gradCls = cl.findClassOrNull("com.oplus.systemui.qs.base.res.drawable.GradientTileDrawable")
        if (mixCls != null) {
            setMixTagMethod = tagUtils.findMethodOrNull("setMixColorDrawableTag", View::class.java, mixCls)
        }
        if (gradCls != null) {
            setGradTagMethod = tagUtils.findMethodOrNull("setGradientDrawableTag", View::class.java, gradCls)
        }
    }

    private fun clearTags(view: View) {
        runCatching { setMixTagMethod?.invoke(null, view, null) }
        runCatching { setGradTagMethod?.invoke(null, view, null) }
    }

    private fun hookDrawableBuilders(registry: HookRegistry, cl: ClassLoader) {
        val builders = listOf(
            "com.oplus.systemui.qs.base.res.drawable.GradientTileDrawable\$Builder",
            "com.oplus.systemui.qs.base.res.drawable.MixColorTileDrawable\$Builder",
            "com.oplus.systemui.qs.base.res.drawable.StateListTileDrawable\$TileTypeConfig\$defaultTypeBuilder\$2\$1",
            "com.oplus.systemui.qs.base.res.drawable.StateListTileDrawable\$TileTypeConfig\$stdTileTypeBuilder\$2\$1"
        )
        for (name in builders) {
            val cls = cl.findClassOrNull(name) ?: continue
            val buildMethods = cls.findAllMethodsNamed("build")
            if (buildMethods.isEmpty()) continue
            registry.registerAll("qs_draw_builder_${cls.simpleName}", buildMethods) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.args.firstOrNull() as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter && !cfg.useTranslucentBlur) {
                    clearTags(view)
                    val args = chain.args.toTypedArray()
                    if (args.size >= 2 && args[1] is Boolean) {
                        args[1] = false
                        return@registerAll chain.proceed(args)
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun hookResPoolConfigTrigger(registry: HookRegistry, cl: ClassLoader) {
        val resPoolCls = cl.findClassOrNull("com.oplus.systemui.qs.base.res.BaseQSResPool") ?: return
        val builderCls = cl.findClassOrNull("com.oplus.systemui.qs.base.res.model.QSDrawableBuilder")
        registry.register(
            "qs_draw_pool_cfg",
            resPoolCls.findMethodOrNull("notifyConfigurationChanged", Configuration::class.java)
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            val config = chain.getArg(0) as? Configuration
            if (config != null && cfg.enabled && cfg.enableControlCenter) {
                val nightMode = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
                if (isValidNightMode(nightMode)) {
                    if (builderCls != null) {
                        refreshDrawablesIfNeeded(cl, builderCls, nightMode)
                    }
                    scheduleOfficialRefresh(config, "BaseQSResPool.notifyConfigurationChanged")
                }
            }
            res
        }
    }

    private fun hookAppContextAndConfig(registry: HookRegistry, cl: ClassLoader) {
        val builderCls = cl.findClassOrNull("com.oplus.systemui.qs.base.res.model.QSDrawableBuilder")
        registry.register(
            "qs_draw_app_attach",
            Application::class.java.findMethodOrNull("attach", Context::class.java)
        ) { chain ->
            val res = chain.proceed()
            val app = chain.thisObject as? Application
            if (app != null && app.packageName == SYSTEM_UI_PKG) {
                appContext = app.applicationContext ?: app
            }
            res
        }
        registry.register(
            "qs_draw_app_cfg",
            Application::class.java.findMethodOrNull("onConfigurationChanged", Configuration::class.java)
        ) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            if (refreshRunning || !cfg.enabled || !cfg.enableControlCenter) return@register res
            val app = chain.thisObject as? Application
            val ctx = appContext ?: app
            if (ctx != null && ctx.packageName == SYSTEM_UI_PKG) {
                val config = chain.getArg(0) as? Configuration ?: return@register res
                val nightMode = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
                if (isValidNightMode(nightMode)) {
                    if (builderCls != null) {
                        refreshDrawablesIfNeeded(cl, builderCls, nightMode)
                    }
                    scheduleOfficialRefresh(config, "Application.onConfigurationChanged")
                }
            }
            res
        }
    }

    private fun hookThemeChangeListenerCapture(registry: HookRegistry, cl: ClassLoader) {
        val listenerCls = cl.findClassOrNull(
            "com.oplus.systemui.qs.res.data.repository.QSThemeConfigRepository\$themeChangeEvent\$1\$listener\$1"
        )
        if (listenerCls != null) {
            registry.registerAll("qs_draw_theme_ctor", listenerCls.declaredConstructors.toList()) { chain ->
                val res = chain.proceed()
                chain.thisObject?.let { themeChangeListeners.add(it) }
                res
            }
            registry.registerAll("qs_draw_theme_recv", listenerCls.findAllMethodsNamed("onReceive")) { chain ->
                chain.thisObject?.let { themeChangeListeners.add(it) }
                chain.proceed()
            }
        }

        val absReceiverCls = cl.findClassOrNull("com.oplusos.systemui.common.receiver.AbstractReceiver")
        val listenerIfCls = cl.findClassOrNull("com.oplusos.systemui.common.receiver.IReceiverListener")
        if (absReceiverCls != null && listenerIfCls != null) {
            registry.register(
                "qs_draw_abs_add_listener",
                absReceiverCls.findMethodOrNull("addListener", listenerIfCls)
            ) { chain ->
                val recv = chain.thisObject
                val l = chain.getArg(0)
                if (recv != null && l != null) {
                    val rName = recv.javaClass.name
                    val lName = l.javaClass.name
                    if (rName.contains("ThemeReceiver", ignoreCase = true) &&
                        (lName.contains("QSThemeConfigRepository", ignoreCase = true) ||
                            lName.contains("themeChangeEvent", ignoreCase = true))
                    ) {
                        themeChangeListeners.add(l)
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun hookOfficialRefreshInstances(registry: HookRegistry, cl: ClassLoader) {
        val repoCls = cl.findClassOrNull("com.oplus.systemui.qs.res.data.repository.QSConfigurationRepository")
        if (repoCls != null) {
            registry.registerAll("qs_draw_repo_ctor", repoCls.declaredConstructors.toList()) { chain ->
                val res = chain.proceed()
                chain.thisObject?.let { qsConfigRepos.add(it) }
                res
            }
            registry.register(
                "qs_draw_repo_cfg",
                repoCls.findMethodOrNull("onConfigChanged", Configuration::class.java)
            ) { chain ->
                chain.thisObject?.let { qsConfigRepos.add(it) }
                chain.proceed()
            }
        }

        val monCls = cl.findClassOrNull("com.oplus.systemui.separate.QSSpecialModeUpdateMonitorImpl")
        if (monCls != null) {
            registry.registerAll("qs_draw_mon_ctor", monCls.declaredConstructors.toList()) { chain ->
                val res = chain.proceed()
                chain.thisObject?.let { qsSpecialMonitors.add(it) }
                res
            }
            registry.register(
                "qs_draw_mon_cfg",
                monCls.findMethodOrNull("onConfigChanged", Configuration::class.java)
            ) { chain ->
                chain.thisObject?.let { qsSpecialMonitors.add(it) }
                chain.proceed()
            }
        }
    }

    private fun refreshDrawablesIfNeeded(cl: ClassLoader, builderCls: Class<*>, nightMode: Int) {
        if (lastNightMode == nightMode) return
        lastNightMode = nightMode

        val poolNames = arrayOf(
            "com.oplus.systemui.qs.base.res.StdQSResPool",
            "com.oplus.systemui.qs.base.res.SepQSResPool"
        )
        for (poolName in poolNames) {
            val poolCls = cl.findClassOrNull(poolName) ?: continue
            for (field in poolCls.declaredFields) {
                if (!Modifier.isStatic(field.modifiers)) continue
                if (!field.name.startsWith("_")) continue
                if (!field.type.name.contains("MutableStateFlow")) continue
                runCatching {
                    field.isAccessible = true
                    val flow = field.get(null) ?: return@runCatching
                    val valObj = flow.javaClass.getMethod("getValue").invoke(flow) ?: return@runCatching
                    if (!builderCls.isInstance(valObj)) return@runCatching
                    val orig = unwrapBuilder(valObj)
                    if (orig.javaClass.name == EMPTY_BUILDER_CLASS) return@runCatching
                    val proxy = createBuilderProxy(cl, builderCls, orig)
                    flow.javaClass.getMethod("setValue", Any::class.java).invoke(flow, proxy)
                }
            }
        }
    }

    private fun unwrapBuilder(obj: Any): Any {
        var cur = obj
        var i = 0
        while (i < 8) {
            val orig = proxyToOriginal[cur] ?: break
            cur = orig
            i++
        }
        return cur
    }

    private fun createBuilderProxy(cl: ClassLoader, builderCls: Class<*>, original: Any): Any {
        val proxy = Proxy.newProxyInstance(cl, arrayOf(builderCls)) { proxyObj, method, rawArgs ->
            when (method.name) {
                "toString" -> "CosM3E_BuilderProxy($original)"
                "equals" -> proxyObj === rawArgs?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxyObj)
                "build" -> {
                    val view = rawArgs?.firstOrNull() as? View
                    val cfg = ModuleConfig.current
                    val forwarded = if (rawArgs != null) rawArgs.copyOf() else emptyArray()
                    if (view != null && cfg.enabled && cfg.enableControlCenter && !cfg.useTranslucentBlur) {
                        clearTags(view)
                        if (forwarded.size >= 2) forwarded[1] = false
                    }
                    method.invoke(original, *forwarded)
                }
                else -> {
                    val forwarded = if (rawArgs != null) rawArgs.copyOf() else emptyArray()
                    method.invoke(original, *forwarded)
                }
            }
        }
        proxyToOriginal[proxy] = original
        return proxy
    }

    private fun scheduleOfficialRefresh(config: Configuration, reason: String) {
        val nightMode = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val now = System.currentTimeMillis()
        if (!isValidNightMode(nightMode) || refreshRunning || refreshScheduled) return
        if (lastRefreshTime != 0L && now - lastRefreshTime < 500L) return

        lastRefreshTime = now
        refreshScheduled = true
        val copyCfg = Configuration(config)
        mainHandler.post {
            refreshScheduled = false
            runOfficialRefresh(copyCfg, reason)
        }
        mainHandler.postDelayed({
            val latest = appContext?.resources?.configuration?.let(::Configuration) ?: copyCfg
            runOfficialRefresh(latest, "delay120:$reason")
        }, 120L)
    }

    private fun runOfficialRefresh(config: Configuration, reason: String) {
        if (refreshRunning) return
        val ctx = appContext ?: return
        if (ctx.packageName != SYSTEM_UI_PKG) return
        refreshRunning = true
        try {
            val cl = sysUiCl ?: ctx.classLoader
            runCatching {
                val helperCls = cl.findClassOrNull("com.oplus.systemui.qs.helper.QSFragmentHelper") ?: return@runCatching
                val inst = helperCls.findMethodOrNull("getInstance")?.invoke(null) ?: return@runCatching
                helperCls.findMethodOrNull("applyAccentColor", Context::class.java)?.invoke(inst, ctx)
            }
            val intent = Intent(ACTION_FAKE_QS_THEME_REFRESH).apply {
                setPackage(SYSTEM_UI_PKG)
                putExtra("reason", reason)
                putExtra("night_mode", config.uiMode and Configuration.UI_MODE_NIGHT_MASK)
            }
            synchronized(themeChangeListeners) { themeChangeListeners.toList() }.forEach { l ->
                runCatching { l.javaClass.findMethodOrNull("onReceive", Context::class.java, Intent::class.java)?.invoke(l, ctx, intent) }
            }
            synchronized(qsConfigRepos) { qsConfigRepos.toList() }.forEach { r ->
                runCatching { r.javaClass.findMethodOrNull("onConfigChanged", Configuration::class.java)?.invoke(r, config) }
            }
            synchronized(qsSpecialMonitors) { qsSpecialMonitors.toList() }.forEach { m ->
                runCatching { m.javaClass.findMethodOrNull("onConfigChanged", Configuration::class.java)?.invoke(m, config) }
            }
        } finally {
            refreshRunning = false
        }
    }

    private fun isValidNightMode(uiMode: Int): Boolean =
        uiMode == Configuration.UI_MODE_NIGHT_NO || uiMode == Configuration.UI_MODE_NIGHT_YES
}
