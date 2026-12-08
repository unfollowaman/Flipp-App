# 04 — Flipp Responsive System, Motion & Consistency Audit

> Evidence-based audit of Flipp's responsive breakpoints, motion choreography, accessibility (`prefers-reduced-motion`), design inconsistencies ranked by severity, and core Candy Brutalism principles to preserve.

---

## 1. Responsive System

### 1.1 Breakpoint Inventory

Flipp mixes mobile-first (`min-width`) and desktop-first (`max-width`) media queries across `css/styles.src.css` and `tools/edit-pdf/index.html`:

| Breakpoint | Query | Scope | Source |
| :--- | :--- | :--- | :--- |
| `380px` | `@media (max-width: 380px)` | PDF Editor compact mobile toolbar & zoom pill | `styles.src.css:L3446` |
| `480px` | `@media (max-width: 480px)` | `.blog-tools-cta-grid` 3-col -> 2-col (duplicated twice) | `styles.src.css:L3160, L4525` |
| `600px` | `@media (max-width: 600px)` | PDF Editor mobile header, horizontal scroll tray, props bar, sidebar drawer, zoom pill | `styles.src.css:L3379, L3498, L3752, L4015`; `edit-pdf:L799` |
| `640px` | `@media (max-width: 640px)` | `.compress-mode-cards` 2-col -> 1-col | `styles.src.css:L4235` |
| `767px` | `@media (max-width: 767px)` | Primary site mobile breakpoint (navbar, hero, steps, tool pages, footer, blog, flowchart) | `styles.src.css:L693, L2073, L2251, L2644, L2740, L2905, L2942, L3003, L4490` |
| `768px` | `@media (min-width: 768px)` | `.tools-grid` 1-col -> 2-col; `.steps-row` stretch; `.merge-result-illustration` margin | `styles.src.css:L2155, L3016, L3135` |
| `768px` | `@media (max-width: 768px)` | PDF Editor text-mode page sheets & touch selection handles (`.editor-obj-handle`) | `edit-pdf/index.html:L477, L866` |
| `900px` | `@media (min-width: 900px)` | `#header-tools-nav` shortcut links visible in navbar (`display: flex`) | `styles.src.css:L124` |
| `960px` | `@media (max-width: 960px)` | `.ep-studio .editor-mode-selector` wraps to full-width row 2 (`order: 3`) | `styles.src.css:L4001` |
| `1023px` | `@media (max-width: 1023px)` | Tablet adjustments for hero gap/image & `.options-bar` vertical stack | `styles.src.css:L2057` |

### 1.2 Viewport Behavior Matrix (Desktop / Tablet / Mobile)

