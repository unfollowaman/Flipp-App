# Flipp

**Privacy-first, 100% offline PDF scanner, converter, editor, and document toolkit for Android.**

![Flipp Feature Graphic](store-assets/feature-graphic-1024x500.png)

Flipp is a native Android application built with **Kotlin** and **Jetpack Compose** that performs all document scanning, conversion, organization, annotation, and encryption directly on the user's device. It declares **zero network permissions**, requires **no user accounts or cloud services**, accesses files exclusively through Android's **Storage Access Framework (SAF)**, and enforces a light-only **Candy Brutalism** interface styled with locally bundled **Bricolage Grotesque** typography.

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

- **Native Android, Not a Web Wrapper:** Every workflow executes natively on Android using `PdfRenderer`, `Bitmap`/`Canvas`, CameraX, ExifInterface, iTextG, and SpongyCastle. Nothing runs in a WebView or requires a browser or backend API.
- **17 Implemented Offline Tools:** Covers document scanning, format conversion, page organization, AES-256 encryption/decryption, digital signatures, watermarks, page numbering, and freehand PDF annotations.
- **Zero External Services:** No analytics, crash reporters, ad SDKs, remote font downloads, cloud sync, or authentication backends exist anywhere in the codebase.
- **Candy Brutalism Design System:** High-contrast `2dp` `#0D0D0D` ink borders, hard-offset shadows, pastel candy accents, responsive phone/tablet navigation (`BottomNavBar` under `600dp`, `NavigationRail` at `600dp+`), and locally bundled static **Bricolage Grotesque** font weights.

### Related Repository Documentation

| Document | Purpose |
| :--- | :--- |
| [AGENTS.md](AGENTS.md) | Contributor and AI agent coding standards, privacy constraints, and testing rules |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Historical system architecture overview |
| [DESIGN.md](DESIGN.md) | Neobrutalist / Candy Brutalism design language and accessibility guidelines |
| [PRODUCT.md](PRODUCT.md) | Product vision, target personas, and strategic opportunities |
| [REPORT.md](REPORT.md) | Historical security cleanup report |
| [release-audit/POST_REMEDIATION_VERIFICATION.md](release-audit/POST_REMEDIATION_VERIFICATION.md) | Independent verification audit documenting test status, compliance obligations, and known defects |

---

## 2. Key Features and Capabilities

- **Multi-Stage Offline PDF Scanner:** Live CameraX viewfinder with real-time Sobel document boundary detection, optional hands-free stability auto-capture (without blocking manual capture), 4-corner projective perspective unwarping, EXIF orientation correction, enhancement presets + manual sliders, multi-page review with PDF/image import mixing, freehand ink annotations, fixed-A4 PDF or JPG/PNG/ZIP export, and native Android Share Sheet integration.
- **Complete PDF Conversion Suite:** PDF to PNG (ZIP), Images to PDF, PDF to Word (`.docx` text extraction), PDF to Text (`.txt` / clipboard), and Text to PDF.
- **PDF Organization & Optimization:** Merge multiple PDFs, split by page range, visually rearrange pages, delete selected pages, and apply object-stream compression.
- **Security & Signing:** On-device 256-bit AES PDF encryption (`Protect PDF`), local password removal (`Unlock PDF`), and drawn, typed, or image-based PDF signing (`Sign PDF`).
- **Editing & Stamping:** Interactive per-page freehand drawing and floating text notes (`Edit PDF`), sequential page numbering (`Add Page Numbers`), and text/image watermarking for images (`Add Watermark`).
- **4-Tab App Shell:** **Home** (quick-access grid, featured PDF Scanner card, and tool preview), **Tools** (searchable and filterable 17-tool directory), **Files** (ephemeral in-memory SAF file inspector), and **Settings** (privacy summary, scratch cache inspector/cleaner, and version details).

---

## 3. Feature-by-Feature Reference

All 17 tools below are registered in `FlippToolCatalog.kt` and routed in `MainActivity.kt`.

### Convert (6 Tools)

