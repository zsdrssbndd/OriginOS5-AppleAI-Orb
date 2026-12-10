package com.shibo.aiorb.xposed

import android.util.Log
import android.view.SurfaceView
import android.view.View
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * LSPosed 模块入口：
 * 1. 自检激活状态（MainActivity.isModuleActive）
 * 2. 注入 OriginOS 5 蓝心小V (com.vivo.ai.copilot)：
 *    - 无损隐藏四周跑马灯 MyGlRenderView：保留在屏幕内左上圆角暗区 (0,0) 的 2x2 透明像素，
 *      确保 SurfaceFlinger 正常分发 VSync 使 GlobalEffectSession 动画回调绝不超时或卡死；
 *    - 将 OrbView 直接作为穿透子视图挂载在 CopilotPanelWindow (VWindowDecorView) 内（灵动岛下方），
 *      不新建额外悬浮窗，彻底杜绝与小V语音条的任何焦点/窗口冲突。
 */
class CopilotHook : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "AIOrb"
        private const val SELF_PKG = "com.shibo.aiorb"
        private const val TARGET_PKG = "com.vivo.ai.copilot"
        private const val MY_GL_RENDER_VIEW = "com.vivo.ai.copilot.framework.widget.view.MyGlRenderView"
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == SELF_PKG) {
            hookSelfActivationCheck(lpparam.classLoader)
            return
        }

        if (lpparam.packageName != TARGET_PKG) return

        log("Hooking OriginOS 5 蓝心小V ($TARGET_PKG) process=${lpparam.processName}")
        val cl = lpparam.classLoader

        hookSuppressEdgeMarquee(cl)
        hookCopilotPanelWindow(cl)
        hookLightStateMachine(cl)
    }

    private fun hookSelfActivationCheck(cl: ClassLoader) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                "$SELF_PKG.MainActivity",
                cl,
                "isModuleActive",
                XC_MethodReplacement.returnConstant(true)
            )
        }
    }

    private fun hookSuppressEdgeMarquee(cl: ClassLoader) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                SurfaceView::class.java,
                "setZOrderOnTop",
                Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (param.thisObject?.javaClass?.name == MY_GL_RENDER_VIEW) {
                            param.args[0] = false
                        }
                    }
                }
            )
        }.onFailure { log("hook setZOrderOnTop failed: ${it.message}") }

        // 限制为屏幕左上硬件圆角盲区内的 2x2 透明像素（不出屏幕边界，保证 GL 线程持续收到 VSync 回调！）
        runCatching {
            XposedHelpers.findAndHookMethod(
                SurfaceView::class.java,
                "onMeasure",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val view = param.thisObject as? View ?: return
                        if (view.javaClass.name == MY_GL_RENDER_VIEW) {
                            val twoPx = View.MeasureSpec.makeMeasureSpec(2, View.MeasureSpec.EXACTLY)
                            param.args[0] = twoPx
                            param.args[1] = twoPx
                            neutralizeGlView(view)
                        }
                    }
                }
            )
        }.onFailure { log("hook SurfaceView.onMeasure failed: ${it.message}") }

        runCatching {
            val glCls = XposedHelpers.findClass(MY_GL_RENDER_VIEW, cl)
            XposedBridge.hookAllConstructors(glCls, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? View ?: return
                    neutralizeGlView(view)
                }
            })
        }.onFailure { log("hook MyGlRenderView constructors failed: ${it.message}") }
    }

    private fun neutralizeGlView(view: View) {
        view.alpha = 0f
        view.translationX = 0f
        view.translationY = 0f
        runCatching {
            XposedHelpers.callMethod(view, "setForbiddenGLHdr", true)
        }
    }

    private fun hookCopilotPanelWindow(cl: ClassLoader) {
        runCatching {
            val decorCls = XposedHelpers.findClass(
                "com.vivo.ai.copilot.common.business.framework.window.VWindowDecorView",
                cl
            )

            XposedHelpers.findAndHookMethod(
                decorCls,
                "onAttachedToWindow",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val view = param.thisObject as? View ?: return
                        if (isCopilotPanel(view) && view.visibility == View.VISIBLE) {
                            log("CopilotPanelWindow attached -> attach & show Apple AI Orb")
                            CopilotOrbManager.attachAndShow(view)
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                decorCls,
                "onDetachedFromWindow",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val view = param.thisObject as? View ?: return
                        if (isCopilotPanel(view)) {
                            log("CopilotPanelWindow detached -> cleanup Apple AI Orb")
                            CopilotOrbManager.onPanelDetached(view)
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                View::class.java,
                "setVisibility",
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val view = param.thisObject as? View ?: return
                        if (view.javaClass == decorCls && isCopilotPanel(view)) {
                            val vis = param.args[0] as Int
                            if (vis == View.VISIBLE && view.isAttachedToWindow) {
                                CopilotOrbManager.attachAndShow(view)
                            } else if (vis != View.VISIBLE) {
                                CopilotOrbManager.hideSmooth()
                            }
                        }
                    }
                }
            )
        }.onFailure { log("hook VWindowDecorView failed: ${it.message}") }
    }

    private fun isCopilotPanel(view: View): Boolean {
        val lp = view.layoutParams as? android.view.WindowManager.LayoutParams ?: return true
        val title = lp.title?.toString() ?: ""
        return title.isEmpty() || title.contains("CopilotPanelWindow")
    }

    private fun hookLightStateMachine(cl: ClassLoader) {
        runCatching {
            val smCls = XposedHelpers.findClass(
                "com.vivo.ai.copilot.framework.widget.lightos7.state.LightStateMachine",
                cl
            )
            XposedBridge.hookAllMethods(smCls, "c", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val intent = param.args.firstOrNull() ?: return
                    when (intent.javaClass.simpleName) {
                        "Wakeup", "ToListening" -> {
                            CopilotOrbManager.setGenerating(false)
                            CopilotOrbManager.ensureShown()
                        }
                        "Amplitude" -> {
                            runCatching {
                                val amp = XposedHelpers.getFloatField(intent, "a")
                                CopilotOrbManager.onVoiceAmplitude(amp)
                            }
                        }
                        "Generate" -> {
                            CopilotOrbManager.setGenerating(true)
                        }
                        "ToIdle", "ToKeyboard", "ToFrozen" -> {
                            // 语音条待命、键盘输入、展示回答卡片期间保持光球常驻悬停！
                            CopilotOrbManager.setGenerating(false)
                        }
                        "Exit" -> {
                            log("LightIntent Exit -> smooth shrink Apple AI Orb")
                            CopilotOrbManager.hideSmooth()
                        }
                    }
                }
            })
            log("Hooked LightStateMachine.c successfully")
        }.onFailure { log("hook LightStateMachine failed: ${it.message}") }
    }

    private fun log(msg: String) {
        Log.i(TAG, msg)
        runCatching { XposedBridge.log("[$TAG] $msg") }
    }
}
