package com.shibo.aiorb

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.shibo.aiorb.ai.DeepSeekClient
import com.shibo.aiorb.ai.GeminiLauncher
import com.shibo.aiorb.config.OrbConfig
import java.util.Locale

/**
 * 长按电源键唤醒的 Apple Intelligence 灵动岛融合光球 + DeepSeek 流式毛玻璃智能体浮窗
 */
class DeepSeekAssistantActivity : AppCompatActivity() {

    companion object {
        private const val REQ_RECORD_AUDIO = 1001
        const val EXTRA_GEMINI_BRIDGE = "extra_gemini_bridge"
    }

    private lateinit var orbView: OrbView
    private lateinit var cardContainer: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var modelChip: TextView
    private lateinit var ttsChip: TextView
    private lateinit var scrollView: ScrollView
    private lateinit var userQueryText: TextView
    private lateinit var reasoningText: TextView
    private lateinit var answerText: TextView
    private lateinit var copyBtn: TextView
    private lateinit var inputEdit: EditText
    private lateinit var micBtn: TextView

    private val deepSeekClient = DeepSeekClient()
    private val history = mutableListOf<DeepSeekClient.Message>()

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var speechRetryCount = 0
    private var isClosing = false
    private var useSystemUiOrb = false
    private var lastAmpBroadcastMs = 0L
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val answerBuffer = StringBuilder()
    private val reasoningBuffer = StringBuilder()

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun isDarkTheme(): Boolean {
        val mask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                blurBehindRadius = dp(26f)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }

        if (handleGeminiBridgeIfRequested(intent)) {
            return
        }

