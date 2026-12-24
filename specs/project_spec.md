# Rune Reader - Project Specification

This document serves as the high-level source of truth for the **Rune Reader** project's purpose, design principles, supported form factors, global architectural constraints, and success measurements.

---

## 1. Application Purpose & User Context

**Rune Reader** (`dev.vikingsen.runereader`) is a sibling app to **Skald** (`dev.vikingsen.skald`). While Skald brings narrated stories to your ears from Audiobookshelf, Rune Reader brings comics, manga, graphic novels, and light novels to your screen from self-hosted **[Kavita](https://www.kavitareader.com/)** servers, **OPDS** catalogs, and local files—on Android and Desktop (JVM).

### Scope

- **Content Sources** (unified behind `ContentSource`):
  - **Kavita Servers**: One or more Kavita server profiles for browsing libraries, series, volumes, chapters, collections, and reading lists; streaming pages on demand; downloading for offline reading; and two-way progress synchronization.
  - **OPDS Catalogs**: OPDS 1.2 (Atom XML) and OPDS 2.0 (JSON) catalogs with navigation, search (OpenSearch / RFC 6570 templates), facets, pagination, optional HTTP Basic Auth, and downloading of supported acquisitions (`EPUB`, `CBZ`, `PDF`) into the Local Library.
  - **Local Files**: `.cbz`, `.pdf`, and `.epub` files opened via the Android Storage Access Framework (SAF), `ACTION_VIEW` intents, or the Desktop file picker / command-line argument—alongside connected sources or in "Local Only" mode without logging in.
- **Formats**:
  - **Comics & Manga (CBZ / CBR)**: CBZ opens natively on-device. CBR (including RAR5) is supported for Kavita-hosted content via Kavita's server-side extraction; native local CBR/CB7 is on the roadmap.
  - **PDF**: Native page rendering (`PdfRenderer` on Android, Apache PDFBox on Desktop) through the comic canvas.
  - **EPUB / Light Novels**: Native Compose text pagination with typography, themes, TOC, footnotes, illustrations, and offline dictionary lookup.
- **Progress Sync**: Kavita progress sync for Kavita content, plus **KOSync** (KOReader sync protocol) for OPDS-sourced and side-loaded local books.
- **Platforms**: Android (`:app`) and Desktop JVM via Compose Multiplatform (`:desktopApp`). iOS is on the roadmap.

### User Context
Users self-host their own comic, manga, and book collections and expect a fast, distraction-free, premium reading experience:
- Instant page loading when browsing on Wi-Fi or cellular via on-demand page streaming and smart prefetching.
- Switching between phone, tablet, foldable, desktop, Kavita's web reader, or KOReader and resuming on the exact page.
- Pre-downloading chapters, volumes, entire series, or OPDS books for offline reading on flights or commutes.
- Opening standalone local CBZ, PDF, and EPUB files directly on their device.

---

## 2. Core App Goals & Value Proposition

- **Seamless Synchronization**: Page progress and read/unread statuses stay in sync with Kavita (and KOSync servers for OPDS/local books) automatically, with offline progress queuing when disconnected.
- **Instant Streaming + Proactive Offline Prefetching**: Pages stream on-demand for instant start while the app automatically prefetches the rest of the active chapter—and optionally the next chapter / current volume—into a persistent local cache. Combined with cached Room metadata and manual pinned downloads, users can drop offline mid-commute or mid-flight without interruption.
- **Host Agility & Robust Login**: Support arbitrary self-hosted Kavita servers and OPDS catalogs (local IPs, custom domains/ports, reverse proxies) with automatic host normalization, multiple server profiles, plus a "Use Local Only" option.
- **Fluid Reading Experience**: Support Left-to-Right (Western comics), Right-to-Left (Manga), Vertical Continuous Scroll (Webtoons), and Double-Page Spreads (tablets/landscape) with responsive pinch/double-tap zoom, plus a paginated or scrolling EPUB reader with adjustable typography.
- **Multi-Device Adaptability**: Scale cleanly across:
  - **Phone**: Responsive touch layout, portrait-optimized single-page reading, bottom navigation bar.
  - **Tablet & Foldable**: Navigation rail, multi-column grids, expanded detail views, automatic/toggleable double-page spreads.
  - **Desktop (Chromebook / Large Windows / Desktop JVM app)**: Resizable windows, keyboard navigation (arrow keys, spacebar, escape, zoom shortcuts), mouse scroll/wheel support.

---

## 3. Global Architectural Constraints

Rune Reader mirrors Skald's Clean Architecture and multi-module Gradle structure, with shared modules built as **Kotlin Multiplatform** (`android` + `jvm` targets):

- **Package Namespace**: `dev.vikingsen.runereader`
- **SDK Targets**: `minSdk = 26`, `compileSdk = 37.1` (`release(37) { minorApiLevel = 1 }`, required by Compose 1.13+), `targetSdk = 37`
- **Architecture Style**: Clean Architecture with strict separation of concerns (Presentation, Domain, and Data layers) and the Repository pattern.
- **Multiplatform**: All library and feature modules are KMP with shared code in `commonMain` and platform implementations in `androidMain` / `jvmMain` (`expect`/`actual` or injected platform interfaces). Platform-specific code must stay in those source sets; `commonMain` must not reference `android.*` or `java.awt.*`.
- **Code Organization**: Multi-Module Gradle Architecture:
  - **Platform Entry Points**:
    - `:app`: Android application (`RuneReaderApplication`, `MainActivity`), Android Koin startup, `ACTION_VIEW` intent handling, manifest, R8 rules, and Auto Backup rules. Hosts `RuneReaderAppShell` from `:composeApp`.
    - `:desktopApp`: Compose Multiplatform Desktop entry point (`Main.kt`), desktop Koin startup, CLI file-open support, and native distribution packaging (`Dmg`, `Msi`, `Deb`).
  - **Shared App Shell (`:composeApp`)**: Shared adaptive app shell (`RuneReaderAppShell`, `NavigationSuiteScaffold`), Navigation 3 host and back stack (`AppNavViewModel`), Rune Reader theme, shared Koin modules, and the Coil 3 `ImageLoader`.
  - **Feature Modules (`:api` / `:impl` split)**:
    - `:feature:login`: Kavita server connection, host normalization, login form, and "Use Local Only" entry.
    - `:feature:home`: Unified Continue Reading shelf (Kavita On Deck + in-progress OPDS/Local books), Recently Updated / Newly Added series, Want to Read, Reading Lists, Collections, and top-bar source filter.
    - `:feature:library`: Top-bar source switcher (Kavita servers, OPDS catalogs, Local & Downloads), Kavita library switcher, series grid (2:3 portrait covers), search/filter/sort, Series Detail (Volumes/Chapters/Specials), Collection & Reading List detail, OPDS catalog browsing, and the Local & Downloads view.
    - `:feature:reader`: Format-dispatching reader host, the comic/PDF reader (LTR, RTL, Webtoon, Double-Page Spread, zoom, scrubber, visual filters, seamless chapter transitions), and the EPUB reader.
    - `:feature:settings`: Kavita server profiles, OPDS catalogs, KOSync configuration, reader defaults, download & cache management, and dictionary management.
  - **Data Module (`:data`)**: Repository implementations coordinating Kavita/OPDS/KOSync network calls, Room caching, offline downloads (WorkManager on Android), prefetching, local file indexing, dictionaries, and progress synchronization (`ProgressSyncEngine`).
  - **Domain Module (`:domain`)**: Pure-Kotlin use cases and repository interfaces (no platform dependencies), including the unified `SourceRepository` and `ReaderRepository` facades.
  - **Core Infrastructure Modules**:
    - `:core:model`: Shared pure-Kotlin models (`Library`, `Series`, `Volume`, `Chapter`, `ReadingProgress`, `ContentFormat`, `LocalComic`, `ServerProfile`, `OpdsCatalogProfile`, `ContentSource`, `ReaderTarget`, `KosyncConfig`, dictionary models, `AppPreferences`).
    - `:core:preferences`: App settings (`PreferencesManager`) and Tink-encrypted secure credential storage (`TokenStorage` with Android Keystore and JVM `0600` keyset implementations).
    - `:core:database`: Room KMP database (`runereader_db`, `BundledSQLiteDriver`) caching libraries, series, volumes, chapters, reading progress, offline downloads, local files, reader overrides, and installed dictionaries. Schema snapshots are checked in under `core/database/schemas/` and every version bump requires a migration plus a migration test.
    - `:core:network`: Ktor HTTP clients (`KavitaRemoteDataSource`, `OpdsRemoteDataSource`, `KosyncRemoteDataSource`, `DictionaryRemoteDataSource`), Kavita auth/refresh plugin, sanitized logging, `kotlinx.serialization` DTOs, and authenticated Coil 3 fetchers (`KavitaImageFetcher`, `OpdsImageFetcher`).
    - `:core:archive`: Local archive and document page extraction (`ArchivePageExtractor`, CBZ extractor, natural-order sorting, `ComicInfoParser`) and PDF rendering (`PdfPageRenderer`: Android `PdfRenderer` / JVM PDFBox), with Coil 3 fetchers for CBZ and PDF pages.
    - `:core:epub`: EPUB parsing (OPF, NAV/NCX TOC, XHTML chapters via Ksoup), Okio ZIP resource access, locator encoding, and the Coil 3 `EpubResourceFetcher`.
    - `:core:opds`: OPDS 1.2 / 2.0 feed parsing, OpenSearch descriptions, RFC 3986 URL resolution, and acquisition format classification.
    - `:core:dictionary`: StarDict dictionary engine (`.ifo`/`.idx`/`.syn`/`.dict.dz`, per-dictionary SQLite index, word normalization, definition formatting).
    - `:core:panels`: Pure-Kotlin comic/manga panel detection behind the `PanelDetector` interface (`ClassicalPanelDetector`: background/gutter mask, recursive XY-cut with LTR/RTL reading order, connected-component fallback, full-page fallback for low-confidence layouts).
- **Language**: Kotlin with explicit backing properties and guarded `when` clauses enabled where supported.
- **UI Framework**: Compose Multiplatform with Material Design 3 (Jetpack Compose on Android). Repositories, entities, DTOs, and data sources must never be referenced directly in Composables; screens consume immutable UI state models and emit events to ViewModels.
- **Shared Overlay Components**: Reusable sheets/dialogs (e.g., item action sheets, download options, reader settings sheet) are self-contained components driven by their own state/ViewModel or lightweight parameters.
- **State Management & Coroutines**: ViewModels expose `StateFlow` using `stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5_000), initialValue = ...)`.
- **Navigation**: **Navigation 3** using the `:api` / `:impl` feature boundary pattern. `:api` modules expose `@Serializable` `NavKey` routes; `:impl` modules contribute `EntryProviderScope` entries. Routes and entry providers depend on the multiplatform `androidx.navigation3:navigation3-runtime`; the `NavDisplay` host in `:composeApp` uses the JetBrains Compose Multiplatform `org.jetbrains.androidx.navigation3:navigation3-ui` artifact.
- **Networking**: Ktor Client (OkHttp engine) with `kotlinx.serialization`.
- **Dependency Injection**: Koin using the Koin Compiler Plugin DSL (**no annotations**).
- **Local Caching & Persistence**: Room KMP + Paging 3 for large libraries + Tink-encrypted DataStore for credentials.
- **Background Work**: WorkManager on Android for pinned/OPDS downloads (`PinnedDownloadWorker`, foreground `DATA_SYNC` service) and progress sync (`ProgressSyncWorker`). Desktop currently binds no-op `PinnedDownloadScheduler` / `ProgressSyncScheduler` implementations; pinned downloads run in-process in `PinnedDownloadManager`, and progress flushing on Desktop relies on `AppSyncCoordinator`.
- **Image Loading**: **Coil 3** (`io.coil-kt.coil3:coil-compose` + `coil-network-ktor3`) with custom fetchers for Kavita and OPDS authenticated images, local CBZ archive pages, PDF pages, and EPUB resources.
- **Localization**: All user-facing strings not originating from the server must live in string resources. Shared and feature modules use Compose Multiplatform resources (`src/commonMain/composeResources/values/strings.xml`, accessed via `Res.string.*`); Android-only code in `:app` / `androidMain` uses Android `res/values/strings.xml`. Hardcoded UI string literals are prohibited.

---

## 4. Main Navigation

Rune Reader uses Material 3 `NavigationSuiteScaffold` (`material3-adaptive-navigation-suite`) to adapt automatically to window size:

- **Phone (Compact width, `< 600dp`)**: Material 3 `NavigationBar` at the bottom.
- **Tablet / Foldable / Desktop (Medium & Expanded width, `>= 600dp`)**: Material 3 `NavigationRail` along the leading edge.
- **Reader Screen**: Full-screen immersive edge-to-edge experience; top-level navigation chrome is hidden while reading.

### Top-Level Destinations

| Destination | Icon (Outlined / Filled) | Label | Content |
| :--- | :--- | :--- | :--- |
| **Home** | `Icons.Outlined.Home` / `Icons.Filled.Home` | Home | Continue Reading across all sources, Recently Updated, Reading Lists & Collections, source filter |
| **Library** | `Icons.Outlined.LocalLibrary` / `Icons.Filled.LocalLibrary` | Library | Source switcher, Kavita series grid, OPDS catalog browser, Search/Filter, and Local & Downloads view |
| **Settings** | `Icons.Outlined.Settings` / `Icons.Filled.Settings` | Settings | Servers & catalogs, KOSync, Reader defaults, Downloads & cache, Dictionaries |

### Navigation Behavior
- Selecting a destination navigates to its feature graph using Navigation 3.
- Re-selecting the active destination pops its back stack to the root of that destination's graph.
- In "Local Only" mode (no Kavita server configured), Home shows recently opened local books and Library defaults to the Local & Downloads view with a non-intrusive prompt to connect a Kavita server or OPDS catalog in Settings.

---

## 5. Format Handling

- `ContentFormat` enum models `IMAGE`, `ARCHIVE` (CBZ/CBR/CB7), `EPUB`, `PDF`, and `UNKNOWN`, mapped to Kavita's `MangaFormat` integers.
- `ReadingProgress` stores `pageNum: Int`, `totalPages: Int`, and an optional `locator: String?` (EPUB position / Kavita `bookScrollId`).
- `:feature:reader` dispatches by format: `IMAGE`, `ARCHIVE`, and `PDF` open in the comic canvas; `EPUB` opens in the EPUB reader; `UNKNOWN` shows an unsupported-format state. Cover cards show a small format badge for `EPUB` and `PDF` items.
- New formats are added behind the existing abstractions (`ArchivePageExtractor`, `PdfPageRenderer`, `EpubDocumentParser`, `PageSource`) rather than by branching in UI code. See the [Reader Specification](reader_spec.md).

---

## 6. Success Metrics

- **Page Load Latency**: First page renders in `< 1.0s` over standard network (>10 Mbps) when streaming from Kavita; prefetched next/prev pages render in `< 100ms`; offline/local CBZ pages render in `< 150ms`.
- **Sync Fidelity**: 100% of page progress and completed chapter statuses sync to Kavita (and KOSync where enabled), with automatic retry of queued offline progress upon reconnection.
- **Offline Transition**: Switching to offline mode (rendering cached metadata and downloaded chapters) completes in `< 300ms`.
- **Memory Stability**: Smooth 60/120fps scrolling and zooming through high-resolution (2K–4K) manga/comic pages without `OutOfMemoryError`, backed by Coil subsampling/downsampling and bounded prefetch windows.

---

## 7. API Sources of Truth

- **Kavita**: The official **Kavita OpenAPI Specification** is authoritative for all Kavita endpoints, query parameters, enum integer values, and request/response DTO schemas: [Kavita OpenAPI JSON](https://raw.githubusercontent.com/Kareadita/Kavita/develop/openapi.json).
  - **`MangaFormat` enum**: `0 = Image`, `1 = Archive`, `2 = Unknown`, `3 = Epub`, `4 = Pdf`.
- **OPDS**: [OPDS 1.2](https://specs.opds.io/opds-1.2) and [OPDS 2.0](https://drafts.opds.io/opds-2.0) specifications.
- **KOSync**: The KOReader sync server protocol ([koreader-sync-server](https://github.com/koreader/koreader-sync-server)), including KOReader's partial-MD5 and filename document hashing.

---

## 8. Related Specifications

- **[Design Specification](design_spec.md)**: Visual identity, Obsidian & Rune Cyan color palette, typography, 2:3 comic cards, reader chrome, EPUB themes, and adaptive layouts.
- **[Authentication Specification](auth_spec.md)**: Kavita JWT + Refresh Token + API Key storage, multi-server profiles, OPDS and KOSync credentials, dual-layer refresh, and Local-Only mode.
- **[Reader Specification](reader_spec.md)**: Content sources and page pipeline, comic/PDF reading modes, EPUB reader, visual enhancements, dictionary lookup, prefetching, offline downloads, and progress sync (Kavita + KOSync).
- **[Roadmap](roadmap.md)**: Completed and planned feature tracks.
