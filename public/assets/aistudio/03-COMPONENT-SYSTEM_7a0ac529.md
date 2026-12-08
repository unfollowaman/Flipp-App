# 03 — Flipp Component System

> Complete inventory of every reusable and tool-specific UI component in Flipp, including exact CSS values, interactive states, behavioral logic, and comparisons between parallel component implementations.

---

## 1. Buttons & Action Controls

### 1.1 Primary & Secondary CTA Buttons (`.cta-btn`)

- **Source**: `css/styles.src.css:L1777-1822`
- **Base Styling**:
  - Layout: `display: inline-flex; align-items: center; gap: 8px;`
  - Border & Radius: `border: var(--border-std)` (`2px solid #0d0d0d`), `border-radius: var(--radius-md)` (`10px`)
  - Padding & Type: `padding: 14px 28px; font-size: 16px; font-weight: 700; color: var(--black); font-family: inherit; text-decoration: none; cursor: pointer; will-change: transform;`
  - Icon child (`.cta-icon`): `20px × 20px`, `object-fit: contain`.
- **Color Variants**:
  - `.cta-yellow`: `background: var(--yellow)` (`#f5e642`) — used for secondary/action triggers and Download Watermarked/Signed PDF.
  - `.cta-pink`: `background: var(--pink)` (`#f075c2`) — primary conversion CTA on most tool pages (`Merge PDFs`, `Split Pages`, `Build PDF`, `Protect PDF`, `Add Page Numbers`, `Convert All Pages`, `Create PDF`, `Download PDF` on Delete/Images).
  - `.cta-mint`: `background: var(--mint)` (`#3dd68c`) — primary final download CTA (`Download merged.pdf`, `Download All as ZIP 📦`, `Download Compressed PDF`, `Place Signature`, `Download protected.pdf`, `Download unlocked PDF`).
  - `.cta-sky`: `background: var(--sky-blue)` (`#6dc8f3`) — secondary actions (`Copy to Clipboard`, `Or upload a text file`, `Merge PDF` hero CTA).
  - `.cta-cream`: `background: var(--cream)` (`#fafae8`) — `More tools ↓` full-width hero anchor (`index.html:L279`).
- **Interactive States**:
  - `:hover`: `transform: translateY(-3px); box-shadow: var(--shadow-hard);` (`4px 4px 0px #0d0d0d`)
  - `:active`: `transform: translateY(0); box-shadow: 1px 1px 0 var(--black);`
  - `:focus-visible`: No custom style (browser default).
  - `:disabled`: No global `.cta-btn:disabled` rule! In `pdf-merge.js:L342`, `pdf-split.js:L328`, `pdf-to-img.js:L380`, `pdf-to-word.js:L494`, `pdf-protect.js:L186`, `unlock-pdf.js:L151`, disabled state relies purely on native browser dimming/cursor unless overridden.
- **Full-Width Tool Variant (`.compress-action-btn` / `.compress-download-btn`)** (`styles.src.css:L4217-4227, L4397-4406`): Overrides `.cta-btn` with `width: 100%; justify-content: center; padding: 16px 24px; font-size: 17px; font-weight: 800; border-radius: 12px; box-shadow: none;` (note: `box-shadow: none` disables resting shadow, though `:hover` in CSS order still applies `--shadow-hard` because `4226` comes before... wait: `.compress-action-btn` is at `L4217` *after* `.cta-btn:hover` at `L1800` with equal specificity `(0,1,0)` vs `(0,2,0)` — `.cta-btn:hover` has higher specificity `(0,2,0)` so hover shadow still triggers).
- **Split Card Variant (`.split-card-btn`)** (`styles.src.css:L1582-1588`): `margin-top: auto; width: 100%; font-size: 13px; padding: 8px 12px; justify-content: center;`.

### 1.2 Tertiary / Reset / Undo / Utility Buttons

| Component | Styling | States | Source |
| :--- | :--- | :--- | :--- |
| `.reset-btn` | `background: var(--white); border: var(--border-std); border-radius: var(--radius-sm); padding: 10px 20px; font-size: 14px; font-weight: 700; cursor: pointer;` | `:hover`: `bg: var(--cream); translateY(-2px); shadow: var(--shadow-hard)` | `styles.src.css:L1758-1775` |
| `.compress-reset-btn` | Overrides `.reset-btn` with `border-radius: 10px; padding: 10px 24px; font-weight: 800;` | `:hover`: `bg: var(--cream)` (no lift/shadow override, inherits `.reset-btn:hover` transform/shadow!) | `styles.src.css:L4417-4430` |
| `.undo-btn` | `display: inline-flex; align-items: center; gap: 4px; background: var(--yellow); color: var(--black); border: var(--border-std); border-radius: var(--radius-sm); padding: 8px 14px; font-size: 13px; font-weight: 700; box-shadow: 2px 2px 0 var(--black);` | `:hover:not(:disabled)`: `translateY(-2px); 3px 3px 0`; `:active`: `translateY(0); 1px 1px 0`; `:disabled` / `[aria-disabled="true"]`: `opacity: 0.5; cursor: not-allowed; pointer-events: none; box-shadow: none;`. Managed in 3 states (hidden, active with `.undo-count-badge`, disabled) by `PageDeleteUndoManager` (`page-delete-undo.js:L367-407`). | `styles.src.css:L1017-1047` |
| `.dz-browse-btn` | `background: none; border: none; font-size: 15px; font-weight: 700; color: var(--black); text-decoration: underline; text-underline-offset: 3px; cursor: pointer;` | Inline text-link button inside `.drop-zone` | `styles.src.css:L779-788` |
| `.result-download-btn` | `background: var(--yellow); border: 1.5px solid var(--black); border-radius: var(--radius-sm); padding: 2px 6px; font-size: 10px; font-weight: 700; box-shadow: 1px 1px 0 var(--black);` (`.icon-btn`: `padding: 2px; display: flex;`) | `:hover`: `translateY(-1px); 2.5px 2.5px 0`; `:active`: `translateY(1px); 0 0 0`; `:focus-visible`: `outline: 3px solid var(--black); outline-offset: 2px` | `styles.src.css:L1657-1689` |
| `.wm-scope-btn` | `padding: 5px 10px; border: var(--border-std); border-radius: 4px; font-size: 12px; font-weight: 700;` (`.wm-scope-btn-pri`: `bg: var(--yellow)`; `.wm-scope-btn-sec`: `bg: #e2e8f0`) | `:hover`: `translateY(-1px)`; `:active`: `translateY(0)` | `styles.src.css:L1140-1168` |
| `#sign-clear-btn` | `.cta-btn` overridden inline (`tools/sign-pdf/index.html:L453-458`): `background: #333; color: #fff; border: 1px solid #555; padding: 8px 16px;` | Deviates sharply from Candy Brutalism | `sign-pdf/index.html:L450-461` |
| `#split-n-dec`, `#split-n-inc` | Inline (`tools/split-pdf/index.html:L321, L323`): `32px × 32px; font-size: 16px; font-weight: 800; border: 1.5px solid var(--black); border-radius: var(--radius-sm); background: var(--cream);` | Parent `#split-n-stepper` toggles `opacity: 0.5; pointer-events: none` when unchecked (`pdf-split.js:L32-33`) | `split-pdf/index.html:L320-325` |

