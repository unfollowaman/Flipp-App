# 02 — Flipp Visual Foundations

> Exact CSS measurements for shadows, borders, outlines, radii, spacing, container dimensions, and z-index layering across `css/styles.src.css`, `<style>` blocks, inline HTML styles, and JS-injected styles.

---

## 1. Box Shadows & Text Shadows

### 1.1 Tokenized Shadows (`css/styles.src.css:L23-24`)

| Token | Declaration | Usage |
| :--- | :--- | :--- |
| `--shadow-hard` | `4px 4px 0px #0d0d0d` | Hover lift on `.nav-link`, `.img-thumb-card`, `.img-add-more-card`, `.reset-btn`, `.cta-btn`, `.tool-card`, `.tcs-use-case-card`, `.trust-pill`; resting state on `.text-box-container`, `.privacy-flow-wrapper`, `.privacy-flow-step`, `.privacy-never-card`, `.privacy-warning-box`, `.editor-sidebar`, `.ep-studio`, `.toast`, `.editor-modal`, `.compress-mode-card.selected`, `.nav-link[aria-current="page"]` |
| `--shadow-soft` | `0 8px 32px rgba(0, 0, 0, 0.12)` | Defined in `:root` (`L24`); **not referenced anywhere** in CSS |
| `--shadow-sm` *(undefined)* | Fallback `2px 2px 0 var(--black)` in `.preview-nav-btn` (`L1091`); **no fallback** in `.editor-text-textarea` (`edit-pdf/index.html:L324`) and `.text-page-select` (`L358`) | Resolves to `none`/invalid where no fallback is provided |
| `--shadow-std` *(undefined)* | Fallback `4px 4px 0 #000` in `.protect-preview-card` (`L4100`) | Uses `#000` instead of `#0d0d0d` |

### 1.2 Hard-Offset Brutalist Shadow Scale

All hard shadows use `0px` blur and `0px` spread with `#0d0d0d` (`var(--black)`) unless noted:

| Shadow Value | Elements & States | Source |
| :--- | :--- | :--- |
| `none` / `0 0 0 var(--black)` | `.undo-btn:disabled`, `.preview-nav-btn:disabled`, `.result-download-btn:active`, `.text-box-copy-btn:active`, `.ep-export-btn:active`, `.footer-ph-badge img`, `.compress-action-btn`, `.compress-download-btn` | `styles.src.css:L1046, L1109, L1684, L1737, L2970, L3896, L4226, L4405` |
| `1px 1px 0 var(--black)` | `.opt-pill:active`, `.undo-btn:active`, `.preview-nav-btn:active`, `.img-add-more-icon`, `.result-download-btn`, `.cta-btn:active`, `.tcs-faq-item.open .tcs-faq-q::after`, `.pdf-page-header`, `.cmc-check`, `.cmc-icon`, `.blog-tools-cta-pill` (`L4578`) | `styles.src.css:L853, L1039, L1103, L1302, L1665, L1806, L2456, L3731, L4279, L4300, L4578` |
| `1.5px 1.5px 0 var(--black)` | `.position-card`, `.tcs-faq-q::after`, `.blog-card-icon`, `.blog-card:active`, `.cmc-est-box`, `.mode-tab.is-active` (`edit-pdf/index.html:L254`) | `styles.src.css:L940, L2443, L2845, L2868, L4326` |
| `1.5px 1.5px 0 rgba(13, 13, 13, 0.25)` | `.ep-studio .thumb-add-page-btn` | `styles.src.css:L3950` |
| `2px 2px 0 var(--black)` | `.header-tool-shortcut:hover`, `.opt-pill:hover/:focus-visible/.active`, `.undo-btn`, `.preview-nav-btn` (fallback), `.result-img-card`, `.text-box-copy-btn:hover`, `.footer-social-img` (`#0d0d0d`), `.blog-tools-cta-pill` (`L3213`), `.ep-export-btn`, `.ep-studio .thumb-card.active`, `.ep-studio .pdf-page-header`, `.compress-mode-card`, `.editor-btn.active` (`#000`), `.editor-sticky-note` (`#000`) | `styles.src.css:L149, L843, L849, L858, L1029, L1091, L1627, L1732, L1988, L3213, L3887, L3944, L3999, L4253`; `edit-pdf:L601, L985` |
| `2.5px 2.5px 0 var(--black)` | `.position-card.active`, `.result-download-btn:hover` | `styles.src.css:L961, L1680` |
| `3px 3px 0 var(--black)` | `.drop-zone`, `.opt-pill.active:hover`, `.range-input:focus`, `.undo-btn:hover`, `.preview-nav-btn:hover`, `.wm-scope-prompt`, `.results-header`, `.ep-export-btn:hover`, `.ep-studio .pagezoom-pill`, `.pull-quote` | `styles.src.css:L722, L863, L924, L1035, L1099, L1119, L1609, L3892, L3992, L4477` |
| `3.5px 3.5px 0 var(--black)` | `.position-card:hover/:focus-visible`, `.blog-card` | `styles.src.css:L952, L957, L2853` |
| `4px 4px 0 var(--black)` | `--shadow-hard`, `.options-bar`, `.tcs-faq`, `.blog-cta-box`, `.blog-tools-cta` (`L3147`), `textarea.raw-text-input` (`text-to-pdf:L192`), `#pdf-options` (`pdf-to-word:L289`, `#000`) | `styles.src.css:L23, L800, L2393, L2820, L3147` |
| `4px 0 0 rgba(13, 13, 13, 0.16)` | `.ep-studio .editor-sidebar` mobile slide-over drawer (`max-width: 600px`) | `styles.src.css:L4067` |
| `5px 5px 0 var(--black)` | `.result-img-card:hover` | `styles.src.css:L1634` |
| `6px 6px 0 var(--black)` | `.drop-zone:hover`, `.drop-zone:focus-visible`, `.blog-card:hover` | `styles.src.css:L743, L749, L2859` |
| `8px 8px 0 var(--black)` | `.drop-zone.drag-over` | `styles.src.css:L754` |

