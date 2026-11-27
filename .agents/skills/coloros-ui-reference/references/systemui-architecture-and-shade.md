# ColorOS 17 SystemUI Architecture, Shade, Lockscreen & Blur Reference

Verified against decompiled `com.android.systemui` (`versionName=17.99.02`, `versionCode=179902`, `compileSdk=37`, `sharedUserId=android.uid.systemui`).

---

## 1. Architecture & Oplus Override Pattern

### 1.1 Application, Processes & Bootstrap

| Component | Exact Value / Class | Source |
|---|---|---|
| **Package** | `com.android.systemui` | `AndroidManifest.xml` |
| **Application** | `com.android.systemui.application.impl.SystemUIApplicationImpl` | `AndroidManifest.xml` (`android:name`), `SystemUIApplicationImpl.java` |
| **AppComponentFactory** | `com.oplus.systemui.OplusSystemUIAppComponentFactory` (`extends SystemUIAppComponentFactoryBase`) | `AndroidManifest.xml` (`android:appComponentFactory`) |
| **SystemUIInitializer** | `com.oplus.systemui.OplusSystemUIInitializerImpl` (`extends SystemUIInitializer`) | `OplusSystemUIAppComponentFactory.createSystemUIInitializer(Context)` |
| **Processes** | `com.android.systemui` (main), `:ui`, `:tuner`, `:screenshot`, `:appclips.screenshot`, `:fgservices`, `:sweetsweetdesserts` | `AndroidManifest.xml` / `inventory.json` |
| **Root Theme** | `@style/Theme.SystemUI` (switches dynamically to `@style/Theme_SystemUI_LightWallpaper` in `OplusSystemUIApplicationUtils.tryResetApplicationTheme`) | `AndroidManifest.xml`, `OplusSystemUIApplicationUtils.java` |

**Boot sequence**:
1. `OplusSystemUIAppComponentFactory.createSystemUIInitializer(Context)` initializes `FeatureOption.INSTANCE.init(context)` and `ObserverDispatcher.getInstance().init(context)`, then returns `new OplusSystemUIInitializerImpl(context)`.
2. `OplusSystemUIInitializerImpl.getGlobalRootComponentBuilder()` returns `new DaggerOplusReferenceGlobalRootComponent.Builder()`, building `OplusReferenceGlobalRootComponent` and `OplusReferenceSysUIComponent`.
3. `SystemUIApplicationImpl.onCreate()` invokes `OplusSystemUIApplicationUtils.onCreateStep1/2/3/5`:
   - `onCreateStep1`: sets `BinderInternal.setMaxThreads(31)` if `FeatureOption.isBinderPoolExpand()`, sets `IOplusUIFirstManager` UX value `-32768`.
   - `onCreateStep2`: initializes `ThreadManager`, `LogUtil`, and calls `OplusSystemUiManagerEx.onCommonComponentInit()`.
   - `onCreateStep5`: calls `startSystemUserServicesIfNeeded()`, where `OplusSystemUIApplicationEx.getCustomSystemUIServices(map, resources)` filters `CoreStartable` services against `@array/config_customMadeSystemUIService` and `@array/config_additionalSystemUIServiceComponents` (plus `@string/config_threeKeySystemUIService` if `FeatureOption.isOplusAlertSlider()`).

### 1.2 Oplus Extension (`*Ex` / `*ExImpl` / `DependencyEx`) Pattern

ColorOS rarely replaces AOSP root classes outright; instead it injects Oplus behavior via **two parallel mechanisms**:

1. **`DependencyEx` Service Locator (`OplusDependencyImpl`)**:
   - `OplusReferenceSysUIComponent.createDependencyEx()` constructs `com.oplus.systemui.OplusDependencyImpl` (`extends com.android.systemui.DependencyEx`), setting `DependencyEx.sDependency`.
   - `OplusDependencyImpl.start()` registers `*Ex` -> `*ExImpl` providers in `mProviders` (`ArrayMap`), and delegates all notification/scrim bindings to `OplusNotificationDependencyEx.startOplus(mProviders)` -> `OplusNotificationDependexcyExAdder.start(arrayMap)`.
   - AOSP classes obtain their Oplus delegate via `DependencyEx.sDependency.getDependency(SomeEx.class)` (cached singleton in `mDependencies`) or `DependencyEx.sDependency.createNewInstance(SomeEx.class)` (per-view instance, e.g., `NotificationBackgroundViewExt`).