| Area | Desktop (`>=1024px`) | Tablet (`768px–1023px`) | Mobile (`<=767px` / `<=600px`) |
| :--- | :--- | :--- | :--- |
| **Navbar** | Logo + `\|` + tagline + 6 tool shortcuts (`>=900px`) + Feedback & GitHub pills (`padding: 0 32px`) | `768px–899px`: tool shortcuts hidden (`display: none`); `900px+`: shortcuts visible | `padding: 0 16px`; `.nav-link`, `.header-tools-nav`, `.github-star-btn`, `.feedback-btn` all hidden (`display: none !important`) |
| **Hero** | 2-col (`1fr 1fr`, `gap: 64px`); hero img `max-width: 580px`; 3-col CTA grid (`hero-actions`) | `<=1023px`: `gap: 20px`; hero img `max-width: 400px`; `.hero-inner` gap `32px` | `<=767px`: `1.5fr 1fr` top grid (`gap: 12px`), hero img shifts `translateY(-10px)`, CTAs stack into 1-col flex column (`padding: 35px 16px 12px`) |
| **How It Works** | 3 `.step-card`s in horizontal `.steps-row` (`align-items: stretch`) with `→` arrows | Same horizontal row | Stacks vertically (`flex-direction: column`), `.step-arrow` rotates `90deg` (`↓`) |
| **Tools Grid** | 2-col (`1fr 1fr`, `gap: 24px`) | 2-col (`1fr 1fr`, `gap: 24px`) | 1-col (`1fr`, `gap: 16px`) |
| **Options Bar** | Horizontal flex wrap (`gap: 32px`) | `<=1023px`: vertical column (`gap: 20px`) | Vertical column; `.preview-header` & `.results-header` stack `flex-start` |
| **Compress Mode Cards** | 2-col (`repeat(2, 1fr)`, `gap: 16px`) | 2-col | `<=640px`: 1-col (`gap: 12px`) |
| **PDF Editor (`.ep-studio`)** | `height: clamp(580px, calc(100dvh - 104px), 860px)`; `196px` sidebar + stage; 7-col `.ep-tray` | `<=960px`: mode tabs drop to `order: 3; width: 100%` | `<=600px`: `height: auto; min-height: 72dvh; border-radius: 10px`; `.ep-tray` & `.editor-props-bar` switch to horizontal touch scroll (`overflow-x: auto`); `.ep-new-file-btn` becomes icon-only `36×36`; `.editor-sidebar` overlays stage as `184px` (`160px` base) slide-over drawer; `<=380px`: `.ep-tool` shrinks to `48×48` (`9px` label) |
| **Blog Listing Grid** | Auto-fill `minmax(300px, 1fr)` (`gap: 16px`); `.blog-card-featured` spans full width | Same auto-fill | `<=767px`: 2-col (`repeat(2, 1fr)`, `gap: 10px`), `padding: 14px`, hides `.blog-card-desc` & full title, shows `.blog-card-title-short` (`12.5px`); featured card keeps `11px` desc |
| **Footer** | `3fr 1fr` grid (`gap: 32px 48px`); tools in `minmax(160px, 1fr)` | Same 2-col grid | `<=767px`: `1fr` stack (`gap: 24px`), tools grid `minmax(130px, 1fr)`, centered `.footer-inner` |

### 1.3 Responsive Typography & Spacing Adjustments

- **Fluid `clamp()`**: Hero H1 `clamp(48px, 6vw, 80px)` (further clamped `<=767px` to `clamp(40px, 10vw, 56px)`), `.section-headline` `clamp(32px, 4vw, 52px)`, `.trust-headline` `clamp(28px, 4vw, 48px)`, `.tcs-headline` `clamp(24px, 3vw, 36px)`, `.blog-post-body h2` `clamp(20px, 2.5vw, 26px)`.
- **Container Padding**: Section horizontal padding halves from `32px` to `16px` (`<=767px`), footer padding reduces from `32px` to `20px` (`<=767px`), vertical section padding drops from `80px`/`72px` to `48px` (`<=767px`), and `.drop-zone` drops from `48px 32px` (`min-height: 280px`) to `32px 20px` (`min-height: 220px`).

---

## 2. Motion & Interactions

### 2.1 CSS Transitions

