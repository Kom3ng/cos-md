# ColorOS 17 Wireless Settings (`com.oplus.wirelesssettings`) UI Reference

Verified against decompiled `com.oplus.wirelesssettings` (`versionName=17.5.18`, `versionCode=17005018`, `minSdk=37`, `targetSdk=37`, `compileSdk=36`, `sharedUserId=android.uid.system`, resource prefix `0x7f`).

---

## 1. App Metadata, Processes & Entry Points

### 1.1 Application & Process Architecture

| Property | Exact Value | Source |
|---|---|---|
| **Package** | `com.oplus.wirelesssettings` | `AndroidManifest.xml` |
| **Application** | `com.oplus.wirelesssettings.app.OplusWirelessSettingsApp` | `AndroidManifest.xml`, `OplusWirelessSettingsApp.java` |
| **Root Theme** | `@style/AppBaseTheme` (`0x7f120030`, parent `@style/Theme.COUI.Main`) | `AndroidManifest.xml`, `res/values/styles.xml` |
| **Processes** | **Main process (`com.oplus.wirelesssettings`)** hosts **all** Settings Activities, Dialogs, and `OplusWirelessInlineViewService`; `:qrscan` (`QrcodeActivity` camera barcode scanner); `:seed` (Hotspot Seedling card provider/receiver); `:tzupdate` (`AutoTimeZoneService` & receivers). | `AndroidManifest.xml` |
| **R8 Obfuscation Status** | **Mixed / partially obfuscated**: Core `com.android.settings.*` & `com.oplus.wirelesssettings.*` Activities, ViewModels, and custom `Preference` classes retain readable names, while **main PreferenceFragments are R8-obfuscated** (e.g., `com.oplus.wirelesssettings.wifi.F` = Wi-Fi Settings, `com.oplus.wirelesssettings.bluetooth.C0388l` = Bluetooth Settings, `com.oplus.wirelesssettings.wifi.tether.F` = Hotspot Settings, `p043g4.l` = NFC Settings, `p139x4.i` = Wi-Fi Network Detail, `com.oplus.wirelesssettings.m` = Connection & Sharing). | `SettingsGateway.java`, `a.java` |

### 1.2 Main Entry Points & Intent-to-Fragment Routing

`com.android.settings` launches Wireless Settings directly via `com.android.settings.SettingsActivity` inside `com.oplus.wirelesssettings` (declared in `top_level_settings_oplus.xml`, `wireless_settings.xml`, `BluetoothPreferenceController`, `WifiPreferenceController`, `TopLevelConnectSharePreferenceController`, `SettingsSliceHelper`).

`com.android.settings.SettingsActivity` extends `com.oplus.wirelesssettings.a` (`AbstractSettingsActivity`), whose `getIntent()` maps `AbstractSettingsActivity$ACTION_TYPE` to `EXTRA_SHOW_FRAGMENT`:

