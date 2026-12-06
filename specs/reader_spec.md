# Specification: Comic Reader, Streaming, Downloads & Archive Engine

This specification defines the **Rune Reader** reading experience, page pipeline, offline download architecture, local CBZ handling, progress synchronization, and future format extensibility.

---

## 1. Format Architecture & Future Extensibility

Rune Reader v1 focuses on image-based comics and manga (**CBZ** and **CBR**), while keeping the domain and reader entry point cleanly extensible for future formats (**EPUB**, **PDF**):

- **`ContentFormat`**: `ARCHIVE`, `IMAGE`, `EPUB`, `PDF`, `UNKNOWN`.
- **`ReadingProgress`**:
  - `pageNum: Int` (0-indexed page index, matching Kavita's API)
  - `totalPages: Int`
  - `locator: String? = null` (reserved for Kavita `bookScrollId` / future EPUB CFI)
  - `updatedAtEpochMs: Long`
  - `isDirty: Boolean` (for offline sync queue)
- **Reader Dispatcher**: `:feature:reader` receives a target identifier (`chapterId` for Kavita or `localComicId` for local CBZ) and dispatches `ARCHIVE` / `IMAGE` items to the Comic Reader. Non-comic formats (`EPUB`, `PDF`) are badged as unsupported/"Coming Soon" in v1.

---

## 2. Content Sources & Page Pipeline

Pages are loaded through a unified `PageSource` abstraction so the Comic Reader UI is agnostic to where pages come from:

1. **Kavita Online Streaming + Offline Prefetch (`KavitaPageSource`)**:
   - Fetches page count, chapter metadata, and page dimensions from Kavita (`GET /api/Reader/chapter-info?chapterId={id}&includeDimensions=true`), which returns `ChapterInfoDto` including `pageDimensions` (`FileDimensionDto` with `width`, `height`, `pageNumber`, `isWide`) and `doublePairs`.
   - Streams individual pages on-demand via `GET /api/Reader/image?chapterId={id}&page={page}&apiKey={apiKey}&extractPdf=false` through Coil 3 + authenticated Ktor client (with `GET /api/Reader/thumbnail` available for fast scrubber previews).
   - Because Kavita extracts CBZ and CBR (including RAR5) server-side, **both CBZ and CBR comics hosted on Kavita work seamlessly**.
   - **Two-Tier Smart Prefetching (Offline-Resilient Streaming)**:
     - **Immediate Window (High Priority)**: Prioritizes `currentPage` and `currentPage + 1..3` into memory + disk so page turns render in `< 100ms`.
     - **Background Chapter & Volume Offline Prefetch (Low Priority)**: Once the immediate window is loaded, a background worker automatically prefetches the **remaining pages of the active chapter**—and, according to user settings, the **next chapter** or **remaining chapters in the current volume**—into a persistent offline cache on disk (default: enabled on Wi-Fi, optional on cellular, bounded by a configurable cache size limit with LRU eviction).
     - Prefetched chapters remain readable offline even if the user loses connectivity mid-read or closes and reopens the app.
2. **Kavita Pinned Offline Downloads (`DownloadedPageSource`)**:
   - Users can explicitly download/pin individual **Chapters**, entire **Volumes**, or full **Series** for permanent offline reading (immune to automatic LRU cache eviction until removed by the user).
   - Pinning a chapter reuses any pages already fetched by the background prefetch cache to avoid redundant network transfers.
   - Downloaded chapters are stored locally in app-private storage (as extracted page images or repacked CBZ archives per chapter), ensuring **both CBZ and CBR chapters from Kavita work offline in v1** without needing native RAR5 extraction on-device.
   - When opening a chapter, the repository automatically resolves pages in priority order: **Pinned Download → Persistent Prefetch Cache → Live Kavita Stream**.
3. **Local Device CBZ (`LocalCbzPageSource`)**:
   - Users can open local `.cbz` files via Android Storage Access Framework (SAF) or `ACTION_VIEW` intents (persisting URI read permissions where granted).
   - `:core:archive` inspects the ZIP directory via `ZipFile` / `ZipInputStream`, filters supported image entries (`.jpg`, `.jpeg`, `.png`, `.webp`, `.avif`, `.gif`), excludes hidden/macOS metadata (`__MACOSX/`, `._*`), and sorts pages using **natural alphanumeric sorting** (e.g., `page2.jpg` before `page10.jpg`).
   - A custom Coil 3 `Fetcher` decodes individual pages directly from the CBZ archive on demand with Coil subsampling/downsampling.
   - Local CBR (RAR5) extraction is deferred to v2.

---

## 3. Reading Modes (v1)

All four core reading modes are supported in v1 and can be configured globally in Settings or overridden per-series/per-session in the Reader Settings sheet:

1. **Left-to-Right (LTR) Paged**: Horizontal `HorizontalPager` advancing left-to-right (Western comics).
2. **Right-to-Left (RTL) Paged**: Horizontal `HorizontalPager` reversed for right-to-left manga reading (tap zones and scrubber direction adapt automatically).
3. **Vertical Continuous Scroll (Webtoon)**: `LazyColumn` with zero-gap vertical image stacking for seamless long-strip reading, smooth pinch-to-zoom, and accurate current-page tracking.
4. **Double-Page Spread**:
   - Available on landscape / tablet / foldable / desktop screens (configurable: *Auto on Wide Screens*, *Always On*, or *Off*).
   - Pairs adjacent portrait pages side-by-side (respecting LTR vs RTL ordering).
   - **Cover Offset Toggle**: Option to display Page 0 (cover) solo so interior spreads align correctly.
   - **Wide-Page Detection**: Automatically displays double-wide landscape splash pages solo across the full width instead of squishing them next to another page.

---

## 4. Zoom, Fit & Navigation Controls (v1)

### A. Fit & Zoom
- **Fit Modes**: *Fit Screen* (default for paged), *Fit Width* (default for vertical/webtoon), and *Fit Height*.
- **Gestures**:
  - Smooth **pinch-to-zoom** (1.0x to 4.0x) with momentum panning when zoomed in.
  - **Double-tap** to toggle between 1.0x and zoomed-in (e.g., 2.2x) centered on the tap point.
  - Panning at the horizontal edge of a zoomed page smoothly hands off to the pager to turn the page.

### B. Navigation & Input
- **Tap Zones** (Paged modes):
  - Leading edge (~25% width): Previous page (inverted automatically in RTL mode).
  - Center (~50% width): Toggle translucent HUD overlay (top bar + bottom page scrubber).
  - Trailing edge (~25% width): Next page (inverted automatically in RTL mode).
- **Hardware & Keyboard Navigation**:
  - Optional **Volume Up / Volume Down** page turning (configurable in Settings).
  - **Desktop / Chromebook Keyboard Shortcuts**: `Left`/`Right` arrows (respecting LTR/RTL), `Space`/`PageDown`/`PageUp`, `Home`/`End`, and `Escape` to exit reader.
- **Seamless Chapter Transitions**:
  - Moving past the last spread or before the first spread (via Kavita's `/api/Reader/next-chapter` and `/api/Reader/prev-chapter`) automatically advances to the adjacent chapter without an interstitial button screen:
    - **Paged modes (LTR/RTL)**: Swiping, tapping, or pressing navigation keys past the first/last spread immediately loads the previous/next chapter.
    - **Vertical (Webtoon) mode**: Deliberate overscroll/pull past the top of page 0 or bottom of the last page triggers the previous/next chapter so reading the first or last panel never jumps accidentally.
    - **Landing page & feedback**: Auto-advancing forward opens at page 0; auto-advancing backward opens at the last page/spread; arriving via auto-advance displays a brief (~2s) non-blocking pill banner with the new chapter title while keeping the HUD hidden.

---

## 5. Reading Progress Synchronization

- **Local Persistence**: Every page turn updates the local Room `ReadingProgress` table immediately (debounced briefly during fast scrubbing).
- **Kavita Sync**:
  - Sends progress updates to `POST /api/Reader/progress` (`libraryId`, `volumeId`, `seriesId`, `chapterId`, `pageNum`, `bookScrollId`).
  - Syncs on page turn (throttled/debounced), when pausing/backgrounding the reader, and immediately on chapter completion.
- **Offline Queue**:
  - If offline or if a sync request fails, `isDirty = true` is persisted in Room.
  - When connectivity returns or the app resumes, dirty progress records are flushed to Kavita automatically.
- **Conflict Resolution**: On chapter open, compare server progress with local unsynced (`isDirty`) progress; prefer unsynced local progress if newer, otherwise resume from the server's latest page.