2. **Dagger `*ModuleExImpl` & Initializer Bindings**:
   - `com.oplus.systemui.statusbar.dagger.CentralSurfacesModuleExImpl` (`OplusCentralSurfacesExImpl`, `OplusLockscreenShadeTransitionControllerExImpl`, `PulseExpansionHandlerExtImpl`)
   - `com.oplus.systemui.qs.dagger.QSComponentModuleExImpl` (`OplusQSContainerImpl`, `OplusQSPanelContainer`, `OplusQSTileMediaContainer`, `OplusQSFooterImpl`, `OplusQSBottomImpl`, `OplusQSCustomizer`, `StatBatteryMeterViewController`)
   - `com.oplus.systemui.keyguard.dagger.KeyguardModuleExImpl`
   - `com.oplus.systemui.volume.dagger.VolumeModuleExImpl`
   - `com.oplus.systemui.navigationbar.NavigationBarControllerModuleExImpl`
   - `com.oplus.systemui.dagger.OplusHomeStatusBarExInitializerImpl` (binds `PhoneStatusBarViewExImpl` onto `PhoneStatusBarView`)

**Package split**:
- `com.oplus.systemui.*`: active ColorOS 17 UI implementations (`shade`, `notification`, `qs`, `separate`, `statusbar`, `scrim`, `blur`, `keyguard`, `volume`, `navigationbar`, `shutdown`, `seeding`, `capsule`, `biometrics`).
- `com.oplus.keyguard.*`: lock icon, security/bouncer, VFX, power block, plugin interfaces.
- `com.oplusos.systemui.common.*`: shared `blurability` (`ViewBlurProxy`, `BlurConfig`), `feature` (`FeatureOption`), `observer` (`ObserverDispatcher`), `receiver` (`ThemeReceiver`), `util` (`ScrimUtil`, `LogUtil`).

---

## 2. Notification Shade & Notification Cards

### 2.1 Shade View Hierarchy

```
super_notification_shade.xml (0x7f0d0605)
└── NotificationShadeWindowView (@id/legacy_window_root, 0x7f0a0781)  [Ex: OplusNotificationShadeWindowViewExImpl]
    ├── FrameLayout (@id/pictorial_dynamic_view)
    ├── OplusKgdImmersiveLockMaskView (@id/immersive_lock_mask_view)
    ├── View (@id/oplus_background_mask)
    ├── ScrimView (@id/scrim_behind, 0x7f0a0cc4)
    ├── ScrimView (@id/scrim_notifications, 0x7f0a0cc7)
    ├── LightRevealScrim (@id/light_reveal_scrim)
    ├── OplusPanelViewPager (@id/panel_view_pager, 0x7f0a0a82)        [Split/Classic shade pager]
    │   └── <include layout="@layout/status_bar_expanded" (0x7f0d0517)>
    │       └── NotificationPanelView (@id/notification_panel, 0x7f0a096c) [Controller Ex: NotificationPanelViewControllerExImp]
    │           ├── CustomOplusKeyguardStyleClock (@id/keyguard_style_clock)
    │           ├── OplusKeyguardGradientMaskView (@id/oplus_kgd_immersed_mask, @id/oplus_kgd_capsule_mask)
    │           ├── NotificationsQuickSettingsContainer (@id/notification_container_parent)
    │           │   ├── FrameLayout (@id/qs_frame, 0x7f0a0ba4)          [Hosts QS / OplusQSImpl]
    │           │   ├── NotificationStackScrollLayout (@id/notification_stack_scroller, 0x7f0a0971) [0x7f0d033c]
    │           │   ├── SharedNotificationContainer (@id/shared_notification_container)
    │           │   ├── OplusNotificationTiltShiftBlurContainer (@id/tilt_shift_blur_container)
    │           │   ├── <include layout="@layout/keyguard_status_bar" (0x7f0d0216)>
    │           │   ├── OplusClearAllButton (@id/clear_all, 0x7f0a02f1)
    │           │   └── OplusCloseAllButton (@id/close_all, 0x7f0a0311)
    │           ├── <include layout="@layout/oplus_capsule_and_immersive_card_container">
    │           └── <include layout="@layout/keyguard_bottom_area" (0x7f0d01fc)>
    ├── ViewStub (@id/status_bar_capsule_fake_container_stub)
    ├── KeyguardRootView (@id/keyguard_root_view)
    ├── ScrimView (@id/scrim_in_front, 0x7f0a0cc5)
    ├── FrameLayout (@id/keyguard_bouncer_container)
    ├── OplusLockIconView (@id/lock_icon_view, 0x7f0a07ca)
    └── AuthRippleView (@id/auth_ripple)
```

