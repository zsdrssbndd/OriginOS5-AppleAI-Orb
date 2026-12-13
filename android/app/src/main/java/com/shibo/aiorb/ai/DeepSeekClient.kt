package com.shibo.aiorb.ai

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 轻量零依赖 DeepSeek / OpenAI 兼容 SSE 流式对话客户端
 * 支持 deepseek-chat (V3 极速) 与 deepseek-reasoner (R1 深度思考 reasoning_content)
 */
class DeepSeekClient {

    data class Message(val role: String, val content: String)

    interface StreamListener {
        fun onReasoningDelta(delta: String) {}
        fun onContentDelta(delta: String)
        fun onComplete(fullContent: String)
        fun onError(errorMsg: String)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeCancelFlag: AtomicBoolean? = null
    @Volatile
    private var activeConnection: HttpURLConnection? = null

    fun cancel() {
        activeCancelFlag?.set(true)
        Thread {
            runCatching { activeConnection?.disconnect() }
        }.start()
    }

    fun streamChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        history: List<Message>,
        listener: StreamListener
    ) {
        cancel()
        val cancelled = AtomicBoolean(false)
        activeCancelFlag = cancelled

        if (apiKey.isBlank()) {
            mainHandler.post {
                listener.onError("未配置 DeepSeek API Key，请先在 Apple AI 光球模块设置页填入。")
            }
            return
        }

        Thread {
            var conn: HttpURLConnection? = null
            try {
                val endpoint = when {
                    baseUrl.endsWith("/chat/completions") -> baseUrl
                    baseUrl.endsWith("/v1") -> "$baseUrl/chat/completions"
                    else -> "${baseUrl.trimEnd('/')}/chat/completions"
                }

                val payload = JSONObject().apply {
                    put("model", model)
                    put("stream", true)
                    val msgs = JSONArray()
                    msgs.put(
                        JSONObject().apply {
                            put("role", "system")
                            put(
                                "content",
                                "你是集成在手机灵动岛中的 Apple Intelligence 智能语音助手（由 DeepSeek 驱动）。" +
                                    "请用自然、精炼、口语化且条理清晰的中文直接回答用户问题，避免冗长客套。"
                            )
                        }
                    )
                    for (m in history) {
                        msgs.put(
                            JSONObject().apply {
                                put("role", m.role)
                                put("content", m.content)
                            }
                        )
                    }
                    put("messages", msgs)
                }

                val url = URL(endpoint)
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 60000
                    doOutput = true
                    doInput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "text/event-stream")
                    setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                }
                activeConnection = conn

                conn.outputStream.use { os ->
                    os.write(payload.toString().toByteArray(StandardCharsets.UTF_8))
                    os.flush()
                }

                val code = conn.responseCode
                if (code !in 200..299) {
                    val errBody = runCatching {
                        conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                    }.getOrNull().orEmpty()
                    val detail = runCatching {
                        JSONObject(errBody).optJSONObject("error")?.optString("message")
                    }.getOrNull()
                    val msg = "DeepSeek 接口返回 HTTP $code" +
                        if (!detail.isNullOrBlank()) "：$detail" else ""
                    if (!cancelled.get()) {
                        mainHandler.post { listener.onError(msg) }
                    }
                    return@Thread
                }

                val fullText = StringBuilder()
                BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                    var line: String?
                    while (!cancelled.get()) {
                        line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        if (!trimmed.startsWith("data:")) continue
                        val data = trimmed.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        if (data.isEmpty()) continue

                        runCatching {
                            val obj = JSONObject(data)
                            val choices = obj.optJSONArray("choices")
                            if (choices != null && choices.length() > 0) {
                                val delta = choices.getJSONObject(0).optJSONObject("delta")
                                if (delta != null) {
                                    val reasoning = if (delta.isNull("reasoning_content")) "" else delta.optString("reasoning_content", "")
                                    if (reasoning.isNotEmpty() && !cancelled.get()) {
                                        mainHandler.post {
                                            if (!cancelled.get()) listener.onReasoningDelta(reasoning)
                                        }
                                    }
                                    val content = if (delta.isNull("content")) "" else delta.optString("content", "")
                                    if (content.isNotEmpty() && !cancelled.get()) {
                                        fullText.append(content)
                                        mainHandler.post {
                                            if (!cancelled.get()) listener.onContentDelta(content)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!cancelled.get()) {
                    val result = fullText.toString()
                    mainHandler.post {
                        if (!cancelled.get()) listener.onComplete(result)
                    }
                }
            } catch (e: Throwable) {
                if (!cancelled.get()) {
                    val msg = e.localizedMessage ?: e.javaClass.simpleName
                    mainHandler.post {
                        if (!cancelled.get()) listener.onError("连接失败：$msg")
                    }
                }
            } finally {
                if (activeConnection === conn) {
                    activeConnection = null
                }
                runCatching { conn?.disconnect() }
            }
        }.start()
    }
}
