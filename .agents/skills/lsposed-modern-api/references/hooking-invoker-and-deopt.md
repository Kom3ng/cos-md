# Method Hooking, `Chain`, `Invoker`, `deoptimize` & R8 Reflection

Core runtime hooking mechanics in `io.github.libxposed.api.XposedInterface` (API 101 / 102+).

---

## 1. `HookBuilder`, `Hooker` & `Chain` Interception

Unlike legacy `XC_MethodHook` (separate `before`/`after` callbacks) or API 100's `@BeforeInvocation`/`@AfterInvocation` annotations, API 101/102 uses a fluent **`HookBuilder`** and an **OkHttp-style `Chain` interceptor**.

### `HookBuilder` Options

Calling `hook(Executable)` on `XposedModule` (which implements `XposedInterface`) returns a `HookBuilder`:

| Method | Purpose | Values / Notes |
| --- | --- | --- |
| `.setPriority(int)` | Execution order when multiple hooks target the same method | `XposedInterface.PRIORITY_DEFAULT`, `PRIORITY_HIGHEST`, `PRIORITY_LOWEST` (higher runs earlier in chain) |
| `.setExceptionMode(ExceptionMode)` | Per-hook exception policy | `ExceptionMode.DEFAULT` (uses `module.prop`), `PROTECTIVE` (catch & log, safe fallback), `PASSTHROUGH` (rethrow for debugging) |
| `.setId(...)` | Unique hook identifier *(API 102+)* | Enables tracking and atomic replacement via `HookHandle.replaceHook` during hot reload |
| `.intercept(Hooker)` | Finalizes hook registration | Returns `XposedInterface.HookHandle` (`unhook()`, `replaceHook(Hooker)`) |

### `Chain` Interface Methods

Inside `.intercept { chain -> ... }`:

| Method | Return / Behavior |
| --- | --- |
| `chain.executable` (`getExecutable()`) | `java.lang.reflect.Executable` (`Method` or `Constructor<?>`) being invoked |
| `chain.thisObject` (`getThisObject()`) | Receiver instance (`null` for `static` methods or constructors before object init) |
| `chain.args` (`getArgs()`) | **Immutable `List<Object>`** of call arguments |
| `chain.getArg(int index)` | Reads argument at `index` directly |
| `chain.proceed()` | Invokes next interceptor in chain or original method with current `thisObject` and args |
| `chain.proceed(Object[] args)` | Proceeds with a replaced arguments array |
| `chain.proceedWith(Object thisObj)` | Proceeds with a replaced receiver `thisObject` |
| `chain.proceedWith(Object thisObj, Object[] args)` | Proceeds with both receiver and arguments replaced |

---

## 2. Common Interception Recipes (Kotlin)

### A. Mutate Arguments & Transform Return Value
```kotlin
val method = targetClass.getDeclaredMethod("getAttrColor", Context::class.java, Int::class.javaPrimitiveType)

val handle: HookHandle = hook(method)
    .setPriority(PRIORITY_DEFAULT)
    .setExceptionMode(ExceptionMode.PROTECTIVE)
    .intercept { chain ->
        val ctx = chain.getArg(0) as Context
        val attrId = chain.getArg(1) as Int

        // chain.args is immutable -> copy to array before mutating if needed
        val args = chain.args.toTypedArray()
        val originalResult = chain.proceed(args) as Int

        if (shouldOverrideAttr(ctx, attrId)) customColor else originalResult
    }
```

### B. Short-Circuit / Replace Method Body Completely
Skip `chain.proceed()` and return your value directly (for `void` methods, return `null`):
```kotlin
hook(isRejectThemeMethod).intercept { _ ->
    false // Bypass original method completely
}
```

### C. Observe or Mutate Inside Constructor Hooks
```kotlin
val ctor = targetClass.getDeclaredConstructor(Context::class.java, AttributeSet::class.java)
hook(ctor).intercept { chain ->
    val result = chain.proceed() // Runs original constructor first
    val view = chain.thisObject as View
    view.outlineProvider = customOutlineProvider
    result
}
```

