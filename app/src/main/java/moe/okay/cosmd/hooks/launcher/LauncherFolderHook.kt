package moe.okay.cosmd.hooks.launcher

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.hooks.HookRegistry
import moe.okay.cosmd.hooks.findClassOrNull
import moe.okay.cosmd.hooks.findFieldOrNull
import moe.okay.cosmd.hooks.findMethodOrNull
import moe.okay.cosmd.hooks.getFieldValue
import moe.okay.cosmd.hooks.setFieldValue
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens

/**
 * Replaces ColorOS 17 Launcher's Liquid Glass folder background (`OplusPreviewBackground` +
 * `RenderEffectManager` / `OplusBlurProperties`) with an opaque Material 3 dynamic Monet surface
 * when `ModuleConfig.enableMaterialFolder` is enabled.
 *
 * Strictly zero `androidx.*` imports.
 */
object LauncherFolderHook {

    private const val FOLDER_ICON = "com.android.launcher3.folder.FolderIcon"
    private const val OPLUS_PREVIEW_BG = "com.android.launcher3.folder.OplusPreviewBackground"
    private const val OPLUS_FOLDER = "com.android.launcher3.folder.OplusFolder"
    private const val I_GROUP_VIEW = "com.android.launcher3.stack.view.IGroupView"
    private const val ACTIVITY_CONTEXT = "com.android.launcher3.views.ActivityContext"
    private const val LAUNCHER_BASE = "com.android.launcher3.Launcher"

    private fun isEnabled(): Boolean =
        ModuleConfig.current.let { it.enabled && it.enableMaterialFolder }

    private fun resolveFolderSurfaceColor(context: Context): Int =
        M3ColorScheme.from(context).surfaceContainerHigh

    private fun createMaterialFolderDrawable(
        context: Context,
        cornerRadiusPx: Float = 0f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerRadiusPx
        setColor(resolveFolderSurfaceColor(context))
        alpha = 255
    }

    private fun isFolderPreview(previewBg: Any, folderIconClass: Class<*>): Boolean {
        val delegate = previewBg.getFieldValue<Any>("mInvalidateDelegate") ?: return false
        return folderIconClass.isInstance(delegate)
    }

    private fun recycleAndClearBlurProp(previewBg: Any) {
        val blurProp = previewBg.getFieldValue<Any>("mBlurProp") ?: return
        runCatching { blurProp.javaClass.findMethodOrNull("recycle")?.invoke(blurProp) }
        previewBg.setFieldValue("mBlurProp", null)
    }