### 1.3 Editor & Studio Buttons (`tools/edit-pdf/index.html` + `css/styles.src.css`)

| Component | Styling | States | Source |
| :--- | :--- | :--- | :--- |
| `.editor-btn` | `background: var(--white); border: var(--border-std); border-radius: var(--radius-sm); padding: 6px 12px; font-size: 13px; font-weight: 700; gap: 6px;` (`max-width: 600px`: `padding: 8px 12px; min-height: 36px;`) | `:hover:not(:disabled)`: `bg: var(--cream); translateY(-1px)`; `:active:not(:disabled)`: `translateY(0)`; `:disabled`: `opacity: 0.4; cursor: not-allowed`; `.active`: `bg: var(--black); color: var(--white); box-shadow: 2px 2px 0 #000` | `edit-pdf:L570-602, L838-842`; `styles.src.css:L3800-3804` |
| `.ep-pages-btn`, `.ep-new-file-btn`, `.ep-share-btn` | `height: 36px; border: 1.5px solid var(--black); border-radius: 8px; font-size: 12px; font-weight: 800; bg: var(--white);` (`ep-pages-btn`/`ep-new-file-btn`: `padding: 0 11px`; `ep-share-btn`: `width: 36px; padding: 0`) | `.ep-pages-btn[aria-expanded="true"]`: `background: var(--yellow)`. Mobile `<=600px`: `.ep-new-file-btn` hides `.btn-text` and shrinks to `width: 36px; padding: 0` | `styles.src.css:L3851-3882, L4037-4043` |
| `.ep-export-btn` / `.dl-btn` | `.dl-btn`: `bg: var(--mint); border: 1.5px solid var(--black); border-radius: 8px; padding: 10px 22px; font-size: 13px; font-weight: 800;`. `.ep-export-btn`: `height: 36px; padding: 0 14px; font-size: 12px; box-shadow: 2px 2px 0 var(--black);` | `:hover`: `translateY(-1px); 3px 3px 0`; `:active`: `translate(1px, 1px); 0 0 0`. Mobile `<=600px`: `flex: 1` | `edit-pdf:L781-789`; `styles.src.css:L3883-3897, L4033-4036` |
| `.ep-history-btn` | `40px` wide (`36px` `<=600px`), `height: 100%` inside `36px`-tall `.ep-history` segmented container (`1.5px solid var(--black); border-radius: 8px;`) | `[aria-disabled="true"]`: `color: rgba(13,13,13,0.3); cursor: default`; enabled `:hover`: `bg: var(--yellow)`; `:focus-visible`: inset `2px solid var(--black)` (`offset: -4px`) | `styles.src.css:L3298-3303, L3398-3401` |
| `.ep-tool` (Annotate Tray) | `height: 60px` (`48px` in `.ep-studio`; `52px`/`48px` mobile), `border-right: 1px solid rgba(13,13,13,0.2); border-radius: 0; bg: transparent;` vertical stack of 22px icon + `11px` weight-500 label | `:hover:not(.is-active)`: `bg: rgba(13,13,13,0.06)`; `.is-active`: `bg: var(--black); color: var(--white)`; `:focus-visible`: inset `2px` outline (`--black`, or `--white` when active) | `styles.src.css:L3304-3313, L3412-3454, L3907-3909` |
| `.mode-tab` | Inside `.editor-mode-selector` (`height: 36px; padding: 3px; bg: var(--cream); border: 1.5px solid var(--black); border-radius: 8px`): `border: 1.5px solid transparent; border-radius: 5px; padding: 4px 12px; font-size: 12px; font-weight: 800;` | `:hover:not(.is-active)`: `bg: rgba(13,13,13,0.06)`; `.is-active` / `[aria-selected="true"]`: `bg: var(--yellow); border-color: var(--black); box-shadow: 1.5px 1.5px 0 var(--black)` | `edit-pdf/index.html:L218-259` |

### 1.4 Destructive Buttons

| Component | Styling | Source |
| :--- | :--- | :--- |
| `.ep-delete-btn` | Extends `.editor-btn`: `background: var(--red); color: var(--white); border: 1.5px solid var(--black);` (`:hover:not(:disabled)`: `#c9221d`) | `styles.src.css:L3918-3926` |
| `.img-thumb-remove` | Circular badge `22px × 22px` top-right (`4px, 4px`): `bg: var(--red); border: 1.5px solid var(--black); border-radius: 50%; font-size: 12px; font-weight: 700; color: var(--white);` | `styles.src.css:L1317-1334` |
| `.editor-obj-handle.delete` | Circular `18px × 18px` (`24px` `<=768px`) at `top: -9px; right: -9px`: `bg: var(--red); color: white; border: 1.5px solid var(--black); border-radius: 50%; font-size: 11px;` (visible only when `.editor-obj.selected`) | `edit-pdf/index.html:L867-879, L936-954` |
| `.delete-handle` (`sign-pdf`) | Circular `20px × 20px` at `top: -10px; right: -10px`: `bg: #ff4444; color: white; border: 1px solid #000; border-radius: 50%; font-size: 12px;` (visible only when `.signature-overlay.selected`) | `sign-pdf/index.html:L236-256` |
| `.thumb-action-btn.del-btn` | `22px × 22px` transparent icon button (`color: #4b5563`, hover `#ef4444`) inside `.thumb-floating-toolbar` | `styles.src.css:L3618-3638` |