| Timing | Easing | Properties & Elements | Source |
| :--- | :--- | :--- | :--- |
| `0.1s` | `ease` | `transform`, `box-shadow`, `background-color` (`.preview-nav-btn`, `.wm-scope-btn`, `.result-download-btn`, `.color-swatch`, `.thumb-action-btn`, `.editor-btn`) | `styles.src.css:L1092, L1147, L1666, L3482, L3629`; `edit-pdf:L582` |
| `0.12s` | `ease` | `transform`, `box-shadow`, `background` (`.nav-link`, `.opt-pill`, `.range-input`, `.position-card`, `.undo-btn`, `.img-thumb-card`, `.img-add-more-card`, `.result-img-card`, `.text-box-copy-btn`, `.reset-btn`, `.cta-btn`, `.trust-pill`, `.tcs-use-case-card`, `.tcs-faq-q`, `.footer-link`, `.ep-title-edit`, `.ep-history-btn`, `.ep-tool`, `.thumb-card`, `.thumb-add-page-btn`, `.ep-export-btn`, `.compress-reset-btn`) | `styles.src.css:L169, L835, L916, L945, L1030, L1197, L1269, L1628, L1725, L1766, L1788, L1877, L2351, L2423, L2732, L3293, L3299, L3305, L3566, L3656, L3888, L4426` |
| `0.15s` | `ease` | `.header-tool-shortcut`, `.drop-zone`, `.options-bar`, `.tool-card`, `.tool-card-arrow`, `.tcs-faq-item`, `.blog-card`, `.blog-card-icon`, `.blog-tools-cta-item`, `.pagezoom-pill button`, `.compress-mode-card`, `.mode-tab` | `styles.src.css:L139, L723, L806, L2172, L2208, L2399, L2846, L2854, L3171, L3344, L4254`; `edit-pdf:L245` |
| `0.2s` | `ease` | `.step-card`, `.dz-upload-icon`, `.merged-source-card`, `.split-master-card`, `.footer-social-link`, `.tool-card-icon-wrapper img`, `.tcs-faq-q::after`, `.blog-tools-cta-icon-wrapper img`, `.pdf-text-page-sheet`, `#split-n-stepper` | `styles.src.css:L302, L763, L1421, L1512, L1978, L2195, L2448, L3194`; `edit-pdf:L394`; `split-pdf:L320` |
| `0.25s` | `ease` | `.progress-bar` (`width 0.25s ease`), `.options-bar`/`.preview-area`/`.results-area` (`opacity 0.25s ease-out`) | `styles.src.css:L1370, L3112` |
| `0.3s` | `ease` / `ease-out` | `.tcs-faq-a` (`max-height`, `opacity`, `padding`, `border-top-color`), `.options-bar`/`.preview-area`/`.results-area` (`margin`, `padding`, `border-width`) | `styles.src.css:L2463, L3113-3115` |
| `0.35s` | `cubic-bezier(0.2, 0, 0, 1)` | `.options-bar`, `.preview-area`, `.results-area` (`max-height`) | `styles.src.css:L3111` |
| `0.6s` | `ease-out` | `.reveal-on-scroll` (`opacity`, `transform`) | `animations.css:L151-153` |

### 2.2 CSS Keyframes & Animations

| Animation | Definition File | Duration & Curve | Trigger / Target |
| :--- | :--- | :--- | :--- |
| `float-icon` (`0 -> -6px`) | `animations.css:L3-10` | `2.5s ease-in-out infinite alternate` | `.dz-upload-icon` (`styles.src.css:L762`) |
| `pulse-shadow` (`inset 0 -> 16px`) | `animations.css:L12-19` | `1.5s ease-in-out infinite alternate` | `.drop-zone.drag-over` (`styles.src.css:L756`) |
| `float-1`, `float-2`, `float-3`, `float-shield`, `pulse-blob` | `animations.css:L21-82, L109-145` | `3s`–`7s ease-in-out infinite` (staggered `0.2s`–`1s`) | Homepage ambient scenes |
| `spin-slow` (`0deg -> 360deg`) | `animations.css:L84-91` | Defined, **unused** | — |
| `fade-in-up` (`opacity 0->1`, `Y 10px->0`) | `animations.css:L162-195` | `0.5s ease-out forwards` (`0s`, `0.1s`, `0.2s`, `0.3s` stagger) | `.fade-in-up-1..4` in Hero |
| `marquee-scroll` (`X 0 -> -50%`) | `animations.css:L209-216` | `25s linear infinite` (pauses on `:hover`) | `.trust-pills-row` (`styles.src.css:L1865-1869`) |
| `drop-zone-shake` (`X ±6px`) | `styles.src.css:L2037-2045` | `0.4s ease` | `.drop-zone.drop-warning` |
| `toast-in` (`opacity 0->1`, `Y 12px->0`) | `styles.src.css:L2046-2054` | `0.2s ease` | `.toast` |
| `fadeInDown` | **MISSING** (`styles.src.css:L1133`) | `0.15s ease-out` | `.wm-scope-prompt` (never animates) |
| `floatVertical`, `driftRotate`, `pulseScale` | `styles.src.css:L3033-3090` | `4s`–`12s ease-in-out infinite alternate` | `.ambient-scene` (only inside `prefers-reduced-motion: no-preference`) |
| `card-fade`, `card-unfold`, `card-el-fade`, `card-el-unfold` | `card-reveal.css:L27-61` | `0.7s`/`1.1s` & `0.6s`/`0.95s` `cubic-bezier(0.22, 1, 0.36, 1)` + `90ms` per-card & `100..380ms` per-child stagger | `.tool-card`, `.blog-card` via `IntersectionObserver` (`js/card-reveal.js`) |

