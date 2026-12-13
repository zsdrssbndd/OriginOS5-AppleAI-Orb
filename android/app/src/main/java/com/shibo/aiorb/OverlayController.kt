package com.shibo.aiorb

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager

/**
 * 独立悬浮窗控制器（供 App 内悬浮预览 & 长按电源键跳转 Gemini 时的顶部灵动岛光球过渡动画复用）
 * 完全触摸穿透（FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE）+ LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS，
 * 直达物理挖孔/灵动岛区域，零焦点争抢。
 */
class OverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var orbView: OrbView? = null
    private var isAttached = false
    private var autoHideRunnable: Runnable? = null

    fun isShowing(): Boolean = isAttached && (orbView?.isOrbVisible() == true)

    fun show(voicePulse: Boolean = false, autoHideAfterMs: Long = 0L) {
        cancelAutoHide()
        if (isAttached) {
            orbView?.setDemoVoiceSimulation(voicePulse)
            orbView?.show()
            scheduleAutoHide(autoHideAfterMs)
            return
        }

        val view = OrbView(context)
        val dm = context.resources.displayMetrics
        val screenWidth = minOf(dm.widthPixels, dm.heightPixels)
        val windowHeight = view.recommendedWindowHeightPx(screenWidth)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            windowHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }

        runCatching {
            windowManager.addView(view, params)
            orbView = view
            isAttached = true
            view.post {
                view.setDemoVoiceSimulation(voicePulse)
                view.show()
            }
            scheduleAutoHide(autoHideAfterMs)
        }
    }

    fun setVoicePulse(enabled: Boolean) {
        orbView?.setDemoVoiceSimulation(enabled)
    }

    private fun scheduleAutoHide(delayMs: Long) {
        if (delayMs <= 0L) return
        val task = Runnable { hide() }
        autoHideRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun cancelAutoHide() {
        autoHideRunnable?.let { mainHandler.removeCallbacks(it) }
        autoHideRunnable = null
    }

    fun hide() {
        cancelAutoHide()
        val view = orbView ?: return
        if (!isAttached) return
        view.hide {
            removeViewSafely()
        }
    }

    fun destroy() {
        cancelAutoHide()
        removeViewSafely()
    }

    private fun removeViewSafely() {
        val view = orbView ?: return
        if (isAttached) {
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Throwable) {
            }
        }
        isAttached = false
        orbView = null
    }
}
