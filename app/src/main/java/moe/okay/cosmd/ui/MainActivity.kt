package moe.okay.cosmd.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.service.XposedService
import moe.okay.cosmd.CosExpressiveApp
import moe.okay.cosmd.config.ModuleConfig
import moe.okay.cosmd.theme.ExpressiveMorphDrawable
import moe.okay.cosmd.theme.M3ColorScheme
import moe.okay.cosmd.theme.M3ExpressiveTokens

/**
 * M3 Expressive configuration dashboard backed by XposedService RemotePreferences.
 */
class MainActivity : Activity() {

    private lateinit var statusTitle: TextView
    private lateinit var statusSubtitle: TextView
    private lateinit var scopeButton: Button
    private lateinit var scheme: M3ColorScheme

    private val switchHolders = ArrayList<Pair<Switch, (ModuleConfig, Boolean) -> ModuleConfig>>()
    private var config = ModuleConfig()
    private var previewActive = true

    private val serviceObserver: (XposedService?) -> Unit = { service ->
        runOnUiThread {
            updateServiceUi(service)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scheme = M3ColorScheme.from(this)

        val rootScroll = ScrollView(this).apply {
            setBackgroundColor(scheme.surface)
            isFillViewport = true
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padH = M3ExpressiveTokens.dpToPxInt(this@MainActivity, 20f)
            val padTop = M3ExpressiveTokens.dpToPxInt(this@MainActivity, 48f)
            val padBot = M3ExpressiveTokens.dpToPxInt(this@MainActivity, 32f)
            setPadding(padH, padTop, padH, padBot)
        }

        // Header
        content.addView(TextView(this).apply {
            text = "ColorOS M3 Expressive"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            setTextColor(scheme.onSurface)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = false)
        })
        content.addView(TextView(this).apply {
            text = "ColorOS 17 通知栏 · 控制中心 · 音量面板 · 桌面文件夹改造"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(scheme.onSurfaceVariant)
            setPadding(0, dp(4f), 0, dp(20f))
        })

        // Status Card
        val statusCard = createCard(scheme.primaryContainer, M3ExpressiveTokens.CORNER_EXTRA_LARGE)
        statusTitle = TextView(this).apply {
            text = "正在等待 LSPosed 服务连接…"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(scheme.onPrimaryContainer)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
        }
        statusSubtitle = TextView(this).apply {
            text = "请启用模块并勾选系统界面、无线设置、设置等作用域（搭配 RRO 覆盖包效果更佳）"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(scheme.onPrimaryContainer)
            setPadding(0, dp(4f), 0, dp(12f))
        }
        scopeButton = Button(this).apply {
            text = "一键申请核心作用域"
            visibility = View.GONE
            setTextColor(scheme.onPrimary)
            background = ExpressiveMorphDrawable(
                scheme.primary,
                M3ExpressiveTokens.dpToPx(this@MainActivity, M3ExpressiveTokens.CORNER_LARGE_INCREASED)
            ).apply {
                setTargetCornerRadius(dpF(20f), topFull = true, animate = false)
            }
            setOnClickListener { requestSystemUiScope() }
        }
        statusCard.addView(statusTitle)
        statusCard.addView(statusSubtitle)
        statusCard.addView(scopeButton)
        content.addView(statusCard, cardLayoutParams())

        // Interactive M3 Expressive Shape-Morphing Preview Card
        content.addView(buildPreviewCard(), cardLayoutParams())

        // Feature Toggles Card
        val togglesCard = createCard(scheme.surfaceContainer, M3ExpressiveTokens.CORNER_EXTRA_LARGE)
        togglesCard.addView(TextView(this).apply {
            text = "模块开关"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(scheme.onSurface)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
            setPadding(0, 0, 0, dp(8f))
        })

        addToggleRow(
            togglesCard,
            "启用全局 M3 Expressive",
            "总开关，关闭后恢复 ColorOS 原生样式",
            config.enabled
        ) { c, v -> c.copy(enabled = v) }

        addToggleRow(
            togglesCard,
            "通知栏与通知卡片",
            "28dp/4dp 卡片圆角、M3 表面与清除胶囊按钮变形",
            config.enableNotificationShade
        ) { c, v -> c.copy(enableNotificationShade = v) }

        addToggleRow(
            togglesCard,
            "控制中心 (经典 + 分体)",
            "磁贴激活圆角方形变形、L 规格滑块与媒体卡片",
            config.enableControlCenter
        ) { c, v -> c.copy(enableControlCenter = v) }

        addToggleRow(
            togglesCard,
            "音量面板与音量按钮",
            "竖直 L 规格滑块、止点指示与侧边功能按钮变形",
            config.enableVolumePanel
        ) { c, v -> c.copy(enableVolumePanel = v) }

        addToggleRow(
            togglesCard,
            "半透明毛玻璃融合",
            "开启后在 M3 动态色调表面保留 90% 透明度叠加",
            config.useTranslucentBlur
        ) { c, v -> c.copy(useTranslucentBlur = v) }

        addToggleRow(
            togglesCard,
            "Expressive 弹簧形变动效",
            "damping=0.6 / stiffness=800 物理弹性圆角过渡",
            config.enableSpringMorph
        ) { c, v -> c.copy(enableSpringMorph = v) }

        addToggleRow(
            togglesCard,
            "Emphasized 粗体排版",
            "通知标题、激活态磁贴与音量标题使用加粗字重",
            config.enableEmphasizedType
        ) { c, v -> c.copy(enableEmphasizedType = v) }

        addToggleRow(
            togglesCard,
            "Monet 下拉背景遮罩",
            "下拉通知栏时混入低饱和度动态 surface 色调",
            config.enableScrimTint
        ) { c, v -> c.copy(enableScrimTint = v) }

        addToggleRow(
            togglesCard,
            "COUI 全局控件 (卡片 / 开关 / 设置)",
            "分段卡片 20dp/4dp 间距、M3 开关、设置与无线设置自适应",
            config.enableCouiWidgets
        ) { c, v -> c.copy(enableCouiWidgets = v) }

        addToggleRow(
            togglesCard,
            "控制中心磁贴圆角形变",
            "保留原生 TileDrawableWrapper 同步平滑切换 16dp 激活圆角",
            config.enableQsCornerMorph
        ) { c, v -> c.copy(enableQsCornerMorph = v) }

        addToggleRow(
            togglesCard,
            "QS Material 矢量图标 (禁用 Lottie)",
            "屏蔽 ColorOS Lottie 动画，改用 RRO Material 3 矢量图标",
            config.enableQsLottieFallback
        ) { c, v -> c.copy(enableQsLottieFallback = v) }

        addToggleRow(
            togglesCard,
            "桌面 Material 风格文件夹",
            "将桌面应用文件夹由液态玻璃切换为 Material 3 动态色调表面",
            config.enableMaterialFolder
        ) { c, v -> c.copy(enableMaterialFolder = v) }

        content.addView(togglesCard, cardLayoutParams())

        content.addView(TextView(this).apply {
            text = "修改开关后通过 RemotePreferences 实时下发至 SystemUI 与桌面；首次勾选桌面作用域后需重启桌面一次方可生效。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(scheme.onSurfaceVariant)
            setPadding(dp(4f), dp(8f), dp(4f), 0)
        })

        rootScroll.addView(content)
        setContentView(rootScroll)

        (application as? CosExpressiveApp)?.addServiceObserver(serviceObserver)
    }

