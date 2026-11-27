# ColorOS 17 Battery (`com.oplus.battery`) UI Reference

Verified against decompiled `com.oplus.battery` (`versionName=1.3.7`, `versionCode=37`, `minSdk=37`, `targetSdk=37`, `compileSdk=36`, `sharedUserId=android.uid.system`, resource prefix `0x7f`).

---

## 1. App Metadata, Processes & Entry Points

### 1.1 Application & Process Architecture (CRITICAL)

| Property | Exact Value | Source |
|---|---|---|
| **Package** | `com.oplus.battery` | `AndroidManifest.xml` |
| **Application** | `com.oplus.battery.OplusBatteryApp` | `AndroidManifest.xml`, `OplusBatteryApp.java` |
| **Default `<application>` Process** | **`com.oplus.athena`** (`android:process="com.oplus.athena"`) | `AndroidManifest.xml` |
| **UI Process** | **`com.oplus.battery:ui`** (`android:process=":ui"` on all UI Activities & `RemoteUiClientService` / `RemoteDialogService` / `StorageMonitorDialogService` / `ChargeAlertService`) | `AndroidManifest.xml` |
| **Remote / OTA Process** | `com.oplus.battery:remote` (`OTAInitListService`) | `AndroidManifest.xml` |
| **R8 Obfuscation Status** | Partially obfuscated: Activities, custom `Preference`/`View` widgets, and `PowerCurve`/`PowerSupply` views retain names; main PreferenceFragments and helpers live in obfuscated packages (`i9.*`, `b9.*`, `fb.*`, `fa.*`, `y8.*`, `r9.*`, `m6.*`). Original source names are preserved in JADX `compiled from:` headers (e.g., `i9.k0` = `PowerConsumptionFragment.java`). | `decompiled/jadx/com.oplus.battery/sources/` |

**Process Scoping Gotcha**:
- `OplusBatteryApp.onCreate()` branches on `Application.getProcessName()`:
  - `"com.oplus.athena"` (or `"com.oplus.battery"`): initializes background monitors (`OplusBatteryService`, `OGuardDataBase`, search indexables).
  - `"com.oplus.battery:ui"`: initializes UI caches (`OplusViewCache`, `COUIMaterialStateManager.x(context, 7)`), `s9.j`, and `com.oplus.powersupply.c`.
  - `"com.oplus.battery:remote"`: exits early for OTA init.
- **UI hooks MUST target process `com.oplus.battery:ui`** (NOT `com.oplus.battery` or `com.oplus.athena`). Exception: `GTModeTile` (`com.oplus.performance.GTModeTile`) is a `TileService` with no `android:process` override, so its `WindowManager` overlay (`gt_mode_activity_layout`) and `com.coui.appcompat.dialog.p` dialog run in `com.oplus.athena`!

### 1.2 Exported / Main Activities & Launch Actions

