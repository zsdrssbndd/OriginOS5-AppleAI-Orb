package com.shibo.aiorb.xposed

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import com.shibo.aiorb.config.OrbConfig
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/**
 * 运行在 com.vivo.systemuiplugin:island 进程内的 LiquidVivo / OriginOS 原生 SmartIsland 联动控制器（v1.7.3）：
 * - 直接访问同进程 WindowManagerGlobal 里的 SmartIsland 窗口根视图；
 * - 通过「定向广播 + Settings.System ContentObserver」双通道 0ms 接收光球打开/关闭信号；
 * - 打开光球时：自动测量当前 LiquidVivo 胶囊尺寸同步给光球，并以胶囊中心为原点微胀融化消失；
 * - 关闭光球时：以 Overshoot 弹性动画 Q 弹接回显示，零手势冲突、不破坏 LiquidVivo 内部状态机。
 */
@SuppressLint("StaticFieldLeak")
object SmartIslandLinkController {

    private const val TAG = "AIOrb-SmartIsland"

    private data class CapsuleGeo(
        val widthDp: Float,
        val heightDp: Float,
        val topDp: Float,
        val offsetXDp: Float,
        val centerXPx: Float,
        val centerYPx: Float
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var initialized = false
    private var appCtx: Context? = null
    private var linkEnabled: Boolean = true
    private var isHiddenByOrb: Boolean = false
    private var lastGeo: CapsuleGeo? = null
    private var restoreGuardRunnable: Runnable? = null

    private fun setSmartIslandWindowAlpha(root: View, alpha: Float) {
        val ctx = appCtx ?: return
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        runCatching {
            val lp = root.layoutParams as? WindowManager.LayoutParams ?: return
            if (lp.alpha != alpha) {
                lp.alpha = alpha
                wm.updateViewLayout(root, lp)
            }
        }.onFailure {
            Log.w(TAG, "updateViewLayout alpha=$alpha failed: ${it.message}")
        }
    }

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val ctx = context.applicationContext ?: context
        appCtx = ctx

        mainHandler.post {
            reloadLinkConfig(ctx)
            registerBroadcastReceiver(ctx)
            registerSettingsObservers(ctx)
            // 延迟测量初始胶囊坐标写入 Settings.System，供蓝心小V第 0ms 对齐
            mainHandler.postDelayed({
                findSmartIslandRoots().firstOrNull()?.let { syncGeoToSettings(it) }
            }, 1500L)
            Log.i(TAG, "SmartIslandLinkController initialized in ${getProcessNameSafe()} (linkEnabled=$linkEnabled)")
        }
    }

