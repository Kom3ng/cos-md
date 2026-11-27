# ColorOS 17 SystemUI Status Bar, QS / Control Center, Volume, Nav & Power Reference

Verified against decompiled `com.android.systemui` (`versionName=17.99.02`, `versionCode=179902`, `compileSdk=37`).

---

## 1. Status Bar

### 1.1 Main Status Bar Layouts & Controllers

- **Layout**: `res/layout/status_bar.xml` (`0x7f0d0514`)
  - Root: `com.android.systemui.statusbar.phone.PhoneStatusBarView` (`@id/status_bar`, `0x7f0a0df3`, height `@dimen/status_bar_height` `0x7f071eea`).
  - Oplus Extension: `com.oplus.systemui.dagger.OplusHomeStatusBarExInitializerImpl` binds `com.oplus.systemui.statusbar.phone.PhoneStatusBarViewExImpl` (`PhoneStatusBarViewEx`) via `mPhoneStatusBarViewExFactory` and attaches `phoneStatusBarViewTouchHandlerExLazy` to `PhoneStatusBarViewController`.
  - Key child containers inside `status_bar.xml`:
    - `com.oplus.systemui.statusbar.seeding.CapsulePluginContainer` (`@id/seeding_card_container`, `0x7f0a0d01`, `tag="status_bar_capsule_container"`).
    - `LinearLayout` (`@id/status_bar_contents`, `tag="status_bar_contents"`):
      - `@id/status_bar_start_side_container` -> `StartSideExceptHeadsUpLayout` (`@id/status_bar_start_side_except_heads_up`) -> `StatClock` (`@id/clock`), `SystemPromptView` (`@id/system_prompt_view`), `@id/ongoing_activity_chip_primary` & `secondary`, `AlphaOptimizedFrameLayout` (`@id/notification_icon_area`, `0x7f0a0963`).
      - `Space` (`@id/cutout_space_view`, `tag="oplus_cutout_space_view"`).
      - `@id/status_bar_end_side_container` -> `EndSideContentLayout` -> `<include layout="@layout/system_icons" />` (`0x7f0d060b`).
    - `@id/dynamic_icon_group` -> `DynamicContentLayout` + `@id/privacy_chip_window`.

### 1.2 Clock, Battery, System Icons & Notification Icons

| Element | Class / Layout | Key IDs, Dimens & Behavior |
|---|---|---|
| **Clock** | `com.oplus.systemui.statusbar.widget.StatClock` (`extends com.android.systemui.statusbar.policy.Clock`) | `@id/clock` (`0x7f0a0306`), `@dimen/stat_clock_size` (`13.0dp`, `0x7f071eab`), `@color/status_bar_clock_color` (`#ffffffff`, `0x7f060fb9`), `fontFamily="sans-serif-semibold"`. Supports `CoordAnimIcon.getTransXForCoord()` for capsule shift, `StatClockViewBinding`, and `ClockSecondsViewBinder`. |
| **System Icons** | `res/layout/system_icons.xml` (`0x7f0d060b`, `@id/system_icons` `0x7f0a0ea1`) | `com.android.systemui.statusbar.phone.StatusIconContainer` (`@id/statusIcons`) + `<include layout="@layout/stat_system_battery" />`. |
| **Battery** | `com.oplus.systemui.statusbar.pipeline.battery.ui.view.StatBatteryMeterView` (`extends BaseBatteryMeterView`) | Replaces AOSP `BatteryMeterView` (`@id/battery`, `0x7f0a01b9`)! Bound to `LocationBasedBatteryViewModel` via `BatteryViewBinder.bind(...)`; implements `DarkIconDispatcher.DarkReceiver`, `HiddenIconDispatcher.HiddenReceiver`, `CoordAnimIcon`. |
| **Notification Icons** | `com.android.systemui.statusbar.phone.NotificationIconContainer` inside `@id/notification_icon_area` (`0x7f0a0963`) | Layout/positioning in `calculateIconXTranslations()`, `updateState()`, `onLayout(...)`. |

### 1.3 Fluid Cloud / Capsule / Live Alert

