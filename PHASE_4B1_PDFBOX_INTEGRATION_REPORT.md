# Phase 4B.1 — Safe PdfBox-Android Integration Report

**Status:** Complete & verified locally (disabled-by-default pilot; zero production tool migration; release APK unsigned locally due to missing `my-upload-key.jks`)  
**Feature Flag Default:** `PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED = false` (no UI toggle exposed)  
**Approved Pilot Operations:** `INSPECT_METADATA`, `EXTRACT_TEXT` only

---

## 1. Objective & Safety Boundaries

Phase 4B.1 introduces `com.tom-roush:pdfbox-android:2.0.27.0` (Apache-2.0) and pinned `org.bouncycastle:*-jdk15to18:1.87` (MIT / Bouncy Castle License) into `:app` behind an explicitly disabled production pilot seam while leaving all 17 existing user-facing tools unchanged on `iTextG 5.5.10` + `SpongyCastle 1.47.0.2` + `PdfRenderer`.

- **Default runtime behavior:** `PdfBoxProductionAdapter` is **never initialized** when `pdfBoxPilotEnabled == false`.
- **Zero silent fallback:** `ProductionPdfEngineRouter` returns failures with the originating `ProductionPdfBackend` ID rather than silently switching engines.
- **No QPDF / native additions:** Zero QPDF libraries, zero NDK code, and zero `:pdf-engine-prototype` dependency leakage into `:app`.
- **No production tool rewrites:** `PdfUtils.kt`, `ScannerPdfEngine.kt`, and all 12 tool screens remain untouched.

---

## 2. Dependency Graph, Version Pinning & Collision Audit

### 2.1 Changes in `gradle/libs.versions.toml` and `app/build.gradle.kts`
- Added to `:app` dependencies (matching version catalog aliases):
  - `com.tom-roush:pdfbox-android:2.0.27.0` (**Apache-2.0**)
  - `org.bouncycastle:bcprov-jdk15to18:1.87` (**MIT / Bouncy Castle License**)
  - `org.bouncycastle:bcpkix-jdk15to18:1.87` (**MIT / Bouncy Castle License**)
  - `org.bouncycastle:bcutil-jdk15to18:1.87` (**MIT / Bouncy Castle License**)
- Pinned via `configurations.all { resolutionStrategy.eachDependency { ... } }` in `app/build.gradle.kts` so `pdfbox-android`'s transitive `1.72` dependencies are overridden cleanly to **`1.87`**.
- `signingConfigs` and `buildTypes` were **not** modified.

### 2.2 Resolved Runtime Classpath Verification
- Command: `./gradlew :app:dependencies --configuration releaseRuntimeClasspath --no-daemon --quiet` and `debugRuntimeClasspath`
- **Exact unique resolved artifacts (excluding `(c)` constraints):** **`111`** on both `releaseRuntimeClasspath` and `debugRuntimeClasspath` (`+4` over the actual pre-4B.1 count of `107`; historical `THIRD_PARTY_NOTICES.md` previously listed `108` and has been corrected to **`111`** alongside `app/src/main/res/raw/third_party_notices.txt`).
- **Bouncy Castle resolved versions:**
  - `org.bouncycastle:bcprov-jdk15to18:1.87`
  - `org.bouncycastle:bcpkix-jdk15to18:1.87`
  - `org.bouncycastle:bcutil-jdk15to18:1.87`
  - Zero `1.72` artifacts remain on the classpath.
- **SpongyCastle resolved versions (preserved for iTextG):**
  - `com.madgag:sc-light-jdk15on:1.47.0.2`
  - `com.madgag:scpkix-jdk15on:1.47.0.2`
  - `com.madgag:scprov-jdk15on:1.47.0.2`
- **Exact class collisions (SpongyCastle vs Bouncy Castle):** **`0`** (`org.spongycastle.*` vs `org.bouncycastle.*` live in separate package namespaces).
- **Prototype / QPDF leakage:** **None** (`pdf-engine-prototype` and `qpdf` absent from both classpaths and APK).

### 2.3 Permissions & Manifest Integrity
Verified in `app/src/main/AndroidManifest.xml`, merged debug manifest, and merged release manifest:
- `android.permission.CAMERA` (existing PDF Scanner)
- `com.aistudio.flipp.zkxqpv.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (AndroidX internal)
- **Zero** `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, or `READ_MEDIA_*` permissions.

---

## 3. Production Pilot Architecture (`com.example.pdfengine`)

Created under `app/src/main/java/com/example/pdfengine/`:

