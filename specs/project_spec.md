# Rune Reader - Project Specification

This document serves as the high-level source of truth for the **Rune Reader** project's purpose, design principles, supported form factors, global architectural constraints, and success measurements.

---

## 1. Application Purpose & User Context

**Rune Reader** (`dev.vikingsen.runereader`) is a sibling Android app to **Skald** (`dev.vikingsen.skald`). While Skald brings narrated stories to your ears from Audiobookshelf, Rune Reader brings comics, manga, and graphic novels to your screen from **[Kavita](https://www.kavitareader.com/)**—plus local CBZ files from device storage.

### Scope & Evolution
- **v1 Focus**: Digital comics and manga in **CBZ** and **CBR** formats.
  - **Kavita REST API**: Primary remote source for browsing libraries, series, volumes, chapters, collections, and reading lists; streaming pages on-demand; downloading chapters/volumes/series for offline reading; and two-way reading progress synchronization.
  - **CBR Support in v1**: Handled transparently via Kavita's server-side extraction (for both online page streaming and offline page downloads). Local device archive opening supports **CBZ** in v1; native local CBR (RAR5) extraction is deferred to v2.
  - **Local Mode**: Users can open local CBZ files via Android's Storage Access Framework (SAF) or `ACTION_VIEW` intents, either alongside a Kavita server or in "Local Only" mode without logging in.
- **Future Formats (v2+)**: Domain models, progress tracking, and the reader entry point are designed to be format-aware so **EPUB**, **PDF**, and **OPDS** sources can be added later without re-architecting the app.

### User Context
Users self-host their own comic/manga collections on Kavita and expect a fast, distraction-free, premium reading experience:
- Instant page loading when browsing on Wi-Fi or cellular via on-demand page streaming and smart prefetching.
- Switching between phone, tablet, foldable, or Kavita's web reader and resuming on the exact page.
- Pre-downloading chapters, volumes, or entire series for offline reading on flights or commutes.
- Opening standalone local CBZ files directly on their device.

---

## 2. Core App Goals & Value Proposition

- **Seamless Synchronization**: Page progress and read/unread statuses stay in sync with the Kavita server automatically, with offline progress queuing when disconnected.
- **Instant Streaming + Proactive Offline Prefetching**: Pages stream on-demand for instant start while the app automatically prefetches the rest of the active chapter—and optionally the next chapter / current volume—into a persistent local cache. Combined with cached Room metadata and manual pinned downloads, users can drop offline mid-commute or mid-flight without interruption.
- **Host Agility & Robust Login**: Support arbitrary self-hosted Kavita servers (local IPs, custom domains/ports, reverse proxies) with automatic host normalization, plus a "Use Local Only" option.
- **Fluid Comic Reading Experience**: Support Left-to-Right (Western comics), Right-to-Left (Manga), Vertical Continuous Scroll (Webtoons), and Double-Page Spreads (tablets/landscape) with responsive pinch/double-tap zoom and effortless navigation.
- **Multi-Device Adaptability**: Scale cleanly across:
  - **Phone**: Responsive touch layout, portrait-optimized single-page reading, bottom navigation bar.
  - **Tablet & Foldable**: Navigation rail, multi-column grids, expanded detail views, automatic/toggleable double-page spreads.
  - **Desktop (Chromebook / Large Windows)**: Resizable windows, keyboard navigation (arrow keys, spacebar, escape, zoom shortcuts), mouse scroll/wheel support.

---

## 3. Global Architectural Constraints

Rune Reader mirrors Skald's Clean Architecture and multi-module Gradle structure to ensure consistency, maintainability, and fast builds:

- **Package Namespace**: `dev.vikingsen.runereader`
- **SDK Targets**: `minSdk = 26`, `compileSdk = 37`, `targetSdk = 37`
- **Architecture Style**: Clean Architecture with strict separation of concerns (Presentation, Domain, and Data layers) and the Repository pattern.
- **Code Organization**: Multi-Module Gradle Architecture:
  - **App Module (`:app`)**: Entry point, `MainActivity`, Compose Navigation3 routing, global Rune Reader theme, and Koin DI configuration.
  - **Feature Modules (`:api` / `:impl` split)**:
    - `:feature:login`: Kavita server connection, host normalization, login form, and "Use Local Only" entry.
    - `:feature:home`: On Deck (Continue Reading), Recently Updated / Newly Added series, Want to Read, Reading Lists, and Collections.
    - `:feature:library`: Kavita library switcher, series grid (2:3 portrait covers), search/filter/sort, Series Detail (Volumes/Chapters/Specials), and Local/Downloads view.
    - `:feature:reader`: Format-dispatching reader host and full comic reader (LTR, RTL, Webtoon, Double-Page Spread, zoom, scrubber, seamless chapter transitions).
    - `:feature:settings`: Server/account status, default reading direction & fit mode preferences, download storage management, and cache controls.
  - **Data Module (`:data`)**: Repository implementations coordinating Kavita network calls, Room caching, offline download management, local CBZ indexing, and progress synchronization.
  - **Domain Module (`:domain`)**: Pure-Kotlin use cases and repository interfaces (no Android platform dependencies).
  - **Core Infrastructure Modules**:
    - `:core:model`: Shared pure-Kotlin domain models (`Library`, `Series`, `Volume`, `Chapter`, `ReadingProgress`, `ReadingList`, `Collection`, `ContentFormat`, `LocalComic`).
    - `:core:preferences`: App settings and Tink-encrypted secure token storage (`PreferencesManager`).
    - `:core:database`: Room local database (`runereader_db`) caching libraries, series, volumes, chapters, reading progress, offline downloads, and local CBZ entries.
    - `:core:network`: Ktor HTTP client (`KavitaRemoteDataSource`), auth/refresh interceptor, and `kotlinx.serialization` DTOs.
    - `:core:archive`: Local archive reader abstractions and CBZ (`ZipFile`) page extractor (extensible for future native CBR/CB7 or EPUB engines).
- **Language**: Kotlin with explicit backing properties and guarded `when` clauses enabled where supported.
- **UI Framework**: Jetpack Compose with Material Design 3. Repositories, entities, DTOs, and data sources must never be referenced directly in Composables; screens consume immutable UI state models and emit events to ViewModels.
- **Shared Overlay Components**: Reusable sheets/dialogs (e.g., item action sheets, download options, reader settings sheet) are self-contained components driven by their own state/ViewModel or lightweight parameters.
- **State Management & Coroutines**: ViewModels expose `StateFlow` using `stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5_000), initialValue = ...)`.
- **Navigation**: **AndroidX Navigation 3** (`androidx.navigation3.runtime` and `androidx.navigation3.ui`) using the `:api` / `:impl` feature boundary pattern.
- **Networking**: Ktor Client (OkHttp engine) with `kotlinx.serialization`.
- **Dependency Injection**: Koin using the Koin Compiler Plugin DSL (**no annotations**).
- **Local Caching & Persistence**: Room SQLite + Paging 3 for large libraries + Tink-encrypted DataStore for auth credentials.
- **Image Loading**: **Coil 3** (`io.coil-kt.coil3:coil-compose` + `coil-network-ktor3`) with custom fetchers for Kavita authenticated images and local CBZ archive pages.
- **Localization**: All user-facing strings not originating from the server must live in Android string resources (`strings.xml`). Hardcoded UI string literals are prohibited.

---

## 4. Main Navigation

Rune Reader uses Material 3 `NavigationSuiteScaffold` (`androidx.compose.material3.adaptive.navigationsuite`) to adapt automatically to window size:

- **Phone (Compact width, `< 600dp`)**: Material 3 `NavigationBar` at the bottom.
- **Tablet / Foldable / Desktop (Medium & Expanded width, `>= 600dp`)**: Material 3 `NavigationRail` along the leading edge.
- **Reader Screen**: Full-screen immersive edge-to-edge experience; top-level navigation chrome is hidden while reading.

### Top-Level Destinations

| Destination | Icon (Outlined / Filled) | Label | Content |
| :--- | :--- | :--- | :--- |
| **Home** | `Icons.Outlined.Home` / `Icons.Filled.Home` | Home | On Deck (Continue Reading), Recently Updated, Reading Lists & Collections |
| **Library** | `Icons.Outlined.LocalLibrary` / `Icons.Filled.LocalLibrary` | Library | Kavita Library switcher, Series grid, Search/Filter, and Local/Downloads view |
| **Settings** | `Icons.Outlined.Settings` / `Icons.Filled.Settings` | Settings | Kavita account/server, Reader defaults, Downloads & cache management |

### Navigation Behavior
- Selecting a destination navigates to its feature graph using AndroidX Navigation 3.
- Re-selecting the active destination pops its back stack to the root of that destination's graph.
- In "Local Only" mode (no Kavita server configured), Home shows recently opened local CBZ comics and Library defaults to the Local/Downloads view with a non-intrusive prompt to connect a Kavita server in Settings.

---

## 5. Future Format Extensibility

To keep v1 simple while making future EPUB/PDF support clean:
- `ContentFormat` enum models `ARCHIVE` (CBZ/CBR/CB7), `IMAGE`, `EPUB`, `PDF`, and `UNKNOWN`.
- `ReadingProgress` stores `pageNum: Int`, `totalPages: Int`, and an optional `locator: String?` (for Kavita's `bookScrollId` / future EPUB CFI).
- `:feature:reader` uses a lightweight format dispatcher so v1 routes `ARCHIVE` and `IMAGE` chapters to the Comic Reader, while non-comic formats (`EPUB`/`PDF`) are clearly badged as "Coming Soon" (or optionally hidden via filter) in the library UI.

---

## 6. Success Metrics

- **Page Load Latency**: First page renders in `< 1.0s` over standard network (>10 Mbps) when streaming from Kavita; prefetched next/prev pages render in `< 100ms`; offline/local CBZ pages render in `< 150ms`.
- **Sync Fidelity**: 100% of page progress and completed chapter statuses sync to Kavita, with automatic retry of queued offline progress upon reconnection.
- **Offline Transition**: Switching to offline mode (rendering cached metadata and downloaded chapters) completes in `< 300ms`.
- **Memory Stability**: Smooth 60/120fps scrolling and zooming through high-resolution (2K–4K) manga/comic pages without `OutOfMemoryError`, backed by Coil subsampling/downsampling and bounded prefetch windows.

---

## 7. API Source of Truth

The official **Kavita OpenAPI Specification** is the authoritative source of truth for all remote endpoints, query parameters, enum integer values, and request/response DTO schemas:
- **OpenAPI Spec URL**: [Kavita OpenAPI JSON](https://raw.githubusercontent.com/Kareadita/Kavita/develop/openapi.json)

Key schema mappings verified against the OpenAPI spec:
- **`MangaFormat` enum**: `0 = Image`, `1 = Archive`, `2 = Unknown`, `3 = Epub`, `4 = Pdf`.

---

## 8. Related Specifications

- **[Design Specification](design_spec.md)**: Visual identity, Obsidian & Rune Cyan color palette, typography, 2:3 comic cards, reader chrome, and adaptive layouts.
- **[Authentication Specification](auth_spec.md)**: Kavita JWT + Refresh Token + API Key storage in Tink-encrypted DataStore, dual-layer refresh, and Local-Only mode.
- **[Reader Specification](reader_spec.md)**: Reading modes (LTR, RTL, Webtoon, Double-Page Spread), zoom/fit, tap zones, keyboard/volume navigation, prefetching, offline downloads, and local CBZ extraction.
