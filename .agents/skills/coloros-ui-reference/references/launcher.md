# `com.android.launcher` ColorOS UI Reference

- **APK Metadata**: `com.android.launcher` | Version `17.3.12` (`170030012`) | Target/Compile SDK `35`/`37` | `sharedUserId="oppo.uid.launcher"`
- **Application Class**: `com.android.common.LauncherApplication` | Manifest theme: `@style/AppTheme` (`0x7f14004d`)

---

## 1. Manifest, Themes, Activity Hierarchy & R8 Status

### Entry Activities & Inheritance

- **Main Launcher (`com.android.launcher.Launcher`, `exported=true`, theme `@style/LauncherActivityTheme` `0x7f140295`)**:
  ```
  android.app.Activity
    └── com.android.launcher3.BaseDraggingActivity
          └── com.android.launcher3.statemanager.StatefulActivity<LauncherState>
                └── com.android.launcher3.Launcher
                      └── com.android.launcher3.BaseQuickstepLauncher
                            └── com.android.launcher3.uioverrides.QuickstepLauncher
                                  └── com.android.launcher.Launcher
  ```
- **Fallback Recents (`com.android.quickstep.RecentsActivity`)**:
  - Inherits `OplusBaseRecentsActivity`; manifest theme `@style/LauncherTheme` (`0x7f140296`); inflates `@layout/oplus_fallback_recents_activity` (`0x7f0d0210`).

### Themes (`styles.xml`)

```
@style/OplusSupportBaseTheme
  └── @style/BaseLauncherTheme (0x7f14017e)
        │   windowBackground = @android:color/transparent
        │   windowNoTitle = true, windowActionBar = false, windowShowWallpaper = true
        └── @style/LauncherTheme (0x7f140296)
              │   statusBarColor = #00000000, navigationBarColor = #00000000
              │   allAppsNavBarScrimColor = #66ffffff, allAppsScrimColor = ?android:colorBackgroundFloating
              ├── @style/OplusLauncherTheme (0x7f1402be) [windowLayoutInDisplayCutoutMode = shortEdges]
              │     └── @style/AppTheme (0x7f14004d) -> @style/ActivityTheme -> @style/LauncherActivityTheme (0x7f140295)
              ├── @style/LauncherTheme.Dark (0x7f140297) / .DarkMainColor (0x7f140298) / .DarkText (0x7f140299)
              └── @style/LauncherTheme.DarkMainColor (0x7f14029a) / .DarkText (0x7f14029b, isWorkspaceDarkText=true)
```

- `@style/SuperPowerSaveLauncherTheme` (`0x7f1403c3`, parent `@style/Theme.COUI.Main`): `#ff000000` opaque background, `windowShowWallpaper=false`.

### `DeviceProfile` & R8 Obfuscation Status

- **Unobfuscated / Preserved**: Top-level Oplus/Launcher3 UI classes retain class names, public/override methods, `TAG` constants, and Kotlin `@Metadata` (`OplusWorkspace`, `OplusCellLayout`, `OplusHotseat`, `OplusBubbleTextView`, `BubbleTextViewExtImplOplus`, `OplusFastBitmapDrawable`, `OplusDotRenderer`, `FlexibleFolderIcon`, `OplusPreviewBackground`, `OplusFolder`, `OplusRecentsViewImpl`, `OplusTaskViewImpl`, `OplusStackTaskView`, `OplusTaskHeaderView`, `OplusTaskThumbnailViewImpl`, `OplusClearAllPanelView`, `OplusDepthController`, `WorkSpaceScrimView`, `OplusLauncherAllAppsContainerView`, `OplusWidgetsFullSheet`).
- **R8-Minified (Requires DexKit / Signature Lookup Across Builds)**:
  - `com.android.launcher3.DeviceProfile` delegates sub-profiles to R8-renamed Kotlin helper objects `j4.a`..`j4.q` (accessed via `deviceProfile.overview()`, `deviceProfile.config()`).
  - Internal blur/animation/touch helpers: `un.b`, `un.d`, `k9.*`, `or.a.a`, `co.a0`, `co.y`, `ja.g`, `la.*`, `mo.b`, `bp.f`, `com.android.launcher.a`, `com.android.launcher.Launcher` imports `d7`, `e7`, `e8`, `n6`, `gb`.

---

## 2. Workspace, Hotseat/Dock, Folders, QSB, AllApps & Widgets

### Root View Hierarchy (`@layout/launcher` `0x7f0d0197`, root `@id/launcher` `0x7f0a0414`)