    fun install(registry: HookRegistry, cl: ClassLoader) {
        val folderIconClass = cl.findClassOrNull(FOLDER_ICON)
        val previewBgClass = cl.findClassOrNull(OPLUS_PREVIEW_BG)
        if (folderIconClass == null || previewBgClass == null) {
            registry.logWarn("LauncherFolderHook skipped: missing FolderIcon or OplusPreviewBackground")
            return
        }

        val groupViewClass = cl.findClassOrNull(I_GROUP_VIEW)
        val activityContextClass = cl.findClassOrNull(ACTIVITY_CONTEXT)
        val oplusFolderClass = cl.findClassOrNull(OPLUS_FOLDER)

        val initBgViewIfNeedMethod = previewBgClass.findMethodOrNull(
            "initBgViewIfNeed",
            Context::class.java,
            View::class.java
        )
        val setBackgroundMethod = groupViewClass?.let {
            previewBgClass.findMethodOrNull("setBackground", it)
        }

        registry.register(
            "launcher.folder.isSupportNewBlurLocal",
            folderIconClass.findMethodOrNull(
                "isSupportNewBlurLocal",
                Context::class.java,
                java.lang.Boolean::class.java
            )
        ) { chain ->
            if (isEnabled()) false else chain.proceed()
        }

        registry.register(
            "launcher.folder.isBgSupportNewBlur",
            previewBgClass.findMethodOrNull("isBgSupportNewBlur", Context::class.java)
        ) { chain ->
            val self = chain.thisObject
            if (isEnabled() && self != null && isFolderPreview(self, folderIconClass)) {
                false
            } else {
                chain.proceed()
            }
        }

        registry.register(
            "launcher.folder.initBgDrawable",
            activityContextClass?.let {
                previewBgClass.findMethodOrNull(
                    "initBgDrawable",
                    Context::class.java,
                    View::class.java,
                    it
                )
            }
        ) { chain ->
            if (!isEnabled()) return@register chain.proceed()
            val self = chain.thisObject ?: return@register chain.proceed()
            val context = chain.args.getOrNull(0) as? Context ?: return@register chain.proceed()
            val view = chain.args.getOrNull(1) as? View ?: return@register chain.proceed()
            chain.args.getOrNull(2) ?: return@register chain.proceed()
            val mContext = self.getFieldValue<Context>("mContext") ?: return@register chain.proceed()
            if (!folderIconClass.isInstance(view)) return@register chain.proceed()

            recycleAndClearBlurProp(self)
            runCatching { initBgViewIfNeedMethod?.invoke(self, context, view) }
            self.setFieldValue("mBgDrawable", createMaterialFolderDrawable(mContext))
            self.setFieldValue("mIsDefaultGroupIcon", true)
            if (groupViewClass != null && groupViewClass.isInstance(view)) {
                runCatching { setBackgroundMethod?.invoke(self, view) }
            }
            null
        }

        registry.register(
            "launcher.folder.updateBgColorFilter",
            groupViewClass?.let { previewBgClass.findMethodOrNull("updateBgColorFilter", it) }
        ) { chain ->
            if (!isEnabled()) return@register chain.proceed()
            val self = chain.thisObject ?: return@register chain.proceed()
            val groupView = chain.args.getOrNull(0)
            val isFolder = (groupView != null && folderIconClass.isInstance(groupView)) ||
                isFolderPreview(self, folderIconClass)
            if (!isFolder) return@register chain.proceed()
            val mContext = self.getFieldValue<Context>("mContext") ?: return@register chain.proceed()

            recycleAndClearBlurProp(self)
            self.setFieldValue("mBgDrawable", createMaterialFolderDrawable(mContext))
            self.setFieldValue("mIsDefaultGroupIcon", true)
            runCatching { setBackgroundMethod?.invoke(self, groupView) }
            null
        }

        registry.register(
            "launcher.folder.getNormalDrawable",
            previewBgClass.findMethodOrNull("getNormalDrawable", Context::class.java)
        ) { chain ->
            val result = chain.proceed()
            if (!isEnabled()) return@register result
            val self = chain.thisObject ?: return@register result
            val context = chain.args.getOrNull(0) as? Context ?: return@register result
            if (!isFolderPreview(self, folderIconClass)) return@register result
            createMaterialFolderDrawable(context)
        }

        registry.register(
            "launcher.folder.openAnimBg",
            oplusFolderClass?.findMethodOrNull("onFinishInflate")
        ) { chain ->
            val result = chain.proceed()
            if (isEnabled()) {
                val self = chain.thisObject as? View
                val animBg = self?.getFieldValue<ImageView>("mContentAnimationBackground")
                if (self != null && animBg != null) {
                    animBg.background = createMaterialFolderDrawable(
                        self.context,
                        M3ExpressiveTokens.dpToPx(self.context, 24f)
                    )
                }
            }
            result
        }

        registry.logInfo("LauncherFolderHook installed")
    }

    fun refreshAllFolders(cl: ClassLoader) {
        Handler(Looper.getMainLooper()).post {
            runCatching {
                val launcherCls = cl.findClassOrNull(LAUNCHER_BASE) ?: return@runCatching
                val trackerField = launcherCls.findFieldOrNull("ACTIVITY_TRACKER") ?: return@runCatching
                val tracker = trackerField.get(null) ?: return@runCatching
                val launcher = tracker.javaClass.findMethodOrNull("getCreatedActivity")
                    ?.invoke(tracker) ?: return@runCatching
                val holder = launcher.javaClass.findMethodOrNull("getFolderIconHolder")
                    ?.invoke(launcher) ?: return@runCatching
                val icons = holder.javaClass.findMethodOrNull("getFolderIcons")
                    ?.invoke(holder) as? Iterable<*> ?: return@runCatching
                for (icon in icons) {
                    if (icon != null) {
                        runCatching {
                            icon.javaClass.findMethodOrNull("onBackGroundChange")?.invoke(icon)
                        }
                    }
                }
            }
        }
    }
}
