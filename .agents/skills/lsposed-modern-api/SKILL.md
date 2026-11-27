---
name: lsposed-modern-api
description: >-
  Guides module architecture, Gradle setup, method hooking, Invoker usage, ART
  deoptimization, hot reloading, XposedService remote preferences, and UI
  hooking without removed XResources using the latest modern LSPosed / libxposed
  API (101/102, io.github.libxposed:api:102.0.0 and service:102.0.1). Use when
  creating, migrating, debugging, or writing Xposed/LSPosed modules for modern
  Android or ColorOS UI modding.
---

# Modern LSPosed / LibXposed API Guide (API 101 / 102+)

Concise, production-oriented reference for the modern type-safe **LibXposed API** (`io.github.libxposed`) used by current LSPosed builds, replacing legacy API 82 (`XposedBridge`) and bridging cleanly to ColorOS UI hooking in [coloros-ui-reference](../coloros-ui-reference/SKILL.md).

> **Progressive Disclosure**: Load only the reference file matching your current task.

---

## 1. Maven Artifacts & Ecosystem

| Artifact / Tool | Gradle Declaration | Role |
| --- | --- | --- |
| **Core Module API** | `compileOnly("io.github.libxposed:api:102.0.0")` | `XposedModule`, `XposedInterface`, `HookBuilder`, `Chain`, `Invoker`, `deoptimize` (Maven Central) |
| **Framework Service IPC** | `implementation("io.github.libxposed:service:102.0.1")` | `XposedService`, `XposedServiceHelper`, `RemotePreferences`, remote files, dynamic scope (Maven Central) |
| **Helper Extensions** *(optional)* | `io.github.libxposed:helper` / `helper-ktx` | Often requires cloning `libxposed/helper` and publishing to `mavenLocal()` |
| **Kotlin DSL / Reflection** *(optional)* | `YukiHook` 1.5+ (`yukihook-runtime-libxposed`), `KavaRef`, `DexKit` | Kotlin-first reflection replacement & fast DEX signature lookup for R8-minified targets |

---

## 2. API Generation Comparison (Migration Matrix)

| Capability | Legacy API 82 (`XposedBridge`) | Early Modern API 100 | Current Modern API 101 / 102 |
| --- | --- | --- | --- |
| **Entry & Metadata** | `assets/xposed_init` + `AndroidManifest` `<meta-data>` | `META-INF/xposed/` (`java_init.list`, `module.prop`, `scope.list`) | Same `META-INF/xposed/` layout; API 102 adds `autoHotReload=true` in `module.prop` |
| **Module Base & Ctor** | `IXposedHookLoadPackage` | `XposedModule(XposedInterface, ModuleLoadedParam)` (2-arg ctor) | **`XposedModule()` no-arg ctor**; framework auto-attaches before `onModuleLoaded` |
| **Lifecycle Callbacks** | `handleLoadPackage(LoadPackageParam)` | `onModuleLoaded`, `onPackageLoaded`, `onSystemServerStarting` | Adds **`onPackageReady(PackageReadyParam)`** (`getClassLoader()` ready) + **API 102 `onHotReloading` / `onHotReloaded`** |
| **Hooking Paradigm** | `XC_MethodHook` (`beforeHookedMethod` / `afterHookedMethod`) | `@XposedHooker` + `@BeforeInvocation` / `@AfterInvocation` | **OkHttp-style `hook(Executable)` -> `HookBuilder` -> `.intercept(chain -> ...)`** + `Chain.proceed(...)` |
| **Reflection Helpers** | `XposedHelpers` | Removed | Removed — use Java/Kotlin reflection, `Invoker`, `KavaRef`, or `DexKit` |
| **Resource Hooks** | `XResources` / `IXposedHookInitPackageResources` | **Permanently removed** | **Permanently removed** — hook Java/View/Theme/COUI methods + use `getModuleApplicationInfo()` |
| **Cross-Process Prefs** | `XSharedPreferences` (world-readable file hacks) | `XposedService` `RemotePreferences` | `service:102.0.1` `getRemotePreferences()` + `openRemoteFile()` + Direct-Boot `XposedProvider` |
| **Hot Reload** | Reboot / force-stop target | Not supported | **API 102**: `HookBuilder.setId(...)` + `HookHandle.replaceHook(...)` in `onHotReloaded` |

---

## 3. Reference Documents

| Topic | Read |
| --- | --- |
| Gradle setup, `META-INF/xposed/*`, R8 rules, `XposedModule` lifecycle, API 102 hot reload | [project-setup-and-lifecycle.md](./references/project-setup-and-lifecycle.md) |
| `HookBuilder`, `Chain` interception recipes, `Invoker`, `deoptimize`, replacing `XposedHelpers` & R8/DexKit | [hooking-invoker-and-deopt.md](./references/hooking-invoker-and-deopt.md) |
| `XposedService` IPC, `RemotePreferences`, remote files, and UI/ColorOS hooking without `XResources` | [service-prefs-and-ui-hooking.md](./references/service-prefs-and-ui-hooking.md) |

---

## 4. Non-Negotiable Rules Checklist

1. **No framework calls in the constructor**: Keep your `XposedModule` constructor empty (no-arg). Defer all initialization, logging, and hooking to `onModuleLoaded`, `onSystemServerStarting`, `onPackageLoaded`, or `onPackageReady`.
2. **Do not mix API 100 and API 101/102 patterns**: API 101+ dropped `@BeforeInvocation`/`@AfterInvocation` annotations and the 2-arg `XposedModule` constructor in favor of the no-arg `XposedModule()` + `hook(...).intercept(chain -> ...)`. Newer LSPosed builds drop API 100 support.
3. **Copy `chain.getArgs()` before mutating**: `Chain.getArgs()` returns an **immutable `List<Object>`**. Convert with `chain.getArgs().toArray()`, mutate elements, and pass into `chain.proceed(args)`.
4. **Filter `getProcessName()` for multi-process targets**: Scope entries match packages, not processes. In ColorOS, check `ModuleLoadedParam.getProcessName()` (e.g., `com.oplus.battery:ui` vs `com.oplus.athena`, `com.oplus.notificationmanager:ui` vs main process).
5. **Deoptimize inlined ART methods**: When hooking small/private system methods (e.g., inside `system_server` or SystemUI), call `deoptimize(executable)` if ART AOT/JIT inlining bypasses your hook.
6. **Protect `META-INF/xposed/` under R8**: Always keep `-adaptresourcefilecontents META-INF/xposed/java_init.list` and keep the public no-arg constructor of `XposedModule` subclasses.
7. **Never use removed `XResources`**: Mod UI by hooking `COUIContextUtil`, `COUIThemeOverlay`, `Resources`/`TypedArray` getters, `LayoutInflater`, `View.onFinishInflate`, or `Preference.onBindViewHolder` instead.
