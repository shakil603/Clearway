# Verification — Clearway 1.3.3 (versionCode 12)

Every number here comes from commands run in the build sandbox on 2026-11-05.

1.3.3 corrects what 1.3.2 got wrong about history. Chrome saves browsing history, and the report
was about entries appearing that the user had not saved — not about history existing. So:

- history is **saved by default** again (Settings → Shield → Data can switch it off, and turning
  it off no longer deletes what you have),
- **“Jump back in” now lists recently closed tabs** (`Store.closedTabs()`), Chrome’s actual
  semantics, instead of the browsing-history list,
- **every entry is deletable on its own**: the X on a “Jump back in” row, the X on a history row,
  and press-and-hold on an address-bar suggestion → “Remove from history” / “Remove bookmark”,
- **noise is never recorded**: `/sorry/`, CAPTCHA, sign-in challenge, `about:`, `blob:`, `data:`,
  local files — and incognito tab closures leave nothing behind.

The 1.3.2 fixes stay: the “Search by image” dialog renders its options as real rows (they were
invisible when a message and an items list shared one dialog), and a picked photo only answers an
image request on the site it was chosen for.

## Delivered artefacts

| File | Size (bytes) | SHA-256 |
|---|---|---|
| `Clearway-1.3.3.apk` | 9,064,518 | `74960bd5503c058e262c054c7c5eb56456d7633138411e4127ca5899c54f512d` |
| `Clearway-source.zip` | 287 entries, buildable | its SHA-256 is in `SHA256SUMS.txt` — a file cannot contain its own hash, so the size is not quoted here |

## APK identity and signing

```
package: app.clearway.shield   versionName 1.3.3   versionCode 12
minSdkVersion 26   targetSdkVersion 35   compileSdk 35
zipalign -c -p 4 : OK (no output = aligned)
Signer #1 certificate DN: CN=Clearway Shield Local Build, O=Clearway, C=BD
Signer #1 certificate SHA-256 digest: 419e7b080874d11d2e581dfba3c4a2619e375d29645c25f644718f0ba969d9b0
Signer #1 certificate SHA-1 digest: 520f7b1bd976ff4ff0c74bd8ffce89b7e8a76286
Signer #1 certificate MD5 digest: 0c55b46828df8f8f7a4c957729ade895
```

The signing certificate digest is unchanged since 1.0.1, so 1.3.3 installs over 1.3.1/1.3.2 and keeps
bookmarks, shortcuts and history.

## Unit / Robolectric tests

**88 tests, 0 failures, 0 errors, 1 skipped** across 16 classes (16.6 s). The one skipped case is
`ChromeParityTest`, a device-only assertion about the framework `WebViewTransport` that
Robolectric cannot construct.

| Class | Tests | Failures | Errors | Skipped |
|---|---|---|---|---|
| `CoreTest` | 8 | 0 | 0 | 0 |
| `FilterListsTest` | 5 | 0 | 0 | 0 |
| `HistoryFlowTest` | 1 | 0 | 0 | 0 |
| `PolicyTest` | 5 | 0 | 0 | 0 |
| `SearchDiagnosticTest` | 1 | 0 | 0 | 0 |
| `PrivacyConsentTest` | 9 | 0 | 0 | 0 |
| `SearchEnginesTest` | 5 | 0 | 0 | 0 |
| `ChromeParityTest` | 8 | 0 | 0 | 1 |
| `HistoryParityTest` | 11 | 0 | 0 | 0 |
| `ImageSearchChooserTest` | 8 | 0 | 0 | 0 |
| `ImageSearchPolicyTest` | 6 | 0 | 0 | 0 |
| `NoPageOverlayTest` | 5 | 0 | 0 | 0 |
| `RenderTest` | 1 | 0 | 0 | 0 |
| `SearchEngineBugTest` | 4 | 0 | 0 | 0 |
| `ShellTest` | 2 | 0 | 0 | 0 |
| `UploadAndSaveTest` | 9 | 0 | 0 | 0 |

New or rewritten for this release:

- `ui/HistoryParityTest` (10) — visited pages alone never fill “Jump back in”; a closed tab does; each
  row has its own X and tapping a row reopens the page; press-and-hold on a suggestion offers only what
  applies; removing one entry leaves bookmarks and other rows alone; history is saved by default;
  switching it off keeps what was already saved.
- `data/PrivacyConsentTest` (9) — the Store is fail-closed until handed the preference; noise URLs are
  never recorded; deleting one row leaves the others; closed-tab rows are capped at 25, de-duplicated
  per page and dismissible; `hasHistory` matches the page, not the query string.
- `HistoryFlowTest` (1) — only a normal-tab closure while recording is on may add a row.
- Kept from 1.3.2: `ui/ImageSearchChooserTest` (8) and `ui/UploadAndSaveTest` (9).

## Proof that these tests fail without the fix

`HomePage.jumpBackCard` was switched back to its 1.3.2 source (`store().history()` instead of
`store().closedTabs()`) in the same tree and only the history classes were run:
**`21 tests completed, 3 failed`**. Restoring the fix gives the full suite green again.

| Failing test without the fix | What it caught |
|---|---|
| `HistoryParityTest.visitedPagesAloneNeverCreateTheCard` | history rows were listed as “Jump back in” — the reported “saves things I never saved” |
| `HistoryParityTest.closingATabIsWhatPutsARowInTheCard` | closing a tab produced no row, so the card was not Chrome’s card at all |
| `HistoryParityTest.everyRowCanBeThrownAwayOnItsOwn` | rows had no remove button, so the only escape was switching history off |

1.3.2’s own falsification run for the chooser (message+items instead of rows) had reported
`16 tests completed, 5 failed`, including `the photo picker must be reachable, got: []`.

## Buildable-source proof

The delivered zip was extracted into a clean directory, `local.properties` and `signing.properties`
written, then built there:

- `:app:assembleDebug` → BUILD SUCCESSFUL (extracted to a clean directory, then built there), `app-debug.apk` 10,806,317 bytes
- `:app:testDebugUnitTest` → 16 classes, 88 tests, 0 failures, 0 errors, 1 skipped

## Android lint

`:app:lintDebug` → **0 errors, 14 warnings**. Warning ids: `DataExtractionRules`, `GradleDependency`, `InsecureBaseConfiguration`, `ObsoleteSdkInt`, `RequiresFeature`, `VectorPath`.
Accepted as-is: `GradleDependency` (pinned versions), `VectorPath`, `ObsoleteSdkInt`,
`RequiresFeature` (WebView is a shared library, not a hardware feature), `DataExtractionRules`
and `InsecureBaseConfiguration` (no cloud transfer exists and `android:allowBackup="false"`).

## Blocking payload shipped in this APK (unchanged from 1.3.1)

- network rules **127,330**, cosmetic rules **47,980**, scriptlets **8,920** (93 functions)
- compiled from 219,737 input lines: 189,502 parsed, 29,691 exact duplicates dropped, 1,958 rules with
  unsupported options refused rather than broadened, 32 removed by `$badfilter`
- dropped by option: Stealth 1180, app 645, Network 70, JsonPrune 29, Method 15, Extension 12, Hls 6, Header 1

## Not verified here (no device or emulator exists in this sandbox)

- whether the system photo picker appears on your OEM skin, and whether a site accepts the
  `content://` URI handed to `onReceiveValue`
- how each image service behaves after its own redirects
- the look of the new “Jump back in” X button in the OEM-rendered dialog/ripple styling
- real-world startup cost of the rule payload on low-RAM phones

Everything else above is reproducible from `Clearway-source.zip` with the commands in `BUILDING.md`.
