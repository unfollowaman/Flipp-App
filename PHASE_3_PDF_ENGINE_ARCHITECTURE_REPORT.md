# Phase 3 — PDF Engine Architecture Report

**Project:** Flipp-App (offline-first, privacy-first Android PDF utility)  
**License:** GNU AGPL-3.0 (`LICENSE`)  
**Phase Status:** Architecture selected and isolated JVM/Robolectric prototype verified (`:pdf-engine-prototype`). **Production (`:app`) was NOT migrated.**

---

## 1. Executive Summary

Flipp's production module (`:app`) currently executes PDF manipulation and creation through **`com.itextpdf:itextg:5.5.10`** paired with **`SpongyCastle 1.47.0.2`**, and rasterization through Android's built-in **`android.graphics.pdf.PdfRenderer`**.

Because Phase 1 adopted **GNU AGPL-3.0** as Flipp's project license, `iTextG 5.5.10`'s AGPL-3.0 license is **now compatible** with Flipp (provided legal notices, source availability, and the iText producer line remain intact). Earlier Phase 0.5/0.6 documents evaluated a closed-source Flipp and are superseded on licensing. The case to modernize away from `iTextG 5.5.10` + `SpongyCastle 1.47.0.2` is therefore **technical, functional, and security-driven**:

1. **EOL Crypto & Missing AES-256 `R=6`:** Phase 3 prototype testing empirically proved `iTextG 5.5.10` writes AES-256 `R=5` (`V=5, R=5`) and **fails to read modern AES-256 `R=6`** (`InvalidDocument: Unknown encryption type R = 6`).
2. **Legacy Dependency Risk:** `iTextG 5.5.10` (2015) and `SpongyCastle 1.47.0.2` (2012) are unmaintained upstream and carry known historical vulnerabilities (e.g., `CVE-2017-9096` XXE on XML/XFA parsing paths; outdated JCE primitives).
3. **Architecture Leakage:** **12 UI screen files** directly import `com.itextpdf.text.exceptions.BadPasswordException`, coupling presentation code to iTextG internals.
4. **Unicode / Font Gaps:** Standard `BaseFont.WINANSI` defaults in legacy writers drop non-Latin glyphs (e.g., Devanagari/Hindi) unless embedded TrueType Unicode fonts are explicitly used.

**Recommended Target Architecture:** A **3-tier modular hybrid PDF engine** behind an engine-agnostic Kotlin contract (`PdfEngineAdapter` + capability-based `HybridPdfEngineRouter` with **zero silent fallback**):

1. **`Android PdfRenderer` (Apache-2.0, OS PDFium)** — Primary page rasterization, thumbnails, and preview rendering (`minSdk 26+`, zero added APK size).
2. **`PdfBox-Android 2.0.27.0` (Apache-2.0) + `BouncyCastle jdk15to18 1.87` (MIT)** — Authoring, overlay stamping (annotations/watermarks/page numbers/signatures), text extraction, metadata inspection, digital signature detection, and AES-256 `R=6` protect/unlock (temp-file backed via `MemoryUsageSetting.setupTempFileOnly`).
3. **`QPDF 12.4.3` (Apache-2.0, native JNI)** — Target engine for lossless structural optimization (`ObjStm`/cross-reference streams), merge, split, delete, reorder, and low-RSS structural repair — **deferred until NDK + 16 KB ELF page alignment + ART runtime gates are cleared**.

Until QPDF is built and verified on Android hardware, **production `:app` remains on `iTextG 5.5.10` + `PdfRenderer`**, and lossless compression (`ObjStm`) **must NOT move to `PdfBox-Android 2.0.x`**, which empirically bloated an already-compressed PDF by **+15.75%**.

---

## 2. Current Production Architecture Audit (`:app`)

### 2.1 Core PDF Dependencies
Verified from `gradle/libs.versions.toml` and `app/build.gradle.kts`:
- `com.itextpdf:itextg:5.5.10` (`app/build.gradle.kts:117`, `gradle/libs.versions.toml:20,55`)
- `com.madgag:scprov-jdk15on:1.47.0.2` (`app/build.gradle.kts:118`, `gradle/libs.versions.toml:21,56`)
- `com.madgag:scpkix-jdk15on:1.47.0.2` (`app/build.gradle.kts:119`, `gradle/libs.versions.toml:21,57`)
- Transitive runtime dep documented in Phase 1: `com.madgag:sc-light-jdk15on:1.47.0.2`
- `android.graphics.pdf.PdfRenderer` (platform API, `minSdk 26`)