```
DragLayer
 ├── ScrimView (@id/scrim_view)
 ├── OplusWorkspace
 ├── OplusHotseat (@id/hotseat 0x7f0a0397 -> @layout/hotseat 0x7f0d0188)
 ├── OplusPageIndicator
 ├── BottomSearchBoxContainerView (@id/search_box_view -> @layout/launcher_dock_bottom_search_view)
 ├── OplusLauncherAllAppsContainerView (@id/apps_view -> @layout/all_apps 0x7f0d0038)
 ├── OplusOverviewPanel (@layout/oplus_overview_panel 0x7f0d021c)
 ├── OplusClearAllPanelView (@id/oplus_clear_all_panel 0x7f0a0533 -> @layout/oplus_clear_all_panel 0x7f0d0206)
 └── WorkSpaceScrimView (@id/workspace_scrim)
```

### Workspace, Cells & Page Indicator

- **Workspace (`com.android.launcher3.OplusWorkspace extends Workspace<OplusPageIndicator>`)**:
  - Coordinates page transitions (`EffectController`, `SimpleRtScrollHelper`, `OplusPageIndicator`), assistant screen scaling (`SCALE_TO_ASSITSCREEN = 0.92f`, `WALLPAPER_ZOOM_OUT_TO_ASSITSCREEN = 0.5f`), and batch/card drag-reorder (`AssistantDragFeedbackWrapper`).
- **Cell Grid (`com.android.launcher3.OplusCellLayout extends CellLayout`)**:
  - Manages cell background rendering (`mBackgroundRender`, `mSpringBackgroundAlphaFactorAnimation`), card drag reorder (`CardDragReorder`), and virtual folder preview icons (`mVirtualFolderIcon`).
- **Page Indicator**: `com.android.launcher.pageindicators.OplusPageIndicator`.

### Hotseat / Dock & QSB

- **Hotseat (`com.android.launcher3.OplusHotseat`)**:
  - Layout `@layout/hotseat` (`0x7f0d0188`, `@id/hotseat` `0x7f0a0397`).
  - Draws the pill/card dock background via `mDockerBackgroundDrawable` and `IBlurBaseController mBlurProp`:
    ```java
    mBlurProp.setBlurParams(120, 2, blurColorParams.getBlendColor(), blurColorParams.getMixColor());
    ```
  - Corner radius computed by `getSmoothBackgroundRadius(...)` (`BACKGROUND_SMOOTH_CORNER_RADIUS_FACTOR = 0.44f` if `SmoothRoundedManager.useSmoothCornerV2()`, else `0.26f`) or `getBackgroundRadius(...)` (`0.36f`).
- **Bottom QSB / Dock Search**:
  - Layout `@layout/launcher_dock_bottom_search_view` -> `com.android.launcher.bottomsearch.BottomSearchBoxContainerView` (`@id/search_box_view`, height `@dimen/bottom_search_box_view_height`).

### Folders & Large Folders (2x2 / 3x3)

- **Large / Expandable Folder Icon (`com.android.launcher3.folder.FlexibleFolderIcon extends FolderIcon`)**:
  - Inflates `@layout/flexible_folder_icon` (`0x7f0d0151`); standard folder icon uses `@layout/oplus_user_folder_icon_normalized` (`0x7f0d0232`).
  - Background & blur are delegated to `OplusPreviewBackground extends PreviewBackground`:
    - Clip path uses `SmoothRoundedManager.createIconFolderClipPath(path, rectF, f10, f10, spanX, spanY)` supporting both `1x1` normal and multi-span (`2x2` / `3x3`) folder cards.
    - Blur configured via `mBlurProp.setBlurParams(120, i11, ...)`.
- **Expanded Folder Overlay (`com.android.launcher3.folder.OplusFolder`)**:
  - Opened folder container animating from `OplusPreviewBackground` with workspace blur driven by `WorkSpaceScrimView`.

### AllApps Drawer & Widgets Picker

- **App Drawer (`com.android.launcher3.allapps.OplusLauncherAllAppsContainerView`)**:
  - Layout `@layout/all_apps` (`0x7f0d0038`, `@id/all_apps` `0x7f0a00a3`):
    - `@id/all_apps_bg_layer` (`@color/launcher_all_apps_container_background_color_without_blur`)
    - `TrackRelativeLayout @id/all_apps_content` -> `@layout/all_apps_rv_layout`, `OplusFloatingHeaderView @id/all_apps_header` (`@layout/all_apps_personal_work_tabs`, `@id/category_tab_header`), `@layout/all_apps_fast_scroller_drawer`, `@id/all_apps_search`, `OplusColorFilterPagedView @id/all_apps_color_filter_paged_view`
    - `@id/search_container_all_apps` (`@layout/search_container_all_apps`)