        useSystemUiOrb = OrbConfig.isSystemUiHookActive(this)
        initTts()
        buildUi()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                dismissSmoothly()
            }
        })

        val ic = OrbConfig.getIslandConfig(this)
        orbView.applyIslandGeometry(ic.widthDp, ic.heightDp, ic.topDp, ic.offsetXDp)
        orbView.keepCapsuleAtZero = ic.enabled

        if (useSystemUiOrb) {
            // 单窗 0ms 连续变身：由 SystemUI 原生顶层窗口接管光球，本窗口仅渲染液态玻璃对话卡片
            orbView.visibility = View.GONE
            OrbConfig.sendIslandCommand(this, OrbConfig.CMD_SHOW_PERSISTENT_ORB) {
                putExtra("voice", false)
            }
        } else {
            OrbConfig.sendIslandCommand(this, OrbConfig.CMD_SUPPRESS) {
                putExtra("suppressed", true)
            }
        }

        cardContainer.post {
            if (!useSystemUiOrb) {
                orbView.show()
            }
            animateCardIn()
            // 延迟 320ms 等待系统小V彻底释放麦克风后再启动语音识别，避免麦克风抢占导致 ERROR_RECOGNIZER_BUSY
            cardContainer.postDelayed({
                if (!isClosing && !isFinishing) {
                    speechRetryCount = 0
                    startVoiceListeningIfPermitted()
                }
            }, 320L)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleGeminiBridgeIfRequested(intent)) {
            return
        }
        isClosing = false
        if (useSystemUiOrb) {
            OrbConfig.sendIslandCommand(this, OrbConfig.CMD_SHOW_PERSISTENT_ORB) {
                putExtra("voice", false)
            }
        } else {
            orbView.show()
        }
        startVoiceListeningIfPermitted()
    }

    /**
     * Gemini 唤醒过桥模式：在模块进程已被后台清理时，由长按电源键无感唤醒并在顶部展开 4.2 秒灵动岛光球，同时直达 Google Gemini
     */
    private fun handleGeminiBridgeIfRequested(intent: Intent?): Boolean {
        if (intent?.getBooleanExtra(EXTRA_GEMINI_BRIDGE, false) != true) return false
        val showOrb = OrbConfig.isGeminiShowOrbEnabled(this)
        if (showOrb) {
            com.shibo.aiorb.config.OrbConfigProvider.triggerTopOrbPulse(this, 4300L)
        }
        GeminiLauncher.launchGemini(
            this,
            preferVoiceOverlay = OrbConfig.isGeminiVoiceOverlayPreferred(this),
            showTopOrbPulse = false
        )
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        return true
    }

    private fun initTts() {
        tts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale.SIMPLIFIED_CHINESE)
                ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        runOnUiThread { setOrbGenerating(true) }
                    }

                    override fun onDone(utteranceId: String?) {
                        runOnUiThread { setOrbGenerating(false) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        runOnUiThread { setOrbGenerating(false) }
                    }
                })
            }
        }
    }

    private fun buildUi() {
        val dark = isDarkTheme()
        val cardTopBg = if (dark) "#D6161923" else "#E6FFFFFF"
        val cardBotBg = if (dark) "#C010131C" else "#D4F4F7FC"
        val cardStroke = if (dark) "#52FFFFFF" else "#B8FFFFFF"
        val primaryText = if (dark) "#F5F7FA" else "#121316"
        val secondaryText = if (dark) "#9DA3AE" else "#666B75"
        val chipBg = if (dark) "#28FFFFFF" else "#F0F2F6"
        val inputBg = if (dark) "#22FFFFFF" else "#F2F4F8"

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(if (dark) "#2E000000" else "#16000000"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { dismissSmoothly() }
        }

        // 1. 顶部灵动岛融合 Siri AI 光球层（SystemUI 接管时自动隐藏防重绘）
        val ic = OrbConfig.getIslandConfig(this)
        orbView = OrbView(this).apply {
            anchorToPhysicalScreenTop = true
            applyIslandGeometry(ic.widthDp, ic.heightDp, ic.topDp, ic.offsetXDp)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(orbView)

        val dm = resources.displayMetrics
        val screenW = minOf(dm.widthPixels, dm.heightPixels)
        val cardTopPx = orbView.expandedOrbBottomPx(screenW) + dp(14f)

        // 2. 光球正下方：真·液态毛玻璃对话卡片（硬件实时背景模糊 + 镜面高光渐变描边）
        cardContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            elevation = dp(20f).toFloat()
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor(cardTopBg), Color.parseColor(cardBotBg))
            ).apply {
                cornerRadius = dp(28f).toFloat()
                setStroke(dp(1.25f), Color.parseColor(cardStroke))
            }
            alpha = 0f
            translationY = -dp(18f).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = cardTopPx
                leftMargin = dp(16f)
                rightMargin = dp(16f)
            }
        }

        // 顶部状态与快捷切换栏
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        statusText = TextView(this).apply {
            text = "● 正在聆听…"
            setTextColor(Color.parseColor("#0A84FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerRow.addView(statusText)

        modelChip = makeChip(
            text = currentModelShortLabel(),
            bg = chipBg,
            fg = primaryText
        ).apply {
            setOnClickListener {
                val next = if (OrbConfig.getDeepSeekModel(this@DeepSeekAssistantActivity) == OrbConfig.MODEL_PRO) {
                    OrbConfig.MODEL_FLASH
                } else {
                    OrbConfig.MODEL_PRO
                }
                OrbConfig.setDeepSeekModel(this@DeepSeekAssistantActivity, next)
                text = currentModelShortLabel()
                Toast.makeText(
                    this@DeepSeekAssistantActivity,
                    if (next == OrbConfig.MODEL_PRO) "已切换为 DeepSeek-V4-Pro" else "已切换为 DeepSeek-V4.1-Flash",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        headerRow.addView(modelChip, chipLp())

        ttsChip = makeChip(
            text = if (OrbConfig.isTtsEnabled(this)) "🔊 朗读" else "🔇 静音",
            bg = chipBg,
            fg = primaryText
        ).apply {
            setOnClickListener {
                val next = !OrbConfig.isTtsEnabled(this@DeepSeekAssistantActivity)
                OrbConfig.setTtsEnabled(this@DeepSeekAssistantActivity, next)
                text = if (next) "🔊 朗读" else "🔇 静音"
                if (!next) {
                    tts?.stop()
                    setOrbGenerating(false)
                }
            }
        }
        headerRow.addView(ttsChip, chipLp())

        val geminiChip = makeChip(
            text = "Gemini ↗",
            bg = "#1A0A84FF",
            fg = "#0A84FF"
        ).apply {
            setOnClickListener {
                stopVoiceListening()
                deepSeekClient.cancel()
                tts?.stop()
                val ok = GeminiLauncher.launchGemini(
                    this@DeepSeekAssistantActivity,
                    preferVoiceOverlay = OrbConfig.isGeminiVoiceOverlayPreferred(this@DeepSeekAssistantActivity),
                    showTopOrbPulse = true
                )
                if (!ok) {
                    Toast.makeText(this@DeepSeekAssistantActivity, "未检测到可用的 Google Gemini", Toast.LENGTH_SHORT).show()
                } else {
                    finish()
                    overridePendingTransition(0, 0)
                }
            }
        }
        headerRow.addView(geminiChip, chipLp())

        val closeChip = makeChip(
            text = "✕",
            bg = chipBg,
            fg = secondaryText
        ).apply {
            setOnClickListener { dismissSmoothly() }
        }
        headerRow.addView(closeChip, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        cardContainer.addView(headerRow)

        // 中部流式回答滚动区
        scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10f)
                bottomMargin = dp(10f)
            }
        }

        val contentCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        userQueryText = TextView(this).apply {
            visibility = View.GONE
            setTextColor(Color.parseColor(secondaryText))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, 0, 0, dp(6f))
        }
        contentCol.addView(userQueryText)

        var reasoningExpanded = false
        reasoningText = TextView(this).apply {
            visibility = View.GONE
            setTextColor(Color.parseColor(secondaryText))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 4
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(dp(2.5f).toFloat(), 1f)
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(inputBg))
                cornerRadius = dp(12f).toFloat()
            }
            setOnClickListener {
                reasoningExpanded = !reasoningExpanded
                maxLines = if (reasoningExpanded) Integer.MAX_VALUE else 4
            }
        }
        contentCol.addView(
            reasoningText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        )

        answerText = TextView(this).apply {
            text = "可以直接开口说话，或在下方输入问题交由 DeepSeek 智能体解答。"
            setTextColor(Color.parseColor(primaryText))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setLineSpacing(dp(3.5f).toFloat(), 1f)
            maxLines = 14
        }
        contentCol.addView(answerText)

        copyBtn = makeChip("复制回答", chipBg, secondaryText).apply {
            visibility = View.GONE
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("DeepSeek", answerBuffer.toString()))
                Toast.makeText(this@DeepSeekAssistantActivity, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }
        }
        contentCol.addView(
            copyBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
        )

        scrollView.addView(contentCol)
        cardContainer.addView(scrollView)

        // 底部语音 + 文本输入胶囊栏
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(4f), dp(6f), dp(4f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(inputBg))
                cornerRadius = dp(99f).toFloat()
            }
        }

        inputEdit = EditText(this).apply {
            hint = "向 DeepSeek 提问…"
            setHintTextColor(Color.parseColor(secondaryText))
            setTextColor(Color.parseColor(primaryText))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            background = null
            maxLines = 3
            imeOptions = EditorInfo.IME_ACTION_SEND
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND ||
                    (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    submitCurrentInput()
                    true
                } else {
                    false
                }
            }
        }
        inputRow.addView(inputEdit)

        micBtn = TextView(this).apply {
            text = "🎙️"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(chipBg))
                cornerRadius = dp(99f).toFloat()
            }
            setOnClickListener {
                if (isListening) {
                    stopVoiceListening()
                    if (inputEdit.text.isNotBlank()) {
                        submitCurrentInput()
                    }
                } else {
                    startVoiceListeningIfPermitted()
                }
            }
        }
        inputRow.addView(
            micBtn,
            LinearLayout.LayoutParams(dp(36f), dp(36f)).apply { rightMargin = dp(6f) }
        )

        val sendBtn = TextView(this).apply {
            text = "↑"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0A84FF"))
                cornerRadius = dp(99f).toFloat()
            }
            setOnClickListener { submitCurrentInput() }
        }
        inputRow.addView(sendBtn, LinearLayout.LayoutParams(dp(36f), dp(36f)))

        cardContainer.addView(inputRow)
        root.addView(cardContainer)
        setContentView(root)
    }

    private fun currentModelShortLabel(): String =
        if (OrbConfig.getDeepSeekModel(this) == OrbConfig.MODEL_PRO) "V4 Pro" else "V4.1 Flash"

    private fun chipLp(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(6f) }

    private fun makeChip(text: String, bg: String, fg: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor(fg))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bg))
                cornerRadius = dp(99f).toFloat()
            }
        }
    }

    private fun setOrbVoiceAmplitude(amp: Float) {
        if (useSystemUiOrb) {
            val now = SystemClock.uptimeMillis()
            if (amp == 0f || now - lastAmpBroadcastMs >= 28L) {
                lastAmpBroadcastMs = now
                OrbConfig.sendIslandCommand(this, OrbConfig.CMD_VOICE_AMP) {
                    putExtra("amp", amp)
                }
            }
        } else {
            orbView.setVoiceAmplitude(amp)
        }
    }

    private fun setOrbGenerating(generating: Boolean) {
        if (useSystemUiOrb) {
            OrbConfig.sendIslandCommand(this, OrbConfig.CMD_GENERATING) {
                putExtra("generating", generating)
            }
        } else {
            orbView.setGenerating(generating)
        }
    }

    private fun animateCardIn() {
        cardContainer.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(260L)
            .start()
    }

    private fun startVoiceListeningIfPermitted() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                REQ_RECORD_AUDIO
            )
            statusText.text = "● 请授权麦克风或直接打字提问"
            return
        }
        startVoiceListening()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startVoiceListening()
        }
    }

    private fun startVoiceListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            statusText.text = "● 请在下方输入问题提问 DeepSeek"
            return
        }

        tts?.stop()
        stopVoiceListening()

        runCatching {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    statusText.text = "● 正在聆听，请说话…"
                    statusText.setTextColor(Color.parseColor("#0A84FF"))
                    micBtn.text = "⏹"
                    setOrbVoiceAmplitude(0.22f)
                }

                override fun onBeginningOfSpeech() {
                    setOrbVoiceAmplitude(0.45f)
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // 将麦克风分贝实时映射为灵动岛光球全彩丝绸声波律动
                    val norm = ((rmsdB + 2f) / 10f).coerceIn(0.08f, 1.0f)
                    setOrbVoiceAmplitude(norm)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    isListening = false
                    micBtn.text = "🎙️"
                    setOrbVoiceAmplitude(0f)
                }

                override fun onError(error: Int) {
                    isListening = false
                    micBtn.text = "🎙️"
                    setOrbVoiceAmplitude(0f)
                    if (inputEdit.text.isNotBlank()) {
                        submitCurrentInput()
                        return
                    }
                    // 若刚从电源键交接过来麦克风尚未释放，自动重试一次
                    if ((error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                            error == SpeechRecognizer.ERROR_AUDIO) &&
                        speechRetryCount < 1 && !isClosing
                    ) {
                        speechRetryCount++
                        statusText.text = "● 正在重新接管麦克风…"
                        orbView.postDelayed({
                            if (!isClosing && !isFinishing) startVoiceListening()
                        }, 450L)
                        return
                    }
                    val reason = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "未听清语音，点 🎙️ 重试或直接打字提问"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "未检测到说话，点 🎙️ 重试或直接输入"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "系统语音服务权限受限，请直接打字或用输入法语音提问"
                        else -> "语音待命（可点 🎙️ 说话，或直接打字向 DeepSeek 提问）"
                    }
                    statusText.text = "● $reason"
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    micBtn.text = "🎙️"
                    setOrbVoiceAmplitude(0f)
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val recognized = list?.firstOrNull()?.trim().orEmpty()
                    if (recognized.isNotEmpty()) {
                        inputEdit.setText(recognized)
                        inputEdit.setSelection(recognized.length)
                        submitQuery(recognized)
                    } else if (inputEdit.text.isNotBlank()) {
                        submitCurrentInput()
                    } else {
                        statusText.text = "● 未听清，点 🎙️ 重试或直接输入"
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val part = list?.firstOrNull()?.trim().orEmpty()
                    if (part.isNotEmpty()) {
                        inputEdit.setText(part)
                        inputEdit.setSelection(part.length)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val recIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(recIntent)
            isListening = true
            statusText.text = "● 正在启动语音识别…"
        }.onFailure {
            isListening = false
            statusText.text = "● 请在下方输入问题提问 DeepSeek"
        }
    }

    private fun stopVoiceListening() {
        isListening = false
        if (::micBtn.isInitialized) micBtn.text = "🎙️"
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun submitCurrentInput() {
        val text = inputEdit.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        inputEdit.setText("")
        hideKeyboard()
        submitQuery(text)
    }

    private fun submitQuery(query: String) {
        stopVoiceListening()
        tts?.stop()

        userQueryText.visibility = View.VISIBLE
        userQueryText.text = "“$query”"

        reasoningBuffer.setLength(0)
        answerBuffer.setLength(0)
        reasoningText.visibility = View.GONE
        reasoningText.text = ""
        answerText.maxLines = Integer.MAX_VALUE
        answerText.text = "正在连接 DeepSeek…"
        copyBtn.visibility = View.GONE

        statusText.text = "● DeepSeek 思考生成中…"
        statusText.setTextColor(Color.parseColor("#FF6B2C"))
        setOrbGenerating(true)

        history += DeepSeekClient.Message("user", query)
        // 保持上下文精简流畅（最近 8 条）
        while (history.size > 8) {
            history.removeAt(0)
        }

        deepSeekClient.streamChat(
            baseUrl = OrbConfig.getDeepSeekBaseUrl(this),
            apiKey = OrbConfig.getDeepSeekApiKey(this),
            model = OrbConfig.getDeepSeekModel(this),
            history = history.toList(),
            listener = object : DeepSeekClient.StreamListener {
                override fun onReasoningDelta(delta: String) {
                    reasoningBuffer.append(delta)
                    reasoningText.visibility = View.VISIBLE
                    reasoningText.text = "💭 深度思考：\n$reasoningBuffer"
                    scrollToBottom()
                }

                override fun onContentDelta(delta: String) {
                    if (answerBuffer.isEmpty()) {
                        statusText.text = "● DeepSeek 正在回答…"
                        statusText.setTextColor(Color.parseColor("#12B76A"))
                    }
                    answerBuffer.append(delta)
                    answerText.text = answerBuffer.toString()
                    scrollToBottom()
                }

                override fun onComplete(fullContent: String) {
                    val finalAns = fullContent.ifBlank { answerBuffer.toString() }
                    if (finalAns.isNotBlank()) {
                        history += DeepSeekClient.Message("assistant", finalAns)
                        answerText.text = finalAns
                        copyBtn.visibility = View.VISIBLE
                    }
                    statusText.text = "● DeepSeek 已完成（可继续追问）"
                    statusText.setTextColor(Color.parseColor("#0D7A3E"))

                    if (OrbConfig.isTtsEnabled(this@DeepSeekAssistantActivity) &&
                        ttsReady && finalAns.isNotBlank()
                    ) {
                        val cleanSpeech = finalAns
                            .replace(Regex("[#*`>~\\-]"), " ")
                            .take(360)
                        tts?.speak(cleanSpeech, TextToSpeech.QUEUE_FLUSH, null, "ds_reply")
                    } else {
                        setOrbGenerating(false)
                    }
                }

                override fun onError(errorMsg: String) {
                    setOrbGenerating(false)
                    statusText.text = "● 请求异常"
                    statusText.setTextColor(Color.parseColor("#D92D20"))
                    answerText.text = errorMsg

                    // 若开启了智能自动切换兜底且安装了 Gemini，提示可一键跳转
                    if (OrbConfig.isAutoFallbackEnabled(this@DeepSeekAssistantActivity) &&
                        GeminiLauncher.isGeminiAvailable(this@DeepSeekAssistantActivity)
                    ) {
                        answerText.append("\n\n（可点击右上角「Gemini ↗」一键切换至 Google Gemini 回答）")
                    }
                }
            }
        )
    }

    private fun scrollToBottom() {
        scrollView.post {
            scrollView.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(inputEdit.windowToken, 0)
    }

    private fun dismissSmoothly() {
        if (isClosing) return
        isClosing = true
        stopVoiceListening()
        deepSeekClient.cancel()
        tts?.stop()
        hideKeyboard()

        cardContainer.animate()
            .alpha(0f)
            .translationY(-dp(20f).toFloat())
            .setDuration(190L)
            .start()

        if (useSystemUiOrb) {
            OrbConfig.sendIslandCommand(this, OrbConfig.CMD_HIDE_ORB)
            cardContainer.postDelayed({
                finish()
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }, 190L)
        } else {
            orbView.hide {
                OrbConfig.sendIslandCommand(this, OrbConfig.CMD_SUPPRESS) {
                    putExtra("suppressed", false)
                }
                finish()
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }

    override fun onDestroy() {
        if (useSystemUiOrb) {
            OrbConfig.sendIslandCommand(this, OrbConfig.CMD_HIDE_ORB)
        } else {
            OrbConfig.sendIslandCommand(this, OrbConfig.CMD_SUPPRESS) {
                putExtra("suppressed", false)
            }
        }
        stopVoiceListening()
        deepSeekClient.cancel()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        super.onDestroy()
    }
}
