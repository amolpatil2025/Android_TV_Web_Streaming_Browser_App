# StreamTV Browser (Android TV)

A remote-friendly web browser for Android TV built on **Android System WebView**, aimed at watching
streaming sites such as Kick, Twitch and HTML5/HLS/DASH players with a D-pad, with sign-ins kept between
launches.

Install App : `App.apk` file

- Kotlin, Gradle Kotlin DSL, Jetpack Compose for TV (`androidx.tv:tv-material`)
- Single activity + `ViewModel`, Coroutines/Flow
- Room (bookmarks, history, saved tabs, per-site settings), DataStore (app settings)
- Cookies / site storage live only in WebView's own profile (`app_webview/`)

## Preview

| Start page & shortcuts | YouTube TV (immersive + toolbar) |
| --- | --- |
| ![Start page](docs/screenshots/preview-start-page.png) | ![YouTube TV toolbar](docs/screenshots/preview-toolbar.png) |

| YouTube TV home (ad-free) | Tab switcher |
| --- | --- |
| ![YouTube TV home](docs/screenshots/53-yt-webos-tv.png) | ![Tab switcher](docs/screenshots/preview-tabs.png) |

| Settings & YouTube TV mode | Remote, Security & Ad Blocker |
| --- | --- |
| ![Settings](docs/screenshots/preview-settings-adblock.png) | ![Security and Ad Blocker](docs/screenshots/preview-adblock-settings.png) |

## Build and install

A prebuilt release APK is available at [`App.apk`](App.apk) in the repository root.

Requirements: JDK 17, Android SDK (platform 35), `adb`. Put `sdk.dir=...` in `local.properties`
(Android Studio does this automatically).

```bash
./gradlew assembleDebug                      # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease                    # app/build/outputs/apk/release/app-release.apk
adb connect 192.168.1.34:5555                # TV with network debugging enabled
adb -s 192.168.1.34:5555 install -r App.apk
```

The app appears in the TV launcher (Leanback banner) as **StreamTV Browser**. It also handles
`ACTION_VIEW` http(s) links, e.g.
`adb shell am start -a android.intent.action.VIEW -d https://kick.com -n com.patilweb.tvstreambrowser/.MainActivity`.

### Tests and lint

```bash
./gradlew testDebugUnitTest lintDebug        # JVM unit tests + lint (lint aborts on errors)
./gradlew assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.patilweb.tvstreambrowser.test/androidx.test.runner.AndroidJUnitRunner
```

`am instrument` is used instead of `connectedDebugAndroidTest` because the Gradle task uninstalls the
app afterwards, which wipes the browser profile (cookies / sign-ins) on the TV.

`scripts/tv-screenshot.sh <name>` saves a TV screenshot to `docs/screenshots/<name>.png`.

## Remote controls

| Key | Action |
| --- | --- |
| D-pad / OK | Move between links and controls on the page (spatial navigation), activate |
| Back | Exit fullscreen → close panel → page back → close pop-up → start page → toolbar → press twice to exit |
| Menu, gamepad X / Start | Browser toolbar (address bar focused) |
| Red, gamepad Y, F2 | Pointer (mouse cursor) mode on/off; hold OK in pointer mode to long-press |
| Play/Pause, Play, Pause, FF, Rewind | Control the largest video on the page (±10 s seek) |
| F5 / Ctrl+L | Reload / address bar (keyboards) |

## YouTube TV interface

With *Settings → YouTube TV interface* on (default), YouTube links (`youtube.com`, `m.youtube.com`,
`youtu.be`, `/watch`, `/shorts`, `/live`) open in YouTube's own TV layout at `youtube.com/tv`, the same
leanback interface that TizenTube runs on. The page receives a smart-TV user agent, the browser toolbar
hides (press Menu to show it), the D-pad helper script is skipped and media keys go straight to
YouTube's player. Sign in with the code shown on screen at `yt.be/activate` on your phone, or choose
*Watch as guest*.