- **Widgets Picker (`com.android.launcher3.views.OplusWidgetsFullSheet extends BaseWidgetSheet`)**:
  - Hosts `OplusWidgetsListAdapter`, `WidgetsRecyclerViewR`, `WidgetSheetBehavior<OplusWidgetsFullSheet>`, and rounded sheet clipping (`mBoundPath`, `mBoundRadius`, `mBoundRect`).
  - Superclass `WidgetsFullSheet` inflates `@layout/widgets_full_sheet` / `widgets_full_sheet_paged_view` / `widgets_full_sheet_recyclerview`.

---

## 3. Icon & Label Rendering

| Component | Package / Style | Responsibility |
| --- | --- | --- |
| `OplusBubbleTextView` | `com.android.launcher3` (`@style/BaseIcon` `0x7f140177`: `11sp`, 2 lines, `shadowRadius=0`) | Workspace/Hotseat/Drawer app icon & label view; routes dot drawing through `drawDotIfNecessary` (`noNeedDot()` -> `mOPlusBtvExtV2.overrideDrawDotIfNecessaryWithoutSuper`) |
| `BubbleTextViewExtImplOplus` | `com.android.launcher3` | Extension object (`mOPlusBtvExtV2`) delegating rendering to `com.android.launcher3.iconrender.RenderManager` (`mRenderManager`) |
| `RenderManager` & renderers | `com.android.launcher3.iconrender.*` | Modular pipeline: `renderTitle(...)`, `renderIcon(canvas, false)`, `IconNotificationDotRenderer` (`IIconNotificationDotExport`), `ISelectRender`, `IShadowUnderIconRenderer`, `IFolderIconUpdateExport`, `IOplusDownloadProgressHandler`, `IconShimmerRenderer` |
| `OplusFastBitmapDrawable` | `com.oplus.icons` (extends `FastBitmapDrawable`) | Icon bitmap wrapper holding `AbstractCoverDrawable mCover` |
| `OplusDotRenderer` | `com.android.launcher3.icons` | Draws red notification dots (`red_dot_size`) and numeric pill badges (`mGradientNumBg`, corner `badge_num_background_corner`); caches badge colors in `Settings.Secure` `"launcher_badge_color"` |

---

## 4. Recents / Overview

```
LauncherRecentsView / FallbackRecentsView
  extends OplusRecentsViewImpl<T, STATE_TYPE> (@layout/oplus_overview_panel 0x7f0d021c)
   ├── Delegates: tileDelegate (mo.b), stackDelegate, gridDelegate
   ├── Task Cards: OplusStackTaskView extends OplusTaskViewImpl extends TaskView (@layout/oplus_task 0x7f0d0227)
   │     ├── OplusTaskHeaderView (@id/oplus_task_header -> @layout/oplus_task_header)
   │     │     ├── @id/app_icon, @id/title_view, @id/lock_icon
   │     │     └── @id/splitWindowBtn, @id/miniWindowBtn, @id/menu_button
   │     ├── TaskViewPopupAnchorButton (@id/oplus_task_header_menu_button_stack)
   │     └── OplusTaskThumbnailViewImpl extends TaskThumbnailView (@id/snapshot)
   └── OplusClearAllPanelView (@id/oplus_clear_all_panel 0x7f0a0533 -> @layout/oplus_clear_all_panel 0x7f0d0206)
         └── @id/btn_clear, @id/clean_storage_button, @id/tv_memory_info
```

- **Thumbnail Corners & Rendering (`OplusTaskThumbnailViewImpl`)**:
  - Computes rounded corners via `calculateCornerRadius()` (`normalTaskViewCornerRadius`, `windowCornerRadius`) and draws clipped snapshots in `drawOnCanvas(...)`.
- **Task Header & Action Menu (`OplusTaskViewImpl`)**:
  - `onFinishInflate()` binds `mHeader` (`@id/oplus_task_header`) and `mStackMenuBtn` (`@id/oplus_task_header_menu_button_stack`).
  - `setIcon(...)` populates header icon (with Private Safe background `@color/oplus_stack_layout_ps_task_top_icon_bg_color` when `task.getHasEmbedded()`).
  - `showTaskMenu(...)` / `showTaskMenuWithContainer(...)` opens `OplusRecentsViewImpl.getTaskMenuPopupListWindow()`.

---

## 5. Wallpaper Blur, Scrims & State Transitions

- **Wallpaper & Window Blur (`OplusDepthController extends DepthController`)**:
  - Drives real-time `SurfaceControl` window blur via `OplusBlurManager.setBackgroundBlurRadius(transaction, mSurface, mCurrentBlur, oplusBlurParam)`:
    - Maps depth `[0..1]` -> `[0..180.0f]` (`blurType = 2`, `mirrorParams(2, mMirrorScale)`, `mBlurBlendColor`).
    - Falls back to adjusting `OplusStaticBlurView` alpha when hardware blur is unavailable (`!l.j(mLauncher)`).
