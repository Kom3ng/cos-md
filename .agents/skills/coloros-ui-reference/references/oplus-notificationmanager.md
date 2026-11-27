# ColorOS 17 Notification Manager (`com.oplus.notificationmanager`) UI Reference

Verified against decompiled `com.oplus.notificationmanager` (`versionName=17.100.016`, `versionCode=17100016`, `minSdk=33`, `targetSdk=37`, `compileSdk=37`, `sharedUserId=android.uid.system`, resource prefix `0x7f`).

---

## 1. App Metadata, Processes & Entry Points

### 1.1 Application & Process Architecture (CRITICAL)

| Property | Exact Value | Source |
|---|---|---|
| **Package** | `com.oplus.notificationmanager` | `AndroidManifest.xml` |
| **Application** | `com.oplus.notificationmanager.NotificationManagerApplication` (`@HiltAndroidApp`) | `AndroidManifest.xml`, `NotificationManagerApplication.java` |
| **Root Theme** | `@style/AppBaseDayNight` (`0x7f11002f`) | `AndroidManifest.xml` |
| **Processes** | **`:ui`** (`com.oplus.notificationmanager:ui`) for almost all notification, Live Alerts, Zen Mode, and AOD surface Activities; **main process (`com.oplus.notificationmanager`)** for `QSPersonalityActivity`, `OplusNightLightActivity`, `MiniCapsuleUserAgreementActivity`, `QsSceneAssistantPrivacyActivity`, `KeyguardLauncherSettingsActivity`, and `OplusDeviceStateTransferActivity`; **`:mcs`** for `NotificationStatusManagerService`. | `AndroidManifest.xml` |
| **R8 Obfuscation Status** | **Largely unobfuscated**: Activity, Fragment, Preference, ViewHolder, and ViewModel classes under `com.oplus.notificationmanager.*`, `com.oplus.fluidseeding.*`, `com.oplus.zenmode.*`, `com.oplus.qs.*`, and `com.oplus.keyguard.*` retain full readable names. | `decompiled/jadx/com.oplus.notificationmanager/sources/` |

**Process Gotcha**:
- Notification Center / App Notification / Live Alerts / Zen Mode UI hooks MUST run in **`com.oplus.notificationmanager:ui`**.
- **QS Personality / Tile Shape** (`QSPersonalityActivity`) and **Lockscreen Settings** (`KeyguardLauncherSettingsActivity`) have no `android:process` attribute and therefore run in the **main process `com.oplus.notificationmanager`**, NOT `:ui`!

### 1.2 Key Activities & Launch Actions

| Activity | Process | Theme | Intent Actions |
|---|---|---|---|
| `NotificationCenterActivity` | `:ui` | `@style/AppNoTitleThemeCompat.NotificationCenterPreferenceFragment` (`0x7f110038`) | `android.intent.action.MAIN`, `com.oplus.notificationmanager.app` (launched by `com.android.settings` `SettingsActivityPlugin`) |
| `AppNotificationSettingsActivity` | `:ui` | `@style/AppNoTitleThemeCompat.AppNotificationSettingsPreferenceFragment` (`0x7f110035`) | `android.intent.action.MAIN`, `com.oplus.notificationmanager.app.detail` |
| `ChannelNotificationSettingsActivity` | `:ui` | `@style/AppNoTitleThemeCompat.AppNotificationSettingsPreferenceFragment` | `com.oplus.notificationmanager.app.detail.channel` |
| `LockScreenShowTypeActivity` | `:ui` | `@style/AppNoTitleThemeCompat.SearchSupportedPreferenceFragment` (`0x7f11003a`) | `com.oplus.notificationmanager.action.ON_LOCK_SCREEN_SELECTION` |
| `BannerShowTypeActivity` | `:ui` | `@style/AppNoTitleThemeCompat.SearchSupportedPreferenceFragment` | `com.oplus.notificationmanager.action.ON_BANNER_SELECTION` |
| `GlobalBadgeSettingsActivity` | `:ui` | `@style/AppNoTitleThemeCompat.SearchSupportedPreferenceFragment` | `com.oplus.notificationmanager.action.GLOBAL_BADGE_SETTINGS_ACTIVITY` |
| `MoreSettingActivity` | `:ui` | `@style/AppNoTitleThemeCompat.AppPreferenceFragment` | `com.oplus.notificationmanager.action.MORE_SETTING` |
| `FluidSeedingSettingMainActivity` | `:ui` | `@style/AppNoTitleThemeCompat.SearchSupportedPreferenceFragment` | `oplus.fluid.seeding.settings.main` (Live Alerts / Fluid Cloud) |
| `FluidSeedingItemDetailActivity` | `:ui` | `@style/AppNoTitleThemeCompat.AppPreferenceFragment` | `com.oplus.notificationmanager.action.activity.FLUID_SEED_SERVICE_SETTING_APP_DETAIL` |
| `QsCenterActivity` | `:ui` | `@style/AppNoTitleThemeCompat.AppPreferenceWithAppBarBlurFragment` (`0x7f110037`) | `com.oplus.notificationmanager.action.QS_CENTER_SHOW` |
| `NotificationHistoryActivity` | `:ui` | `@style/AppNoTitleThemeCompat.PreferenceFragment` | `oplus.notificationmanager.notificationhistory.history.NOTIFICATIONHISTORY` |
| `ZenModeSettingsActivity` | `:ui` | `@style/ZenAppNoTitleTheme.PreferenceFragment.AppBarBlur` | `android.settings.ZEN_MODE_SETTINGS`, `android.settings.ZEN_MODE_PRIORITY_SETTINGS` |
| `QSPersonalityActivity` | **main** | `@style/PersonalityActivityTheme` (`0x7f110238`) | `oplus.intent.action.QS_PERSONALITY` |
| `KeyguardLauncherSettingsActivity` | **main** | `@style/AppNoTitleTheme.PreferenceFragment` | `oplus.keyguard.action.KEYGUARD_SETTING` |
| `AodSurfaceHomeActivity` | `:ui` | `@style/SurfaceHomeTheme` | `oplus.aod.action.SURFACE_SETTING_HOME_PREVIEW` |

