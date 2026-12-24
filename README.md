# TubeMute 2.4.11

TubeMute is an Android TV / Google TV / Android application with server-managed access, GitHub Releases updates, ad-free YouTube & external video browsing on smartphones, and offline MP4 saving.

## What's New in 2.4.11

- **One-Tap In-App Updates on Phone & TV (`2.4.11` / `versionCode 44`)**:
  - Downloads APK updates directly inside TubeMute with a live progress dialog (no browser hunting in Downloads, no Google Play, and no Downloader app needed on TV) and automatically launches Android's package installer via a lightweight built-in `ApkFileProvider`.
  - Automatically resumes installation after enabling unknown-source permission once on Android 8+.
- **Ukrainian Default Language + Switcher**:
  - Defaults the app interface and Settings to Ukrainian even when the device system language is Russian, with a language switcher (`Українська / English / Русский`) in Settings.
- **Clean TV Start Screen & Zero Playback Overlays**:
  - Removes the permanent top-right Settings badge from video playback and replaces it with a crisp D-Pad TV Start Screen (`Watch YouTube`, `Settings`, `TubeMute PRO`, and dynamic `Update` button). Hold `Back` or press `Menu` anytime during playback to open Settings.
- **TV First-Block Ad Focus Trap Fix**:
  - Strips ad/promoted cards from YouTube `/youtubei/v1/browse` and `/search` JSON feeds before TV focus layout runs, stops collapsing `ytlr-ad-slot-renderer` into a zero-size D-Pad trap, and automatically evicts focus forward if an ad slot appears.
- **Easy TV PRO Payment + Editable `/tm` Page (`server/tubemute-access-api.php` v2.4.11)**:
  - TV PRO/paywall dialogs now guide users to open `https://uaserver.pp.ua/tm` on a smartphone or computer using the same email.
  - Added an editable **PRO payment block** (with HTML and shortcode support) right inside **WP Admin → TubeMute** for `https://uaserver.pp.ua/tm`, plus `[tubemute_pro]` and `[tubemute_download]` shortcodes.

## What's New in 2.4.10

- **Zero-Freeze Background Movie Downloading (`2.4.10` / `versionCode 43`)**:
  - Downloads resolved video streams natively on a background Kotlin thread (`HttpURLConnection` + `Range` fallback) before ever touching the WebView JS bridge, keeping foreground movie playback completely smooth.
  - Converts the fallback WebView bridge to non-blocking `FileReader` `Blob` encoding with `2ms` event-loop yields (`64 KB` chunks, 30-minute timeout for full-length movies) instead of blocking the Chromium renderer thread.
  - Makes the No-MSE hidden resolver ultra-lightweight by loading `/embed/` first (auto-falling back to `/watch` if embedding is disabled), blocking images/CSS/feeds, and destroying the hidden WebView immediately once the stream URL is captured.

## What's New in 2.4.9

- **No-MSE WebView Progressive MP4 Resolver + Clean InnerTube Headers (`2.4.9` / `versionCode 42`)**:
  - Adds a hidden, non-MSE `WebView` resolver fallback that disables `MediaSource` before YouTube's `base.js` initializes so YouTube serves a direct, BotGuard-signed progressive `itag=18` MP4 stream (bypassing SABR/UMP `403` errors and `VP9`/`AV1` mismatches), downloaded directly inside WebView or via `Range`.
  - Removes the mismatched `Origin` header from native InnerTube clients, passes real `visitorData`, prioritizes `ANDROID_VR` (`1.60.19` Quest 3 metadata), preserves exact percent-encoding in `googlevideo.com` URLs, and skips non-downloadable `POST`/`sabr=1`/`ump=1` streams when sniffing.

## What's New in 2.4.8

- **HTTP 403 Fix for Smartphone Offline Video Saving (`2.4.8` / `versionCode 41`)**:
  - Cascades across all InnerTube clients (`IOS`, `ANDROID_VR`, `ANDROID`, `ANDROID_TESTSUITE`) and all progressive/adaptive MP4 candidates during actual download instead of stopping on the first `HTTP 403`.
  - Adds automatic 2 MB chunked `Range` fallback whenever `googlevideo.com` rejects an un-ranged `GET` with `403`.
  - Adds a WebView `fetch()` stream fallback (plus AV1 `itag` filtering and `alr` parameter stripping) so videos save reliably using Chromium's own network stack and session tokens.

