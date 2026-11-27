package moe.okay.cosmd.config

import android.content.SharedPreferences

/**
 * Runtime configuration synced between the settings UI and SystemUI via RemotePreferences.
 */
data class ModuleConfig(
    val enabled: Boolean = true,
    val enableNotificationShade: Boolean = true,
    val enableControlCenter: Boolean = true,
    val enableVolumePanel: Boolean = true,
    val useTranslucentBlur: Boolean = false,
    val enableSpringMorph: Boolean = true,
    val enableEmphasizedType: Boolean = true,
    val enableScrimTint: Boolean = true,
    val enableCouiWidgets: Boolean = true,
    val enableQsCornerMorph: Boolean = true,
    val enableQsLottieFallback: Boolean = true,
    val enableMaterialFolder: Boolean = true
) {
    fun saveTo(prefs: SharedPreferences) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_NOTIFICATION_SHADE, enableNotificationShade)
            .putBoolean(KEY_CONTROL_CENTER, enableControlCenter)
            .putBoolean(KEY_VOLUME_PANEL, enableVolumePanel)
            .putBoolean(KEY_TRANSLUCENT_BLUR, useTranslucentBlur)
            .putBoolean(KEY_SPRING_MORPH, enableSpringMorph)
            .putBoolean(KEY_EMPHASIZED_TYPE, enableEmphasizedType)
            .putBoolean(KEY_SCRIM_TINT, enableScrimTint)
            .putBoolean(KEY_COUI_WIDGETS, enableCouiWidgets)
            .putBoolean(KEY_QS_CORNER_MORPH, enableQsCornerMorph)
            .putBoolean(KEY_QS_LOTTIE_FALLBACK, enableQsLottieFallback)
            .putBoolean(KEY_MATERIAL_FOLDER, enableMaterialFolder)
            .apply()
    }

    companion object {
        const val PREF_GROUP = "cos_m3e_config"

        const val KEY_ENABLED = "enabled"
        const val KEY_NOTIFICATION_SHADE = "enable_notification_shade"
        const val KEY_CONTROL_CENTER = "enable_control_center"
        const val KEY_VOLUME_PANEL = "enable_volume_panel"
        const val KEY_TRANSLUCENT_BLUR = "use_translucent_blur"
        const val KEY_SPRING_MORPH = "enable_spring_morph"
        const val KEY_EMPHASIZED_TYPE = "enable_emphasized_type"
        const val KEY_SCRIM_TINT = "enable_scrim_tint"
        const val KEY_COUI_WIDGETS = "enable_coui_widgets"
        const val KEY_QS_CORNER_MORPH = "enable_qs_corner_morph"
        const val KEY_QS_LOTTIE_FALLBACK = "enable_qs_lottie_fallback"
        const val KEY_MATERIAL_FOLDER = "enable_material_folder"

        @Volatile
        var current: ModuleConfig = ModuleConfig()

        fun loadFrom(prefs: SharedPreferences): ModuleConfig {
            return ModuleConfig(
                enabled = prefs.getBoolean(KEY_ENABLED, true),
                enableNotificationShade = prefs.getBoolean(KEY_NOTIFICATION_SHADE, true),
                enableControlCenter = prefs.getBoolean(KEY_CONTROL_CENTER, true),
                enableVolumePanel = prefs.getBoolean(KEY_VOLUME_PANEL, true),
                useTranslucentBlur = prefs.getBoolean(KEY_TRANSLUCENT_BLUR, false),
                enableSpringMorph = prefs.getBoolean(KEY_SPRING_MORPH, true),
                enableEmphasizedType = prefs.getBoolean(KEY_EMPHASIZED_TYPE, true),
                enableScrimTint = prefs.getBoolean(KEY_SCRIM_TINT, true),
                enableCouiWidgets = prefs.getBoolean(KEY_COUI_WIDGETS, true),
                enableQsCornerMorph = prefs.getBoolean(KEY_QS_CORNER_MORPH, true),
                enableQsLottieFallback = prefs.getBoolean(KEY_QS_LOTTIE_FALLBACK, true),
                enableMaterialFolder = prefs.getBoolean(KEY_MATERIAL_FOLDER, true)
            )
        }
    }
}