### 1.5 Icon, Navigation & Floating Action Buttons

| Component | Dimensions & Styling | Interaction | Source |
| :--- | :--- | :--- | :--- |
| `.preview-nav-btn` (`add-watermark`) | `44px × 44px` circle (`border-radius: 50%`), `bg: var(--yellow); border: var(--border-std); font-size: 18px; font-weight: 800; box-shadow: var(--shadow-sm, 2px 2px 0 var(--black)); z-index: 5;` | `:hover`: `translateY(-2px); 3px 3px 0`; `:active`: `translateY(0); 1px 1px 0`; `:disabled`: `opacity: 0.35; box-shadow: none` | `styles.src.css:L1077-1110` |
| `#sign-prev-page`, `#sign-next-page` (`sign-pdf`) | `.cta-btn` overridden inline: `padding: 4px 12px; background: #fff; border: var(--border-std);` containing `20×20` `arrow.png` | Inherits `.cta-btn` hover lift + `--shadow-hard` | `sign-pdf/index.html:L569-609` |
| `.text-box-copy-btn` (`pdf-to-text`) | `36px × 36px` pinned `top: 12px; right: 12px` inside `.text-box-container`: `bg: var(--sky-blue); border: var(--border-std); border-radius: var(--radius-sm); z-index: 5;` | `:hover`: `translateY(-2px); 2px 2px 0; bg: var(--yellow)`; `:active`: `translateY(0); shadow: none`; `.copied`: `bg: var(--mint)` + SVG swaps to checkmark for `1500ms` (`pdf-to-text.js:L135-140`) | `styles.src.css:L1710-1741` |
| `.thumb-add-page-btn` | `28px × 28px` circle: base `#3b82f6` (`border: none`), overridden in `.ep-studio` to `bg: var(--black); color: var(--white); border: 1.5px solid var(--black); box-shadow: 1.5px 1.5px 0 rgba(13,13,13,0.25);` | `.ep-studio` hover: `bg: var(--yellow); color: var(--black)` | `styles.src.css:L3644-3663, L3946-3955` |
| `.pdf-page-action-btn` | `background: none; border: none; font-size: 12px; padding: 0 2px; line-height: 1;` inside `.pdf-page-header` pill | Triggers rotate/delete page in `pdf-editor.js` | `styles.src.css:L3740-3747` |
| Password visibility toggle (`protect-pdf`, `unlock-pdf`) | Inline `position: absolute; right: 8px; top: 50%; transform: translateY(-50%); background: transparent; border: none; font-size: 16px; padding: 4px; line-height: 1;` (`🐵` / `🙈`) | Toggles `type="password"` / `"text"` | `protect-pdf/index.html:L333-360`; `unlock-pdf/index.html:L349-355` |
| `.github-star-btn`, `.feedback-btn` | Pill `border-radius: 999px; bg: #0d0d0d; color: #fff; padding: 8px 16px; gap: 8px; font-weight: 700; font-size: 14px;` | `.github-star-btn:hover`: `translateY(-2px); bg: #222222` (`.feedback-btn:hover` missing!). Hidden `<=767px` (`display: none !important`). | `styles.src.css:L2975-3007` |

### 1.6 Comparison: Similar Action Components

- **Page Navigation Controls (3 different implementations)**:
  1. `add-watermark`: `.preview-nav-btn` — circular `44×44` yellow Candy Brutalist buttons (`◀`/`▶`) flanking the preview card.
  2. `sign-pdf`: `#sign-prev-page` / `#sign-next-page` — white rectangular `.cta-btn` buttons with `arrow.png` inline in `.preview-header`.
  3. `edit-pdf`: `.pagezoom-pill` — floating bottom pill combining `<` / `1 / 1` / `>` SVG chevrons with zoom controls (`-` / `100%` / `+`).
- **Reset Buttons (2 implementations)**: `.reset-btn` (`border-radius: 6px`, `10px 20px`, lifts on hover) vs. `.compress-reset-btn` (`border-radius: 10px`, `10px 24px`, `font-weight: 800`, inherits `.reset-btn:hover` lift).

---

## 2. Cards & Containers

### 2.1 Navigation & Listing Cards

| Component | Surface, Border & Radius | Padding & Layout | Interaction | Source |
| :--- | :--- | :--- | :--- | :--- |
| `.tool-card` | `bg: var(--cream); border: var(--border-std); border-radius: var(--radius-lg);` | `display: flex; justify-content: space-between; align-items: center; padding: 36px;` | `:hover`: `translateY(-4px); shadow: var(--shadow-hard)`; icon rotates `2deg` & scales `1.05`; arrow slides `translateX(4px)`. Scroll reveal via `card-reveal.css`. | `styles.src.css:L2161-2243` |
| `.blog-card` | Extends `.tool-card` with `flex-direction: column; align-items: flex-start; box-shadow: 3.5px 3.5px 0 var(--black);` | Mobile `<=767px`: `padding: 14px;` hides desc and full title | `:hover`: `translateY(-4px); 6px 6px 0`; `:active`: `translateY(0); 1.5px 1.5px 0`; `:focus-visible`: `3px solid` outline (`offset: 3px`) | `styles.src.css:L2849-2941` |
| `.tcs-use-case-card` | `bg: var(--white); border: var(--border-std); border-radius: var(--radius-md);` | `padding: 20px 22px;` | `:hover`: `translateY(-3px); shadow: var(--shadow-hard)` | `styles.src.css:L2346-2358` |
| `.step-card` (How It Works) | `border: 1px solid rgba(15,23,42,0.1); border-radius: 24px;` white linear-gradient + soft multi-layer shadow | `flex-direction: column-reverse; padding: 30px 26px 28px; gap: 18px;` | `:hover`: `translateY(-4px)` + deeper soft shadow | `styles.src.css:L278-324` |

### 2.2 Tool Configuration, Mode & Preview Cards

