# OriginOS 5 · Apple AI 灵动岛融合光球 & 多智能体切换模块 (`v1.8.1`)

本项目专为 **iQOO 9（OriginOS 5 / Android 15，`com.vivo.ai.copilot` 蓝心小V 7.1.x）** 打造，基于 **Modern Xposed API（`libxposed` API 101）** 直接注入 `com.android.systemui`、`com.vivo.systemuiplugin`、`com.vivo.ai.copilot` 与 `com.google.android.googlequicksearchbox`（**彻底告别无障碍服务、零 LSPosed Legacy 警告**），实现了：

1. **SystemUI 原生常驻灵动岛 + 可调环绕光线 + AMOLED 熄屏柔光**：
   - 使用 SystemUI 顶层窗口 `TYPE_NAVIGATION_BAR_PANEL (2024)` 原生挂载，永不被杀后台，完全不遮挡左右两侧状态栏。
   - 支持 **0ms 实时自由调节** 灵动岛宽度（`72–180dp`）、高度（`20–48dp`）、顶部边距（`0–28dp`）、左右偏移（`-40~+40dp`）。
   - 支持 **紧贴灵动岛边缘的清晰环绕发光光线 + 氛围光晕**：粗细（`0.5–6.0dp`）、强度（`20–150%`）、**🌈 Apple 流光旋转渐变 / 7 种精选纯色 / 任意自定义 HEX 颜色** 与呼吸动效均可实时调教。
   - 支持 **AMOLED 熄屏显示 (AOD) 专属柔光模式**：监听 `Display.STATE_DOZE`，熄屏显示期间自动降亮柔光、0 FPS 静态省电、每 2 分钟 `±2px` 防烧屏像素微移，并自动透传触摸不影响屏下指纹解锁。
2. **灵动岛 ↔ 3D 液态玻璃光球 0ms 单窗无缝联动**：
   - 1:1 还原新版 Siri / Apple Intelligence 3D 液态玻璃光学：双肩弯月面、烟熏球腔、待机态两束交叉红/蓝焦散月牙光瓣、语音态三原色加色丝绸声波，以及浅色/深色模式自动适配。
   - **帧同步平滑联动**：打开光球时常驻灵动岛平滑融出消失并原位展开为 120Hz 果冻弹性光球；光球缩回后常驻灵动岛带回弹动画重新打开。
3. **长按电源键 / 灵动岛一键切换三大 AI 智能体（默认蓝心小V · 磨砂白液态玻璃极简融合）**：
   - **蓝心小V · 极致纯净光球模式（默认）**：保留 OriginOS 5 原生小V语音与系统控制，四周跑马灯替换为灵动岛融合光球；唤醒与说话期间彻底隐藏底部发送框、3 条推荐词条、白背板与所有操作按钮，屏幕只保留顶部 Apple AI 液态光球；小V生成回复后，仅在屏幕底部浮现 **磨砂白液态玻璃成果卡** 展示最终回复成果（完整收录深度思考/推理与正文，绝不被顶部光球遮挡）。
   - **Google Gemini（支持自动直达 Gemini Live 语音对话）**：长按电源键或轻点灵动岛直接唤起 Google Gemini，顶部同步展开灵动岛全彩光球，并在进入界面后约 0.2 秒自动点击官方「打开 Gemini Live」进入免提语音对话（平时手动打开 Gemini 不受影响）。
   - **DeepSeek AI 智能体（API 流式直连 + 真·液态毛玻璃卡片）**：支持 **DeepSeek-V4.1-Flash (`deepseek-flash`)** 与 **DeepSeek-V4-Pro (`deepseek-v4-pro`)**，硬件实时背景模糊（`FLAG_BLUR_BEHIND`）、可折叠深度思考区、原生语音识别与 TTS 语音朗读（API Key 仅保存在本机私有目录，绝不跨进程暴露）。
   - **长按灵动岛快切胶囊**：在顶部灵动岛长按 `360ms` 直接横向弹出 `DeepSeek | Gemini | 小V | ⚙` 快切栏，单手一键切换。

---

## 交付文件（`dist/` 目录）

1. **`dist/AIOrb-LSPosed.apk`**：**LSPosed（Modern API 101）模块 + 灵动岛与多智能体控制中心二合一安装包**。
2. **`dist/AIOrb-OriginOS5-KSU-Module.zip`**：**KernelSU / KernelSU Next 可刷入模块包**。
3. **`preview/index.html`**：桌面/手机浏览器 WebGL 实时交互预览页（支持切换待机/全彩语音与浅色/深色玻璃）。