### 2.2 Shade Controllers & NSSL Extensions

- **Shade Window**: `NotificationShadeWindowControllerImpl` delegates to `OplusNotificationShadeWindowControllerExImpl` (UX flags, power-block view, AOD root view, depth/wallpaper zoom relay). `NotificationShadeWindowView` delegates to `OplusNotificationShadeWindowViewExImpl` (`disableMargins()`, `onCloseSystemDialogs()`, GC idle task).
- **Panel Controller**: `NotificationPanelViewController` delegates heavily to `com.oplus.systemui.shade.NotificationPanelViewControllerExImp` (split/separate mode padding, `OplusSeparateNotificationAndQSEx`, `NotificationPanelChildAppearAnimationManager`, `NotificationPanelSeparateAnimationManager`, `ClearAllController`, `OplusCloseAllController`, zoom/heads-up spring back).
- **NSSL**: `NotificationStackScrollLayout` (`@layout/notification_stack_scroll_layout`, `0x7f0d033c`) delegates to:
  - `com.oplus.systemui.statusbar.notification.stack.NotificationStackScrollLayoutExtImpl` (`COUIGridSpringChain` scroll physics, `OplusSpringOverScroller`, `NotificationPanelNsslScaleAnimationManager`, `OplusNotificationTiltShiftBlurController`).
  - `com.oplus.systemui.statusbar.notification.stack.OplusStackScrollAlgorithmExImpl` (`calculateNotificationStackDrawStart`, `getNotificationScrimPadding`, `getTiltShiftBlurEnabled`, `OplusCustomRow` / seedling container handling).
  - `com.oplus.systemui.statusbar.notification.stack.OplusNotificationSectionsManagerExImpl` (injects `OplusCustomRow` into bucket `16`, manages `SeedlingPluginManager`).

### 2.3 Notification Cards & Styling

Layout: `status_bar_notification_row.xml` (`0x7f0d051c`)
- Root: `ExpandableNotificationRow` (`@id/expandableNotificationRow`)
  - `NotificationBackgroundView` (`@id/backgroundNormal`, `0x7f0a0191`) -> `NotificationBackgroundViewExtImp`
  - `NotificationContentView` (`@id/expanded`, `0x7f0a0511`) -> `NotificationContentViewExtImp`
  - `NotificationContentView` (`@id/expandedPublic`, `0x7f0a0512`)
  - `ViewStub` (`@id/child_container_stub` -> `notification_children_container`)
  - `ViewStub` (`@id/notification_guts_stub` -> `notification_guts`)
  - `ImageView` (`@id/drag_view` for heads-up zoom gesture)

**Extension inheritance chain** (mirrors AOSP View hierarchy via `*Ex`):
`OplusExpandableViewExImpl` -> `OplusExpandableOutlineViewExImpl` -> `OplusActivatableNotificationViewExImpl` -> `OplusExpandableNotificationRowExImpl`.

**Card Rendering, Blur & Corner Radii**:
- `NotificationBackgroundView.onDraw(Canvas)` branches on `mExt.getOplusStyle()` (`true` in `NotificationBackgroundViewExtImp`):
  - Normal (non-colorized) cards draw through `ViewBlurProxy.getBlurDrawable(drawable)` (`PlatformBlurDrawable` / `BlurTypePlatformStatic`, `BlurTypeStatic`, or `BlurTypeBlendWallpaper`) managed by `com.oplus.systemui.notification.blur.ViewBlurManager`.
  - Material/blur mix colors and inner-shadow/gradient-stroke params are supplied by `NotificationBlurMixColorParams` (`OliveLink` groups e.g. `NotificationBlurMix`, `KeyguardNotificationBlurMix`) and `NotificationPlatFormBlurParamsManager`.
  - Colorized cards (`!noColorized()`) either tint `PlatformBlurDrawable` via `setOverlayColor(blurConfig, notification.color)` (domestic when `BlurTypePlatformStatic`) or fall back to AOSP `super.draw(canvas, drawable)` + `setDrawableMaterialColor()`.
  - Fallback / base normal color: `@color/notification_material_background_color_compass` (`0x7f060ca8`: `#fffafafa` day / `#ff404040` night).
  - Touch feedback / spotlight: `NotificationBackgroundViewExtImp.drawClickEffectIfNeed(...)` draws `@drawable/notification_click_effect_bg` + `NotificationSpotLightDelegate`.
