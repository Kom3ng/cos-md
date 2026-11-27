# `com.android.settings` ColorOS UI Reference

- **APK Metadata**: `com.android.settings` | Version `17.0.0` (`17000000`) | Target/Compile SDK `33`/`37` | `sharedUserId="android.uid.system"`
- **Application Class**: `com.oplus.settings.SettingsApplicationEx` (extends `SettingsApplication`, implements `OnMaterialStateChangeListener`)
  - Skips heavy init (`WorkDispatch.init()`, `Adaptor.initAdaptor(this)`, `COUIMaterialStateManager`, blur flag `sIsBlurBackground`) in the `:background` process.
  - App-level manifest theme: `@style/AppBaseTheme.NoActionBar` (`0x7f160064`), `appComponentFactory="androidx.core.app.CoreComponentFactory"`.

---

## 1. Manifest, Themes & Entry Activities

### Entry Activities (`AndroidManifest.xml`)

| Component | Exported / Mode | Intent Actions / Role | Manifest `android:theme` (Hex) |
| --- | --- | --- | --- |
| `com.oplus.settings.feature.homepage.OplusSettingsHomepageActivity` | `exported=true`, `taskAffinity="com.android.settings.root"` | Main Settings launcher (`android.settings.SETTINGS`) | `@style/Theme.Settings.Home.Oplus` (`0x7f160836`) |
| `com.android.settings.Settings` (activity-alias) | `targetActivity="OplusSettingsHomepageActivity"` | Standard AOSP Settings entrypoint alias | Inherited (`0x7f160836`) |
| `com.oplus.settings.feature.homepage.OplusDeepLinkHomepageActivity` | `exported=true`, `enabled=false` (toggled by `CompatWindowUtil.enableTwoPaneDeepLinkActivityIfNecessary`) | Two-pane / large-screen deep link (`android.settings.SETTINGS_EMBED_DEEP_LINK_ACTIVITY`) | `@style/Theme.Settings.Home.Oplus.NoAnimation` (`0x7f160837`) |
| `com.oplus.settings.feature.homepage.OplusDeepLinkHomepageActivityInternal` | `exported=false` | Internal deep-link two-pane router | `@style/Theme.Settings.Home.Oplus.NoAnimation` (`0x7f160837`) |
| `com.android.settings.SubSettings` | `exported=false` | Standard sub-page Activity host | App default `@style/AppBaseTheme.NoActionBar` (`0x7f160064`), themed at runtime |
| `com.oplus.settings.OplusSubSettings` | `exported=false` (extends `SubSettings`) | ColorOS sub-page Activity host | Runtime `Theme.SubSettings.Oplus*` |
| `com.android.settings.Settings$*Activity` / `com.oplus.settings.OplusSettingsActivity` | Various `exported` flags | Dozens of static inner `*Activity` subclasses (`WifiSettingsActivity`, `AppDashboardActivity`, `AccessibilitySettingsActivity`, `AccountsAndBackupDashboardActivity extends CatalystSettingsActivity`, etc.) routing via `<meta-data android:name="com.android.settings.FRAGMENT_CLASS">` or `SettingsActivityPlugin` | Inherited or activity-specific |

### Theme Hierarchy & Edge-to-Edge Styling

```
@style/Theme.COUI.Main
  └── @style/AppBaseTheme (0x7f16005d)
        │   windowBackground = @drawable/coui_window_background_with_card_selector
        │   navigationBarColor = ?couiColorBackgroundWithCard
        │   windowLightStatusBar = true
        │   navigationBarDividerColor = @android:color/transparent
        │   forceDarkAllowed = true
        ├── @style/AppBaseTheme.NoActionBar (0x7f160064)
        │     └── @style/AppBaseTheme.NoActionBar.Settings (0x7f16006b)
        │           └── @style/Theme.Settings.Home.Oplus (0x7f160836)
        │                 │   windowDisablePreview = false
        │                 │   compactWindowConfig = mainactivity
        │                 │   preferenceTheme = @style/AppBaseTheme.Homepage (0x7f16005f)
        │                 └── @style/Theme.Settings.Home.Oplus.NoAnimation (0x7f160837)
        └── @style/AppBaseTheme.ActionBar (0x7f16005e) [actionBarStyle=@style/myActionBarStyle]
              └── @style/Theme.SubSettings.Oplus (0x7f160845)
                    │   statusBarColor = @android:color/transparent
                    │   textColorPrimary = ?couiColorLabelPrimary
                    │   textColorSecondary = ?couiColorLabelSecondary
                    │   colorPreferenceFragmentLayout = @layout/preference_main_fragment3 (0x7f0e04b1)
                    │   preferenceFragmentCompatStyle = @style/OplusSettingsPreferenceFragmentCompatStyle.NoDivider.SubSettings
                    └── @style/Theme.SubSettings.Oplus.Simple (0x7f160853)
                          colorPreferenceFragmentLayout = @layout/preference_main_fragment_tab_content
```