## What's New in 2.4.7

- **Adaptive YouTube MP4 Saving + Muxer (`2.4.7` / `versionCode 40`)**:
  - Fixes `"No MP4 stream"` when saving YouTube videos offline on smartphones: adds `IOS` and `ANDROID_TESTSUITE` InnerTube clients alongside `ANDROID_VR`/`ANDROID`, and muxes separate 360p H.264 (`avc1`) + AAC (`mp4a`) adaptive streams into a standard `.mp4` via Android's native `MediaExtractor`/`MediaMuxer`, plus a WebView `googlevideo.com` stream fallback.
- **Android 11+ TV Browser Visibility & Clickable Update Link**:
  - Adds `<queries>` for `https` and `market://` intents in `AndroidManifest.xml` so installed TV browsers are detected reliably instead of falsely showing "no browser".
  - Makes the update URL inside the TV fallback dialog focusable, clickable, and automatically copied to clipboard, with a 1-click **Install Downloader** (`market://details?id=com.esaba.downloader`) button.
- **Clearer TV Remote / Keyboard Login Flow**:
  - Adds a clear remote tip line and high-contrast gold focus ring on the Google sign-in helper bar, hides the stray TV soft keyboard when focusing the helper bar, and hooks the keyboard `Enter` key directly to Google's Next button.

## What's New in 2.4.6

- **Effortless YouTube TV Sign-In (`2.4.6` / `versionCode 39`)**:
  - Adds a TV D-Pad **Google Login Helper Bar** at the top of `accounts.google.com` pages on Android TV: auto-detects email, password, or verification code steps, pre-fills the user's saved Google email in 1 click, inserts credentials cleanly into Google's form, and triggers **Next** automatically without the TV soft keyboard covering the page.
  - Adds a **Phone QR / Code** button and **Settings → Sign in to YouTube (TV helper)** option with step-by-step guidance for scanning the YouTube TV QR code or confirming at `youtube.com/activate`.

## What's New in 2.4.5

- **Reliable Update Flow + Easy TV Browser / USB Install (`2.4.5` / `versionCode 38`)**:
  - Filters out Android TV system stubs (`frameworkpackagestubs`) when launching update URLs so TVs without a real browser show a clear install guide instead of "update impossible".
  - Detects debug vs release builds in the update dialog and adds a **Download page / USB** option pointing to the short 17-character link `uaserver.pp.ua/tm` (served directly by the WordPress plugin with one-click APK download and USB flash instructions).
- **Zero-Stall / Zero-Flash YouTube Pre-Roll Ad Guard**:
  - Hooks `window.ytInitialPlayerResponse` via `Object.defineProperty`, deep-strips ad keys (`adPlacements`, `playerAds`, `adSlots`, `playerAdParams`) up to depth 4, returns valid `{}` JSON (`application/json`, HTTP 200) for `/youtubei/v1/player/ad_break` and `/get_midroll_info`, and jumps `.ad-showing` pre-rolls directly toward the end at `1x` speed on TV without a 3–5s black stall or end-of-ad frame flash.
- **WordPress UA Project Manager Promo Block Integration**:
  - `tubemute-access-api.php` (`v2.4.5`) reads active promo ads from **UA Project Manager** (`/wp-json/uapm/v1/ad/tubemute-access-api`, with manual fallback in TubeMute WP Settings) and includes them in `/wp-json/tubemute/v1/check` for an unobtrusive dismissible banner in the app.

## What's New in 2.4.4

- **Slow-Server Timeout Fix & Instant Cached Launch (`2.4.4` / `versionCode 37`)**:
  - Increased `/wp-json/tubemute/v1/check` read timeout from 15s to 45s with automatic retry and `Connection: close` so slower WordPress host responses (18–26s) succeed cleanly without throwing `timeout`.
  - Added 7-day verified access cache for active PRO/trial accounts: repeat launches open YouTube immediately while re-verifying in the background, preventing blocking `timeout` dialogs when internet is working.

