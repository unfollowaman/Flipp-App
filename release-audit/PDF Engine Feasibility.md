# Flipp — Phase 0.5: PDF Engine Feasibility & Migration Assessment

**Assessment Date:** 2026-12-16  
**Target Application:** Flipp (`applicationId = "com.aistudio.flipp.zkxqpv"`, namespace `com.example`)  
**Platform Constraints:** Native Android (`minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1`, Java 11 bytecode), Kotlin + Jetpack Compose, 100% offline (`zero INTERNET` permission in `AndroidManifest.xml`), SAF-only I/O (`OpenDocument`, `OpenMultipleDocuments`, `CreateDocument`), **closed-source Google Play distribution**  
**Scope Constraint:** Read-only feasibility and migration assessment. Zero source, build, manifest, resource, or test files were modified.

---

## 1. Executive Summary

Flipp currently relies on `com.itextpdf:itextg:5.5.10` (End-of-Life Android port of iText 5) paired with `com.madgag:scprov-jdk15on:1.47.0.2` and `com.madgag:scpkix-jdk15on:1.47.0.2` (SpongyCastle). Because `itextg:5.5.10` is licensed under **AGPLv3** and the project owner has ruled out open-sourcing Flipp under AGPLv3, retaining `itextg:5.5.10` in a closed-source Google Play release creates a **hard licensing blocker**—compounded by **unpatched security debt** (`CVE-2017-9096` XXE in iText < 5.5.12 and decade-old SpongyCastle `1.47.0.2` primitives) and an outdated UI claim in `ToolsFilesSettingsScreens.kt:1018` describing Flipp as open source.

A codebase-wide audit of all **17 canonical tools** in `FlippToolCatalog` reveals an important architectural advantage: Flipp **does not** use iTextG for PDF rendering or page counting. All thumbnail generation, preview canvases, PDF page counting, scanner PDF rasterization, and the entire **PDF to Images** tool already run on Android's built-in Apache 2.0 **`android.graphics.pdf.PdfRenderer`**, while image watermarking runs on native **`android.graphics.Bitmap` / `Canvas`**. iTextG is used strictly for PDF creation, structural page manipulation (merge/split/reorder/delete), lossless object/stream compression, AES-256 password encryption/unlocking, text extraction (`PDF to Text` / `PDF to Word`), `Text to PDF` pagination, visual bitmap stamping (`Sign PDF`), vector/text annotation stamping (`Edit PDF`, `Add Page Numbers`, `Add Watermark`), and vector page pass-through (`ScannerPdfEngine.exportToA4Pdf`).

**Recommendation Verdict:** **`RECOMMEND HYBRID`** — adopt a **Permissive Multi-Engine Hybrid Architecture** combining:
1. **Android `PdfRenderer` + `Bitmap`/`Canvas` (Apache 2.0 platform APIs, already in production)** for all page rendering, page counting, thumbnails, `PDF to Images`, and image watermarking;
2. **`TomRoush/PdfBox-Android` (`2.0.27.0`, Apache 2.0 — ideally vendored/patched with critical upstream Apache PDFBox `2.0.37` parser/font fixes) + `org.bouncycastle:bcprov-jdk15to18` (MIT-style Bouncy Castle License)** for PDF creation, text extraction, `Text to PDF` (gaining full Unicode `PDType0Font` support), vector annotations, visual signature stamping, and scanner A4 vector pass-through; and
3. **`QPDF` (`12.x`, Apache 2.0 native C++ compiled with NDK 16 KB ELF page alignment)** for **lossless Object Stream (`ObjStm`) + Cross-Reference Stream compression (`Compress PDF`)** and low-memory structural PDF operations (`Merge`, `Split`, `Rearrange`, `Delete`, `Protect AES-256 R=6`, `Unlock`).

Why not pure **Option C (`PdfBox-Android 2.0.27.0` alone)**? Verified limitations prevent pure `PdfBox-Android` from achieving 1:1 parity: (a) PDFBox `2.0.x` lacks write support for compressed **Object Streams (`ObjStm`)** (`CompressParameters` arrived only in PDFBox `3.0.0`, which has no Android release), causing a functional regression in `Compress PDF`; and (b) `TomRoush/PdfBox-Android` has had no release since **2023-01-02**, lagging 10 upstream `2.0.x` maintenance releases behind Apache PDFBox `2.0.37` (July 2026). Why not **Option B (Commercial `iText Core Android 9.8.x`)** by default? Commercial OEM mobile licensing from Apryse requires custom, non-public per-app/OEM agreements that can restrict consumer utility economics, though Option B remains the cleanest low-engineering fallback **if** the team prefers zero NDK maintenance and accepts commercial OEM licensing terms.

---

## 2. Current Architecture & Complete iTextG / SpongyCastle Usage Inventory

### 2.1 Engine Split Across the Existing Codebase (Verified Fact)
Code inspection across `app/src/main/java/com/example/` shows Flipp currently splits document work across **three engines**:
1. **Android `PdfRenderer` (AOSP Apache 2.0):** Used for `PdfUtils.getPdfPageCount` (`PdfUtils.kt:122-130`), `PdfUtils.convertPdfToImages` (`PdfUtils.kt:471-572`), `loadPdfThumbnails` & `loadPdfPageBitmap` (`UiComponents.kt:2272, 2305`), and `DocumentImageProcessor.renderPdfPageBitmap` (`scanner/DocumentImageProcessor.kt:57-76`).
2. **Android `Bitmap` / `Canvas` (`ImageUtils.kt`):** Used for `ImageUtils.addWatermark` (`ImageUtils.kt`), `DocumentImageProcessor` camera/gallery filtering, and scanner image/ZIP export (`ScannerPdfEngine.kt:239-348`).
3. **iTextG `5.5.10` (`PdfUtils.kt`, `ScannerPdfEngine.kt`, `UnlockPdfScreen.kt`):** Used for all PDF write, structural, text-extraction, and cryptographic operations.
4. **SpongyCastle `1.47.0.2`:** **Zero direct Kotlin/Java imports** anywhere in `app/src/main/java/` or `app/src/test/`. Confirmed via `grep`; declared in `app/build.gradle.kts:118-119` so iTextG's internal encryption/crypto code finds JCE/PKIX classes if invoked.

### 2.2 Complete Tool-by-Tool Inventory (All 17 Tools + Shared Utilities + Tests)