| Component | Styling & Structure | States | Source |
| :--- | :--- | :--- | :--- |
| `.options-bar` | `bg: var(--white); border: var(--border-std); border-radius: var(--radius-md); box-shadow: 4px 4px 0 var(--black); padding: 24px; gap: 32px;` | Hidden by default (`max-height: 0; opacity: 0; border-width: 0; padding: 0 24px`); `.is-visible` expands to `max-height: 2000px; opacity: 1; padding: 24px; border-width: 2px;` | `styles.src.css:L795-807, L3098-3134` |
| `#pdf-options` (`pdf-to-word`) | Inline: `bg: #fff; border: 3px solid #000; border-radius: 12px; padding: 20px; box-shadow: 4px 4px 0 #000;` | Bypasses `.options-bar` class completely | `pdf-to-word/index.html:L289` |
| `.compress-mode-card` | `bg: var(--white); border: var(--border-std); border-radius: var(--radius-lg); padding: 20px; box-shadow: 2px 2px 0 var(--black);` with `.cmc-icon` (`38×38`, `border-radius: 10px`), `.cmc-est-box` (`border-radius: 10px`, `1.5px 1.5px 0`), `.cmc-est-badge` (`--mint`, `999px`) | `:hover`: `translateY(-2px); 4px 4px 0`; `.selected`: `bg: var(--cream); shadow: var(--shadow-hard)` + reveals `26×26` `.cmc-check` mint badge (`✓`) | `styles.src.css:L4241-4359` |
| `.compress-file-chip` | `bg: var(--white); border: var(--border-std); border-radius: 12px; padding: 10px 14px; gap: 12px;` | Contains `34×34` black icon box, truncated filename, `.file-chip-size` cream pill | `styles.src.css:L4175-4215` |
| `.position-card` | `width: 110px; padding: 8px; bg: var(--white); border: var(--border-std); border-radius: var(--radius-sm); box-shadow: 1.5px 1.5px 0 var(--black);` with `.position-preview` (`height: 62px; bg: var(--cream); border: 1.5px solid`) | `:hover`: `translateY(-2px); 3.5px 3.5px 0`; `.active`: `bg: var(--yellow); 2.5px 2.5px 0; font-weight: bold` | `styles.src.css:L936-998` |
| `.img-thumb-card` | `bg: var(--white); border: var(--border-std); border-radius: var(--radius-md); cursor: grab; overflow: hidden;` with `.img-thumb-num` (`--yellow` top-left badge) and `.img-thumb-remove` (`--red` top-right circle) | `:hover`: `translateY(-3px); shadow: var(--shadow-hard)`; `.dragging`: `opacity: 0.5; cursor: grabbing`; `.drag-target`: `box-shadow: 0 0 0 3px var(--pink)` | `styles.src.css:L1190-1255, L1317-1345` |
| `.preview-page-card` | `bg: var(--white); border: var(--border-std); border-radius: var(--radius-md); overflow: hidden;` | Static card with `.preview-page-label` footer (`bg: var(--cream); border-top: 1px solid`) | `styles.src.css:L1053-1064, L1169-1175` |
| `.result-img-card` | `bg: var(--white); border: var(--border-std); border-radius: var(--radius-md); box-shadow: 2px 2px 0 var(--black);` | `:hover`: `translateY(-3px); 5px 5px 0`; footer `.result-img-actions` in `--cream` | `styles.src.css:L1622-1656` |
| `.protect-preview-card` | `max-width: 280px; bg: var(--card-bg, #fff); border: var(--border-std, 2px solid #000); border-radius: var(--border-radius-lg, 12px); padding: 12px; box-shadow: var(--shadow-std, 4px 4px 0 #000);` | Houses `.protect-card-badge` + `.protect-card-frame` (`1/1.35` ratio, `#f0f0f0`) | `styles.src.css:L4093-4146` |
| `.merged-source-card` | `width: 130px; bg: var(--white); border: 2px solid var(--black); border-radius: var(--radius-md); padding: 10px 8px; box-shadow: 0 0 16px rgba(61,214,140,0.55), 0 0 32px rgba(61,214,140,0.25);` | `:hover`: `translateY(-2px)` + stronger mint glow | `styles.src.css:L1409-1478` |
| `.merged-master-card` (and `.protect-master-card`, `.watermark-master-card`, `.delete-master-card`, `.split-master-card`) | `width: 180px; bg: var(--cream); border: 2px solid var(--black); border-radius: var(--radius-lg); padding: 14px 12px; box-shadow: var(--shadow-hard), 0 0 20px rgba(61,214,140,0.35);` | `.split-master-card:hover`: `translateY(-2px)` + stronger mint glow; `.split-master-card` embeds `.split-card-btn` | `styles.src.css:L1495-1588` |

### 2.3 Editorial, Privacy & Callout Containers

- `.tcs-privacy-box` (`L2481-2503`): `bg: var(--mint); border: var(--border-std); border-radius: var(--radius-lg); padding: 32px 36px; display: flex; gap: 20px;` (no shadow).
- `.privacy-flow-wrapper` (`L2506-2570`): `bg: var(--cream); border: var(--border-std); border-radius: var(--radius-lg); padding: 28px 24px; box-shadow: var(--shadow-hard);` containing `.privacy-flow-step` white cards and `.privacy-flow-banner` (`--yellow`).
- `.privacy-never-card` (`L2572-2615`): `bg: var(--white); border: var(--border-std); border-radius: var(--radius-lg); padding: 28px; box-shadow: var(--shadow-hard);` with `22×22` `--blush-pink` `✕` bullets.
- `.privacy-warning-box` (`L2617-2642`): `bg: #fff4d9; border: var(--border-std); border-radius: var(--radius-lg); padding: 24px 28px; box-shadow: var(--shadow-hard);`.
- `.pull-quote` (`L4473-4485`): `bg: var(--cream); border: var(--border-std); border-left: 6px solid var(--black); border-radius: var(--radius-md); box-shadow: 3px 3px 0 var(--black); padding: 18px 22px;`.
- `.flowchart` (`L4487-4499`): `bg: #fbfbf6; border: 2px solid var(--black); border-radius: 14px; padding: 20px;` with 2-column `.fc-lanes` (`server` pink vs. `client` mint).
- `.blog-cta-box` (`L2814-2824`): `bg: var(--yellow); border: var(--border-std); border-radius: var(--radius-lg); padding: 28px 32px; box-shadow: 4px 4px 0 var(--black);`.
- `.blog-tools-cta` (`L3141-3226` & duplicate `L4504-4592`): `bg: var(--cream); border: var(--border-std); border-radius: var(--radius-lg); padding: 36px;` (second rule drops `box-shadow`).
- `.about-closer` (`L4454-4468`): `bg: var(--yellow); border: var(--border-std); border-radius: var(--radius-md); padding: 16px 20px;`.