### 1.3 Soft, Glow, Ring & Hybrid Shadows

| Shadow Declaration | Element | Source |
| :--- | :--- | :--- |
| `0 28px 70px rgba(15, 23, 42, 0.1), 0 10px 26px rgba(15, 23, 42, 0.06), inset 0 1px 0 rgba(255, 255, 255, 0.9)` | `.step-card` (hover increases to `0 34px 80px ... 0.13, 0 14px 30px ... 0.08`) | `styles.src.css:L298-301, L320-323` |
| `0 18px 35px rgba(15, 23, 42, 0.18), inset 0 2px 2px rgba(255, 255, 255, 0.85)` | `.file-3d`, `.format-tile`, `.download-tray` | `styles.src.css:L418-420` |
| `0 8px 16px rgba(239, 72, 85, 0.28), inset 0 2px 2px rgba(255, 255, 255, 0.55)` | `.badge-red` | `styles.src.css:L479-481` |
| `0 14px 24px rgba(22, 184, 107, 0.34), inset 0 2px 2px rgba(255, 255, 255, 0.55)` | `.success-check` | `styles.src.css:L599-601` |
| `0 10px 24px rgba(15, 23, 42, 0.08)` | `.conversion-chip` | `styles.src.css:L556` |
| `-7px 7px 14px rgba(15, 23, 42, 0.1)` | `.file-fold` | `styles.src.css:L440` |
| `0 6px 14px rgba(247, 189, 48, 0.28)` | `.ray` | `styles.src.css:L646` |
| `0 4px 12px rgba(0, 0, 0, 0.15), 0 2px 4px rgba(0, 0, 0, 0.1)` | `.tool-card-icon-wrapper`, `.blog-tools-cta-icon-wrapper` | `styles.src.css:L2186-2188, L3185-3187` |
| `0 0 16px rgba(61, 214, 140, 0.55), 0 0 32px rgba(61, 214, 140, 0.25)` | `.merged-source-card` (hover: `20px`/`0.75` and `40px`/`0.35`) | `styles.src.css:L1420, L1426` |
| `var(--shadow-hard), 0 0 20px rgba(61, 214, 140, 0.35)` | `.merged-master-card` & stage master cards (`.split-master-card:hover`: `26px` / `0.55`) | `styles.src.css:L1509, L1517` |
| `0 4px 14px rgba(0, 0, 0, 0.12)` | `#split-preview-start`, `#split-preview-end` | `styles.src.css:L2704` |
| `0 4px 16px rgba(0, 0, 0, 0.08)` | `.pagezoom-pill` (base, overridden in `.ep-studio`) | `styles.src.css:L3327`; `edit-pdf:L730` |
| `0 8px 24px rgba(0, 0, 0, 0.12)` | `.pdf-page-wrapper` | `edit-pdf/index.html:L691` |
| `0 4px 18px rgba(0, 0, 0, 0.08), 0 1px 3px rgba(0, 0, 0, 0.05)` | `.pdf-text-page-sheet` (hover `6px 24px`/`0.12`; focus `8px 28px`/`0.14` + `0 0 0 2px rgba(255, 212, 59, 0.5)`) | `edit-pdf/index.html:L390, L398, L402` |
| `0 2px 6px rgba(0, 0, 0, 0.05)` | `.editor-single-toolbar` | `edit-pdf/index.html:L506` |
| `0 2px 6px rgba(0, 0, 0, 0.08)` / `0 2px 8px rgba(0, 0, 0, 0.12)` | `.thumb-card-canvas-wrap` / `.thumb-floating-toolbar` | `styles.src.css:L3595, L3614` |
| `0 2px 6px rgba(59, 130, 246, 0.3)` | `.thumb-add-page-btn` | `styles.src.css:L3655` |
| `0 0 0 3px var(--pink)` | `.img-thumb-card.drag-target` | `styles.src.css:L1210` |
| `0 0 0 3px #fde047` | `.thumb-card.drag-over` | `styles.src.css:L3582` |
| `0 0 0 1px #3b82f6` | `.thumb-card.active` (overridden in `.ep-studio` to `2px 2px 0 var(--black)`) | `styles.src.css:L3573, L3944` |
| `0 0 0 3px rgba(19, 141, 235, 0.2)` | `.editor-text-textarea:focus` | `edit-pdf/index.html:L333` |
| `0 0 0 4px var(--mint, #70d6ff)` | JS restoration pop-in ring in `animatePageRestoration` | `js/page-delete-undo.js:L201` |
| `0 0 0 1px var(--white)` | `.color-swatch.active` | `styles.src.css:L3495`; `edit-pdf:L669` |