| # | Tool (`FlippToolCatalog`) | Screen / Entry Point | Engine File & Functions | Current PDF / Image APIs Used | iTextG / SpongyCastle Used? |
|---|---|---|---|---|---|
| 1 | **PDF Scanner** | `scanner/ui/PdfScannerScreen.kt`, `PdfScannerViewModel.kt` | `scanner/ScannerPdfEngine.kt`, `scanner/DocumentImageProcessor.kt` | `PdfReader` (`validateAndCountPdfPages:109`), `BadPasswordException:126`, `Document(PageSize.A4)`, `PdfWriter`, `PdfContentByte`, `PdfGState`, `Image.getInstance`, `writer.getImportedPage` + `addTemplate` affine matrix (`exportToA4Pdf:163, 350`), `PdfRenderer` for PDF preview rasterization | **Yes** (`ScannerPdfEngine` PDF mode); **No** (Image/ZIP export uses `Canvas`/`Bitmap`) |
| 2 | **Images to PDF** | `screens/ImagesToPdfScreen.kt` | `PdfUtils.combineImagesToPdf` (`PdfUtils.kt:135`) | `Document`, `PdfWriter`, `PageSize.{A4,LETTER}`, custom `Rectangle`, `Image.getInstance(bytes)`, `scaleToFit`, `setAbsolutePosition` | **Yes** |
| 3 | **PDF to Images** | `screens/PdfToPngScreen.kt` | `PdfUtils.convertPdfToImages` (`PdfUtils.kt:471-572`) | `android.graphics.pdf.PdfRenderer`, `Bitmap`, `ZipOutputStream` (`Deflater.NO_COMPRESSION` for PNG) | **No** (0% iTextG) |
| 4 | **PDF to Word** | `screens/PdfToWordScreen.kt` | `PdfUtils.convertPdfToWordDocx` (`PdfUtils.kt:812`) -> `extractTextFromPdf` (`:428`) | `PdfReader`, `PdfTextExtractor.getTextFromPage`; manual `.docx` XML (`word/document.xml`, `[Content_Types].xml`, `_rels/.rels`) via `ZipOutputStream` | **Yes** (text extraction only) |
| 5 | **PDF to Text** | `screens/PdfToTextScreen.kt` | `PdfUtils.extractTextFromPdf` (`PdfUtils.kt:428`) | `PdfReader`, `PdfTextExtractor.getTextFromPage` *(Note: line `163` mutates UI `progressVal` directly inside IO callback)* | **Yes** |
| 6 | **Text to PDF** | `screens/TextToPdfScreen.kt` | `PdfUtils.textToPdf` (`PdfUtils.kt:383`) | `Document`, `PdfWriter`, `BaseFont.createFont(HELVETICA, WINANSI, EMBEDDED)`, `Font`, auto-wrapping `Paragraph` + alignment *(Note: `LEGAL` UI option falls back to `A4` at `PdfUtils.kt:392`; `WINANSI` drops non-WinAnsi Unicode)* | **Yes** |
| 7 | **Compress PDF** | `screens/CompressPdfScreen.kt` | `PdfUtils.compressPdf` (`PdfUtils.kt:790`) | Global `PdfReader.unethicalreading = true`, `PdfReader`, `PdfStamper.setFullCompression()`, `stamper.writer.compressionLevel = 9` | **Yes** |
| 8 | **Merge PDFs** | `screens/MergePdfScreen.kt` | `PdfUtils.mergePdfs` (`PdfUtils.kt:198`) | `Document`, `PdfCopy`, `PdfReader`, `copy.getImportedPage`, `copy.freeReader` | **Yes** |
| 9 | **Split PDFs** | `screens/SplitPdfScreen.kt` | `PdfUtils.splitPdf` (`:244`), `reorderPdfPages` (`:756`) | `Document`, `PdfCopy`, `PdfReader`, `getImportedPage`, `freeReader` | **Yes** |
| 10 | **Rearrange PDFs** | `screens/RearrangePdfScreen.kt` | `PdfUtils.reorderPdfPages` (`:756`) | `Document`, `PdfCopy`, `PdfReader`, `getImportedPage`, `freeReader` | **Yes** |
| 11 | **Delete Pages** | `screens/DeletePdfPagesScreen.kt` | `PdfUtils.deletePdfPages` (`:722`) | `Document`, `PdfCopy`, `PdfReader`, `getImportedPage`, `freeReader` | **Yes** |
| 12 | **Protect PDF** | `screens/ProtectPdfScreen.kt` | `PdfUtils.protectPdf` (`:289`) | `PdfReader`, `PdfStamper.setEncryption(pw, pw, ALLOW_PRINTING or ALLOW_COPY, PdfWriter.ENCRYPTION_AES_256)` | **Yes** (+ implicit crypto via JCE/SC) |
| 13 | **Unlock PDF** | `screens/UnlockPdfScreen.kt` | `PdfUtils.isPdfEncrypted` (`:626`), `unlockPdf` (`:658`), `classifyUnlockFailure` (`UnlockPdfScreen.kt:74`) | `PdfReader(s, pw.toByteArray())`, `PdfStamper`, `PdfRenderer` `SecurityException`, **direct UI import `BadPasswordException` in `UnlockPdfScreen.kt:58,79`** | **Yes** (couples UI layer directly to iText exception!) |
| 14 | **Sign PDF** | `screens/SignPdfScreen.kt` | `PdfUtils.signPdf` (`:680`) | `PdfReader`, `PdfStamper`, PNG `Bitmap` bytes -> `Image.getInstance` -> `getOverContent(page).addImage(image)` | **Yes** (visual bitmap stamp only; zero PKI) |
| 15 | **Edit PDF** | `screens/EditPdfScreen.kt`, `EditPdfAnnotationViewModel.kt`, `EditPdfAnnotationGeometry.kt` | `PdfUtils.getPdfPageGeometry` (`:971`), `stampAnnotationsOnPdfPages` (`:997`) | `PdfReader` (`getCropBox`, `getPageSize`, `getPageRotation`), `PdfStamper` (`isRotateContents = false`), `PdfContentByte` vector paths (`moveTo`/`lineTo`/`circle`/`fill`/`stroke`/`closePathStroke`), `PdfGState` opacity, `BaseFont(HELVETICA_BOLD, WINANSI)`, `setTextMatrix`, `showText` | **Yes** (preview uses `PdfRenderer`) |
| 16 | **Add Page Numbers** | `screens/AddPageNumScreen.kt` | `PdfUtils.addPageNumbers` (`:320`) | `PdfReader`, `PdfStamper`, `BaseFont.HELVETICA_BOLD`, `getOverContent`, `showTextAligned` | **Yes** |
| 17 | **Add Watermark** | `screens/AddWatermarkScreen.kt` | `PdfUtils.addWatermarkToPdf` (`:868`), `ImageUtils.addWatermark` | If PDF: `PdfReader`, `PdfStamper`, `PdfGState.setFillOpacity`, rotated single or 3x4 tiled `showTextAligned`. If image: `Bitmap`/`Canvas` | **Yes** (PDF path); **No** (Image path) |

**Dead / Unused iTextG Methods & UI Leakages:**
- `PdfUtils.convertPdfToPngZip` (`PdfUtils.kt:64-117`), `splitPdfEveryNPages` (`:577-624`), and `stampOverlayOnPdfPage` (`:940-969`) exist in `PdfUtils.kt` without active callers.
- **Direct UI Layer Leak:** `UnlockPdfScreen.kt:58` directly imports `com.itextpdf.text.exceptions.BadPasswordException` into the presentation layer (`classifyUnlockFailure` at `:74-79`).
- **Test Coupling:** **12 test files** under `app/src/test/java/com/example/` directly import `com.itextpdf.text.*` to construct test fixtures or assert outputs (`PdfUtilsMergeTest`, `PdfUtilsCombineImagesTest`, `PdfUtilsProtectTest`, `ProtectPdfValidationTest`, `PdfUtilsUnlockTest`, `UnlockPdfValidationTest`, `PdfUtilsAddPageNumbersTest`, `PdfUtilsAnnotationsTest`, `PdfUtilsTextToPdfTest`, `PdfUtilsSplitTest`, `PdfUtilsExtractTextTest`, `PdfUtilsPageCountTest`, `PdfUtilsConvertPdfToPngZipTest`, `StitchPostUploadScreenshotTest`, `scanner/DocumentImageProcessorAndPdfEngineTest`).

---

## 3. Dependency & Transitive Footprint Audit