- **Homepage `preferenceTheme` (`@style/AppBaseTheme.Homepage` `0x7f16005f`)**:
  - `cardPreferenceStyle` -> `@style/CardPreference`
  - `preferenceFragmentCompatStyle` -> `@style/OplusSettingsPreferenceFragmentCompatStyle.NoDivider`
  - `slicePreferenceStyle` -> `@style/SlicePreference`
  - `twoStateButtonPreferenceStyle` -> `@style/Preference.COUI.SwitchPreference`
- **Dynamic Fragment Theme Overlay**: `OplusTopLevelSettings.onCreate()` overlays `R.style.OplusPreferenceThemeOverlay_HOME` (`0x7f1603a1`), setting:
  - `android:layout` -> `@layout/top_settings` (`0x7f0e075d`)
  - `preferenceCategoryStyle` -> `@style/Preference.COUI.Category.Settings`
  - `switchPreferenceStyle` -> `@style/Preference.COUI.SwitchPreference`
- **Other `Theme.SubSettings.Oplus.*` Variants**: `Font` (`0x7f16084d`, `compactWindowConfig=fullscreen`), `ManageAccount` (`0x7f16084e`), `NotificationAccessView` (`0x7f16084f`), `ParallelWorld` (`0x7f160850`), `ViewDrag` (`0x7f160854`), etc., each swapping `colorPreferenceFragmentLayout`.

---

## 2. Homepage Architecture

`OplusSettingsHomepageActivity` (extends `AppCompatActivity`) delegates layout inflation, toolbar collapse/blur, search mode, and scroll physics to `HomepageImpl` (or `SimpleModeHomepageImpl` in Simple Mode).

### View Hierarchy (`@layout/settings_homepage_container_oplus` `0x7f0e05d2`)

```
HomePageCoordinatorLayout
 ├── @id/main_content_scrollable_container  [behavior: COUIFloatingScrollingViewBehavior]
 │     └── OplusTopLevelSettings (Fragment -> @layout/coui_preference_recyclerview, COUIRecyclerView)
 ├── @id/blur_overlay (AppBarBlurOverlayView) [behavior: AppBarBlurOverlayBehavior]
 └── @id/stub_toolbar_layout -> @layout/homepage_toolbar (0x7f0e02eb)
       └── SettingsCollapsableAppBarLayout
             └── SettingsCollapsingToolbarLayout
                   ├── COUIToolbar (@id/toolbar_options)
                   └── SearchViewAnimate (@id/searchView, height=@dimen/coui_search_view_height 0x7f070713)
```

### Controllers, Search & Scroll Physics

- **Search Bar**:
  - `com.android.settings.intelligence.search.SearchViewAnimate` extends `SettingsSearchBar` extends `COUISearchBar`.
  - Controlled by `com.oplus.settings.feature.homepage.search.HomepageSearchFeature` (integrates `SettingsAiSearchManager`, `SettingsDmpManager`, `AIAskManager`, `SearchResultsGroupAdapter`, `AiSearchAllResultsAdapter`, and `HomepagePreSearchRecommend`).
  - Header/search scaling & elevation during scroll are coordinated by `HomepageImpl`, `HomepageHeadScaleWithSearchBhv`, `@dimen/homepage_head_view_height` (`0x7f070b56`), and `ToolbarEdgeToEdgeInsets`.
- **AppBar Blur**:
  - `AppBarBlurHelper.setUpGradientBlurBackground(...)` enables top gradient blur over `@id/blur_overlay`, **unless** `ThemeUtils.isRejectTheme(...)` suppresses it (third-party themes).
