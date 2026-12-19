# Phase 3 — Prototype Implementation Report

**Module:** `:pdf-engine-prototype` (standalone `com.android.library`, strictly decoupled from `:app`)  
**Namespace:** `com.example.pdfprototype`  
**Verification Scope:** JVM / Robolectric 4.16.1 (`@Config(sdk = [34])`, `GraphicsMode.NATIVE`) + AAR build (`assembleDebug`). **NOT executed on a physical Android device, emulator, or ART runtime.**

---

## 1. Module Isolation & Build Configuration

The prototype lives in its own Android library module (`:pdf-engine-prototype`) with **zero references from `:app`**.

- **Modified root/catalog files (prototype-only additions):**
  - `settings.gradle.kts` — added `include(":pdf-engine-prototype")`.
  - `build.gradle.kts` — added `alias(libs.plugins.android.library) apply false` (resolves AGP 9.1.1 plugin classpath).
  - `gradle/libs.versions.toml` — added `# Prototype-only (:pdf-engine-prototype) — NOT used by :app` entries:
    - `pdfboxAndroid = "2.0.27.0"` (`com.tom-roush:pdfbox-android:2.0.27.0`)
    - `bouncycastle = "1.87"` (`bcprov-jdk15to18`, `bcpkix-jdk15to18`, `bcutil-jdk15to18`)
    - `android-library` plugin alias
- **Zero `:app` source, dependency, manifest, or test files modified.**
- **Leakage check verified:**
  ```text
  ./gradlew :app:dependencies --configuration releaseRuntimeClasspath --no-daemon | grep -iE "pdfbox|bouncycastle|qpdf|pdf-engine-prototype"
  CLEAN: zero prototype deps in :app releaseRuntimeClasspath
  ```

---

## 2. Prototype Files Created

| File | Lines | Purpose |
|------|-------|---------|
| `pdf-engine-prototype/build.gradle.kts` | 64 | Standalone library config (`compileSdk 36.1`, `minSdk 26`, Java 11, BC `1.87` pinned in prototype only, `maxHeapSize = "1536m"`, `showStandardStreams = true`) |
| `pdf-engine-prototype/src/main/AndroidManifest.xml` | 2 | Empty `<manifest />` (zero permissions) |
| `pdf-engine-prototype/src/main/kotlin/com/example/pdfprototype/PdfEngineContracts.kt` | 244 | `PdfEngineId`, `PdfOperation`, `CapabilitySupport`, `PdfPageInfo`, `PdfDocumentMetadata`, `PdfEngineResult` (with `sealed class Failure : PdfEngineResult<Nothing>()`), `PasswordCredential` (zeroing `CharArray`/UTF-8 buffers, redacted `toString()`), `PdfInput`, `PdfOutputSink`, `PdfEngineAdapter`, bounded sizing & byte-counting helpers |
| `pdf-engine-prototype/src/main/kotlin/com/example/pdfprototype/PdfRendererAdapter.kt` | 191 | Real `android.graphics.pdf.PdfRenderer` wrapper; maps `SecurityException` to `EncryptedInputRequired`, returns `UnsupportedOperation` for non-render ops |
| `pdf-engine-prototype/src/main/kotlin/com/example/pdfprototype/ItextGPrototypeAdapter.kt` | 362 | Real `com.itextpdf:itextg:5.5.10` baseline adapter (zero `unethicalreading` mutation; resolves indirect `/Encrypt` dict with `cryptoMode` fallback for `V`/`R`) |
| `pdf-engine-prototype/src/main/kotlin/com/example/pdfprototype/PdfBoxPrototypeAdapter.kt` | 387 | Real `PdfBox-Android 2.0.27.0` wrapper (`PDFBoxResourceLoader.init`, `MemoryUsageSetting.setupTempFileOnly(tempDir)`, no global `Security.removeProvider("BC")`, AES-256 `R=6`, `hasExistingSignatures()`) |
| `pdf-engine-prototype/src/main/kotlin/com/example/pdfprototype/QpdfPrototypeAdapter.kt` | 108 | Honest JNI boundary contract attempting `System.loadLibrary("flipp_qpdf_jni")`, reporting `CapabilitySupport.NOT_VERIFIED`, returning `BackendUnavailable` (zero mocks) |
| `pdf-engine-prototype/src/main/kotlin/com/example/pdfprototype/HybridPdfEngineRouter.kt` | 167 | Explicit capability-based routing (`TARGET_HYBRID_POLICY` and `INTERIM_NO_NDK_POLICY`) with zero silent fallback |
| `pdf-engine-prototype/src/test/kotlin/com/example/pdfprototype/PdfFixtureFactory.kt` | 385 | Synthetic fixture generator covering all test classes below |
| `pdf-engine-prototype/src/test/kotlin/com/example/pdfprototype/HybridPrototypeComparisonTest.kt` | 418 | 7 Robolectric comparison & benchmark tests |
| **Total** | **2,328** | Isolated prototype codebase |

