package moe.okay.cosmd.hooks.widget

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.view.MotionEvent
import android.view.View
import android.widget.AbsListView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens

/**
 * ColorOS 17 port of COUI Expressive `PopupHook`:
 * Replaces COUI's popup list mask (`COUIMaskEffectDrawable`) with a crisp Material `RippleDrawable`
 * foreground and ensures instant tap highlight + clean touch-up cancellation on `COUITouchListView`.
 *
 * Strictly zero `androidx.*` imports.
 */
object CouiPopupHook {

    fun install(registry: HookRegistry, cl: ClassLoader) {
        val listCls = cl.findClassOrNull("com.coui.appcompat.poplist.COUITouchListView")
        if (listCls != null) {
            registry.register(
                "coui_popup_can_select",
                listCls.findMethodOrNull("canSelect", View::class.java)
            ) { chain ->
                val res = chain.proceed()
                val cfg = ModuleConfig.current
                val selectable = res as? Boolean ?: false
                val itemView = chain.getArg(0) as? View
                if (selectable && itemView != null && cfg.enabled && cfg.enableCouiWidgets) {
                    val bg = itemView.background
                    if (bg != null && bg.javaClass.name == "com.coui.appcompat.state.COUIMaskEffectDrawable") {
                        runCatching {
                            bg.javaClass.findMethodOrNull("setDrawableEnabled", Boolean::class.javaPrimitiveType!!)
                                ?.invoke(bg, false)
                        }
                    }
                    if (itemView.foreground !is RippleDrawable) {
                        val scheme = M3ColorScheme.from(itemView.context)
                        val ripple = ColorStateList.valueOf(
                            M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.12f)
                        )
                        itemView.foreground = RippleDrawable(ripple, null, null)
                    }
                }
                res
            }

            registry.register(
                "coui_popup_touch",
                listCls.findMethodOrNull("dispatchTouchEvent", MotionEvent::class.java)
            ) { chain ->
                val cfg = ModuleConfig.current
                val listView = chain.thisObject as? AbsListView
                val ev = chain.getArg(0) as? MotionEvent
                if (listView != null && ev != null && cfg.enabled && cfg.enableCouiWidgets) {
                    val action = ev.actionMasked
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        listView.getFieldValue<Runnable>("mPendingCheckForTap")?.let {
                            listView.removeCallbacks(it)
                        }
                        listView.getFieldValue<Runnable>("mPendingCheckForLongPress")?.let {
                            listView.removeCallbacks(it)
                        }
                    }
                }
                chain.proceed()
            }
        }

        val statefulCls = cl.findClassOrNull("com.coui.appcompat.state.StatefulDrawable")
        if (statefulCls != null) {
            for (mName in arrayOf("setTouchEntered", "setTouchSelectEntered")) {
                registry.register(
                    "coui_popup_$mName",
                    statefulCls.findMethodOrNull(mName)
                ) { chain ->
                    val res = chain.proceed()
                    val cfg = ModuleConfig.current
                    val d = chain.thisObject as? Drawable
                    val v = d?.callback as? View
                    if (v != null && v.foreground is RippleDrawable && !v.isPressed &&
                        cfg.enabled && cfg.enableCouiWidgets
                    ) {
                        v.isPressed = true
                    }
                    res
                }
            }
        }

        registry.logInfo("CouiPopupHook installed")
    }
}