- **Containers**: `CapsulePluginContainer` (`@id/seeding_card_container`, `0x7f0a0d01`) in `status_bar.xml`, `KeyguardStatusBarCapsuleContainer` (`@id/keyguard_seeding_card_container`) in `keyguard_status_bar.xml`, plus `ViewStub` `@id/status_bar_capsule_fake_container_stub` (`@layout/status_bar_capsule_fake_container`) in `super_notification_shade.xml`.
- **Controllers & ViewModels**:
  - `com.oplus.systemui.statusbar.seeding.CapsulePluginContainerController` (registers with `SeedlingPluginManager`, computes `notifyRect(StatusBarLocation)` centered around `screenWidth` with `statusBarHeight`, dispatches `hiddenIconDispatcher.setHiddenStatusBarIcon(...)` and `setHiddenIconAreas`).
  - `com.oplus.systemui.statusbar.seeding.OplusLiveAlertViewModel` (`OplusChipType`: `ScreenRecord`, `ShareToApp`, `CastToOtherDevice`) feeds `statusBarChips` / `chipCardModel`.
  - `com.oplus.systemui.capsule.FlavorOneCapsuleController` (for FlavorOne devices) and `StatusBarCoordAnimationController` (slides `StatClock` and `StatBatteryMeterView` via `CoordAnimIcon.transXForCoord`).

### 1.4 Status Bar Dimens

- `status_bar_height` (`0x7f071eea`): `@android:dimen/status_bar_height`
- `oplus_status_bar_padding_start`: `0.0dp`
- `oplus_status_bar_padding_end` (`0x7f071791`): `27.0dp`
- `status_bar_padding_start` / `status_bar_padding_end`: `4.0dp`; `status_bar_padding_top`: `0.0dp`
- `stat_clock_size` (`0x7f071eab`): `13.0dp`
- `quick_qs_status_bar_height`: `26.0dp`; `quick_qs_status_bar_padding_top`: `10.0dp`
- `qs_panel_status_bar_height`: `20.0dp`; `split_shade_status_bar_height`: `0.0dp`

---

## 2. Quick Settings & Control Center

### 2.1 Classic QS vs Split Control Center Architecture

ColorOS 17 supports **two QS architectures**, switched dynamically by `OplusSeparateNotificationAndQSState.getEnableSeparateNotificationAndQS()` (`StateFlow<Boolean>` backed by `OplusPanelModeRepository`):

1. **Classic Unified QS**:
   - Inflated inside `@id/qs_frame` (`0x7f0a0ba4`) of `status_bar_expanded.xml`.
   - Fragment/Controller: `com.oplus.systemui.qs.OplusQSImpl` (`extends QSImpl`).
   - Layout: `res/layout/qs_panel.xml` (`0x7f0d046f`) -> `com.oplus.systemui.qs.OplusQSContainerImpl` (`@id/quick_settings_container`, `0x7f0a0bd8`), containing:
     - `@id/quick_settings_background`
     - `qs_panel_fake_container`, `quick_status_bar_expanded_header`, `status_bar_qs_footer_impl` (`0x7f0d052b`)
     - `oplus_qs_tile_media_container` (`OplusQSTileMediaContainer` / `OplusQSTileMediaContainerController`)
     - `OplusQSPanelContainer` (`@id/expanded_qs_scroll_view`) wrapping `QuickQSPanel` (`@id/quick_qs_panel`, `0x7f0a0bd5`) and `QSPanel` (`@id/quick_settings_panel`, `0x7f0a0bd9`)
     - `status_bar_qs_bottom_impl` (`0x7f0d0520`), `@id/mydevice_panel_stub`, `@id/qs_customize`.
   - Component bindings: `com.oplus.systemui.qs.dagger.QSComponentModuleExImpl` + `OplusQSFragmentComponent`.