- **Spacing, Radii & Grouping Dimens** (`res/values/dimens.xml`):
  - `notification_corner_radius` (`0x7f071542`): `16.0dp`; `notification_corner_radius_small` (`0x7f071543`): `4.0dp`.
  - `notification_divider_height` (`0x7f071549`): `8.0dp` (stored in `NotificationStackScrollLayout.mPaddingBetweenElements`).
  - `notification_side_paddings` (`0x7f0715e0`): `16.0dp`; `notification_panel_margin_horizontal`: `0.0dp`; `notification_panel_margin_bottom`: `32.0dp`.
  - `notification_section_divider_height`: `@dimen/notification_side_paddings_single` (`16.0dp`); `notification_section_divider_height_lockscreen`: `4.0dp`.
  - `notification_children_container_divider_height`: `8.0dp`; `notification_children_container_margin_top`: `44.0dp`; `notification_children_collapsed_bottom_padding`: `10.0dp` (`24.0dp` single).
  - Grouping extensions: `NotificationGroupSplitEx`, `NotificationGroupingUtilEx`, `NotificationChildrenContainerExt`, `ExpandGroupHeaderButtonBlurHelper`.

### 2.4 Heads-Up / Banner Notifications

**Critical architectural override**: When `NotificationExtFlag.OPLUS_HEADSUP` is enabled, `com.oplus.systemui.notification.headsup.OplusHeadsUpImpl` **detaches heads-up from NSSL** and renders it in an independent `WindowManager` overlay:
- `HeadsUpContainerWindow` creates a `WindowManager.LayoutParams` window titled `"NotificationHeadsUp"` (`gravity=49`, `layoutInDisplayCutoutMode=3`, `privateFlags |= 512`) hosting `HeadsUpLayout` (`ccView`).
- `OplusHeadsUpImpl.createHeadsUpTouchHelper(...)` returns `OplusEmptyHeadsUpTouchHelper` (neutralizing AOSP `HeadsUpTouchHelper`), while `OplusHeadsUpCoreStartable` + `HeadsUpCOUItouchMotionAnimator` + `HeadsUpLayoutController` manage banner touch, swipe-down-to-zoom (`HeadsUpToZoomUtils`), and `HeadsUpShadowEdgeController`.
- `OplusHeadsUpImpl.createNsslNotificationListContainer(...)` wraps NSSL's `NotificationListContainer` in `OplusNotificationListContainerWraper`.
- Dimens: `heads_up_appear_y_above_screen` (`32.0dp`), `heads_up_status_bar_padding` (`8.0dp`), `notification_max_heads_up_height` (`184.0dp`).

### 2.5 Clear-All & Lockscreen Close-All Buttons

- **Shade Clear-All**: `com.oplus.systemui.notification.clearall.OplusClearAllButton` (`@id/clear_all`, `0x7f0a02f1`, `88.0dp x 44.0dp`, `@dimen/notification_panel_clear_all_icon_width` `0x7f0715b7` / `height` `0x7f0715b6`), controlled by `ClearAllController` (uses `ViewBlurManager` + `MaskBlurDrawable` + `NotificationSpotLightParamsKind.CLEAR_ALL_BUTTON`, press scale `1.0f -> 0.92f`).
- **Lockscreen Notification Center Close-All**: `com.oplus.systemui.statusbar.notification.view.OplusCloseAllButton` (`@id/close_all`, `0x7f0a0311`, `96.0dp x 44.0dp`, `@dimen/close_all_icon_width` `0x7f070351` / `height` `0x7f07034e`, `@color/close_all_text_color` `0x7f060181`), controlled by `OplusCloseAllController`.

---

## 3. Lockscreen / Keyguard