| Tool | Screen Key & Composable | Input | Controls & Processing | Output |
| :--- | :--- | :--- | :--- | :--- |
| **PDF Scanner** | `pdf_scanner` (`PdfScannerScreen`) | Device camera (CameraX) and/or SAF multi-import (`PDF`, `JPG`, `PNG`, `WEBP`) | Real-time Sobel edge detection (`DocumentEdgeDetector`), optional hands-free stability capture, flash (`Off`/`Auto`/`On`), 4-corner projective homography unwarping (`PerspectiveTransformer`), 90° rotation, EXIF correction, presets (`Original`, `Document`, `Grayscale`, `B&W`), manual sliders (`Brightness`, `Contrast`, `Sharpness`, `Threshold`), multi-page reorder/duplicate/replace/delete, freehand pen/eraser with 40-step undo/redo | Fixed **A4 (`595 × 842 pt`)** `.pdf` (preserving aspect ratio + vector ink), `.jpg`/`.png` single image, or uncompressed `.zip` via SAF or `FileProvider` Share Sheet |
| **PDF to Images** | `pdf_png` (`PdfToPngScreen`) | Single `.pdf` via SAF | Native `PdfRenderer` rasterization at `1x`, `2x`, or `3x` scale; packaged with `Deflater.NO_COMPRESSION` | `.zip` archive of page PNGs |
| **Images to PDF** | `image_pdf` (`ImagesToPdfScreen`) | Multiple images via SAF (`OpenMultipleDocuments`) | Reorderable image queue with `A4`, `Letter`, or `Auto` page sizing via iTextG | `.pdf` |
| **PDF to Word** | `pdf_word` (`PdfToWordScreen`) | Single `.pdf` via SAF | Extracts embedded digital text via `PdfTextExtractor` and builds an offline OOXML ZIP (`[Content_Types].xml`, `_rels/.rels`, `word/document.xml`) | `.docx` (text paragraphs only; no OCR or layout reconstruction) |
| **PDF to Text** | `pdf_text` (`PdfToTextScreen`) | Single `.pdf` via SAF | Extracts selectable embedded text page-by-page with live preview and clipboard copy; writes directly to SAF with zero temp files | Clipboard text or `.txt` |
| **Text to PDF** | `text_pdf` (`TextToPdfScreen`) | Typed or pasted text | Configurable page size (`A4`, `Letter`), margins (`Small`, `Normal`, `Large`), font size (`8pt`–`24pt`), and alignment (`Left`, `Center`, `Right`, `Justified`) | `.pdf` |

### Organize (5 Tools)

| Tool | Screen Key & Composable | Input | Controls & Processing | Output |
| :--- | :--- | :--- | :--- | :--- |
| **Compress PDF** | `compress_pdf` (`CompressPdfScreen`) | Single `.pdf` via SAF | Applies iTextG full object-stream compression (`PdfStamper.setFullCompression()`, `compressionLevel = 9`) and displays before/after file sizes | `.pdf` |
| **Merge PDFs** | `merge_pdf` (`MergePdfScreen`) | Multiple `.pdf` files (`OpenMultipleDocuments`) | Sequential page merging via `PdfCopy` with explicit `freeReader()` memory release | `.pdf` |
| **Split PDF** | `split_pdf` (`SplitPdfScreen`) | Single `.pdf` via SAF | Inclusive `startPage..endPage` extraction validated against document page count via `PdfCopy` | `.pdf` |
| **Rearrange PDF** | `rearrange_pdf` (`RearrangePdfScreen`) | Single `.pdf` via SAF | Visual thumbnail grid for reordering pages before export via `PdfUtils.reorderPdfPages` | `.pdf` |
| **Delete Pages** | `delete_pdf` (`DeletePdfPagesScreen`) | Single `.pdf` via SAF | Visual thumbnail selection to exclude unwanted pages via `PdfUtils.deletePdfPages` | `.pdf` |

### Security (3 Tools)