---

## 3. Representative Fixtures (`PdfFixtureFactory.kt`)

| Fixture | Purpose |
|---------|---------|
| `simpleText` | 1-page English text baseline (`"Flipp Phase 3"`) |
| `mergeCompanion` | 2-page companion for merge validation (`1p + 2p -> 3p`) |
| `multiPage20` | 20-page uncompressed text PDF with `PAGE_MARKER_01..20` |
| `imageHeavy8` | 8-page image-embedded PDF |
| `scanned10` | 10-page scanned-style raster PDF (~575 KB) |
| `hindiUnicode` | Latin extended (`café`, `€100`) + Devanagari (`नमस्ते`, `हिन्दी`) embedded with `DejaVuSans.ttf` + `NotoSansDevanagari-VF.ttf` |
| `mixedPageSizes` | 4 pages including Legal (`612 x 1008 pt` at index 2) |
| `rotatedAndCropped` | 4 pages with rotations `[0, 90, 180, 270]` and CropBox `500 x 680 pt` |
| `encryptedR5Itext` | AES-256 `V=5, R=5` encrypted by iTextG `5.5.10` |
| `encryptedR6PdfBox` | AES-256 `V=5, R=6` encrypted by PdfBox-Android `2.0.27.0` |
| `largeDoc50` | 50-page structural/compression PDF (~144 KB) |
| `alreadyObjStm` | Pre-compressed `ObjStm` PDF (17,730 B) to test bloat regression |
| `signedStub` | Stub PDF containing a `/Sig` field for signature detection |
| `corrupted` | Invalid byte payload |
| `emptyFile` | 0-byte file |

---

## 4. Exact Verification Commands & Results

