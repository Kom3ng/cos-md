# ColorOS 17 Eye Protect (`com.oplus.eyeprotect`) UI Reference

Verified against decompiled `com.oplus.eyeprotect` (`versionName=17.0.1`, `versionCode=17000001`, `minSdk=33`, `targetSdk=37`, `compileSdk=36`, resource prefix `0x7f`).

---

## 1. App Metadata, Processes & Entry Points

### 1.1 Application & Process Architecture

| Property | Exact Value | Source |
|---|---|---|
| **Package** | `com.oplus.eyeprotect` | `AndroidManifest.xml` |
| **Application** | `com.oplus.eyeprotect.OplusEyeProtectApp` | `AndroidManifest.xml` |
| **Processes** | `com.oplus.eyeprotect` (default — **all UI Activities, Fragments, TileServices & `SysUiInlineViewService` run here**); `:service` (`AiEyeProtectService` only) | `AndroidManifest.xml` |
| **R8 Obfuscation Status** | Activities and custom `Preference` widgets keep original names (`com.oplus.eyeprotect.ui.activity.*`, `com.oplus.eyeprotect.ui.widget.*`), while Fragments are obfuscated in `e8.*` (e.g., `e8.w` = `ProtectEyesFragment.kt`, `e8.k` = Ink Mode fragment, `e8.m` = `EyeProtectTimeTemperatureFragment`, `e8.l` = `EyeProtectSettingsHighlightableFragment.kt`). | `decompiled/jadx/com.oplus.eyeprotect/sources/` |

### 1.2 Activities, Inline UI & Launch Actions

