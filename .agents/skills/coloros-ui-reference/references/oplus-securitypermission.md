# ColorOS 17 Security & Permission UI (`com.oplus.securitypermission`) Reference

Verified against decompiled `com.oplus.securitypermission` (`versionName=17.00.003`, `versionCode=1700003`, `minSdk=37`, `targetSdk=37`, `compileSdk=36`, `sharedUserId=android.uid.system`, resource prefix `0x7f`).

> **Scope Note**: In ColorOS 17, `com.oplus.securitypermission` implements the **App Control Center** (permission/privacy usage & interception dashboard UI, block-record charts, allowed-app lists), **Screen Share Protection** UI, and **Malicious App Intercept** bottom alert dialog. Standard AOSP/Google runtime `GrantPermissionsActivity` dialogs are NOT in this APK (they reside in PermissionController). This document covers **strictly UI, layouts, theming, and COUI/Oplus visual widgets**.

---

## 1. App Metadata, Processes & Entry Points

| Property | Exact Value | Source |
|---|---|---|
| **Package** | `com.oplus.securitypermission` | `AndroidManifest.xml` |
| **Application** | `com.oplusos.securitypermission.PermissionApplication` | `AndroidManifest.xml`, `PermissionApplication.java` |
| **Root Theme** | `@style/BaseTheme` (`0x7f120142`, parent `@style/Theme.COUI.Main`) | `AndroidManifest.xml`, `res/values/styles.xml` |
| **Processes** | **Single process (`com.oplus.securitypermission`)** — no `:ui` or auxiliary processes. | `AndroidManifest.xml` |
| **R8 Obfuscation Status** | Activities, custom `View`/`Preference` widgets, `HomePageFragment`, `SettingsFragment`, `RiskyBehaviorInterceptFragment`, `StatisticsBlockRecordingsFragment`, and `SettingsWithLargeHeader` retain readable names; base preference fragments and sub-adapters are obfuscated (`d6.j`, `d6.q`, `d6.a`, `d6.p`, `b6.b`, `b6.m`, `u6.g`, `g6.c`, `s6.a`). | `decompiled/jadx/com.oplus.securitypermission/sources/` |

### 1.1 UI Activities & Launch Actions

| Activity | Exported | Theme | Intent Actions / Entry |
|---|---|---|---|
| `com.oplusos.securitypermission.appcontrolcenter.view.AppControlCenterActivity` | `true` | `@style/ControlCenterPage.PreferenceFragment` (`0x7f1201fc`) | `com.oplus.safe.permission.AppControlCenterHome` |
| `com.oplusos.securitypermission.appcontrolcenter.view.RiskyBehaviorInterceptActivity` | `true` | `@style/ControlCenterPage.PreferenceFragment` | `com.oplus.securitypermission.appcontrolcenter.RISKY_BEHAVIOR_INTERCEPT` |
| `com.oplusos.securitypermission.appcontrolcenter.view.SettingsActivity` | `true` | `@style/ControlCenterPage.PreferenceFragment` | `com.oplus.safe.permission.APP_CONTROL_CENTER_SETTINGS` |
| `com.oplusos.securitypermission.appcontrolcenter.view.AllowedAppActivity` | `false` | `@style/ControlCenterPage` (`0x7f1201fb`) | `com.oplusos.securitypermission.appcontrolcenter.ALLOWED_APP` |
| `com.oplusos.securitypermission.appcontrolcenter.view.NotAllowedAppActivity` | `false` | `@style/ControlCenterPage` | Launched from `AllowedAppActivity` |
| `com.oplusos.securitypermission.appcontrolcenter.view.AppBlockInfoActivity` | `false` | `@style/ControlCenterPage.PreferenceFragment` | App block record detail (`b6.b` extending `SettingsWithLargeHeader`) |
| `com.oplusos.securitypermission.appcontrolcenter.view.AppBlockDetailActivity` | `false` | `@style/AppNoTitleTheme.PreferenceFragment` (`0x7f12002f`) | App block details |
| `com.oplusos.securitypermission.screenshareprotect.ScreenShareProtectActivity` | `true` | `@style/ScreenShareProtectTheme` (`0x7f1202a5`) | `oplus.intent.action.SCREEN_SHARE_PROTECT` |
| `com.oplusos.securitypermission.appcontrolcenter.view.MaliciousInterceptActivity` | `true` | `@style/MaliciousInterceptActivity` (`0x7f120214`) | `oplus.app.action.grayproduct.MALICIOUS_INTERCEPT` |

*Settings Integration Note*: `com.android.settings` (`TopLevelPrivacyPreferenceController`, `AppPermissionJumpPreferenceController`) routes to `com.oplus.securitypermission` via `PackageNameUtils.ACTION_PERMISSION_MANAGER` / `oplus.intent.action.permission.PRIVACY_SETTINGS` when supported on the ROM.

---

## 2. UI Architecture & Key Screens