| Sub-area | Primary Classes & Layouts | Key Details |
|---|---|---|
| **Root & Gradient/Mask** | `KeyguardRootView` (`@id/keyguard_root_view`), `OplusKgdImmersiveLockMaskView` (`@id/immersive_lock_mask_view`), `OplusKeyguardGradientMaskView` (`@id/oplus_kgd_immersed_mask`, `@id/oplus_kgd_capsule_mask`) | Host overlays in `super_notification_shade.xml` / `status_bar_expanded.xml` |
| **Keyguard Status Bar** | `keyguard_status_bar.xml` (`0x7f0d0216`), `KeyguardStatusBarView` (`@id/keyguard_header`, `0x7f0a06fb`), `KeyguardStatusBarViewController`, `KeyguardStatusBarViewEx` | Contains `OplusStatCarrierText` (`@id/keyguard_carrier_text`), `OplusKeyguardStatusBarClock` (`@id/keyguard_status_bar_clock`), `KeyguardStatusBarCapsuleContainer` (`@id/keyguard_seeding_card_container`), `system_icons` |
| **Lockscreen Clocks & Plugins** | `CustomOplusKeyguardStyleClock` (`@id/keyguard_style_clock`), `KeyguardStyleClockControllerImpl`, `KeyguardEngineContainer` (`@id/keyguard_plugin_container`), `KeyguardModuleExImpl` | Binds `ClockPlugin` / `KeyguardPlugin` (`com.oplus.keyguard.plugin.*`), `DualClockController`, `SingleClockController`, `OplusKeyguardStatusViewControllerExImpl` |
| **Lockscreen Notifications** | `LockScreenNotificationDispatcherImp`, `StackCardControl`, `ImmersiveCardControl`, `OplusImmersiveBgContainer` (`@id/oplus_capsule_immersive_bg_container`), `CapsuleCardControl` | Controls stacked/immersive lockscreen card layout (`keyguard_notification_min_bottom_padding = 124.0dp`, `0x7f070d7e`; `keyguard_notification_margin_bottom_with_udfps = 4.0dp`) |
| **Bottom Affordances** | `keyguard_bottom_area.xml` (`0x7f0d01fc`), `OplusKeyguardBottomAreaView` (`@id/keyguard_bottom_area`, `0x7f0a06e6`), `OplusKeyguardBottomAreaController`, `KeyguardAffordanceHelper` | Start/end `OplusLaunchableImageView` (`@id/start_button`, `@id/end_button`), `KeyguardIndicationArea` (`@id/keyguard_indication_area`), `@id/study_space_button` |
| **Lock Icon & UDFPS** | `OplusLockIconView` (`@id/lock_icon_view`, `0x7f0a07ca`), `OplusLockIconViewExImpl`, `OplusLockIconViewControllerExImpl`; UDFPS: `OnScreenFingerprintIcon`, `OnScreenFingerprintUiMech`, `OnScreenBrightnessUtils`, `OplusBiometricAuthController` | `OplusLockIconView` sits above `keyguard_bouncer_container` in `super_notification_shade.xml`; UDFPS icon manages burn-in alarm (`com.oplus.systemui.osfp.updateui`) & brightness alpha |

---

## 4. Global Blur, Scrim, Corner Radius & Theme Utilities

### 4.1 Blur Pipeline (`ViewBlurProxy`, `PlatformBlurManager`, `BlurUtils`)

ColorOS uses a unified blur abstraction in `com.oplusos.systemui.common.blurability.ViewBlurProxy` with six `BlurType` modes:
- `BlurType.BlurTypePlatformStatic`: `PlatformBlurDrawable` wrapping `com.oplus.posteffect.BlurDrawable` with `BlurMixConfig` (`MixColor` / `MixColorWithShader`), `InnerShadowParams`, and `GradientStrokeLineParams`.
- `BlurType.BlurTypeMotion`: `android.graphics.drawable.BackgroundBlurDrawable` (via `MotionBlurHelper` / `com.oplusos.systemui.common.blurability.motion.BlurUtils`).
- `BlurType.BlurTypeStatic`: `StaticBlurDrawable` backed by `StaticBlurManager` (e.g., `ScrimControllerExImp.notifiAndQsBlurManager` and `frontScrimBlurManager` at `0.05f` scale).
- `BlurType.BlurTypeBlendWallpaper`: `BlendWallpaperBlurDrawable` / `WallpaperBlurManager`.
- `BlurType.BlurTypeWindowBg` & `BlurType.BlurTypeNon`.