- **Top-Level List (`OplusTopLevelSettings extends TopLevelSettings`)**:
  - Uses `xml/top_level_settings_oplus.xml` (or `top_level_settings_no_merge.xml`), managed by `LifeCycleProxy` and `HomePageAdapter`.
  - Inflates `@layout/coui_preference_recyclerview` (`COUIRecyclerView`, cached by `HomepagePreLoader`) with `mPaddingHorizontal` padding; overrides `shouldAddTopPadding() = false` and `shouldAddPreferenceFooter() = false` (injects `SettingsPreferenceFooter` at `@order=5100`).
- **Category Spacing & Header Cards**:
  - `HomepageTopCategory` (`user_center_category`, `connect_settings_category`) dynamically sets `mPaddingTop` (`coui_preference_category_margintop_large`) to `0` on whichever category is visually first via `updateFirstGroupCategory()`.
  - **Account/HeyTap Card**: `UserCenterPreference` (`@layout/user_center_preference_layout` `0x7f0e077c`) paired with `UserCenterCategoryController`, `UserPreferenceController`, and `MemberPreference`.
  - **Dashboard Tiles**: `SettingsCornerMarkPreference`, `SettingsSimpleJumpPreference` (`@layout/jump_preference_simple_layout_no_summary_homepage` `0x7f0e0318`), `HomepagePreference`, `SettingJumpPreference` (`@layout/top_settings` `0x7f0e075d` / `homepage_preference.xml`).
  - **Tile Icon Tinting**: Controlled by `tintIconNew` / `tintType` -> `ThemeUtils.applyCOUITintIcon(...)` using `THEME_COLORS_ARRAY` (skipped for system icons where excluded or in third-party themes).

---

## 3. Preference & Sub-page Framework

### Base Activity & Fragment Architecture

- **Activity Wrapper (`SettingsBaseActivity.onCreate()`)**:
  - Inflates `@layout/oplus_settings_base_layout` (`0x7f0e0437`): `CoordinatorLayout @id/content_parent` -> `FrameLayout @id/content_frame` (behavior `coui_floating_scrolling_view_behavior`) + `<include layout="@layout/common_divider_appbar_layout"/>` (`@id/abl` containing `COUIToolbar @id/action_bar`).
  - Applies top bar blur via `AppBarBlurHelper.setUpGradientBlurBackground(cOUIAppBarLayout)`.
  - `OplusSettingsActivity` extends `SettingsActivity` (`SettingsBaseActivity`), and `OplusSubSettings` extends `SubSettings`.
- **Fragment Base (`com.oplus.settings.SettingsBaseFragment extends BackTitlePreferenceFragment`)**:
  - Default fragment layout from `Theme.SubSettings.Oplus` is `@layout/preference_main_fragment3` (`0x7f0e04b1`), hosting `COUIPercentWidthFrameLayout` (`@android:id/list_container`).
  - Subclasses overriding `useSimpleLayout() = true` switch to `@style/Theme.SubSettings.Oplus.Simple` (`0x7f160853` -> `@layout/preference_main_fragment_tab_content`).
  - Attaches `COUIPreferenceItemDecoration` in `setPreferenceScreen()`.
  - `PreferenceFragment.onViewCreated()` explicitly calls `listView.setBackgroundResource(R.drawable.coui_list_preference_bg)` (`0x7f080919`, `coui_list_preference_bg.9.png`).

### COUI CardList Grouping & Preference Widgets

| Component / Token | Hex ID / Value | Role |
| --- | --- | --- |
| `COUICardListHelper.setItemCardBackground(view, pos)` | — | Assigns card background from `COUICardListHelper.getPositionInGroup(pref)` (`HEAD=1`, `MIDDLE=2`, `TAIL=3`, `FULL=4`) on `COUICardListSelectedItemLayout` |
| `@dimen/coui_preference_card_radius` | `0x7f070688` (`12.0dp`) | Standard card corner radius |
| `@dimen/coui_preference_card_margin_horizontal` | `0x7f070686` (`16.0dp`) | Horizontal card margin |
| `@dimen/coui_preference_card_margin_horizontal_tiny` | `0x7f070687` (`12.0dp`) | Compact horizontal card margin |
| `@drawable/coui_list_preference_bg` | `0x7f080919` (`coui_list_preference_bg.9.png`) | Default sub-page list surface background |
| `SettingJumpPreference` / `SettingsSimpleJumpPreference` / `PressFeedbackJumpPreference` | — | Primary ColorOS jump rows with press feedback, status text, and optional badge/arrow |
| `SettingSwitchPreference` | — | COUI switch row inheriting cardlist grouping |