| File | Responsibility |
| :--- | :--- |
| `ProductionPdfContracts.kt` | Defines `ProductionPdfBackend` (`ITEXTG`, `PDFBOX_ANDROID`), `PilotPdfOperation` (`INSPECT_METADATA`, `EXTRACT_TEXT`), `PilotPasswordCredential` (volatile `CharArray`, zeroing `useChars`/`useUtf8Bytes`/`close`, redacted `toString()` = `"PilotPasswordCredential(***)"`), `PdfPageMetadata`, `PdfInspectionMetadata`, `ProductionPdfResult<T>` (`Success`, `Failure`, `UnsupportedOperation`), and `PilotPdfEngineAdapter`. |
| `PdfEnginePilotConfig.kt` | Defines `PdfEnginePilotFlags` (`DEFAULT_PDFBOX_PILOT_ENABLED = false`, `APPROVED_PHASE_4B1_OPERATIONS`, `PRODUCTION_DEFAULT`) and `PdfEnginePilotSelector`. |
| `ItextGProductionAdapter.kt` | Read-only `iTextG 5.5.10` wrapper implementing `PilotPdfEngineAdapter`, using `PdfErrorMapper` and propagating `CancellationException`. |
| `PdfBoxProductionAdapter.kt` | Lazy `PDFBoxResourceLoader.init()`, SAF `Uri` stream copy (16 KB buffer) into UUID-isolated scratch directories under `cacheDir/pdfbox_pilot/`, `MemoryUsageSetting.setupTempFileOnly().setTempDir(...)`, unconditional `opDir?.deleteRecursively()` in `finally`, zero `Security.removeProvider("BC")` calls, no password/URI/content logging, explicit `CancellationException` rethrow. |
| `ProductionPdfEngineRouter.kt` | Enforces `PdfEnginePilotFlags`, exposes `resolveBackend(...)`, performs zero silent fallback on failures, and provides `rejectUnsupportedOperation(operationName)` for all non-pilot operations. |

---

## 4. Security, R8/ProGuard & Licensing Compliance

### 4.1 Security Notes
- **Password handling:** `PilotPasswordCredential` zeros its own backing `CharArray` and ephemeral UTF-8 byte arrays on exit/close and redacts `toString()`. **Limitation noted:** `com.tom_roush.pdfbox.pdmodel.PDDocument.load(File, String, MemoryUsageSetting)` accepts only a JVM `String`, so `PdfBoxProductionAdapter.kt:137` creates a transient `String(pwChars)` during document open.
- **No `TrustAll` code in app:** Android Lint reports **`1` new warning** (`TrustAllX509TrustManager`) originating inside `org.bouncycastle:bcpkix-jdk15to18:1.87` (`checkServerTrusted` is empty in a PKIX utility class). Flipp has zero `INTERNET` permission, zero TLS clients, and zero references to Bouncy Castle TLS/PKIX trust managers; R8 strips unreachable classes in release builds. Documented as a tracked upstream dependency warning rather than suppressed blindly.
- **Global JCE safety:** Neither adapter calls `Security.removeProvider("BC")`.
- **Scratch cleanup:** Verified zero leftover directories under `cacheDir/pdfbox_pilot/` after both success and error runs.

### 4.2 R8 / ProGuard Verification
- `app/proguard-rules.pro` retains existing `-dontwarn com.itextpdf.license.LicenseKey` and adds documentation noting **no** blanket keeps for `com.tom_roush.pdfbox.**` or `org.bouncycastle.**`.
- Verified in `app/build/outputs/mapping/release/configuration.txt` (lines `494–502`): PdfBox-Android's consumer `proguard.txt` merged cleanly:
  - `-keep,allowobfuscation class * extends com.tom_roush.pdfbox.pdmodel.encryption.SecurityHandler { public <init>(...); }`
  - `-keep,allowobfuscation class com.tom_roush.pdfbox.pdmodel.documentinterchange.** { *; }`
- **`app/build/outputs/mapping/release/missing_rules.txt` was NOT generated** (zero missing R8 rules).
- Release minified DEX size: `app/build/intermediates/dex/release/minifyReleaseWithR8/classes.dex` = **`3,667,056` bytes (`3.50 MiB`)**.

### 4.3 Licensing & Notice Updates
- `THIRD_PARTY_NOTICES.md` — added `PdfBox-Android 2.0.27.0` (Apache-2.0) and `Bouncy Castle jdk15to18 1.87` (MIT / BC License), retained all `iTextG` and `SpongyCastle` notices, updated resolved count to **`111 Artifacts`**.
- `app/src/main/res/raw/third_party_notices.txt` — mirrored updates (count corrected to **`111 Artifacts`**).
- `app/src/main/java/com/example/screens/OpenSourceLicensesScreen.kt` — added `PdfBox-Android & Bouncy Castle (Pilot)` attribution card in Overview tab.

---

## 5. Verification Results