---

## 安装与使用步骤

1. 安装 `dist/AIOrb-LSPosed.apk`（或在 KernelSU 中刷入 `dist/AIOrb-OriginOS5-KSU-Module.zip`）。
2. 打开 **LSPosed 管理器**（支持最新 LSPosed 2.x / `libxposed` API 101）→ **模块** → 启用 **「Apple AI 光球模块」**，勾选以下作用域：
   - **系统界面 (`com.android.systemui`)** —— 启用免无障碍原生常驻灵动岛 / 镂空环绕流光环、0ms 变身与长按快切胶囊；
   - **原子岛 / 系统界面插件 (`com.vivo.systemuiplugin`)** —— 与 **LiquidVivo / OriginOS 原生灵动岛 (`SmartIsland`)** 无缝融合联动（开球即隐、收球回弹，零手势冲突）；
   - **蓝心小V (`com.vivo.ai.copilot`)** —— 启用长按电源键多智能体路由与跑马灯替换；
   - **Google (`com.google.android.googlequicksearchbox`)** —— 启用唤起 Gemini 后自动直达 **Gemini Live** 语音对话；
   - **Apple AI 光球模块 (`com.shibo.aiorb`)** —— 模块激活状态自检。
3. 重启一次 **系统界面**，并强行停止一次 **蓝心小V** 与 **Google** 应用即可生效。
4. 打开桌面上的 **「Apple AI 光球模块」** App，随时拖动滑块实时调节灵动岛尺寸、位置、环绕光线粗细与颜色，或切换默认唤醒引擎。

---

## 完整修改历程（Changelog）

### `v1.8.1`（2026-12-13）—— 蓝心小V极致纯净模式（隐藏发送框，只留光球与最终成果）
- **彻底隐藏底部发送框与全部杂项**：隐藏小V底部发送框（保留挂载不破坏语音收音状态机）、3 条推荐词条、白背板及所有按钮图标，唤醒与对话监听期间屏幕仅保留顶部 Apple AI 光球。
- **底部仅展示最终成果**：小V输出回复后，跳过用户提问复述与“AI生成/复制/朗读”等杂项，仅在屏幕底部贴边（`32dp`）优雅浮现磨砂白液态玻璃成果卡呈现推理与最终回复。
- **可回退备份**：已完整保留上一版含透明发送框的备份（Git 标签 `backup-v1.8.0` 及 `dist/backups/AIOrb-LSPosed-v1.8.0-backup.apk`）。

### `v1.7.9 ~ v1.8.0`（2026-12-13）—— LiquidVivo 镂空环绕光环 & 纯白双流光扫光
- **镂空纯环绕光环叠加**：在开启 LiquidVivo 联动模式时，保留 LiquidVivo 原生灵动岛本体与全部交互（`FLAG_NOT_TOUCHABLE` 100% 触摸穿透），通过 `canvas.clipOutPath` 将中心完全镂空，仅沿 LiquidVivo 灵动岛外圈绘制可调粗细的环绕流光环，并与光球开关同步隐现。
- **纯白双流光彗星扫光**：为纯白/单色模式新增 `ensureMonoFlowShader()` 旋转 `SweepGradient`（`72°/s`），在柔和底光之上呈现两束对称流动高光；关闭呼吸动效开关时自动切回静态纯白光圈。

### `v1.7.2 ~ v1.7.8`（2026-12-13）—— LiquidVivo / 原生 `SmartIsland` 硬件合成器级无缝联动
- **直入 `com.vivo.systemuiplugin:island` 进程**：新增 `SmartIslandLinkController.kt` 并将 `com.vivo.systemuiplugin` 加入 `scope.list`，精准捕获并测量 LiquidVivo / OriginOS 原生 `SmartIsland` 窗口（`84dp × 30dp`）实时几何坐标，自动对齐光球起止位置。
- **SurfaceFlinger 合成器级零闪烁隐现**：通过 `WindowManager.LayoutParams.alpha` (`updateViewLayout`) 直接控制 `SmartIsland` 硬件图层透明度，彻底解决常规 `View.alpha` 失效与闪烁问题。
- **帧同步无缝交接**：展开第 0 帧即以 100% 实心胶囊覆盖原岛、`+25ms` 后隐藏 LiquidVivo；收起至最后 `20%`（`onPreRestore`）提前唤回 LiquidVivo 并附带 `1.06x → 1.0x`（`175ms`）Q 弹回弹，彻底消除空窗割裂感。

