# 01 — Flipp Design Identity

> Evidence-based audit of Flipp's visual identity, Candy Brutalism implementation, brand assets, color palette, typography, and hierarchy. Every token, HEX/RGB value, and measurement is extracted directly from source files (`css/styles.src.css`, HTML pages, JS modules, and SVGs).

---

## 1. Design Philosophy: Candy Brutalism

Flipp's primary design language is **Candy Brutalism** — explicitly named in `css/styles.src.css` lines 1–2 (`/* ============================== CSS Variables — Candy Brutalism ============================== */`). It pairs the structural rigidity of Neo-Brutalism with high-saturation, approachable pastel ("candy") fills on warm paper and stark white surfaces.

### Core Visual Pillars (Observed in Implementation)

1. **Hard Ink Structural Framing**: Nearly every interactive card, input, button, navbar, section divider, and output container is framed by a crisp `2px solid #0d0d0d` border (`--border-std`, `css/styles.src.css:L18`) rather than subtle hairlines.
2. **Zero-Blur Solid Offset Shadows**: Depth on interactive elements uses crisp, unblurred offset drop shadows (`--shadow-hard: 4px 4px 0px #0d0d0d`, `css/styles.src.css:L23`) that physically translate upward on `:hover` (`translateY(-2px)` to `-4px`) and press down on `:active` (`translateY(0)` with `1px 1px 0` or `0 0 0` shadow).
3. **Candy Accent Rotation**: Four high-brightness accent fills — **Yellow** (`#f5e642`), **Pink** (`#f075c2`), **Mint** (`#3dd68c`), and **Sky Blue** (`#6dc8f3`) — rotate across CTAs, tool category badges, trust pills, and icon backgrounds to create visual energy without gradients on core UI controls.
4. **Warm Paper vs. Pure White Alternation**: Sections alternate between `#ffffff` (`--white`) and warm off-white cream `#fafae8` (`--cream`) separated by full-width `2px solid #0d0d0d` horizontal rules (`css/styles.src.css:L190-192`, `L261-262`, `L1825-1827`, `L2145-2147`, `L2271-2273`).
5. **Expressive Geometric Display Typography**: A single variable display/grotesque typeface (`Bricolage Grotesque`) in heavy weights (`800`–`900`) with tight negative tracking (`-0.03em` to `-0.04em`) anchors headlines, numbers, and brand marks.

### Intentional & Unintentional Departures from Candy Brutalism

