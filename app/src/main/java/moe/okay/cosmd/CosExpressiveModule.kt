package moe.okay.cosmd

import android.content.SharedPreferences
import android.os.Bundle
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.ControlCenterHook
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.NotificationShadeHook
import moe.okay.cosmd.hooks.VolumePanelHook
import moe.okay.cosmd.hooks.WirelessInlineDetailHook

/**
 * LibXposed API 101/102 module entry point for ColorOS 17 SystemUI M3 Expressive theming.
 */
class CosExpressiveModule : XposedModule() {

    private var processName: String = ""
    private var isSystemServer: Boolean = false
    private var registry: HookRegistry? = null
    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        processName = param.processName
        isSystemServer = param.isSystemServer
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (isSystemServer || !param.isFirstPackage) return

        when {
            param.packageName == SYSTEMUI_PKG && processName == SYSTEMUI_PKG -> {
                initConfigSync()
                val reg = HookRegistry(this).also { registry = it }
                reg.logInfo("Attaching M3 Expressive hooks in $processName")
                NotificationShadeHook.install(reg, param.classLoader)
                ControlCenterHook.install(reg, param.classLoader)
                VolumePanelHook.install(reg, param.classLoader)
            }
            param.packageName == WIRELESS_SETTINGS_PKG && processName == WIRELESS_SETTINGS_PKG -> {
                initConfigSync()
                val reg = HookRegistry(this).also { registry = it }
                reg.logInfo("Attaching M3 Expressive inline detail hooks in $processName")
                WirelessInlineDetailHook.install(reg, param.classLoader)
            }
        }
    }

    override fun onHotReloading(param: HotReloadingParam): Boolean {
        val cfg = ModuleConfig.current
        param.setSavedInstanceState(Bundle().apply {
            putBoolean(ModuleConfig.KEY_ENABLED, cfg.enabled)
            putBoolean(ModuleConfig.KEY_NOTIFICATION_SHADE, cfg.enableNotificationShade)
            putBoolean(ModuleConfig.KEY_CONTROL_CENTER, cfg.enableControlCenter)
            putBoolean(ModuleConfig.KEY_VOLUME_PANEL, cfg.enableVolumePanel)
            putBoolean(ModuleConfig.KEY_TRANSLUCENT_BLUR, cfg.useTranslucentBlur)
            putBoolean(ModuleConfig.KEY_SPRING_MORPH, cfg.enableSpringMorph)
            putBoolean(ModuleConfig.KEY_EMPHASIZED_TYPE, cfg.enableEmphasizedType)
            putBoolean(ModuleConfig.KEY_SCRIM_TINT, cfg.enableScrimTint)
        })
        return true
    }

    override fun onHotReloaded(param: HotReloadedParam) {
        val state = param.savedInstanceState as? Bundle
        if (state != null) {
            ModuleConfig.current = ModuleConfig(
                enabled = state.getBoolean(ModuleConfig.KEY_ENABLED, true),
                enableNotificationShade = state.getBoolean(ModuleConfig.KEY_NOTIFICATION_SHADE, true),
                enableControlCenter = state.getBoolean(ModuleConfig.KEY_CONTROL_CENTER, true),
                enableVolumePanel = state.getBoolean(ModuleConfig.KEY_VOLUME_PANEL, true),
                useTranslucentBlur = state.getBoolean(ModuleConfig.KEY_TRANSLUCENT_BLUR, false),
                enableSpringMorph = state.getBoolean(ModuleConfig.KEY_SPRING_MORPH, true),
                enableEmphasizedType = state.getBoolean(ModuleConfig.KEY_EMPHASIZED_TYPE, true),
                enableScrimTint = state.getBoolean(ModuleConfig.KEY_SCRIM_TINT, true)
            )
        }
        registry?.rebindHotReloadHandles(param.oldHookHandles)
    }

    private fun initConfigSync() {
        runCatching {
            val prefs = getRemotePreferences(ModuleConfig.PREF_GROUP)
            ModuleConfig.current = ModuleConfig.loadFrom(prefs)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, _ ->
                ModuleConfig.current = ModuleConfig.loadFrom(sp)
            }
            prefsListener = listener
            prefs.registerOnSharedPreferenceChangeListener(listener)
        }.onFailure { err ->
            registry?.logWarn("RemotePreferences unavailable; using defaults", err)
        }
    }

    companion object {
        private const val SYSTEMUI_PKG = "com.android.systemui"
        private const val WIRELESS_SETTINGS_PKG = "com.oplus.wirelesssettings"
    }
}
