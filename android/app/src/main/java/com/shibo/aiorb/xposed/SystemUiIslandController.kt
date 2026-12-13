package com.shibo.aiorb.xposed

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.shibo.aiorb.OrbView
import com.shibo.aiorb.ai.GeminiLauncher
import com.shibo.aiorb.config.OrbConfig
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * 运行在 com.android.systemui 进程内的原生灵动岛控制器（v1.4.0 · 彻底告别无障碍服务）：
 *
 * 核心能力：
 * 1. 使用 SystemUI 专属系统窗口层级 TYPE_NAVIGATION_BAR_PANEL (2024, mBaseLayer=251000)，
 *    稳居状态栏与系统 SmartIsland 之上，永不被后台清理、无需任何无障碍权限；
 * 2. 支持实时自由调节宽度、高度、顶部边距、左右偏移，以及自定义颜色/Apple流光外围光晕与呼吸强度；
 * 3. 单窗 0ms 连续变身：点击灵动岛或长按电源键瞬间直接在 SystemUI 原位将胶囊Q弹展开为 3D 液态光球；
 * 4. 长按灵动岛直接展开横向 AI 快切胶囊（DeepSeek / Gemini / 蓝心小V / 设置），单手一键秒切；
 * 5. 下滑直接调用系统 StatusBarManager 展开通知栏，左右两侧状态栏 100% 原生透传无遮挡。
 */
@SuppressLint("StaticFieldLeak")
object SystemUiIslandController {

    private const val TAG = "AIOrb-SysUI"
    private const val SELF_PKG = "com.shibo.aiorb"
    private const val CLS_MAIN_ACTIVITY = "com.shibo.aiorb.MainActivity"
    private const val CLS_DEEPSEEK_ACTIVITY = "com.shibo.aiorb.DeepSeekAssistantActivity"

    private const val TYPE_NAV_BAR_PANEL = 2024
    private const val TYPE_KEYGUARD_DIALOG = 2009

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var initialized = false
    private var appCtx: Context? = null
    private var windowManager: WindowManager? = null

    private var config: OrbConfig.IslandConfig = OrbConfig.IslandConfig()
    private var temporarilySuppressed = false
    private var isDozeAod = false
    private var isScreenFullyOff = false
    private var aodShiftIndex = 0
    private val aodShiftOffsetsPx = arrayOf(
        0 to 0, 2 to 0, 2 to 2, 0 to 2, -2 to 2, -2 to 0, -2 to -1, 0 to -1, 2 to -1
    )
    private val aodBurnInRunnable = object : Runnable {
        override fun run() {
            if (!isDozeAod || !config.aodEnabled) return
            aodShiftIndex = (aodShiftIndex + 1) % aodShiftOffsetsPx.size
            applyLayoutAndVisibility()
            mainHandler.postDelayed(this, 120_000L)
        }
    }

    private var capsuleView: IslandCapsuleView? = null
    private var capsuleLp: WindowManager.LayoutParams? = null
    private var isCapsuleAttached = false

    private var morphOrbView: OrbView? = null
    private var isMorphOrbAttached = false
    private var hideMorphRunnable: Runnable? = null
    private var hideWatchdogRunnable: Runnable? = null