### 1.4 Inset Shadows & Text Shadows

- **Inset highlights/wells**:
  - `.step-card`: `inset 0 1px 0 rgba(255, 255, 255, 0.9)` (`0.95` on hover), plus `.step-card::before` `inset: 1px` gradient overlay (`styles.src.css:L301, L309, L323`).
  - `.step-num`: `inset 0 1px 0 rgba(255, 255, 255, 0.8)` (`L342`).
  - `.drop-target`: `inset 0 18px 30px rgba(255, 225, 102, 0.18)` (`L510`).
  - `pulse-shadow` keyframe (`animations.css:L12-19`): animates `inset 0 0 0px rgba(0,0,0,0)` to `inset 0 0 16px rgba(0,0,0,0.08)` on `.drop-zone.drag-over`.
- **Text shadows** (used exclusively in Homepage "How it works" 3D step illustrations):
  - `.file-badge, .format-tile, .mini-badge`: `0 2px 2px rgba(0, 0, 0, 0.16)` (`L465`).
  - `.upload-arrow-3d`: `0 10px 18px rgba(217, 139, 4, 0.28), 0 2px 0 #ffd777` (`L492-494`).
  - `.swap-arrows`: `0 8px 14px rgba(19, 141, 235, 0.26)` (`L537`).
  - `.download-tray span`: `0 4px 8px rgba(0, 0, 0, 0.18)` (`L618`).
  - `.sparkle::before`: `0 4px 12px rgba(120, 198, 255, 0.45)` (`L630`).

---

## 2. Borders, Outlines & Inset Treatments

### 2.1 Border Thickness & Styles

