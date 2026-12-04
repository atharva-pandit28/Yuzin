# Yuzin 2.0 — Phase 28.2+ Complete Design System Specification

**Project:** Yuzin Android  
**Package:** `com.aistudio.yuzin.kmzrt`  
**Phase:** 28.1 Blueprint (`ui/theme/` Specification for Phase 28.2+)

---

## 1. Visual Identity & Aesthetic Direction

- **Theme Name:** **Calm Companion Canvas** (Modern, warm-neutral editorial surfaces paired with signature luminescent teal-cyan accents).
- **Guiding Principles:**
  1. **Typography & Whitespace First:** Assistant messages read like a clean editorial document rather than boxed system logs. Generous padding (`16.dp`–`20.dp` screen margins, `24.dp` section breaks) replaces heavy `1.dp` borders around every element.
  2. **Zero Legacy Color Leakage:** Every UI component consumes `MaterialTheme.colorScheme` or scoped `LocalYuzinSemanticColors.current`. Direct imports of dark-only aliases (`YuzinVoid`, `YuzinSuccess`, `YuzinWarning`, `Color.White`) are prohibited in UI composables.
  3. **Restrained Luminance:** Cyan/teal brand color is reserved for active intent (primary CTA, active mic, user turn highlight, selected state), not sprinkled on 12 status pills simultaneously.
  4. **Honest Status Representation:** Voice, local fallback, grounded web search, and diagnostics states use calm, legible semantic tokens (`success`, `warning`, `error`, `info`). Never claim Gemini Live.

---

## 2. Color Palette & Light / Dark Theme Tokens

### 2.1 Core Light & Dark `MaterialTheme.colorScheme` Mapping
Maps cleanly to Compose Material 3 (`compose-bom:2024.09.00`) tonal surfaces (`surfaceContainerLowest`..`surfaceContainerHighest`):

| M3 Token | Light Theme Hex | Dark Theme Hex | Usage in Yuzin 2.0 |
|---|---|---|---|
| `background` | `#F9FAFB` *(Warm Alabaster)* | `#0B0F17` *(Deep Obsidian Slate)* | Root screen canvas behind Chat, Settings, Studio |
| `onBackground` | `#0F172A` | `#F1F5F9` | Primary headings & reading copy |
| `surface` | `#FFFFFF` | `#111827` | Top bars, primary cards, modal containers |
| `onSurface` | `#0F172A` | `#F1F5F9` | Primary card & message text |
| `surfaceVariant` | `#F1F5F9` | `#1B2434` | Composer pill, secondary pills, filter chips |
| `onSurfaceVariant` | `#475569` | `#94A3B8` | Subtitles, metadata, timestamps, hints |
| `surfaceContainerLowest` | `#FFFFFF` | `#080B11` | Code block backgrounds / inset panels |
| `surfaceContainerLow` | `#F4F6F9` | `#141C2B` | Grouped settings list containers |
| `surfaceContainer` | `#ECEFF4` | `#1A2334` | Navigation drawer / rail / default cards |
| `surfaceContainerHigh` | `#E4E9F0` | `#222D42` | Elevated hover / active session row |
| `surfaceContainerHighest` | `#DCE3EC` | `#2B3850` | Highlighted banners, bottom sheet handles |
| `primary` | `#0D7A8A` *(Deep Ocean Teal)* | `#2DD4BF` *(Luminous Mint Teal)* | Primary buttons, send button, active mic, brand links |
| `onPrimary` | `#FFFFFF` | `#042F2E` | Icon/text inside filled primary buttons |
| `primaryContainer` | `#E0F4F6` | `#134E4A` | **User chat message bubble**, selected gear/mode chips |
| `onPrimaryContainer` | `#083344` | `#CCFBF1` | Text inside user bubble & selected chips |
| `secondary` | `#2563EB` *(Calm Azure)* | `#60A5FA` *(Soft Sky Azure)* | Voice active wave accent, knowledge citations |
| `onSecondary` | `#FFFFFF` | `#0F172A` | Icon/text on secondary badges |
| `secondaryContainer` | `#DBEAFE` | `#1E3A5F` | Listening waveform pill, active nav pill indicator |
| `onSecondaryContainer` | `#1E3A8A` | `#DBEAFE` | Text inside listening/nav active indicators |
| `tertiary` | `#B45309` *(Warm Ochre)* | `#FBBF24` *(Amber Glow)* | Thinking spinner highlight, inferred-memory marker |
| `tertiaryContainer` | `#FEF3C7` | `#451A03` | Inferred badge surface, follow-up caution |
| `onTertiaryContainer` | `#78350F` | `#FDE68A` | Text on inferred / thinking badges |
| `outline` | `#CBD5E1` | `#2D3A4F` | Hairline dividers (`0.5.dp`–`1.dp`) & outlined buttons |
| `outlineVariant` | `#E2E8F0` | `#1F2937` | Subtle separators inside grouped lists |
| `error` | `#DC2626` | `#F87171` | Mic failure, destructive delete CTA, error banners |
| `onError` | `#FFFFFF` | `#450A0A` | Label on filled destructive button |
| `errorContainer` | `#FEE2E2` | `#450A0A` | Dismissible error banner container |
| `onErrorContainer` | `#7F1D1D` | `#FECACA` | Text inside error banner |

