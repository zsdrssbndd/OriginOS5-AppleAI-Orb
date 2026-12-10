## ✨ 功能亮点

- **无损替换四周跑马灯**：针对 OriginOS 5 `蓝心小V (com.vivo.ai.copilot)`，无损屏蔽全屏彩色跑马灯与 UltraHDR 闪烁，保留底层 GL 动画完成回调，不卡语音面板。
- **灵动岛正下方悬停 & 零冲突架构**：直接作为完全触摸穿透视图挂载于 `CopilotPanelWindow` 内部，悬停于原子岛/灵动岛正下方，与小V底部语音条、键盘切换、回答卡片 100% 兼容不抢焦点。
- **120Hz 双轴果冻物理 + 内部液面惯性晃动**：基于 Android 13+ 原生 AGSL `RuntimeShader` 实时渲染，支持水滴挤压拉伸 Q 弹展开/缩回，以及说话期间麦克风声波驱动彩虹液面实时律动。

---

## 📦 下载与安装说明

- **`AIOrb-OriginOS5-KSU-Module.zip`**：**KernelSU / KernelSU Next / Magisk 模块刷入包**（刷入自动安装模块 APK）。
- **`AIOrb-LSPosed.apk`**：**LSPosed 模块 + 独立预览二合一安装包**。

### 启用步骤
1. 刷入 `AIOrb-OriginOS5-KSU-Module.zip` 或直接安装 `AIOrb-LSPosed.apk`；
2. 打开 **LSPosed 管理器** → 启用 **「Apple AI 光球模块」** → 勾选作用域 **「蓝心小V (`com.vivo.ai.copilot`)」**；
3. 强行停止一次「蓝心小V」进程后，**长按电源键**唤醒即可体验！
