# Flipp — Comprehensive Google Play Store Compliance & Release Readiness Audit

**Audit Date:** December 15, 2026  
**Target Package / Application ID:** `com.aistudio.flipp.zkxqpv` (Kotlin namespace: `com.example`)  
**Audited Version Defaults:** `versionCode = 1`, `versionName = "1.0.0-dev"` (`app/build.gradle.kts:38,52-53`; CI overrides via `vX.Y.Z` tag properties in `.github/workflows/release.yml`)  
**SDK Targets:** `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1`  
**Audit Mode:** Strictly Read-Only Static & Automated Verification Audit (zero source, Gradle, manifest, resource, test, or CI files modified)

---

## 1. Executive Verdict

### Overall Release Verdict: **NO-GO — HOLD FOR P0 REMEDIATION**

While Flipp's core privacy architecture is genuinely strong—declaring **zero network permissions (`INTERNET`)**, **zero ad/analytics/tracking SDKs**, **zero broad storage permissions**, SAF-only user document access, `android:allowBackup="false"`, and verified **16 KB (`0x4000`) ELF alignment** across all bundled native `.so` libraries—the current repository **cannot be submitted to the Google Play Store as-is** due to **blocking legal/licensing, policy/privacy disclosure contradictions, missing Play Console preview assets, and unverified release/regression-test failures**.

| Dimension | Status | Summary |
|---|---|---|
| **Google Play Legal & Open-Source Licensing** | **BLOCKER (P0)** | Bundles `com.itextpdf:itextg:5.5.10` (**GNU AGPLv3** strong copyleft) and `spongycastle:1.47.0.2` with zero `LICENSE` file, zero third-party license disclosures in-app or in repository, and no AGPLv3 source offer despite `ToolsFilesSettingsScreens.kt:1018` claiming `"Flipp is open source"`. Also carries known CVEs (`CVE-2017-9096` XXE on iText < 5.5.12). |
| **Privacy Policy & Store Listing Accuracy** | **BLOCKER (P0)** | `store-assets/privacy-policy.html:29` falsely claims `"The app's source manifest requests no permissions"`, directly contradicting `<uses-permission android:name="android.permission.CAMERA" />` in `AndroidManifest.xml:8`. `store-assets/full-description.txt:1,11` states `"16 tools"` (catalog has **17**, omitting **PDF Scanner**) and misdescribes watermarking (`image`-only claim vs PDF + image implementation). No in-app Privacy Policy link exists in Settings, and no Play-ready phone/tablet screenshots exist in `store-assets/`. |
| **Regression Suite & Release Binary Readiness** | **BLOCKER (P0)** | `EditPdfDragRegressionTest` and 4 tests in `FeatureScreensParityTest` failed with `androidx.test.espresso.AppNotIdleException` during Robolectric Compose runs (`Batch 2`); `:app:minifyReleaseWithR8` / release AAB runtime with `isMinifyEnabled = true` and `isShrinkResources = true` is unverified while `app/proguard-rules.pro` has zero keep rules for `com.itextpdf.**` / `org.spongycastle.**` and no local upload keystore exists. |
| **Privacy Architecture & Network Isolation** | **PASS** | `AndroidManifest.xml` and merged release manifest confirm zero `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_MEDIA_*`, or `MANAGE_EXTERNAL_STORAGE` permissions; zero HTTP/network SDKs in `releaseRuntimeClasspath`. |
| **16 KB Page Size & API 36 Compatibility** | **PASS (with caveats)** | All 6 native `.so` binaries (`arm64-v8a` & `x86_64`) have `PT_LOAD p_align = 0x4000` (16 KB). `MainActivity` enables edge-to-edge, though API 35/36 physical-device visual & gesture verification remains unexecuted. |
| **Runtime Stability & Edge Cases (17 Tools)** | **NEEDS P1 FIXES** | Plaintext PDF password stored in `rememberSaveable` (`UnlockPdfScreen.kt:111`), `TransactionTooLargeException` risk on large extracted/input text (`PdfToTextScreen.kt:71`, `TextToPdfScreen.kt:81`), Compose `MutableState` mutated on `Dispatchers.IO`, `PdfReader.unethicalreading = true` global mutation without reset, `SignPdfScreen` coordinate letterboxing mismatch + `inSampleSize = 8` thumbnail destruction, and `ScannerCameraView` permission state stale after returning from App Settings. |

---

## 2. Audit Scope, Methodology, Verification Environment, and Constraints