### 2.2 Scoped `YuzinSemanticColors` Extension (`LocalYuzinSemanticColors`)
Replaces legacy `YuzinSuccess`/`YuzinWarning`/`YuzinOrbCore` with theme-aware tokens:

| Semantic Token | Light Value | Dark Value | Purpose |
|---|---|---|---|
| `success` / `successContainer` / `onSuccessContainer` | `#059669` / `#D1FAE5` / `#064E3B` | `#34D399` / `#064E3B` / `#A7F3D0` | Synced state, live Gemini verified, approved doc/example |
| `warning` / `warningContainer` / `onWarningContainer` | `#D97706` / `#FEF3C7` / `#78350F` | `#FBBF24` / `#451A03` / `#FDE68A` | Offline / Local fallback, sync conflicts, soft budget limit |
| `info` / `infoContainer` / `onInfoContainer` | `#0284C7` / `#E0F2FE` / `#0C4A6E` | `#38BDF8` / `#0C4A6E` / `#BAE6FD` | Helpful onboarding tips, quiet hours, status notices |
| `orbCore` / `orbGlow` / `orbListening` | `#0D7A8A` / `#38BDF8` / `#059669` | `#2DD4BF` / `#38BDF8` / `#34D399` | `YuzinOrb` radial gradients & harmonic ripples |
| `assistantSurface` / `assistantBorder` | `Color.Transparent` / `Color.Transparent` | `Color.Transparent` / `Color.Transparent` | Editorial flat canvas for normal assistant replies *(optional subtle card only for device action confirmations or code blocks)* |

---

## 3. Typography System (`ui/theme/Type.kt`)

### 3.1 Font Pairing Plan (Installed in Phase 28.2 via `font-util`)
- **Display & Headings:** `Plus Jakarta Sans` (Regular 400, Medium 500, SemiBold 600, Bold 700) — friendly, geometric, approachable without looking boxy or rigid.
- **Body & UI Controls:** `Inter` (Regular 400, Medium 500, SemiBold 600) — crisp legibility for long-form assistant responses, transcripts, and small chips across all font scales.
- **Code & Technical Diagnostics:** `JetBrains Mono` (Regular 400, Medium 500) — monospace code blocks inside chat Markdown and tabular-numeric diagnostics/timers.

