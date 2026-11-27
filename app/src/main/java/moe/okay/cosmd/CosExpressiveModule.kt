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
import moe.okay.cosmd.hooks.widget.CouiCardListHook
import moe.okay.cosmd.hooks.widget.CouiSwitchHook
import moe.okay.cosmd.hooks.widget.CouiThemeRejectHook

/**
 * LibXposed API 101/102 module entry point for ColorOS 17 Material 3 Expressive theming.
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
                reg.logInfo("Attaching M3 Expressive SystemUI hooks in $processName")
                NotificationShadeHook.install(reg, param.classLoader)
                ControlCenterHook.install(reg, param.classLoader)
                VolumePanelHook.install(reg, param.classLoader)
                CouiSwitchHook.install(reg, param.classLoader)
            }
            param.packageName == WIRELESS_SETTINGS_PKG && processName == WIRELESS_SETTINGS_PKG -> {
                initConfigSync()
                val reg = HookRegistry(this).also { registry = it }
                reg.logInfo("Attaching M3 Expressive WirelessSettings hooks in $processName")
                CouiThemeRejectHook.install(reg, param.classLoader)
                CouiSwitchHook.install(reg, param.classLoader)
                CouiCardListHook.install(reg, param.classLoader)
            }
            param.packageName in COUI_SYSTEM_PKGS -> {
                initConfigSync()
                val reg = HookRegistry(this).also { registry = it }
                reg.logInfo("Attaching M3 Expressive COUI widget hooks in ${param.packageName}")
                CouiThemeRejectHook.install(reg, param.classLoader)
                CouiSwitchHook.install(reg, param.classLoader)
                CouiCardListHook.install(reg, param.classLoader)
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
            putBoolean(ModuleConfig.KEY_COUI_WIDGETS, cfg.enableCouiWidgets)
            putBoolean(ModuleConfig.KEY_QS_CORNER_MORPH, cfg.enableQsCornerMorph)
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
                enableScrimTint = state.getBoolean(ModuleConfig.KEY_SCRIM_TINT, true),
                enableCouiWidgets = state.getBoolean(ModuleConfig.KEY_COUI_WIDGETS, true),
                enableQsCornerMorph = state.getBoolean(ModuleConfig.KEY_QS_CORNER_MORPH, true)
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
        private val COUI_SYSTEM_PKGS = setOf(
            "com.android.settings",
            "com.oplus.notificationmanager",
            "com.oplus.battery",
            "com.oplus.eyeprotect",
            "com.oplus.securitypermission"
        )
    }
}