---

## 2. UI Architecture & Key Screens

### 2.1 Notifications & Quick Settings Home (`NotificationCenterActivity`)

- **Base Hierarchy**: `BasePreferenceActivity` -> `BaseAppListPreferenceActivity` -> `NotificationCenterActivity`.
  - Layout: `activity_notification_center.xml` (`0x7f0c0022`), hosts `com.oplus.notificationmanager.fragments.main.NotificationCenterFragment` (extends `SearchViewSupportedFragment` -> `BasePreferenceFragment` -> `COUIPreferenceWithAppbarFragment`).
- **Preference XML**: `@xml/app_notification_center` (`0x7f130002`):
  - Top shortcuts: `customize_status_bar_setting_key` (Status Bar), `customize_qs_center_setting_key` (Quick Settings -> `QsCenterActivity`), `seeding_settings_show_jum_key` (Live Alerts -> `FluidSeedingSettingMainActivity`).
  - **Visual 3-Column Preview Selector**: `NotificationTypeSelectionPreference` (`notification_type_selection_preference.xml`, `0x7f0c0149`) inside `CustomCategory`:
    - 3 clickable preview tiles (`CustomAppCompatImageView` + `TextView` status) for **Lock screen**, **Banner**, and **App icon badges**, styled via `LockScreenTypeSelectionStyle` / `LockScreenResourceConfig`, with `COUIPressFeedbackHelper(view, 0)` press animation.
  - **App Notification List**: `NotificationCenterPopupTitlePreferenceCategory` + `NotificationCenterPopupTitlePreference` + `TabPreference` (`tab_preference.xml`) + `AppNotificationSettingAdapter` (`AppNotificationSettingViewHolder` -> `JumpAndSwitchPreferenceLikeViewHolder`).

### 2.2 Per-App & Channel Notification Pages

- **App Detail (`AppNotificationSettingsActivity`)**: extends `AppPreferenceActivity`, obtains fragment via `AppFragmentFactory.getAppFragment(FragmentArgs)` (`AppNotificationSettingsFragmentCompat`, `AppNotificationSettingsFragmentSmallAppNew`, or `AppNotificationSettingsFragmentSmallAppOld`).
- **Preference XML**: `@xml/app_notification_setting_norm` (`0x7f130006`):
  - `shown_as_live_alert_enable_key`: Live Alerts per-app switch.
  - **3-Column Lock / Banner / Badge Card**: `LockBannerBadgePreference` (`lock_banner_badge_preference.xml`, `0x7f0c0105`, inside `COUICardListSelectedItemLayout`) or `LockBadgeBannerPreference` (`lock_badge_banner_preference.xml`, `0x7f0c0104`). Each tile displays an illustration (`@drawable/lockscreen_list_standard`, `@drawable/ic_home_banner_notification_background`, `@drawable/ic_home_notification_badge_number_background`) inside a `forceDarkAllowed="false"` container, a `12.0sp` `?couiColorSecondNeutral` label, and a `COUICheckBox`.
  - Bubbles (`key_app_bubble`), hide lockscreen content (`app_hide_detail`), sound/vibrate/DND bypass, and dynamic channel list (`channel_category`) opening `ChannelNotificationSettingsActivity` -> `ChannelNotificationSettingsFragment` (`@xml/app_notification_setting_preference_channel_setting`).

### 2.3 Lockscreen, Banner, Badge, Live Alerts & QS Personality

