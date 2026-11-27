---
name: coloros-ui-reference
description: >-
  Provides verified architecture, class/method entry points, XML layouts,
  themes, COUI tokens, and resource IDs for ColorOS 17 (API 37) system APKs.
  Use when designing or implementing Xposed/LSPosed UI hooks, Material 3 /
  Monet theming, blur/corner modifications, or layout overrides across
  ColorOS SystemUI, Settings, Launcher, frameworks, or Oplus system apps.
---

# ColorOS 17 UI Reference & Hooking Guide

Verified reverse-engineering reference for **ColorOS 17** (`targetSdkVersion=37`, `compileSdkVersionCodename=CinnamonBun`), built from `apktool 3.0.3` decoded resources and `jadx 1.5.7` unobfuscated-symbol Java sources in [decompiled/](../../../decompiled/).

> **Progressive Disclosure**: Keep context lean by opening only the specific reference file(s) under [references/](./references/) needed for your target surface, or querying exact IDs/classes with [scripts/](./scripts/).

---

## 1. Decompiled APK Catalog

| Package | Version (`Code`) | SDK (`Min/Target`) | Prefix | Key Processes | Reference |
| --- | --- | --- | --- | --- | --- |
| `android` | `17` (`37`) | `37` / `37` | `0x01` | `system`, `:ui` | [frameworks-and-tokens.md](./references/frameworks-and-tokens.md) |
| `oplus` | `8.0` (`80`) | `37` / `37` | `0x0c` | framework | [frameworks-and-tokens.md](./references/frameworks-and-tokens.md) |
| `com.android.systemui` | `17.99.02` (`179902`) | `37` / `37` | `0x7f` | `com.android.systemui`, `:ui`, `:screenshot`, `:tuner` | [systemui-architecture-and-shade.md](./references/systemui-architecture-and-shade.md), [systemui-statusbar-qs-controls.md](./references/systemui-statusbar-qs-controls.md) |
| `com.android.settings` | `17.0.0` (`17000000`) | `33` / `37` | `0x7f` | `com.android.settings`, `:background` | [settings.md](./references/settings.md) |
| `com.android.launcher` | `17.3.12` (`170030012`) | `35` / `37` | `0x7f` | `com.android.launcher` | [launcher.md](./references/launcher.md) |
| `com.oplus.battery` | `1.3.7` (`37`) | `37` / `37` | `0x7f` | `com.oplus.athena` (default), **`:ui`** (UI), `:remote` | [oplus-battery.md](./references/oplus-battery.md) |
| `com.oplus.eyeprotect` | `17.0.1` (`17000001`) | `33` / `37` | `0x7f` | `com.oplus.eyeprotect`, `:service` | [oplus-eyeprotect.md](./references/oplus-eyeprotect.md) |
| `com.oplus.notificationmanager` | `17.100.016` (`17100016`) | `33` / `37` | `0x7f` | main (`QSPersonalityActivity`, `KeyguardLauncherSettingsActivity`), **`:ui`**, `:mcs` | [oplus-notificationmanager.md](./references/oplus-notificationmanager.md) |
| `com.oplus.securitypermission` | `17.00.003` (`1700003`) | `37` / `37` | `0x7f` | `com.oplus.securitypermission` | [oplus-securitypermission.md](./references/oplus-securitypermission.md) |
| `com.oplus.wirelesssettings` | `17.5.18` (`17005018`) | `37` / `37` | `0x7f` | main (UI/Dialogs/Inline), `:qrscan`, `:seed`, `:tzupdate` | [oplus-wirelesssettings.md](./references/oplus-wirelesssettings.md) |

Machine-readable metadata across all 10 APKs is stored in [inventory.json](../../../decompiled/inventory.json).

---

## 2. Quick Routing Matrix

