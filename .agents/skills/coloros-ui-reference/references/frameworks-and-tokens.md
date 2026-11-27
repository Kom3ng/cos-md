# ColorOS 17 Frameworks & Global Tokens (`android` `0x01` & `oplus` `0x0c`)

Hook-ready reference for the two system framework resource packages in ColorOS 17 (API 37): `android` (`0x01`) and `oplus` (`0x0c`). All names, values, layouts, and `public.xml` hex IDs below are verified from `decompiled/apktool/{android,oplus}/` and `decompiled/inventory.json`.

---

## 1. Package & SDK Metadata

| Property | `android.apk` (`android`) | `oplus.apk` (`oplus`) |
| --- | --- | --- |
| Package Name | `android` | `oplus` |
| Package Resource Prefix | `0x01` (`packageId: 1`) | `0x0c` (`packageId: 12`) |
| `versionName` / `versionCode` | `17` / `37` | `8.0` / `80` |
| `minSdkVersion` / `targetSdkVersion` | `37` / `37` | `37` / `37` |
| `compileSdkVersion` | `""` (platform) | `37` (usesFramework `ids: [1]`) |
| `sharedUserId` | `android.uid.system` | `android.uid.system` |
| `applicationTheme` | `@style/Theme.DeviceDefault.Light.DarkActionBar` | `""` |
| Key Resource Counts | `attr`: 1594, `^attr-private`: 299, `color`: 1215, `dimen`: 986, `style`: 1381, `layout`: 397 | `attr`: 174, `color`: 490, `dimen`: 599, `style`: 109, `layout`: 90 |

---

## 2. `android.apk` (`0x01`) Monet, Themes & Dimensions

### 2.1 Monet / Material You Dynamic Color Palettes

In `android/res/values/colors.xml`, base tonal palette entries (`0`, `10`, `50`, `100`..`1000`) and Material 3 `fixed` / `error` roles are **indirections** to `*_light` in `values/colors.xml` and `*_dark` in `values-night/colors.xml`:

- **Tonal Palettes** (`0`, `10`, `50`, `100`, `200`, `300`, `400`, `500`, `600`, `700`, `800`, `900`, `1000`):
  - `system_neutral1_0` (`0x0106001d`) → `system_neutral1_1000` (`0x01060029`) (`_light` `#ffffff`..`#000000`; e.g., `100`: `0x01060020` → `system_neutral1_100_light` `0x01060444` `#e3e2e7` / `_dark` `0x01060443`; `900`: `0x01060028` → `system_neutral1_900_light` `0x01060458` `#1a1b20` / `_dark` `0x01060457`).
  - `system_neutral2_0` (`0x0106002a`) → `system_neutral2_1000` (`0x01060036`) (e.g., `system_neutral2_100` `0x0106002d`).
  - `system_accent1_0` (`0x01060037`) → `system_accent1_1000` (`0x01060043`) (e.g., `100`: `0x0106003a` → `_light` `0x010603cd` / `_dark` `0x010603cc`; `600`: `0x0106003f` → `_light` `0x010603db` / `_dark` `0x010603da`).
  - `system_accent2_0` (`0x01060044`) → `system_accent2_1000` (`0x01060050`) (e.g., `system_accent2_100` `0x01060047`).
  - `system_accent3_0` (`0x01060051`) → `system_accent3_1000` (`0x0106005d`) (e.g., `system_accent3_100` `0x01060054`).
  - `system_error_0` (`0x010600c5`) → `system_error_1000` (`0x010600d1`).

- **DeviceDefault Semantic Aliases** (in `values/colors.xml`; `accent_device_default` flips to `@color/accent_device_default_dark` in `values-night/colors.xml`):
  - `accent_device_default` (`0x010600eb`) → `@color/accent_device_default_light` (`0x010600ed`, `@color/system_accent1_600`) / `_dark` (`0x010600ec`, `@color/system_accent1_100`)
  - `accent_primary_device_default` (`0x010600f0`) → `@color/system_accent1_100`; `accent_secondary_device_default` (`0x010600f3`) → `system_accent2_100`; `accent_tertiary_device_default` (`0x010600f6`) → `system_accent3_100`
  - `background_device_default_dark` (`0x01060110`) → `@color/system_neutral1_900`; `background_device_default_light` (`0x01060111`) → `@color/system_neutral1_50`
  - `foreground_device_default_dark` (`0x01060257`) → `@color/text_color_primary_device_default_dark` (`0x010604a5`)
  - `foreground_device_default_light` (`0x01060258`) → `@color/text_color_primary_device_default_light` (`0x010604a6`)