## What's New in 2.4.3

- **Snappy TV Remote + Zero-Lag Ad Stripping (`2.4.3` / `versionCode 36`)**:
  - Removed the heavy `MutationObserver` on DOM class mutations and switched fallback detection to an O(1) `getElementsByClassName` check so TV remote navigation stays 100% responsive.
  - Added O(1) `JSON.parse` interception to strip `adPlacements`, `playerAds`, and `adSlots` from start-of-video, mid-roll, and end-of-video YouTube payloads before playback starts.
  - Made the top-right TV badge non-focusable (`isFocusable = false`) so D-Pad focus stays inside YouTube TV.
- **TV Update Fallback When No Browser Is Installed**:
  - Instead of failing with "No app can handle this action", shows a helpful TV dialog with the release link and a direct **Open Google Play** button to install a TV browser / Downloader.

## What's New in 2.4.2

- **Simple TV Remote Settings Access (`2.4.2` / `versionCode 35`)**:
  - Hold **Back** anywhere on Android TV (~0.65s) or press **Back** at the home screen to open **TubeMute Settings** on any minimal TV remote (plus Menu / Info / Guide / Blue / Yellow keys).
  - Updated top-right TV badge to `⚙ Налаштування (утрим. Назад)`.
- **Zero-Flash YouTube Ad Stripping**:
  - Fixed XHR listener registration order (`open()` instead of `send()`) and wrapped `Response.prototype.json`/`.text` so `/youtubei/v1/player` and `/next` ad fields are stripped even when `window.fetch` was cached early.
  - Added `MutationObserver` + opacity hiding during `.ad-showing` fallback to prevent pre-roll frame flashes.

## What's New in 2.4.1

- **Android TV Banner, Clean Poster & TV Ad Stripper (`2.4.1` / `versionCode 34`)**:
  - Replaced blank TV launcher banner (`tv_banner.png`) with the branded TubeMute 320x180 banner.
  - Added transparent `WebChromeClient.getDefaultVideoPoster()` so the full-screen sideways play-triangle no longer flashes before video playback.
  - Intercepts YouTube `fetch` and `XMLHttpRequest` player/next JSON responses to strip `adPlacements`, `playerAds`, `adSlots`, and `/ad_break` before ads start, and limits TV fallback playbackRate/seek to buffered ranges so hardware decoders never stall on a gray screen.

## What's New in 2.4.0

- **YouTube & External Site Ad/Popunder Blocker (`2.4.0` / `versionCode 33`)**:
  - Blocks YouTube ad endpoints (`/pagead/`, `/api/stats/ads`, `/ptracking`, `/get_midroll_info`, `doubleclick.net`, `googlesyndication.com`) and injects an automatic YouTube pre-roll/mid-roll ad skipper & cosmetic ad-hider.
  - Blocks casino/betting (`777`, popunders, ad trackers) requests, `window.open` popups, and unprompted cross-site redirects on external websites, keeping playback strictly inside TubeMute.
- **Website MP4 Download & Cross-Origin Iframe Detection**:
  - Added `WebView.setDownloadListener` so site "Download" buttons trigger offline MP4 saving into `Movies/TubeMute`.
  - Triggers the smartphone MP4 save prompt directly when progressive `.mp4` streams are detected inside cross-origin embedded players (`<iframe>`).
- **PRO Price in App & WordPress Plugin (`2.4.0`)**:
  - Added **«Вартість PRO (текст для додатку)»** in WordPress Settings, returned in `/wp-json/tubemute/v1/check` as `price_text`, and displayed inside the in-app **TubeMute PRO** dialog.
  - Prioritized 1-tap **Device Google Account** option on first launch.
- **Includes all `2.3.x` improvements**:
  - Google 2FA domain & `onPause` fix, **«Скинути вхід YouTube»**, WP plugin GitHub auto-updater (`tubemute-wp-plugin.zip`), **«Білий список email (довічний PRO)»**, and user Delete / End Trial controls.