### 3.1 Declared Coordinates (`gradle/libs.versions.toml` & `app/build.gradle.kts`)
Verified from `gradle/libs.versions.toml:20-21,52-54` and `app/build.gradle.kts:117-119`:
- `com.itextpdf:itextg:5.5.10` (`implementation(libs.itextg)`)
- `com.madgag:scprov-jdk15on:1.47.0.2` (`implementation(libs.spongycastle.prov)`)
- `com.madgag:scpkix-jdk15on:1.47.0.2` (`implementation(libs.spongycastle.pkix)`)

### 3.2 Transitive Graph (`./gradlew :app:dependencies --configuration releaseRuntimeClasspath`)
Verified via Gradle dependency resolution:
- `com.itextpdf:itextg:5.5.10` -> **no transitive Maven dependencies** (monolithic JAR).
- `com.madgag:scprov-jdk15on:1.47.0.2` -> `com.madgag:sc-light-jdk15on:1.47.0.2`.
- `com.madgag:scpkix-jdk15on:1.47.0.2` -> `com.madgag:scprov-jdk15on:1.47.0.2` -> `com.madgag:sc-light-jdk15on:1.47.0.2`.
- Neither `itextg` nor `spongycastle` bundles native `.so` JNI binaries (pure Dalvik/ART bytecode).

### 3.3 ProGuard / R8 & Release Shrink Configuration
Verified in `app/build.gradle.kts:78-84` and `app/proguard-rules.pro:1-18`:
- Release builds enable `isMinifyEnabled = true` and `isShrinkResources = true`.
- `app/proguard-rules.pro` currently contains **no keep rules** for `itextg`, `spongycastle`, `pdfbox`, or `bouncycastle` (only `SourceFile,LineNumberTable`).
- **Migration Risk Note:** Switching to `PdfBox-Android` or `iText Core` + `BouncyCastle` with `isMinifyEnabled = true` **will fail at runtime without explicit R8 keep rules** for reflection-loaded security providers (`org.bouncycastle.jce.provider.BouncyCastleProvider`), CMap/font glyph tables (`org.apache.fontbox.**`, `com.tom_roush.pdfbox.**`), and PDF resource loading.

---

## 4. Candidate PDF Engines & Architecture Options

Access date for all external technical/licensing facts below: **2026-12-16**.

| Candidate | Version (2026-12-16) | Architecture / Language | License | High-Level Fit for Flipp |
|---|---|---|---|---|
| **iText Core Android (`com.itextpdf.android:*-android`)** *(Option B)* | `9.8.1` (Nov 2026) | Modular Java/Kotlin (`kernel-android`, `layout-android`, `io-android`, `sign-android`, `bouncy-castle-*-android`); `minSdk >= 24` | Dual: **AGPLv3** or **Commercial / OEM** (Apryse) | Highest API similarity to iText 5 (though v7/8/9 APIs are a full rewrite from iText 5); actively patched; requires non-public commercial OEM license |
| **TomRoush `PdfBox-Android`** *(Option C Java Core)* | `2.0.27.0` (Jan 2023) | Pure Java port of Apache PDFBox `2.0.27` adapted to Android `Canvas`/`Bitmap` | **Apache License 2.0** | Strong permissive Java coverage for creation, merge/split, text extraction, vector stamping, encryption (with `bcprov`); **lacks PDF 1.5 `ObjStm` write compression**; stagnant upstream port (2023) |
| **Upstream Apache PDFBox `2.0.37` / `3.0.8`** | `2.0.37` / `3.0.8` (Jul 2026) | Standard JVM (depends on `java.awt.*`, `javax.imageio`) | **Apache License 2.0** | **Not Android-compatible directly** without `PdfBox-Android`-style AWT removal; however, `2.0.28`–`2.0.37` bug/stability patches can be cherry-picked into an Apache 2.0 fork of `PdfBox-Android` |
| **QPDF (`qpdf/qpdf`)** | `12.4.3` (2026) | Native C++ library (CMake, cross-compilable via Android NDK) | **Apache License 2.0** | Ideal structural PDF engine: full `ObjStm`/`XRefStm` lossless compression, fast low-memory merge/split/reorder/delete, AES-256 `R=6` encrypt/decrypt; **cannot** extract text, render pages, or draw text/vector shapes |
| **Android Native `PdfRenderer` + `PdfDocument` + `androidx.pdf`** | Platform API 21–36; `androidx.pdf:1.0.0-beta01` (Aug 2026) | OS framework (`PdfRenderer` backed by system PDFium C++, `PdfDocument` backed by Skia) + Jetpack Compose viewer | **Apache License 2.0** (AOSP/Jetpack) | Already used cleanly by Flipp for all rendering & page counts. API 35+ adds search/form/annotation APIs, but `minSdk = 26` prevents relying on API 35 features; `androidx.pdf` is a viewer/OCR library, not a merge/split/encrypt/compress engine |
| **LibrePDF / OpenPDF + `androidawt`** | `OpenPDF` 1.3.x / 2.x; `androidawt` 1.0.4 | Java fork of iText 4 requiring Harmony/AWT shim (`ro.andob.androidawt`) | **Dual LGPL-2.1 / MPL-2.0** | **Disqualified / Weak Fit:** Brittle `java.awt` runtime gaps (`PdfGraphics2D`, font/image crashes), weak encryption parity vs PDFBox/iText, and MPL-2.0 file-level copyleft obligations if modified |
| **MuPDF (Artifex)** | Active 2026 SDK | Native C/C++ + JNI Android SDK | Dual: **AGPLv3** or **Commercial OEM** | Excellent rendering/manipulation & digital signing, but **violates closed-source goal without commercial OEM license** and introduces native `.so` 16 KB alignment maintenance |
| **PdfiumAndroid (`barteksc`) / PDFium** | Various community forks | Native C++ (Chromium PDFium) + JNI | **BSD-3 / Apache-2.0** (mixed third-party codecs) | **Rendering-only** (no write/merge/compress/encrypt parity), redundant with Android `PdfRenderer`, and unmaintained `barteksc` builds fail Google Play **16 KB ELF page alignment** |

---

## 5. Comprehensive Feature Parity Matrix

Status Definitions:
- **`FULL`**: Native equivalent exists cleanly in engine APIs.
- **`PARTIAL`**: Core works, but behavior/compression/edge-case parity degrades or has constraints.
- **`CUSTOM`**: Engine provides low-level primitives only; Flipp must write custom layout, pagination, or geometric wrapper logic.
- **`UNSUPPORTED`**: Capability does not exist in that engine.
- **`UNVERIFIED`**: Claimed/documented externally, not benchmarked or compiled in this repo.