2. **Split Control Center (Separate Notification & QS)**:
   - Pager host: `OplusPanelViewPager` (`@id/panel_view_pager`, `0x7f0a0a82`) in `super_notification_shade.xml`, driven by `OplusPanelViewPagerController` (`PageType`, `OplusAxisSwipeDetector`, `OplusSlidSwitchAnimation`, `HorizontalProgressiveAnimController`).
   - QS Engine: `com.oplus.systemui.separate.OplusSeparateQSManager` loads `OplusSeparateQSPlugin` (`OplusPanelPluginScanner`), wraps `QSHost` in `SeparateQSHost`, and inflates `res/layout/oplus_separate_qs_root_layout.xml` (`0x7f0d03e1`) -> `OplusQSRootView`:
     - `@id/qs_quick_entrance_container` (`oplus_qs_quick_entrance_container_layout`)
     - `@id/qs_status_bar_container_layout` + `oplus_qs_separa_fake_container`
     - `ParallelCOUIRecyclerView` (`@id/personal_tiles_container`, `@id/other_tiles_land_left_container`, `@id/other_tiles_container`)
     - `oplus_qs_bottom_area_layout` (`0x7f0d03a3`, `OplusQSPageIndicator`)
     - Edit controls (`@id/add_tile_view`, `@id/save_view_container`, `@id/qs_settings_btn`, `@id/oplus_qs_add_tile_panel`).
   - Notification-side mini header: `res/layout/oplus_qs_simple_header.xml` (`0x7f0d03d3`) -> `com.oplus.systemui.separate.OplusQSSimpleHeader` (`@id/simple_qs_footer`).

### 2.2 Tile Factory, Views, Colors & Blur

- **Tile Factory**: `com.oplus.systemui.qs.tileimpl.OplusQSFactoryImpl` (`implements QSFactory`, `createTile(String spec)`).
- **Tile Views**:
  - `OplusQSTileBaseView` (`com.oplus.systemui.qs.base.tile`) -> `OplusQSTileBaseViewImpl`:
    - `SpotLightIconFrame` (`@id/icon_frame`, `SharedSpotLightEffect.draw(this, canvas)`), `ImageView` (`@id/qs_tile_bg`, `0x7f0a0bcc`, backed by `TileDrawableWrapper`), `PressFeedbackHelper`, and `OplusQSIconViewImpl` (`QSIconViewProxy`).
    - State flags: `TileViewFlag.Active` (`state == 2`), `TileViewFlag.Inactive`, `TileViewFlag.Unavailable` (`state == 0`), `TileViewFlag.Inoperable` (`state == 101`).
  - `OplusQSTileViewImpl` (`1x1` tile, `oplus_qs_tile_1x1.xml` `0x7f0d03d5`): adds `oplus_qs_tile_label` (`@id/tile_label`, `@id/app_label`, `@id/expand_indicator`, `@id/restricted_padlock`).
  - `OplusQSHighlightTileViewImpl` (`2x1` highlight tile, `oplus_qs_tile_2x1.xml` `0x7f0d03d7`): horizontal icon (`@id/left_view`) + `oplus_separate_highlight_qs_tile_label`, height driven by `qs_footer_hl_tile_collapse_height` (`66.0dp`, `0x7f071a5e`; `48.0dp` smallspace).
  - Additional layouts: `oplus_qs_tile_2x2.xml`, `oplus_qs_tile_three_stage.xml`.
- **Resource & Color Pool**:
  - `StdQSResPool` (`StateFlow` pools: `tileViewDrawable`, `highlightTileViewDrawable`, `bottomEditTileViewDrawable`, `mediaPanelDrawable`, `quickEntranceDrawable`, `tileOutline`, `highLightTileOutline`, `tileIconColorState`, `supportSpotLight`, `supportStrokeCorner`).
  - `QsColorUtil` (`mQsColorState` + static fallback constants):
    - `QS_TILE_BG_INACTIVE_COLOR` = `#CCFFFFFF`; `QS_TILE_BG_INACTIVE_DARK_COLOR` = `#33FFFFFF`; `LIGHT_OS_QS_TILE_BG_INACTIVE_DARK_COLOR` = `#66000000`; `QS_TILE_BG_UNAVAILABLE_DARK_COLOR` = `#13FFFFFF`
    - `QS_ICON_INACTIVE_DARK_COLOR` = `#E6FFFFFF`; `QS_ICON_ACTIVE_DARK_LOW_COLOR` = `#B3000000`; `QS_TILE_LABEL_UNAVAILABLE_COLOR` = `#4DFFFFFF`
    - `BRIGHTNESS_SLIDER_BG_COLOR` = `#66FFFFFF`; `LIGHT_OS_BRIGHTNESS_SLIDER_DARK_BG_COLOR` = `#66000000`; `BRIGHTNESS_ICON_COLOR` = `#F2A900`
    - Label XML colors: `@color/status_bar_qs_tile_label_color` (`0x7f061010`: `#000000` day / `#e6ffffff` night), `@color/status_bar_qs_footer_text_color` (`0x7f060fe1`: `#000000` day / `#e6ffffff` night).
  - `OplusQsColorManager` (`com.oplus.systemui.blur.OplusQsColorManager`) manages blur steps & wallpaper-sampled QS colors.
