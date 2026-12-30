# Privacy

Clearway Shield processes browsing data on the device.

- No analytics SDK, crash reporter, advertising ID, or remote configuration.
- No account, no cloud sync, no telemetry endpoint.
- Blocklists, scriptlets and the Popup Blocker userscript are bundled in the APK.
  The app does not download executable code at runtime.
- **Browsing history is kept on the device, on by default, as in Chrome.** It is never sent
  anywhere: no upload, no sync, no analytics. Every entry can be deleted individually (History
  screen, or press and hold a suggestion in the address bar) and all of it can be removed with
  Menu → Clear browsing data. Incognito tabs write nothing.
  Recording can be switched off in Settings → Shield → Data; that stops new entries and keeps
  existing ones until you delete them yourself.
  Challenge and interstitial URLs (`/sorry/`, CAPTCHA, sign-in challenge, `about:`, `blob:`,
  `data:`, local files) are never recorded, and neither are closed-tab rows from incognito tabs.
  Version 1.3.2 briefly made history opt-in and cleared what earlier versions had saved; 1.3.3
  restored the Chrome behaviour, so rows recorded up to 1.3.1 that survived that clear are still
  yours to delete.
- The photo picked for "Search by image" is held in memory only, for the one upload request of
  the site you chose, and is dropped after that. It is never copied into the app's storage.
- Typing in the address bar stores nothing: there is no query log, no "most likely URL" model and
  no autofill of previously typed text unless history is on.
- The blocked-request log is in memory only (max 500 entries) and is not persisted.
- Settings and the Popup Blocker allowlist/silenced list are stored in local
  SharedPreferences. History rows live in the same private store and are
  never sent anywhere; deleting them (per row, or Settings → Clear browsing data) is enough.
- Web pages are loaded directly from their origin over HTTPS. The app does not
  proxy traffic through a remote server and does not install a CA certificate.
- Android Safe Browsing may contact Google depending on the device WebView
  implementation and settings.

## Search and Chrome handoff

- Search queries are sent directly to the engine you select. Clearway does not
  proxy search traffic through its own server.
- Search suggestions are off by default. When enabled, the typed prefix is sent to
  the selected engine's suggestion endpoint (if it has one).
- "Test current engine" sends a fixed test query (`clearway test`) to the selected
  engine to check reachability.
- Self-hosted engine URLs and custom templates are stored locally.
- "Open in Chrome" hands the URL to Chrome (or the default Custom Tabs browser).
  That browser's own privacy policy, cookies, history and sign-in state apply.
  Clearway incognito does not extend to the external browser.