- **Material 3 `system_*_light` / `system_*_dark` Roles** (selected `public.xml` IDs & default seed hexes):

| Role | Light Name & ID | Light Default | Dark Name & ID | Dark Default |
| --- | --- | --- | --- | --- |
| Primary | `system_primary_light` (`0x01060060`) | `#4c5e8b` | `system_primary_dark` (`0x0106008b`) | `#b8c6ee` |
| On Primary | `system_on_primary_light` (`0x01060061`) | `#f9f8ff` | `system_on_primary_dark` (`0x0106008c`) | `#323f60` |
| Primary Container | `system_primary_container_light` (`0x0106005e`) | `#b9cbff` | `system_primary_container_dark` (`0x01060089`) | `#445274` |
| On Primary Container | `system_on_primary_container_light` (`0x0106005f`) | `#30436e` | `system_on_primary_container_dark` (`0x0106008a`) | `#dae3ff` |
| Secondary / Container | `system_secondary_light` (`0x01060064`) / `0x01060062` | `#585f72` / `#dce2f9` | `system_secondary_dark` (`0x0106008f`) / `0x0106008d` | `#c0c6dc` / `#353b4d` |
| Tertiary / Container | `system_tertiary_light` (`0x01060068`) / `0x01060066` | `#6b5780` / `#e1c8f8` | `system_tertiary_dark` (`0x01060093`) / `0x01060091` | `#edd8ff` / `#e1c8f8` |
| Background | `system_background_light` (`0x0106006a`) | `#faf8fe` | `system_background_dark` (`0x01060095`) | `#0d0e12` |
| Surface | `system_surface_light` (`0x0106006c`) | `#faf8fe` | `system_surface_dark` (`0x01060097`) | `#0d0e12` |
| Surface Container Lowest | `system_surface_container_lowest_light` (`0x0106006f`) | `#ffffff` | `system_surface_container_lowest_dark` (`0x0106009a`) | `#000000` |
| Surface Container Low | `system_surface_container_low_light` (`0x0106006e`) | `#f3f3fa` | `system_surface_container_low_dark` (`0x01060099`) | `#121318` |
| Surface Container | `system_surface_container_light` (`0x01060070`) | `#ededf6` | `system_surface_container_dark` (`0x0106009b`) | `#17191f` |
| Surface Container High | `system_surface_container_high_light` (`0x01060071`) | `#e7e7f1` | `system_surface_container_high_dark` (`0x0106009c`) | `#1d1f26` |
| Surface Container Highest | `system_surface_container_highest_light` (`0x01060072`) | `#e1e2ed` | `system_surface_container_highest_dark` (`0x0106009d`) | `#23262e` |
| On Surface / Variant | `0x0106006d` / `0x01060076` | `#30323a` / `#5d5f68` | `0x01060098` / `0x010600a1` | `#e4e5f0` / `#a9aab5` |
| Outline / Variant | `0x01060077` / `0x010600c0` | `#787a84` / `#b0b1bc` | `0x010600a2` / `0x010600c1` | `#73757f` / `#454850` |
| Error / Container | `system_error_light` (`0x01060078`) / `0x0106007a` | `#a83836` / `#fa746f` | `system_error_dark` (`0x010600a3`) / `0x010600a5` | `#fa746f` / `#871f21` |
| Inverse Surface / Primary | `0x010600d4` / `0x010600d3` | `#0d0e12` / `#b9cbff` | `0x010600da` / `0x010600d9` | `#faf8fe` / `#515e81` |