With *Ad blocker* on, YouTube pages get `assets/adblock/yt_tv_adblock.js` (hooks `JSON.parse` /
`Response.json` to empty `adPlacements`/`adSlots`/`playerAds` and drop masthead/promoted tiles, which is
how the TV client receives ads) followed by the GeniusAdBlocker bundle `yt_adblock.js` (fetch/XHR
pruning, CSS, skip-button helper). YouTube changes its ad delivery often, so some ads may still get
through.

## Architecture

```
MainActivity                 key routing, Back chain, lifecycle, PiP, fullscreen container
 ├─ BrowserViewModel         UI state, settings/bookmarks/history flows, dialogs, messages
 │   ├─ TabManager           ordered tabs + active tab, debounced persistence (non-private only)
 │   ├─ BrowserRepository    Room DAOs (bookmarks, history, tabs, site settings)
 │   └─ SettingsRepository   DataStore preferences
 ├─ WebViewController        WebView per tab (max 8 tabs, 2–3 live WebViews LRU), WebViewClient /
 │                           WebChromeClient, URL policy, pop-ups, permissions, site settings, clearing data
 ├─ FullscreenVideoController  HTML5 fullscreen via onShowCustomView
 ├─ RemoteCursorController   pointer overlay; synthetic touch/hover/scroll events
 ├─ PlaybackMonitor          keep-screen-on only while media plays
 └─ BrowserScreen (Compose)  toolbar, start page, tabs, favorites, history, settings, site settings
```

Key decisions:

- **Security defaults**: file and content access off, no `addJavascriptInterface`, Safe Browsing on,
  SSL errors are always cancelled (no "proceed anyway"), `javascript:`/`file:`/`content:`/`data:` and
  similar schemes are never navigated, `intent:` links are sanitised (component/selector/grant flags
  stripped) and need a user gesture plus confirmation before another app opens.
- **No credential handling**: the app never shows its own login UI or reads page content. Sign-in happens
  on the site's own page inside WebView; cookies stay in WebView's cookie store and are flushed with
  `CookieManager.flush()` on page load and when the app is backgrounded. Room/DataStore hold only URLs,
  titles and preferences; URLs are stripped of fragments and credential-like query parameters
  (`code`, `token`, `access_token`, `state`, `sig`, …) before they are saved to history or tabs.
- **Private tabs** use a separate WebView profile (`androidx.webkit` multi-profile API) and are offered
  only when the installed WebView supports it. Otherwise the option is hidden and explained.
- **Audio focus** is left to WebView/Chromium; the app only toggles `FLAG_KEEP_SCREEN_ON` during playback
  and pauses media when the app is backgrounded (unless in PiP).
- **Backups** are disabled (`allowBackup=false`, data extraction rules exclude everything).

## WebView vs Chrome

The app renders pages with the device's **Android System WebView** (updated via Play Store / the TV
vendor). Settings → *About & compatibility* shows the installed version. WebView is Chromium, but it is
not Chrome: it lacks some Chrome features (extensions, some Payment/WebAuthn/passkey flows, Chrome
sign-in, some media and codec paths), sites may detect it as a WebView, and DRM (Widevine) behaviour
depends on the device's DRM level and the site's policy. Parity with Chrome on a PC or phone is
therefore **not guaranteed**: some services may refuse to play, limit quality, or block sign-in inside
WebViews. Use *Site settings → Open in another browser* for those sites. The app does not and will not
bypass DRM, geo or other platform restrictions. Ad and tracker blocking is a user-requested,
user-toggleable feature (Settings → Security & Ad Blocker).

## Test results

Device: Xiaomi Mi TV (MiTV-MOOQ1), Android 10 (API 29), 1.8 GB RAM, Android System WebView
159.0.8154.107, Widevine L1. All results below were observed on this device; screenshots are in
`docs/screenshots/`.

Automated (executed):

