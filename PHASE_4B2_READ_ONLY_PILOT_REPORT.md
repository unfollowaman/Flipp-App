# Phase 4B.2 — Read-Only PdfBox-Android Pilot Report

**Status:** **Complete (JVM / Robolectric SDK 34 evaluation; production pilot remains disabled by default)**  
**Primary Test Suite:** `app/src/test/java/com/example/Phase4B2ReadOnlyPilotTest.kt` (`5/5` passing; full `:app` suite `41` suites / `262` tests passing)  
**Feature Flag:** `PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED == false` (verified unchanged)

---

## 1. Implementation Files & Phase 4B.2 Hardening

| File | Changes in Phase 4B.2 |
| :--- | :--- |
| `app/src/main/java/com/example/pdfengine/ProductionPdfContracts.kt` | Added optional `author: String? = null`, `subject: String? = null`, and `creator: String? = null` to `PdfInspectionMetadata`. |
| `app/src/main/java/com/example/pdfengine/ItextGProductionAdapter.kt` | Exposed trimmed `title`, `author`, `subject`, `creator`, and `producer`; wrapped `reader.info` and `acroFields.signatureNames` defensively against malformed dictionaries. |
| `app/src/main/java/com/example/pdfengine/PdfBoxProductionAdapter.kt` | Added `author`/`subject`/`creator` with per-field `safeMetadataField` guards, null-safe `mediaBox`/`cropBox` handling, cooperative `Thread.currentThread().isInterrupted` check during 16 KB stream copy, **isolated SAF open error boundary** (`SecurityException` → `PermissionDenied`, `FileNotFoundException` → `ProcessingFailure`), and narrowed `IOException` classification so disk/scratch errors are not falsely labeled `CorruptedDocument`. |
| `app/src/test/java/com/example/Phase4B2ReadOnlyPilotTest.kt` | Added 5 comprehensive tests covering Stages B, C, D, E, and F (metadata, normalized text & Hindi/Devanagari extraction, rotated/unusual pages, 10× repeated lifecycle + 100p stress, SAF errors/stream closure/cancellation, and production isolation). |

