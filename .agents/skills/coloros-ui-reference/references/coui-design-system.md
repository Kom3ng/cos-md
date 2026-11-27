# ColorOS 17 COUI Design System (`com.coui.appcompat.*`)

Hook-ready architecture, component, and theming reference for ColorOS 17's COUI library across all 8 decompiled app APKs. All classes, methods, layouts, styles, and resource names below are directly verified in `decompiled/jadx/` and `decompiled/apktool/`.

---

## 1. Static Bundling & Cross-APK Version Consistency

`com.coui.appcompat.*` is **statically compiled and bundled into every app APK** (both Java/Kotlin classes in DEX and `com.support.*` / `coui_*` resources under the `0x7f` app package prefix — **not** loaded from `oplus.apk` `0x0c`). Consequently, every COUI resource has a **different `0x7f` hex ID per APK** (e.g., `couiColorPrimary`: `0x7f0402c5` in `com.android.settings`, `0x7f0402e1` in `com.android.systemui`, `0x7f0402da` in `com.android.launcher`, `0x7f040237` in `com.oplus.notificationmanager`, `0x7f040215` in `com.oplus.securitypermission`, `0x7f040245` in `com.oplus.wirelesssettings`).

### Cross-APK Consistency (All 8 App APKs)

All 8 app APKs target ColorOS 17 (`targetSdkVersion="37"`) and share the same COUI generation (OS16.1 / OS17 smooth corners, `couiColorContainerTheme` dynamic material tokens, `coui_round_corner_xl_radius_large_16_1`), while 4 APKs undergo R8/ProGuard shrinking and obfuscation:

| APK Stem | COUI Java Files / Subpkgs | Obfuscation Status | Verified OS17 / Key Markers |
| --- | --- | --- | --- |
| `com.android.settings` | 726 files / 89 subpkgs | Unobfuscated | `COUIVersionUtil` (`OPLUS_OUTLINE_MAJOR_VERSION_37 = 37`), `RoundCornerUtil.getRoundCornerForOS17`, `COUIBackgroundBlurBuilder` (`BLUR_TYPE_MAJOR_VERSION = 38`, `BLUR_TYPE_SUB_VERSION = 41`), `dimen/coui_round_corner_xl_radius_large_16_1` |
| `com.android.systemui` | 709 files / 69 subpkgs | Unobfuscated | `COUIVersionUtil`, `RoundCornerUtil`, `COUIContextUtil`, `COUIThemeOverlay`, `dimen/coui_round_corner_xl_radius_large_16_1` |
| `com.oplus.wirelesssettings` | 704 files / 87 subpkgs | Unobfuscated | `COUIVersionUtil`, `RoundCornerUtil`, `COUIContextUtil`, `COUIThemeOverlay`, `dimen/coui_round_corner_xl_radius_large_16_1` |
| `com.oplus.notificationmanager` | 640 files / 83 subpkgs | Unobfuscated | `COUIVersionUtil`, `RoundCornerUtil`, `COUIContextUtil`, `COUIThemeOverlay`, `dimen/coui_round_corner_xl_radius_large_16_1` |
| `com.android.launcher` | 513 files / 64 subpkgs | R8-obfuscated | `jg.a` (`COUIThemeOverlay`), `hf.a` / `op.p` (`RoundCornerUtil`), `COUISwitch`, `COUIAlertDialogBuilder`, `dimen/coui_round_corner_xl_radius_large_16_1` |
| `com.oplus.securitypermission` | 399 files / 56 subpkgs | R8-obfuscated | `com.coui.appcompat.theme.a` (`COUIThemeOverlay`), `a2.a` (`RoundCornerUtil`), `COUISwitch`, `dimen/coui_round_corner_xl_radius_large_16_1` |
| `com.oplus.battery` | 352 files / 46 subpkgs | R8-obfuscated | `com.coui.appcompat.theme.a` (`COUIThemeOverlay`), `c3.a` (`RoundCornerUtil`), `COUISwitch`, `dimen/coui_round_corner_xl_radius_large_16_1` |
| `com.oplus.eyeprotect` | 198 files / 39 subpkgs | R8-obfuscated | `n4.a` (`COUIThemeOverlay`), `v3.a` (`RoundCornerUtil`), `COUISwitch`, `dimen/coui_round_corner_xl_radius_large_16_1` |

---

## 2. CardList & Preference System