| Width & Style | Color | Usage | Source |
| :--- | :--- | :--- | :--- |
| `2px solid` (`--border-std`) | `#0d0d0d` (`var(--black)`) | Default border across navbar bottom, hero bottom, sections, cards, buttons, pills, inputs, progress bars, modals, toasts, `.flowchart`, `textarea.raw-text-input` | `styles.src.css:L18` |
| `2.5px dashed` | `var(--black)` | `.drop-zone` resting state (switches to `border-style: solid` on `.drag-over` and `var(--amber) !important` on `.drop-warning`) | `styles.src.css:L711, L753, L2043` |
| `2px dashed` | `var(--black)` / `rgba(15, 23, 42, 0.48)` | `.img-add-more-card` (solid on hover/drag-over), `.drop-target` | `styles.src.css:L503, L1258, L1280` |
| `3px solid` | `#000` | `#pdf-options` container (`tools/pdf-to-word/index.html:L289`) | `pdf-to-word/index.html:L289` |
| `1.5px solid` | `var(--black)` / `#000` | `.header-tool-shortcut` (transparent resting, `--black` hover), `.position-preview`, `.img-add-more-icon`, `.img-thumb-remove`, `.img-thumb-num`, `.merged-source-num`, `.result-download-btn`, `.tcs-faq-q::after`, `.tcs-faq-a` (top border transparent -> `--black`), `.ep-title-wrap`, `.ep-history`, `.ep-tray`, `.color-swatch`, `.ep-pages-btn`/`.ep-export-btn`/`.dl-btn`/`.share-btn`, `.protect-card-badge`, `.protect-card-frame`, `.cmc-est-badge`, `.fc-lane-label`, `.fc-step`, `#split-n-*`, `.mode-tab` (transparent -> `--black`), `.stat-badge`, `.ep-mode-pill`, `.editor-sticky-note`, `.sig-canvas` | `styles.src.css:L136, L969, L1295, L1322, L1340, L1436, L1659, L2440, L2472, L3250, L3478, L3857, L4112, L4133, L4348, L4492`; `edit-pdf:L225, L285, L783, L982, L1029` |
| `1.5px dashed` | `var(--line)` / `#138deb` | `.fname-edit` bottom border (`edit-pdf:L514`), `.editor-selection-marquee` (`styles.src.css:L3667`) | `styles.src.css:L3667`, `edit-pdf:L514` |
| `1px solid` | `var(--black)` / `#ccc` / `#d1d5db` / `#e5e7eb` / `var(--line)` / alphas | `.preview-page-label` top, `.img-thumb-label` top, `.result-img-actions` top, `.merged-source-img` (`--line`), `.tool-content-section` top (`--line`), `.footer-container` bottom (`rgba(255,255,255,0.1)`), `.step-card` (`rgba(15,23,42,0.1)`), `.tool-card-icon-wrapper` (`rgba(255,255,255,0.1)`), `.ep-tool` right (`rgba(13,13,13,0.2)`), `#split-preview-start/end` (`#ddd`), `.pagezoom-pill` (`#e5e7eb`), `.pdf-page-wrapper` (`#d1d5db`), `.signature-canvas` (`#ccc`), `.thumb-floating-toolbar` (`#d1d5db`) | `styles.src.css:L289, L1174, L1223, L1452, L1646, L1908, L2189, L2266, L2701, L3305, L3321, L3594, L3611` |
| `1px dashed` | `transparent` / `#e2e8f0` | `.signature-overlay` & `.editor-obj` (transparent until `.selected` -> `#000` / `#138deb`, `.is-resizing` -> `solid var(--black)`), `.pdf-text-page-footer` top (`#e2e8f0`) | `sign-pdf:L207, L213`; `edit-pdf:L460, L894, L897, L959` |
| **Directional Accent Borders** | `4px solid` (`toast`) / `6px solid` (`pull-quote`) | `.toast-success` (`--mint`), `.toast-error` (`--red`), `.toast-warning` (`--amber`), `.pull-quote` (`--black`) | `styles.src.css:L2029, L2032, L2035, L4475` |

### 2.2 Focus Outlines