### Representative Sub-pages

1. **About Phone (`DeviceInfoFragment`, `res/xml/device_info.xml`)**:
   - Uses a 2-column `GridLayoutManager` for square device spec cards (`DeviceNameSquarePreference`, `DeviceInfoSquarePreference`) alongside `OtaUpdateController` -> `AboutDeviceOtaUpdatePreference` (extends `PressFeedbackJumpPreference`; contains `COUICardView`, `TextureView` video/Easter-egg player, `EffectiveAnimationView`, OS/model badges).
   - Overlays an `ImageView` with `@drawable/device_info_page_bg` (`0x7f0809d9`) onto `list_container` and sets `listView` background to transparent (skipped in light mode without blur, soft-dark mode, or `ThemeUtils.isRejectTheme`).
2. **Display & Brightness (`DisplaySettingsFragment`, `res/xml/display_settings_oplus.xml`)**:
   - Features `SettingsDarkModePreviewPreference` (inflates `darkmode_preview_preference.xml`, or `darkmode_preview_preference_plus.xml` on unfolded foldables, toggling theme via `DarkModeManager`) and `SettingsBrightnessPreference`.
3. **Sound & Vibration (`SoundSettingsFragment`, `res/xml/sound_vibrate_settings.xml`)**:
   - Features `RingerModePreference` and custom `SettingsVolumeSeekBarPreference` sliders inside COUI card groups.
4. **Personalization (`PersonalizationController`)**:
   - Homepage/display entry delegating externally to `com.oplus.wallpapers` or `com.oplus.uxdesign`.

---

## 4. Cross-APK Integration (Hook Scope Boundaries)

Many major Settings sections are shell entries or redirects hosted outside `com.android.settings`. Hooking their internal screens requires targeting the target `com.oplus.*` APK directly.

| Target Package | Entry / Trigger in `com.android.settings` | Mechanism & Target Component |
| --- | --- | --- |
| `com.oplus.wirelesssettings` | Top-level `wifi_settings`, `bluetooth_settings`, `more_about_network` (`top_level_settings_oplus.xml`, unless `SettingsUtils.judgeLinkEntranceType()` routes to `com.oplus.linker`); `shortcuts_oplus.xml`; `SettingsActivityPlugin` (`WifiSettings`, `BluetoothSettings`, `BlueToothPairingSettings`, `PaymentSettings`, `TetherSettings`, `WifiDialogActivity`, `WifiInfo`, `WifiNoInternetDialog`, `SavedAccessPointsSettingsActivity`); `FactoryResetActivity` | Direct Intent launch to internal `com.android.settings.SettingsActivity` / `SubSettings` hosted inside `com.oplus.wirelesssettings`, plus `MANUFACTURER_APPLICATION_SETTING` injection into `com.oplus.settings.category.ia.recovery_data` |
| `com.oplus.battery` | Top-level `battery_settings` (`TopLevelBatteryPreferenceController`); `SettingsActivityPlugin.BatterySaverSettings`; `AutoLaunchMgrPreferenceController` / `AssociationLaunchMgrPreferenceController`; `RecoveryDataHelper` | Intent `action="com.oplus.action.powermanager"` (`pkg="com.oplus.battery"`); launches `StartupAppListActivity` / `AssociateStartActivity`; binds `com.oplus.battery.RecoverySettingsService` |
| `com.oplus.notificationmanager` | Top-level `notification_and_statusbar` (`TopLevelNotificationAndStatusBarPreferenceController`); `SettingsActivityPlugin` (`ConfigureNotificationSettings`, `NotificationAppList`, `AppNotificationSettings`, `NotificationHistorySettingsActivity`, `ZenModeSettings`) | Intent `action="com.oplus.notificationmanager.app"` (`pkg="com.oplus.notificationmanager"`); redirects `NotificationAppList` -> `NotificationCenterActivity`; target APK also injects tiles via `MANUFACTURER_APPLICATION_SETTING` into `ia.special_function` (`OplusNightLightActivity`), `ia.strengthen_service` (`SeedlingUserAgreementActivity`, `FluidSeedingDescriptionActivity`, `QsSceneAssistantPrivacyActivity` + `switch_uri`), and `ia.system_more_service` |
| `com.oplus.securitypermission` | Top-level `top_level_privacy` (`TopLevelPrivacyPreferenceController`); `FileDeleteProtectPreferenceController`; `OplusAppActionRecordPreferenceController`; `AppCustomizedControl` (`SAFE_CENTER_PERMISSION_CLASS_NAME`); `ManageApplicationsButtonUtil`; `AppOAIDCheckAdapter` | Intent `action="oplus.intent.action.permission.PRIVACY_SETTINGS"` (`pkg="com.oplus.securitypermission"`); queries `content://com.oplus.securitypermission.AppControlCenterProvider` |
| `com.oplus.eyeprotect` | Display sub-page `night_display_activated` (`NightProtectEyePreferenceController`), `SettingsActivityPlugin.NightDisplaySettings`, `ContextualCardAdaptorImpl` | Intent `action="com.oplus.eyeprotect.action.enter"` -> `com.oplus.eyeprotect.ui.activity.ProtectEyesActivity` |