| Check | Command / Artifact | Result |
| :--- | :--- | :--- |
| Unit & Robolectric Suite | `./gradlew :app:testDebugUnitTest --no-daemon` | **PASS** — `40` suites, **`257` tests**, `0` failures, `0` errors, `0` skipped (`+1` suite / `+6` tests vs Phase 4A) |
| Post-Notice-Edit License Test | `./gradlew :app:testDebugUnitTest --tests com.example.OpenSourceLicensesTest --no-daemon` | **PASS** (verified after updating `third_party_notices.txt` count from `112` to `111`) |
| Prototype Isolation Suite | `pdf-engine-prototype/build/test-results/testDebugUnitTest/` | `7/7` passing (`HybridPrototypeComparisonTest`, timestamp `2026-12-19T13:24:50Z`, task `UP-TO-DATE`) |
| Debug APK Build | `./gradlew :app:assembleDebug --no-daemon` (`app/build/outputs/apk/debug/app-debug.apk`) | **PASS** — **`21,171,258` bytes** (`+5,676,959` bytes / `+5.41 MiB` vs Phase 4A `15,494,299` B) |
| APK Native / Asset Audit | `unzip -l app-debug.apk` | `683` total entries; `19` packaged `pdfbox` resource entries (`14` AFM, `3` glyphlist, `BidiMirroring.txt`, `LiberationSans-Regular.ttf`; AAR contains `125` `assets/` entries); `0` QPDF `.so`; `0` prototype classes; only existing `camera-core` & `graphics-path` `.so` across 4 ABIs |
| Lint Debug | `app/build/reports/lint-results-debug.xml` | **PASS** — `0` Fatal, `0` Error, **`62` Warnings** (`+1` vs Phase 4A: `TrustAllX509TrustManager` from `bcpkix-jdk15to18:1.87`) |
| Lint Release | `app/build/reports/lint-results-release.xml` | **PASS** — `0` Fatal, `0` Error, **`63` Warnings** (`+1` vs Phase 4A: same `TrustAllX509TrustManager`; `UnusedResources: 8` vs `7` in debug) |
| Release Build / R8 | `./gradlew :app:assembleRelease --no-daemon` | **49/50 tasks PASS** including `:app:checkReleaseDuplicateClasses`, `:app:mergeReleaseJavaResource`, `:app:minifyReleaseWithR8`, `:app:lintVitalRelease`, `:app:convertShrunkResourcesToBinaryRelease`, `:app:optimizeReleaseResources`, `:app:mergeReleaseComposeMapping`, `:app:compileReleaseArtProfile`. Failed **strictly** at `:app:packageRelease` because `/app/applet/my-upload-key.jks` is absent locally. |

---

## 6. Files Created & Modified in Phase 4B

**Created:**
- `app/src/main/java/com/example/pdfengine/ProductionPdfContracts.kt`
- `app/src/main/java/com/example/pdfengine/PdfEnginePilotConfig.kt`
- `app/src/main/java/com/example/pdfengine/ItextGProductionAdapter.kt`
- `app/src/main/java/com/example/pdfengine/PdfBoxProductionAdapter.kt`
- `app/src/main/java/com/example/pdfengine/ProductionPdfEngineRouter.kt`
- `app/src/test/java/com/example/Phase4BBaselineAndPilotTest.kt`
- `PHASE_4B_BASELINE_REPORT.md`
- `PHASE_4B1_PDFBOX_INTEGRATION_REPORT.md`

**Modified:**
- `gradle/libs.versions.toml`
- `app/build.gradle.kts`
- `app/proguard-rules.pro`
- `THIRD_PARTY_NOTICES.md`
- `app/src/main/res/raw/third_party_notices.txt`
- `app/src/main/java/com/example/screens/OpenSourceLicensesScreen.kt`
- `CHANGELOG.md`

---

## 7. Remaining Risks & Phase 4B.2 Readiness Recommendation

**Remaining Risks:**
1. **Debug APK growth (+5.41 MiB)** from PdfBox-Android + Bouncy Castle `1.87` alongside legacy iTextG + SpongyCastle `1.47.0.2`; release impact should be measured after signing in CI (`classes.dex` is `3.50 MiB`).
2. **Upstream `TrustAllX509TrustManager` lint warning** in `bcpkix-jdk15to18:1.87` (mitigated by zero network permissions and R8 shrinking, but worth monitoring across BC updates).
3. **`PDDocument.load` `String` password API** forces a transient JVM `String` copy during open.
4. **No physical-device ART runtime verification** of `PdfBoxProductionAdapter` memory paging, ANR safety, or R8-shrunk `SecurityHandler` reflection on encrypted PDFs.
5. **Release signing unavailable locally** (`my-upload-key.jks` absent); signed APK/AAB packaging must run in CI or with the release keystore.

**Recommendation for Phase 4B.2:** **GO (conditional on physical-device / CI smoke testing before defaulting on).** Phase 4B.1 establishes a clean, zero-collision, zero-regression, disabled-by-default integration seam with passing unit tests, R8 minification, and manifest/license verification. Before migrating any read-only screen or unlocking workflow (Phase 4B.2 / 4B.3), verify `PdfBoxProductionAdapter` on a real Android device or emulator against `V5/R5`, `V5/R6`, large 50+ page PDFs, and R8-shrunk release builds to confirm reflective `SecurityHandler` behavior under ART.