### 2.1 Base Activity, AppBar Blur & Material State

- **`PermissionApplication.h()`**: Registers `COUIMaterialStateManager.f5024a.F(this, 7)` on process lifecycle `onStart` / `H(7)` on `onStop` when `E()` is true.
- **`com.oplusos.securitypermission.common.base.BaseActivity`**:
  - Calls `com.coui.appcompat.theme.a.i().b(this)` (COUI theme overlay) and applies `WindowInsets` padding (`M()`).
  - `N(Activity)` binds `@id/appBarLayout` (`COUIAppBarLayout`) and `@id/toolbar` (`COUIToolbar`), enables `getMenuView().setUseBackgroundBlur(true)`, and calls `AppBarBlurHelper.setUpGradientBlurBackground(COUIAppBarLayout)`.
- **`d6.j` (Control Center Base PreferenceFragment)**:
  - Extends `com.coui.appcompat.preference.g` (`COUIPreferenceFragment`).
  - Inflates `R.layout.control_center_base_fragment_layout` (`0x7f0c0028`) via theme (`ControlCenterPage.PreferenceFragment`), sets up `COUIAppBarLayout` + `AppBarBlurHelper.setUpGradientBlurBackground`, and configures bottom responsive `COUIButton`s (`H()` checks `COUIResponsiveUtils.isSmallScreen`, matching `@dimen/coui_medium_btn_width` on wide screens).
  - `onCreateRecyclerView` (`v(...)`) inflates `R.layout.control_center_list_view_layout` (`0x7f0c0039`, `COUIRecyclerView` / `RecyclerViewAdaptPhoneManager`).

### 2.2 App Control Center & Privacy Statistics Pages

- **Home (`AppControlCenterActivity`)**:
  - Content layout: `control_center_common_activity_layout.xml` (`0x7f0c0030`) hosting a `NavHostFragment` with `R.navigation.nav_graph_home`:
    1. `HomePageFragment` (`@xml/control_center_home_page_preference`, `0x7f140003`): shows controlled risk apps, block recordings (`BlockItemPreference` -> `control_center_block_record_item.xml`, `0x7f0c002e`), `EmptyPagePreference` (`control_center_empty_page.xml`), and loading overlay (`@id/control_center_loading_layout`).
    2. `StatisticsBlockRecordingsFragment` (`@xml/control_center_statistics_block_recording_preference`) with `DevilBehaviorStatisticPreference` (`layout_daily_statistics_histogram.xml`, `0x7f0c00ec`).
- **7-Day Block Histogram (`PillarView` + `layout_daily_statistics_histogram.xml`)**:
  - `ConstraintLayout` containing 6 horizontal dashed/guide `ImageView` lines (`@id/guide_line_1..6`, spacing `@dimen/block_histogram_guide_line_spacing` = `27.0dp`, `@style/BlockStatisticsGuideLineStyle`), Y-axis labels (`@id/y_coordinator_1..6`), 7 X-axis labels (`@id/x_coordinator_1..7`), and 7 `com.oplusos.securitypermission.appcontrolcenter.view.PillarView` bars (`@id/pillar_1..7`, width `@dimen/pillar_width` = `24.0dp`, `forceDarkAllowed="false"`).
  - `PillarView.onDraw(Canvas)`: draws two clipped `drawRoundRect` layers with `6dp` corner radius (`c.b(context, 6.0f)`): top unfilled segment in `@color/block_histogram_pillar_gray_color` and bottom filled segment in `@color/block_histogram_pillar_green_color`.
- **Large Header Record Detail (`SettingsWithLargeHeader` -> `b6.b`)**:
  - `SettingsWithLargeHeader` (extends `s6.a`) manages `permission_large_header_layout.xml` (`0x7f0c0131`): `60.0dp` centered `ImageView` (`@id/entity_header_icon`), `@style/couiTextAppearanceHeadline4` title (`@id/entity_header_title`), description/statement text views, and a horizontal `COUIHorizontalScrollView` + `COUIChipGroup` (`COUIChip` filters) + `PermissionTabsPreference` (`permission_tab_layout.xml`) + `COUIAppBarLayout` collapse behavior.
  - Also includes `activity_permission_record_main.xml` (`0x7f0c001c`) with `COUITabLayout` (`@style/COUISmallTabLayoutStyle`) + `COUIViewPager2` + `app_bar_with_card_background.xml` + `permission_loading_layout.xml`.
- **Risky Behavior Intercept & Settings**:
  - `RiskyBehaviorInterceptActivity` (`nav_graph_risky_behavior_intercept`) -> `RiskyBehaviorInterceptFragment` (`@xml/control_center_risky_behavior_intercept`, `0x7f140004`) + `DevilBehaviorBlockIntroduceFragment` (`@xml/control_center_block_introduce_preference`, `control_center_block_function_description_[oneplus|rm].xml`, `BlockIntroduceItemPreference`).
  - `SettingsActivity` (`nav_graph_settings`) -> `SettingsFragment` (`@xml/control_center_settings_preference`, `0x7f140005`).