- JVM unit tests: 18 passed, 0 failed (`UrlUtilsTest` 12, `TabManagerTest` 4, `UserAgentsTest` 2).
- Instrumentation tests on the TV: 5 passed (`DaoTest` ×4 on in-memory Room, `MainActivityLaunchTest`).
- `lintDebug`: 0 errors; remaining warnings are dependency-update notices, `RequiresFeature` on
  WebView feature calls that are guarded through `WebCapabilities`, the cleartext base config
  (intentional for a browser), a large banner vector and a PiP auto-enter suggestion.

Manual (on the TV):

| Area | Result |
| --- | --- |
| Launcher entry, start page at 1080p, D-pad focus | Pass (01, 02) |
| Kick: home, channel page, live stream playback | Pass (03–05, 14, 27) |
| Spatial D-pad navigation inside pages (focus outline) | Pass on Kick, hls.js demo, dash.js sample (05, 30, 34a) |
| Pointer mode: hover shows player controls, click, edge scrolling | Pass on Kick (09, 10, 18–20) |
| HTML5 fullscreen enter, Back exits | Pass on Kick (11, 21–23) |
| Media keys (Play/Pause, Pause, FF, Play) | Pass on Kick and hls.js demo (31, 32) |
| Twitch: browse page and live channel with chat | Pass; playback needed one Play press, did not autoplay (28, 35) |
| HLS via MSE (hls.js demo) | Pass, plays with seeking (30–32) |
| Widevine DRM (dash.js Widevine sample) | Pass, license acquired and video plays (33). The DRM permission dialog was **not** triggered: WebView only requests it when a site needs a device identifier, so the dialog is untested |
| Session/tab restore after process death and reinstall | Pass (06, 24) |
| Keep screen on during playback; pause on background | Pass (wake lock observed via `dumpsys power`) |
| Expired certificate (expired.badssl.com) | Pass: page blocked, no proceed option, warning icon (36) |
| Back chain from error page → start page → exit | Pass (37, 38) |
| Tab switcher with 4–5 tabs, switching back to a background tab | Pass (34, 35) |
| Settings, About & compatibility, Site settings | Pass (39–41) |
| Open in another browser (chooser excludes this app) | Pass (42) |
| Storage audit | Pass: cookies only in `app_webview/Default/Cookies`; `browser.db` has URLs/titles only; DataStore has preferences only; no cookies/tokens in logcat |

Not tested / not verified:

- **Signing in** to Kick or Twitch and keeping the session after restart: needs your account. Sign in
  once on the site's page, force-stop the app (`adb shell am force-stop com.patilweb.tvstreambrowser`),
  relaunch, and check you are still signed in.
- Private tabs: unsupported by this TV's WebView (multi-profile not available), so not exercised.
- Picture-in-picture: this TV does not report the PiP feature; code path untested.
- YouTube, Vimeo, Dailymotion shortcuts: present but playback not tested.
- Pop-up sign-in flows (`window.open`) and `intent:` links: implemented, not exercised on device.
- File uploads and geolocation: intentionally unsupported/denied.

## Known limitations

- **Memory**: WebView runs in the app process on this TV, so a heavy page counts towards the app's
  memory (Kick ≈ 400–500 MB PSS). On a 1.8 GB TV, Android's low-memory killer has killed the app
  even in the foreground when the system was under memory pressure. Tabs are restored on relaunch.
  Live WebViews are capped at 2 on devices with < 3 GB RAM (3 otherwise); other tabs reload when
  selected.
- Media keys control `<video>` elements in the main document only; players inside cross-origin iframes
  receive the key as a normal key event, which may or may not work.
- *Clear site data* removes the site's storage and expires cookies that WebView exposes for the site's
  domains. `HttpOnly` cookies set on other paths may survive; *Clear all browsing data* removes
  everything.
- Autoplay depends on the site: Twitch, for example, waited for a Play press.
- Some sites detect WebView and limit features or quality; DRM services may require a higher
  security level or refuse WebView entirely.