| Activity (`:ui`) | Theme | Intent Actions / Launched From |
|---|---|---|
| `com.oplus.powermanager.fuelgaue.PowerConsumptionActivity` | `@style/AppNoTitleTheme` (`0x7f120032`) | `android.intent.action.MAIN`, `com.oplus.action.powermanager` (`TopLevelBatteryPreferenceController` & `shortcuts_oplus.xml` in `com.android.settings`) |
| `com.oplus.powermanager.fuelgaue.PowerSaveActivity` | `@style/AppNoTitleTheme.PreferenceFragment` (`0x7f120036`) | `oplus.intent.action.PowerSaveActivity` |
| `com.oplus.powermanager.fuelgaue.PowerSaveDetailsActivity` | `@style/AppNoTitleTheme.PreferenceFragment` | `oplus.intent.action.PowerSaveSecondActivity` |
| `com.oplus.powermanager.fuelgaue.CustomizePowerSavingActivity` | `@style/AppNoTitleTheme.PreferenceFragment` | `oplus.intent.action.CUSTOMIZE_POWER_SAVING` |
| `com.oplus.powermanager.fuelgaue.BatteryChargeActivity` | `@style/AppNoTitleTheme.PreferenceFragment` | `oplus.intent.action.BATTERY_CHARGE` |
| `com.oplus.powermanager.fuelgaue.BatteryHealthActivity` | `@style/AppNoTitleTheme.PreferenceFragment` | `oplus.intent.action.BATTERY_HEALTH` |
| `com.oplus.powermanager.fuelgaue.PowerAdaptiveModeActivity` | `@style/AppNoTitleTheme.PreferenceFragment` | `oplus.intent.action.POWER_ADAPTIVE_MODE` |
| `com.oplus.powermanager.fuelgaue.PerformanceModeActivity` | `@style/AppNoTitleTheme.PreferenceFragment` | `com.oplus.battery.PerformanceModeActivity` |
| `com.oplus.powermanager.fuelgaue.WirelessReverseChargingActivity` | `@style/AppNoTitleTheme.PreferenceFragment` | `oplus.intent.action.WirelessReverseChargingActivity` |
| `com.oplus.powermanager.fuelgaue.PowerUsageModelActivity` | `@style/AppNoTitleTheme` | `oplus.intent.action.power_control` |
| `com.oplus.powermanager.fuelgaue.ScreenSaveScene` | `@style/AppNoTitleTheme.PreferenceFragment` | `com.oplus.battery.ScreenSaveScene` |
| `com.oplus.powermanager.superpowersave.SuperPowerSaveReminderActivity` | `@style/Theme.Panel.Reminder` | `oplus.intent.action.SuperPowerSaveReminderActivity` |
| `com.oplus.powersupply.PowerSupplyActivity` | `@style/AppNoTitleTheme.PowerSupply` (`0x7f120035`) | `com.oplus.mydevices.ACTION_DEVICE_DETAILED_PAGE`, `com.oplus.mydevices.ACTION_DEVICE_DETAILED_PANEL` |
| `com.oplus.powersupply.DeviceMoreInfoActivity` | `@style/AppNoTitleTheme.PreferenceFragment` | Launched from `PowerSupplyFragment` |
| `com.oplus.startupapp.view.StartupAppListActivity` | `@style/AppNoTitleTheme.PreferenceFragmentStartup` (`0x7f120037`) | `com.oplus.battery.permission.startup.StartupAppListActivity` |
| `com.oplus.startupapp.view.AssociateStartActivity` | `@style/AppNoTitleTheme.PreferenceFragmentStartup` | `com.oplus.battery.permission.startup.AssociateStartActivity` |
| `com.oplus.startupapp.view.PreventRecordActivity` | `@style/AppNoTitleTheme.PreferenceFragmentStartup` | `com.oplus.battery.permission.startup.LaunchRecordActivity` |
| `com.oplus.startupapp.view.OptimizationAutoStartActivity` | `@style/AppNoTitleTheme.PreferenceFragmentStartup` | `safe.intent.action.OPT_AUTO_APP_ACTIVITY` |
| `com.oplus.performance.TransparentActivity` (not exported) | `@android:style/Theme.Translucent.NoTitleBar.Fullscreen` | `android.service.quicksettings.action.QS_TILE_PREFERENCES` |

---

## 2. UI Architecture & Key Screens

### 2.1 Base Activity & Fragment Pattern

- **Battery settings**: Activities extend `com.oplus.powermanager.fuelgaue.base.BaseAppCompatActivity` (applies `ActivityDelegate`, taskbar window-insets padding, `StatusBarUtil.setStatusBarTransparentAndBlackFont`).
- **Preference fragments**: Subclass `com.oplus.powermanager.fuelgaue.base.BasePreferenceFragment` (extends `OplusHighlightPreferenceFragment`), which inflates `R.layout.preference_percent_recyclerview` (`COUIPercentWidthRecyclerView`), wires `COUIToolbar` (`@id/toolbar`) + `COUIDividerAppBarLayout` (`@id/fragment_appBarLayout`, `setGradientBlurEnabled(true)`, `setHasDivider(false)`), and hides `@id/divider_line` on modern builds.
- **Startup manager**: Activities extend `com.oplus.startupapp.common.base.BaseActivity`, hosting `ya.e` subclasses (`fb.l` = `StartupAppListFragment.java`, `fb.b`, `fb.e`).

### 2.2 Main Battery & Power Consumption Screen (`PowerConsumptionActivity`)