> **Note on `system_*_fixed`**: `system_primary_fixed` (`0x010600b4`), `system_primary_fixed_dim` (`0x010600b5`), `system_on_primary_fixed` (`0x010600b6`), `system_on_primary_fixed_variant` (`0x010600b7`), and `secondary`/`tertiary` fixed variants (`0x010600b8`–`0x010600bf`) are in `public.xml` and swap from `@color/*_light` to `@color/*_dark` in `values-night/colors.xml`, whereas the underlying `system_*_fixed_{light,dark}` targets are private (not in `public.xml`).

### 2.2 `Theme.DeviceDefault.*` Styles

| Style | Hex ID | Parent (Light / Night) | Key Mapped Tokens |
| --- | --- | --- | --- |
| `Theme.DeviceDefault` | `0x01030128` | `@style/Theme.DeviceDefaultBase` | `colorBackground=@color/system_surface_container_dark`, `textColorPrimary=@color/system_on_surface_dark` |
| `Theme.DeviceDefault.NoActionBar` | `0x01030129` | `@style/Theme.Material.NoActionBar` | `colorBackground=@color/system_surface_container_dark`, `alertDialogTheme=@style/Theme.DeviceDefault.Dialog.Alert` |
| `Theme.DeviceDefault.Light` | `0x0103012b` | `@style/Theme.Material.Light` | `colorBackground=@color/system_surface_container_light`, `backgroundDimAmount=0.7`, `textColorPrimary=@color/system_on_surface_light` |
| `Theme.DeviceDefault.Light.NoActionBar` | `0x0103012c` | `@style/Theme.Material.Light.NoActionBar` | `colorBackground=@color/system_surface_container_light`, `alertDialogTheme=@style/Theme.DeviceDefault.Light.Dialog.Alert` |
| `Theme.DeviceDefault.Light.DarkActionBar` | `0x0103013f` | `@style/Theme.Material.Light.DarkActionBar` | Default `android.apk` app theme |
| `Theme.DeviceDefault.DayNight` | `0x010302e3` | Light: `Theme.DeviceDefault.Light` / Night: `Theme.DeviceDefault` | Automatic DayNight switch |
| `Theme.DeviceDefault.Settings` | `0x01030223` | Light: `Theme.DeviceDefault.Light` / Night: `Theme.DeviceDefault` | `dialogCornerRadius=@dimen/config_dialogCornerRadius`, `buttonCornerRadius=@dimen/config_buttonCornerRadius`, `colorAccent=@color/accent_device_default_light`, `windowLightStatusBar=true`, `windowLightNavigationBar=true` |
| `Theme.DeviceDefault.Dialog` / `.Light.Dialog` | `0x0103012e` / `0x01030132` | `Theme.Material(.Light).Dialog` | `colorBackground=@color/system_surface_container_{dark,light}` |
| `Theme.DeviceDefault.Dialog.Alert` / `.Light.Dialog.Alert` | `0x010302d1` / `0x010302d2` | `Theme.Material(.Light).Dialog.Alert` | `dialogCornerRadius=@dimen/config_dialogCornerRadius`, `colorBackgroundFloating=@color/background_floating_device_default_{dark,light}` |
| `Theme.DeviceDefault.Dialog.Alert.DayNight` | `0x01030411` | Light: `.Light.Dialog.Alert` / Night: `.Dialog.Alert` | DayNight alert dialog theme |
| `Theme.DeviceDefault.Resolver` | `0x01030421` | `@style/Theme.DeviceDefault.ResolverCommon` | `windowLightNavigationBar=true` |
| `Theme.DeviceDefault.SystemUI` | `0x01030433` | `@style/Theme.DeviceDefault.Light` | Maps `colorSurface=@color/system_surface_container_light`, `colorSurfaceHeader=@color/system_surface_container_highest_light`, `colorAccentPrimary=@color/accent_primary_device_default`, `colorAccentPrimaryVariant=@color/system_primary_container_light` |

### 2.3 `android` (`0x01`) Key Dimensions

