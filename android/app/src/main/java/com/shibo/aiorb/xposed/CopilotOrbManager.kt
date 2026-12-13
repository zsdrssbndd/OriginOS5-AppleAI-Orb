package com.shibo.aiorb.xposed

import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.shibo.aiorb.OrbView
import com.shibo.aiorb.config.OrbConfig
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * 运行在 com.vivo.ai.copilot 进程内的顶部灵动岛融合光球 & 磨砂白消息卡融合管理器（v1.7.0）：
 * 1. 直连常驻 com.android.systemui 实现灵动岛 ↔ 光球互斥平滑动画；
 * 2. 清除上方白背板与发送框上方的 3 条推荐词条，底部发送框保持纯透明细边胶囊；
 * 3. 在底部透明发送框正上方挂载原生「磨砂白液态玻璃消息卡」，实时流式同步呈现
 *    【你的提问 + 小V深度推理思考过程 + 小V正式回复】，完整装在磨砂白卡片内且永不被光球遮挡。
 */
object CopilotOrbManager {

    private const val TAG = "AIOrb"
    private const val ORB_VIEW_TAG = "apple_ai_orb_view_tag"
    private const val FROSTED_CARD_TAG = "apple_ai_frosted_reply_card"
    private const val LISTENER_TAG_KEY = 0x5A10B002
    private const val STYLED_BLACK_BAR_KEY = 0x5A10B005
    private const val STYLED_CHIP_KEY = 0x5A10B007

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeDecorRef: WeakReference<FrameLayout>? = null
    private var activeOrbRef: WeakReference<OrbView>? = null
    private var activeCardRef: WeakReference<LinearLayout>? = null
    private var activeCardScrollRef: WeakReference<ScrollView>? = null
    private var activeCardBodyRef: WeakReference<TextView>? = null
    private var lastHostCtx: Context? = null
    private var harmonizeScheduled = false
    private var lastMirroredKey = ""

    // 浮窗显示期间轻量轮询（220ms），确保小V流式推理/打字不触发 layout 时也能实时同步进磨砂白卡片
    private val streamSyncRunnable = object : Runnable {
        override fun run() {
            val frame = activeDecorRef?.get() ?: return
            if (!frame.isAttachedToWindow || frame.visibility != View.VISIBLE) return
            harmonizeXiaoVPanel(frame)
            mainHandler.postDelayed(this, 220L)
        }
    }