Verified in `com.coui.appcompat.cardlist.*` and `com.coui.appcompat.preference.*` (`com.android.settings`):

| Class | Base / Interfaces | Key Methods / Behavior | Layouts / Styles / Attrs |
| --- | --- | --- | --- |
| `COUICardListHelper` | Utility | `getPositionInGroup(Preference)` / `getPositionInGroup(int count, int idx)` returns `NONE(0)`, `HEAD(1)`, `MIDDLE(2)`, `TAIL(3)`, `FULL(4)`. `setItemCardBackground(View, int pos)` calls `ListSelectedItemLayout.setPositionInGroup(pos)`. `refreshCardBg(View, int color)`. | Checks `COUICardSupportInterface.isSupportCardUse()` on `PreferenceScreen`; excludes `PreferenceCategory`. |
| `COUICardListSelectedItemLayout` | `ListSelectedItemLayout` | Draws/clips rounded card background: `mCardBackgroundColor = COUIContextUtil.getAttrColor(ctx, R.attr.couiColorCardBackground)`. `setPositionInGroup(int)` sets `HEAD`/`TAIL` vertical padding and top/bottom corner rounding (`mRadius` from `couiCardRadius` or `couiRoundCornerXL`, remapped via `RoundCornerUtil.getRoundCornerForOS17`). Uses `OplusPathAdapter` (`addSmoothRoundRect(..., weight=2.5f)` when OS > 37) or `COUIShapePath.getRoundRectPath` + `ViewOutlineProvider` (`outline.setPath(mPath)`). | Attrs: `couiCardRadius`, `couiCardListHorizontalMargin`, `listIsTiny`. Dimens: `coui_preference_card_margin_horizontal`, `coui_list_card_head_or_tail_padding`. |
| `COUICustomListSelectedLinearLayout` | `COUICardListSelectedItemLayout` | Root container used in preference item XML (`@id/coui_preference`). Handles multiline title alignment and divider item layout (`couiPreferenceWithDividerItem`). | Used in `coui_preference_assignment_in_right.xml`. |
| `COUIPreference` | `androidx.preference.Preference`, `COUICardSupportInterface`, `ICOUIDividerDecorationInterface` | `onBindViewHolder(PreferenceViewHolder)` calls `COUICardListHelper.setItemCardBackground(...)`, `COUIPreferenceUtils.bindView(...)`, `setIconStyle(...)`, `setTitleViewColor(...)`, `setSummaryViewColor(...)`, and manages `assignRedDot`/`endRedDot`/`iconRedDot` (`COUIHintRedDot`). | Style: `Preference.COUI`. Layout: `@layout/coui_preference_assignment_in_right` (also `coui_detail_preference.xml` uses `COUICardListSelectedItemLayout`). |
| `COUIPreferenceCategory` | `androidx.preference.PreferenceCategory` | Section header with optional right text/button/icon/checkbox/loading widget via `android:widgetLayout` (`coui_preference_category_widget_layout_*`). Uses `COUIMaskRippleDrawable` and `COUIContextUtil.getAttrColor(..., couiColorPrimaryNeutral / couiColorSecondNeutral)`. | Style: `Preference.COUI.Category`. Layout: `@layout/coui_preference_category_layout`. |
| `COUIPreferenceFragment` | `PreferenceFragmentCompat` | `onCreateRecyclerView(...)` inflates `R.layout.coui_preference_recyclerview` (`androidx.recyclerview.widget.COUIRecyclerView`), disables force-dark, attaches `COUIPreferenceItemDecoration` in `setPreferenceScreen` / `onViewCreated`, and handles COUI dialog preferences in `onDisplayPreferenceDialog`. | Layout: `coui_preference_recyclerview.xml`, `coui_preference_list_with_appbar_fragment.xml`. |
| `COUISwitchPreference` | `SwitchPreference`, `COUICardSupportInterface`, `ICOUIDividerDecorationInterface` | Binds `@android:id/switch_widget` (`COUISwitch`), calls `setUseMaterialEffect(...)` & `setBarCheckedColor(mSwitchBarCheckedColor)`, attaches `COUISwitchTouchEventDelegate`, binds assignment & red dot, sets card bg via `COUICardListHelper`. | Styles/attrs: `couiSwitchPreferenceStyle`; `COUIPreferenceUtils.bindAssignmentView`. |
| `COUIJumpPreference` | `COUIPreference` | Convenience jump-row preference with right status text (`@id/coui_statusText1`) and chevron (`@id/coui_preference_widget_jump`, `@drawable/coui_btn_next`). | Style: `Preference.COUI.COUIJumpPreference`, attr `couiJumpPreferenceStyle`, layout `coui_preference_withlittlewiget_assignment_in_right` + `coui_preference_widget_jump.xml`. |
| `COUISlideSelectPreference` | `COUIPreference` | Slide-selectable preference updating `@id/coui_statusText_select` via `setSelectionText` / `setStatusText`. | Style: `Preference.COUI.COUISelectPreference`, attr `couiSlideSelectPreferenceStyle`, widget `coui_preference_widget_select.xml`. |

