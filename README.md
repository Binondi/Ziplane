
<div align="center">
  <img src="docs/logo.webp" alt="Ziplane logo" width="112" height="112" />
  <h1>Ziplane</h1>
  <p><strong>Downloads, on the fast lane.</strong></p>
  <p>Open-source Android download manager with a built-in ad-blocking browser.</p>
  <p>
    <a href="https://github.com/Binondi/Ziplane/releases"><img src="https://img.shields.io/badge/version-v1.0-000000?style=flat-square&labelColor=2a2a2a" alt="Version" /></a>
    <a href="https://github.com/Binondi/Ziplane/releases"><img src="https://img.shields.io/badge/downloads-100%2B-000000?style=flat-square&labelColor=2a2a2a" alt="Downloads" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-000000?style=flat-square&labelColor=2a2a2a" alt="License" /></a>
    <img src="https://img.shields.io/badge/android-8.0%2B-000000?style=flat-square&labelColor=2a2a2a" alt="Android 8.0+" />
    <a href="https://github.com/Binondi/Ziplane/stargazers"><img src="https://img.shields.io/github/stars/Binondi/Ziplane?style=flat-square&color=000000&labelColor=2a2a2a" alt="GitHub Stars" /></a>
  </p>
  <p>
    <a href="https://github.com/Binondi/Ziplane/releases"><img src="https://raw.githubusercontent.com/machiav3lli/oandbackupx/034b226cea5c1b30eb4f6a6f313e4dadcbb0ece4/badge_github.png" alt="Get it on GitHub" height="80" /></a>
    <a href="https://t.me/thecodebotog"><img src="https://s1.ax1x.com/2023/01/12/pSnTZ0f.png" alt="Get it on Telegram Channel" height="80" /></a>
  </p>
  <p>
    <a href="https://github.com/Binondi/Ziplane/releases">Releases</a> ·
    <a href="https://github.com/Binondi/Ziplane/issues">Issues</a> ·
    <a href="PRIVACY.md">Privacy</a> ·
    <a href="LICENSE">License</a>
  </p>
</div>

## Screenshots
<div align="center">
  <img src="media/screenshots/ss_1.jpg" alt="Ziplane screenshot 1" width="280" />
  <img src="media/screenshots/ss_2.jpg" alt="Ziplane screenshot 2" width="280" />
  <br />
  <img src="media/screenshots/ss_3.jpg" alt="Ziplane screenshot 3" width="280" />
  <img src="media/screenshots/ss_4.jpg" alt="Ziplane screenshot 4" width="280" />
</div>

## Features
- **Segmented downloads (1–16 parts, default 8):** Writes each segment at its own byte offset, persists per-segment progress and download history across restarts/reboots, and lets finished workers dynamically split the largest remaining segment. Automatically falls back to a single connection when byte ranges or `Content-Length` are unavailable.
- **Auto-retry & resume:** Configurable auto-retries on failure (default 3, recommended) that reset once a retry makes progress. Supports pause/resume, redownload, and refreshing expired links.
- **Unencrypted HLS support:** Parses master and media playlists, downloads segments in parallel, resumes completed segments, and merges them into a playable file. Refuses DRM/encrypted streams and YouTube URLs.
- **Background execution:** Uses user-initiated data transfer jobs on Android 14+ (API 34+) and a `dataSync` foreground service on Android 8–13 (API 26–33), with Pause/Resume/Cancel notifications, queue max-active limit (default 3), Wi-Fi-only mode, speed limit, scheduling, and boot/network recovery.
- **Minimal sharp B&W UI:** Command-style sharp-edged monochrome default theme with bright Black + Accent palettes, light/dark/system modes, file-type icons, inline segment progress bars, combined total + average speeds, and copyable Properties/Add Download bottom sheets.
- **Built-in WebView browser:** Separate launcher shortcut option, tabs drawer with parent-tab back navigation, address bar auto-select & copied-link shortcut, search engine selector (DuckDuckGo, Startpage, Brave Search, Mojeek), bookmarks with site icons, history, private/incognito-style tabs, desktop mode, Chrome-style long-press context menu, popup blocker bottom sheet, media detection floating button, and download interception passing cookies, `User-Agent`, and `Referer`.
- **Ad & tracker blocking (`:core:adblock`):** Off-main-thread rule parsing across EasyList, EasyPrivacy, and additional public FOSS filter lists, plus an in-app **Adblock & Filters** screen with manual rules, per-site allowlist, and popup/redirect blocking.
- **Settings & utilities:** Folder picker with automatic category subfolders, sharp custom sliders, browser privacy controls, plain-text backup & restore, share-to-app support, external download intent interception, and OEM battery guides (Xiaomi, Vivo, Oppo, Samsung).

## Requirements
- Android 8.0+ (`minSdk 26`)
- Target / Compile SDK: `36`
- No ads, no analytics, no Firebase, and no Google Play Services

## Modules
- `:app` - entry point, navigation, background jobs/service, notifications, settings, adblock filter manager
- `:core:download` - segmented HTTP downloader, HLS parser/downloader, rate limiter, queue planner
- `:core:adblock` - filter parsing, matcher, updater, popup/redirect guard
- `:feature:downloads` - Compose downloads list, filters, and properties bottom sheet
- `:feature:browser` - security-hardened Compose WebView browser and media detector

## Out of Scope
- Bypassing DRM or encrypted streams
- Downloading from YouTube

## Updates (Obtainium)
Releases are published on [GitHub Releases](https://github.com/Binondi/Ziplane/releases). Add `https://github.com/Binondi/Ziplane` in Obtainium to track and install new APK releases automatically.

*(Note: This project contains no project-owned native C/C++/Rust code, so a single universal APK is distributed.)*

## Building & Signed Releases
```bash
./gradlew assembleDebug
./gradlew test
./gradlew lint
```

To build a signed release APK locally (never commit signing keys):
```bash
export KEYSTORE_PATH=/path/to/release.jks
export KEYSTORE_PASSWORD=...
export KEY_ALIAS=...
export KEY_PASSWORD=...
./gradlew assembleRelease
```

## Reproducible Builds
- Pinned toolchain: **JDK 17 (Temurin)**, **Gradle 8.13**, **AGP 8.13.0**, **Kotlin 2.0.21**, `compileSdk 36` / `targetSdk 36` / `minSdk 26`.
- `dependenciesInfo` (`includeInApk = false`, `includeInBundle = false`) is disabled in `app/build.gradle.kts` to omit AGP's non-reproducible encrypted dependency block.
- Redundant `META-INF/*.version` and license metadata entries are excluded from packaging.
- To verify independently, build `./gradlew assembleRelease` on two clean environments with the same toolchain and compare the unsigned APKs using `diffoscope`.

## Filter List Credits
- **EasyList**, **EasyPrivacy**, **Fanboy**, **Adblock Warning Removal**, **ABPindo** - GPL-3.0+ / CC BY-SA 3.0
- **uBlock Origin filters** (`uBlockOrigin/uAssets`), **AdGuard Filters** (`AdguardTeam/AdguardFilters`) - GPL-3.0
- **Online Malicious URL Blocklist** (`malware-filter/urlhaus-filter`) - GPL-3.0 / CC0
- **1Hosts (Lite)** (`badmojr/1Hosts`) - MIT
- **Peter Lowe's Ad and tracking server list** (`pgl.yoyo.org`), **OISD** (`oisd.nl`) - Public / Free to use

## Developer
- GitHub: [@Binondi](https://github.com/Binondi)
- Repository: [github.com/Binondi/Ziplane](https://github.com/Binondi/Ziplane)

## License
See [LICENSE](LICENSE).
