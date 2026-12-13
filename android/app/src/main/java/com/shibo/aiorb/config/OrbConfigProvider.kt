package com.shibo.aiorb.config

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.shibo.aiorb.OverlayController

/**
 * 跨进程实时路由与 SystemUI 原生灵动岛桥接器：
 * 1. 供 com.vivo.ai.copilot / com.android.systemui 内的 LSPosed Hook 实时读取路由与灵动岛外观配置（绝不暴露 API Key）；
 * 2. 供 SystemUI 灵动岛长按快切胶囊直接回写 AI 唤醒模式；
 * 3. 在跳转 Google Gemini 时直接驱动 SystemUI 原生灵动岛原位变身全彩光球（未勾选 SystemUI 时自动回退悬浮窗）。
 */
class OrbConfigProvider : ContentProvider() {

    companion object {
        private val mainHandler = Handler(Looper.getMainLooper())
        private var pulseOverlay: OverlayController? = null

        fun triggerTopOrbPulse(context: Context, durationMs: Long = 4200L) {
            val appCtx = context.applicationContext
            if (OrbConfig.isSystemUiHookActive(appCtx)) {
                OrbConfig.sendIslandCommand(appCtx, OrbConfig.CMD_PULSE_ORB) {
                    putExtra("duration_ms", durationMs)
                }
                return
            }
            if (!Settings.canDrawOverlays(appCtx)) return
            mainHandler.post {
                val controller = pulseOverlay ?: OverlayController(appCtx).also { pulseOverlay = it }
                controller.show(voicePulse = true, autoHideAfterMs = durationMs)
            }
        }
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        return when (method) {
            OrbConfig.METHOD_GET_ROUTE -> Bundle().apply {
                putString("ai_mode", OrbConfig.getAiMode(ctx))
                putBoolean("auto_fallback", OrbConfig.isAutoFallbackEnabled(ctx))
                putBoolean("has_deepseek_key", OrbConfig.hasDeepSeekApiKey(ctx))
                putBoolean("gemini_voice_overlay", OrbConfig.isGeminiVoiceOverlayPreferred(ctx))
                putBoolean("gemini_show_orb", OrbConfig.isGeminiShowOrbEnabled(ctx))
                putBoolean("gemini_auto_live", OrbConfig.isGeminiAutoLiveEnabled(ctx))
            }
            OrbConfig.METHOD_GET_ISLAND_CONFIG -> Bundle().apply {
                putString(OrbConfig.EXTRA_CONFIG_JSON, OrbConfig.getIslandConfig(ctx).toJson().toString())
            }
            OrbConfig.METHOD_SET_AI_MODE -> {
                val mode = extras?.getString("ai_mode") ?: arg
                if (!mode.isNullOrBlank()) {
                    OrbConfig.setAiMode(ctx, mode)
                }
                Bundle().apply { putBoolean("ok", true) }
            }
            OrbConfig.METHOD_PULSE_ORB -> {
                val dur = extras?.getLong("duration_ms", 4200L) ?: 4200L
                triggerTopOrbPulse(ctx, dur)
                Bundle().apply { putBoolean("ok", true) }
            }
            OrbConfig.METHOD_SET_ISLAND_SUPPRESSED -> {
                val sup = extras?.getBoolean("suppressed", false) ?: false
                OrbConfig.sendIslandCommand(ctx, OrbConfig.CMD_SUPPRESS) {
                    putExtra("suppressed", sup)
                }
                Bundle().apply { putBoolean("ok", true) }
            }
            OrbConfig.METHOD_REPORT_HOOK_ACTIVE -> {
                val source = extras?.getString("source") ?: arg ?: "copilot"
                OrbConfig.markHookActiveNow(ctx, source)
                Bundle().apply { putBoolean("ok", true) }
            }
            else -> null
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
