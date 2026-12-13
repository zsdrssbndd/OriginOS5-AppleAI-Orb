package com.shibo.aiorb.ai

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.shibo.aiorb.config.OrbConfig

/**
 * Google Gemini 智能唤醒器：
 * 默认直接拉起 Google Gemini 官方主程序 (com.google.android.apps.bard/.shellapp.BardEntryPointActivity)，
 * 避免国行系统默认语音服务不是 Google 时拉起 HandsFreeActivity 0.1 秒即闪退回桌面的问题。
 */
object GeminiLauncher {

    private const val PKG_GEMINI = "com.google.android.apps.bard"
    private const val CLS_GEMINI_ENTRY = "com.google.android.apps.bard.shellapp.BardEntryPointActivity"

    private const val PKG_GOOGLE_APP = "com.google.android.googlequicksearchbox"
    private const val CLS_GOOGLE_VOICE = "com.google.android.voicesearch.handsfree.HandsFreeActivity"
    private const val CLS_GOOGLE_ASSIST =
        "com.google.android.googlequicksearchbox.GoogleAppImplicitActionAssistGatewayInternal"

    fun isGeminiAvailable(context: Context): Boolean {
        val pm = context.packageManager
        val hasBard = runCatching { pm.getPackageInfo(PKG_GEMINI, 0) }.isSuccess
        if (hasBard) return true
        return runCatching { pm.getPackageInfo(PKG_GOOGLE_APP, 0) }.isSuccess
    }

    fun launchGemini(
        context: Context,
        preferVoiceOverlay: Boolean = false,
        showTopOrbPulse: Boolean = true,
        autoEnterLive: Boolean = true
    ): Boolean {
        if (autoEnterLive) {
            OrbConfig.markAutoGeminiLiveNow(context)
        }
        if (showTopOrbPulse) {
            runCatching {
                context.contentResolver.call(
                    Uri.parse("content://${OrbConfig.AUTHORITY}"),
                    OrbConfig.METHOD_PULSE_ORB,
                    null,
                    Bundle().apply { putLong("duration_ms", 4300L) }
                )
            }
        }

        val candidates = mutableListOf<Intent>()

        if (preferVoiceOverlay) {
            candidates += Intent(Intent.ACTION_VOICE_COMMAND).apply {
                component = ComponentName(PKG_GOOGLE_APP, CLS_GOOGLE_VOICE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            candidates += Intent(Intent.ACTION_ASSIST).apply {
                component = ComponentName(PKG_GOOGLE_APP, CLS_GOOGLE_ASSIST)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }

        // 默认优先：直接拉起 Google Gemini 官方客户端入口，稳定驻留不闪退
        candidates += Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName(PKG_GEMINI, CLS_GEMINI_ENTRY)
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

        context.packageManager.getLaunchIntentForPackage(PKG_GEMINI)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            candidates += launch
        }

        for (intent in candidates) {
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }
}