### 2.3 JavaScript-Driven Animations

- **Particle Disintegration (`js/page-delete-undo.js:L40-180`)**: Deletes a page thumbnail by spawning an overlay `<canvas>` with 45 colorful circular particles (`duration: 400ms` RAF loop) while fading/rotating/blurring the card (`350ms ease`).
- **Spring Restoration (`js/page-delete-undo.js:L186-213`)**: Restores undone pages with `scale(0.8) -> scale(1)` using spring curve `cubic-bezier(0.175, 0.885, 0.32, 1.275)` over `300ms` and a `400ms` mint glow ring.
- **Scroll Reveal (`js/scroll-reveal.js`) & Card Reveal (`js/card-reveal.js`)**: `IntersectionObserver` adds `.is-revealed` (`threshold: 0.1`) and `.is-visible` (`threshold: 0.12`), then `.is-settled` on `animationend` so hover transitions re-enable cleanly (`card-reveal.css:L14-17`).
- **Smooth Scroll on File Drop (`js/drag-drop.js:L340-352`)**: `150ms` after first file drop, calls `scrollIntoView({ behavior: "smooth" })` onto `.options-bar` or `.preview-area` (`scroll-margin-top: 80px`).

### 2.4 Reduced-Motion Support (`prefers-reduced-motion: reduce`)

- **Covered**:
  - `css/animations.css`: Disables `.float-1..3`, `.float-shield`, `.shape-*`, `.fade-in-up-1..4`, `.trust-pills-row`.
  - `css/card-reveal.css:L64-78` + `js/card-reveal.js:L15-19`: Skips observer and marks cards `.is-visible.is-settled` immediately.
  - `css/styles.src.css:L3092-3095` & `L3313`: Disables `.ambient-scene *` animations and `.ep-tool`/`.ep-history-btn` transitions.
  - `js/page-delete-undo.js:L6-9, L158-164, L189-195`: Skips particle canvas & spring bounce, falling back to `150ms` opacity/scale fade and instant restoration.
- **Gaps**:
  - `html { scroll-behavior: smooth; }` (`styles.src.css:L35`) and `.text-editor-pages-scroll { scroll-behavior: smooth; }` (`edit-pdf:L373`) are **not** disabled under `prefers-reduced-motion: reduce`.
  - `.reveal-on-scroll` (`animations.css:L148-159`), `.dz-upload-icon` (`float-icon`), `.drop-zone.drag-over` (`pulse-shadow`), `.drop-zone.drop-warning` (`drop-zone-shake`), `.toast` (`toast-in`), and `.tcs-faq-a` transitions lack `prefers-reduced-motion: reduce` overrides.

---

## 3. Consistency Audit

### Critical

1. **Missing `.loading-spinner` and `.compress-progress-area` CSS rules**
   - **Files**: `tools/compress-pdf/index.html:L370-380`, `css/styles.src.css`
   - **Issue**: Compress PDF's processing UI renders `<div class="loading-spinner"></div>` inside `#compress-progress-container.compress-progress-area`, but neither class exists anywhere in `css/`. No spinner appears during compression.
   - **Recommendation**: Define `.compress-progress-area` (centered flex column) and `.loading-spinner` (Candy Brutalist rotating border ring with `--black`/`--pink`/`--mint` and reduced-motion fallback) in `css/styles.src.css`.

2. **Undefined `@keyframes fadeInDown` referenced in CSS**
   - **File**: `css/styles.src.css:L1133`
   - **Issue**: `.wm-scope-prompt` declares `animation: fadeInDown 0.15s ease-out;`, which is never defined in any stylesheet.
   - **Recommendation**: Add `@keyframes fadeInDown` or replace with an existing keyframe (`toast-in` or `fade-in-up`).

