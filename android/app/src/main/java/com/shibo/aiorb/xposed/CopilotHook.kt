package com.shibo.aiorb.xposed

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.SurfaceView
import android.view.View
import com.shibo.aiorb.ai.GeminiLauncher
import com.shibo.aiorb.config.OrbConfig
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import org.json.JSONObject

/**
 * Modern Xposed API (libxposed API 101) 模块入口（v1.5.0）：
 * - 完全基于 io.github.libxposed.api.XposedModule 现代拦截器链，零废弃 API、彻底消除 LSPosed Legacy 警告；
 * - 采用 Settings.System + OrbConfigProvider + 定向广播三通道零延迟同步，完全告别旧版 XSharedPreferences。
 */
class CopilotHook : XposedModule() {

    companion object {
        private const val TAG = "AIOrb"
        private const val SELF_PKG = "com.shibo.aiorb"
        private const val SYSTEMUI_PKG = "com.android.systemui"
        private const val SYSTEMUI_PLUGIN_PKG = "com.vivo.systemuiplugin"
        private const val TARGET_PKG = "com.vivo.ai.copilot"
        private const val GOOGLE_APP_PKG = "com.google.android.googlequicksearchbox"
        private const val ROBIN_MAIN_ACTIVITY =
            "com.google.android.apps.search.assistant.surfaces.voice.robin.main.MainActivity"
        private const val MY_GL_RENDER_VIEW = "com.vivo.ai.copilot.framework.widget.view.MyGlRenderView"
        private const val CLS_DEEPSEEK_ACTIVITY = "com.shibo.aiorb.DeepSeekAssistantActivity"
        private const val EXTRA_GEMINI_BRIDGE = "extra_gemini_bridge"
    }

    private data class RouteSnapshot(
        val aiMode: String = OrbConfig.MODE_XIAOV,
        val autoFallback: Boolean = true,
        val hasDeepSeekKey: Boolean = false,
        val geminiVoiceOverlay: Boolean = false,
        val geminiShowOrb: Boolean = true,
        val geminiAutoLive: Boolean = true
    )

    @Volatile
    private var mainHandler: Handler? = null

    @Volatile
    private var lastExternalLaunchMs: Long = 0L

    @Volatile
    private var lastConsumedLiveTs: Long = 0L

    private fun postToMain(block: () -> Unit) {
        val looper = Looper.getMainLooper() ?: return
        val handler = mainHandler ?: Handler(looper).also { mainHandler = it }
        handler.post(block)
    }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        val pkg = param.packageName
        val proc = currentProcessNameSafe()
        if (pkg == SYSTEMUI_PLUGIN_PKG || proc.contains("systemuiplugin") || proc.contains(":island")) {
            logMsg("onPackageLoaded matched island host: pkg=$pkg, proc=$proc")
            hookSystemUiPluginSmartIsland()
        }
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        val pkg = param.packageName
        val cl = param.classLoader
        val proc = currentProcessNameSafe()

        if (pkg == SYSTEMUI_PLUGIN_PKG || proc.contains("systemuiplugin") || proc.contains(":island")) {
            logMsg("onPackageReady matched island host: pkg=$pkg, proc=$proc")
            hookSystemUiPluginSmartIsland()
            return
        }

