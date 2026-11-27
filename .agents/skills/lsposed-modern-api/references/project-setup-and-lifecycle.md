# Project Setup, `META-INF/xposed/`, R8 Rules & Lifecycle

Complete scaffolding and lifecycle guide for **LibXposed API 101 / 102+** (`io.github.libxposed:api:102.0.0` & `io.github.libxposed:service:102.0.1`).

---

## 1. Gradle Configuration

### `settings.gradle.kts`
```kotlin
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Optional: only needed if you locally build & publish libxposed/helper
        mavenLocal()
    }
}
```

### `app/build.gradle.kts`
```kotlin
dependencies {
    // Compile-only: provided at runtime by LSPosed / libxposed framework
    compileOnly("io.github.libxposed:api:102.0.0")

    // Bundled in your APK for module UI <-> framework IPC (RemotePreferences, dynamic scope)
    implementation("io.github.libxposed:service:102.0.1")
}
```

> **AndroidManifest.xml**: Modern modules do **not** declare `xposedmodule`, `xposedminversion`, `xposedscope`, or `xposeddescription` `<meta-data>` tags. Keep a standard Android manifest (`android:label`, `android:description`, and your settings Activity if your module has a UI).

---

## 2. `META-INF/xposed/` Configuration Layout

Place all module descriptors under `app/src/main/resources/META-INF/xposed/`:

```text
app/src/main/resources/META-INF/xposed/
├── java_init.list     # Required: XposedModule entry class FQCN(s)
├── module.prop        # Required: API versions, scope mode, hot-reload & exception defaults
├── scope.list         # Recommended: target package names, one per line
└── native_init.list   # Optional: native .so library names if using native hooks
```

### `java_init.list`
```text
com.example.cosmod.CosUiModule
```

### `module.prop`
```properties
minApiVersion=101
targetApiVersion=102
staticScope=false
autoHotReload=true
exceptionMode=PROTECTIVE
```

| Key | Required | Notes |
| --- | --- | --- |
| `minApiVersion` | Yes | Minimum supported libxposed API level (`101` or `102`; module refuses to load on older frameworks) |
| `targetApiVersion` | Yes | Compiled/tested libxposed API level (`102`) |
| `staticScope` | No | `true` locks users to `scope.list` only; `false` allows manager/dynamic scope adjustments |
| `autoHotReload` | No (API 102+) | `true` enables automatic hot-reload on module update when `onHotReloading()` returns `true` |
| `exceptionMode` | No | Default exception behavior (`PROTECTIVE` catches/logs hook exceptions safely; `PASSTHROUGH` rethrows for debugging) |

### `scope.list` (Example ColorOS UI Scope)
```text
com.android.systemui
com.android.settings
com.android.launcher
com.oplus.battery
com.oplus.eyeprotect
com.oplus.notificationmanager
com.oplus.securitypermission
com.oplus.wirelesssettings
```

---

## 3. Mandatory R8 / ProGuard Rules (`proguard-rules.pro`)

Because the framework discovers your entry class by reading `META-INF/xposed/java_init.list` and instantiating its public no-arg constructor reflectively, R8 will strip or break your module without these rules:

```proguard
-dontwarn io.github.libxposed.annotation.**
-keepattributes RuntimeVisibleAnnotations
-adaptresourcefilenames META-INF/xposed/*
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
```

> If your module also runs on API 100 compatibility layers or keeps non-obfuscated entry names for debugging, omit `allowobfuscation` from the `XposedModule` rule.

---

## 4. `XposedModule` Lifecycle Callbacks

Extend `io.github.libxposed.api.XposedModule` with a **public no-arg constructor**. The framework injects `XposedInterface` via `attachFramework(...)` automatically—never touch `hook(...)`, `log(...)`, or `getRemotePreferences(...)` inside `init` or the constructor.

| Callback | Parameter Type | When Invoked & Recommended Use |
| --- | --- | --- |
| `onModuleLoaded(param)` | `ModuleLoadedParam` | First callback in a newly injected process. Inspect `param.isSystemServer` and `param.processName` to store process state or filter out background processes early (e.g., skip `:background` or `com.oplus.athena`). |
| `onSystemServerStarting(param)` | `SystemServerStartingParam` | Called once when `system_server` boots. Use for framework/WMS/AMS server-side hooks. |
| `onPackageLoaded(param)` | `PackageLoadedParam` *(API 29+)* | Called when a package's default `ClassLoader` (`param.defaultClassLoader`) is ready **before** `AppComponentFactory` instantiation. Use for early startup/component-factory hooks. |
| `onPackageReady(param)` | `PackageReadyParam` | Called after the app's main `ClassLoader` (`param.classLoader`) and `AppComponentFactory` (`param.appComponentFactory`) are fully initialized. **Default choice for UI, Activity, Fragment, View, and COUI hooks.** |
| `onHotReloading(param)` | `HotReloadingParam` *(API 102+)* | Called on the **old** module instance right before a hot reload. Save transient state (`param.setSavedInstanceState(...)`) and return `true` to approve reload. |
| `onHotReloaded(param)` | `HotReloadedParam` *(API 102+)* | Called on the **new** module instance after reload completes. Restore state (`param.getSavedInstanceState()`) and swap hooks atomically via `HookHandle.replaceHook(...)`. |

### Lifecycle Skeleton (Kotlin)

```kotlin
package com.example.cosmod

import android.util.Log
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.*

class CosUiModule : XposedModule() {

    private lateinit var processName: String
    private var isSystemServer = false

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        processName = param.processName
        isSystemServer = param.isSystemServer
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage) return

        when (param.packageName) {
            "com.android.systemui" -> {
                if (processName == "com.android.systemui") {
                    hookSystemUi(param.classLoader)
                }
            }
            "com.oplus.battery" -> {
                // Critical: Battery UI activities run in :ui, while GTModeTile runs in com.oplus.athena
                if (processName == "com.oplus.battery:ui") {
                    hookBatteryUi(param.classLoader)
                }
            }
        }
    }

    private fun hookSystemUi(cl: ClassLoader) {
        log(Log.INFO, "CosUiModule", "SystemUI ready in $processName")
    }

    private fun hookBatteryUi(cl: ClassLoader) {
        log(Log.INFO, "CosUiModule", "Battery :ui ready")
    }
}
```

---

## 5. API 102 Hot Reloading Pattern

With `autoHotReload=true` in `module.prop`, modules can update active hooks inside a running process (such as `com.android.settings` or `com.android.systemui`) without restarting the host process:

1. Assign deterministic IDs when registering hooks using `.setId(...)` on `HookBuilder`.
2. In `onHotReloading(param)`, persist any state needed by the new code generation and return `true`.
3. In `onHotReloaded(param)`, restore saved state and iterate `param.oldHookHandles` to atomically swap the hooker via `oldHook.replaceHook(newHooker)` instead of calling `unhook()` + `hook()` (which could leave gaps or duplicate callbacks).

```kotlin
override fun onHotReloading(param: HotReloadingParam): Boolean {
    param.savedInstanceState = currentConfigSnapshot()
    return true
}

override fun onHotReloaded(param: HotReloadedParam) {
    val restored = param.savedInstanceState
    applyConfigSnapshot(restored)

    for (oldHandle in param.oldHookHandles) {
        oldHandle.replaceHook { chain ->
            // Updated interception logic for the new module generation
            chain.proceed()
        }
    }
}
```