| Category | Resource Name | Hex ID | Value |
| --- | --- | --- | --- |
| Status Bar | `status_bar_height` / `_portrait` / `_landscape` | `0x01050386` / `0x01050389` / `0x01050388` | `32.0dp` (`status_bar_height` points to `_portrait` or `_landscape` in `values-land`) |
| Status Bar Icons | `status_bar_icon_size` / `status_bar_system_icon_size` | `0x0105038a` / `0x0105038d` | `22.0dp` / `15.0dp` (`_intrinsic_size`: `17.0dp` `0x0105038c`) |
| Nav Bar | `navigation_bar_height` / `navigation_bar_frame_height_gestural` | `0x01050283` / `0x0105027f` | `44.0dp` / `44.0dp` (`navigation_bar_height_gestural` `0x01050285` = `16.0dp`, `navigation_bar_gesture_larger_height` `0x01050282` = `80.0dp`) |
| Dialog Corners | `config_dialogCornerRadius` / `dialog_corner_radius` | `0x0105010e` / `0x01050189` | `28.0dp` / `2.0dp` (`chooser_corner_radius` `0x010500f1` = `28.0dp`) |
| Dialog Width | `dialog_min_width_major` / `dialog_min_width_minor` | `0x01050003` / `0x01050004` | `65.0%` / `95.00001%` (`values-large`: `55.000008%` / `79.99999%`) |
| Blur / Corner | `default_background_blur_radius` / `rounded_corner_radius` | `0x01050178` / `0x0105035c` | `100.0dp` / `0.0dp` (ColorOS overrides rounded corners in `oplus` & SystemUI) |
| Toast | `toast_width` / `toast_y_offset` / `toast_elevation` | `0x010503c6` / `0x010503c7` / `0x010503c4` | `300.0dp` / `86.0dp` (`24.0dp` land) / `2.0dp` |

---

## 3. `oplus.apk` (`0x0c`) Global Color Tokens, Dimens, Styles & Layouts

### 3.1 Color Tokens (`values/colors.xml` + `values-night/colors.xml`)

`oplus.apk` defines ColorOS brand/accent/surface/dialog/toast tokens and `C01`–`C28` theme palette attributes:

| Group | Resource Name | Hex ID | Light (`values/colors.xml`) | Night (`values-night/colors.xml`) |
| --- | --- | --- | --- | --- |
| Brand / Primary | `brand_color_default` | `0x0c060093` | `#ff00925f` | *(no night override)* |
| Brand (Realme) | `brand_color_default_realme` | `0x0c060094` | `#ff1a61e3` | *(no night override)* |
| Oplus Accent | `oplus_primary_default` / `oplus_green_primary` | `0x0c06013e` / `0x0c06012d` | `#ff2ad181` | *(no night override)* |
| Preset Accents | `oplus_blue_primary` / `oplus_red_primary` / `oplus_purple_primary` / `oplus_yellow_primary` / `oplus_skyblue_primary` | `0x0c0600f7` / `0x0c060147` / `0x0c060141` / `0x0c06016c` / `0x0c06015d` | `#ff007aff` / `#ffea3447` / `#ff7828ff` / `#ffffcb1b` / `#ff38d7d5` | *(no night override)* |
| Green Tint Controls | `oplus_green_tint_control_normal` / `_pressed` / `_disabled` / `oplus_green_tint_light_normal` | `0x0c06012f` / `0x0c060130` / `0x0c06012e` / `0x0c060131` | `#ff2ad181` / `#ff25b871` / `#26000000` / `#ffdff8ec` | `_disabled`: `#4dffffff`, `_light_normal`: `#ff0f4d2f` |
| Blue Tint Controls | `oplus_blue_tint_control_disabled` / `oplus_blue_tint_light_normal` | `0x0c0600f9` / `0x0c0600fe` | `#26000000` / `#ffd7eaff` | `#4dffffff` / `#ff00254d` |
| Toast | `oplus_toast_bg_color` / `oplus_toast_text_color` / `oplus_toast_stroke_color` | `0x0c060166` / `0x0c060037` / `0x0c060167` | `#ffffff` / `#d9000000` / `#e0e0e0` | `bg`: `#242424`, `text`: `#d9ffffff` |
| Alert Dialog | `oplus_alert_dialog_title_text_color` / `oplus_alert_dialog_content_text_color` / `oplus_alert_dialog_background_tint` | `0x0c060023` / `0x0c060022` / `0x0c0600f1` | `#ff000000` / `#ff000000` / `#fafafa` | `title`: `#ffffffff`, `content`: `#ffffffff` |
| Dialog Buttons | `oplus_dialog_button_text_color_center` / `oplus_dialog_button_text_color_bottom` / `oplus_dialog_button_divider_color` | `0x0c060120` / `0x0c06011f` / `0x0c060020` | `#2d40e9` / `#ff000000` / `#0d000000` | `#6b97ff` / `#ffffffff` / `#33ffffff` |
| Popup List Blur | `coui_popup_list_blend_blur` / `coui_popup_list_mixnd_blur` / `coui_popup_list_background_color_above_blur` | `0x0c060063` / `0x0c060064` / `0x0c060065` | `#4d4d4d` / `#ccb2b2b2` / `#00000000` | `blend`: `#737373`, `mixnd`: `#cc404040` |
| Resolver / Share | `oplus_resolver_navigation_bar` / `oplus_resolver_share_blue` / `oplus_resolver_icon_placeholder_color` | `0x0c060038` / `0x0c06015b` / `0x0c06014f` | `#f5f5f5` / `#2d40e9` / `#f8f9fa` | `#2e2e2e` / `#4c65ff` / `#44484c` |
| Background Slots | `background_color_light_default` / `_standard_default` / `_dark_default` | `0x0c060083` / `0x0c06008b` / `0x0c06006e` | `#fff2f2f2` / `#ffe6e6e6` / `#ffffffff` | *(no night override)* |

