# YUZIN 2.0 DESIGN SYSTEM REFERENCE (PHASE 28.2)

**Design Language:** Calm Companion Canvas  
**Package:** `com.example.ui.theme` & `com.example.ui.components`  
**Theme Entrypoint:** `MyApplicationTheme(themeMode, reducedMotionOverride, content)`

---

## 1. Quick Access API (`YuzinTheme`)

| Accessor | Backing Type | Purpose |
| --- | --- | --- |
| `MaterialTheme.colorScheme` | `ColorScheme` | Primary M3 surface, container, accent, outline, and error roles |
| `MaterialTheme.typography` | `Typography` | Core M3 hierarchy (`displayLarge`..`labelSmall`) |
| `MaterialTheme.shapes` | `Shapes` | M3 corner rounding (`6/10/14/20/28.dp`) |
| `YuzinTheme.colors` | `YuzinSemanticColors` | Extended semantic tokens (status, voice states, orb, disabled/selected) |
| `YuzinTheme.typography` | `YuzinExtendedTypography` | `caption`, `technical`, `codeBlock`, `metricValue` |
| `YuzinTheme.spacing` | `YuzinSpacingTokens` | 8dp spatial grid, padding, dialog/button sizes, window breakpoints |
| `YuzinTheme.motion` | `YuzinMotionConfig` | Reduced-motion flag and `<300ms` timing constants |

---

## 2. Color Tokens (`Color.kt` & `Theme.kt`)

### Core Surfaces & Accents

| Semantic Token | Light Value | Dark Value | Intended Usage |
| --- | --- | --- | --- |
| `canvas` / `background` | `#F8FAFC` | `#0B0F17` | Screen canvas behind cards & scaffolds |
| `surface` | `#FFFFFF` | `#131A26` | Primary cards, dialogs, bottom sheets |
| `surfaceVariant` | `#F1F5F9` | `#1C2536` | Secondary chips, subtle wells, assistant containers |
| `surfaceElevated` | `#E2E8F0` | `#243045` | Elevated pills, composer bars |
| `primary` | `#4F46E5` | `#818CF8` | Primary CTAs, active tabs, speaking accent |
| `secondary` | `#0D9488` | `#2DD4BF` | Secondary actions, listening accent |
| `tertiary` | `#D97706` | `#FBBF24` | Thinking/processing highlight, warm accents |
| `textPrimary` / `onSurface` | `#0F172A` | `#F8FAFC` | Headings and primary copy |
| `textSecondary` / `onSurfaceVariant` | `#475569` | `#94A3B8` | Subtitles, metadata, secondary labels |
| `border` / `outline` | `#CBD5E1` | `#313F57` | Outlined controls, crisp card dividers |
| `divider` / `outlineVariant` | `#E2E8F0` | `#1F2937` | Hairline separators & subtle card borders |

### Functional & Voice State Tokens (`YuzinTheme.colors`)

| Token Group | Fields | Light Accent | Dark Accent |
| --- | --- | --- | --- |
| Success | `success`, `successContainer`, `onSuccessContainer` | `#047857` | `#34D399` |
| Warning | `warning`, `warningContainer`, `onWarningContainer` | `#B45309` | `#FBBF24` |
| Error | `error`, `errorContainer`, `onErrorContainer` | `#DC2626` | `#F87171` |
| Info | `info`, `infoContainer`, `onInfoContainer` | `#0284C7` | `#38BDF8` |
| Voice Listening | `voiceListening`, `voiceListeningContainer` | `#0D9488` | `#2DD4BF` |
| Voice Processing | `voiceProcessing`, `voiceProcessingContainer` | `#D97706` | `#FBBF24` |
| Voice Speaking | `voiceSpeaking`, `voiceSpeakingContainer` | `#4F46E5` | `#818CF8` |
| Control States | `disabledContainer`, `disabledContent`, `selectedContainer`, `selectedContent` | Neutral / `#EEF2FF` | Neutral / `#262D59` |
| Orb | `orbCore`, `orbSecondary`, `orbGlow` | Indigo / Teal | Indigo / Teal |

---

## 3. Typography Scale (`Type.kt`)

