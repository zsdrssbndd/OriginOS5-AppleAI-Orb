package com.shibo.aiorb

import android.content.Context
import android.content.res.Configuration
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
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Apple Intelligence / 新版 Siri 灵动岛融合液态玻璃光球（v1.3 · 3D 交叉焦散月牙光瓣版）
 *
 * 核心光学结构（1:1 还原真机视频）：
 * 1. 双肩 3D 液态玻璃弯月面 (Double-Shoulder Meniscus)：左右内壁抬升并在贴近球壁处向下弯折，中部自然下凹托起焦散月牙光肚；
 * 2. 上半球 3D 烟熏球体暗部过渡 + 中心纯黑灵动岛核；下半球底部纯白强焦散聚光直融底边外溢（彻底消除底边生硬灰线）；
 * 3. 待机态并非单根横线，而是两束反向倾斜交叉的红橙/宝蓝立体焦散光瓣 + 下缘锐利上缘柔雾的亮白金青月牙焦点；
 * 4. 语音态为大跨度单波饱满下探的三原色加色丝绸光瓣（红/绿/蓝三维扭转交叠自然生成柠檬黄、电光青、洋红与纯白光核）。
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
            uniform float2 iPillSize;
            uniform float iTopAnchor;
            uniform float iOffsetX;
            uniform float iVoiceAmp;
            uniform float iVoiceMix;
            uniform float iSlosh;
            uniform float iDarkMode;

            float sdRoundedBox(float2 p, float2 b, float r) {
                float rr = min(r, min(b.x, b.y));
                float2 q = abs(p) - b + float2(rr);
                return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - rr;
            }

            float sdSuperellipse(float2 p, float2 r, float n) {
                float2 q = abs(p) / max(r, float2(0.001));
                float m = pow(pow(q.x, n) + pow(q.y, n), 1.0 / n);
                return (m - 1.0) * 0.5 * (r.x + r.y);
            }

            float sdIslandOrb(float2 p, float2 radius, float morph) {
                float pillCorner = min(radius.x, radius.y) * mix(1.0, 0.92, morph);
                float dPill = sdRoundedBox(p, radius, pillCorner);
                float dSquircle = sdSuperellipse(p, radius, 2.34);
                return mix(dPill, dSquircle, smoothstep(0.18, 0.88, morph));
            }

            // 待机态非对称焦散光瓣：上方柔和体积光晕渗入暗黑球腔，下方锐利弧形月牙边界贴合玻璃液面
            float idleCrescentPetal(float uvy, float yCurve, float thick, float upSoft, float downSharp, float env) {
                float dy = uvy - yCurve;
                float up = exp(-max(-dy - thick * 0.35, 0.0) / upSoft);
                float dn = 1.0 - smoothstep(thick * 0.45, thick * 0.45 + downSharp, dy);
                float dnGlow = exp(-max(dy - thick * 0.45, 0.0) / 0.075) * 0.28;
                return (min(up, dn) + min(up, dnGlow)) * env;
            }

            // 语音态三维扭转丝绸花瓣：两条异相正弦边交叉扭转，内部丝绒柔光渐变、外缘清晰弧线
            float2 voiceSilkPetal(
                float2 uv,
                float yVBase,
                float vAmpScale,
                float voicePinch,
                float vt,
                float f1,
                float f2,
                float p1,
                float p2,
                float thickBase
            ) {
                float ya = yVBase + vAmpScale * (0.85 * sin(uv.x * f1 + vt + p1) + 0.25 * cos(uv.x * 2.2 - vt * 0.75 + p2));
                float yb = yVBase + vAmpScale * (0.82 * sin(uv.x * f2 - vt * 0.88 + p2) - 0.22 * cos(uv.x * 2.0 + vt * 0.95 + p1));
                float pad = thickBase * voicePinch * (0.65 + 0.55 * exp(-pow(uv.x * 1.3, 2.0)));
                float yLo = min(ya, yb) - pad;
                float yHi = max(ya, yb) + pad;
                float dP = max(yLo - uv.y, uv.y - yHi);
                float body = (1.0 - smoothstep(-0.065, 0.016, dP)) * smoothstep(0.01, 0.12, voicePinch);
                float glow = exp(-max(dP, 0.0) / 0.095) * voicePinch * 0.42;
                return float2(body, glow);
            }

            half4 main(float2 fragCoord) {
                float vis = clamp(iAlphaVis, 0.0, 1.0);
                if (vis <= 0.001) {
                    return half4(0.0);
                }

                float px = clamp(iProgX, -0.08, 1.45);
                float py = clamp(iProgY, -0.08, 1.45);
                float pAvg = clamp(0.5 * (px + py), 0.0, 1.25);
                float morph = clamp(pAvg, 0.0, 1.0);

                float fullW = iResolution.x * 0.435;
                float fullH = fullW * 0.735;

                float curW = max(iPillSize.x * 0.72, iPillSize.x + (fullW - iPillSize.x) * px);
                float curH = max(iPillSize.y * 0.72, iPillSize.y + (fullH - iPillSize.y) * py);
                float2 radius = float2(curW * 0.5, curH * 0.5);

                float2 center = float2(iResolution.x * 0.5 + iOffsetX * (1.0 - smoothstep(0.0, 0.75, morph)), iTopAnchor + radius.y);
                float2 pos = fragCoord - center;

                float dist = sdIslandOrb(pos, radius, morph);
                float minR = max(min(radius.x, radius.y), 1.0);
                float2 uv = pos / max(radius, float2(1.0));

                float glassVis = smoothstep(0.14, 0.56, pAvg);
                float bandVis = smoothstep(0.22, 0.64, pAvg);
                float vMix = clamp(iVoiceMix, 0.0, 1.0) * bandVis;
                float vAmp = clamp(iVoiceAmp, 0.0, 1.0);

                // 1. 球体外部：两侧柔和弥散阴影 + 底部纯白/彩光焦散漫射光池
                float2 shadowOffset = float2(0.0, radius.y * 0.17);
                float sDist = sdIslandOrb(pos - shadowOffset, radius * float2(1.02, 0.99), morph);
                float shadowBlur = max(radius.y * 0.75, 16.0);
                float shadowBase = exp(-max(sDist, 0.0) / shadowBlur * 1.85) * vis * glassVis;
                float shadowVert = smoothstep(-radius.y * 0.45, radius.y * 0.45, pos.y);
                float shadowAlpha = shadowBase * shadowVert * mix(0.24, 0.45, iDarkMode);

                float poleDist = length(float2(uv.x * 1.12, (uv.y - 0.98) * 1.12));
                float causticHalo = exp(-max(dist, 0.0) / max(radius.y * 0.40, 10.0))
                    * exp(-poleDist * poleDist * 2.1)
                    * glassVis * vis;

                float3 voiceSpillTint = float3(
                    0.62 + 0.38 * sin(iTime * 2.2 + uv.x * 1.6),
                    0.68 + 0.32 * sin(iTime * 1.9 - uv.x * 1.5 + 1.4),
                    0.65 + 0.35 * cos(iTime * 2.3 + uv.x * 1.7)
                );
                float3 haloCol = mix(float3(1.0), mix(float3(1.0), voiceSpillTint, 0.55), vMix * iDarkMode);
                float haloStrength = mix(0.76, 0.25 + 0.28 * vMix, iDarkMode);

                // 2. 光球内部 3D 玻璃球腔与交叉焦散光瓣
                float aa = 1.35;
                float mask = (1.0 - smoothstep(-aa, aa, dist)) * vis;

                float3 orbCol = float3(0.0);
                if (mask > 0.001) {
                    float edgeDistPx = -dist;
                    float edgeNorm = clamp(1.0 - edgeDistPx / minR, 0.0, 1.0);
                    float absX = abs(uv.x);

                    // 双肩 3D 玻璃液体弯月面：中部自然下弯托起月牙光肚，左右肩部抬升并在贴近球壁处向下弯折
                    float centerDip = (0.115 + 0.055 * abs(iSlosh)) * (1.0 - 0.35 * vMix) * exp(-pow(uv.x * 1.85, 2.0));
                    float wallDrop = 0.28 * pow(clamp((absX - 0.73) / 0.25, 0.0, 1.0), 2.0);
                    float yMeniscus = 0.025 + centerDip + wallDrop + iSlosh * 0.09 * cos(uv.x * 1.4) + 0.022 * sin(uv.x * 1.5 + iTime * 1.2);
                    float dyM = uv.y - yMeniscus;

                    // 上半部分：3D 烟熏黑玻璃球腔侧壁体积光 + 中央纯黑灵动岛核
                    float3 topDome = float3(0.0);
                    float shoulder3D = smoothstep(0.46, 0.99, edgeNorm) * smoothstep(-0.68, 0.16, uv.y);
                    float equatorMist = exp(-max(-dyM, 0.0) / 0.22) * (0.35 + 0.65 * smoothstep(0.25, 0.92, absX)) * 0.15;
                    float3 topShadeCol = mix(float3(0.26, 0.27, 0.29), float3(0.15, 0.16, 0.18), iDarkMode);
                    topDome += topShadeCol * (pow(shoulder3D, 1.65) * 0.72 + equatorMist) * glassVis;
                    float islandCoreMask = smoothstep(0.12, 0.44, max(absX - 0.52, uv.y + 0.26));
                    topDome *= islandCoreMask;

                    // 下半部分（浅色模式）：烟熏银灰液态玻璃碗 + 两侧折射厚壁 + 底部直融边缘的纯白焦散光池
                    float lowerT = smoothstep(-0.02, 0.96, uv.y);
                    float3 lightGlass = mix(float3(0.46, 0.48, 0.52), float3(0.87, 0.89, 0.92), lowerT);
                    float sideWall = smoothstep(0.54, 0.93, edgeNorm) * smoothstep(0.32, 0.96, absX);
                    lightGlass = mix(lightGlass, float3(0.31, 0.34, 0.38), sideWall * 0.52);

                    float botPool = exp(-pow(uv.x * 0.96, 2.0) - pow((uv.y - 0.88) * 1.52, 2.0));
                    float botPole = exp(-pow(uv.x * 1.15, 2.0) - pow((uv.y - 0.99) * 2.1, 2.0));
                    float whiteWash = clamp(botPool * 0.88 + botPole * 0.65, 0.0, 1.0);
                    lightGlass = mix(lightGlass, float3(1.0), whiteWash);

                    // 下半部分（深色模式）：半透明黑曜石暗晶玻璃
                    float3 darkGlass = mix(float3(0.014, 0.017, 0.024), float3(0.085, 0.098, 0.125), pow(lowerT, 1.5));
                    float3 lowerGlass = mix(lightGlass, darkGlass, iDarkMode);

                    // 液面与球壁之间留出真实 3D 玻璃壁厚内缩
                    float wallInset = smoothstep(1.2, 5.5, edgeDistPx + 4.0 * smoothstep(0.35, 0.85, uv.y));
                    float liquidMask = smoothstep(-0.025, 0.030, dyM) * wallInset * glassVis;
                    orbCol = mix(topDome, lowerGlass, liquidMask);

                    // 左右双肩液面弯月面高光脊线
                    float meniscusRidge = exp(-pow(dyM / 0.018, 2.0)) * smoothstep(0.30, 0.88, absX) * wallInset * glassVis;
                    orbCol += float3(0.62, 0.65, 0.70) * meniscusRidge * mix(0.28, 0.20, iDarkMode);

                    // --- A. 待机态：两束反向倾斜交叉的三维焦散月牙光瓣（左红右蓝交汇出亮白金青月牙肚） ---
                    float idleEnv = pow(clamp(1.0 - pow(absX / 0.84, 2.0), 0.0, 1.0), 1.35);
                    float bellySag = (0.105 + 0.065 * abs(iSlosh)) * exp(-pow(uv.x * 1.55, 2.0));
                    float waveW = 0.088 * sin(uv.x * 1.85 + iTime * 1.05) + 0.022 * cos(iTime * 0.8);
                    float waveC = -0.088 * sin(uv.x * 1.80 + iTime * 1.05 - 0.35) - 0.018 * sin(iTime * 0.7);

                    float yW = 0.032 + bellySag * 0.90 + waveW * idleEnv;
                    float yC = 0.036 + bellySag * 0.95 + waveC * idleEnv;
                    float yG = 0.052 + bellySag * 1.05 + 0.35 * (waveW + waveC) * idleEnv;

                    float pRed = idleCrescentPetal(uv.y, yW, 0.044 * idleEnv, 0.088, 0.024, idleEnv);
                    float pBlue = idleCrescentPetal(uv.y, yC, 0.046 * idleEnv, 0.085, 0.024, idleEnv);
                    float pGreen = idleCrescentPetal(uv.y, yG, 0.034 * idleEnv, 0.042, 0.018, idleEnv)
                        * exp(-pow(uv.x * 1.9, 2.0));

                    float3 idleLight = float3(1.00, 0.22, 0.10) * (pRed * 1.15)
                        + float3(0.15, 0.92, 0.25) * (pGreen * 0.98)
                        + float3(0.06, 0.52, 1.00) * (pBlue * 1.22);

                    // --- B. 语音态：大跨度饱满下探的三原色加色丝绸花瓣 ---
                    float voicePinch = pow(clamp(1.0 - pow(absX / 0.97, 3.2), 0.0, 1.0), 0.72);
                    float centerSwell = 0.42 + 0.85 * exp(-pow(uv.x * 1.35, 2.0));
                    float vAmpScale = (0.165 + 0.115 * vAmp) * voicePinch * centerSwell;
                    float vt = iTime * 2.20;
                    float yVBase = 0.035 + 0.095 * exp(-pow(uv.x * 1.45, 2.0)) + iSlosh * 0.10 * cos(uv.x * 1.4);
                    float vThick = 0.036 + 0.026 * vAmp;

                    float2 rgR = voiceSilkPetal(uv, yVBase, vAmpScale, voicePinch, vt, 1.52, 1.30, 0.10, 2.25, vThick * 1.04);
                    float2 rgG = voiceSilkPetal(uv, yVBase, vAmpScale, voicePinch, vt, 1.38, 1.58, 2.15, 4.35, vThick * 0.98);
                    float2 rgB = voiceSilkPetal(uv, yVBase, vAmpScale, voicePinch, vt, 1.62, 1.34, 4.25, 0.40, vThick * 1.05);

                    float3 voiceLight = float3(1.00, 0.19, 0.12) * (rgR.x * 1.12 + rgR.y * 0.72)
                        + float3(0.12, 0.93, 0.22) * (rgG.x * 1.02 + rgG.y * 0.56)
                        + float3(0.05, 0.50, 1.00) * (rgB.x * 1.15 + rgB.y * 0.82);

                    orbCol += mix(idleLight, voiceLight, vMix) * bandVis;

                    // 左右最外侧玻璃球壁微弱暖橙折射高光点（还原特写细节）
                    float sideGlint = exp(-pow((absX - 0.965) / 0.036, 2.0)) * exp(-pow((uv.y - 0.06) / 0.20, 2.0)) * bandVis;
                    orbCol += float3(0.96, 0.46, 0.20) * (sideGlint * 0.44);

                    // 锐利玻璃菲涅尔内缘高光
                    float rimLine = smoothstep(2.6, 0.5, edgeDistPx) * (1.0 - smoothstep(0.5, -0.3, edgeDistPx));
                    float rimSoft = smoothstep(7.0, 1.0, edgeDistPx) * 0.32;
                    float lowerRim = smoothstep(-0.15, 0.22, uv.y) * (0.68 + 0.55 * smoothstep(0.15, 0.98, uv.y)) * glassVis;
                    float3 rimTint = mix(float3(1.0), clamp(voiceLight, float3(0.35), float3(1.0)), 0.35 * vMix);
                    orbCol += rimTint * (rimLine + rimSoft) * lowerRim * mix(0.85, 0.96, iDarkMode);

                    // 浅色模式底部中心边缘完全融入纯白焦散光池（消除任何底边深色描边）
                    float bottomEdgeWhite = (1.0 - iDarkMode) * glassVis
                        * smoothstep(0.55, 0.98, uv.y)
                        * exp(-pow(uv.x * 1.35, 2.0))
                        * smoothstep(6.0, 0.0, edgeDistPx);
                    orbCol = mix(orbCol, float3(1.0), bottomEdgeWhite);

                    float3 mapped = orbCol / (1.0 + max(orbCol - float3(0.78), float3(0.0)) * 0.38);
                    orbCol = clamp(mapped, 0.0, 1.0);
                }

                // 预乘 Alpha 输出
                float3 shadowCol = mix(float3(0.07, 0.08, 0.11), float3(0.0), iDarkMode);
                float haloAmt = clamp(causticHalo * haloStrength, 0.0, 0.85);
                float bgAlpha = clamp(shadowAlpha + haloAmt * (1.0 - 0.35 * iDarkMode), 0.0, 1.0);
                float3 bgPremul = clamp(shadowCol * shadowAlpha * (1.0 - haloAmt) + haloCol * haloAmt, float3(0.0), float3(1.0));

                float outAlpha = clamp(mask + bgAlpha * (1.0 - mask), 0.0, 1.0);
                float3 outPremul = orbCol * mask + bgPremul * (1.0 - mask);
                return half4(half3(outPremul), half(outAlpha));
            }
        """
    }

    enum class ThemeStyle {
        AUTO, LIGHT, DARK
    }

    private val shader = RuntimeShader(AGSL_SHADER)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = this@OrbView.shader
    }
    private val screenLoc = IntArray(2)

    var anchorToPhysicalScreenTop: Boolean = true
    var keepCapsuleAtZero: Boolean = false
    var pillWidthDp: Float = 96f
    var pillHeightDp: Float = 29f
    var pillTopDp: Float = 4.0f
    var pillOffsetXDp: Float = 0f

    fun applyIslandGeometry(widthDp: Float, heightDp: Float, topDp: Float, offsetXDp: Float) {
        pillWidthDp = widthDp.coerceIn(68f, 190f)
        pillHeightDp = heightDp.coerceIn(20f, 50f)
        pillTopDp = topDp.coerceIn(0f, 32f)
        pillOffsetXDp = offsetXDp.coerceIn(-48f, 48f)
        invalidate()
    }

    var themeStyle: ThemeStyle = ThemeStyle.AUTO
        set(value) {
            field = value
            invalidate()
        }

    private var progX: Float = 0f
    private var velX: Float = 0f
    private var progY: Float = 0f
    private var velY: Float = 0f
    private var target: Float = 0f

    private var stiffnessX: Float = 315f
    private var dampingRatioX: Float = 0.39f
    private var stiffnessY: Float = 238f
    private var dampingRatioY: Float = 0.36f

    private var slosh: Float = 0f
    private var sloshVel: Float = 0f
    private var smoothDarkMode: Float = 0f

    private var lastFrameMs: Long = 0L
    private var animTimeSec: Float = 0f
    private var targetVoiceAmp: Float = 0f
    private var smoothVoiceAmp: Float = 0f
    private var smoothVoiceMix: Float = 0f
    private var isGenerating: Boolean = false
    private var demoVoiceSimulation: Boolean = false

    private var isShowing: Boolean = false
    private var pendingHideEnd: (() -> Unit)? = null
    private var pendingPreRestore: (() -> Unit)? = null
    private var preRestoreFired: Boolean = false

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        smoothDarkMode = if (resolveIsDark()) 1f else 0f
    }

    override fun dispatchTouchEvent(event: MotionEvent?): Boolean = false

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private fun resolveIsDark(): Boolean {
        return when (themeStyle) {
            ThemeStyle.LIGHT -> false
            ThemeStyle.DARK -> true
            ThemeStyle.AUTO -> {
                val mask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                mask == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    fun recommendedWindowHeightPx(screenWidthPx: Int): Int {
        val fullW = screenWidthPx * 0.435f
        val fullH = fullW * 0.735f
        return (dp(10f) + fullH * 2.15f).toInt()
    }

    fun expandedOrbBottomPx(screenWidthPx: Int): Int {
        val fullW = screenWidthPx * 0.435f
        val fullH = fullW * 0.735f
        return (dp(pillTopDp) + fullH).toInt()
    }

    fun isOrbVisible(): Boolean = isShowing || progX > 0.004f || progY > 0.004f

    fun isDemoVoiceActive(): Boolean = demoVoiceSimulation

    fun setDemoVoiceSimulation(enabled: Boolean) {
        demoVoiceSimulation = enabled
        if (!enabled) {
            targetVoiceAmp = 0f
        } else if (!isOrbVisible()) {
            show()
        }
        postInvalidateOnAnimation()
    }

    fun setVoiceAmplitude(rawAmp: Float) {
        demoVoiceSimulation = false
        val normalized = when {
            rawAmp.isNaN() || rawAmp <= 0f -> 0f
            rawAmp > 1.5f -> (rawAmp / 65f).coerceIn(0f, 1f)
            else -> rawAmp.coerceIn(0f, 1f)
        }
        targetVoiceAmp = normalized
        if (isOrbVisible()) {
            postInvalidateOnAnimation()
        }
    }

    fun setGenerating(generating: Boolean) {
        isGenerating = generating
        if (generating) {
            targetVoiceAmp = max(targetVoiceAmp, 0.38f)
        }
        if (isOrbVisible()) {
            postInvalidateOnAnimation()
        }
    }

    fun show() {
        pendingHideEnd = null
        pendingPreRestore = null
        preRestoreFired = false
        smoothDarkMode = if (resolveIsDark()) 1f else 0f
        if (!isShowing && progY <= 0.02f) {
            animTimeSec = 0.12f
            progX = 0f
            progY = 0f
            velY = 4.35f
            velX = 1.85f
            slosh = -0.52f
            sloshVel = 3.4f
        } else if (isShowing && progY > 0.65f) {
            velY += 1.55f
            velX -= 0.85f
            sloshVel += 2.1f
        }
        isShowing = true
        target = 1f
        stiffnessY = 238f
        dampingRatioY = 0.36f
        stiffnessX = 315f
        dampingRatioX = 0.39f
        lastFrameMs = SystemClock.uptimeMillis()
        visibility = VISIBLE
        postInvalidateOnAnimation()
    }

    fun hide(onPreRestore: (() -> Unit)? = null, onEnd: (() -> Unit)? = null) {
        demoVoiceSimulation = false
        if (!isShowing && progX <= 0.004f && progY <= 0.004f) {
            resetImmediate()
            invalidate()
            onPreRestore?.invoke()
            onEnd?.invoke()
            return
        }
        isShowing = false
        targetVoiceAmp = 0f
        isGenerating = false
        pendingPreRestore = onPreRestore
        preRestoreFired = false
        pendingHideEnd = onEnd
        target = 0f
        stiffnessY = 480f
        dampingRatioY = 0.86f
        stiffnessX = 440f
        dampingRatioX = 0.88f
        lastFrameMs = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    fun resetImmediate() {
        isShowing = false
        demoVoiceSimulation = false
        progX = 0f
        progY = 0f
        velX = 0f
        velY = 0f
        slosh = 0f
        sloshVel = 0f
        target = 0f
        targetVoiceAmp = 0f
        smoothVoiceAmp = 0f
        smoothVoiceMix = 0f
        isGenerating = false
        pendingHideEnd = null
        pendingPreRestore = null
        preRestoreFired = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val now = SystemClock.uptimeMillis()
        val rawDt = if (lastFrameMs == 0L) 0.0083f else (now - lastFrameMs) / 1000f
        lastFrameMs = now
        val dt = min(max(rawDt, 0.001f), 0.04f)

        val dampX = 2f * dampingRatioX * sqrt(stiffnessX)
        val dampY = 2f * dampingRatioY * sqrt(stiffnessY)
        val subSteps = 4
        val h = dt / subSteps

        for (i in 0 until subSteps) {
            val prevVelY = velY
            val forceY = -stiffnessY * (progY - target) - dampY * velY
            velY += forceY * h
            progY += velY * h

            val accelY = (velY - prevVelY) / h
            val squashDrive = if (isShowing) (-accelY * 0.0115f).coerceIn(-0.42f, 0.42f) else 0f
            val forceX = -stiffnessX * (progX - (target + squashDrive)) - dampX * velX
            velX += forceX * h
            progX += velX * h

            val sloshForce = -175f * slosh - 7.2f * sloshVel + accelY * 0.017f
            sloshVel += sloshForce * h
            slosh = (slosh + sloshVel * h).coerceIn(-0.62f, 0.62f)
        }

        if (!isShowing && target == 0f) {
            // 光球缩回至接近胶囊轮廓（progY <= 0.20）时提前通知 LiquidVivo 灵动岛原地接棒，彻底消除收尾空白真空期
            if (!preRestoreFired && progY <= 0.20f) {
                preRestoreFired = true
                val preCb = pendingPreRestore
                pendingPreRestore = null
                preCb?.invoke()
            }
            if ((progY <= 0.008f && progX <= 0.008f && abs(velY) < 0.12f) || (progY < 0f && progX < 0f)) {
                val preCb = if (!preRestoreFired) pendingPreRestore else null
                val cb = pendingHideEnd
                resetImmediate()
                preCb?.invoke()
                cb?.invoke()
                return
            }
        }

        animTimeSec += dt

        if (demoVoiceSimulation) {
            val simWave = 0.50f + 0.32f * sin(animTimeSec * 5.2f) + 0.18f * sin(animTimeSec * 11.3f + 0.8f)
            targetVoiceAmp = simWave.coerceIn(0.18f, 1.0f)
        } else if (isGenerating) {
            val genWave = 0.38f + 0.22f * sin(animTimeSec * 3.8f)
            targetVoiceAmp = max(targetVoiceAmp * 0.92f, genWave)
        }

        val ampRate = if (targetVoiceAmp > smoothVoiceAmp) 15f else 5.5f
        smoothVoiceAmp += (targetVoiceAmp - smoothVoiceAmp) * min(1f, dt * ampRate)
        if (!isGenerating && !demoVoiceSimulation) {
            targetVoiceAmp *= max(0f, 1f - dt * 4.8f)
        }

        val wantVoiceMix = when {
            demoVoiceSimulation -> 1.0f
            isGenerating -> 0.90f
            smoothVoiceAmp > 0.045f -> ((smoothVoiceAmp - 0.045f) * 3.2f).coerceIn(0f, 1f)
            else -> 0f
        }
        val mixRate = if (wantVoiceMix > smoothVoiceMix) 8.5f else 3.2f
        smoothVoiceMix += (wantVoiceMix - smoothVoiceMix) * min(1f, dt * mixRate)

        val darkTarget = if (resolveIsDark()) 1f else 0f
        smoothDarkMode += (darkTarget - smoothDarkMode) * min(1f, dt * 10f)

        val alphaVis = if (keepCapsuleAtZero) {
            if (isShowing || target > 0f || progY > 0.002f || progX > 0.002f) 1f else 0f
        } else if (isShowing) {
            // 展开第 0 帧即 100% 实心覆盖胶囊，杜绝展开初期的半透明虚影断层
            1f
        } else {
            // 收起过程保持实心缩回胶囊轮廓，仅在最后 14% 与已接棒的 LiquidVivo 灵动岛交叉淡出
            (max(progX, progY) / 0.14f).coerceIn(0f, 1f)
        }
        if (alphaVis > 0.001f) {
            var topAnchorPx = dp(pillTopDp)
            if (anchorToPhysicalScreenTop) {
                getLocationOnScreen(screenLoc)
                if (screenLoc[1] > 0 && screenLoc[1] < dp(60f)) {
                    topAnchorPx -= screenLoc[1].toFloat()
                }
            }

            shader.setFloatUniform("iResolution", width.toFloat(), height.toFloat())
            shader.setFloatUniform("iTime", animTimeSec)
            shader.setFloatUniform("iProgX", progX)
            shader.setFloatUniform("iProgY", progY)
            shader.setFloatUniform("iAlphaVis", alphaVis)
            shader.setFloatUniform("iPillSize", dp(pillWidthDp), dp(pillHeightDp))
            shader.setFloatUniform("iTopAnchor", topAnchorPx)
            shader.setFloatUniform("iOffsetX", dp(pillOffsetXDp))
            shader.setFloatUniform("iVoiceAmp", smoothVoiceAmp)
            shader.setFloatUniform("iVoiceMix", smoothVoiceMix)
            shader.setFloatUniform("iSlosh", slosh)
            shader.setFloatUniform("iDarkMode", smoothDarkMode)

            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        }

        val springMoving = abs(progX - target) > 0.002f || abs(progY - target) > 0.002f ||
            abs(velX) > 0.01f || abs(velY) > 0.01f
        if (isShowing || springMoving || alphaVis > 0.001f) {
            postInvalidateOnAnimation()
        }
    }
}