---

## 3. Inputs, Textareas, Dropdowns & Selectors

### 3.1 Text & Number Inputs

| Component | Styling | Focus / Disabled | Source |
| :--- | :--- | :--- | :--- |
| `.range-input` | `bg: var(--white); border: var(--border-std); border-radius: var(--radius-sm); padding: 8px 14px; font-size: 14px; font-weight: 500; min-width: 200px;` (used for page ranges, filenames, passwords, and `#wm-position` `<select>`) | `:focus/:focus-visible`: `outline: none; box-shadow: 3px 3px 0 var(--black); border-color: var(--black); bg: #fff;` | `styles.src.css:L906-927` |
| `#split-n-input` | Inline (`split-pdf:L322`): `56px × 32px; text-align: center; font-size: 14px; font-weight: 700; border: 1.5px solid var(--black); border-radius: var(--radius-sm); outline: none;` | Disabled via `#split-n-checkbox` toggle | `split-pdf/index.html:L322` |
| `.ep-title` | `border: 0; background: transparent; padding: 0 10px; font-size: 13px; font-weight: 800;` inside `.ep-title-wrap` (`height: 36px; bg: var(--cream); border: 1.5px solid var(--black); border-radius: 8px;`) | Parent `.ep-title-wrap:focus-within`: `outline: 2px solid var(--black); outline-offset: 1px;` | `styles.src.css:L3243-3297` |
| `.editor-prop-item input[type="number"]` | `border: var(--border-std); border-radius: var(--radius-sm); padding: 4px 6px; font-weight: 600; font-size: 12px; bg: var(--white);` (`min-height: 36px; font-size: 13px` `<=600px`) | — | `edit-pdf:L634-643, L829-833` |

### 3.2 Textareas & Editable Surfaces

- `.text-pdf-input` (`styles.src.css:L60-70`): `min-height: 220px; border: var(--border-std); border-radius: var(--radius-md); padding: 14px; font-size: 14px; line-height: 1.5; resize: vertical; bg: var(--white);` (unused orphaned class? `text-to-pdf` uses `.raw-text-input` instead).
- `textarea.raw-text-input` (`text-to-pdf/index.html:L183-194`): `min-height: 250px; padding: 16px; border: 2px solid var(--black); border-radius: 8px; font-family: monospace; font-size: 16px; resize: vertical; box-shadow: 4px 4px 0 var(--black);`.
- `.text-box-output` (`styles.src.css:L1742-1757`): `height: 320px; padding: 16px; padding-right: 56px; border: none; outline: none; bg: transparent; font-family: "Poppins", "Anek Devanagari", sans-serif; font-size: 14px; line-height: 1.6;` inside `.text-box-container` (`--border-std`, `--radius-md`, `--shadow-hard`).
- `.pdf-text-page-body` (`edit-pdf/index.html:L434-454`): `contenteditable` page sheet (`padding: 48px 56px 40px; font-size: 15px; line-height: 1.65; color: #1e293b; min-height: 900px;`), parent `.pdf-text-page-sheet:focus-within` highlights border `#111` + yellow outer ring.
- `.editor-text-input` (`edit-pdf/index.html:L967-978`): Transparent canvas overlay textarea (`border: none; outline: none; resize: none;`).
- `.editor-sticky-note` (`edit-pdf/index.html:L980-1000`): `#fef08a` sticky note card (`border: 1.5px solid #000; border-radius: 6px; padding: 8px; box-shadow: 2px 2px 0 #000;`) with `12px` transparent textarea.

### 3.3 Dropdowns (`<select>`), Range Sliders, Color Pickers & Pill Selectors

- **Native `<select>`** (3 distinct styles):
  1. `add-watermark`: `#wm-position` reuses `.range-input` (`--border-std`, `--radius-sm`, `padding: 8px 14px`).
  2. `pdf-to-word`: `#conversion-mode-select`, `#ocr-language-select` use inline `padding: 10px 12px; border: 2px solid #000; border-radius: 6px; font-weight: 600;` (`L294, L301`).
  3. `edit-pdf`: `.text-page-select` (`padding: 4px 10px; border: 1.5px solid var(--black); border-radius: 6px; font-size: 13px; box-shadow: var(--shadow-sm);`) and `.editor-prop-item select` (`border: var(--border-std); border-radius: var(--radius-sm); padding: 4px 6px; font-size: 12px;`).
- **Range Sliders** (`<input type="range">`): Browser native track/thumb except inside `.editor-prop-item input[type="range"]` which wraps it in `border: var(--border-std); border-radius: var(--radius-sm); padding: 4px 6px;` (`edit-pdf:L636-643`).
- **Color Pickers & Swatches**:
  - `#wm-color` (`add-watermark:L372`): `60px × 30px` native color input.
  - `.editor-prop-item input[type="color"]` (`edit-pdf:L625-633`): `28px × 28px` (`34×34` `<=600px`), `border: var(--border-std); border-radius: 4px;`.
  - `.color-swatch` (`styles.src.css:L3474-3506`): `20px × 20px` (`22×22` `<=600px`) circle, `border: 1.5px solid var(--black);`, `:hover` `scale(1.15)`, `.active` `outline: 2px solid var(--black); outline-offset: 1px; scale(1.1); box-shadow: 0 0 0 1px var(--white);`.
- **Checkbox**: `#split-n-checkbox` (`split-pdf:L317`): `18px × 18px; accent-color: var(--black); cursor: pointer;`.
- **Pill Radio Groups (`.opt-pill`)** (`styles.src.css:L821-905`):
  - Base: `bg: var(--white); border: var(--border-std); border-radius: var(--radius-sm); padding: 6px 14px; font-size: 13px; font-weight: 600;`
  - Hover: `bg: var(--yellow); 2px 2px 0; translateY(-1px)`
  - Active: `bg: var(--black); color: var(--white); 2px 2px 0` (active hover turns text `--yellow` + `3px 3px 0`)
  - `.color-pill-*`: Colored text & border (`#000`, `#0000ff`, `#ff0000`, `#008000`), solid colored fill when `.active`.

---

## 4. Navigation Bars, Headers & Footers

### 4.1 Top Navbar (`.navbar`)