    private fun getProcessNameSafe(): String {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                android.app.Application.getProcessName()
            } else {
                "unknown"
            }
        }.getOrDefault("unknown")
    }

    private fun reloadLinkConfig(ctx: Context) {
        runCatching {
            val raw = Settings.System.getString(ctx.contentResolver, OrbConfig.SYSTEM_SETTING_ROUTE_KEY)
            if (!raw.isNullOrBlank()) {
                val cfg = OrbConfig.IslandConfig.fromJson(JSONObject(raw))
                linkEnabled = cfg.linkLiquidIsland
                if (!linkEnabled && isHiddenByOrb) {
                    showSmartIsland(immediate = true)
                }
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerBroadcastReceiver(ctx: Context) {
        val filter = IntentFilter().apply {
            addAction(OrbConfig.ACTION_ISLAND_COMMAND)
            addAction(OrbConfig.ACTION_ISLAND_CONFIG_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                mainHandler.post {
                    when (action) {
                        OrbConfig.ACTION_ISLAND_CONFIG_CHANGED -> {
                            val jsonStr = intent.getStringExtra(OrbConfig.EXTRA_CONFIG_JSON)
                            if (!jsonStr.isNullOrBlank()) {
                                runCatching {
                                    linkEnabled = OrbConfig.IslandConfig.fromJson(JSONObject(jsonStr)).linkLiquidIsland
                                }
                            } else {
                                appCtx?.let { reloadLinkConfig(it) }
                            }
                            if (!linkEnabled && isHiddenByOrb) {
                                showSmartIsland(immediate = true)
                            }
                        }
                        OrbConfig.ACTION_ISLAND_COMMAND -> {
                            handleCommand(intent)
                        }
                    }
                }
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(receiver, filter)
            }
        }.onFailure {
            Log.w(TAG, "registerReceiver failed: ${it.message}")
        }
    }

    private fun registerSettingsObservers(ctx: Context) {
        val cr = ctx.contentResolver
        runCatching {
            val orbUri: Uri = Settings.System.getUriFor(OrbConfig.SYSTEM_SETTING_ORB_ACTIVE)
            cr.registerContentObserver(orbUri, false, object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    val raw = runCatching {
                        Settings.System.getString(cr, OrbConfig.SYSTEM_SETTING_ORB_ACTIVE)
                    }.getOrNull().orEmpty()
                    if (raw.startsWith("1:")) {
                        if (linkEnabled) hideSmartIsland()
                    } else if (raw.startsWith("0:")) {
                        showSmartIsland(immediate = false)
                    }
                }
            })
        }
        runCatching {
            val cfgUri: Uri = Settings.System.getUriFor(OrbConfig.SYSTEM_SETTING_ROUTE_KEY)
            cr.registerContentObserver(cfgUri, false, object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    reloadLinkConfig(ctx)
                }
            })
        }
    }

    private fun handleCommand(intent: Intent) {
        when (intent.getStringExtra(OrbConfig.EXTRA_CMD)) {
            OrbConfig.CMD_SUPPRESS -> {
                val suppressed = intent.getBooleanExtra("suppressed", false)
                if (suppressed) {
                    if (linkEnabled) hideSmartIsland()
                } else {
                    showSmartIsland(immediate = false)
                }
            }
            OrbConfig.CMD_PULSE_ORB,
            OrbConfig.CMD_SHOW_PERSISTENT_ORB -> {
                if (linkEnabled) hideSmartIsland()
            }
            OrbConfig.CMD_HIDE_ORB -> {
                showSmartIsland(immediate = false)
            }
            OrbConfig.CMD_PING -> {
                val roots = findSmartIslandRoots()
                roots.firstOrNull()?.let { syncGeoToSettings(it) }
                Log.i(TAG, "PING received: roots=${roots.size}, linkEnabled=$linkEnabled, hidden=$isHiddenByOrb")
            }
        }
    }

    private fun findSmartIslandRoots(): List<View> {
        val out = ArrayList<View>(2)
        runCatching {
            val wmgClass = Class.forName("android.view.WindowManagerGlobal")
            val instance = wmgClass.getMethod("getInstance").invoke(null) ?: return out
            val viewsField = wmgClass.getDeclaredField("mViews").apply { isAccessible = true }
            val paramsField = wmgClass.getDeclaredField("mParams").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val views = viewsField.get(instance) as? List<View> ?: return out
            @Suppress("UNCHECKED_CAST")
            val params = paramsField.get(instance) as? List<WindowManager.LayoutParams> ?: return out
            val count = minOf(views.size, params.size)
            for (i in 0 until count) {
                val title = params[i].title?.toString().orEmpty()
                if (title.contains("SmartIsland", ignoreCase = true) && !title.contains("AIOrb")) {
                    val v = views[i]
                    if (v.isAttachedToWindow) {
                        out.add(v)
                    }
                }
            }
        }
        return out
    }

    private fun measureCapsuleGeo(root: View): CapsuleGeo {
        val dm = appCtx?.resources?.displayMetrics
        val density = dm?.density ?: 3f
        val screenW = (dm?.widthPixels ?: 1080).toFloat()
        val halfW = screenW * 0.5f

        val fallback = CapsuleGeo(
            widthDp = 84f,
            heightDp = 30f,
            topDp = 4f,
            offsetXDp = 0f,
            centerXPx = halfW,
            centerYPx = 19f * density
        )

        val loc = IntArray(2)
        var bestScore = Float.NEGATIVE_INFINITY
        var bestGeo: CapsuleGeo? = null

        fun scan(v: View, depth: Int) {
            if (depth > 8 || v.visibility != View.VISIBLE || v.alpha < 0.05f) return
            val w = v.width
            val h = v.height
            if (w > 0 && h > 0) {
                val wDp = w / density
                val hDp = h / density
                if (wDp in 52f..(screenW / density * 0.86f) && hDp in 18f..115f) {
                    v.getLocationOnScreen(loc)
                    val left = loc[0].toFloat()
                    val top = loc[1].toFloat()
                    val cx = left + w * 0.5f
                    val cy = top + h * 0.5f
                    val centerErrDp = abs(cx - halfW) / density
                    if (centerErrDp < 48f && top >= -8f && top < 45f * density) {
                        val score = (if (v.background != null) 40f else 0f) +
                            (if (v.clipToOutline) 35f else 0f) +
                            (depth * 2f) -
                            centerErrDp * 1.5f -
                            abs(hDp - 32f) * 0.4f
                        if (score > bestScore) {
                            bestScore = score
                            bestGeo = CapsuleGeo(
                                widthDp = wDp.coerceIn(68f, 190f),
                                heightDp = hDp.coerceIn(20f, 52f),
                                topDp = (top / density).coerceIn(0f, 32f),
                                offsetXDp = ((cx - halfW) / density).coerceIn(-48f, 48f),
                                centerXPx = cx,
                                centerYPx = cy
                            )
                        }
                    }
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    scan(v.getChildAt(i), depth + 1)
                }
            }
        }

        runCatching { scan(root, 0) }
        val resolved = bestGeo ?: lastGeo ?: fallback
        lastGeo = resolved
        return resolved
    }

    private fun syncGeoToSettings(root: View): CapsuleGeo {
        val geo = measureCapsuleGeo(root)
        val ctx = appCtx ?: return geo
        runCatching {
            val encoded = "${geo.widthDp},${geo.heightDp},${geo.topDp},${geo.offsetXDp}"
            Settings.System.putString(ctx.contentResolver, OrbConfig.SYSTEM_SETTING_SMART_ISLAND_RECT, encoded)
        }
        return geo
    }

    private fun hideSmartIsland() {
        restoreGuardRunnable?.let { mainHandler.removeCallbacks(it) }
        restoreGuardRunnable = null
        val roots = findSmartIslandRoots()
        if (roots.isEmpty()) return

        if (isHiddenByOrb) return
        isHiddenByOrb = true

        val primaryGeo = syncGeoToSettings(roots.first())
        // 光球第 0 帧已 100% 实心覆盖在 LiquidVivo 胶囊上方，延迟 25ms 待光球首帧上屏后，
        // 直接把 SmartIsland 窗口的 SurfaceFlinger 硬件 alpha 设为 0f（彻底消失且 0 闪烁）
        mainHandler.postDelayed({
            if (!isHiddenByOrb) return@postDelayed
            for (root in findSmartIslandRoots()) {
                setSmartIslandWindowAlpha(root, 0f)
                if (root is ViewGroup) {
                    for (i in 0 until root.childCount) {
                        val child = root.getChildAt(i)
                        child.animate().cancel()
                        child.alpha = 0f
                    }
                }
            }
        }, 25L)
        Log.i(TAG, "SmartIsland seamless handoff to AI Orb (roots=${roots.size}, w=${primaryGeo.widthDp}, h=${primaryGeo.heightDp})")
    }

    private fun showSmartIsland(immediate: Boolean) {
        val wasHidden = isHiddenByOrb
        isHiddenByOrb = false
        restoreGuardRunnable?.let { mainHandler.removeCallbacks(it) }
        restoreGuardRunnable = null

        val roots = findSmartIslandRoots()
        if (roots.isEmpty()) return
        if (!wasHidden) return

        val geo = lastGeo ?: measureCapsuleGeo(roots.first())
        val loc = IntArray(2)
        for (root in roots) {
            setSmartIslandWindowAlpha(root, 1f)
            if (root is ViewGroup) {
                for (i in 0 until root.childCount) {
                    val child = root.getChildAt(i)
                    child.animate().cancel()
                    child.alpha = 1f
                    if (immediate) {
                        child.scaleX = 1f
                        child.scaleY = 1f
                        continue
                    }
                    child.getLocationOnScreen(loc)
                    child.pivotX = (geo.centerXPx - loc[0]).coerceIn(0f, max(1f, child.width.toFloat()))
                    child.pivotY = (geo.centerYPx - loc[1]).coerceIn(0f, max(1f, child.height.toFloat()))
                    child.scaleX = 1.06f
                    child.scaleY = 1.09f
                    child.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(175L)
                        .setInterpolator(OvershootInterpolator(1.25f))
                        .withEndAction {
                            child.alpha = 1f
                            child.scaleX = 1f
                            child.scaleY = 1f
                        }
                        .start()
                }
            }
        }

        val guard = Runnable {
            if (!isHiddenByOrb) {
                for (r in findSmartIslandRoots()) {
                    setSmartIslandWindowAlpha(r, 1f)
                    if (r is ViewGroup) {
                        for (i in 0 until r.childCount) {
                            val c = r.getChildAt(i)
                            c.alpha = 1f
                            c.scaleX = 1f
                            c.scaleY = 1f
                        }
                    }
                }
            }
        }
        restoreGuardRunnable = guard
        mainHandler.postDelayed(guard, 500L)
        Log.i(TAG, "SmartIsland restored (roots=${roots.size})")
    }
}