| # | Flipp Feature / Operation | Option B: `iText Core Android 9.8.x` | Option C: `PdfBox-Android 2.0.27.0` (+ existing `PdfRenderer`/`Canvas`) | `QPDF` (C++ NDK, Apache 2.0) | `OpenPDF + androidawt` | Android Native (`PdfRenderer` / `PdfDocument` API 26+) |
|---|---|---|---|---|---|---|
| 1 | **Open / Read PDF & Page Count** | `FULL` (`PdfReader`/`PdfDocument`) | `FULL` (`PdfRenderer` kept + `PDDocument.load`) | `FULL` | `PARTIAL` (AWT caveats) | `FULL` (`PdfRenderer.pageCount`, already used) |
| 2 | **Render PDF Pages / Thumbnails to Bitmap** | `CUSTOM` (uses `PdfRenderer` anyway) | `FULL` (keep Android `PdfRenderer`; PDFBox `PDFRenderer` backup) | `UNSUPPORTED` | `UNSUPPORTED` | `FULL` (already used across Flipp) |
| 3 | **PDF to Images (PNG/JPG + DPI + ZIP)** | `CUSTOM` (`PdfRenderer` already used) | `FULL` (keep Android `PdfRenderer` — 0 changes) | `UNSUPPORTED` | `UNSUPPORTED` | `FULL` (already used 100%) |
| 4 | **Images to PDF (A4/Letter/Fit, margins)** | `FULL` | `FULL` (`LosslessFactory` / `JPEGFactory` + `PDPageContentStream`) | `UNSUPPORTED` | `PARTIAL` (`androidawt` image quirks) | `PARTIAL` (`PdfDocument` slower raster bloat, no stream reuse) |
| 5 | **Text to PDF (wrapping, alignment, pagination)** | `FULL` (`layout-android` `Paragraph`) | `CUSTOM` (no `Paragraph` wrapper; write line-wrap + pagination + `PDType0Font` Unicode) | `UNSUPPORTED` | `PARTIAL` | `CUSTOM` (`StaticLayout` + `PdfDocument.Page.canvas`) |
| 6 | **Extract Text (`PDF to Text` / `PDF to Word`)** | `FULL` (`PdfTextExtractor`) | `FULL` (`PDFTextStripper`) | `UNSUPPORTED` | `UNSUPPORTED` (iText 4 lacked robust modern extractor) | `UNSUPPORTED` on `minSdk 26` (API 35+ only) |
| 7 | **Merge PDFs** | `FULL` (`PdfMerger`) | `FULL` (`PDFMergerUtility` + `MemoryUsageSetting.setupTempFileOnly()`) | `FULL` (QPDF page assembly) | `PARTIAL` (`PdfCopy`) | `UNSUPPORTED` |
| 8 | **Split / Rearrange / Delete PDF Pages** | `FULL` (`copyPagesTo`) | `FULL` (`Splitter` / `PDDocument.importPage`) | `FULL` (fast structural C++) | `PARTIAL` (`PdfCopy`) | `UNSUPPORTED` |
| 9 | **Lossless Full Compression (`Compress PDF`: ObjStm + XRefStm)** | `FULL` (`WriterProperties.setFullCompressionMode(true)`) | **`PARTIAL`** (PDFBox `2.0.x` compresses streams via Flate, **cannot write PDF 1.5 `ObjStm`/`XRefStm`** -> regression vs `setFullCompression()`) | `FULL` (`--object-streams=generate --compress-streams=y --recompress-flate`) | `PARTIAL` | `UNSUPPORTED` |
| 10 | **Encrypt PDF (`Protect PDF` AES-256 `R=6`)** | `FULL` (`WriterProperties` + `bouncy-castle-adapter`) | `PARTIAL` (`StandardProtectionPolicy` 256-bit works **only with `bcprov` registered**; `BC` provider caveats) | `FULL` (`--encrypt ... 256 --R=6` native OpenSSL/GnuTLS/internal AES) | **`UNSUPPORTED`** (iText 4 lacks AES-256 `R=6`) | `UNSUPPORTED` |
| 11 | **Detect Encrypted & Unlock PDF (`Unlock PDF`)** | `FULL` (`BadPasswordException` rewrite) | `FULL` (`InvalidPasswordException` + `isAllSecurityToBeRemoved = true`) | `FULL` (`--decrypt`) | `PARTIAL` (no `R=6` AES-256) | `PARTIAL` (`SecurityException` read API 21+; no decrypt write) |
| 12 | **Scanned PDF Imported Page Vector Pass-Through (`ScannerPdfEngine`)** | `FULL` (`copyAsFormXObject` + affine `Canvas`) | `CUSTOM` (`LayerUtility.importPageAsForm` + `Matrix` transform) | `PARTIAL` (page copy yes; arbitrary stroke overlay `CUSTOM`) | `PARTIAL` | `UNSUPPORTED` |
| 13 | **Vector Annotations (`Edit PDF`: Ink/Highlight/Shapes/Text + Rotation/CropBox)** | `FULL` (`PdfCanvas` + `PdfExtGState` + `Matrix`) | `FULL` (`PDPageContentStream` + `PDExtendedGraphicsState` opacity + `Matrix`) | `UNSUPPORTED` | `PARTIAL` (`androidawt` risk) | `UNSUPPORTED` |
| 14 | **Add Page Numbers (over-content text alignment)** | `FULL` | `CUSTOM` (compute coordinates via font metrics + `showTextAtOffset`) | `UNSUPPORTED` | `PARTIAL` | `UNSUPPORTED` |
| 15 | **Add Watermark (PDF rotated single & 3x4 tile + opacity)** | `FULL` | `FULL` (`PDPageContentStream` + `Matrix.getRotateInstance` + `PDExtendedGraphicsState`) | `UNSUPPORTED` | `PARTIAL` | `UNSUPPORTED` |
| 16 | **Add Watermark (Image files)** | `FULL` (keep existing `ImageUtils` `Bitmap`/`Canvas`) | `FULL` (keep existing `ImageUtils`) | `UNSUPPORTED` | `FULL` (keep existing `ImageUtils`) | `FULL` (already used) |
| 17 | **Visual Signature Stamp (Current `Sign PDF`)** | `FULL` (draw `ImageData` on `PdfCanvas`) | `FULL` (`LosslessFactory.createFromImage` + `drawImage`) | `UNSUPPORTED` | `PARTIAL` (`androidawt` risk) | `UNSUPPORTED` |
| 18 | **Cryptographic Digital Signatures (PKI / PAdES / Verification — Future)** | `FULL` (`sign-android` + `bouncy-castle-adapter`) | `PARTIAL` (`PDDocument.addSignature` + custom `SignatureInterface` using `bcpkix`/`bcprov` CMS; no PAdES LTV validator out of box) | `UNSUPPORTED` | `PARTIAL` | `UNSUPPORTED` |
| 19 | **16 KB ELF Page Size Compliance (`targetSdk 35/36`)** | `FULL` (pure Java/Android JARs) | `FULL` (pure JVM/ART) | `CUSTOM` (must compile C++ `.so` with NDK r28+ / `-Wl,-z,max-page-size=16384`) | `FULL` (pure JVM) | `FULL` (system) |
| 20 | **Offline Closed-Source Play Compatibility (Zero Royalties)** | **FAIL** (requires paid OEM license) | `FULL` (Apache 2.0 + MIT `bcprov`) | `FULL` (Apache 2.0) | `PARTIAL` (MPL-2.0 / LGPL-2.1 notices) | `FULL` (Apache 2.0) |

---

## 6. Dedicated Analysis: Digital Signatures

### 6.1 Current Implementation Reality (Verified Fact)
Inspecting `SignPdfScreen.kt` and `PdfUtils.signPdf` (`PdfUtils.kt:680-720`) confirms that Flipp's **"Sign PDF"** tool is **100% visual bitmap stamping only**:
- It converts a hand-drawn, typed, or gallery-picked Android `Bitmap` into PNG bytes, creates an `Image.getInstance(sigBytes)`, opens a full-rewrite `PdfStamper(reader, bufferedOut)` (not incremental append mode `'\u0000', true`), and calls `stamper.getOverContent(targetPage).addImage(image)`.
- Flipp currently contains **zero** X.509 certificate handling, **zero** PKCS#12/KeyStore private-key signing, **zero** `PdfSignatureAppearance` / AcroForm `/Sig` fields, **zero** CMS/PKCS#7 or PAdES detached signatures, **zero** incremental updates (meaning any prior cryptographic signatures on an input PDF are silently invalidated when stamped), and **zero** signature verification.
- *Note on SpongyCastle:* Although `scpkix-jdk15on` (`1.47.0.2`) is declared in `app/build.gradle.kts:119`, zero code in Flipp uses PKIX/CMS signing.

