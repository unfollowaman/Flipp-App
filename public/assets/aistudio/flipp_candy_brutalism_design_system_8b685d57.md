---
name: "Flipp — Candy Brutalism"
description: "Tactile, high-contrast Candy Brutalism design system for Flipp, a privacy-first on-device Android PDF utility."
---

## Overview

Flipp is a privacy-focused, on-device Android PDF utility built around **Candy Brutalism**: warm cream neutral surfaces paired with vibrant candy-inspired solid fills, crisp `2.5px` ink-black borders, and chunky hard-offset shadows. The visual language feels tactile, fast, and trustworthy—prioritizing immediate one-tap PDF actions over decorative clutter, glassmorphism, or gradients.

## Colors

The palette pairs a warm cream canvas (`surface`) and pure white card faces (`surface-container-lowest`) with high-energy candy solids (`primary` yellow, `candy-pink`, `candy-blue`, `candy-mint`, `candy-lavender`, `candy-cyan`, and `candy-coral`). Ink black (`ink` / `on-surface`) is used for all primary typography, `2.5px` structural borders, and hard-offset drop shadows to guarantee maximum readability and WCAG AA+ contrast.

- **Primary (`#FFE01B`):** Candy Yellow used for the active bottom-nav pill, primary CTAs, Pro badge, and Compress PDF highlight. Paired with `#111111` (`on-primary`).
- **Candy Solids:** Solid, ungradiented fills for quick-action cards, tool icon badges, and privacy banners.
- **Ink & Borders (`#111111`):** Crisp, high-contrast outlines and hard offset shadows (`4px 4px 0 #111111`), plus signature `shadow-pink` (`#FF4D94`) accents on tool tiles.

```yaml
colors:
  ink: "#111111"
  shadow-pink: "#FF4D94"
  candy-yellow: "#FFE01B"
  on-candy-yellow: "#111111"
  candy-pink: "#FF7DB1"
  on-candy-pink: "#111111"
  candy-blue: "#85C7F2"
  on-candy-blue: "#111111"
  candy-mint: "#6BE689"
  on-candy-mint: "#111111"
  candy-lavender: "#D9BFFF"
  on-candy-lavender: "#111111"
  candy-cyan: "#9BEBF5"
  on-candy-cyan: "#111111"
  candy-coral: "#FF6B6B"
  on-candy-coral: "#111111"
  success: "#128047"
  on-success: "#FFFFFF"
  warning: "#B45309"
  on-warning: "#FFFFFF"
  light:
    primary: "#FFE01B"
    on-primary: "#111111"
    primary-container: "#FFF1B6"
    on-primary-container: "#111111"
    secondary: "#FF7DB1"
    on-secondary: "#111111"
    secondary-container: "#FFD9E8"
    on-secondary-container: "#111111"
    tertiary: "#85C7F2"
    on-tertiary: "#111111"
    error: "#D92D20"
    on-error: "#FFFFFF"
    error-container: "#FFDAD6"
    on-error-container: "#93000A"
    background: "#FAF8F2"
    on-background: "#111111"
    surface: "#FAF8F2"
    surface-container-lowest: "#FFFFFF"
    surface-container-low: "#F5F1E6"
    surface-container: "#EFE9D8"
    surface-container-high: "#E6DFCB"
    on-surface: "#111111"
    on-surface-variant: "#4A463B"
    outline: "#111111"
    outline-variant: "#C9C2B0"
    shadow: "#111111"
  dark:
    primary: "#FFE01B"
    on-primary: "#111111"
    primary-container: "#383000"
    on-primary-container: "#FFE01B"
    secondary: "#FF7DB1"
    on-secondary: "#111111"
    secondary-container: "#4D172E"
    on-secondary-container: "#FFD9E8"
    tertiary: "#85C7F2"
    on-tertiary: "#111111"
    error: "#FFB4AB"
    on-error: "#690005"
    error-container: "#93000A"
    on-error-container: "#FFDAD6"
    background: "#161511"
    on-background: "#FAF8F2"
    surface: "#161511"
    surface-container-lowest: "#1F1D18"
    surface-container-low: "#26241D"
    surface-container: "#2E2B23"
    surface-container-high: "#38352B"
    on-surface: "#FAF8F2"
    on-surface-variant: "#CEC6B4"
    outline: "#FAF8F2"
    outline-variant: "#4C4739"
    shadow: "#000000"
```

## Typography