| Selector | Focus Declaration | Source |
| :--- | :--- | :--- |
| `.header-tool-shortcut:focus-visible` | `outline: 2px solid var(--black); outline-offset: 2px;` | `styles.src.css:L151-154` |
| `.ep-title-wrap:focus-within` | `outline: 2px solid var(--black); outline-offset: 1px;` | `styles.src.css:L3255-3258` |
| `.ep-history-btn:focus-visible`, `.ep-tool:focus-visible` | `outline: 2px solid var(--black); outline-offset: -4px;` (`.ep-tool.is-active` switches to `var(--white)`) | `styles.src.css:L3302, L3309-3310` |
| `.color-swatch.active`, `[aria-pressed="true"]` | `outline: 2px solid var(--black); outline-offset: 1px;` | `styles.src.css:L3492-3493` |
| `.opt-pill:focus-visible`, `.position-card:focus-visible`, `.result-download-btn:focus-visible` | `outline: 3px solid var(--black); outline-offset: 2px;` | `styles.src.css:L846-848, L954-956, L1686-1688` |
| `.blog-card:focus-visible`, `.blog-tools-cta-item:focus-visible` | `outline: 3px solid var(--black); outline-offset: 3px;` | `styles.src.css:L2871-2873, L3199-3201` |
| `.drop-zone:focus-visible` | `outline: 3px solid var(--black); outline-offset: 4px;` | `styles.src.css:L746-748` |
| `.tcs-faq-q:focus-visible` | `outline: 3px solid var(--black); outline-offset: -3px;` (inset focus ring) | `styles.src.css:L2428-2430` |
| `.range-input:focus/:focus-visible` | `outline: none; box-shadow: 3px 3px 0 var(--black);` | `styles.src.css:L921-925` |
| `.img-add-more-card:focus-visible` | `outline: none; background: var(--yellow); border-style: solid; box-shadow: var(--shadow-hard);` | `styles.src.css:L1278-1284` |
| `.editor-text-textarea:focus` | `outline: none; border-color: #138deb; box-shadow: 0 0 0 3px rgba(19, 141, 235, 0.2);` | `edit-pdf/index.html:L330-334` |
| `.cta-btn`, `.reset-btn`, `.nav-link`, `.ep-pages-btn`, `.ep-export-btn` | No custom `:focus-visible` rule; relies on browser default focus ring | — |

---

## 3. Corner Radii & Curves (Rounded vs. Squared)

### 3.1 Radius Tokens (`css/styles.src.css:L19-22`)

| Token | Value | Shape Category | Applied To |
| :--- | :--- | :--- | :--- |
| `--radius-sm` | `6px` | Softened Square | `.header-tool-shortcut`, `.nav-link`, `.converter-badge`, `.opt-pill`, `.range-input`, `.position-card`, `.undo-btn`, `.wm-scope-btn` (overridden `4px`), `.wm-scope-prompt`, `.img-thumb-num`, `.merged-source-img`, `.merged-master-preview`, `.result-download-btn`, `.text-box-copy-btn`, `.reset-btn`, `.tool-card-badge`, `.sig-canvas`, `#split-n-*` |
| `--radius-md` | `10px` | Medium Rounded | `.text-pdf-input`, `.options-bar`, `.preview-page-card`, `.img-thumb-card`, `.img-add-more-card`, `.progress-area`, `.merged-source-card`, `.results-header`, `.result-img-card`, `.img-result-info`, `.text-box-container`, `.cta-btn`, `.footer-social-img`, `.toast`, `.privacy-flow-step`, `.tcs-use-case-card`, `.editor-sidebar`, `.cmc-est-box`, `.about-closer`, `.pull-quote`, `.ep-studio` (`max-width: 600px`) |
| `--radius-lg` | `16px` | Large Rounded | `.drop-zone`, `.merged-master-card` (& stage master cards), `.tool-card`, `.tcs-faq`, `.tcs-privacy-box`, `.privacy-flow-wrapper`, `.privacy-never-card`, `.privacy-warning-box`, `.blog-cta-box`, `.blog-tools-cta`, `.ep-studio`, `.editor-modal`, `.compress-mode-card` |
| `--radius-xl` | `24px` | Extra Large | Defined in `:root` (`L22`); **not referenced via `var(--radius-xl)`** (though `.step-card` hardcodes `24px` at `L290`) |
| `--border-radius-lg` *(undefined)* | Fallback `12px` | — | `.protect-preview-card` (`L4098`) |

### 3.2 Hardcoded Radii & Shape Taxonomy

