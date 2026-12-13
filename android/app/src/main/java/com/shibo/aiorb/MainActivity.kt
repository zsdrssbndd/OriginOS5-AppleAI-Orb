package com.shibo.aiorb

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.shibo.aiorb.ai.GeminiLauncher
import com.shibo.aiorb.config.OrbConfig

class MainActivity : AppCompatActivity() {

    private lateinit var rootFrame: FrameLayout
    private lateinit var inlineOrbView: OrbView
    private lateinit var overlayController: OverlayController
    private lateinit var statusBadge: TextView
    private lateinit var islandStatusText: TextView

    // 灵动岛自由调节与光晕控件引用
    private lateinit var glowHexInput: EditText
    private lateinit var glowPreviewDot: View
    private val glowPresetViews = mutableListOf<Pair<String, TextView>>()

    // 模式选择卡片视图引用
    private val modeCards = mutableMapOf<String, LinearLayout>()
    private val modeRadios = mutableMapOf<String, TextView>()
    private lateinit var deepSeekConfigBox: LinearLayout
    private lateinit var geminiConfigBox: LinearLayout

    // 动画预览控制按钮
    private lateinit var btnToggleOrb: Button
    private lateinit var btnVoiceAnim: Button
    private lateinit var btnThemePreview: Button

    private var previewDark = false

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density).toInt()

    /**
     * 被 LSPosed Hook 后会自动返回 true
     */
    fun isModuleActive(): Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }

        overlayController = OverlayController(applicationContext)
        OrbConfig.syncRouteSnapshot(this)

        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#F5F6FA"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // 1. 底层可滚动配置面板（顶部留出灵动岛光球展示舞台高度）
        val dm = resources.displayMetrics
        val screenW = minOf(dm.widthPixels, dm.heightPixels)
        val tempOrb = OrbView(this)
        val stageHeightPx = tempOrb.expandedOrbBottomPx(screenW) + dp(30f)

        val scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(18f), stageHeightPx, dp(18f), dp(42f))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // 标题头部（展示新换的 Apple AI 光球图标 + LSPosed 状态徽章）
        val headerCard = makeSectionCard().apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val topBrandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appIconView = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f)).apply {
                rightMargin = dp(12f)
            }
        }
        topBrandRow.addView(appIconView)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(TextView(this).apply {
            text = "Apple AI 灵动岛光球"
            setTextColor(Color.parseColor("#111318"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f)
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(this).apply {
            text = "v1.7.1 · 全兼容推理+回复磨砂白卡 + 原生灵动岛"
            setTextColor(Color.parseColor("#6B7280"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        topBrandRow.addView(titleCol)
        headerCard.addView(topBrandRow)

        statusBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
        }
        headerCard.addView(
            statusBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12f) }
        )

        // 顶部灵动岛动画交互预览按钮排（待机动画 / 全彩语音动画 / 浅色·深色玻璃切换）
        val previewRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12f) }
        }

        btnToggleOrb = createSmallButton("收起光球", "#111318", "#FFFFFF").apply {
            setOnClickListener {
                if (inlineOrbView.isOrbVisible()) {
                    inlineOrbView.hide {
                        setSystemIslandSuppressed(false)
                    }
                    text = "展开待机动画"
                    btnVoiceAnim.text = "全彩语音动画"
                } else {
                    setSystemIslandSuppressed(true)
                    inlineOrbView.setDemoVoiceSimulation(false)
                    inlineOrbView.show()
                    text = "收起光球"
                    btnVoiceAnim.text = "全彩语音动画"
                }
            }
        }
        previewRow.addView(btnToggleOrb, LinearLayout.LayoutParams(0, dp(40f), 1f).apply {
            rightMargin = dp(8f)
        })

        btnVoiceAnim = createSmallButton("全彩语音动画", "#0A84FF", "#FFFFFF").apply {
            setOnClickListener {
                val nextVoice = !inlineOrbView.isDemoVoiceActive()
                if (!inlineOrbView.isOrbVisible()) {
                    inlineOrbView.show()
                    btnToggleOrb.text = "收起光球"
                }
                inlineOrbView.setDemoVoiceSimulation(nextVoice)
                text = if (nextVoice) "切回待机动画" else "全彩语音动画"
            }
        }
        previewRow.addView(btnVoiceAnim, LinearLayout.LayoutParams(0, dp(40f), 1.1f).apply {
            rightMargin = dp(8f)
        })

        btnThemePreview = createSmallButton("深色玻璃", "#EEF0F5", "#111318").apply {
            setOnClickListener {
                previewDark = !previewDark
                inlineOrbView.themeStyle =
                    if (previewDark) OrbView.ThemeStyle.DARK else OrbView.ThemeStyle.LIGHT
                rootFrame.setBackgroundColor(
                    Color.parseColor(if (previewDark) "#090B10" else "#F5F6FA")
                )
                text = if (previewDark) "浅色玻璃" else "深色玻璃"
                if (!inlineOrbView.isOrbVisible()) {
                    inlineOrbView.show()
                    btnToggleOrb.text = "收起光球"
                }
            }
        }
        previewRow.addView(btnThemePreview, LinearLayout.LayoutParams(0, dp(40f), 0.9f))

        headerCard.addView(previewRow)
        container.addView(headerCard, cardOuterLp())

        // 1.5 SystemUI 原生注入常驻灵动岛 + 自由调节 + 自定义外围光晕卡片（零无障碍）
        val islandCard = makeSectionCard().apply {
            addView(makeSectionTitle("SystemUI 原生灵动岛（免无障碍 · 激进注入）"))

            islandStatusText = TextView(this@MainActivity).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
                setPadding(0, dp(5f), 0, dp(8f))
            }
            addView(islandStatusText)

            val initCfg = OrbConfig.getIslandConfig(this@MainActivity)

            // 开关 0：与 LiquidVivo / 原生 SmartIsland 联动动画（方案 A：零手势冲突）
            val rowLinkLiquid = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4f), 0, dp(8f))
            }
            val colLinkLiquid = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            colLinkLiquid.addView(TextView(this@MainActivity).apply {
                text = "联动 LiquidVivo / 原生灵动岛（推荐）"
                setTextColor(Color.parseColor("#0A84FF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f)
                typeface = Typeface.DEFAULT_BOLD
            })
            colLinkLiquid.addView(TextView(this@MainActivity).apply {
                text = "自动隐藏自带黑胶囊避免双岛重叠，零手势冲突；长按电源键唤起 AI 时自动对齐 LiquidVivo 当前胶囊尺寸，融化变身光球并 Q 弹接回"
                setTextColor(Color.parseColor("#6B7280"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            })
            rowLinkLiquid.addView(colLinkLiquid)
            rowLinkLiquid.addView(Switch(this@MainActivity).apply {
                isChecked = initCfg.linkLiquidIsland
                setOnCheckedChangeListener { _, checked ->
                    OrbConfig.setLinkLiquidIslandEnabled(this@MainActivity, checked)
                    updateIslandStatusUi()
                }
            })
            addView(rowLinkLiquid)

            // 开关 1：启用常驻胶囊
            val rowEnable = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4f), 0, dp(6f))
            }
            val colEnable = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            colEnable.addView(TextView(this@MainActivity).apply {
                text = "顶部常驻黑色灵动岛胶囊"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f)
                typeface = Typeface.DEFAULT_BOLD
            })
            colEnable.addView(TextView(this@MainActivity).apply {
                text = "直接注入系统界面 (SystemUI) 顶层，永不被杀后台；唤醒 AI 时 0ms 原位变身光球"
                setTextColor(Color.parseColor("#6B7280"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            })
            rowEnable.addView(colEnable)
            rowEnable.addView(Switch(this@MainActivity).apply {
                isChecked = initCfg.enabled
                setOnCheckedChangeListener { _, checked ->
                    OrbConfig.setResidentIslandEnabled(this@MainActivity, checked)
                    inlineOrbView.keepCapsuleAtZero = checked
                    updateIslandStatusUi()
                }
            })
            addView(rowEnable)

            // 开关 2：轻点唤醒 + 长按快切胶囊
            val rowTap = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6f), 0, dp(6f))
            }
            val colTap = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            colTap.addView(TextView(this@MainActivity).apply {
                text = "轻点唤醒 AI · 长按展开快切胶囊"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f)
                typeface = Typeface.DEFAULT_BOLD
            })
            colTap.addView(TextView(this@MainActivity).apply {
                text = "轻点唤醒当前 AI，长按弹出 DeepSeek/Gemini/小V 快切栏，下滑直拉系统通知栏"
                setTextColor(Color.parseColor("#6B7280"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            })
            rowTap.addView(colTap)
            rowTap.addView(Switch(this@MainActivity).apply {
                isChecked = initCfg.tapWake
                setOnCheckedChangeListener { _, checked ->
                    OrbConfig.setResidentIslandTapWakeEnabled(this@MainActivity, checked)
                }
            })
            addView(rowTap)

            // 开关 3：横屏自动隐藏
            val rowLand = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6f), 0, dp(8f))
            }
            rowLand.addView(TextView(this@MainActivity).apply {
                text = "横屏看视频 / 打游戏时自动隐藏"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            rowLand.addView(Switch(this@MainActivity).apply {
                isChecked = initCfg.landscapeHide
                setOnCheckedChangeListener { _, checked ->
                    OrbConfig.setResidentIslandLandscapeHide(this@MainActivity, checked)
                }
            })
            addView(rowLand)

            // --- 灵动岛自由调节滑块组 ---
            addView(makeSubDivider())
            addView(TextView(this@MainActivity).apply {
                text = "灵动岛自由调节（拖动实时生效，收起上方预览光球可直接观察顶部胶囊）"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(8f), 0, dp(4f))
            })

            lateinit var widthSlider: SeekBar
            lateinit var heightSlider: SeekBar
            lateinit var topSlider: SeekBar
            lateinit var offsetXSlider: SeekBar
            lateinit var widthVal: TextView
            lateinit var heightVal: TextView
            lateinit var topVal: TextView
            lateinit var offsetXVal: TextView

            fun syncInlineOrbGeo() {
                ensureTopIslandVisibleForLiveTuning()
                val c = OrbConfig.getIslandConfig(this@MainActivity)
                inlineOrbView.applyIslandGeometry(c.widthDp, c.heightDp, c.topDp, c.offsetXDp)
            }

            val (wRow, wBar, wTxt) = makeSliderRow("胶囊宽度", 72, 180, initCfg.widthDp.toInt(), "dp") { v ->
                OrbConfig.setIslandGeometry(this@MainActivity, widthDp = v.toFloat())
                syncInlineOrbGeo()
            }
            widthSlider = wBar; widthVal = wTxt
            addView(wRow)

            val (hRow, hBar, hTxt) = makeSliderRow("胶囊高度", 20, 48, initCfg.heightDp.toInt(), "dp") { v ->
                OrbConfig.setIslandGeometry(this@MainActivity, heightDp = v.toFloat())
                syncInlineOrbGeo()
            }
            heightSlider = hBar; heightVal = hTxt
            addView(hRow)

            val (tRow, tBar, tTxt) = makeSliderRow("顶部边距", 0, 28, initCfg.topDp.toInt(), "dp") { v ->
                OrbConfig.setIslandGeometry(this@MainActivity, topDp = v.toFloat())
                syncInlineOrbGeo()
            }
            topSlider = tBar; topVal = tTxt
            addView(tRow)

            val (xRow, xBar, xTxt) = makeSliderRow("左右偏移", -40, 40, initCfg.offsetXDp.toInt(), "dp") { v ->
                OrbConfig.setIslandGeometry(this@MainActivity, offsetXDp = v.toFloat())
                syncInlineOrbGeo()
            }
            offsetXSlider = xBar; offsetXVal = xTxt
            addView(xRow)

            val btnResetGeo = createSmallButton("恢复默认位置与尺寸", "#F1F3F7", "#374151").apply {
                setOnClickListener {
                    OrbConfig.resetIslandGeometry(this@MainActivity)
                    widthSlider.progress = OrbConfig.DEFAULT_ISLAND_WIDTH_DP.toInt() - 72
                    heightSlider.progress = OrbConfig.DEFAULT_ISLAND_HEIGHT_DP.toInt() - 20
                    topSlider.progress = OrbConfig.DEFAULT_ISLAND_TOP_DP.toInt()
                    offsetXSlider.progress = OrbConfig.DEFAULT_ISLAND_OFFSET_X_DP.toInt() + 40
                    widthVal.text = "${OrbConfig.DEFAULT_ISLAND_WIDTH_DP.toInt()} dp"
                    heightVal.text = "${OrbConfig.DEFAULT_ISLAND_HEIGHT_DP.toInt()} dp"
                    topVal.text = "${OrbConfig.DEFAULT_ISLAND_TOP_DP.toInt()} dp"
                    offsetXVal.text = "0 dp"
                    syncInlineOrbGeo()
                }
            }
            addView(
                btnResetGeo,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(38f)
                ).apply { topMargin = dp(4f); bottomMargin = dp(8f) }
            )

            // --- 灵动岛环绕光线与外围光晕自定义 ---
            addView(makeSubDivider())
            addView(TextView(this@MainActivity).apply {
                text = "灵动岛环绕光线与外围光晕（粗细 / 颜色实时可调）"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(8f), 0, dp(4f))
            })

            val rowGlowOn = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4f), 0, dp(4f))
            }
            rowGlowOn.addView(TextView(this@MainActivity).apply {
                text = "开启灵动岛环绕光线与光晕"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.2f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            rowGlowOn.addView(Switch(this@MainActivity).apply {
                isChecked = initCfg.glowEnabled
                setOnCheckedChangeListener { _, checked ->
                    ensureTopIslandVisibleForLiveTuning()
                    OrbConfig.setIslandGlow(this@MainActivity, enabled = checked)
                }
            })
            addView(rowGlowOn)

            val rowGlowBreathe = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4f), 0, dp(6f))
            }
            rowGlowBreathe.addView(TextView(this@MainActivity).apply {
                text = "光线流光旋转与呼吸动效（关闭则静态零耗电）"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            rowGlowBreathe.addView(Switch(this@MainActivity).apply {
                isChecked = initCfg.glowBreathe
                setOnCheckedChangeListener { _, checked ->
                    ensureTopIslandVisibleForLiveTuning()
                    OrbConfig.setIslandGlow(this@MainActivity, breathe = checked)
                }
            })
            addView(rowGlowBreathe)

            // 颜色预设横向滚动条
            val presetScroll = HorizontalScrollView(this@MainActivity).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(0, dp(4f), 0, dp(8f))
            }
            val presetRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val presets = listOf(
                Triple("rainbow", "🌈 Apple流光", 0xFF0A84FF.toInt()),
                Triple("#00D4FF", "冰晶青", Color.parseColor("#00D4FF")),
                Triple("#A855F7", "极光紫", Color.parseColor("#A855F7")),
                Triple("#FF6B2C", "炽焰橙", Color.parseColor("#FF6B2C")),
                Triple("#10B981", "翡翠绿", Color.parseColor("#10B981")),
                Triple("#FF2D85", "玫瑰粉", Color.parseColor("#FF2D85")),
                Triple("#FFD60A", "炫金黄", Color.parseColor("#FFD60A")),
                Triple("#FFFFFF", "纯白霜", Color.parseColor("#FFFFFF"))
            )
            glowPresetViews.clear()
            for ((key, label, colorInt) in presets) {
                val chip = TextView(this@MainActivity).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(dp(11f), dp(6f), dp(11f), dp(6f))
                    setOnClickListener {
                        ensureTopIslandVisibleForLiveTuning()
                        if (key == "rainbow") {
                            OrbConfig.setIslandGlow(
                                this@MainActivity,
                                enabled = true,
                                mode = OrbConfig.GLOW_MODE_RAINBOW
                            )
                        } else {
                            OrbConfig.setIslandGlow(
                                this@MainActivity,
                                enabled = true,
                                mode = OrbConfig.GLOW_MODE_CUSTOM,
                                color = colorInt
                            )
                            glowHexInput.setText(OrbConfig.formatHexColor(colorInt))
                        }
                        refreshGlowPresetSelection()
                    }
                }
                glowPresetViews += key to chip
                presetRow.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { rightMargin = dp(7f) }
                )
            }
            presetScroll.addView(presetRow)
            addView(presetScroll)

            // 自定义 HEX 颜色输入行
            val hexRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2f), 0, dp(6f))
            }
            glowPreviewDot = View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(26f), dp(26f)).apply {
                    rightMargin = dp(8f)
                }
            }
            hexRow.addView(glowPreviewDot)

            glowHexInput = EditText(this@MainActivity).apply {
                setText(OrbConfig.formatHexColor(initCfg.glowColor))
                hint = "#0A84FF"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(Color.parseColor("#111318"))
                setSingleLine(true)
                setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F3F4F8"))
                    cornerRadius = dp(10f).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = dp(8f)
                }
            }
            hexRow.addView(glowHexInput)

            val btnApplyHex = createSmallButton("应用颜色", "#111318", "#FFFFFF").apply {
                setOnClickListener {
                    val parsed = OrbConfig.parseHexColorOrNull(glowHexInput.text?.toString().orEmpty())
                    if (parsed == null) {
                        Toast.makeText(this@MainActivity, "请输入有效 HEX 颜色，如 #00D4FF", Toast.LENGTH_SHORT).show()
                    } else {
                        ensureTopIslandVisibleForLiveTuning()
                        OrbConfig.setIslandGlow(
                            this@MainActivity,
                            enabled = true,
                            mode = OrbConfig.GLOW_MODE_CUSTOM,
                            color = parsed
                        )
                        refreshGlowPresetSelection()
                    }
                }
            }
            hexRow.addView(btnApplyHex, LinearLayout.LayoutParams(dp(86f), dp(36f)))
            addView(hexRow)

            // 环绕光线粗细滑块 (0.5 dp - 6.0 dp，步进 0.1 dp)
            val (bwRow, _, _) = makeDecimalSliderRow(
                label = "环绕光线粗细",
                minTenths = 5,
                maxTenths = 60,
                initialTenths = (initCfg.borderWidthDp * 10f).toInt(),
                unit = "dp"
            ) { tenths ->
                ensureTopIslandVisibleForLiveTuning()
                OrbConfig.setIslandGlow(this@MainActivity, enabled = true, borderWidthDp = tenths / 10f)
            }
            addView(bwRow)

            // 光晕散射强度滑块 (20% - 150%)
            val (gRow, _, _) = makeSliderRow(
                "外围光晕强度",
                20,
                150,
                (initCfg.glowIntensity * 100f).toInt(),
                "%"
            ) { pct ->
                ensureTopIslandVisibleForLiveTuning()
                OrbConfig.setIslandGlow(this@MainActivity, enabled = true, intensity = pct / 100f)
            }
            addView(gRow)

            // --- AMOLED 熄屏显示 (AOD) 灵动岛光线 ---
            addView(makeSubDivider())
            val rowAodOn = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6f), 0, dp(4f))
            }
            val colAod = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            colAod.addView(TextView(this@MainActivity).apply {
                text = "AMOLED 熄屏显示 (AOD) 保留灵动岛光线"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.4f)
                typeface = Typeface.DEFAULT_BOLD
            })
            colAod.addView(TextView(this@MainActivity).apply {
                text = "熄屏显示时自动降亮柔光 + 0 FPS 静态省电 + 每 2 分钟 ±2px 防烧屏微移"
                setTextColor(Color.parseColor("#6B7280"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.4f)
            })
            rowAodOn.addView(colAod)
            rowAodOn.addView(Switch(this@MainActivity).apply {
                isChecked = initCfg.aodEnabled
                setOnCheckedChangeListener { _, checked ->
                    OrbConfig.setIslandAod(this@MainActivity, enabled = checked)
                }
            })
            addView(rowAodOn)

            val (aodBrightRow, _, _) = makeSliderRow(
                "熄屏柔光亮度",
                15,
                90,
                (initCfg.aodBrightness * 100f).toInt(),
                "%"
            ) { pct ->
                OrbConfig.setIslandAod(this@MainActivity, brightness = pct / 100f)
            }
            addView(aodBrightRow)

            refreshGlowPresetSelection()
        }
        container.addView(islandCard, cardOuterLp())

        // 2. 长按电源键 AI 智能体一键自动切换卡片
        val switchCard = makeSectionCard()
        switchCard.addView(makeSectionTitle("长按电源键 AI 唤醒模式（点击即刻自动切换）"))
        switchCard.addView(TextView(this).apply {
            text = "无需重启手机，切换后直接长按 0.5 秒电源键即可唤醒所选 AI 智能体"
            setTextColor(Color.parseColor("#6B7280"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(3f), 0, dp(12f))
        })

        switchCard.addView(
            buildModeOptionItem(
                mode = OrbConfig.MODE_DEEPSEEK,
                title = "DeepSeek AI 智能体（API 流式直连）",
                desc = "长按电源键从灵动岛展开光球 + 毛玻璃对话卡，支持语音识别输入、V4.1 Flash / V4 Pro 流式解答与朗读"
            )
        )
        switchCard.addView(
            buildModeOptionItem(
                mode = OrbConfig.MODE_GEMINI,
                title = "Google Gemini（谷歌官方智能体）",
                desc = "长按电源键拦截蓝心小V，顶部展开灵动岛全彩光球并自动拉起 Google Gemini 语音/主界面"
            )
        )
        switchCard.addView(
            buildModeOptionItem(
                mode = OrbConfig.MODE_XIAOV,
                title = "蓝心小V · 原生模式（仅替换灵动岛光球）",
                desc = "保留 OriginOS 5 原生蓝心小V语音条与系统控制，将跑马灯替换为灵动岛融合光球"
            )
        )

        // 智能自动切换兜底开关
        val autoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(10f), dp(4f), dp(2f))
        }
        val autoLabelCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        autoLabelCol.addView(TextView(this).apply {
            text = "智能自动切换兜底"
            setTextColor(Color.parseColor("#111318"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        })
        autoLabelCol.addView(TextView(this).apply {
            text = "若所选智能体未配置或未安装，长按电源键自动无缝切换到可用引擎"
            setTextColor(Color.parseColor("#6B7280"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        })
        autoRow.addView(autoLabelCol)

        val autoSwitch = Switch(this).apply {
            isChecked = OrbConfig.isAutoFallbackEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                OrbConfig.setAutoFallbackEnabled(this@MainActivity, checked)
            }
        }
        autoRow.addView(autoSwitch)
        switchCard.addView(autoRow)
        container.addView(switchCard, cardOuterLp())

        // 3. DeepSeek API 详细配置面板
        deepSeekConfigBox = makeSectionCard().apply {
            addView(makeSectionTitle("DeepSeek API 连接设置"))

            addView(TextView(this@MainActivity).apply {
                text = "API Key（本地私密保存，跨进程绝不外泄）"
                setTextColor(Color.parseColor("#4B5563"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(8f), 0, dp(4f))
            })

            val keyInput = EditText(this@MainActivity).apply {
                setText(OrbConfig.getDeepSeekApiKey(this@MainActivity))
                hint = "sk-..."
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTextColor(Color.parseColor("#111318"))
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                setSingleLine(true)
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F3F4F8"))
                    cornerRadius = dp(12f).toFloat()
                }
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        OrbConfig.setDeepSeekApiKey(this@MainActivity, s?.toString().orEmpty())
                    }
                })
            }
            addView(keyInput)

            // V4.1 Flash / V4 Pro 模型选择行
            val modelRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10f), 0, dp(4f))
            }
            modelRow.addView(TextView(this@MainActivity).apply {
                text = "默认模型"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })

            lateinit var btnFlash: TextView
            lateinit var btnPro: TextView
            fun refreshModelBtns() {
                val isPro = OrbConfig.getDeepSeekModel(this@MainActivity) == OrbConfig.MODEL_PRO
                stylePillToggle(btnFlash, !isPro)
                stylePillToggle(btnPro, isPro)
            }
            btnFlash = makeTogglePill("V4.1 Flash").apply {
                setOnClickListener {
                    OrbConfig.setDeepSeekModel(this@MainActivity, OrbConfig.MODEL_FLASH)
                    refreshModelBtns()
                }
            }
            btnPro = makeTogglePill("V4 Pro").apply {
                setOnClickListener {
                    OrbConfig.setDeepSeekModel(this@MainActivity, OrbConfig.MODEL_PRO)
                    refreshModelBtns()
                }
            }
            refreshModelBtns()
            modelRow.addView(btnFlash, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(8f) })
            modelRow.addView(btnPro)
            addView(modelRow)

            val btnTestDs = createSmallButton("立即打开 DeepSeek 光球浮窗测试", "#0A84FF", "#FFFFFF").apply {
                setOnClickListener {
                    startActivity(Intent(this@MainActivity, DeepSeekAssistantActivity::class.java))
                }
            }
            addView(
                btnTestDs,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(44f)
                ).apply { topMargin = dp(10f) }
            )
        }
        container.addView(deepSeekConfigBox, cardOuterLp())

        // 4. Google Gemini 唤醒偏好设置面板
        geminiConfigBox = makeSectionCard().apply {
            addView(makeSectionTitle("Google Gemini 唤醒设置"))

            val installed = GeminiLauncher.isGeminiAvailable(this@MainActivity)
            addView(TextView(this@MainActivity).apply {
                text = if (installed) {
                    "✓ 已检测到手机已安装 Google Gemini，长按电源键可直接唤醒"
                } else {
                    "⚠ 当前未检测到 Google Gemini 应用，若开启自动切换将自动回退至 DeepSeek / 蓝心小V"
                }
                setTextColor(Color.parseColor(if (installed) "#0D7A3E" else "#B54708"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(0, dp(6f), 0, dp(8f))
            })

            val voiceOverlayRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4f), 0, dp(4f))
            }
            voiceOverlayRow.addView(TextView(this@MainActivity).apply {
                text = "尝试拉起 Google 免提浮层（国行系统建议关闭，直接打开 Gemini 主界面更稳）"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            voiceOverlayRow.addView(Switch(this@MainActivity).apply {
                isChecked = OrbConfig.isGeminiVoiceOverlayPreferred(this@MainActivity)
                setOnCheckedChangeListener { _, checked ->
                    OrbConfig.setGeminiVoiceOverlayPreferred(this@MainActivity, checked)
                }
            })
            addView(voiceOverlayRow)

            val showOrbRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4f), 0, dp(6f))
            }
            showOrbRow.addView(TextView(this@MainActivity).apply {
                text = "唤醒 Gemini 时同步在顶部展开灵动岛光球动画"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            showOrbRow.addView(Switch(this@MainActivity).apply {
                isChecked = OrbConfig.isGeminiShowOrbEnabled(this@MainActivity)
                setOnCheckedChangeListener { _, checked ->
                    OrbConfig.setGeminiShowOrbEnabled(this@MainActivity, checked)
                }
            })
            addView(showOrbRow)

            val autoLiveRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4f), 0, dp(6f))
            }
            val colLive = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            colLive.addView(TextView(this@MainActivity).apply {
                text = "唤醒后自动进入 Gemini Live 语音对话"
                setTextColor(Color.parseColor("#111318"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.4f)
                typeface = Typeface.DEFAULT_BOLD
            })
            colLive.addView(TextView(this@MainActivity).apply {
                text = "需在 LSPosed 勾选「Google」；平时手动打开 Gemini 不受影响"
                setTextColor(Color.parseColor("#6B7280"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.4f)
            })
            autoLiveRow.addView(colLive)
            autoLiveRow.addView(Switch(this@MainActivity).apply {
                isChecked = OrbConfig.isGeminiAutoLiveEnabled(this@MainActivity)
                setOnCheckedChangeListener { _, checked ->
                    OrbConfig.setGeminiAutoLiveEnabled(this@MainActivity, checked)
                }
            })
            addView(autoLiveRow)

            val btnTestGemini = createSmallButton("立即测试唤醒 Google Gemini Live", "#111318", "#FFFFFF").apply {
                setOnClickListener {
                    val ok = GeminiLauncher.launchGemini(
                        this@MainActivity,
                        preferVoiceOverlay = OrbConfig.isGeminiVoiceOverlayPreferred(this@MainActivity),
                        showTopOrbPulse = OrbConfig.isGeminiShowOrbEnabled(this@MainActivity),
                        autoEnterLive = OrbConfig.isGeminiAutoLiveEnabled(this@MainActivity)
                    )
                    if (!ok) {
                        Toast.makeText(this@MainActivity, "未能启动 Google Gemini，请确认应用已启用", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            addView(
                btnTestGemini,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(44f)
                ).apply { topMargin = dp(8f) }
            )
        }
        container.addView(geminiConfigBox, cardOuterLp())

        // 5. 全局独立悬浮窗预览按钮
        val overlayCard = makeSectionCard()
        val btnOverlay = createSmallButton("开启 / 关闭全局悬浮窗光球预览", "#EEF0F5", "#111318").apply {
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(
                        this@MainActivity,
                        "请先授予“显示在其他应用上层”权限",
                        Toast.LENGTH_LONG
                    ).show()
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                } else {
                    if (overlayController.isShowing()) {
                        overlayController.hide()
                    } else {
                        overlayController.show(voicePulse = inlineOrbView.isDemoVoiceActive())
                    }
                }
            }
        }
        overlayCard.addView(btnOverlay, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(44f)
        ))
        container.addView(overlayCard, cardOuterLp())

        scrollView.addView(container)
        rootFrame.addView(scrollView)

        // 6. 顶层穿透：灵动岛无缝融合实时光球预览层
        val ic = OrbConfig.getIslandConfig(this)
        inlineOrbView = OrbView(this).apply {
            anchorToPhysicalScreenTop = true
            keepCapsuleAtZero = ic.enabled
            applyIslandGeometry(ic.widthDp, ic.heightDp, ic.topDp, ic.offsetXDp)
            themeStyle = OrbView.ThemeStyle.LIGHT
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                tempOrb.recommendedWindowHeightPx(screenW),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            )
        }
        rootFrame.addView(inlineOrbView)

        setContentView(rootFrame)

        refreshSelectedModeUi()
        updateStatusBadge()
        updateIslandStatusUi()

        // 进入设置页自动从顶部灵动岛Q弹展开一次动画供直观预览
        inlineOrbView.postDelayed({
            setSystemIslandSuppressed(true)
            inlineOrbView.show()
        }, 180L)
    }

    private fun setSystemIslandSuppressed(suppressed: Boolean) {
        OrbConfig.sendIslandCommand(this, OrbConfig.CMD_SUPPRESS) {
            putExtra("suppressed", suppressed)
        }
    }

    /**
     * 拖动灵动岛调节滑块或换色时，自动收起预览光球并显示顶部真实 SystemUI 灵动岛，方便实时观察效果
     */
    private fun ensureTopIslandVisibleForLiveTuning() {
        if (::inlineOrbView.isInitialized && inlineOrbView.isOrbVisible()) {
            inlineOrbView.hide {
                setSystemIslandSuppressed(false)
            }
            btnToggleOrb.text = "展开待机动画"
            btnVoiceAnim.text = "全彩语音动画"
        } else {
            setSystemIslandSuppressed(false)
        }
    }

    private fun makeDecimalSliderRow(
        label: String,
        minTenths: Int,
        maxTenths: Int,
        initialTenths: Int,
        unit: String,
        onChanged: (Int) -> Unit
    ): Triple<LinearLayout, SeekBar, TextView> {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(3f), 0, dp(4f))
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#374151"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valueTv = TextView(this).apply {
            text = String.format("%.1f %s", initialTenths / 10f, unit)
            setTextColor(Color.parseColor("#0A84FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
        }
        topRow.addView(valueTv)
        box.addView(topRow)

        val seek = SeekBar(this).apply {
            max = maxTenths - minTenths
            progress = (initialTenths - minTenths).coerceIn(0, maxTenths - minTenths)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val tenths = minTenths + p
                    valueTv.text = String.format("%.1f %s", tenths / 10f, unit)
                    if (fromUser) {
                        onChanged(tenths)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        box.addView(seek)
        return Triple(box, seek, valueTv)
    }

    override fun onResume() {
        super.onResume()
        OrbConfig.sendIslandCommand(this, OrbConfig.CMD_PING)
        if (inlineOrbView.isOrbVisible()) {
            setSystemIslandSuppressed(true)
        }
        updateStatusBadge()
        refreshSelectedModeUi()
        updateIslandStatusUi()
    }

    override fun onPause() {
        setSystemIslandSuppressed(false)
        super.onPause()
    }

    private fun updateIslandStatusUi() {
        val sysUiOn = OrbConfig.isSystemUiHookActive(this)
        val islandOn = OrbConfig.isResidentIslandEnabled(this)
        when {
            sysUiOn && islandOn -> {
                islandStatusText.text = "✓ SystemUI 原生灵动岛已激活（免无障碍 · 拖动下方滑块可实时调节位置尺寸与外围光晕）"
                islandStatusText.setTextColor(Color.parseColor("#0D7A3E"))
            }
            sysUiOn && !islandOn -> {
                islandStatusText.text = "○ SystemUI 已注入，常驻胶囊开关当前已关闭"
                islandStatusText.setTextColor(Color.parseColor("#6B7280"))
            }
            else -> {
                islandStatusText.text = "⚠ 请在 LSPosed 中勾选「系统界面 (com.android.systemui)」并重启系统界面以激活原生灵动岛"
                islandStatusText.setTextColor(Color.parseColor("#B54708"))
            }
        }
    }

    private fun refreshGlowPresetSelection() {
        val cfg = OrbConfig.getIslandConfig(this)
        val activeHex = OrbConfig.formatHexColor(cfg.glowColor)
        glowPreviewDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(cfg.glowColor)
            setStroke(dp(1.5f), Color.parseColor("#D1D5DB"))
        }
        for ((key, tv) in glowPresetViews) {
            val selected = if (cfg.glowMode == OrbConfig.GLOW_MODE_RAINBOW) {
                key == "rainbow"
            } else {
                key.equals(activeHex, ignoreCase = true)
            }
            tv.setTextColor(Color.parseColor(if (selected) "#FFFFFF" else "#374151"))
            tv.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (selected) "#0A84FF" else "#F1F3F7"))
                cornerRadius = dp(99f).toFloat()
            }
        }
    }

    private fun makeSubDivider(): View = View(this).apply {
        setBackgroundColor(Color.parseColor("#ECEEF3"))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(1f)
        ).apply { topMargin = dp(4f); bottomMargin = dp(4f) }
    }

    private fun makeSliderRow(
        label: String,
        minVal: Int,
        maxVal: Int,
        initialVal: Int,
        unit: String,
        onChanged: (Int) -> Unit
    ): Triple<LinearLayout, SeekBar, TextView> {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(3f), 0, dp(4f))
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#374151"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valueTv = TextView(this).apply {
            text = "$initialVal $unit"
            setTextColor(Color.parseColor("#0A84FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
        }
        topRow.addView(valueTv)
        box.addView(topRow)

        val seek = SeekBar(this).apply {
            max = maxVal - minVal
            progress = (initialVal - minVal).coerceIn(0, maxVal - minVal)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = minVal + p
                    valueTv.text = "$v $unit"
                    if (fromUser) {
                        onChanged(v)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        box.addView(seek)
        return Triple(box, seek, valueTv)
    }

    private fun buildModeOptionItem(mode: String, title: String, desc: String): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            setOnClickListener {
                OrbConfig.setAiMode(this@MainActivity, mode)
                refreshSelectedModeUi()
                updateStatusBadge()
                val label = when (mode) {
                    OrbConfig.MODE_DEEPSEEK -> "DeepSeek AI 智能体"
                    OrbConfig.MODE_GEMINI -> "Google Gemini"
                    else -> "蓝心小V 原生模式"
                }
                Toast.makeText(
                    this@MainActivity,
                    "已切换长按电源键为：$label",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val radio = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(26f), dp(26f)).apply {
                rightMargin = dp(10f)
            }
        }
        modeRadios[mode] = radio
        box.addView(radio)

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#111318"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.DEFAULT_BOLD
        })
        textCol.addView(TextView(this).apply {
            text = desc
            setTextColor(Color.parseColor("#6B7280"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(dp(2f).toFloat(), 1f)
            setPadding(0, dp(3f), 0, 0)
        })
        box.addView(textCol)

        modeCards[mode] = box
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                box,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(9f) }
            )
        }
    }

    private fun refreshSelectedModeUi() {
        val current = OrbConfig.getAiMode(this)
        for ((mode, card) in modeCards) {
            val selected = mode == current
            card.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (selected) "#EDF5FF" else "#F7F8FB"))
                cornerRadius = dp(16f).toFloat()
                setStroke(
                    dp(if (selected) 1.6f else 1f),
                    Color.parseColor(if (selected) "#0A84FF" else "#E5E7EB")
                )
            }
            modeRadios[mode]?.apply {
                text = if (selected) "◉" else "○"
                setTextColor(Color.parseColor(if (selected) "#0A84FF" else "#9CA3AF"))
            }
        }
    }

    private fun updateStatusBadge() {
        val active = isModuleActive() || OrbConfig.hasHookReportedActive(this)
        val modeName = when (OrbConfig.getAiMode(this)) {
            OrbConfig.MODE_DEEPSEEK -> "DeepSeek 智能体"
            OrbConfig.MODE_GEMINI -> "Google Gemini"
            else -> "蓝心小V + 灵动岛光球"
        }
        statusBadge.text = if (active) {
            "● LSPosed 已激活 · 当前长按电源键 → $modeName"
        } else {
            "○ 待激活：请在 LSPosed 中启用本模块并勾选「蓝心小V」"
        }
        statusBadge.setTextColor(
            Color.parseColor(if (active) "#0D7A3E" else "#B54708")
        )
        statusBadge.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (active) "#E7F7EE" else "#FEF3C7"))
            cornerRadius = dp(99f).toFloat()
        }
    }

    private fun makeSectionCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(22f).toFloat()
                setStroke(dp(1f), Color.parseColor("#ECEEF3"))
            }
        }
    }

    private fun cardOuterLp(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14f) }

    private fun makeSectionTitle(title: String): TextView {
        return TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#111318"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun makeTogglePill(label: String): TextView {
        return TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
        }
    }

    private fun stylePillToggle(tv: TextView, selected: Boolean) {
        tv.setTextColor(Color.parseColor(if (selected) "#FFFFFF" else "#4B5563"))
        tv.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (selected) "#0A84FF" else "#F1F3F7"))
            cornerRadius = dp(99f).toFloat()
        }
    }

    private fun createSmallButton(text: String, bgHex: String, fgHex: String): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextColor(Color.parseColor(fgHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            stateListAnimator = null
            setPadding(dp(8f), 0, dp(8f), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(13f).toFloat()
            }
        }
    }

    override fun onDestroy() {
        overlayController.destroy()
        super.onDestroy()
    }
}