| UI Surface to Modify | Read First |
| --- | --- |
| System Monet palettes (`system_*`), `Theme.DeviceDefault.*`, global `oplus` (`0x0c`) toast/dialog/corner tokens | [frameworks-and-tokens.md](./references/frameworks-and-tokens.md) |
| Shared COUI cards, preferences, switches, seekbars, dialogs, bottom sheets, dynamic `couiColor*` attrs | [coui-design-system.md](./references/coui-design-system.md) |
| SystemUI DI/`*Ex` overrides, Notification Shade, Notification Cards, Heads-Up, Lockscreen/Keyguard, Blur/Scrim | [systemui-architecture-and-shade.md](./references/systemui-architecture-and-shade.md) |
| Status Bar (Clock, Battery, Fluid Cloud/Capsule), Classic & Split QS/Control Center, Volume Dialog, Gesture Pill, Power Menu | [systemui-statusbar-qs-controls.md](./references/systemui-statusbar-qs-controls.md) |
| Settings Homepage, Search Bar, Account Card, Preference/CardList styling, About Phone, Display/Sound | [settings.md](./references/settings.md) |
| Launcher Workspace, Dock/Hotseat, Large Folders, App Drawer, Icons/Badges, Recents/TaskView, Overview/Wallpaper Blur | [launcher.md](./references/launcher.md) |
| Battery page, usage graph, battery level bar, charging/health, GT Mode overlay, Startup Manager | [oplus-battery.md](./references/oplus-battery.md) |
| Eye Comfort, Circadian/Rhythm card, Color Temp/Paper Texture slider, Ink Mode QS inline panel | [oplus-eyeprotect.md](./references/oplus-eyeprotect.md) |
| Notification & Status Bar settings, Live Alerts/Fluid Cloud settings, QS Tile Shape (`QSPersonalityActivity`), Zen Mode | [oplus-notificationmanager.md](./references/oplus-notificationmanager.md) |
| App Control Center UI, 7-day block histogram (`PillarView`), Screen Share Protect, Malicious Intercept dialog styling | [oplus-securitypermission.md](./references/oplus-securitypermission.md) |
| Wi-Fi/WLAN, Bluetooth, Hotspot, Connection & Sharing, NFC, Wi-Fi/BT QS Inline Detail panels | [oplus-wirelesssettings.md](./references/oplus-wirelesssettings.md) |

---

## 3. Universal ColorOS UI Hooking Playbook & Gotchas

1. **COUI Static Bundling & Runtime Attribute Resolution**:
   - `com.coui.appcompat.*` is **statically bundled** inside every app APK (`0x7f` prefix with different hex IDs per APK—never hardcode `0x7f*` IDs across apps).
   - Widgets resolve colors dynamically via `COUIContextUtil.getAttrColor(context, attrId)` (with special alpha-remapping for `couiColorFocus`, `couiColorDisable`, `couiColorFocusOutline`) and `COUIThemeOverlay.getInstance().applyThemeOverlays(context)` (reading `OplusExtraConfiguration.mMaterialColor`). Replacing static `res/color/*.xml` entries misses most COUI surfaces; hook `COUIContextUtil` / `COUIThemeOverlay` or target `COUICardListSelectedItemLayout` / `COUISwitch` / `COUISeekBar` directly.
2. **Oplus `*Ex` / `*ExImpl` Overrides in SystemUI**:
   - Stock AOSP SystemUI classes frequently bypass their own logic in favor of `DependencyEx` (`OplusDependencyImpl`) or Dagger `*ModuleExImpl` delegates: e.g., `NotificationBackgroundViewExtImp` replaces `NotificationBackgroundView.draw()`, `OplusHeadsUpImpl` moves heads-up banners to an independent `HeadsUpContainerWindow`, `OplusSeparateQSManager` replaces `OplusQSImpl` in Split Control Center mode, `StatBatteryMeterView` replaces `BatteryMeterView`, `OplusVolumeDialogImpl` replaces `VolumeDialogImpl`, `OplusNavigationHandle` replaces `NavigationHandle`, and `OplusGlobalActionsDialog` / `OplusShutdownView` replace `GlobalActionsDialogLite`.