    private fun dp(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    private fun readIslandConfig(ctx: Context): OrbConfig.IslandConfig {
        runCatching {
            val raw = Settings.System.getString(ctx.contentResolver, OrbConfig.SYSTEM_SETTING_ROUTE_KEY)
            if (!raw.isNullOrBlank()) {
                return OrbConfig.IslandConfig.fromJson(JSONObject(raw))
            }
        }
        return OrbConfig.IslandConfig()
    }

    private fun applyEffectiveOrbGeometry(ctx: Context, orb: OrbView, ic: OrbConfig.IslandConfig) {
        if (ic.linkLiquidIsland) {
            val parsed = runCatching {
                val raw = Settings.System.getString(ctx.contentResolver, OrbConfig.SYSTEM_SETTING_SMART_ISLAND_RECT)
                if (!raw.isNullOrBlank()) {
                    val parts = raw.split(",")
                    if (parts.size == 4) {
                        FloatArray(4) { idx -> parts[idx].toFloat() }
                    } else null
                } else null
            }.getOrNull()
            if (parsed != null) {
                orb.applyIslandGeometry(parsed[0], parsed[1], parsed[2], parsed[3])
            } else {
                // 回退至实测 LiquidVivo SmartIsland 默认顶部居中胶囊坐标
                orb.applyIslandGeometry(84f, 30f, 4f, 0f)
            }
            orb.keepCapsuleAtZero = false
            return
        }
        orb.applyIslandGeometry(ic.widthDp, ic.heightDp, ic.topDp, ic.offsetXDp)
        orb.keepCapsuleAtZero = ic.enabled
    }

    private var lastSuppressedSent: Boolean? = null

    private fun notifyIslandSuppressed(ctx: Context?, suppressed: Boolean) {
        if (lastSuppressedSent == suppressed) return
        lastSuppressedSent = suppressed
        val c = ctx ?: lastHostCtx ?: return
        OrbConfig.setOrbActiveSignal(c, suppressed)
        OrbConfig.sendIslandCommand(c, OrbConfig.CMD_SUPPRESS) {
            putExtra("suppressed", suppressed)
        }
    }

    fun attachAndShow(decorView: View) {
        val frame = decorView as? FrameLayout ?: return
        lastHostCtx = frame.context.applicationContext
        mainHandler.post {
            notifyIslandSuppressed(frame.context, true)
            ensureCutoutFullLayout(frame)
            activeDecorRef = WeakReference(frame)
            val orb = ensureOrbChild(frame)
            ensureFrostedReplyCard(frame)
            val ic = readIslandConfig(frame.context)
            applyEffectiveOrbGeometry(frame.context, orb, ic)
            orb.bringToFront()
            orb.show()
            attachHarmonizeObserver(frame)
            scheduleHarmonize(frame)
            startStreamSync()
            Log.i(TAG, "OrbView + frosted white reply & reasoning card active")
        }
    }

    fun ensureShown() {
        mainHandler.post {
            val frame = activeDecorRef?.get() ?: return@post
            if (!frame.isAttachedToWindow || frame.visibility != View.VISIBLE) return@post
            ensureCutoutFullLayout(frame)
            val orb = ensureOrbChild(frame)
            ensureFrostedReplyCard(frame)
            orb.bringToFront()
            scheduleHarmonize(frame)
            startStreamSync()
            if (!orb.isOrbVisible()) {
                val ic = readIslandConfig(frame.context)
                applyEffectiveOrbGeometry(frame.context, orb, ic)
                orb.show()
                orb.post { notifyIslandSuppressed(frame.context, true) }
            }
        }
    }

    fun hideSmooth() {
        mainHandler.post {
            stopStreamSync()
            activeCardRef?.get()?.visibility = View.GONE
            lastMirroredKey = ""
            val orb = activeOrbRef?.get()
            if (orb != null) {
                var restored = false
                val restoreIsland = {
                    if (!restored) {
                        restored = true
                        notifyIslandSuppressed(orb.context, false)
                    }
                }
                mainHandler.postDelayed({ restoreIsland() }, 550L)
                orb.hide(
                    onPreRestore = { restoreIsland() },
                    onEnd = { restoreIsland() }
                )
            } else {
                notifyIslandSuppressed(null, false)
            }
        }
    }

    fun onPanelDetached(decorView: View) {
        mainHandler.post {
            stopStreamSync()
            notifyIslandSuppressed(decorView.context, false)
            detachHarmonizeObserver(decorView)
            lastMirroredKey = ""
            val cur = activeDecorRef?.get()
            if (cur === decorView) {
                activeOrbRef?.get()?.resetImmediate()
                activeOrbRef = null
                activeCardRef = null
                activeCardScrollRef = null
                activeCardBodyRef = null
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
            activeDecorRef?.get()?.let { scheduleHarmonize(it) }
        }
    }

    private fun startStreamSync() {
        mainHandler.removeCallbacks(streamSyncRunnable)
        mainHandler.postDelayed(streamSyncRunnable, 220L)
    }

    private fun stopStreamSync() {
        mainHandler.removeCallbacks(streamSyncRunnable)
    }

    private fun attachHarmonizeObserver(frame: FrameLayout) {
        if (frame.getTag(LISTENER_TAG_KEY) != null) return
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            if (frame.isAttachedToWindow && frame.visibility == View.VISIBLE) {
                scheduleHarmonize(frame)
            }
        }
        frame.viewTreeObserver.addOnGlobalLayoutListener(listener)
        frame.setTag(LISTENER_TAG_KEY, listener)
    }

    private fun detachHarmonizeObserver(view: View) {
        val listener = view.getTag(LISTENER_TAG_KEY) as? ViewTreeObserver.OnGlobalLayoutListener ?: return
        runCatching {
            if (view.viewTreeObserver.isAlive) {
                view.viewTreeObserver.removeOnGlobalLayoutListener(listener)
            }
        }
        view.setTag(LISTENER_TAG_KEY, null)
    }

    private fun scheduleHarmonize(frame: FrameLayout) {
        if (harmonizeScheduled) return
        harmonizeScheduled = true
        mainHandler.postDelayed({
            harmonizeScheduled = false
            if (frame.isAttachedToWindow && frame.visibility == View.VISIBLE) {
                harmonizeXiaoVPanel(frame)
            }
        }, 45L)
    }

    private data class CapturedLine(
        val y: Int,
        val text: String,
        val isReasoning: Boolean,
        val view: View
    )

    private fun harmonizeXiaoVPanel(root: FrameLayout) {
        val ctx = root.context
        val dm = ctx.resources.displayMetrics
        val screenW = minOf(dm.widthPixels, dm.heightPixels)
        val screenH = maxOf(dm.widthPixels, dm.heightPixels)
        val bottomBarMinY = (screenH * 0.78f).toInt()

        val loc = IntArray(2)
        var bottomInputAnchorText: TextView? = null

        // 第一遍：先找底部发送框位置，保证对话/推理采集区域精确到发送框上方
        fun findBottomAnchor(view: View, depth: Int) {
            if (depth > 14 || view.visibility != View.VISIBLE) return
            if (view.tag == ORB_VIEW_TAG || view.tag == FROSTED_CARD_TAG) return
            if (view is TextView) {
                view.getLocationOnScreen(loc)
                val combined = "${view.text?.toString().orEmpty()} ${view.hint?.toString().orEmpty()}"
                if (loc[1] >= bottomBarMinY &&
                    (combined.contains("点击输入") || combined.contains("按住说话") || combined.contains("我在听") || combined.contains("请说") || combined.contains("输入"))
                ) {
                    bottomInputAnchorText = view
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) findBottomAnchor(view.getChildAt(i), depth + 1)
            }
        }
        runCatching { findBottomAnchor(root, 0) }

        var bottomBarTopPx = screenH - dp(ctx, 108f).toInt()
        val inputBar = findBottomInputCapsule(bottomInputAnchorText, root, screenW, bottomBarMinY)
        if (inputBar != null) {
            inputBar.getLocationOnScreen(loc)
            if (loc[1] > screenH / 2) {
                bottomBarTopPx = loc[1]
            }
            applyTransparentBottomBarStyle(inputBar)
        }

        val contentLimitY = bottomBarTopPx - dp(ctx, 10f).toInt()
        val topHalfY = (screenH * 0.52f).toInt()
        val allTextAboveBar = mutableListOf<CapturedLine>()
        val topAreaNonBarViews = mutableListOf<View>()

        // 第二遍：清理发送框以上的所有白色背板，并用通用方式收集所有文本（兼容 TextView、自定义富文本/Markdown 推理控件）
        fun walk(view: View, depth: Int) {
            if (depth > 16 || view.visibility != View.VISIBLE) return
            if (view.tag == ORB_VIEW_TAG ||
                view.tag == FROSTED_CARD_TAG ||
                view === inputBar ||
                (inputBar != null && isDescendantOf(view, inputBar)) ||
                view.javaClass.name.contains("MyGlRenderView")
            ) return

            val w = view.width
            val h = view.height
            view.getLocationOnScreen(loc)
            val y = loc[1]

            // 清除发送框上方的大面积白/浅色背板
            if (y < contentLimitY &&
                w >= (screenW * 0.34f).toInt() &&
                h >= dp(ctx, 28f).toInt() &&
                h <= (screenH * 0.78f).toInt()
            ) {
                if (isOpaqueLightSurface(view)) {
                    clearViewSurface(view)
                    if (view !is ViewGroup && view !is TextView) {
                        view.alpha = 0f
                    }
                }
            }

            if (y < contentLimitY) {
                val extracted = extractTextFromAnyView(view)
                if (extracted.isNotEmpty()) {
                    val isReason = isReasoningView(view, extracted)
                    allTextAboveBar += CapturedLine(y, extracted, isReason, view)
                    if (view !is ViewGroup) {
                        topAreaNonBarViews += view
                    }
                } else if (view !is ViewGroup && y < contentLimitY && h < (screenH * 0.65f).toInt()) {
                    topAreaNonBarViews += view
                }
            }

            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    walk(view.getChildAt(i), depth + 1)
                }
            }
        }
        runCatching { walk(root, 0) }

