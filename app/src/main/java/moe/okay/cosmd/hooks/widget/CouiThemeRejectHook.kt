package moe.okay.cosmd.hooks.widget

import android.content.Context
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findMethodOrNull

/**
 * Forces COUI ThemeOverlay and Settings ThemeUtils to report `isRejectTheme = true`
 * so ColorOS proprietary theme overlays never overwrite our M3 Expressive RRO Monet palette.
 *
 * Strictly zero `androidx.*` imports.
 */
object CouiThemeRejectHook {

    private val TARGET_CLASSES = listOf(
        "com.oplus.settings.utils.ThemeUtils",
        "com.coui.appcompat.theme.COUIThemeOverlay"
    )

    fun install(registry: HookRegistry, cl: ClassLoader) {
        var hooked = 0
        for (clsName in TARGET_CLASSES) {
            val cls = cl.findClassOrNull(clsName) ?: continue
            val method = cls.findMethodOrNull("isRejectTheme", Context::class.java) ?: continue
            registry.register("coui_reject_theme_${cls.simpleName}", method) { chain ->
                val cfg = ModuleConfig.current
                if (cfg.enabled && cfg.enableCouiWidgets) {
                    true
                } else {
                    chain.proceed()
                }
            }
            hooked++
        }
        registry.logInfo("CouiThemeRejectHook installed ($hooked targets)")
    }
}