### 3.2 Dimensions (`values/dimens.xml`)

| Category | Resource Name | Hex ID | Value |
| --- | --- | --- | --- |
| Dialog Corners | `oplus_alert_dialog_bg_radius` / `oplus_alert_dialog_corner_radius` / `alert_dialog_bottom_corner_radius` / `alert_dialog_center_corner_radius` | `0x0c05001b` / `0x0c0500dd` / `0x0c050026` / `0x0c050185` | `24.0dp` / `22.0dp` / `22.0dp` / `18.0dp` |
| Bottom Sheet / Popup | `op_config_bottomDialogCornerRadius` / `oplus_popup_list_window_content_radius` / `floating_toolbar_corner_radius` | `0x0c0500aa` / `0x0c0500ba` / `0x0c05007c` | `16.0dp` / `16.0dp` / `12.0dp` |
| Smooth Corners | `coui_round_corner_xl_radius` / `coui_round_corner_xl_weight` / `coui_round_corner_m_weight` / `rounded_corners` | `0x0c050191` / `0x0c050192` / `0x0c050114` / `0x0c0500f6` | `16.0dp` / `0.99` / `1.1` / `35.0dp` |
| Dialog Size | `oplus_dialog_width` / `oplus_alert_dialog_max_width` / `oplus_alert_dialog_builder_max_width` / `oplus_dialog_max_height` | `0x0c050018` / `0x0c0501a2` / `0x0c050196` / `0x0c050014` | `360.0dp` / `360.0dp` / `400.0dp` / `470.0dp` |
| Toast | `oplus_toast_bg_radius` / `oplus_toast_stroke_width` / `oplus_toast_window_base_size` / `oplus_toast_text_size` | `0x0c0500be` / `0x0c050255` / `0x0c0500bf` / `0x0c05006d` | `10.0dp` / `1.0px` / `328.0dp` / `14.0sp` |
| Shadows | `support_shadow_size` / `support_shadow_size_level_three` / `zoom_float_handle_shadow_elevation` | `0x0c05010c` / `0x0c0500ed` / `0x0c05010d` | `8.0dp` / `16.0dp` / `6.669983dp` |
| Design Spacing / Type | `M1`..`M15` (`1.0dp`..`72.0dp`, e.g., `M5` `12.0dp`, `M8` `18.0dp`, `M10` `24.0dp`); `TD01`..`TD25` (`8.0sp`..`70.0sp`, e.g., `TD09` `16.0sp`, `TD11` `18.0sp`) | — | Referenced by `oplus` styles/dimens |

### 3.3 Styles, Themes, Smooth-Corner Attrs & Layouts