        // 判断当前处于「待机推荐词条态」还是「已有提问/推理/回复态」
        val hasActiveConversation = allTextAboveBar.any {
            it.y < topHalfY || it.isReasoning || it.text.length > 26
        }

        val card = ensureFrostedReplyCard(root)
        val bodyTv = activeCardBodyRef?.get()
        val scroll = activeCardScrollRef?.get()

        if (!hasActiveConversation) {
            // 待机态：发送框上方只有 3 条推荐词条 -> 彻底隐藏它们，不显示磨砂白卡片
            for (item in allTextAboveBar) {
                hideSuggestionPillForText(item.view, root, inputBar, screenW)
            }
            card.visibility = View.GONE
            lastMirroredKey = ""
            return
        }

        // 对话/推理态：将发送框上方所有原位文本/推理控件与小图标全部隐形，统一在下方磨砂白卡片内完整展示
        for (v in topAreaNonBarViews) {
            v.alpha = 0f
        }
        val ordered = allTextAboveBar.sortedBy { it.y }
        val filtered = mutableListOf<CapturedLine>()
        val seenTexts = mutableSetOf<String>()
        for (item in ordered) {
            item.view.alpha = 0f
            val t = item.text
            if (t.contains("AI生成") || t.contains("AI 生成") || t == "复制" || t == "朗读" || t == "重新生成") {
                continue
            }
            if (seenTexts.add(t)) {
                filtered += item
            }
        }