### 6.2 Impact on Engine Choice
- **For Current Visual Signature Parity:** Neither `sign-android` nor `bcpkix` is required. **`PdfBox-Android`** easily embeds transparent PNG bitmaps at arbitrary coordinates/sizes via `LosslessFactory.createFromImage(doc, bitmap)` + `PDPageContentStream.drawImage(...)` with **FULL** parity.
- **If True Cryptographic Signatures (PAdES / X.509 / Signature Verification) Are Planned Later:**
  - **Option B (`iText Core sign-android`):** Native, enterprise-grade PAdES-B/T/LT/LTA and `SignatureUtil` verification.
  - **Option C (`PdfBox-Android` + `org.bouncycastle:bcpkix-jdk15to18` + `bcprov-jdk15to18`):** Supports PDF `PDSignature` incremental byte-range signing (`saveIncremental` + `SignatureInterface`), **but** Flipp engineers must write the CMS/SignedData builder using `bcpkix` and Android `KeyStore` / PKCS#12 loaders manually, plus add `bcpkix` to APK size and R8 rules.
  - **Critical UX Integrity Caveat:** Preserving or warning users when visually stamping an already cryptographically signed PDF requires detecting `/Sig` AcroForm fields before rewriting—feasible in both `PdfBox-Android` (`PDAcroForm` / `PDSignatureField`) and `iText Core`, whereas `QPDF` alone is not a CMS signer.

---

## 7. Dedicated Analysis: PDF Encryption, Password Protection & Unlocking

### 7.1 Current Implementation Audit (Verified Fact)
1. **Protect PDF (`PdfUtils.protectPdf` at `PdfUtils.kt:289-318`):** Uses `stamper.setEncryption(pwBytes, pwBytes, ALLOW_PRINTING or ALLOW_COPY, PdfWriter.ENCRYPTION_AES_256)` — i.e., **AES-256 (`R=6` / PDF 2.0 or `R=5` legacy extension)** with identical user and owner passwords.
2. **Unlock PDF (`PdfUtils.isPdfEncrypted` at `:626`, `unlockPdf` at `:658`, `UnlockPdfScreen.kt:58,74-79`):** Detects encryption via `PdfRenderer` `SecurityException` or `PdfReader` `BadPasswordException`; unlocks by opening `PdfReader(stream, password.toByteArray())` and writing an unencrypted copy via `PdfStamper`. **UX/Architecture Bug:** `UnlockPdfScreen.kt:58` catches `com.itextpdf.text.exceptions.BadPasswordException` directly in a Composable file.
3. **Owner-Permission Bypass (`PdfUtils.compressPdf` at `PdfUtils.kt:799`):** Sets global mutable static `PdfReader.unethicalreading = true` before opening PDFs to compress files with owner-only restrictions.

### 7.2 Migration Behavior & Cryptographic Pitfalls
- **`PdfBox-Android 2.0.27.0` AES-256 Encryption:**
  - Supports `StandardProtectionPolicy(ownerPw, userPw, AccessPermission)` with `encryptionKeyLength = 256` (`R=6`, AES-256 + SHA-256).
  - **Android Cryptographic Requirement:** Android's built-in `"BC"` JCA provider is stripped/deprecated for modern algorithms across Android 9–16 (`Conscrypt` replaced most TLS primitives, not full PDF `R=6` / PKCS key needs). Without adding **`org.bouncycastle:bcprov-jdk15to18`** (MIT-style license) and registering `BouncyCastleProvider`, `PdfBox-Android` 256-bit AES fails or produces unreadable files on Android.
  - **JCA Registration Hazard:** Registering `Security.addProvider(BouncyCastleProvider())` (or replacing `"BC"` via `Security.removeProvider("BC")` on older devices) must be initialized safely once (e.g., `Application.onCreate`) without breaking Android KeyStore behavior.
  - **Unlocking Parity:** `PDDocument.load(stream, password)` throws `InvalidPasswordException` on wrong password; setting `doc.isAllSecurityToBeRemoved = true` before `doc.save(...)` cleanly removes encryption. Replace direct `BadPasswordException` UI coupling in `UnlockPdfScreen.kt` with a domain-level sealed result (`PdfOutcome.WrongPassword`).
- **`QPDF` (Native C++ Apache 2.0):**
  - Supports `--encrypt user-pw owner-pw 256 --` (AES-256 `R=6`) and `--decrypt` cleanly out-of-the-box using its built-in or BoringSSL/crypto backend—with **zero JCA provider conflicts** and native C++ speed.
- **`OpenPDF`:** Uses iText 4 lineage; **cannot generate ISO 32000-2 AES-256 `R=6` PDFs**—unsuitable for replacing `ENCRYPTION_AES_256`.
- **`SpongyCastle 1.47.0.2` Removal:** Removing `scprov-jdk15on` and `scpkix-jdk15on` completely eliminates an abandoned 2012-era BouncyCastle fork (`1.47`).

---

## 8. Licensing & Legal Risk Analysis from Primary Sources

*Disclaimer: Engineering feasibility assessment only; not formal legal counsel.*

| Component | Exact License | Source / Access Date | Closed-Source Google Play Compliance | Required Obligations / Risks |
|---|---|---|---|---|
| **Current `com.itextpdf:itextg:5.5.10`** | **GNU AGPLv3** | `itextpdf.com` / Maven Central (`2026-12-16`) | **NON-COMPLIANT (BLOCKER)** | Requires releasing Flipp's full source code under AGPLv3 to users; EOL commercial availability for 5.5.10 is effectively obsolete in favor of iText Core 8/9 |
| **Current `com.madgag:scprov/scpkix:1.47.0.2`** | **MIT X Consortium (Bouncy Castle License)** | `bouncycastle.org/licence.html` (`2026-12-16`) | Compliant (License only; **Security Risk**) | Attribution notice retention; must be removed due to age/CVEs |
| **Option B: `iText Core Android 9.8.x`** | **Dual: AGPLv3 / Commercial OEM** | `itextpdf.com` (`2026-12-16`) | **Compliant ONLY with paid OEM license** | Must execute Apryse commercial **OEM distribution license** (not merely server volume license) + embed `licensing-base` JSON key; custom non-public pricing |
| **`TomRoush/PdfBox-Android 2.0.27.0` & Apache PDFBox** | **Apache License 2.0** | `github.com/TomRoush/PdfBox-Android`, `pdfbox.apache.org` (`2026-12-16`) | **COMPLIANT** | Closed-source distribution permitted; must retain copyright/LICENSE/NOTICE attribution in app About/Open Source Notices and mark modified files if forked |
| **`QPDF 12.4.3`** | **Apache License 2.0** | `github.com/qpdf/qpdf` (`2026-12-16`) | **COMPLIANT** | Closed-source commercial distribution permitted; retain Apache 2.0 LICENSE/NOTICE attribution |
| **`org.bouncycastle:bcprov-jdk15to18` (`1.72+` / `1.78+`)** | **Bouncy Castle License (MIT X Consortium variant)** | `bouncycastle.org/licence.html` (`2026-12-16`) | **COMPLIANT** | Permissive; retain copyright/permission notice |
| **Android `PdfRenderer` / `PdfDocument` / `androidx.pdf`** | **Apache License 2.0** | `developer.android.com` (`2026-12-16`) | **COMPLIANT** | Standard AOSP / Jetpack Apache 2.0 attribution |
| **`LibrePDF/OpenPDF` + `androidawt`** | **Dual LGPL-2.1 / MPL-2.0** | `github.com/LibrePDF/OpenPDF` (`2026-12-16`) | Conditional | File-level copyleft on modified OpenPDF/LGPL relinking nuances on static Android DEX builds; unnecessary legal friction vs Apache 2.0 |
| **`MuPDF`** | **Dual AGPLv3 / Commercial OEM** | `mupdf.com` / `artifex.com` (`2026-12-16`) | **NON-COMPLIANT without OEM license** | Same closed-source commercial negotiation hurdle as iText |

