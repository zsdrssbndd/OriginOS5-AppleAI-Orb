package com.shibo.aiorb.xposed

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import com.shibo.aiorb.OrbView
import java.lang.ref.WeakReference

/**
 * 运行在 com.vivo.ai.copilot 进程内的顶部液态光球管理器。
 * 直接将 OrbView 挂载为 CopilotPanelWindow (VWindowDecorView) 的顶层穿透子视图（不额外开启第二个 WindowManager 窗口）：
 * - 零焦点争抢、零外部窗口冲突，与底部小V语音条同生共死；
 * - 位置在灵动岛与状态栏下方 (top = 44dp = 132px)，完全不被状态栏或灵动岛遮挡。
 */
object CopilotOrbManager {

    private const val TAG = "AIOrb"
    private const val ORB_VIEW_TAG = "apple_ai_orb_view_tag"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeDecorRef: WeakReference<FrameLayout>? = null
    private var activeOrbRef: WeakReference<OrbView>? = null

    fun attachAndShow(decorView: View) {
        val frame = decorView as? FrameLayout ?: return
        mainHandler.post {
            activeDecorRef = WeakReference(frame)
            val orb = ensureOrbChild(frame)
            orb.bringToFront()
            orb.show()
            Log.i(TAG, "OrbView attached inside CopilotPanelWindow below SmartIsland & shown")
        }
    }

    fun ensureShown() {
        mainHandler.post {
            val frame = activeDecorRef?.get() ?: return@post
            if (!frame.isAttachedToWindow || frame.visibility != View.VISIBLE) return@post
            val orb = ensureOrbChild(frame)
            orb.bringToFront()
            if (!orb.isOrbVisible()) {
                orb.show()
            }
        }
    }

    fun hideSmooth() {
        mainHandler.post {
            activeOrbRef?.get()?.hide()
        }
    }

    fun onPanelDetached(decorView: View) {
        mainHandler.post {
            val cur = activeDecorRef?.get()
            if (cur === decorView) {
                activeOrbRef?.get()?.resetImmediate()
                activeOrbRef = null
                activeDecorRef = null
            } else {
                (decorView as? FrameLayout)?.findViewWithTag<OrbView>(ORB_VIEW_TAG)?.resetImmediate()
            }
        }
    }

    fun onVoiceAmplitude(amp: Float) {
        mainHandler.post {
            activeOrbRef?.get()?.setVoiceAmplitude(amp)
        }
    }

    fun setGenerating(generating: Boolean) {
        mainHandler.post {
            activeOrbRef?.get()?.setGenerating(generating)
        }
    }

    private fun ensureOrbChild(frame: FrameLayout): OrbView {
        val existing = frame.findViewWithTag<OrbView>(ORB_VIEW_TAG)
        if (existing != null) {
            activeOrbRef = WeakReference(existing)
            return existing
        }

        val ctx = frame.context
        val orb = OrbView(ctx).apply {
            tag = ORB_VIEW_TAG
            elevation = 48f * ctx.resources.displayMetrics.density
        }
        val dm = ctx.resources.displayMetrics
        val screenW = minOf(dm.widthPixels, dm.heightPixels)
        val orbHeight = orb.recommendedWindowHeightPx(screenW)

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            orbHeight,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        )
        frame.addView(orb, lp)
        activeOrbRef = WeakReference(orb)
        return orb
    }
}
