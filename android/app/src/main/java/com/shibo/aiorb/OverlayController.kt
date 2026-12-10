package com.shibo.aiorb

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager

/**
 * 独立演示 App 内的悬浮窗控制器
 * 采用完全触摸穿透（FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE），
 * 不会与蓝心小V语音条争抢焦点或被外部点击意外挤退；再次点击 App 内按钮即可收起。
 */
class OverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var orbView: OrbView? = null
    private var isAttached = false

    fun isShowing(): Boolean = isAttached && (orbView?.isOrbVisible() == true)

    fun show() {
        if (isAttached) {
            orbView?.show()
            return
        }

        val view = OrbView(context)
        val screenWidth = context.resources.displayMetrics.widthPixels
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
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        windowManager.addView(view, params)
        orbView = view
        isAttached = true
        view.post { view.show() }
    }

    fun hide() {
        val view = orbView ?: return
        if (!isAttached) return
        view.hide {
            removeViewSafely()
        }
    }

    fun destroy() {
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