- **Themes & Dialog Styles** (`oplus/res/values/styles.xml`):
  - `Theme` (`0x0c030002`, parent `@android:style/Theme.Material`): sets `isOplusTheme=true`, `oplusTintControlNormal=@color/oplus_green_tint_control_normal`, `oplusTintLightNormal=@color/oplus_green_tint_light_normal`, `android:toastFrameBackground=@drawable/oplus_toast_frame`, `android:dialogTheme=@style/Theme.Dialog`, `android:alertDialogTheme=@style/Theme.Dialog.Alert`, and binds `C01`–`C28` (`C05`=`0x0c010007`, `C20`=`0x0c010008`, `C24`=`0x0c01000b`, `C25`=`0x0c010050`, `C26`=`0x0c010051`, `C27`=`0x0c010052`, `C28`=`0x0c010053`).
  - Brand variants: `Theme.Realme` (`0x0c03000d`), `Theme.ONEPLUS` (`0x0c030058`).
  - Dialog themes: `Theme.Dialog` (`0x0c030006`), `Theme.Dialog.Alert` (`0x0c030007`), `Theme.Dialog.Alert.Share` (`0x0c030020`), `OplusAlertDialog` (`0x0c03003d`, `isOplusAlertDialogBuilderTheme=true`), `OplusAlertDialog.Center` (`0x0c030029` → `AlertDialogStyle.Center` `0x0c03001c`), `OplusAlertDialog.Bottom` (`0x0c03002a` → `AlertDialogStyle.Bottom` `0x0c03001b`), `PermissionControllerSettings` (`0x0c030011`), `Animation.Activity` (`0x0c03001e`), `Animation.Oplus.Dialog` (`0x0c030030`), `OplusToolTips` (`0x0c03002d`).
- **Toast / Corner / Shadow Attrs** (`oplus/res/values/attrs.xml`):
  - `isOplusTheme` (`0x0c010004`), `oplusTintControlNormal` (`0x0c010005`), `oplusTintLightNormal` (`0x0c010006`), `oplusTintControlDisabled` (`0x0c010086`), `oplusTintControlPressed` (`0x0c010087`), `oplusTintLightPressed` (`0x0c010088`).
  - `oplusToastLayout` (`0x0c01002d`), `oplusToastOffsetY` (`0x0c010089`), `oplusToastStyle` (`0x0c01008a`), `oplusAddMaskView` (`0x0c01007c`), `isOplusAlertDialogBuilderTheme` (`0x0c01003a`).
  - Corner & shadow attrs: `rfRadius` (`0x0c01000a`), `alertCornerRadius` (`0x0c01000c`), `containerShadowColor` (`0x0c010033`), `containerShadowRadius` (`0x0c010034`), `containerCornerRadius` (`0x0c010036`).
- **Key Layouts & Drawables**:
  - `oplus_toast_frame` (`0x0c080039`, `res/drawable/oplus_toast_frame.xml`): `<shape android:shape="rectangle">` containing `<solid android:color="@color/oplus_toast_bg_color" />`, `<corners android:radius="@dimen/oplus_toast_bg_radius" />`, `<stroke ... />`, and the framework-extended `<smooth-rect />` tag.
  - `oplus_center_alert_dialog_layout` (`0x0c090437`), `oplus_bottom_alert_dialog_layout` (`0x0c090438`): rooted at `com.oplus.widget.OplusMaxLinearLayout` with `@style/OplusAlertDialogLayoutStyle` (`android:background="@drawable/oplus_alert_dialog_inset_bg"` `0x0c0801ec`, `0x0c0801ee` full bg).
  - `oplus_popup_list_window_layout` (`0x0c090433`): rooted at `com.oplus.widget.popupwindow.RoundFrameLayout` with `app:rfRadius="@dimen/oplus_popup_list_window_content_radius"`.
  - `oplus_floating_popup_container` (`0x0c090412`), `oplus_resolver_dialog` (`0x0c090008`), `oplus_resolver_grid` (`0x0c09040e`), `oplus_boot_message_dialog` (`0x0c090002`).