    override fun onDestroy() {
        (application as? CosExpressiveApp)?.removeServiceObserver(serviceObserver)
        super.onDestroy()
    }

    private fun buildPreviewCard(): LinearLayout {
        val card = createCard(scheme.surfaceContainerLow, M3ExpressiveTokens.CORNER_EXTRA_LARGE)
        card.addView(TextView(this).apply {
            text = "Shape Morphing 预览 (点击交互)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(scheme.onSurfaceVariant)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
            setPadding(0, 0, 0, dp(12f))
        })

        val previewBtn = TextView(this).apply {
            text = "已激活 · 圆角方形 (16dp)"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(scheme.onPrimary)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
            val morph = ExpressiveMorphDrawable(scheme.primary, dpF(16f)).apply {
                setStateLayerColor(M3ExpressiveTokens.withAlpha(scheme.onPrimary, 0.10f))
            }
            background = morph

            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        morph.setPressedLayer(true)
                        morph.setTargetCornerRadius(dpF(12f), topFull = false, animate = true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        morph.setPressedLayer(false)
                        if (ev.actionMasked == MotionEvent.ACTION_UP) {
                            previewActive = !previewActive
                            if (previewActive) {
                                text = "已激活 · 圆角方形 (16dp)"
                                setTextColor(scheme.onPrimary)
                                morph.setTargetColor(scheme.primary, animate = true)
                                morph.setTargetCornerRadius(dpF(16f), topFull = false, animate = true)
                            } else {
                                text = "未激活 · 全圆角胶囊 (Full)"
                                setTextColor(scheme.onSurface)
                                morph.setTargetColor(scheme.surfaceContainerHigh, animate = true)
                                morph.setTargetCornerRadius(dpF(28f), topFull = true, animate = true)
                            }
                        }
                    }
                }
                true
            }
        }
        card.addView(
            previewBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56f))
        )
        return card
    }

    private fun addToggleRow(
        container: LinearLayout,
        title: String,
        subtitle: String,
        initial: Boolean,
        updater: (ModuleConfig, Boolean) -> ModuleConfig
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10f), 0, dp(10f))
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12f)
            }
        }
        textCol.addView(TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(scheme.onSurface)
        })
        textCol.addView(TextView(this).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(scheme.onSurfaceVariant)
        })

        val toggle = Switch(this).apply {
            isChecked = initial
            thumbTintList = ColorStateList.valueOf(scheme.primary)
            trackTintList = ColorStateList.valueOf(scheme.surfaceContainerHighest)
            setOnCheckedChangeListener { _, isChecked ->
                config = updater(config, isChecked)
                persistConfig()
            }
        }

        switchHolders.add(toggle to updater)
        row.addView(textCol)
        row.addView(toggle)
        container.addView(row)
    }

    private fun updateServiceUi(service: XposedService?) {
        if (service == null) {
            statusTitle.text = "未连接到 LSPosed 服务"
            statusSubtitle.text = "请在 LSPosed 管理器中激活模块并重启系统界面"
            scopeButton.visibility = View.GONE
            return
        }
        val scopes = runCatching { service.scope }.getOrDefault(emptyList())
        val hasSystemUi = scopes.contains("com.android.systemui")
        val hasLauncher = scopes.contains("com.android.launcher")
        statusTitle.text = "已连接 ${service.frameworkName} (API ${service.apiVersion})"
        statusSubtitle.text = when {
            hasSystemUi && hasLauncher ->
                "作用域已就绪: SystemUI / 桌面 · RemotePreferences 同步中"
            hasSystemUi && !hasLauncher ->
                "已授权 SystemUI，尚未包含桌面 (com.android.launcher) 作用域，请点击下方按钮申请"
            else ->
                "尚未包含 com.android.systemui 作用域，请点击下方按钮申请"
        }
        scopeButton.visibility = if (!hasSystemUi || !hasLauncher) View.VISIBLE else View.GONE

        runCatching {
            val prefs = service.getRemotePreferences(ModuleConfig.PREF_GROUP)
            config = ModuleConfig.loadFrom(prefs)
            refreshSwitches()
        }
    }

    private fun refreshSwitches() {
        switchHolders.forEach { (sw, _) -> sw.setOnCheckedChangeListener(null) }
        val values = listOf(
            config.enabled,
            config.enableNotificationShade,
            config.enableControlCenter,
            config.enableVolumePanel,
            config.useTranslucentBlur,
            config.enableSpringMorph,
            config.enableEmphasizedType,
            config.enableScrimTint,
            config.enableCouiWidgets,
            config.enableQsCornerMorph,
            config.enableQsLottieFallback,
            config.enableMaterialFolder
        )
        switchHolders.forEachIndexed { idx, (sw, updater) ->
            if (idx < values.size) sw.isChecked = values[idx]
            sw.setOnCheckedChangeListener { _, checked ->
                config = updater(config, checked)
                persistConfig()
            }
        }
    }

    private fun persistConfig() {
        val service = (application as? CosExpressiveApp)?.xposedService ?: return
        runCatching {
            config.saveTo(service.getRemotePreferences(ModuleConfig.PREF_GROUP))
        }
    }

    private fun requestSystemUiScope() {
        val service = (application as? CosExpressiveApp)?.xposedService ?: return
        service.requestScope(
            listOf(
                "com.android.systemui",
                "com.oplus.wirelesssettings",
                "com.android.settings",
                "com.oplus.notificationmanager",
                "com.oplus.battery",
                "com.oplus.eyeprotect",
                "com.oplus.securitypermission",
                "com.android.launcher"
            ),
            object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(approved: MutableList<String>) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "已授权核心作用域", Toast.LENGTH_SHORT).show()
                        updateServiceUi(service)
                    }
                }

                override fun onScopeRequestFailed(message: String) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "申请失败: $message", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    private fun createCard(bgColor: Int, radiusDp: Float): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(18f)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(radiusDp)
                setColor(bgColor)
            }
        }
    }

    private fun cardLayoutParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(14f)
        }
    }

    private fun dp(value: Float): Int = M3ExpressiveTokens.dpToPxInt(this, value)
    private fun dpF(value: Float): Float = M3ExpressiveTokens.dpToPx(this, value)
}
