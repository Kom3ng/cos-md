package moe.okay.cosmd.hooks.systemui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findConstructorOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue

/**
 * ColorOS 17 port of COUI Expressive `ScrimAltHook` + `ScrimHook`:
 * Tints the Notification/QS/Bouncer scrim with Monet `system_accent2_200/700`:
 * - When `useTranslucentBlur = true`, overrides `ScrimControllerExImp.getPanelPlatformMixConfig()`
 *   with a Monet `BlurMixConfig$BlurMixSingle(MixColor(...))`.
 * - When `useTranslucentBlur = false`, hooks `ScrimView.setTint(Int)` & `setViewAlpha(Float)`.
 *
 * Strictly zero `androidx.*` imports.
 */
object ScrimHook {

    fun install(registry: HookRegistry, cl: ClassLoader) {
        hookScrimControllerMix(registry, cl)
        hookScrimViewOpaque(registry, cl)
        registry.logInfo("ScrimHook installed")
    }

    private fun hookScrimControllerMix(registry: HookRegistry, cl: ClassLoader) {
        val scrimExCls = cl.findClassOrNull("com.oplus.systemui.statusbar.phone.ScrimControllerExImp") ?: return
        val blurMixSingleCls = cl.findClassOrNull("com.oplusos.systemui.common.blurability.BlurMixConfig\$BlurMixSingle")
        val mixColorCls = cl.findClassOrNull("com.oplusos.systemui.common.blurability.MixColor")
        if (blurMixSingleCls == null || mixColorCls == null) return

        val mixColorCtor = mixColorCls.findConstructorOrNull(
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!
        ) ?: return
        val singleCtor = blurMixSingleCls.findConstructorOrNull(mixColorCls) ?: return

        registry.register(
            "qs_scrim_mix_config",
            scrimExCls.findMethodOrNull("getPanelPlatformMixConfig")
        ) { chain ->
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableScrimTint || !cfg.useTranslucentBlur) {
                return@register chain.proceed()
            }
            val ex = chain.thisObject ?: return@register chain.proceed()
            val ctx = ex.getFieldValue<Context>("context") ?: return@register chain.proceed()

            val stateStr = runCatching {
                val ctrl = ex.javaClass.findMethodOrNull("getScrimController")?.invoke(ex)
                ctrl?.javaClass?.findMethodOrNull("getState")?.invoke(ctrl)?.toString()
            }.getOrNull() ?: ""
            val enteringBouncer = ex.getFieldValue<Boolean>("isEnteringBouncer") == true
            val isBouncer = enteringBouncer || stateStr.contains("BOUNCER", ignoreCase = true)

            val isNight = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

            val argb = if (isBouncer) {
                val base = resolveAndroidColor(
                    ctx,
                    if (isNight) "system_accent2_800" else "system_accent2_700",
                    if (isNight) 0xFF1F2430.toInt() else 0xFF33394A.toInt()
                )
                Color.argb(160, Color.red(base), Color.green(base), Color.blue(base))
            } else {
                val base = resolveAndroidColor(
                    ctx,
                    if (isNight) "system_accent2_700" else "system_accent2_200",
                    if (isNight) 0xFF282E3D.toInt() else 0xFFC8CEDF.toInt()
                )
                val alpha = if (isNight) 195 else 185
                Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base))
            }

            runCatching {
                val mixColor = mixColorCtor.newInstance(1, argb, argb)
                singleCtor.newInstance(mixColor)
            }.getOrNull() ?: chain.proceed()
        }
    }

    private fun hookScrimViewOpaque(registry: HookRegistry, cl: ClassLoader) {
        val scrimViewCls = cl.findClassOrNull("com.android.systemui.scrim.ScrimView") ?: return

        registry.register(
            "qs_scrim_view_alpha",
            scrimViewCls.findMethodOrNull("setViewAlpha", Float::class.javaPrimitiveType!!)
        ) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableScrimTint && !cfg.useTranslucentBlur) {
                val alpha = chain.getArg(0) as? Float ?: 0f
                if (alpha > 0f) {
                    val args = chain.args.toTypedArray()
                    args[0] = (alpha * 0.92f).coerceIn(0f, 1f)
                    return@register chain.proceed(args)
                }
            }
            chain.proceed()
        }

        registry.register(
            "qs_scrim_view_tint",
            scrimViewCls.findMethodOrNull("setTint", Int::class.javaPrimitiveType!!)
        ) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableScrimTint && !cfg.useTranslucentBlur) {
                val view = chain.thisObject
                val ctx = runCatching {
                    view?.javaClass?.findMethodOrNull("getContext")?.invoke(view) as? Context
                }.getOrNull()
                if (ctx != null) {
                    val isNight = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
                    val base = resolveAndroidColor(
                        ctx,
                        if (isNight) "system_accent2_700" else "system_accent2_200",
                        if (isNight) 0xFF282E3D.toInt() else 0xFFC8CEDF.toInt()
                    )
                    val tinted = (base and 0x00FFFFFF) or 0xD9000000.toInt()
                    val args = chain.args.toTypedArray()
                    args[0] = tinted
                    return@register chain.proceed(args)
                }
            }
            chain.proceed()
        }
    }

    private fun resolveAndroidColor(ctx: Context, name: String, fallback: Int): Int {
        val id = ctx.resources.getIdentifier(name, "color", "android")
        if (id == 0) return fallback
        return runCatching { ctx.getColor(id) }.getOrDefault(fallback)
    }
}