3. **Undefined CSS Custom Properties (`--shadow-sm`, `--border-color`, `--card-bg`, `--border-radius-lg`, `--shadow-std`)**
   - **Files**: `tools/edit-pdf/index.html:L324, L358` (`var(--shadow-sm)` without fallback); `tools/sign-pdf/index.html:L428` (`var(--border-color)` without fallback); `css/styles.src.css:L1091, L4096-4100` (fallbacks `#fff`, `12px`, `4px 4px 0 #000` mismatching `--radius-lg: 16px` and `#0d0d0d`).
   - **Recommendation**: Replace with `:root` tokens (`--border-std`, `--white`, `--radius-lg`, `--shadow-hard`) or define `--shadow-sm: 2px 2px 0px #0d0d0d;` in `:root`.

4. **Missing `css/animations.css` on 14 of 16 Tool Pages**
   - **Files**: All `tools/*/index.html` except `merge-pdf` and `pdf-to-word` (`index.html` also loads it).
   - **Issue**: `.dz-upload-icon` (`float-icon` at `styles.src.css:L762`) and `.drop-zone.drag-over` (`pulse-shadow` at `L756`) reference keyframes defined only in `css/animations.css`. On 14 tool pages, those animations silently fail.
   - **Recommendation**: Link `css/animations.css` consistently across all tool pages or move core UI keyframes (`float-icon`, `pulse-shadow`) into `css/styles.src.css`.

### High

5. **Inconsistent Navbar Structure Across Legal & Main Pages**
   - **Files**: `privacy-policy/index.html:L71-78` (uses `.nav-links` + 3 `.nav-link` square buttons, omits `.tagline`, `.feedback-btn`, `.github-star-btn`); `terms/index.html:L71-105` (includes `.feedback-btn`, `.github-star-btn`, AND a `.nav-link` `All tools` button); `404.html` (no navbar/CSS at all); all other 31 pages use `.feedback-btn` + `.github-star-btn` + `header-nav.js`.
   - **Recommendation**: Standardize navbar markup across all pages (including `privacy-policy`, `terms`, and `404.html`).

6. **Duplicate & Conflicting CSS Rules Inside `css/styles.src.css` and `tools/edit-pdf/index.html`**
   - **Files**:
     - `css/styles.src.css:L3141-3237` vs. `L4504-4607`: `.blog-tools-cta`, `.blog-tools-cta-pill`, `.blog-explore-more` are duplicated verbatim at the bottom of `styles.src.css`, with the second copy overriding `box-shadow` from `4px 4px 0` to none on `.blog-tools-cta` and from `2px 2px 0` to `1px 1px 0` on `.blog-tools-cta-pill`.
     - `css/styles.src.css:L3316-3812` vs. `tools/edit-pdf/index.html:L644-886`: `.color-swatch`, `.pagezoom-pill`, `.pz-count`, `.pz-zoom`, `.pz-divider`, `.editor-single-toolbar`, `.editor-props-bar`, `.editor-pages-scroll` are duplicated between the global CSS and `<style>` in `edit-pdf/index.html` (which loads *after* `styles.css` and overrides it).
   - **Recommendation**: Remove duplicate blocks from `styles.src.css` (`L4504-4607`) and consolidate `edit-pdf` `<style>` rules into `styles.src.css`.

7. **Unstyled Heading & Layout Classes (`.converter-title`, `.section-title`, `.section-desc`, `.feedback-img`, `.nav-links`)**
   - **Files**: `tools/*/index.html` (`<h1>` uses `.converter-title`), `tools/index.html:L227-228` (`.section-title`, `.section-desc`), all pages with `.feedback-img`, `privacy-policy/index.html:L73` (`.nav-links`).
   - **Issue**: None of these classes have base styling rules in `css/styles.src.css` (`.converter-title` only has `margin-bottom: 0px` inside `@media (max-width: 767px)` at `L697`), causing tool `<h1>`s to render at browser default `2em` (`32px`) without Flipp's `900` weight or `-0.03em` tracking.
   - **Recommendation**: Define explicit typography/layout rules for `.converter-title`, `.section-title`, `.section-desc`, and `.feedback-img` (`24×24`).