**Unchanged production files:** `PdfEnginePilotConfig.kt` (`DEFAULT_PDFBOX_PILOT_ENABLED = false`), `ProductionPdfEngineRouter.kt`, `PdfUtils.kt`, `ScannerPdfEngine.kt`, `AndroidManifest.xml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, and all 17 tool screens.

---

## 2. Stage B — Metadata Inspection Results

Verified in `stageB_metadataInspectionCoversValidMissingMalformedAndEncrypted`:

| Scenario | iTextG `5.5.10` | PdfBox-Android `2.0.27.0` | Verdict |
| :--- | :--- | :--- | :--- |
| **Valid full metadata** (`title`, `author`, `subject`, `creator`, `producer`, `pdfVersion`, `pageCount`) | `v=1.4`, `pages=2`, exact values | `v=1.4`, `pages=2`, **exact parity** on all 7 fields | **PASS** |
| **Missing metadata** (`Info` fields omitted) | `null` optional fields, producer present | `title=null`, `author=null`, `subject=null`, `creator=null`, `producerPresent=true` | **PASS** |
| **Malformed `/Info` dictionary** (`/Title` = `PdfNumber(42)`, `/Author` = `PdfArray`, `/Subject` = `"Valid Subject"`) | Returns readable doc | `pages=2`, `title=null`, `author=null`, `subject="Valid Subject"` (**zero crash**) | **PASS** |
| **Rotated & cropped pages** (`0/90/180/270`, CropBox `[18,18,540,740]`) | `[0, 90, 180, 270]`, exact crop dims | `[0, 90, 180, 270]`, exact crop dims (`±0.5 pt`) | **PASS** |
| **Encrypted AES-256 `V5/R6`** | `Failure(UnsupportedEncryption)` | Missing pw → `MissingPassword`; valid pw → `V5/R6`, `title="Flipp Technical Spec"` | **PASS** |
| **Zero-byte & truncated corrupted PDFs** | `Failure(CorruptedDocument)` | `Failure(CorruptedDocument)` | **PASS** |

*Note:* Minor formatting differences between engines (e.g., blank strings trimmed to `null`) are normalized cleanly without misclassifying documents as corrupted.

---

## 3. Stage C — Text Extraction Comparison & Hindi/Devanagari Evaluation

### 3.1 Normalized Extraction Matrix (`stageC_textExtractionComparisonIncludesNormalizedParityAndHindiEvaluation`)

| Fixture | Normalized Comparison Result | Notes |
| :--- | :--- | :--- |
| **Single-page English** (`01_single_text`, Phase 4B.0) | Match | Baseline verified in `Phase4BBaselineAndPilotTest` |
| **Multi-page 20p** (`SECTION_01..20`) | **`multi20_normalized_exact_match=true`** (`710` chars) | Strict reading order verified; zero missing or duplicate markers |
| **Image-heavy / scanned 8p** | **`image8_empty=true`** | Both engines return empty string cleanly (no OCR, no garbage text) |
| **Unusual page sizes** (`226×840` receipt, `1224×792` tabloid) | **`unusual_present=true`** (`unusual_wrapped=true`) | `NARROW_RECEIPT_TEXT_01` wrapped across lines (`NARROW_RECEIPT_TEXT\n_01`) inside 226pt margins; all characters intact |
| **Rotated pages (`0°/90°/180°/270°`)** | **`rotated_line_exact_match=false`**, `rotated_chars_preserved=true` | **Key finding:** Default `PDFTextStripper()` (`sortByPosition = false`) breaks 90°/270° text into vertical 1-char lines (`R\nO\nT\n_P\n...`). With **`sortByPosition = true`**, **`rotated_sortByPosition_matches=true`** produces exact clean lines matching iTextG (`ROT_PAGE_2 CONTENT`, `ROT_PAGE_4 CONTENT`). |
| **Large 50p & 100p** | **PASS** (`HUNDRED_100` extracted cleanly) | Verified across both `Phase4BBaselineAndPilotTest` (50p) and `Phase4B2ReadOnlyPilotTest` (100p) |

**Design decision on `sortByPosition`:** Kept `false` (default) in `PdfBoxProductionAdapter` during Phase 4B.2 so multi-column PDF reading order is not silently altered. A future extraction enhancement should either evaluate `sortByPosition` on a multi-column corpus or allow per-call configuration.

### 3.2 Hindi / Devanagari Evaluation

Fixture: `DejaVuSans.ttf` + `NotoSansDevanagari-VF.ttf` containing Latin-extended (`café résumé €100 — naïve 2026`), Devanagari (`नमस्ते फ्लिप दस्तावेज़ 2026 हिन्दी — प्रमुख परीक्षण`), and mixed-script line (`Mixed Tag: Flipp-4B2 प्रमुख परीक्षण`).

Measured output (`[4B2_HINDI]`):
- **Devanagari code points (`U+0900..U+097F`):** iTextG = **`52`**, PdfBox = **`52`** (exact parity)
- **Virama / Halant (`U+094D`):** iTextG = **`8`**, PdfBox = **`8`** (exact parity)
- **Matras preserved:** `matraI=true` (`\u093F`), `matraE=true` (`\u0947`)
- **Conjunct code-point sequences preserved:** `conjuncts=true` (`नमस्ते`, `प्रमुख`, `हिन्दी`)
- **Mixed-script reading order:** `mixedOrder=true` (`Flipp-4B2` precedes line-3 `प्रमुख`)
- **Latin-extended preserved:** `latinExt=true` (`café`, `résumé`, `€100`, `naïve`)
- **Visual OpenType GSUB shaping / rendering:** **`NOT_VERIFIED`** — *Text extraction validates Unicode code-point recovery only.* PdfBox `FontBox 2.0.27` lacks OpenType GSUB Indic shaping (`GsubWorker`), so **visual Devanagari shaping/authoring** requires a separate shaping pipeline (e.g., HarfBuzz / Android `StaticLayout` / newer PDFBox 3.x evaluation) and is NOT validated by these tests.

---

## 4. Stage D — Performance & Memory Behavior (Host JVM Only)

Measured across **10 consecutive iterations** of `inspectMetadata` + `extractText` after 1 warmup (`stageD_repeatedLifecycleLarge100PagesAndHeapTelemetry`):

| Fixture | Size (B) | iTextG Avg (ms) | PdfBox Avg (ms) | iTextG Heap Δ (KB, host JVM) | PdfBox Heap Δ (KB, host JVM) |
| :--- | ---: | ---: | ---: | :--- | :--- |
| `small_1p` | 902 | **1** | 12 | `78,459 → 78,459` | `78,459 → 78,580` (+121) |
| `multi_20p` | 7,507 | **42** | 98 | `78,538 → 78,540` | `78,540 → 79,868` (+1,328) |
| `large_50p` | 17,637 | **43** | 77 | `79,150 → 78,561` | `78,561 → 79,878` (+1,317) |
| `image_8p` | 118,838 | **2** | 11 | `79,274 → 78,565` | `78,565 → 79,174` (+609) |
| `large_100p` | 33,145 | — | **PASS** | — | Zero scratch leftovers |

**Key Observation (vs Phase 3 single-run):** Because `PdfBoxProductionAdapter` copies SAF `Uri` streams into temp files and enables `MemoryUsageSetting.setupTempFileOnly()` on every call, repeated reads in `PdfBoxProductionAdapter` ran **`1.8×` to `12×` slower** than direct-stream `iTextG` in host JVM testing. (Host JVM `totalMemory() - freeMemory()` figures are **coarse directional indicators only**, NOT Android ART PSS/RSS.)

---

## 5. Stage D — Password Security Bytecode Audit

Inspected directly via `javap` on cached `pdfbox-android-2.0.27.0.aar`:

- **All 16 `PDDocument.load(...)` overloads** (`File`, `InputStream`, `byte[]`) accept **`java.lang.String`** exclusively — **zero** `char[]` or `byte[]` password overloads exist.
- **`StandardDecryptionMaterial.getPassword()`** returns **`java.lang.String`** exclusively — dropping down to `PDFParser` does not eliminate immutable `String` password instances.
- **What IS zeroed:** `PilotPasswordCredential` zeros its own backing `CharArray` and ephemeral UTF-8 byte snapshots in `finally`/`close()`, and redacts `toString()` to `"PilotPasswordCredential(***)"`.
- **Remaining limitation:** During `PDDocument.load(inputFile, String(pwChars), usage)` (`PdfBoxProductionAdapter.kt`), an immutable JVM `String` exists briefly on the heap until GC collects it. **Complete password zeroisation cannot be claimed** with `pdfbox-android:2.0.27.0`. No unsafe reflection workaround was added.

---

## 6. Stage E — Resource Lifecycle & Error Handling Verification

Verified in `stageE_safErrorsStreamClosureScratchCleanupAndCancellation`:
- Successful SAF `content://` open closes `InputStream` (`openCount == streamCloseCount`).
- Missing file (`FileNotFoundException`) → **`PdfOperationError.ProcessingFailure`** (fixed in Phase 4B.2; previously misclassified as `CorruptedDocument`).
- SAF `SecurityException` → **`PdfOperationError.PermissionDenied`** (fixed in Phase 4B.2; previously could misclassify as `MissingPassword` when wording lacked keywords).
- Empty SAF stream & zero-byte file → **`PdfOperationError.CorruptedDocument`**.
- Mid-read `IOException` → returns `ProductionPdfResult.Failure` without leaking raw exception, closes `InputStream` (`openCount == streamCloseCount`), deletes scratch dir.
- Corrupted PDF on `extractText` → **`PdfOperationError.CorruptedDocument`**, deletes scratch dir.
- Cooperative thread interruption (`Thread.currentThread().interrupt()`) → propagates **`CancellationException`**, closes `InputStream`, deletes scratch dir.
- Unconditional `assertZeroScratchLeftovers()` passed after every test confirming zero orphaned directories under `cacheDir/pdfbox_pilot/`.
- No passwords, URIs, filenames, or document contents are logged.

---

## 7. Stage F — Production Isolation Verification

Verified in `stageF_productionIsolationDefaultsAndLazyInitRemainIntact`:
- `PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED == false`
- `PdfEnginePilotFlags.PRODUCTION_DEFAULT.pdfBoxPilotEnabled == false`
- Default `ProductionPdfEngineRouter()` routes both `INSPECT_METADATA` and `EXTRACT_TEXT` to `ITEXTG` and leaves `pdfBoxAdapter.isInitialized == false`.
- `PdfUtils.extractTextFromPdf` and `PdfUtils.isPdfEncrypted` execute identically with `PdfReader.unethicalreading == false`.
- Non-pilot operation `COMPRESS_PDF` is explicitly rejected via `rejectUnsupportedOperation` with zero silent fallback.
- No UI toggles or UI migrations introduced; all 17 production tools remain unchanged.