- **Squared (`0px`)**: `.ep-studio .ep-tray`, `.ep-studio .editor-props-bar`, `.ep-studio .editor-sidebar`, `.ep-studio .editor-pages-scroll`, `.ep-tool` (`styles.src.css:L3305, L3904-3978`) — internal studio toolbars sit flush against the `16px`-rounded `.ep-studio` outer shell.
- **Crisp Micro (`2px`–`5px`)**: `2px` (`.editor-selection-marquee`), `3px` (highlight obj in `pdf-editor.js:L2234`), `4px` (`.wm-scope-btn`, `.thumb-card-canvas-wrap`, `.thumb-action-btn`, `.thumb-card-btn`, `.pdf-text-page-sheet`, `.pdf-text-page-badge`, `.signature-canvas`, `#sign-type-preview`, `.editor-prop-item input[type="color"]`), `5px` (`.mode-tab`).
- **Small (`6px`–`9px`)**: `6px` (`.position-preview`, `.footer-social-img.img-ig/.img-gmail`, `.thumb-floating-toolbar`, `.stat-badge`, `.ep-mode-pill`, `.editor-sticky-note`, `.pagezoom-pill button`), `7px` (`.tool-pill`), `8px` (`.mini-badge`, `.ep-title-wrap`, `.ep-history`, `.thumb-card`, `.ep-pages-btn`, `.ep-export-btn`, `#split-preview-start/end`, `.protect-card-frame`, `.compress-file-chip .file-chip-icon`, `.fc-step`, `raw-text-input`, `.editor-text-textarea`), `9px` (`.file-badge`, `.tcs-use-case-icon-wrap`, `.blog-card-icon`, `.tool-group`).
- **Medium (`10px`–`14px`)**: `10px` (`.ep-tray`, `.cmc-icon`, `.about-phil-icon`, `.compress-reset-btn`), `12px` (`.tool-card-icon-wrapper`, `.blog-tools-cta-icon-wrapper`, `.pdf-page-header`, `.compress-file-chip`, `.compress-action-btn`, `.compress-download-btn`, `.protect-preview-card` fallback), `14px` (`.conversion-chip`, `.flowchart`).
- **Large (`16px`–`24px`)**: `16px` (`.drop-target`, `.pagezoom-pill`), `17px`/`12px` (`.file-fold` `0 17px 0 12px`), `18px` (`.file-3d`, `.format-tile`, `.download-tray`), `20px` (`.protect-card-badge`), `23px` (`.step-card::before`), `24px` (`.step-card`).
- **Pills & Circles (`100px`, `999px`, `50%`)**:
  - `100px`: `.hero-badge`, `.progress-track`, `.progress-bar`, `.merged-master-badge`, `.trust-pill`, `.blog-tools-cta-pill`.
  - `999px`: `.step-num`, `.file-line`, `.ray`, `.split-preview-chip`, `.github-star-btn`, `.feedback-btn`, `.multi-select-count-badge`, `.ep-studio .pagezoom-pill`, `.file-chip-size`, `.cmc-est-badge`, `.size-bar`, `.fc-lane-label`.
  - `50%`: `.visual-glow`, `.success-check`, `.preview-nav-btn`, `.img-add-more-icon`, `.img-thumb-remove`, `.merged-source-num`, `.tcs-step-num`, `.tcs-faq-q::after`, `.privacy-never-list li::before`, `.color-swatch`, `.thumb-add-page-btn`, `.cmc-check`, `.resize-handle`, `.delete-handle`, `.editor-obj-handle`.

---

## 4. Spacing Scale, Padding & Margins

Flipp does not define `--space-*` CSS variables; spacing relies on consistent pixel multiples (predominantly an `8px` / `4px` base grid with `12px`, `16px`, `20px`, `24px`, `32px`, `40px`, `48px`, `64px`, `80px`).

### 4.1 Vertical Section Rhythm

| Context | Vertical Padding / Margin | Source |
| :--- | :--- | :--- |
| Primary homepage sections (`.how-it-works`, `.tools-grid-section`, `.trust-section`, `.converter-section`, `.tool-page-main`) | `80px 0` desktop; `48px 0` mobile (`max-width: 767px`) | `styles.src.css:L263, L673, L1826, L2115-2117, L2146, L2245` |
| Hero padding | `28.74px 32px 12px` desktop (`padding-bottom: 40px` on `.hero-inner`); `35px 16px 12px` mobile (`10px` on `.hero-inner`) | `styles.src.css:L191, L200, L2075, L2095` |
| SEO / Content sections (`.tool-content-section`) | `72px 32px` desktop (`+ .tool-content-section` sets `padding-top: 48px`); `48px 16px` mobile | `styles.src.css:L2265, L2275, L2646` |
| Tool page bottom inner buffer (`.tool-page-main .section-inner`) | `padding-bottom: 72px` desktop; `48px` mobile | `styles.src.css:L2249, L2253` |
| Blog post main (`.blog-post-main`) | `72px 32px` desktop; `48px 16px` mobile | `styles.src.css:L2760, L2944` |
| Footer (`.footer`) | `32px 0` outer; `0 32px 32px` `.footer-container`; `32px 32px 0` `.footer-inner` | `styles.src.css:L1902, L1907, L1956` |