- **Tile Dimens**: `qs_tile_corner_radius_default` (`20.0dp`, `0x7f071b88`), `qs_tile_height` (`88.0dp`, `0x7f071b8d`), `qs_quick_qs_tile_size` (`50.0dp`, `0x7f071b63`), `qs_tile_icon_size` (`24.0dp`), `qs_tile_icon_real_size` (`20.0dp`; `30.0dp` in separate QS), `qs_tile_text_size` (`14.0sp`).

### 2.3 Sliders, Media Panel, Header/Footer & Customizer

- **Brightness & Volume Sliders**:
  - `OplusQSTileMediaContainerController` hosts `OplusBrightnessSliderController.Factory` (`@id/brightness_slider`, `0x7f0a022f`) and `OplusQsVolumeSliderControllerFactory` (`@id/qs_volume_slider_layout`, `0x7f0a0bd2`).
  - Layouts: `oplus_qs_brightness_layout.xml` (`0x7f0d03a6`), `oplus_qs_volume_layout.xml` (`0x7f0d03dd`), `oplus_qs_brightness_slider_layout.xml`, `oplus_qs_brightness_volume_layout.xml` — using `OplusQsToggleSliderLayout` (`supportDeformation="true"`) and `OplusQsBrightnessSliderController` / `FlavorOneQsBrightnessSliderController` / `OplusQsVolumeController`.
- **Media Panel**: `OplusQsNormalMediaPanelView` (`oplus_qs_media_panel.xml` `0x7f0d03bb`, `@id/oplus_qs_media_panel` `0x7f0a0a31`), `SepQsLargeMediaPanelView` (`oplus_qs_large_media_panel.xml`), controlled by `OplusQsMediaPanelViewController`.
- **Header, Footer, Bottom & Customizer**:
  - `OplusQuickStatusBarHeader` / `OplusQuickStatusBarHeaderController`
  - `OplusQSFooterImpl` (`status_bar_qs_footer_impl.xml` `0x7f0d052b`: `@id/qs_footer_clock`, `@id/oplus_date`, `@id/settings_button`, `@id/more_button`, `@id/multi_user_switch`)
  - `OplusQSBottomImpl` (`status_bar_qs_bottom_impl.xml` `0x7f0d0520`: `@id/bottom_page_indicator`, `@id/qs_brightness`, `@id/qs_footer_security`)
  - `OplusQSCustomizer` / `OplusQSCustomizerController` (classic) and `OplusSepQueryTileHelper` / `@id/oplus_qs_add_tile_panel` (separate).

---

## 3. Volume Dialog

- **Component & Entry**: `VolumeDialogComponent` delegates via `OplusVolumeUIExImpl` -> `OplusVolumeControllerExImpl` and constructs `com.oplus.systemui.volume.OplusVolumeDialogImpl` (stock `VolumeDialogImpl` is **not** used).
- **View & Layouts**:
  - `res/layout/oplus_volume_dialog.xml` (`0x7f0d0401`, plus `-right`, `-tablet`, `-tablet_right` variants) -> root `ConstraintLayout` (`@id/volume_dialog`, `0x7f0a1071`) inside `OplusVolumeDialogView`.
  - Contains `RecyclerView` (`@id/volume_recyclerview`, `0x7f0a1095`) driven by `VolumeListAdapter` + `OplusVolumeRow`.
  - Sub-display / row layout: `res/layout/dragonfly_volume_row.xml` (`0x7f0d0187`).
  - Side accessory pills (`OplusVolumeSideAccessoryButton`): `@id/more_row_stream_ll` (expand), `@id/app_adjust_volume_fl` (per-app volume via `OplusSingleAppVolumeButtonViewController`), `@id/odi_captions` (`OplusCaptionsToggleImageButton`), plus `OplusVolumeSettingsButton` (`@id/ic_multi_volume_setting`).
