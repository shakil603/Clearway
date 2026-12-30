# Clearway 1.3.3

Clearway is an open-source Android browser with a Chrome-style interface and local
ad/popup blocking. It renders pages with Android System WebView; it is **not** a
Chromium fork and is not affiliated with Google or Chrome.

## Interface

- Light Chrome-style new tab page: wordmark, rounded search pill, shortcut card,
  "Jump back in" card, shield status card
- Toolbar with home button, rounded address pill, tab counter and overflow menu
- Full-screen address entry with bookmark and history rows, optional search suggestions, and
  press-and-hold on any row to remove that one suggestion
- Search engine picker: open-source metasearch engines, privacy engines, mainstream
  engines, per-engine connection test, self-hosted instance overrides and a custom
  `%s` URL template
- Site compatibility page: per-site compatibility mode, Chrome handoff via Custom
  Tabs, and clear explanations of WebView limits (passkeys, DRM, attestation)
- Manual "Page tools" screen (Menu → Page tools) with reload, try another engine,
  compatibility mode and Chrome handoff. Never shown automatically over a page.
- Client-certificate (mTLS) picker and HTTP authentication prompt
- Two-column tab grid with thumbnails, incognito mode and per-tab close
- Rounded overflow menu with quick action row (forward, bookmark, downloads, info, reload)
- Settings, Shield, Site settings, App permissions, Notifications, Theme, Search
  engine, Accessibility, Languages, History, Bookmarks, Recent tabs, Downloads,
  Delete browsing data and About screens
- Light, dark and system themes

## History, the way Chrome does it (1.3.3)

- Browsing history is **saved by default**, like Chrome: the pages you visit and the searches you
  run feed the address bar suggestions and the History screen.
- **"Jump back in" lists tabs you closed** — not a list of everything you visited, which is what
  made it look like the app was saving things behind your back. Each row has its own X, and the card
  has "Clear all".
- **Anything can be deleted one item at a time**: the X on a history row, the X on a
  "Jump back in" row, or press and hold a suggestion in the address bar →
  "Remove from history" / "Remove bookmark". Deleting one never touches the others.
- **Noise is never recorded**: Google's `/sorry/` challenge, CAPTCHA and sign-in-challenge
  redirects, `about:`, `blob:`, `data:` and local files. Those are not pages you chose.
- Incognito tabs leave no history, no "Jump back in" row and no suggestion.
- Settings → Shield → Data → "Save browsing history" still exists if you want recording off;
  turning it off stops new entries and keeps what you already have until you delete it.

## Features

- Tabs, incognito tabs, session restore, tab groups (named)
- Bookmarks, history with search and per-item delete, pinned shortcuts
- Downloads: HTTP/HTTPS via DownloadManager, plus blob: and data: files
- Find in page, desktop/mobile site toggle, share, voice search, file upload,
  fullscreen video, zoom and text scaling
- Per-site and per-capability permission prompts (camera, microphone, location)
- Notification categories matching the system settings screen

## Blocking

- **Chrome-like page behaviour**: Chrome UA without the WebView marker, real tabs for
  `target=_blank` / `window.open`, `window.close()` honoured, geolocation asked instead of refused
- **Per-list control**: 10 compiled sources, each toggled live in Settings → Filter lists
  (rules are skipped at match time, so switching costs no re-parse)
- **AdGuard open-source components**: `@adguard/tsurlfilter` (build-time rule
  compiler), `@adguard/scriptlets`, AdGuard Popup Blocker userscript, AdGuard
  Base/Mobile/Popups filters
- **EasyList and EasyPrivacy** (`easylist.to`, dual GPL-3.0+/CC-BY-SA-3.0+ — we take the GPL leg)
- **uBlock Origin filter lists** (`uBlockOrigin/uAssets`: filters, Mobile, Badware risks,
  Unbreak, Privacy — each one can be switched on or off in Settings → Filter lists)
- Mozilla Public Suffix List for same-site checks

This is not the proprietary AdGuard for Android app. No VPN, no CA certificate,
no TLS interception, no filtering of other apps.

## Build

See `BUILDING.md`. JDK 17, Android SDK 35, Gradle 8.11.1.

```bash
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

`RenderTest` and `ShellTest` run the real UI under Robolectric and write PNGs to
`app/ui-renders/`, so layout changes can be reviewed without a device.
`SearchEngineBugTest` covers the radio-tap selection regression and legacy engine
migration. `SearchEnginesTest` validates the registry and custom URL templates.
`SearchDiagnosticTest` loads the real bundled filter lists and asserts that search
engine navigations are not blocked.

See `SEARCH_ENGINES.md`, `COMPATIBILITY.md` and `LIMITATIONS.md`.

## Licence

GPL-3.0. Bundled components keep their own licences; see `THIRD_PARTY.md`.
Chrome is a trademark of Google LLC. This project is independent.

## Image search (camera button)

The camera button in the search box never opens a website by itself. It lists choices,
and the service used is the one you select in Settings → Search engine → Image search.
If your engine has no image search (most open-source ones do not), Clearway says so
instead of quietly sending you to Google.
