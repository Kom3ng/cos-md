package moe.okay.cosmd.hooks

import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.ExceptionMode
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

internal const val MODULE_TAG = "CosM3E"

internal fun ClassLoader.findClassOrNull(name: String): Class<*>? =
    runCatching { Class.forName(name, false, this) }.getOrNull()

internal fun Class<*>.findMethodOrNull(
    name: String,
    vararg parameterTypes: Class<*>
): Method? {
    var current: Class<*>? = this
    while (current != null) {
        try {
            return current.getDeclaredMethod(name, *parameterTypes).apply { isAccessible = true }
        } catch (_: NoSuchMethodException) {
            current = current.superclass
        }
    }
    return null
}

internal fun Class<*>.findAllMethodsNamed(
    name: String,
    includeSuperclasses: Boolean = false
): List<Method> {
    if (!includeSuperclasses) {
        return declaredMethods
            .filter { it.name == name }
            .onEach { it.isAccessible = true }
    }
    val results = ArrayList<Method>()
    var current: Class<*>? = this
    while (current != null && current != Any::class.java) {
        current.declaredMethods
            .filter { it.name == name }
            .forEach { method ->
                method.isAccessible = true
                results.add(method)
            }
        current = current.superclass
    }
    return results
}

internal fun Class<*>.findConstructorOrNull(vararg parameterTypes: Class<*>): Constructor<*>? =
    runCatching {
        getDeclaredConstructor(*parameterTypes).apply { isAccessible = true }
    }.getOrNull()

internal fun Class<*>.findFieldOrNull(name: String): Field? {
    var current: Class<*>? = this
    while (current != null) {
        try {
            return current.getDeclaredField(name).apply { isAccessible = true }
        } catch (_: NoSuchFieldException) {
            current = current.superclass
        }
    }
    return null
}

@Suppress("UNCHECKED_CAST")
internal fun <T> Any.getFieldValue(name: String): T? {
    val field = javaClass.findFieldOrNull(name) ?: return null
    return runCatching { field.get(this) as? T }.getOrNull()
}

internal fun Any.setFieldValue(name: String, value: Any?): Boolean {
    val field = javaClass.findFieldOrNull(name) ?: return false
    return runCatching {
        field.set(this, value)
        true
    }.getOrDefault(false)
}

/**
 * Coordinates hook registration, deterministic IDs for API 102 hot reload, and ART deoptimization.
 */
class HookRegistry(private val module: XposedModule) {
    private val handles = ConcurrentHashMap<String, HookHandle>()
    private val hookers = ConcurrentHashMap<String, XposedInterface.Hooker>()

    fun register(
        id: String,
        executable: Executable?,
        deoptimizeTarget: Boolean = false,
        priority: Int = XposedInterface.PRIORITY_DEFAULT,
        hooker: XposedInterface.Hooker
    ): HookHandle? {
        if (executable == null) {
            module.log(Log.WARN, MODULE_TAG, "Skipping missing executable for hook [$id]")
            return null
        }
        if (deoptimizeTarget) {
            runCatching { module.deoptimize(executable) }
                .onFailure { module.log(Log.WARN, MODULE_TAG, "Deoptimize failed for [$id]", it) }
        }
        hookers[id] = hooker
        val handle = module.hook(executable)
            .setId(id)
            .setPriority(priority)
            .setExceptionMode(ExceptionMode.PROTECTIVE)
            .intercept(hooker)
        handles[id] = handle
        return handle
    }

    fun registerAll(
        idPrefix: String,
        executables: List<Executable>,
        deoptimizeTarget: Boolean = false,
        priority: Int = XposedInterface.PRIORITY_DEFAULT,
        hooker: XposedInterface.Hooker
    ) {
        executables.forEachIndexed { index, executable ->
            register("$idPrefix#$index", executable, deoptimizeTarget, priority, hooker)
        }
    }

    fun rebindHotReloadHandles(oldHandles: List<HookHandle>) {
        // Atomically replace surviving hook handles from the previous module generation by exact ID.
        for (oldHandle in oldHandles) {
            val matching = oldHandle.id?.let { hookers[it] }
            if (matching != null) {
                runCatching { oldHandle.replaceHook(matching) }
            }
        }
    }

    fun logInfo(message: String) {
        module.log(Log.INFO, MODULE_TAG, message)
    }

    fun logWarn(message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            module.log(Log.WARN, MODULE_TAG, message, throwable)
        } else {
            module.log(Log.WARN, MODULE_TAG, message)
        }
    }

    fun <T> callOrigin(method: Method, receiver: Any?, vararg args: Any?): T? {
        @Suppress("UNCHECKED_CAST")
        return module.getInvoker(method)
            .setType(XposedInterface.Invoker.Type.ORIGIN)
            .invoke(receiver, *args) as? T
    }
}
