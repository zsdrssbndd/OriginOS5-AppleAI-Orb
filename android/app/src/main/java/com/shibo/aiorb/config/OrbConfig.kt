package com.shibo.aiorb.config

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.provider.Settings
import org.json.JSONObject

/**
 * 模块全局配置管理（v1.4.0）：
 * - 路由与灵动岛外观配置（不含任何密钥）写入 LSPosed 跨进程可读 PREF_ROUTE_NAME (MODE_WORLD_READABLE)，
 *   同时镜像至 Settings.System 并发送定向广播给 com.android.systemui，实现拖动滑块 0ms 实时生效；
 * - DeepSeek API Key 严格存放在本应用私有 PREF_SECRET_NAME (MODE_PRIVATE)，绝不跨进程暴露。
 */
object OrbConfig {

    const val PREF_ROUTE_NAME = "apple_ai_orb_route"
    const val SYSTEM_SETTING_ROUTE_KEY = "aiorb_route_v12"
    const val SYSTEM_SETTING_AUTO_LIVE_TS = "aiorb_auto_live_ts"
    const val SYSTEM_SETTING_SMART_ISLAND_RECT = "aiorb_smart_island_rect"
    const val SYSTEM_SETTING_ORB_ACTIVE = "aiorb_orb_active_state"
    private const val PREF_SECRET_NAME = "apple_ai_orb_prefs"

    const val AUTHORITY = "com.shibo.aiorb.config"
    const val METHOD_GET_ROUTE = "get_wakeup_route"
    const val METHOD_GET_ISLAND_CONFIG = "get_island_config"
    const val METHOD_SET_AI_MODE = "set_ai_mode"
    const val METHOD_PULSE_ORB = "pulse_orb"
    const val METHOD_SET_ISLAND_SUPPRESSED = "set_island_suppressed"
    const val METHOD_REPORT_HOOK_ACTIVE = "report_hook_active"

    // 实时同步至 com.android.systemui 注入灵动岛的广播动作
    const val ACTION_ISLAND_CONFIG_CHANGED = "com.shibo.aiorb.ACTION_ISLAND_CONFIG_CHANGED"
    const val ACTION_ISLAND_COMMAND = "com.shibo.aiorb.ACTION_ISLAND_COMMAND"
    const val EXTRA_CONFIG_JSON = "config_json"
    const val EXTRA_CMD = "cmd"
    const val CMD_PULSE_ORB = "pulse_orb"
    const val CMD_SHOW_PERSISTENT_ORB = "show_persistent_orb"
    const val CMD_HIDE_ORB = "hide_orb"
    const val CMD_VOICE_AMP = "voice_amp"
    const val CMD_GENERATING = "generating"
    const val CMD_SUPPRESS = "suppress"
    const val CMD_PING = "ping"

    // 三大长按电源键唤醒模式
    const val MODE_DEEPSEEK = "deepseek"
    const val MODE_GEMINI = "gemini"
    const val MODE_XIAOV = "xiaov"

    // 灵动岛外围光晕模式
    const val GLOW_MODE_RAINBOW = "rainbow"
    const val GLOW_MODE_CUSTOM = "custom"

    const val KEY_AI_MODE = "ai_mode"
    const val KEY_AUTO_FALLBACK = "auto_fallback"
    const val KEY_HAS_DEEPSEEK_KEY = "has_deepseek_key"
    const val KEY_DEEPSEEK_API_KEY = "deepseek_api_key"
    const val KEY_DEEPSEEK_BASE_URL = "deepseek_base_url"
    const val KEY_DEEPSEEK_MODEL = "deepseek_model"
    const val KEY_DEEPSEEK_TTS = "deepseek_tts"
    const val KEY_GEMINI_VOICE_OVERLAY = "gemini_voice_overlay"
    const val KEY_GEMINI_SHOW_ORB = "gemini_show_orb"
    const val KEY_GEMINI_AUTO_LIVE = "gemini_auto_live"

    const val KEY_RESIDENT_ISLAND_ENABLED = "resident_island_enabled"
    const val KEY_RESIDENT_ISLAND_TAP_WAKE = "resident_island_tap_wake"
    const val KEY_RESIDENT_ISLAND_LANDSCAPE_HIDE = "resident_island_landscape_hide"
    const val KEY_LINK_LIQUID_ISLAND = "island_link_liquid"

