package moe.okay.cosmd.hooks

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens
import java.lang.reflect.Method

/**
 * Transforms `com.oplus.wirelesssettings` inline detail views rendered inside ColorOS 17
 * Control Center WLAN and Bluetooth secondary dialogs into Material 3 Expressive segmented cards.
 *
 * Strictly zero `androidx.*` imports to avoid cross-ClassLoader ClassNotFoundException.
 */
object WirelessInlineDetailHook {

    private var cachedPositionMethod: Method? = null
    private var positionMethodSearched = false

    fun install(registry: HookRegistry, cl: ClassLoader) {
        hookWifiTileEntries(registry, cl)
        hookBluetoothTileEntries(registry, cl)
        hookDeviceTileEntries(registry, cl)
        hookCategoryHeaders(registry, cl)
        hookEmptyStateText(registry, cl)
        registry.logInfo("WirelessInlineDetailHook installed")
    }

    private fun resolveScheme(configObj: Any?, itemView: View): M3ColorScheme {
        val sysUiCtx = configObj?.getFieldValue<Context>("a") ?: itemView.context
        return M3ColorScheme.from(sysUiCtx)
    }

    private fun isThemeOverrideEnabled(configObj: Any?): Boolean =
        configObj?.getFieldValue<Boolean>("b") ?: true

    private fun resolvePositionInGroup(cl: ClassLoader, pref: Any): Int {
        if (!positionMethodSearched) {
            positionMethodSearched = true
            val helperCls = cl.findClassOrNull("com.coui.appcompat.cardlist.COUICardListHelper")
            cachedPositionMethod = helperCls?.declaredMethods?.firstOrNull { m ->
                m.name == "getPositionInGroup" &&
                    m.parameterTypes.size == 1 &&
                    m.parameterTypes[0].isAssignableFrom(pref.javaClass)
            }?.apply { isAccessible = true }
        }
        return runCatching { cachedPositionMethod?.invoke(null, pref) as? Int }.getOrNull() ?: 4
    }

