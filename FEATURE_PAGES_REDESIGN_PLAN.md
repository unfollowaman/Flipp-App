# FEATURE_PAGES_REDESIGN_PLAN.md — Flipp Android Master Redesign Implementation Plan

> **Project:** Flipp Android (`com.aistudio.flipp.zkxqpv` / `com.example`)  
> **Foundational Design System:** **Flipp — Candy Brutalism** (`flipp_candy_brutalism_design_system.md`)  
> **Scope:** Entire Flipp Android Application (Global Theme, Tokens, Primitives, App Shell, Home, Privacy, and all 16 PDF/Image Tool Screens)  
> **Last Updated:** December 5, 2026  
> **Implementation Status:** **IMPLEMENTED — Phase 0 (Design System, Bundled Fonts, Light/Dark Theme, Edge-to-Edge), Phase 1 (Candy Brutalism Primitives & Offline Icons), Phase 2 (4-Tab Adaptive Shell, Home, Tools, Files, Settings), and Shared Tool UI Migration Complete**

---

## 0. Governance, Constraints & Reference Document Registry

### Strict Planning Rules
1. **No Implementation Until Approved:** Source code, Gradle dependencies, fonts, components, and screens must remain untouched until all reference documents are incorporated and the completed plan receives explicit user approval.
2. **One Living Plan:** Every subsequent reference document will be studied, cross-checked for dependencies/overlaps/conflicts, and merged into this single master plan while preserving prior decisions unless explicitly superseded.
3. **Core App Tenets Preserved:** Flipp remains a **100% offline, privacy-first Android app** with zero `INTERNET` permission, zero network font downloads (all fonts bundled locally as `.ttf` in `app/src/main/res/font/`), Storage Access Framework (SAF) file I/O, and `ScratchFileManager`-managed temporary artifacts.
4. **No Speculative Assumptions:** Pending component sticker sheets and screen-specific designs are tracked explicitly as open dependencies below and will not be invented ahead of reference uploads.

### Incorporated Reference Documents

| # | Document | Role | Status | Supersedes / Deltas vs. Prior Codebase |
| :- | :--- | :--- | :--- | :--- |
| **1** | `flipp_candy_brutalism_design_system.md` (`public/assets/aistudio/flipp_candy_brutalism_design_system_7aa4208a.md`) | Foundational App-Wide Visual Design System | **Incorporated** | Replaces legacy Neobrutalism (`#0D0D0D`, `#FFFFFF`, `BricolageGrotesque`, light-only theme, `4dp` spring press) with **Candy Brutalism** (warm cream `#FAF8F2` / warm dark `#161511`, Light + Dark M3 color schemes, Plus Jakarta Sans / Rubik / Red Hat Mono, `2dp–2.5dp` ink borders, `3dp/4dp` solid & pink hard-offset shadows, `2dp` / `100ms` keycap press snap). |
| **2** | `a._home_quick_actions_tools_fc7a864f.html` (`public/assets/aistudio/a._home_quick_actions_tools_fc7a864f.html`) | Home Screen UI & Root App Shell / Bottom Navigation Spec | **Incorporated** | Replaces the legacy `TopNavbar` + 16-card 2-column grid + "How It Works" + "Zero-Risk Guarantee" Home screen with a 4-tab persistent Bottom Navigation shell (`Home`, `Tools`, `Files`, `Settings`), sticky top header (`Menu`, `Flipp` wordmark, `Search`, `Pro` pill), 12-col Hero with custom Candy Brutalism PDF vector illustration, 2×2 Candy Quick-Access grid, 4×2 All Tools preview grid with pink offset shadows + `View All` pill, and `candy-lavender` Privacy Guarantee banner. |

