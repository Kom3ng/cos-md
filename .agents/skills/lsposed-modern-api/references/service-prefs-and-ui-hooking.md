# `XposedService`, `RemotePreferences` & UI Hooking Without `XResources`

How to share configuration between your module UI and hooked processes via `io.github.libxposed:service:102.0.1`, and how to implement UI/theming mods cleanly in modern API 101/102 where `XResources` no longer exists.

---

## 1. Module UI App <-> Framework IPC (`XposedService`)

### Binding on the Module App Side (`XposedServiceHelper`)

Register a listener in your module's `Application` or Settings UI to receive `XposedService` when the framework binds:

```kotlin
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

class ModuleApp : Application() {
    @Volatile
    var xposedService: XposedService? = null
        private set

    override fun onCreate() {
        super.onCreate()
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                xposedService = service
            }

            override fun onServiceDied(service: XposedService) {
                if (xposedService === service) xposedService = null
            }
        })
    }
}
```

> **Direct Boot Awareness**: `libxposed:service` includes a Direct Boot-aware `XposedProvider` so the binder can connect before user unlock. Check `UserManager.isUserUnlocked()` before accessing credential-protected storage in your module UI.

### Key `XposedService` Capabilities

| Capability | Key Methods | Notes |
| --- | --- | --- |
| **Framework Info** | `getApiVersion()`, `getFrameworkName()`, `getFrameworkVersion()` | Check whether API 101 or 102+ features are active |
| **Dynamic Scope** | `getScope()`, `requestScope(List<String>, OnScopeEventListener)`, `removeScope(...)` | Request missing scopes (e.g., `com.oplus.battery` or `com.oplus.wirelesssettings` when `staticScope=false`) |
| **Remote Preferences** | `getRemotePreferences(String group)`, `deleteRemotePreferences(String group)` | Replaces `XSharedPreferences`; write from UI app, read inside hooked target processes |
| **Remote Files** | `openRemoteFile(String path)` (`ParcelFileDescriptor`), `listRemoteFiles(...)`, `deleteRemoteFile(String path)` | Share custom fonts, icons, Lottie JSONs, or DexKit caches safely across processes |

### Writing & Requesting Scope From Module UI

```kotlin
val prefs = service.getRemotePreferences("ui_config")
prefs.edit().putInt("card_radius_dp", 20).apply()

service.requestScope(
    listOf("com.android.systemui", "com.android.settings"),
    object : XposedService.OnScopeEventListener {
        override fun onScopeRequestApproved(approved: List<String>) { /* enabled */ }
        override fun onScopeRequestFailed(message: String) { /* handle denial */ }
    }
)
```

---

## 2. Reading Config & Module Resources Inside Hooked Processes

Inside your `XposedModule` subclass (which implements `XposedInterface`):

```kotlin
override fun onPackageReady(param: PackageReadyParam) {
    // 1. Read RemotePreferences in the hooked target process
    val prefs = getRemotePreferences("ui_config")
    var radiusDp = prefs.getInt("card_radius_dp", 20)

    // Optional: react to live preference edits from your module UI without reboot
    prefs.registerOnSharedPreferenceChangeListener { sp, key ->
        if (key == "card_radius_dp") {
            radiusDp = sp.getInt(key, 20)
        }
    }

    // 2. Open module-owned binary/config files via ParcelFileDescriptor
    // openRemoteFile("custom_palette.json")
}
```

### Loading Module Assets/Drawables Without `XResources`
Because `XResources` was removed, obtain your module's own `ApplicationInfo` via `getModuleApplicationInfo()` and load your module's `Resources` using `PackageManager` when a hooked view needs a module drawable, color, or font:

```kotlin
val moduleInfo = getModuleApplicationInfo()
val moduleRes = hostContext.packageManager.getResourcesForApplication(moduleInfo)
val moduleDrawableId = moduleRes.getIdentifier("ic_custom", "drawable", moduleInfo.packageName)
val drawable = moduleRes.getDrawable(moduleDrawableId, hostContext.theme)
```

---

## 3. UI Hooking Playbook Without `XResources` (ColorOS 17 Ready)

Modern LSPosed (API 100/101/102) has **no `XResources` / `InitPackageResourcesParam`**. Replace legacy static resource replacements with targeted Java hooks (see [coloros-ui-reference](../../coloros-ui-reference/SKILL.md) for exact ColorOS classes):

| Legacy `XResources` Pattern | Modern API 101/102 Replacement | ColorOS 17 Concrete Targets |
| --- | --- | --- |
| **Override theme / dynamic colors** | Hook runtime color-token lookup methods; resolve `attrId` / `resId` entry names via `resources.getResourceEntryName(id)` and cache a `ConcurrentHashMap<Int, String>` per package/theme | `COUIContextUtil.getAttrColor(Context, int)` & `(Context, int, int)`; `COUIThemeOverlay.applyThemeOverlays(Context)`; `QsColorUtil` / `StdQSResPool` |
| **Override framework/app `dimen` or `color` XML** | Hook `Resources.getColor(int, Theme)`, `Resources.getDimension(int)`, `Resources.getDimensionPixelSize(int)`, `TypedArray.getColor(int, int)` — check cached `resId -> name` + `Configuration.uiMode` (preserve night mode!) and use `Invoker.Type.ORIGIN` if delegating | Useful for `oplus` (`0x0c`) runtime `getIdentifier(..., "oplus")` lookups (e.g., `oplus_toast_bg_radius`, `oplus_alert_dialog_bg_radius`) and `android` (`0x01`) `status_bar_height` / `navigation_bar_height` |
| **Modify XML layout attributes** | Hook `LayoutInflater.inflate(...)`, `View.onFinishInflate()`, or `ViewGroup.addView(...)` and adjust `LayoutParams`, padding, visibility, or child styling on the inflated view tree | `status_bar.xml` (`PhoneStatusBarViewExImpl`), `super_notification_shade.xml`, `settings_homepage_container_oplus.xml`, `oplus_task` |
| **Modify card corners & blur** | Hook smooth-corner / outline providers & blur controllers directly rather than XML `<corners>` | `COUICardListSelectedItemLayout.setRadius`, `RoundCornerUtil.getRoundCornerForOS17`, `OplusExpandableOutlineViewExImpl.getRoundedRectPath`, `ViewBlurProxy`, `OplusBlurManager` |
| **Modify Preference lists** | Hook `Preference.onBindViewHolder(PreferenceViewHolder)` or `COUICardListHelper.setItemCardBackground(View, int)` after `super` bind | `SettingsBaseFragment`, `COUIPreference`, `BatteryLevelViewPreference`, `NotificationTypeSelectionPreference` |

### Fast, Allocation-Light `Resources` Hook Pattern

Avoid calling `getResourceEntryName(id)` on every frame if hooking `Resources` getters—cache observed IDs per package/process and check `Configuration.uiMode` for light vs night:

```kotlin
private val idNameCache = ConcurrentHashMap<Int, String>()

fun hookDimensionPixelSize(resClass: Class<*>) {
    val method = resClass.getDeclaredMethod("getDimensionPixelSize", Int::class.javaPrimitiveType)
    hook(method).intercept { chain ->
        val res = chain.thisObject as Resources
        val id = chain.getArg(0) as Int
        val name = idNameCache.computeIfAbsent(id) {
            runCatching { res.getResourceEntryName(it) }.getOrDefault("")
        }
        if (name == "notification_corner_radius") {
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 20f, res.displayMetrics).toInt()
        } else {
            chain.proceed()
        }
    }
}
```
