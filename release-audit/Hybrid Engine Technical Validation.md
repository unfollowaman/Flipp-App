# Flipp — Phase 0.6: Hybrid PDF Engine Technical Validation

**Validation Date:** 2026-12-16  
**Target Application:** Flipp (`applicationId = "com.aistudio.flipp.zkxqpv"`, namespace `com.example`, `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1`, Java 11 bytecode, Kotlin + Jetpack Compose)  
**Operating Constraints:** 100% offline (`zero INTERNET` permission in `app/src/main/AndroidManifest.xml`), SAF-only I/O (`OpenDocument`, `OpenMultipleDocuments`, `CreateDocument`), closed-source Google Play distribution  
**Scope Constraint:** Strictly **READ-ONLY** technical validation. Zero Flipp application source files, Gradle/TOML configs, manifests, resources, or tests were modified. All upstream clones, NDK cross-compiles, Java/C++ probes, and compression benchmarks were executed in isolation under `/tmp/flipp_phase06_research/`.

**Evidence Tags Used Throughout:**
- **`VERIFIED`** — Directly observed in repository files, compiled JAR/AAR bytecode, upstream source code, or official artifacts on disk.
- **`EXPERIMENTALLY VERIFIED`** — Measured or executed directly during Phase 0.6 via NDK CMake builds, ELF inspection tools (`llvm-objdump` / `llvm-readelf` / `llvm-strip`), JVM harness runs, or `qpdf` CLI binaries.
- **`INFERRED`** — Engineering conclusion derived logically from verified evidence without a full end-to-end Android ART execution.
- **`UNVERIFIED`** — Not yet executed on physical Android ART hardware / 16 KB emulator / Play Console (explicitly bounded by the container's lack of ADB/emulator).

---

## 1. Executive Summary

Phase 0.6 independently tested the four-component **Hybrid PDF Architecture** proposed in `release-audit/PDF Engine Feasibility.md` to replace `com.itextpdf:itextg:5.5.10` (AGPLv3) and `com.madgag:scprov-jdk15on:1.47.0.2` / `scpkix-jdk15on:1.47.0.2`:

1. **Android `PdfRenderer` + `Bitmap` / `Canvas`** (existing Apache 2.0 platform stack — retained unchanged for rendering, thumbnails, page counts, `PDF to Images`, and image watermarking).
2. **`TomRoush/PdfBox-Android` (`2.0.27.0`, Apache 2.0)** for PDF creation (`Images to PDF`, `Text to PDF`), text extraction (`PDF to Text`, `PDF to Word`), visual/vector stamping (`Edit PDF`, `Sign PDF`, `Add Page Numbers`, `Add Watermark`), and vector page pass-through (`ScannerPdfEngine` via `LayerUtility`).
3. **`org.bouncycastle:bcprov-jdk15to18` (`1.87`, MIT-style Bouncy Castle License)** evaluated alongside Android's built-in JCA/Conscrypt provider and `PdfBox-Android`'s transitive security handler dependencies.
4. **`QPDF` (`12.4.3`, Apache 2.0 native C++)** for lossless object-stream compression (`Compress PDF`), structural page operations (`Merge`, `Split`, `Rearrange`, `Delete`), and AES-256 encryption/decryption (`Protect PDF`, `Unlock PDF`).

### Core Validation Results

- **QPDF Android NDK Build & 16 KB ELF Alignment (`EXPERIMENTALLY VERIFIED`):** QPDF `v12.4.3` builds cleanly via CMake + Ninja using Android **NDK r28c (`28.2.13676358`)** at `android-26` for `arm64-v8a` (**3.9 MB** stripped), `armeabi-v7a` (**2.6 MB** stripped), and `x86_64` (**4.1 MB** stripped), with **all `PT_LOAD` segments `0x4000` (16 KB) aligned** and zero OpenSSL, GnuTLS, or `libc++_shared.so` dependencies. **Crucial build discovery:** QPDF `12.4.3` has a hard build-time dependency on **`libjpeg`** (`Pl_DCT.cc` / `jpeglib.h`) which is absent from the Android NDK sysroot, requiring static cross-compilation of **`libjpeg-turbo` (`3.1.3`)** with `-DSTATIC_JPEG=ON`.
- **Encryption Compatibility Discovery (`EXPERIMENTALLY VERIFIED`):** Prior assumptions that `itextg:5.5.10` writes AES-256 `R=6` were **disproved**. Bytecode inspection and runtime output confirm `itextg:5.5.10` (`PdfWriter.ENCRYPTION_AES_256`) emits **AES-256 Revision 5 (`/V 5 /R 5 /Length 256 /P -1836 /CFM /AESV3`)** and **throws `InvalidPdfException: Unknown encryption type R = 6`** when reading modern PDF 2.0 `R=6` files produced by `QPDF` or `PDFBox`. Both `QPDF 12.4.3` and `PdfBox-Android 2.0.27.0` read `R=5` and `R=6` seamlessly and emit ISO 32000-2 **`R=6`** by default (`QPDF` also supports `--force-R5`).
- **QPDF Compression Benchmarks (`EXPERIMENTALLY VERIFIED`):** Across all 7 fixture classes (including encrypted `R=5`/`R=6`), `QPDF 12.4.3` matched or outperformed `iTextG 5.5.10` while running **~6.8× faster** (`61.9 ms` vs `422 ms`) and consuming **~8× less peak RSS** (`17.6 MB` vs `140 MB`) on a 20-page `7.8 MB` scanned PDF. Meanwhile, `PDFBox 2.0.27` **bloated** an already-compressed `ObjStm` PDF by **`+41.21%`** and an annotated PDF by **`+11.08%`**, confirming QPDF is essential for lossless compression parity.
- **PdfBox-Android Maintenance & Transitive Hazards (`VERIFIED`):** Between `pdfbox 2.0.27` and `2.0.37`, **300 source files** changed (`258` in `pdfbox/`, `42` in `fontbox/`), including critical DoS/crash fixes (`BaseParser` `MAX_RECURSION_DEPTH = 500`, `COSParser` zero/negative stream-length checks, `PlainText` `width <= 0` loop guard, `TTFSubsetter` `TIMEZONE_UTC` thread safety). Worse, `PdfBox-Android 2.0.27.0` pulls **`bcprov`, `bcpkix`, and `bcutil` `1.72`** transitively (with known 2023–2026 CVEs), its `SecurityHandlerFactory` + `consumer-proguard-rules.txt` forcefully retains `PublicKeySecurityHandler` (referencing `bcpkix`/`bcutil`), and `SecurityProvider.java:53-54` calls `Security.removeProvider("BC")`.
- **Hindi / Devanagari Caveat (`EXPERIMENTALLY VERIFIED`):** `PDType0Font.load` embeds TrueType fonts and extracts Unicode text identically via `PDFTextStripper`, **but FontBox `2.0.27` lacks `GsubWorker` / OpenType `GSUB` shaping** (available only in PDFBox `3.0.2+`). Conjunct ligatures and pre-base matras render as unshaped nominal glyphs in PDFBox `2.0.x` (though still far better than Flipp's current `BaseFont.WINANSI` which strips Hindi completely).

**Final Verdict:** **`CONDITIONAL GO`** — Proceed with the Hybrid Architecture (`PdfRenderer` + `PdfBox-Android` + `QPDF` + updated/pruned Bouncy Castle handling) **subject to** the mandatory dependency, R8, vendoring/patching, and on-device ART verification conditions detailed in Section 14.

---

## 2. Corrected Encryption Revision Analysis

### 2.1 Correction to `PdfUtils.kt` Baseline (`VERIFIED` & `EXPERIMENTALLY VERIFIED`)

Inspecting `app/src/main/java/com/example/PdfUtils.kt:289-315` confirms `protectPdf` configures:
```kotlin
stamper.setEncryption(
    password.toByteArray(),
    password.toByteArray(),
    PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
    PdfWriter.ENCRYPTION_AES_256
)
```
Earlier Phase 0.5 notes treated `PdfWriter.ENCRYPTION_AES_256` as `R=6` or `R=5` interchangeably. Bytecode inspection (`javap` on `itextg-5.5.10.jar` `PdfEncryption`) and raw trailer extraction of a PDF generated by `itextg-5.5.10.jar` + SpongyCastle `1.47.0.2` (`ItextEncTest.java`) **experimentally proved** `iTextG 5.5.10` implements **PDF 1.7 ExtensionLevel 3 (AES-256 Revision 5)**, NOT ISO 32000-2 Revision 6:

```text
7 0 obj
<</Filter/Standard/V 5/R 5/Length 256/P -1836/CF<</StdCF<</CFM/AESV3/AuthEvent/DocOpen/Length 32>>>>/StmF/StdCF/StrF/StdCF ...>>
endobj
```

Note also why `iTextG` failed at first when invoked standalone without `sc-light-jdk15on-1.47.0.2.jar`: `PdfEncryption.<init>` requires `org/spongycastle/asn1/ASN1OctetString`, resolved only via `scprov` -> `sc-light` (`release-audit/PDF Engine Feasibility.md:74`).

### 2.2 Permission Bitmask (`/P`) Behavior Across Engines (`VERIFIED` & `EXPERIMENTALLY VERIFIED`)

- **`iTextG 5.5.10` (`ALLOW_PRINTING | ALLOW_COPY`):** Writes **`/P = -1836`** (bits 3, 5, 12 set; bit 10 accessibility extraction = `0`).
- **`PDFBox 2.0.27` (`StandardProtectionPolicy` `keyLength = 256`):** With `canPrint = true`, `canExtractContent = true`, `canExtractForAccessibility = false`, all modify bits `false`, writes **`/V 5 /R 6 /Length 256 /P = -1836`**. *(Note: When opening a PDF whose user and owner passwords are identical, `PDDocument.getCurrentAccessPermission().getPermissionBytes()` returns `-4` in memory because owner authentication unlocks full permissions, while the on-disk `/Encrypt` dictionary still holds `P = -1836` as verified by `qpdf --show-encryption`.)*
- **`QPDF 12.4.3` (`--encrypt ... 256`):** By default produces **Revision 6 (`/V 5 /R 6`)** (`--force-R5` produces **Revision 5**). In `QPDFWriter.cc:1017` (`if (!allow_accessibility && encryption->getR() <= 3)`), QPDF enforces ISO 32000-2 §7.6.3.2 by keeping bit 10 (`512`, accessibility extraction) set to `1` for `R >= 4`, resulting in **`/P = -1324`** (`-1836 + 512`) rather than `-1836` when `--accessibility=n` is passed.

### 2.3 Cross-Engine Compatibility Matrix (`EXPERIMENTALLY VERIFIED`)

Tests executed across `itextg:5.5.10` (+ SpongyCastle `1.47.0.2`), `pdfbox:2.0.27` (+ `bcprov-jdk15to18:1.87`), and `qpdf 12.4.3` with password `"TestPass123!"` and wrong password `"WrongPassword"`:

| # | Producer -> Reader Pair | Generated Spec | Read / Decrypt Result | Permissions / Metadata Check | Wrong-Password Behavior |
|---|---|---|---|---|---|
| 1 | **`iTextG 5.5.10` -> `QPDF 12.4.3`** | `V=5, R=5, AES-256, P=-1836` | **PASS** (`--decrypt` exit `0`) | Preserved `R=5`, `P=-1836`, print + extract allowed | Exit `2` (`invalid password`) |
| 2 | **`iTextG 5.5.10` -> `PDFBox 2.0.27`** | `V=5, R=5, AES-256, P=-1836` | **PASS** (`PDDocument.load` + `setAllSecurityToBeRemoved(true)` -> unencrypted valid PDF) | `R=5`, `Len=256`, `isEncrypted=false` after save | Throws `InvalidPasswordException` |
| 3 | **`QPDF 12.4.3` (default) -> `PDFBox 2.0.27`** | `V=5, R=6, AES-256, P=-1324` | **PASS** (decrypted save valid) | `R=6`, `Len=256`, `isEncrypted=false` after save | Throws `InvalidPasswordException` |
| 4 | **`QPDF 12.4.3` (default) -> `iTextG 5.5.10`** | `V=5, R=6, AES-256, P=-1324` | **FAIL** | Throws `InvalidPdfException: Unknown encryption type R = 6` | Not reached (unsupported `R=6`) |
| 5 | **`QPDF 12.4.3 --force-R5` -> `iTextG 5.5.10`** | `V=5, R=5, AES-256, P=-1324` | **PASS** (`CryptoMode=3`, `pages=1`) | `P=-1324` read cleanly | Throws `BadPasswordException` |
| 6 | **`PDFBox 2.0.27` (256-bit) -> `QPDF 12.4.3`** | `V=5, R=6, AES-256, P=-1836` | **PASS** (`--show-encryption` exit `0`) | `R=6`, `P=-1836`, `User/Owner` matched | Exit `2` (`invalid password`) |
| 7 | **`PDFBox 2.0.27` (256-bit) -> `iTextG 5.5.10`** | `V=5, R=6, AES-256, P=-1836` | **FAIL** | Throws `InvalidPdfException: Unknown encryption type R = 6` | Not reached (unsupported `R=6`) |
| 8 | **`PDFBox 2.0.27` (256-bit) -> `PDFBox 2.0.27`** | `V=5, R=6, AES-256, P=-1836` | **PASS** (also **PASS without `bcprov` on JVM** via `TestNoBC.java`) | `R=6`, `Len=256`, decrypted save valid | Throws `InvalidPasswordException` |

**Compatibility Trade-off (`VERIFIED` & `INFERRED`):**
- **R=6 is the correct modern default:** R=5 (Adobe Acrobat 9 ExtensionLevel 3) had a known key-validation weakness and was deprecated without ratification in ISO 32000-2, which standardized **R=6** (hardened SHA-256/384/512 KDF loop). All modern readers (Acrobat X/XI+, Chrome/Edge/Android `PdfRenderer`/PDFium, macOS Preview, PDFBox, QPDF) support R=6.
- **Backwards-compatibility caveat:** Legacy viewers predating ISO 32000-2 / Acrobat X (such as iText 5 / `iTextG 5.5.10` apps) **cannot open R=6 PDFs**. Because Flipp's UI (`ProtectPdfScreen`) uses `"AES-256"` without specifying revision, migrating `Protect PDF` to **R=6** is a strict security upgrade; `QPDF`'s `--force-R5` flag remains available only if an explicit "Legacy Compatibility" toggle were ever desired (not recommended by default).

---

## 3. QPDF Android Build Feasibility

### 3.1 Upstream Source & Build Dependency Discovery (`VERIFIED` & `EXPERIMENTALLY VERIFIED`)

- **Upstream Repository:** `https://github.com/qpdf/qpdf.git`, tag **`v12.4.3`** (commit `ef1d5e746fff340928cbc8ee4dffe82074abbbc7`, released `2026-12-05T13:59:23Z`, License: Apache-2.0).
- **Mandatory External Dependency Found:** `libqpdf/CMakeLists.txt` requires both `zlib` (present in the Android NDK sysroot as `libz.so`) and **`libjpeg`** (`jpeglib.h` + `libjpeg.a` for `Pl_DCT.cc`, **not** present in the Android NDK sysroot).
- **Selected JPEG Static Dependency:** Cross-compiled **`libjpeg-turbo` `3.1.3`** (commit `af9c1c268520a29adf98cad5138dafe612b3d318`; latest tag `3.2.1` also available) as a static library (`-DENABLE_SHARED=OFF -DENABLE_STATIC=ON -DWITH_SIMD=OFF -DWITH_TURBOJPEG=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON`) and linked statically into QPDF via `-DSTATIC_JPEG=ON`.
- **Selected Crypto Backend:** `-DUSE_IMPLICIT_CRYPTO=OFF -DREQUIRE_CRYPTO_NATIVE=ON -DDEFAULT_CRYPTO=native`. Inspecting `QPDFCrypto_native.cc` and `SecureRandomDataProvider.cc` confirms `native` crypto uses QPDF's embedded `MD5_native`, `RC4_native`, `SHA2_native` (`sphlib 3.0`, MIT), `AES_PDF_native` (`rijndael.cc`, Public Domain), and `/dev/urandom` -> `/dev/arandom` -> `/dev/random` CSPRNG (accessible on Android API 26+ sandboxes without permissions). Zero external OpenSSL or GnuTLS `.so` binaries are required.

### 3.2 NDK Toolchain, CMake Flags & Cross-Compilation Results (`EXPERIMENTALLY VERIFIED`)

- **SDK / NDK Versions Used:** Android **NDK `28.2.13676358` (`r28c`)**, **CMake `3.31.6`**, **Ninja**, `ANDROID_PLATFORM=android-26`, `ANDROID_STL=c++_static` (default for NDK CMake toolchain when `-DANDROID_STL=c++_shared` is omitted).
- **Critical Linker Flag:** `-DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384"` and `-DCMAKE_CXX_FLAGS="-fexceptions -frtti"`.
- **Built All 3 Target ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`):**

| ABI | Unstripped `libqpdf.so` | Stripped `libqpdf.so` (`llvm-strip --strip-unneeded`) | `NEEDED` Dynamic Libraries (`llvm-readelf -d`) | `PT_LOAD` Segment Alignment (`llvm-objdump -p`) | 16 KB Page Compliant? |
|---|---|---|---|---|---|
| **`arm64-v8a`** | `65 MB` | **`3.9 MB`** | `libz.so`, `libm.so`, `libdl.so`, `libc.so` | All 3 `LOAD` segments: **`align 2**14`** (`0x4000`) | **PASS** (`VERIFIED`) |
| **`armeabi-v7a`** | `55 MB` | **`2.6 MB`** | `libz.so`, `libm.so`, `libdl.so`, `libc.so` | All 3 `LOAD` segments: **`align 2**14`** (`0x4000`) | **PASS** (`VERIFIED`) |
| **`x86_64`** | `62 MB` | **`4.1 MB`** | `libz.so`, `libm.so`, `libdl.so`, `libc.so` | All 3 `LOAD` segments: **`align 2**14`** (`0x4000`) | **PASS** (`VERIFIED`) |

*(Note: Notice zero `libc++_shared.so` in `NEEDED` — consistent with Flipp's existing merged `.so` binaries inspected in `app/build/intermediates/merged_native_libs/debug/`, namely `libandroidx.graphics.path.so` (`10K`), `libimage_processing_util_jni.so` (`29K`), and `libsurface_util_jni.so` (`5.0K`), none of which ship `libc++_shared.so` and all of which already use `0x4000` `LOAD` alignment.)*

### 3.3 Static `libqpdf.a` + Single `libflipp_qpdf_jni.so` Optimization (`INFERRED`)

Instead of shipping two `.so` files per ABI (`libqpdf.so` + a JNI wrapper `libflipp_qpdf_jni.so`), Flipp's production CMake build should compile `libqpdf` as a **static library** (`-DBUILD_SHARED_LIBS=OFF`) and link it directly into a single **`libflipp_qpdf_jni.so`** with `-Wl,--gc-sections`, `-ffunction-sections`, `-fdata-sections`, and `-fvisibility=hidden`. That removes unused CLI (`qpdf-job` JSON/arg parsing) symbols and avoids cross-DSO RTTI/symbol export overhead, keeping per-ABI `.so` size at or below the `2.6–4.1 MB` stripped measurements above.

---

## 4. QPDF JNI and SAF Integration

### 4.1 Seekability Reality & SAF Scratch Lifecycle (`VERIFIED` & `INFERRED`)

Inspecting `qpdf/libqpdf/FileInputSource.cc:43,53,65` confirms QPDF requires a **random-access seekable `InputSource`** (`fseek`/`ftell` or `BufferInputSource`) to read the PDF trailer (`%%EOF`), cross-reference table/stream, and arbitrary indirect objects. By contrast, `QPDFWriter::setOutputFile(description, FILE*, bool close_file)` (`QPDFWriter.hh:115`) writes output in a **single non-seekable pass** (`Pl_StdioFile.cc`).

Android's `ContentResolver.openFileDescriptor(uri, "r")` **cannot be assumed seekable across all `DocumentsProvider` implementations** (cloud/MTP/pipe-backed providers often return non-seekable FDs or fail `fdopen`/`lseek`). Flipp already solves this cleanly in **`ScratchFileManager.kt`** (`beginOperation`, `ScratchArtifact`, symlink/traversal protection under `cacheDir/flipp_scratch_v1/`) and **`ScannerPdfEngine.copyUriToScratchFile`** (`ScannerPdfEngine.kt:138-157`).

**Recommended SAF -> JNI -> SAF Lifecycle:**
1. Copy input SAF `Uri` (or multiple URIs for `Merge PDFs`) into an active `ScratchOperation` temp file (`in_*.pdf`), OR pass a `dup()`/`detachFd()` when `Os.lseek(fd, 0, SEEK_END)` succeeds (`INFERRED` optimization to avoid input copy for local storage FDs, falling back cleanly to `ScratchOperation` temp copy when `ESPIPE`).
2. Allocate output scratch file `out_*.pdf` inside the same `ScratchOperation` (never pass raw SAF output FD directly into C++ before knowing the operation succeeds—preserving Flipp's staged-preview/discard/save-to-SAF UX and atomic failure cleanup).
3. Wrap the output in `ScratchArtifact` (`ScratchOperation.retain(outFile)`), closing input scratch files immediately when `QPDF` finishes.
4. On SAF export, `ScratchArtifact.copyTo(context, destinationUri)` streams the validated output and releases the operation cleanly.

### 4.2 Proposed JNI API Surface (Design Sketch — Not Implemented)

Keep the JNI boundary coarse-grained (one file-to-file operation per native call) to avoid per-object JNI chatter and retain deterministic exception translation:

```kotlin
package com.example.pdf.nativeengine

sealed class QpdfResult {
    data class Success(val outputBytes: Long, val pageCount: Int) : QpdfResult()
    data object InvalidPassword : QpdfResult()
    data class CorruptedOrUnsupported(val detail: String) : QpdfResult()
    data object Cancelled : QpdfResult()
}

interface QpdfProgressCallback {
    /** Return false from Kotlin to cooperatively abort the C++ write loop. */
    fun onProgress(percent: Int): Boolean
}

internal object QpdfNativeBridge {
    init { System.loadLibrary("flipp_qpdf_jni") }

    external fun compressPdf(
        inputPath: String,
        outputPath: String,
        password: String?, // nullable; empty/null tries without pw
        progress: QpdfProgressCallback?
    ): Int

    external fun mergePdfs(
        inputPaths: Array<String>,
        outputPath: String,
        progress: QpdfProgressCallback?
    ): Int

    external fun extractPageRange(
        inputPath: String,
        outputPath: String,
        oneBasedPages: IntArray, // handles Split, Rearrange, and Delete uniformly!
        progress: QpdfProgressCallback?
    ): Int

    external fun protectPdfAes256(
        inputPath: String,
        outputPath: String,
        userPassword: String,
        ownerPassword: String,
        allowPrint: Boolean,
        allowCopy: Boolean,
        forceR5: Boolean,
        progress: QpdfProgressCallback?
    ): Int

    external fun unlockPdf(
        inputPath: String,
        outputPath: String,
        password: String
    ): Int

    external fun inspectEncryption(inputPath: String): Int // -1=err, 0=plain, 1=encrypted-openable, 2=pw-required
}
```

### 4.3 Cancellation, Progress, Exception Isolation & Concurrency (`VERIFIED` & `INFERRED`)

- **Progress & Cooperative Cancellation:** `QPDFWriter::registerProgressReporter` accepts a subclass of `QPDFWriter::ProgressReporter` (`QPDFWriter.hh:77-102`). When `QpdfProgressCallback.onProgress(percent)` returns `false` (or checks a `std::atomic<bool>` linked to `CoroutineContext.ensureActive()`), the C++ `reportProgress(int)` override throws a dedicated `QpdfCancelledException` inside C++, immediately unwinding `QPDFWriter::write()`, closing `FILE*`, deleting the partial output file, and returning `ERR_CANCELLED` to Kotlin. *(Never leave a partial output file behind; per `QPDFWriter.hh:109-112`, `QPDFWriter` does not delete partial output files on failure, so our JNI wrapper must `unlink()` on error/cancel.)*
- **C++ Exception & Password Hygiene:** Wrap every JNI entry point in `try { ... } catch (QPDFExc const& e) { ... } catch (std::exception const& e) { ... } catch (...) { ... }`. Never allow C++ exceptions to unwind across the JNI boundary (which aborts ART). Inspect `e.getErrorCode() == qpdf_e_password` (`QPDFExc`) to map deterministically to `QpdfResult.InvalidPassword`. Clear native UTF-8 password buffers (`explicit_bzero` / `memset` volatile) before returning.
- **Corrupted Input Recovery:** Call `qpdf.setAttemptRecovery(true)` (`QPDF.hh:245`) before `processFile(...)` so truncated/malformed PDFs from messaging apps recover gracefully rather than crashing, while keeping `qpdf.setSuppressWarnings(true)` or collecting bounded warning counts without logging filenames/PII (`AGENTS.md` §3).
- **Thread Safety:** Each `QPDF` instance is isolated to one call on `Dispatchers.IO`; zero mutable global statics are needed (unlike iTextG's `PdfReader.unethicalreading = true`). If multiple tools or background jobs ever invoke JNI concurrently, per-call stack-local `QPDF` instances are safe as long as `QPDFLogger`/global callbacks aren't mutated concurrently (`QPDF` recommends default logger or mutex-guarded setup).

---

## 5. QPDF Compression Experiments

### 5.1 Experimental Setup (`EXPERIMENTALLY VERIFIED`)

All **7 required fixture categories** (split into 8 actual test inputs to cover both AES-256 `R=5` and `R=6` encryption, plus a 9th owner-only `R=6` check) were generated and processed in `/tmp/flipp_phase06_research/exp_comp/` using:
- **iTextG `5.5.10`**: `PdfReader.unethicalreading = true` + `PdfStamper.setFullCompression()` + `compressionLevel = 9` (exact match to `PdfUtils.kt:790-807`).
- **QPDF `12.4.3`**: `qpdf --object-streams=generate --compress-streams=y --recompress-flate` (lossless structural + stream recompression).
- **PDFBox `2.0.27`**: `PDDocument.load()` -> `doc.save()` (default non-ObjStm write behavior of `PdfBox-Android 2.0.27.0`).

### 5.2 Measured Benchmark Matrix (`EXPERIMENTALLY VERIFIED`)

| # | Fixture & Payload Description | Input Size (B) | **iTextG `5.5.10`** Out (B) & Delta | **iTextG** Wall (ms) | **QPDF `12.4.3`** Out (B) & Delta | **QPDF** Wall (ms) / MaxRSS | **PDFBox `2.0.27`** Out (B) & Delta | **PDFBox** Wall (ms) | Structural & Content Integrity |
|---|---|---|---|---|---|---|---|---|---|
| 1 | `1_simple_text.pdf` (10p uncompressed text streams) | `37,644` | `36,423` (`-3.24%`) | `368 ms` | **`4,027` (`-89.30%`)** | `18.0 ms` / `17.7 MB` | `37,933` (`+0.77%`) | `17 ms` | QPDF: `PDF-1.5`, `ObjStm=1`, `XRef=true`, `textEq=true`, `geomEq=true` |
| 2 | `2_image_heavy.pdf` (8p, 15 JPEG+PNG XObjects) | `1,260,159` | `1,258,987` (`-0.09%`) | `24 ms` | **`1,259,053` (`-0.09%`)** | `50.4 ms` / `18.0 MB` | `1,260,642` (`+0.04%`) | `17 ms` | QPDF: `DCTDecode=5` preserved (`img=15/15`), zero rasterization, `ObjStm=1` |
| 3 | `3_embedded_fonts.pdf` (4p, `DejaVuSans` + `NotoSansDevanagari`) | `31,633` | `30,258` (`-4.35%`) | `5 ms` | **`30,176` (`-4.61%`)** | `22.9 ms` / `18.0 MB` | `32,007` (`+1.18%`) | `5 ms` | QPDF: `textEq=true` (Latin + Hindi), `ObjStm=1`, `XRef=true` |
| 4 | `4_annotations.pdf` (2p vector rects + 0.35 alpha highlight) | `1,994` | `1,664` (`-16.55%`) | `5 ms` | **`1,563` (`-21.61%`)** | `16.8 ms` / `18.0 MB` | `2,215` (`+11.08%`) | `5 ms` | QPDF: `ObjStm=1`, `XRef=true`, `textEq=true`, `geomEq=true` |
| 5 | `5_already_objstm.pdf` (15p already PDF 1.5 `ObjStm`) | `4,991` | `5,066` (`+1.50%`) | `21 ms` | **`4,958` (`-0.66%`)** | `17.5 ms` / `18.0 MB` | `7,048` (`+41.21%`) | `12 ms` | PDFBox strips `ObjStm` (`ObjStm=0`, `+41%` bloat); QPDF keeps `ObjStm=1` |
| 6a | `6a_encrypted_r5.pdf` (`iTextG` AES-256 `R=5`, user+owner pw) | `38,475` | **FAIL** (`BadPasswordException`) | — | No pw: `rc=2`; **With pw: `4,957` (`-87.12%`)** | `19.7 ms` / `18.0 MB` | *(requires pw)* | — | QPDF preserves **`R=5` & `P=-1836`** & user pw; `textEq=true`, `ObjStm=1` |
| 6b | `6b_encrypted_r6.pdf` (`QPDF` AES-256 `R=6`, user+owner pw) | `39,073` | **FAIL** (`Unknown encryption type R = 6`) | — | No pw: `rc=2`; **With pw: `4,937` (`-87.36%`)** | `25.6 ms` / `18.0 MB` | *(requires pw)* | — | QPDF preserves **`R=6`** & user pw; `textEq=true`, `ObjStm=1`, `XRef=true` |
| 6c | `6c_owner_only_r6.pdf` (AES-256 `R=6`, empty user pw, owner pw set) | `39,073` | **FAIL** (`R = 6`) | — | **Without pw: `4,937` (`rc=0`)** | — | — | — | QPDF handles owner-only PDFs cleanly without unsafe global `unethicalreading` flag |
| 7 | `7_large_scanned.pdf` (20p scanned JPEGs, `7.80 MB`) | `7,798,485` | `7,795,374` (`-0.04%`) | `422 ms` (isolated) / `143,168 KB` (~`140 MB`) RSS | **`7,795,481` (`-0.04%`)** | **`61.9 ms`** / **`17,976 KB` (~`17.6 MB`) RSS** | `7,799,288` (`+0.01%`) | `355 ms` (isolated) / `123,076 KB` (~`120 MB`) RSS | `img=20/20`, `geomEq=true`, `ObjStm=1`; **QPDF is ~6.8× faster and ~8× lower RSS than iTextG** |

*(Note: Isolated RSS measurements on `7_large_scanned.pdf` include base process/JVM footprint (`~17 MB` for native `qpdf`, `~120–140 MB` for JVM ART/HotSpot proxy); on Android ART, QPDF C++ allocations stay outside the Java heap completely, eliminating GC pauses.)*

### 5.3 Lossless vs Rasterization Verification (`VERIFIED` & `EXPERIMENTALLY VERIFIED`)

- **Flipp Product Contract Alignment:** Per approved roadmap decision **D4**, `Compress PDF` must remain **strictly lossless** and report **actual before/after measurements only** (no false percentage promises or lossy JPEG downsampling).
- **Verified Behavior:** Across `2_image_heavy.pdf` (`DCTDecode=5` before and after) and `7_large_scanned.pdf` (`img=20/20`, `7,798,485 -> 7,795,481 B`, `-0.04%`), QPDF never decodes or re-encodes JPEG/image payloads, never rasterizes vector pages, and shrinks files strictly by: (a) Flate-recompressing content/font streams with `--recompress-flate`, (b) packing indirect dictionaries/metadata into PDF 1.5 **`/ObjStm`**, and (c) writing a compressed **`/XRef`** stream.
- **UX Implication (`INFERRED`):** Just as `iTextG` only reduced `7_large_scanned.pdf` by `-0.04%`, already-optimized image-heavy PDFs will show minimal reduction (`~0.04–0.1%`) under QPDF lossless compression—while uncompressed text/forms/annotations shrink `20–89%`. Flipp's UI already handles "already optimal / minimal reduction" via honest before/after byte readouts.

---

## 6. PdfBox-Android Maintenance Assessment

### 6.1 Upstream Lag & Source Diff Audit (`VERIFIED`)

- **`TomRoush/PdfBox-Android` `v2.0.27.0`:** Released `2023-01-02` (commit `45da92629dad5b3c9887eceefecc89a1423f5457`), ported from Apache PDFBox `2.0.27`. Zero official releases in ~4 years up to `2026-12-16`.
- **Upstream Apache PDFBox `2.0.27 -> 2.0.37` (`ac9353f4...`, July 2026):** Direct directory diff reveals **300 changed Java files**: **258 files** in `pdfbox/src/main/java` and **42 files** in `fontbox/src/main/java`.
- **Concrete Risk in Inspected Core Files (`VERIFIED`):**
  1. **`BaseParser.java`** (`538` +/- diff lines): Upstream added **`MAX_RECURSION_DEPTH = 500`** (`Reached maximum recursion depth 500`) to prevent **`StackOverflowError` crashes** on deeply nested arrays/dictionaries in untrusted PDFs, plus charset hardening (`ALTERNATIVE_CHARSET`). `PdfBox-Android 2.0.27.0` lacks this guard.
  2. **`COSParser.java`** (`78` +/- diff lines): Upstream added `streamLength == 0` / `< 0` validation (`PDFBOX-5880`, `PDFBOX-5954`) and `ENDSTREAM` verification to prevent bogus seeks / OOM allocations on malformed streams.
  3. **`PlainText.java`** (`5` +/- diff lines): Upstream added `if (width <= 0) return Collections.emptyList();`, fixing an infinite loop / hang on zero-width line-breaking inputs.
  4. **`TTFSubsetter.java`** (`139` +/- diff lines): Upstream fixed static non-thread-safe `TimeZone` mutation (`TIMEZONE_UTC`) and `PAD_BUF` 4-byte alignment (`new byte[] { 0, 0, 0, 0 }` instead of 3 bytes), plus `forceInvisible`.
  5. **`StandardSecurityHandler.java`** (`187` +/- diff lines): Cleanup/consolidation of password byte conversion across revisions 5/6.
  6. **Example-Only CVE Clarification (`VERIFIED`):** `CVE-2026-23907` / `CVE-2026-33929` (path traversal in `2.0.24–2.0.36`, fixed in `2.0.37`) affect the `pdfbox-examples` `ExtractEmbeddedFiles` snippet—not `PdfBox-Android` library core.

### 6.2 Divergence Between `PdfBox-Android 2.0.27.0` and Apache PDFBox `2.0.27` (`VERIFIED`)

Comparing `PdfBox-Android` against Apache `2.0.27` (normalizing `com.tom_roush` vs `org.apache`) shows low divergence in pure non-AWT files (**`33` diff lines** in `BaseParser.java`, **`93`** in `COSParser.java`, **`8`** in `TTFSubsetter.java`, **`14`** in `LayerUtility.java`, **`21`** in `PDType0Font.java`), while graphics/rendering classes (`LosslessFactory`, `JPEGFactory`, `PageDrawer`, `PDFRenderer`) replace `java.awt.*` / `javax.imageio.*` with `com.tom_roush.harmony.awt.*` and `android.graphics.Bitmap` / `Canvas`.

### 6.3 Options Comparison (A / B / C / D)

| Option | Strategy | Security & Stability | Dependency & Maintenance Cost | Compatibility with Hybrid Architecture |
|---|---|---|---|---|
| **Option A: Raw `com.tom-roush:pdfbox-android:2.0.27.0` Maven AAR** | Drop-in binary AAR + exclude `bcpkix`/`bcutil` | **Medium–High Risk:** Misses `BaseParser` recursion cap, `COSParser` stream checks, `PlainText` fix; forces `bcprov/bcpkix/bcutil 1.72` unless overridden; `consumer-proguard-rules.txt` keeps `PublicKeySecurityHandler` | **Lowest** (`1` TOML line) | Works functionally, but **fails strict security/R8 hygiene** unless BouncyCastle is upgraded to `1.87` and `BaseParser` DoS exposure on PDFBox-parsed inputs is accepted |
| **Option B: Vendor / Fork `PdfBox-Android` + Cherry-Pick `2.0.37` Fixes (`RECOMMENDED`)** | Include `:pdfbox-android` Gradle module (Apache 2.0), apply `2.0.27->2.0.37` patches (`BaseParser`, `COSParser`, `TTFSubsetter`, `PlainText`, `PDType0Font`, `StandardSecurityHandler`), remove `PublicKeySecurityHandler` / fix `consumer-proguard-rules.txt`, strip unused `bcpkix`/`bcutil` | **High Security:** Closes known parser recursion/OOM/subsetter bugs and eliminates `bcpkix`/`bcutil` & `1.72` CVEs cleanly | **Medium** (one-time ~1–2 day module setup + diff cherry-pick; zero upstream AWT rewrite needed since cherry-picked files have `<= 93` lines divergence) | **Ideal fit:** Gives Flipp clean R8 rules, `1.87` or zero `bcprov` dependency, and `2.0.37` parser hardening |
| **Option C: Fork & Port Apache PDFBox `3.0.8` to Android** | Full port of `3.0.x` (adds `CompressParameters` `ObjStm` & Devanagari `GsubWorker`, removes many AWT deps, changes `Loader.loadPDF`) | **High** (once stabilized), but high regression risk during initial Android porting | **Very High** (weeks/months porting `harmony.awt` across `3.0.x` + testing) | **Overkill:** Unnecessary because QPDF already covers `ObjStm` compression & structural ops faster and outside ART heap |
| **Option D: Replace PDFBox Entirely (e.g., `OpenPDF` or Android `PdfDocument` + `QPDF`)** | Drop `PdfBox-Android` completely | **OpenPDF:** LGPL-2.1/MPL-2.0 copyleft & AWT crashes; **Native `PdfDocument`:** cannot edit existing PDFs, extract text on API 26, or merge/stamp vector streams | **Blocked / Incomplete** | **Rejected:** Cannot cover `PDF to Text/Word`, `Edit PDF`, `Add Watermark/Page Numbers`, or `Scanner` vector import |

---

## 7. PdfBox Feature Validation

Testing via `pdfbox:2.0.27` (`PdfBoxFeatureProbe.java`) plus line-by-line verification of `PdfBox-Android 2.0.27.0` source against Flipp's `PdfUtils.kt` and `ScannerPdfEngine.kt`:

| # | Flipp Capability | PDFBox API Verified | Validation Status & Technical Notes |
|---|---|---|---|
| 1 | **PDF Creation & Images (`Images to PDF`, `Scanner` raster)** | `PDDocument`, `PDPage`, `LosslessFactory.createFromImage(doc, bitmap)`, `JPEGFactory.createFromStream`, `PDPageContentStream.drawImage` | **`VERIFIED`:** `PdfBox-Android` adapts `LosslessFactory`/`JPEGFactory` natively to `android.graphics.Bitmap` (`JPEGFactory.java:61-171`, `LosslessFactory.java:74`). Should pass sampled/EXIF-corrected `Bitmap` (fixing existing `FND-016` raw `readBytes()` OOM risk). |
| 2 | **Hindi / Unicode (`Text to PDF`, `Edit PDF`, `Watermark`)** | `PDType0Font.load(doc, File/InputStream, embedSubset = true)` | **`EXPERIMENTALLY VERIFIED` (with caveat):** Tested `DejaVuSans.ttf` (`café résumé €100 — naïve`) and `NotoSansDevanagari-Regular.ttf` (`नमस्ते फ्लिप दस्तावेज़ 2026 हिन्दी`). PDF saved cleanly (`11,803 B`) and `PDFTextStripper` extracted **100% exact Unicode strings (`true`)**. **Caveat:** Confirmed via `Class.forName("org.apache.fontbox.ttf.gsub.GsubWorker")` -> `FALSE`: PDFBox `2.0.x` lacks OpenType `GSUB` Complex Script Shaping, so Devanagari conjunct ligatures and pre-base `ि` matras visually render in nominal codepoint order rather than shaped ligatures. (Still fixes Flipp's current `BaseFont.WINANSI` bug that drops Hindi completely; Android bundled fonts in `/system/fonts/` such as `NotoSansDevanagari-Regular.ttf` or a bundled fallback TTF can be loaded lazily via `PDType0Font`.) |
| 3 | **Pagination & Word Wrapping (`Text to PDF`)** | Custom line-breaker + `PDType0Font.getStringWidth(word)` + `new PDPage()` loop | **`VERIFIED` (`CUSTOM`):** PDFBox `2.0.x` has no iText-style `Paragraph` layout widget. Flipp must implement word/character wrapping, `LEFT`/`CENTER`/`RIGHT`/`JUSTIFIED` spacing, explicit `LEGAL` page support (fixing `PdfUtils.kt:392` fallback), and `MemoryUsageSetting.setupTempFileOnly()`. |
| 4 | **Text Extraction (`PDF to Text`, `PDF to Word`)** | `PDFTextStripper` + `ScratchFileManager` / existing pure-Kotlin `.docx` ZIP builder | **`VERIFIED`:** Preserves paragraph separation cleanly and feeds directly into `PdfUtils.convertPdfToWordDocx`'s existing XML/ZIP builder (`PdfUtils.kt:812-863`). |
| 5 | **Merge / Split / Reorder / Delete** | `PDFMergerUtility` / `PDDocument.importPage` | **`VERIFIED` — but route to QPDF:** Functional in PDFBox, **however** `BenchmarkRunner` proved PDFBox drops `/ObjStm` (`+41.21%` bloat) and uses `120 MB` RSS vs QPDF's `17.6 MB`. Routing structural ops to QPDF keeps object streams intact and off ART heap. |
| 6 | **Vector Annotations, Transparency, `CropBox`, `0°/90°/180°/270°` (`Edit PDF`)** | `PDPageContentStream(AppendMode.APPEND, true, true)`, `PDExtendedGraphicsState.setStrokingAlphaConstant`, `Matrix` + `showText` | **`EXPERIMENTALLY VERIFIED`:** Tested `CropBox [50,60,550,740] != MediaBox [0,0,600,800]` across `0°/90°/180°/270°` rotations. Must preserve Flipp's existing `PdfPageGeometry` (`EditPdfAnnotationGeometry.kt:113-144`) user-space transforms (`toPdfPoint`, `textMatrixFor`) and apply `PDPageContentStream` with `resetContext = true` (`AppendMode.APPEND, true, true`) so rotated-page content stream CTMs do not skew overlays! Note: `PdfBox-Android` `PDPage.getCropBox()` falls back cleanly to `MediaBox` when `/CropBox` is absent. |
| 7 | **Page Numbers & Watermarks (`Add Page Numbers`, `Add Watermark`)** | `PDPageContentStream` + `Matrix.getRotateInstance` + `PDExtendedGraphicsState.setNonStrokingAlphaConstant` | **`VERIFIED`:** Supports single centered and 3×4 tiled watermarks cleanly; should adopt `PDPage.getCropBox()` + `getRotation()` compensation (fixing existing `UNN-003` bug in `PdfUtils.kt:353` where `addPageNumbers` ignored `/Rotate`). |
| 8 | **Visual Signatures & Existing Cryptographic `/Sig` Detection (`Sign PDF`)** | `LosslessFactory.createFromImage` + `drawImage`, **`PDDocument.getSignatureDictionaries()`** | **`EXPERIMENTALLY VERIFIED`:** `PDDocument.getSignatureDictionaries()` reliably detects existing AcroForm `/Sig` dictionaries (`Name`, `ByteRange`, `Contents`). Confirmed experimentally that a full non-incremental `doc.save()` (`800 -> 1010 B`) keeps the stale `/ByteRange [0, 100, 200, 300]`, **cryptographically invalidating existing digital signatures**. Flipp **must** warn the user before stamping an already-signed PDF (`getSignatureDictionaries().isNotEmpty()`), fixing a silent integrity hazard in current `PdfUtils.signPdf` (`PdfUtils.kt:680-717`). |
| 9 | **Scanner Vector Pass-Through (`ScannerPdfEngine`)** | `LayerUtility(targetDoc).importPageAsForm(srcDoc, pageIndex)` + `Matrix` + `cs.drawForm(form)` | **`EXPERIMENTALLY VERIFIED`:** Verified on 4-page rotated `CropBox` input: `LayerUtility.importPageAsForm` captures exact `CropBox` `[50,60,550,740]` into a `PDFormXObject` (`Imported page 0 is vector PDFormXObject: true`), keeps vector text selectable (`Vector page rot=0..270`), preserves `PDExtendedGraphicsState` alpha, and respects `Matrix` scaling/rotation onto A4 (`595×842`). Requires keeping source `PDDocument`s open with `MemoryUsageSetting.setupTempFileOnly(cacheDir)` until `dst.save()` completes, then closing all readers in `finally`. |
| 10 | **Encryption / Decryption (`Protect PDF`, `Unlock PDF`)** | `StandardProtectionPolicy(256)` + `PDDocument.load(file, pw, MemoryUsageSetting)` + `setAllSecurityToBeRemoved(true)` | **`EXPERIMENTALLY VERIFIED`:** Works cleanly for `R=5` and `R=6`; throws `InvalidPasswordException` on wrong password. In Hybrid Architecture, standalone **Protect/Unlock** should run on **QPDF** (faster, zero JCA/BC risk), while `PdfBox-Android` only needs password-aware `PDDocument.load(..., password)` when `Edit PDF` / `Sign PDF` / `Extract Text` opens a user-decrypted PDF. |

---

## 8. Bouncy Castle Assessment

### 8.1 Artifact, License & Size Audit (`VERIFIED`)

- **Latest Release Verified (Maven Central `2026-12-16`):** **`org.bouncycastle:bcprov-jdk15to18:1.87`** (`7,293,155` bytes ≈ **`7.0 MB` JAR**; `PdfBox-Android 2.0.27.0` ships stale `1.72` at `9,342,484` bytes ≈ **`8.9 MB` JAR** — `1.87` is actually **2.0 MB smaller** than `1.72`!).
- **Target Bytecode Compatibility (`VERIFIED`):** `META-INF/MANIFEST.MF` confirms `Bundle-RequiredExecutionEnvironment: J2SE-1.5`; `javap -v` on `BouncyCastleProvider.class` confirms **`major version: 49`** (Java 5 bytecode) and **`0` entries under `META-INF/versions/`** (not a Multi-Release JAR, so zero R8/D8 multi-release parsing hazards).
- **License (`VERIFIED`):** `org/bouncycastle/LICENSE.class` contains the **Bouncy Castle License (MIT X Consortium variant)** — 100% permissive for closed-source distribution with notice retention.
- **CVEs Patched Between `1.72` and `1.87` (`VERIFIED` via search):** Upgrading from `1.72` (late 2022) to `1.87` (late 2026) closes multiple CVEs including `CVE-2026-5598` (FrodoKEM timing channel, 1.71–1.80.1), `CVE-2026-58062` / certificate OCSP binding issues, `PBEPBKDF2` uncontrolled iteration DoS fixes, and quadratic RDN stringification fixes.

### 8.2 Crucial Finding: Is Bouncy Castle Even Needed at Runtime? (`VERIFIED` & `EXPERIMENTALLY VERIFIED`)

Inspecting `PdfBox-Android`'s entire `pdmodel/encryption/` package revealed two critical facts:
1. **`StandardSecurityHandler.java` (password encryption `R=2..6`) uses ZERO Bouncy Castle imports.** It calls standard JCA `Cipher.getInstance("AES/ECB/NoPadding")`, `Cipher.getInstance("AES/CBC/NoPadding")`, `SecurityHandler` `AES/CBC/PKCS5Padding`, and `MessageDigest.getInstance("MD5" | "SHA-1" | "SHA-256" | "SHA-384" | "SHA-512")`. All of these algorithms are natively provided on Android API 26–36 by the system Conscrypt/AndroidOpenSSL providers. Confirmed on JVM (`TestNoBC.java`): `PDFBox R=6` encrypt + decrypt + save **succeeded with zero BouncyCastle JARs on the classpath**. *(Android API 26–36 device execution remains `UNVERIFIED` until tested on ART/Robolectric.)*
2. **Transitive Trap in `PdfBox-Android 2.0.27.0`:**
   - `PdfBox-Android/library/build.gradle:81-83` declares **`api` (`bcprov` + `bcpkix` + `bcutil`) `1.72`**.
   - `PublicKeySecurityHandler.java:48-72` imports **`bcpkix`** (`org.bouncycastle.cert.X509CertificateHolder`, `org.bouncycastle.cms.*`) and **`bcprov`** (`org.bouncycastle.asn1.cms.*`) and calls `SecurityProvider.getProvider()`, which executes **`Security.removeProvider("BC"); Security.addProvider(new BouncyCastleProvider());`**.
   - `SecurityHandlerFactory.java:45-51` unconditionally registers `PublicKeySecurityHandler.class`, AND `consumer-proguard-rules.txt` keeps `* extends SecurityHandler`.
   - **Android JCA Warning:** Removing the OS `"BC"` provider globally (`Security.removeProvider("BC")`) is officially discouraged on Android API 28+ (`Conscrypt` fragmentation). Moreover, excluding `bcpkix`/`bcutil` without removing or stubbing `PublicKeySecurityHandler` (or adding `-dontwarn`) can cause **R8 missing-class failures** when `isMinifyEnabled = true` (`app/build.gradle.kts:80`)!

### 8.3 Recommendation for Bouncy Castle & `bcpkix` (`VERIFIED` / `INFERRED`)

- **`bcpkix-jdk15to18` / `bcutil-jdk15to18`: NOT NEEDED** unless Flipp adds PKCS#12/PAdES cryptographic signatures or PDF public-key certificate encryption in a future phase.
- **If using QPDF for `Protect PDF` & `Unlock PDF` + patched/vendored `PdfBox-Android`:**
  - Best path: In the vendored `PdfBox-Android` module, drop `PublicKeySecurityHandler` registration (or return null gracefully if unsupported) and drop `bcpkix` + `bcutil` + `bcprov` entirely if ART tests verify `StandardSecurityHandler` works cleanly on API 26–36 Conscrypt **OR** keep `org.bouncycastle:bcprov-jdk15to18:1.87` ONLY if any tested API 26–28 device lacks a required JCA algorithm (never calling `Security.removeProvider("BC")` globally unless scoped, and adding explicit `-keep class org.bouncycastle.jce.provider.**` / `-dontwarn javax.naming.**` rules in `proguard-rules.pro`).

---

## 9. Security and Licensing

### 9.1 Dependency License & Notice Matrix (`VERIFIED`)

| Component | Version | Exact License(s) | Closed-Source Google Play Compliant? | Required Attribution / Action |
|---|---|---|---|---|
| **Android `PdfRenderer` / `Bitmap` / `Canvas`** | API 26–36 | **Apache License 2.0** (AOSP) | **YES** | Platform API; standard AOSP attribution optional |
| **`TomRoush/PdfBox-Android`** (+ Apache `2.0.37` cherry-picks) | `2.0.27.0` (+ patches) | **Apache License 2.0** | **YES** | Include Apache 2.0 `LICENSE` + Apache PDFBox `NOTICE`; mark modified files clearly if vendoring/patching per Apache 2.0 §4(b) |
| **`QPDF`** (`qpdf/qpdf`) | `12.4.3` | **Apache License 2.0** (with legacy option Artistic-2.0; `rijndael.cc` Public Domain; `sphlib 3.0` SHA2 **MIT**) | **YES** | Retain QPDF `LICENSE.txt` and `NOTICE.md` (credits Jay Berkenbilt, Manfred Holger, Projet RNRT SAPHIR `sphlib 3.0`, Philip Erdelsky public-domain Rijndael) |
| **`libjpeg-turbo`** (static in `libqpdf`) | `3.1.3` | **IJG License** + **Modified 3-Clause BSD** + **zlib** | **YES** | Retain IJG README attribution (`"this software is based in part on the work of the Independent JPEG Group"`) & BSD-3-Clause notice in Open Source Licenses screen |
| **`org.bouncycastle:bcprov-jdk15to18`** *(if retained)* | `1.87` | **Bouncy Castle License** (MIT X Consortium variant) | **YES** | Retain Bouncy Castle copyright/permission notice |
| **Removed: `itextg:5.5.10` & `scprov/scpkix:1.47.0.2`** | Removing | **AGPLv3** (Blocker) / **MIT** (EOL CVEs) | Eliminates blocker | Remove completely from `libs.versions.toml` & `app/build.gradle.kts` |

### 9.2 Security & Play Compliance Findings (`VERIFIED`)

1. **In-App Deceptive Claim Fix Mandatory:** `app/src/main/java/com/example/screens/ToolsFilesSettingsScreens.kt:1018` currently states: *"No ads, no analytics SDKs, and no accounts. Flipp is open source so you can verify every line of code."* Because Flipp will be distributed **closed-source**, this string **must** be updated before Play submission and paired with an accurate **Third-Party Open Source Licenses** view listing Apache 2.0 / MIT / BSD / IJG notices.
2. **Eliminated Security Debt:** Removing `itextg:5.5.10` eliminates `CVE-2017-9096` (XXE) and global `PdfReader.unethicalreading = true` (`FND-014`); removing `spongycastle:1.47.0.2` eliminates a 2012-era crypto stack; patching `PdfBox-Android` with `2.0.37` fixes eliminates `BaseParser` recursion `StackOverflowError` and `PlainText` loop hangs.
3. **Offline Privilege Hygiene:** `QPDF 12.4.3` and `libjpeg-turbo 3.1.3` add zero permissions (`zero INTERNET` preserved in `AndroidManifest.xml`), execute strictly inside `ScratchFileManager`'s validated private directory (`ScratchOperation`), and sanitize passwords/paths cleanly.

---

## 10. Android Compatibility

### 10.1 API 26–36 & 16 KB ELF Alignment Verification (`VERIFIED` & `EXPERIMENTALLY VERIFIED`)

- **`minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1`:** All NDK artifacts were compiled against **`android-26`**. `QPDFCrypto_native` (`/dev/urandom`), `FILE*` I/O, and `PdfRenderer` operate identically across API 26–36.
- **16 KB Page Size Mandate (Google Play `targetSdk 35/36`):**
  - Existing Flipp `.so` libraries in `app/build/intermediates/merged_native_libs/debug/mergeDebugNativeLibs/out/lib/arm64-v8a/` (`libandroidx.graphics.path.so`, `libimage_processing_util_jni.so`, `libsurface_util_jni.so`) are all `0x4000` (16 KB) aligned with `NEEDED` limited to NDK system libs (`libm.so`, `libdl.so`, `libc.so`, `libandroid.so`, `libjnigraphics.so`, `liblog.so`).
  - Our NDK r28c build of `libqpdf.so` (`arm64-v8a`, `armeabi-v7a`, `x86_64`) passed `llvm-objdump -p` verification with **every `LOAD` segment at `align 2**14` (`0x4000`)** and **zero `libc++_shared.so`**, matching Flipp's existing C++ STL convention (`c++_static`).

### 10.2 APK / AAB Size Impact Analysis (`VERIFIED` & `INFERRED`)

- **Current Debug Baseline:** `app-debug.apk` = **`15 MB`**. Removing `itextg` (`2.2 MB` JAR) + `scprov` (`965 KB`) + `scpkix` (`588 KB`) + `sc-light` (`1.5 MB`) frees **`~5.25 MB` raw JAR bytes** (`~2.0–2.5 MB` compressed DEX before R8).
- **Added Footprint by Component (`VERIFIED` uncompressed / `INFERRED` compressed AAB impact):**
  - **`PdfBox-Android` `2.0.27.0`:** `classes.jar` = **`1.7 MB`**; `assets/` = **`4.5 MB`** total (**`3.4 MB`** in `fontbox/resources` CMaps/encoding tables + **`1.2 MB`** in `pdfbox/resources` (`631K` AFM, `402K` TTF fallback fonts, `84K` glyphlists, `25K` text)). *(Note: `assets/` are NOT shrunk by R8 bytecode minification; `isShrinkResources = true` does not delete raw `assets/` files unless filtered via `packagingOptions` or pruned in a vendored `:pdfbox-android` module!)*
  - **`QPDF 12.4.3` + `libjpeg-turbo 3.1.3` (per ABI, compressed inside App Bundle split APK):**
    - `arm64-v8a`: `3.9 MB` stripped -> **`~1.5–1.9 MB`** compressed download delta.
    - `armeabi-v7a`: `2.6 MB` stripped -> **`~1.0–1.3 MB`** compressed download delta.
    - `x86_64`: `4.1 MB` stripped -> **`~1.6–2.0 MB`** compressed download delta.
  - **`bcprov-jdk15to18:1.87`:** `7.0 MB` raw JAR (`~3.5–4.5 MB` uncompressed DEX pre-R8; drops **`~1.5–2.5 MB` compressed** if kept with R8 shrinking, or **`0 MB`** if dropped after ART verification confirms Conscrypt handles `StandardSecurityHandler` and QPDF handles `Protect/Unlock`).
- **Estimated Net AAB Download Delta per User Device (`INFERRED`):** Removing iTextG/SpongyCastle (`-2.0 MB` net DEX) and adding `PdfBox-Android` (`+2.0–3.0 MB` DEX + `assets`) + `QPDF` (`+1.5–1.9 MB` split `.so` for `arm64-v8a`) yields **`+1.5 MB` to `+3.0 MB`** net user download size without `bcprov`, or **`+3.0 MB` to `+4.5 MB`** if `bcprov` `1.87` is retained. *(Exact `bundleRelease` AAB size delta remains `UNVERIFIED` until Phase 1 release build measurement.)*

---

## 11. Proposed Architecture

### 11.1 Clean Single-Responsibility Engine Split

Design an internal Kotlin abstraction (`com.example.pdf.PdfEngine` + sealed `PdfEngineError`) so **zero UI screens or ViewModels import PDFBox, QPDF, or BouncyCastle types directly** (eliminating `UnlockPdfScreen.kt:58`'s `BadPasswordException` leak):

| Engine | Assigned Flipp Features & Operations | Rationale |
|---|---|---|
| **Android `PdfRenderer` + `Bitmap`/`Canvas`** *(Existing)* | Thumbnails, interactive preview pages, `getPdfPageCount`, `PDF to Images` (`convertPdfToImages`), scanner bitmap processing & preview, `ImageUtils.addWatermark` | Native C++/Skia speed, zero extra binary size, 100% tested |
| **`QPDF 12.4.3` (JNI `libflipp_qpdf_jni.so`)** | `Compress PDF`, `Merge PDFs`, `Split PDFs`, `Rearrange PDFs`, `Delete Pages`, `Protect PDF` (AES-256 `R=6`), `Unlock PDF`, `isPdfEncrypted` / password probe | Off-ART-heap C++ execution (`17.6 MB` RSS), lossless `/ObjStm`+`/XRef` compression, true `R=6` + `R=5` crypto parity, zero global state |
| **`PdfBox-Android` (`2.0.27.0` + `2.0.37` core fixes)** | `Images to PDF`, `Text to PDF` (`PDType0Font` + custom wrap/pagination), `PDF to Text`, `PDF to Word` (`.docx`), `Edit PDF` (vector/text overlays + `CropBox`/`Rotate`), `Sign PDF` (visual bitmap stamp + `/Sig` pre-check warning), `Add Page Numbers` (rotation-aware), `Add Watermark` (PDF), `ScannerPdfEngine` A4 vector import (`LayerUtility`) | Full content-stream, form XObject, font embedding, and text-extraction APIs lacking in QPDF/Android |

### 11.2 Avoiding Unnecessary JNI Calls & Duplicate Parsing (`INFERRED`)

1. **No Redundant Post-Compress Pass by Default:** Do **not** blindly chain `PdfBox -> QPDF` on every `Edit PDF`, `Sign PDF`, or `Images to PDF` save unless needed—that would double I/O and temp disk usage on mobile flash. Only invoke QPDF directly for `Compress PDF`, structural ops (`Merge`/`Split`/`Rearrange`/`Delete`), and `Protect`/`Unlock`.
2. **Pre-Flight Page Count & Encryption Detection:** Use existing `PdfRenderer` (or single `QPDF::inspectEncryption` call when `PdfRenderer` throws `SecurityException`) rather than opening a document in both QPDF and PDFBox just to check page count or lock status.
3. **One Initialization Owner (`AppPdfRuntime.ensureInitialized(context)`):** Initialize `PDFBoxResourceLoader.init(applicationContext)` once lazily on `Dispatchers.IO` (never blocking `MainActivity` cold start), and configure `MemoryUsageSetting.setupTempFileOnly()` backed by a `ScratchOperation` subdirectory so PDFBox never loads large streams into ART heap.
4. **Thread-Safe Progress Reporting:** Expose `Flow` / callback dispatched safely to `Dispatchers.Main` or `MutableStateFlow` (fixing existing `PdfToTextScreen.kt:163`, `PdfToPngScreen.kt:201`, `MergePdfScreen.kt:200` IO-thread state writes alongside engine migration).

---

## 12. Migration Test Plan

All 12+ existing test suites referencing `com.itextpdf.text.*` (`PdfUtils*Test`, `Protect/Unlock*Test`, `ScannerPdfEngineTest`, `StitchPostUploadScreenshotTest`) must be migrated to assert via `PdfBox-Android` / `QPDF` / `PdfRenderer` with explicit pass/fail gates:

### 12.1 Functional, Encryption & Integrity Gates (Pass/Fail)

1. **Encryption Cross-Matrix Suite (`Robolectric` + Instrumentation):**
   - `Protect PDF` (`QPDF` `R=6`) outputs `/V 5 /R 6 /Length 256`; opens cleanly in `Android PdfRenderer` (API 26–36), `PdfBox-Android`, and `QPDF`; rejects wrong password with `PdfEngineError.WrongPassword`.
   - `Unlock PDF` cleanly removes security from `iTextG R=5`, `QPDF R=5`, `PDFBox R=6`, and `QPDF R=6` inputs; `isEncrypted == false` post-unlock.
2. **Compression & Structural Fidelity Suite:**
   - Assert lossless preservation across all 7 fixture types: identical page count, identical `MediaBox` / `CropBox` / `/Rotate` per page, identical extracted text (`PDFTextStripper`), identical image XObject count (`DCTDecode` count unchanged), `/ObjStm` + `/XRef` present on `Compress PDF`, and byte reduction (`out < in`) on uncompressed text & annotated fixtures.
   - Verify owner-password-only encrypted PDF compresses cleanly without mutating global app state, and user-password encrypted PDF prompts/fails cleanly when unlocked password isn't supplied.
3. **Geometry, Annotations, Watermark, Scanner & Signature Warning Suite:**
   - `Edit PDF` & `Add Page Numbers` tested on PDFs with `0°`, `90°`, `180°`, `270°` `/Rotate` AND `CropBox != MediaBox`, verifying upright visual rendering via `PdfRenderer` pixel/bounds checks.
   - `Sign PDF` tested on a PDF containing a mock AcroForm `/Sig` dictionary, asserting signature-invalidation warning is surfaced before stamping.
   - `Text to PDF` tested with Latin accents (`café €`), multi-page overflow, `LEGAL` paper dimensions (`612 × 1008 pt`), and Hindi/Unicode text without crashing or stripping characters.
   - `ScannerPdfEngine` tested with mixed camera JPEGs + imported rotated vector PDF pages (`LayerUtility.importPageAsForm`).
4. **Native JNI & Error-Path Resilience:**
   - Zero-byte file, non-PDF garbage bytes, truncated PDF (`attemptRecovery`), missing SAF stream, and mid-operation coroutine cancellation (`Job.cancel()`) -> verify zero native crashes (`SIGSEGV`/`SIGABRT`), zero leaked temp files in `ScratchFileManager`, and clean `QpdfResult` error states.

### 12.2 Build, R8 & Compatibility Gates (Pass/Fail)

5. **16 KB Alignment CI Check:** Automated CI step runs `llvm-objdump -p` on every `.so` inside the built release APK/AAB across `arm64-v8a`, `armeabi-v7a`, and `x86_64`, failing if any `PT_LOAD` segment has alignment `< 0x4000`.
6. **Release R8 Minified Smoke Execution (`isMinifyEnabled = true`, `isShrinkResources = true`):** Verify `:app:bundleRelease` and `:app:assembleRelease` succeed with zero missing-class warnings AND execute all 17 tool flows on a **minified release APK** on real API 26 and API 35/36 (16 KB) hardware.
7. **Zero-Network & License Audit Check:** `AndroidManifestTest` asserts zero `INTERNET` permission in merged release manifest; Open Source Licenses screen contains Apache 2.0, QPDF `NOTICE.md`, IJG/BSD-3-Clause (`libjpeg-turbo`), and Bouncy Castle (if bundled) notices, while `ToolsFilesSettingsScreens.kt:1018` no longer asserts Flipp is open source.

### 12.3 Performance, Memory & APK Delta Gates *(Owner Sign-Off Required)*

> **Note on Thresholds:** Per validation discipline, product-owner sign-off is required to lock quantitative release thresholds for the following metrics (no arbitrary targets are invented here):
- **[OWNER-DEFINED]** Maximum acceptable wall-clock latency for `Compress PDF`, `Merge PDFs`, and `Scanner` export on a 50-page / 50 MB PDF on a baseline mid-range `arm64-v8a` device.
- **[OWNER-DEFINED]** Peak Java heap + native RSS ceiling on low-RAM (`2–4 GB`) API 26–30 devices for large multi-page operations (`MemoryUsageSetting.setupTempFileOnly()`).
- **[OWNER-DEFINED]** Maximum acceptable Play Store base-split AAB download size increase over the current baseline.

---

## 13. Unverified Assumptions

Because this environment has **no Android emulator, no physical device, no ADB, and no Play Console upload execution**, the following remain **`UNVERIFIED`** until Phase 1 / POC testing on real targets:

1. **On-Device ART R8 Minified Execution:** Whether `PdfBox-Android`'s `assets/` CMaps/glyphs/AFMs and `PDType0Font` / `StandardSecurityHandler` behave identically under R8 full-mode shrinking + `isShrinkResources = true` on ART (especially without `bcprov` vs with `bcprov:1.87` + Conscrypt on API 26–28 devices).
2. **Physical 16 KB Kernel Device / Emulator `dlopen` Execution:** ELF headers (`align 2**14`) are `EXPERIMENTALLY VERIFIED` with `llvm-objdump`, but actual `System.loadLibrary("flipp_qpdf_jni")` and JNI `FILE*` execution on an Android 15/16 16 KB page-size runtime has not been executed.
3. **NDK Multi-ABI Runtime Stability & Peak Android Heap/RSS:** Compression speed/RSS benchmarks ran on Linux x86_64 host binaries (`qpdf 12.4.3`, OpenJDK HotSpot) rather than ARM64 mobile flash storage + Android bionic `malloc` / ART GC.
4. **Release AAB Final Size Delta:** Exact post-R8 per-ABI App Bundle download size (`bundletool get-size total`) is inferred from component sizes (`classes.jar`, `assets/`, stripped `.so`s) rather than measured from a compiled `.aab`.
5. **Visual Quality Review of Hindi / Complex Scripts on Real Fonts:** Confirmed Hindi Unicode text embeds and extracts cleanly (`PDFTextStripper`) and confirmed `GsubWorker` is absent in `2.0.27`, but visual glyph acceptability for target user locales (e.g., whether unshaped `2.0.x` Devanagari output is acceptable or whether `Text to PDF` / `Add Watermark` should use Android `StaticLayout` -> `Canvas`/`PdfDocument` or shaped fallback for Indic scripts) requires product review.

---

## 14. Final Go/No-Go Recommendation

### Verdict: **`CONDITIONAL GO`** *(Approve Hybrid Architecture — Proceed to Migration Subject to Conditions Below)*

The hybrid architecture (**Android `PdfRenderer` + `Bitmap`/`Canvas`** + **patched `PdfBox-Android`** + **`QPDF 12.4.3` JNI** + **pruned/updated crypto**) is technically viable, eliminates Flipp's AGPLv3 and EoL security exposure completely, solves `iTextG`'s `R=6` incompatibility, preserves lossless `Compress PDF` parity with ~8× lower RSS than `iTextG`, and achieves verified 16 KB ELF compliance across all target ABIs.

**Mandatory Conditions Before Production Release (Required for Full Go):**
1. **Do NOT use unpatched `PdfBox-Android 2.0.27.0` with `1.72` BouncyCastle:** Vendor/fork `PdfBox-Android` (Apache 2.0) to apply critical `2.0.37` stability/DoS fixes (`BaseParser` `MAX_RECURSION_DEPTH=500`, `COSParser` stream checks, `PlainText` loop guard, `TTFSubsetter`), remove/disable `PublicKeySecurityHandler` (dropping `bcpkix`/`bcutil` `1.72` bloat & R8 breaks), and either drop `bcprov` (if API 26–36 Conscrypt matrix passes) or pin `bcprov-jdk15to18:1.87` without global `Security.removeProvider("BC")`.
2. **Build QPDF `12.4.3` with Static `libjpeg-turbo 3.1.3`, `c++_static`, and 16 KB Linker Alignment:** Compile `libqpdf.a` + `libjpeg.a` into a single `libflipp_qpdf_jni.so` using NDK r28+ and `-Wl,-z,max-page-size=16384`, gated by automated `llvm-objdump` CI checks.
3. **Wire Scratch-File Lifecycle & `/Sig` Detection:** Route SAF streams safely through `ScratchFileManager` for QPDF (`setAttemptRecovery(true)`, cooperative cancel cleanup, zero global statics) and `MemoryUsageSetting.setupTempFileOnly()` for PDFBox; warn users in `Sign PDF` when `PDDocument.getSignatureDictionaries().isNotEmpty()`.
4. **Update Closed-Source Copy & Open Source Notices:** Replace `ToolsFilesSettingsScreens.kt:1018` (`"Flipp is open source..."`) and bundle Apache 2.0, QPDF `NOTICE.md`, `libjpeg-turbo` IJG/BSD-3-Clause, and (if retained) Bouncy Castle attributions.
5. **Execute On-Device Minified Release POC Gate:** Before deleting the existing engine branch, verify an R8-minified release build executing all 17 tools—especially AES-256 `Protect/Unlock` and 16 KB `dlopen`—on real API 26 and API 35/36 devices, and confirm owner latency/memory/AAB thresholds (Section 12.3).
