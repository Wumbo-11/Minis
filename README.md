# SDM — Smart Download Manager

Lightweight, floating IDM-style multi-thread download manager & AdBlock media-sniffer browser for **Android 9–15+** built with **Jetpack Compose (Material 3 Expressive)** and 60–120 FPS live segment visualization.

## Features

- **IDM-Style Multi-Thread Engine**
  - 4–32 parallel HTTP Range connections with *Dynamic Work-Stealing* (finished workers automatically split the largest active segment).
  - *Slow-Segment Rescue*, persistent pause/resume, Wi-Fi Only mode, and configurable max concurrent downloads (`1–4`).
  - Optional DNS-over-HTTPS (Cloudflare, Google, AdGuard) and `aria2-next` integration for magnet/torrent links.
- **Floating Multi-Tab Overlay**
  - Opens instantly as a floating card over any app, with drag-to-move, drag-to-dismiss, and minimize-to-floating sonar pill.
  - Smooth manual bottom resize handle — expand the **Embedded Browser** freely all the way to **Full Screen** (or double-tap the bottom handle).
  - 4 swipeable tabs: **⚡ SDM Browser**, **Downloads**, **Files**, and **Settings**.
- **Built-in AdBlock + Media Sniffer Browser**
  - Multi-tab browsing, Desktop/Mobile mode toggle, Real-Time Media Radar (MP4, MKV, M3U8, APK, ZIP, PDF, Torrent, etc.), and one-tap Grab File.
  - Long-press (or tap while active) the **⚡ SDM** chip to toggle quick browser tools (Full Screen, PC/Mobile mode, Refresh, New Tab, Grab File).
  - Smart Web Dark Mode (clean CSS dark styling without invert scroll glitches) + native theme modes (System, Light, Dark, AMOLED), 5 color palettes, and 7 animated smooth backgrounds.
- **Browser & System Integration (Non-Root)**
  - External downloader intent (`VIEW` / `SEND`), Smart Clipboard + Accessibility Auto-Catch, Quick Settings Tiles, and Mini WebView Cookie Grabber.
  - Defaults to **English** with instant **Indonesia / English** switching in Settings.

## Building

```bash
./gradlew assembleRelease
```

Release APKs are also built automatically via GitHub Actions (`.github/workflows/build.yml`).