- **Sliders & Blur**:
  - `com.oplus.systemui.volume.OplusVolumeSeekBar` (`extends COUIVerticalSeekBar`, implements `OplusVolumeSeekBarMaterialContext`) draws deformed vertical pill bars, super-volume arc/paint, and `AutoBlurDrawable` (`mProgressBlurDrawable`).
  - `com.oplus.systemui.volume.utils.material.VolumeBlurManager` configures `BlurTypePlatformStatic` (`VolumeBlurConfigWriter`, `OplusVolumeBarMaterialHost`, `OplusVolumeSettingsButtonDrawableHelper`).
- **Colors & Dimens**:
  - `@color/oplus_volume_plane_text_color` (`0x7f060daa`: `#ffffff`)
  - `volume_vertical_seek_bar_height` (`0x7f072297`), `volume_vertical_button_height` (`0x7f07227d`), `oplus_volume_dialog_button_margin_top`: `-44.0dp`.

---

## 4. Navigation Bar, Gesture Pill & Power Menu

### 4.1 Navigation Bar & Gesture Pill

- **Views & Controllers**:
  - `res/layout/navigation_bar.xml` (`0x7f0d0310`) -> `com.oplusos.systemui.navigationbar.OplusNavigationBarView` (`@id/navigation_bar_view`, `0x7f0a0926`, extends `NavigationBarView`) -> `OplusNavigationBarInflaterView` (`@id/navigation_inflater`) + `navbar_gesture_up_guide_bar`.
  - `res/layout/navigation_layout.xml` (`0x7f0d0312`) defines `NearestTouchFrame` (`@id/nav_buttons`, `@id/ends_group`, `@id/center_group`).
  - Controllers: `NavBarController`, `NavigationBarDependencyExImpl`, `NavigationBarExImpl`, `NavigationBarGestureExImpl`, `NavigationModeControllerExImpl`.
- **Gesture Pill (`OplusNavigationHandle`)**:
  - Class: `com.oplus.systemui.navigationbar.gesture.sidegesture.OplusNavigationHandle` (replaces/extends pill rendering over stock `NavigationHandle`).
  - `OplusHandleAnimatorController` drives `OplusHandleAnimType` (`EndLongPressAnim`, faded, follow-hand, bright/press animators); `NavigationGestureDetector` hooks `GestureHomeHandleEventController` (`onDown`, `onPreLongPress`, `onLongClick`).
  - **Dimens**:
    - `navigation_handle_radius` (`0x7f0714e2`): `2.0dp`
    - `navigation_handle_height` (`0x7f0714e0`): `4.0dp`
    - `navigation_handle_bottom` (`0x7f0714de`): `7.0dp`
    - `navigation_handle_burn_in_move_distance`: `1.0dp`; `navigation_handle_move_distance`: `4.0dp`
    - Width resolved dynamically by `getGestureWidthRes("navigation_gesture_view_width")` / `"navigation_gesture_view_landscape_width"`.
  - **Colors**:
    - Light/dark/bright/faded resolved from `?attr/homeHandleColor`, `?attr/brightHomeHandleColor`, `?attr/fadedHomeHandleColor` under `?attr/lightIconTheme` & `?attr/darkIconTheme`.
    - Split-screen pill color: `@color/navigation_bar_home_handle_split_screen_color` (`0x7f060c70`: `#e6808080`).

### 4.2 Power Menu (Global Actions / Shutdown UI)

- `GlobalActionsComponent` routes `handleShowGlobalActionsMenu()` / `handleShowOrHideGlobalActionsMenu()` / `handleShowShutdownUi()` to `com.oplus.systemui.shutdown.OplusGlobalActionsDialog` (and `OplusGlobalActionsDialogSubDisplay` on cover screens), replacing AOSP `GlobalActionsDialogLite` UI.
- Layout: `res/layout/oplus_shutdown_window_view.xml` (`0x7f0d03e8`).
- Interactive Canvas View: `com.oplus.systemui.shutdown.OplusShutdownView` (`extends View`) controlled by `ShutdownViewControl` — draws the custom vertical slide-to-reboot/shutdown handle (`mHandlerRectF`, `mBarRectF`), emergency call pill (`mEmergencyBarRectF`), and manual-lock pill (`mManuallyLockBarRectF`).
- Blur & Auth: `ShutdownBlurManager` (screenshot + blur backdrop) and `ShutdownBiometricPrompt`.