- **Activity layout**: `one_key_entry_activity.xml` (`0x7f0c0132`) with `@id/consumption_appBarLayout` (`COUIDividerAppBarLayout`), `@id/consumption_toolbar` (`COUIToolbar`), and `@id/consumption_content` hosting `i9.k0` (`PowerConsumptionFragment.java`).
- **Preference XML**: `res/xml/pm_consumption_summary.xml` (`0x7f140010`):
  1. **Battery Level Hero Header**: `BatteryLevelViewPreference` (`battery_level_view_preference_layout.xml`, `0x7f0c003a`) containing:
     - `@id/battery_level_text` (`40.0dp` bold `sans-serif-regular`, `textFontWeight="700"`, scaled `%` span `RelativeSizeSpan(0.3f)`).
     - `@id/battery_save_stat_animation` (`EffectiveAnimationView` inside `@id/battery_save_stat_button`).
     - `@id/battery_ui_level_view` (`com.oplus.powermanager.fuelgaue.view.batteryui.BatteryLevelView`, height `30.0dp`, rounded corner resolved from `?attr/couiRoundCornerM` / `@dimen/coui_round_corner_m`). Draws a `LinearGradient` fill whose colors depend on state: normal/VOOC (`@color/coui_color_primary_green`), >=33W or wireless (`@color/coui_color_primary_blue` when `!m6.a.I(35)`), >=100W (`@color/coui_color_primary_purple`), low power (`-14055` / `-1003520`), <=20% (`-2547437` / `-3861754`), BMS heat (`-295866`).
  2. **Battery Mode Selector**: `BatteryModeCategory` + `BatteryModePreference` (`battery_mode_preference_layout.xml`, `0x7f0c003c`), wrapped in `com.oplus.powermanager.fuelgaue.basic.customized.CardListSelectedItemLayout`. Three equal-weight columns (`@id/battery_mode_balanced_layout`, `@id/battery_mode_power_save_layout`, `@id/battery_mode_high_pref_layout`) using `@color/battery_mode_*_bg` and `@color/battery_mode_*_color`.
  3. **AI Battery Assistant**: `AiBatteryAssistantPreference` (`ai_battery_assistant_preference.xml`).
  4. **Power Usage Curve & App Ranking**: `PowerRankingCategory`:
     - `BatteryUseTimePreference` (`battery_use_time_preference_layout.xml`)
     - `PowerCurvePreference` (`curve_layout.xml`, `0x7f0c00cd`): hosts `UsageGraph` (line chart, extends `BaseUsageGraph`, `CornerPathEffect(@dimen/usage_graph_line_corner_radius)`, stroke `@dimen/usage_graph_line_width`, color `@color/curve_theme_green_color`), `BarGraph` (extends `BaseBarGraph`), `TimeUsageGraph`, `TimeBarGraph`, and `FloatingCapsuleView`.
     - `RankingTitlePreference` (`ranking_title_layout.xml`), `SipperListPreference` (`sipper_list.xml` / `power_sipper_pref.xml`), `SipperExtendPreference` (`sipper_extend_button_layout.xml`).

### 2.3 Secondary Battery, Charging, Health, GT Mode, MyDevices & Startup Pages

| Feature Page | Activity / Fragment | XML / Layout | Key Custom UI Classes |
|---|---|---|---|
| **Power Saving** | `PowerSaveActivity` -> `i9.g1` | `@xml/power_save_preference` (`0x7f140013`) | `PowerSaveLevelPicker` (`power_save_level_picker.xml`) |
| **Super Power Save Reminder** | `SuperPowerSaveReminderActivity` | `super_power_save_dialog[_big\|_middle].xml` / `activity_super_power_save_reminder.xml` | `COUIBottomSheetDialog` |
| **Battery Charge** | `BatteryChargeActivity` -> `i9.b` | `@xml/battery_charge_preference` (`0x7f140000`) | `RegularChargePowerLevelPicker`, `BypassChargeLevelPicker`, `LowPowerChargTimePicker` |
| **Battery Health** | `BatteryHealthActivity` -> `i9.h` | `@xml/battery_health_preference` (`0x7f140001`) | `COUICardInstructionPreference` (`description`), `BatteryHealthDataPreference` (`battery_health_data.xml`, `0x7f0c0038`; hardcoded `#FF6C61`/`#DB382C` <80% and `#5476FF`/`#2D40E9` calculating), `BatteryHealthWarningPreference` (`battery_health_warning.xml`) |
| **Performance / GT Mode** | `PerformanceModeActivity` -> `b9.a`; `GTModeTile` | `@xml/performance_mode_preference`, `gt_mode_activity_layout.xml` (`0x7f0c00ee`) | `GTModeTile.s()` adds full-screen `WindowManager` `TYPE_STATUS_BAR_SUB_PANEL` (`2015`) overlay (`@id/gt_mode_iv` `AnimationDrawable`, `@id/gt_mode_background` fade); `GTModeTile` confirm dialog uses `com.coui.appcompat.dialog.p` (`R.style.Theme_Demo`) |
| **MyDevices / PowerSupply** | `PowerSupplyActivity` / `PowerSupplyQuickPanelActivity` -> `PowerSupplyFragment` / `PowerSupplyQuickPanelFragment` | `@xml/power_supply_preference` (`0x7f140014`), `power_supply_quick_panel[_large].xml` | `COUIBottomSheetDialogFragment` (`setBlurBackground(true)`, `setCouiPanelEdgeToEdgeEnable(true)`), `DeviceUnplugPreference`, `DeviceImagePreference`, `DeviceTwoInfoPreference`, `DeviceFourInfoPreference` (`device_four_info_preference_layout.xml`), `DeviceThreeLinesPreference`, `DeviceExceptionsRecordPreference` |
| **Startup / Auto-launch** | `StartupAppListActivity` -> `fb.l` (`StartupAppListFragment`) | `activity_permission_startup_top.xml` (`0x7f0c0020`), `@xml/oplus_permission_startup_app_list` | `StartupPreference` (`preference_startup.xml`), `StartupSearchBehavior` |