### `v1.6.9 ~ v1.7.1`（2026-12-13）—— 发送框正上方专属磨砂白消息卡（完整收录推理 + 回复）
- **专属磨砂白液态玻璃消息卡**：在透明发送框正上方 `12dp` 处挂载独立可滚动磨砂白消息卡（`#E6FFFFFF → #D2F2F6FC`、`24dp` 圆角、镜面细亮边、最大高度 `52%` 屏高），实时以 `220ms` 流式镜像呈现用户提问、**💭 小V深度思考/推理过程**与正式回复。
- **全兼容推理文本抓取**：兼容标准 `TextView`、自定义 Markdown/富文本推理控件的反射 `getText()`、`contentDescription` 与 `createAccessibilityNodeInfo()`，同时隐藏发送框上方所有原位透明残留文字与小图标，顶部只留纯净的苹果 AI 液态光球。

### `v1.6.2 ~ v1.6.8`（2026-12-13）—— 默认回归蓝心小V · 灵动岛互斥联动 & 小V极简界面融合
- **修复小V模式下灵动岛与光球同时出现**：`CopilotOrbManager` 改为从蓝心小V进程直接向常驻 `com.android.systemui` 发送 `CMD_SUPPRESS` 广播（不再依赖模块 App 后台存活），彻底实现「光球打开 → 灵动岛融出关闭；光球关闭 → 灵动岛回弹打开」。
- **小V极简视觉重塑**：默认模式回归 **蓝心小V 原生模式**；彻底移除上方白色背板与发送框上方的 3 条推荐词条，底部发送框升级为极简纯透明细亮边胶囊。

### `v1.6.1`（2026-12-13）—— 默认 Gemini Live 语音直达 & 长按稳定性彻底修复
- **默认唤醒引擎切换为 Google Gemini**：全局默认模式由 DeepSeek 改为 `MODE_GEMINI`。
- **新增自动进入 Gemini Live 语音对话模式**：新增对 `com.google.android.googlequicksearchbox`（`robin.main.MainActivity`）的轻量 Modern API Hook 与设置开关；仅当由本模块唤起 Gemini 时在约 0.2s 内自动点击「打开 Gemini Live」进入免提语音对话，手动点桌面图标打开不受影响。
- **修复长按偶发无响应**：
  - 电源键唤起 Gemini 改为直接在 `com.vivo.ai.copilot` 唤醒特权下直达，移除易受 Android 15 后台拉起限制的过桥 Activity 跳板；
  - 灵动岛长按触发时间优化为 `360ms`、防抖容差放宽至 `28dp`，并监听 `ACTION_USER_PRESENT` 确保锁屏解锁后 100% 恢复触摸。

### `v1.6.0`（2026-12-13）—— AMOLED 熄屏显示 (AOD) 灵动岛柔光 & 防烧屏保护
- **新增 AMOLED 熄屏显示 (AOD) 专属模式**：在 `SystemUiIslandController` 中接入 `DisplayManager.DisplayListener`，自动识别 `Display.STATE_DOZE` / `STATE_DOZE_SUSPEND` 与 `STATE_OFF` 状态。
- **低功耗与护屏优化**：进入熄屏显示时自动按设定比例（`15–90%`，默认 `45%`）降亮柔光、暂停高刷动画转为 **0 FPS 静态绘制**、每 2 分钟自动执行 `±2px` 像素防烧屏微移，并自动附加 `FLAG_NOT_TOUCHABLE` 防止干扰屏下指纹解锁。
- **设置面板新增 AOD 独立开关与熄屏柔光亮度滑块**。

### `v1.5.2`（2026-12-13）—— 灵动岛 ↔ 光球帧同步平滑联动动画
- 将灵动岛与光球切换由硬切升级为帧同步过渡：打开光球时灵动岛先等待光球渲染首帧再以 `130ms` 微拉伸柔隐融出；光球缩回结束时灵动岛以 `240ms` `OvershootInterpolator` Q 弹回弹重新展开，彻底消除空窗黑闪。

