package com.shibo.aiorb

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat

class MainActivity : AppCompatActivity() {

    private lateinit var inlineOrbView: OrbView
    private lateinit var overlayController: OverlayController
    private lateinit var statusBadge: TextView

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density).toInt()

    /**
     * 被 LSPosed Hook 后会自动返回 true
     */
    fun isModuleActive(): Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        overlayController = OverlayController(applicationContext)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // 顶部全屏内嵌光球预览层
        inlineOrbView = OrbView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(inlineOrbView)

        // 中下部控制面板
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28f), dp(24f), dp(28f), dp(44f))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            )
        }

        statusBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
        }
        updateStatusBadge()
        panel.addView(
            statusBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14f)
            }
        )

        val title = TextView(this).apply {
            text = "Apple AI 液态光球 · OriginOS 5 模块"
            setTextColor(Color.parseColor("#111111"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            gravity = Gravity.CENTER
        }
        panel.addView(title)

        val subtitle = TextView(this).apply {
            text = "在 LSPosed 中启用本模块并勾选「蓝心小V」后\n长按电源键唤醒即刻替换跑马灯为顶部液态光球"
            setTextColor(Color.parseColor("#666666"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(3f).toFloat(), 1f)
            setPadding(0, dp(8f), 0, dp(22f))
        }
        panel.addView(subtitle)

        val btnInline = createRoundedButton(
            text = "页面内预览光球",
            bgColor = Color.parseColor("#111111"),
            textColor = Color.WHITE
        ).apply {
            setOnClickListener {
                if (inlineOrbView.isOrbVisible()) {
                    inlineOrbView.hide()
                } else {
                    inlineOrbView.show()
                }
            }
        }
        panel.addView(
            btnInline,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48f)
            ).apply {
                bottomMargin = dp(10f)
            }
        )

        val btnOverlay = createRoundedButton(
            text = "独立悬浮窗预览",
            bgColor = Color.parseColor("#F2F3F5"),
            textColor = Color.parseColor("#111111")
        ).apply {
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(
                        this@MainActivity,
                        "请先授予“悬浮窗 / 显示在其他应用上层”权限",
                        Toast.LENGTH_LONG
                    ).show()
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                } else {
                    if (overlayController.isShowing()) {
                        overlayController.hide()
                    } else {
                        overlayController.show()
                    }
                }
            }
        }
        panel.addView(
            btnOverlay,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48f)
            )
        )

        root.addView(panel)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        updateStatusBadge()
    }

    private fun updateStatusBadge() {
        val active = isModuleActive()
        statusBadge.text = if (active) {
            "● LSPosed 模块已激活（长按电源键唤醒蓝心小V即可体验）"
        } else {
            "○ 待激活：请在 LSPosed 中开启本模块并勾选「蓝心小V」"
        }
        statusBadge.setTextColor(
            Color.parseColor(if (active) "#0D7A3E" else "#B54708")
        )
        statusBadge.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (active) "#E7F7EE" else "#FEF3C7"))
            cornerRadius = dp(99f).toFloat()
        }
    }

    private fun createRoundedButton(text: String, bgColor: Int, textColor: Int): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            stateListAnimator = null
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(14f).toFloat()
            }
        }
    }

    override fun onDestroy() {
        overlayController.destroy()
        super.onDestroy()
    }
}