### Pending Reference Documents (Not Yet Supplied)
- **Canonical Component Sticker Sheets (explicitly referenced in Document #1):**
  - `@components/badge.html` (`badge-numeric`, `badge-dot`)
  - `@components/button.html` (`button-primary`, `button-icon`, `button-with-icon`)
  - `@components/card.html` (`card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`)
  - `@components/chip.html` (`chip-action`, `chip-input`, `chip-with-icon`)
  - `@components/input-field.html` (`input-field-text`, `input-field-icon`)
- **Top-Level Shell & Shared Flow Specifications (referenced via links in Document #2):**
  - **Tools Directory & Search** (`FlippTools`) — full 16-tool catalog and search view
  - **Files** (`FlippFiles`) — Files tab destination
  - **Settings** (`FlippSettings`) — Settings & Privacy destination
  - **Shared File Selection** (`FlippFileSelection`) — unified file-picking flow referenced by multiple tool tiles
- **Individual Tool Screen Specifications:** Compress (`FlippToolCompress`), Merge (`FlippToolMerge`), and the remaining 14 tool screens (to be merged incrementally as provided).

---

## 1. Foundational Design System: Flipp — Candy Brutalism (App-Wide Requirement)

This design system governs **every screen, dialog, sheet, control, and surface across the entire Flipp Android application**—not just the Home screen.

### 1.1. Visual Philosophy
- **Candy Brutalism:** Tactile, high-contrast, utility-first visual language pairing warm cream neutral surfaces (light) or warm ink-charcoal surfaces (dark) with vibrant, solid candy fills, crisp `2dp–2.5dp` borders, and chunky hard-offset solid shadows.
- **Strict Prohibitions:** Zero soft ambient drop shadows, zero blur, zero glassmorphism, zero gradients, and zero decorative clutter. Prioritizes immediate one-tap PDF actions and WCAG AA+ readability.

### 1.2. Complete Color Token Architecture (Light & Dark Themes)

> **Architectural Change (Supersedes Prior Light-Only Constraint):** The Candy Brutalism design system formally requires **both Light and Dark theme support**. Theme tokens must be centralized in `app/src/main/java/com/example/ui/theme/Color.kt` and `Theme.kt` (exposed via Material 3 `ColorScheme` plus a typed `LocalFlippColors` `CompositionLocal` for semantic Candy Solids, Ink, Shadow Pink, Success, and Warning tokens). Hardcoded hex colors in composables are prohibited.

#### Brand, Candy Solid & Semantic Status Tokens (Theme-Shared)
| Token | Hex | Paired On-Color | Primary Usage |
| :--- | :--- | :--- | :--- |
| `ink` | `#111111` | — | Structural ink borders (light), primary typography (light), hard shadows |
| `shadow-pink` | `#FF4D94` | — | Signature `3dp × 3dp` pink offset shadow accent on secondary tool grid tiles |
| `candy-yellow` | `#FFE01B` | `#111111` (`on-candy-yellow`) | Primary CTA, active bottom-nav pill, Pro badge, Compress PDF highlight |
| `candy-pink` | `#FF7DB1` | `#111111` (`on-candy-pink`) | Secondary candy solid fill, quick-action cards, tool icon badges |
| `candy-blue` | `#85C7F2` | `#111111` (`on-candy-blue`) | Tertiary candy solid fill, tool icon badges, privacy accents |
| `candy-mint` | `#6BE689` | `#111111` (`on-candy-mint`) | Privacy banners, completion accents, tool icon badges |
| `candy-lavender` | `#D9BFFF` | `#111111` (`on-candy-lavender`) | Candy solid fill for action cards / tool badges |
| `candy-cyan` | `#9BEBF5` | `#111111` (`on-candy-cyan`) | Candy solid fill for action cards / tool badges |
| `candy-coral` | `#FF6B6B` | `#111111` (`on-candy-coral`) | Destructive / alert candy fill, tool icon badges |
| `success` | `#128047` | `#FFFFFF` (`on-success`) | Positive completion states & savings indicators |
| `warning` | `#B45309` | `#FFFFFF` (`on-warning`) | Caution & non-fatal warnings |

#### Material 3 Light & Dark Color Schemes
| Role | Light Theme | Dark Theme |
| :--- | :--- | :--- |
| `primary` / `on-primary` | `#FFE01B` / `#111111` | `#FFE01B` / `#111111` |
| `primary-container` / `on-primary-container` | `#FFF1B6` / `#111111` | `#383000` / `#FFE01B` |
| `secondary` / `on-secondary` | `#FF7DB1` / `#111111` | `#FF7DB1` / `#111111` |
| `secondary-container` / `on-secondary-container` | `#FFD9E8` / `#111111` | `#4D172E` / `#FFD9E8` |
| `tertiary` / `on-tertiary` | `#85C7F2` / `#111111` | `#85C7F2` / `#111111` |
| `error` / `on-error` | `#D92D20` / `#FFFFFF` | `#FFB4AB` / `#690005` |
| `error-container` / `on-error-container` | `#FFDAD6` / `#93000A` | `#93000A` / `#FFDAD6` |
| `background` / `on-background` | `#FAF8F2` / `#111111` | `#161511` / `#FAF8F2` |
| `surface` / `on-surface` | `#FAF8F2` / `#111111` | `#161511` / `#FAF8F2` |
| `surface-container-lowest` | `#FFFFFF` | `#1F1D18` |
| `surface-container-low` | `#F5F1E6` | `#26241D` |
| `surface-container` | `#EFE9D8` | `#2E2B23` |
| `surface-container-high` | `#E6DFCB` | `#38352B` |
| `on-surface-variant` | `#4A463B` | `#CEC6B4` |
| `outline` / `outline-variant` | `#111111` / `#C9C2B0` | `#FAF8F2` / `#4C4739` |
| `shadow` | `#111111` | `#000000` |

### 1.3. Typography System (3 Bundled Offline Font Families)

Replaces the legacy `BricolageGrotesque` font family in `app/src/main/java/com/example/ui/theme/Type.kt` with **three locally bundled `.ttf` font families** (zero network font loading to preserve offline privacy):
1. **Plus Jakarta Sans** (`700` Bold, `800` ExtraBold) — Expressive Candy Brutalism headlines, titles, and prominent action labels.
2. **Rubik** (`400` Regular, `600` SemiBold) — High-legibility body copy, descriptions, and compact micro-labels.
3. **Red Hat Mono** (`500` Medium) — File sizes, page counts, storage paths, and `tabular-nums` (`fontFeatureSettings = "tnum"`) numeric state metrics.

| Style Token | Font Family | Size | Weight | Line Height | Letter Spacing |
| :--- | :--- | :---: | :---: | :---: | :---: |
| `display-lg` | Plus Jakarta Sans | `36sp` | `800` (ExtraBold) | `40sp` | `-0.75sp` |
| `display-lg-mobile` | Plus Jakarta Sans | `30sp` | `800` (ExtraBold) | `34sp` | `-0.5sp` |
| `headline-lg` | Plus Jakarta Sans | `24sp` | `800` (ExtraBold) | `30sp` | `-0.35sp` |
| `headline-md` | Plus Jakarta Sans | `20sp` | `800` (ExtraBold) | `26sp` | `-0.25sp` |
| `title-lg` | Plus Jakarta Sans | `17sp` | `700` (Bold) | `22sp` | `-0.1sp` |
| `title-md` | Plus Jakarta Sans | `15sp` | `700` (Bold) | `20sp` | `0sp` |
| `body-lg` | Rubik | `15sp` | `400` (Regular) | `22sp` | `0sp` |
| `body-md` | Rubik | `13sp` | `400` (Regular) | `18sp` | `0sp` |
| `label-lg` | Plus Jakarta Sans | `14sp` | `700` (Bold) | `18sp` | `0sp` |
| `label-md` | Plus Jakarta Sans | `12sp` | `700` (Bold) | `16sp` | `+0.1sp` |
| `label-sm` | Rubik | `11sp` | `600` (SemiBold) | `14sp` | `+0.2sp` |
| `mono-sm` | Red Hat Mono | `12sp` | `500` (Medium) | `16sp` | `0sp` |

*Note:* Numeric state feedback (e.g., `14.2 MB → 2.8 MB`, page counters, compression ratios) must apply `fontFeatureSettings = "tnum"` (`tabular-nums`) and `mono-sm` where appropriate to prevent layout jitter during progress updates.

### 1.4. Layout, Spacing, Adaptive Scaling & Edge-to-Edge Requirements
- **Responsive Baselines:** Designed for `390dp` compact Android smartphones, scaling smoothly to `600dp+` medium/tablet grids (adaptive grid columns, width constraints, and canonical layouts where appropriate).
- **8dp Base Grid (4dp Half-Step):**
  - `gutter-xs`: `4dp`
  - `gutter-sm`: `8dp`
  - `gutter-md`: `12dp`
  - `gutter-lg`: `16dp`
  - `gutter-xl`: `24dp`
  - `section`: `28dp`
  - `page-margin`: `16dp` (horizontal screen gutters)
- **Touch Targets:** Strict **`48dp × 48dp` minimum** for every interactive element across the entire app (explicitly remediating existing `36dp`–`40dp` icon buttons in headers and toolbars).
- **Edge-to-Edge & System Bar Awareness:**
  - `MainActivity` must configure `enableEdgeToEdge(...)` dynamically aligned to the active Light or Dark theme (`SystemBarStyle.light(...)` vs. `SystemBarStyle.dark(...)`), ensuring crisp dark status/navigation icons on `#FAF8F2` light surfaces and light icons on `#161511` dark surfaces across Android 8–16 (API 26–36), gesture navigation, and 3-button navigation.
  - All top bars, bottom navigation bars, modals/sheets, and scrollable surfaces must respect `WindowInsets` (`statusBarsPadding`, `navigationBarsPadding`, `imePadding`, `displayCutoutPadding`).

### 1.5. Borders, Shapes & Hard-Offset Elevation System
- **Structural Borders:** Uniform solid `2dp` borders across all UI chrome (buttons, cards, badges, headers, bottom navigation, confirmed in Document #2 `border-2`) and `2.5dp` strokes in structural illustrations / heavy accents, using theme `outline` (`#111111` in Light, `#FAF8F2` in Dark).
- **Hard-Offset Solid Shadows (Zero Blur / Zero Ambient Elevation):**
  - `cb-shadow-sm` (compact buttons, active nav pill, badges): `3dp` right, `3dp` down, `0dp` blur (`shadow` token `#111111` light / `#000000` dark).
  - `cb-shadow-md` (primary quick-action cards & privacy banners): `4dp` right, `4dp` down, `0dp` blur (`shadow` token).
  - `cb-shadow-pink` (secondary tool grid tiles, `View All` pill, bottom navigation container): `3dp` right, `3dp` down, `0dp` blur using `shadow-pink` (`#FF4D94`).
- **Corner Radius Tokens (`FlippShapes`):**
  - `sm`: `8dp` (inline highlight pill `"One App."`)
  - `DEFAULT`: `12dp` (icon badges)
  - `md`: `16dp` (action cards, tool tiles, square icon buttons)
  - `lg`: `20dp` (banners & modals)
  - `xl`: `24dp` (bottom navigation top corners `rounded-t-xl`)
  - `full`: `9999dp` / `CircleShape` (Pro pill, `View All` pill, category chips, active bottom-nav indicator)

### 1.6. Motion & Micro-Interaction Specifications
Interactions mimic a mechanical, spring-loaded keycap:
- **`press-snap` (`cb-press`):** On press, interactive cards/buttons translate `+2dp` X and `+2dp` Y while collapsing their hard-offset shadow to `1dp 1dp 0` (`box-shadow: 1px 1px 0 #111111` confirmed in Document #2); snap duration **`100ms`**, delay `0ms`, easing **`CubicBezierEasing(0.2f, 0f, 0f, 1f)`** (replaces legacy `4dp` spring animation in `BrutalistShadowBox`).
- **`sheet-enter`:** Bottom sheets / modal transitions enter in **`240ms`**, delay `0ms`, easing **`CubicBezierEasing(0.2f, 0f, 0f, 1f)`**.
- **`sheet-exit`:** Bottom sheets / modal transitions exit in **`160ms`**, delay `0ms`, easing **`CubicBezierEasing(0.4f, 0f, 1f, 1f)`**.
- **Haptics:** Maintain tactile haptic feedback on key interactions where appropriate.

### 1.7. Voice & Content Strategy (App-Wide Copy Standard)
- **Tone:** Direct, reassuring, utility-first. Zero marketing fluff, hype, or buzzwords.
- **Capitalization:**
  - **Title Case** for tool names (`Compress PDF`, `Merge PDFs`, `Add Page Numbers`).
  - **Sentence case** for descriptions and privacy copy (`Your files stay on your device.`).
- **Action Labels:** Always **verb-first** (`Compress PDF`, `Select File`, `Save to Files`, `Share PDF`).
- **State Copy:** Clear, actionable feedback using `tabular-nums` for file sizes and page counts (`14.2 MB → 2.8 MB`).
- **Privacy Accuracy:** Keep all copy aligned with verified behavior (on-device processing, zero `INTERNET` permission, SAF document picker, private cache lifecycle).

---

## 2. Canonical Component Architecture (Pending Sticker Sheet Specs)

The foundational design system defines five canonical component families whose exact HTML/CSS anatomy will be supplied in upcoming reference files. Implementation of each primitive is **gated** on studying its corresponding sticker sheet:

| Component Family | Canonical Reference File (Pending) | Required Variants | Replaces / Refactors in Current Codebase |
| :--- | :--- | :--- | :--- |
| **Badge** | `@components/badge.html` | `badge-numeric`, `badge-dot` | `ToolBadge`, page count & status badges in `UiComponents.kt` |
| **Button** | `@components/button.html` | `button-primary`, `button-icon`, `button-with-icon` | `BrutalistButton`, header `IconButton`s (fixing `<48dp` targets) |
| **Card** | `@components/card.html` | `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2` | `BrutalistShadowBox`, tool cards, `SelectedFileCard`, `CompletedHeroCard`, `ResultsHeroBanner`, `PrivacyCard` |
| **Chip** | `@components/chip.html` | `chip-action`, `chip-input`, `chip-with-icon` | `NeobrutalistPillSelector`, `NeobrutalistPillGroup`, `DocumentSummaryHeader` metadata chips |
| **Input Field** | `@components/input-field.html` | `input-field-text`, `input-field-icon` | `OutlinedTextField` usages across Protect, Unlock, Split, Page Numbers, Watermark, Text-to-PDF, Sign, Edit PDF |

*Shared Foundational Surface Primitives (to also standardize under Candy Brutalism tokens):*
- Hard-offset shadow & keycap press modifier/container (`2dp–2.5dp` border, `3dp`/`4dp` ink or `#FF4D94` pink shadow, `2dp` / `100ms` `press-snap` press translation).
- Bottom sheet / modal motion wrapper (`sheet-enter` `240ms`, `sheet-exit` `160ms`).
- Shared tool workflow scaffolding (DropZone, Stage Progress Bar with `tabular-nums`, Thumbnail Preview Grid, Output Cards, Error Recovery Card) — exact visual structure to be reconciled with incoming screen specs.

---

## 3. Root App Shell & Home Screen Specification (From Document #2)

Reference Document #2 (`a._home_quick_actions_tools_fc7a864f.html`) defines the **App Shell Header**, **Persistent Bottom Navigation**, and complete **Home Screen** layout. All color classes must bind semantically to `MaterialTheme.colorScheme` and `FlippExtendedColors` so both **Light and Dark themes** render faithfully (never hardcoding light-mode hex values). All icons must be bundled offline via Material Icons / local vector drawables (zero external CDN links).

### 3.1. Root App Shell Navigation Chrome
- **Persistent 4-Tab Bottom Navigation Bar** (visible on top-level tab destinations; switches to `NavigationRail` on `600dp+` medium/expanded tablet widths per Document #1):
  - **Container:** Docked bottom bar with `surface-container-lowest` fill, `2dp` `outline` border on top and sides, `24dp` (`xl`) top corner radius, `8dp` internal horizontal/vertical padding, `cb-shadow-pink` (`3dp 3dp 0 #FF4D94`) accent, and Android `navigationBarsPadding()`.
  - **4 Primary Tabs** (`grid-cols-4`, `4dp` gap, each item ≥ `48dp` interactive height):
    1. **Home** — icon `home` (filled when active), label `"Home"` (`label-sm`).
    2. **Tools** — icon `grid_view`, label `"Tools"` (`label-sm`) → opens full Tools catalog & search (`FlippTools`).
    3. **Files** — icon `folder`, label `"Files"` (`label-sm`) → opens Files destination (`FlippFiles`, pending spec).
    4. **Settings** — icon `settings`, label `"Settings"` (`label-sm`) → opens Settings & Privacy destination (`FlippSettings`, pending spec).
  - **Active Indicator:** Pill container (`rounded-full`) with `primary` (`#FFE01B`) fill, `on-primary` (`#111111`) icon + text, `2dp` `outline` border, `cb-shadow-sm` (`3dp`), `6dp` vertical / `8dp` horizontal padding. Inactive tabs render transparently with `on-surface` icon + text.
- **Sticky Top App Shell Header** (`surface` background, `statusBarsPadding()`, horizontal padding `16dp`, top `16dp`, bottom `12dp`, `8dp` gap):
  - **Left Group (`12dp` gap):**
    - Menu icon button (`button-icon-yellow`, `44dp` visual box within a `>= 48dp` Android touch target): `primary` (`#FFE01B`) fill, `on-primary` icon (`menu`), `2dp` `outline` border, `16dp` (`md`) corner radius, `cb-shadow-sm`, `cb-press`, `contentDescription = "Open menu"`.
    - **Flipp Wordmark:** `"Flipp"` in `headline-lg` (`24sp` ExtraBold Plus Jakarta Sans) with a full-width `4dp` `shadow-pink` (`#FF4D94`) rounded underline (`2dp` top margin) paired with a `16dp × 16dp` decorative 3-stroke `#FF4D94` comic spark vector (`-8dp` vertical offset).
  - **Right Group (`8dp` gap):**
    - Search icon button (`button-icon`, `44dp` visual box within `>= 48dp` touch target): `surface-container-lowest` fill, `on-surface` icon (`search`), `2dp` `outline` border, `16dp` radius, `cb-shadow-sm`, `cb-press`, `contentDescription = "Search PDF tools"` → navigates to Tools search (`FlippTools`).
    - Pro pill button (`button-pro-pill`, `44dp` visual height within `>= 48dp` touch target, `12dp` horizontal padding): `primary` (`#FFE01B`) fill, `on-primary` content, `2dp` `outline` border, `rounded-full` pill, `cb-shadow-sm`, `cb-press`, `workspace_premium` icon + `"Pro"` (`label-lg`). *(See Section 6 Conflict #2 regarding no-dead-end policy for `Menu` and `Pro` actions.)*

### 3.2. Home Screen Content Architecture
Scrollable vertical content (`16dp` horizontal gutters, `24dp` (`gutter-xl`) section gap, bottom clearance `96dp` + `navigationBarsPadding()` so content never hides behind the docked Bottom Navigation bar):

1. **Hero Section (`12-column` split — 7 cols copy / 5 cols vector art, `8dp` gap, `4dp` top padding):**
   - **Left Column (`8dp` vertical gap):**
     - Headline (`display-lg-mobile`, `30sp` ExtraBold): `"All Your PDF Tools in "` + inline Candy Yellow highlight badge (`candy-yellow`, `2dp` ink border, `8dp` (`sm`) radius, `8dp` H / `2dp` V padding, `cb-shadow-sm`) reading **`"One App."`**.
     - Subtitle (`body-md`, `13sp` Rubik, `on-surface-variant`): `"Edit, convert, compress and manage PDFs — fast, private and offline."`
   - **Right Column:**
     - Native Android vector / Compose `Canvas` illustration (`136dp × 136dp`, `contentDescription = "PDF document illustration"`): `#FF7DB1` starburst, `#FFE01B` 4-point sparkle (`2dp` ink outline), `-7°` rotated `#D9BFFF` backing sheet (`2.5dp` ink outline), `-7°` rotated `#FFFFFF` PDF sheet (`2.5dp` ink outline) featuring a `#FF7DB1` `"PDF"` pill + `#C9C2B0` text lines, and a `#85C7F2` sky-blue pointer cursor (`2.5dp` ink outline).

2. **Quick-Access 2×2 Grid (`grid-cols-2`, `12dp` (`gutter-md`) gap, `card-interactive`, `minHeight = 72dp`):**
   - Each card uses a solid Candy fill, `2dp` ink border, `16dp` (`md`) corners, `12dp` padding, `cb-shadow-md` (`4dp`), `cb-press`, left `40dp × 40dp` `surface-container-lowest` icon container (`2dp` ink border, `12dp` (`DEFAULT`) radius), `title-md` (`15sp` Bold) tool name, and trailing `chevron_right` icon:
     | Position | Tool Name | Candy Fill Token | Icon (Material Symbol) | Target Destination |
     | :- | :--- | :--- | :--- | :--- |
     | Top-Left | **Compress PDF** | `candy-yellow` (`#FFE01B`) | `compress` | `CompressPdfScreen` |
     | Top-Right | **PDF to Images** | `candy-pink` (`#FF7DB1`) | `image` | `PdfToPngScreen` *(or shared file selection per upcoming spec)* |
     | Bottom-Left | **PDF to Word** | `candy-blue` (`#85C7F2`) | `description` | `PdfToWordScreen` |
     | Bottom-Right | **Merge PDFs** | `candy-mint` (`#6BE689`) | `layers` | `MergePdfScreen` |

3. **All Tools Preview Section (`12dp` vertical gap):**
   - **Section Header Row:** Left `"All Tools"` (`headline-lg`, `24sp` ExtraBold) + `16dp × 16dp` `#FF4D94` 3-stroke spark accent; Right `"View All"` pill (`36dp` visual height inside `>= 48dp` touch target, `12dp` H padding, `surface-container-lowest`, `2dp` `outline` border, `rounded-full`, `cb-shadow-pink`, `label-md` + `arrow_forward`) → switches to **Tools** tab (`FlippTools`).
   - **4×2 Tool Tile Grid** (`grid-cols-4` on compact phones, scaling on `600dp+` tablets, `8dp` (`gutter-sm`) gap, equal-height tiles, `card-interactive-2`):
     - Each tile: `surface-container-lowest` fill, `2dp` `outline` border, `16dp` (`md`) corners, `8dp` padding, `cb-shadow-pink` (`3dp 3dp 0 #FF4D94`), `cb-press`, centered vertical column (`4dp` gap) with a borderless `40dp × 40dp` `12dp`-rounded Candy icon tile + centered `label-sm` label:
       | # | Tool Label | Icon Tile Candy Token | Icon (Material Symbol) | Target Screen |
       | :- | :--- | :--- | :--- | :--- |
       | 1 | **PDF to Text** | `candy-lavender` (`#D9BFFF`) | `text_snippet` | `PdfToTextScreen` |
       | 2 | **Split PDF** | `candy-blue` (`#85C7F2`) | `call_split` | `SplitPdfScreen` |
       | 3 | **Protect PDF** | `candy-yellow` (`#FFE01B`) | `lock` | `ProtectPdfScreen` |
       | 4 | **Add Watermark** | `candy-pink` (`#FF7DB1`) | `approval` | `AddWatermarkScreen` |
       | 5 | **Rearrange PDF** | `candy-mint` (`#6BE689`) | `swap_vert` | `RearrangePdfScreen` |
       | 6 | **Delete Pages** | `candy-coral` (`#FF6B6B`) | `delete` | `DeletePdfPagesScreen` |
       | 7 | **Edit PDF** | `candy-lavender` (`#D9BFFF`) | `edit` | `EditPdfScreen` |
       | 8 | **Sign PDF** | `candy-cyan` (`#9BEBF5`) | `draw` | `SignPdfScreen` |
   - *Tool Coverage Note:* Home surfaces **12 tools directly** (4 Quick-Access + 8 Preview tiles). The remaining **4 existing Flipp tools** (**Images to PDF**, **Unlock PDF**, **Add Page Numbers**, **Text to PDF**) remain fully supported and accessible via the **Tools** tab (`View All` / `FlippTools`) so zero functionality is lost.

4. **Privacy Guarantee Banner (`card-elevated`):**
   - Full-width `candy-lavender` (`#D9BFFF`) card, `on-candy-lavender` (`#111111`) text, `2dp` ink border, `20dp` (`lg`) corners, `12dp` padding, `cb-shadow-md` (`4dp`), horizontal row (`12dp` gap):
     - Left `44dp × 44dp` `primary` (`#FFE01B`) icon badge (`2dp` ink border, `12dp` radius) with filled `verified_user` shield icon.
     - Vertical divider (`2dp` `ink` at 30% alpha, `12dp` left padding).
     - Title (`title-md`): `"Your Files Stay on Your Device."`
     - Subtitle (`body-md`): `"No uploads • No account • 100% private"`

---

## 4. Application-Wide Screen & Feature Coverage Matrix

All 16 existing tool screens plus the 4 top-level shell destinations (`Home`, `Tools`, `Files`, `Settings`/Privacy) will be unified under the Candy Brutalism design system. Legacy web-screenshot color accents (`#F5E642`, `#6DC8F3`, `#F075C2`, `#3DD68C`, `#E8302A`, `#F5A623`) are **deprecated** in favor of Candy Brutalism tokens.

| # | Screen / Tool | Existing File | Home / Shell Placement & Accent | Redesign Spec Status |
| :- | :--- | :--- | :--- | :--- |
| **0a** | **App Shell & Bottom Navigation** | `MainActivity.kt`, `UiComponents.kt` | 4-tab Bottom Nav (`Home`, `Tools`, `Files`, `Settings`) + Sticky Header (`Menu`, `Flipp`, `Search`, `Pro`) | **Specified in Doc #2** *(Menu/Pro actions & tablet rail TBD)* |
| **0b** | **Home / Quick Actions** | `MainActivity.kt` (`HomeScreen`) | Hero + 2×2 Quick Actions + 4×2 Tools Preview + Lavender Privacy Banner | **Specified in Doc #2** |
| **0c** | **Tools Directory & Search** | *(New — replaces full 16-card list on Home)* | Bottom Nav Tab 2 (`Tools`) + `Search` + `View All` destination; houses all 16 tools | Pending screen spec (`FlippTools`) |
| **0d** | **Files** | *(New top-level destination)* | Bottom Nav Tab 3 (`Files`) | Pending screen spec (`FlippFiles`) |
| **0e** | **Settings & Privacy** | `MainActivity.kt` (`PrivacyScreen`) | Bottom Nav Tab 4 (`Settings`) — absorbs Privacy commitment, cache disclosure, theme toggle | Pending screen spec (`FlippSettings`) |
| **0f** | **Shared File Selection** | *(Currently per-screen `SingleFileDropZone`)* | Referenced by tool links in Doc #2 (`FlippFileSelection`) | Pending screen spec (`FlippFileSelection`) |
| **1** | **Compress PDF** | `screens/CompressPdfScreen.kt` | Home Quick-Access #1 — `candy-yellow` (`compress`) | Pending screen spec (`FlippToolCompress`) |
| **2** | **PDF to Images (PNG)** | `screens/PdfToPngScreen.kt` | Home Quick-Access #2 — `candy-pink` (`image`) | Pending screen spec |
| **3** | **PDF to Word** | `screens/PdfToWordScreen.kt` | Home Quick-Access #3 — `candy-blue` (`description`) | Pending screen spec |
| **4** | **Merge PDFs** | `screens/MergePdfScreen.kt` | Home Quick-Access #4 — `candy-mint` (`layers`) | Pending screen spec (`FlippToolMerge`) |
| **5** | **PDF to Text** | `screens/PdfToTextScreen.kt` | Home Preview #1 — `candy-lavender` (`text_snippet`) | Pending screen spec |
| **6** | **Split PDF** | `screens/SplitPdfScreen.kt` | Home Preview #2 — `candy-blue` (`call_split`) | Pending screen spec |
| **7** | **Protect PDF** | `screens/ProtectPdfScreen.kt` | Home Preview #3 — `candy-yellow` (`lock`) | Pending screen spec |
| **8** | **Add Watermark** | `screens/AddWatermarkScreen.kt` | Home Preview #4 — `candy-pink` (`approval`) | Pending screen spec |
| **9** | **Rearrange PDF** | `screens/RearrangePdfScreen.kt` | Home Preview #5 — `candy-mint` (`swap_vert`) | Pending screen spec |
| **10** | **Delete Pages** | `screens/DeletePdfPagesScreen.kt` | Home Preview #6 — `candy-coral` (`delete`) | Pending screen spec |
| **11** | **Edit PDF** | `screens/EditPdfScreen.kt` | Home Preview #7 — `candy-lavender` (`edit`) | Pending screen spec |
| **12** | **Sign PDF** | `screens/SignPdfScreen.kt` | Home Preview #8 — `candy-cyan` (`draw`) | Pending screen spec |
| **13** | **Images to PDF** | `screens/ImagesToPdfScreen.kt` | Via `Tools` tab (`View All`) | Pending screen spec |
| **14** | **Unlock PDF** | `screens/UnlockPdfScreen.kt` | Via `Tools` tab (`View All`) | Pending screen spec |
| **15** | **Add Page Numbers** | `screens/AddPageNumScreen.kt` | Via `Tools` tab (`View All`) | Pending screen spec |
| **16** | **Text to PDF** | `screens/TextToPdfScreen.kt` | Via `Tools` tab (`View All`) | Pending screen spec |

---

## 5. Phased Implementation Roadmap (Subject to Refinement as Remaining Specs Arrive)

### Phase 0: Design System Foundation — Tokens, Bundled Fonts, Light/Dark Theme & System Bars
- **Bundle Local Typography & Icon Assets:** Download/install local `.ttf` files in `app/src/main/res/font/` for **Plus Jakarta Sans** (`600`/`700`/`800`), **Rubik** (`400`/`500`/`600`/`700`), and **Red Hat Mono** (`500`/`600`); bundle all required Material Symbols Outlined icons locally (zero network requests); retire unused `BricolageGrotesque` fonts once migrated.
- **Color & Theme Layer (`ui/theme/Color.kt`, `ui/theme/Theme.kt`):**
  - Implement exact Material 3 `LightColorScheme` and `DarkColorScheme` from Document #1.
  - Provide `FlippExtendedColors` via `CompositionLocalProvider` (`ink`, `shadowPink`, all 7 `candy*` + `onCandy*` pairs, `success`/`onSuccess`, `warning`/`onWarning`).
  - Support dynamic Light/Dark theme switching (system default + any explicit theme toggle defined in upcoming Settings spec).
- **Typography, Shapes, Spacing & Motion Tokens (`ui/theme/Type.kt`, `Shape.kt`, `Spacing.kt`, `Motion.kt`):**
  - Encode all 12 typography styles (`display-lg` through `mono-sm`) with `tabular-nums` helper.
  - Encode spacing tokens (`4dp`–`28dp`), shape tokens (`8dp`–`9999dp`), border tokens (`2dp`/`2.5dp`), hard-shadow specs (`cb-shadow-sm` `3dp`, `cb-shadow-md` `4dp`, `cb-shadow-pink` `3dp`), and motion specs (`press-snap` `+2dp/+2dp` with `1dp` residual shadow in `100ms`, `sheet-enter` `240ms`, `sheet-exit` `160ms`).
- **Edge-to-Edge & Window Setup (`MainActivity.kt`, `res/values/themes.xml`):**
  - Update `enableEdgeToEdge` to dynamically synchronize light/dark status and navigation bar icon contrast with Flipp's active theme across Android 8–16, gesture nav, and 3-button nav.
  - Ensure the sticky header (`statusBarsPadding()`), bottom navigation bar (`navigationBarsPadding()`), and scrollable surfaces apply full `WindowInsets` clearances.

### Phase 1: Canonical Candy Brutalism Component Kit
*(Gated on `@components/*.html` sticker sheets being supplied and merged into Section 2.)*
- Implement canonical Compose equivalents for **Badge**, **Button** (`button-primary`, `button-icon`, `button-icon-yellow`, `button-with-icon`, `button-pro-pill`), **Card** (`card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`), **Chip**, and **Input Field**.
- Implement tactile `press-snap` (`+2dp, +2dp` translation + collapse to `1dp` shadow, `100ms`, `CubicBezierEasing(0.2f, 0f, 0f, 1f)`).
- Enforce `>= 48dp` minimum touch targets on every button/tile/pill (preserving compact `44dp`/`36dp` visual footprints where needed via accessible touch padding), semantic roles/descriptions, `testTag` naming, and Light + Dark visual parity.
- Implement reusable Home Hero PDF vector illustration (`VectorDrawable` / Compose `Canvas`) and `#FF4D94` comic spark accent.

### Phase 2: Global App Shell, 4-Tab Navigation & Home Screen
*(Home screen & navigation bar specified by Document #2; `Tools`, `Files`, and `Settings` tab contents gated on their upcoming screen specs.)*
- Refactor `MainActivity.kt` root shell to support the 4 top-level tabs (`Home`, `Tools`, `Files`, `Settings`) with the docked Candy Brutalism Bottom Navigation Bar on compact phones and adaptive `NavigationRail` on `600dp+` tablets/foldables, while hiding the bottom bar cleanly inside focused tool sub-screens and preserving `BackHandler` behavior.
- Implement the new **Home Screen**: Sticky Top Header (`Menu`, `Flipp` pink-underlined wordmark + spark, `Search`, `Pro`), 12-col Hero with `"One App."` badge + custom PDF vector illustration, 2×2 Candy Quick-Access Grid (`Compress PDF`, `PDF to Images`, `PDF to Word`, `Merge PDFs`), All Tools 4×2 Preview Grid with `#FF4D94` pink shadows + `View All` pill, and `candy-lavender` Privacy Guarantee Banner.
- Implement **Tools**, **Files**, and **Settings/Privacy** tab screens once their reference documents arrive.

### Phase 3: Shared File Selection & Full-App Redesign of All 16 PDF & Image Tool Screens
*(Sequenced once component kit, `FlippFileSelection`, and tool screen specs are finalized.)*
- Implement any shared file-selection step (`FlippFileSelection`) if defined by upcoming references while preserving SAF contracts (`OpenDocument`, `OpenMultipleDocuments`, `CreateDocument`).
- Migrate all 16 tool screens in `app/src/main/java/com/example/screens/` to Candy Brutalism primitives, Light + Dark tokens, verb-first action labels, Title Case tool titles, `tabular-nums` state feedback, and `>= 48dp` touch targets.
- Preserve existing offline PDF/Image engines (`PdfUtils.kt`, `ImageUtils.kt`) and `ScratchFileManager` lifecycle safeguards without regressions.

### Phase 4: Verification, Accessibility, Light/Dark Visual QA & Compliance
- Expand JUnit/Robolectric unit tests, Compose UI accessibility tests (`48dp` touch targets, roles, `contentDescription`, `testTag`), and Roborazzi screenshot tests covering **both Light and Dark themes** across `390dp` compact and `600dp+` tablet viewports.
- Verify WCAG AA+ contrast across all Candy Solids and Light/Dark surface containers.
- Confirm zero `INTERNET` permission, zero external font/icon CDN URLs, zero hardcoded hex colors in screens, and passing `:app:compileDebugKotlin`, `:app:testDebugUnitTest`, `:app:minifyReleaseWithR8`, and `:app:lintDebug`.

---

## 6. Identified Dependencies, Conflicts & Open Questions for Upcoming References

These items are logged explicitly **without making speculative assumptions** and will be resolved as subsequent reference documents or user clarifications arrive:

1. **Conflict Resolved (Light-Only vs. Light + Dark):** Document #1 specifies full **Light and Dark palettes**. Document #2 HTML renders light-mode utility classes (`bg-light-surface`, `border-ink`, `cb-shadow-md`), so the Compose implementation must map all Home screen styling to semantic Light/Dark tokens rather than literal light colors.
2. **Product & No-Dead-End Conflicts in Document #2 Header (`Menu` & `Pro` Buttons):**
   - **`Pro` Pill Button (`button-pro-pill`):** Flipp is currently 100% free and open-source with zero billing/Pro tier. Before implementing, confirm whether `Pro` opens an upcoming Pro/Supporter screen, switches to an offline privacy/about badge, or should be omitted so no dead-end button ships.
   - **`Menu` Hamburger Button (`button-icon-yellow`):** With a 4-tab Bottom Navigation bar (`Home`, `Tools`, `Files`, `Settings`) already present, confirm what `Menu` opens (navigation drawer, quick-tools sheet, or Settings) via upcoming references.
3. **Privacy-Model Clarification for New `Files` Tab (`FlippFiles`):** Document #2 introduces a top-level **Files** tab. Existing Flipp architecture (`AGENTS.md`, `PRIVACY`) states Flipp maintains no persistent internal document database and uses SAF exclusively. Upcoming `FlippFiles` spec must clarify how Files works (e.g., SAF picker / session recents / persisted URI permissions) while preserving Flipp's privacy commitments and updating `privacy-policy.html` if needed.
4. **Touch-Target Accessibility Harmonization (`44dp`/`36dp` vs. `48dp`):** Document #2 renders `44dp` (`w-11 h-11`) top-bar buttons and a `36dp` (`h-9`) `"View All"` pill, whereas Document #1 and WCAG 2.1 AA mandate **`48dp` minimum touch targets**. Implementation will keep the crisp visual proportions while ensuring `>= 48dp` interactive hit areas on Android.
5. **Typography Token Minor Discrepancy (`label-sm` Font Family):** Document #1 defines `label-sm` as `Rubik` `600` (`11sp`), while Document #2 attaches Tailwind class `font-label text-label-sm` (resolving `font-label` to `Plus Jakarta Sans`) on bottom-nav and tool-tile labels. Also Document #2 loads extra weights (`Plus Jakarta Sans 600`, `Rubik 500/700`, `Red Hat Mono 600`). Confirm canonical `label-sm` family and exact bundled weight set once component sheets arrive.
6. **Active Press Shadow on Pink-Shadow Tiles:** Document #2 specifies `.cb-press:active { transform: translate(2px, 2px); box-shadow: 1px 1px 0 #111111; }`. Confirm from `@components/card.html` whether `cb-shadow-pink` (`#FF4D94`) tiles collapse to a `1dp` pink shadow or `1dp` ink shadow on press, and confirm dark-theme shadow/border contrast rules.
7. **Pending Canonical Component & Screen References:**
   - Component sheets: `badge.html`, `button.html`, `card.html`, `chip.html`, `input-field.html`.
   - Screen specs: `FlippTools`, `FlippFiles`, `FlippSettings`, `FlippFileSelection`, `FlippToolCompress`, `FlippToolMerge`, and remaining tool screens.
8. **Existing Post-Remediation Audit Defects:** Previously audited bugs (Edit PDF rotated-page text export & text drag `pointerInput`, Task 4 post-rotation/re-download 0-byte export, Play Store screenshots/privacy URL) remain tracked in `release-audit/POST_REMEDIATION_VERIFICATION.md` and should be coordinated with redesign sequencing upon final plan approval.