---

## 3. Theming, Colors & Dimensions

### 3.1 Key Themes (`res/values/styles.xml`)

- **`@style/AppNoTitleTheme` (`0x7f120032`)**: parent `@style/Theme.Demo`, `android:colorBackground=@color/battery_ui_preference_background`, `android:windowBackground=?couiColorBackgroundWithCard`, `android:navigationBarColor=?couiColorBackgroundWithCard`, `preferenceTheme=@style/PreferenceThemeOverlay.COUITheme`, `windowNoTitle=true`.
- **`@style/AppNoTitleTheme.PreferenceFragment` (`0x7f120036`)**: parent `@style/AppNoTitleTheme`, `preferenceTheme=@style/PreferenceThemeOverlay.FullScreen`, `preferenceStyle=@style/Preference.COUI`, `switchPreferenceStyle=@style/Preference.COUI.SwitchPreference`.
- **`@style/AppNoTitleTheme.PowerSupply` (`0x7f120035`)**: transparent floating host (`windowIsTranslucent=true`, `windowBackground=@android:color/transparent`, `backgroundDimEnabled=false`, `enforceStatusBarContrast=false`, `enforceNavigationBarContrast=false`) for `COUIBottomSheetDialogFragment`.
- **`@style/AppNoTitleTheme.PreferenceFragmentStartup` (`0x7f120037`)**: parent `@style/Theme.COUI.Main`, `forceDarkAllowed=true`, `isLightTheme=true`, `enableFollowSystemForceDarkRank=true`.

### 3.2 Key Colors & Dimens

| Resource | Light (`values/colors.xml`) | Night (`values-night/colors.xml`) | Usage |
|---|---|---|---|
| `battery_ui_preference_background` | `#ffffffff` | `#ff191919` | Root activity/preference background |
| `battery_card_background` | `#ffffffff` | `#ff383838` | Card surfaces |
| `battery_card_progress_background` | `#fff1f1f1` | `#1affffff` | Progress track |
| `battery_mode_balanced_bg` / `_color` | `#1400bd13` / `#00990f` | `#1a24b232` / inherited | Balanced mode chip |
| `battery_mode_power_save_bg` / `_color` | `#26e19f04` / `#db9a00` | `#1ae5a100` / inherited | Power save chip |
| `battery_mode_high_perf_bg` / `_color` | `#140066ff` / `#0080ff` | `#261a8cff` / inherited | High perf chip |
| `curve_theme_discharge_color` | (from light) | `#3980ea` | Discharge curve stroke/fill |
| `bar_graph_bar_half_width` | `9.3dp` (`11.0dp` medium, `16.0dp` tablet) | — | `BarGraph` column half-width |

---

## 4. Concrete UI Hook Entry Points & Gotchas

1. **Process filter**: Always check `lpparam.processName.equals("com.oplus.battery:ui")` for all UI pages (`PowerConsumptionActivity`, `BatteryHealthActivity`, `PowerSupplyActivity`, `StartupAppListActivity`). Hook `com.oplus.athena` only for `GTModeTile` overlay/dialog or background services.
2. **Battery Level Hero Card**:
   - `com.oplus.powermanager.fuelgaue.view.batteryui.BatteryLevelView.b(Canvas, float, float)` — controls gradient colors, track fill (`872415231`), uncharged track (`520093696`), and corner radius (`c()`). Note `setForceDarkAllowed(false)` in `onMeasure`.
   - `com.oplus.powermanager.fuelgaue.basic.customized.BatteryLevelViewPreference.B()` — formats `40dp` level text and `0.3f` `%` span.
3. **Power Curve & Bar Chart**:
   - `com.oplus.powermanager.powercurve.graph.UsageGraph` (`F(Canvas)`) and `BaseUsageGraph` / `BaseBarGraph` — note `curve_layout.xml` sets `android:forceDarkAllowed="false"` on `@id/usage_graph_layout`.
   - `com.oplus.powermanager.powercurve.graph.PowerCurvePreference.B(androidx.preference.l)` — binds `UsageGraph`, `BarGraph`, `TimeUsageGraph`, `TimeBarGraph`.
4. **Hardcoded Colors Gotcha**: `BatteryLevelView.b()` and `BatteryHealthDataPreference.n()` use hardcoded `Color.parseColor("#FF6C61")`/`#DB382C` and integer ARGB literals (`-14055`, `-1003520`, `-15149270`, etc.) instead of theme attributes — skinning these requires hooking the Java methods, not just overlay colors.
5. **Startup Manager**: `fb.l` (`StartupAppListFragment`), `fb.g` (adapter inflating `preference_startup.xml`), `com.oplus.startupapp.common.base.BaseActivity`.