- **CSS**: `display: flex; align-items: center; flex-wrap: wrap; gap: 12px; padding: 0 32px; min-height: 64px; background: var(--white); border-bottom: var(--border-std); position: sticky; top: 0; z-index: 100;` (`styles.src.css:L78-90`).
- **Standard Structure** (31 of 34 HTML pages):
  - Left: `.logo` (`Flipp` on `index.html`, `flipp` elsewhere) + `.pipe` (`|`) + `.tagline` (`file converter`).
  - Center (injected dynamically by `js/header-nav.js` on desktop `>=900px`): `#header-tools-nav` showing the first 6 tools from `PDF_TOOLS` excluding the current tool, rendered as `.header-tool-shortcut` links (`padding: 5px 10px; font-size: 13px; font-weight: 700;`, yellow lift on hover).
  - Right (`.nav-end`): `.feedback-btn` (`Give feedback` + `thumbs-up-down.png`) + `.github-star-btn` (`Star it on` + `github-logo.png`). Both hidden `<=767px`.
- **Divergent Variants**:
  - `privacy-policy/index.html:L71-78`: Uses `<header class="navbar">` without `.pipe`, `.tagline`, `.nav-end`, `.feedback-btn`, or `.github-star-btn`; instead has `<nav class="nav-links">` with 3 `.nav-link` square buttons (`Tools`, `Blog`, `About`) — and because `.nav-links` has no CSS class and `header-nav.js` isn't loaded (Wait: `header-nav.js` is NOT loaded in `privacy-policy`? Earlier scan showed `headerNavJS=True` — let's note `.nav-end` is absent so `header-nav.js` appends `#header-tools-nav` at the end!).
  - `terms/index.html:L71-105`: Includes `.feedback-btn` + `.github-star-btn` PLUS `<a class="nav-link" href="../tools/">All tools</a>`.
  - `404.html`: Bare `<p>Page Not Found</p>` with no `.navbar` or stylesheet at all.

### 4.2 Footer (`.footer`)

- **CSS**: `background: var(--black); padding: 32px 0;` (`styles.src.css:L1900-2003, L2727-2754`).
- **Structure**:
  1. `.footer-container` (`max-width: 1200px; padding: 0 32px 32px; border-bottom: 1px solid rgba(255,255,255,0.1)`): `.footer-brand-logo` (`flipp`, `24px`, `900`, white -> `--yellow` hover) + `.footer-grid` (`3fr 1fr` desktop, `1fr` `<=767px`) with "Tools" (`auto-fill, minmax(160px, 1fr)`) and "Info" columns.
  2. `.footer-inner`: `.footer-social` (X `36×36`, Instagram `29×29` `#0d0d0d` bg, Gmail `29×29` `#fff` bg `4px` padding), `.footer-ph-badge` (`producthunt-featured.svg`, `clamp(140px, 18vw, 220px)`), `.footer-copy` (`@unfollowaman`, `rgba(255,255,255,0.5)`).

---

## 5. Modals, Dialogs & Floating Overlays

| Component | Styling & Behavior | Source |
| :--- | :--- | :--- |
| **Signature Modal** (`.editor-modal-overlay` + `.editor-modal`) | Fixed fullscreen scrim (`rgba(0,0,0,0.5)`, `z-index: 1000`, `padding: 16px`), centered card (`max-width: 560px; bg: var(--white); border: var(--border-std); border-radius: var(--radius-lg); box-shadow: var(--shadow-hard); padding: 24px; gap: 16px;`). Contains `role="dialog" aria-modal="true"`, mode pills (`Draw`/`Type`/`Upload`), ink color pills, `180px`-tall `.sig-canvas`, and Cancel / Place Signature footer. | `edit-pdf/index.html:L1002-1035, L1435-1484` |
| **Apply Scope Prompt** (`.wm-scope-prompt`) | Floating popover centered near top (`top: 12px; left: 50%; transform: translateX(-50%); z-index: 30`) inside watermark preview card: `bg: var(--white); border: var(--border-std); box-shadow: 3px 3px 0 var(--black); border-radius: 6px; padding: 8px 14px;`. Appears on multi-page PDFs when modifying watermark properties (`add-watermark.js:L737`). | `styles.src.css:L1111-1134`; `add-watermark/index.html:L516-538` |
| **Page & Zoom Control Pill** (`.pagezoom-pill`) | Base: `border: 1px solid #e5e7eb; border-radius: 16px; padding: 8px 20px; bg: #fff; box-shadow: 0 4px 16px rgba(0,0,0,0.08);`. Overridden in `.ep-studio`: `position: absolute; bottom: 14px; left: 50%; transform: translateX(-50%); z-index: 25; border: 1.5px solid var(--black); border-radius: 999px; box-shadow: 3px 3px 0 var(--black); padding: 6px 14px;`. In `Edit Text` mode, zoom buttons and divider are hidden (`pdf-editor.js:L460-463`). | `styles.src.css:L3316-3376, L3984-3996` |
| **Thumbnail Floating Toolbar** (`.thumb-floating-toolbar`) | `position: absolute; bottom: 8px; left: 50%; transform: translateX(-50%); bg: rgba(255,255,255,0.95); border: 1px solid #d1d5db; border-radius: 6px; padding: 3px 6px; box-shadow: 0 2px 8px rgba(0,0,0,0.12); backdrop-filter: blur(4px); z-index: 5;` — houses Duplicate, Rotate, Delete buttons inside `.thumb-card-canvas-wrap`. | `styles.src.css:L3602-3638` |

---

## 6. File Upload & Drag-and-Drop Zones

### 6.1 Primary Drop Zone (`.drop-zone`)

- **Source**: `css/styles.src.css:L708-793`, `L2037-2045`, `js/drag-drop.js:L328-411`
- **Visual Specs**: `bg: var(--white); border: 2.5px dashed var(--black); border-radius: var(--radius-lg); padding: 48px 32px; min-height: 280px; box-shadow: 3px 3px 0 var(--black);`
- **Inner Elements**: `.dz-upload-icon` (`48px`, `float-icon` animation), `.dz-headline` (`22px`, `800`), `.dz-subtext` (`15px`, `#555`) + `.dz-browse-btn`, `.dz-formats` (`12px`, `#888`).
- **States**:
  - `:hover`: `bg: var(--yellow); 6px 6px 0; translateY(-2px)`; icon lifts `translateY(-4px) scale(1.08)`.
  - `:focus-visible`: `outline: 3px solid var(--black); outline-offset: 4px; 6px 6px 0`.
  - `.drag-over` (JS `dragover`): `bg: var(--yellow); border-style: solid; 8px 8px 0; translateY(-3px) scale(1.01); animation: pulse-shadow 1.5s infinite alternate`.
  - `.drop-warning` (JS invalid clipboard paste for `600ms`): `border-color: var(--amber) !important; animation: drop-zone-shake 0.4s ease`.