- **Lock Screen Notifications (`LockScreenShowTypeActivity`)**: `@xml/fragment_lock_screen_show_type` (`0x7f130015`) with `LockScreenViewPagerPreference` (`lockscreen_viewpager_preference.xml`, carousel preview) and `LockScreenNotificationModePreference` (`lock_screen_notification_mode_preference.xml`, selected radio tint `@color/lockscreen_mode_radio_selected_color` = `#0080ff`).
- **Banner Notifications (`BannerShowTypeActivity`)**: `@xml/fragment_banner_show_type` (`0x7f13000f`) with `global_banner_switch`, `key_banner_suppress_policy`, `key_reply_in_floating_window`, `key_full_screen_simple_banner_switch`.
- **Live Alerts / Fluid Cloud (`FluidSeedingSettingMainActivity` -> `SeedingSettingMainFragment`)**: layout `activity_seeding_setting.xml` (`0x7f0c0024`), `@xml/fragment_fluid_seeding_settings_main_new` (`0x7f130013`).
  - Top carousel: `SeedingGuideInfoPreferenceV2` (`fluid_seeding_settings_guiding_view.xml`, `0x7f0c00ed`) wrapping `CarouselViewPager` (`OplusViewPager`) + `COUIPageIndicator` + `fluid_seeding_settings_carousel_card.xml` with `EffectiveAnimationView` loading `res_dark/` vs `res_light/` Lottie JSONs (`seeding_switch_capsules.json`, `seeding_pull_into_msg_center.json`).
- **QS Center & Personality**:
  - `QsCenterActivity` -> `QsCenterFragment` (`@xml/fragment_qs_center_show`, `0x7f130017`) with `QsCenterModePreference` (`qs_center_show_guide_info.xml`).
  - `QSPersonalityActivity` (`status_bar_qs_personality_activity.xml`, `0x7f0c0177`) renders live mock Control Center preview (`status_bar_qs_personality_selector_holder[_open_mode|_tablet].xml`) and `COUIRecyclerView` grid of tile `ShapeMode`s (`ShapeAdapter`).

---

## 3. Theming, Colors & Dimensions

### 3.1 Key Themes (`res/values/styles.xml`)

- **`@style/AppBaseDayNight` (`0x7f11002f`)**: parent `@style/Theme.COUI.Main`, `forceDarkAllowed=true`, `isLightTheme=true`, `enableFollowSystemForceDarkRank=true`.
- **`@style/AppNoTitleThemeCompat.NotificationCenterPreferenceFragment` (`0x7f110038`)**: `windowBackground=?couiColorBackgroundWithCard`, `statusBarColor=?couiColorBackgroundWithCard`, `navigationBarColor=?couiColorBackgroundWithCard`, `paddingSize=small`, `preferenceTheme=@style/NotificationCenterFullScreen`.
- **`@style/AppNoTitleThemeCompat.AppPreferenceWithAppBarBlurFragment` (`0x7f110037`)**: uses `PreferenceThemeOverlay.COUITheme.AppBarBlur.FullScreen`.
- **`@style/PersonalityActivityTheme` (`0x7f110238`)**: parent `@style/Theme.COUI.Main` (in main process).

### 3.2 Key Colors (Light / Night)

| Resource | Light (`values/colors.xml`) | Night (`values-night/colors.xml`) |
|---|---|---|
| `lockscreen_mode_radio_selected_color` | `#0080ff` | — |
| `global_badge_dialog_item_bg_color` | `#ffffffff` | `#4c4c4c` |
| `global_badge_dialog_item_highlight_stroke_color` | `#2dc84e` | — |
| `qs_personality_phone_bg_fill_color` / `_stroke_color` | — | `#2e3642` / `#666666` |
| `qs_personality_common_bg_color` / `notification_view_bg_color` | — | `#45494d` |
| `notificationmanager_app_settings_launch_background` | — | `#1a1a1a` |

---

## 4. Concrete UI Hook Entry Points & Gotchas

1. **Dual-Process Gotcha**: Hook `com.oplus.notificationmanager:ui` for `NotificationCenterActivity`, `AppNotificationSettingsActivity`, `LockScreenShowTypeActivity`, `FluidSeedingSettingMainActivity`, `QsCenterActivity`, and `ZenModeSettingsActivity`; hook **`com.oplus.notificationmanager` (main process)** for `QSPersonalityActivity` and `KeyguardLauncherSettingsActivity`.
2. **Material Blur Registration**: `NotificationManagerApplication.initMaterialEffectState(Context)` registers `COUIMaterialStateManager.registerMaterialStateObserver(..., 3)`.
3. **Preview Card Hooks**:
   - `NotificationTypeSelectionPreference.applyTypeSelectionStyle(...)` & `updateItemViewStatus()` — top 3-tile preview card in `NotificationCenterFragment`.
   - `LockBannerBadgePreference` / `LockBadgeBannerPreference` (`onBindViewHolder`) — 3-tile preview + `COUICheckBox` card on per-app notification screen.
   - `SeedingGuideInfoPreferenceV2.initView(View)` — Live Alerts carousel Lottie animation assets (`res_light/` vs `res_dark/`).
4. **QS Tile Shape Preview**: `QSPersonalityActivity` (`updateViewRectangleBackground`, `updateViewOvalBackground`, `updateBrightnessVolume`) dynamically builds `GradientDrawable` and corner radii for the Control Center shape selector preview.