Flipp uses **Plus Jakarta Sans** (ExtraBold / Bold) for expressive, punchy Candy Brutalism headlines and action labels, paired with **Rubik** for clean, high-legibility body copy and metadata, and **Red Hat Mono** for file sizes, page counts, and storage paths.

```yaml
typography:
  display-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 36px
    fontWeight: 800
    lineHeight: 40px
    letterSpacing: -0.75px
  display-lg-mobile:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 30px
    fontWeight: 800
    lineHeight: 34px
    letterSpacing: -0.5px
  headline-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 24px
    fontWeight: 800
    lineHeight: 30px
    letterSpacing: -0.35px
  headline-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 20px
    fontWeight: 800
    lineHeight: 26px
    letterSpacing: -0.25px
  title-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 17px
    fontWeight: 700
    lineHeight: 22px
    letterSpacing: -0.1px
  title-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 15px
    fontWeight: 700
    lineHeight: 20px
    letterSpacing: 0px
  body-lg:
    fontFamily: "Rubik"
    fontSize: 15px
    fontWeight: 400
    lineHeight: 22px
    letterSpacing: 0px
  body-md:
    fontFamily: "Rubik"
    fontSize: 13px
    fontWeight: 400
    lineHeight: 18px
    letterSpacing: 0px
  label-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 14px
    fontWeight: 700
    lineHeight: 18px
    letterSpacing: 0px
  label-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 12px
    fontWeight: 700
    lineHeight: 16px
    letterSpacing: 0.1px
  label-sm:
    fontFamily: "Rubik"
    fontSize: 11px
    fontWeight: 600
    lineHeight: 14px
    letterSpacing: 0.2px
  mono-sm:
    fontFamily: "Red Hat Mono"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0px
```

## Layout & Spacing

Built for native Android smartphones (`390px` compact baseline, scaling to `600dp+` medium/tablet grids) with edge-to-edge system bar awareness, `16px` horizontal screen gutters, and generous `48dp` minimum touch targets. An `8px` base grid (with `4px` half-step) governs all component padding and section rhythm.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 12px
  gutter-lg: 16px
  gutter-xl: 24px
  section: 28px
  page-margin: 16px
```

## Elevation & Depth

Flipp rejects soft ambient drop shadows, blur, and glassmorphism. Hierarchy is achieved through **hard-offset solid shadows** (`3px 3px 0 #111111` for compact buttons/badges, `4px 4px 0 #111111` for primary action cards and banners, and `3px 3px 0 #FF4D94` pink offset shadows for secondary tool grid tiles) paired with uniform `2px`–`2.5px` solid `#111111` borders.

## Shapes

Strict Candy Brutalism shape language: **all buttons, icon badges, chips, inputs, and interactive pills must be fully circular (`9999px` / `rounded-full`)**, and **all cards, containers, and dropzones must feature heavily rounded corners (`24px` / `rounded-xl`)** to keep the brutalist geometry playful and tactile.

```yaml
rounded:
  sm: 16px
  DEFAULT: 20px
  md: 24px
  lg: 24px
  xl: 24px
  full: 9999px
```

## Motion & Micro-interaction

Interactions feel physically mechanical—like pressing a spring-loaded keycap. Pressing a card or button translates it `2px` down and `2px` right while collapsing its offset shadow, snapping back in `100ms`.

```yaml
motion:
  press-snap:
    duration: 100ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  sheet-enter:
    duration: 240ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  sheet-exit:
    duration: 160ms
    delay: 0ms
    timingFunction: cubic-bezier(0.4, 0, 1, 1)
```

## Voice & Content Strategy

- **Tone:** Direct, reassuring, utility-first. Zero marketing fluff or buzzwords.
- **Capitalisation:** Title Case for tool names (`Compress PDF`, `Merge PDFs`), Sentence case for descriptions and privacy copy (`Your files stay on your device.`).
- **Action Labels:** Always verb-first (`Compress PDF`, `Select File`, `Save to Files`, `Share PDF`).
- **State Copy:** Clear, actionable feedback with file size/page numbers in `tabular-nums` (`14.2 MB → 2.8 MB`).

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Badge** → `@components/badge.html` — `badge-numeric`, `badge-dot`
- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Chip** → `@components/chip.html` — `chip-action`, `chip-input`, `chip-with-icon`
- **Input Field** → `@components/input-field.html` — `input-field-text`, `input-field-icon`