| Intent Action | Fragment / Activity | XML Preference Screen | Theme |
|---|---|---|---|
| `android.settings.WIFI_SETTINGS` | `com.oplus.wirelesssettings.wifi.F` (or `ViewOnClickListenerC0432p` if `extra_wizard_run=true`) | `@xml/wifi_settings2` (`0x7f14002d`) / `@xml/wifi_setup_wizard` | `@style/AppNoTitleTheme.PreferenceFragment` (`0x7f120032`) / `...WirelessWizardRun` |
| `android.settings.BLUETOOTH_SETTINGS` | `com.oplus.wirelesssettings.bluetooth.C0388l` | `@xml/bluetooth_settings` (`0x7f140003`) / `@xml/bluetooth_settings_table` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `wireless.settings.WIRELESS_SETTINGS` | `com.oplus.wirelesssettings.m` | `@xml/wireless_settings` (`0x7f14002f`) | `@style/AppNoTitleTheme.PreferenceFragment` |
| `android.settings.OPLUS_WIFI_AP_SETTINGS` / `com.android.settings.WIFI_TETHER_SETTINGS` | `com.oplus.wirelesssettings.wifi.tether.F` | `@xml/wifi_ap_settings` (`0x7f140027`) or `@xml/wifi_ap_settings_no_sim_data` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `android.settings.NFC_SETTINGS` / `NFCSHARING_SETTINGS` | `p043g4.l` (or `p050h4.c` Osaifu) | `@xml/nfc_settings` (`0x7f14000c`) / `@xml/nfc_settings_exp` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `android.net.vpn.SETTINGS` | `p101q4.e` (extends `VpnSettings`) | `@xml/vpn_settings2` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `android.settings.WIFI_P2P_SETTINGS` | `com.android.settings.wifi.p2p.WifiP2pSettings` | `@xml/wifi_p2p_settings` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `wireless.settings.WLAN_ASSISTANT_SETTINGS` | `com.oplus.wirelesssettings.wifi.D0` | `@xml/wlan_assistant_settings` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `wireless.settings.SLA_SETTINGS` | `N4.a` (`DashboardFragment`) | `@xml/sla_settings` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `wireless.settings.PRIVATE_DNS_SETTINGS` | `p003a4.e` | `@xml/private_dns` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `wireless.settings.WIFI_EDITOR` (`WifiEditor`) | `ConfigureWifiEntryFragment` / `AddNetworkFragment` | `@xml/wifi_add_network_view` | `@style/AppNoTitleTheme.PreferenceFragment` |
| `android.bluetooth.device.action.PAIRING_REQUEST` | `BluetoothPairingDialog` | `bluetooth_pin_confirm` / `bluetooth_pin_entry` | `@style/WirelessDialogAlertNoTitleTheme` (`0x7f12069a`) |
| `wireless.settings.panel.action.NFC` | `NfcPanelActivity` | `nfc_panel.xml` (`0x7f0c0131`) | `@style/WirelessDialogAlertNoTitleTheme` |
| `oplus.inlineui.action.SYS_INLINE_UI` (`QS_DETAIL_WIFI` / `QS_DETAIL_BLUETOOTH`) | `OplusWirelessInlineViewService` -> `wifi.tile.k` / `bluetooth.o` | `@xml/tile_wifi_settings` / `@xml/bluetooth_tile_details` | `@style/AppNoTitleTheme.SysInlinePreferenceFragment` (`0x7f120035`) or `@style/BT_ForceDark` |

*(Note: Mobile Network / SIM settings are NOT in `com.oplus.wirelesssettings`; they live in `com.android.phone` / `com.android.settings`.)*

---

## 2. UI Architecture & Key Screens

### 2.1 Base Activity, Fragment & Window Embedding

- **Base Activity (`com.oplus.wirelesssettings.a`)**: Extends `SettingsBaseActivity`, dynamically picks `@style/AppNoTitleTheme.PreferenceFragment` (or `...WirelessWizardRun` when `extra_wizard_run=true`), sets `R.layout.activity_preference` (`0x7f0c0031`), and swaps fragments into `@id/fragment_container`. `WindowInitializer` loads `@xml/main_split_config` for large-screen Activity Embedding.
- **Base Fragment (`com.oplus.wirelesssettings.d`)**: `WS_SettingsHighlightableFragment` (extends `InstrumentedPreferenceFragment` -> `ObservablePreferenceFragment` -> `COUIPreferenceFragment`). Inflates `wireless_preference_list_fragment.xml` (`0x7f0c019c`), manages `COUIAppBarLayout`, `COUIToolbar`, `HighlightablePreferenceGroupAdapter`, `EffectiveAnimationView` empty state, and loading overlay.

### 2.2 WLAN / Wi-Fi Pages & Dialogs

- **Main Wi-Fi Fragment (`com.oplus.wirelesssettings.wifi.F`)**: extends `AbstractC0409b` (`RestrictedDashboardFragment`), loads `@xml/wifi_settings2` (`0x7f14002d`).
  - Custom Widgets: `PasswordFreeGuideTipPreference`, `TallSwitchPreference`, `TallJumpPreference`, `COUILoadingPreferenceCategoryExt`, `OplusConnectionInfoWifiEntryPreference`, `OplusSavedWifiEntryPreference`, `OplusWifiEntryPreference` (from `com.oplus.settingslib.wifi`), `WifiQuickAppCardPreference` (`preference_wifi_quick_app_card.xml`).
  - Access Point Item Layout: `preference_accesspoint.xml` (`0x7f0c0147`, `COUICardListSelectedItemLayout`, `minHeight=@dimen/wifi_accesspoint_min_height` = `62.0dp`) with `@id/signal` (`@dimen/wifi_signal_icon_size` = `20.0dp`), `@android:id/title` (`@style/couiTextAppearanceHeadline6`), `ViewStub`s for frequency (`@id/stub_frequency`), merchant network (`@id/stub_merchant_network`), summary (`@id/stub_summary`), and detail info button `@id/pref_item_arrow` (`@drawable/wifi_item_info_ic`).