### 3.4 How App APKs Reference `oplus` (`0x0c`) Resources

Across the 8 decompiled app APKs, XML files do **not** use `@oplus:*` or `@*oplus:*` compile-time links, and Java sources do not import `com.oplus.internal.R`. Instead, system apps look up `0x0c` resources dynamically at runtime via `Resources.getIdentifier(name, type, "oplus")`:
- Example (`com.android.systemui`): `OplusScreenDecorationsExImpl.java` resolves `"oplus_rc_top_left..."` (`"drawable"`, `"oplus"`), `ScreenDecorations.java` resolves `"config_oplusDisplaySoftRoundedCornerEnableArray"` (`"array"`, `"oplus"`) and `"config_oplusMainDisplaySoftRoundedCornerEnable"` (`"bool"`, `"oplus"`), `OplusNavigationHandle.java` resolves `"dimen"` from `"oplus"`.
- Example (`com.android.launcher`): `ResourceUtils.java` resolves `"dimen"` from `"oplus"`; `LauncherIconConfig.java` resolves `"custom_icon_cubic_enable"` (`"bool"`, `"oplus"`).
- Example (`com.oplus.notificationmanager`): `OplusRingtoneUtils.java` resolves `"brand_select_ringtone_files"` / `"brand_select_ringtone_names"` (`"array"`, `"oplus"`).

---

## 4. Xposed / LSPosed Resource-Hook Guidance

1. **System-wide static resource replacement (`android` vs `oplus`)**:
   - `XResources.setSystemWideReplacement("android", type, name, replacement)` targets `0x01` framework resources (e.g., `status_bar_height` `0x01050386`, `navigation_bar_height` `0x01050283`, `config_dialogCornerRadius` `0x0105010e`).
   - `XResources.setSystemWideReplacement("oplus", type, name, replacement)` targets `0x0c` resources (e.g., `oplus_toast_bg_color` `0x0c060166`, `oplus_toast_bg_radius` `0x0c0500be`, `oplus_popup_list_window_content_radius` `0x0c0500ba`, `oplus_alert_dialog_bg_radius` `0x0c05001b`). Because apps fetch many `oplus` tokens via `getIdentifier(..., "oplus")`, `setSystemWideReplacement("oplus", ...)` intercepts them across all processes.
2. **Watch `values` vs `values-night` indirections**:
   - In `android` (`0x01`), `system_neutral1_0` (`0x0106001d`) and `system_accent1_100` (`0x0106003a`) alias `@color/*_light` / `@color/*_dark`, and `system_*_fixed` (`0x010600b4`–`0x010600bf`) alias private `*_light`/`*_dark` names. If you replace `system_accent1_100` directly with a flat int color, you bypass day/night switching unless you supply a `ColorStateList` or hook the underlying `system_accent1_100_light` (`0x010603cd`) and `system_accent1_100_dark` (`0x010603cc`).
   - In `oplus` (`0x0c`), tokens like `oplus_toast_bg_color` (`#ffffff` / `#242424`) and `oplus_dialog_button_text_color_center` (`#2d40e9` / `#6b97ff`) have `values-night` overrides; replacing with a static `Integer` flattens night mode unless you check `Configuration.uiMode` or replace via `XResources.DrawableLoader` / `ResourceTypes`.
3. **Runtime dynamic overrides beat static `0x01`/`0x0c` colors in COUI apps**:
   - Monet wallpaper colors in `android` (`system_accent*`, `system_neutral*`, `system_surface*`) are overwritten at runtime by Android's `ThemeOverlayController` / `ColorScheme` resource overlay mechanism.
   - ColorOS system apps (`Settings`, `SystemUI`, `Launcher`, `WirelessSettings`, `NotificationManager`, `Battery`, `EyeProtect`, `SecurityPermission`) primarily render with their statically bundled `com.coui.appcompat.*` (`0x7f`) theme attributes resolved dynamically via `COUIContextUtil.getAttrColor(...)` and `COUIThemeOverlay.applyThemeOverlays(...)`—hooking `android` or `oplus` colors alone will **not** recolor COUI surfaces, cards, switches, or buttons (see `coui-design-system.md`).