| Component | Theme | Intent Actions / Metadata |
|---|---|---|
| `com.oplus.eyeprotect.ui.activity.ProtectEyesActivity` | `@style/AppCommonTheme.PreferenceFragment.Blur` (`0x7f100030`) | `android.service.quicksettings.action.QS_TILE_PREFERENCES`, `com.oplus.eyeprotect.action.enter` (launched by `com.android.settings`'s `SettingsActivityPlugin`) |
| `com.oplus.eyeprotect.ui.activity.EyeProtectTimeTemperatureActivity` | `@style/AppCommonTheme.PreferenceFragment.Blur` | `com.oplus.eyeprotect.action.eyeprotect_time` |
| `com.oplus.eyeprotect.ui.activity.SmartEyeProtectActivity` | `@style/AppCommonTheme.PreferenceFragment.Blur` | `com.oplus.eyeprotect.action.SMART_EYE_REMINDER` |
| `com.oplus.eyeprotect.ui.activity.DCEyeProtectActivity` (not exported) | `@style/AppCommonTheme.PreferenceFragment.Blur` | `com.oplus.eyeprotect.action.enter.dc` |
| `com.oplus.eyeprotect.ui.activity.LowFlickerActivity` (not exported) | `@style/AppCommonTheme.PreferenceFragment.Blur` | Internal jump from `ProtectEyesFragment` (`e8.w`) |
| `com.oplus.eyeprotect.ui.activity.EyeProtectAiIntelligentActivity` (not exported) | `@style/AppCommonTheme.PreferenceFragment.Blur` | Internal jump |
| `com.oplus.eyeprotect.ui.activity.FirstTileActivity` (not exported) | `@style/DialogTheme` (`0x7f10026a`) | `com.oplus.eyeprotect.settings` (QS tile first-use prompt dialog) |
| `com.oplus.eyeprotect.ui.activity.GAOpenEyeProtectActivity` | `@style/DialogTheme` | `com.oplus.eyeprotect.action.gaOpenEyeProtect` |
| `com.oplus.eyeprotect.ui.activity.GAProtectEyeActivity` | `@style/AppCommonTheme.PreferenceFragment.Blur` | `com.oplus.eyeprotect.action.gaEyeProtect` |
| `com.oplus.eyeprotect.services.OplusEyeProtectInkModeInlineViewService` | Dynamic (`AppNoTitleTheme_SysInlinePreferenceFragment` / `_Dark_SysInlinePreferenceFragment`) | `oplus.inlineui.action.SYS_INLINE_UI`, category `oplus.inlineui.category.eyeprotect.ink_mode` (QS Detail Dialog for `InkModeTileService`, height `@dimen/ink_mode_dialog_height`) |

---

## 2. UI Architecture & Key Screens

### 2.1 Main Eye Comfort Screen (`ProtectEyesActivity` -> `e8.w`)

- **Activity**: `ProtectEyesActivity` sets `getWindow().setColorMode(1)` (wide color gamut when `g8.h.Z0(pm)`), calls `g8.l.h(this)` / `g8.l.f(this)`, inflates `R.layout.activity_protecteyes` (`0x7f0c001d`), and mounts `e8.w` (`ProtectEyesFragment.kt`) in `@id/main_content`, then applies `n4.a.i().b(this)` (COUI theme overlay).
- **Fragment Hierarchy**: `e8.w` extends `e8.l` (`EyeProtectSettingsHighlightableFragment.kt`) -> `e8.c` (COUI preference fragment with appbar).
- **Preference XML**: Chooses `@xml/eye_protection_preferences_rhythm` (`0x7f120005`) when `g8.h.U0() || g8.h.I0()` (Circadian / Rhythm Eye Comfort), else `@xml/eye_protection_preferences` (`0x7f120004`).
- **Key Custom Preferences & Preview Cards in `eye_protection_preferences_rhythm.xml`**:
  1. **Header Preview**: `RhythmHealthPreference` (`R.layout.rhythm_health_preference_video_layout`, `0x7f0c011b`) or `RMRhythmHealthPreference` (`rhythm_health_preference_video_layout_rm.xml`), containing `RhythmHealthAnimationView` / `RhythmHealthPreferenceTopShowPicLayout` (rounded corner `@dimen/rhythm_health_preference_top_show_pic_radius` = `20.0dp`).
  2. **Switches & Modes**: `COUISwitchPreference` (`key_rhythm_health_preference`, `key_immediately_open_new`, `key_ai_eye_protect_preference`, `key_visual_distance_reminder`, `key_wink_reminder`, `key_preference_eye_protect_color_ink_switch`), `FixColorPreference` (`key_smart`, `key_custom`), `OplusMarkPreference` (`key_preference_read_mode_light_color`, `key_preference_read_mode_black_and_white` using `R.layout.coui_preference`).
  3. **Color Temperature / Paper Texture Slider**: `com.oplus.eyeprotect.util.ColorTemperaturePreference`:
     - When `g8.h.R0()` (Paper Texture / Adaptive Tone style): inflates `R.layout.eye_protect_temperature_layout_as_papertexture` (`0x7f0c00bc`), which binds `COUICardListSelectedItemLayout`, `@id/title_text_view`, `@id/revert_text_view` (`@style/couiTextAppearanceSmallButton`, color `@color/coui_preference_assignment_text_color`), and `@id/seekbar` (`com.coui.appcompat.seekbar.COUISeekBar`, height `54.0dp`, `app:couiSeekBarMaxWidth="1320.0dp"`).
     - Otherwise: inflates `R.layout.eye_protect_temperature_layout` (`0x7f0c00bb`), wrapping `ColorTemperatureLayout` (`eye_protect_temperature_layout_no_default.xml`: `@id/relative_cold`, `@id/relative_default`, `@id/relative_warm` `12.0sp` `?couiColorPrimaryNeutral` labels + `COUISeekBar`).
     - Slider behavior is driven by `w7.o` constructed in `ColorTemperaturePreference.Z(o1.g)`.
  4. **Screen Adjust / Low Flicker / Paper Texture**: `EyeScreenProtectAdjustPreference` (`eye_screen_protect_adjust_layout.xml`), `PaperTexturePreference` (`eye_protect_paper_texture_layout.xml`, `0x7f0c00b3`).
  5. **Partner / Certifications / Footer**: `PartnerPreference` (`eye_protect_right_image_preference_layout.xml` + `preference_right_image_item_layout.xml`), `EyeProtectSupportBusinessPreference` (`partner_display_layout.xml`), `EyeGreenFieldCertificationPreference` (`certification_display_layout.xml`), `EyeProtectPagerFooterPreference` (`eye_protect_footer_preference_center.xml`), `RecommendedPreference`.

### 2.2 Sub-pages, QS Inline Panel & Dialogs

- **Schedule & Color Temp (`EyeProtectTimeTemperatureActivity`)**: layout `activity_eye_protect_time_temperature.xml` (`0x7f0c001c`) -> fragment `e8.m` -> `ProtectEyesSettingTimeOpenPreference` / `ProtectEyesSettingTimeClosePreference` / `LocalEyeProtectTimePicker` (`protect_eyes_settings_time_picker.xml`).
- **Low Flicker / DC Dimming**: `LowFlickerActivity` -> `e8.n` (`@xml/eye_protection_low_flicker`, `HeaderPreference`); `DCEyeProtectActivity` -> `e8.g` (`@xml/eye_protection_rm_dc`, `DCHeaderPreference`).
- **Smart Eye Reminders**: `SmartEyeProtectActivity` -> `@xml/smart_eye_protect`, `SmartHeaderPreference` (`smart_eye_protect_header.xml`), `SmartAlertDialogView` (`smart_eye_protect_alert.xml`).
- **SystemUI QS Inline Detail (`OplusEyeProtectInkModeInlineViewService`)**:
  - Extends `com.oplus.sysuiinlineview.plugin.SysUiInlineViewService` (hosted in SystemUI QS detail dialog via `InkModeTileService` metadata `QS_DETAIL_DIALOG_CATEGORY=oplus.inlineui.category.eyeprotect.ink_mode`, height `@dimen/ink_mode_dialog_height` = `-1.0px`).
  - `D(Context)` checks `g8.b.j(context)` (night mode) and sets `@style/AppNoTitleTheme_Dark_SysInlinePreferenceFragment` (`0x7f100034`) or `@style/AppNoTitleTheme_SysInlinePreferenceFragment` (`0x7f100035`), applies `n4.a.i().b(context)`, inflates `R.layout.fragment_eye_ink_mode` (`0x7f0c00c0`, root `FragmentHostLayout`), and mounts `e8.k` (`@xml/eye_protection_ink_mode`, `0x7f120000`) with `ColorInkSwitchPreference`, `ColorInkFixColorPreference`, and `InkModeBottomPreference` (`color_ink_mode_tile_service_close_content.xml`).
- **QS First-Click Dialog (`FirstTileActivity`)**:
  - Theme `@style/DialogTheme` (`0x7f10026a`, parent `@style/AppNoTitleTheme`).
  - `f0()` creates a COUI dialog (`new com.coui.appcompat.dialog.a(this, 2131755339)`) with neutral/positive/negative buttons (`I0`, `M0`, `F0`), styles neutral button `-3` text with `@color/coui_btn_secondary_text_color`, and clears `FLAG_DIM_BEHIND` (`window.clearFlags(2)`).

---

## 3. Theming, Colors & Dimensions

| Style / Resource | ID | Definition / Value |
|---|---|---|
| `AppCommonTheme` | — | parent `@style/Theme.COUI.Main`, `couiIsSplitHideWithActionBar=true`, `windowNoTitle=true` |
| `AppCommonTheme.PreferenceFragment.Blur` | `0x7f100030` | `windowBackground=?couiColorBackgroundWithCard`, `statusBarColor=@android:color/transparent`, `navigationBarColor=?couiColorBackgroundWithCard`, `forceDarkAllowed=true`, `isLightTheme=true`, `enableFollowSystemForceDarkRank=true`, `preferenceTheme=@style/PreferenceThemeOverlay.COUITheme.WithToolBar.Blur` |
| `AppNoTitleTheme.SysInlinePreferenceFragment` | `0x7f100035` | `windowBackground=?couiColorBackgroundWithCard`, `couiPopupListWindowTextColorNormal=?couiColorPrimaryNeutral`, `preferenceTheme=@style/PreferenceThemeOverlay.COUITheme.FullScreen.SysInline` |
| `AppNoTitleTheme.Dark.SysInlinePreferenceFragment` | `0x7f100034` | parent `@style/AppNoTitleTheme.Dark`, `preferenceTheme=@style/PreferenceThemeOverlay.COUITheme.FullScreen.SysInline` |
| `eye_protect_highlight_mask_color` | — | `#33ffffff` |
| `rhythm_health_preference_top_show_pic_radius` | — | `20.0dp` |
| `reminder_eye_protect_alert_animation_height` | — | `120.0dp` |

---

## 4. Concrete UI Hook Entry Points & Gotchas

1. **Process Scoping**: UI hooks target `com.oplus.eyeprotect` (main process). Note that `OplusEyeProtectInkModeInlineViewService` provides a `View` constructed using a `displayContext` passed from SystemUI; `D(Context)` overrides `context.setTheme(...)` directly on that context before inflating `fragment_eye_ink_mode`.
2. **Color Temperature Slider**: Hook `com.oplus.eyeprotect.util.ColorTemperaturePreference.Z(o1.g)` (binds `COUISeekBar` + `w7.o`) or `ColorTemperatureLayout` constructor (`eye_protect_temperature_layout_no_default.xml`).
3. **Main Fragment (`e8.w`)**: Because `e8.w` (`ProtectEyesFragment.kt`) is R8-obfuscated, hook `ProtectEyesActivity.onCreate(Bundle)` or `e8.l.S1(PreferenceScreen)` (`EyeProtectSettingsHighlightableFragment`) rather than hardcoding obfuscated helper fields if targeting across versions.
4. **First-Tile Dialog**: Hook `com.oplus.eyeprotect.ui.activity.FirstTileActivity.f0()` to customize dialog theme, dim flag (`clearFlags(2)`), or button styling.
