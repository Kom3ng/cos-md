package moe.okay.cosmd.ui

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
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

    private data class ToggleBinding(
        val switchView: ExpressiveSwitchView,
        val getter: (ModuleConfig) -> Boolean,
        val setter: (ModuleConfig, Boolean) -> ModuleConfig
    )

    private data class ToggleSpec(
        val glyph: UiGlyph,
        val title: String,
        val subtitle: String,
        val getter: (ModuleConfig) -> Boolean,
        val setter: (ModuleConfig, Boolean) -> ModuleConfig
    )

    private lateinit var scheme: M3ColorScheme

    private lateinit var enabledCountBadge: TextView
    private lateinit var heroBg: ExpressiveMorphDrawable
    private lateinit var heroBadge: FrameLayout
    private lateinit var heroTitle: TextView
    private lateinit var heroSubtitle: TextView
    private lateinit var heroSwitch: ExpressiveSwitchView

    private lateinit var statusCardBg: GradientDrawable
    private lateinit var statusBadge: FrameLayout
    private lateinit var statusTitle: TextView
    private lateinit var statusSubtitle: TextView
    private lateinit var scopeChipsRow1: LinearLayout
    private lateinit var scopeChipsRow2: LinearLayout
    private lateinit var scopeButton: ExpressivePillButton

    private val toggleBindings = ArrayList<ToggleBinding>()
    private val subGroupContainers = ArrayList<LinearLayout>()
    private var config = ModuleConfig()

    private val serviceObserver: (XposedService?) -> Unit = { service ->
        runOnUiThread {
            updateServiceUi(service)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scheme = M3ColorScheme.from(this)
        window.setDecorFitsSystemWindows(false)

        val rootScroll = ScrollView(this).apply {
            setBackgroundColor(scheme.surface)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 1. Editorial Header + Live Summary Chips
        content.addView(buildHeaderSection())

        // 2. Hero Master Switch Card (28dp container, optical 14dp nested squircle badge)
        content.addView(buildHeroMasterCard(), sectionLayoutParams(bottomDp = 12f))

        // 3. LSPosed Service & Scope Status Card
        content.addView(buildServiceStatusCard(), sectionLayoutParams(bottomDp = 18f))

        // 4. Segmented Settings Groups
        addSegmentedGroup(
            content,
            "核心界面改造",
            listOf(
                ToggleSpec(
                    UiGlyph.NOTIFICATION,
                    "通知栏与通知卡片",
                    "24dp/4dp 分段卡片、2dp 间距与药丸操作按钮",
                    { it.enableNotificationShade },
                    { c, v -> c.copy(enableNotificationShade = v) }
                ),
                ToggleSpec(
                    UiGlyph.CONTROL_CENTER,
                    "控制中心 (经典 + 分体)",
                    "动态色调磁贴背景、亮度音量滑块与媒体卡片",
                    { it.enableControlCenter },
                    { c, v -> c.copy(enableControlCenter = v) }
                ),
                ToggleSpec(
                    UiGlyph.VOLUME,
                    "音量面板与音量按钮",
                    "竖直 M3 滑块、自适应图标对比度与底部按钮",
                    { it.enableVolumePanel },
                    { c, v -> c.copy(enableVolumePanel = v) }
                ),
                ToggleSpec(
                    UiGlyph.FOLDER,
                    "桌面 Material 风格文件夹",
                    "替换桌面文件夹液态玻璃为 M3 动态色调表面",
                    { it.enableMaterialFolder },
                    { c, v -> c.copy(enableMaterialFolder = v) }
                )
            )
        )

        addSegmentedGroup(
            content,
            "控制中心细节",
            listOf(
                ToggleSpec(
                    UiGlyph.CORNER_MORPH,
                    "磁贴激活圆角形变",
                    "保留原生动画并平滑切换 16dp 激活圆角",
                    { it.enableQsCornerMorph },
                    { c, v -> c.copy(enableQsCornerMorph = v) }
                ),
                ToggleSpec(
                    UiGlyph.VECTOR,
                    "Material 矢量图标",
                    "屏蔽 Lottie 动画，回退至 RRO Material 矢量图标",
                    { it.enableQsLottieFallback },
                    { c, v -> c.copy(enableQsLottieFallback = v) }
                )
            )
        )

        addSegmentedGroup(
            content,
            "质感与动效",
            listOf(
                ToggleSpec(
                    UiGlyph.BLUR,
                    "半透明毛玻璃融合",
                    "在 M3 动态色调表面保留半透明毛玻璃叠加",
                    { it.useTranslucentBlur },
                    { c, v -> c.copy(useTranslucentBlur = v) }
                ),
                ToggleSpec(
                    UiGlyph.SCRIM,
                    "Monet 下拉背景遮罩",
                    "下拉通知栏时混入低饱和度动态 surface 色调",
                    { it.enableScrimTint },
                    { c, v -> c.copy(enableScrimTint = v) }
                ),
                ToggleSpec(
                    UiGlyph.SPRING,
                    "Expressive 弹簧形变动效",
                    "damping=0.6 / stiffness=800 物理弹性圆角过渡",
                    { it.enableSpringMorph },
                    { c, v -> c.copy(enableSpringMorph = v) }
                ),
                ToggleSpec(
                    UiGlyph.TYPOGRAPHY,
                    "Emphasized 粗体排版",
                    "通知标题、激活磁贴与音量标题使用加粗字重",
                    { it.enableEmphasizedType },
                    { c, v -> c.copy(enableEmphasizedType = v) }
                )
            )
        )

        addSegmentedGroup(
            content,
            "系统控件适配",
            listOf(
                ToggleSpec(
                    UiGlyph.WIDGETS,
                    "COUI 全局系统控件",
                    "设置、无线设置等系统页的分段卡片、开关与弹窗",
                    { it.enableCouiWidgets },
                    { c, v -> c.copy(enableCouiWidgets = v) }
                )
            )
        )

        // 5. Utility Reset Button + Caption
        val resetButton = ExpressivePillButton(
            this,
            scheme,
            ExpressiveButtonStyle.TONAL,
            "恢复默认配置",
            UiGlyph.RESET
        ).apply {
            setOnClickListener {
                config = ModuleConfig()
                persistConfig()
                refreshAllState(animate = true)
                Toast.makeText(this@MainActivity, "已恢复默认配置", Toast.LENGTH_SHORT).show()
            }
        }
        content.addView(
            resetButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4f)
                bottomMargin = dp(12f)
            }
        )

        content.addView(TextView(this).apply {
            text = "开关通过 RemotePreferences 实时下发至 SystemUI、设置与桌面；首次勾选新作用域后重启对应进程即可生效。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(scheme.onSurfaceVariant)
            setLineSpacing(dpF(2f), 1f)
            setPadding(dp(4f), 0, dp(4f), 0)
        })

        rootScroll.addView(content)
        setContentView(rootScroll)

        configureSystemBarsAppearance()
        val basePadH = dp(16f)
        content.setPadding(basePadH, dp(40f), basePadH, dp(28f))
        rootScroll.setOnApplyWindowInsetsListener { _, insets ->
            val sysBars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            content.setPadding(
                basePadH + sysBars.left,
                sysBars.top + dp(20f),
                basePadH + sysBars.right,
                sysBars.bottom + dp(28f)
            )
            insets
        }

        refreshAllState(animate = false)
        (application as? CosExpressiveApp)?.addServiceObserver(serviceObserver)
    }

    override fun onDestroy() {
        (application as? CosExpressiveApp)?.removeServiceObserver(serviceObserver)
        super.onDestroy()
    }

    private fun configureSystemBarsAppearance() {
        val controller = window.insetsController ?: return
        val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        controller.setSystemBarsAppearance(if (scheme.isNight) 0 else lightMask, lightMask)
    }

    private fun buildHeaderSection(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4f), 0, dp(4f), dp(16f))

            addView(TextView(this@MainActivity).apply {
                text = "ColorOS M3 Expressive"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
                setTextColor(scheme.onSurface)
                typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
            })

            addView(TextView(this@MainActivity).apply {
                text = "ColorOS 17 动态色彩与形态控制台"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(scheme.onSurfaceVariant)
                setPadding(0, dp(4f), 0, dp(10f))
            })

            val badgeStrip = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            enabledCountBadge = TextView(this@MainActivity).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
                typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
            }
            badgeStrip.addView(
                enabledCountBadge,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(8f)
                }
            )

            val versionBadge = TextView(this@MainActivity).apply {
                text = "API 37 · v0.1.0"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(scheme.onSurfaceVariant)
                setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
                typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = false)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(48f)
                    setColor(scheme.surfaceContainerHigh)
                }
            }
            badgeStrip.addView(versionBadge)
            addView(badgeStrip)
        }
    }

    private fun buildHeroMasterCard(): LinearLayout {
        val restRadiusPx = dpF(M3ExpressiveTokens.CORNER_EXTRA_LARGE)
        val pressedRadiusPx = dpF(M3ExpressiveTokens.CORNER_LARGE_INCREASED)
        heroBg = ExpressiveMorphDrawable(scheme.primaryContainer, restRadiusPx).apply {
            setStateLayerColor(M3ExpressiveTokens.withAlpha(scheme.onPrimaryContainer, 0.08f))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            val pad = dp(18f)
            setPadding(pad, dp(18f), pad, dp(18f))
            background = heroBg
        }

        // Optical nested corner: 28dp outer - 18dp pad ≈ 10dp..14dp squircle
        heroBadge = buildIconBadge(
            this,
            UiGlyph.SPARKLE,
            containerColor = scheme.primary,
            iconColor = scheme.onPrimary,
            sizeDp = 44f,
            cornerRadiusDp = 14f
        )
        card.addView(heroBadge)

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14f)
                marginEnd = dp(12f)
            }
        }
        heroTitle = TextView(this).apply {
            text = "启用全局 M3 Expressive"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(scheme.onPrimaryContainer)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
        }
        heroSubtitle = TextView(this).apply {
            text = "实时同步至系统界面、设置与桌面"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(scheme.onPrimaryContainer)
            setPadding(0, dp(2f), 0, 0)
        }
        textCol.addView(heroTitle)
        textCol.addView(heroSubtitle)
        card.addView(textCol)

        heroSwitch = ExpressiveSwitchView(this, scheme).apply {
            isClickable = false
            isFocusable = false
        }
        card.addView(heroSwitch)

        card.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    heroBg.setPressedLayer(true)
                    heroBg.setTargetCornerRadius(
                        pressedRadiusPx,
                        animate = true,
                        spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                    )
                    heroSwitch.setPressedVisual(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    heroBg.setPressedLayer(false)
                    heroBg.setTargetCornerRadius(
                        restRadiusPx,
                        animate = true,
                        spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
                    )
                    heroSwitch.setPressedVisual(false)
                }
            }
            false
        }

        card.setOnClickListener {
            val nextEnabled = !config.enabled
            config = config.copy(enabled = nextEnabled)
            persistConfig()
            updateHeroAppearance(animate = true)
            updateHeaderSummaryBadge()
            updateSubGroupEmphasis(animate = true)
        }

        return card
    }

    private fun buildServiceStatusCard(): LinearLayout {
        statusCardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(24f)
            setColor(scheme.surfaceContainerLow)
            setStroke(dp(1f), scheme.outlineVariant)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(18f)
            setPadding(pad, pad, pad, pad)
            background = statusCardBg
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        statusBadge = buildIconBadge(
            this,
            UiGlyph.STATUS_WARN,
            containerColor = scheme.secondaryContainer,
            iconColor = scheme.onSecondaryContainer,
            sizeDp = 40f,
            cornerRadiusDp = 20f
        )
        topRow.addView(statusBadge)

        val statusTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14f)
            }
        }
        statusTitle = TextView(this).apply {
            text = "正在等待 LSPosed 服务连接…"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(scheme.onSurface)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
        }
        statusSubtitle = TextView(this).apply {
            text = "请启用模块并授权系统界面、桌面、设置等核心作用域"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(scheme.onSurfaceVariant)
            setPadding(0, dp(2f), 0, 0)
        }
        statusTextCol.addView(statusTitle)
        statusTextCol.addView(statusSubtitle)
        topRow.addView(statusTextCol)
        card.addView(topRow)

        scopeChipsRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(0, dp(12f), 0, 0)
        }
        scopeChipsRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(0, dp(6f), 0, 0)
        }
        card.addView(scopeChipsRow1)
        card.addView(scopeChipsRow2)
        renderScopeChips(emptyList())

        scopeButton = ExpressivePillButton(
            this,
            scheme,
            ExpressiveButtonStyle.FILLED,
            "一键申请核心作用域",
            UiGlyph.SCOPE
        ).apply {
            visibility = View.GONE
            setOnClickListener { requestCoreScopes() }
        }
        card.addView(
            scopeButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(14f)
            }
        )

        return card
    }

    private fun renderScopeChips(grantedPackages: List<String>) {
        scopeChipsRow1.removeAllViews()
        scopeChipsRow2.removeAllViews()

        val coreScopes = listOf(
            "系统界面" to "com.android.systemui",
            "系统桌面" to "com.android.launcher",
            "系统设置" to "com.android.settings",
            "无线设置" to "com.oplus.wirelesssettings"
        )

        coreScopes.forEachIndexed { index, (label, pkg) ->
            val chip = buildScopeChip(this, scheme, label, grantedPackages.contains(pkg))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index % 2 == 0) marginEnd = dp(8f)
            }
            if (index < 2) {
                scopeChipsRow1.addView(chip, lp)
            } else {
                scopeChipsRow2.addView(chip, lp)
            }
        }
    }

    private fun addSegmentedGroup(
        parent: LinearLayout,
        sectionTitle: String,
        specs: List<ToggleSpec>
    ) {
        parent.addView(TextView(this).apply {
            text = sectionTitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(scheme.primary)
            typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
            setPadding(dp(6f), 0, dp(6f), dp(8f))
        })

        val groupContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val outerRadiusPx = dpF(M3ExpressiveTokens.CORNER_LARGE_INCREASED)
        val innerRadiusPx = dpF(M3ExpressiveTokens.CORNER_EXTRA_SMALL)
        val rippleColor = M3ExpressiveTokens.withAlpha(scheme.onSurface, 0.08f)

        specs.forEachIndexed { index, spec ->
            val position = when {
                specs.size == 1 -> SegmentPosition.SINGLE
                index == 0 -> SegmentPosition.TOP
                index == specs.lastIndex -> SegmentPosition.BOTTOM
                else -> SegmentPosition.MIDDLE
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                minimumHeight = dp(64f)
                setPadding(dp(16f), dp(12f), dp(14f), dp(12f))
                background = buildSegmentedRowDrawable(
                    fillColor = scheme.surfaceContainerLow,
                    rippleColor = rippleColor,
                    outerRadiusPx = outerRadiusPx,
                    innerRadiusPx = innerRadiusPx,
                    position = position
                )
            }

            row.addView(
                buildIconBadge(
                    this,
                    spec.glyph,
                    containerColor = scheme.secondaryContainer,
                    iconColor = scheme.onSecondaryContainer,
                    sizeDp = 40f,
                    cornerRadiusDp = 20f
                )
            )

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(14f)
                    marginEnd = dp(12f)
                }
            }
            textCol.addView(TextView(this).apply {
                text = spec.title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(scheme.onSurface)
                typeface = M3ExpressiveTokens.emphasizedTypeface(typeface, bold = true)
            })
            textCol.addView(TextView(this).apply {
                text = spec.subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(scheme.onSurfaceVariant)
                setLineSpacing(dpF(2f), 1f)
                setPadding(0, dp(2f), 0, 0)
            })
            row.addView(textCol)

            val switchView = ExpressiveSwitchView(this, scheme).apply {
                isClickable = false
                isFocusable = false
                setChecked(spec.getter(config), animate = false)
            }
            row.addView(switchView)

            row.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> switchView.setPressedVisual(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> switchView.setPressedVisual(false)
                }
                false
            }
            row.setOnClickListener {
                val nextValue = !switchView.isChecked
                switchView.setChecked(nextValue, animate = true)
                config = spec.setter(config, nextValue)
                persistConfig()
                updateHeaderSummaryBadge()
            }

            toggleBindings.add(ToggleBinding(switchView, spec.getter, spec.setter))
            groupContainer.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index < specs.lastIndex) bottomMargin = dp(2f)
                }
            )
        }

        subGroupContainers.add(groupContainer)
        parent.addView(groupContainer, sectionLayoutParams(bottomDp = 18f))
    }

    private fun updateServiceUi(service: XposedService?) {
        if (service == null) {
            statusCardBg.setColor(scheme.surfaceContainerLow)
            statusCardBg.setStroke(dp(1f), scheme.outlineVariant)
            recolorBadge(statusBadge, UiGlyph.STATUS_WARN, scheme.errorContainer, scheme.onErrorContainer)
            statusTitle.text = "未连接到 LSPosed 服务"
            statusTitle.setTextColor(scheme.onSurface)
            statusSubtitle.text = "请在 LSPosed 管理器中激活模块并勾选核心作用域"
            statusSubtitle.setTextColor(scheme.onSurfaceVariant)
            renderScopeChips(emptyList())
            scopeButton.visibility = View.GONE
            return
        }

        val scopes = runCatching { service.scope }.getOrDefault(emptyList())
        val requiredCore = listOf(
            "com.android.systemui",
            "com.android.launcher",
            "com.android.settings",
            "com.oplus.wirelesssettings"
        )
        val allCoreReady = requiredCore.all { scopes.contains(it) }
        val hasSystemUi = scopes.contains("com.android.systemui")
        val hasLauncher = scopes.contains("com.android.launcher")

        statusTitle.text = "已连接 ${service.frameworkName} (API ${service.apiVersion})"
        statusTitle.setTextColor(scheme.onSurface)
        statusSubtitle.setTextColor(scheme.onSurfaceVariant)

        if (allCoreReady) {
            statusCardBg.setColor(scheme.surfaceContainerLow)
            statusCardBg.setStroke(dp(1f), scheme.outlineVariant)
            recolorBadge(statusBadge, UiGlyph.STATUS_OK, scheme.secondaryContainer, scheme.onSecondaryContainer)
            statusSubtitle.text = "核心作用域已全部就绪 · RemotePreferences 实时同步中"
        } else {
            statusCardBg.setColor(scheme.surfaceContainer)
            statusCardBg.setStroke(dp(1f), scheme.outlineVariant)
            recolorBadge(statusBadge, UiGlyph.STATUS_WARN, scheme.tertiaryContainer, scheme.onTertiaryContainer)
            statusSubtitle.text = when {
                !hasSystemUi -> "尚未授权系统界面等核心作用域，点击下方按钮一键申请"
                !hasLauncher -> "尚未包含系统桌面 (com.android.launcher) 作用域，点击下方申请"
                else -> "部分推荐作用域未授权，点击下方按钮补全"
            }
        }

        renderScopeChips(scopes)
        scopeButton.visibility = if (allCoreReady) View.GONE else View.VISIBLE

        runCatching {
            val prefs = service.getRemotePreferences(ModuleConfig.PREF_GROUP)
            config = ModuleConfig.loadFrom(prefs)
            refreshAllState(animate = false)
        }
    }

    private fun refreshAllState(animate: Boolean) {
        updateHeroAppearance(animate)
        toggleBindings.forEach { binding ->
            binding.switchView.setChecked(binding.getter(config), animate = animate)
        }
        updateHeaderSummaryBadge()
        updateSubGroupEmphasis(animate)
    }

    private fun updateHeroAppearance(animate: Boolean) {
        val active = config.enabled
        heroSwitch.setChecked(active, animate = animate)

        val bgTarget = if (active) scheme.primaryContainer else scheme.surfaceContainerHigh
        val fgTarget = if (active) scheme.onPrimaryContainer else scheme.onSurface
        val subTarget = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant
        val badgeBg = if (active) scheme.primary else scheme.surfaceContainerHighest
        val badgeFg = if (active) scheme.onPrimary else scheme.onSurfaceVariant

        heroBg.setTargetColor(bgTarget, animate = animate)
        heroBg.setStateLayerColor(M3ExpressiveTokens.withAlpha(fgTarget, 0.08f))
        heroTitle.setTextColor(fgTarget)
        heroSubtitle.setTextColor(subTarget)
        heroSubtitle.text = if (active) {
            "实时同步至系统界面、设置与桌面"
        } else {
            "已暂停，当前恢复 ColorOS 原生样式"
        }
        recolorBadge(heroBadge, UiGlyph.SPARKLE, badgeBg, badgeFg)
    }

    private fun updateHeaderSummaryBadge() {
        val total = toggleBindings.size
        if (!config.enabled) {
            enabledCountBadge.text = "全局已暂停"
            enabledCountBadge.setTextColor(scheme.onSurfaceVariant)
            enabledCountBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(48f)
                setColor(scheme.surfaceContainerHighest)
            }
        } else {
            val enabledCount = toggleBindings.count { it.getter(config) }
            enabledCountBadge.text = "已启用 $enabledCount/$total 项"
            enabledCountBadge.setTextColor(scheme.onTertiaryContainer)
            enabledCountBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(48f)
                setColor(scheme.tertiaryContainer)
            }
        }
    }

    private fun updateSubGroupEmphasis(animate: Boolean) {
        val targetAlpha = if (config.enabled) 1.0f else 0.55f
        subGroupContainers.forEach { container ->
            if (animate) {
                container.animate().alpha(targetAlpha).setDuration(180L).start()
            } else {
                container.alpha = targetAlpha
            }
        }
    }

    private fun recolorBadge(
        badge: FrameLayout,
        glyph: UiGlyph,
        containerColor: Int,
        iconColor: Int
    ) {
        (badge.background as? GradientDrawable)?.setColor(containerColor)
        (badge.getChildAt(0) as? ExpressiveIconView)?.apply {
            setGlyph(glyph)
            setIconColor(iconColor)
        }
    }

    private fun persistConfig() {
        val service = (application as? CosExpressiveApp)?.xposedService ?: return
        runCatching {
            config.saveTo(service.getRemotePreferences(ModuleConfig.PREF_GROUP))
        }
    }

    private fun requestCoreScopes() {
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

    private fun sectionLayoutParams(bottomDp: Float): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(bottomDp)
        }
    }

    private fun dp(value: Float): Int = M3ExpressiveTokens.dpToPxInt(this, value)
    private fun dpF(value: Float): Float = M3ExpressiveTokens.dpToPx(this, value)
}