---

## 3. Core COUI Widgets

| Component | Exact Class (Package) | Key Methods / Rendering Details | Styles / Layouts / Attrs |
| --- | --- | --- | --- |
| **Switch** | `com.coui.appcompat.couiswitch.COUISwitch` (extends `SwitchCompat`) | `onDraw(Canvas)` branches on `mIsThemedEnabled` (`drawThemedBackground` / `drawThemedLoading`) vs standard (`drawBar`, `super.onDraw`, `drawOuterCircle`, `drawLoading`), with spring drag (`COUISpringDragHelper`, `COUISpringAnimation`), `OplusOutlineAdapter`, and `COUIStateEffectDrawable` / `COUIStrokeDrawable`. `enableThemed()` / `disableThemed()`. | Style: `COUISwitchStyle` (`.Light`/`.Dark`). Attrs: `barCheckedDisabledColor`, `barHeight`, `circlePadding`, `innerCircleColor`, `outerCircleCheckedDisabledColor`. |
| **SeekBar** | `com.coui.appcompat.seekbar.COUISeekBar` (extends `COUISeekBarAdvanced`) | Kotlin-compiled; `resolveContainerThemeColor()` dynamically looks up `"couiColorContainerTheme"` via `COUIContextUtil.getAttrColor(ctx, id, 0)` and `applyProgressThemeColor()` pairs it with `R.attr.couiColorDisable`. Uses `TexturedThumbRenderer`, `GlitterEffectRenderer`, `DeformationEffectRenderer`, `BlurBlendEffectRenderer`. | Styles: `COUISeekBar` (`.Dark`), `COUISectionSeekBar`, `COUIIntentSeekBar`. |
| **Button** | `com.coui.appcompat.button.COUIButton` (extends `AppCompatButton`) | `ButtonType`: `PRIMARY(1)`, `SECONDARY(2)`, `TRANSPARENT(3)`, `AI_PAYMENT(4)`, `AI_PAYMENT_SECONDARY(5)`. `draw(Canvas)` updates `mBackgroundPath` (`COUIShapePath` / `OplusOutlineAdapter`) and optional `COUISpotLightEffectDrawable`; secondary fills composite `couiColorContainer8` over `couiColorBackgroundElevated` via `COUIContextUtil.getAttrColor`. | Styles: `Widget.COUI.Button`, `Widget.COUI.Button.Large`, `couiButtonColorful*Style`. Attrs: `drawableColor` (`?couiColorContainerTheme`), `disabledColor` (`?couiColorDisable`), `couiRoundType="smooth"`, `animEnable`. |
| **Toolbar** | `com.coui.appcompat.toolbar.COUIToolbar` (extends `androidx.appcompat.widget.Toolbar`) | Supports `TITLE_TYPE_HEAD(0)` / `TITLE_TYPE_SECONDARY(1)`, `COUIActionMenuView`, `COUISearchBar` embedding, `ToolbarMaterialEffectDelegate`, and `PopupMenuConfigRule` overflow menus (`COUIPopupListWindow`). | Styles: `Widget.COUI.Toolbar`, `Widget.COUI.Toolbar.Panel`, `COUIAppbarTitleStyle` (`.Collapsed`/`.Expanded`). |
| **AppBar / Collapsing** | `com.google.android.material.appbar.COUIAppBarLayout` & `COUICollapsingToolbarLayout` | **Note package**: under `com.google.android.material.appbar.*` (not `com.coui.*`!). `COUIAppBarLayout` integrates `AppBarBlurHelper` (`mNormalBlurEnabled`, `mGradientBlurEnabled`); `COUICollapsingToolbarLayout` drives `COUICollapsingTextHelper`, `ToolbarTextTransitionController`, `setCollapsedTitleTextColor`, and `RenderEffect` text transitions. | Style: `COUICollapsingToolbarLayoutStyle` (`.WithSearch`), `coui_appbar_divider_layout.xml`. |
| **Alert Dialog** | `com.coui.appcompat.dialog.COUIAlertDialogBuilder` (extends `AlertDialog.Builder`) | `create()` calls `initCustomPanel()`, `initAdapter()`, `super.create()`, `initWindow(...)`; `show()` / `show(View anchor)`. Uses `COUIAlertDialogMaxLinearLayout` (smooth outline via `OplusOutlineAdapter` / `OplusOutline`), `COUIAlertDialogRootLayout`, `COUIBackgroundBlurBuilder`. | Themes: `COUIAlertDialog`, `.Center`, `.Bottom`, `.BottomAssignment`, `.BottomWarning`, `.List`. Styles: `AlertDialogBuildStyle.*`. Layouts: `coui_center_alert_dialog_layout.xml`, `coui_bottom_alert_dialog_layout.xml`. |
| **Bottom Sheet** | `com.coui.appcompat.panel.COUIBottomSheetDialog` (extends `BottomSheetDialog`) | Calls `COUIThemeOverlay.getInstance().applyThemeOverlays(getContext())` internally; supports `COUIBottomSheetBehavior`, `COUIPanelContentLayout`, `COUIPanelPercentFrameLayout` (`OplusOutlineAdapter`), `COUIBackgroundBlurBuilder`, follow-hand placement, and spring show/hide animations. | Styles: `DefaultBottomSheetDialog`, `COUIFitContentBottomSheetDialog`, `COUIHandleBottomSheetDialog`. Layouts: `coui_bottom_sheet_dialog.xml`, `coui_panel_layout.xml`, `coui_panel_view_layout.xml`. |
| **SearchView** | `com.coui.appcompat.searchview.COUISearchViewAnimate` (extends `LinearLayout`) | Manages `STATE_NORMAL(0)` ↔ `STATE_EDIT(1)` transitions, `TYPE_INSTANT_SEARCH(0)` / `TYPE_NON_INSTANT_SEARCH(1)`, `COUISearchView`, `SearchBarBackgroundView`, `COUIToolbar` attachment (`WAY_AT_BEHIND`/`WAY_AT_FRONT`). | Style: `Widget.COUI.SearchViewAnimate`; companion `COUISearchBar`. |
| **Bottom Nav** | `com.coui.appcompat.bottomnavigation.COUINavigationView` (extends `com.coui.appcompat.material.bottomnavigation.BottomNavigationView`) | Modes `NAVIGATION_TYPE_TOOL(0)`, `NAVIGATION_TYPE_TAB(1)`, `NAVIGATION_TYPE_ENLARGE(2)`; `setItemLayoutType`, `show(boolean)`. Divider color via `COUIContextUtil.getAttrColor(ctx, R.attr.couiColorDivider)`. | Style: `Widget.COUI.COUINavigationView`. Layouts: `coui_navigation_item_layout.xml`, `coui_navigation_item_default_layout.xml`. |
| **TabLayout** | `com.coui.appcompat.tablayout.COUITabLayout` (extends `COUIHorizontalScrollView`) | Uses `COUISlidingTabStrip`, `COUITab`, `COUITabView`, `COUITabLayoutMediator`; `MODE_SCROLLABLE(0)` / `MODE_FIXED(1)`. | Styles: `COUITabLayoutBaseStyle`, `COUISmallTabLayoutStyle`, `COUIMiddleTabLayoutStyle`, `COUILargestTabLayoutStyle`. |
| **SnackBar** | `com.coui.appcompat.snackbar.COUISnackBar` (extends `RelativeLayout`) | `make(Context, View, String, int duration)`, `show()`, `dismiss()`, `setOnAction(...)`. Uses `COUISpringAnimation` and `OplusOutlineAdapter(outline, 1).setSmoothRoundRect(...)`. | Layouts: `coui_notification_snack_bar_show_layout.xml`, `coui_notification_snack_bar_item.xml`. |
| **PopupList** | `com.coui.appcompat.poplist.COUIPopupListWindow` (extends `COUIPopupWindow`) | `COUIPopupMenuRootView`, `RoundFrameLayout` wrappers (`mMainMenuWrapper`, `mSubMenuWrapper`), `MixedPopupListAdapter` / `DefaultAdapter`, `PopupMenuLocateHelper`, `COUIStateEffectDrawable` / `COUIMaskEffectDrawable`. | Layouts: `coui_popup_list_window_layout.xml`, `coui_popup_list_window_item.xml`, `coui_popup_list_window_layout_with_divider.xml`. |