### 2.2 Production Source Files & Code Findings
- `app/src/main/java/com/example/PdfUtils.kt` (**1,357 lines**) — monolithic PDF utility housing 22+ functions (rendering, count, merge, split, protect, unlock, sign, delete, reorder, compress, DOCX export, watermark, annotations, page geometry).
  - Unused leftover field: `private val unethicalReadingLock = Any()` at line `63` (residual from Phase 2 removal of `PdfReader.unethicalreading = true`).
  - Legacy / auxiliary helpers present: `convertPdfToPngZip` (line `80`), `splitPdfEveryNPages` (line `665`), `stampOverlayOnPdfPage` (line `1102`).
- `app/src/main/java/com/example/scanner/ScannerPdfEngine.kt` (**511 lines**) — uses iTextG (`PdfWriter`, `Document`, `Image`, `BadPasswordException` at line `16`/`126`) to assemble scanned A4 PDFs.
- **Presentation-layer coupling (`BadPasswordException`):** **12 screen files** directly import `com.itextpdf.text.exceptions.BadPasswordException`:
  1. `app/src/main/java/com/example/screens/AddPageNumScreen.kt:63`
  2. `app/src/main/java/com/example/screens/AddWatermarkScreen.kt:75`
  3. `app/src/main/java/com/example/screens/CompressPdfScreen.kt:64`
  4. `app/src/main/java/com/example/screens/DeletePdfPagesScreen.kt:73`
  5. `app/src/main/java/com/example/screens/EditPdfScreen.kt:109`
  6. `app/src/main/java/com/example/screens/MergePdfScreen.kt:64`
  7. `app/src/main/java/com/example/screens/PdfToPngScreen.kt:56`
  8. `app/src/main/java/com/example/screens/PdfToWordScreen.kt:55`
  9. `app/src/main/java/com/example/screens/RearrangePdfScreen.kt:68`
  10. `app/src/main/java/com/example/screens/SignPdfScreen.kt:105`
  11. `app/src/main/java/com/example/screens/SplitPdfScreen.kt:66`
  12. `app/src/main/java/com/example/screens/UnlockPdfScreen.kt:59`
- **Additional coupling:**
  - `PdfUtils.kt:24,745` and `ScannerPdfEngine.kt:16,126` import/catch `BadPasswordException`.
  - **17 test files** under `app/src/test/` reference `com.itextpdf` (16 import classes directly; `OpenSourceLicensesTest.kt:129` asserts the literal string `"com.itextpdf:itextg:5.5.10"` in notices).
  - `app/src/main/java/com/example/screens/OpenSourceLicensesScreen.kt:123` displays `"com.itextpdf:itextg:5.5.10"`.
- **R8 / ProGuard gap:** `app/build.gradle.kts:80-81` enables `isMinifyEnabled = true` and `isShrinkResources = true`, yet `app/proguard-rules.pro` (**17 lines**) contains **no keep rules** for `pdfbox`, `fontbox`, `bouncycastle`, `itextg`, or `spongycastle`.

### 2.3 All 17 Application Tools → Current Engine Dependency Map