        if (filtered.isNotEmpty() && bodyTv != null) {
            val key = filtered.joinToString("\u0001") { "${it.isReasoning}:${it.text}" }
            if (key != lastMirroredKey) {
                lastMirroredKey = key
                bodyTv.text = buildStyledCardContent(filtered)
                scroll?.post { scroll.fullScroll(View.FOCUS_DOWN) }
            }

            val lp = card.layoutParams as FrameLayout.LayoutParams
            val desiredBottomMargin = (screenH - bottomBarTopPx)
                .coerceIn(dp(ctx, 72f).toInt(), (screenH * 0.55f).toInt()) + dp(ctx, 12f).toInt()
            if (lp.bottomMargin != desiredBottomMargin) {
                lp.bottomMargin = desiredBottomMargin
                card.layoutParams = lp
            }

            if (card.visibility != View.VISIBLE) {
                card.alpha = 0f
                card.translationY = dp(ctx, 16f)
                card.visibility = View.VISIBLE
                card.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(220L)
                    .start()
            }
            card.bringToFront()
            activeOrbRef?.get()?.bringToFront()
        } else {
            card.visibility = View.GONE
            lastMirroredKey = ""
        }
    }

    /**
     * 通用文本提取器：兼容标准 TextView、自定义 Markdown/RichTextView（反射 getText()）、
     * contentDescription 以及 Android AccessibilityNodeInfo（覆盖一切自绘推理控件）。
     */
    private fun extractTextFromAnyView(view: View): String {
        if (view is TextView) {
            val t = view.text?.toString()?.trim().orEmpty()
            if (t.isNotEmpty()) return t
        }
        if (view is ViewGroup) {
            // 仅对自定义叶子或带直接 contentDescription 的特殊推理容器提取，避免与子 View 重复
            return ""
        }
        val desc = view.contentDescription?.toString()?.trim().orEmpty()
        if (desc.length >= 2) return desc

        val reflected = runCatching {
            val m = view.javaClass.getMethod("getText")
            (m.invoke(view) as? CharSequence)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        if (reflected.isNotEmpty()) return reflected

        return runCatching {
            val info = view.createAccessibilityNodeInfo()
            val t = (info?.text ?: info?.contentDescription)?.toString()?.trim().orEmpty()
            @Suppress("DEPRECATION")
            info?.recycle()
            t
        }.getOrDefault("")
    }

    private fun isReasoningView(view: View, txt: String): Boolean {
        if (txt.contains("深度思考") || txt.contains("思考中") || txt.contains("已思考") || txt.contains("思考过程") || txt.contains("推理")) {
            return true
        }
        val clsName = view.javaClass.name.lowercase()
        if (clsName.contains("think") || clsName.contains("reason") || clsName.contains("cot")) {
            return true
        }
        val idName = runCatching {
            if (view.id != View.NO_ID) view.resources.getResourceEntryName(view.id).lowercase() else ""
        }.getOrDefault("")
        if (idName.contains("think") || idName.contains("reason") || idName.contains("cot")) {
            return true
        }
        if (view is TextView) {
            val c = view.currentTextColor
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
            val isMutedGray = r in 95..175 && g in 95..175 && b in 95..175
            return isMutedGray && txt.length >= 16
        }
        return false
    }

    /**
     * 在磨砂白卡片内部清晰分区排版：用户提问（柔和灰） + 💭 推理思考（淡灰小字） + 小V正式回复（深黑正文）
     */
    private fun buildStyledCardContent(lines: List<CapturedLine>): CharSequence {
        val sb = SpannableStringBuilder()
        lines.forEachIndexed { idx, item ->
            if (idx > 0) sb.append("\n\n")
            val start = sb.length
            when {
                idx == 0 && lines.size >= 2 && !item.isReasoning && item.text.length <= 60 -> {
                    sb.append("“${item.text}”")
                    sb.setSpan(ForegroundColorSpan(Color.parseColor("#6B7280")), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(RelativeSizeSpan(0.88f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                item.isReasoning -> {
                    val prefix = if (item.text.startsWith("💭") || item.text.contains("思考")) "" else "💭 "
                    sb.append(prefix).append(item.text)
                    sb.setSpan(ForegroundColorSpan(Color.parseColor("#64748B")), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(RelativeSizeSpan(0.86f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                else -> {
                    sb.append(item.text)
                    sb.setSpan(ForegroundColorSpan(Color.parseColor("#14171F")), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        return sb
    }

    /**
     * 在发送框正上方创建专属「磨砂白液态玻璃消息卡」（容纳推理过程 + 正式回复，支持平滑滚动）
     */
    private fun ensureFrostedReplyCard(frame: FrameLayout): LinearLayout {
        val existing = frame.findViewWithTag<LinearLayout>(FROSTED_CARD_TAG)
        if (existing != null) {
            activeCardRef = WeakReference(existing)
            return existing
        }

        val ctx = frame.context
        val dm = ctx.resources.displayMetrics
        val screenH = maxOf(dm.widthPixels, dm.heightPixels)

        val card = LinearLayout(ctx).apply {
            tag = FROSTED_CARD_TAG
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(ctx, 10f)
            setPadding(dp(ctx, 18f).toInt(), dp(ctx, 14f).toInt(), dp(ctx, 18f).toInt(), dp(ctx, 14f).toInt())
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#E6FFFFFF"),
                    Color.parseColor("#D2F2F6FC")
                )
            ).apply {
                cornerRadius = dp(ctx, 24f)
                setStroke(
                    dp(ctx, 1.2f).toInt().coerceAtLeast(1),
                    Color.parseColor("#F0FFFFFF")
                )
            }
        }

        val scroll = object : ScrollView(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxH = (screenH * 0.52f).toInt()
                val limited = MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, limited)
            }
        }.apply {
            isVerticalScrollBarEnabled = false
        }

        val bodyTv = TextView(ctx).apply {
            setTextColor(Color.parseColor("#14171F"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.2f)
            setLineSpacing(dp(ctx, 3.5f), 1f)
        }
        scroll.addView(bodyTv)
        card.addView(scroll)

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            leftMargin = dp(ctx, 16f).toInt()
            rightMargin = dp(ctx, 16f).toInt()
            bottomMargin = dp(ctx, 120f).toInt()
        }
        frame.addView(card, lp)

        activeCardRef = WeakReference(card)
        activeCardScrollRef = WeakReference(scroll)
        activeCardBodyRef = WeakReference(bodyTv)
        return card
    }

    private fun hideSuggestionPillForText(
        tv: View,
        root: FrameLayout,
        inputBar: ViewGroup?,
        screenW: Int
    ) {
        val ctx = tv.context
        var pill: View = tv
        var cur: View? = tv.parent as? View
        var steps = 0
        while (cur != null && cur !== root && cur !== inputBar && steps < 4) {
            if (cur.height in dp(ctx, 24f).toInt()..dp(ctx, 68f).toInt() &&
                cur.width in dp(ctx, 60f).toInt()..(screenW * 0.94f).toInt() &&
                (inputBar == null || !isDescendantOf(inputBar, cur))
            ) {
                pill = cur
            }
            cur = cur.parent as? View
            steps++
        }
        pill.alpha = 0f
        pill.visibility = View.GONE
        pill.setTag(STYLED_CHIP_KEY, true)
    }

    private fun findBottomInputCapsule(
        anchor: TextView?,
        root: FrameLayout,
        screenW: Int,
        bottomBarMinY: Int
    ): ViewGroup? {
        val ctx = root.context
        if (anchor != null) {
            var best: ViewGroup? = null
            var cur: View? = anchor.parent as? View
            var steps = 0
            while (cur != null && cur !== root && steps < 6) {
                if (cur is ViewGroup &&
                    cur.width >= (screenW * 0.55f).toInt() &&
                    cur.height in dp(ctx, 40f).toInt()..dp(ctx, 115f).toInt()
                ) {
                    best = cur
                }
                cur = cur.parent as? View
                steps++
            }
            if (best != null) return best
        }

        val loc = IntArray(2)
        var fallback: ViewGroup? = null
        fun scan(v: View, depth: Int) {
            if (depth > 10 || v.visibility != View.VISIBLE || v.tag == ORB_VIEW_TAG || v.tag == FROSTED_CARD_TAG) return
            if (v is ViewGroup) {
                v.getLocationOnScreen(loc)
                if (loc[1] >= bottomBarMinY &&
                    v.width >= (screenW * 0.65f).toInt() &&
                    v.height in dp(ctx, 42f).toInt()..dp(ctx, 108f).toInt()
                ) {
                    fallback = v
                }
                for (i in 0 until v.childCount) scan(v.getChildAt(i), depth + 1)
            }
        }
        scan(root, 0)
        return fallback
    }

    private fun applyTransparentBottomBarStyle(bar: ViewGroup) {
        val ctx = bar.context
        fun styleChildren(v: View) {
            if (v !== bar) {
                clearViewSurface(v)
            }
            if (v is TextView) {
                v.setTextColor(Color.parseColor("#FFFFFFFF"))
                v.setHintTextColor(Color.parseColor("#DCFFFFFF"))
                v.setShadowLayer(dp(ctx, 3f), 0f, dp(ctx, 1f), Color.parseColor("#AA000000"))
            } else if (v is ImageView) {
                v.setColorFilter(Color.parseColor("#F5FFFFFF"), PorterDuff.Mode.SRC_IN)
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    styleChildren(v.getChildAt(i))
                }
            }
        }
        styleChildren(bar)

        clearCardViewBg(bar)
        bar.backgroundTintList = null
        bar.background = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadius = dp(ctx, 99f)
            setStroke(
                dp(ctx, 1.0f).toInt().coerceAtLeast(1),
                Color.parseColor("#66FFFFFF")
            )
        }
        bar.elevation = 0f
        bar.clipToOutline = true
        bar.setTag(STYLED_BLACK_BAR_KEY, true)
    }

    private fun clearViewSurface(view: View) {
        clearCardViewBg(view)
        view.backgroundTintList = null
        view.background = null
        view.elevation = 0f
    }

    private fun clearCardViewBg(view: View) {
        if (view.javaClass.name.contains("CardView", ignoreCase = true)) {
            runCatching {
                val m = view.javaClass.getMethod("setCardBackgroundColor", Int::class.javaPrimitiveType)
                m.invoke(view, Color.TRANSPARENT)
            }
        }
    }

    private fun isDescendantOf(child: View, ancestor: View): Boolean {
        var cur: View? = child
        while (cur != null) {
            if (cur === ancestor) return true
            cur = cur.parent as? View
        }
        return false
    }

    private fun isOpaqueLightSurface(view: View): Boolean {
        val bg = view.background ?: return view.javaClass.name.contains("CardView", ignoreCase = true)
        return when (bg) {
            is ColorDrawable -> isLightColor(bg.color)
            is GradientDrawable -> {
                val c = bg.color?.defaultColor
                if (c != null) isLightColor(c) else true
            }
            else -> {
                val cls = bg.javaClass.name.lowercase()
                cls.contains("roundrect") ||
                    cls.contains("cardview") ||
                    cls.contains("materialshape") ||
                    cls.contains("blur") ||
                    cls.contains("ripple")
            }
        }
    }

    private fun isLightColor(color: Int): Boolean {
        val a = Color.alpha(color)
        if (a < 80) return false
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return r >= 200 && g >= 200 && b >= 200
    }

    private fun ensureCutoutFullLayout(frame: FrameLayout) {
        runCatching {
            val lp = frame.layoutParams as? WindowManager.LayoutParams ?: return
            if (lp.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                val wm = frame.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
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
