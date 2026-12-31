<div align="center">

<img src="https://hsocial.app/media/logo.png" width="88" height="88" alt="hsocial logo" />

# hsocial Android

### Native Android control center for your hsocial AI agent workspace.

Monitor Claude Code &amp; Codex runs on your Mac, Windows PC, or Linux server, approve actions inline, review Git diffs, transfer files, or take over the desktop — end-to-end encrypted, with zero Google Play Services dependency.

**hsocial Android is the official open-source Android companion for [hsocial](https://github.com/honestTai/hsocial), built with Kotlin + Jetpack Compose Material 3 and 1:1 protocol &amp; feature parity with [hsocial Mobile (iOS)](https://github.com/honestTai/hsocial-mobile).**

<p>
  <strong>English</strong> · <a href="README.zh-CN.md">简体中文</a>
</p>

<p>
  <a href="https://github.com/honestTai/hsocial"><img src="https://img.shields.io/badge/Core%20%26%20Desktop-honestTai%2Fhsocial-111827?style=for-the-badge&logo=github&logoColor=white" alt="hsocial Main Repo" /></a>
  <a href="https://github.com/honestTai/hsocial-mobile"><img src="https://img.shields.io/badge/iOS-hsocial--mobile-0A84FF?style=for-the-badge&logo=apple&logoColor=white" alt="hsocial iOS" /></a>
  <a href="https://hsocial.app"><img src="https://img.shields.io/badge/Website-hsocial.app-059669?style=for-the-badge&logo=googlechrome&logoColor=white" alt="Website" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-AGPL--3.0-2563EB?style=for-the-badge" alt="AGPL-3.0 License" /></a>
  <a href="docs/protocol.md"><img src="https://img.shields.io/badge/Crypto-Noise%20IK%20E2EE-7C3AED?style=for-the-badge" alt="Noise E2EE" /></a>
  <img src="https://img.shields.io/badge/Android-API%2026%2B%20%C2%B7%20Zero%20GMS-3DDC84?style=for-the-badge&logo=android&logoColor=black" alt="Android API 26+ Zero GMS" />
</p>

<p>
  <a href="#-part-of-one-unified-hsocial-system">🧩 Ecosystem</a> ·
  <a href="#-core-capabilities">✨ Features</a> ·
  <a href="#-security--trust-boundaries">🔒 Security</a> ·
  <a href="#-download-apk-or-build-from-source">🚀 Download &amp; Build</a> ·
  <a href="#-repository-layout">🗂️ Code Layout</a> ·
  <a href="#-license">📄 License</a>
</p>

</div>

---

## 🧩 Part of One Unified hsocial System

**hsocial Android is not a standalone cloud app** — it is the native Android control plane of **[hsocial](https://github.com/honestTai/hsocial)**. Your models, projects, MCP servers, credentials, and agent runtimes stay strictly on your own macOS, Windows, or Linux machines. Your phone connects directly via **Noise IK / IKpsk1** (LAN NSD direct first, Tailscale/VPN, or zero-knowledge relay fallback) with zero cloud accounts and zero Google Mobile Services (GMS) dependency.

| Repository | Platform / Role | Tech Stack | License |
| --- | --- | --- | --- |
| **[honestTai/hsocial](https://github.com/honestTai/hsocial)** | Desktop Workbench (macOS / Windows / Linux), Headless Linux Daemon, CLI &amp; 26-tool MCP Core | Tauri v2 + React 19 + Node.js / TypeScript | AGPL-3.0 |
| **[honestTai/hsocial-mobile](https://github.com/honestTai/hsocial-mobile)** | **Native iOS Companion** &amp; **Self-Hosted Zero-Knowledge Relay** | SwiftUI (iOS 17+) + SwiftTerm + Node.js | AGPL-3.0 |
| **[honestTai/hsocial-android](https://github.com/honestTai/hsocial-android)** *(this repo)* | **Native Android Companion** (1:1 protocol &amp; UI parity, zero GMS) | Kotlin + Jetpack Compose Material 3 + MediaCodec | AGPL-3.0 |

---

## 🏗️ How It Connects to hsocial

```mermaid
flowchart LR
    Android["🤖 hsocial Android<br/>Kotlin · Compose M3 · MediaCodec · Zero GMS"]
    iPhone["📱 hsocial Mobile (iOS)<br/>SwiftUI · Live Activities · ReplayKit"]
    Transport["🔐 Noise IK / IKpsk1 E2EE<br/>LAN NSD/mDNS (TCP 18642) → Tailscale → Zero-Knowledge Relay (WSS)"]
    Desktop["🖥️ hsocial Desktop<br/>macOS / Windows Workbench"]
    Linux["🐧 hsocial Linux Node<br/>7×24 Headless Daemon &amp; Assistants"]

    Android <--> Transport
    iPhone <--> Transport
    Transport <--> Desktop
    Transport <--> Linux
```

---

## ✨ Core Capabilities

- **Multi-Device Conversation Workbench**: Navigate `Device → Project → Session` (including subagent trees and scheduled sessions). Stream Markdown responses, switch Git branches &amp; inspect tracked diffs, approve or deny tool actions inline, answer structured questions, compact context, steer or withdraw queued prompts, and preview deliverables.
- **24×7 Cloud Personal Assistants**: Create from templates or custom prompts on your Linux server, chat continuously, switch backing models &amp; reasoning levels, review &amp; edit drafts in place before confirming delivery, and manage shared memory &amp; task ledgers.
- **Remote Desktop, Terminal, Browser &amp; Phone Mirroring**:
  - **Hardware H.264 Remote Desktop**: Full-screen `MediaCodec` hardware decoding with trackpad/direct-touch controls, floating shortcut bar, and offline voice input.
  - **Remote PTY Terminal &amp; Workbench Browser**: Full interactive terminal &amp; isolated workbench browser with agent occupancy watch / take-over / hand-back coordination.
  - **Android-to-Desktop Screen Mirroring**: Stream your phone screen directly to a paired desktop over Noise via `MediaProjection` foreground service + hardware H.264 encoding.
- **Full Remote Workbench Management**: Manage **MCP Control Center v2** (read-only cross-agent discovery, per-agent/project scope policies, sharing &amp; health checks), Skills, Marketplace plugins, universal Workspace-App WebView host, Model Providers, Schedules, Agent installs/updates, Shared Memory, Usage/Quota ledgers, Platform Accounts, Google Workspace sign-in, Project Files, and host settings.
- **Resumable Encrypted File Transfers &amp; Device Inbox**: 64 KiB chunked transfers up to **64 MiB** over Noise with SHA-256 verification, persistent partial receipts for automatic resume across reconnects/route switches, unread inbox summary badges in the welcome handshake, and native previews for Markdown, PDF, CSV, XLSX, PPTX, HTML, SVG, images, and source code.
- **Zero-GMS Offline Pairing &amp; Discovery**: Built-in CameraX + pure offline ZXing QR scanner (no Google Play Services required), 8-character short codes, `hsocial://pair#...` deep links, 6-digit SAS confirmation, `_hsocial._tcp.` NSD LAN discovery, and automatic fastest-relay selection across self-hosted or official free zero-knowledge relays.

---

## 🔒 Security & Trust Boundaries

- **Host Computer Owns Permissions**: Pairing requires explicit approval on the host computer plus matching **6-digit SAS verification**. Permission ceilings (`readonly`, `confirm_writes`, `full`) and remote-control toggles are enforced on the host and across every forwarding hop — the phone cannot escalate privileges.
- **Noise IK / IKpsk1 End-to-End Encryption**: All RPCs, remote screen frames, and file chunks are encrypted end-to-end (`X25519 + ChaCha20-Poly1305 + SHA-256`, BouncyCastle + Noise rev 34 standard vectors verified in unit tests). Full wire specification in [docs/protocol.md](docs/protocol.md).
- **Zero Plaintext Secrets on Phone**: Model API keys, platform cookies, and provider tokens stay encrypted on your execution host.
- **Self-Hosted Relay Ready**: Pair over local Wi-Fi/Tailscale directly, or deploy your own zero-knowledge relay from [hsocial-mobile/relay](https://github.com/honestTai/hsocial-mobile/tree/main/relay) or [hsocial/deploy/linux-node](https://github.com/honestTai/hsocial/tree/master/deploy/linux-node).

---

## 🚀 Download APK or Build from Source

### Direct Signed APK Download (Recommended · Built-In Remote Updates)

- **Official CDN (Fastest)**: [Download latest signed APK](https://dl.hsocial.app/releases/v0.8.2/hsocial_0.8.2_android.apk) *(Android v1.0.1 build 23 · synced with hsocial v0.8.2 · Zero GMS · SHA-256 verified)*
- **GitHub Releases**: [honestTai/hsocial-android/releases/latest](https://github.com/honestTai/hsocial-android/releases/latest) *(with `SHA256SUMS.txt`)*
- **In-App Remote OTA Updates**: Installed APKs automatically check `https://hsocial.app/android/latest.json`, download updates inside the app with streaming SHA-256 verification, and launch the Android package installer directly.

### Build &amp; Test from Source

### Prerequisites

- **JDK 17 or 21**
- **Android SDK 35** (`ANDROID_HOME=~/Library/Android/sdk` on macOS, or your platform SDK path)
- Android device or emulator running **Android 8.0 (API 26)+**

### Build &amp; Run Unit Tests

```bash
git clone https://github.com/honestTai/hsocial-android.git
cd hsocial-android/android

# Run full unit test suite (including Noise rev 34 standard vectors, MCP v2, inbox resume & Node ↔ Android interop)
./gradlew testDebugUnitTest

# Build installable Debug APK -> android/app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleDebug

# Build R8-minified signed Release APK -> android/app/build/outputs/apk/release/app-release.apk
# Reads signing config from android/keystore.properties, ~/.hsocial/android-keystore.properties,
# or HSOCIAL_ANDROID_KEYSTORE / _PASSWORD / _KEY_ALIAS / _KEY_PASSWORD environment variables
./gradlew assembleRelease
```

### Pair with hsocial Desktop or Local Mock Host

1. Launch **[hsocial Desktop](https://github.com/honestTai/hsocial/releases/latest)** on macOS, Windows, or Linux → **Devices &amp; Agents → Pair &amp; Manage Devices**, then scan the QR code from **hsocial Android**.
2. Or run the local mock host (requires a sibling `../hsocial` checkout with built core &amp; desktop dependencies):

```bash
node tools/mock-host.mjs --name "MacBook Pro"
```

---

## 🗂️ Repository Layout

- `android/app/src/main/java/app/hsocial/mobile/core/` — Noise IK/IKpsk1 crypto, identity &amp; pairing store, LAN/NSD &amp; relay transport, RPC dispatcher, data models, session state machine, resumable `DeviceTransfers`, MCP v2 &amp; management clients, remote desktop stream, and screen mirroring encoder.
- `android/app/src/main/java/app/hsocial/mobile/app/` — `AppModel`, navigation shell, and device/session/assistant/file/schedule services.
- `android/app/src/main/java/app/hsocial/mobile/designsystem/` — Design tokens, reusable Compose components, and streaming Markdown renderer.
- `android/app/src/main/java/app/hsocial/mobile/features/` — Conversations, Assistants, Remote Control, Files &amp; Device Inbox, Schedules, MCP &amp; Device Management, Workspace Apps host, Pairing, and Settings screens.
- `android/app/src/test/java/app/hsocial/mobile/` — JUnit test suite covering Noise vectors, transport, relay catalog, remote control, schedules, MCP v2, and resumable inbox transfers.
- `docs/protocol.md` — Protocol v1 wire specification shared across Desktop, Linux Node, iOS, and Android.
- `tools/mock-host.mjs` — Local pairing &amp; testing mock host reusing `../hsocial/desktop`.

---

## 🤝 Contributing &amp; Security

- Issues, bug reports, and pull requests are welcome! See the main repository's **[CONTRIBUTING.md](https://github.com/honestTai/hsocial/blob/master/CONTRIBUTING.md)** and **[SECURITY.md](https://github.com/honestTai/hsocial/blob/master/SECURITY.md)**.
- Because **hsocial** maintains 5-platform consistency (**macOS, Windows, Linux, iOS, Android**), protocol changes should stay aligned across [hsocial](https://github.com/honestTai/hsocial), [hsocial-mobile](https://github.com/honestTai/hsocial-mobile), and [hsocial-android](https://github.com/honestTai/hsocial-android).

---

## 📄 License

Copyright © 2026 **honestTai-studio**.

Licensed under the **[GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE)** — identical to **[honestTai/hsocial](https://github.com/honestTai/hsocial)**.