- **View-Layer Blur & Scrims (`WorkSpaceScrimView`, `ScrimView`)**:
  - `WorkSpaceScrimView` (`@id/workspace_scrim`) renders folder/app-open blur using `createKawaseBlurEffect` (up to `260.0f`), fallback `RenderEffect.createBlurEffect` (up to `80.0f`), or `OplusViewBackgroundRenderEffect.setBackgroundRenderEffect(...)`.
  - `ScrimView` (`@id/scrim_view`) handles state scrim overlays (`allAppsScrimColor`, `allAppsNavBarScrimColor`).
- **Blur Property Helper (`OplusBlurProperties`)**:
  - Implements `IBlurBaseController`, shared by `OplusHotseat`, `OplusPreviewBackground`, and folder/dock blur views.
- **Launcher States (`LauncherState`)**:
  - Key state singletons/classes: `NORMAL`, `OVERVIEW` (`OverviewState`, `overviewUi = true`), `ALL_APPS` (`OplusAllAppsState`).

---

## 6. Actionable UI Hook Entry Points & Gotchas

### Stable Hook Entry Points (Unobfuscated / Override-Safe)

1. **Dock / Hotseat Blur & Corners**:
   - Hook `OplusHotseat.getSmoothBackgroundRadius` / `getBackgroundRadius` or intercept `mBlurProp.setBlurParams(int, int, int, int)` via `IBlurBaseController` / `OplusBlurProperties` to customize dock blur radius, tint blend/mix colors, or corner roundness.
2. **Large Folders & Folder Preview**:
   - Hook `OplusPreviewBackground` (`SmoothRoundedManager.createIconFolderClipPath` and `mBlurProp.setBlurParams`) for 2x2 / 3x3 folder corner curves and blur styling; hook `OplusFolder` for opened folder background/blur.
3. **Icons, Labels & Badges**:
   - Hook `RenderManager.renderTitle` / `renderIcon` (or `OplusBubbleTextView` `drawDotIfNecessary`) to restyle labels/badges.
   - **Gotcha**: `BubbleTextViewExtImplOplus.overrideDrawDotIfNecessaryWithoutSuper` is an empty bridge stub in `BubbleTextViewExtImplOplus`; real dot/number badge rendering runs through `IconNotificationDotRenderer` (`IIconNotificationDotExport`) registered in `RenderManager` and `OplusDotRenderer` (which persists badge color in `Settings.Secure` `"launcher_badge_color"`).
   - **Gotcha**: `OplusFastBitmapDrawable` layers `AbstractCoverDrawable mCover` on top of icon bitmaps; hooking only `BubbleTextView.setIcon` may not affect cover overlays.
4. **Recents Cards & Blur**:
   - Hook `OplusTaskThumbnailViewImpl.calculateCornerRadius()` or `drawOnCanvas` for task snapshot roundness/overlays.
   - Hook `OplusTaskViewImpl.onFinishInflate` / `setIcon` / `OplusTaskHeaderView` for header icons, titles, lock/split/mini-window buttons.
   - Hook `OplusClearAllPanelView` (`@id/oplus_clear_all_panel`) for Clear-All button and RAM info pill styling.
   - Hook `OplusDepthController` (around `OplusBlurManager.setBackgroundBlurRadius`) and `WorkSpaceScrimView` (`createKawaseBlurEffect`) for overview/drawer/folder blur intensity and blend colors.

### R8 / DexKit Guidance for Minified Helpers

- `DeviceProfile` layout metrics live in R8-minified `j4.*` classes (`deviceProfile.overview()`, `deviceProfile.config()`), and `OplusRecentsViewImpl` delegates stack/grid/tile layout to `mo.b` / `bp.f`.
- **Recovery Strategy**: Use DexKit to anchor on:
  - Kotlin `@Metadata` strings (preserved on `OplusRecentsViewImpl` and Kotlin `DeviceProfile` sub-objects, e.g. field names like `taskViewCount`, `stackDelegate`, `gridDelegate`, `tileDelegate`).
  - Unique `TAG` / log strings (`"OplusWorkspace"`, `"OplusCellLayout"`, `"OplusHotseat"`, `"OplusTaskViewImpl"`, `"OplusRecentsViewImpl"`).
  - Exact numeric signatures / resource IDs (e.g. `OplusBlurManager.setBackgroundBlurRadius(..., 180.0f)` in `OplusDepthController`, `setBlurParams(120, 2, ...)` in `OplusHotseat`).