- **Wi-Fi Detail & QR Code**: `p139x4.i` (`@xml/wifi_network_detail`), `WifiSignalDetailPreference` (`wifi_signal_details.xml`), `WifiOperateItemsPreference` (`wifi_operate_view.xml`), `WifiQrCodeShareActivity` + `WifiQrCodeSharePanelFragment` (`COUIPanelFragment`, `wifi_qr_code_share.xml`, `0x7f0c0195`), `WifiDppConfiguratorActivity` (`wifi_dpp_configuratior.xml`), and `QrcodeActivity` (`:qrscan` process, `qrcode_layout.xml`).
- **Wi-Fi Alert Dialogs**: `WifiNoInternetDialog`, `WifiReselectApDialog`, `WifiNotifyDialog`, `WifiScanModeActivity`, `RequestToggleWiFiActivity` — all themed with `@style/WirelessDialogAlertNoTitleTheme` (`0x7f12069a`).

### 2.3 Bluetooth, Hotspot, Connection & Sharing, NFC & QS Inline Panels

- **Bluetooth (`com.oplus.wirelesssettings.bluetooth.C0388l`)**: extends `DeviceListPreferenceFragment`, loads `@xml/bluetooth_settings` (`0x7f140003`) / `bluetooth_settings_table.xml`.
  - Device row layout: `preference_bluetooth_device.xml` (`0x7f0c014f`, `COUICardListSelectedItemLayout`), `COUIRoundImageView` (`couiType="round"`), codec tag `ViewStub` (`@id/stub_codec_tag`), `PrimaryBluetoothDevicePreference`, `OtherBluetoothDevicePreference`, `AudioSharingCategory` / `AudioSharingDevicePreference`, `COUIJumpTipPreference` (`bluetooth_rename_device`).
  - Device Detail: `com.oplus.wirelesssettings.bluetooth.B` (`@xml/bluetooth_device_advanced`) with `A2dpProfilePreference` / `LeAudioProfilePreference` (`@xml/switch_loading_with_divider_menu_preference`).
  - Pairing & Connection Dialogs: `BluetoothPairingDialog` (`bluetooth_pin_confirm.xml` `0x7f0c003b`, `bluetooth_pin_entry.xml` `0x7f0c003c`), `BluetoothPermissionActivity` (`bluetooth_access.xml`), `QuickConnectDialogActivity` (`quick_connection_bottom_alert_dialog_layout.xml`).
- **Personal Hotspot (`com.oplus.wirelesssettings.wifi.tether.F`)**: `@xml/wifi_ap_settings` (`0x7f140027`), `WifiTetherPanelActivity` + `WifiTetherPanelFragment` (`@style/AppNoTitleTheme.SmartDriverPanel` `0x7f120034`).
- **Connection & Sharing (`com.oplus.wirelesssettings.m`)**: `@xml/wireless_settings` (`0x7f14002f`) linking Airplane Mode, Personal Hotspot, VPN (`p101q4.e`), NFC (`p043g4.l`), Private DNS (`p003a4.e`), Android Auto, Connect to TV, Phone Link, Screen Sharing.
- **QS Detail Inline Panels (`OplusWirelessInlineViewService`)**:
  - Hosts `com.oplus.wirelesssettings.wifi.tile.k` (`@xml/tile_wifi_settings`, `OplusWifiTileEntryPreference`) and `com.oplus.wirelesssettings.bluetooth.o` (`@xml/bluetooth_tile_details`, `BluetoothTileDevicePreference`) inside `FragmentHostLayout` (`wireless_inline_preference_list_fragment.xml`, `0x7f0c019a`).
  - `OplusWirelessInlineViewService.c(Context, A)` switches between `@style/BT_ForceDark` (when `isNightMode` or SystemUI `isDarkThemeColor`/`key_is_dark_theme_color` is true) and `@style/AppNoTitleTheme_SysInlinePreferenceFragment` (`0x7f120035`), then applies `COUIThemeOverlay.getInstance().applyThemeOverlays(context)`.