### 3.2 Complete Material 3 Type Scale (Using `sp` + Tabular Figures Where Needed)
| Role | Font Family | Size / LineHeight | Weight | Tracking | Primary Use |
|---|---|---|---|---|---|
| `displaySmall` | Plus Jakarta Sans | `32.sp` / `38.sp` | SemiBold | `-0.25.sp` | Voice overlay greeting / empty state hero |
| `headlineMedium` | Plus Jakarta Sans | `24.sp` / `30.sp` | Bold | `-0.2.sp` | Onboarding step prompts, Sign-In header |
| `headlineSmall` | Plus Jakarta Sans | `20.sp` / `26.sp` | SemiBold | `0.sp` | TopAppBar titles (`Yuzin`, `Settings`, `History`) |
| `titleLarge` | Plus Jakarta Sans | `18.sp` / `24.sp` | SemiBold | `0.sp` | BottomSheet headers, dialog titles |
| `titleMedium` | Inter | `16.sp` / `22.sp` | SemiBold | `0.1.sp` | Settings group headers, tool card titles |
| `titleSmall` | Inter | `14.sp` / `20.sp` | SemiBold | `0.1.sp` | Session list titles, reminder titles |
| `bodyLarge` | Inter | `16.sp` / `24.sp` | Regular | `0.15.sp` | **Main Chat message body (user & assistant)** |
| `bodyMedium` | Inter | `14.sp` / `20.sp` | Regular | `0.15.sp` | Composer input, settings descriptions, notes |
| `bodySmall` | Inter | `12.sp` / `17.sp` | Regular | `0.2.sp` | Helper subtext, banner notices, diagnostic lines |
| `labelLarge` | Inter | `14.sp` / `20.sp` | SemiBold | `0.1.sp` | Primary/Secondary CTA buttons |
| `labelMedium` | Inter | `12.sp` / `16.sp` | Medium | `0.3.sp` | Filter chips, gear selector pills, action pills |
| `labelSmall` | Inter | `11.sp` / `14.sp` | Medium | `0.3.sp` | Timestamps, provenance chips (`Verified Sources`) |
| `codeBlock` *(custom)* | JetBrains Mono | `13.sp` / `19.sp` | Regular | `0.sp` | Markdown fenced & inline code blocks (`fontFeatureSettings = "tnum"`) |

---

## 4. Spacing, Layout Grid & Adaptive Breakpoints

### 4.1 4dp / 8dp Spatial Scale (`YuzinSpacing`)
- `xxs = 4.dp`: Inline icon-to-text gap, chip inner micro-gaps
- `xs = 8.dp`: Sibling chip/button spacing, list item internal vertical gap
- `sm = 12.dp`: Card inner gap, list-item separation (`Arrangement.spacedBy(12.dp)`)
- `md = 16.dp`: Standard screen horizontal margin, card internal padding
- `lg = 24.dp`: Section separation, onboarding/dialog padding, drawer horizontal padding
- `xl = 32.dp`: Empty-state hero vertical breathing room

### 4.2 Adaptive Width Constraints (Replacing Mixed `560dp`/`840dp` Values)
- **Compact (`< 600dp`):** Full width minus `16.dp` screen margins; Modal Drawer slides over; single-column lists.
- **Medium (`600dp`–`839dp`, Large Phones / Small Foldables):** Chat & Settings reading column constrained cleanly via `Modifier.widthIn(max = 640.dp)` centered horizontally (`Alignment.CenterHorizontally`).
- **Expanded (`>= 840dp`, Tablets / Unfolded / ChromeOS):**
  - Persistent `NavigationRail` (`72.dp` wide) or permanent History panel (`280.dp`) alongside Chat canvas (`widthIn(max = 720.dp)`).
  - Settings & Studio adopt clean 2-column grid / List-Detail layout where helpful.

---

## 5. Corner Radius & Elevation System (`Shapes.kt`)

