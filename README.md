# iQOO 9 · OriginOS 5 苹果 AI 液态光球唤醒动画模块

本项目针对 **iQOO 9（OriginOS 5 / Android 15，`com.vivo.ai.copilot` 蓝心小V 7.1.x）**，将长按电源键唤醒时的**四周彩色跑马灯光效**无损替换为**新 Siri / 国行 Apple 智能顶部液态玻璃胶囊光球动画**，支持 **120Hz 阻尼弹簧展开/缩回**、**覆盖原子岛（SmartIsland）无缝生长**以及**说话时实时麦克风声波液面律动**。

---

## 交付文件（`dist/` 目录）

1. **`dist/AIOrb-OriginOS5-KSU-Module.zip`**：**KernelSU / KernelSU Next 可刷入模块包**（刷入时自动安装 LSPosed 模块 APK，并在每次开机后守护检查）。
2. **`dist/AIOrb-LSPosed.apk`**：**LSPosed 模块 + 独立预览二合一安装包**（既可在 LSPosed 中勾选 `蓝心小V` 实现系统级替换，也可直接打开 App 预览光球效果与模块激活状态）。
3. **`preview/index.html`**：电脑/手机浏览器 WebGL 实时交互预览页。

---

## 技术原理

1. **无损隐藏原版跑马灯（不卡协程）**：
   - 蓝心小V（`com.vivo.ai.copilot`）通过 `AssistantOS7LightingFragment` 中的 `MyGlRenderView`（1080×2400 OpenGL `SurfaceView`）渲染四周跑马灯，并由 `GlobalEffectSession` 协程等待 `onAnimWakeupEnd` / `onAnimDisappearEnd` 回调。
   - 模块在 `com.vivo.ai.copilot` 进程内拦截 `MyGlRenderView`，关闭其 UltraHDR 屏幕提亮与 `ZOrderOnTop`，并将其尺寸锁定为屏幕外 `1×1` 透明像素——画面上**零像素跑马灯**且省去 99.9% 原版光效 GPU 开销，同时底层 EGL Surface 正常完成所有动画事件回调，面板绝不卡死。
2. **高于原子岛的无焦点穿透图层**：
   - 复用 `com.vivo.ai.copilot` 自身的 `INTERNAL_SYSTEM_WINDOW` 系统权限创建 `TYPE_SYSTEM_ERROR (2010)` 触摸穿透窗口（图层优先级高于状态栏与 `SmartIsland` 原子岛），光球直接从前摄挖孔/原子岛中心（`x=540, y=54`）以阻尼弹簧膨胀展开，退场时提前响应 `startDisappearStatus` 平滑缩回挖孔。
3. **实时麦克风声波与思考反馈**：
   - 监听 `LightStateMachine` 分发的 `Wakeup`、`ToListening`、`Amplitude(volume)`、`Generate`、`CancelWakeup` / `Exit` 状态，在“我在听，请说”说话期间实时驱动光球内部液面波浪与棱镜流光律动。

---

## 安装与启用步骤

### 方式一：通过 KernelSU 模块刷入
1. 打开 **KernelSU / KernelSU Next** → **模块** → **安装**，选择 `AIOrb-OriginOS5-KSU-Module.zip` 刷入（无需重启整个手机，刷入过程已自动安装模块 APK）。
2. 打开 **LSPosed 管理器** → **模块** → 点开 **「Apple AI 光球模块」**：
   - 打开模块开关；
   - 勾选作用域 **「蓝心小V (`com.vivo.ai.copilot`)」**。
3. 结束一次蓝心小V后台进程（或在 ADB 执行 `adb shell am force-stop com.vivo.ai.copilot`），随后**长按电源键**唤醒蓝心小V即可看到顶部液态玻璃光球！

### 方式二：直接安装 APK
1. 直接安装 `dist/AIOrb-LSPosed.apk`。
2. 在 **LSPosed 管理器** 中启用 **「Apple AI 光球模块」** 并勾选 **「蓝心小V」**，强行停止一次「蓝心小V」后长按电源键即可生效。
3. 打开桌面上的 **「Apple AI 光球模块」** App 可随时查看模块是否已激活，或单独预览光球效果。