---

## 3. Theming, Colors & Dimensions

| Resource / Style | Light / Value | Night (`values-night/colors.xml`) | Notes |
|---|---|---|---|
| `AppNoTitleTheme.PreferenceFragment` | `0x7f120032` | inherits / night colors | `windowBackground=?couiColorBackgroundWithCard`, `statusBarColor=@color/wireless_system_bar_color`, `navigationBarColor=@color/wireless_navigation_bar_color` |
| `NoActionBarBlurTheme` | `0x7f12022d` | — | Parent `@style/Theme.COUI.Main` for standalone Wi-Fi Picker / Saved WLAN / DPP |
| `AppNoTitleTheme.SmartDriverPanel` | `0x7f120034` | — | Translucent transparent host for `COUIPanelFragment` bottom sheets (`WifiTetherPanelActivity`, `WifiQrCodeShareActivity`, `PaymentSettingsActivity`, `GeminiRelayActivity`) |
| `WirelessDialogAlertNoTitleTheme` | `0x7f12069a` | — | Parent `@style/Theme.COUI.Dialog.Alert`, `couiThemeIdentifier=@integer/couiBlueIdentifier` |
| `wireless_navigation_bar_color` | `#fff0f1f2` | `@android:color/black` | Bottom nav bar color |
| `wireless_system_bar_color` | `@android:color/transparent` | `@android:color/black` | Status bar color |
| `bt_color_bg_1..7` / `bt_color_icon_1..7` | `#fad2cf`..`#cbf0f8` | — | Bluetooth device avatar pastel palette |
| `wifi_accesspoint_min_height` | `62.0dp` | — | AP list item min height (`24dp` tile signal, `20dp` list signal) |

---

## 4. Concrete UI Hook Entry Points & Gotchas

1. **Process Scoping**: Hook `com.oplus.wirelesssettings` (main process) for Settings pages, Dialogs, and QS Inline Panels; hook `:qrscan` only for `QrcodeActivity`, and `:seed` only for Hotspot Seedling cards.
2. **Action-to-Fragment Indirection**: All top-level Settings intents enter `com.android.settings.SettingsActivity` (inside `com.oplus.wirelesssettings`) and are rewritten in `com.oplus.wirelesssettings.a.getIntent()` + `switchToFragmentExt(String, Bundle)`. Hook `a.switchToFragmentExt` or `d` (`WS_SettingsHighlightableFragment`) to intercept every PreferenceScreen uniformly.
3. **Obfuscated Fragment Names**: Main screens (`wifi.F`, `bluetooth.C0388l`, `wifi.tether.F`, `p043g4.l`, `p139x4.i`, `m`) are R8-renamed, whereas their XML screens (`wifi_settings2`, `bluetooth_settings`, `wifi_ap_settings`, `nfc_settings`, `wireless_settings`) and custom `Preference` classes (`OplusWifiEntryPreference`, `PrimaryBluetoothDevicePreference`, `BluetoothTileDevicePreference`) are stable.
4. **QS Detail Inline Theme Trap**: `OplusWirelessInlineViewService.d()` reads SystemUI bundle flags (`key_is_dark_theme_color` for Wi-Fi, `isDarkThemeColor` for BT) and forces `BT_ForceDark` if either SystemUI dark-color flag or system night mode is true. Hook `OplusWirelessInlineViewService.c(Context, A)` to adjust QS Wi-Fi/BT popup styling without breaking SystemUI light/dark tinting.
5. **Preload Cache**: `SettingsActivity.onCreate()` triggers background preference preloading (`com.oplus.wirelesssettings.p`), which can inflate Wi-Fi/BT preferences early—layout/preference hooks should handle off-screen pre-inflation cleanly.
