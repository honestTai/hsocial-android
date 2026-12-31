<div align="center">

<img src="https://hsocial.app/media/logo.png" width="88" height="88" alt="hsocial logo" />

# hsocial Android（安卓伴侣端）

### 个人 AI Agent 工作台（hsocial）的原生 Android 控制端。

随时随地查看 Mac、Windows 与 Linux 服务器上的 Claude Code / Codex 会话进度、审批敏感操作、审查 Git 改动、断点续传文件或硬件解码遥控电脑桌面 —— 全程端到端加密，零 Google Play 服务依赖。

**本仓库是开源个人 Agent 工作台 [hsocial](https://github.com/honestTai/hsocial) 的官方开源 Android 客户端（Kotlin + Jetpack Compose Material 3），与 [hsocial-mobile（iOS）](https://github.com/honestTai/hsocial-mobile) 共用同一套 Noise IK/IKpsk1 协议并保持 1:1 界面与核心能力一致。**

<p>
  <a href="README.md">English</a> · <strong>简体中文</strong>
</p>

<p>
  <a href="https://github.com/honestTai/hsocial"><img src="https://img.shields.io/badge/%E4%B8%BB%E4%BB%93%E5%BA%93-honestTai%2Fhsocial-111827?style=for-the-badge&logo=github&logoColor=white" alt="hsocial 主仓库" /></a>
  <a href="https://github.com/honestTai/hsocial-mobile"><img src="https://img.shields.io/badge/iOS-hsocial--mobile-0A84FF?style=for-the-badge&logo=apple&logoColor=white" alt="hsocial iOS" /></a>
  <a href="https://hsocial.app"><img src="https://img.shields.io/badge/%E5%AE%98%E7%BD%91-hsocial.app-059669?style=for-the-badge&logo=googlechrome&logoColor=white" alt="官网" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-AGPL--3.0-2563EB?style=for-the-badge" alt="AGPL-3.0 许可证" /></a>
  <a href="docs/protocol.md"><img src="https://img.shields.io/badge/%E5%AE%89%E5%85%A8-Noise%20IK%20%E7%AB%AF%E5%88%B0%E7%AB%AF%E5%8A%A0%E5%AF%86-7C3AED?style=for-the-badge" alt="Noise 端到端加密" /></a>
  <img src="https://img.shields.io/badge/Android-API%2026%2B%20%C2%B7%20%E9%9B%B6%20GMS-3DDC84?style=for-the-badge&logo=android&logoColor=black" alt="Android API 26+ 零 GMS" />
</p>

<p>
  <a href="#-与-hsocial-一体化的多端架构">🧩 一体化生态</a> ·
  <a href="#-核心功能">✨ 核心功能</a> ·
  <a href="#-安全与信任边界">🔒 安全边界</a> ·
  <a href="#-下载安装-apk-或从源码编译">🚀 下载与编译</a> ·
  <a href="#-代码结构">🗂️ 代码结构</a> ·
  <a href="#-开源协议">📄 协议</a>
</p>

</div>

---

## 🧩 与 hsocial 一体化的多端架构

**hsocial Android 不是独立的云端 App**，而是 **[hsocial](https://github.com/honestTai/hsocial)** 的原生 Android 控制端。所有模型、项目源码、MCP、插件与账号授权都保留在执行任务的电脑或 Linux 服务器上；手机与电脑之间优先通过 **局域网 NSD/mDNS 直连**，跨网自动走 Tailscale / 虚拟局域网、官方免费零知识中继或客户自建零知识中继（全程 **Noise IK / IKpsk1** 端到端加密，无云端账号、无 GMS 依赖）。

| 仓库 | 平台与定位 | 技术栈 | 协议 |
| --- | --- | --- | --- |
| **[honestTai/hsocial](https://github.com/honestTai/hsocial)** | 桌面工作台（macOS / Windows / Linux）、无头 Linux 守护进程、CLI 与 26 工具 MCP 核心 | Tauri v2 + React 19 + Node.js / TypeScript | AGPL-3.0 |
| **[honestTai/hsocial-mobile](https://github.com/honestTai/hsocial-mobile)** | **原生 iOS 伴侣端**与**自建零知识中继** | SwiftUI（iOS 17+）+ SwiftTerm + Node.js | AGPL-3.0 |
| **[honestTai/hsocial-android](https://github.com/honestTai/hsocial-android)** *（本仓库）* | **原生 Android 伴侣端**（1:1 协议与界面对齐，零 GMS 依赖） | Kotlin + Jetpack Compose Material 3 + MediaCodec | AGPL-3.0 |

```mermaid
flowchart LR
    Android["🤖 hsocial Android<br/>Kotlin · Compose M3 · MediaCodec · 零 GMS"]
    iPhone["📱 hsocial Mobile (iOS)<br/>SwiftUI · 灵动岛 · ReplayKit"]
    Transport["🔐 Noise IK / IKpsk1 端到端加密<br/>局域网 NSD/mDNS (TCP 18642) → Tailscale → 零知识中继 (WSS)"]
    Desktop["🖥️ hsocial 桌面工作台<br/>macOS / Windows 主机"]
    Linux["🐧 hsocial Linux 无头节点<br/>7×24 守护进程与云端助理"]

    Android <--> Transport
    iPhone <--> Transport
    Transport <--> Desktop
    Transport <--> Linux
```

---

## ✨ 核心功能

- **多设备对话工作台（「对话」页）**：按 **设备 → 文件夹（项目）→ 对话**（含子智能体树与定时会话分组）展开；支持流式 Markdown 渲染、Git 分支切换与差异审查、操作审批、问题卡片、上下文压缩、运行中插队引导/撤回与交付产物预览。
- **7×24 云端个人助理（「助理」页）**：支持从模板或自定义创建运行在 Linux 服务器上的个人助理，持续对话、切换底座模型与思考强度、查看任务台账、原位修改草稿并确认发送、管理长期记忆。
- **跨设备遥控与全功能远程管理（「设备」页）**：
  - **硬件解码远程桌面**：全屏 H.264（`MediaCodec` 硬件解码 + 触控板/直接点按 + 悬浮快捷指令栏 + 离线语音输入）。
  - **远程 PTY 终端与工作台隔离浏览器**：完整交互终端与独立浏览器，支持智能体占用时观看、一键接管与交还。
  - **手机投屏到电脑**：基于 `MediaProjection` 前台服务 + 硬件 H.264 编码，经 Noise 加密直投到已配对电脑。
  - **全量工作台远程管理**：支持 **MCP 管理中心 v2**（跨 Agent 只读发现、作用域策略、按需共享与连通性体检）、技能、市场插件、Workspace App 通用 WebView 宿主、跨设备定时任务、模型与供应商、智能体安装更新、共享记忆、额度与用量账单、平台账号、Google 服务、项目源码浏览与电脑设置。
- **断点续传加密文件互传与设备收件箱**：64 KiB 分块传输 + SHA-256 校验（单文件上限 64 MiB），支持断线重连与链路切换自动**断点续传**、握手摘要待下载角标提醒，以及 Markdown / PDF / CSV / XLSX / PPTX / HTML / SVG / 图片 / 源码原生预览。
- **零 GMS 离线扫码配对与局域网直连**：内置 CameraX + 纯离线 ZXing 二维码扫描（国内/无谷歌框架机型开箱即用）、8 位短码与 `hsocial://pair#...` 链接配对、6 位确认码核对、局域网 `_hsocial._tcp.` NSD 自动发现与最快中继自动择优。

---

## 🔒 安全与信任边界

- **执行主机掌握绝对权限**：配对必须经执行电脑同意并核对双方 **6 位确认码**；只读 / 写入确认 / 完全访问分级与遥控开关均由电脑端强制执行，经其他电脑转发时逐跳校验，手机无法自行提权。
- **Noise IK / IKpsk1 端到端加密**：全部会话、审批、远程画面与文件分块均经端到端加密（`X25519 + ChaCha20-Poly1305 + SHA-256`，单元测试覆盖 Noise rev 34 标准向量）。完整协议规范见 [docs/protocol.md](docs/protocol.md)。
- **零明文密钥落手机**：模型 API Key、平台 Cookie 与供应商凭证只留存在电脑端，永不回传给手机。
- **支持自建零知识中继**：局域网/Tailscale 优先直连，跨网也可使用 [hsocial-mobile/relay](https://github.com/honestTai/hsocial-mobile/tree/main/relay) 或 [hsocial/deploy/linux-node](https://github.com/honestTai/hsocial/tree/master/deploy/linux-node) 自建私有中继。

---

## 🚀 下载安装 APK 或从源码编译

### 官方签名 APK 直链下载（推荐 · 支持应用内远程更新）

- **官方 CDN 直链（推荐）**：[下载最新签名 APK](https://dl.hsocial.app/releases/v0.8.2/hsocial_0.8.2_android.apk) *（Android v1.0.1 build 23 · 同步 hsocial v0.8.2 · 零 GMS 依赖 · 附带 SHA-256 校验）*
- **GitHub Releases**：[honestTai/hsocial-android/releases/latest](https://github.com/honestTai/hsocial-android/releases/latest) *（附 `SHA256SUMS.txt`）*
- **应用内远程更新（OTA）**：已安装的 APK 会自动检查 `https://hsocial.app/android/latest.json`，支持在应用内直接下载安装包、自动完成 SHA-256 完整性校验并一键唤起系统安装器完成升级。

### 从源码编译与测试

### 环境要求

- **JDK 17 或 21**
- **Android SDK 35**（macOS 默认 `ANDROID_HOME=~/Library/Android/sdk`）
- **Android 8.0（API 26）及以上** 真机或模拟器

### 构建与单元测试

```bash
git clone https://github.com/honestTai/hsocial-android.git
cd hsocial-android/android

# 运行全量单元测试（包含 Noise rev 34 标准向量、MCP v2、收件箱断点续传与 Node ↔ Android 互通校验）
./gradlew testDebugUnitTest

# 构建可安装 Debug APK（产物：android/app/build/outputs/apk/debug/app-debug.apk）
./gradlew assembleDebug

# 构建 R8 压缩与正式签名 Release APK（产物：android/app/build/outputs/apk/release/app-release.apk）
# 自动读取 android/keystore.properties、~/.hsocial/android-keystore.properties
# 或 HSOCIAL_ANDROID_KEYSTORE / _PASSWORD / _KEY_ALIAS / _KEY_PASSWORD 环境变量
./gradlew assembleRelease
```

### 配对电脑端或本地模拟宿主机

1. 安装并启动 **[hsocial 桌面端](https://github.com/honestTai/hsocial/releases/latest)**，在「设备与 Agent → 配对与管理设备」生成二维码，用 **hsocial Android** 扫码并核对 6 位确认码即可使用。
2. 本地开发也可直接启动模拟电脑端（需同级目录存在已构建的 `../hsocial` 主仓库）：

```bash
node tools/mock-host.mjs --name "MacBook Pro"
```

---

## 🗂️ 代码结构

- `android/app/src/main/java/app/hsocial/mobile/core/` — Noise 加密（IK/IKpsk1）、身份与配对存储、局域网 NSD/中继传输、RPC 调度、数据模型、会话状态机、断点续传 `DeviceTransfers`、MCP v2 与设备管理客户端、远程桌面流与投屏编码。
- `android/app/src/main/java/app/hsocial/mobile/app/` — `AppModel`、路由、导航壳体与设备/会话/助理/文件/定时服务层。
- `android/app/src/main/java/app/hsocial/mobile/designsystem/` — 视觉令牌、基础组件与流式 Markdown 渲染器。
- `android/app/src/main/java/app/hsocial/mobile/features/` — 对话、演示工作台、助理、遥控、文件与收件箱预览、定时任务、MCP/设备管理、Workspace App 宿主、配对与设置全部界面。
- `android/app/src/test/java/app/hsocial/mobile/` — JUnit 单元测试集（Noise 向量、传输层、官方中继目录、遥控、定时任务、MCP v2 与收件箱断点续传）。
- `docs/protocol.md` — 协议 1 完整规范（与桌面端、Linux 节点与 iOS 端共用）。
- `tools/mock-host.mjs` — 本地联调模拟电脑端（复用主仓库 `../hsocial/desktop` 协议）。

---

## 🤝 参与贡献与安全反馈

- 欢迎提交 Issue 与 Pull Request！详见主仓库的 **[贡献指南](https://github.com/honestTai/hsocial/blob/master/docs/zh-CN/contributing.md)** 与 **[安全策略](https://github.com/honestTai/hsocial/blob/master/docs/zh-CN/security.md)**。
- **hsocial** 坚持 **macOS、Windows、Linux、iOS、Android 五端协议与体验一致**，涉及协议或 RPC 变更时请同步协调 [hsocial](https://github.com/honestTai/hsocial)、[hsocial-mobile](https://github.com/honestTai/hsocial-mobile) 与 [hsocial-android](https://github.com/honestTai/hsocial-android)。

---

## 📄 开源协议

Copyright © 2026 **honestTai-studio**.

本仓库采用 **[GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE)** 开源协议，与主仓库 **[honestTai/hsocial](https://github.com/honestTai/hsocial)** 保持一致。