**Codebase Copy Contradiction Flagged (Verified Fact):**
`app/src/main/java/com/example/screens/ToolsFilesSettingsScreens.kt:1018` currently displays to end users: *"No ads, no analytics SDKs, and no accounts. Flipp is open source so you can verify every line of code."* Transitioning to **closed-source** distribution requires updating this string alongside migrating off `itextg` and publishing an accurate third-party open-source license notice screen for Apache 2.0 / MIT dependencies.

---

## 9. Security & Maintenance Risk Assessment

1. **Current Baseline Is Actively Vulnerable (High Risk):**
   - **`itextg:5.5.10`:** Affected by **`CVE-2017-9096`** (High severity, CVSS ~7.5–8.8, XML External Entity / XXE injection in XML/XFA/metadata parsing, fixed only in `5.5.12+` / `7.0.3+`). Although Flipp declares zero `INTERNET` permission (blocking SSRF exfiltration), a crafted local PDF processed by `PdfReader` could still trigger **local app-sandbox file read/disclosure or Billion-Laughs DoS**. iText 5 / `iTextG` is **End-of-Life**.
   - **`SpongyCastle 1.47.0.2`:** Based on ~2012 BouncyCastle `1.47`, unmaintained for over a decade and missing years of ASN.1 parser, timing-channel, and cipher hardening fixes.
2. **Threat Model in Offline Flipp:**
   - Even with zero network permissions, PDF parsers execute on **untrusted user-supplied files** downloaded from email, messaging apps, or browsers. The primary risks are **Denial of Service (`OutOfMemoryError`, `StackOverflowError`, infinite loops)**, **path traversal in malformed filenames/embedded data**, and **cryptographic weaknesses** in protected outputs.