    private var quickPillRoot: FrameLayout? = null
    private var isQuickPillAttached = false
    private var autoCloseQuickPillRunnable: Runnable? = null

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val ctx = context.applicationContext ?: context
        appCtx = ctx
        windowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        mainHandler.post {
            loadConfigFromBestSource(ctx)
            registerReceivers(ctx)
            registerDisplayStateMonitor(ctx)
            ensureCapsuleAttached()
            applyLayoutAndVisibility()
            reportActiveToSelf(ctx)
            log("SystemUI native Dynamic Island initialized (w=${config.widthDp}, h=${config.heightDp}, glow=${config.glowEnabled}, aod=${config.aodEnabled})")
        }
    }

    private fun dp(v: Float): Float {
        val dm = appCtx?.resources?.displayMetrics ?: return v * 3f
        return v * dm.density
    }

    private fun loadConfigFromBestSource(ctx: Context) {
        // 1. Settings.System 镜像（最快且无跨进程权限障碍）
        runCatching {
            val raw = Settings.System.getString(ctx.contentResolver, OrbConfig.SYSTEM_SETTING_ROUTE_KEY)
            if (!raw.isNullOrBlank()) {
                config = OrbConfig.IslandConfig.fromJson(JSONObject(raw))
                return
            }
        }

        // 2. OrbConfigProvider
        runCatching {
            val bundle = ctx.contentResolver.call(
                Uri.parse("content://${OrbConfig.AUTHORITY}"),
                OrbConfig.METHOD_GET_ISLAND_CONFIG,
                null,
                null
            )
            val raw = bundle?.getString(OrbConfig.EXTRA_CONFIG_JSON)
            if (!raw.isNullOrBlank()) {
                config = OrbConfig.IslandConfig.fromJson(JSONObject(raw))
                return
            }
        }
    }

    private fun registerDisplayStateMonitor(ctx: Context) {
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
        fun updateFromDisplayState(state: Int) {
            val newDoze = state == Display.STATE_DOZE || state == Display.STATE_DOZE_SUSPEND
            val newOff = state == Display.STATE_OFF
            if (newDoze != isDozeAod || newOff != isScreenFullyOff) {
                isDozeAod = newDoze
                isScreenFullyOff = newOff
                mainHandler.removeCallbacks(aodBurnInRunnable)
                if (isDozeAod && config.aodEnabled) {
                    mainHandler.postDelayed(aodBurnInRunnable, 120_000L)
                } else {
                    aodShiftIndex = 0
                }
                applyLayoutAndVisibility()
            }
        }
        runCatching {
            dm.getDisplay(Display.DEFAULT_DISPLAY)?.let { updateFromDisplayState(it.state) }
            dm.registerDisplayListener(object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) {}
                override fun onDisplayRemoved(displayId: Int) {}
                override fun onDisplayChanged(displayId: Int) {
                    if (displayId != Display.DEFAULT_DISPLAY) return
                    val disp = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return
                    updateFromDisplayState(disp.state)
                }
            }, mainHandler)
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerReceivers(ctx: Context) {
        val filter = IntentFilter().apply {
            addAction(OrbConfig.ACTION_ISLAND_CONFIG_CHANGED)
            addAction(OrbConfig.ACTION_ISLAND_COMMAND)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                mainHandler.post {
                    when (action) {
                        OrbConfig.ACTION_ISLAND_CONFIG_CHANGED -> {
                            val jsonStr = intent.getStringExtra(OrbConfig.EXTRA_CONFIG_JSON)
                            if (!jsonStr.isNullOrBlank()) {
                                runCatching {
                                    config = OrbConfig.IslandConfig.fromJson(JSONObject(jsonStr))
                                }
                            } else {
                                appCtx?.let { loadConfigFromBestSource(it) }
                            }
                            applyLayoutAndVisibility()
                            morphOrbView?.applyIslandGeometry(
                                config.widthDp,
                                config.heightDp,
                                config.topDp,
                                config.offsetXDp
                            )
                        }
                        OrbConfig.ACTION_ISLAND_COMMAND -> {
                            handleCommand(intent)
                        }
                        Intent.ACTION_CONFIGURATION_CHANGED -> {
                            applyLayoutAndVisibility()
                        }
                        Intent.ACTION_USER_PRESENT -> {
                            isDozeAod = false
                            isScreenFullyOff = false
                            aodShiftIndex = 0
                            mainHandler.removeCallbacks(aodBurnInRunnable)
                            applyLayoutAndVisibility()
                        }
                        Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON -> {
                            val dm = appCtx?.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                            val st = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_ON
                            isDozeAod = st == Display.STATE_DOZE || st == Display.STATE_DOZE_SUSPEND
                            isScreenFullyOff = st == Display.STATE_OFF
                            mainHandler.removeCallbacks(aodBurnInRunnable)
                            if (isDozeAod && config.aodEnabled) {
                                mainHandler.postDelayed(aodBurnInRunnable, 120_000L)
                            } else if (!isDozeAod) {
                                aodShiftIndex = 0
                            }
                            applyLayoutAndVisibility()
                        }
                    }
                }
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(receiver, filter)
            }
        }
    }

    private fun handleCommand(intent: Intent) {
        when (intent.getStringExtra(OrbConfig.EXTRA_CMD)) {
            OrbConfig.CMD_PULSE_ORB -> {
                val dur = intent.getLongExtra("duration_ms", 4300L)
                playTimedOrbMorph(dur)
            }
            OrbConfig.CMD_SHOW_PERSISTENT_ORB -> {
                val voice = intent.getBooleanExtra("voice", false)
                showPersistentOrb(voice)
            }
            OrbConfig.CMD_HIDE_ORB -> {
                hideMorphOrbSmoothly()
            }
            OrbConfig.CMD_VOICE_AMP -> {
                val amp = intent.getFloatExtra("amp", 0f)
                morphOrbView?.setVoiceAmplitude(amp)
            }
            OrbConfig.CMD_GENERATING -> {
                val gen = intent.getBooleanExtra("generating", false)
                morphOrbView?.setGenerating(gen)
            }
            OrbConfig.CMD_SUPPRESS -> {
                temporarilySuppressed = intent.getBooleanExtra("suppressed", false)
                applyLayoutAndVisibility()
            }
            OrbConfig.CMD_PING -> {
                appCtx?.let { reportActiveToSelf(it) }
            }
        }
    }

    private fun reportActiveToSelf(ctx: Context) {
        runCatching {
            ctx.contentResolver.call(
                Uri.parse("content://${OrbConfig.AUTHORITY}"),
                OrbConfig.METHOD_REPORT_HOOK_ACTIVE,
                "systemui",
                Bundle().apply { putString("source", "systemui") }
            )
        }
    }

    private fun buildSystemWindowParams(
        width: Int,
        height: Int,
        flags: Int,
        windowType: Int = TYPE_NAV_BAR_PANEL
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            width,
            height,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 0
            title = "AIOrbSystemIsland"
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private fun addViewWithFallbackType(view: View, width: Int, height: Int, flags: Int): WindowManager.LayoutParams? {
        val wm = windowManager ?: return null
        val lpPrimary = buildSystemWindowParams(width, height, flags, TYPE_NAV_BAR_PANEL)
        val okPrimary = runCatching {
            wm.addView(view, lpPrimary)
            true
        }.getOrDefault(false)
        if (okPrimary) return lpPrimary

        val lpFallback = buildSystemWindowParams(width, height, flags, TYPE_KEYGUARD_DIALOG)
        val okFallback = runCatching {
            wm.addView(view, lpFallback)
            true
        }.getOrDefault(false)
        return if (okFallback) lpFallback else null
    }

    private fun computeGlowPaddingDp(): Float {
        return if (config.glowEnabled) (10f + config.borderWidthDp + config.glowIntensity * 12f) else 6f
    }

    private fun ensureCapsuleAttached() {
        if (isCapsuleAttached && capsuleView != null) return
        val ctx = appCtx ?: return
        val view = IslandCapsuleView(ctx)
        val padDp = computeGlowPaddingDp()
        val winW = dp(config.widthDp + padDp * 2f).toInt()
        val winH = dp(config.topDp + config.heightDp + padDp + 8f).toInt()
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        val lp = addViewWithFallbackType(view, winW, winH, flags)
        if (lp != null) {
            lp.x = dp(config.offsetXDp).toInt()
            runCatching { windowManager?.updateViewLayout(view, lp) }
            capsuleView = view
            capsuleLp = lp
            isCapsuleAttached = true
        }
    }

    private fun applyLayoutAndVisibility() {
        ensureCapsuleAttached()
        val view = capsuleView ?: return
        val lp = capsuleLp ?: return
        val ctx = appCtx ?: return

        val padDp = computeGlowPaddingDp()
        val targetW = dp(config.widthDp + padDp * 2f).toInt()
        val targetH = dp(config.topDp + config.heightDp + padDp + 8f).toInt()
        val (shiftX, shiftY) = if (isDozeAod && config.aodEnabled) aodShiftOffsetsPx[aodShiftIndex] else (0 to 0)
        val targetX = dp(config.offsetXDp).toInt() + shiftX
        val targetY = shiftY
        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val targetFlags = if (isDozeAod) {
            baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            baseFlags
        }

        if (lp.width != targetW || lp.height != targetH || lp.x != targetX || lp.y != targetY || lp.flags != targetFlags) {
            lp.width = targetW
            lp.height = targetH
            lp.x = targetX
            lp.y = targetY
            lp.flags = targetFlags
            runCatching { windowManager?.updateViewLayout(view, lp) }
        }

        val isLandscape = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val hideLand = config.landscapeHide && isLandscape
        val allowInCurrentPowerState = when {
            isScreenFullyOff -> false
            isDozeAod -> config.aodEnabled && config.glowEnabled
            else -> true
        }
        val shouldShow = config.enabled && allowInCurrentPowerState && !hideLand && !temporarilySuppressed && !isMorphOrbAttached && !isQuickPillAttached
        if (shouldShow) {
            if (isDozeAod) {
                view.animate().cancel()
                view.alpha = 1f
                view.scaleX = 1f
                view.scaleY = 1f
                view.visibility = View.VISIBLE
            } else {
                animateCapsuleIn(view)
            }
        } else {
            animateCapsuleOut(view, immediate = hideLand || !config.enabled || isScreenFullyOff || isDozeAod)
        }
        view.onConfigUpdated()
    }

    private fun animateCapsuleIn(view: IslandCapsuleView) {
        view.animate().cancel()
        if (view.visibility == View.VISIBLE && view.alpha >= 0.99f && view.scaleX >= 0.99f) {
            return
        }
        if (view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.scaleX = 0.82f
            view.scaleY = 0.82f
            view.visibility = View.VISIBLE
        }
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(240L)
            .setInterpolator(OvershootInterpolator(1.45f))
            .start()
    }

    private fun animateCapsuleOut(view: IslandCapsuleView, immediate: Boolean = false) {
        view.animate().cancel()
        if (view.visibility != View.VISIBLE) return
        if (immediate) {
            view.alpha = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            view.visibility = View.GONE
            return
        }
        view.animate()
            .alpha(0f)
            .scaleX(1.10f)
            .scaleY(0.84f)
            .setDuration(130L)
            .withEndAction {
                view.visibility = View.GONE
                view.scaleX = 1f
                view.scaleY = 1f
            }
            .start()
    }

    /**
     * 单窗 0ms 连续变身（定时脉冲模式，用于 Google Gemini 唤醒）
     */
    private fun playTimedOrbMorph(durationMs: Long) {
        hideMorphRunnable?.let { mainHandler.removeCallbacks(it) }
        ensureMorphOrbAttached()
        morphOrbView?.apply {
            applyIslandGeometry(config.widthDp, config.heightDp, config.topDp, config.offsetXDp)
            keepCapsuleAtZero = config.enabled
            setDemoVoiceSimulation(true)
            show()
            post { applyLayoutAndVisibility() }
        } ?: applyLayoutAndVisibility()
        val task = Runnable {
            hideMorphOrbSmoothly()
        }
        hideMorphRunnable = task
        mainHandler.postDelayed(task, durationMs)
    }

    /**
     * 单窗 0ms 连续变身（常驻对话模式，用于 DeepSeek 浮窗唤醒，由 Activity 驱动实时声波振幅与收起）
     */
    private fun showPersistentOrb(voicePulse: Boolean) {
        hideMorphRunnable?.let { mainHandler.removeCallbacks(it) }
        hideMorphRunnable = null
        ensureMorphOrbAttached()
        morphOrbView?.apply {
            applyIslandGeometry(config.widthDp, config.heightDp, config.topDp, config.offsetXDp)
            keepCapsuleAtZero = config.enabled
            setDemoVoiceSimulation(voicePulse)
            show()
            post { applyLayoutAndVisibility() }
        } ?: applyLayoutAndVisibility()
    }

    private fun hideMorphOrbSmoothly() {
        hideMorphRunnable?.let { mainHandler.removeCallbacks(it) }
        hideMorphRunnable = null
        hideWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        hideWatchdogRunnable = null
        val orb = morphOrbView
        if (orb == null || !isMorphOrbAttached) {
            applyLayoutAndVisibility()
            return
        }
        var restored = false
        val finishRestore = {
            if (!restored) {
                restored = true
                hideWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
                hideWatchdogRunnable = null
                // 先启动灵动岛回弹展开动画，下一帧再移除光球窗口，彻底消除闪烁空窗
                isMorphOrbAttached = false
                applyLayoutAndVisibility()
                val view = capsuleView
                if (view != null) {
                    view.post { removeMorphOrbImmediate() }
                } else {
                    removeMorphOrbImmediate()
                }
            }
        }
        val watchdog = Runnable { finishRestore() }
        hideWatchdogRunnable = watchdog
        mainHandler.postDelayed(watchdog, 680L)
        orb.hide {
            finishRestore()
        }
    }

    private fun ensureMorphOrbAttached() {
        if (isMorphOrbAttached && morphOrbView != null) return
        val ctx = appCtx ?: return
        val orb = OrbView(ctx).apply {
            anchorToPhysicalScreenTop = true
            keepCapsuleAtZero = config.enabled
            applyIslandGeometry(config.widthDp, config.heightDp, config.topDp, config.offsetXDp)
        }
        val dm = ctx.resources.displayMetrics
        val screenW = minOf(dm.widthPixels, dm.heightPixels)
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        val lp = addViewWithFallbackType(
            orb,
            WindowManager.LayoutParams.MATCH_PARENT,
            orb.recommendedWindowHeightPx(screenW),
            flags
        )
        if (lp != null) {
            morphOrbView = orb
            isMorphOrbAttached = true
        }
    }

    private fun removeMorphOrbImmediate() {
        val orb = morphOrbView
        if (orb != null) {
            runCatching { windowManager?.removeViewImmediate(orb) }
        }
        morphOrbView = null
        isMorphOrbAttached = false
    }

    /**
     * 长按灵动岛展开横向 AI 快切胶囊（DeepSeek | Gemini | 蓝心小V | ⚙）
     */
    private fun showQuickAiSwitcherPill() {
        val ctx = appCtx ?: return
        dismissQuickAiSwitcherPill()

        val root = FrameLayout(ctx).apply {
            setOnClickListener { dismissQuickAiSwitcherPill() }
        }

        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f).toInt(), dp(7f).toInt(), dp(8f).toInt(), dp(7f).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0B0D12"))
                cornerRadius = dp(99f)
                setStroke(dp(1.1f).toInt(), Color.parseColor("#44FFFFFF"))
            }
            elevation = dp(14f)
            scaleX = 0.55f
            scaleY = 0.65f
            alpha = 0f
        }

        fun addModeChip(mode: String?, label: String, accentHex: String) {
            val selected = mode != null && config.aiMode == mode
            val tv = TextView(ctx).apply {
                text = label
                setTextColor(Color.parseColor(if (selected) "#FFFFFF" else "#D0D5DD"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(11f).toInt(), dp(6f).toInt(), dp(11f).toInt(), dp(6f).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (selected) accentHex else "#1FFFFFFF"))
                    cornerRadius = dp(99f)
                }
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (mode != null) {
                        switchAiModeFromIsland(ctx, mode)
                    } else {
                        launchSettingsApp(ctx)
                    }
                    dismissQuickAiSwitcherPill()
                }
            }
            pill.addView(
                tv,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(3f).toInt()
                    marginEnd = dp(3f).toInt()
                }
            )
        }

        addModeChip(OrbConfig.MODE_DEEPSEEK, "DeepSeek", "#0A84FF")
        addModeChip(OrbConfig.MODE_GEMINI, "Gemini", "#7C3AED")
        addModeChip(OrbConfig.MODE_XIAOV, "小V", "#10B981")
        addModeChip(null, "⚙", "#374151")

        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = dp(config.topDp).toInt()
            }
        )

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        val lp = addViewWithFallbackType(
            root,
            WindowManager.LayoutParams.MATCH_PARENT,
            dp(config.topDp + 76f).toInt(),
            flags
        )
        if (lp != null) {
            quickPillRoot = root
            isQuickPillAttached = true
            applyLayoutAndVisibility()
            pill.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(240L)
                .setInterpolator(OvershootInterpolator(1.35f))
                .start()

            val autoClose = Runnable { dismissQuickAiSwitcherPill() }
            autoCloseQuickPillRunnable = autoClose
            mainHandler.postDelayed(autoClose, 5500L)
        }
    }

    private fun dismissQuickAiSwitcherPill() {
        autoCloseQuickPillRunnable?.let { mainHandler.removeCallbacks(it) }
        autoCloseQuickPillRunnable = null
        val root = quickPillRoot
        if (root != null && isQuickPillAttached) {
            runCatching { windowManager?.removeViewImmediate(root) }
        }
        quickPillRoot = null
        isQuickPillAttached = false
        applyLayoutAndVisibility()
    }

    private fun switchAiModeFromIsland(ctx: Context, mode: String) {
        config = config.copy(aiMode = mode)
        runCatching {
            ctx.contentResolver.call(
                Uri.parse("content://${OrbConfig.AUTHORITY}"),
                OrbConfig.METHOD_SET_AI_MODE,
                mode,
                Bundle().apply { putString("ai_mode", mode) }
            )
        }
        runCatching {
            Settings.System.putString(
                ctx.contentResolver,
                OrbConfig.SYSTEM_SETTING_ROUTE_KEY,
                config.toJson().toString()
            )
        }
        log("Quick-switched AI mode from Dynamic Island -> $mode")
    }

    private fun handleIslandTap() {
        val ctx = appCtx ?: return
        if (!config.tapWake) return
        loadConfigFromBestSource(ctx)

        when (config.aiMode) {
            OrbConfig.MODE_DEEPSEEK -> {
                if (config.hasDeepSeekKey || !config.autoFallback) {
                    showPersistentOrb(voicePulse = false)
                    launchDeepSeekActivity(ctx)
                } else if (GeminiLauncher.isGeminiAvailable(ctx)) {
                    launchGeminiWithIslandMorph(ctx)
                } else {
                    launchXiaoVAssist(ctx)
                }
            }
            OrbConfig.MODE_GEMINI -> {
                if (GeminiLauncher.isGeminiAvailable(ctx)) {
                    launchGeminiWithIslandMorph(ctx)
                } else if (config.autoFallback && config.hasDeepSeekKey) {
                    showPersistentOrb(voicePulse = false)
                    launchDeepSeekActivity(ctx)
                } else {
                    launchXiaoVAssist(ctx)
                }
            }
            else -> {
                launchXiaoVAssist(ctx)
            }
        }
    }

    private fun launchDeepSeekActivity(ctx: Context) {
        runCatching {
            val intent = Intent().apply {
                component = ComponentName(SELF_PKG, CLS_DEEPSEEK_ACTIVITY)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            ctx.startActivity(intent)
        }
    }

    private fun launchGeminiWithIslandMorph(ctx: Context) {
        if (config.geminiShowOrb) {
            playTimedOrbMorph(4300L)
        }
        GeminiLauncher.launchGemini(
            ctx,
            preferVoiceOverlay = config.geminiVoiceOverlay,
            showTopOrbPulse = false,
            autoEnterLive = config.geminiAutoLive
        )
    }

    private fun launchXiaoVAssist(ctx: Context) {
        val started = runCatching {
            val intent = Intent(Intent.ACTION_ASSIST).apply {
                component = ComponentName(
                    "com.vivo.ai.copilot",
                    "com.vivo.ai.copilot.transfer.EmptyLauncherActivity"
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)

        if (!started && config.hasDeepSeekKey) {
            showPersistentOrb(voicePulse = false)
            launchDeepSeekActivity(ctx)
        }
    }

    private fun launchSettingsApp(ctx: Context) {
        runCatching {
            val intent = Intent().apply {
                component = ComponentName(SELF_PKG, CLS_MAIN_ACTIVITY)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            ctx.startActivity(intent)
        }
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotificationsPanel(ctx: Context) {
        runCatching {
            val sbm = ctx.getSystemService("statusbar")
            val cls = Class.forName("android.app.StatusBarManager")
            cls.getMethod("expandNotificationsPanel").invoke(sbm)
        }
    }

    /**
     * 原生 SystemUI 常驻灵动岛胶囊 + 自定义颜色/Apple流光外围光晕视图
     * - 纯 GPU 硬件加速多层羽化光晕，支持 Apple 流光渐变与自定义纯色呼吸；
     * - 未开启光晕呼吸时 0 FPS 静止绘制，零耗电。
     */
    private class IslandCapsuleView(context: Context) : View(context) {

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.BLACK
        }

        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(0.85f)
            color = Color.parseColor("#2AFFFFFF")
        }

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }

        private val pillRect = RectF()
        private val glowRect = RectF()
        private val shaderMatrix = Matrix()
        private var cachedSweep: SweepGradient? = null
        private var cachedSweepCx = -1f
        private var cachedSweepCy = -1f

        private var downX = 0f
        private var downY = 0f
        private var downTime = 0L
        private var gestureHandled = false

        private val longPressTask = Runnable {
            if (!gestureHandled) {
                gestureHandled = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                animatePressScale(1.0f)
                showQuickAiSwitcherPill()
            }
        }

        init {
            isHapticFeedbackEnabled = true
        }

        fun onConfigUpdated() {
            cachedSweep = null
            invalidate()
        }

        private fun animatePressScale(scale: Float) {
            animate()
                .scaleX(scale)
                .scaleY(scale)
                .setDuration(120L)
                .start()
        }

        private fun ensureRainbowShader(cx: Float, cy: Float): SweepGradient {
            val existing = cachedSweep
            if (existing != null && abs(cx - cachedSweepCx) < 0.5f && abs(cy - cachedSweepCy) < 0.5f) {
                return existing
            }
            val colors = intArrayOf(
                Color.parseColor("#FF4D6D"),
                Color.parseColor("#FF9F1C"),
                Color.parseColor("#00D4FF"),
                Color.parseColor("#3A86FF"),
                Color.parseColor("#A855F7"),
                Color.parseColor("#FF4D6D")
            )
            return SweepGradient(cx, cy, colors, null).also {
                cachedSweep = it
                cachedSweepCx = cx
                cachedSweepCy = cy
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val pw = dp(config.widthDp)
            val ph = dp(config.heightDp)
            val left = (width - pw) * 0.5f
            val top = dp(config.topDp)
            pillRect.set(left, top, left + pw, top + ph)
            val r = ph * 0.5f

            // 1. 灵动岛边上环绕光线 + 外围柔和光晕（100% GPU 硬件加速；AOD 下自动降亮静态省电）
            if (config.glowEnabled) {
                val nowSec = SystemClock.uptimeMillis() / 1000f
                val aodDim = if (isDozeAod) config.aodBrightness.coerceIn(0.15f, 0.90f) else 1.0f
                val breathe = if (config.glowBreathe && !isDozeAod) {
                    0.80f + 0.20f * sin(nowSec * (2.0 * PI / 3.4)).toFloat()
                } else {
                    1.0f
                }
                val intensity = (config.glowIntensity * breathe * aodDim).coerceIn(0.08f, 1.8f)
                val borderW = dp(config.borderWidthDp.coerceIn(0.5f, 6.0f))

                val cx = pillRect.centerX()
                val cy = pillRect.centerY()
                if (config.glowMode == OrbConfig.GLOW_MODE_RAINBOW) {
                    val sweep = ensureRainbowShader(cx, cy)
                    val angle = if (config.glowBreathe && !isDozeAod) (nowSec * 64f) % 360f else (28f + aodShiftIndex * 24f)
                    shaderMatrix.setRotate(angle, cx, cy)
                    sweep.setLocalMatrix(shaderMatrix)
                    glowPaint.shader = sweep
                    glowPaint.color = Color.WHITE
                } else {
                    glowPaint.shader = null
                    glowPaint.color = config.glowColor
                }

                // 1a. 外围 5 层指数衰减羽化氛围光晕
                val maxSpread = dp(2.5f + intensity * 7.0f) + borderW * 0.9f
                val layers = 5
                for (i in layers downTo 1) {
                    val frac = i.toFloat() / layers.toFloat()
                    val spread = maxSpread * frac
                    val strokeW = max(dp(1.2f), maxSpread * 0.40f * frac)
                    val alphaFrac = ((1.06f - frac * 0.86f) * 0.34f * intensity).coerceIn(0.02f, 0.72f)
                    glowPaint.strokeWidth = strokeW
                    glowPaint.alpha = (alphaFrac * 255f).toInt().coerceIn(4, 210)
                    glowRect.set(
                        pillRect.left - spread * 0.48f,
                        pillRect.top - spread * 0.48f,
                        pillRect.right + spread * 0.48f,
                        pillRect.bottom + spread * 0.48f
                    )
                    val rr = r + spread * 0.48f
                    canvas.drawRoundRect(glowRect, rr, rr, glowPaint)
                }

                // 2. 纯黑灵动岛主体胶囊（AMOLED 纯黑像素 0 功耗）
                canvas.drawRoundRect(pillRect, r, r, fillPaint)

                // 3. 紧贴灵动岛边缘的清晰发光环绕光线（粗细由 borderWidthDp 实时控制）
                val ringOffset = borderW * 0.45f
                glowPaint.strokeWidth = borderW
                glowPaint.alpha = (0.94f * breathe * aodDim * 255f).toInt().coerceIn(38, 255)
                glowRect.set(
                    pillRect.left - ringOffset,
                    pillRect.top - ringOffset,
                    pillRect.right + ringOffset,
                    pillRect.bottom + ringOffset
                )
                canvas.drawRoundRect(glowRect, r + ringOffset, r + ringOffset, glowPaint)

                // 3b. 光线中心高光细丝（AOD 下柔化，亮屏时增强灯管立体通透感）
                if (borderW >= dp(1.4f)) {
                    glowPaint.shader = null
                    glowPaint.color = Color.WHITE
                    glowPaint.strokeWidth = max(dp(0.6f), borderW * 0.28f)
                    glowPaint.alpha = (0.42f * breathe * aodDim * 255f).toInt().coerceIn(18, 140)
                    canvas.drawRoundRect(glowRect, r + ringOffset, r + ringOffset, glowPaint)
                }
            } else {
                // 未开启环绕光线时：纯黑灵动岛主体胶囊 + 暗钛玻璃微亮边
                canvas.drawRoundRect(pillRect, r, r, fillPaint)
                val halfStroke = rimPaint.strokeWidth * 0.5f
                glowRect.set(pillRect)
                glowRect.inset(halfStroke, halfStroke)
                canvas.drawRoundRect(glowRect, r - halfStroke, r - halfStroke, rimPaint)
            }

            // AOD 熄屏模式下保持 0 FPS 静态绘制（仅靠每 2 分钟防烧屏定时器微移），极致省电
            if (config.glowEnabled && config.glowBreathe && !isDozeAod && !isScreenFullyOff && visibility == VISIBLE) {
                postInvalidateOnAnimation()
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    downTime = event.downTime
                    gestureHandled = false
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    animatePressScale(1.06f)
                    mainHandler.postDelayed(longPressTask, 360L)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!gestureHandled && dy > dp(18f) && dy > abs(dx) * 1.25f) {
                        gestureHandled = true
                        mainHandler.removeCallbacks(longPressTask)
                        animatePressScale(1.0f)
                        appCtx?.let { expandNotificationsPanel(it) }
                    } else if (!gestureHandled && (abs(dx) > dp(28f) || abs(dy) > dp(28f))) {
                        mainHandler.removeCallbacks(longPressTask)
                        animatePressScale(1.0f)
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressTask)
                    animatePressScale(1.0f)
                    if (!gestureHandled) {
                        gestureHandled = true
                        val elapsed = event.eventTime - downTime
                        if (elapsed < 360L) {
                            handleIslandTap()
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressTask)
                    animatePressScale(1.0f)
                    gestureHandled = true
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private fun log(msg: String) {
        Log.i(TAG, msg)
    }
}