3. **Blur & Smooth-Corner Pipelines**:
   - Rounded rectangles in ColorOS are rarely plain `GradientDrawable` corners. COUI uses `RoundCornerUtil.getRoundCornerForOS17`, `COUIShapePath`, and `OplusOutlineAdapter.setSmoothRoundRect(...)`; SystemUI uses `ViewBlurProxy` (`PlatformBlurDrawable`, `BackgroundBlurDrawable`, `StaticBlurDrawable`) + `SmoothRoundEx`; Launcher uses `OplusBlurManager` / `OplusBlurProperties` / `SmoothRoundedManager` / `WorkSpaceScrimView` (`createKawaseBlurEffect`).
4. **Cross-APK Settings Scope & Multi-Process Traps**:
   - Many top-level Settings entries jump out of `com.android.settings` into `com.oplus.wirelesssettings`, `com.oplus.battery`, `com.oplus.notificationmanager`, `com.oplus.securitypermission`, or `com.oplus.eyeprotect`.
   - **Process filtering**: In `com.oplus.battery`, UI Activities run in `com.oplus.battery:ui` while `GTModeTile` runs in `com.oplus.athena`. In `com.oplus.notificationmanager`, Notification/Live-Alert UI runs in `com.oplus.notificationmanager:ui` while `QSPersonalityActivity` and `KeyguardLauncherSettingsActivity` run in the main process `com.oplus.notificationmanager`.
   - **Settings background traps**: `PreferenceFragment.onViewCreated()` overrides list backgrounds with `coui_list_preference_bg` (`0x7f080919`), `HomepagePreLoader` caches homepage `COUIRecyclerView` instances early, and `AppBarBlurHelper` disables blur when `ThemeUtils.isRejectTheme` is true.
5. **Framework `0x01` / `0x0c` Resources & Night Mode**:
   - App APKs query `oplus` (`0x0c`) resources at runtime via `Resources.getIdentifier(name, type, "oplus")` rather than compile-time XML links, so `XResources.setSystemWideReplacement("oplus", ...)` works across processes—provided you preserve `values` vs `values-night` differentiation.
6. **R8 Obfuscation Boundaries**:
   - `com.android.settings`, `com.android.systemui`, `com.oplus.notificationmanager`, and `com.oplus.wirelesssettings` keep readable `com.coui.*` / `com.oplus.*` class names (except main WirelessSettings fragments like `wifi.F`, `bluetooth.C0388l`).
   - `com.android.launcher`, `com.oplus.battery`, `com.oplus.eyeprotect`, and `com.oplus.securitypermission` apply R8 minification to helper/fragment classes (`DeviceProfile` delegates `j4.*`, `PowerConsumptionFragment` `i9.k0`, `ProtectEyesFragment` `e8.w`, `d6.j`), while keeping manifest Activities, custom `View`/`Preference` classes, `TAG` logs, and Kotlin `@Metadata` intact for DexKit resolution.

---

## 4. Query & Verification Scripts

All helper scripts live in [scripts/](./scripts/) and use only Python 3 stdlib + `rg`.

- **Regenerate APK metadata inventory** (`decompiled/inventory.json`):
  ```bash
  python3 .agents/skills/coloros-ui-reference/scripts/apk_inventory.py
  ```
- **Look up resource names, `public.xml` hex IDs, and light/night XML definitions**:
  ```bash
  python3 .agents/skills/coloros-ui-reference/scripts/query_res.py --apk oplus --name "toast|dialog.*radius" --values
  python3 .agents/skills/coloros-ui-reference/scripts/query_res.py --apk com.android.systemui --id 0x7f0d0514 --values
  ```
- **Search Manifest Activities, Layout XMLs, and JADX Java sources**:
  ```bash
  python3 .agents/skills/coloros-ui-reference/scripts/query_ui.py --apk com.android.settings --activity "Homepage|SubSettings"
  python3 .agents/skills/coloros-ui-reference/scripts/query_ui.py --apk com.android.systemui --layout "OplusClearAllButton"
  python3 .agents/skills/coloros-ui-reference/scripts/query_ui.py --apk com.android.launcher --java "OplusHotseat"
  ```
