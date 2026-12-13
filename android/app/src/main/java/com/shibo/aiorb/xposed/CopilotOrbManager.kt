package com.shibo.aiorb.xposed

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.shibo.aiorb.OrbView
import com.shibo.aiorb.config.OrbConfig
import java.lang.ref.WeakReference

/**
 * 运行在 com.vivo.ai.copilot 进程内的顶部灵动岛融合光球管理器。
 * 将 OrbView 直接挂载在 CopilotPanelWindow (VWindowDecorView) 顶层并开启刘海/挖孔全覆盖，
 * 使光球从顶部灵动岛胶囊直接向下Q弹展开融合，且完全不阻塞小V底部语音条交互。
 */
object CopilotOrbManager {

    private const val TAG = "AIOrb"
    private const val ORB_VIEW_TAG = "apple_ai_orb_view_tag"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeDecorRef: WeakReference<FrameLayout>? = null
    private var activeOrbRef: WeakReference<OrbView>? = null

    private fun notifyIslandSuppressed(ctx: Context, suppressed: Boolean) {
        runCatching {
            ctx.contentResolver.call(
                Uri.parse("content://${OrbConfig.AUTHORITY}"),
                OrbConfig.METHOD_SET_ISLAND_SUPPRESSED,
                null,
                Bundle().apply { putBoolean("suppressed", suppressed) }
            )
        }
    }

    fun attachAndShow(decorView: View) {
        val frame = decorView as? FrameLayout ?: return
        mainHandler.post {
            ensureCutoutFullLayout(frame)
            activeDecorRef = WeakReference(frame)
            val orb = ensureOrbChild(frame)
            val ic = OrbConfig.getIslandConfig(frame.context)
            orb.applyIslandGeometry(ic.widthDp, ic.heightDp, ic.topDp, ic.offsetXDp)
            orb.keepCapsuleAtZero = ic.enabled
            notifyIslandSuppressed(frame.context, true)
            orb.bringToFront()
            orb.show()
            Log.i(TAG, "OrbView fused with SmartIsland inside CopilotPanelWindow & shown")
        }
    }

    fun ensureShown() {
        mainHandler.post {
            val frame = activeDecorRef?.get() ?: return@post
            if (!frame.isAttachedToWindow || frame.visibility != View.VISIBLE) return@post
            ensureCutoutFullLayout(frame)
            val orb = ensureOrbChild(frame)
            orb.bringToFront()
            if (!orb.isOrbVisible()) {
                orb.show()
            }
        }
    }

    fun hideSmooth() {
        mainHandler.post {
            val orb = activeOrbRef?.get()
            if (orb != null) {
                orb.hide {
                    notifyIslandSuppressed(orb.context, false)
                }
            }
        }
    }

    fun onPanelDetached(decorView: View) {
        mainHandler.post {
            notifyIslandSuppressed(decorView.context, false)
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

    private fun ensureCutoutFullLayout(frame: FrameLayout) {
        runCatching {
            val lp = frame.layoutParams as? WindowManager.LayoutParams ?: return
            if (lp.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                val wm = frame.context.getSystemService(android.content.Context.WINDOW_SERVICE) as? WindowManager
                if (frame.isAttachedToWindow) {
                    wm?.updateViewLayout(frame, lp)
                }
            }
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
            anchorToPhysicalScreenTop = true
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
