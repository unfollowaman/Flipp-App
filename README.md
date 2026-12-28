# Flipp

**Privacy-first, 100% offline PDF scanner, converter, editor, and document toolkit for Android.**

![Flipp Feature Graphic](store-assets/feature-graphic-1024x500.png)

Flipp is a native Android application built with **Kotlin** and **Jetpack Compose** and licensed under **GNU AGPL-3.0**. It performs all document scanning, conversion, organization, annotation, and encryption directly on the user's device, declares **zero network permissions**, requires **no user accounts or cloud services**, accesses files exclusively through Android's **Storage Access Framework (SAF)**, and enforces a light-only **Candy Brutalism** interface styled with locally bundled **Bricolage Grotesque** and **Red Hat Mono** typography.

---

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [Key Features and Capabilities](#2-key-features-and-capabilities)
3. [Feature-by-Feature Reference](#3-feature-by-feature-reference)
4. [Privacy-First Architecture](#4-privacy-first-architecture)
5. [How Flipp Works](#5-how-flipp-works)
6. [Technology Stack and Dependencies](#6-technology-stack-and-dependencies)
7. [Project Architecture](#7-project-architecture)
8. [Repository Structure](#8-repository-structure)
9. [Getting Started](#9-getting-started)
10. [Installation and Local Development](#10-installation-and-local-development)
11. [Usage Instructions](#11-usage-instructions)
12. [Device Compatibility and Requirements](#12-device-compatibility-and-requirements)
13. [Performance and Privacy Considerations](#13-performance-and-privacy-considerations)
14. [Deployment and Release Pipeline](#14-deployment-and-release-pipeline)
15. [Security Considerations](#15-security-considerations)
16. [Limitations and Known Issues](#16-limitations-and-known-issues)
17. [Roadmap](#17-roadmap)
18. [Contributing Guidelines](#18-contributing-guidelines)
19. [License and Acknowledgements](#19-license-and-acknowledgements)

---

## 1. Project Overview

Most mobile document utilities route sensitive PDFs, receipts, contracts, and identity photos through remote web servers or lock basic tasks behind subscriptions and accounts. Flipp reverses that model:

- **Native Android, Not a Web Wrapper:** Every workflow executes natively on Android using `PdfRenderer`, `Bitmap`/`Canvas`, CameraX, ExifInterface, PdfBox-Android (`2.0.27.0`), and Bouncy Castle (`1.87`). Nothing runs in a WebView or requires a browser or backend API.
- **17 Implemented Offline Tools:** Covers document scanning, format conversion, page organization, AES-256 encryption/decryption, digital signatures, watermarks, page numbering, and freehand PDF annotations.
- **Zero External Services:** No analytics, crash reporters, ad SDKs, remote font downloads, cloud sync, or authentication backends exist anywhere in the codebase.
- **Candy Brutalism Design System:** High-contrast `2dp` `#111111` ink borders, hard-offset shadows, pastel candy accents, responsive phone/tablet navigation (`BottomNavBar` under `600dp`, `NavigationRail` at `600dp+`), and locally bundled static **Bricolage Grotesque** and **Red Hat Mono** fonts.

### Related Repository Documentation

| Document | Purpose |
| :--- | :--- |
| [LICENSE](LICENSE) | Project license (**GNU Affero General Public License v3.0**) |
| [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) | Complete runtime/test dependency audit, compatibility notes, and verbatim third-party license texts |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Contribution workflow, offline/licensing checks, and maintainer authority |
| [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) | Contributor Covenant v2.1 community standards |
| [SECURITY.md](SECURITY.md) | Offline threat model and private vulnerability reporting policy |
| [CHANGELOG.md](CHANGELOG.md) | Keep a Changelog version history |
| [AGENTS.md](AGENTS.md) | Contributor and AI agent coding standards, privacy constraints, and testing rules |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Historical system architecture overview |
| [DESIGN.md](DESIGN.md) | Historical Neobrutalist design language and accessibility guidelines |
| [PRODUCT.md](PRODUCT.md) | Product vision, target personas, and strategic opportunities |
| [REPORT.md](REPORT.md) | Historical security cleanup report |

---

## 2. Key Features and Capabilities

- **Multi-Stage Offline PDF Scanner:** Live CameraX viewfinder with real-time Sobel document boundary detection, optional hands-free stability auto-capture (without blocking manual capture), 4-corner projective perspective unwarping, EXIF orientation correction, enhancement presets + manual sliders, multi-page review with PDF/image import mixing, freehand ink annotations, fixed-A4 PDF or JPG/PNG/ZIP export, and native Android Share Sheet integration.
- **Complete PDF Conversion Suite:** PDF to Images (PNG / JPG ZIP), Images to PDF, structural PDF to Word (`.docx` preserving headings, formatted runs, tables, lists, multi-column reading order, and embedded images), PDF to Text (`.txt` / clipboard), and Text to PDF.
- **PDF Organization & Optimization:** Merge multiple PDFs, split by page range, visually rearrange pages, delete selected pages, and apply lossless object-stream compression with actual before/after size measurements.
- **Security & Signing:** On-device 256-bit AES PDF encryption (`Protect PDF`), local password removal (`Unlock PDF`), and drawn, typed, or image-based PDF signing with session-only saved signatures (`Sign PDF`).
- **Editing, Redaction & Stamping:** Interactive per-page freehand drawing, highlighting, shapes (`Rectangle`, `Circle`, `Arrow`), floating text notes, **genuine native PDF text block editing/insertion/deletion**, and **permanent content redaction** (`Edit PDF`), sequential page numbering (`Add Page Numbers`), and **text/image watermarking for both PDFs and images** (`Add Watermark`).
- **4-Tab App Shell & Open-Source Disclosure:** **Home** (quick-access grid, featured PDF Scanner card, and tool preview), **Tools** (searchable and filterable 17-tool directory), **Files** (ephemeral in-memory SAF file inspector), and **Settings** (privacy commitment, scratch cache inspector/cleaner, GNU AGPL-3.0 summary, source repository link, and in-app **Open-Source Licenses & Acknowledgements** screen).

---

## 3. Feature-by-Feature Reference

All 17 tools below are registered in `FlippToolCatalog.kt` and routed in `MainActivity.kt`.

### Convert (6 Tools)

| Tool | Screen Key & Composable | Input | Controls & Processing | Output |
| :--- | :--- | :--- | :--- | :--- |
| **PDF Scanner** | `pdf_scanner` (`PdfScannerScreen`) | Device camera (CameraX) and/or SAF multi-import (`PDF`, `JPG`, `PNG`, `WEBP`) | Real-time Sobel edge detection (`DocumentEdgeDetector`), optional hands-free stability capture, flash (`Off`/`Auto`/`On`), 4-corner projective homography unwarping (`PerspectiveTransformer`), 90° rotation, EXIF correction, presets (`Original`, `Document`, `Grayscale`, `B&W`), manual sliders (`Brightness`, `Contrast`, `Sharpness`, `Threshold`), multi-page reorder/duplicate/replace/delete, freehand pen/eraser with 40-step undo/redo | Fixed **A4 (`595 × 842 pt`)** `.pdf` (preserving aspect ratio + vector ink), `.jpg`/`.png` single image, or uncompressed `.zip` via SAF or `FileProvider` Share Sheet |
| **PDF to Images** | `pdf_png` (`PdfToPngScreen`) | Single `.pdf` via SAF | Native `PdfRenderer` rasterization to `PNG` (`Deflater.NO_COMPRESSION`) or `JPG` (`85%` quality) at `1x`, `2x`, or `3x` scale via `PdfUtils.convertPdfToImages` | `.zip` archive of page PNG or JPG images |
| **Images to PDF** | `image_pdf` (`ImagesToPdfScreen`) | Multiple images via SAF (`OpenMultipleDocuments`) | Reorderable image queue with `A4`, `Letter`, or `Auto` page sizing via PdfBox-Android | `.pdf` |
| **PDF to Word** | `pdf_word` (`PdfToWordScreen`) | Single `.pdf` via SAF | Structural page-layout extraction via `PdfPageLayoutExtractor` + `PdfStructuralAnalyzer` + `DocxPackageWriter` (headings, bold/italic/size/color runs, alignment, ruled/borderless `<w:tbl>` tables, lists, column reading order, embedded `word/media/*` images, page breaks) with automatic `TesseractOfflineOcrEngine` fallback for scanned pages | Structured editable `.docx` with embedded images/tables, OCR text on scanned pages, and conversion quality report |
| **PDF to Text** | `pdf_text` (`PdfToTextScreen`) | Single `.pdf` or image (`JPG`/`PNG`/`WEBP`/`BMP`) via SAF | Extracts digital PDF text fast page-by-page and runs 100% offline Tesseract OCR (`eng.traineddata`) on scanned PDF pages and images with live progress, cancel support, and low-confidence warnings | Clipboard text or `.txt` |
| **Text to PDF** | `text_pdf` (`TextToPdfScreen`) | Typed or pasted text | Configurable page size (`A4`, `Letter`), margins (`Small`, `Normal`, `Large`), font size (`8pt`–`24pt`), and alignment (`Left`, `Center`, `Right`, `Justified`) | `.pdf` |

### Organize (5 Tools)

| Tool | Screen Key & Composable | Input | Controls & Processing | Output |
| :--- | :--- | :--- | :--- | :--- |
| **Compress PDF** | `compress_pdf` (`CompressPdfScreen`) | Single `.pdf` via SAF | Uses `PdfCompressionEngine` to re-encode oversized raster images with adaptive JPEG quality/downsampling and clean compressed PDF streams, displaying before/after file sizes | `.pdf` |
| **Merge PDFs** | `merge_pdf` (`MergePdfScreen`) | Multiple `.pdf` files (`OpenMultipleDocuments`) | Sequential page merging via `PDFMergerUtility` with temp-file-only paging (`MemoryUsageSetting.setupTempFileOnly`) | `.pdf` |
| **Split PDF** | `split_pdf` (`SplitPdfScreen`) | Single `.pdf` via SAF | Inclusive `startPage..endPage` extraction validated against document page count via PdfBox `Splitter` / `PDDocument` | `.pdf` |
| **Rearrange PDF** | `rearrange_pdf` (`RearrangePdfScreen`) | Single `.pdf` via SAF | Visual thumbnail grid for reordering pages before export via `PdfUtils.reorderPdfPages` | `.pdf` |
| **Delete Pages** | `delete_pdf` (`DeletePdfPagesScreen`) | Single `.pdf` via SAF | Visual thumbnail selection to exclude unwanted pages via `PdfUtils.deletePdfPages` | `.pdf` |

### Security (3 Tools)

| Tool | Screen Key & Composable | Input | Controls & Processing | Output |
| :--- | :--- | :--- | :--- | :--- |
| **Protect PDF** | `protect_pdf` (`ProtectPdfScreen`) | Single `.pdf` via SAF | Encrypts with user/owner password using AES-256 Revision 6 (`StandardProtectionPolicy`, `encryptionKeyLength = 256`) backed by Bouncy Castle `1.87` | Encrypted `.pdf` |
| **Unlock PDF** | `unlock_pdf` (`UnlockPdfScreen`) | Password-protected `.pdf` via SAF | Local decryption with user-supplied password via `PdfUtils.unlockPdf` | Unencrypted `.pdf` |
| **Sign PDF** | `sign_pdf` (`SignPdfScreen`) | Single `.pdf` (+ optional signature image via SAF) | Draw freehand signature, type italic-serif signature, or import a signature image (with session-only saved signatures); select target page and stamp overlay via `PdfUtils.signPdf` | Signed `.pdf` |

### Edit (3 Tools)

| Tool | Screen Key & Composable | Input | Controls & Processing | Output |
| :--- | :--- | :--- | :--- | :--- |
| **Edit PDF** | `edit_pdf` (`EditPdfScreen`) | Single `.pdf` via SAF | Combines vector overlay markup (Draw, Highlight, Shapes, draggable text notes, Undo/Redo) with lazy single-page content inspection (`PdfBoxContentInspector`), native PDF text block editing/deletion/insertion (`PdfBoxContentStreamRewriter`), and permanent content redaction (`PdfBoxRedactionEngine` stripping glyphs, Form XObjects, raster pixels, overlapping annotations, thumbnails, and metadata) | Edited and/or permanently redacted `.pdf` |
| **Add Page Numbers** | `add_page_num` (`AddPageNumScreen`) | Single `.pdf` via SAF | Stamps sequential Helvetica Bold page numbers across 6 anchor positions (`Top`/`Bottom` × `Left`/`Center`/`Right`) with custom starting number | Numbered `.pdf` |
| **Add Watermark** | `add_watermark` (`AddWatermarkScreen`) | Single `.pdf` or image (`image/*`) (+ optional watermark image via SAF) | For **PDFs**: text watermark with `Diagonal`, `Center`, or `Tiled` placement, font size, and opacity via `PdfUtils.addWatermarkToPdf`. For **images**: text or bounds-downsampled image watermark with color, opacity, rotation, and 7 anchor positions via `ImageUtils.addWatermark` | Watermarked `.pdf` or image (`.jpg` / `.png`) |

---

## 4. Privacy-First Architecture

Flipp's privacy boundaries are enforced at the Android manifest, storage, and filesystem layers:

| Control | Implementation | Verification Path |
| :--- | :--- | :--- |
| **Zero Network Permissions** | `INTERNET` and `ACCESS_NETWORK_STATE` are absent from `AndroidManifest.xml`; no HTTP or telemetry libraries are in Gradle dependencies. | `app/src/main/AndroidManifest.xml`, `AndroidManifestTest.kt` |
| **Minimal Runtime Permissions** | Declares only `android.permission.CAMERA` with `android.hardware.camera` marked `required="false"`. Requested solely when using the PDF Scanner camera, with a direct SAF import fallback if denied. Zero broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, etc.). | `app/src/main/AndroidManifest.xml`, `ScannerCameraView.kt` |
| **Scoped User-Controlled Storage (SAF)** | All user documents are read via `OpenDocument` / `OpenMultipleDocuments` and written via `CreateDocument`. | `app/src/main/java/com/example/screens/`, `PdfScannerScreen.kt` |
| **No Persistent Document Database** | No Room/SQLite document store exists. The **Files** tab holds inspected URIs in volatile session memory only. | `MainActivity.kt`, `ToolsFilesSettingsScreens.kt` |
| **Backups & Extraction Disabled** | `android:allowBackup="false"` plus explicit domain exclusions in `backup_rules.xml` and `data_extraction_rules.xml`. | `app/src/main/res/xml/backup_rules.xml`, `data_extraction_rules.xml` |
| **Confined Ephemeral Scratch Files** | Temporary processing artifacts are isolated under `cacheDir/flipp_scratch_v1/operation-<uuid>/` via `ScratchFileManager` with canonical path validation, symlink-safe unlinking, open-stream read leases, disposal cleanup, and launch-time sweeping (`clearStaleScratchFiles`). | `ScratchFileManager.kt`, `ScratchFileManagerTest.kt` |
| **Scoped Native Share Handoff** | Scanner sharing grants temporary read-only access via `FileProvider` (`${applicationId}.fileprovider`, `exported="false"`) with `FLAG_GRANT_READ_URI_PERMISSION` and `ClipData`. | `app/src/main/res/xml/file_paths.xml`, `ScannerShareHelper.kt` |

> **Honest Privacy Scope:** Once a user chooses to export via SAF to a third-party cloud provider (e.g., Google Drive) or shares a file through the Android Share Sheet to another app, the destination app governs the exported copy.

---

## 5. How Flipp Works

### Standard Tool Processing Flow (16 Document & Image Tools)

```mermaid
flowchart LR
    A[User Selects File via SAF<br/>OpenDocument / OpenMultipleDocuments] --> B[Stage 2: Configure & Preview<br/>Thumbnails via PdfRenderer / BitmapFactory]
    B --> C[Stage 3: Local Processing<br/>Coroutines Dispatchers.IO]
    C --> D[Confined Scratch Artifact<br/>cacheDir/flipp_scratch_v1/operation-uuid]
    D --> E[Stage 4: Export via SAF<br/>CreateDocument OutputStream]
    E --> F[Automatic Cleanup<br/>Close & Delete Operation Directory]
```

### Multi-Stage PDF Scanner Pipeline

```mermaid
flowchart TD
    S0[CameraX Viewfinder<br/>or SAF PDF/Image Import] -->|Live Y-Plane Sobel Detection| S1[Stage A: Individual Page Edit<br/>4-Corner Homography Warp, Rotate, EXIF,<br/>Presets & Brightness/Contrast/Sharpness/Threshold]
    S1 --> S2[Stage B: Multi-Page Document Review<br/>Thumbnails, Reorder, Rotate, Duplicate, Replace, Delete]
    S2 -->|Add Scan / Import More| S0
    S2 -->|Annotate Page| S3[Stage C: Freehand Annotation<br/>Normalized PageViewport Pen/Eraser + 40-Step Undo/Redo]
    S3 --> S2
    S2 --> S4[Stage D: Export & Share<br/>Fixed A4 PDF with Vector Ink or JPG/PNG/ZIP]
    S4 -->|Save to Device| SAF[Android SAF CreateDocument]
    S4 -->|Native Share| FP[FileProvider Share Sheet]
```

---

## 6. Technology Stack and Dependencies

All versions are centralized in [`gradle/libs.versions.toml`](gradle/libs.versions.toml) and consumed by [`app/build.gradle.kts`](app/build.gradle.kts).

### Core Platform & Build Toolchain

| Component | Version / Configuration | Responsibility |
| :--- | :--- | :--- |
| **Language** | Kotlin `2.4.21` | Application logic, Compose UI, coroutines, image/geometry processing |
| **UI Framework** | Jetpack Compose (BOM `2024.09.00`) + Material 3 | Declarative UI, Canvas overlays, adaptive layouts |
| **Android Gradle Plugin** | `9.1.1` | Android compilation, R8 minification, APK/AAB packaging |
| **Gradle Wrapper** | `9.3.1` | Reproducible local and CI builds |
| **Android SDK Targets** | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1` | Android 8.0 Oreo through Android 16 support |
| **Bytecode Target** | Java 11 (`sourceCompatibility` / `targetCompatibility`) | Built with JDK 17+ (CI uses Temurin JDK 17) |
| **Typography** | Locally bundled static **Bricolage Grotesque** (6 weights) + **Red Hat Mono** (`.ttf` in `res/font/`) | Zero-network custom typography (SIL OFL 1.1) |

### Runtime Dependencies

| Library | Version | Responsibility |
| :--- | :--- | :--- |
| `androidx.activity:activity-compose` | `1.10.1` | Single-activity Compose host, `enableEdgeToEdge`, SAF `ActivityResultContracts`, `BackHandler` |
| `androidx.lifecycle:lifecycle-runtime-ktx` / `runtime-compose` / `viewmodel-compose` | `2.8.7` | Lifecycle-aware state collection and `ViewModel` scoping (`PdfScannerViewModel`, `EditPdfAnnotationViewModel`) |
| `androidx.core:core-ktx` | `1.18.0` | `FileProvider`, `IntentCompat`, and AndroidX KTX extensions |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` / `core` | `1.10.2` | Off-main-thread file I/O, PDF processing, and bitmap rendering (`Dispatchers.IO` / `Dispatchers.Default`) |
| `com.tom-roush:pdfbox-android` | `2.0.27.0` | PDF creation, merging, splitting, reordering, page deletion, page numbering, text extraction, object/image stream compression, vector annotation stamping, and RC4/AES-128/AES-256 (R=5/R=6) decryption & R=6 encryption |
| `cz.adaptech.tesseract4android:tesseract4android` | `4.9.0` | Fully offline on-device OCR (`Tesseract 5.5.0` LSTM + `Leptonica 1.85.0`) backed by bundled `eng.traineddata` (`tessdata_fast`) for scanned PDFs and images |
| `org.bouncycastle:bcprov-jdk15to18` / `bcpkix-jdk15to18` / `bcutil-jdk15to18` | `1.87` | Modern Bouncy Castle JCE/PKIX/ASN.1 providers backing AES-256 R=6 protection and decryption in PdfBox-Android |
| `androidx.camera:camera-core` / `camera2` / `lifecycle` / `view` | `1.4.2` | Offline CameraX viewfinder (`PreviewView`), still image capture (`ImageCapture`), and live YUV frame analysis (`ImageAnalysis`) for PDF Scanner |
| `androidx.exifinterface:exifinterface` | `1.3.7` | Reads camera/gallery EXIF orientation tags so scanned and imported images render upright |

### Testing Dependencies

| Library | Version | Responsibility |
| :--- | :--- | :--- |
| `junit:junit` | `4.13.2` | Unit test runner |
| `org.robolectric:robolectric` | `4.16.1` | Fast JVM Android runtime tests (SDK 34, including native Skia `GraphicsMode.NATIVE` bitmap verification) |
| `androidx.compose.ui:ui-test-junit4` | Compose BOM | Compose UI interaction and WCAG accessibility semantics tests |
| `io.github.takahirom.roborazzi` (`roborazzi`, `roborazzi-compose`, `roborazzi-junit-rule`) | `1.59.0` | Local screenshot regression testing |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` | `1.10.2` | Deterministic coroutine testing |

---

## 7. Project Architecture

Flipp uses a **single-activity Jetpack Compose architecture** (`MainActivity.kt`) with clean separation between UI shells, feature screens, domain engines, and isolated scratch-file storage:

```mermaid
flowchart TB
    subgraph UI["Presentation Layer (Jetpack Compose)"]
        MA[MainActivity & MainApp<br/>Tab State + Tool Router + Adaptive Nav]
        SHELL[App Shell Screens<br/>Home, Tools Directory, Files Hub, Settings]
        TOOLS[16 Feature Screens<br/>app/.../screens/*]
        SCANUI[PDF Scanner UI<br/>Camera, Edit, Review, Annotate, Export]
        DS[Candy Brutalism Design System<br/>Theme, Type, Color, DesignTokens, CandyComponents, CandyIcons]
    end

    subgraph STATE["State & Lifecycle"]
        SCANVM[PdfScannerViewModel<br/>StateFlow + ScratchOperation Session]
        EDITVM[EditPdfAnnotationViewModel<br/>Per-Page Annotation State]
        SCRATCHST[ScratchArtifactState<br/>DisposableEffect Cleanup]
    end

    subgraph ENGINE["Offline Processing Engines"]
        PDF[PdfUtils & PdfCompressionEngine<br/>PdfBox-Android + Bouncy Castle + PdfRenderer]
        IMG[ImageUtils<br/>Bitmap + Canvas + Matrix]
        SCANENG[Scanner Engine<br/>DocumentEdgeDetector, PerspectiveTransformer,<br/>DocumentImageProcessor, ScannerPdfEngine, ScannerShareHelper]
        GEO[EditPdfAnnotationGeometry<br/>PageViewport & PdfPageGeometry]
        SFM[ScratchFileManager<br/>UUID Isolation & Symlink-Safe Cleanup]
    end

    MA --> SHELL
    MA --> TOOLS
    MA --> SCANUI
    SHELL --> DS
    TOOLS --> DS
    SCANUI --> DS

    TOOLS --> EDITVM
    TOOLS --> SCRATCHST
    SCANUI --> SCANVM

    TOOLS --> PDF
    TOOLS --> IMG
    EDITVM --> GEO
    SCANVM --> SCANENG
    SCANENG --> GEO
    SCRATCHST --> SFM
    SCANVM --> SFM
```

### Key Architectural Decisions

1. **Single-Activity Screen-State Navigation:** Navigation is handled directly via `rememberSaveable` tab and tool-screen state (`selectedTab`, `activeToolScreen`) with `BackHandler` rather than adding Navigation Compose or Hilt DI overhead, keeping APK size and startup complexity minimal.
2. **Non-Destructive Scanner Pipeline:** `PdfScannerViewModel` keeps immutable references to captured images and imported PDFs inside a session `ScratchOperation`. Corner crop (`DocumentQuad`), rotation, enhancement presets/sliders (`ImageAdjustments`), and freehand strokes (`ScannerPageAnnotations`) are stored as pure metadata and re-evaluated on demand at preview (`960px`), thumbnail (`320px`), or export (`2200px`) resolution.
3. **Shared Coordinate Geometry:** Both `EditPdfScreen` and the PDF Scanner's `PageAnnotateView` reuse `PageViewport` (`EditPdfAnnotationGeometry.kt`) to normalize touch points into `0..1` page space so annotations remain accurate across screen sizes and export cleanly as PDF vector strokes.
4. **Pure-Kotlin Offline Computer Vision:** Instead of bundling large native OpenCV binaries (tens of megabytes), `DocumentEdgeDetector` (3×3 blur + Sobel gradients + extreme-corner quad extraction on `144px` downsampled luminance) and `PerspectiveTransformer` (8×8 Gaussian elimination projective homography with bilinear unwarping) are implemented directly in Kotlin.
5. **Light-Only System Bar Enforcement:** `MainActivity.onCreate` configures `enableEdgeToEdge` with explicit `SystemBarStyle.light(TRANSPARENT, TRANSPARENT)` and `MyApplicationTheme(darkTheme = false)` so status and navigation bar icons stay legible on light Candy Brutalism surfaces even when the Android OS uses dark mode.

---

## 8. Repository Structure

```text
Flipp/
├── .github/
│   ├── ISSUE_TEMPLATE/
│   │   ├── bug_report.yml                   # Structured bug report template
│   │   ├── feature_request.yml              # Offline-aligned feature request template
│   │   └── config.yml                       # Redirects security issues to SECURITY.md
│   ├── PULL_REQUEST_TEMPLATE.md             # PR checklist (offline, AGPL-3.0, a11y, tests)
│   └── workflows/
│       ├── ci.yml                           # PR & main branch build, test, lint & offline check
│       └── release.yml                      # Tag-triggered CI test, sign, and GitHub Release workflow
├── .Jules/
│   ├── bolt.md                              # Memory & bitmap performance optimization notes
│   └── palette.md                           # Accessibility & UI semantics notes
├── gradle/
│   ├── libs.versions.toml                   # Centralized dependency & plugin version catalog
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties        # Gradle 9.3.1 wrapper config
├── app/
│   ├── build.gradle.kts                     # App module config, signing, R8, dependencies
│   ├── proguard-rules.pro                   # Release ProGuard/R8 rules
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml          # CAMERA (optional), allowBackup=false, FileProvider
│       │   ├── java/com/example/
│       │   │   ├── MainActivity.kt          # Entry point, adaptive shell, 17-tool + licenses router
│       │   │   ├── PdfUtils.kt              # Core PdfBox-Android + PdfRenderer PDF engine
│       │   │   ├── ImageUtils.kt            # Canvas/Matrix image watermarking engine
│       │   │   ├── FileUtils.kt             # SAF filename and file-size helpers
│       │   │   ├── ScratchFileManager.kt    # Confined temp file lifecycle & cleanup
│       │   │   ├── ScratchArtifactState.kt  # Compose DisposableEffect scratch holder
│       │   │   ├── EditPdfAnnotationGeometry.kt  # PageViewport & PDF coordinate transforms
│       │   │   ├── EditPdfAnnotationViewModel.kt # Activity-scoped Edit PDF state
│       │   │   ├── UiComponents.kt          # Reusable tool scaffold & brutalist controls
│       │   │   ├── AppLogger.kt             # Privacy-safe logging wrapper
│       │   │   ├── ocr/                     # Offline OCR subsystem (TesseractOfflineOcrEngine, OcrProcessor, OcrRepository, Searchable PDF contract)
│       │   │   ├── pdfengine/               # PdfBox engines, structural DOCX converter (word/), native content edit & redaction (edit/)
│       │   │   ├── scanner/                 # Edge detector, homography warp, ViewModel, scanner UI
│       │   │   ├── screens/                 # 16 tool screens, Home/Tools/Files/Settings, OpenSourceLicensesScreen, FlippToolCatalog
│       │   │   └── ui/
│       │   │       ├── components/          # CandyComponents.kt, CandyIcons.kt, ToolChrome.kt
│       │   │       └── theme/               # Color.kt, DesignTokens.kt, Theme.kt, Type.kt
│   │   │   ├── assets/
│   │   │   │   └── tessdata/                # Bundled offline eng.traineddata LSTM OCR model (tessdata_fast, Apache-2.0)
│       │   └── res/
│       │       ├── font/                    # Locally bundled Bricolage Grotesque & Red Hat Mono .ttf files
│       │       ├── raw/                     # Bundled offline agpl_3_0.txt & third_party_notices.txt
│       │       ├── values/                  # strings.xml, themes.xml, colors.xml
│       │       └── xml/                     # file_paths.xml, backup_rules.xml, data_extraction_rules.xml
│       ├── test/java/com/example/           # Unit, Robolectric, Compose UI, & Roborazzi test suites
│       └── androidTest/java/com/example/    # Instrumented test scaffold
├── store-assets/                            # Play Store icon (512px), feature graphic (1024x500), screenshots, copy, privacy-policy.html
├── LICENSE                                  # Verbatim GNU Affero General Public License v3.0
├── THIRD_PARTY_NOTICES.md                   # Complete dependency audit & third-party license texts
├── CHANGELOG.md / CODE_OF_CONDUCT.md / CONTRIBUTING.md / SECURITY.md
├── AGENTS.md / ARCHITECTURE.md / DESIGN.md / PRODUCT.md / REPORT.md
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

---

## 9. Getting Started

### Prerequisites

- **JDK:** JDK 17 or newer (CI uses Eclipse Temurin JDK 17).
- **Android Studio:** Android Studio Ladybug (2024.2) or newer recommended (with AGP 9.x support).
- **Android SDK:** Android SDK Platform API 36 (minor API level 1) and matching Build-Tools installed.
- **Target Device / Emulator:** Android 8.0 (API 26) or higher for running the app.

---

## 10. Installation and Local Development

### 1. Clone and Open

```bash
git clone https://github.com/flipp-app/flipp.git   # Maintainer note: update if hosted at another GitHub URL
cd Flipp
```

Open the repository root in **Android Studio**, allow Gradle sync to complete, and run the `app` configuration on an emulator or physical Android device.
*(Note: No `.git` remote is configured inside this offline source snapshot; maintainers configure the canonical remote URL in `app/src/main/res/values/strings.xml` under `flipp_source_repository_url`.)*

### 2. Build Debug APK

On Linux/macOS (use `.\gradlew.bat` on Windows, or `gradle` if using a preinstalled Gradle 9.3.1 binary):

```bash
./gradlew assembleDebug
```

Output APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### 3. Run Unit, Robolectric, and Compose UI Tests

Flipp includes comprehensive unit, Robolectric, and Compose UI tests under `app/src/test/java/com/example/` covering PDF encryption/decryption, merging/splitting/numbering/extraction, structural PDF-to-Word conversion, native PDF content editing and permanent redaction, PDF & image watermarking, annotation geometry and continuous dragging, scratch-file confinement and symlink safety, edge detection, homography unwarping, image enhancements, fixed-A4 PDF scanner export, manifest security, accessibility semantics, Open-Source Licenses UI, and Compose UI workflows:

```bash
./gradlew testDebugUnitTest
```

HTML test report output:

```text
app/build/reports/tests/testDebugUnitTest/index.html
```

To run only the PDF Scanner test suite:

```bash
./gradlew testDebugUnitTest --tests "com.example.scanner.*"
```

### 4. Build Instrumented Test APK / Run Connected Device Tests

```bash
./gradlew assembleDebugAndroidTest
./gradlew connectedAndroidTest
```

### 5. Build Signed Release APK and AAB Locally

Release builds enable R8 code minification and resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`) and read signing parameters from environment variables:

| Environment Variable | Required | Default | Description |
| :--- | :--- | :--- | :--- |
| `KEYSTORE_PATH` | No | `my-upload-key.jks` | Path to the release upload keystore relative to project root |
| `STORE_PASSWORD` | Yes (release) | — | Keystore password |
| `KEY_PASSWORD` | Yes (release) | — | Key password for key alias `upload` |

```bash
export KEYSTORE_PATH="my-upload-key.jks"
export STORE_PASSWORD="your-store-password"
export KEY_PASSWORD="your-key-password"

./gradlew assembleRelease bundleRelease -PversionCode=10000 -PversionName=1.0.0
```

> Both `-PversionCode` (positive integer `1..2147483647`) and `-PversionName` (non-blank string) are validated in `app/build.gradle.kts` and default to `1` and `"1.0.0-dev"` when omitted.

Artifacts:
- `app/build/outputs/apk/release/app-release.apk`
- `app/build/outputs/bundle/release/app-release.aab`

---

## 11. Usage Instructions

### Scanning a Multi-Page Document into an A4 PDF

1. Open **Flipp** and tap the featured **PDF Scanner** card on the **Home** screen (or locate it in the **Tools** tab / quick menu).
2. Grant the optional **Camera** permission to open the live viewfinder, or tap **Import** to build a document directly from existing PDFs and photos without granting camera access.
3. Point the camera at a document on a contrasting surface. Wait for the corner overlay to stabilize for automatic capture (when **Auto** is enabled), or tap the shutter button manually at any time.
4. In **Stage A (Edit Page)**, drag any of the 4 corner handles to adjust perspective cropping, rotate in 90° increments, or switch to **Enhance** to pick a preset (`Original`, `Document`, `Grayscale`, `B&W`) and fine-tune `Brightness`, `Contrast`, `Sharpness`, and `Threshold`. Tap **Keep Page**.
5. In **Stage B (Document Review)**, reorder pages, rotate, duplicate, replace via camera or file picker, tap **Annotate** for freehand pen/eraser markup, or add more scanned pages and existing PDFs/images.
6. Tap **Export**, rename the file (default `Scan_001.pdf`), choose `PDF (A4)`, `JPG`, or `PNG`, and either **Save to Device** (SAF) or **Share** via Android's native Share Sheet.

### Converting or Protecting Existing Files

1. Select any utility from **Home** or **Tools** (e.g., **Merge PDFs**, **Protect PDF**, **PDF to Images**).
2. Tap the drop zone to pick file(s) with Android's system document picker.
3. Configure tool-specific options (scale multiplier, page range, password, margins, watermark settings) and run processing locally.
4. Tap **Download / Save** to choose the output folder and filename through SAF.

### Managing Temporary Cache

Temporary files are cleaned automatically when operations finish and on every app launch. You can also inspect and manually clear scratch storage at any time from **Settings → Clear Scratch Cache**.

---

## 12. Device Compatibility and Requirements

Because Flipp is a native Android application (not a web app), compatibility depends on Android OS version and hardware capabilities rather than web browsers:

| Requirement | Supported Specification |
| :--- | :--- |
| **Operating System** | Android 8.0 Oreo (API 26) through Android 16 (API 36) |
| **Form Factors** | Compact phones (`< 600dp` bottom navigation bar), large phones, tablets, and foldables (`>= 600dp` side navigation rail + responsive grids) |
| **Camera Hardware** | Optional (`android.hardware.camera` is `required="false"`). Devices without a camera can use all 16 file tools and the PDF Scanner's SAF PDF/image import workflow. |
| **Network Connectivity** | None required; operates 100% offline. |
| **System Theme** | Light-only Candy Brutalism UI with dark system-bar icons enforced across both light and dark OS themes. |

---

## 13. Performance and Privacy Considerations

- **Bounded Bitmap Decoding:** `ImageUtils`, `DocumentImageProcessor`, and thumbnail loaders read image bounds first (`inJustDecodeBounds = true`) and compute power-of-2 `inSampleSize` values before allocating pixel buffers.
- **Matrix Transformations Over Intermediate Copies:** `ImageUtils` and `PerspectiveTransformer.rotateBitmap` apply `Matrix` transforms directly on `Canvas.drawBitmap` to reduce heap spikes and GC pressure, and recycle transient bitmaps explicitly.
- **Disk-Staged Paging & Fast ZIP Packaging:** PDF operations use temp-file-only paging (`MemoryUsageSetting.setupTempFileOnly`) inside `ScratchFileManager` rather than holding entire documents in JVM heap. PNG ZIP exports (`PdfUtils.convertPdfToPngZip`, `ScannerPdfEngine`) use `Deflater.NO_COMPRESSION` because PNG streams are already DEFLATE-compressed.
- **Non-Blocking UI:** Heavy PDF I/O, perspective unwarping, and image enhancement execute on `Dispatchers.IO` / `Dispatchers.Default`, keeping the Compose UI thread responsive.
- **Safe Logging:** `AppLogger` wraps Android logging and repository policy prohibits logging file contents, passwords, or user file paths.

---

## 14. Deployment and Release Pipeline

Continuous integration and automated releases are configured under `.github/workflows/`:

### Pull Request & Branch CI ([`.github/workflows/ci.yml`](.github/workflows/ci.yml))
Triggered automatically on `pull_request` and `push` to `main` / `master`:
1. Verifies `LICENSE` (GNU AGPL-3.0), `THIRD_PARTY_NOTICES.md`, and bundled `res/raw` license files are present.
2. Verifies `app/src/main/AndroidManifest.xml` declares zero `INTERNET` or `ACCESS_NETWORK_STATE` permissions.
3. Builds the debug APK (`./gradlew assembleDebug`), runs `./gradlew testDebugUnitTest`, and runs `./gradlew lintDebug`.

### Tag-Triggered Release ([`.github/workflows/release.yml`](.github/workflows/release.yml))

Push a semantic version tag matching `vX.Y.Z`:

```bash
git tag v1.0.1
git push origin v1.0.1
```

#### Required GitHub Repository Secrets

- `KEYSTORE_BASE64` — Base64-encoded upload keystore (`my-upload-key.jks`, key alias `upload`)
- `STORE_PASSWORD` — Keystore password
- `KEY_PASSWORD` — Upload key password

#### Automated Release Pipeline Steps

1. Checks out source and configures Eclipse Temurin JDK 17 with Gradle caching.
2. Decodes `KEYSTORE_BASE64` to `my-upload-key.jks`.
3. Runs `./gradlew testDebugUnitTest`.
4. Validates `vX.Y.Z` tag format, computes `versionCode = MAJOR * 10000 + MINOR * 100 + PATCH`, and verifies the derived `versionCode` is strictly greater than all existing remote `v*` tags.
5. Builds signed `app-release.apk` and `app-release.aab` via `./gradlew assembleRelease bundleRelease -PversionCode=... -PversionName=...`.
6. Verifies both output files exist and are non-empty, copies them to `Flipp-vX.Y.Z.apk` and `Flipp-vX.Y.Z.aab`, uploads build artifacts, rechecks tag ordering, and publishes a GitHub Release with auto-generated notes.

---

## 15. Security Considerations

- **No Network Attack Surface:** With zero internet permissions and zero networking libraries, Flipp cannot exfiltrate user documents over the network.
- **AES-256 R=6 Encryption:** `Protect PDF` uses `StandardProtectionPolicy` with `encryptionKeyLength = 256` (AES-256 Revision 6) via PdfBox-Android (`2.0.27.0`) and Bouncy Castle (`1.87`), enforcing owner-password privileges on unlock and zeroing credential buffers after use.
- **Path Traversal & Symlink Defense:** `ScratchFileManager` validates filename prefixes/suffixes against strict regex allowlists, verifies canonical parent directory containment (`validateChildPath`), and detects/unlinks symbolic links via `Files.isSymbolicLink` without traversing targets.
- **Minimal Codec Rules in R8:** `app/proguard-rules.pro` only ignores optional runtime-guarded `com.gemalto.jp2.JP2Decoder` / `JP2Encoder` classes and does not suppress missing-class warnings for PDF or Bouncy Castle crypto classes.
- **Local Untrusted Input Boundary:** While offline execution eliminates remote network exploitation, untrusted or malformed local PDFs are parsed locally inside confined scratch directories. See [`SECURITY.md`](SECURITY.md) for private vulnerability reporting.

---

## 16. Limitations and Known Issues

Based on direct code inspection:

1. **Offline OCR Language & Handwritten Scope:** Bundled offline OCR (`tesseract4android:4.9.0` + `tessdata_fast`) currently includes the **English (`eng`)** printed-text LSTM model (`~4.1 MB`) to keep APK size compact; non-English traineddata packs are rejected honestly offline, and handwritten or heavily skewed text has lower recognition accuracy than clear printed documents. `ScannerPdfEngine` exposes `buildSearchableTextLayers` + `PdfBoxSearchableTextOverlay` (`RenderingMode.NEITHER`) for upcoming searchable-PDF scanner exports, while live scanner export currently writes standard A4 raster + vector-ink PDFs.
2. **Edit PDF Complex Content Limits:** `Edit PDF` supports native PDF text block modification, deletion, and insertion (including rotated pages) plus permanent glyph/image/vector/annotation/metadata redaction, alongside vector overlay markup. Heavily encoded Type3/custom-CID glyph streams or non-standard ligature tables that cannot be re-encoded into standard fonts remain editable via deletion or permanent redaction rather than in-place font substitution.
3. **Compress PDF Compression Scope:** `PdfCompressionEngine` recompresses eligible oversized raster images and writes cleaned PDF streams while skipping unsupported/encrypted structures safely.
4. **PDF to Word Layout Fidelity:** Reconstructs headings, formatted runs, alignment, ruled/borderless tables, lists, multi-column flow, and embedded images into `.docx` (`word/media/*`, `<w:tbl>`), though complex overlapping CAD/poster vector art or non-rectangular text wraps may simplify into linear document flow.
5. **On-Device Memory Bounds:** Processing very large documents (hundreds of high-DPI pages or many 50MP+ photos) is bounded by device RAM, though temp-file-only paging and streaming reduce peak heap pressure for 50–100 MB, 100-page PDFs.
6. **External Hosting & Play Store Readiness:** `store-assets/` contains a 512×512 icon, 1024×500 feature graphic, listing copy, and static `privacy-policy.html`, but still requires genuine Android phone screenshots, a publicly hosted HTTPS Privacy Policy URL, and maintainer configuration of the live GitHub repository URL (`flipp_source_repository_url` in `strings.xml`) before public store submission.
7. **Physical Device Verification:** Container/CI verification runs JVM and Robolectric tests only; on-device verification of CameraX, native Tesseract JNI `.so` OCR accuracy/latency, R8 release builds on ART, and OEM SAF providers must be performed on physical devices or emulators.

---

## 17. Roadmap

- **Searchable PDF Scanner Toggle (Next):** Wire the existing `ScannerPdfEngine.buildSearchableTextLayers` + `PdfBoxSearchableTextOverlay` pipeline behind a "Searchable PDF" export option in `PdfScannerScreen`.
- **Optional Language Model Side-Loading:** Allow importing additional `tessdata_fast` `.traineddata` packs locally via SAF without network permissions.
- **Tool Chaining (Future):** Passing outputs directly between Flipp utilities without intermediate user save/re-pick steps.

---

## 18. Contributing Guidelines

Please read [`CONTRIBUTING.md`](CONTRIBUTING.md), [`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md), and [`AGENTS.md`](AGENTS.md) before opening a pull request. Repository **maintainers retain final authority** over architecture, approvals, merges, and releases. Core contributor requirements:

1. **Preserve Offline Privacy:** Never add `android.permission.INTERNET`, analytics, telemetry, or network libraries (`Retrofit`, `OkHttp`, `Ktor`).
2. **Maintain GNU AGPL-3.0 Compliance:** All contributions are licensed under GNU AGPL-3.0; document any dependency updates in `gradle/libs.versions.toml` and `THIRD_PARTY_NOTICES.md`.
3. **Manage Resources Safely:** Wrap streams, `ParcelFileDescriptor`, `PdfRenderer`, `PdfReader`, and `PdfStamper` in `.use { ... }` or `try`/`finally` blocks, and route temporary files through `ScratchFileManager`.
4. **Maintain WCAG 2.1 AA Accessibility:** Ensure all interactive controls meet a `48dp × 48dp` minimum touch target, provide meaningful `contentDescription` strings, and use `Modifier.selectable` with `Role.RadioButton` / `Role.Tab`.
5. **Test Every Change:** Add or update unit/Robolectric/Compose tests under `app/src/test/java/com/example/` and confirm `./gradlew assembleDebug`, `./gradlew testDebugUnitTest`, and `./gradlew lintDebug` pass cleanly.
6. **Commit Hygiene:** Use Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`, `ci:`) and never commit keystores, `local.properties`, or build outputs.

---

## 19. License and Acknowledgements

### Project License

Flipp is free software licensed under the **GNU Affero General Public License, Version 3.0 (GNU AGPL-3.0)**. See [`LICENSE`](LICENSE) for the complete license text.

### Third-Party Dependency & Asset Notices

Complete dependency inventories (all 108 release runtime artifacts, native `.so` binaries, test-only dependencies), compatibility notes, and verbatim license texts are maintained in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and bundled inside the app under **Settings → Open-Source Licenses & Notices**. Notable components include:

- **PdfBox-Android (`com.tom-roush:pdfbox-android:2.0.27.0`):** **Apache License, Version 2.0**.
- **Tesseract4Android (`cz.adaptech.tesseract4android:tesseract4android:4.9.0`), Tesseract OCR (`5.5.0`), & `tessdata_fast` (`eng.traineddata`):** **Apache License, Version 2.0**; bundled **Leptonica (`1.85.0`)**: **BSD 2-Clause License**.
- **Bouncy Castle (`org.bouncycastle:bcprov-jdk15to18`, `bcpkix-jdk15to18`, `bcutil-jdk15to18` `1.87`):** **MIT / Bouncy Castle License**.
- **AndroidX, Jetpack Compose, Material 3, CameraX (`libimage_processing_util_jni.so`, `libsurface_util_jni.so`), ExifInterface, Graphics-Path (`libandroidx.graphics.path.so`), Kotlin Stdlib & Kotlinx Coroutines:** **Apache License, Version 2.0**.
- **Bricolage Grotesque & Red Hat Mono Fonts:** Bundled locally as static `.ttf` files under the **SIL Open Font License 1.1** (`Bricolage Grotesque Project Authors`, `Red Hat Project Authors`).