---

## 4. Dynamic Theming, Color Tokens & Smooth-Corner Resolution

### 4.1 `COUIThemeOverlay`, `COUIContextUtil`, `COUIThemeUtils` & `COUIDarkModeUtil`

1. **`COUIThemeOverlay`** (`com.coui.appcompat.theme.COUIThemeOverlay`):
   - Singleton (`getInstance()`). `applyThemeOverlays(Context)` clears `themeOverlays`, calls `resolveThemeStyle(Context)`, and applies each resolved overlay style via `context.setTheme(overlayResId)`.
   - `getCOUITheme(Configuration)` reads `OplusBaseConfiguration.mOplusExtraConfiguration.mMaterialColor` (or via `com.oplus.inner.content.res.ConfigurationWrapper.getMaterialColor(Configuration)`).
   - `resolveThemeStyle(Context)` checks `isRejectTheme(Context)` (third-party theme flag `& 1` with `data/theme/` or `my_company/media/theme/`), reads `R.attr.couiThemeIdentifier`, and maps `mMaterialColor` (`& 0xffff` palette index, `& 0xff0000` type flags `65536` single / `131072` custom / `262144` wallpaper / `1048576` online) through `R.array.coui_theme_arrays_ids` (`coui_theme_arrays_{first..fifth}`), `coui_theme_arrays_single`, or `coui_theme_arrays_default_patch` to an overlay style such as `COUIOverlay.Theme.{Green,Blue,Red,Orange,SkyBlue,Yellow}.{First..Fifth,Default}` or `COUIOverlay.Theme.Single.{First..Tenth}`.
   - Those `COUIOverlay.Theme.*` styles override 6 theme attributes at runtime: `android:textColorHighlight`, `barCheckedDisabledColor`, `couiColorContainerTheme`, `couiColorContainerThemeHalftone`, `couiColorDisable`, `couiColorFocus`.
   - Call sites include `SettingsBaseFragment`, `ThemeUtils.applyThemeOverlays`, `OpUtils`, `OplusThemeApplyUtil`, and `COUIBottomSheetDialog`.