### `v1.5.1`（2026-12-13）—— 修复光球收起后灵动岛消失 & 新增可调粗细环绕光线
- **修复常驻灵动岛消失 Bug**：修复 `OrbView.onDraw` 中 `resetImmediate()` 提前清空 `pendingHideEnd` 导致收起回调永不触发的问题，并在 SystemUI 侧增加 `680ms` 恢复看门狗兜底。
- **新增紧贴灵动岛边缘的清晰环绕发光光线**：支持在控制中心实时调节 **环绕光线粗细（`0.5–6.0dp`）**、**Apple 流光 / 7 种纯色（新增炫金黄）/ 自定义 HEX 颜色** 与 **外围光晕强度**；拖动滑块或换色时自动收起预览光球方便实时直视顶部效果。

### `v1.5.0`（2026-12-13）—— 全面迁移至 Modern Xposed API (`libxposed` API 101)
- 针对新版 LSPosed 2.x 的 Legacy API 废弃警告，彻底移除旧版 `de.robv.android.xposed:api:82`、`assets/xposed_init`、`AndroidManifest.xml` 旧元数据、`XSharedPreferences` 及 `MODE_WORLD_READABLE`。
- 全面切换至 `io.github.libxposed:api:101.0.0`（`XposedModule` + `onPackageReady` + `hook().intercept {}` 现代拦截器链），改用标准 `META-INF/xposed/module.prop`、`java_init.list` 与 `scope.list`，彻底消除 LSPosed 废弃功能警告。

### `v1.4.0`（2026-12-13）—— 彻底告别无障碍 · SystemUI 原生注入灵动岛 + 自由调节 + 真液态毛玻璃
- **移除无障碍服务**：删除 `ResidentIslandService` 无障碍服务，改为 LSPosed 直接注入 `com.android.systemui`，通过 `TYPE_NAVIGATION_BAR_PANEL (2024)` 实现免无障碍、永不被杀后台的原生常驻灵动岛。
- **新增灵动岛自由调节与外围光晕**：支持宽度、高度、顶部边距、左右偏移与外围流光/纯色光晕 0ms 跨进程广播实时同步；光球形变起点自动匹配自定义胶囊几何。
- **三项原生交互升级**：单窗 0ms 连续变身光球、长按灵动岛横向弹出 AI 快切胶囊（`DeepSeek | Gemini | 小V | ⚙`）、DeepSeek 对话卡升级 Android 12+ 硬件实时背景模糊（`FLAG_BLUR_BEHIND`）。

### `v1.3.1`（2026-12-12）—— 3D 交叉焦散月牙光瓣重绘 & 稳定性修复
- **重构 AGSL / WebGL 光学着色器**：对照真机实拍视频与特写截图重构 `OrbView.kt` 与 `preview/index.html`，将单条横波升级为双肩 3D 液态玻璃弯月面 + 待机态两束交叉红/蓝焦散月牙光瓣 + 底部直融纯白焦散光池 + 语音态三原色加色丝绸花瓣，并重绘超采样自适应启动图标。
- **修复多项交互问题**：修复 LSPosed 激活状态徽章自检（新增跨进程 Hook 心跳上报）、修复 Gemini 在非 Google 默认语音服务下调用 `HandsFreeActivity` 秒退问题（改为直达 `BardEntryPointActivity`）、修复 DeepSeek 麦克风交接竞态（增加 `320ms` 延迟与自动重试）及误回退问题。

### `v1.2.0`（2026-12-12）—— 多智能体切换（DeepSeek V4.1 Flash / V4 Pro + Gemini）& 常驻灵动岛初版
- 新增免重启一键切换 **DeepSeek API 流式智能体**（接入官方 `deepseek-flash` / `deepseek-v4-pro` 模型，支持深度思考折叠与 TTS 朗读）、**Google Gemini** 与 **蓝心小V 原生模式**，以及智能兜底切换。
- 首次引入全局常驻 iPhone 黑色灵动岛胶囊与灵动岛无缝融合形变动画，并实现横屏自动隐藏与状态栏左右无遮挡。

### `v1.0.0 ~ v1.1.0`（2026-12-10）—— OriginOS 5 苹果 AI 液态光球首发
- 针对 iQOO 9（OriginOS 5 / 蓝心小V `com.vivo.ai.copilot`）完成首发：拦截并压制原生四周跑马灯 `MyGlRenderView`，在 `VWindowDecorView` 顶层注入 120Hz 双轴果冻弹簧物理 AGSL 液态光球，解决与小V底部语音条焦点冲突并开源发布至 GitHub。
