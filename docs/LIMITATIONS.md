# Limitations and threat model

## Engine

Clearway uses Android System WebView, not a bundled Chromium engine. Page
rendering, JavaScript performance and web-platform features are whatever the
installed WebView provides. It is not Chrome and cannot match Chrome feature for
feature (no Google account sync, no built-in translate, no extensions, no casting,
no password manager sync).

## What it can do

- Block many ad/tracker requests using AdGuard + uBO rules.
- Hide ad containers with cosmetic CSS and run AdGuard scriptlets.
- Inject AdGuard Popup Blocker at document start to verify real user input.
- Block automatic pop-ups and (optionally) automatic cross-site redirects.
- Keep bookmarks, pinned shortcuts, downloads and browsing history locally — the same way Chrome
  does, on by default, with per-entry and bulk deletion, and a switch to stop recording entirely.
  Nothing of it is uploaded anywhere.

## What it cannot do

- Filter Chrome, other browsers, other apps' WebViews or native app traffic.
- Act as a VPN or route device traffic.
- Decrypt TLS. First-party ads, server-side ad insertion and obfuscated scripts
  may survive.
- Guarantee that every pop-under or redirect is blocked.

## Known approximations

- WebView does not expose the exact initiator resource type; `$script`, `$image`,
  `$xhr` etc. are inferred from URL extension and Accept headers.
- Dropped rule classes: `$replace`, `$csp`, `$removeparam`, `$removeheader`,
  `$jsonprune`, `$hls`, `$permissions`, `$urltransform`, HTML filtering, arbitrary
  JS injection, trusted scriptlets, procedural cosmetic selectors.
- Popup Blocker upstream exclusions (Google/Facebook/LinkedIn etc.) are honoured.
- Incognito: WebView has one cookie jar per process. Incognito tabs keep no
  history and use non-persistent storage where WebView allows, and cookies for
  hosts opened in incognito are restored to their previous state when the last
  incognito tab closes. This is best effort, not full profile isolation.
- Tab groups are named labels stored per tab for the current session.
- Filter lists are a snapshot; new ad domains need an updated APK.
- Cleartext HTTP is allowed so plain-HTTP sites still load; "Always use secure
  connections" upgrades navigations to HTTPS.

## Security posture

- No telemetry, analytics, account or remote sync.
- Search suggestions are off by default; when enabled, typed text is sent to the
  selected search engine.
- No file/content URL access from web content, no mixed content.
- The JS bridge is narrow, randomly named and deleted from `window` before page
  scripts run.
- No device-admin, accessibility or overlay permissions.

## Rules that are refused rather than weakened

A filter rule that uses an option this engine cannot honour is **dropped at build time**, never
compiled with the option removed. Stripping an option makes a rule broader than its author
intended, and for exception rules that is fatal: in 1.2.3 and earlier, four app-scoped allow
rules (`@@*$app=com.kakao.talk,stealth=dpi` and siblings) were reduced to "allow every request at
highest priority" and silently disabled every blocking rule in the payload. Two guards exist now:

- `tools/compile-rules.mjs` refuses any rule carrying `Stealth`, `Extension`, `Csp`, `Replace`,
  `Cookie`, `RemoveParam`, `RemoveHeader`, `JsonPrune`, `Hls`, `Network`, `Client`, `DnsRewrite`,
  `DnsType`, `Ctag`, `Method`, `Permissions`, `Header`, `Urltransform` or `$app=` (1,958 rules in
  the 1.3.0 payload: `$stealth` 1,180, `$app` 645, `$network` 70, the rest under 30 each).
- `FilterEngine.isUniversalAllow` refuses to load an exception rule that has no host, no path,
  no request type and no document scoping, so a future list update cannot repeat that failure.

Other known gaps, all deliberate: procedural/extended-CSS selectors (`:has-text`, `:upward`,
`:xpath`) are not evaluated, `trusted-*` scriptlets and arbitrary JS injection are not run, HTML
filtering (`$replace`) is not implemented, and anti-adblock *repair* is limited to the scriptlets
AdGuard's own library provides. Rules using those constructs are dropped, so a site that relies
on one may show an ad that a full AdGuard build would catch.

AdGuard's `||domain.` idiom ("any TLD", e.g. `||adservice.google.`) is supported since 1.3.0:
the hostname is matched as a prefix and such rules are indexed in the generic bucket, because a
prefix anchor has no single host key to index under.
