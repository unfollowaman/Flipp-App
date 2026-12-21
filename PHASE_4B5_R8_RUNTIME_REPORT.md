# Flipp-App — Phase 4B.5 R8-Minified Reachability & Runtime Report

**Date:** 2026-12-21  
**R8 Compiler Verified:** `com.android.tools.r8.R8` `8.10.9-dev` (from `/opt/android/sdk/build-tools/36.0.0/lib/d8.jar`), run against Flipp's actual compiled release bytecode, `86` resolved unique `releaseRuntimeClasspath` class jars, `app/build/outputs/mapping/release/configuration.txt`, and `app/build/intermediates/aapt_proguard_file/release/processReleaseResources/aapt_rules.txt` inside a temporary `/tmp/r8_4b5_check` workspace (deleted after verification).

---

## 1. Narrow ProGuard / R8 Rule Change in `app/proguard-rules.pro`

Added strictly the two narrowly scoped `-dontwarn` rules for optional unbundled JPEG 2000 classes referenced by `PdfBox-Android 2.0.27.0`'s `JPXFilter`:
```proguard
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
```
- **What these rules do:** Suppress R8 missing-class compilation failures when `PdfBoxProductionAdapter` becomes reachable.
- **What these rules do NOT do:** They **do NOT provide JPEG 2000 runtime support**. Runtime decoding/encoding of JPX streams remains unsupported and is guarded safely in `PdfBoxProductionAdapter` via `MissingImageReaderException` and narrow `JPXFilter`/`jp2` `NoClassDefFoundError` handling.
- **Zero Blanket Keeps:** No `-keep class com.tom_roush.pdfbox.**` or `-keep class org.bouncycastle.**` rules exist anywhere in `app/proguard-rules.pro`.

---

## 2. R8 Compilation, `mapping.txt` & `usage.txt` Verification Results

Using a synthetic reachable caller (`Phase4B5ReachableCaller.exercise(Context, Uri, char[], OutputStream, boolean)`) invoking `ProductionPdfEngineRouter.inspectMetadata`, `extractText`, `inspectEncryption`, and `unlockPdf` with dynamic `usePdfBox` routing:

| Metric / Symbol | Baseline `:app:minifyReleaseWithR8` (Pilot Tree-Shaken) | Reachable Validation Harness (`R8 8.10.9-dev`) |
|---|---|---|
| **Exit Code** | `0` (Gradle **PASS**) | `R8_EXIT=0` (**PASS**, zero errors / zero missing classes) |
| **`classes.dex` Size** | **`3,667,056` B** (`3.50 MiB`) | **`4,489,816` B** (`4.28 MiB`, **`+822,760` B / `+0.78 MiB`**) |
| **`com.example.pdfengine.PdfBoxProductionAdapter`** | Tree-shaken | **Kept** (in `mapping.txt`) |
| **`com.example.pdfengine.ProductionPdfEngineRouter`** | Tree-shaken | **Kept** (in `mapping.txt`) |
| **`com.example.pdfengine.PilotPasswordCredential`** | Tree-shaken | **Kept** (in `mapping.txt`) |
| **`com.tom_roush.pdfbox.pdmodel.encryption.StandardSecurityHandler`** | Tree-shaken | **Kept** (via consumer rule) |
| **`com.tom_roush.pdfbox.pdmodel.encryption.PublicKeySecurityHandler`** | Tree-shaken | **Kept** (via consumer rule) |
| **`com.tom_roush.pdfbox.filter.MissingImageReaderException`** | Tree-shaken | **Kept** |
| **`com.tom_roush.pdfbox.filter.JPXFilter`** | Tree-shaken | Class retained (`FilterFactory` reference); unused JPX codec methods stripped (`usage.txt` = `true`) |
| **`com.tom_roush.pdfbox.pdmodel.PDDocument` & `PDFTextStripper`** | Tree-shaken | **Kept** |
| **`org.bouncycastle.*` Reachable Crypto Classes** | Tree-shaken | **`212` classes kept** (AES-256 R=5/R=6) |
| **Added Third-Party Code (`jp2-android`)** | None | **None (`0` native `.so` files added)** |

---

## 3. Signing & On-Device Minified ART Execution Status

- **Signed Release APK Packaging:** `:app:assembleRelease` passed **`49/50` tasks** (including `compileReleaseKotlin`, `lintVitalRelease`, `minifyReleaseWithR8`, `shrinkReleaseRes`) and failed strictly at `:app:packageRelease` due to missing `/app/applet/my-upload-key.jks` (`signingConfigData.storeFile`). No placeholder keystore was created.
- **R8-Minified Runtime Execution on ART:** **NOT VERIFIED** — no physical Android device or emulator exists in this container to execute the shrunk/obfuscated `classes.dex` on ART and verify reflective `SecurityHandler` / `PDFBoxResourceLoader` behavior end-to-end.
