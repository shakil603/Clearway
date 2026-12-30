# Secure-site compatibility

Clearway renders pages with Android System WebView. WebView is not full Chrome.
Some sites require features that an embedded WebView cannot provide, regardless of
user-agent string.

## What Clearway 1.2.0 does

1. **Per-site compatibility mode** (Settings → Site compatibility, or the error
   page). For the selected host it disables Shield, uses a Chrome-style mobile
   user agent without the WebView `wv` token, and allows JavaScript and third-party
   cookies for that site. This fixes user-agent sniffing and over-blocking.
2. **Chrome handoff via Custom Tabs** (Menu → Open in Chrome, the compatibility
   page, or the error page). Opens the URL in Chrome if installed, otherwise the
   default Custom Tabs browser. The page then runs in a real browser with its
   passkey, DRM, payment and attestation support.
3. **Always open this site in Chrome** — a per-site toggle for known Chrome-only
   sites. Future navigations to that host hand off automatically.
4. **Client certificates (mTLS)** — when a site requests a client certificate,
   Clearway opens the Android KeyChain certificate picker.
5. **HTTP authentication** — Basic/Digest auth prompts are shown instead of
   silently failing.
6. **Manual "Page tools" screen** (Menu → Page tools) — reload, try compatibility
   mode, try another search engine, or open in Chrome.

## Page loading is never intercepted (1.2.1)

Clearway 1.2.0 briefly replaced/covered the page on any main-frame error or HTTP
4xx/5xx response. That broke platforms which deliberately answer with 403/503 plus
a JavaScript challenge or redirect — the challenge never got to run, so the site
appeared to "only work in Chrome". 1.2.1 removes that behaviour entirely and
restores the 1.1.0 load path:

- `onReceivedHttpError` is no longer overridden. Error-status responses render
  normally so challenge and redirect pages can complete.
- `onReceivedError` only records state; it never substitutes or covers the page.
- WebSettings (user agent, JavaScript, cookies) are no longer mutated from
  `onPageStarted`, and are only written when the value actually changes.
- TLS errors are still cancelled — security is unchanged.

`NoPageOverlayTest` guards all of the above so the regression cannot return.

## What still needs Chrome

- **Passkeys / WebAuthn for arbitrary sites.** Embedded WebView WebAuthn requires
  app–site association (Digital Asset Links) and credential-provider approval.
  Clearway cannot mint that trust for every website. Use the Chrome handoff.
- **Widevine DRM / protected streaming.** Not available in WebView.
- **Play Integrity / enterprise attestation.** May reject embedded browsers.
- **Chrome-only APIs and extensions.** WebUSB, WebBluetooth, WebSerial, WebHID,
  Chrome extensions, some Payment Request flows.

## Security boundaries

- Compatibility mode never bypasses TLS certificate errors. `onReceivedSslError`
  always cancels.
- Clearway does not install a CA certificate and does not intercept HTTPS.
- Chrome handoff leaves Clearway. The external browser's cookies, history and
  sign-in state apply. Clearway incognito does not extend to it; the app warns
  before handing off from an incognito tab.
- "Open in Chrome" is a real browser handoff, not a claim that Clearway itself is
  Chrome or has Chrome's security surface.

## Default user agent (1.3.1 — unchanged in 1.3.3)

Every tab now sends a Chrome-like mobile UA: the Android WebView `; wv` marker and the
`Version/4.0` token are stripped by `BrowserTab.chromeMobileUa()`. Sites that gate features on
"wv" (or that hand the token to Cloudflare as a bot signal) stopped treating Clearway as a
WebView. Per-site compatibility mode no longer changes the UA — it forces JavaScript and
third-party cookies on, which is what those sites actually needed. "Desktop site" still swaps in
a desktop Chrome UA.