### 4.2 Component Internal Padding & Gaps

| Scale Step | Observed Padding / Gap / Margin Uses |
| :--- | :--- |
| `2px`–`4px` | `.tool-group` gap (`2px`), `.color-swatches-wrap` gap (`4px`), `.ep-tool` gap (`4px`), `.ep-mode-selector` gap (`4px`), `.thumb-floating-toolbar` gap (`4px`), `.undo-btn` gap (`4px`) |
| `6px`–`8px` | `.header-tools-nav` gap (`6px`), `.option-pills` gap (`6px`), `.ep-header` gap (`8px`), `.nav-end` gap (`8px`), `.cta-btn` gap (`8px`), `.toast-container` gap (`8px`), `.split-range-col` gap (`8px`), `.opt-pill` padding (`6px 14px`), `.converter-badge` padding (`4px 12px`) |
| `10px`–`12px` | `.navbar` gap (`12px`), `.hero-actions` gap (`12px`), `.preview-grid` / `.img-preview-grid` / `.results-grid` gap (`12px`), `.option-group` gap (`10px`), `.trust-pills-row` gap (`10px`), `.reset-btn` padding (`10px 20px`), `.editor-sidebar` gap (`12px`), `.compress-file-chip` gap (`12px`) & padding (`10px 14px`) |
| `14px`–`16px` | `.text-pdf-input` padding (`14px`), `.cta-btn` padding (`14px 28px`), `.preview-header` / `.results-header` / `.steps-row` / `.tools-grid` (mobile) / `.blog-listing-grid` gap (`16px`), `.compress-mode-cards` gap (`16px`) |
| `20px`–`24px` | `.tools-grid` desktop gap (`24px`), `.options-bar` padding (`24px`) & top margin (`24px`), `.results-header` padding (`16px 24px`), `.editor-modal` padding (`24px`), `.compress-mode-card` padding (`20px`), `.hero-badge` & `.hero-headline` bottom margin (`24px`) |
| `28px`–`36px` | `.section-inner` horizontal padding (`32px`; `16px` mobile), `.progress-area` padding (`28px`), `.drop-zone` padding (`48px 32px`; `32px 20px` mobile), `.options-bar` gap (`32px`), `.tool-card` padding (`36px`), `.blog-tools-cta` padding (`36px`), `.tcs-privacy-box` padding (`32px 36px`) |
| `40px`–`64px` | `.hero-inner` gap (`40px`), `.tcs-two-col` gap (`40px`), `.section-headline` margin-bottom (`48px`), `.hero-content-top` gap (`64px` desktop; `20px` tablet; `12px` mobile) |

---

## 5. Layout Dimensions & Container Treatments

