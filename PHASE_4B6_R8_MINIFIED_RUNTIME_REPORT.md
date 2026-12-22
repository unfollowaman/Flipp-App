# Flipp-App — Phase 4B.6 R8 / Minified Runtime Report

**Date:** 2026-12-21  
**Scope:** Workstream E — R8 configuration, non-production `r8Validation` minified harness, static APK/mapping inspection, and runtime verification status.

---

## 1. Stage-by-Stage Separation of R8 Evidence

| R8 Stage | Status | Result & Artifact Evidence |
|---|---|---|
| **1. Production `release` R8 compilation (`:app:minifyReleaseWithR8`)** | **Tested and passed** | Exit `0`; `app/build/intermediates/dex/release/minifyReleaseWithR8/classes.dex` = `3,667,056` B. Default `release` keeps pilot flags `false`. |
| **2. Isolated `r8Validation` minified APK build (`:app:assembleR8Validation`)** | **Tested and passed** | Exit `0`; `app/build/outputs/apk/r8Validation/app-r8Validation.apk` = `5,046,788` B; `minifyR8ValidationWithR8/classes.dex` = `3,951,360` B (`+284,304` B over `release` due to retained pilot graph); `lintVitalR8Validation` passed. |
| **3. Static inspection of `r8Validation` outputs (`mapping.txt`, `aapt_rules.txt`, `configuration.txt`, APK zip)** | **Tested and passed** | Verified AAPT generated keep rule ONLY for `Phase4B6ValidationActivity` (zero rules added to `proguard-rules.pro`); R8 retained & obfuscated `PdfBoxProductionAdapter` (`ko1`), `ProductionPdfEngineRouter` (`px1`), `JPXFilter` (`bz0`), `PublicKeySecurityHandler` (`vy1`), and PdfBox's consumer `SecurityHandler` subclass rule (`com.tom_roush.pdfbox.pdmodel.encryption.SecurityHandler`). Zero `JP2Decoder`/`JP2Encoder` classes packaged; zero unexpected `.so` libraries; `CAMERA` + `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` only. |
| **4. Production `release` APK packaging (`:app:assembleRelease`)** | **Tested and failed** *(Expected environment blocker)* | Failed strictly at `:app:packageRelease`: missing `/app/applet/my-upload-key.jks`. |
| **5. Android ART execution of `app-r8Validation.apk` or signed `app-release.apk`** | **Not testable in current environment** | Blocked: no Android device/emulator (`adb devices` empty) and no upload keystore for `release`. |

---

## 2. Non-Production `r8Validation` Harness Architecture

- Added `create("r8Validation")` in `app/build.gradle.kts` inheriting `debug` signing (`debug.keystore`), setting `isDebuggable = false`, `isMinifyEnabled = true`, `isShrinkResources = true`, and applying `proguard-rules.pro`.
- Did **not** modify `signingConfigs` (`release`, `debugConfig`), `buildTypes.release`, `buildTypes.debug`, or add any `productFlavors`.
- Added `app/src/r8Validation/AndroidManifest.xml` (`Phase4B6ValidationActivity` with `android:exported="false"`, no launcher intent-filter) and `Phase4B6ValidationActivity.kt` in `app/src/r8Validation/` ONLY — confirmed absent from `app-debug.apk` and `app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml`.
- Inside `Phase4B6ValidationActivity.runSelfCheck(context)`:
  - Checks default flags remain `false` and `ProductionPdfEngineRouter()` resolves `ITEXTG`.
  - Constructs flag-enabled `ProductionPdfEngineRouter`, embeds `/JPXDecode`, unlocks Flipp R=5 and PdfBox R=6, asserts `InvalidPassword` on wrong password and split-password user-only attempt, asserts `MissingImageReaderException` at `FilterFactory.INSTANCE.getFilter(COSName.JPX_DECODE).decode(...)`, and asserts `0` leftover scratch files.

---

## 3. R8 Rules & Reflection / Reachability Notes

- `app/proguard-rules.pro` retains strictly 3 narrow `-dontwarn` directives:
  - `-dontwarn com.itextpdf.license.LicenseKey`
  - `-dontwarn com.gemalto.jp2.JP2Decoder`
  - `-dontwarn com.gemalto.jp2.JP2Encoder`
- Consumer rules from `pdfbox-android-2.0.27.0` (`proguard.txt`) automatically supply:
  - `-keep,allowobfuscation class * extends com.tom_roush.pdfbox.pdmodel.encryption.SecurityHandler`
  - `-keep,allowobfuscation class com.tom_roush.pdfbox.pdmodel.documentinterchange.** { *; }`
- **Remaining runtime assumption requiring real ART execution (Inferred but not directly verified):** Confirm under ART runtime in `app-r8Validation.apk` that Bouncy Castle `jdk15to18` (`1.87`) AES-256 `R=6` KDF/cipher paths, `PDFBoxResourceLoader.init` APK asset reads (`assets/com/tom_roush/...`), and `StandardSecurityHandler` instantiation execute cleanly without missing shrunk reflection targets under full R8 optimization (`isMinifyEnabled = true`, `isShrinkResources = true`).
