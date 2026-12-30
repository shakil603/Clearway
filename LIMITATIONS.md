# Limitations

- **Not Chrome / not a Chromium fork.** Clearway is a WebView browser. It cannot
  provide every Chrome feature (arbitrary-site passkeys, Widevine DRM, Chrome
  extensions, some attestation and hardware APIs). Use the Chrome handoff.
- **Browser-only.** Shield filters pages inside Clearway. It is not a VPN and does
  not filter other apps. DNS/VPN blocking cannot stop in-page popup scripts.
- **No physical-device run.** Verification is JVM/Robolectric tests, Android lint,
  signature and alignment checks, and UI renders. Real WebView rendering,
  scrolling feel and OEM behaviour are unverified.
- **Filter subset.** The compiler deliberately drops AdGuard #3 Tracking, unsafe
  advanced modifiers except `$redirect`, procedural/extended CSS, `trusted-*`,
  JS-injection and HTML-filtering rules. WebView resource type is inferred from
  extension/Accept. Popup blocking uses `onCreateWindow`. Document-start injection
  needs a modern WebView.
- **Uploading a photo still goes through the site's own file button.** A WebView cannot write
  into another site's `<input type=file>`, so Clearway cannot prefill it. What it does instead:
  the camera button's "Choose a photo from this phone" opens the system picker first, then opens
  your image-search site, and the photo answers the first request that site makes for an image.
  If you navigate away or the site asks for something else, the photo is discarded.
- **"Jump back in" is recently closed tabs, not browsing history** — matching Chrome. If you never
  close a tab, that card stays empty even though history is being saved; the History screen and the
  address bar are where those entries appear.
- **Search instances are external. Public metasearch instances rate-limit or go
  offline. Self-hosted templates need your own server. Reachability was checked at
  build time from the sandbox, not from your device/network.
- **Incognito is best-effort.** Cookie restore on closing incognito tabs depends on
  WebView behaviour. Chrome handoff is not incognito.
- **No claim of blocking every ad.** First-party ads, server-side ads and new
  pop-under techniques may evade the bundled snapshot.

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

## Chrome parity: what is still different

These are WebView limits or deliberate choices, not oversights:

- **Incognito has no DOM storage.** `localStorage`/`WebStorage` is switched off for incognito
  tabs because WebView exposes one storage area per app, not per tab — enabling it would let an
  incognito page write data that outlives the session. Sites that require local storage to boot
  (some web apps, some sign-in flows) therefore work worse in incognito than in a normal tab.
  Chrome's guest mode has its own profile; we cannot fork one inside one app.
- **Passkeys / WebAuthn, and hardware-backed TLS client certs** stay unavailable in-page. The
  platform only grants those to a privileged browser. "Open in Chrome" (Custom Tabs) remains the
  route, and it shares the browser's cookie jar for that session.
- **Full Chromium behaviour is not reproducible**: no extension APIs, no service-worker-driven
  push, and `document.pictureInPicture` depends on the installed System WebView version.
- The `window.open` transport wiring itself is framework-internal (`WebView.WebViewTransport`
  refuses a WebView it does not own), so `ChromeParityTest.newWindowBecomesARealTab` skips under
  Robolectric. Everything around it — asking the host for a tab, refusing to leak a blank tab,
  closing on `window.close()`, keeping automatic popups blocked — is asserted.

## Regression history

- **1.2.0 → 1.2.1:** the automatic error overlay and mid-load WebSettings mutation
  introduced in 1.2.0 broke sites that use error-status JS challenges/redirects.
  Both were removed; page loading matches 1.1.0 again. Covered by `NoPageOverlayTest`.

- **1.2.1 → 1.2.2:** uploads, in-page `blob:` navigation and saved-site records fixed
  (see `VERIFICATION.md`). Content URIs are readable by the WebView again, which is
  what file uploads need; absolute `file://` access remains disabled.

- **1.2.2 → 1.2.3:** the camera button used to hard-code `https://lens.google.com/`,
  ignoring the selected search engine and navigating without being asked. It is now an
  explicit chooser bound to the engine you pick; engines without image search get no
  image search. Guarded by `ImageSearchPolicyTest`.

- **1.2.3 → 1.3.0:** blocking was disabled by four app-scoped allowlist rules (see above); they are
  refused at compile time now and the engine refuses any unconditional allow rule. EasyList and
  EasyPrivacy were added as first-class sources with cross-list de-duplication, and every list can be
  switched individually in Settings → Filter lists. `FilterEngine` also switched to a streaming JSON
  reader, which is what kept the larger payload loadable in tests (and cheap at startup).

- **1.3.0 → 1.3.1:** the browser did not behave like Chrome in four places, all of them now
  covered by `ChromeParityTest`: the default user agent advertised `; wv` (sites served a
  crippled variant or refused service), `window.open` / `target=_blank` got a throwaway WebView
  instead of a real tab (so sign-in and payment popups that write into their own window did
  nothing), `window.close()` was ignored (the popup tab lingered blank), and geolocation was
  hard-disabled, which made the permission prompt dead code. Cookies are also flushed on pause,
  so a process kill no longer logs you out.

- **1.3.2 → 1.3.3 (history):** 1.3.2 read "Jump back in is saving things I never saved" as "stop
  saving", made history opt-in and deleted the rows older builds had written. That was the wrong
  fix — Chrome saves history, and the user ended up with no history at all. 1.3.3 restores
  saving-by-default and fixes the two actual faults: the card now lists **recently closed tabs**
  (Chrome's real semantics) instead of browsing history, noise URLs (challenge, CAPTCHA, `about:`,
  `blob:`, `data:`, local files) are never recorded, and every entry — history row, "Jump back in"
  row, address-bar suggestion — can be deleted on its own. `HistoryParityTest` and
  `PrivacyConsentTest` cover all of it.