| Command | Result |
|---------|--------|
| `./gradlew :pdf-engine-prototype:assembleDebug --no-daemon` | **PASS** (clean AAR build) |
| `./gradlew :pdf-engine-prototype:testDebugUnitTest --no-daemon` | **PASS** — **7/7 tests passed**, `0` failed, `0` skipped (`33s`) |
| `./gradlew :app:testDebugUnitTest --no-daemon` (within combined command, verified via XML reports) | **PASS** — **`38` suites, `244` tests, `0` failures, `0` errors, `0` skipped** |
| `./gradlew :app:assembleDebug --no-daemon` (verified output APK) | **PASS** — `app/build/outputs/apk/debug/app-debug.apk` (**`15,494,299` bytes**, unchanged vs Phase 2) |
| `./gradlew :app:lintDebug --no-daemon` | **PASS** — **`0` Fatal, `0` Error, `61` Warnings** (`17s`) |
| `./gradlew :app:dependencies --configuration releaseRuntimeClasspath --no-daemon` grep | **PASS** — zero `pdfbox`, `bouncycastle`, `qpdf`, or `pdf-engine-prototype` dependencies |
| `grep` on `app/src/main/AndroidManifest.xml` & merged debug manifest | **PASS** — only `CAMERA` and `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (zero network or broad storage permissions) |

*Note on combined Gradle invocation:* Running `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon` in a single command hit the container stream timeout during `:app:lintAnalyzeDebugUnitTest` after `:app:assembleDebug` and `:app:testDebugUnitTest` had already completed. Re-running `:app:lintDebug --no-daemon` standalone completed in `17s` with exit code `0`.

---

## 5. Measured Benchmark Tables (Final Clean Run — JVM / Robolectric SDK 34)

> **Methodology caveat:** Single-run JVM timings with `System.gc()` before each op and coarse `totalMemory() - freeMemory()` heap deltas. Use for **relative directional comparison only**, not as Android ART device latency/RSS figures.

### 5.1 Lossless Compression (`ObjStm` Behavior)

| Fixture | Input Size | iTextG `5.5.10` | PdfBox-Android `2.0.27.0` |
|---------|-----------|-----------------|---------------------------|
| `multipage_20_uncompressed` | 20,562 B | **17,730 B (-13.77%)**, 38 ms, +1,024 KB | 21,075 B (**+2.49%**), 21 ms, +1,024 KB |
| `already_objstm` | 17,730 B | **17,729 B (-0.01%)**, 8 ms, +1,024 KB | 20,522 B (**+15.75%**), 26 ms, +1,536 KB |
| `scanned_10` | 575,278 B | **573,547 B (-0.30%)**, 13 ms, +5,899 KB | 575,867 B (**+0.10%**), 19 ms, +2,560 KB |
| `large_50` | 143,702 B | **135,738 B (-5.54%)**, 8 ms, +1,536 KB | 145,146 B (**+1.00%**), 14 ms, +2,560 KB |

**Finding:** `PdfBox-Android 2.0.27.0` expands PDFs on save because Apache PDFBox 2.0.x does not write compressed object streams (`ObjStm`). It must **not** replace lossless compression.

### 5.2 Structural Operations (Merge / Split / Delete)

| Operation | iTextG `5.5.10` | PdfBox-Android `2.0.27.0` |
|-----------|-----------------|---------------------------|
| Merge (`1p + 2p -> 3p`) | 1,733 B, 23 ms, +2,048 KB | 2,319 B, 14 ms, +1,049 KB |
| Split (`20p[5..10] -> 6p`) | 6,519 B, 5 ms, +512 KB | 3,082 B, 6 ms, +1,024 KB |
| Delete (`20p - {1,2,20} -> 17p`) | 17,571 B, 8 ms, +1,536 KB | 18,043 B, 21 ms, +1,024 KB |

### 5.3 Text Extraction & Unicode

| Test | iTextG `5.5.10` | PdfBox-Android `2.0.27.0` |
|------|-----------------|---------------------------|
| `multipage_20` extraction | 64 ms, +17,408 KB | **39 ms, +14,336 KB** |
| `hindiUnicode` (`DejaVuSans.ttf` + `NotoSansDevanagari-VF.ttf`) | `latin=true`, `hindi=true` | `latin=true`, `hindi=true` |

### 5.4 Rendering (Robolectric SDK 34 Caveat)

| Fixture | `PdfRendererAdapter` (Robolectric SDK 34 Shadow) | `PdfBoxPrototypeAdapter` |
|---------|--------------------------------------------------|--------------------------|
| `simple_text` | `InvalidDocument` (no-op shadow: `pageCount=0`), 3 ms | Valid bitmap `<= 1024px`, 76 ms, +6,682 KB |
| `image_heavy_8` | `InvalidDocument` (no-op shadow), 1 ms | Valid bitmap `<= 1024px`, 37 ms, +3,072 KB |
| `scanned_10` | `InvalidDocument` (no-op shadow), 1 ms | Valid bitmap `<= 1024px`, 21 ms, +2,586 KB |
| `large_50` | `InvalidDocument` (no-op shadow), 2 ms | Valid bitmap `<= 1024px`, 42 ms, +3,584 KB |

### 5.5 Encryption Cross-Matrix (`R=5` vs `R=6`)

- `iTextG` emitted: **`V=5, R=5`** (confirmed independently by `PdfBox` reading disk `/Encrypt` dict).
- `PdfBox-Android` emitted: **`V=5, R=6`**.
- `PdfBox-Android` read & unlocked **both** `R=5` and `R=6`.
- `iTextG` read `R=5` and **failed** on `R=6` with `InvalidDocument(engineId=ITEXTG, detail=Unknown encryption type R = 6)`.
- Wrong password cleanly returned `WrongPassword` on both engines; `PasswordCredential.toString()` returned `"PasswordCredential(***)"`.
- `iTextG` producer string observed: `iText® 5.5.10 ©2000-2015 iText Group NV (AGPL-version)`.

### 5.6 Historical External Reference Data (NOT Re-Run in Phase 3)
From earlier **Phase 0.6** records (Linux host, NDK `r28c` `28.2.13676358`, `QPDF v12.4.3` + static `libjpeg-turbo 3.1.3`):
- Stripped `.so` sizes: `arm64-v8a` `3.9 MB`, `armeabi-v7a` `2.6 MB`, `x86_64` `4.1 MB`, `PT_LOAD` `0x4000` (16 KB) aligned, dynamic deps limited to `libz`, `libm`, `libdl`, `libc`.
- Linux host compression on 7.8 MB scanned PDF: `61.9 ms`, `17.6 MB` RSS vs iTextG `422 ms`, `140 MB` RSS.
- **Verification status:** *Historical Phase 0.6 evidence only.* **Not re-verified in this Phase 3 container** (no NDK, `cmake`, `ninja`, or `qpdf` binary available) and **never executed on Android ART**.

---

## 6. Known Limitations & Pending Verification

1. **Android Device / ART Runtime:** No emulator, ADB, or physical device exists in this container. `PdfRenderer`, `PDFBoxResourceLoader` asset initialization on real APK storage, low-RAM device GC/OOM behavior, and 16 KB page-size `dlopen` are **PENDING**.
2. **Robolectric `PdfRenderer` Limitation:** SDK 34 uses a no-op `ShadowPdfRenderer` (`pageCount=0`, ignores encryption/corruption); SDK 36 crashes with `NoSuchMethodError: FileDescriptor.getOwnerId$()` inside `android.graphics.pdf.PdfProcessor.create`.
3. **QPDF Native Layer:** `libflipp_qpdf_jni.so` is unbuilt; `QpdfPrototypeAdapter` returns `BackendUnavailable` truthfully.
4. **Indic Shaping:** `FontBox 2.0.27` lacks OpenType `GSUB` (`GsubWorker`) shaping for authoring complex Devanagari conjuncts (extraction of pre-encoded Unicode succeeded).
5. **Single-Run Timing Variance:** JVM timings fluctuated across runs (e.g., iTextG `multipage_20` compress varied from `13 ms` to `38 ms` depending on JIT warmup/GC).
