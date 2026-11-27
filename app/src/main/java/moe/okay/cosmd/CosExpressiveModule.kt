package moe.okay.cosmd

import android.content.SharedPreferences
import android.os.Bundle
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.launcher.LauncherFolderHook
import moe.okay.cosmd.hooks.systemui.NotificationExpressiveHook
import moe.okay.cosmd.hooks.systemui.QsDrawableHook
import moe.okay.cosmd.hooks.systemui.QsHighlightCornerHook
import moe.okay.cosmd.hooks.systemui.QsLottieHook
import moe.okay.cosmd.hooks.systemui.QsVerticalSliderHook
import moe.okay.cosmd.hooks.systemui.ScrimHook
import moe.okay.cosmd.hooks.systemui.ShadeHeaderForegroundHook
import moe.okay.cosmd.hooks.systemui.VolumeDialogHook
import moe.okay.cosmd.hooks.widget.CouiCardListHook
import moe.okay.cosmd.hooks.widget.CouiPopupHook
import moe.okay.cosmd.hooks.widget.CouiSwitchHook
import moe.okay.cosmd.hooks.widget.CouiThemeRejectHook

/**
 * LibXposed API 101/102 module entry point following COUI Expressive's RRO + surgical-hook
 * architecture for ColorOS 17 (API 37).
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
                reg.logInfo("Attaching COUI Expressive SystemUI hooks in $processName")
                QsDrawableHook.install(reg, param.classLoader)
                QsLottieHook.install(reg, param.classLoader)
                QsHighlightCornerHook.install(reg, param.classLoader)
                QsVerticalSliderHook.install(reg, param.classLoader)
                ScrimHook.install(reg, param.classLoader)
                ShadeHeaderForegroundHook.install(reg, param.classLoader)
                VolumeDialogHook.install(reg, param.classLoader)
                NotificationExpressiveHook.install(reg, param.classLoader)
                CouiSwitchHook.install(reg, param.classLoader)
                CouiPopupHook.install(reg, param.classLoader)
            }
            param.packageName == WIRELESS_SETTINGS_PKG || param.packageName in COUI_SYSTEM_PKGS -> {
                initConfigSync()
                val reg = HookRegistry(this).also { registry = it }
                reg.logInfo("Attaching COUI Expressive widget hooks in ${param.packageName}")
                CouiThemeRejectHook.install(reg, param.classLoader)
                CouiSwitchHook.install(reg, param.classLoader)
                CouiCardListHook.install(reg, param.classLoader)
                CouiPopupHook.install(reg, param.classLoader)
            }
            param.packageName == LAUNCHER_PKG && processName == LAUNCHER_PKG -> {
                val cl = param.classLoader
                initConfigSync { LauncherFolderHook.refreshAllFolders(cl) }
                val reg = HookRegistry(this).also { registry = it }
                reg.logInfo("Attaching COUI Expressive Launcher hooks in $processName")
                LauncherFolderHook.install(reg, cl)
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
            putBoolean(ModuleConfig.KEY_QS_LOTTIE_FALLBACK, cfg.enableQsLottieFallback)
            putBoolean(ModuleConfig.KEY_MATERIAL_FOLDER, cfg.enableMaterialFolder)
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
                enableQsCornerMorph = state.getBoolean(ModuleConfig.KEY_QS_CORNER_MORPH, true),
                enableQsLottieFallback = state.getBoolean(ModuleConfig.KEY_QS_LOTTIE_FALLBACK, true),
                enableMaterialFolder = state.getBoolean(ModuleConfig.KEY_MATERIAL_FOLDER, true)
            )
        }
        registry?.rebindHotReloadHandles(param.oldHookHandles)
    }

    private fun initConfigSync(onChanged: (() -> Unit)? = null) {
        runCatching {
            val prefs = getRemotePreferences(ModuleConfig.PREF_GROUP)
            ModuleConfig.current = ModuleConfig.loadFrom(prefs)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, _ ->
                ModuleConfig.current = ModuleConfig.loadFrom(sp)
                onChanged?.invoke()
            }
            prefsListener = listener
            prefs.registerOnSharedPreferenceChangeListener(listener)
        }.onFailure { err ->
            registry?.logWarn("RemotePreferences unavailable; using defaults", err)
        }
    }

    companion object {
        private const val SYSTEMUI_PKG = "com.android.systemui"
        private const val LAUNCHER_PKG = "com.android.launcher"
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