---

## 5. Actionable UI Hook Entry Points & Gotchas

1. **Homepage Shell, Toolbar & Search Bar**:
   - Hook `OplusSettingsHomepageActivity.onCreate` or `HomepageImpl` lifecycle methods for root window/edge-to-edge/AppBar blur setup.
   - Hook `SearchViewAnimate` / `COUISearchBar` inflation (`@id/searchView` inside `homepage_toolbar`) or `HomepageHeadScaleWithSearchBhv` to restyle search pill height/background/alpha during scroll.
   - **Gotcha**: `AppBarBlurHelper.setUpGradientBlurBackground` skips blur when `ThemeUtils.isRejectTheme` returns `true` (active third-party theme store themes). If testing blur/translucency hooks, inspect `ThemeUtils.isRejectTheme`.
2. **Homepage List, Categories & Icons**:
   - Hook `OplusTopLevelSettings.onCreate()` (after `OplusPreferenceThemeOverlay_HOME` overlay) or `HomePageAdapter.onBindViewHolder` to modify homepage card margins, spacing, or order.
   - Hook `HomepageTopCategory.updateFirstGroupCategory()` if removing/hiding top cards (`UserCenterPreference`) — otherwise the top gap remains `0` or shifts unexpectedly.
   - Hook `ThemeUtils.applyCOUITintIcon` (uses `THEME_COLORS_ARRAY`) or `SettingsSimpleJumpPreference.onBindViewHolder` to override homepage tile icon colors/shapes.
3. **Sub-page Surface, Card Corners & Grouping**:
   - Hook `SettingsBaseActivity.onCreate()` (post `oplus_settings_base_layout` inflation) for global `COUIToolbar` (`@id/action_bar`) and `AppBarLayout` (`@id/abl`) styling.
   - **Gotcha (`coui_list_preference_bg`)**: `PreferenceFragment.onViewCreated()` sets `listView.setBackgroundResource(R.drawable.coui_list_preference_bg)` (`0x7f080919`, 9-patch PNG), which overwrites fragment XML backgrounds! Override *after* `super.onViewCreated()` or inside `SettingsBaseFragment.onViewCreated()` / `DeviceInfoFragment` (note `DeviceInfoFragment` additionally adds a `device_info_page_bg` `ImageView` to `list_container`).
   - Hook `COUICardListHelper.setItemCardBackground(View, int)` (`HEAD=1`, `MIDDLE=2`, `TAIL=3`, `FULL=4`) or `COUIPreferenceItemDecoration` for uniform card corners (`coui_preference_card_radius` = `12.0dp`), margins, and section gaps across all COUI preference screens.
4. **Two-Pane Deep Links & Preloading**:
   - **Gotcha**: `HomepagePreLoader` caches the homepage `COUIRecyclerView` and drawables; hooks mutating views purely inside `OplusTopLevelSettings.onCreateView` may miss pre-inflated view instances or get reset during bind.
   - **Gotcha**: On tablets/unfolded foldables, `OplusDeepLinkHomepageActivity` (`SETTINGS_EMBED_DEEP_LINK_ACTIVITY`) embeds sub-pages in a split pane alongside `OplusTopLevelSettings`, changing `COUIPercentWidthFrameLayout` horizontal insets (`coui_preference_card_margin_horizontal_tiny` vs normal).