| Token | Value | Components |
|---|---|---|
| `extraSmall` | `6.dp` | Inline code span, tiny provenance tags, small progress tracks |
| `small` | `10.dp` | Suggestion chips, standard buttons, compact action tiles |
| `medium` | `14.dp` | Standard cards, Settings group containers, contact/follow-up cards |
| `large` | `20.dp` | Dialogs, modal bottom sheets (top corners), large hero cards |
| `extraLarge` | `28.dp` | Floating pill composer (`RoundedCornerShape(28.dp)`), primary pill CTAs |
| `UserBubbleShape` | `RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)` | Subtle directional tail on bottom-end |
| `ActionCardShape` | `RoundedCornerShape(16.dp)` | Assistant inline action confirmations / call cards / research citations |

**Elevation Discipline:** Avoid stacking `BorderStroke(1.dp)` + `tonalElevation` + `shadowElevation` simultaneously.
- Grouped list cards on background: `colorScheme.surface` + subtle `0.5.dp` `outlineVariant` border, `0.dp` shadow.
- Floating composer & Jump-to-Latest FAB: `surfaceContainerHigh` + `2.dp` tonal elevation + `1.dp` `outlineVariant`.
- Modal sheets & dialogs: `surface` + `6.dp` tonal elevation.

---

## 6. Core Component Specifications

### 6.1 Buttons (`YuzinButtons`)
- **Primary Filled CTA:** Height `>= 48.dp`, `CircleShape` (pill) or `RoundedCornerShape(14.dp)` inside full-width forms, `containerColor = colorScheme.primary`, `contentColor = colorScheme.onPrimary`.
- **Secondary Tonal CTA:** `FilledTonalButton`, `containerColor = colorScheme.surfaceVariant`, `contentColor = colorScheme.onSurface`, used for secondary dialog/card actions (`Preview Voice`, `Make Reminder`).
- **Outlined Utility CTA:** `1.dp` `outline`, used for `Retry`, `Cancel`, `Continue as Guest`.
- **Destructive CTA:** Filled `colorScheme.error` / `onError` **only** inside confirmation dialogs (`Erase Local Data`, `Delete Account`); list triggers use tinted error text/icon rows.
- **Accessibility:** Every `IconButton` and clickable chip enforces `Modifier.minimumInteractiveComponentSize()` (`>= 48.dp`).

### 6.2 Input & Composer Component (`YuzinComposerBar`)
- Unified floating pill anchored with `imePadding()` + `navigationBarsPadding()`:
  - Left: `+` (`Add` / Tools & Attachments trigger — `48.dp`)
  - Center: Borderless `BasicTextField` / transparent `TextField` (`Ask or say anything…`, `maxLines = 5`)
  - Right (contextual):
    - When `composerText.isBlank()`: `[Mic]` (`Dictate`) + `[GraphicEq]` (`Voice Mode` pill, highlighted when `voiceConversationEnabled`)
    - When `composerText.isNotBlank()`: `[Mic]` (optional subtle) + Circular `[ArrowUpward]` (`Send`, `40.dp` visual inside `48.dp` hit target)
    - When `isThinking`: Circular `[Stop]` button replaces Send
    - When `isSpeaking`: Compact interactive `Speaking (Route) • Tap to stop` bar docks smoothly directly above the pill.
- Form inputs in dialogs/settings: **Always use static labels above single-line/multi-line `OutlinedTextField`s (`placeholder = ...`, never floating `label` inside `AlertDialog`)** to guarantee stable Compose measurement across all Android/Robolectric versions.