    private fun stylePreferenceCardText(
        itemView: View,
        isActive: Boolean,
        cfg: ModuleConfig,
        scheme: M3ColorScheme
    ) {
        val titleCol = if (isActive) scheme.onPrimaryContainer else scheme.onSurface
        val summaryCol = if (isActive) {
            M3ExpressiveTokens.withAlpha(scheme.onPrimaryContainer, 0.80f)
        } else {
            scheme.onSurfaceVariant
        }

        itemView.findViewById<TextView>(android.R.id.title)?.let { tv ->
            tv.setTextColor(titleCol)
            if (cfg.enableEmphasizedType) {
                tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = isActive)
            }
        }
        itemView.findViewById<TextView>(android.R.id.summary)?.setTextColor(summaryCol)
    }

    private fun hookWifiTileEntries(registry: HookRegistry, cl: ClassLoader) {
        val cls = cl.findClassOrNull("com.oplus.wirelesssettings.wifi.tile.OplusWifiTileEntryPreference")
            ?: return

        registry.register("ws_wifi_no_divider", cls.findMethodOrNull("drawDivider")) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableControlCenter) false else chain.proceed()
        }

        registry.registerAll("ws_wifi_bind", cls.findAllMethodsNamed("onBindViewHolder")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableControlCenter) return@registerAll res
            val pref = chain.thisObject ?: return@registerAll res
            val holder = chain.getArg(0) ?: return@registerAll res
            val itemView = holder.getFieldValue<View>("itemView") ?: return@registerAll res
            val configObj = pref.getFieldValue<Any>("a0")
            if (!isThemeOverrideEnabled(configObj)) return@registerAll res

            val wifiEntry = pref.getFieldValue<Any>("a")
            val connectedState = runCatching {
                wifiEntry?.javaClass?.findMethodOrNull("getConnectedState")?.invoke(wifiEntry) as? Int
            }.getOrNull() ?: 0
            val isConnected = connectedState == 2

            val scheme = resolveScheme(configObj, itemView)
            val pos = resolvePositionInGroup(cl, pref)
            M3DetailStyleHelper.styleSegmentedListCard(itemView, pos, isConnected, cfg, scheme, applyMargins = true)
            stylePreferenceCardText(itemView, isConnected, cfg, scheme)

            val resObj = itemView.resources
            val pkg = itemView.context.packageName

            val signalId = resObj.getIdentifier("signal", "id", pkg)
            if (signalId != 0) {
                itemView.findViewById<ImageView>(signalId)?.imageTintList = ColorStateList.valueOf(
                    if (isConnected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                )
            }

            val freqId = resObj.getIdentifier("tv_frequency", "id", pkg)
            if (freqId != 0) {
                itemView.findViewById<TextView>(freqId)?.let { badge ->
                    if (badge.visibility == View.VISIBLE) {
                        M3DetailStyleHelper.styleBadgePill(badge, scheme, onActiveCard = isConnected)
                    }
                }
            }
            res
        }
    }

    private fun hookBluetoothTileEntries(registry: HookRegistry, cl: ClassLoader) {
        val cls = cl.findClassOrNull("com.oplus.wirelesssettings.bluetooth.BluetoothTileDevicePreference")
            ?: return

        registry.register("ws_bt_no_divider", cls.findMethodOrNull("drawDivider")) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableControlCenter) false else chain.proceed()
        }

        registry.registerAll("ws_bt_bind", cls.findAllMethodsNamed("onBindViewHolder")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableControlCenter) return@registerAll res
            val pref = chain.thisObject ?: return@registerAll res
            val holder = chain.getArg(0) ?: return@registerAll res
            val itemView = holder.getFieldValue<View>("itemView") ?: return@registerAll res
            val configObj = pref.getFieldValue<Any>("a")
            if (!isThemeOverrideEnabled(configObj)) return@registerAll res

            val cachedDevice = pref.getFieldValue<Any>("b")
            val isConnected = runCatching {
                val direct = cachedDevice?.javaClass?.findMethodOrNull("isConnected")?.invoke(cachedDevice) as? Boolean
                val member = cachedDevice?.javaClass?.findMethodOrNull("isMemberConnected")?.invoke(cachedDevice) as? Boolean
                (direct == true) || (member == true)
            }.getOrDefault(false)

            val scheme = resolveScheme(configObj, itemView)
            val pos = resolvePositionInGroup(cl, pref)
            M3DetailStyleHelper.styleSegmentedListCard(itemView, pos, isConnected, cfg, scheme, applyMargins = true)
            stylePreferenceCardText(itemView, isConnected, cfg, scheme)

            val iconCol = if (isConnected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
            itemView.findViewById<ImageView>(android.R.id.icon)?.imageTintList = ColorStateList.valueOf(iconCol)

            val resObj = itemView.resources
            val pkg = itemView.context.packageName

            val assignId = resObj.getIdentifier("assignment", "id", pkg)
            if (assignId != 0) {
                itemView.findViewById<TextView>(assignId)?.setTextColor(
                    if (isConnected) M3ExpressiveTokens.withAlpha(scheme.onPrimaryContainer, 0.85f)
                    else scheme.onSurfaceVariant
                )
            }

            val codecId = resObj.getIdentifier("tv_codec", "id", pkg)
            if (codecId != 0) {
                itemView.findViewById<TextView>(codecId)?.let { badge ->
                    if (badge.visibility == View.VISIBLE) {
                        M3DetailStyleHelper.styleBadgePill(badge, scheme, onActiveCard = isConnected)
                    }
                }
            }

            val disconnectId = resObj.getIdentifier("device_disconnect", "id", pkg)
            val disconnectBtn = (if (disconnectId != 0) itemView.findViewById<ImageView>(disconnectId) else null)
                ?: pref.getFieldValue<ImageView>("y")
            disconnectBtn?.let { btn ->
                if (btn.visibility == View.VISIBLE) {
                    M3DetailStyleHelper.styleTonalIconButton(btn, cfg, scheme, onActiveCard = isConnected)
                }
            }
            res
        }
    }

    private fun hookDeviceTileEntries(registry: HookRegistry, cl: ClassLoader) {
        val cls = cl.findClassOrNull("com.oplus.wirelesssettings.widget.OplusDeviceTileEntryPreference")
            ?: return

        registry.register("ws_dev_no_divider", cls.findMethodOrNull("drawDivider")) { chain ->
            val cfg = ModuleConfig.current
            if (cfg.enabled && cfg.enableControlCenter) false else chain.proceed()
        }

        registry.registerAll("ws_dev_bind", cls.findAllMethodsNamed("onBindViewHolder")) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableControlCenter) return@registerAll res
            val pref = chain.thisObject ?: return@registerAll res
            val holder = chain.getArg(0) ?: return@registerAll res
            val itemView = holder.getFieldValue<View>("itemView") ?: return@registerAll res
            val configObj = pref.getFieldValue<Any>("y")
            if (!isThemeOverrideEnabled(configObj)) return@registerAll res

            val resObj = itemView.resources
            val pkg = itemView.context.packageName
            val disconnectId = resObj.getIdentifier("device_disconnect", "id", pkg)
            val disconnectBtn = if (disconnectId != 0) itemView.findViewById<ImageView>(disconnectId) else null
            val isActive = disconnectBtn?.visibility == View.VISIBLE

            val scheme = resolveScheme(configObj, itemView)
            val pos = resolvePositionInGroup(cl, pref)
            M3DetailStyleHelper.styleSegmentedListCard(itemView, pos, isActive, cfg, scheme, applyMargins = true)
            stylePreferenceCardText(itemView, isActive, cfg, scheme)

            val signalId = resObj.getIdentifier("signal", "id", pkg)
            if (signalId != 0) {
                itemView.findViewById<ImageView>(signalId)?.imageTintList = ColorStateList.valueOf(
                    if (isActive) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                )
            }
            val freqId = resObj.getIdentifier("tv_frequency", "id", pkg)
            if (freqId != 0) {
                itemView.findViewById<TextView>(freqId)?.let { badge ->
                    if (badge.visibility == View.VISIBLE) {
                        M3DetailStyleHelper.styleBadgePill(badge, scheme, onActiveCard = isActive)
                    }
                }
            }
            disconnectBtn?.let { btn ->
                if (btn.visibility == View.VISIBLE) {
                    M3DetailStyleHelper.styleTonalIconButton(btn, cfg, scheme, onActiveCard = isActive)
                }
            }
            res
        }
    }

    private fun hookCategoryHeaders(registry: HookRegistry, cl: ClassLoader) {
        val catNames = arrayOf(
            "com.oplus.wirelesssettings.utils.SysUiInlineViewThemeAdapter\$SysUiInlinePreferenceCategory" to "a",
            "com.oplus.wirelesssettings.utils.SysUiInlineViewThemeAdapter\$SysUiInlineProgressCategory" to "T"
        )
        for ((idx, pair) in catNames.withIndex()) {
            val cls = cl.findClassOrNull(pair.first) ?: continue
            val cfgField = pair.second
            registry.registerAll("ws_cat_bind_$idx", cls.findAllMethodsNamed("onBindViewHolder")) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                if (!cfg.enabled || !cfg.enableControlCenter) return@registerAll res
                val pref = chain.thisObject ?: return@registerAll res
                val holder = chain.getArg(0) ?: return@registerAll res
                val itemView = holder.getFieldValue<View>("itemView") ?: return@registerAll res
                val configObj = pref.getFieldValue<Any>(cfgField)
                if (!isThemeOverrideEnabled(configObj)) return@registerAll res

                val scheme = resolveScheme(configObj, itemView)
                val resObj = itemView.resources
                val pkg = itemView.context.packageName

                itemView.findViewById<TextView>(android.R.id.title)?.let { tv ->
                    tv.setTextColor(scheme.primary)
                    if (cfg.enableEmphasizedType) {
                        tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
                    }
                }

                val checkboxId = resObj.getIdentifier("checkbox", "id", pkg)
                if (checkboxId != 0) {
                    itemView.findViewById<TextView>(checkboxId)?.let { tv ->
                        tv.setTextColor(scheme.primary)
                        if (cfg.enableEmphasizedType) {
                            tv.typeface = M3ExpressiveTokens.emphasizedTypeface(tv.typeface, bold = true)
                        }
                    }
                }

                tintProgressBars(itemView, scheme.primary)
                res
            }
        }
    }

    private fun tintProgressBars(view: View, color: Int) {
        when (view) {
            is ProgressBar -> view.indeterminateTintList = ColorStateList.valueOf(color)
            is ViewGroup -> for (i in 0 until view.childCount) tintProgressBars(view.getChildAt(i), color)
        }
    }

    private fun hookEmptyStateText(registry: HookRegistry, cl: ClassLoader) {
        val tCls = cl.findClassOrNull("com.oplus.wirelesssettings.utils.t") ?: return
        val emptyMethods = tCls.findAllMethodsNamed("i").filter { it.parameterTypes.size == 2 }
        registry.registerAll("ws_empty_text", emptyMethods) { chain ->
            val res = chain.proceed()
            val cfg = ModuleConfig.current
            if (!cfg.enabled || !cfg.enableControlCenter) return@registerAll res
            val configObj = chain.getArg(0)
            val tv = chain.getArg(1) as? TextView ?: return@registerAll res
            if (!isThemeOverrideEnabled(configObj)) return@registerAll res
            val scheme = resolveScheme(configObj, tv)
            tv.setTextColor(scheme.onSurfaceVariant)
            res
        }
    }
}
