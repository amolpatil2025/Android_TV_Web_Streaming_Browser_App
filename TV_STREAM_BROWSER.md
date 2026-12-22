# Cursor Build Instructions: Android TV Streaming Browser

## Role and goal
Act as a senior Android TV engineer. Build a production-oriented, remote-friendly Chromium-based browser for Android TV, focused on watching legitimate streaming sites such as Kick.com and other web-based video players. The app must preserve login sessions, cookies, website preferences, and browsing data between launches.

**Important architecture constraint:** Android System WebView is Chromium-derived but is not the full Chrome browser. Start with Android WebView as the practical Chromium-based engine. Do not claim compatibility with every streaming service or DRM player. If a site requires unsupported DRM, codecs, browser features, or disallows embedded playback, show a helpful error and offer to open it in an installed compatible browser. Never bypass DRM, access controls, ads, or platform restrictions.

## Technology
- Kotlin, Android Studio, Gradle Kotlin DSL.
- Native Android TV UI using Jetpack Compose for TV where practical; WebView hosted in AndroidView.
- Minimum SDK: choose a documented version supported by the selected dependencies; target the latest stable SDK available in the project environment.
- Single-activity architecture, ViewModel, repository/data layer, Coroutines and Flow.
- DataStore for settings, Room for bookmarks and history; WebView's own profile for cookies and site storage.
- Avoid unnecessary third-party SDKs and trackers.

## Features (prioritized)
### P0: usable TV browser
1. Leanback launcher entry, landscape-friendly UI, overscan-safe layout, D-pad navigation, Back handling, visible focus indicators, and remote-accessible on-screen URL/search entry.
2. Address bar supporting HTTPS URLs and search queries; Home, Back, Forward, Reload, Stop, Tabs, Bookmarks, and Settings.
3. WebView with JavaScript and DOM storage enabled, first-party and appropriate third-party cookies, session persistence, and a stable default user-agent. Do not automatically clear cookies or storage on exit.
4. Full-screen HTML5 video using `WebChromeClient.onShowCustomView` / `onHideCustomView`; proper orientation, system UI, Back key, audio focus, and media lifecycle behavior.
5. Remote usability: D-pad spatial navigation, optional pointer/cursor mode for web pages that cannot be navigated by focus, cursor speed controls, click/long-click, scrolling, and a shortcut to toggle cursor mode.
6. Safe handling of redirects, popups/new windows, permission prompts, file chooser (only if needed), errors, SSL failures, and external links. Never ignore SSL errors.
7. Restore last open tabs and active tab after app restart (unless private mode is enabled).

### P1: streaming experience
1. Start page with user-editable shortcuts, including Kick.com as a sample shortcut, plus recently visited sites.
2. Per-site settings for desktop/mobile user-agent preference, zoom, popup behavior, autoplay preference where supported, and optional cursor defaults.
3. Picture-in-picture for eligible video playback when supported by the OS and page; test actual behavior rather than assuming support.
4. Keep-screen-on only during active playback; release it when playback ends.
5. Support playback of ordinary HTML5 media and embedded players when compatible with Android WebView. Test HLS/DASH and DRM scenarios separately and report supported/unsupported outcomes. Do not silently substitute a native stream extractor or bypass site player logic.
6. Clear site data for a selected domain where platform APIs allow; explain any limitations. Also provide Clear All Browsing Data.

### P2: polish
- Multiple tabs with a TV-friendly tab switcher, favorites, history search, home page customization, keyboard and gamepad support, accessibility labels, dark/light theme, crash recovery, and optional private tabs that do not persist browsing state.

## Login/session persistence requirements
- Use the platform `CookieManager` and call `flush()` at appropriate lifecycle boundaries; enable cookies and carefully assess third-party cookies per site.
- Enable DOM storage. Allow WebView-managed local storage, IndexedDB, and relevant site data to persist in the normal profile.
- Do not store passwords, authentication tokens, or raw cookies in Room, DataStore, logs, analytics, or plaintext files. Let websites and Android WebView manage their own login sessions.
- Never request or capture credentials through a custom login overlay. Never inject JavaScript to scrape tokens or passwords.
- Support website logout normally. Offer clear browsing data and privacy controls with a confirmation dialog.
- Private browsing must use a genuinely isolated WebView data profile if supported; otherwise do not advertise private mode until isolation is verified.
- Note that some services intentionally expire sessions or require reauthentication; do not promise permanent login.