---

## 5. Actionable Hook Entry Points & Gotchas

| Target | Class / Resource | Hook Method / Field | Effect / Notes |
|---|---|---|---|
| **Status Bar Root** | `PhoneStatusBarViewExImpl` | `onAttachedToWindow()`, `updateContentsPadding()`, `handleClick(MotionEvent)` | Bound via `OplusHomeStatusBarExInitializerImpl.init()` |
| **Status Bar Clock** | `StatClock` | `onDraw(Canvas)`, `onDarkChanged(...)`, `onMeasure(int, int)` | Uses `stat_clock_size` (`0x7f071eab`) and `status_bar_clock_color` (`0x7f060fb9`) |
| **Status Bar Battery** | `StatBatteryMeterView` | `bindViewModel(...)`, `onDarkChanged(...)`, `disable(boolean)` | **Gotcha**: Hooking AOSP `BatteryMeterView` will miss the ColorOS status bar battery; hook `StatBatteryMeterView` / `BatteryViewBinder` |
| **Fluid Cloud / Capsule** | `CapsulePluginContainerController`, `OplusLiveAlertViewModel` | `notifyRect(StatusBarLocation)`, `hiddenStatusBarIconView(Bundle)` | Controls capsule width/exclusion rect and hides overlapping status bar icons |
| **Classic vs Split QS Mode** | `OplusSeparateNotificationAndQSState`, `OplusPanelViewPagerController` | `getEnableSeparateNotificationAndQS()`, `OplusPanelViewPagerController.onTouchEvent(...)` | **Gotcha**: In Split Control Center mode, `OplusQSImpl` / `qs_panel.xml` is **not** the active tile host — `OplusSeparateQSManager` + `OplusSeparateQSPlugin` (`oplus_separate_qs_root_layout.xml`) renders the tiles |
| **QS Tile Appearance & Colors** | `OplusQSTileBaseView`, `OplusQSTileViewImpl`, `OplusQSHighlightTileViewImpl`, `StdQSResPool`, `QsColorUtil` | `onDrawableUpdate(List, boolean)`, `onOutlineUpdate(List)`, `handleStateChanged(QSTile.State)`, `handleQsColorStateChanged$1(QSTile.State)` | `StdQSResPool` holds reactive `StateFlow` builders for backgrounds/outlines; `QsColorUtil` holds static ARGB colors |
| **QS Sliders & Media** | `OplusBrightnessSliderController.Factory`, `OplusQSTileMediaContainerController`, `OplusQsNormalMediaPanelView` | `Factory.create(Context, ViewGroup)`, `OplusQsVolumeSliderControllerFactory.create(...)` | Chooses between `OplusBrightnessSliderController`, `OplusQsBrightnessSliderController`, or `FlavorOneQsBrightnessSliderController` |
| **Volume Dialog** | `OplusVolumeDialogImpl`, `OplusVolumeDialogView`, `OplusVolumeSeekBar`, `VolumeBlurManager` | `OplusVolumeDialogImpl.showH(int, boolean)`, `VolumeBlurManager.applyVolumeBarPanelBottomAmount(...)` | **Gotcha**: AOSP `VolumeDialogImpl` is unused; hook `OplusVolumeDialogImpl` / `OplusVolumeDialogView` |
| **Gesture Pill** | `OplusNavigationHandle` | `onDraw(Canvas)`, `setDarkIntensity(float)`, `getGestureWidthRes(String)` | **Gotcha**: AOSP `NavigationHandle` is bypassed on Oplus gesture nav; hook `OplusNavigationHandle` (`com.oplus.systemui.navigationbar.gesture.sidegesture`) |
| **Power Menu** | `OplusGlobalActionsDialog`, `OplusShutdownView`, `ShutdownViewControl` | `OplusShutdownView.onDraw(Canvas)` | **Gotcha**: AOSP `GlobalActionsDialogLite` is replaced by `OplusGlobalActionsDialog` + custom-drawn `OplusShutdownView` |