2. **`COUIContextUtil`** (`com.coui.appcompat.contextutil.COUIContextUtil`):
   - `getAttrColor(Context context, int attrId)` → calls `getAttrColor(context, attrId, 0)` using `context.getTheme().obtainStyledAttributes(new int[]{attrId})`.
   - **Special alpha-remapping rule**:
     - If `attrId == R.attr.couiColorFocus` or `attrId == R.attr.couiColorDisable`: returns `ColorUtils.setAlphaComponent(getAttrColor(ctx, R.attr.couiColorContainerTheme, 0), Color.alpha(getAttrColor(ctx, attrId, 0)))`.
     - If `attrId == R.attr.couiColorFocusOutline`: returns `ColorUtils.setAlphaComponent(getAttrColor(ctx, R.attr.couiColorLabelTheme, 0), Color.alpha(getAttrColor(ctx, attrId, 0)))`.
   - Other helpers: `getAttrDimens(Context, int)`, `getAttrDimensFloat(Context, int)`, `getAttrFloat(Context, int)`, `getAttrId(Context, int, int)`, `getAttrString(Context, int)`, `isCOUITheme(Context)`, `isCOUIDarkTheme(Context)`, `isCOUILightTheme(Context)`, `getCOUIThemeContext(Context)`.

3. **`COUIThemeUtils`** (`com.coui.appcompat.theme.COUIThemeUtils`):
   - `getThemeAttrColor(Context, int attr)` / `getThemeAttrColor(Context, int attr, float alpha)` / `getThemeAttrColorStateList(Context, int attr)` / `getDisabledThemeAttrColor(Context, int attr)`.

4. **`COUIDarkModeUtil`** (`com.coui.appcompat.darkmode.COUIDarkModeUtil`):
   - `isCOUIDarkThemeOrNightMode(Context)` (checks `COUITheme_isCOUIDarkTheme`, `COUITheme_isCOUILightTheme`, else `isNightMode(Context)` checking `(uiMode & 48) == 32`).
   - `makeDark(int)`, `makeDarkLimit(int, float)`, `makeLight(int)`, `setForceDarkAllow(View, boolean)`.