| Role | Font Family | Weight | Size / Line Height | Notes |
| --- | --- | --- | --- | --- |
| `displayLarge..Small` | `Plus Jakarta Sans` | Bold / SemiBold | `44/52`, `36/44`, `30/36 sp` | Hero & onboarding headings |
| `headlineLarge..Small` | `Plus Jakarta Sans` | Bold / SemiBold | `28/34`, `24/30`, `20/26 sp` | Screen headers & section titles |
| `titleLarge` | `Plus Jakarta Sans` | SemiBold | `18/24 sp` | Dialog titles & top bar titles |
| `titleMedium`, `titleSmall` | `Inter` | SemiBold | `16/22`, `14/20 sp` | Card headers & group titles |
| `bodyLarge`, `bodyMedium`, `bodySmall` | `Inter` | Normal | `16/24`, `14/20`, `12/17 sp` | Chat bubbles & body copy |
| `labelLarge..Small` | `Inter` | SemiBold / Medium | `14/20`, `12/16`, `11/14 sp` | Buttons, chips, badges |
| `YuzinTheme.typography.technical` | `JetBrains Mono` | Normal | `12/18 sp` | Diagnostics & metrics (`tnum`) |
| `YuzinTheme.typography.codeBlock` | `JetBrains Mono` | Normal | `13/19 sp` | Markdown/JSON blocks (`tnum`) |
| `YuzinTheme.typography.metricValue` | `Plus Jakarta Sans` | Bold | `22/28 sp` | Numeric dashboard KPIs (`tnum`) |

---

## 4. Spacing, Radii, Breakpoints & Motion

### Spacing (`YuzinTheme.spacing`) & Window Classes
- **Scale:** `xxs = 4.dp`, `xs = 8.dp`, `sm = 12.dp`, `md = 16.dp`, `lg = 24.dp`, `xl = 32.dp`, `xxl = 48.dp`.
- **Interactive Ergonomics:** `buttonHeight = 48.dp`, `inputMinHeight = 48.dp`, `minTouchTarget = 48.dp`, `dialogPadding = 24.dp`, `dialogContentMaxHeight = 420.dp`.
- **Breakpoints (`resolveYuzinWindowSize`):** `COMPACT (<600.dp)` (`16.dp` margin), `MEDIUM (600..839.dp)` (`24.dp` margin, `640.dp` max reading width), `EXPANDED (>=840.dp)` (`24.dp` margin, `720.dp` max reading width).

### Shapes (`YuzinShapes` & `YuzinComponentShapes`)
- `YuzinShapes`: `extraSmall=6.dp`, `small=10.dp`, `medium=14.dp`, `large=20.dp`, `extraLarge=28.dp`.
- `YuzinComponentShapes`: `Pill=999.dp`, `Chip=10.dp`, `Card=14.dp`, `ActionCard=16.dp`, `Dialog=20.dp`, `BottomSheet=20.dp top`, `Composer=28.dp`, `UserBubble=(20,20,6,20)`, `AssistantCard=(6,18,18,18)`, `CodeBlock=12.dp`.

### Motion (`YuzinMotion` & `YuzinTheme.motion`)
- `MICRO_DURATION_MS = 150`, `STANDARD_DURATION_MS = 220`, `NAVIGATION_DURATION_MS = 260`.
- Helpers: `microSpring(reducedMotion)`, `standardTween(reducedMotion)`, `navigationTween(reducedMotion)`, `bannerEnter(reducedMotion)`, `bannerExit(reducedMotion)`. All specs return `snap()` / zero-duration fades when `reducedMotion == true`.

---

## 5. Shared UI Primitives (`ui/components/`)

- `YuzinBrandLogo(height, forceDarkSurface)` — Selects `yuzin_logo_light` or `yuzin_logo_dark` cleanly at locked `1.43f` ratio.
- `YuzinSurfaceCard` — Flat `0.dp` elevation outlined surface (`14.dp` radius, `0.5.dp` `outlineVariant` border).
- `YuzinPrimaryButton`, `YuzinTonalButton`, `YuzinOutlinedButton`, `YuzinDestructiveButton` — All `48.dp` min height with accessible disabled tokens.
- `YuzinStatusBanner` — `INFO`, `SUCCESS`, `WARNING`, `ERROR` severities with optional action & dismiss icon button.
- `YuzinSectionHeader`, `YuzinMetricTile`, `YuzinBadge` — Standardized section headers, tabular KPI tiles, and semantic status/selection pills.
- `YuzinBoundedDialog` — Scroll-safe dialog (`widthIn(max = 520.dp)`, `heightIn(max = 600.dp)`, inner scroll `heightIn(max = 420.dp)`), avoiding Material 3 `AlertDialog` + `OutlinedTextField` measure loops.