| # | Tool | Primary Current Engine(s) | Key `PdfUtils` / Engine Entry Points |
|---|------|---------------------------|--------------------------------------|
| 1 | PDF Scanner | iTextG (`ScannerPdfEngine.kt`) | A4 PDF creation from scanned bitmaps |
| 2 | PDF to Images | `PdfRenderer` + iTextG (`BadPasswordException`/count) | `convertPdfToImages` (`545`), `convertPdfToPngZip` (`80`) |
| 3 | Images to PDF | iTextG | `combineImagesToPdf` (`150`) |
| 4 | PDF to Word (`.docx`) | iTextG (`PdfTextExtractor`) + XML writer | `convertPdfToWordDocx` (`951`), `escapeAndSanitizeXml` (`1003`) |
| 5 | PDF to Text | iTextG (`PdfTextExtractor`) | `extractTextFromPdf` (`471`) |
| 6 | Text to PDF | iTextG | `textToPdf` (`419`) |
| 7 | Compress PDF | iTextG (`PdfStamper.setFullCompression()`) | `compressPdf` (`922`) |
| 8 | Merge PDFs | iTextG (`PdfCopy`) | `mergePdfs` (`223`) |
| 9 | Split PDF | iTextG (`PdfCopy`) | `splitPdf` (`276`), `splitPdfEveryNPages` (`665`) |
| 10 | Rearrange PDF | iTextG (`PdfCopy`) | `reorderPdfPages` (`875`) |
| 11 | Delete Pages | iTextG (`PdfCopy`) | `deletePdfPages` (`829`) |
| 12 | Protect PDF | iTextG + SpongyCastle (`ENCRYPTION_AES_256` R=5) | `protectPdf` (`321`) |
| 13 | Unlock PDF | iTextG + SpongyCastle | `unlockPdf` (`755`), `isPdfEncrypted` (`723`) |
| 14 | Sign PDF | iTextG (`PdfStamper`) | `signPdf` (`777`) |
| 15 | Edit PDF | iTextG (`PdfStamper` + `PdfContentByte`) | `getPdfPageGeometry` (`1144`), `stampAnnotationsOnPdfPages` (`1170`) |
| 16 | Add Page Numbers | iTextG (`PdfStamper`) | `addPageNumbers` (`355`) |
| 17 | Add Watermark | iTextG (`PdfStamper`) | `addWatermarkToPdf` (`1025`), `stampOverlayOnPdfPage` (`1102`) |

---

## 3. Four-Engine Evaluation & Upstream Status (Verified Late 2026)

| Criterion | iTextG `5.5.10` (Current) | Android `PdfRenderer` | `PdfBox-Android 2.0.27.0` | `QPDF 12.4.3` (JNI Target) |
|-----------|---------------------------|-----------------------|---------------------------|----------------------------|
| **License** | GNU AGPL-3.0 + §7(a)/(b) | Apache-2.0 (AOSP) | Apache-2.0 | Apache-2.0 |
| **Upstream Status** | EOL (2015); superseded by iText 7/8 | Active OS component (PDFium) | Latest Android port **`2.0.27.0`** (based on Apache PDFBox `2.0.27`, Jan 2023). Upstream Apache PDFBox is at **`2.0.37`** (Jul 2026) and **`3.0.8`** (Jul 2026). | Active (`12.4.3`, fixes DoS vectors e.g. `CVE-2026-147285`) |
| **Crypto / JCE** | `SpongyCastle 1.47.0.2` (2012); **R=5 only** | Cannot decrypt on API 26–34 | `BouncyCastle jdk15to18 1.87` (MIT); **R=5 & R=6** | Built-in OpenSSL/GnuTLS or native crypto (no Java BC) |
| **Known CVEs / Notes** | Historical `CVE-2017-9096` (XXE on XML/XFA paths) | Patched via OS/Mainline updates | `CVE-2026-23907` & `CVE-2026-33929` affect `pdfbox-examples` only (`ExtractEmbeddedFiles`), **not** core library | Must track upstream C++ security releases & fuzzing |
| **APK Size Impact** | Already in `:app` | **0 B** (OS built-in) | Moderate (Java bytecode + font resources + BC `1.87`) | Native `.so` per ABI (**Historical Phase 0.6:** `arm64-v8a` ~3.9 MB stripped, `armeabi-v7a` ~2.6 MB, `x86_64` ~4.1 MB) |
| **Memory Profile** | High Java heap; in-memory object graphs | Native PDFium heap; bounded by bitmap size | Temp-file backed (`MemoryUsageSetting.setupTempFileOnly`) reduces Java heap spikes | Low native RSS (**Historical Phase 0.6 host:** ~17.6 MB vs ~140 MB iTextG on 7.8 MB PDF) |
| **Container Availability** | Resolved & verified | API present; **Robolectric SDK 34 Shadow is no-op** | Resolved & verified (`2.0.27.0` + `BC 1.87`) | **Not built in Phase 3 container** (no NDK, `cmake`, `ninja`, or `qpdf` installed) |

---

## 4. Capability Matrix (16 Core Operations)

Classification vocabulary: **FULLY_SUPPORTED**, **PARTIALLY_SUPPORTED**, **UNSUPPORTED**, **NOT_VERIFIED**.