### 4.2 Core `couiColor*` Semantic Tokens (`Theme.COUI` Light vs `Theme.COUI.Dark` / `values-night`)

| Theme Attr (`R.attr.*`) | Light Color (`coui_color_*`) | Night / Dark (`values-night`) |
| --- | --- | --- |
| `couiColorPrimary` | `coui_color_primary_blue` (`#0080ff` default; overridden per theme) | `coui_color_primary_blue_dark` (`#1a8cff`) |
| `couiColorContainerTheme` | `coui_color_container_theme_blue` (overlaid by `COUIThemeOverlay`) | `coui_color_container_theme_blue_dark` (`#1a8cff`) |
| `couiColorBackground` | `coui_color_background` (`#ffffff`) | `coui_color_background_dark` (`#000000`) |
| `couiColorBackgroundWithCard` | `coui_color_background_with_card` (`#f0f1f2`) | `coui_color_background_with_card_dark` (`#000000`) |
| `couiColorBackgroundElevated` | `coui_color_background_elevated` (`#ffffff`) | `coui_color_background_elevated_dark` (`#1e1e1e`) |
| `couiColorBackgroundElevatedWithCard` | `coui_color_background_elevatedWithCard` (`#f0f1f2`) | `coui_color_background_elevatedWithCard_dark` (`#1e1e1e`) |
| `couiColorSurface` / `Top` / `WithCard` | `coui_color_surface` / `_top` / `_with_card` | `#1e1e1e` / `#333333` / `#1e1e1e` |
| `couiColorCard` / `CardBackground` | `coui_color_card` (`#ffffff`) / `coui_color_card_background` (`#ffffff`) | `#1affffff` |
| `couiColorCardPressed` | `coui_color_card_pressed` (`#e6e6e6`) | `#33ffffff` |
| `couiColorDivider` | `coui_color_divider` | `#33ffffff` |
| `couiColorLabelPrimary` / `Secondary` / `Tertiary` | `coui_color_label_{primary,secondary,tertiary}` | `#e6ffffff` / `#8affffff` / `#4dffffff` |
| `couiColorError` / `Success` | `coui_color_error` / `coui_color_success` | `#ff6c61` / `#24b232` |

### 4.3 Corner Radius Scale & Smooth Corners

- **Standard & OS16.1/OS17 Dimens** (resolved via `RoundCornerUtil.getRoundCornerForOS17(Context, float)`):
  - `coui_round_corner_xs` (`4.0dp`) → `xs_radius_normal_16_1` (`5.0dp`) / `large_16_1` (`5.0dp`)
  - `coui_round_corner_s` (`8.0dp`) → `10.0dp` / `11.0dp`
  - `coui_round_corner_m` (`16.0dp`) → `15.0dp` / `17.0dp`
  - `coui_round_corner_l` (`16.0dp`) → `19.0dp` / `23.0dp`
  - `coui_round_corner_xl` (`20.0dp`) → `24.0dp` / `28.0dp` (used by `COUICardListSelectedItemLayout`)
  - `coui_round_corner_xxl` (`24.0dp`) → `29.0dp` / `34.0dp`
  - `coui_round_corner_xxxl` (`28.0dp`) → `34.0dp` / `39.0dp`
  - `coui_round_corner_xxxxl` (`32.0dp`) → `38.0dp` / `45.0dp`
  - `coui_round_corner_full` (`72.0dp`); `coui_corner_radius` (`8.0dp`); `coui_corner_radius_small` (`4.3299866dp`)
- **Smooth-Corner Pipeline**:
  - `RoundCornerUtil` (`com.coui.appcompat.roundcorner.RoundCornerUtil`): checks `persist.sys.oplus.anim_level` (`< 3`), `persist.sys.oplus.upgrade_anim_level` (`< 3`), `persist.sys.oplus.default_smooth_weight` (`!= 2.0f`), and OS SDK (`getSmoothStyleType()` returns `1` on OS17 `37.1+`, `0` on OS15 `33.34+`, `-1` unsupported).
  - `COUIShapePath` (`com.coui.appcompat.roundRect.COUIShapePath`): `getSmoothRoundRectPath` delegates to `com.oplus.graphics.OplusPathAdapter(path, 1).addSmoothRoundRect(...)` (when `getSmoothStyleType() == 1`) or `com.oplus.graphics.OplusPath` or cubic Bézier `getRoundRectPath(...)` fallback.
  - `COUIRoundRectUtil` (`com.coui.appcompat.roundRect.COUIRoundRectUtil`) & `COUIRoundDrawable`: wrap `COUIShapePath.getRoundRectPath` for paths and drawables.
  - **Outline Providers**: `COUICardListSelectedItemLayout`, `COUIAlertDialogMaxLinearLayout`, `COUIPanelPercentFrameLayout`, `COUISnackBar`, `COUISwitch`, `COUIToolTips`, and `COUILockScreenPwdInputLayout` use `com.oplus.graphics.OplusOutlineAdapter(outline, ...).setSmoothRoundRect(...)` inside `ViewOutlineProvider.getOutline(...)` to clip views hardware-accelerated.