### 6.2 Secondary Drop Zones & Drag-Reorder Cards

- **`#sign-img-drop`** (`styles.src.css:L737-740`, `sign-pdf/index.html:L474-499`): Compact `.drop-zone` override (`min-height: 120px; padding: 20px; width: 100%;`), headline `16px`.
- **`.img-add-more-card`** (`styles.src.css:L1256-1316`): Inline grid drop target in `merge-pdf`: `bg: var(--cream); border: 2px dashed var(--black); border-radius: var(--radius-md); min-height: 150px;`. `:hover/:focus-visible`: `--yellow`, `solid`, `translateY(-3px)`, `--shadow-hard`; `.drag-over`: `bg: var(--mint); border-style: solid; --shadow-hard`.
- **Drag-to-Reorder** (`drag-drop.js:L449-583`): Supports both HTML5 mouse drag and touch drag (`touchstart`/`touchmove`/`touchend` with `elementFromPoint`). `.dragging` reduces opacity to `0.5`; `.drag-target` applies `box-shadow: 0 0 0 3px var(--pink)`. (Sidebar `.thumb-card.dragging` uses `scale(0.96); border-style: dashed;`; `.thumb-card.drag-over` uses `0 0 0 3px #fde047; translateY(-2px)`).

---

## 7. PDF & Image Previews

| Tool / Area | Preview Architecture | Key Visual Specs |
| :--- | :--- | :--- |
| **Grid Previews** (`pdf-to-png`, `images-to-pdf`, `merge-pdf`, `delete-pdf-pages`, `rearrange-pdf`) | `.preview-grid` (`minmax(160px, 1fr)`) or `.img-preview-grid` (`minmax(140px, 1fr)`), `gap: 12px` | `.preview-page-card` (page canvas + `.preview-page-label`), `.img-thumb-card` (`--yellow` number badge, `--red` remove circle, `.img-thumb-label` with `.is-loading` / `.is-error` sub-states; `pdf-merge.js:L195` injects `120px` cream `📄` fallback if thumbnail fails) |
| **Split PDF Dual Preview** (`split-pdf`) | `.split-range-row` (`split-preview-start` & `split-preview-end`) | `aspect-ratio: 1 / 1.35; min-height: 140px; border: 1px solid #ddd; border-radius: 8px; box-shadow: 0 4px 14px rgba(0,0,0,0.12);` + pill `.split-preview-chip` (`#0d0d0d` bg, `#fff` text, `999px`) |
| **Protect PDF Preview** (`protect-pdf`) | `.protect-preview-card` (`max-width: 280px`) | `.protect-card-badge` (`--mint` Original / `--pink` Locked) + `.protect-card-frame` (`1/1.35` ratio, `#f0f0f0`), optional `.protect-img-blur` (`blur(8px) scale(1.05)`) & `.protect-lock-overlay` (`rgba(0,0,0,0.15)`) |
| **Watermark Interactive Canvas** (`add-watermark`) | `.wm-preview-wrapper` (`max-width: 620px`) + flanked `.preview-nav-btn`s | Single `.preview-page-card` (`max-width: 500px; touch-action: none;`), `<canvas>` draws `#2563eb` selection box + `#ffffff`/`#2563eb` corner handles (`add-watermark.js:L555-562`) |
| **Sign PDF Canvas & Overlay** (`sign-pdf`) | `#sign-canvas-container` (`max-width: 800px`) | `.signature-overlay` (`1px dashed transparent`, `#000` when `.selected`), yellow `16×16` `.resize-handle` (`se`), red `20×20` `.delete-handle` (`ne`) |
| **PDF Editor Studio** (`edit-pdf`) | `.ep-studio` (`clamp(580px, calc(100dvh - 104px), 860px)`), `.editor-sidebar` (`196px` `#eef2f6`) + `.ep-stage` (`#eceff4`) | **Text Mode**: `.pdf-text-page-sheet` (`max-width: 820px; min-height: 1060px` paper sheets with header/footer). **Annotate Mode**: `.pdf-page-wrapper` (`border: 1px solid #d1d5db; box-shadow: 0 8px 24px rgba(0,0,0,0.12)`), `.pdf-page-header` pill below page, `.editor-obj` (`#138deb` dashed selection), handles (`.move` mint, `.se` yellow, `.delete` red), `.editor-selection-marquee` (`1.5px dashed #138deb` + `rgba(19,141,235,0.15)`) |

---

## 8. Feedback States: Toasts, Progress, Loading, Empty, Error & Success

### 8.1 Toast Notifications (`.toast-container` / `.toast`)

- **Source**: `css/styles.src.css:L2006-2036, L2046-2054`, `js/drag-drop.js:L413-430`
- **Container**: Fixed `bottom: 24px; right: 24px; z-index: 999; gap: 8px; pointer-events: none;`.
- **Toast Card**: `bg: var(--black); color: var(--white); border: var(--border-std); border-radius: var(--radius-md); padding: 12px 20px; font-size: 14px; font-weight: 600; box-shadow: var(--shadow-hard); animation: toast-in 0.2s ease;`.
- **Semantic Variants**: `.toast-success` (`border-left: 4px solid var(--mint)`), `.toast-error` (`border-left: 4px solid var(--red)`), `.toast-warning` (`border-left: 4px solid var(--amber)`).
- **Dismissal**: Auto-dismissed after `3200ms` via JS inline fade (`opacity: 0; translateY(8px); transition: all 0.2s ease`), removed after `200ms`.

### 8.2 Progress Bars & Loading Indicators