8. **Deviations from Candy Brutalism in Tool Controls (`sign-pdf`, `split-pdf`, `edit-pdf`, `how-it-works`)**
   - **Files**:
     - `tools/sign-pdf/index.html:L426-459`: Uses `background: rgba(0, 0, 0, 0.2)` container and dark `#333` `#sign-clear-btn` (`border: 1px solid #555`), plus `1px solid #ccc` on `.signature-canvas` / `#sign-type-preview` (`L197, L264`).
     - `tools/edit-pdf/index.html:L332, L362, L389, L689` & `styles.src.css:L3321, L3572, L3648`: Uses Tailwind slate neutrals (`#e5e7eb`, `#d1d5db`, `#eef2f6`) and `#3b82f6` / `#138deb` focus/active blues alongside Candy Brutalism (requiring `.ep-studio` overrides at `L3903-3999` to re-apply `#0d0d0d` borders and yellow active states).
     - `css/styles.src.css:L278-660`: `.step-card` uses 3D glassmorphism (`1px solid rgba(15,23,42,0.1)`, soft `70px` shadows) that clashes visually with `.hero` and `.tool-card` directly above and below it.
   - **Recommendation**: Align `sign-pdf` clear button/container and `split-pdf` preview frames (`1px solid #ddd`) with `--border-std`, `--cream`, and `--shadow-hard`, and decide whether `.ep-studio` or slate UI is the canonical editor chrome.

### Medium

9. **Proliferation of Duplicate Color Values & Off-Token Hexes**
   - **Files**: `css/styles.src.css`, `tools/edit-pdf/index.html`, `tools/sign-pdf/index.html`, `tools/unlock-pdf/index.html`, `js/page-delete-undo.js`
   - **Issue**: Over 80 distinct hex values exist outside `:root`, including:
     - 3 blacks (`#0d0d0d`, `#000`/`#000000`, `#111`),
     - 7 reds (`#e8302a`, `#d9383a`, `#ff4444`, `#ef4444`, `#c9221d`, `#7a1020`, `red`),
     - 10+ muted grays (`#222222`, `#333`, `#374151`, `#444`, `#4b5563`, `#555`, `#666`, `#777`, `#888`, `#94a3b8`, `#9ca3af`, `#999`),
     - Conflicting mint/pink fallbacks (`#88f0d0` vs `#3dd68c`; `#ff90e8` vs `#f075c2`; `#70d6ff` vs `#3dd68c`).
   - **Recommendation**: Introduce semantic gray, ink, and active-blue tokens in `:root` and normalize `#000`/`red` to `var(--black)`/`var(--red)`.

10. **Inconsistent Button, Nav-Control & Input Implementations**
    - **Files**:
      - Page prev/next nav: `.preview-nav-btn` (`add-watermark`), `.cta-btn` inline (`sign-pdf`), `.pagezoom-pill` (`edit-pdf`).
      - Textarea inputs: `.text-pdf-input` (`styles.src.css:L60` — unused!), `textarea.raw-text-input` (`text-to-pdf:L183`, `8px` radius + `4px 4px 0` shadow), `.text-box-output` (`pdf-to-text`, wrapped in `.text-box-container` with `10px` radius).
      - Options container: `.options-bar` (`2px` border, `10px` radius) vs. `#pdf-options` (`pdf-to-word/index.html:L289`, inline `3px` border, `12px` radius).
      - `.feedback-btn` lacks `:hover` rule while `.github-star-btn` has `:hover` (`styles.src.css:L2991-2994`).
    - **Recommendation**: Consolidate onto shared `.options-bar`, `.preview-nav-btn`, and `.text-pdf-input` classes; add `.feedback-btn:hover`.

11. **Inconsistent Tool Badge Colours Between Homepage and Tool Pages**
    - **Files**: `index.html:L648, L871` vs. `tools/add-page-numbers/index.html:L284`, `tools/sign-pdf/index.html:L340`.
    - **Issue**: Both tools display `--mint` badges on the homepage grid but `--yellow` badges on their respective tool pages.
    - **Recommendation**: Establish a single canonical badge color per tool across `index.html`, `tools/index.html`, and `tools/*/index.html`.