## Security and privacy
- HTTPS-first navigation, block dangerous URL schemes, safe external intent handling, and no blanket certificate-error overrides.
- Restrict `addJavascriptInterface`; ideally do not use it. Disable file access and universal file URL access unless a verified feature requires them.
- Request camera/microphone/geolocation permissions only on explicit user action, with clear site origin and Android runtime permissions where required; deny by default.
- Use Android's current WebView security best practices, Safe Browsing where supported, and avoid broad storage permissions.
- Do not bundle credentials, pirated stream sources, DRM circumvention, or scraping code.

## Suggested code structure
```
app/src/main/java/com/example/tvstreambrowser/
  MainActivity.kt
  browser/BrowserScreen.kt
  browser/BrowserViewModel.kt
  browser/WebViewController.kt
  browser/FullscreenVideoController.kt
  browser/RemoteCursorController.kt
  browser/TabManager.kt
  data/BookmarkEntity.kt
  data/HistoryEntity.kt
  data/BrowserDatabase.kt
  data/SettingsRepository.kt
  ui/HomeScreen.kt
  ui/SettingsScreen.kt
  ui/TabSwitcher.kt
```
Adapt names and organization if a cleaner design is justified.

## Android TV implementation notes
- Add `android.software.leanback` feature and TV launcher intent category; do not require touchscreen hardware.
- Ensure focus can move from browser chrome into web content and back using a TV remote.
- Keep native browser controls reachable even if a website traps focus.
- Handle `KEYCODE_BACK`, D-pad, Enter/Center, media keys, and optional gamepad buttons without breaking the site's own player controls.
- Treat the pointer mode as an accessibility/compatibility fallback, not a guarantee that all sites work with D-pad.
- Preserve WebView state carefully; avoid destroying/recreating it on every Compose recomposition.

## Implementation sequence for Cursor
1. Inspect the repository. If empty, initialize a runnable Android TV Kotlin project with Gradle wrapper, manifest, resources, and a README.
2. Implement TV launcher, main screen, WebView, address/search bar, navigation, and focus handling.
3. Implement cookies/storage persistence, bookmarks/history, tabs, and session restoration.
4. Implement HTML5 fullscreen video and remote cursor mode.
5. Add settings, site-specific preferences, privacy controls, error handling, and optional PiP.
6. Add unit/instrumentation tests, lint checks, and documentation. Build a debug APK.
7. Fix compile errors and runtime crashes. Do not claim tests passed unless executed.

## Acceptance tests
- App launches from Android TV home screen without a touchscreen.
- Remote can enter a URL, navigate, click, scroll, go back, and return to browser controls.
- A user can sign in on a supported website, close the app, reopen it, and remain signed in while the website's session is valid.
- Bookmarks, settings, history, and restored tabs survive process death/relaunch.
- A compatible HTML5 video can enter/exit fullscreen with the remote and recover from Back.
- Kick.com homepage and player are manually tested on at least one actual Android TV device; document what works and what does not. Also test at least two other authorized streaming/player sites.
- Unsupported DRM/codecs/site restrictions show a clear non-crashing fallback; do not claim universal compatibility.
- No credentials or cookies appear in app logs, plaintext storage, or exported backups.
- All interactive controls have visible focus and work at 720p and 1080p.

## Deliverables
- Complete source code, buildable debug APK (if build environment permits), Gradle wrapper, README with setup/build/install steps, architecture notes, test checklist, and known limitations.
- Include exact commands for building (`./gradlew assembleDebug`) and installing (`adb install -r ...`).
- Explain WebView version dependence and why full Chrome/DRM parity is not guaranteed.

## Working rules for Cursor
Implement actual files, not just a proposal. Work in small compilable increments. Prefer platform APIs and clean code. Where requirements depend on device/WebView capabilities, implement detection and graceful fallback. Report what was built, tested, and still unsupported, with no invented test results.