| # | Operation | `iTextG 5.5.10` | `PdfRenderer` | `PdfBox-Android 2.0.27.0` | `QPDF 12.4.3` (JNI) |
|---|-----------|-----------------|---------------|---------------------------|---------------------|
| 1 | Inspect metadata / page boxes / rotation | FULLY_SUPPORTED (Phase 3 verified) | NOT_VERIFIED on device (Robolectric SDK 34 returns `0`) | FULLY_SUPPORTED (Phase 3 verified) | NOT_VERIFIED (no NDK) |
| 2 | Page rasterization / thumbnails | UNSUPPORTED | NOT_VERIFIED on device (`ShadowPdfRenderer` no-op on SDK 34; crashes SDK 36) | PARTIALLY_SUPPORTED (works; slower pure-Java) | UNSUPPORTED |
| 3 | Text extraction (Latin) | FULLY_SUPPORTED (Phase 3 verified) | UNSUPPORTED (API 26+) | FULLY_SUPPORTED (Phase 3 verified, ~1.7x faster on 20p) | UNSUPPORTED |
| 4 | Text extraction (Hindi / Devanagari) | PARTIALLY_SUPPORTED (extracts embedded Unicode; no shaping engine) | UNSUPPORTED | PARTIALLY_SUPPORTED (extracts embedded Unicode; FontBox 2.0.27 lacks OpenType `GSUB` shaping) | UNSUPPORTED |
| 5 | Merge PDFs | FULLY_SUPPORTED (Phase 3 verified) | UNSUPPORTED | FULLY_SUPPORTED (Phase 3 verified) | NOT_VERIFIED (target primary) |
| 6 | Split / extract page range | FULLY_SUPPORTED (Phase 3 verified) | UNSUPPORTED | FULLY_SUPPORTED (Phase 3 verified) | NOT_VERIFIED (target primary) |
| 7 | Delete pages | FULLY_SUPPORTED (Phase 3 verified) | UNSUPPORTED | FULLY_SUPPORTED (Phase 3 verified) | NOT_VERIFIED (target primary) |
| 8 | Reorder pages | FULLY_SUPPORTED (`:app` existing) | UNSUPPORTED | FULLY_SUPPORTED (API parity; not benchmarked in prototype) | NOT_VERIFIED (target primary) |
| 9 | AES-256 `R=5` read/unlock | FULLY_SUPPORTED (Phase 3 verified) | UNSUPPORTED | FULLY_SUPPORTED (Phase 3 verified) | NOT_VERIFIED |
| 10 | AES-256 `R=6` read/unlock | **UNSUPPORTED** (`Unknown encryption type R = 6`, Phase 3 verified) | UNSUPPORTED | FULLY_SUPPORTED (Phase 3 verified) | NOT_VERIFIED |
| 11 | AES-256 encrypt / protect | PARTIALLY_SUPPORTED (emits `V=5, R=5` only) | UNSUPPORTED | FULLY_SUPPORTED (emits `V=5, R=6`, Phase 3 verified) | NOT_VERIFIED |
| 12 | Lossless structural compression (`ObjStm`) | FULLY_SUPPORTED (Phase 3: `-13.77%` on 20p, `-5.54%` on 50p) | UNSUPPORTED | **PARTIALLY_SUPPORTED / REGRESSIVE** (strips `ObjStm`; `+15.75%` bloat on `already_objstm`) | NOT_VERIFIED (target primary; historical Phase 0.6 host only) |
| 13 | Authoring (Images→PDF, Text→PDF, Scanner A4) | FULLY_SUPPORTED (`:app` existing) | UNSUPPORTED | FULLY_SUPPORTED (used in `PdfFixtureFactory`) | UNSUPPORTED |
| 14 | Content stamping (watermark, page #, shapes, freehand, sig visual) | FULLY_SUPPORTED (`:app` existing) | UNSUPPORTED | FULLY_SUPPORTED (append content stream; `/Sig` caveat applies) | UNSUPPORTED |
| 15 | Existing `/Sig` digital signature detection | PARTIALLY_SUPPORTED | UNSUPPORTED | FULLY_SUPPORTED (Phase 3 verified on `signedStub`) | NOT_VERIFIED |
| 16 | Corrupted / zero-byte handling | FULLY_SUPPORTED (clean `InvalidDocument`) | NOT_VERIFIED on device (`ShadowPdfRenderer` returns 0) | FULLY_SUPPORTED (clean `InvalidDocument`) | NOT_VERIFIED (no NDK) |

---

## 5. Target Hybrid PDF Engine Architecture

```
                         ┌─────────────────────────────────────┐
                         │    UI Screens & ViewModels (:app)   │
                         │  (NO direct iTextG/PdfBox imports)  │
                         └──────────────────┬──────────────────┘
                                            │
                         ┌──────────────────▼──────────────────┐
                         │   PdfEngineAdapter (Kotlin Contract)│
                         │  PasswordCredential (zeroed Char[]) │
                         │  PdfEngineResult (sealed Failure)   │
                         └──────────────────┬──────────────────┘
                                            │
                         ┌──────────────────▼──────────────────┐
                         │       HybridPdfEngineRouter         │
                         │  Explicit policy; NO silent fallback│
                         └─┬────────────────┼────────────────┬─┘
                           │                │                │
         ┌─────────────────▼──┐   ┌─────────▼──────────┐   ┌─▼───────────────────┐
         │ Android PdfRenderer│   │   PdfBox-Android   │   │   QPDF JNI (Target) │
         │   (Apache-2.0)     │   │  2.0.27 + BC 1.87  │   │  12.4.3 (Apache-2.0)│
         │                    │   │ (Apache-2.0 + MIT) │   │                     │
         │ • Page rendering   │   │ • Text extraction  │   │ • Lossless ObjStm   │
         │ • Thumbnails       │   │ • Metadata / /Sig  │   │ • Merge/split/del   │
         │ • Preview raster   │   │ • AES-256 R=5 & R=6│   │ • Reorder / repair  │
         │                    │   │ • Overlay stamping │   │ • Low-RSS streaming │
         │                    │   │ • Authoring        │   │  [PENDING NDK GATE] │
         └────────────────────┘   └────────────────────┘   └─────────────────────┘
```

### Routing Policies Implemented in Prototype
- **`TARGET_HYBRID_POLICY`:** `RENDER_PAGE -> PDF_RENDERER`; `INSPECT/EXTRACT_TEXT/PROTECT_AES256/UNLOCK -> PDFBOX_ANDROID`; `COMPRESS_LOSSLESS/MERGE/SPLIT/DELETE_PAGES/REORDER_PAGES -> QPDF`. Returns explicit `PdfEngineResult.BackendUnavailable(engineId = QPDF)` when `libflipp_qpdf_jni.so` is absent — **zero silent fallback**.
- **`INTERIM_NO_NDK_POLICY`:** Same rendering and text/crypto routing, but explicitly routes `COMPRESS_LOSSLESS/MERGE/SPLIT/DELETE_PAGES/REORDER_PAGES -> ITEXTG` so Flipp does not regress on `ObjStm` compression while QPDF awaits NDK verification.

---

## 6. Licensing, Security & Compatibility Analysis

### 6.1 Licensing Review (GNU AGPL-3.0 Project Context)
- **Flipp Project License:** GNU AGPL-3.0 (adopted in Phase 1, root `LICENSE` + `app/src/main/res/raw/agpl_3_0.txt`).
- **iTextG `5.5.10`:** GNU AGPL-3.0 + §7(a)/(b). **Compatible** with Flipp's AGPL-3.0 license while legal notices in `OpenSourceLicensesScreen` and the iText producer string (`iText® 5.5.10 ©2000-2015 iText Group NV (AGPL-version)`, observed in prototype stdout) remain intact.
- **PdfBox-Android `2.0.27.0` + QPDF `12.4.3` + Android `PdfRenderer`:** Apache-2.0. Per FSF compatibility guidance, **Apache-2.0 → AGPL-3.0 is one-way compatible** (the combined work stays GNU AGPL-3.0; Apache-2.0 license text, copyright headers, and `NOTICE` attributions must be retained).
- **BouncyCastle `jdk15to18 1.87`:** MIT-style license. Compatible with AGPL-3.0 with copyright/permission notice retention.
- **Embedded Notices:** Any migration removing iTextG removes its embedded `NOTICE.txt` obligations (Adobe XMP Clause 3, Sun JAI, LIBTIFF, Unicode, Deutsche Bahn) and replaces them with Apache PDFBox / FontBox / BouncyCastle / QPDF notices inside `THIRD_PARTY_NOTICES.md` and `res/raw/third_party_notices.txt`.

### 6.2 Security Review
- **Sensitive State:** Prototype introduces `PasswordCredential` wrapping a `CharArray` with explicit `close()` zeroing and redacted `toString()` (`"PasswordCredential(***)"`), avoiding plaintext `String` retention or log leakage.
- **Global Provider Hazard:** `PdfBoxPrototypeAdapter` deliberately avoids `Security.removeProvider("BC")` because mutating the JVM global security provider table breaks unrelated crypto/TLS callers in mixed runtimes.
- **Legacy Vulnerability Exposure:** Retaining `iTextG 5.5.10` + `SpongyCastle 1.47.0.2` leaves Flipp on unmaintained 2012–2015 libraries. Moving crypto operations to `PdfBox-Android` + `BouncyCastle 1.87` (and removing `PdfReader.unethicalreading = true`, already done in Phase 2) closes the `R=6` gap and upgrades the JCE provider by ~14 years.
- **Digital Signature Preservation:** Prototype `PdfBoxPrototypeAdapter.hasExistingSignatures()` detects `/Sig` fields (`signedStubDetected=true`). Production mutating tools must warn users before rewriting signed PDFs, as non-incremental saves invalidate cryptographic signatures.
- **Zero-Network / SAF Invariant:** `:pdf-engine-prototype/src/main/AndroidManifest.xml` is completely empty (`<manifest />`), adding zero permissions.

### 6.3 Compatibility & Platform Notes
- **API 26–36:** All prototype contracts target `minSdk = 26`, `compileSdk = 36.1`, Java 11 bytecode compatibility.
- **16 KB ELF Page Alignment (Android 15/16):** Any future QPDF JNI `.so` MUST be linked with `-Wl,-z,max-page-size=16384` (`0x4000` `PT_LOAD` alignment) and verified via `llvm-readelf` and real 16 KB kernel execution.
- **Hindi / Devanagari Complex Script Shaping:** Both `iTextG` and `PdfBox-Android 2.0.27` extracted embedded Unicode Hindi markers (`नमस्ते`, `हिन्दी`) accurately in Phase 3 tests (`boxHindi=true itextHindi=true`), **but** `FontBox 2.0.27` lacks OpenType `GSUB` shaping (`GsubWorker`), so *authoring* complex Indic ligatures in PDFs remains a known gap.
- **Robolectric 4.16.1 SDK 36 Incompatibility (Test Infra Finding):** Running `PdfRenderer` under `@Config(sdk = [36])` in Robolectric 4.16.1 fails with `NoSuchMethodError: 'long java.io.FileDescriptor.getOwnerId$()'` inside `android.graphics.pdf.PdfProcessor.create(PdfProcessor.java:123)`. Under `@Config(sdk = [34])`, `ShadowPdfRenderer` is a no-op returning `pageCount = 0` and ignoring encryption/corruption. **Real Android instrumentation/device tests are mandatory** to validate PDFium behavior.

---

## 7. Measured Findings Summary (Phase 3 JVM/Robolectric)

Detailed tables live in `PHASE_3_PROTOTYPE_IMPLEMENTATION_REPORT.md`. Headline empirical takeaways:
- **Lossless Compression (`ObjStm`):** `iTextG` compressed `multipage_20_uncompressed` by **`-13.77%`** (`20562B -> 17730B`) and `large_50` by **`-5.54%`**, whereas `PdfBox-Android 2.0.27.0` **expanded** all 4 fixtures (`+0.10%` to **`+15.75%`** on `already_objstm`).
- **Text Extraction (20 pages):** `PdfBox-Android` completed in **`39ms` (`+14,336 KB` heap delta)** vs `iTextG` **`64ms` (`+17,408 KB` heap delta)**.
- **AES-256 Interoperability:** `iTextG` emitted `V=5, R=5` and rejected `R=6` (`Unknown encryption type R = 6`); `PdfBox-Android` emitted `V=5, R=6` and unlocked **both** `R=5` and `R=6`.
- **No Silent Fallback:** `HybridPdfEngineRouter` returned `BackendUnavailable(QPDF)` on `TARGET_HYBRID_POLICY` and explicitly delegated to `PDF_RENDERER`, `PDFBOX_ANDROID`, and `ITEXTG` on `INTERIM_NO_NDK_POLICY`.

---

## 8. Final Architectural Recommendation

Adopt the **3-tier hybrid architecture** (`PdfRenderer` + `PdfBox-Android` + deferred `QPDF` JNI) behind `PdfEngineAdapter` and `HybridPdfEngineRouter`, using **`INTERIM_NO_NDK_POLICY`** if migrating text/crypto/metadata before QPDF native builds are ready, and advancing to **`TARGET_HYBRID_POLICY`** once QPDF passes NDK, 16 KB alignment, fuzz/security, and physical-device gates.