12. **Inconsistent Font Loading & Brand Wordmark Casing**
    - **Files**: `index.html:L191` (`Flipp`, omits `css/fonts.css`) vs. all subpages (`flipp`, includes `css/fonts.css`); `tools/pdf-to-text/index.html:L175` (loads `Poppins` + `Anek Devanagari` from Google Fonts even though `css/fonts.css` loads local `Poppins-Regular.ttf`).
    - **Recommendation**: Standardize wordmark casing and remove redundant/unloaded font imports.

13. **Mobile Breakpoint & Reduced-Motion Inconsistencies**
    - **Files**: `styles.src.css` (`600px`, `640px`, `767px`, `768px`, `900px`, `960px`, `1023px`), `edit-pdf/index.html` (`768px`, `600px`).
    - **Issue**: Using both `max-width: 767px` and `max-width: 768px` creates a `1px` overlap at `768px` with `min-width: 768px`; `scroll-behavior: smooth`, `.reveal-on-scroll`, `.dz-upload-icon`, `.toast`, and `.drop-zone.drop-warning` ignore `prefers-reduced-motion: reduce`.
    - **Recommendation**: Standardize to a 4-tier breakpoint scale (`480px`, `640px`, `768px`, `1024px`) and wrap remaining animations/smooth-scroll in `prefers-reduced-motion` checks.

### Low

14. **Unused CSS Tokens, Dead Rules & External Asset Dependency**
    - **Files**:
      - `css/styles.src.css:L11` (`--light-blue`), `L22` (`--radius-xl`), `L24` (`--shadow-soft`), `L60` (`.text-pdf-input`), `css/animations.css:L84` (`spin-slow`), `css/styles.src.css:L3809` (`.bottom-bar` mobile override for removed class).
      - `tools/pdf-to-png/index.html:L418`: Uses external `https://img.icons8.com/arcade/64/pdf.png` instead of a local asset or inline SVG.
      - `css/styles.src.css:L191`: Fractional `padding: 28.74px 32px 12px` on `.hero`.
      - `tools/index.html`: Only the first card (`PDF to Word`) has a `.tool-card-badge` and none of the cards include `.tool-card-arrow` (unlike `index.html`).
    - **Recommendation**: Prune unused tokens/selectors, replace the external Icons8 URL with a local asset, round `28.74px` to `28px`/`32px`, and align `/tools/` cards with `index.html`.

---

## 4. Design Decisions to Preserve

1. **Core Candy Brutalism Token Grammar**: Keep the high-contrast `#0d0d0d` (`--black`) `2px` border (`--border-std`), solid zero-blur offset shadow (`--shadow-hard: 4px 4px 0px #0d0d0d`), and warm `--cream` (`#fafae8`) vs. `--white` (`#ffffff`) section alternation.
2. **Four-Color Candy Accent System**: Preserve `--yellow` (`#f5e642`), `--pink` (`#f075c2`), `--mint` (`#3dd68c`), and `--sky-blue` (`#6dc8f3`) as the signature interactive, badge, and trust-pill palette.
3. **Bricolage Grotesque Display Authority**: Keep `Bricolage Grotesque` at weights `800`–`900` with tight negative letter-spacing (`-0.03em` to `-0.04em`) for headlines, logos, and metrics.
4. **Tactile Press/Lift Physics**: Preserve the consistent micro-interaction language where elements lift `-2px` to `-4px` on hover (expanding hard shadow) and settle back on `:active` (`1px 1px 0` or `0 0 0`).
5. **Unified Studio Shell (`.ep-studio`) Pattern**: Preserve the `clamp()` viewport-bounded workspace frame (`styles.src.css:L3817-3999`) that wraps the PDF Editor in Candy Brutalist borders, `--cream` sub-bars, `--yellow` active mode/thumbnail states, and a pinned floating pill.
6. **Expressive Functional Feedback**: Preserve the visual stage cards (`merged-stage-container`, `split-stage-container`, `protect-stage-container`), the dashed `--mint` SVG merge connector, the `.protect-img-blur` lock preview, and the reduced-motion-aware particle disintegration + spring undo in `page-delete-undo.js`.