Several sections deviate from pure Candy Brutalism (detailed further in [04-RESPONSIVE-MOTION-AUDIT.md](file:///e:/Antigravity/Projects/flipp/docs/design-system/04-RESPONSIVE-MOTION-AUDIT.md)):

- **3D Soft-UI / Glassmorphic Step Cards** (`.step-card`, `css/styles.src.css:L278-660`): Uses `1px solid rgba(15, 23, 42, 0.1)` borders, multi-layered blurred shadows (`0 28px 70px rgba(15, 23, 42, 0.1)`), radial glows, linear gradients, and `inset` white highlights.
- **Soft-Vector Hero Illustration** (`assets/illustrations/hero-illustration.svg`): Uses soft gradients and Gaussian `feDropShadow` SVG filters (`#0f172a`, `#1e1b4b`, `#1d4ed8`).
- **Standard SaaS / Slate-Neutral Tool Chrome** (`tools/edit-pdf/index.html`, `tools/sign-pdf/index.html`, `tools/split-pdf/index.html`): Uses Tailwind-like cool grays (`#eef2f6`, `#eceff4`, `#d1d5db`, `#e5e7eb`, `#3b82f6`) alongside Candy Brutalist frames (`.ep-studio`), creating a hybrid aesthetic inside the PDF Editor and Sign PDF toolbars.

---

## 2. Brand Identity

| Attribute | Source Implementation | Reference |
| :--- | :--- | :--- |
| **Wordmark** | `Flipp` (homepage) / `flipp` (all subpages & footer) | `index.html:L191` vs. `tools/*/index.html`, `css/styles.src.css:L91-99`, `L1913-1920` |
| **Tagline** | `file converter` (lowercase, muted `#666`, separated by `<span class="pipe">\|</span>`) | `index.html:L193-194`, `css/styles.src.css:L108-117` |
| **Brand Tone** | Privacy-first, instant, playful, zero-friction (`✦ no uploads. no servers. 100% local.`) | `index.html:L235-244` |
| **Logo Styling** | `22px` (navbar) / `24px` (footer), weight `900`, tracking `-0.04em`; footer turns `--yellow` on hover | `css/styles.src.css:L91-99`, `L1913-1923` |
| **PWA / Theme Color** | `#ffffff` (`#FFFFFF` in manifest), `display: standalone` | `index.html:L63`, `site.webmanifest:L24-26` |
| **Brand Links & Badges** | GitHub (`Star it on`), Email feedback (`Give feedback`), Product Hunt Featured SVG, `@unfollowaman` | `index.html:L196-225`, `L1052-1065` |
| **Favicon Suite** | SVG, ICO (`48x48`), PNG (`16`, `32`, `48`, `96`, `192`, `512`, `maskable-512`), Apple Touch Icon | `index.html:L57-62`, `site.webmanifest:L4-23` |

---

## 3. Complete Colour Palette

### 3.1 Core Design Tokens (`:root` in `css/styles.src.css:L3-15`)

| Token | HEX | RGB | Role | Primary Usage |
| :--- | :--- | :--- | :--- | :--- |
| `--yellow` | `#f5e642` | `rgb(245, 230, 66)` | **Primary Candy Accent** | Hover highlights (`.nav-link`, `.header-tool-shortcut`, `.drop-zone`, `.opt-pill`), primary CTAs (`.cta-yellow`), active tabs/cards (`.mode-tab.is-active`, `.position-card.active`, `.undo-btn`, `.preview-nav-btn`), tool badges, `.blog-cta-box`, `.about-closer` |
| `--pink` | `#f075c2` | `rgb(240, 117, 194)` | **Secondary Candy Accent** | Primary action CTAs (`.cta-pink`), tool badges (`EDIT PDF`, `COMPRESS`, `IMG → PDF`, `PDF → TEXT`, `DELETE PAGES`), FAQ open indicator, drag-target outline, flowchart `server` pill |
| `--mint` | `#3dd68c` | `rgb(61, 214, 140)` | **Success / Trust / Download Accent** | Download CTAs (`.cta-mint`, `.ep-export-btn`), `.hero-badge`, `.results-header`, `.progress-bar`, `.tcs-privacy-box`, `.compress-mode-card` checkmark, `.cmc-est-badge`, `.size-bar-used`, `.merged-source-num`, merge connector SVG stroke |
| `--sky-blue` | `#6dc8f3` | `rgb(109, 200, 243)` | **Tertiary Candy Accent** | Secondary action CTAs (`.cta-sky`), `.text-box-copy-btn`, `.trust-pill:hover` (`!important`), `SPLIT` badge, blog/about pills |
| `--cream` | `#fafae8` | `rgb(250, 250, 232)` | **Secondary Surface (Warm Paper)** | `.hero` background, `.trust-section` background, `.tool-card` background, `.ep-studio` shell, `.ep-tray`, `.editor-mode-selector`, `.privacy-flow-wrapper`, `.blog-tools-cta`, `.pull-quote`, alternating `.tool-content-section` |
| `--white` | `#ffffff` | `rgb(255, 255, 255)` | **Primary Canvas / Card Surface** | `body`, `.navbar`, `.how-it-works`, `.tools-grid-section`, `.drop-zone`, `.options-bar`, `.opt-pill`, `.preview-page-card`, `.tcs-faq`, `.editor-modal` |
| `--black` | `#0d0d0d` | `rgb(13, 13, 13)` | **Primary Ink, Borders, Shadows, Dark Surface** | Body text, all `--border-std` strokes, `--shadow-hard`, `.footer` background, `.tool-card-icon-wrapper`, `.github-star-btn`, `.feedback-btn`, `.toast` background, active `.opt-pill` & `.ep-tool.is-active` |
| `--red` | `#e8302a` | `rgb(232, 48, 42)` | **Semantic Danger / Destructive** | `.img-thumb-remove`, `.ep-delete-btn`, `.editor-obj-handle.delete`, `.toast-error` left border, `.fc-lane.server .fc-step.risk` border |
| `--amber` | `#f5a623` | `rgb(245, 166, 35)` | **Semantic Warning** | `.toast-warning` left border, `.drop-zone.drop-warning` border (`!important`) |
| `--light-blue` | `#d9edf7` | `rgb(217, 237, 247)` | **Unused Surface Token** | Defined in `:root` (`L11`); **not referenced anywhere** in CSS, HTML, or JS |
| `--line` | `#dcdcd4` | `rgb(220, 220, 212)` | **Subtle Divider** | `.tool-content-section` top divider (`1px solid var(--line)`), `.merged-source-img`/`.merged-source-icon` border, `.fname-edit` dashed underline |
| `--blush-pink` | `#f5c8e8` | `rgb(245, 200, 232)` | **Soft Alert / Negative Marker** | `.privacy-never-list li::before` (`✕` circle background) |

### 3.2 Neutral & Text Hierarchy Colours (Hardcoded)

| HEX / Value | RGB / RGBA | Observed Usage & Source |
| :--- | :--- | :--- |
| `#000` / `#000000` | `rgb(0, 0, 0)` | Pure black fallbacks (`--shadow-std` fallback, `.protect-preview-card`), `.color-pill-black`, default drawing/ink color (`sign-pdf.js:L11`, `pdf-editor.js:L77`), `.editor-sticky-note` border/shadow (`edit-pdf/index.html:L982-985`) |
| `#111` | `rgb(17, 17, 17)` | `.editor-text-textarea` text, `.text-page-select` text, `.pdf-text-page-sheet:focus-within` border (`edit-pdf/index.html:L328, L356, L401`) |
| `#1e293b` | `rgb(30, 41, 59)` | `.pdf-text-page-body` document text (`edit-pdf/index.html:L440`) |
| `#222222` | `rgb(34, 34, 34)` | `.tcs-faq-a` answer copy (`styles.src.css:L2471`), `.github-star-btn:hover` (`L2993`) |
| `#333` | `rgb(51, 51, 51)` | `.privacy-warning-body` (`L2641`), `.blog-post-body p/li` (`L2791, L2811`), `#sign-clear-btn` inline (`sign-pdf/index.html:L454`), `pdf-compress.js:L335` neutral savings message |
| `#374151` | `rgb(55, 65, 81)` | `.text-editor-page-jumper`, `.pdf-text-page-badge` (`edit-pdf/index.html:L342, L421`) |
| `#444` | `rgb(68, 68, 68)` | `.converter-desc` (`L703`), `.position-preview::after` (`L979`), `.tcs-body` (`L2295`) |
| `#4b5563` | `rgb(75, 85, 99)` | `.thumb-action-btn` & `.thumb-num-badge` (`L3628, L3642`), `.text-jumper-label` (`edit-pdf/index.html:L347`) |
| `#555` | `rgb(85, 85, 85)` | `.dz-subtext` (`L776`), `.preview-count` (`L1014`), `.img-thumb-page-count` (`L1243`), `.tcs-step-desc` (`L2331`), `.cmc-desc` (`L4311`), `.editor-prop-item label` (`edit-pdf/index.html:L623`) |
| `#666` | `rgb(102, 102, 102)` | `.tagline` (`L116`), `.hero-sub` (`L232`), `.img-add-more-subtitle` (`L1314`), `.tool-card-desc` (`L2241`), `.tcs-use-case-desc` (`L2383`), `.fc-title` (`L4488`), server-flow callout (`privacy-policy/index.html:L157`) |
| `#777` | `rgb(119, 119, 119)` | `.cmc-est-label` (`L4356`), `.size-bar-labels` (`L4394`) |
| `#888` | `rgb(136, 136, 136)` | `.dz-formats` (`L791`), `.img-reorder-hint` (`L1181`), `.img-thumb-page-count.is-loading` (`L1249`), `.blog-post-date` (`L2772`), `.download-filename` (`L4411`), `pdf-to-img.js:L228` |
| `#94a3b8` / `#9ca3af` | `rgb(148, 163, 184)` / `rgb(156, 163, 175)` | `.pdf-text-page-meta`, `.pdf-text-page-footer`, `.pdf-text-page-body:empty::before` (`edit-pdf/index.html:L430, L451, L461`) |
| `#999` | `rgb(153, 153, 153)` | `.fc-arrow` (`styles.src.css:L4499`) |
| `#ccc` | `rgb(204, 204, 204)` | `.pipe` (`L109`), `.signature-canvas` & `#sign-type-preview` (`sign-pdf/index.html:L197, L264`), upload previews, server-flow callout border (`privacy-policy/index.html:L157`) |
| `#d1d5db` / `#ddd` / `#e2e8f0` / `#e5e7eb` / `#eee` / `#f0f0f0` / `#f3f4f6` / `#f7f7f5` / `#fafaf9` / `#fbfbf6` | Various light neutrals | Editor workspace surfaces (`.ep-stage` `#eceff4`, `.editor-sidebar` `#eef2f6`, `.editor-sidebar-header` `#dbe0e6`, `.thumb-card.active` `#dbe4f0`, `.tool-group` `#eceae2`, `.editor-single-toolbar` `#f7f7f5`, `.pdf-text-page-header` `#fafaf9`), `.progress-track` (`#eee`), `.wm-scope-btn-sec` (`#e2e8f0`), `.protect-card-frame` (`#f0f0f0`), `.flowchart` (`#fbfbf6`) |
| `rgba(255,255,255, 0.5 / 0.6 / 0.1)` | White alphas on `#0d0d0d` | `.footer-copy` (`0.5`), `.footer-link` (`0.6`), `.footer-container` border & `.tool-card-icon-wrapper` border (`0.1`) |

### 3.3 Semantic Colours (Actual Implementation vs. Token Intent)

| State | Primary Token | Additional Hardcoded Values Observed |
| :--- | :--- | :--- |
| **Success / Safe** | `--mint` (`#3dd68c`, `rgb(61, 214, 140)`) | `#0e5c37` (`.compress-results-area .result-savings`, `.fc-lane.client .fc-step.safe` text), `#1d8f57` (`.fc-step.safe` border), `#e8fbf1` (`.fc-step.safe` bg), `#16b86b` / `#15b86b` / `#5de69a` / `#51df8d` / `#39d98a` / `#12a86b` / `#dff8ea` / `#009957` (3D download step visual), `#10b981` (editor green swatch) |
| **Error / Danger** | `--red` (`#e8302a`, `rgb(232, 48, 42)`) | `#c9221d` (`.ep-delete-btn:hover`), `#d9383a` (`--red` fallback in `.is-error`), `#ff4444` (`.delete-handle` in `sign-pdf`), `#ef4444` (`.thumb-action-btn.del-btn:hover` & editor swatch), `#7a1020` & `#ffe9ef` (`.fc-lane.server .fc-step.risk`), `red` CSS keyword (`#unlock-error` inline in `tools/unlock-pdf/index.html:L360`) |
| **Warning / Notice** | `--amber` (`#f5a623`, `rgb(245, 166, 35)`) | `#fff4d9` (`.privacy-warning-box`), `#fff3cd` bg + `#856404` text (`#ocr-notice` in `pdf-to-text/index.html:L338-339`, `#text-editor-notice` in `edit-pdf/index.html:L1350`), `#fff9e0` (`.fc-step.action`), `#f59e0b` (editor amber swatch) |
| **Active / Selection / Focus Blue** | *(No `:root` token)* | `#138deb` (`rgb(19, 141, 235)` — `.editor-obj.selected`, `.editor-selection-marquee`, `.multi-select-count-badge`, `.editor-text-textarea:focus`, `.text-page-select:focus`, `.swap-arrows`), `#3b82f6` (`rgb(59, 130, 246)` — `.thumb-card.active`, `.thumb-add-page-btn`, editor swatch), `#2563eb` (`.thumb-add-page-btn:hover`, `add-watermark.js` selection box), `#0870c9` / `#dff0ff` / `#58aef4` / `#cfefff` / `#78c6ff` (step 2 convert 3D visual) |

### 3.4 Tool-Specific & Feature Palettes

- **Signature Ink Pills** (`.color-pill-*`, `styles.src.css:L866-905`): `#000` (`Black`), `#0000ff` (`Blue`), `#ff0000` (`Red`), `#008000` (`Green`).
- **PDF Editor Text/Shape Swatches** (`tools/edit-pdf/index.html:L1247-1292`):
  - Text/Shape Colors: `#000000`, `#ef4444`, `#3b82f6`, `#10b981`, `#f59e0b`, `#8b5cf6`.
  - Background/Fill Swatches: `#ffffff`, `#fef08a` (also `.editor-sticky-note` fill), `#bbf7d0`, `#bfdbfe`, `#fbcfe8` (text bg only), `#000000` (shape fill only).
- **Page Delete Particle Disintegration** (`js/page-delete-undo.js:L40-49`): `#ff70a6`, `#70d6ff`, `#ff9770`, `#ffd670`, `#e9ff70`, `#3a86ff`, `#000000`, `#ffffff`.
- **Protect PDF Badge Fallbacks** (`styles.src.css:L4119, L4124`): `--mint` fallback `#88f0d0`, `--pink` fallback `#ff90e8` (unused at runtime since `:root` defines `--mint` and `--pink`, but inconsistent with `:root` values).

---

## 4. Typography & Font Hierarchy

### 4.1 Font Families

| Font Stack | Usage Scope | Loading Mechanism | Source |
| :--- | :--- | :--- | :--- |
| `"Bricolage Grotesque", sans-serif` | `--font-display` & `--font-body` across entire app | Google Fonts (`opsz 12..96`, `wght 400..900`, `display=swap`, preloaded) | `css/styles.src.css:L16-17, L40`; `index.html:L104-117` |
| `"Poppins", "Anek Devanagari", sans-serif` | `.text-box-output` (PDF-to-Text output textarea) | Local `@font-face` (`assets/fonts/Poppins-Regular.ttf`, `weight: normal`) in `css/fonts.css` + Google Fonts `Anek Devanagari` (`400..700`) & `Poppins` (`400..600`) on `tools/pdf-to-text/index.html` | `css/fonts.css:L1-6`, `css/styles.src.css:L1750`, `tools/pdf-to-text/index.html:L175` |
| `"Dancing Script", cursive` | Signature typing preview (`#sign-type-preview`) | Google Fonts (`Dancing Script`) on `sign-pdf` and `edit-pdf` | `tools/sign-pdf/index.html:L189, L258`, `tools/edit-pdf/index.html:L203, L1462` |
| `-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif` | `.pdf-text-page-body` (in-browser editable PDF document sheets) | System UI stack | `tools/edit-pdf/index.html:L437` |
| `monospace` | `textarea.raw-text-input` | Browser default monospace | `tools/text-to-pdf/index.html:L189` |

### 4.2 Type Scale, Weights, Line Heights & Letter Spacing

| Role / Element | `font-size` | `font-weight` | `line-height` | `letter-spacing` | Transform | Source |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Hero Headline** | `clamp(48px, 6vw, 80px)` (mobile: `clamp(40px, 10vw, 56px)`) | `900` | `1` | `-0.04em` | — | `styles.src.css:L222-226, L2102` |
| **Section Headline** (`.section-headline`) | `clamp(32px, 4vw, 52px)` | `900` | `1.05` | `-0.03em` | — | `styles.src.css:L266-270` |
| **Trust Headline** (`.trust-headline`) | `clamp(28px, 4vw, 48px)` | `700` | `1.05` | `-0.03em` | — | `styles.src.css:L1833-1836` |
| **Tool Content H2** (`.tcs-headline`) | `clamp(24px, 3vw, 36px)` | `900` | `1.1` | `-0.03em` | — | `styles.src.css:L2278-2281` |
| **Blog Post H2** (`.blog-post-body h2`) | `clamp(20px, 2.5vw, 26px)` | `800` | inherited (`1.5`) | `-0.02em` | — | `styles.src.css:L2776-2779` |
| **Blog CTA / Explore Title** | `24px` | `800` | inherited (`1.5`) | — | — | `styles.src.css:L3150, L3234` |
| **Footer Brand Logo** | `24px` | `900` | inherited | `-0.04em` | — | `styles.src.css:L1914-1917` |
| **Navbar Logo** | `22px` | `900` | `1` (`.logo-text`) | `-0.04em` | — | `styles.src.css:L95-98, L106` |
| **Drop Zone Headline** | `22px` | `800` | inherited | `-0.02em` | — | `styles.src.css:L769-771` |
| **Compress Savings / Est Size** | `22px` | `900` | `1.1` (`.cmc-est-size`) | — | — | `styles.src.css:L4339-4342, L4367` |
| **Tool Card / Step / Featured Blog Title / Modal Title** | `20px` | `800` (`900` on `.step-title`, `.editor-modal-title`) | `1.08` (`.step-title`) | `-0.02em` (`.tool-card-title`), `-0.045em` (`.step-title`) | — | `styles.src.css:L355-358, L2234-2236, L2902`; `edit-pdf:L1025-1026` |
| **Subheadline / Blog H3 / Privacy Title / Compress Mode Title** | `18px` | `800` (`700` on `.blog-post-body h3`) | inherited | `-0.02em` (`.tcs-subheadline`) | — | `styles.src.css:L2286-2288, L2495, L2515, L2581, L2783, L4304` |
| **Pull Quote** | `17px` | `700` (italic) | `1.55` | — | — | `styles.src.css:L4481-4484` |
| **Compress Action / Download Btn** | `17px` | `800` | inherited | — | — | `styles.src.css:L4221, L4401` |
| **CTA Button** (`.cta-btn`) | `16px` | `700` | inherited | — | — | `styles.src.css:L1785-1786` |
| **Converter Desc / Blog Body / Results Title / FAQ Q** | `16px` | `400`–`800` (`800` on `.results-title`, `.tcs-faq-q`) | `1.6` (`.converter-desc`), `1.8` (`.blog-post-body p`), `1.75` (`li`) | `-0.01em` (`.tcs-faq-q`) | — | `styles.src.css:L702-705, L1612, L2414-2417, L2789-2811` |
| **Body / Step / TCS / Drop Subtext / Privacy List** | `15px` | `400`–`700` | `1.48` (`.step-body`), `1.75` (`.tcs-body`), `1.65` (editor body) | — | — | `styles.src.css:L364-365, L775, L2293-2294, L2598`; `edit-pdf:L438-439` |
| **FAQ Answer** | `14.5px` | `500` | `1.7` | — | — | `styles.src.css:L2468-2470` |
| **Base Body / Hero Sub / Inputs / Trust Pill / Reset / Toast / Card Desc** | `14px` | `400`–`800` | `1.5` (`body`), `1.6` (`.hero-sub`, `.tool-card-desc`), `1.75` (`.tcs-privacy-body`) | — | — | `styles.src.css:L43, L230-233, L911, L1763, L1875, L2022, L2240-2242, L2500` |
| **Nav Shortcuts / Nav Link / Opt Pill / Badge / Footer Link** | `13px` | `600`–`800` | `1.15`–`1.3` | `0.04em` (`.fc-title`) | — | `styles.src.css:L130, L162, L217, L831, L2548, L2728` |
| **Badges, Labels, Footer Cols, Ep Header Btns** | `12px` | `700`–`800` | `1.2`–`1.4` | `0.05em` (`.converter-badge`), `0.06em` (`.blog-post-date`), `0.08em` (`.footer-col-title`) | `uppercase` on `.converter-badge`, `.footer-col-title`, `.blog-post-date`, `.privacy-flow-step-num` (`11px`) | `styles.src.css:L687-690, L1930-1933, L2768-2771, L3864-3865` |
| **Micro Labels / Card Badges / Ep Tool Label / Thumb Counts** | `11px` | `500`–`800` | `1` (`.ep-tool-label`) | `0.05em` (`.tool-card-badge`) | `uppercase` on `.tool-card-badge` | `styles.src.css:L1171, L1233, L2227-2230, L3312, L4354-4358` |
| **Smallest Labels (File Thumb / Result Label / Mobile Ep Tool)** | `10px` (`9px` mobile `.ep-tool-label`, `.blog-card-badge`) | `600`–`800` | `1.2`–`1.35` | `0.5px` (`.merged-master-badge`) | — | `styles.src.css:L1221, L1343, L1527, L1650, L2920, L3419, L3453` |
| **Option Group Label** (`.option-label`) | `0.8rem` (`12.8px` at default `16px`) | `800` | inherited | `0.05em` | `uppercase` | `styles.src.css:L814-817` |

> **Unstyled Headings**: Tool pages apply `<h1 class="converter-title">` (`tools/*/index.html`), `tools/index.html` applies `<h1 class="section-title">` and `<p class="section-desc">`, and `blog/index.html` & blog posts use bare `<h1>`. None of `.converter-title`, `.section-title`, or `.section-desc` have font-size rules in `css/styles.src.css`, so they fall back to browser UA defaults (`2em` for `<h1>`, `1em` for `<p>`).

---

## 5. Visual Hierarchy & Brand Consistency

### Page-Level Section Rhythm
1. **Sticky Top Navbar** (`#ffffff`, `2px solid #0d0d0d` bottom border, `z-index: 100`).
2. **Hero / Tool Workspace**:
   - Homepage Hero uses `#fafae8` (`--cream`) background with a `2px solid #0d0d0d` bottom border (`css/styles.src.css:L189-192`).
   - Tool pages use `#ffffff` background, centered `.section-inner` (`max-width: 1200px`), `.converter-header` (uppercase badge + H1), `.drop-zone`, collapsible `.options-bar` / `.preview-area`, `.progress-area`, and `.results-area`.
3. **Educational / SEO Sections** (`.tool-content-section`): Alternating `#ffffff` (odd) and `#fafae8` (even) bands separated by `1px solid #dcdcd4` (`--line`), with `2px solid #0d0d0d` on the first section (`css/styles.src.css:L2262-2276`).
4. **Site Footer**: Full-bleed `#0d0d0d` dark anchor band (`css/styles.src.css:L1900-2003`).

### CTA & Badge Colour Hierarchy
- **Homepage Hero 9-Button Grid** (`index.html:L257-275`) + `More tools ↓` (`cta-cream`): Distributes `--yellow` (2), `--pink` (4), `--mint` (2), `--sky-blue` (2), plus `--cream` (1).
- **Tool Page Primary vs. Download CTAs**: Typically `--pink` or `--yellow` for primary conversion triggers (`Merge PDFs →`, `Split Pages →`, `Compress PDF →`, `Protect PDF →`, `Add Page Numbers →`, `Convert All Pages →`) and `--mint` for final download actions (`Download PDF`, `Download All as ZIP 📦`, `.ep-export-btn`). Exceptions exist (e.g., `images-to-pdf` uses `cta-pink` for Download PDF; `add-watermark` and `sign-pdf` use `cta-yellow` for Download).
- **Badge Color Mismatch**: `add-page-numbers` and `sign-pdf` use `--mint` badges on `index.html` (`L648, L871`) but `--yellow` badges on their own tool pages (`tools/add-page-numbers/index.html:L284`, `tools/sign-pdf/index.html:L340`).
