# Flipp-App — Phase 4B.7 R8 & ART Runtime Report

**Date:** 2026-12-21  
**Scope:** Workstream C — `r8Validation` APK signing verification, harness expansion, R8 shrinking/obfuscation verification, `release` R8 isolation, and ART execution status.  
**Decision Impact:** R8 compilation, signing, packaging, and expanded harness reachability **passed**, while on-device Android ART launch/execution of `app-r8Validation.apk` remains **NOT EXECUTED / BLOCKED BY ENVIRONMENT**.

---

## 1. Stage-by-Stage Evidence Separation

| Stage | Status | Concrete Evidence |
|---|---|---|
| **1. `r8Validation` build & R8 shrinking (`:app:assembleR8Validation`)** | **Executed and passed** | Exit `0`; `app/build/outputs/apk/r8Validation/app-r8Validation.apk` = **`5,177,860` B**; `minifyR8ValidationWithR8/classes.dex` = **`4,217,020` B** (single DEX); `lintVitalR8Validation` passed. |
| **2. Production `release` R8 compilation (`:app:minifyReleaseWithR8`)** | **Executed and passed** | Exit `0`; `minifyReleaseWithR8/classes.dex` = **`3,667,056` B** (`r8Validation` delta `+549,964` B for reachable pilot paths). Release mapping confirms zero `PdfBoxProductionAdapter`, `PDDocument`, `ProductionPdfEngineRouter`, or `Phase4B6ValidationActivity`. |
| **3. `app-r8Validation.apk` signing verification (`apksigner`)** | **Executed and passed** | Signed by **`debugConfig`** (`debug.keystore`) via `initWith(getByName("debug"))`; **APK Signature Scheme v2 verified** (`CN=Android Debug, O=Android, C=US`, cert SHA-256 `f89f058fe8bb5da857ee771a7891ba77440ff9a248a910b681ce9a8ed8a2f5bd`, RSA 2048-bit, pubkey SHA-256 `7845634185c0fead9aef51bc28a9f712be5eba4b6368a890932c5c7c0958ea9d`). |
| **4. Production `release` APK packaging (`:app:assembleRelease`)** | **Executed and failed** *(Expected environment blocker)* | `49` of `50` tasks succeeded (`minifyReleaseWithR8`, `lintVitalRelease`, `optimizeReleaseResources`); failed solely at `:app:packageRelease` due to absent `/app/applet/my-upload-key.jks`. No upload key was created or substituted. |
| **5. Static DEX, asset & `mapping.txt` inspection** | **Executed and passed** | Verified `Phase4B6ValidationActivity` retained in `r8Validation` (`aapt_rules.txt`) and **absent** from `debug` & `release` merged manifests; **`112` PdfBox assets** (`assets/com/tom_roush/...`) packaged; **`0` `com.gemalto.jp2.*` classes** in DEX; R8 obfuscated `PdfBoxProductionAdapter -> ut1`, `ProductionPdfEngineRouter -> h32`, `PilotPasswordCredential -> pz1`, `JPXFilter -> g21`, `StandardSecurityHandler -> em2`, `PublicKeySecurityHandler -> l42`. |
| **6. Installation & ART execution (`app-r8Validation.apk`)** | **Not executed / Blocked by environment** | Blocked by `0` connected Android devices/emulators (`adb devices -l` empty, no `emulator`, no `system-images`, no `/dev/kvm`). |
| **7. Signed production `app-release.apk` ART execution** | **Not executed / Blocked by environment** | Blocked by absent `/app/applet/my-upload-key.jks` AND absent Android device/emulator. |

---

## 2. Signing & Installability Resolution (Workstreams C1 & C2)

- **Inspected `app/build.gradle.kts`:** `buildTypes.r8Validation` (`lines 90–97`) uses `initWith(getByName("debug"))`, therefore automatically inheriting `signingConfigs.getByName("debugConfig")` (`debug.keystore`, conditional on `rootProject.file("debug.keystore").exists()`).
- **Verified with `/opt/android/sdk/build-tools/36.0.0/apksigner verify --verbose --print-certs`:** `app-r8Validation.apk` is already valid **APK Signature Scheme v2** signed for internal ART installation **without any Gradle modification** and without altering `release` or `debugConfig` signing configs.
- **Explicit signing caveat:** Debug-signed `app-r8Validation.apk` is suitable strictly for internal R8/ART verification and is **not** a signed production release.

---

## 3. Expanded `Phase4B6ValidationActivity` Reachability Under R8 (Workstream C3)

`app/src/r8Validation/java/com/example/pdfengine/validation/Phase4B6ValidationActivity.kt` (`android:exported="false"`) was expanded to exercise all Workstream C3 checks once launched on ART:
1. Confirms default pilot flags stay `false` and default `ProductionPdfEngineRouter()` selects `ITEXTG`.
2. Verifies `pilotRouter.inspectMetadata`, `pilotRouter.inspectEncryption`, and `pilotRouter.extractText` (`"R8_VALIDATION_MARKER"`) on plain `/JPXDecode`, R=5, and R=6 inputs.
3. Executes R=5 & R=6 single-password unlocks (`Uri.fromFile`), then **reopens** both unlocked files with BOTH `pilotRouter` and `ItextGProductionAdapter` + `PDDocument` to verify `!isEncrypted`, readable `"R8_VALIDATION_MARKER"` text, and preserved `COSName.JPX_DECODE` XObject stream.
4. Verifies wrong (`InvalidPassword`), empty `""` (`MissingPassword`), and `null` (`MissingPassword`) rejections leave `0` output bytes, plus safe `toUserMessage(...)`.
5. Verifies external split-password R=6 rejection on user-only (`InvalidPassword`, `0` bytes) and success on owner-password (`authenticatedAsOwner == true`, reopened `!isEncrypted`).
6. Exercises both direct `FilterFactory.INSTANCE.getFilter(COSName.JPX_DECODE).decode(...)` (`MissingImageReaderException`) and `/Filter /JPXDecode` content-stream text extraction (`ProcessingFailure` wrapping `MissingImageReaderException`).
7. Exercises `pdfBox.runWithJpxCodecGuard` to confirm `NoClassDefFoundError("com/gemalto/jp2/JP2Decoder")` wraps to `MissingImageReaderException` while unrelated `UnsatisfiedLinkError("unrelated_native_lib")` propagates cleanly without suppression.
8. Confirms `!PdfReader.unethicalreading` and `0` leftover `pdfbox_pilot` scratch entries.

**Remaining Runtime Risk (Inferred but not directly verified until ART launch):** Confirm on physical ART hardware that R8 `isMinifyEnabled = true` + `isShrinkResources = true` preserves runtime instantiation of PdfBox security handlers, BouncyCastle `jdk15to18` (`1.87`) R=6 KDF/ciphers, and `PDFBoxResourceLoader.init` asset lookups without `NoSuchMethodException`, `ClassNotFoundException`, or `VerifyError`.