### 2.1 Scope Audited
- **Build, Packaging & CI:** `build.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `app/proguard-rules.pro`, `.github/workflows/release.yml`, `settings.gradle.kts`, `gradle.properties`.
- **Manifest, Rules & Resources:** `app/src/main/AndroidManifest.xml`, merged release manifest (`app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`), `res/xml/{file_paths,backup_rules,data_extraction_rules}.xml`, `res/values/{strings,colors,themes,ic_launcher_background}.xml`, `res/mipmap-*/*`, `res/font/*`, `res/drawable-nodpi/*`.
- **All Production Kotlin Sources (47 `.kt` files):** `MainActivity.kt`, `AppLogger.kt`, `ScratchFileManager.kt`, `ScratchArtifactState.kt`, `FileUtils.kt`, `ImageUtils.kt`, `PdfUtils.kt`, `EditPdfAnnotationGeometry.kt`, `EditPdfAnnotationViewModel.kt`, `UiComponents.kt`, all 19 files under `screens/`, all 13 files under `scanner/` and `scanner/ui/`, and all 7 files under `ui/components/` and `ui/theme/`.
- **Test Suites (33 unit/Robolectric/Roborazzi files + 1 androidTest):** `app/src/test/java/com/example/**` and `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt`.
- **Store Submission Assets & Prior Audit Notes:** All files in `store-assets/` and listing of `release-audit/`.

### 2.2 Methodology & Executed Checks (Read-Only)
1. **Static Code, Manifest & Policy Inspection:** Line-by-line review of manifest, Gradle build scripts, cryptographic/PDF/image pipelines, Compose state/threading, accessibility semantics, and store assets.
2. **Release Manifest & Dependency Graph Verification:**
   - Executed `./gradlew :app:processReleaseManifest` (**PASSED**).
   - Executed `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` (**PASSED** — confirmed exact transitive runtime graph).
3. **16 KB ELF Page-Size Binary Inspection:** Inspected `PT_LOAD` `p_align` ELF program headers via Python `struct` across all `.so` files in `app/build/intermediates/merged_native_libs/debug/mergeDebugNativeLibs/out/lib/`.
4. **Android Lint Verification:** Executed `./gradlew :app:lintDebug` (**BUILD SUCCESSFUL**; parsed `app/build/reports/lint-results-debug.html`: **0 Errors, 52 Warnings**).
5. **Partial Automated Unit/Robolectric Test Execution:**
   - **Batch 1 (`./gradlew :app:testDebugUnitTest` on 6 classes):** **PASSED** (39 tests, 0 failures, 0 errors, 49s).
   - **Batch 2 (`./gradlew :app:testDebugUnitTest` on 6 Compose/UI classes):** **FAILED / TIMED OUT** at 5m 59.995s (`DEADLINE_EXCEEDED`) after recording **5 `AppNotIdleException` failures** across `EditPdfDragRegressionTest` and `FeatureScreensParityTest`.
   - **Batch 3 (`PdfUtils*` + 2 scanner tests):** **TIMED OUT** (`504 DEADLINE_EXCEEDED`) in the cloud execution container.
   - **Batch 4 (4 geometry/state tests):** **TIMED OUT** (`504 DEADLINE_EXCEEDED`).
6. **Store Graphics Validation:** Verified pixel dimensions, bit depth, color type (alpha presence), and byte size of `store-assets/play-store-icon-512.png` and `store-assets/feature-graphic-1024x500.png` directly via PNG header parsing.

### 2.3 Constraints & Limitations
- No Android emulator, ADB, or physical API 26–36 device is available in this execution environment.
- No upload keystore (`my-upload-key.jks`) or `KEYSTORE_BASE64` secrets exist locally; release signing and R8-minified runtime behavior could not be executed on-device.
- Workspace contains no `.git` metadata (`git status` exit 128).
- Google Play Console web form state (Data Safety questionnaire, App Content declarations, hosted privacy policy HTTPS URL, Closed Testing 12-tester track if personal account) exists outside the repository and requires Play Console validation.

---

## 3. Release Blockers (P0) and Critical Policy/Technical Risks

### `FND-001` — Undeclared GNU AGPLv3 Copyleft License (`itextg:5.5.10`), Missing License Files & Known High-Severity CVEs
- **Severity:** `CRITICAL` (P0 Blocker) | **Confidence:** `Confirmed`
- **Location:** `gradle/libs.versions.toml:20-21`; `app/build.gradle.kts:117-119`; `app/src/main/java/com/example/screens/ToolsFilesSettingsScreens.kt:1018`; Repository root (absent `LICENSE` / `THIRD_PARTY_LICENSES` / in-app notices)
- **Observed Evidence:**
  - `app/build.gradle.kts:117` compiles `com.itextpdf:itextg:5.5.10`, an Android port of iText 5 distributed under **GNU Affero General Public License v3 (AGPLv3)** (requiring full corresponding source code disclosure under AGPLv3 for distributed binaries unless a commercial license was purchased).
  - `gradle/libs.versions.toml:20-21` also depends on `com.madgag:scprov-jdk15on:1.47.0.2` and `com.madgag:scpkix-jdk15on:1.47.0.2` (SpongyCastle, based on ~2012–2013 BouncyCastle 1.47, MIT license).
  - Repository root has **no `LICENSE`**, **`NOTICE`**, or **`THIRD_PARTY_LICENSES`** file, and Settings UI (`ToolsFilesSettingsScreens.kt:1018`) states `"Flipp is open source so you can verify every line of code."` with **no source repository URL, no copyright notice, and no license text**.
  - Known public vulnerabilities affect `itextg:5.5.10` (e.g., **CVE-2017-9096**, CVSS 8.8 High XXE in iText < 5.5.12 when parsing untrusted XML/XFA in PDFs) and legacy BouncyCastle 1.47 cryptographic/ASN.1 implementations.
- **Play / Legal Impact:** Violates AGPLv3 redistribution obligations and third-party attribution requirements (creating DMCA/copyright takedown risk on Google Play); makes an unsubstantiated `"open source"` claim in-app without any verifiable source link; exposes users parsing untrusted third-party PDFs to legacy parser/XXE CVEs (even offline).
- **Remediation Direction:** Either migrate PDF generation/manipulation to permissive-licensed alternatives (e.g., Android `PdfDocument`/`PdfRenderer` + Apache 2.0 PDFBox-Android or `pdfium` bindings) OR formally license Flipp under AGPLv3, bundle full `LICENSE` + third-party attribution notices (`OSS Licenses` screen in Settings), publish the complete source repository URL + written offer required by AGPLv3 §6, and mitigate/harden `PdfReader` parser usage against untrusted XFA/XML inputs.
- **Official References:** https://www.gnu.org/licenses/agpl-3.0.html | https://nvd.nist.gov/vuln/detail/CVE-2017-9096
- **Verification Status:** Verified in `gradle/libs.versions.toml`, `app/build.gradle.kts`, and directory inspection.

### `FND-002` — Privacy Policy Directly Contradicts `AndroidManifest.xml` (`CAMERA` Permission Denied in Text)
- **Severity:** `CRITICAL` (P0 Blocker) | **Confidence:** `Confirmed`
- **Location:** `store-assets/privacy-policy.html:29,43` vs `app/src/main/AndroidManifest.xml:5-8` and merged release manifest
- **Observed Evidence:**
  - `store-assets/privacy-policy.html:29` explicitly states: *"The app's source manifest requests no permissions. The merged release manifest includes an app-scoped signature permission contributed by AndroidX Core, but no INTERNET or broad storage permission."* It fails to mention camera access or scanned document images anywhere.
  - Meanwhile, `app/src/main/AndroidManifest.xml:8` declares `<uses-permission android:name="android.permission.CAMERA" />` and `<uses-feature android:name="android.hardware.camera" android:required="false" />` (and `ScannerCameraView.kt` captures camera photos into app cache).
  - Additionally, `store-assets/privacy-policy.html` exists only as a local HTML artifact (not yet an accessible public HTTPS URL), and **no link or viewer for the Privacy Policy exists anywhere inside Flipp's Settings screen** (`ToolsFilesSettingsScreens.kt:800-1022`).
- **Play Policy Impact:** Direct rejection under Google Play **User Data** & **Misleading Claims / Deceptive Behavior** policies (privacy policy must be hosted at an active, non-geofenced HTTPS URL, linked in both Play Console and ideally in-app, and must accurately disclose all requested dangerous permissions such as `CAMERA` and local photo capture handling).
- **Remediation Direction:** Rewrite `store-assets/privacy-policy.html` to accurately disclose the `CAMERA` permission (optional, used strictly on-device by PDF Scanner; images stay in local scratch cache until exported/discarded) and PDF Scanner's image/PDF processing; host `privacy-policy.html` at a permanent public `https://` URL; add a clear notice/URL reference in Settings (`ToolsFilesSettingsScreens.kt`) so users can locate the same policy URL.
- **Official Reference:** https://support.google.com/googleplay/android-developer/answer/10144311 (User Data Policy)
- **Verification Status:** Verified by inspecting `privacy-policy.html` and `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`.

### `FND-003` — Store Listing Description Misstates Tool Count (`"16 tools"`) and Omits PDF Scanner & PDF Watermarking
- **Severity:** `CRITICAL` (P0 Blocker) | **Confidence:** `Confirmed`
- **Location:** `store-assets/full-description.txt:1,11` vs `app/src/main/java/com/example/screens/FlippToolCatalog.kt:39,189-198,254-260` and `app/src/main/java/com/example/screens/AddWatermarkScreen.kt:174-176,256-310`
- **Observed Evidence:**
  - `FlippToolCatalog.allTools` exposes **17 tools** in the app (including `pdfScanner = "PDF Scanner"` at lines 189–198).
  - `store-assets/full-description.txt:1` states *"Flipp brings 16 tools for PDFs and images to one Android app"*, completely **omitting PDF Scanner** (and thus never explaining why `CAMERA` permission is declared).
  - Line 11 states *"Add text or image watermarks to images"*, omitting that `AddWatermarkScreen` supports **PDF text watermarking** (`PdfUtils.addWatermarkToPdf`) as well as image text/logo watermarking.
- **Play Policy Impact:** Store listing inaccuracy / Metadata mismatch under **Store Listing & Promotion / Misleading Claims** policies, and forces reviewers inspecting the `CAMERA` permission declaration to question why no camera/scanner feature is documented in the store listing.
- **Remediation Direction:** Update `store-assets/full-description.txt` to state 17 tools, describe **PDF Scanner** (including camera scanning with auto-edge detection + SAF import), and clarify both PDF and image watermarking capabilities without keyword stuffing or banned claims.
- **Official Reference:** https://support.google.com/googleplay/android-developer/answer/9898842 (Metadata Policy)
- **Verification Status:** Verified against `FlippToolCatalog.kt` and `full-description.txt`.

### `FND-004` — Missing Google Play Store Preview Screenshots (`store-assets/` Contains Zero Device Screenshots)
- **Severity:** `CRITICAL` (P0 Blocker) | **Confidence:** `Confirmed`
- **Location:** `store-assets/` (only 6 files: `play-store-icon-512.png`, `feature-graphic-1024x500.png`, `.svg`, `short-description.txt`, `full-description.txt`, `privacy-policy.html`)
- **Observed Evidence:**
  - No Android device screenshots exist under `store-assets/`. (The root `/Web Screenshots/` folder contains design/HTML parity captures, not Google Play Store listing screenshots framed/captured from the Android app.)
- **Play Policy Impact:** Google Play Console **physically blocks publishing** without at least **2 phone screenshots** (16:9 or 9:16 aspect ratio, minimum 320 px, max 3840 px, PNG or JPEG). If targeting large screens/tablets (`Flipp` implements `NavigationRail` at `maxWidth >= 600.dp`), high-quality 7-inch and 10-inch tablet screenshots are also strongly recommended for tablet Store discovery and Google Play feature eligibility.
- **Remediation Direction:** Capture at least 4–8 clean, high-resolution screenshots of the actual Android app (`Home`, `Tools`, `PDF Scanner`, `Edit PDF`, `Sign PDF`, `Compress PDF`) from a physical/emulator device matching current light-only Candy Brutalism UI, plus tablet screenshots showcasing `NavigationRail`.
- **Official Reference:** https://support.google.com/googleplay/android-developer/answer/9866151 (Preview Assets)
- **Verification Status:** Verified via `ls -la store-assets`.

### `FND-005` — Automated Compose Regression Test Failures (`AppNotIdleException`) & Unverified Release R8 Binary
- **Severity:** `HIGH` (P0 Release Gate Risk) | **Confidence:** `Confirmed`
- **Location:** `app/src/test/java/com/example/EditPdfDragRegressionTest.kt:44`, `FeatureScreensParityTest.kt:51,167,179,203`; `app/proguard-rules.pro:1-18`; `app/build.gradle.kts:58-84`
- **Observed Evidence:**
  - Running Batch 2 of `./gradlew :app:testDebugUnitTest` produced **5 deterministic failures** with `androidx.test.espresso.AppNotIdleException` before the 6-minute runner deadline:
    1. `EditPdfDragRegressionTest.draggingTextNoteContinuesUninterruptedAcrossMultipleSteps` (`EditPdfDragRegressionTest.kt:44`)
    2. `FeatureScreensParityTest.mergePdfScreenRendersIdleStateCorrectly` (`FeatureScreensParityTest.kt:51`)
    3. `FeatureScreensParityTest.rearrangePdfScreenRendersIdleStateCorrectly` (`FeatureScreensParityTest.kt:179`)
    4. `FeatureScreensParityTest.pdfToTextScreenRendersIdleStateCorrectly` (`FeatureScreensParityTest.kt:167`)
    5. `FeatureScreensParityTest.editPdfScreenRendersIdleStateCorrectly` (`FeatureScreensParityTest.kt:203`)
  - Meanwhile, `app/build.gradle.kts:80-81` enables `isMinifyEnabled = true` and `isShrinkResources = true` for `release`, yet `app/proguard-rules.pro` only keeps line numbers (`-keepattributes SourceFile,LineNumberTable`) with **zero rules** protecting `com.itextpdf.**` (e.g., BouncyCastle/SpongyCastle dynamic `Provider` / ASN.1 / `CMSSignedData` / font CMAP resource reflection) or `org.spongycastle.**` (`Security.addProvider(...)` / `KeyFactory` / AES-256 PDF encryption).
  - Neither `:app:assembleRelease` nor `:app:bundleRelease` could be signed/verified locally because `my-upload-key.jks` is absent (`KEYSTORE_PATH` / `KEYSTORE_BASE64` only exist in GitHub Actions secrets).
- **Play / Quality Impact:** Submitting an AAB whose regression tests fail in CI (`testDebugUnitTest` runs before `bundleRelease` in `.github/workflows/release.yml`, so CI itself will fail unless resolved) and whose R8-minified PDF/AES-256 runtime paths have never been smoke-tested risks immediate startup/crash loops in production.
- **Remediation Direction:** Diagnose the Compose synchronization/main-looper busy condition causing `AppNotIdleException` across Robolectric Compose tests, complete full unit/Robolectric verification in controlled batches, inspect `missing_rules.txt` / R8 output via `./gradlew :app:bundleRelease`, add explicit tested ProGuard/R8 rules for iTextG/SpongyCastle, and execute end-to-end smoke tests on a release-minified APK/AAB on physical Android hardware.
- **Official Reference:** https://developer.android.com/build/shrink-code
- **Verification Status:** `AppNotIdleException` directly observed in Batch 2 Gradle execution; R8 runtime crash risk assessed by code inspection (`Unverified` at runtime due to missing keystore).

---

## 4. Google Play Policy & Store Compliance Matrix

| Policy / Area | Compliance Status | Audit Findings & Evidence | Required Action |
|---|---|---|---|
| **User Data & Data Minimization** | **CONDITIONAL PASS** | Zero network transmission, zero analytics, zero accounts, `allowBackup="false"`, excluded backup XMLs, `ScratchFileManager` cleans cache. **Gap:** Clipboard export (`PdfToTextScreen.kt:299`) lacks user advisory on sensitive text; `UnlockPdfScreen.kt:111` writes plaintext PDF password into `savedInstanceState` `Bundle` (`FND-006`). | Fix `rememberSaveable` on password; maintain zero-telemetry design. |
| **Privacy Policy** | **FAIL (P0)** | `store-assets/privacy-policy.html:29` falsely states manifest requests zero permissions (contradicts `CAMERA` permission) (`FND-002`). Local HTML only; not linked inside Settings. | Update `privacy-policy.html`, host at public HTTPS URL, surface link in Settings & Play Console. |
| **Data Safety Form** | **UNVERIFIED / GUIDANCE READY** | App collects & shares **zero** data off-device (`0` analytics, `0` network permissions). Third-party SAF providers handle their own storage/transfers externally. | Declare `"No, this app does not collect or share user data"` in Play Console Data Safety form (verify Android OS / SAF disclaimer nuance). |
| **Permissions (Least Privilege)** | **PASS** | Declares only `android.permission.CAMERA` (`required="false"`) and `androidx.core` merged `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Zero storage permissions (`READ_MEDIA_*`, `READ_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`), zero `INTERNET`. | Fix `ScannerCameraView.kt:118-139` to re-check `CAMERA` permission on `ON_RESUME` after App Settings return (`FND-012`). |
| **Photo & Video Permissions Policy** | **COMPLIANT** | Uses `OpenDocument` / `OpenMultipleDocuments` (`ActivityResultContracts`) via SAF—zero `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` declared. | Keep SAF / Android Photo Picker (`PickVisualMedia`). |
| **Malware & Unwanted Software** | **PASS (with CVE note)** | Zero dynamic code loading (`DexClassLoader`), zero hidden APIs, zero obfuscated payloads, zero ad/tracking SDKs. However, `itextg:5.5.10` / `spongycastle:1.47.0.2` carry legacy security CVEs (`FND-001`). | Plan library upgrade/replacement or harden PDF input handling. |
| **Device & Network Abuse** | **PASS** | Cannot make network calls; does not alter system settings, install APKs, or abuse accessibility/foreground services. | None. |
| **Deceptive Behavior / Misleading Claims** | **FAIL (P0)** | `full-description.txt:1,11` miscounts tools (`16` vs `17`), omits PDF Scanner, and misstates watermarking scope (`FND-003`). Settings claims `"Flipp is open source"` (`ToolsFilesSettingsScreens.kt:1018`) without a repository/license (`FND-001`). | Align copy, tool count, scanner disclosure, and open-source/license proof. |
| **Target API Level (2026 Mandate)** | **PASS** | `targetSdk = 36` (Android 16) exceeds the August 31, 2026 Play requirement (`API 36` for new apps/updates). | Verify visual edge-to-edge behavior on physical API 35/36 devices. |
| **16 KB Memory Page Sizes** | **PASS** | Binary ELF header inspection verified `PT_LOAD p_align = 0x4000` (16 KB) for all 3 native `.so` libraries across `arm64-v8a` and `x86_64`. | Re-verify after any NDK/CameraX dependency change; test on 16 KB emulator/device. |
| **Edge-to-Edge Enforcement** | **PASS (with minor padding gaps)** | `MainActivity.kt:81` calls `enableEdgeToEdge(...)` with light bar styles; `Scaffold` & `statusBarsPadding()`/`navigationBarsPadding()` used across main shell and scanner screens. Minor `Scroll` / IME / landscape cutout checks unverified on physical device. | Verify cut-out/landscape padding across all 5 scanner views & 16 SAF screens on API 35/36 device. |
| **Accessibility Compliance** | **NEEDS P1 FIXES** | Most buttons use `CandyIconButton`/`CandyPillButton` (enforcing `48.dp` touch target), `Role.RadioButton`/`Checkbox`, `heading()`. **Gaps:** `PageEditView.kt:594` and `PageAnnotateView.kt:416` constrain `Slider` height to `36.dp` (< 48dp); drag-only overlays lack TalkBack/Switch-Access nudge controls; `FlippTheme` typography/surfaces mostly scale with `sp`, though fixed-height cards need `fontScale = 2.0f` testing (`FND-019`). | Increase Slider interactive height to >= 48dp; add non-drag positioning controls. |
| **App Metadata & Naming Rules** | **PASS** | `app_name = "Flipp"` (5 chars <= 30 char limit, no emojis/ALL CAPS/promotional buzzwords). `short-description.txt` = 65 chars (<= 80 char limit). | Fix `RedundantLabel` lint warning on `MainActivity` (`AndroidManifest.xml:22`). |
| **Open-Source Licensing** | **FAIL (P0)** | `itextg:5.5.10` (AGPLv3) + `spongycastle:1.47.0.2` (MIT) lack any license/notice/source offer (`FND-001`). | Resolve AGPLv3 compliance prior to release. |
| **Testing / Closed Beta Requirement** | **UNVERIFIED (Process)** | New personal Google Play Developer accounts (post-Nov 2023) require 12+ opted-in closed testers for 14 continuous days before Production rollout. | Verify Play Console account type and closed-testing track eligibility. |

---

## 5. Android Manifest, Permissions, Exported Components, and Hardware Declarations

Inspected source: `app/src/main/AndroidManifest.xml:1-43` and merged release manifest `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`.

### 5.1 Declared Permissions & Features
1. **Source Manifest (`AndroidManifest.xml:5-8`):**
   - `<uses-feature android:name="android.hardware.camera" android:required="false" />` — **Correct.** Allows tablets, Chromebooks, and camera-less devices to install Flipp on Google Play while letting devices with cameras use PDF Scanner.
   - `<uses-permission android:name="android.permission.CAMERA" />` — **Correct & Least-Privilege.** Only requested at runtime inside `ScannerCameraView.kt:129` when entering PDF Scanner.
   - **Zero network/storage/location/contacts/microphone/notification permissions** declared.
2. **Merged Release Manifest Contributions:**
   - AndroidX Core / Lifecycle / CameraX contribute `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (`protectionLevel="signature"`), `androidx.camera.core.impl.MetadataHolderService` (`exported="false"`), and `androidx.startup.InitializationProvider` (`exported="false"`).
   - No unintended transitive library added `INTERNET`, `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `AD_ID`, or `READ_MEDIA_*`.
   - `<queries>` block is absent (uses standard implicit `Intent.createChooser` for `ACTION_SEND`/`ACTION_SEND_MULTIPLE` and SAF `OpenDocument`/`CreateDocument`—note: on Android 11+ / API 30+, `Intent.createChooser` works without `<queries>`, which is Google Play compliant).

### 5.2 Exported Components & FileProvider Security
- **Launcher Activity (`AndroidManifest.xml:19-29`):**
  - `com.example.MainActivity`, `android:exported="true"`, `MAIN`/`LAUNCHER` intent filter only. No deep links (`VIEW` / `http` schemes), no exposed custom extras/SQLi vectors.
  - **`FND-024` (`LOW` | `Confirmed`):** `AndroidManifest.xml:22` sets `android:label="@string/app_name"` redundantly (also declared on `<application>` line 15), triggering Lint `RedundantLabel`.
- **FileProvider (`AndroidManifest.xml:31-39` & `res/xml/file_paths.xml:1-5`):**
  - `androidx.core.content.FileProvider` has `android:authorities="${applicationId}.fileprovider"`, `android:exported="false"`, `android:grantUriPermissions="true"`.
  - `file_paths.xml:3` restricts exposure strictly to `<cache-path name="shared_files" path="." />` (never `<root-path>` or external storage).
- **Backup & Data Extraction (`AndroidManifest.xml:11-13`):**
  - `android:allowBackup="false"`, `android:fullBackupContent="@xml/backup_rules"`, `android:dataExtractionRules="@xml/data_extraction_rules"`. Both `backup_rules.xml` and `data_extraction_rules.xml` explicitly `<exclude domain="..." path="." />` across `sharedpref`, `file`, `database`, `external`, `root`. Excellent defense-in-depth for sensitive documents.

---

## 6. Privacy, Data Safety, Logging, Temporary File Retention, and Cryptography Audit

### 6.1 Data Safety & Network Isolation (`PASS` in Code, `FAIL` in Policy Docs)
- Static `grep` across all 47 `.kt` files verified **zero** `HttpURLConnection`, `OkHttp`, `Retrofit`, `Ktor`, `Socket`, `WebView`, Firebase, Crashlytics, or Ad SDK references (the only URL string literals are standard OOXML XML namespace URIs in `PdfUtils.kt:825-846`).
- Because **100% of processing occurs locally** and Flipp holds no account/backend, the truthful Play Console Data Safety stance is **"No user data collected / No user data shared"**.
- However, `privacy-policy.html:29` **must be corrected** for the `CAMERA` permission omission (`FND-002`) before publishing.

### 6.2 Logging & Diagnostics (`FND-007`)
- **Finding `FND-007` (`MEDIUM` | `Confirmed`):** **Unconditional `Log.d/i/w/e` and Stack-Trace Emission in Release Builds**
  - **Location:** `app/src/main/java/com/example/AppLogger.kt:8-32` and catch blocks across screens/engines (e.g., `EditPdfScreen.kt:258,288,349`, `UnlockPdfScreen.kt:200`, `PdfUtils.kt`).
  - **Evidence:** `AppLogger` calls `android.util.Log.d/i/w/e` unconditionally without gating `d`/`i`/`w` on `BuildConfig.DEBUG`, and `AppLogger.e(tag, msg, throwable)` passes full exception messages and stack traces into `logcat`. While `INTERNET` is absent so Flipp cannot exfiltrate logs, on-device OEM diagnostic buffers or USB-attached ADB tools can read `logcat` messages containing SAF content URI strings or underlying PDF error details (note: `PdfUtils.mergePdfs` line 213 throws `FileNotFoundException("File not found: $uri")` which if logged via `AppLogger.e` writes the document URI to `logcat`).
  - **Remediation Direction:** Gate `AppLogger.d`/`i` behind `BuildConfig.DEBUG`, strip verbose `d`/`i` logs via ProGuard `-assumenosideeffects class android.util.Log`, and ensure exception messages avoid logging full document URIs or filenames.

### 6.3 Sensitive Input & OS State (`Bundle`) Exposure (`FND-006`, `FND-008`)
- **Finding `FND-006` (`HIGH` | `Confirmed`):** **Plaintext PDF Unlock Password Stored in Android `savedInstanceState` `Bundle`**
  - **Location:** `app/src/main/java/com/example/screens/UnlockPdfScreen.kt:111` (contrasted with `ProtectPdfScreen.kt:125`)
  - **Evidence:** `UnlockPdfScreen.kt:111` declares `var password by rememberSaveable { mutableStateOf("") }`. Unlike `ProtectPdfScreen` (which intentionally uses non-persisted `remember`), `rememberSaveable` serializes the user's plaintext PDF decryption password into the Android `Bundle` passed via Binder IPC to `ActivityManagerService` on pause/background/rotation.
  - **Impact:** Unnecessary exposure of plaintext document credentials in system-managed saved instance state parcels (bad security hygiene under MASVS-STORAGE / OWASP Mobile).
  - **Remediation Direction:** Change `UnlockPdfScreen.kt:111` from `rememberSaveable` to `remember` (matching `ProtectPdfScreen.kt:125`).
- **Finding `FND-008` (`MEDIUM` | `Confirmed`):** **Clipboard Export Does Not Warn or Flag Sensitive Content on Android 13+**
  - **Location:** `app/src/main/java/com/example/screens/PdfToTextScreen.kt:299-302`
  - **Evidence:** Copies full `extractedText` via `LocalClipboardManager.current.setText(AnnotatedString(extractedText))` without `ClipDescription.EXTRA_IS_SENSITIVE` (Android 13+ API 33 visual redaction flag in system clipboard overlay) when extracting confidential documents.
  - **Remediation Direction:** Optionally provide a system `ClipboardManager` helper setting `PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }` on API 33+, or keep advisory text accurate.

### 6.4 Temporary Cache Retention & Cleanup (`ScratchFileManager.kt`)
- **Architecture Strength:** `ScratchFileManager` (`ScratchFileManager.kt:1-397`) tracks active `ScratchOperation`s in `.scratch_ops/` directories and cleans closed/superseded artifacts immediately, plus `MainActivity.onCreate()` calls `clearStaleScratchFiles(this)` (`MainActivity.kt:79`) on launch to purge abandoned scratch directories.
- **Finding `FND-013` (`MEDIUM` | `Confirmed`):** **Camera Capture Temp File Leaked Until Next Launch on `ImageCapture` Error**
  - **Location:** `app/src/main/java/com/example/scanner/ui/ScannerCameraView.kt:352-377`
  - **Evidence:** `onCreateCaptureFile()` allocates a file via `PdfScannerViewModel.createCameraCaptureFile(cacheDir)`. Inside `takePicture(...)`, `onError(exception)` shows an error toast but never deletes the created empty `outputFile`.
  - **Remediation Direction:** Call `outputFile.delete()` inside `onError`.

### 6.5 Cryptography & Encrypted PDF Audit (`PdfUtils.kt`)
- **Verified Encryption (`ProtectPdf` / `UnlockPdf`):**
  - `PdfUtils.protectPdf` (`PdfUtils.kt:304-309`) uses `PdfWriter.ENCRYPTION_AES_256` (256-bit AES) via SpongyCastle JCE provider (`scprov-jdk15on` / `scpkix-jdk15on`), `require(password.isNotEmpty())`, and sets identical user/owner password (`password.toByteArray()`). Wait—note that `password.toByteArray()` uses platform default charset (UTF-8 on Android) rather than explicit `Charsets.UTF_8`, and sets `ALLOW_PRINTING or ALLOW_COPY`.
  - **Finding `FND-014` (`HIGH` | `Confirmed`):** **Global Mutable Static Flag `PdfReader.unethicalreading = true` Never Reset in `compressPdf`**
    - **Location:** `app/src/main/java/com/example/PdfUtils.kt:799-805`
    - **Evidence:** `compressPdf` sets `PdfReader.unethicalreading = true` statically before constructing `PdfReader(s)` and **never restores it in a `finally` block**. Any subsequent PDF operation in the same app process (Split, Merge, Edit, Unlock checks) runs with iText's owner-permission bypass permanently enabled, and `PdfReader` / `PdfStamper` lack `try-finally` around `close()`.
    - **Impact:** Violates expected PDF DRM/owner-password enforcement behavior across tools in the same session and risks stream/memory leaks on corrupt/encrypted files.
    - **Remediation Direction:** Never enable `PdfReader.unethicalreading = true` globally (or reject encrypted PDFs in `compressPdf` unless unlocked first via Unlock PDF, just like `EditPdfScreen`), and wrap `reader.close()` / `stamper.close()` in `finally`.

---

## 7. Target SDK, API Compatibility (API 26–36+), Edge-to-Edge, 16 KB Page Size, and Native Libraries

### 7.1 Target SDK & OS Compatibility Matrix
- **`minSdk = 26` (Android 8.0 Oreo)**, **`targetSdk = 36` (Android 16)**, **`compileSdk = 36.1`** (`app/build.gradle.kts:9,50-51`).
- **Google Play 2026 Mandate Check:** Starting August 31, 2026, new apps and updates on Google Play must target **Android 16 (API 36)** (`targetSdk = 36`). Flipp already meets this target level.
- **API 26–36 Behavioral Risks Found:**
  1. **Predictive Back (Android 13–16):** `MainActivity.kt:113`, `ToolChrome.kt:122`, and `PdfScannerScreen.kt:133` use `androidx.activity.compose.BackHandler`. Android 16 (`targetSdk = 36`) enables predictive back animations by default when `enableOnBackInvokedCallback` applies; `BackHandler` hooks into `OnBackPressedDispatcher`, which works cleanly, though custom predictive back transitions are not configured (safe default).
  2. **Storage & FilePicker (`OpenDocument` / `CreateDocument`):** Fully compatible across API 26–36 without runtime storage permissions. **However**, `ToolsFilesSettingsScreens.kt:565-586` keeps raw SAF `Uri` values from external pickers in `sessionFiles` and passes them directly to external `ACTION_VIEW` / `ACTION_SEND` intents without checking if the transient `OpenDocument` URI read grant expired or wrapping local cached files via `FileProvider`.
  3. **Startup Window Flash / Light-Only Theme (`themes.xml:4`):** `Theme.MyApplication` inherits `android:Theme.DeviceDefault.NoActionBar` instead of an explicit light theme (`android:Theme.Material.Light.NoActionBar`) or SplashScreen background `#FAF8F2`. On devices in System Dark Mode running API 26–36, the cold-start window background before `setContent` renders (`MainActivity.kt:91`) can briefly flash black before transitioning to Flipp's light-only `#FAF8F2` Candy Brutalism UI.

### 7.2 16 KB Page-Size Compliance (`PASS`)
Direct inspection of ELF `PT_LOAD` program headers in `app/build/intermediates/merged_native_libs/debug/mergeDebugNativeLibs/out/lib/`:

| ABI | Native Library (`.so`) | Source Artifact | `PT_LOAD` Segment `p_align` | Status |
|---|---|---|---|---|
| `arm64-v8a` | `libandroidx.graphics.path.so` | `androidx.graphics:graphics-path` | `0x4000` (16,384 B / 16 KB) | **PASS** |
| `arm64-v8a` | `libimage_processing_util_jni.so` | `androidx.camera:camera-core:1.4.2` | `0x4000` (16,384 B / 16 KB) | **PASS** |
| `arm64-v8a` | `libsurface_util_jni.so` | `androidx.camera:camera-core:1.4.2` | `0x4000` (16,384 B / 16 KB) | **PASS** |
| `x86_64` | `libandroidx.graphics.path.so` | `androidx.graphics:graphics-path` | `0x4000` (16,384 B / 16 KB) | **PASS** |
| `x86_64` | `libimage_processing_util_jni.so` | `androidx.camera:camera-core:1.4.2` | `0x4000` (16,384 B / 16 KB) | **PASS** |
| `x86_64` | `libsurface_util_jni.so` | `androidx.camera:camera-core:1.4.2` | `0x4000` (16,384 B / 16 KB) | **PASS** |

- `android:extractNativeLibs` is `false` in the merged release manifest (modern uncompressed page-aligned APK/AAB packaging).
- **Physical 16 KB device/emulator runtime test remains `Unverified` in this environment.**

### 7.3 Edge-to-Edge Enforcement (Android 15 / 16)
- `MainActivity.kt:81-90` invokes `enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(TRANSPARENT, TRANSPARENT), navigationBarStyle = SystemBarStyle.light(TRANSPARENT, TRANSPARENT))`.
- Root shell (`MainActivity.kt:176-194`) uses `Scaffold`, passing `innerPadding` into `CandyHomeScreen`, `ToolsDirectoryScreen`, `FilesHubScreen`, and `SettingsScreen`.
- `StitchToolScaffold` (`ToolChrome.kt:124-284`) uses `Scaffold` + explicit `.statusBarsPadding()` and `.navigationBarsPadding()`.
- Scanner screens (`ScannerCameraView`, `DocumentReviewView`, `PageEditView`, `PageAnnotateView`, `ScannerExportView`) apply `.statusBarsPadding()` and `.navigationBarsPadding()`, and `ScannerExportView.kt:92` applies `.imePadding()`.
- **Gap (`FND-023` | `LOW`):** Screens with text inputs inside `StitchToolScaffold` (`UnlockPdfScreen`, `ProtectPdfScreen`, `SplitPdfScreen`, `AddPageNumScreen`, `AddWatermarkScreen`, `TextToPdfScreen`, `EditPdfScreen`) rely on default `Scaffold` IME handling inside `verticalScroll` without explicit `.imePadding()` on the bottomBar/footer, which should be verified on a small-screen device with soft keyboard open under `targetSdk = 36` edge-to-edge mode (`adjustResize` behavior).

---

## 8. Dependency, Third-Party SDK, License, and ProGuard/R8 Supply-Chain Audit

Verified via `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`:

| Dependency Coordinate | Version | Transitive Native / Permissions / Ads | License | Security / Audit Notes |
|---|---|---|---|---|
| `androidx.compose:compose-bom` (`ui`, `material3`, `material-icons-core`) | `2024.09.00` (`ui 1.7.0`, `material3 1.3.0`) | `graphics-path` (`16 KB` OK); none | Apache 2.0 | Lint flags newer BOM `2026.12.00` available; safe. |
| `androidx.activity:activity-compose` | `1.10.1` | None | Apache 2.0 | Edge-to-edge & SAF launchers; current. |
| `androidx.core:core-ktx` | `1.18.0` | `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Apache 2.0 | Safe. |
| `androidx.lifecycle:*` | `2.8.7` | None | Apache 2.0 | Safe. |
| `androidx.camera:camera-{core,camera2,lifecycle,view}` | `1.4.2` | `libimage_processing_util_jni.so`, `libsurface_util_jni.so` (`16 KB` OK) | Apache 2.0 | Lint flags `1.7.0` available; `1.4.2` is 16 KB aligned. |
| `androidx.exifinterface:exifinterface` | `1.3.7` | None | Apache 2.0 | Used in scanner EXIF orientation handling. |
| `org.jetbrains.kotlinx:kotlinx-coroutines-{core,android}` | `1.10.2` | None | Apache 2.0 | Current. |
| **`com.itextpdf:itextg`** | **`5.5.10`** | Zero native libs | **GNU AGPLv3** | **P0 Blocker (`FND-001`):** Strong copyleft without source offer/license; EOL (~2016); **CVE-2017-9096** (XXE) & unpatched parser risks. |
| **`com.madgag:scprov-jdk15on` / `scpkix-jdk15on`** | **`1.47.0.2`** | Zero native libs | MIT (BouncyCastle) | **High Risk:** Legacy ~2012 BouncyCastle 1.47 port with unpatched historical ASN.1/crypto CVEs. |
| `io.github.takahirom.roborazzi:*` / `robolectric:4.16.1` | Test-only (`testImplementation`) | Excluded from release APK/AAB | Apache 2.0 / MIT | Verified NOT in `releaseRuntimeClasspath`. |
| `androidx.compose.ui:ui-test-manifest` | `debugImplementation` | Excluded from release APK/AAB | Apache 2.0 | Verified NOT in release manifest. |

### ProGuard / R8 Risks (`FND-005`)
- `app/build.gradle.kts:80-81`: `isMinifyEnabled = true`, `isShrinkResources = true`, `isCrunchPngs = false`.
- `app/proguard-rules.pro` has **zero** rules for `com.itextpdf.**`, `org.spongycastle.**`, `org.apache.harmony.**` (if referenced), or JCE security provider registration (`BouncyCastleProvider` / AES-256 PDF encryption in `ProtectPdf` & `UnlockPdf`).
- In R8 full mode (AGP `9.1.1`), reflective class loading inside SpongyCastle (`Cipher.getInstance` / `Provider` algorithm strings) and iTextG resource bundles/CMAPs (`com/itextpdf/text/pdf/fonts/*`) can fail at runtime in `release` builds even though `debug` builds pass completely!

---

## 9. All 17 Features Functional, Stability, Memory, Concurrency, and State Audit

Every tool in `FlippToolCatalog.kt:42-261` was inspected end-to-end across UI (`screens/*.kt`, `scanner/**`) and engine (`PdfUtils.kt`, `ImageUtils.kt`, `ScannerPdfEngine.kt`):

### Cross-Cutting Bugs Affecting Multiple Tools

1. **`FND-009` (`HIGH` | `Confirmed`):** **`TransactionTooLargeException` Crash Risk via Unbounded Strings in `rememberSaveable`**
   - **Location:** `PdfToTextScreen.kt:71` (`var extractedText by rememberSaveable { mutableStateOf("") }`) and `TextToPdfScreen.kt:81` (`var textInput by rememberSaveable { mutableStateOf("") }`).
   - **Impact:** Android limits the `onSaveInstanceState` `Bundle` transaction per process to ~1 MB (practically ~500 KB across all state). Extracting text from a 100-page PDF or pasting large text crashes the app with `android.os.TransactionTooLargeException` on rotation, Split-Screen resize, or app backgrounding.
   - **Remediation Direction:** Keep large text in a `ViewModel` or scratch file backed by `ScratchFileManager` instead of `rememberSaveable`.

2. **`FND-010` (`HIGH` | `Confirmed`):** **Compose Snapshot `MutableState` Mutated Directly on `Dispatchers.IO`**
   - **Location:** `PdfToPngScreen.kt:201-202`, `MergePdfScreen.kt:200-201`, `PdfToTextScreen.kt:163`.
   - **Evidence:** Inside `coroutineScope.launch(Dispatchers.IO)`, `onProgress` callbacks write directly to `progressVal = ...` and `progressLabel = ...` without switching to `Dispatchers.Main`.
   - **Impact:** Can cause Compose snapshot races / `IllegalStateException` under concurrent recomposition or multi-threaded background updates.
   - **Remediation Direction:** Dispatch progress updates via `withContext(Dispatchers.Main)` or read progress from a thread-safe `MutableStateFlow` collected with `collectAsStateWithLifecycle()`.

3. **`FND-011` (`HIGH` | `Confirmed`):** **Configuration-Change State Wipe, Silent SAF Save No-Op, & Null `OutputStream` Masking**
   - **Location:**
     - `MergePdfScreen.kt:80-81`: `selectedPdfUris` and `pdfPageCounts` use plain `remember` (all queued PDFs disappear on screen rotation!).
     - `PdfUtils` / `ScratchArtifactState`: All 16 tool screens store `temp*FileState` in volatile `rememberScratchArtifactState()`, discarding completed Stage 4 outputs on screen rotation (`LaunchedEffect(stage, artifact)` falls back to Stage 2/1).
     - `PdfToPngScreen.kt:166`, `MergePdfScreen.kt:162`, `SplitPdfScreen.kt:176`, `ProtectPdfScreen.kt:204`, `AddWatermarkScreen.kt:212,235`, `DeletePdfPagesScreen.kt:178`, `SignPdfScreen.kt:295`: If `scratchArtifact` is null/deleted when `CreateDocument` returns, the callback returns silently with zero user feedback.
     - `PdfToTextScreen.kt:136-141`: `context.contentResolver.openOutputStream(uri)?.use { ... }` silently falls through and shows `"Text file saved!"` even if `openOutputStream(uri)` returned `null`!
   - **Remediation Direction:** Persist queue URIs (`List<String>`) or use tool-scoped `ViewModel`s; surface explicit error toasts/banners whenever `openOutputStream` is null or scratch artifact expired.

4. **`FND-015` (`HIGH` | `Confirmed`):** **`PdfUtils` Resource Leaks (`try-finally` Missing) & Ignored `bitmap.compress` Failures**
   - **Location:** `PdfUtils.kt:191-193` (`combineImagesToPdf`), `420-421` (`textToPdf`), `375-376` (`addPageNumbers`), `435-451` (`extractTextFromPdf`), `586-620` (`splitPdfEveryNPages`), `694-715` (`signPdf`), `731-749` (`deletePdfPages`), `765-783` (`reorderPdfPages`), `800-805` (`compressPdf`), `820-862` (`convertPdfToWordDocx`), `950-964` (`stampOverlayOnPdfPage`), and `PdfUtils.kt:516` (`bitmap.compress(...)` return boolean unchecked) + `ScannerPdfEngine.kt:279`.
   - **Impact:** Exceptions during malformed/truncated/encrypted PDF processing leak `PdfReader`, `PdfCopy`, `PdfStamper`, `Document`, or `ZipOutputStream`, holding native file descriptors or producing corrupted partial files without flushing/closing cleanly.

### Per-Tool Feature Audit Summary (All 17 Tools)

| # | Tool (`screenKey`) | Core Engine | Specific Bugs / Risks Identified | Severity |
|---|---|---|---|---|
| 1 | **PDF Scanner** (`pdf_scanner`) | `PdfScannerViewModel`, `ScannerPdfEngine`, CameraX | See Section 10 (`FND-012`, `FND-013`, `FND-018` bitmap recycle race, `FND-020` per-frame byte allocation). | `HIGH` |
| 2 | **PDF to Images** (`pdf_png`) | `PdfUtils.convertPdfToImages` | `progressVal`/`progressLabel` updated on `Dispatchers.IO` (`FND-010`); `pdfSaver`/`zipSaver` silent no-op if artifact null; `String.format("%03d")` uses default locale (`PdfUtils.kt:513`, Lint `DefaultLocale`). | `HIGH` |
| 3 | **Images to PDF** (`image_pdf`) | `PdfUtils.combineImagesToPdf` | `doc.close()`/`writer.close()` missing `try-finally` (`PdfUtils.kt:191-192`); corrupt/OOM images on non-downsampled iText `Image.getInstance(readBytes)` when loading dozens of 12–48 MP camera photos (`FND-016` — `PdfUtils.kt:140-150` reads raw image bytes into RAM with `readBytes()`!). | `HIGH` |
| 4 | **PDF to Word** (`pdf_word`) | `PdfUtils.convertPdfToWordDocx` | Uses `extractTextFromPdf` + OOXML zip; `zipOut` lacks `try-finally`; correctly discloses `"Best for text-based PDFs (scanned image-only PDFs are not OCR'd)"` (`PdfToWordScreen.kt:251`). | `MEDIUM` |
| 5 | **PDF to Text** (`pdf_text`) | `PdfUtils.extractTextFromPdf` | `rememberSaveable` `extractedText` causes `TransactionTooLargeException` on large PDFs (`FND-009`); `openOutputStream(uri)?.use` masks null stream (`FND-011`); `progressVal` updated on IO (`FND-010`). | `HIGH` |
| 6 | **Text to PDF** (`text_pdf`) | `PdfUtils.textToPdf` | `rememberSaveable` `textInput` causes `TransactionTooLargeException` (`FND-009`); `BaseFont.WINANSI` (`PdfUtils.kt:405`) strips/replaces non-Latin Unicode scripts (Arabic, CJK, Cyrillic, emoji) silently when exporting! (`FND-021`). | `HIGH` |
| 7 | **Compress PDF** (`compress_pdf`) | `PdfUtils.compressPdf` | Sets global `PdfReader.unethicalreading = true` permanently (`FND-014`); honest before/after display (`CompressPdfScreen.kt:243-247`), no unverified percentage claims. | `HIGH` |
| 8 | **Merge PDFs** (`merge_pdf`) | `PdfUtils.mergePdfs` | `selectedPdfUris` lost on rotation (`FND-011`); `progressVal`/`progressLabel` updated on IO (`FND-010`); throws raw `$uri` string in `FileNotFoundException` (`PdfUtils.kt:213`). | `HIGH` |
| 9 | **Split PDF** (`split_pdf`) | `PdfUtils.splitPdf`, `splitPdfEveryNPages` | `splitPdfEveryNPages` lacks `try-finally` cleanup; silent `pdfSaver` no-op if scratch null; `selectedIndividualPages` non-lazy `FlowRow` could render poorly for 200+ page PDFs. | `MEDIUM` |
| 10 | **Rearrange PDF** (`rearrange_pdf`) | `PdfUtils.reorderPdfPages` | `loadPdfThumbnails(context, uri, maxPages = 50)` (`RearrangePdfScreen.kt:155`) caps thumbnails at 50 pages and renders all thumbnails eagerly on IO into a single list in memory; `reorderPdfPages` lacks `try-finally`. | `MEDIUM` |
| 11 | **Delete Pages** (`delete_pdf`) | `PdfUtils.deletePdfPages` | `DeletePdfPagesScreen.kt:352-353` builds a non-lazy `Column` of 2-column rows for `1..totalPages` inside `verticalScroll`, causing frame drops/ANR on 100+ page documents (`FND-022`); lacks `try-finally`. | `MEDIUM` |
| 12 | **Edit PDF** (`edit_pdf`) | `PdfUtils.stampAnnotationsOnPdfPages` | **Batch 2 regression failure:** `EditPdfDragRegressionTest` & `FeatureScreensParityTest.editPdfScreenRendersIdleStateCorrectly` failed with `AppNotIdleException` (`FND-005`). Also `BaseFont.WINANSI` (`PdfUtils.kt:1025`) silently drops non-Latin characters in `drawPdfText` (`FND-021`), `loadPdfPageBitmap` lacks white background fill (`UiComponents.kt:2319`), and non-drag accessibility controls are absent (`FND-019`). | `HIGH` |
| 13 | **Sign PDF** (`sign_pdf`) | `PdfUtils.signPdf` | **`FND-017` (`HIGH`):** Coordinate mismatch (`SignPdfScreen.kt:868-925` offsets signature box over full `BoxWithConstraints` `300.dp` container ignoring `ContentScale.Fit` horizontal/vertical letterboxing); `loadImageThumbnail` (`SignPdfScreen.kt:280,351` -> `UiComponents.kt:2341`) hardcodes `inSampleSize = 8` destroying small signature PNGs and ignores EXIF rotation; `bmp.asImageBitmap()` lacks `!bmp.isRecycled` check (`SignPdfScreen.kt:874` vs `215`). | `HIGH` |
| 14 | **Protect PDF** (`protect_pdf`) | `PdfUtils.protectPdf` | Uses AES-256 (`ENCRYPTION_AES_256`), volatile `remember` password (good!). Unverified under R8 `release` minification (`FND-005`); `password.toByteArray()` uses default charset rather than explicit UTF-8; `pdfSaver` silent on null artifact. | `HIGH` |
| 15 | **Unlock PDF** (`unlock_pdf`) | `PdfUtils.unlockPdf` | **`FND-006` (`HIGH`):** Stores plaintext password in `rememberSaveable` (`UnlockPdfScreen.kt:111`). | `HIGH` |
| 16 | **Add Watermark** (`add_watermark`) | `PdfUtils.addWatermarkToPdf`, `ImageUtils.addWatermark` | Supports both PDF & images; `ImageUtils.kt:31` decodes full `baseImageUri` without `inSampleSize` or EXIF orientation (OOM crash on 48 MP photos); `ImageUtils.kt:151` `endsWith("png")` fails on SAF `content://` URIs without `.png` extension, forcing PNGs with transparency to JPEG (`ImageUtils.kt:154`); PDF `BaseFont.WINANSI` drops non-Latin watermarks (`FND-021`). | `HIGH` |
| 17 | **Add Page Numbers** (`add_page_num`) | `PdfUtils.addPageNumbers` | `PdfUtils.kt:327-377` lacks `try-finally` around `PdfReader`/`PdfStamper`; `reader.getPageSize(i)` ignores page rotation (unlike `getPageSizeWithRotation(i)` used in `addWatermarkToPdf`), placing numbers on rotated edges on landscape/rotated PDFs! | `MEDIUM` |

---

## 10. CameraX Scanner & Document Processing Audit

Inspected `PdfScannerScreen.kt`, `PdfScannerViewModel.kt`, `ScannerCameraView.kt`, `DocumentReviewView.kt`, `PageEditView.kt`, `PageAnnotateView.kt`, `ScannerExportView.kt`, `ScannerPdfEngine.kt`, `ScannerShareHelper.kt`, `DocumentEdgeDetector.kt`, `DocumentImageProcessor.kt`, `PerspectiveTransformer.kt`.

1. **`FND-012` (`HIGH` | `Confirmed`):** **Camera Permission Remains Stuck Denied After Returning From App Settings**
   - **Location:** `app/src/main/java/com/example/scanner/ui/ScannerCameraView.kt:118-139`
   - **Evidence:** `hasCameraPermission` is initialized once via `remember { mutableStateOf(checkSelfPermission(...) == GRANTED) }` and updated only by the `RequestPermission()` launcher callback. There is **no `DisposableEffect(lifecycleOwner)` observing `Lifecycle.Event.ON_RESUME`**. If a user denies permission permanently, taps `"Open App Settings"` (line 216), enables Camera in Android Settings, and presses Back, `ScannerCameraView` remains stuck on the permission-denied screen until closed and reopened.
   - **Remediation Direction:** Re-evaluate `ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PERMISSION_GRANTED` in `LifecycleEventObserver` on `ON_RESUME`.

2. **`FND-018` (`HIGH` | `Confirmed`):** **UI Thread Use-After-Recycle Race on `Bitmap` Instances in `PdfScannerViewModel`**
   - **Location:** `app/src/main/java/com/example/scanner/PdfScannerViewModel.kt:558,889-891,916-918,944` and `DocumentReviewView.kt:313`
   - **Evidence:** `PdfScannerViewModel` calls `.recycle()` synchronously inside `_uiState.update { ... }` blocks while Compose frames (`DocumentReviewView.kt:313`, which lacks `!thumbnail.isRecycled` before `thumbnail.asImageBitmap()`) may still have an in-flight render frame referencing the old `Bitmap`.
   - **Impact:** Causes fatal `java.lang.RuntimeException: Canvas: trying to use a recycled bitmap` crashes during rapid page edit, rotate, delete, or discard transitions.
   - **Remediation Direction:** Clear references in state first and allow GC/deferred post-frame disposal, or check `!bitmap.isRecycled` / avoid eager `.recycle()` on bitmaps emitted into `StateFlow`.

3. **`FND-020` (`MEDIUM` | `Confirmed`):** **Per-Frame ~30fps Heap Allocation in CameraX `ImageAnalysis` & Large-Image Memory Risks**
   - **Location:** `ScannerCameraView.kt:700-715`; `ImageUtils.kt:31-33`; `PdfUtils.kt:140-150`
   - **Evidence:** `analyzeFrameForEdges` allocates `ByteArray(buffer.remaining())` on every live camera frame (high GC churn on low-end API 26–30 devices). Separately, `ImageUtils.addWatermark` (`ImageUtils.kt:31`) decodes `baseImageUri` without `inJustDecodeBounds`/`inSampleSize` or EXIF orientation, and `PdfUtils.combineImagesToPdf` (`PdfUtils.kt:141`) loads raw multi-megabyte image byte arrays sequentially via `readBytes()`.
   - **Remediation Direction:** Reuse a single luminance buffer in `ImageAnalysis`; apply `inJustDecodeBounds` + `inSampleSize` + `ExifInterface` normalization in `ImageUtils.addWatermark` and `combineImagesToPdf`.

4. **Strengths Verified:**
   - CameraX `PreviewView` + `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`) + `ImageCapture` cleanly unbinds on `ON_PAUSE`/dispose (`ScannerCameraView.kt:316-320`).
   - Export (`ScannerExportView` + `ScannerPdfEngine` + `ScannerShareHelper`) handles multi-page PDF (Fixed A4 with aspect preservation), multi-image sharing via `ACTION_SEND_MULTIPLE` + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION`, and single-file SAF saving accurately.
   - `PdfScannerViewModel` keeps state across screen rotation (unlike SAF screens), though process death clears in-memory pages and `MainActivity.onCreate` sweeps scratch files on cold launch.

---

## 11. Accessibility (TalkBack, Contrast, Touch Targets, Font Scaling) & Material 3 / Candy Brutalism Audit

1. **Interactive Touch Target Audit (`FND-019` | `HIGH` | `Confirmed`):**
   - **Passing Controls:** `CandyIconButton` (`CandyComponents.kt`) and `CandyPillButton` enforce `sizeIn(minWidth = 48.dp, minHeight = 48.dp)` even when `visualSize = 36.dp`/`38.dp` or `visualHeight = 34.dp`/`36.dp`/`40.dp`. `StitchSelectedDocumentCard` `"Change"` (`ToolChrome.kt:600`), `FlippBottomNavBar`, `EditPdfScreen` tool cards (`76.dp`), and shape chips (`48.dp`) all meet >= 48dp.
   - **Failing Touch Targets (`< 48.dp`):**
     - `PageEditView.kt:594`: `Slider(..., modifier = Modifier.fillMaxWidth().height(36.dp))` — explicitly constrains Material 3 `Slider` height to **36dp**, violating WCAG 2.1 AA / Google Play Accessibility Scanner **48dp minimum touch target height**.
     - `PageAnnotateView.kt:416`: `Slider(..., modifier = Modifier.fillMaxWidth().height(36.dp))` — same **36dp** height violation.
     - `EditPdfScreen.kt:1094`: `SwatchPickerRow` circular color swatches use `.size(40.dp)` (**40dp x 40dp**, below 48dp minimum!).
     - `SignPdfScreen.kt` color/preset circles (verify whether `< 48.dp` or wrapped) — visually small swatch chips without 48dp minimum wrapper also reduce Play Accessibility Scanner pass score.
2. **Non-Drag Accessibility Alternatives Missing (`FND-019`):**
   - `SignPdfScreen.kt:906` (`sign_draggable_overlay`), `EditPdfScreen.kt:1035` (`draggable_text_note`), `PageEditView.kt` corner handles, and `PageAnnotateView.kt` canvas depend strictly on touch-drag `pointerInput` without TalkBack custom actions (`SemanticsActions`) or directional nudge buttons for Switch Access / keyboard users.
3. **Typography, Contrast & Reduced Motion (`PASS` with Font-Scaling Watchout):**
   - Light-only high-contrast Candy Brutalism theme (`InkColor = #111111` / `#0D0D0D` on `#FAF8F2` cream and pastel fills) passes WCAG AA text contrast cleanly (`StitchAccessibilityAuditTest` & `UiComponentsAccessibilityTest` exist specifically to assert roles, headings, descriptions, and bounds).
   - `CandyLoadingSpinner` and `StitchInlineProgressCard` honor `rememberPrefersReducedMotion()` cleanly.
   - **Typography Honesty (`D10`):** `app/src/main/res/font/` bundles 6 authentic weights of **Bricolage Grotesque** (`light`, `regular`, `medium`, `semibold`, `bold`, `extrabold`) + **Red Hat Mono** (`regular`), avoiding synthetic font downloads or runtime Google Fonts calls.
   - Fixed-height containers (`height(64.dp)` / `height(300.dp)` in `SignPdfScreen.kt:861`, compact pills) have not been verified at system `fontScale = 2.0x` on-device.

---

## 12. Build Configuration, Signing, Versioning, CI/CD, and Release Packaging Audit

1. **Application ID & Namespace Hygiene:**
   - `applicationId = "com.aistudio.flipp.zkxqpv"` (`app/build.gradle.kts:49`) — unique Play-safe package ID (NOT `com.example`), while Kotlin `namespace = "com.example"` (`line 8`).
   - **`FND-025` (`LOW` | `Confirmed`):** `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt:20` still asserts `assertEquals("com.example", appContext.packageName)`, which will **fail** any real `connectedAndroidTest` run against `applicationId = "com.aistudio.flipp.zkxqpv"`.
2. **Signing & Secrets (`app/build.gradle.kts:58-89` & `.github/workflows/release.yml`):**
   - Release signing reads `KEYSTORE_PATH` (default `"my-upload-key.jks"`), `STORE_PASSWORD`, `keyAlias = "upload"`, `KEY_PASSWORD` from environment variables. Zero hardcoded release keystore passwords or committed `.jks` files in repo.
   - `.github/workflows/release.yml` builds on `vX.Y.Z` tags, enforces monotonically increasing `versionCode = MAJOR*10000 + MINOR*100 + PATCH`, runs `testDebugUnitTest`, and produces `assembleRelease` + `bundleRelease`.
   - **Risk (`FND-005`):** Defaults (`versionCode = 1`, `versionName = "1.0.0-dev"` in `app/build.gradle.kts:19,38`) will ship a `"-dev"` versionName to Play Store if built manually without `-PversionName=... -PversionCode=...`. Always build Play Console AABs via CI tag workflow or explicit release Gradle properties.
3. **Code Bloat / Dead Legacy File (`FND-026` | `INFORMATIONAL`):**
   - `app/src/main/java/com/example/UiComponents.kt` (2,351 lines) retains unused legacy `BrutalistShadowBox`/`BrutalistButton`/`DropZone` composables alongside active thumbnail helpers (`loadPdfThumbnails`, `loadPdfPageBitmap`, `loadImageThumbnail`). While R8 (`isMinifyEnabled = true`) strips dead Composables in release, moving the 3 active helper functions out and deleting unused legacy code reduces maintenance surface and Lint noise (`UseKtx`).
   - `res/values/colors.xml:3-9` still contains 7 unused Android Studio template colors (`purple_200`, `teal_200`, etc.) flagged by Lint `UnusedResources`.

---

## 13. Google Play Console Store Listing, Graphics, Descriptions, and Assets Audit

| Asset File | Verified Specs | Compliance Check | Status |
|---|---|---|---|
| `store-assets/play-store-icon-512.png` | `512 × 512 px`, 8-bit, RGBA (32-bit), `37,418 bytes` (`36.5 KB` < 1 MB) | Meets Play 512x512 32-bit PNG spec & crisp branding | **PASS** (verify visual safety zone on Play rounded-square mask) |
| `store-assets/feature-graphic-1024x500.png` | `1024 × 500 px`, 8-bit, RGB (24-bit, **no alpha**), `88,152 bytes` (`86.1 KB` < 15 MB) | Meets Play exact `1024×500` 24-bit no-alpha PNG spec | **PASS** |
| `store-assets/short-description.txt` | 65 characters (`"Convert, edit, organize, and protect PDFs on your Android device."`) | Under 80-char limit; accurate, zero buzzwords (`"Free"`, `"#1"`, `"Best"`) | **PASS** |
| `store-assets/full-description.txt` | 1,225 bytes | **FAIL (`FND-003`):** Claims `"16 tools"`, omits **PDF Scanner**, says watermarks apply only `"to images"` | **FAIL (P0)** |
| `store-assets/privacy-policy.html` | 5,664 bytes (local HTML only) | **FAIL (`FND-002`):** Falsely claims `"source manifest requests no permissions"`; lacks HTTPS hosting & in-app link | **FAIL (P0)** |
| **Phone & Tablet Screenshots** | **0 files in `store-assets/`** | **FAIL (`FND-004`):** Play Console requires >= 2 phone screenshots (plus tablet/large-screen sets recommended) | **FAIL (P0)** |
| `res/mipmap-anydpi-v26/ic_launcher*.xml` | `<background>` + `<foreground>`, **no `<monochrome>`** | Lint `MonochromeLauncherIcon` (2 warnings); misses Android 13+ themed launcher icon styling | **LOW (`FND-027`)** |

---

## 14. Test Suite, Lint, and Verification Evidence Audit

### 14.1 Android Lint (`./gradlew :app:lintDebug`) — **PASSED (0 Errors, 52 Warnings)**
Executed successfully; full report parsed from `app/build/reports/lint-results-debug.html`:
- **0 Errors / 0 Security / 0 Fatal Accessibility Lint Errors.**
- **52 Warnings Breakdown:**
  - `DefaultLocale` (1): `PdfUtils.kt:513` (`String.format("%03d", ...)` without explicit `Locale.US`).
  - `RedundantLabel` (1): `AndroidManifest.xml:22` (`android:label` duplicated on `MainActivity`).
  - `MonochromeLauncherIcon` (2): `ic_launcher.xml:2`, `ic_launcher_round.xml:2`.
  - `UnusedResources` (7): `res/values/colors.xml:3-9` (`purple_*`, `teal_*`, `black`, `white`).
  - `ObsoleteSdkInt` (1): `res/mipmap-anydpi-v26` unnecessary `-v26` qualifier when `minSdk = 26`.
  - `UseKtx` (15): `DocumentEdgeDetector.kt:34`, `DocumentImageProcessor.kt:69,231`, `ImageUtils.kt:50,75`, `PdfUtils.kt:93,507,527`, `PerspectiveTransformer.kt:167,246,262`, `SignPdfScreen.kt:317`, `UiComponents.kt:2288,2319`.
  - `AndroidGradlePluginVersion` (2), `GradleDependency` (13), `NewerVersionAvailable` (11): Dependency/AGP update notices (`libs.versions.toml` / `gradle-wrapper.properties`).

### 14.2 Unit, Robolectric & Compose Test Execution Ledger

| Batch / Scope | Command / Classes | Result | Verified Counts & Evidence |
|---|---|---|---|
| **Batch 1 (Core/Validation)** | `./gradlew :app:testDebugUnitTest --tests "com.example.AndroidManifestTest" --tests "com.example.ScratchFileManagerTest" --tests "com.example.AppLoggerTest" --tests "com.example.ImageUtilsTest" --tests "com.example.ProtectPdfValidationTest" --tests "com.example.UnlockPdfValidationTest"` | **PASS** (49s) | `AndroidManifestTest` (4/4), `ScratchFileManagerTest` (16/16), `AppLoggerTest` (6/6), `ImageUtilsTest` (3/3), `ProtectPdfValidationTest` (6/6), `UnlockPdfValidationTest` (4/4) = **39 passed, 0 failed**. |
| **Batch 2 (UI / Accessibility / Regression)** | `StitchAccessibilityAuditTest`, `UiComponentsAccessibilityTest`, `CandyBrutalismHomeShellTest`, `FeatureScreensParityTest`, `EditPdfDragRegressionTest`, `EditPdfAnnotationGeometryTest` | **FAILED / TIMED OUT** (5m 59.995s `DEADLINE_EXCEEDED`) | **5 `AppNotIdleException` Failures** observed before RPC timeout: `EditPdfDragRegressionTest.draggingTextNoteContinuesUninterruptedAcrossMultipleSteps` (`:44`) and `FeatureScreensParityTest` (`mergePdfScreenRendersIdleStateCorrectly:51`, `pdfToTextScreenRendersIdleStateCorrectly:167`, `rearrangePdfScreenRendersIdleStateCorrectly:179`, `editPdfScreenRendersIdleStateCorrectly:203`). |
| **Batch 3 (`PdfUtils*` + Scanner)** | `PdfUtils*` + 2 scanner tests | **TIMED OUT** (`504 DEADLINE_EXCEEDED`) | Execution timed out due to container JVM/Robolectric load; results **Unverified** in this run. |
| **Batch 4 (Geometry/State/Edge)** | `EditPdfDragRegressionTest`, `EditPdfAnnotationGeometryTest`, `ScratchArtifactStateTest`, `DocumentEdgeAndPerspectiveTest` | **TIMED OUT** (`504 DEADLINE_EXCEEDED`) | Execution timed out in cloud runner; results **Unverified** in this run. |
| **Roborazzi Visual Regression (`VisualRoborazziScreenshotTest`, `Stitch*ScreenshotTest`)** | Not executed | **UNVERIFIED** | `roborazzi` plugin is commented out in `app/build.gradle.kts:4` for build speed. |
| **Release R8 Build (`bundleRelease` / `assembleRelease`)** | Not executed | **UNVERIFIED** | Blocked locally by absent `my-upload-key.jks` keystore and secrets. |

---

## 15. Unverified Items Requiring Physical Device or Play Console Validation

1. **Release-Minified R8 Runtime Verification:** Testing **all 17 tools** (especially `ProtectPdf` AES-256, `UnlockPdf`, `EditPdf`, `SignPdf`, `CompressPdf`, `PdfToWord`, `PDF Scanner` CameraX) inside a genuine `bundleRelease` (`isMinifyEnabled = true`, `isShrinkResources = true`) signed AAB via Android App Bundle `bundletool` / Play Internal Testing.
2. **Physical Hardware CameraX & 16 KB Device Testing:** Auto-edge detection framerate, flash toggle, rotation/EXIF orientation, camera-to-review bitmap memory stability, and runtime execution on a **16 KB page-size Android 15/16 device or emulator**.
3. **Edge-to-Edge, IME Keyboard & Display Cutout Layouts:** Verifying all 17 tools on compact phones (including 3-button nav + gesture nav), large tablets (`NavigationRail`), foldables, `fontScale = 2.0`, and soft keyboard open on API 35/36.
4. **Full CI Test Suite Green Run:** Re-running all 33 unit/Robolectric test classes in clean CI/local environment to confirm `EditPdfDragRegressionTest` and `FeatureScreensParityTest` pass without `AppNotIdleException`.
5. **Google Play Console External Checks:** Hosted `https://` privacy policy reachability, Data Safety form, App Content declarations (no ads, target audience/content rating, cryptographic export classification if applicable—AES PDF tools use standard JCE), upload key verification, and 12-tester closed test track (if personal account).

---

## 16. Prioritized Remediation Roadmap (P0 / P1 / P2 / P3)

### P0 — Mandatory Release Blockers (Must Complete Before Store Submission)
1. **Resolve `itextg:5.5.10` AGPLv3 & Open-Source Disclosure (`FND-001`):** Either replace `itextg` + `spongycastle:1.47.0.2` with permissive-licensed libraries OR ship full AGPLv3 `LICENSE` + third-party attributions (`OSS Licenses` view in Settings) + verifiable public source URL + CVE mitigation plan.
2. **Fix Privacy Policy & Host on HTTPS (`FND-002`):** Update `store-assets/privacy-policy.html` to disclose `CAMERA` permission and scanner processing; publish on a permanent public `https://` URL and add a clickable Privacy Policy link in Settings.
3. **Fix Store Listing Copy (`FND-003`):** Update `store-assets/full-description.txt` to state **17 tools**, document **PDF Scanner** (explaining Camera usage), and clarify **PDF + image** watermarking.
4. **Produce Play Store Screenshots (`FND-004`):** Capture >= 4 phone screenshots (and 7-inch/10-inch tablet screenshots) of live Candy Brutalism screens under `store-assets/`.
5. **Fix Compose `AppNotIdleException` Failures & Verify Release R8 (`FND-005`):** Diagnose and pass `EditPdfDragRegressionTest` + `FeatureScreensParityTest` + full `testDebugUnitTest`; run `:app:bundleRelease` and add explicit `proguard-rules.pro` rules for `com.itextpdf.**` and `org.spongycastle.**`, then test on device via Play Internal Testing.

### P1 — High-Priority Security, Crash & Correctness Fixes (Strongly Recommended Pre-Launch)
6. **Remove Plaintext Password from `Bundle` (`FND-006`):** Switch `UnlockPdfScreen.kt:111` to `remember`.
7. **Eliminate `TransactionTooLargeException` (`FND-009`):** Move `extractedText` (`PdfToTextScreen.kt:71`) and `textInput` (`TextToPdfScreen.kt:81`) out of `rememberSaveable`.
8. **Fix Main-Thread Compose State Updates (`FND-010`):** Wrap progress state writes in `withContext(Dispatchers.Main)` across `PdfToPngScreen`, `MergePdfScreen`, and `PdfToTextScreen`.
9. **Fix `MergePdfScreen` State Loss & Silent SAF Failures (`FND-011`):** Preserve `selectedPdfUris` across rotation; handle null `openOutputStream(uri)` in `PdfToTextScreen`; toast user if `CreateDocument` triggers after scratch expiry.
10. **Fix `ScannerCameraView` `ON_RESUME` Permission Re-check (`FND-012`) & Temp Capture Cleanup (`FND-013`):** Refresh `CAMERA` permission state on `ON_RESUME` and delete temp file on capture error.
11. **Remove Global `PdfReader.unethicalreading = true` (`FND-014`) & Add `try-finally` Cleanup (`FND-015`):** Clean up all `PdfUtils` streams/readers/writers safely.
12. **Fix `SignPdfScreen` Placement & Signature Thumbnail Downscaling (`FND-017`):** Use `PageViewport.fit` matching `EditPdfScreen` for signature preview coordinates; replace `inSampleSize = 8` in `loadImageThumbnail` with bounds-aware EXIF-corrected decoding + `!bmp.isRecycled` checks.
13. **Eliminate `PdfScannerViewModel` Recycled-Bitmap UI Race (`FND-018`) & Downsample `ImageUtils`/`combineImagesToPdf` (`FND-016`, `FND-020`):** Stop synchronous `.recycle()` inside `StateFlow.update`; add `inSampleSize` + EXIF handling to `ImageUtils.addWatermark` and `combineImagesToPdf`; fix PNG detection via ContentResolver MIME type rather than `.endsWith("png")`.

### P2 — Accessibility, Unicode & UX Polish
14. **Fix Sub-48dp Touch Targets & Drag Alternatives (`FND-019`):** Increase `PageEditView` & `PageAnnotateView` `Slider` heights from `36.dp` to `>= 48.dp`; wrap `EditPdfScreen` `40.dp` color swatches in `48.dp` targets; add TalkBack/Switch-Access nudge actions for signature & text-note positioning.
15. **Support Non-Latin UTF-8 Text in PDF Generation (`FND-021`):** Replace `BaseFont.WINANSI` in `textToPdf`, `addWatermarkToPdf`, and `stampAnnotationsOnPdfPages` with a Unicode/Identity-H TTF font so non-ASCII languages do not silently disappear.
16. **Lazy Lists & Rotated Page Number Geometry (`FND-022`):** Convert `DeletePdfPagesScreen` page grid to `LazyVerticalGrid`; use `getPageSizeWithRotation` in `addPageNumbers`; add `imePadding()` to input tool screens (`FND-023`).

### P3 — Hygiene, Lint & Maintainability
17. **Clean Up Packaging & Lint Warnings (`FND-024`–`FND-027`):** Remove redundant `android:label` on `MainActivity`; update `ExampleInstrumentedTest.kt:20` package assertion to `"com.aistudio.flipp.zkxqpv"`; add `<monochrome>` adaptive icon layer; remove unused `UiComponents.kt` dead composables and `res/values/colors.xml` template colors; gate `AppLogger.d`/`i` on `BuildConfig.DEBUG` (`FND-007`); use `Theme.Material.Light.NoActionBar` (`#FAF8F2` windowBackground) in `themes.xml`.

---

## 17. Pre-Submission Release Checklist

- [ ] **AGPLv3 / Third-Party Licensing:** Legal strategy chosen, `LICENSE` + `THIRD_PARTY_LICENSES` committed, Settings OSS notice/source link verified (`FND-001`).
- [ ] **Privacy Policy Live:** Updated `privacy-policy.html` (disclosing `CAMERA` permission + local scanner flow) hosted on public `https://` URL and linked in Play Console & Settings (`FND-002`).
- [ ] **Store Assets Complete:** `full-description.txt` updated to 17 tools + PDF Scanner (`FND-003`); >= 4 phone screenshots & tablet screenshots captured (`FND-004`).
- [ ] **Code & Tests Clean:** All 33 unit/Robolectric tests pass without `AppNotIdleException` (`FND-005`); `lintDebug` 0 errors; P1 security/stability fixes (`FND-006`–`FND-018`) merged.
- [ ] **Signed Release AAB Built:** `./gradlew :app:bundleRelease` built with CI tag (`vX.Y.Z`, proper `versionCode` & non-`-dev` `versionName`), R8 rules verified, zero `MissingRules` runtime crashes.
- [ ] **On-Device Smoke Test Passed:** Installed release AAB via `bundletool` / Play Internal Testing on physical Android 8–16 device (plus 16 KB page-size check) and tested all 17 tools end-to-end.
- [ ] **Play Console Declarations Completed:** Data Safety (`No data collected/shared`), App Access (no login), Ads (`No`), Content Rating, Target Audience, Store Settings, and Closed Testing track (if personal developer account).

---

## 18. Appendix: Evidence Index & Audited Files

- **Build & CI:** `build.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `app/proguard-rules.pro`, `.github/workflows/release.yml`, `settings.gradle.kts`, `gradle.properties`.
- **Manifest & XML Resources:** `app/src/main/AndroidManifest.xml`, `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`, `app/src/main/res/xml/{file_paths,backup_rules,data_extraction_rules}.xml`, `app/src/main/res/values/{strings,themes,colors,ic_launcher_background}.xml`, `app/src/main/res/mipmap-anydpi-v26/{ic_launcher,ic_launcher_round}.xml`, `app/src/main/res/font/*`.
- **Core App & Engines (`app/src/main/java/com/example/`):** `MainActivity.kt`, `AppLogger.kt`, `FileUtils.kt`, `ImageUtils.kt`, `PdfUtils.kt`, `ScratchFileManager.kt`, `ScratchArtifactState.kt`, `EditPdfAnnotationGeometry.kt`, `EditPdfAnnotationViewModel.kt`, `UiComponents.kt`.
- **Screens (`app/src/main/java/com/example/screens/`):** `FlippToolCatalog.kt`, `HomeShellScreens.kt`, `ToolsFilesSettingsScreens.kt`, `AddPageNumScreen.kt`, `AddWatermarkScreen.kt`, `CompressPdfScreen.kt`, `DeletePdfPagesScreen.kt`, `EditPdfScreen.kt`, `ImagesToPdfScreen.kt`, `MergePdfScreen.kt`, `PdfToPngScreen.kt`, `PdfToTextScreen.kt`, `PdfToWordScreen.kt`, `ProtectPdfScreen.kt`, `RearrangePdfScreen.kt`, `SignPdfScreen.kt`, `SplitPdfScreen.kt`, `TextToPdfScreen.kt`, `UnlockPdfScreen.kt`.
- **Scanner & UI System (`scanner/` & `ui/`):** `PdfScannerViewModel.kt`, `ScannerModels.kt`, `ScannerPdfEngine.kt`, `ScannerShareHelper.kt`, `DocumentEdgeDetector.kt`, `DocumentImageProcessor.kt`, `PerspectiveTransformer.kt`, `ScannerCameraView.kt`, `DocumentReviewView.kt`, `PageEditView.kt`, `PageAnnotateView.kt`, `ScannerExportView.kt`, `PdfScannerScreen.kt`, `CandyComponents.kt`, `CandyIcons.kt`, `ToolChrome.kt`, `ToolHeroIllustrations.kt`, `Color.kt`, `DesignTokens.kt`, `Theme.kt`, `Type.kt`.
- **Store Assets & Reports:** `store-assets/{short-description.txt,full-description.txt,privacy-policy.html,play-store-icon-512.png,feature-graphic-1024x500.png,feature-graphic-1024x500.svg}`, `app/build/reports/lint-results-debug.html`, `app/build/test-results/testDebugUnitTest/TEST-*.xml`.