- **Screen Share Protection (`ScreenShareProtectActivity`)**:
  - Inflates `app_per_settings_layout.xml` (`0x7f0c001e`), mounts `u6.g` (`@xml/screen_share_protect_preference`, `0x7f140008`), and sets `FLAG_SECURE` (`getWindow().setFlags(8192, 8192)`) to prevent screen-capture of the settings page itself.

### 2.3 Dialog Visual Styling (`MaliciousInterceptActivity`)

- **Theme**: `@style/MaliciousInterceptActivity` (`0x7f120214`), parent `@style/Theme.COUI.Dialog.Alert` with `backgroundDimEnabled=true` and COUI green semantic tokens (`couiColorPrimary=@color/coui_color_primary_green`, `couiColorContainerTheme`, etc.).
- **Dialog Construction**: Instantiates `com.coui.appcompat.dialog.e` (`COUIAlertDialogBuilder` bottom-warning style `R.style.COUIAlertDialog_BottomWarning`) with custom view `layout_malicious_intercept_dialog.xml` (`0x7f0c00ed`):
  - `COUIScrollView` (`forceDarkAllowed="false"`, vertical fading edge `@dimen/coui_full_page_dialog_scroll_fade_length`).
  - Centered `COUIRoundImageView` (`@id/iv_app_icon`, `@dimen/malicious_intercept_icon_size` = `50.0dp`, `couiType="round"`, `couiBorderRadius="0.0dp"`).
  - `COUIDialogTitle` (`@id/tv_title`, `@style/COUIAlertDialogTitleStyle`, `minHeight="26.0dp"`).
  - `COUIAlertDialogMessageView` (`@id/tv_message`, `@style/COUIAlertDialogMessageStyle`, `LinkMovementMethod` clickable risk-detail span).
  - Uses `eVar.q0(...)` (positive/uninstall button), `eVar.k0(...)` (negative/close button), `eVar.B0()` (bottom warning styling), and `OplusWindowAttributesManager.setIgnoreHomeMenuKeyState(window, 1)`.

---

## 3. Theming, Colors & Dimensions

| Resource | Light (`values/colors.xml`) | Night (`values-night/colors.xml`) | Notes |
|---|---|---|---|
| `ControlCenterPage` | `0x7f1201fb` | `Theme.COUI.Green` | `windowBackground=?couiColorBackgroundWithCard`, `couiThemeIdentifier=@integer/couiBlueIdentifier`, `viewInflaterClass=COUIComponentsViewInflater` |
| `ControlCenterPage.PreferenceFragment` | `0x7f1201fc` | inherits `ControlCenterPage` | `android:layout=@layout/control_center_base_fragment_layout`, `preferenceTheme=@style/PreferenceThemeOverlay.COUITheme.FullScreen` |
| `ScreenShareProtectTheme` | `0x7f1202a5` | `AppNoTitleTheme.PreferenceFragment` | `BaseTheme.CardList` -> `BaseTheme` (`Theme.COUI.Main`) |
| `block_histogram_guide_line_color` | `#0f000000` | `#1affffff` | Histogram horizontal guide lines |
| `block_histogram_pillar_gray_color` | `#0f000000` | `#1affffff` | `PillarView` unfilled bar track |
| `block_histogram_pillar_green_color` | `#2da74e` | `#33b054` | `PillarView` active bar fill |
| `block_histogram_guide_line_spacing` | `27.0dp` | — | Row spacing between 6 guide lines |
| `pillar_width` | `24.0dp` | — | Width of each of the 7 `PillarView` bars |
| `malicious_intercept_icon_size` | `50.0dp` | — | App icon size in `layout_malicious_intercept_dialog.xml` |

---

## 4. Concrete UI Hook Entry Points & Gotchas

1. **Single Process**: All components run in `com.oplus.securitypermission` (no `:ui` suffix).
2. **Toolbar & AppBar Blur**: Hook `com.oplusos.securitypermission.common.base.BaseActivity.N(Activity)` or `d6.j.J()` for global toolbar/blur modifications across Control Center and Screen Share Protect pages.
3. **Histogram Chart Styling**: Hook `com.oplusos.securitypermission.appcontrolcenter.view.PillarView.onDraw(Canvas)` (note `isForceDarkAllowed()` returns `false`, and corner radius is hardcoded `6.0f` dp via `c.b(context, 6.0f)`).
4. **Large Header & Filter Chips**: Hook `com.oplusos.securitypermission.permission.ui.handheld.SettingsWithLargeHeader` to customize the `60dp` icon/title header (`permission_large_header_layout.xml`) or `COUIChipGroup` filter chips.
5. **Bottom Warning Dialog Visuals**: Hook `MaliciousInterceptActivity.D()` (or `layout_malicious_intercept_dialog.xml` inflation) for dialog typography, icon radius, or button presentation only.