---

## 5. Critical Xposed / LSPosed Hook Caveats

1. **Why static `res/color/*.xml` hooks miss dynamic COUI colors**:
   - Almost no COUI widget calls `Resources.getColor(R.color.coui_color_primary_blue)` directly. Instead, widgets read theme attributes (`?couiColorPrimary`, `?couiColorContainerTheme`, `?couiColorCardBackground`, `?couiColorSurface`, etc.) via `COUIContextUtil.getAttrColor(context, attrId)` or `COUIThemeUtils.getThemeAttrColor(context, attrId)`.
   - Even if you replace the default `res/color/coui_color_*` XML entries in an APK, `COUIThemeOverlay.getInstance().applyThemeOverlays(context)` runs during fragment/activity/dialog creation and calls `context.setTheme(COUIOverlay.Theme.*)` based on `OplusExtraConfiguration.mMaterialColor`, switching `couiColorContainerTheme`, `couiColorDisable`, `couiColorFocus`, etc. to whichever palette (`Green`, `Blue`, `Red`, `Orange`, `SkyBlue`, `Yellow`, `Single.*`) is active.
   - Furthermore, `COUIContextUtil.getAttrColor` dynamically computes `couiColorFocus`, `couiColorDisable`, and `couiColorFocusOutline` by combining their alpha with `couiColorContainerTheme` or `couiColorLabelTheme`.
2. **Per-APK `0x7f` IDs & R8 obfuscation**:
   - Never hardcode `0x7f04xxxx` or `0x7f06xxxx` across packages; resolve by `resources.getIdentifier(attrName, "attr", pkgName)` or hook `COUIContextUtil` in each target process.
   - Note that `com.android.launcher`, `com.oplus.battery`, `com.oplus.eyeprotect`, and `com.oplus.securitypermission` R8-obfuscate `COUIThemeOverlay` / `RoundCornerUtil` (e.g., `jg.a` in Launcher, `com.coui.appcompat.theme.a` in Battery & SecurityPermission, `n4.a` in EyeProtect), while `com.android.settings`, `com.android.systemui`, `com.oplus.wirelesssettings`, and `com.oplus.notificationmanager` keep unobfuscated `com.coui.appcompat.*` names.
3. **Recommended Java Hook Targets**:
   - **Global color/theme token interception**: Hook `COUIContextUtil.getAttrColor(Context, int)` and `COUIContextUtil.getAttrColor(Context, int, int)` (resolve the incoming `attrId` via `context.getResources().getResourceEntryName(attrId)` and return your override for `"couiColorCardBackground"`, `"couiColorBackgroundWithCard"`, `"couiColorContainerTheme"`, `"couiColorPrimary"`, `"couiColorSurface"`, etc.), plus `COUIThemeUtils.getThemeAttrColor(Context, int)`.
   - **Prevent theme overlay reset**: Hook `COUIThemeOverlay.applyThemeOverlays(Context)` or `resolveThemeStyle(Context)` to pin/skip `COUIOverlay.Theme.*`, or override the `coui_theme_arrays_*` / `COUIOverlay.Theme.*` targets.
   - **CardList corners, margins & backgrounds**: Hook `COUICardListSelectedItemLayout.setRadius(float)` / `setMarginHorizontal(int)` / `refreshCardBg(int)` / `updatePath()`, and `RoundCornerUtil.getRoundCornerForOS17(Context, float)` / `COUIShapePath.getSmoothRoundRectPath(...)`.
   - **Widget-specific runtime overrides**: `COUISwitch.setBarCheckedColor(int)` / constructor, `COUISeekBar.applyProgressThemeColor()`, `COUIButton.setDrawableColor(int)`, `COUIPreference.onBindViewHolder(PreferenceViewHolder)`.
