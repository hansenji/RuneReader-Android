# Specification: Reader, Streaming, Downloads & Format Engines

This specification defines the **Rune Reader** reading experience: content sources and the page pipeline, offline downloads and prefetching, the comic/PDF reader, the EPUB reader, visual enhancements, dictionary lookup, and progress synchronization (Kavita and KOSync).

---

## 1. Formats, Targets & Reader Dispatch

- **`ContentFormat`**: `IMAGE`, `ARCHIVE`, `UNKNOWN`, `EPUB`, `PDF` (mapped to Kavita `MangaFormat` integers `0`–`4`).
- **`ReaderTarget`** (unified open/track target in `:core:model`):
  - `KavitaChapter(serverId, chapterId, seriesId, volumeId, libraryId)`
  - `LocalComic(localComicId, sourceOpdsCatalogId?)`: side-loaded files and OPDS downloads (which are registered in the Local Library).
- **`ReadingProgress`**:
  - `pageNum: Int` (0-indexed page index, matching Kavita's API)
  - `totalPages: Int`
  - `locator: String? = null` (EPUB position via `EpubLocatorCodec`; best-effort Kavita `bookScrollId`)
  - `serverId`, `chapterId` / `localComicId`, `seriesId`, `volumeId`, `libraryId`
  - `updatedAtEpochMs: Long`, `isDirty: Boolean` (offline sync queue), `isCompleted: Boolean`
- **Navigation Routes** (`:feature:reader:api`): `ReaderRoute.KavitaChapter` (with `ChapterStartPosition` `RESUME` / `FIRST_PAGE` / `LAST_PAGE` and an optional transition banner) and `ReaderRoute.LocalComic`.
- **Dispatch**: `ReaderViewModel` loads the target via `ReaderRepository.loadTarget` and selects a UI state by format:
  - `IMAGE`, `ARCHIVE`, `PDF` → comic canvas (`ReaderUiState.Reading`, `ReaderCanvas`).
  - `EPUB` → EPUB reader (`ReaderUiState.EpubReading`, `EpubReaderScreen`).
  - `UNKNOWN` → `ReaderUiState.UnsupportedFormat`.

---

## 2. Content Sources & Page Pipeline

Comic and PDF pages are resolved through the `PageSource` model (`ReaderRepository.resolvePage`) so the reader UI is agnostic to where pages come from:

| `PageSource` | Origin |
| :--- | :--- |
| `KavitaStream(pageNumber, chapterId, serverId)` | Live Kavita page stream |
| `LocalFile(pageNumber, filePath)` | Pinned download or prefetch cache on disk |
| `LocalCbzArchive(pageNumber, localComicId, uri, entryName)` | Entry inside a local `.cbz` |
| `PdfPage(pageNumber, documentId, uri)` | Page rendered from a local or cached PDF |

Each is loaded by a Coil 3 fetcher (`KavitaImageFetcher`, `LocalCbzPageFetcher`, `PdfPageFetcher`), with Coil subsampling/downsampling.

1. **Kavita Online Streaming + Offline Prefetch**:
   - Fetches page count, chapter metadata, and page dimensions from Kavita (`GET /api/Reader/chapter-info?chapterId={id}&includeDimensions=true`), which returns `ChapterInfoDto` including `pageDimensions` (`FileDimensionDto` with `width`, `height`, `pageNumber`, `isWide`) and `doublePairs`.
   - Streams individual pages on demand via `GET /api/Reader/image?chapterId={id}&page={page}&apiKey={apiKey}&extractPdf=false` through Coil 3 and the authenticated Ktor client (see [auth_spec.md §6](auth_spec.md)).
   - Because Kavita extracts CBZ and CBR (including RAR5) server-side, **both CBZ and CBR comics hosted on Kavita work seamlessly**.
   - **Two-Tier Smart Prefetching (`TwoTierPrefetchEngine`)**:
     - **Immediate Window (High Priority)**: Prioritizes `currentPage` and `currentPage + 1..3` into memory + disk so page turns render in `< 100ms`.
     - **Background Chapter & Volume Offline Prefetch (Low Priority)**: Once the immediate window is loaded, prefetches the **remaining pages of the active chapter**—and, according to `PrefetchScope` (`ACTIVE_CHAPTER`, `NEXT_CHAPTER`, `CURRENT_VOLUME`), the next chapter or remaining chapters in the current volume—into a persistent offline cache (default: Wi-Fi only via `prefetchWifiOnly`, bounded by a configurable cache size with LRU eviction).
     - Prefetched chapters remain readable offline even if the user loses connectivity mid-read or closes and reopens the app.
2. **Kavita PDF & EPUB Chapters**:
   - PDF chapters are fetched from `GET /api/Reader/pdf` and cached locally, then rendered page-by-page through the comic canvas.
   - EPUB chapters are fetched from `GET /api/Download/chapter` and cached locally for the EPUB reader. Kavita returns `403` when the user lacks the Download role; the reader surfaces permission guidance instead of a generic error.
3. **Pinned Offline Downloads (`PinnedDownloadManager`)**:
   - Users can explicitly download/pin individual **Chapters**, entire **Volumes**, or full **Series** for permanent offline reading (immune to automatic LRU cache eviction until removed by the user).
   - Pinning reuses any pages already fetched by the prefetch cache to avoid redundant network transfers.
   - Downloads are stored in app-private storage per server (`offline_pages/<serverId>/<chapterId>`); PDF and EPUB chapters are stored as a single document file (e.g., `chapter.pdf`) in the chapter directory. Both CBZ and CBR chapters from Kavita work offline without native RAR5 extraction on-device.
   - On Android, a persistent Room-backed queue is executed by `PinnedDownloadWorker` (WorkManager, `DATA_SYNC` foreground service) with a cancel action, process-death resumption, progress notifications, and the optional `downloadsWifiOnly` constraint. Transient errors (network, 5xx, 429) keep the chapter queued, and WorkManager retries it with exponential backoff.
   - On Desktop, the same Room-backed queue is executed in-process by `PinnedDownloadManager`. Unfinished downloads resume at launch, and transient errors (network, 5xx, 429) are retried with a 30 s to 5 min exponential backoff.
   - When opening a chapter, the repository resolves pages in priority order: **Pinned Download → Persistent Prefetch Cache → Live Kavita Stream**.
4. **OPDS Acquisitions (`OpdsDownloadManager`)**:
   - Supported OPDS acquisitions (`EPUB`, `CBZ`, `PDF`) are downloaded through the same background download pipeline, notifications, and Wi-Fi constraint as Kavita pinned chapters, into `local_comics/opds/<catalogId>/`, and registered in the Local Library with `sourceOpdsCatalogId` set.
5. **Local Files**:
   - Users open local `.cbz`, `.pdf`, and `.epub` files via Android SAF or `ACTION_VIEW` intents (persisting URI read permissions where granted), or via the Desktop AWT file picker or a command-line file argument.
   - **CBZ**: `:core:archive` reads the ZIP directory, filters supported image entries (`.jpg`, `.jpeg`, `.png`, `.webp`, `.avif`, `.gif`), excludes hidden/macOS metadata (`__MACOSX/`, `._*`), and sorts pages using **natural alphanumeric sorting** (e.g., `page2.jpg` before `page10.jpg`). `ComicInfoParser` reads `ComicInfo.xml` metadata when present.
   - **PDF**: Rendered by `PdfPageRenderer` (Android `PdfRenderer`; Desktop Apache PDFBox).
   - **EPUB**: Parsed by `:core:epub` (see §6).
   - Native local CBR (RAR5) and CB7 extraction is on the [roadmap](roadmap.md) behind `ArchivePageExtractor`.

---

## 3. Reading Modes (Comic & PDF)

All four reading modes can be configured globally in Settings or overridden per-series/per-session in the Reader Settings sheet:

1. **Left-to-Right (LTR) Paged**: Horizontal `HorizontalPager` advancing left-to-right (Western comics).
2. **Right-to-Left (RTL) Paged**: Horizontal `HorizontalPager` reversed for right-to-left manga reading (tap zones and scrubber direction adapt automatically).
3. **Vertical Continuous Scroll (Webtoon)**: `LazyColumn` with zero-gap vertical image stacking for seamless long-strip reading, smooth pinch-to-zoom, and accurate current-page tracking.
4. **Double-Page Spread**:
   - Available on landscape / tablet / foldable / desktop screens (`DoublePageMode`: `AUTO` on wide screens, `ALWAYS`, or `OFF`).
   - Pairs adjacent portrait pages side-by-side (respecting LTR vs RTL ordering) via `ComputeReaderSpreadsUseCase`.
   - **Cover Offset Toggle**: Option to display Page 0 (cover) solo so interior spreads align correctly.
   - **Wide-Page Detection**: Automatically displays double-wide landscape splash pages solo across the full width instead of squishing them next to another page.

### Reading Direction Detection & Per-Series Overrides
- `DetectReadingDirectionUseCase` infers the default direction from Kavita library type and series/comic metadata.
- Per-series (Kavita `seriesId`) and per-local-comic (`localComicId`) overrides for reading mode, fit mode, cover offset, and double-page mode are persisted in the Room `series_reader_override` table and take precedence over auto-detection and global defaults. The Reader Settings sheet offers a one-tap **Reset** to clear an override. Overrides are removed when their server profile or local comic is removed.

---

## 4. Zoom, Fit & Navigation Controls (Comic & PDF)

### A. Fit & Zoom
- **Fit Modes**: *Fit Screen* (default for paged), *Fit Width* (default for vertical/webtoon), and *Fit Height*.
- **Gestures**:
  - Smooth **pinch-to-zoom** (1.0x to 4.0x) with momentum panning when zoomed in.
  - **Double-tap** to toggle between 1.0x and zoomed-in (e.g., 2.2x) centered on the tap point.
  - Panning at the horizontal edge of a zoomed page smoothly hands off to the pager to turn the page.

### B. Navigation & Input
- **Tap Zones** (paged modes; `TapZoneLayout` presets, resolved by `TapZoneResolver`):
  - `DEFAULT`: Leading edge (~25% width) = previous page, center (~50%) = toggle HUD, trailing edge (~25%) = next page.
  - `L_SHAPED`, `KINDLE` (right-handed), `EDGE` (edges only), and `DISABLED` (gestures/keys only).
  - An **Invert** toggle swaps previous/next; RTL mode mirrors zones automatically.
- **Hardware & Keyboard Navigation**:
  - Optional **Volume Up / Volume Down** page turning (configurable in Settings).
  - **Desktop / Chromebook Keyboard Shortcuts**: `Left`/`Right` arrows (respecting LTR/RTL), `Space`/`PageDown`/`PageUp`, `Home`/`End`, and `Escape` to exit the reader.
- **Screen Timeout**: `ReaderScreenTimeout` presets (`SYSTEM_DEFAULT`, 2 / 5 / 10 minutes, `NEVER`) keep the screen awake while reading.
- **Seamless Chapter Transitions** (Kavita):
  - Moving past the last spread or before the first spread (via Kavita's `/api/Reader/next-chapter` and `/api/Reader/prev-chapter`) automatically advances to the adjacent chapter without an interstitial screen:
    - **Paged modes (LTR/RTL)**: Swiping, tapping, or pressing navigation keys past the first/last spread immediately loads the previous/next chapter.
    - **Vertical (Webtoon) mode**: Deliberate overscroll/pull past the top of page 0 or bottom of the last page triggers the previous/next chapter so reading the first or last panel never jumps accidentally.
    - **Landing page & feedback**: Auto-advancing forward opens at page 0; auto-advancing backward opens at the last page/spread; arriving via auto-advance displays a brief (~2s) non-blocking pill banner with the new chapter title while keeping the HUD hidden.

### C. Guided Panel View (paged LTR/RTL)
- **Mode**: `GuidedViewMode` (`OFF`, `PANEL`). The global default lives in `AppPreferences.defaultGuidedViewMode`; a per-series override is stored in `series_reader_override.guidedViewModeValue` (Room v8) and cleared by the settings sheet's **Reset**. Toggled from the reader top bar (focus icon, hidden in Vertical mode), the reader settings sheet, and global Settings. Not available in Vertical (Webtoon) mode.
- **Detection**: `:core:panels` `ClassicalPanelDetector` runs on `Dispatchers.Default` over the Coil-decoded page (downscaled to ~560px wide; already margin-cropped when auto-crop is on). Results are cached per page source, crop flag and direction in `GuidedViewState`, and the neighbouring page is detected as soon as the pager composes it. Splash pages, borderless art and layouts with fewer than 2 or more than 12 panels or under 60% coverage fall back to the full page.
- **Stepping**: Each page is a run of steps: one per panel in reading order (RTL for manga), then a full-page overview, then the page turns. Next/previous tap zones, arrow keys, Space/Page keys, volume keys and horizontal swipes all step. Stepping back from the first panel lands on the previous page's last panel.
- **Presentation**: Animated zoom (~320ms) centres each panel with a little padding (clamped to 1x–4x and to the page edges); an optional **Panel Spotlight** (`AppPreferences.guidedSpotlight`) dims the page around the current panel. Guided view forces single-page spreads and Fit Screen rendering.
- **Manual zoom**: A pinch or double-tap pauses guided zoom for free zooming/panning; the next step resumes it.

---

## 5. Visual Reading Enhancements

Persisted globally in `AppPreferences` and exposed in both the comic and EPUB reader settings sheets and in global Settings:

- **Automatic Margin Cropping** (comic & PDF): `MarginCropDetector` with a KMP Coil 3 `MarginCropInterceptor` trims uniform whitespace borders (Android `Bitmap` and Desktop Skia `Bitmap` implementations).
- **Brightness**: `ReaderBrightnessEffect` controls hardware window brightness on Android, with an extra-dim overlay below system minimum; Desktop uses a software dim overlay.
- **Color Filters** (`ReaderColorFilter`): `NONE`, `GRAYSCALE`, `E_INK_HIGH_CONTRAST`, `INVERT`, `SEPIA`, with adjustable contrast (`0.5x`–`2.0x`), applied to both the comic canvas and the EPUB reader.
- **Reader Background** (comic): `PURE_BLACK` (default) or `DARK_BG`.

---

## 6. EPUB Reader

### A. Parsing (`:core:epub`)
- `OkioEpubDocumentParser` opens the EPUB ZIP via Okio and parses the OPF package (`EpubOpfParser`: metadata, manifest, spine), the TOC (`EpubTocParser`: EPUB 3 NAV with EPUB 2 NCX fallback), and XHTML chapters (`EpubChapterParser`, Ksoup) into a block model (`EpubBlock`).
- `EpubResourceFetcher` (Coil 3) loads images and other resources directly from the archive.
- `EpubLocatorCodec` encodes reading positions into `ReadingProgress.locator`.

### B. Layout & Presentation
- **Paginator**: Native Compose `TextMeasurer`-based `EpubPaginator` laying out 1-page or 2-page spreads, with a **Vertical Scroll** alternative (`EpubLayoutMode`: `PAGINATED`, `SCROLL`).
- **Typography & Layout**: Font family (`EpubFontFamily`: `SERIF`, `SANS_SERIF`, `MONOSPACE`), font size, line spacing, text alignment (`EpubTextAlign`: `START`, `JUSTIFY`), and margins.
- **Themes** (`EpubTheme`): `LIGHT`, `SEPIA`, `DARK`, `OLED_BLACK` (palettes in [design_spec.md](design_spec.md)).
- EPUB settings are persisted globally in `AppPreferences`.

### C. Navigation & Interaction
- Hierarchical **TOC sheet** (`EpubTocSheet`) jumping to spine items and anchors.
- **Internal links** navigate within the book; **footnote links** open an inline popup (`EpubFootnoteSheet`).
- **Illustrations**: Tap-to-zoom lightbox (`EpubIllustrationLightbox`).
- **Dictionary Lookup**: Long-press a word to open `EpubDictionarySheet` (see §7).
- Tap zones, keyboard navigation, brightness, and color filters behave as in the comic reader.

### D. Documented Future Enhancements
Per-EPUB typography/theme/layout overrides in Room, text selection and persistent highlights/notes, in-book full-text search, and `<ruby>` / furigana rendering.

---

## 7. Offline Dictionary

- **Engine (`:core:dictionary`)**: StarDict dictionaries (`.ifo`; 32/64-bit `.idx` / `.idx.gz`; `.syn` synonyms; random-access DictZip `.dict.dz` decompression via `DictZipReader`), indexed into a per-dictionary SQLite `rune_index.db` (`BundledSQLiteDriver`). `WordNormalizer` provides normalized, diacritic-folded, and suffix-fallback matching; `DefinitionFormatter` renders HTML definitions via Ksoup.
- **Management**: Installed dictionaries are tracked in the Room `installed_dictionaries` table and stored under `dictionaries/`. `DictionaryRepository` supports curated downloads (`DictionaryCatalog`, `reader-dict.com`) and local `.zip` import (Android SAF, Desktop AWT picker). Managed from Settings.
- **Lookup**: Long-press in the EPUB reader highlights the word and shows definitions from installed dictionaries, with an optional Wiktionary online fallback and, on Android, an external dictionary app intent.
- *Saved Vocabulary / Vocabulary Builder is deferred.*

---

## 8. Reading Progress Synchronization

### A. Local Persistence & Offline Queue
- Every page turn updates the local Room reading progress immediately (debounced briefly during fast scrubbing).
- If offline or if a sync request fails, `isDirty = true` is persisted. `ProgressSyncEngine` flushes dirty records when connectivity returns or the app resumes (`AppSyncCoordinator`; `ProgressSyncWorker` on Android).

### B. Kavita Sync
- Sends progress to `POST /api/Reader/progress` (`libraryId`, `volumeId`, `seriesId`, `chapterId`, `pageNum`, `bookScrollId`) and reads it via `GET /api/Reader/get-progress`.
- Syncs on page turn (throttled/debounced), when pausing/backgrounding the reader, and immediately on chapter completion.
- **Conflict Resolution**: On chapter open, compare server progress with local unsynced (`isDirty`) progress; prefer unsynced local progress if newer, otherwise resume from the server's latest page.
- For EPUB chapters, `pageNum` is always sent; `bookScrollId` is a best-effort XPath derived from the current position.

### C. KOSync (OPDS & Local Books)
KOSync (the KOReader sync protocol) syncs progress for books in the Local Library. Routing is per book:
- **OPDS-sourced books** (`sourceOpdsCatalogId` set) sync back to the catalog they came from when that catalog has KOSync enabled, based on `OpdsServerType`:
  - `CALIBRE_WEB_AUTOMATED`: `<origin>/kosync` with the catalog's HTTP Basic Auth credentials.
  - `KAVITA`: `<origin>/api/koreader/<AuthKey>`.
  - `GENERIC`: requires an explicit `kosyncUrlOverride`.
- **Side-loaded local books** use the global `KosyncConfig` (`KosyncServerType`: `STANDARD` with `x-auth-user` / MD5 `x-auth-key` headers, `CALIBRE_WEB_AUTOMATED`, or `KAVITA`).
- **Document Identity**: `KosyncHasher` computes KOReader-compatible hashes (`KosyncDocumentMatchMode`: `PARTIAL_MD5` of sampled file chunks, or `FILENAME` MD5), cached in `local_comics.kosyncHash`.
- **Resume Prompt**: When the remote position differs from the local one on open, the reader shows a prompt offering to jump to the remote position (`KosyncSyncPrompt`).
- Dirty KOSync progress is queued and flushed by `ProgressSyncEngine` like Kavita progress.
- Credentials are stored as described in [auth_spec.md §7](auth_spec.md).