    // 灵动岛自由调节参数
    const val KEY_ISLAND_WIDTH_DP = "island_width_dp"
    const val KEY_ISLAND_HEIGHT_DP = "island_height_dp"
    const val KEY_ISLAND_TOP_DP = "island_top_dp"
    const val KEY_ISLAND_OFFSET_X_DP = "island_offset_x_dp"

    // 灵动岛环绕光线与外围光晕自定义参数
    const val KEY_ISLAND_GLOW_ENABLED = "island_glow_enabled"
    const val KEY_ISLAND_GLOW_MODE = "island_glow_mode"
    const val KEY_ISLAND_GLOW_COLOR = "island_glow_color"
    const val KEY_ISLAND_GLOW_INTENSITY = "island_glow_intensity"
    const val KEY_ISLAND_GLOW_BREATHE = "island_glow_breathe"
    const val KEY_ISLAND_BORDER_WIDTH_DP = "island_border_width_dp"
    const val KEY_ISLAND_AOD_ENABLED = "island_aod_enabled"
    const val KEY_ISLAND_AOD_BRIGHTNESS = "island_aod_brightness"

    const val KEY_HOOK_LAST_ACTIVE_MS = "hook_last_active_ms"
    const val KEY_SYSTEMUI_HOOK_ACTIVE_MS = "systemui_hook_active_ms"

    const val DEFAULT_BASE_URL = "https://api.deepseek.com"
    const val MODEL_FLASH = "deepseek-flash"      // DeepSeek-V4.1-Flash
    const val MODEL_PRO = "deepseek-v4-pro"       // DeepSeek-V4-Pro

    const val DEFAULT_ISLAND_WIDTH_DP = 96f
    const val DEFAULT_ISLAND_HEIGHT_DP = 29f
    const val DEFAULT_ISLAND_TOP_DP = 4f
    const val DEFAULT_ISLAND_OFFSET_X_DP = 0f
    const val DEFAULT_GLOW_COLOR = 0xFF0A84FF.toInt()
    const val DEFAULT_GLOW_INTENSITY = 0.85f
    const val DEFAULT_BORDER_WIDTH_DP = 2.0f
    const val DEFAULT_AOD_BRIGHTNESS = 0.45f

    data class IslandConfig(
        val enabled: Boolean = true,
        val tapWake: Boolean = true,
        val landscapeHide: Boolean = true,
        val linkLiquidIsland: Boolean = true,
        val widthDp: Float = DEFAULT_ISLAND_WIDTH_DP,
        val heightDp: Float = DEFAULT_ISLAND_HEIGHT_DP,
        val topDp: Float = DEFAULT_ISLAND_TOP_DP,
        val offsetXDp: Float = DEFAULT_ISLAND_OFFSET_X_DP,
        val glowEnabled: Boolean = true,
        val glowMode: String = GLOW_MODE_RAINBOW,
        val glowColor: Int = DEFAULT_GLOW_COLOR,
        val glowIntensity: Float = DEFAULT_GLOW_INTENSITY,
        val glowBreathe: Boolean = true,
        val borderWidthDp: Float = DEFAULT_BORDER_WIDTH_DP,
        val aodEnabled: Boolean = true,
        val aodBrightness: Float = DEFAULT_AOD_BRIGHTNESS,
        val aiMode: String = MODE_XIAOV,
        val autoFallback: Boolean = true,
        val hasDeepSeekKey: Boolean = false,
        val geminiVoiceOverlay: Boolean = false,
        val geminiShowOrb: Boolean = true,
        val geminiAutoLive: Boolean = true
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put(KEY_RESIDENT_ISLAND_ENABLED, enabled)
            put(KEY_RESIDENT_ISLAND_TAP_WAKE, tapWake)
            put(KEY_RESIDENT_ISLAND_LANDSCAPE_HIDE, landscapeHide)
            put(KEY_LINK_LIQUID_ISLAND, linkLiquidIsland)
            put(KEY_ISLAND_WIDTH_DP, widthDp.toDouble())
            put(KEY_ISLAND_HEIGHT_DP, heightDp.toDouble())
            put(KEY_ISLAND_TOP_DP, topDp.toDouble())
            put(KEY_ISLAND_OFFSET_X_DP, offsetXDp.toDouble())
            put(KEY_ISLAND_GLOW_ENABLED, glowEnabled)
            put(KEY_ISLAND_GLOW_MODE, glowMode)
            put(KEY_ISLAND_GLOW_COLOR, glowColor)
            put(KEY_ISLAND_GLOW_INTENSITY, glowIntensity.toDouble())
            put(KEY_ISLAND_GLOW_BREATHE, glowBreathe)
            put(KEY_ISLAND_BORDER_WIDTH_DP, borderWidthDp.toDouble())
            put(KEY_ISLAND_AOD_ENABLED, aodEnabled)
            put(KEY_ISLAND_AOD_BRIGHTNESS, aodBrightness.toDouble())
            put(KEY_AI_MODE, aiMode)
            put(KEY_AUTO_FALLBACK, autoFallback)
            put(KEY_HAS_DEEPSEEK_KEY, hasDeepSeekKey)
            put(KEY_GEMINI_VOICE_OVERLAY, geminiVoiceOverlay)
            put(KEY_GEMINI_SHOW_ORB, geminiShowOrb)
            put(KEY_GEMINI_AUTO_LIVE, geminiAutoLive)
        }

