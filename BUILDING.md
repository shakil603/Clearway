# Building Clearway Shield

## Requirements

- JDK 17
- Android SDK: platform 35, build-tools 35.0.0
- Node.js 20+ (only to regenerate the compiled rule payload)
- Gradle 8.11.1 (wrapper included)

## Regenerate rules (optional)

The repository already contains the compiled assets under
`app/src/main/assets/rules/`. To rebuild them from the pinned upstream filters:

```bash
cd tools
npm ci
UPSTREAM_DIR=../upstream node compile-rules.mjs
```

The compiled rule payload is already bundled, so `upstream/` is not required
to build the APK. To regenerate rules, re-download the pinned sources listed in
`UPSTREAM.md` into `upstream/`. `tools/package-lock.json` pins the AdGuard
TSUrlFilter and Scriptlets versions.

The compiler is strict about options: a rule that uses a modifier this engine cannot honour
(`$app`, `$stealth`, `$csp`, `$replace`, header/`$removeparam` work, …) is **dropped**, never
compiled with the option removed — stripping an option widens a rule, which for an allowlist rule
would switch blocking off entirely. Cross-list duplicates are dropped by exact rule text, so
shipping EasyList on top of AdGuard Base costs storage only once. Per-list rule counts, versions,
sha256 and the default on/off state land in `app/src/main/assets/rules/manifest.json`, which is
what the Filter lists screen renders (no hard-coded names).

## Build APK

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

For a signed local release, create `signing.properties` in the project root:

```properties
storeFile=/absolute/path/release.p12
storePassword=...
keyAlias=clearway-shield
keyPassword=...
```

Then run `:app:assembleRelease`. Without `signing.properties`, the release
variant is unsigned.

## Verify

```bash
$ANDROID_HOME/build-tools/35.0.0/apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
$ANDROID_HOME/build-tools/35.0.0/zipalign -c -p 4 app/build/outputs/apk/release/app-release.apk
```