3. **Maintenance & CVE Posture of Candidates (2026-12-16):**
   - **`TomRoush/PdfBox-Android:2.0.27.0` (Stagnant Upstream Port — Medium Risk):** Last published **Jan 2, 2023**, while upstream Apache PDFBox `2.0.x` continued receiving 10 maintenance releases up to **`2.0.37` (July 12, 2026)** and `3.0.x` reached **`3.0.8` (July 8, 2026)**. Upstream `2.0.28`–`2.0.37` fixed parser `StackOverflowError` recursion bugs (`BaseParser`), `TTFSubsetter` concurrency exceptions, Type1 font bounds crashes, and catastrophic backtracking/hangs in `PlainText.Paragraph.getLines`. *(Note: `CVE-2026-23907` / `CVE-2026-33929` affected `pdfbox-examples`'s `ExtractEmbeddedFiles` snippet—not `pdfbox-android` core—so Flipp would not inherit it unless copying example code.)* **Mitigation:** Fork `TomRoush/PdfBox-Android` under Apache 2.0 and cherry-pick upstream Apache PDFBox `2.0.28`–`2.0.37` core parser/font fixes into an internal AAR/module, or isolate structural/compression parsing in `QPDF`.
   - **`QPDF 12.4.3` (Actively Maintained — Low Risk):** Actively maintained in 2026 under Apache 2.0 with fuzz-tested C++ PDF parsing and modern memory safety refactors (`std::shared_ptr` since v11). Requires NDK rebuild tracking if CVEs arise.
   - **`iText Core 9.8.1` (Actively Maintained — Low Risk):** Released **Nov 17, 2026**, commercially supported SLA, modern parser/crypto hardening.
   - **`bcprov-jdk15to18`:** Must track latest patched release (e.g., `1.78+` / `1.8x` line rather than freezing at `1.72`) to avoid historical BouncyCastle ASN.1/timing CVEs.

---

## 10. Android Performance, Memory & Compatibility Analysis

1. **Android 15/16 16 KB ELF Page Size Requirement (`targetSdk = 36`):**
   - Pure JVM/ART dependencies (**`PdfBox-Android`**, **`iText Core Android`**, **`BouncyCastle`**) contain **zero native `.so` binaries** and are automatically compliant with Google Play's 16 KB memory page mandate.
   - Any native C/C++ candidate (**`QPDF`**, **`MuPDF`**, **`PdfiumAndroid`**) compiles `.so` binaries across ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and **must** be linked with **NDK r28+** / `-Wl,-z,max-page-size=16384` (and `16 KB` `LOAD` segment alignment verified with `llvm-objdump`), or Play Console will reject / warn on `targetSdk 35/36` builds.
2. **Heap / OOM Risk on Large Mobile PDFs:**
   - Pure-Java `PdfBox-Android` builds large `COSDictionary`/`COSStream` object graphs in ART heap unless configured with **`MemoryUsageSetting.setupTempFileOnly()`** (wired to Flipp's `ScratchFileManager` cache directory, guaranteeing cleanup). Without temp-file paging, multi-hundred-MB merges or scanned PDFs risk `OutOfMemoryError` on 2–4 GB RAM devices.
   - Keeping **Android `PdfRenderer`** for all rendering, thumbnails, page counts, and `PDF to Images` preserves **native C++ Skia/PDFium rendering speed**, completely avoiding `PdfBox-Android`'s slower pure-Java `PDFRenderer` and AWT font fallback overhead.
   - Offloading `Compress PDF` and `Merge`/`Split`/`Reorder`/`Delete` to **`QPDF` (C++)** keeps large structural rewrites off the ART garbage collector entirely, avoiding Java heap spikes.
3. **Initialization & Concurrency:**
   - `PdfBox-Android` requires calling `PDFBoxResourceLoader.init(context)` once before PDFBox operations (e.g., lazy-initialized on `Dispatchers.IO` or in `Application.onCreate()`—avoid blocking cold launch frame time).
   - **Pre-existing Bug Noted (Verified Fact):** `PdfToTextScreen.kt:163` updates Compose state (`progressVal`) directly inside `PdfUtils.extractTextFromPdf` while running on `Dispatchers.IO`; migrating the engine should dispatch progress callbacks safely via `MutableStateFlow` / `Dispatchers.Main`.
4. **APK / AAB Size Impact (External Documentation / Unbenchmarked Locally):**
   - Current `itextg:5.5.10` + `spongycastle` (~1.4 MB + ~2 MB before R8) vs `PdfBox-Android:2.0.27.0` (~4–5 MB AAR, ~5–7 MB APK impact pre-R8 depending on glyph/CMap retention) + `bcprov-jdk15to18` (~3–5 MB pre-R8) + optional `QPDF` native `.so` per ABI (~1.5–3 MB per ABI compressed in App Bundle). Exact post-R8 AAB delta is **UNVERIFIED** until a POC build is measured.
   - **Important:** `PdfBox-Android` CMap/glyph resource files and BouncyCastle cipher classes require explicit R8 `-keep` rules (`proguard-rules.pro`) because `isMinifyEnabled = true` and `isShrinkResources = true` are active in `app/build.gradle.kts:80-81`.

---

## 11. Per-Feature Migration Complexity & Effort Breakdown

| Workstream / Tool | Complexity | Key Engineering Work Required |
|---|---|---|
| **Core Architecture & Abstraction (`PdfEngine` interface + `PdfOutcome` domain errors)** | **MEDIUM** | Decouple `UnlockPdfScreen.kt:58` from `BadPasswordException`; unify scratch-file lifecycle (`MemoryUsageSetting.setupTempFileOnly()` + `ScratchFileManager`); add `PDFBoxResourceLoader` & JCA init; configure R8 rules |
| **PDF to Images / Thumbnails / Page Count / Image Watermark** | **LOW (Zero Engine Migration)** | Already uses `PdfRenderer` and `ImageUtils` (`Bitmap`/`Canvas`)! Zero PDF engine replacement needed |
| **Images to PDF (`combineImagesToPdf`)** | **LOW** | Replace `Document`/`Image.getInstance` with `PDDocument` + `JPEGFactory`/`LosslessFactory` + `PDPageContentStream` |
| **PDF to Text & PDF to Word (`extractTextFromPdf`, `convertPdfToWordDocx`)** | **LOW** | Replace `PdfTextExtractor` with `PDFTextStripper`; keep existing pure-Kotlin `.docx` `ZipOutputStream` builder; fix `PdfToTextScreen.kt:163` thread-unsafe progress mutation |
| **Add Page Numbers (`addPageNumbers`)** | **LOW** | Replace `ColumnText`/`showTextAligned` with `PDPageContentStream` + font width centering calculation (`PDType1Font` / `PDType0Font`) |
| **Add Watermark (PDF path)** | **LOW** | Replace `PdfGState`/`showTextAligned` with `PDExtendedGraphicsState` opacity + `Matrix.getRotateInstance` single & 3x4 grid |
| **Sign PDF (Visual Signature Stamp)** | **LOW** | Replace `Image.getInstance` with `LosslessFactory.createFromImage` + `PDPageContentStream.drawImage` |
| **Merge / Split / Rearrange / Delete Pages** | **LOW** (PDFBox) / **MEDIUM** (QPDF JNI) | Straightforward `PDFMergerUtility` / `PDDocument.importPage` in PDFBox, OR thin JNI wrapper around `QPDF` C++ for faster low-RAM execution |
| **Protect PDF & Unlock PDF (AES-256 `R=6`)** | **MEDIUM** | `StandardProtectionPolicy(256)` + `BouncyCastleProvider` (`bcprov`) OR `QPDF --encrypt/--decrypt`; verify cross-reader compatibility (Adobe Acrobat, Chrome, macOS Preview, Android `PdfRenderer`) |
| **Text to PDF (`textToPdf`)** | **MEDIUM** | Implement custom word-wrapping (`LEFT`, `CENTER`, `RIGHT`, `JUSTIFIED`), paragraph spacing, and auto multi-page breaking; fix pre-existing `LEGAL` fallback (`PdfUtils.kt:392`) and load a bundled/system TTF via `PDType0Font` so non-WinAnsi Unicode no longer disappears |
| **Edit PDF (`stampAnnotationsOnPdfPages` + `getPdfPageGeometry`)** | **MEDIUM–HIGH** | Port CropBox + rotation-compensated `Matrix` math, round line-cap/join strokes, `PDExtendedGraphicsState` highlighter alpha, shapes, and rotated `showTextAtOffset`; rigorously regression-test `0°/90°/180°/270°` rotated PDFs |
| **PDF Scanner (`ScannerPdfEngine.exportToA4Pdf` & `validateAndCountPdfPages`)** | **HIGH** | Replace `writer.getImportedPage` + affine matrix with `LayerUtility.importPageAsForm(srcDoc, pageIndex)` + `Matrix` transform + vector stroke overlay; handle multi-source `PDDocument` lifecycle without OOM |
| **Compress PDF (`compressPdf`)** | **HIGH** (if Hybrid `QPDF`) / **BLOCKED PARITY** (if PDFBox 2.0 alone) | Pure `PdfBox-Android 2.0.27.0` cannot write `ObjStm`/`XRefStm` like `PdfStamper.setFullCompression()`. Full parity requires **`QPDF` (NDK CMake + JNI + 16 KB alignment)** or upstream PDFBox `3.0` porting |
| **Unit & Robolectric Test Suite (12+ test files)** | **MEDIUM–HIGH** | Rewrite all iText fixture builders and assertion readers across 12 test files (`PdfUtils*Test`, `Protect/Unlock*Test`, `ScannerPdfEngineTest`, `StitchPostUploadScreenshotTest`) to use the new engine + add rotated-PDF, AES-256 round-trip, and large-file OOM tests |
| **Settings Copy & Attribution Compliance** | **LOW** | Update `ToolsFilesSettingsScreens.kt:1018` ("open source" copy) and add Apache 2.0 / MIT third-party license notices |

---

## 12. Option B vs. Option C vs. Hybrid Tradeoff Comparison Table

| Dimension | Option B: Commercial `iText Core Android 9.8.x` | Pure Option C: `PdfBox-Android 2.0.27.0` + `PdfRenderer` (existing) + `bcprov` | **Recommended Hybrid:** `PdfRenderer`/`Canvas` (kept) + `PdfBox-Android` (patched 2.0.37 fixes) + `bcprov` + `QPDF` (Apache 2.0 NDK) |
|---|---|---|---|
| **License & Closed-Source Safety** | Commercial OEM license required from Apryse | **100% Permissive** (Apache 2.0 + MIT) | **100% Permissive** (Apache 2.0 + MIT) |
| **Direct Cash / Royalty Cost** | Custom OEM pricing (unknown; per-app/per-install/annual contract) | **$0** | **$0** |
| **Feature Parity (All 17 Tools)** | **FULL** (closest conceptual match, though iText 5 -> 9 is still a full API rewrite) | **16/17 FULL/CUSTOM**; **`Compress PDF` regresses** (no `ObjStm` write in PDFBox 2.0) | **17/17 FULL/CUSTOM** (`QPDF` preserves lossless `ObjStm`/`XRefStm` compression) |
| **Security & Maintenance Posture (2026)** | Active (`9.8.1`, Nov 2026), commercial security SLA | **Concern:** upstream `PdfBox-Android` frozen at Jan 2023 (`2.0.27.0`), 10 patch versions behind `2.0.37` | **Strong:** `QPDF 12.4.3` active + cherry-picked `2.0.37` stability patches in vendored `PdfBox-Android` |
| **Memory & Large-PDF Performance** | Good (Java stream model + `Kernel` optimizations) | Moderate (requires `setupTempFileOnly()`; high ART GC pressure on huge merges) | **Best:** `PdfRenderer` C++ renders + `QPDF` C++ executes structural/compress/crypto off Java heap |
| **16 KB ELF Page Size Compliance** | Automatic (pure JVM) | Automatic (pure JVM) | Requires NDK r28+ CMake build flags (`-Wl,-z,max-page-size=16384`) + `llvm-objdump` check |
| **Future Cryptographic Signing Readiness** | Turnkey (`sign-android`) | Requires custom `bcpkix` CMS integration | Same as Option C (`bcpkix` + `PdfBox-Android` incremental save) |
| **Estimated Migration Effort** | **Medium–High** (iText 5 -> 9 is a complete breaking API change + 12 test files + OEM contracting) | **Medium–High** (custom `Text to PDF` + `LayerUtility` + R8 + 12 test files, with `Compress PDF` regression) | **High** (adds CMake/JNI wrapper for `QPDF`, though eliminates `Compress PDF` regression & OOM risk) |

---

## 13. Final Recommendation

**Verdict:** **`RECOMMEND HYBRID`**

Specifically, Flipp should migrate off `itextg:5.5.10` and `spongycastle:1.47.0.2` to an **all-permissive Hybrid Stack (Apache 2.0 + MIT)** rather than paying recurring closed-source OEM licensing fees for iText Core or shipping an incomplete/unpatched pure `PdfBox-Android 2.0.27.0` drop-in:

1. **Retain Android `PdfRenderer` + `Bitmap`/`Canvas` (Apache 2.0)** for page counts, UI previews, `PDF to Images`, scanner PDF rasterization, and image watermarking—preserving native C++/Skia rendering speed with zero rewrite.
2. **Adopt `PdfBox-Android` (Apache 2.0, vendored from `2.0.27.0` with upstream Apache PDFBox `2.0.28`–`2.0.37` core parser/font bugfixes) + `org.bouncycastle:bcprov-jdk15to18` (MIT)** for `Text to PDF` (with `PDType0Font` Unicode + custom line-wrap), `Images to PDF`, `PDF to Text`, `PDF to Word`, `Edit PDF` vector/text stamping, `Sign PDF` visual stamping, `Add Page Numbers`, `Add Watermark`, and `ScannerPdfEngine` A4 vector pass-through (`LayerUtility`).
3. **Integrate `QPDF 12.x` (Apache 2.0 via CMake/JNI with 16 KB ELF alignment)** for **`Compress PDF`**, and optionally `Merge`, `Split`, `Rearrange`, `Delete`, `Protect (AES-256 R=6)`, and `Unlock`.

**Why `RECOMMEND HYBRID` Wins Over Alternatives:**
- **Eliminates AGPLv3 & Commercial Lock-In:** 100% Apache 2.0 + MIT-style licensing aligns cleanly with closed-source Google Play distribution with $0 per-install royalties.
- **Closes Pure Option C's Only Functional Regression & Security Lag:** Relying on `PdfBox-Android 2.0.27.0` alone breaks `Compress PDF`'s `ObjStm`/`XRefStm` parity and leaves Flipp on a January 2023 Java codebase. Pairing `QPDF 12.x` (plus `2.0.37` cherry-picks) resolves both compression parity and parser robustness.
- **Phased Execution Path:** If engineering bandwidth prioritizes speed-to-release over JNI setup, Phase 1 of migration can ship `PdfBox-Android + bcprov` first (explicitly scoping `Compress PDF` as Flate-stream-only until Phase 2 `QPDF` JNI lands), OR conversely, **Option B (`iText Core Android 9.8.x`)** should only be reconsidered if Apryse offers an acceptable flat closed-source OEM quote and the team forbids any NDK C++ code.

---

## 14. Unverified Assumptions, Unknowns & Required Follow-Up Before Implementation

1. **Commercial iText Core OEM Pricing (Unknown):** Exact Apryse OEM pricing, minimum commitments, and per-user/per-install royalty structures for a closed-source consumer Android app are non-public (`itextpdf.com`). *Follow-up:* Only request an OEM quote if leadership wishes to price-benchmark Option B before approving Hybrid.
2. **Post-R8 AAB Size & Memory Benchmarks (Unverified):** Exact release AAB size delta and peak RSS memory on 100-page / 50 MB PDFs for `PdfBox-Android + bcprov + QPDF` vs `itextg` have not been measured. *Follow-up:* Run a throwaway POC branch measuring release AAB size (`bundleRelease`) and Robolectric/device memory on large multi-page fixtures.
3. **Android `PdfBox-Android` AES-256 `R=6` Cross-Reader Verification (Unverified):** Verified externally that `bcprov` JCA registration is required on Android, but cross-reader round-trips (PDF encrypted on Android API 26–36 opening cleanly in Adobe Acrobat, macOS Preview, Chrome PDFium, and Android `PdfRenderer`) must be verified experimentally during implementation.
4. **Upstream `2.0.37` Cherry-Pick Scope (Unverified):** Diff size between `TomRoush/PdfBox-Android:2.0.27.0` and Apache PDFBox `2.0.37` (Android AWT-stripped files only) has not been audited line-by-line yet. *Follow-up:* Audit `BaseParser`, `TTFSubsetter`, `Type1CharStringParser`, and `PlainText` diffs if vendoring `PdfBox-Android`.
5. **QPDF NDK Cross-Compilation & Crypto Backend (Unverified):** QPDF builds cleanly via CMake, but requires deciding between QPDF's built-in internal crypto (`gnutls`/`openssl`/internal SHA2/AES) and verifying zero `-Wl,-z,max-page-size=16384` violations via `llvm-objdump` across `arm64-v8a`, `armeabi-v7a`, and `x86_64`.
6. **Product Roadmap for True Cryptographic Signatures (`Sign PDF`):** Confirm whether `Sign PDF` will remain a visual signature stamper (as currently built) or expand later to PKCS#12/PAdES cryptographic signatures, which would require adding `org.bouncycastle:bcpkix-jdk15to18`.
7. **Closed-Source Copy Cleanup (`ToolsFilesSettingsScreens.kt:1018`):** Schedule updating `"Flipp is open source so you can verify every line of code."` and adding an Open Source Licenses attribution screen for Apache 2.0 / MIT libraries alongside engine migration.

---

## Primary Sources & References (Accessed 2026-12-16)

- **TomRoush/PdfBox-Android (`2.0.27.0`, Apache 2.0, released Jan 2, 2023):** https://github.com/TomRoush/PdfBox-Android (accessed 2026-12-16)
- **Apache PDFBox (`2.0.37` & `3.0.8`, Apache 2.0, `CompressParameters`, `StandardProtectionPolicy`, security model):** https://pdfbox.apache.org/ and Maven Central `org.apache.pdfbox:pdfbox` (accessed 2026-12-16)
- **Apache PDFBox `pdfbox-examples` Advisories (`CVE-2026-23907`, `CVE-2026-33929`):** CVE Record / NVD (`cve.org`, accessed 2026-12-16)
- **iText `5.5.10` / `iTextG` EOL & `CVE-2017-9096` (XXE):** https://www.cve.org/CVERecord?id=CVE-2017-9096 and https://itextpdf.com/ (accessed 2026-12-16)
- **iText Core (`9.8.1`, `com.itextpdf.android:*-android`, AGPLv3 & Commercial/OEM Licensing via Apryse):** https://itextpdf.com/ and https://apryse.com/ (accessed 2026-12-16)
- **QPDF (`12.4.3`, Apache 2.0):** https://github.com/qpdf/qpdf (accessed 2026-12-16)
- **Bouncy Castle License (MIT X Consortium variant) & `bcprov-jdk15to18` / SpongyCastle `1.47.0.2` deprecation:** https://www.bouncycastle.org/licence.html (accessed 2026-12-16)
- **Android `PdfRenderer`, Android 9+ Cryptography / Conscrypt Deprecations, `androidx.pdf:1.0.0-beta01` (Aug 26, 2026), and 16 KB Page Size Mandate:** https://developer.android.com/ (accessed 2026-12-16)
- **LibrePDF/OpenPDF (LGPL-2.1 / MPL-2.0) & `androidawt`:** https://github.com/LibrePDF/OpenPDF (accessed 2026-12-16)
- **MuPDF (AGPLv3 / Commercial OEM):** https://mupdf.com/ and https://artifex.com/ (accessed 2026-12-16)
