package moe.okay.cosmd.hooks.systemui

import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findAllMethodsNamed
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.hooks.setFieldValue

/**
 * ColorOS 17 port of COUI Expressive `QsLottieHook`:
 * Clears `lottiePrefix` / `lottieSupport` on QS `QSTile$State` icons (`qs_*_lottie`) and returns
 * `null` from `QSIconViewProxy.getLottieAnimAsset(...)` so SystemUI renders the Material 3
 * Expressive vector drawables supplied by our ColorOS 17 RRO overlay instead of COUI Lottie assets.
 *
 * Strictly zero `androidx.*` imports.
 */
object QsLottieHook {

    fun install(registry: HookRegistry, cl: ClassLoader) {
        val proxyCls = cl.findClassOrNull("com.oplus.systemui.qs.base.res.widget.QSIconViewProxy")
        val companionCls = cl.findClassOrNull("com.oplus.systemui.qs.base.res.widget.QSIconViewProxy\$Companion")
        val stateCls = cl.findClassOrNull("com.android.systemui.plugins.qs.QSTile\$State")

        if (proxyCls != null && stateCls != null) {
            registry.register(
                "qs_lottie_set_icon",
                proxyCls.findMethodOrNull("setIcon", stateCls, Boolean::class.javaPrimitiveType!!)
            ) { chain ->
                val cfg = ModuleConfig.current
                val state = chain.getArg(0)
                if (state != null && cfg.enabled && cfg.enableControlCenter && cfg.enableQsLottieFallback) {
                    val prefix = state.getFieldValue<String>("lottiePrefix")
                    if (isQsLottiePrefix(prefix)) {
                        clearStateLottie(state)
                    }
                }
                chain.proceed()
            }
        }

        val assetMethods = (proxyCls?.findAllMethodsNamed("getLottieAnimAsset") ?: emptyList()) +
            (companionCls?.findAllMethodsNamed("getLottieAnimAsset") ?: emptyList())

        registry.registerAll("qs_lottie_get_asset", assetMethods) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableControlCenter && cfg.enableQsLottieFallback) {
                val arg1 = chain.getArg(1)
                val arg2 = chain.getArg(2)
                when {
                    arg1 is String && isQsLottiePrefix(arg1) -> return@registerAll null
                    arg2 is String && isQsLottiePrefix(arg2) -> return@registerAll null
                    arg1 != null && stateCls != null && stateCls.isInstance(arg1) -> {
                        val prefix = arg1.getFieldValue<String>("lottiePrefix")
                        if (isQsLottiePrefix(prefix)) {
                            clearStateLottie(arg1)
                            return@registerAll null
                        }
                    }
                }
            }
            chain.proceed()
        }

        registry.logInfo("QsLottieHook installed")
    }

    private fun isQsLottiePrefix(prefix: String?): Boolean =
        !prefix.isNullOrBlank() && prefix.startsWith("qs_") && prefix.contains("_lottie")

    private fun clearStateLottie(state: Any) {
        state.setFieldValue("lottiePrefix", null)
        state.setFieldValue("lottieSupport", 0)
    }
}
