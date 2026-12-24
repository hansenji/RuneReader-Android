# Rune Reader - Design Specification

This document defines the design language, color palette, typography system, component guidelines, adaptive layouts, and visual patterns for **Rune Reader**. It is designed as a direct visual sibling to **Skald**: sharing the exact same deep Obsidian surfaces, typography, glassmorphism overlays, and Material 3 adaptive architecture, while introducing a distinct **Rune Cyan** primary accent so the two apps feel cohesive yet immediately distinguishable.

---

## 1. Design Philosophy

Rune Reader draws from the Norse tradition of carved runes glowing against dark stone. Its visual design balances atmospheric library browsing with completely distraction-free comic reading:

- **Sibling Cohesion with Skald**: Identical dark obsidian backdrops, slate typography hierarchy, `16.dp`/`24.dp` rounded geometry, glassmorphic sheets, and adaptive navigation chrome.
- **Artwork-First Immersion**: In library and detail views, blurred cover backdrops and crisp `2:3` portrait cards let comic artwork shine. Inside the reader, all chrome disappears against a pure-black OLED canvas so panels take 100% of the focus.
- **Tactile & Readable**: High-contrast slate text tokens, clean `4.dp` progress indicators, and subtle `1.dp` translucent borders define hierarchy without visual noise.
- **Adaptive Across Screens**: Scales seamlessly from one-handed phone reading to tablet two-page spreads and Chromebook/desktop keyboard navigation.

---

## 2. Color System & Palettes

Rune Reader implements a **Premium Obsidian & Rune Cyan** dark color palette (locked to dark mode, matching Skald).

### A. Core Color Swatches

Declared in `dev.vikingsen.runereader.theme.Color.kt`:

| Color Token | Hex Value | Purpose |
| :--- | :--- | :--- |
| **`PureBlack`** | `#000000` | OLED pure-black canvas used as the default comic reader backdrop. |
| **`DarkBg`** | `#0B0F19` | Deep obsidian background. Used for full-screen app layout backdrops (shared with Skald). |
| **`DarkSurface`** | `#151D30` | Dark slate surface container. Used for cards, dialogs, bottom sheets, and navigation chrome (shared with Skald). |
| **`DarkSurfaceVariant`** | `#222E4B` | Slate variant surface. Used for secondary containers, chips, borders, and input outlines (shared with Skald). |
| **`RuneCyan`** | `#38BDF8` | Luminous ice-blue/cyan accent. Primary brand color for Rune Reader. Used for active nav items, progress tracks, primary buttons, and focus states. |
| **`ElectricPurple`** | `#BB86FC` | Vibrant purple secondary accent (Skald's primary). Used for secondary controls, selected filter chips, and highlight badges. |
| **`SoftPink`** | `#FF79C6` | Vibrant tertiary accent. Used for alternate badges, destructive/error highlights, and fallback gradients (shared with Skald). |
| **`TextPrimary`** | `#F1F5F9` | Slate 100. High-contrast neutral color for headers, titles, and body text. |
| **`TextSecondary`** | `#94A3B8` | Slate 400. Mid-contrast neutral color for metadata, volume/chapter counts, and secondary labels. |
| **`TextMuted`** | `#64748B` | Slate 500. Low-contrast neutral color for disabled controls, unread-complete dim states, and placeholders. |

### B. Material 3 Color Scheme Mapping

Mapped inside `RuneReaderTheme` in `dev.vikingsen.runereader.theme.Theme.kt`:

```kotlin
private val RuneReaderDarkColorScheme = darkColorScheme(
    primary = RuneCyan,
    secondary = ElectricPurple,
    tertiary = SoftPink,
    background = DarkBg,
    surface = DarkSurface,
    surfaceVariant = DarkSurfaceVariant,
    onPrimary = Color(0xFF082F49),       // Deep sky/navy for high contrast on RuneCyan
    onSecondary = Color(0xFF1E1B4B),     // Deep violet for text on ElectricPurple
    onTertiary = Color(0xFF4A044E),      // Deep magenta for text on SoftPink
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary
)
```

---

## 3. Typography System

Matches Skald's Material Design 3 typography hierarchy in `dev.vikingsen.runereader.theme.Type.kt`:

| Material Type | Weight | Size (SP) | Line Height | Letter Spacing | Usage |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`Title Large`** | Bold / Normal | `22.sp` | `28.sp` | `0.sp` | Top app bar titles, series detail headings. |
| **`Body Large`** | Normal | `16.sp` | `24.sp` | `0.5.sp` | Synopses, chapter list titles, sheet actions, text inputs. |
| **`Body Medium`** | Normal | `14.sp` | `20.sp` | `0.25.sp` | Series card titles, secondary descriptions, chips. |
| **`Label Medium`** | Medium / Bold | `12.sp` | `16.sp` | `0.5.sp` | Badges, unread counters, page indicators (`12 / 34`). |
| **`Label Small`** | Medium | `11.sp` | `16.sp` | `0.5.sp` | Status micro-text, format pills (`CBZ`, `CBR`), chapter numbers. |

---

## 4. Visual Components & Styling Patterns

### A. Series / Comic Card Grid (`ComicCard`)

Adapted from Skald's `BookCard` for portrait comic/manga covers:
- **Dimensions**: Adaptive grid with a minimum card width of `136.dp` (compact phone: 2–3 columns; tablet/desktop: 4–6 columns).
- **Aspect Ratio**: Portrait `2:3` (`aspectRatio(2f / 3f)`) with `ContentScale.Crop`.
- **Border & Corners**: Entire card clipped to `16.dp` rounded corners on `DarkSurface` (`#151D30`).
- **Badges**:
  - *Unread Count / Read Badge (TopStart)*:
    - If completed: `Icons.Default.CheckCircle` tinted `RuneCyan` (`primary`) in a translucent dark circle (`Color(0x99000000)`).
    - If unread chapters remain (series level): Compact pill showing remaining count (e.g., `12`) in `RuneCyan` with `onPrimary` bold text.
  - *Downloaded Badge (TopEnd)*: `Icons.Default.OfflinePin` tinted green (`Color(0xFF4ADE80)`) in a translucent dark circle (`Color(0x99000000)`) when available offline.
  - *Format Badge (Optional, BottomEnd above progress)*: Subtle translucent pill (`Color(0xB3000000)` scrim) labeling non-comic formats (`EPUB`, `PDF`) so users know which reader will open.
- **Progress Bar**: A `4.dp` `LinearProgressIndicator` (`RuneCyan` track fill) overlays the bottom edge of the cover art when in-progress (not yet completed).

```
+-----------------------+
| [12]            [Pin] |
|                       |
|      (Cover Art)      |
|          2:3          |
|                       |
|                       |
|=====[Progress]========| <-- Overlay progress (4dp, RuneCyan)
| Series / Issue Title  | <-- Bold, 14sp, Max 1 line
| Vol. 3 • Ch. 14       | <-- Slate 400, 12sp, Max 1 line
+-----------------------+
```

### B. Series Detail Header (`SeriesDetailScreen`)

Echoes Skald's immersive blurred cover aesthetic:
1. **Backdrop Layer**: Series cover blurred (`40.dp`) spanning the header area, faded smoothly into `DarkBg` (`#0B0F19`) via a vertical gradient scrim.
2. **Header Content**:
   - Elevated `2:3` cover thumbnail (`16.dp` corners, `1.dp` `Color(0x33FFFFFF)` border).
   - Title, publication status / year, library tag, and prominent **Continue Reading / Read** CTA button (`RuneCyan` fill) + **Download** action button.
   - Collapsible synopsis and genre/tag chips (`DarkSurfaceVariant`).
3. **Content Sections**: Grouped tabs or sections for **Volumes**, **Chapters / Issues**, and **Specials**, each displaying thumbnail, title, page count, reading progress bar, and download state.

### C. Immersive Comic Reader Chrome (`ReaderScreen`)

- **Canvas**: Edge-to-edge full screen with system bars hidden during active reading. Default background is `PureBlack` (`#000000`) for OLED contrast (configurable to `DarkBg` `#0B0F19` in reader settings).
- **HUD Overlay (Toggled by Center Tap)**:
  - Smooth fade/slide-in translucent top and bottom bars using `DarkSurface` at `0.88f` alpha with `1.dp` `Color(0x1EFFFFFF)` borders.
  - **Top Bar**: Back button, Series + Chapter title, the Guided View toggle (focus icon, highlighted when on; hidden in Vertical mode), and the Reader Settings action. Reading mode is changed from the Reader Settings sheet.
  - **Bottom Bar**: Interactive page scrubber slider (`RuneCyan` active track) with live page preview indicator, plus Previous Chapter / Next Chapter buttons.
  - **Subtle Page Counter (Optional)**: Unobtrusive `11.sp` translucent pill (`14 / 32`) in the bottom corner, shown in both HUD states when enabled; with the HUD open it rises to sit just above the bottom bar.

### C2. EPUB Reader Chrome (`EpubReaderScreen`)

Unlike the comic canvas, the EPUB reader is themed by the reading palette (`EpubThemePalette`) rather than the app's dark scheme, so text pages, HUD, and sheets (TOC, footnotes, dictionary, settings) stay legible on light backgrounds:

| Theme | Background | Text | Link |
| :--- | :--- | :--- | :--- |
| **Light** | `#FAF8F5` | `#1E1E1E` | `#2563EB` |
| **Sepia** | `#F4ECD8` | `#3B2F23` | `#8B4513` |
| **Dark** | `#1A1B1E` | `#E2E2E6` | `#7AA2F7` |
| **OLED Black** | `#000000` | `#DCDCE0` | `#7AA2F7` |

### D. Contextual Item Action Sheet (`ItemActionBottomSheet`)

Matches Skald's `ItemMoreMenuBottomSheet`:
- Material 3 `ModalBottomSheet` on `DarkSurface` (`#151D30`) with `RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)` and a `1.dp` `DarkSurfaceVariant` (`#222E4B`) top border.
- Full-width rows (`minHeight = 48.dp`), `TextSecondary` or `RuneCyan` icons, `TextPrimary` `BodyLarge` labels.
- Typical actions: *Continue Reading*, *Mark as Read / Unread*, *Download for Offline*, *Add to Want to Read*, and destructive actions (*Remove Download*, *Reset Progress*) highlighted in `SoftPink` / `error`.

---

## 5. Adaptive Layouts & Form Factors

### A. Top-Level Navigation (`NavigationSuiteScaffold`)
- **Phone (Compact, `< 600dp`)**: Bottom `NavigationBar` (`Home`, `Library`, `Settings`).
- **Tablet / Foldable / Desktop (`>= 600dp`)**: Leading `NavigationRail` (`Home`, `Library`, `Settings`).
- Icons toggle between Outlined (unselected) and Filled (selected) variants.

### B. Tablet, Foldable & Desktop Adaptations
- **Library & Home**: Adaptive grid column counts and horizontal carousels that scale smoothly with window width.
- **Series Detail**: On expanded screens (`>= 840dp`), side-by-side two-pane layout (cover/metadata pinned on left, scrollable volumes/chapters list on right).
- **Reader**: Automatic or user-toggled **Double-Page Spread** mode when width exceeds height (landscape tablets, unfolded foldables, desktop windows), with cover-page offset support and full keyboard shortcuts.

---

## 6. Dynamic Asset Fallbacks

When a cover image is missing or fails to load:
- **Fallback Art**: Diagonal linear gradient from `RuneCyan` (`primary`) to `ElectricPurple` (`secondary`).
- **Fallback Text**: First character of the series/comic title drawn centered in white, bold (`42.sp` on grid cards, `32.sp` on detail headers).