Window-level SurfaceFlinger blur & wallpaper zoom are driven by:
- `com.android.systemui.statusbar.BlurUtils` (`applyBlur(ViewRootImpl, int radius, boolean opaque, float scale)`, gated by `supportsBlursOnWindowsBase()` checking `CrossWindowBlurListeners.CROSS_WINDOW_BLUR_SUPPORTED`, `ActivityManager.isHighEndGfx()`, and `!persist.sysui.disableBlur`).
- `NotificationShadeDepthControllerExImp` (drives `wallpaperController.setNotificationShadeZoom` and `ILauncherProxy.iconPaperZoomOut`, plus `restrainNavigationBarInvertColor`).
- `PlatformBlurManager` (`useMotionBlur` `StateFlow`, `PlatformBlurMode`: `AUTO`, `STATIC(-1)`, `MOTION(4)`, `MOTION_60(2)`, `MOTION_120(1)`).
- `OplusNotificationTiltShiftBlurController` (`@id/tilt_shift_blur_container`) renders gradient tilt-shift blur above NSSL in separate mode when `MaterialBlurStateManager.getEnableMaterialBlur()` is true.

### 4.2 Scrim (`ScrimController` / `ScrimViewExImp`)

- `ScrimController` delegates to `com.oplus.systemui.statusbar.phone.ScrimControllerExImp` and `ScrimStateExImp` (`ScrimGlobalThemeTransitionHelper`, `ScrimBlurStateUtilsExImpl`).
- `ScrimView` (`@id/scrim_behind` `0x7f0a0cc4`, `@id/scrim_notifications` `0x7f0a0cc7`, `@id/scrim_in_front` `0x7f0a0cc5`) delegates to `com.oplus.systemui.scrim.ScrimViewExImp`:
  - `setDrawable(Drawable)` binds `AutoBlurDrawable.getViewBlurProxy()` when present.
  - `setBlurAmount(float, String)` & `setBlurAndScaleAmount(float, String)` update `ViewBlurProxy.setBlurAmount` / `setBlurEnabled` and `NotifiAndQsPlatformBlurExKt.applyPanelMirrorScale`.
  - `setColor(int maskColor, boolean animated)` mutates `viewBlurProxy.getBlurConfig().setBlurColor(i)` (360ms `DecelerateInterpolator` when animated).
  - `setViewAlpha(float)` (no-op if `OlockStateUtil.getSafeModeEnable()`).

### 4.3 Smooth Corners

- `com.oplus.systemui.notification.base.radius.SmoothRoundEx`:
  - `createCornerParams(radius, smooth)` -> `CornerType.CONIC` with weight `1.1f` (if smooth) else `CornerType.FULL` (`1.0f`).
  - `createCapsuleCornerParams(radius)` -> `CornerType.G2` with weight `2.0f`.
- `OplusExpandableOutlineViewExImpl.getRoundedRectPath(...)` calls `SmoothRoundExKt.addSmoothRoundRect$default(...)` for smooth outline clipping, and `OplusActivatableNotificationViewExImpl.syncClipCanvasToBgView(...)` propagates clip rect and radii into `NotificationBackgroundViewExtImp.updateRadius(topRadius, bottomRadius)`.
- `OplusSmoothRoundedManager` (`com.oplus.view.OplusSmoothRoundedManager`) is used inside `ViewBlurProxy`.

### 4.4 Theme & Configuration Dispatch

- `com.android.systemui.statusbar.phone.ConfigurationControllerImpl` (`OplusConfigurationControllerEx`):
  - `onConfigurationChanged(Configuration)` dispatches `onConfigChanged`, `onDensityOrFontScaleChanged`, `onUiModeChanged` (when `(config.uiMode & 48) != uiMode`), `onFontChanged` (`OplusBaseConfigurationAddon.getFlipFont`), `onThemeChanged` & `onOverlayChanged` (when `updateFrom` hits `0x80000000` or `0x08000000`), and `onFontWeightChanged` (`OplusBaseConfigurationAddon.getFontVariation` / `getFontVariationStatus`).
  - `notifyThemeChanged()` explicitly triggers `ConfigurationListener.onThemeChanged()`.
- `ThemeReceiver` (`com.oplusos.systemui.common.receiver.ThemeReceiver`) listens for `OplusKeyguardUpdateMonitorExImpl.ACTION_SKIN_CHANGED`, updates `ThemeBundleUtils` and reads `theme_applied_flag`.
- `OplusSystemUIApplicationUtils.tryResetApplicationTheme(Configuration, Application)` resets the app theme between `R.style.Theme_SystemUI` and `R.style.Theme_SystemUI_LightWallpaper` via `COUIThemeOverlay.getCOUITheme(configuration)`.

