<p align="center">
  <img src="docs/minis-banner.jpg" alt="Minis — Floating Multi-Thread Downloader & AdBlock Browser" width="100%" />
</p>

# ⚡ Minis

[![Latest Release](https://img.shields.io/github/v/release/Wumbo-11/Minis?style=for-the-badge&color=2563EB)](https://github.com/Wumbo-11/Minis/releases/latest)
[![Android 9+](https://img.shields.io/badge/Android-9%E2%80%9315%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Wumbo-11/Minis/releases)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://github.com/Wumbo-11/Minis)
[![License: MIT](https://img.shields.io/badge/License-MIT-F59E0B?style=for-the-badge)](LICENSE)

[![Support on Ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/wumbodumbo)

**Minis** is a lightweight, floating IDM-style multi-thread download manager and AdBlock media-sniffer browser for **Android 9–15+**, built with **Jetpack Compose (Material 3 Expressive)**, **`aria2-next`** native C++ engine, and 60–120 FPS live multi-segment visualization.

---

## 📸 Screenshots

<p align="center">
  <img src="docs/screenshot-downloads.jpg" alt="Minis Downloads Tab" width="31%" />
  <img src="docs/screenshot-browser.jpg" alt="Minis AdBlock & Media Sniffer Browser" width="31%" />
  <img src="docs/screenshot-settings.jpg" alt="Minis Settings & Themes" width="31%" />
</p>

---

## ✨ Features

### 🚀 High-Speed Multi-Thread Download Engine
- **Native `aria2-next` (v3.1.4) + IDM-Style Fallback Engine**: 4–32 parallel connections, 16 MB disk cache, geometric piece selection (`--stream-piece-selector=geom`), HTTP pipelining, and automatic retries.
- **Persistent Pause & Resume**: Partial files and checkpoints are stored safely in internal app storage (`filesDir/work/`), surviving app updates, restarts, and cache clears.
- **Smart Controls**: Wi-Fi Only toggle, configurable Max Concurrent Downloads (`1–4`), Slow-Segment Rescue, optional DNS-over-HTTPS (Cloudflare, Google, AdGuard), and Magnet/Torrent support.
- **60–120 FPS Live Telemetry**: Real-time multi-segment GPU bar with smooth speed sampling (`MB/s`, `KB/s`, `B/s`) and ETA.

### 🪟 Floating Multi-Tab Overlay
- **Instant Launch**: Opens immediately over any app as a compact floating card, with drag-to-move, drag-to-dismiss, and minimize-to-sonar floating dot.
- **Free Manual Resize & Full Screen Browser**: Drag the bottom handle smoothly to resize; expand the **Embedded Browser** freely all the way to **Full Screen** (or double-tap the bottom handle / tap **Full Screen** in quick tools). Window size and browser tabs persist across minimize/restore.
- **4 Swipeable Tabs**: **⚡ Minis Browser**, **Downloads**, **Files** (with pinned category filters), and **Settings**.

### 🌐 Built-in AdBlock + Media Sniffer Browser
- **Multi-Tab Browsing**: Persistent tab sessions, synced tab counter & search controls, Desktop/Mobile UA toggle, and full support for user-clicked `target="_blank"` links while blocking popup ads.
- **Real-Time Media Radar & Grab File**: Automatically sniffs downloadable videos, streams (`MP4`, `MKV`, `M3U8`), `APK`, archives, PDFs, and torrents.
- **Quick Tools Menu**: Long-press (or tap while active) the **⚡ Minis** chip to toggle quick tools (*Full Screen, Mode PC/Mobile, Refresh, + Tab, Grab File*).
- **Smart Web Dark Mode & Themes**: Clean CSS dark mode for light web pages (works reliably on Android 9–15+), System/Light/Dark/AMOLED themes, 5 color palettes, and 7 animated smooth backgrounds.

### 🔗 Non-Root Browser Integration
- External downloader intent (`VIEW` / `SEND`), Smart Clipboard + Accessibility Auto-Catch, Quick Settings Tiles, and Mini WebView Cookie Grabber.
- Defaults to **English** with instant **English / Indonesia** switching in Settings.

---

## 📥 Download & Install

Grab the latest signed APK from [**Releases**](https://github.com/Wumbo-11/Minis/releases/latest).

1. Install the APK on Android 9+ (`arm64-v8a`).
2. Grant **Display over other apps** permission for the floating overlay.
3. *(Optional)* Enable **Minis Smart Link Catcher** in Accessibility Settings to auto-catch copied links from Chrome and other browsers.

---

## 🛠️ Building from Source

```bash
./gradlew assembleRelease
```

Release APKs are also built automatically on every push to `main` via GitHub Actions (`.github/workflows/build.yml`).

---

## ☕ Support

If you find **Minis** useful, consider supporting development on Ko-fi:

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/wumbodumbo)
