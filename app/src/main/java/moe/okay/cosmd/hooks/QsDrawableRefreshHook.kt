package moe.okay.cosmd.hooks

import android.content.res.Configuration
import android.view.View
import moe.okay.cosmd.config.ModuleConfig
import java.lang.reflect.Method

/**
 * Migrated from `QsDrawableHook` for ColorOS 17: suppresses COUI blur/gradient tags on
 * QS drawables when opaque Monet surfaces are selected, and triggers tag cleanup on UI-mode changes.
 *
 * Strictly zero `androidx.*` imports.
 */
object QsDrawableRefreshHook {

    private var setMixTagMethod: Method? = null
    private var setGradTagMethod: Method? = null

    fun install(registry: HookRegistry, cl: ClassLoader) {
        initTagClearer(cl)

        val builderNames = listOf(
            "com.oplus.systemui.qs.base.res.drawable.GradientTileDrawable\$Builder",
            "com.oplus.systemui.qs.base.res.drawable.MixColorTileDrawable\$Builder"
        )
        for (name in builderNames) {
            val cls = cl.findClassOrNull(name) ?: continue
            val buildMethod = cls.findMethodOrNull(
                "build",
                View::class.java,
                Boolean::class.javaPrimitiveType!!
            )
            registry.register("qs_drawable_build_${cls.enclosingClass?.simpleName ?: "tile"}", buildMethod) { chain ->
                val cfg = ModuleConfig.current
                val view = chain.getArg(0) as? View
                if (view != null && cfg.enabled && cfg.enableControlCenter && !cfg.useTranslucentBlur) {
                    clearViewTags(view)
                    val args = chain.args.toTypedArray()
                    if (args.size >= 2) {
                        args[1] = false
                        return@register chain.proceed(args)
                    }
                }
                chain.proceed()
            }
        }

        val resPoolClass = cl.findClassOrNull("com.oplus.systemui.qs.base.res.BaseQSResPool")
        if (resPoolClass != null) {
            registry.register(
                "qs_drawable_pool_cfg",
                resPoolClass.findMethodOrNull("notifyConfigurationChanged", Configuration::class.java)
            ) { chain ->
                val res = chain.proceed()
                registry.logInfo("BaseQSResPool configuration refreshed")
                res
            }
        }

        registry.logInfo("QsDrawableRefreshHook installed")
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

    private fun clearViewTags(view: View) {
        runCatching { setMixTagMethod?.invoke(null, view, null) }
        runCatching { setGradTagMethod?.invoke(null, view, null) }
    }
}