---

## 5. Actionable Hook Entry Points & Gotchas

| Target | Class / Resource | Hook Method / Field | Effect / Notes |
|---|---|---|---|
| **DependencyEx Lookup** | `com.oplus.systemui.OplusDependencyImpl` | `createDependency(Object)`, `getDependency(Class)` | Intercept or inspect any `*ExImpl` singleton/factory resolved via `DependencyEx.sDependency` |
| **Shade Window / Margins** | `com.oplus.systemui.shade.OplusNotificationShadeWindowViewExImpl` | `disableMargins()`, `onWindowVisibilityChanged(int, NotificationShadeWindowView)` | Controls horizontal margin bypass in separate/split/fold modes |
| **Notification Card Background & Blur** | `com.oplus.systemui.statusbar.notification.row.NotificationBackgroundViewExtImp` | `draw(Canvas, Drawable)`, `notifyBlurParamChanged(NotificationBlurMode)`, `updateRadius(float, float)` | **Gotcha**: AOSP `NotificationBackgroundView.draw()` is bypassed whenever `mExt.getOplusStyle()` is `true`! Hook `ExtImp.draw()` or `ViewBlurManager` instead |
| **Notification Card Clipping / Corners** | `com.oplus.systemui.statusbar.notification.row.OplusExpandableOutlineViewExImpl` / `OplusActivatableNotificationViewExImpl` | `getRoundedRectPath(...)`, `noChangeClipPath(...)`, `syncClipCanvasToBgView(...)`, `getNormalColor(Context)` | Controls smooth corner paths (`SmoothRoundExKt`) and `@color/notification_material_background_color_compass` (`0x7f060ca8`) |
| **NSSL Stack & Spacing** | `NotificationStackScrollLayout` & `OplusStackScrollAlgorithmExImpl` | `mPaddingBetweenElements` (`@dimen/notification_divider_height` `0x7f071549`), `calculateNotificationStackDrawStart(...)`, `getNotificationScrimPadding(...)` | Top padding switches between `notification_side_padding_top` and `OplusSimpleQSManager.getTopMargin()` in separate mode |
| **Heads-Up Banners** | `com.oplus.systemui.notification.headsup.OplusHeadsUpImpl` / `HeadsUpContainerWindow` | `createHeadsUpTouchHelper(...)`, `getWindowRootView()` | **Gotcha**: AOSP in-NSSL `HeadsUpTouchHelper` is replaced by `OplusEmptyHeadsUpTouchHelper`; banner views live in a separate `"NotificationHeadsUp"` `WindowManager` window (`HeadsUpLayout`) |
| **Clear-All / Close-All** | `ClearAllController`, `OplusClearAllButton`, `OplusCloseAllButton` | `@id/clear_all` (`0x7f0a02f1`), `@id/close_all` (`0x7f0a0311`), `OplusClearAllButton.onDraw(Canvas)` | Two distinct buttons: shade (`clear_all`, icon-only) vs lockscreen notification center (`close_all`, pill text) |
| **Scrim & Blur** | `com.oplus.systemui.scrim.ScrimViewExImp`, `ScrimControllerExImp`, `BlurUtils` | `ScrimViewExImp.setBlurAmount(float, String)`, `setColor(int, boolean)`, `BlurUtils.applyBlur(ViewRootImpl, int, boolean, float)` | **Gotcha**: `ScrimView` delegates alpha/color/blur to `ScrimViewExImp` when `isOplusLogic == true` (`AutoBlurDrawable`) |
| **Lockscreen Clock / Bottom / UDFPS** | `KeyguardStyleClockControllerImpl`, `OplusKeyguardBottomAreaView`, `OplusLockIconViewControllerExImpl`, `OnScreenFingerprintIcon` | `@id/keyguard_style_clock`, `@id/keyguard_bottom_area` (`0x7f0a06e6`), `@id/lock_icon_view` (`0x7f0a07ca`) | Clock UI is often plugin-driven (`ClockPlugin` / `KeyguardPlugin`), not stock `KeyguardStatusView` |
| **Theme / Dark Mode** | `ConfigurationControllerImpl` | `onConfigurationChanged(Configuration)`, `notifyThemeChanged()` | Fires `onUiModeChanged()`, `onThemeChanged()`, `onOverlayChanged()`, `onFontWeightChanged()` |