### 6.3 Message Components (`ChatMessageItem`)
1. **User Turn:** Right-aligned pill (`widthIn(max = 300.dp)` compact / `380.dp` tablet), `primaryContainer` background, `onPrimaryContainer` text, `bodyLarge` (`16.sp`), timestamp shown on tap or subtly muted on latest turn.
2. **Assistant Turn:** Left-aligned full-reading-column block (clean canvas without heavy outer box):
   - **Small Avatar / Header Row (optional for multi-turn grouping):** `20.dp` Yuzin micro-dot + name `Yuzin` + **1 subtle badge only when relevant**:
     - Grounded Sources pill (`2 verified sources` -> taps open expandable source sheet/cards)
     - Approved Knowledge pill (`Knowledge Library (2)`)
     - Device Action badge (`Reminder set` / `Timer started`)
     - Offline/Fallback subtle amber badge (`Answered offline • Tap to retry live`)
   - **Markdown Body:** Parsed `AnnotatedString` (bold, italic, inline `code`, bullet/numbered lists, headings) + dedicated **Code Block Card** (`surfaceContainerLowest`, `JetBrains Mono`, language tag + `Copy Code` button).
   - **Inline Feedback & Utility Row:** Compact `32.dp` visual / `48.dp` accessible touch targets (`Copy`, `Speak/Replay`, `Helpful`, `Needs Work`, and `Retry` only on failed/offline last turn). Secondary items collapse nicely or sit cleanly aligned left under the reply rather than crowding the bottom-right corner.

### 6.4 Status Banners & Cards
- **Single Active Banner Rule in Chat:** Never stack 4 full-width banners vertically (`Error` + `SyncConflict` + `AccountStatus` + `TtsNotice`). Route through a **priority banner slot** (`Error > Contact/Call/Follow-Up Action Card > Sync Conflict > Transient Notice`), showing at most 1 banner + 1 interactive action card at once.

---

## 7. Voice Visual Language & `YuzinOrb` 2.0

- **Sizes by Context:**
  - Empty Chat / Onboarding Hero: `88.dp`–`104.dp`
  - Dedicated Voice Conversation Overlay: `156.dp`–`180.dp`
  - Active Chat Header: **Removed from active scroll area** to save vertical space; replaced by a clean `24.dp` animated state dot/waveform in the top bar or active speaking/listening bar.
- **State Mapping (`SpeechRecognitionState` + `OrbState`):**
  1. `IDLE`: Calm slow breathing scale (`0.97f..1.03f`), primary-to-secondary radial core. Paused (`animateFloat = static`) when off-screen.
  2. `REQUESTING_PERMISSION` / `INITIALIZING`: Gentle rotating ring (`primary` / `outline`), label `"Preparing microphone…"`.
  3. `LISTENING`: Live `audioLevel` (`0f..10f`) drives 3 concentric harmonic bars/ripples around the core (`secondary` teal-blue), accompanied by real-time interim transcript text.
  4. `PROCESSING`: Smooth converging pulse (`tertiary` -> `primary`), label `"Finishing speech…"`.
  5. `GENERATING_REPLY` (`THINKING`): Crisp orbital spin, label `"Thinking…"`.
  6. `SPEAKING`: Multi-harmonic sine modulation synced visually with active TTS playback (`primaryGlow`), route badge (`Speaker` / `Bluetooth` / `Headset`), and prominent `Stop Speaking` control.
  7. `ERROR` / `CANCELLED`: Calm warm coral/amber ring with explicit recovery button (`Retry Mic` or `Open Mic Settings`).

---

## 8. Iconography & Motion Standards

- **Icons:** Migrate consistently to `Icons.Rounded.*` (friendlier, warmer geometry matching Plus Jakarta Sans & `20.dp`–`28.dp` radii) and `Icons.AutoMirrored.Rounded.*` (`ArrowBack`, `Send`, `VolumeUp`, `VolumeMute`, `KeyboardArrowRight`) for RTL readiness.
- **Animation Timing Specs (`MotionTokens`):**
  - Micro-interactions (button press, chip select, toggle): `spring(dampingRatio = 0.8f, stiffness = 500f)` (~`150ms`).
  - Banner / sheet expand-collapse: `tween(220, easing = FastOutSlowInEasing)` (`expandVertically() + fadeIn()`).
  - Screen / mode cross-transitions: `240ms` horizontal slide + fade for hierarchy navigation; `180ms` fade for drawer/tab switches.
  - **Reduced Motion / Low-RAM Respect:** Read Android animator duration scale (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`) or low-memory toggle to skip infinite orb loops and fall back to instantaneous state transitions.
