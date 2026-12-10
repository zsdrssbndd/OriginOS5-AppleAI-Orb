package com.shibo.aiorb

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * 苹果 AI 液态光球自定义 View（Android 13+ AGSL RuntimeShader）
 * - 位置：位于 OriginOS 5 原子岛/灵动岛 (SmartIsland, 0..96px/123px) 正下方 (top = 44dp = 132px)
 * - 物理：120Hz 双轴错峰果冻阻尼弹簧（Squash & Stretch 水滴挤压拉伸）+ 内部彩虹液面惯性晃动 (iSlosh)
 * - 零 res 资源依赖、零 AndroidX 依赖，可直接注入蓝心小V进程运行
 */
class OrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val AGSL_SHADER = """
            uniform float2 iResolution;
            uniform float iTime;
            uniform float iProgX;
            uniform float iProgY;
            uniform float iAlphaVis;
            uniform float iDotSize;
            uniform float iStartCenterY;
            uniform float iTopMargin;
            uniform float iVoiceAmp;
            uniform float iSlosh;

            float sdSuperellipse(float2 p, float2 r, float n) {
                float2 q = abs(p) / max(r, float2(0.001));
                float m = pow(pow(q.x, n) + pow(q.y, n), 1.0 / n);
                float avgR = 0.5 * (r.x + r.y);
                return (m - 1.0) * avgR;
            }

            float waveHeight(float x, float t, float amp, float slosh) {
                float scale = 1.0 + amp * 0.85 + abs(slosh) * 0.55;
                float arch = -0.055 * cos(x * 1.45);
                // 弹跳时内部液面随惯性上下起伏与轻微摇晃
                float inertia = slosh * (0.22 * cos(x * 1.6) + 0.08 * sin(x * 4.2 + t * 5.0));
                float w1 = 0.050 * scale * sin(x * 3.8 + t * 1.65);
                float w2 = 0.024 * scale * sin(x * 7.5 - t * 2.45 + 1.1);
                float w3 = 0.012 * cos(x * 12.0 + t * 3.1) + 0.026 * amp * sin(x * 9.5 + t * 8.2);
                float edgeDrop = 0.055 * x * x;
                return -0.03 + arch + inertia + w1 + w2 + w3 + edgeDrop;
            }

            half4 main(float2 fragCoord) {
                float vis = clamp(iAlphaVis, 0.0, 1.0);
                if (vis <= 0.001) {
                    return half4(0.0);
                }

                float px = clamp(iProgX, 0.0, 1.48);
                float py = clamp(iProgY, 0.0, 1.48);
                float pAvg = 0.5 * (px + py);

                float fullW = iResolution.x * 0.36;
                float fullH = fullW * 0.78;

                // 双轴独立果冻弹簧尺寸（水滴下落拉伸、触底横向Q弹扩张）
                float curW = max(iDotSize * 0.6, iDotSize + (fullW - iDotSize) * px);
                float curH = max(iDotSize * 0.6, iDotSize + (fullH - iDotSize) * py);
                float2 radius = float2(curW * 0.5, curH * 0.5);

                // 从灵动岛下沿中心向下Q弹滑落并悬停在灵动岛下方 (iTopMargin = 44dp = 132px)
                float startTop = iStartCenterY - iDotSize * 0.5;
                float topM = startTop + (iTopMargin - startTop) * py;
                float2 center = float2(iResolution.x * 0.5, topM + radius.y);
                float2 pos = fragCoord - center;

                float expN = mix(2.0, 2.35, clamp(pAvg, 0.0, 1.0));
                float dist = sdSuperellipse(pos, radius, expN);

                // 1. 下方柔和弥散投影
                float2 shadowOffset = float2(0.0, radius.y * 0.16);
                float2 shadowRadius = radius * float2(1.02, 0.98);
                float sDist = sdSuperellipse(pos - shadowOffset, shadowRadius, expN);
                float shadowBlur = max(radius.y * 0.85, 18.0);
                float shadowAlpha = exp(-max(sDist, 0.0) / shadowBlur * 2.0) * 0.25 * vis;
                float shadowVert = smoothstep(-radius.y * 0.7, radius.y * 0.35, pos.y);
                shadowAlpha *= mix(0.28, 1.0, shadowVert);

                // 2. 光球内部着色
                float aa = 1.6;
                float mask = (1.0 - smoothstep(-aa, aa, dist)) * vis;

                float3 orbCol = float3(0.0);
                if (mask > 0.001) {
                    float2 uv = pos / max(radius, float2(1.0));
                    float edgeFactor = clamp(1.0 + dist / max(min(radius.x, radius.y), 1.0), 0.0, 1.0);

                    float yW = waveHeight(uv.x, iTime, iVoiceAmp, iSlosh);
                    float dy = uv.y - yW;
                    float liquidMask = smoothstep(-0.06, 0.10, dy);

                    // 上半部分：深邃纯黑 + 微弱边缘玻璃轮廓光
                    float3 topCol = float3(0.010, 0.011, 0.014);
                    float sideRim = pow(smoothstep(0.66, 0.99, edgeFactor), 2.8);
                    topCol += float3(0.14, 0.12, 0.11) * sideRim * smoothstep(-0.65, 0.05, uv.y) * 0.55;
                    topCol *= mix(1.0, 0.15, smoothstep(-0.25, -0.82, uv.y));

                    // 下半部分：柔和银灰液态玻璃球体质感
                    float bottomGrad = smoothstep(-0.05, 0.95, uv.y);
                    float horizVignette = 1.0 - smoothstep(0.30, 1.02, abs(uv.x)) * 0.38;
                    float3 silverBase = mix(float3(0.56, 0.60, 0.66), float3(0.76, 0.78, 0.81), bottomGrad);
                    silverBase *= horizVignette;

                    float centerGlow = exp(-pow(uv.x * 1.15, 2.0) - pow((uv.y - 0.62) * 1.75, 2.0));
                    silverBase += float3(0.22, 0.23, 0.24) * centerGlow;

                    float sideDark = smoothstep(0.58, 0.98, edgeFactor) * (0.45 + 0.55 * abs(uv.x));
                    silverBase = mix(silverBase, float3(0.26, 0.29, 0.34), sideDark * 0.55 * smoothstep(-0.08, 0.30, dy));

                    float outerGlassRim = smoothstep(0.84, 0.96, edgeFactor) * (1.0 - smoothstep(0.96, 1.0, edgeFactor));
                    silverBase += float3(0.22, 0.25, 0.28) * outerGlassRim * smoothstep(-0.05, 0.25, dy);

                    orbCol = mix(topCol, silverBase, liquidMask);

                    // 中间流动彩色光带（上暖橙红 + 细窄白青核心 + 下饱和电光蓝）
                    float shift = 0.10 * sin(iTime * 0.85);
                    float phase = uv.x * 1.4 + 0.4 * sin(iTime * 0.7);
                    float horizEnv = exp(-pow((uv.x - shift) * 1.42, 2.0));
                    float softEnv = 0.16 + 0.84 * horizEnv;

                    float warmDist = dy + 0.048;
                    float warmGlow = exp(-pow(warmDist / 0.082, 2.0)) * softEnv;
                    float3 warmColor = mix(
                        float3(1.0, 0.64, 0.20),
                        float3(1.0, 0.30, 0.10),
                        clamp(0.45 + 0.55 * (uv.x + 0.25 * sin(iTime * 0.7)), 0.0, 1.0)
                    );

                    float coolDist = dy - 0.052;
                    float coolGlow = exp(-pow(coolDist / 0.095, 2.0)) * softEnv;
                    float3 coolColor = mix(
                        float3(0.06, 0.62, 1.0),
                        float3(0.18, 0.38, 1.0),
                        clamp(0.5 + 0.5 * cos(phase - 0.3), 0.0, 1.0)
                    );

                    float coreLine = exp(-pow(dy / (0.022 + 0.008 * iVoiceAmp), 2.0)) * horizEnv;
                    float3 coreColor = mix(
                        float3(0.82, 0.97, 1.0),
                        float3(1.0, 0.94, 0.80),
                        clamp(0.5 + 0.45 * uv.x, 0.0, 1.0)
                    );

                    float wideBlue = exp(-pow((dy - 0.13) / 0.22, 2.0)) * softEnv * smoothstep(-0.06, 0.08, dy);
                    float rightEdgeWarm = exp(-pow((uv.x - 0.90) / 0.14, 2.0)) * exp(-pow((dy - 0.03) / 0.20, 2.0));

                    float bandStrength = smoothstep(0.10, 0.68, pAvg) * (1.0 + iVoiceAmp * 0.32 + abs(iSlosh) * 0.22);
                    orbCol += warmColor * warmGlow * 0.88 * bandStrength;
                    orbCol += coolColor * coolGlow * 0.95 * bandStrength;
                    orbCol += float3(0.08, 0.46, 0.96) * wideBlue * 0.34 * bandStrength;
                    orbCol += coreColor * coreLine * 0.88 * bandStrength;
                    orbCol += float3(0.92, 0.40, 0.16) * rightEdgeWarm * 0.38 * bandStrength;

                    orbCol = orbCol / (1.0 + orbCol * 0.22);
                    orbCol = clamp(orbCol, 0.0, 1.0);
                }

                // 预乘 alpha 输出
                float3 shadowCol = float3(0.08, 0.09, 0.12);
                float outAlpha = clamp(mask + shadowAlpha * (1.0 - mask), 0.0, 1.0);
                float3 outPremul = orbCol * mask + shadowCol * shadowAlpha * (1.0 - mask);
                return half4(half3(outPremul), half(outAlpha));
            }
        """
    }

    private val shader = RuntimeShader(AGSL_SHADER)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = this@OrbView.shader
    }

    // 双轴果冻阻尼弹簧（Y 轴垂直下落拉伸 + X 轴水平回弹扩张）
    private var progX: Float = 0f
    private var velX: Float = 0f
    private var progY: Float = 0f
    private var velY: Float = 0f
    private var target: Float = 0f

    private var stiffnessX: Float = 320f
    private var dampingRatioX: Float = 0.38f
    private var stiffnessY: Float = 245f
    private var dampingRatioY: Float = 0.36f

    // 内部液面惯性晃动弹簧
    private var slosh: Float = 0f
    private var sloshVel: Float = 0f

    // 时间与声波状态
    private var lastFrameMs: Long = 0L
    private var animTimeSec: Float = 0f
    private var targetVoiceAmp: Float = 0f
    private var smoothVoiceAmp: Float = 0f
    private var isGenerating: Boolean = false

    private var isShowing: Boolean = false
    private var pendingHideEnd: (() -> Unit)? = null

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun dispatchTouchEvent(event: MotionEvent?): Boolean = false

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    /**
     * 建议的悬浮窗高度（包含灵动岛下方间距 + Q弹超调空间 + 底部投影）
     */
    fun recommendedWindowHeightPx(screenWidthPx: Int): Int {
        val fullW = screenWidthPx * 0.36f
        val fullH = fullW * 0.78f
        val topMargin = dp(44f)
        return (topMargin + fullH * 2.45f).toInt()
    }

    fun isOrbVisible(): Boolean = isShowing || progX > 0.004f || progY > 0.004f

    fun setVoiceAmplitude(rawAmp: Float) {
        val normalized = when {
            rawAmp.isNaN() || rawAmp <= 0f -> 0f
            rawAmp > 1.5f -> (rawAmp / 80f).coerceIn(0f, 1f)
            else -> rawAmp.coerceIn(0f, 1f)
        }
        targetVoiceAmp = normalized
    }

    fun setGenerating(generating: Boolean) {
        isGenerating = generating
        if (generating) {
            targetVoiceAmp = 0.18f
        }
    }

    /**
     * 触发Q弹水滴展开；若已打开则注入一次果冻轻弹反馈
     */
    fun show() {
        pendingHideEnd = null
        if (!isShowing && progY <= 0.02f) {
            animTimeSec = 0f
            progX = 0f
            progY = 0f
            // 初始水滴喷射冲量：纵向先快速向下拉伸弹出，横向随后Q弹鼓开
            velY = 4.2f
            velX = 1.6f
            slosh = -0.55f
            sloshVel = 3.5f
        } else if (isShowing && progY > 0.7f) {
            // 已经在显示中再次唤醒时给一次轻微果冻Q弹脉动
            velY += 1.6f
            velX -= 0.9f
            sloshVel += 2.2f
        }
        isShowing = true
        target = 1f
        stiffnessY = 245f
        dampingRatioY = 0.36f
        stiffnessX = 325f
        dampingRatioX = 0.38f
        lastFrameMs = SystemClock.uptimeMillis()
        visibility = VISIBLE
        postInvalidateOnAnimation()
    }

    fun hide(onEnd: (() -> Unit)? = null) {
        if (!isShowing && progX <= 0.004f && progY <= 0.004f) {
            progX = 0f
            progY = 0f
            velX = 0f
            velY = 0f
            invalidate()
            onEnd?.invoke()
            return
        }
        isShowing = false
        targetVoiceAmp = 0f
        isGenerating = false
        pendingHideEnd = onEnd
        target = 0f
        // 向上吸附缩回灵动岛底部
        stiffnessY = 420f
        dampingRatioY = 0.78f
        stiffnessX = 460f
        dampingRatioX = 0.80f
        lastFrameMs = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    fun resetImmediate() {
        isShowing = false
        progX = 0f
        progY = 0f
        velX = 0f
        velY = 0f
        slosh = 0f
        sloshVel = 0f
        target = 0f
        targetVoiceAmp = 0f
        smoothVoiceAmp = 0f
        isGenerating = false
        pendingHideEnd = null
    }

    fun isPointInsideOrb(x: Float, y: Float): Boolean {
        if (width <= 0 || (progX <= 0.01f && progY <= 0.01f)) return false
        val px = progX.coerceIn(0f, 1.48f)
        val py = progY.coerceIn(0f, 1.48f)
        val dotSize = dp(16f)
        val fullW = width * 0.36f
        val fullH = fullW * 0.78f
        val curW = max(dotSize * 0.6f, dotSize + (fullW - dotSize) * px)
        val curH = max(dotSize * 0.6f, dotSize + (fullH - dotSize) * py)
        val rx = max(curW * 0.5f, 1f)
        val ry = max(curH * 0.5f, 1f)
        val startTop = dp(33f) - dotSize * 0.5f
        val topBase = dp(44f)
        val topMargin = startTop + (topBase - startTop) * py
        val cx = width * 0.5f
        val cy = topMargin + ry
        val nx = abs(x - cx) / rx
        val ny = abs(y - cy) / ry
        val pAvg = (0.5f * (px + py)).coerceIn(0f, 1f)
        val expN = 2.0 + 0.35 * pAvg
        return (nx.toDouble().pow(expN) + ny.toDouble().pow(expN)) <= 1.08
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val now = SystemClock.uptimeMillis()
        val rawDt = if (lastFrameMs == 0L) 0.0083f else (now - lastFrameMs) / 1000f
        lastFrameMs = now
        val dt = min(max(rawDt, 0.001f), 0.04f)

        // 4 子步双轴耦合果冻弹簧积分
        val dampX = 2f * dampingRatioX * sqrt(stiffnessX)
        val dampY = 2f * dampingRatioY * sqrt(stiffnessY)
        val subSteps = 4
        val h = dt / subSteps

        for (i in 0 until subSteps) {
            val prevVelY = velY
            val forceY = -stiffnessY * (progY - target) - dampY * velY
            velY += forceY * h
            progY += velY * h

            // 体积守恒挤压拉伸耦合（纵向加速拉长时横向微收，纵向触底减速回弹时横向鼓出）
            val accelY = (velY - prevVelY) / h
            val squashDrive = if (isShowing) (-accelY * 0.012f).coerceIn(-0.45f, 0.45f) else 0f
            val forceX = -stiffnessX * (progX - (target + squashDrive)) - dampX * velX
            velX += forceX * h
            progX += velX * h

            // 内部液面惯性晃动弹簧
            val sloshForce = -180f * slosh - 7.5f * sloshVel + accelY * 0.018f
            sloshVel += sloshForce * h
            slosh = (slosh + sloshVel * h).coerceIn(-0.65f, 0.65f)
        }

        if (!isShowing && target == 0f) {
            if ((progY <= 0.006f && progX <= 0.006f && abs(velY) < 0.08f) || (progY < 0f && progX < 0f)) {
                resetImmediate()
                val cb = pendingHideEnd
                pendingHideEnd = null
                cb?.invoke()
                return
            }
        }

        val smoothRate = if (targetVoiceAmp > smoothVoiceAmp) 14f else 6f
        smoothVoiceAmp += (targetVoiceAmp - smoothVoiceAmp) * min(1f, dt * smoothRate)
        if (!isGenerating) {
            targetVoiceAmp *= max(0f, 1f - dt * 5f)
        }

        val timeSpeed = if (isGenerating) 1.45f else (1.0f + smoothVoiceAmp * 0.35f)
        animTimeSec += dt * timeSpeed

        val alphaVis = (min(progX, progY) * 2.8f).coerceIn(0f, 1f)
        if (alphaVis > 0.001f) {
            shader.setFloatUniform("iResolution", width.toFloat(), height.toFloat())
            shader.setFloatUniform("iTime", animTimeSec)
            shader.setFloatUniform("iProgX", progX)
            shader.setFloatUniform("iProgY", progY)
            shader.setFloatUniform("iAlphaVis", alphaVis)
            shader.setFloatUniform("iDotSize", dp(16f))        // 48px 起点水滴
            shader.setFloatUniform("iStartCenterY", dp(33f))   // 99px，从灵动岛 (0..96px) 正下沿冒出
            shader.setFloatUniform("iTopMargin", dp(44f))      // 132px，稳稳悬停在灵动岛下方（留出约 36px 呼吸间距）
            shader.setFloatUniform("iVoiceAmp", smoothVoiceAmp)
            shader.setFloatUniform("iSlosh", slosh)

            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        }

        val springMoving = abs(progX - target) > 0.002f || abs(progY - target) > 0.002f ||
            abs(velX) > 0.01f || abs(velY) > 0.01f
        if (isShowing || springMoving || alphaVis > 0.001f) {
            postInvalidateOnAnimation()
        }
    }
}