        companion object {
            fun fromJson(obj: JSONObject): IslandConfig = IslandConfig(
                enabled = obj.optBoolean(KEY_RESIDENT_ISLAND_ENABLED, true),
                tapWake = obj.optBoolean(KEY_RESIDENT_ISLAND_TAP_WAKE, true),
                landscapeHide = obj.optBoolean(KEY_RESIDENT_ISLAND_LANDSCAPE_HIDE, true),
                linkLiquidIsland = obj.optBoolean(KEY_LINK_LIQUID_ISLAND, true),
                widthDp = obj.optDouble(KEY_ISLAND_WIDTH_DP, DEFAULT_ISLAND_WIDTH_DP.toDouble()).toFloat().coerceIn(68f, 190f),
                heightDp = obj.optDouble(KEY_ISLAND_HEIGHT_DP, DEFAULT_ISLAND_HEIGHT_DP.toDouble()).toFloat().coerceIn(20f, 50f),
                topDp = obj.optDouble(KEY_ISLAND_TOP_DP, DEFAULT_ISLAND_TOP_DP.toDouble()).toFloat().coerceIn(0f, 32f),
                offsetXDp = obj.optDouble(KEY_ISLAND_OFFSET_X_DP, DEFAULT_ISLAND_OFFSET_X_DP.toDouble()).toFloat().coerceIn(-48f, 48f),
                glowEnabled = obj.optBoolean(KEY_ISLAND_GLOW_ENABLED, true),
                glowMode = obj.optString(KEY_ISLAND_GLOW_MODE, GLOW_MODE_RAINBOW),
                glowColor = obj.optInt(KEY_ISLAND_GLOW_COLOR, DEFAULT_GLOW_COLOR),
                glowIntensity = obj.optDouble(KEY_ISLAND_GLOW_INTENSITY, DEFAULT_GLOW_INTENSITY.toDouble()).toFloat().coerceIn(0.15f, 1.6f),
                glowBreathe = obj.optBoolean(KEY_ISLAND_GLOW_BREATHE, true),
                borderWidthDp = obj.optDouble(KEY_ISLAND_BORDER_WIDTH_DP, DEFAULT_BORDER_WIDTH_DP.toDouble()).toFloat().coerceIn(0.5f, 6.0f),
                aodEnabled = obj.optBoolean(KEY_ISLAND_AOD_ENABLED, true),
                aodBrightness = obj.optDouble(KEY_ISLAND_AOD_BRIGHTNESS, DEFAULT_AOD_BRIGHTNESS.toDouble()).toFloat().coerceIn(0.15f, 0.90f),
                aiMode = obj.optString(KEY_AI_MODE, MODE_XIAOV),
                autoFallback = obj.optBoolean(KEY_AUTO_FALLBACK, true),
                hasDeepSeekKey = obj.optBoolean(KEY_HAS_DEEPSEEK_KEY, false),
                geminiVoiceOverlay = obj.optBoolean(KEY_GEMINI_VOICE_OVERLAY, false),
                geminiShowOrb = obj.optBoolean(KEY_GEMINI_SHOW_ORB, true),
                geminiAutoLive = obj.optBoolean(KEY_GEMINI_AUTO_LIVE, true)
            )
        }
    }

    private fun routePrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_ROUTE_NAME, Context.MODE_PRIVATE)

    private fun secretPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_SECRET_NAME, Context.MODE_PRIVATE)

    fun getIslandConfig(context: Context): IslandConfig {
        val rp = routePrefs(context)
        return IslandConfig(
            enabled = rp.getBoolean(KEY_RESIDENT_ISLAND_ENABLED, true),
            tapWake = rp.getBoolean(KEY_RESIDENT_ISLAND_TAP_WAKE, true),
            landscapeHide = rp.getBoolean(KEY_RESIDENT_ISLAND_LANDSCAPE_HIDE, true),
            linkLiquidIsland = rp.getBoolean(KEY_LINK_LIQUID_ISLAND, true),
            widthDp = rp.getFloat(KEY_ISLAND_WIDTH_DP, DEFAULT_ISLAND_WIDTH_DP).coerceIn(68f, 190f),
            heightDp = rp.getFloat(KEY_ISLAND_HEIGHT_DP, DEFAULT_ISLAND_HEIGHT_DP).coerceIn(20f, 50f),
            topDp = rp.getFloat(KEY_ISLAND_TOP_DP, DEFAULT_ISLAND_TOP_DP).coerceIn(0f, 32f),
            offsetXDp = rp.getFloat(KEY_ISLAND_OFFSET_X_DP, DEFAULT_ISLAND_OFFSET_X_DP).coerceIn(-48f, 48f),
            glowEnabled = rp.getBoolean(KEY_ISLAND_GLOW_ENABLED, true),
            glowMode = rp.getString(KEY_ISLAND_GLOW_MODE, GLOW_MODE_RAINBOW) ?: GLOW_MODE_RAINBOW,
            glowColor = rp.getInt(KEY_ISLAND_GLOW_COLOR, DEFAULT_GLOW_COLOR),
            glowIntensity = rp.getFloat(KEY_ISLAND_GLOW_INTENSITY, DEFAULT_GLOW_INTENSITY).coerceIn(0.15f, 1.6f),
            glowBreathe = rp.getBoolean(KEY_ISLAND_GLOW_BREATHE, true),
            borderWidthDp = rp.getFloat(KEY_ISLAND_BORDER_WIDTH_DP, DEFAULT_BORDER_WIDTH_DP).coerceIn(0.5f, 6.0f),
            aodEnabled = rp.getBoolean(KEY_ISLAND_AOD_ENABLED, true),
            aodBrightness = rp.getFloat(KEY_ISLAND_AOD_BRIGHTNESS, DEFAULT_AOD_BRIGHTNESS).coerceIn(0.15f, 0.90f),
            aiMode = getAiMode(context),
            autoFallback = isAutoFallbackEnabled(context),
            hasDeepSeekKey = hasDeepSeekApiKey(context),
            geminiVoiceOverlay = isGeminiVoiceOverlayPreferred(context),
            geminiShowOrb = isGeminiShowOrbEnabled(context),
            geminiAutoLive = isGeminiAutoLiveEnabled(context)
        )
    }

    fun syncRouteSnapshot(context: Context) {
        val hasKey = hasDeepSeekApiKey(context)
        val rp = routePrefs(context)
        val editor = rp.edit().putBoolean(KEY_HAS_DEEPSEEK_KEY, hasKey)
        if (!rp.contains(KEY_AI_MODE)) {
            editor.putString(KEY_AI_MODE, MODE_XIAOV)
        }
        editor.commit()
        publishAndNotifyIsland(context)
    }

    fun publishAndNotifyIsland(context: Context) {
        val jsonStr = getIslandConfig(context).toJson().toString()
        runCatching {
            if (Settings.System.canWrite(context)) {
                Settings.System.putString(context.contentResolver, SYSTEM_SETTING_ROUTE_KEY, jsonStr)
            }
        }
        for (targetPkg in arrayOf("com.android.systemui", "com.vivo.systemuiplugin")) {
            runCatching {
                val intent = Intent(ACTION_ISLAND_CONFIG_CHANGED).apply {
                    setPackage(targetPkg)
                    putExtra(EXTRA_CONFIG_JSON, jsonStr)
                }
                context.sendBroadcast(intent)
            }
        }
    }

    fun sendIslandCommand(
        context: Context,
        cmd: String,
        extraBuilder: (Intent.() -> Unit)? = null
    ) {
        for (targetPkg in arrayOf("com.android.systemui", "com.vivo.systemuiplugin")) {
            runCatching {
                val intent = Intent(ACTION_ISLAND_COMMAND).apply {
                    setPackage(targetPkg)
                    putExtra(EXTRA_CMD, cmd)
                    extraBuilder?.invoke(this)
                }
                context.sendBroadcast(intent)
            }
        }
    }

    fun setOrbActiveSignal(context: Context, active: Boolean) {
        runCatching {
            val value = "${if (active) 1 else 0}:${System.currentTimeMillis()}"
            Settings.System.putString(context.contentResolver, SYSTEM_SETTING_ORB_ACTIVE, value)
        }
    }

    fun getAiMode(context: Context): String {
        val rp = routePrefs(context)
        val saved = rp.getString(KEY_AI_MODE, null)
        if (!saved.isNullOrBlank()) return saved
        return MODE_XIAOV
    }

    fun setAiMode(context: Context, mode: String) {
        routePrefs(context).edit()
            .putString(KEY_AI_MODE, mode)
            .putBoolean(KEY_HAS_DEEPSEEK_KEY, hasDeepSeekApiKey(context))
            .commit()
        publishAndNotifyIsland(context)
    }

    fun isAutoFallbackEnabled(context: Context): Boolean =
        routePrefs(context).getBoolean(KEY_AUTO_FALLBACK, true)

    fun setAutoFallbackEnabled(context: Context, enabled: Boolean) {
        routePrefs(context).edit().putBoolean(KEY_AUTO_FALLBACK, enabled).commit()
        publishAndNotifyIsland(context)
    }

    fun getDeepSeekApiKey(context: Context): String =
        secretPrefs(context).getString(KEY_DEEPSEEK_API_KEY, "")?.trim().orEmpty()

    fun setDeepSeekApiKey(context: Context, apiKey: String) {
        val clean = apiKey.trim()
        secretPrefs(context).edit().putString(KEY_DEEPSEEK_API_KEY, clean).commit()
        routePrefs(context).edit().putBoolean(KEY_HAS_DEEPSEEK_KEY, clean.isNotEmpty()).commit()
        publishAndNotifyIsland(context)
    }

    fun hasDeepSeekApiKey(context: Context): Boolean =
        getDeepSeekApiKey(context).isNotBlank()

    fun getDeepSeekBaseUrl(context: Context): String {
        val url = secretPrefs(context).getString(KEY_DEEPSEEK_BASE_URL, DEFAULT_BASE_URL)?.trim().orEmpty()
        return url.ifEmpty { DEFAULT_BASE_URL }.trimEnd('/')
    }

    fun setDeepSeekBaseUrl(context: Context, baseUrl: String) {
        val clean = baseUrl.trim().ifEmpty { DEFAULT_BASE_URL }.trimEnd('/')
        secretPrefs(context).edit().putString(KEY_DEEPSEEK_BASE_URL, clean).apply()
    }

    fun getDeepSeekModel(context: Context): String {
        val raw = secretPrefs(context).getString(KEY_DEEPSEEK_MODEL, MODEL_FLASH) ?: MODEL_FLASH
        return when (raw) {
            "deepseek-chat" -> MODEL_FLASH
            "deepseek-reasoner" -> MODEL_PRO
            else -> raw
        }
    }

    fun setDeepSeekModel(context: Context, model: String) {
        secretPrefs(context).edit().putString(KEY_DEEPSEEK_MODEL, model).apply()
    }

    fun isTtsEnabled(context: Context): Boolean =
        secretPrefs(context).getBoolean(KEY_DEEPSEEK_TTS, true)

    fun setTtsEnabled(context: Context, enabled: Boolean) {
        secretPrefs(context).edit().putBoolean(KEY_DEEPSEEK_TTS, enabled).apply()
    }

    fun isGeminiVoiceOverlayPreferred(context: Context): Boolean =
        routePrefs(context).getBoolean(KEY_GEMINI_VOICE_OVERLAY, false)

    fun setGeminiVoiceOverlayPreferred(context: Context, preferred: Boolean) {
        routePrefs(context).edit().putBoolean(KEY_GEMINI_VOICE_OVERLAY, preferred).commit()
        publishAndNotifyIsland(context)
    }

    fun isGeminiShowOrbEnabled(context: Context): Boolean =
        routePrefs(context).getBoolean(KEY_GEMINI_SHOW_ORB, true)

    fun setGeminiShowOrbEnabled(context: Context, enabled: Boolean) {
        routePrefs(context).edit().putBoolean(KEY_GEMINI_SHOW_ORB, enabled).commit()
        publishAndNotifyIsland(context)
    }

    fun isGeminiAutoLiveEnabled(context: Context): Boolean =
        routePrefs(context).getBoolean(KEY_GEMINI_AUTO_LIVE, true)

    fun setGeminiAutoLiveEnabled(context: Context, enabled: Boolean) {
        routePrefs(context).edit().putBoolean(KEY_GEMINI_AUTO_LIVE, enabled).commit()
        publishAndNotifyIsland(context)
    }

    fun markAutoGeminiLiveNow(context: Context) {
        runCatching {
            Settings.System.putLong(
                context.contentResolver,
                SYSTEM_SETTING_AUTO_LIVE_TS,
                System.currentTimeMillis()
            )
        }
    }

    fun isResidentIslandEnabled(context: Context): Boolean =
        routePrefs(context).getBoolean(KEY_RESIDENT_ISLAND_ENABLED, true)

    fun setResidentIslandEnabled(context: Context, enabled: Boolean) {
        routePrefs(context).edit().putBoolean(KEY_RESIDENT_ISLAND_ENABLED, enabled).commit()
        publishAndNotifyIsland(context)
    }

    fun isResidentIslandTapWakeEnabled(context: Context): Boolean =
        routePrefs(context).getBoolean(KEY_RESIDENT_ISLAND_TAP_WAKE, true)

    fun setResidentIslandTapWakeEnabled(context: Context, enabled: Boolean) {
        routePrefs(context).edit().putBoolean(KEY_RESIDENT_ISLAND_TAP_WAKE, enabled).commit()
        publishAndNotifyIsland(context)
    }

    fun isResidentIslandLandscapeHide(context: Context): Boolean =
        routePrefs(context).getBoolean(KEY_RESIDENT_ISLAND_LANDSCAPE_HIDE, true)

    fun setResidentIslandLandscapeHide(context: Context, enabled: Boolean) {
        routePrefs(context).edit().putBoolean(KEY_RESIDENT_ISLAND_LANDSCAPE_HIDE, enabled).commit()
        publishAndNotifyIsland(context)
    }

    fun isLinkLiquidIslandEnabled(context: Context): Boolean =
        routePrefs(context).getBoolean(KEY_LINK_LIQUID_ISLAND, true)

    fun setLinkLiquidIslandEnabled(context: Context, enabled: Boolean) {
        routePrefs(context).edit().putBoolean(KEY_LINK_LIQUID_ISLAND, enabled).commit()
        publishAndNotifyIsland(context)
    }

    fun setIslandGeometry(
        context: Context,
        widthDp: Float? = null,
        heightDp: Float? = null,
        topDp: Float? = null,
        offsetXDp: Float? = null
    ) {
        val editor = routePrefs(context).edit()
        if (widthDp != null) editor.putFloat(KEY_ISLAND_WIDTH_DP, widthDp.coerceIn(68f, 190f))
        if (heightDp != null) editor.putFloat(KEY_ISLAND_HEIGHT_DP, heightDp.coerceIn(20f, 50f))
        if (topDp != null) editor.putFloat(KEY_ISLAND_TOP_DP, topDp.coerceIn(0f, 32f))
        if (offsetXDp != null) editor.putFloat(KEY_ISLAND_OFFSET_X_DP, offsetXDp.coerceIn(-48f, 48f))
        editor.commit()
        publishAndNotifyIsland(context)
    }

    fun resetIslandGeometry(context: Context) {
        routePrefs(context).edit()
            .putFloat(KEY_ISLAND_WIDTH_DP, DEFAULT_ISLAND_WIDTH_DP)
            .putFloat(KEY_ISLAND_HEIGHT_DP, DEFAULT_ISLAND_HEIGHT_DP)
            .putFloat(KEY_ISLAND_TOP_DP, DEFAULT_ISLAND_TOP_DP)
            .putFloat(KEY_ISLAND_OFFSET_X_DP, DEFAULT_ISLAND_OFFSET_X_DP)
            .commit()
        publishAndNotifyIsland(context)
    }

    fun setIslandGlow(
        context: Context,
        enabled: Boolean? = null,
        mode: String? = null,
        color: Int? = null,
        intensity: Float? = null,
        breathe: Boolean? = null,
        borderWidthDp: Float? = null
    ) {
        val editor = routePrefs(context).edit()
        if (enabled != null) editor.putBoolean(KEY_ISLAND_GLOW_ENABLED, enabled)
        if (mode != null) editor.putString(KEY_ISLAND_GLOW_MODE, mode)
        if (color != null) editor.putInt(KEY_ISLAND_GLOW_COLOR, color)
        if (intensity != null) editor.putFloat(KEY_ISLAND_GLOW_INTENSITY, intensity.coerceIn(0.15f, 1.6f))
        if (breathe != null) editor.putBoolean(KEY_ISLAND_GLOW_BREATHE, breathe)
        if (borderWidthDp != null) editor.putFloat(KEY_ISLAND_BORDER_WIDTH_DP, borderWidthDp.coerceIn(0.5f, 6.0f))
        editor.commit()
        publishAndNotifyIsland(context)
    }

    fun setIslandAod(
        context: Context,
        enabled: Boolean? = null,
        brightness: Float? = null
    ) {
        val editor = routePrefs(context).edit()
        if (enabled != null) editor.putBoolean(KEY_ISLAND_AOD_ENABLED, enabled)
        if (brightness != null) editor.putFloat(KEY_ISLAND_AOD_BRIGHTNESS, brightness.coerceIn(0.15f, 0.90f))
        editor.commit()
        publishAndNotifyIsland(context)
    }

    fun parseHexColorOrNull(raw: String): Int? {
        val clean = raw.trim().removePrefix("#")
        if (clean.length != 6 && clean.length != 8) return null
        return runCatching { Color.parseColor("#$clean") }.getOrNull()
    }

    fun formatHexColor(color: Int): String = String.format("#%06X", 0xFFFFFF and color)

    fun markHookActiveNow(context: Context, source: String = "copilot") {
        val now = System.currentTimeMillis()
        val editor = secretPrefs(context).edit()
        if (source == "systemui") {
            editor.putLong(KEY_SYSTEMUI_HOOK_ACTIVE_MS, now)
        } else {
            editor.putLong(KEY_HOOK_LAST_ACTIVE_MS, now)
        }
        editor.apply()
    }

    fun hasHookReportedActive(context: Context): Boolean {
        val copilotTs = secretPrefs(context).getLong(KEY_HOOK_LAST_ACTIVE_MS, 0L)
        val sysuiTs = secretPrefs(context).getLong(KEY_SYSTEMUI_HOOK_ACTIVE_MS, 0L)
        return copilotTs > 0L || sysuiTs > 0L
    }

    fun isSystemUiHookActive(context: Context): Boolean {
        val ts = secretPrefs(context).getLong(KEY_SYSTEMUI_HOOK_ACTIVE_MS, 0L)
        return ts > 0L
    }
}