| Tool | Screen Key & Composable | Input | Controls & Processing | Output |
| :--- | :--- | :--- | :--- | :--- |
| **Protect PDF** | `protect_pdf` (`ProtectPdfScreen`) | Single `.pdf` via SAF | Encrypts with user password using 256-bit AES (`PdfWriter.ENCRYPTION_AES_256`) backed by SpongyCastle (`scprov-jdk15on`, `scpkix-jdk15on`) | Encrypted `.pdf` |
| **Unlock PDF** | `unlock_pdf` (`UnlockPdfScreen`) | Password-protected `.pdf` via SAF | Local decryption with user-supplied password via `PdfUtils.unlockPdf` | Unencrypted `.pdf` |
| **Sign PDF** | `sign_pdf` (`SignPdfScreen`) | Single `.pdf` (+ optional signature image via SAF) | Draw freehand signature, type italic-serif signature, or import a signature image; select target page and stamp overlay via `PdfUtils.signPdf` | Signed `.pdf` |

### Edit (3 Tools)

| Tool | Screen Key & Composable | Input | Controls & Processing | Output |
| :--- | :--- | :--- | :--- | :--- |
| **Edit PDF** | `edit_pdf` (`EditPdfScreen`) | Single `.pdf` via SAF | Per-page Compose `Canvas` overlay using normalized `PageViewport` coordinates and Activity-scoped `EditPdfAnnotationViewModel`; freehand pen (4 colors) and floating text notes exported as vector overlays via `PdfUtils.stampAnnotationsOnPdfPages` | Annotated `.pdf` |
| **Add Page Numbers** | `add_page_num` (`AddPageNumScreen`) | Single `.pdf` via SAF | Stamps sequential Helvetica Bold page numbers across 6 anchor positions (`Top`/`Bottom` × `Left`/`Center`/`Right`) with custom starting number | Numbered `.pdf` |
| **Add Watermark** | `add_watermark` (`AddWatermarkScreen`) | Single image (`image/*`) + optional watermark image via SAF | Text watermark (content, 4 colors, size, opacity, rotation) or image watermark (bounds-downsampled + single-pass `Matrix` transform) across 7 anchor positions via `ImageUtils.addWatermark` | Watermarked image (`.jpg` / `.png`) |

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
| **Language** | Kotlin `2.2.10` | Application logic, Compose UI, coroutines, image/geometry processing |
| **UI Framework** | Jetpack Compose (BOM `2024.09.00`) + Material 3 | Declarative UI, Canvas overlays, adaptive layouts |
| **Android Gradle Plugin** | `9.1.1` | Android compilation, R8 minification, APK/AAB packaging |
| **Gradle Wrapper** | `9.3.1` | Reproducible local and CI builds |
| **Android SDK Targets** | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1` | Android 8.0 Oreo through Android 16 support |
| **Bytecode Target** | Java 11 (`sourceCompatibility` / `targetCompatibility`) | Built with JDK 17+ (CI uses Temurin JDK 17) |
| **Typography** | Locally bundled static **Bricolage Grotesque** (`.ttf` in `res/font/`) | Zero-network custom typography across Light through ExtraBold weights |

### Runtime Dependencies

| Library | Version | Responsibility |
| :--- | :--- | :--- |
| `androidx.activity:activity-compose` | `1.10.1` | Single-activity Compose host, `enableEdgeToEdge`, SAF `ActivityResultContracts`, `BackHandler` |
| `androidx.lifecycle:lifecycle-runtime-ktx` / `runtime-compose` / `viewmodel-compose` | `2.8.7` | Lifecycle-aware state collection and `ViewModel` scoping (`PdfScannerViewModel`, `EditPdfAnnotationViewModel`) |
| `androidx.core:core-ktx` | `1.18.0` | `FileProvider`, `IntentCompat`, and AndroidX KTX extensions |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` / `core` | `1.10.2` | Off-main-thread file I/O, PDF processing, and bitmap rendering (`Dispatchers.IO` / `Dispatchers.Default`) |
| `com.itextpdf:itextg` | `5.5.10` | PDF creation, merging, splitting, reordering, page deletion, page numbering, text extraction, object-stream compression, vector annotation stamping, and AES-256 encryption |
| `com.madgag:scprov-jdk15on` & `scpkix-jdk15on` | `1.47.0.2` | SpongyCastle JCE/PKIX crypto providers required by iTextG for AES-256 PDF protection and decryption |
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
        PDF[PdfUtils<br/>iTextG + SpongyCastle + PdfRenderer]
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
│   └── workflows/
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
│       │   │   ├── MainActivity.kt          # Entry point, adaptive shell, 17-tool router
│       │   │   ├── PdfUtils.kt              # Core iTextG + PdfRenderer PDF engine
│       │   │   ├── ImageUtils.kt            # Canvas/Matrix image watermarking engine
│       │   │   ├── FileUtils.kt             # SAF filename and file-size helpers
│       │   │   ├── ScratchFileManager.kt    # Confined temp file lifecycle & cleanup
│       │   │   ├── ScratchArtifactState.kt  # Compose DisposableEffect scratch holder
│       │   │   ├── EditPdfAnnotationGeometry.kt  # PageViewport & PDF coordinate transforms
│       │   │   ├── EditPdfAnnotationViewModel.kt # Activity-scoped Edit PDF state
│       │   │   ├── UiComponents.kt          # Reusable tool scaffold & brutalist controls
│       │   │   ├── AppLogger.kt             # Privacy-safe logging wrapper
│       │   │   ├── scanner/
│       │   │   │   ├── ScannerModels.kt
│       │   │   │   ├── DocumentEdgeDetector.kt
│       │   │   │   ├── PerspectiveTransformer.kt
│       │   │   │   ├── DocumentImageProcessor.kt
│       │   │   │   ├── ScannerPdfEngine.kt
│       │   │   │   ├── ScannerShareHelper.kt
│       │   │   │   ├── PdfScannerViewModel.kt
│       │   │   │   └── ui/                  # Camera, Edit, Review, Annotate, Export, Root screen
│       │   │   ├── screens/                 # 16 tool screens, HomeShellScreens, ToolsFilesSettingsScreens, FlippToolCatalog
│       │   │   └── ui/
│       │   │       ├── components/          # CandyComponents.kt, CandyIcons.kt
│       │   │       └── theme/               # Color.kt, DesignTokens.kt, Theme.kt, Type.kt
│       │   └── res/
│       │       ├── font/                    # Locally bundled Bricolage Grotesque static .ttf weights
│       │       ├── values/                  # strings.xml, themes.xml
│       │       └── xml/                     # file_paths.xml, backup_rules.xml, data_extraction_rules.xml
│       ├── test/java/com/example/           # 28 unit, Robolectric, Compose UI, & Roborazzi test suites (171 tests)
│       └── androidTest/java/com/example/    # Instrumented test scaffold
├── store-assets/                            # Play Store icon (512px), feature graphic (1024x500), copy, static privacy-policy.html
├── release-audit/                           # Remediation and post-remediation verification reports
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
git clone <repository-url>
cd Flipp
```

Open the repository root in **Android Studio**, allow Gradle sync to complete, and run the `app` configuration on an emulator or physical Android device.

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

Flipp includes **28 test classes (171 tests)** covering PDF encryption/decryption, merging/splitting/numbering/extraction, image watermarking, annotation geometry, scratch-file confinement and symlink safety, edge detection, homography unwarping, image enhancements, fixed-A4 PDF scanner export, manifest security, accessibility semantics, and Compose UI workflows:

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
- **Reader Eviction & Fast ZIP Packaging:** `PdfUtils.mergePdfs` frees each imported `PdfReader` via `copy.freeReader(reader)`. PNG ZIP exports (`PdfUtils.convertPdfToPngZip`, `ScannerPdfEngine`) use `Deflater.NO_COMPRESSION` because PNG streams are already DEFLATE-compressed.
- **Non-Blocking UI:** Heavy PDF I/O, perspective unwarping, and image enhancement execute on `Dispatchers.IO` / `Dispatchers.Default`, keeping the Compose UI thread responsive.
- **Safe Logging:** `AppLogger` wraps Android logging and repository policy prohibits logging file contents, passwords, or user file paths.

---

## 14. Deployment and Release Pipeline

Automated releases are configured in [`.github/workflows/release.yml`](.github/workflows/release.yml) using GitHub Actions.

### Release Trigger

Push a semantic version tag matching `vX.Y.Z`:

```bash
git tag v1.0.1
git push origin v1.0.1
```

### Required GitHub Repository Secrets

- `KEYSTORE_BASE64` — Base64-encoded upload keystore (`my-upload-key.jks`, key alias `upload`)
- `STORE_PASSWORD` — Keystore password
- `KEY_PASSWORD` — Upload key password

### Automated Pipeline Steps

1. Checks out source and configures Eclipse Temurin JDK 17 with Gradle caching.
2. Decodes `KEYSTORE_BASE64` to `my-upload-key.jks`.
3. Runs `./gradlew testDebugUnitTest`.
4. Validates `vX.Y.Z` tag format, computes `versionCode = MAJOR * 10000 + MINOR * 100 + PATCH`, and verifies the derived `versionCode` is strictly greater than all existing remote `v*` tags.
5. Builds signed `app-release.apk` and `app-release.aab` via `./gradlew assembleRelease bundleRelease -PversionCode=... -PversionName=...`.
6. Verifies both output files exist and are non-empty, copies them to `Flipp-vX.Y.Z.apk` and `Flipp-vX.Y.Z.aab`, uploads build artifacts, rechecks tag ordering, and publishes a GitHub Release with auto-generated notes.

---

## 15. Security Considerations

- **No Network Attack Surface:** With zero internet permissions and zero networking libraries, Flipp cannot exfiltrate user documents over the network.
- **AES-256 Encryption:** `Protect PDF` uses `PdfWriter.ENCRYPTION_AES_256` via iTextG and SpongyCastle (`1.47.0.2`).
- **Path Traversal & Symlink Defense:** `ScratchFileManager` validates filename prefixes/suffixes against strict regex allowlists, verifies canonical parent directory containment (`validateChildPath`), and detects/unlinks symbolic links via `Files.isSymbolicLink` without traversing targets.
- **Zero Suppressed Crypto Warnings in R8:** `app/proguard-rules.pro` does not suppress missing-class warnings for `org.spongycastle` or `com.itextpdf`.
- **Important Security Caveat:** `scprov-jdk15on` / `scpkix-jdk15on` `1.47.0.2` and `itextg:5.5.10` are legacy Java libraries no longer receiving upstream security patches. While offline execution eliminates remote network exploitation, untrusted or deliberately malformed local PDFs are parsed by legacy ASN.1/PDF parser code.

---

## 16. Limitations and Known Issues

Based on direct code inspection and [`release-audit/POST_REMEDIATION_VERIFICATION.md`](release-audit/POST_REMEDIATION_VERIFICATION.md):

1. **No Optical Character Recognition (OCR):** `PDF to Text`, `PDF to Word`, and `PDF Scanner` do not include OCR. Text extraction works only on PDFs containing embedded digital text streams.
2. **Edit PDF Is Overlay-Only (+ Known Defects):** `Edit PDF` adds new freehand strokes and floating text notes on top of pages; it cannot detect or inline-edit existing PDF text. Two known defects remain in `EditPdfScreen` / `PdfUtils.drawPdfText`:
   - Exported text annotations use an unrotated text matrix (`setTextMatrix(x, y)`), causing text on pages with `/Rotate` 90°/180°/270° to render rotated.
   - The text-note drag `pointerInput` keys on `currentTextAnnotation.position`, interrupting continuous dragging.
3. **Compress PDF Compression Scope:** `PdfUtils.compressPdf` applies iTextG level-9 object-stream compression regardless of the selected UI preset (it does not perform lossy image downsampling) and sets global static `PdfReader.unethicalreading = true`.
4. **PDF to Word Scope:** Generates a clean paragraph-only `.docx` from extracted text; tables, multi-column layouts, embedded images, and custom fonts are not reconstructed.
5. **Add Watermark Input Scope:** `AddWatermarkScreen` currently operates on image files (`image/*`); although `PdfUtils.addWatermarkToPdf` exists in the engine, it is not yet wired to the UI screen.
6. **Scratch Artifact Persistence Across Configuration Changes:** On the 15 `ScratchArtifactState`-backed tool screens (outside `PdfScannerScreen`, which uses a `ViewModel`), rotating the device on the Completed screen or tapping Download a second time clears the temporary artifact while `stage` stays on Completed, which can produce a 0-byte SAF export if tapped again.
7. **On-Device Memory Bounds:** Processing very large documents (hundreds of high-DPI pages or many 50MP+ photos) is bounded by device RAM.
8. **Play Store Submission Gaps:** `store-assets/` contains a verified 512×512 icon, 1024×500 feature graphic, listing copy, and static `privacy-policy.html`, but lacks genuine Android phone screenshots and a publicly hosted HTTPS Privacy Policy URL.
9. **Physical Device Verification:** CI runs JVM/Robolectric tests only; on-device verification of CameraX, R8 release builds on ART, and OEM SAF providers must be performed manually on physical devices or emulators.

---

## 17. Roadmap

Supported by [`PRODUCT.md`](PRODUCT.md) and [`release-audit/POST_REMEDIATION_VERIFICATION.md`](release-audit/POST_REMEDIATION_VERIFICATION.md), planned or candidate future improvements include:

- **Remediation of Audited Defects:** Fixing rotated-page text annotation export, continuous text-note dragging, `ScratchArtifactState` rotation/re-download handling, and `ProtectPdfScreen`/`UnlockPdfScreen` validation UX.
- **PDF Engine Modernization:** Evaluating migration from AGPLv3 `itextg:5.5.10` + legacy SpongyCastle `1.47.0.2` to a permissively licensed, actively maintained PDF and crypto stack.
- **Lossy Image Recompression in Compress PDF:** Differentiating `RECOMMENDED` vs. `MAXIMUM` presets with real image downsampling/recompression.
- **PDF Watermarking UI Support:** Exposing `PdfUtils.addWatermarkToPdf` in `AddWatermarkScreen` alongside image watermarking.
- **Offline On-Device OCR (Future):** Optional local text recognition for scanned documents without cloud uploads.
- **Tool Chaining (Future):** Passing outputs directly between Flipp utilities without intermediate user save/re-pick steps.

---

## 18. Contributing Guidelines

Please read [AGENTS.md](AGENTS.md) before opening a pull request. Core contributor requirements:

1. **Preserve Offline Privacy:** Never add `android.permission.INTERNET`, analytics, telemetry, or network libraries (`Retrofit`, `OkHttp`, `Ktor`).
2. **Use the Version Catalog:** Declare all library and plugin versions in `gradle/libs.versions.toml` rather than hardcoding version strings in `app/build.gradle.kts`.
3. **Manage Resources Safely:** Wrap streams, `ParcelFileDescriptor`, `PdfRenderer`, `PdfReader`, and `PdfStamper` in `.use { ... }` or `try`/`finally` blocks, and route temporary files through `ScratchFileManager`.
4. **Maintain WCAG 2.1 AA Accessibility:** Ensure all interactive controls meet a `48dp × 48dp` minimum touch target, provide meaningful `contentDescription` strings, and use `Modifier.selectable` with `Role.RadioButton` for option grids.
5. **Test Every Change:** Add or update unit/Robolectric/Compose tests under `app/src/test/java/com/example/` and confirm `./gradlew testDebugUnitTest` passes cleanly.
6. **Commit Hygiene:** Use Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`) and never commit keystores, `local.properties`, or build outputs.

---

## 19. License and Acknowledgements

### Project License

No root `LICENSE` file is currently present in this repository. Before public or store distribution, add an explicit project license compatible with all bundled dependencies.

### Third-Party Dependency Licensing Notice

Flipp bundles the following notable open-source libraries:

- **iTextG (`com.itextpdf:itextg:5.5.10`):** Licensed under **GNU AGPLv3** (strong copyleft). Distributing compiled builds containing iTextG requires full AGPLv3 compliance or an appropriate commercial license.
- **SpongyCastle (`com.madgag:scprov-jdk15on`, `scpkix-jdk15on` `1.47.0.2`):** MIT-style (Bouncy Castle) license.
- **AndroidX, Jetpack Compose, Material 3, CameraX, ExifInterface, Kotlin Coroutines:** Apache License 2.0.
- **Bricolage Grotesque Font:** Bundled locally as static `.ttf` files (SIL Open Font License 1.1).