| Container / Element | Width / Max-Width | Height / Aspect | Source |
| :--- | :--- | :--- | :--- |
| `.section-inner`, `.hero-inner`, `.tool-content-section`, `.footer-container`, `.footer-inner` | `max-width: 1200px` | — | `styles.src.css:L73, L195, L1905, L1954, L2263` |
| `.navbar` | `100%` | `min-height: 64px` | `styles.src.css:L84` |
| `.pdf-text-page-sheet` | `width: 100%; max-width: 820px` | `min-height: 1060px` (`auto` <=768px) | `edit-pdf/index.html:L384-386, L482` |
| `.merged-stage-container`, `.protect-stage-container`, `.watermark-stage-container`, `.delete-stage-container`, `.split-stage-container`, `#sign-options`, `#sign-canvas-container` | `max-width: 800px` | — | `styles.src.css:L1384`; `sign-pdf:L383, L624` |
| `.blog-post-main` | `max-width: 720px` | — | `styles.src.css:L2758` |
| `.wm-preview-wrapper` | `max-width: 620px` | — | `styles.src.css:L1069` |
| `.homepage-hero-img` | `max-width: 580px` (`400px` <=1023px; `100%` <=767px) | `height: auto` | `styles.src.css:L254, L2066, L2105` |
| `.converter-desc`, `.editor-modal` | `max-width: 560px` | — | `styles.src.css:L704`; `edit-pdf:L1018` |
| `.hero-sub` | `max-width: 420px` | — | `styles.src.css:L234` |
| `.drop-zone` | `100%` | `min-height: 280px` (`220px` <=767px; `#sign-img-drop`: `120px`) | `styles.src.css:L714, L738, L2121` |
| `.ep-studio` (PDF Editor shell) | `100%` | `height: clamp(580px, calc(100dvh - 104px), 860px)` (`min-height: 72dvh` <=600px) | `styles.src.css:L3824, L4017-4018` |
| `.editor-sidebar` | `width: 180px` (`196px` in `.ep-studio`; `160px`/`184px` <=600px) | `max-height: 75vh` (`none` in `.ep-studio`) | `styles.src.css:L3519, L3527, L3758, L3933, L4064` |
| `.merged-master-card` (& stage master cards) | `width: 180px` | — | `styles.src.css:L1500` |
| `.merged-source-card`, `.thumb-card` | `width: 130px` | — | `styles.src.css:L1411, L3568` |
| `.protect-preview-card` | `max-width: 280px` | — | `styles.src.css:L4095` |
| `#split-preview-start/end`, `.protect-card-frame` | `width: 100%` | `aspect-ratio: 1 / 1.35` (`min-height: 140px` on split) | `styles.src.css:L2699-2700, L4131` |
| `.text-box-output`, `.raw-text-input`, `.text-pdf-input` | `width: 100%` | `320px` fixed / `250px` min / `220px` min | `styles.src.css:L62, L1744`; `text-to-pdf:L185` |

---

## 6. Surface Depth & Layering (`z-index`)

| `z-index` | Element | Context | Source |
| :--- | :--- | :--- | :--- |
| `1000` | `.editor-modal-overlay`, JS touch-dragged `.img-thumb-card` (`style.zIndex`) | Fullscreen modal backdrop; active dragged card | `edit-pdf:L1006`; `drag-drop.js:L473` |
| `999` | `.toast-container` | Fixed bottom-right notifications (`bottom: 24px; right: 24px`) | `styles.src.css:L2010` |
| `100` | `.navbar`, `.editor-sidebar` (base `max-width: 600px`), `.editor-selection-marquee`, `#sign-loading-overlay`, particle disintegration `<canvas>` | Sticky header, mobile drawer, canvas marquee, sign loading scrim | `styles.src.css:L89, L3670, L3757`; `sign-pdf:L651`; `page-delete-undo.js:L67` |
| `40` | `.ep-studio .editor-sidebar` (mobile `max-width: 600px`) | Unified studio mobile sidebar drawer | `styles.src.css:L4063` |
| `30` | `.wm-scope-prompt` | Floating confirmation toast inside watermark preview card | `styles.src.css:L1116` |
| `25` | `.ep-studio .pagezoom-pill` | Pinned floating zoom/page control pill at bottom of editor stage | `styles.src.css:L3989` |
| `10` | `.split-preview-chip`, `.pdf-page-header`, `.editor-obj-handle` (`.se`, `.move`, `.delete`), `#wm-loading-overlay` | Page chips, editor object handles, watermark loading overlay | `styles.src.css:L2724, L3732`; `edit-pdf:L915, L931, L950`; `add-watermark:L558` |
| `5` | `.preview-nav-btn`, `.text-box-copy-btn`, `.thumb-floating-toolbar` | Preview prev/next buttons, floating copy button, thumbnail hover actions | `styles.src.css:L1094, L1714, L3616` |
| `3` | `.sparkle`, `.ray` | 3D step card decorative accents | `styles.src.css:L623` |
| `2` | `.swap-arrows`, `.merged-source-num`, `.merged-master-card` (& stage master cards) | Layered above connectors and background tiles | `styles.src.css:L533, L1444, L1511` |
| `1` | `.step-copy`, `.step-visual` | Seated above `.step-card::before` gloss layer | `styles.src.css:L328` |