        when (pkg) {
            SELF_PKG -> hookSelfActivationCheck(cl)
            SYSTEMUI_PKG -> hookSystemUiNativeIsland()
            TARGET_PKG -> hookXiaoVCopilot(cl)
            GOOGLE_APP_PKG -> hookGoogleAppGeminiLive()
        }
    }

    private fun currentProcessNameSafe(): String {
        return runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                Application.getProcessName()
            } else ""
        }.getOrDefault("")
    }

    /**
     * 当由本模块（长按电源键 / 轻点灵动岛）唤起 Google Gemini 且开启了「自动进入 Gemini Live」时，
     * 在 Robin MainActivity 展示后自动点击官方「打开 Gemini Live」按钮直达语音对话模式。
     * 手动点桌面图标打开 Gemini 时不会触发。
     */
    private fun hookGoogleAppGeminiLive() {
        logMsg("Hooking Google App ($GOOGLE_APP_PKG) for Gemini Live auto-entry")
        runCatching {
            val onResume = android.app.Activity::class.java.getDeclaredMethod("onResume")
            hook(onResume).intercept { chain ->
                val res = chain.proceed()
                val act = chain.thisObject as? android.app.Activity
                if (act != null && act.javaClass.name == ROBIN_MAIN_ACTIVITY) {
                    val ts = runCatching {
                        Settings.System.getLong(act.contentResolver, OrbConfig.SYSTEM_SETTING_AUTO_LIVE_TS, 0L)
                    }.getOrDefault(0L)
                    val age = System.currentTimeMillis() - ts
                    if (ts > 0L && ts != lastConsumedLiveTs && age in 0L..6500L) {
                        lastConsumedLiveTs = ts
                        logMsg("Detected module-triggered Gemini launch (age=${age}ms) -> auto-entering Gemini Live")
                        scheduleAutoClickGeminiLive(act, attempt = 0)
                    }
                }
                res
            }
        }.onFailure { logMsg("hookGoogleAppGeminiLive failed: ${it.message}") }
    }

    private fun scheduleAutoClickGeminiLive(act: android.app.Activity, attempt: Int) {
        if (attempt > 18 || act.isFinishing || act.isDestroyed) return
        val delay = if (attempt == 0) 180L else 120L
        Handler(Looper.getMainLooper()).postDelayed({
            if (act.isFinishing || act.isDestroyed) return@postDelayed
            val root = act.window?.decorView ?: return@postDelayed
            val target = findGeminiLiveButton(root)
            if (target != null && target.isShown) {
                logMsg("Auto-clicking Gemini Live button (attempt=$attempt)")
                target.performClick()
            } else {
                scheduleAutoClickGeminiLive(act, attempt + 1)
            }
        }, delay)
    }

    private fun findGeminiLiveButton(view: View): View? {
        val desc = view.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotEmpty() && isGeminiLiveLabel(desc)) {
            return findClickableAncestor(view)
        }
        if (view is android.widget.TextView) {
            val txt = view.text?.toString()?.trim().orEmpty()
            if (txt.isNotEmpty() && isGeminiLiveLabel(txt)) {
                return findClickableAncestor(view)
            }
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findGeminiLiveButton(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun isGeminiLiveLabel(label: String): Boolean {
        val low = label.lowercase()
        return low.contains("gemini live") || low == "live" || low.contains("实时对话")
    }

    private fun findClickableAncestor(view: View): View {
        var cur: View? = view
        var depth = 0
        while (cur != null && depth < 4) {
            if (cur.isClickable) return cur
            cur = cur.parent as? View
            depth++
        }
        return view
    }

    private fun hookSelfActivationCheck(cl: ClassLoader) {
        runCatching {
            val mainCls = cl.loadClass("$SELF_PKG.MainActivity")
            val method = mainCls.getDeclaredMethod("isModuleActive")
            hook(method).intercept { true }
        }.onFailure { logMsg("hookSelfActivationCheck failed: ${it.message}") }
    }

    /**
     * 直接注入 com.android.systemui，原生挂载常驻灵动岛与单窗 0ms 变身光球（无需无障碍）
     */
    private fun hookSystemUiNativeIsland() {
        logMsg("Hooking SystemUI ($SYSTEMUI_PKG) via Modern libxposed API 101")
        runCatching {
            val onCreate = Application::class.java.getDeclaredMethod("onCreate")
            hook(onCreate).intercept { chain ->
                val result = chain.proceed()
                val app = chain.thisObject as? Application
                if (app != null && app.packageName == SYSTEMUI_PKG) {
                    SystemUiIslandController.init(app)
                }
                result
            }
        }.onFailure { logMsg("hook SystemUI Application.onCreate failed: ${it.message}") }

        postToMain {
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching {
                    val atCls = Class.forName("android.app.ActivityThread")
                    val app = atCls.getMethod("currentApplication").invoke(null) as? Application
                    if (app != null && app.packageName == SYSTEMUI_PKG) {
                        SystemUiIslandController.init(app)
                    }
                }
            }, 800L)
        }
    }

    @Volatile
    private var smartIslandHookInstalled = false

    /**
     * 注入 com.vivo.systemuiplugin（含 :island 进程），直接控制 LiquidVivo / OriginOS 原生 SmartIsland 联动动画
     */
    private fun hookSystemUiPluginSmartIsland() {
        if (smartIslandHookInstalled) return
        smartIslandHookInstalled = true
        val proc = currentProcessNameSafe()
        logMsg("Hooking SystemUIPlugin ($SYSTEMUI_PLUGIN_PKG, proc=$proc) for LiquidVivo SmartIsland link")
        runCatching {
            val onCreate = Application::class.java.getDeclaredMethod("onCreate")
            hook(onCreate).intercept { chain ->
                val result = chain.proceed()
                val app = chain.thisObject as? Application
                if (app != null) {
                    SmartIslandLinkController.init(app)
                }
                result
            }
        }.onFailure { logMsg("hook SystemUIPlugin Application.onCreate failed: ${it.message}") }

        postToMain {
            val tryInit = Runnable {
                runCatching {
                    val atCls = Class.forName("android.app.ActivityThread")
                    val app = atCls.getMethod("currentApplication").invoke(null) as? Application
                    if (app != null) {
                        SmartIslandLinkController.init(app)
                    }
                }
            }
            Handler(Looper.getMainLooper()).postDelayed(tryInit, 250L)
            Handler(Looper.getMainLooper()).postDelayed(tryInit, 1200L)
        }
    }

    private fun hookXiaoVCopilot(cl: ClassLoader) {
        logMsg("Hooking OriginOS 5 蓝心小V ($TARGET_PKG) via Modern libxposed API 101")
        hookSuppressEdgeMarquee(cl)
        hookWakeupRouting(cl)
        hookCopilotPanelWindow(cl)
        hookLightStateMachine(cl)
        postToMain {
            Handler(Looper.getMainLooper()).postDelayed({
                reportHookActiveToSelf(resolveHostContext(cl))
            }, 600L)
        }
    }

    /**
     * 双通道实时读取唤醒配置：
     * 1. Settings.System 脱敏路由镜像（0.05ms 极速可读，模块杀后台不受影响）；
     * 2. OrbConfigProvider ContentProvider 兜底。
     */
    private fun queryRoute(context: Context?): RouteSnapshot {
        val ctx = context ?: return RouteSnapshot()
        runCatching {
            val raw = Settings.System.getString(ctx.contentResolver, OrbConfig.SYSTEM_SETTING_ROUTE_KEY)
            if (!raw.isNullOrBlank()) {
                val obj = JSONObject(raw)
                return RouteSnapshot(
                    aiMode = obj.optString(OrbConfig.KEY_AI_MODE, OrbConfig.MODE_XIAOV),
                    autoFallback = obj.optBoolean(OrbConfig.KEY_AUTO_FALLBACK, true),
                    hasDeepSeekKey = obj.optBoolean(OrbConfig.KEY_HAS_DEEPSEEK_KEY, false),
                    geminiVoiceOverlay = obj.optBoolean(OrbConfig.KEY_GEMINI_VOICE_OVERLAY, false),
                    geminiShowOrb = obj.optBoolean(OrbConfig.KEY_GEMINI_SHOW_ORB, true),
                    geminiAutoLive = obj.optBoolean(OrbConfig.KEY_GEMINI_AUTO_LIVE, true)
                )
            }
        }

        return runCatching {
            val bundle = ctx.contentResolver.call(
                Uri.parse("content://${OrbConfig.AUTHORITY}"),
                OrbConfig.METHOD_GET_ROUTE,
                null,
                null
            ) ?: return RouteSnapshot()
            RouteSnapshot(
                aiMode = bundle.getString("ai_mode", OrbConfig.MODE_XIAOV),
                autoFallback = bundle.getBoolean("auto_fallback", true),
                hasDeepSeekKey = bundle.getBoolean("has_deepseek_key", false),
                geminiVoiceOverlay = bundle.getBoolean("gemini_voice_overlay", false),
                geminiShowOrb = bundle.getBoolean("gemini_show_orb", true),
                geminiAutoLive = bundle.getBoolean("gemini_auto_live", true)
            )
        }.getOrDefault(RouteSnapshot())
    }

    private fun resolveHostContext(cl: ClassLoader): Context? {
        return runCatching {
            val cfgCls = cl.loadClass("com.vivo.ai.copilot.base.tool.GlobalAppConfig")
            val m = cfgCls.getDeclaredMethod("a").apply { isAccessible = true }
            m.invoke(null) as? Application
        }.getOrNull() ?: runCatching {
            val atCls = Class.forName("android.app.ActivityThread")
            atCls.getMethod("currentApplication").invoke(null) as? Application
        }.getOrNull()
    }

    private fun willRedirectExternally(ctx: Context, route: RouteSnapshot): Boolean {
        return when (route.aiMode) {
            OrbConfig.MODE_DEEPSEEK -> {
                if (route.hasDeepSeekKey || !route.autoFallback) true
                else GeminiLauncher.isGeminiAvailable(ctx)
            }
            OrbConfig.MODE_GEMINI -> {
                if (GeminiLauncher.isGeminiAvailable(ctx)) true
                else route.autoFallback && route.hasDeepSeekKey
            }
            else -> false
        }
    }

    private fun launchDeepSeekOverlay(ctx: Context, geminiBridge: Boolean = false): Boolean {
        return runCatching {
            val intent = Intent().apply {
                component = ComponentName(SELF_PKG, CLS_DEEPSEEK_ACTIVITY)
                putExtra(EXTRA_GEMINI_BRIDGE, geminiBridge)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            ctx.startActivity(intent)
            true
        }.onFailure {
            logMsg("launchDeepSeekOverlay(bridge=$geminiBridge) failed: ${it.message}")
        }.getOrDefault(false)
    }

    private fun reportHookActiveToSelf(ctx: Context?) {
        val c = ctx ?: return
        runCatching {
            c.contentResolver.call(
                Uri.parse("content://${OrbConfig.AUTHORITY}"),
                OrbConfig.METHOD_REPORT_HOOK_ACTIVE,
                "copilot",
                null
            )
        }
    }

    private fun dispatchExternalAi(ctx: Context, route: RouteSnapshot): Boolean {
        reportHookActiveToSelf(ctx)
        return when (route.aiMode) {
            OrbConfig.MODE_DEEPSEEK -> {
                OrbConfig.sendIslandCommand(ctx, OrbConfig.CMD_SHOW_PERSISTENT_ORB) {
                    putExtra("voice", false)
                }
                if (launchDeepSeekOverlay(ctx, geminiBridge = false)) return true
                if (route.autoFallback && GeminiLauncher.isGeminiAvailable(ctx)) {
                    logMsg("Auto-fallback: DeepSeek launch failed -> switching to Google Gemini")
                    if (route.geminiShowOrb) {
                        OrbConfig.sendIslandCommand(ctx, OrbConfig.CMD_PULSE_ORB) {
                            putExtra("duration_ms", 4300L)
                        }
                    }
                    if (GeminiLauncher.launchGemini(
                            ctx,
                            route.geminiVoiceOverlay,
                            showTopOrbPulse = false,
                            autoEnterLive = route.geminiAutoLive
                        )
                    ) {
                        return true
                    }
                }
                false
            }
            OrbConfig.MODE_GEMINI -> {
                if (GeminiLauncher.isGeminiAvailable(ctx)) {
                    if (route.geminiShowOrb) {
                        OrbConfig.sendIslandCommand(ctx, OrbConfig.CMD_PULSE_ORB) {
                            putExtra("duration_ms", 4300L)
                        }
                    }
                    // 直接在 com.vivo.ai.copilot 电源键唤醒特权下直达 Google Gemini（避免过桥跳板被 Android 15 后台拉起拦截）
                    if (GeminiLauncher.launchGemini(
                            ctx,
                            route.geminiVoiceOverlay,
                            showTopOrbPulse = false,
                            autoEnterLive = route.geminiAutoLive
                        )
                    ) {
                        return true
                    }
                }
                if (route.autoFallback && route.hasDeepSeekKey) {
                    logMsg("Auto-fallback: Gemini unavailable -> switching to DeepSeek AI")
                    OrbConfig.sendIslandCommand(ctx, OrbConfig.CMD_SHOW_PERSISTENT_ORB) {
                        putExtra("voice", false)
                    }
                    if (launchDeepSeekOverlay(ctx, geminiBridge = false)) return true
                }
                false
            }
            else -> false
        }
    }

    private fun dismissXiaoVPanelQuietly(cl: ClassLoader) {
        postToMain {
            runCatching {
                val pcCls = cl.loadClass("com.vivo.ai.copilot.framework.wakeup.utils.controller.PanelController")
                val f = pcCls.getDeclaredField("b").apply { isAccessible = true }
                val instance = f.get(null)
                if (instance != null) {
                    val m = pcCls.getDeclaredMethod("b").apply { isAccessible = true }
                    m.invoke(instance)
                }
            }.onFailure {
                runCatching {
                    val vaCls = cl.loadClass("com.vivo.ai.copilot.assistant.VAssistant")
                    val m = vaCls.declaredMethods.firstOrNull {
                        it.name == "a" && it.parameterTypes.size == 3
                    }
                    m?.apply { isAccessible = true }?.invoke(null, "default", "aiorb_redirect", null)
                }
            }
        }
    }

    private fun hookWakeupRouting(cl: ClassLoader) {
        runCatching {
            val pmCls = cl.loadClass("com.vivo.ai.copilot.assistant.panel.VAssistantPanelManager")
            pmCls.declaredMethods.filter { it.name == "a" }.forEach { method ->
                hook(method).intercept { chain ->
                    val args = chain.args
                    val stateObj = args.firstOrNull()
                    if (stateObj != null && stateObj.javaClass.simpleName == "ShowingConversationState") {
                        val ctx = resolveHostContext(cl)
                        if (ctx != null) {
                            val route = queryRoute(ctx)
                            if (route.aiMode != OrbConfig.MODE_XIAOV) {
                                val now = SystemClock.uptimeMillis()
                                if (now - lastExternalLaunchMs < 500L) {
                                    dismissXiaoVPanelQuietly(cl)
                                    return@intercept null
                                }
                                if (dispatchExternalAi(ctx, route)) {
                                    lastExternalLaunchMs = now
                                    logMsg("Intercepted ShowingConversationState -> routed to ${route.aiMode}")
                                    dismissXiaoVPanelQuietly(cl)
                                    return@intercept null
                                }
                            }
                        }
                    }
                    chain.proceed()
                }
            }
            logMsg("Hooked VAssistantPanelManager.a wakeup router successfully")
        }.onFailure { logMsg("hook VAssistantPanelManager failed: ${it.message}") }
    }

    private fun hookSuppressEdgeMarquee(cl: ClassLoader) {
        runCatching {
            val m = SurfaceView::class.java.getDeclaredMethod(
                "setZOrderOnTop",
                Boolean::class.javaPrimitiveType
            )
            hook(m).intercept { chain ->
                if (chain.thisObject?.javaClass?.name == MY_GL_RENDER_VIEW) {
                    chain.proceed(arrayOf(false))
                } else {
                    chain.proceed()
                }
            }
        }.onFailure { logMsg("hook setZOrderOnTop failed: ${it.message}") }

        runCatching {
            val m = SurfaceView::class.java.getDeclaredMethod(
                "onMeasure",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            hook(m).intercept { chain ->
                val view = chain.thisObject as? View
                if (view != null && view.javaClass.name == MY_GL_RENDER_VIEW) {
                    val twoPx = View.MeasureSpec.makeMeasureSpec(2, View.MeasureSpec.EXACTLY)
                    neutralizeGlView(view)
                    chain.proceed(arrayOf(twoPx, twoPx))
                } else {
                    chain.proceed()
                }
            }
        }.onFailure { logMsg("hook SurfaceView.onMeasure failed: ${it.message}") }

        runCatching {
            val glCls = cl.loadClass(MY_GL_RENDER_VIEW)
            glCls.declaredConstructors.forEach { ctor ->
                hook(ctor).intercept { chain ->
                    val res = chain.proceed()
                    val view = chain.thisObject as? View
                    if (view != null) {
                        neutralizeGlView(view)
                    }
                    res
                }
            }
        }.onFailure { logMsg("hook MyGlRenderView constructors failed: ${it.message}") }
    }

    private fun neutralizeGlView(view: View) {
        view.alpha = 0f
        view.translationX = 0f
        view.translationY = 0f
        runCatching {
            val m = view.javaClass.getMethod("setForbiddenGLHdr", Boolean::class.javaPrimitiveType)
            m.invoke(view, true)
        }
    }

    private fun hookCopilotPanelWindow(cl: ClassLoader) {
        runCatching {
            val decorCls = cl.loadClass(
                "com.vivo.ai.copilot.common.business.framework.window.VWindowDecorView"
            )

            runCatching {
                val onAttached = decorCls.getDeclaredMethod("onAttachedToWindow")
                hook(onAttached).intercept { chain ->
                    val res = chain.proceed()
                    val view = chain.thisObject as? View
                    if (view != null && isCopilotPanel(view)) {
                        val route = queryRoute(view.context)
                        if (willRedirectExternally(view.context, route)) {
                            view.alpha = 0f
                        } else {
                            view.alpha = 1f
                            if (view.visibility == View.VISIBLE) {
                                CopilotOrbManager.attachAndShow(view)
                            }
                        }
                    }
                    res
                }
            }

            runCatching {
                val onDetached = decorCls.getDeclaredMethod("onDetachedFromWindow")
                hook(onDetached).intercept { chain ->
                    val view = chain.thisObject as? View
                    if (view != null && isCopilotPanel(view)) {
                        CopilotOrbManager.onPanelDetached(view)
                    }
                    chain.proceed()
                }
            }

            runCatching {
                val setVis = View::class.java.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType)
                hook(setVis).intercept { chain ->
                    val res = chain.proceed()
                    val view = chain.thisObject as? View
                    if (view != null && view.javaClass == decorCls && isCopilotPanel(view)) {
                        val vis = (chain.getArg(0) as? Int) ?: View.GONE
                        val route = queryRoute(view.context)
                        if (willRedirectExternally(view.context, route)) {
                            view.alpha = 0f
                        } else {
                            view.alpha = 1f
                            if (vis == View.VISIBLE && view.isAttachedToWindow) {
                                CopilotOrbManager.attachAndShow(view)
                            } else if (vis != View.VISIBLE) {
                                CopilotOrbManager.hideSmooth()
                            }
                        }
                    }
                    res
                }
            }
        }.onFailure { logMsg("hook VWindowDecorView failed: ${it.message}") }
    }

    private fun isCopilotPanel(view: View): Boolean {
        val lp = view.layoutParams as? android.view.WindowManager.LayoutParams ?: return true
        val title = lp.title?.toString() ?: ""
        return title.isEmpty() || title.contains("CopilotPanelWindow")
    }

    private fun hookLightStateMachine(cl: ClassLoader) {
        runCatching {
            val smCls = cl.loadClass("com.vivo.ai.copilot.framework.widget.lightos7.state.LightStateMachine")
            smCls.declaredMethods.filter { it.name == "c" }.forEach { method ->
                hook(method).intercept { chain ->
                    val intent = chain.args.firstOrNull()
                    if (intent != null) {
                        when (intent.javaClass.simpleName) {
                            "Wakeup", "ToListening" -> {
                                val ctx = resolveHostContext(cl)
                                if (ctx == null || !willRedirectExternally(ctx, queryRoute(ctx))) {
                                    CopilotOrbManager.setGenerating(false)
                                    CopilotOrbManager.ensureShown()
                                }
                            }
                            "Amplitude" -> {
                                runCatching {
                                    val f = intent.javaClass.getDeclaredField("a").apply { isAccessible = true }
                                    val amp = f.getFloat(intent)
                                    CopilotOrbManager.onVoiceAmplitude(amp)
                                }
                            }
                            "Generate" -> CopilotOrbManager.setGenerating(true)
                            "ToIdle", "ToKeyboard", "ToFrozen" -> CopilotOrbManager.setGenerating(false)
                            "Exit" -> CopilotOrbManager.hideSmooth()
                        }
                    }
                    chain.proceed()
                }
            }
            logMsg("Hooked LightStateMachine.c successfully")
        }.onFailure { logMsg("hook LightStateMachine failed: ${it.message}") }
    }

    private fun logMsg(msg: String) {
        Log.i(TAG, msg)
        runCatching { log(Log.INFO, TAG, msg) }
    }
}