### D. Dynamic Unhook
```kotlin
handle.unhook()
```

---

## 3. `Invoker` System (Calling Private / Super / Unhooked Methods)

`XposedHelpers` does not exist in modern `libxposed`. Use `getInvoker(Method)` or `getInvoker(Constructor<T>)` to invoke non-public targets without `setAccessible(true)` and with full control over hook re-entrancy.

### `Invoker.Type` Modes

| Type | Behavior |
| --- | --- |
| `Invoker.Type.ORIGIN` | **Bypasses all active hooks** and executes the raw original method/constructor directly (critical to avoid infinite recursion if calling the hooked method from helper code) |
| `Invoker.Type.Chain.FULL` | Executes the full hook chain (default) |
| `Invoker.Type.Chain(maxPriority)` | Executes only hooks whose priority is strictly below `maxPriority` |

### `MethodInvoker` & `CtorInvoker` Examples

```kotlin
// 1. Bypass hooks to invoke original private method
val method = targetClass.getDeclaredMethod("updateRadius", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
val invoker = getInvoker(method).setType(Invoker.Type.ORIGIN)
invoker.invoke(targetInstance, 24f, 24f)

// 2. Invoke parent/super implementation bypassing virtual override
invoker.invokeSpecial(targetInstance, 24f, 24f)

// 3. Instantiate via private constructor
val ctor = targetClass.getDeclaredConstructor(Context::class.java)
val ctorInvoker = getInvoker(ctor)
val instance = ctorInvoker.newInstance(context)

// 4. Create subclass instance running ONLY parent constructor
val subInstance = ctorInvoker.newInstanceSpecial(SubClass::class.java, context)
```

---

## 4. ART Inlining & `deoptimize(Executable)`

Modern ART aggressively inlines small, private, `final`, or hot methods during AOT/JIT compilation—especially inside `system_server`, SystemUI, and Launcher. When a caller inlines a target method, hooks installed on that target method may **never fire**.

**Fix**: Call `deoptimize(executable)` on the target method (and/or the known caller method):

```kotlin
if (!deoptimize(targetMethod)) {
    log(Log.WARN, "CosUiModule", "Failed to deoptimize ${targetMethod.name}")
}
```

---

## 5. Replacing `XposedHelpers` & Resolving R8-Minified ColorOS Targets

1. **Standard Reflection Helpers**: Write small Kotlin extension wrappers around `Class.forName(name, false, classLoader)`, `getDeclaredMethod`, `getDeclaredField`, and `getInvoker(...)`.
2. **DEX Parsing (`parseDex` / `DexParser`)**: LibXposed exposes DEX inspection utilities (`parseDex` / `DexParser`) when you need lightweight runtime inspection without loading classes prematurely.
3. **Handling R8-Obfuscated ColorOS APKs**:
   - As documented in [coloros-ui-reference](../../coloros-ui-reference/SKILL.md), `com.android.settings`, `com.android.systemui`, `com.oplus.notificationmanager`, and most of `com.oplus.wirelesssettings` keep readable `com.coui.*` / `com.oplus.*` names, whereas `com.android.launcher`, `com.oplus.battery`, `com.oplus.eyeprotect`, and `com.oplus.securitypermission` R8-minify helper/fragment classes (e.g., `DeviceProfile` `j4.*`, `PowerConsumptionFragment` `i9.k0`, `ProtectEyesFragment` `e8.w`).
   - Pair `libxposed` with **DexKit** at startup/cache time—anchoring on preserved `TAG` log strings, Kotlin `@Metadata`, or resolved `R.*` resource IDs—and optionally use **KavaRef** / **YukiHook** (`yukihook-runtime-libxposed`) for fluent Kotlin reflection.