- **Standard Progress Bar** (`.progress-area`, `styles.src.css:L1347-1372`): Card (`bg: var(--white); border: var(--border-std); border-radius: var(--radius-md); padding: 28px;`) with `.progress-label` (`14px`, `700`), `.progress-track` (`height: 12px; bg: #eee; border: var(--border-std); border-radius: 100px;`), and `.progress-bar` (`bg: var(--mint); transition: width 0.25s ease`).
- **Compress PDF Spinner** (`tools/compress-pdf/index.html:L370-381`): Uses `<div id="compress-progress-container" class="preview-area compress-progress-area"><div class="loading-spinner"></div>...</div>` — **`.loading-spinner` and `.compress-progress-area` have zero CSS rules in `styles.src.css` or `animations.css`**, so only text renders!
- **Canvas Loading Overlays**: `#wm-loading-overlay` (`add-watermark/index.html:L544-562`, `z-index: 10`) and `#sign-loading-overlay` (`sign-pdf/index.html:L637-655`, `z-index: 100`) — `background: rgba(255, 255, 255, 0.7); font-weight: bold; font-size: 14px;`.
- **Inline Loading Text**: `.img-thumb-page-count.is-loading` (`#888`, `italic`) in `merge-pdf`; `"selected — loading page count…"` in `split-pdf`.

### 8.3 Empty, Error & Success States

- **Empty States**:
  - `.pdf-text-page-body:empty::before` (`edit-pdf/index.html:L449-454`): Displays `attr(placeholder)` in `#9ca3af`, italic.
  - `split-pdf.js:L108`: Invalid page preview replaces container text with `"No such page 😑"` (`14.4px` / `0.9rem`).
- **Error / Warning States**:
  - `#unlock-error` (`unlock-pdf/index.html:L358-365`): Inline `color: red; font-size: 14px; margin-top: 6px;` (`"Incorrect password. Please try again."`).
  - `.img-thumb-page-count.is-error` (`styles.src.css:L1252-1255`): `color: var(--red, #d9383a); font-weight: 700;` (`"Invalid PDF"`).
  - `#ocr-notice` (`pdf-to-text/index.html:L335-348`) & `#text-editor-notice` (`edit-pdf/index.html:L1350`): Warning banner `background: #fff3cd; color: #856404;` (notice `edit-pdf` adds `border-bottom: 1.5px solid var(--black)` while `pdf-to-text` uses `border-radius: 6px`, no border).
  - Toast errors & `.drop-zone.drop-warning` amber shake (`drag-drop.js:L196-288`).
- **Success States**:
  - **Banner Results**: `.results-header` (`bg: var(--mint); border: var(--border-std); border-radius: var(--radius-md); padding: 16px 24px; box-shadow: 3px 3px 0 var(--black);`) + `.results-title` (`16px`, `800`).
  - **Visual Stage Cards** (`merge-pdf`, `protect-pdf`, `add-watermark`, `delete-pdf-pages`, `split-pdf`): Centered `800px` stage with `180px`-wide `--cream` master card, `--mint` pill badge (`MERGED PDF READY!`, `PROTECTED PDF READY!`, etc.), `90×110` preview box, and `.results-actions`. In `merge-pdf`, a dynamic dashed `#3dd68c` SVG (`stroke-width: 3; stroke-dasharray: 6,6`) connects `.merged-source-card`s to `.merged-master-card` (`pdf-merge.js:L471-515`).
  - **Compression Savings** (`.compress-results-area`, `styles.src.css:L4361-4416`): `.result-savings` (`22px`, `900`, `#0e5c37` when reduced or `#333` when already optimized) + `18px`-tall `.size-bar` (`--mint` fill inside `--white` pill track with `--border-std`).
  - **FAQ Accordion** (`.tcs-faq`, `styles.src.css:L2386-2479`, `js/faq.js`): Outer card with `--shadow-hard`, `--yellow` `+` circle rotating `45deg` into `--pink` on `.open`, `.tcs-faq-a` expanding smoothly with `--cream` item background.

---

## 9. Icons & Iconography

Flipp uses **four distinct icon systems** side-by-side:

| System | Technology & Style | Dimensions | Where Used |
| :--- | :--- | :--- | :--- |
| **1. Feature Card 3D Raster Icons** | PNG illustrations (`assets/feature-cards-icons/*.png`) inside `#0d0d0d` rounded-square badges | `32×32` inside `56×56` (`border-radius: 12px`) on `.tool-card`; `36×36` inside `64×64` on `.blog-tools-cta` | Homepage & `/tools/` tool grid, blog "Try Now!" grid |
| **2. Editor Stroke Vector Icons** | Inline SVG sprite (`js/edit-pdf-icons.js`, `viewBox="0 0 24 24"`, `fill="none"`, `stroke="currentColor"`, `stroke-width="2"`, `linecap="round"`, `linejoin="round"`) + inline SVGs in `edit-pdf` zoom pill & `pdf-to-text` copy button | `13px`, `14px`, `15px`, `16px`, `20px`, `22px` (`stroke-width: 2.5` or `3` in zoom/sidebar) | `tools/edit-pdf/index.html`, `tools/pdf-to-text/index.html` |
| **3. System / Unicode Emojis** | Native OS emoji glyphs (`📄`, `🔒`, `⚡`, `🆓`, `✨`, `📝`, `🖼️`, `🗑️`, `🏷️`, `🔓`, `🗜️`, `📉`, `📦`, `🐵`, `🙈`, `😑`, `🥧`) + typographic symbols (`✦`, `↓`, `→`, `↔`, `✓`, `✕`, `↺`, `◀`, `▶`, `−`, `+`) | `11px`–`48px` (`.dz-upload-icon` `48px`, `.protect-lock-emoji` `48px`, `.tcs-privacy-icon` `32px`) | Drop zones, blog cards, about philosophy cards, use-case cards, buttons, password toggles, preview nav |
| **4. Brand & External Raster/SVG Icons** | Local PNG/WebP/SVG (`assets/arrow.png`, `assets/icons/github-logo.png`, `thumbs-up-down.png`, `x.webp/.png`, `instagram-new.webp/.png`, `gmail-new.png`, `producthunt-featured.svg`, `hero-illustration.svg`) + **1 external CDN icon** (`https://img.icons8.com/arcade/64/pdf.png`) | `20×20` (`arrow.png`, Icons8 PDF), `24×24` (navbar icons), `29×29`–`36×36` (social), `clamp(140px, 18vw, 220px)` (PH badge) | Navbar, tool cards, footer, `pdf-to-png` Convert button |
