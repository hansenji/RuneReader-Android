# Rune Reader — Orchestrator Implementation Plan

> **Historical document.** This is the original from-scratch plan for the Android-only v1 (Kavita + local CBZ), kept for reference. It is complete and no longer describes the current architecture. Since v1 the project has moved to Kotlin Multiplatform with a Desktop target and added PDF, EPUB, OPDS, KOSync, multi-server, and dictionary support. For current architecture see [project_spec.md](project_spec.md); for completed and planned work see [roadmap.md](roadmap.md).

This plan is designed to be handed directly to an orchestrator (multi-agent coordinator or autonomous build loop) to implement **Rune Reader** (`dev.vikingsen.runereader`) from scratch through a verified v1 release.

---

## 0. Authoritative Inputs & Guardrails

Every worker agent **must** read and adhere to:
1. [AGENTS.md](../AGENTS.md) — behavioral & coding guidelines (simplicity first, surgical changes, goal-driven verification).
2. [specs/project_spec.md](project_spec.md) — architecture, module map, SDK targets (`minSdk = 26`, `compileSdk = 37`, `targetSdk = 37`), navigation, and future format extensibility.
3. [specs/design_spec.md](design_spec.md) — Obsidian & Rune Cyan (`#38BDF8`) dark theme, typography, `2:3` comic cards, blurred headers, pure-black reader canvas, and adaptive layouts.
4. [specs/auth_spec.md](auth_spec.md) — Kavita JWT + Refresh Token + API Key in Tink-encrypted DataStore, dual-layer token refresh, credential-safe Coil 3 loading, and Local-Only mode.
5. [specs/reader_spec.md](reader_spec.md) — Kavita streaming + two-tier chapter/volume offline prefetch, pinned downloads, local CBZ extraction, reading modes (LTR, RTL, Webtoon, Double-Page Spread), zoom/fit, tap zones, keyboard/volume nav, and offline progress sync.
6. **Style & Gradle Reference**: `~/src/Skald-Android` — mirror its `gradle/libs.versions.toml`, Gradle conventions, Koin Compiler Plugin DSL (**no annotations**), Navigation 3 `:api`/`:impl` structure, and Compose M3 patterns.
7. **API Source of Truth**: `https://raw.githubusercontent.com/Kareadita/Kavita/develop/openapi.json` — verify all Kavita endpoints, query params, DTO fields, and `MangaFormat` enum integer values (`0=Image`, `1=Archive`, `2=Unknown`, `3=Epub`, `4=Pdf`).
8. **Live Test Server Credentials**: Stored in untracked `local.properties` under `kavita.test.url`, `kavita.test.username`, and `kavita.test.password`.
   - **Security Rule**: Never commit `local.properties`, never hardcode credentials in source or test files, and never log `apiKey`, `token`, or passwords.

### Architectural Non-Negotiables
- **Strict Clean Architecture**: Composables must never reference repositories, Room entities, Ktor DTOs, or data sources directly.
- **StateFlow Convention**: Use `stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5_000), initialValue = ...)`.
- **DI Convention**: Koin Compiler Plugin DSL only (no `@Single` / `@KoinViewModel` annotations).
- **Localization**: Zero hardcoded user-facing strings in Compose UI; use `strings.xml` resources.

---

## Execution DAG Overview

```mermaid
flowchart TD
    P0["Phase 0: Gradle Scaffold & App Shell"] --> P1A[":core:model"]
    P0 --> P1B[":core:preferences"]
    P0 --> P1C[":core:network"]
    P0 --> P1D[":core:database"]
    P0 --> P1E[":core:archive"]
    P1A --> P1B & P1C & P1D & P1E
    P1B & P1C & P1D & P1E --> P2["Phase 2: :domain & :data (Repos, Prefetch, Downloads, Sync)"]
    P2 --> P3A[":feature:login"]
    P2 --> P3B[":feature:home"]
    P2 --> P3C[":feature:library"]
    P2 --> P3D[":feature:reader"]
    P2 --> P3E[":feature:settings"]
    P3A & P3B & P3C & P3D & P3E --> P4["Phase 4: :app Wiring, Live Smoke Tests & Adaptive Polish"]
```

---

## Phase 0: Project Scaffold & App Shell (Sequential Gate)

**Owner**: Single worker (sets up shared build infrastructure before fan-out).

### Deliverables
1. **Gradle & Build Files**:
   - Copy/adapt Gradle wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`) and `gradle.properties` from `~/src/Skald-Android`.
   - Create `gradle/libs.versions.toml` mirroring Skald's dependency versions (Compose BOM, Material 3, Adaptive Navigation Suite, Nav3, Koin + compiler plugin, Ktor, Room, Paging 3, Coil 3, Tink DataStore, Coroutines, JUnit, MockK, Robolectric, Kover).
   - Configure `compileSdk = 37`, `targetSdk = 37`, `minSdk = 26` across all Android modules.
   - Create `settings.gradle.kts` registering all modules:
     - `:app`
     - `:core:model`, `:core:preferences`, `:core:database`, `:core:network`, `:core:archive`
     - `:domain`, `:data`
     - `:feature:login:api`, `:feature:login:impl`
     - `:feature:home:api`, `:feature:home:impl`
     - `:feature:library:api`, `:feature:library:impl`
     - `:feature:reader:api`, `:feature:reader:impl`
     - `:feature:settings:api`, `:feature:settings:impl`
2. **`:app` Shell & Theme**:
   - `RuneReaderApplication` initializing Koin.
   - `MainActivity` with edge-to-edge enabled and `NavigationSuiteScaffold` (`Home`, `Library`, `Settings` tabs).
   - `dev.vikingsen.runereader.theme` (`Color.kt`, `Type.kt`, `Theme.kt`) implementing `RuneReaderTheme` per `specs/design_spec.md` (`DarkBg #0B0F19`, `DarkSurface #151D30`, `DarkSurfaceVariant #222E4B`, `RuneCyan #38BDF8`, `ElectricPurple #BB86FC`, `SoftPink #FF79C6`).
   - Placeholder Nav3 routes for all features so `:app` compiles immediately.

### Verification Gate
- `./gradlew assembleDebug` succeeds with 0 errors.
- Commit checkpoint: `Scaffold multi-module Gradle project and RuneReaderTheme app shell`.

---

## Phase 1: Core Infrastructure (Parallelizable after `:core:model`)

First complete **Track 1A (`:core:model`)**, then fan out **Tracks 1B–1E in parallel** (zero overlapping files).

### Track 1A: `:core:model` (Pure Kotlin)
- Domain models: `Library`, `Series`, `Volume`, `Chapter`, `ReadingProgress` (`pageNum`, `totalPages`, `locator`, `updatedAtEpochMs`, `isDirty`), `ReadingList`, `Collection`, `ContentFormat` (`IMAGE`, `ARCHIVE`, `UNKNOWN`, `EPUB`, `PDF`), `PageDimension` (`width`, `height`, `pageNumber`, `isWide`), `LocalComic`, `ReaderMode` (`LTR`, `RTL`, `VERTICAL`), `DoublePageMode` (`AUTO`, `ALWAYS`, `OFF`), `FitMode` (`SCREEN`, `WIDTH`, `HEIGHT`), `PrefetchScope` (`ACTIVE_CHAPTER`, `NEXT_CHAPTER`, `CURRENT_VOLUME`), `DownloadStatus`, `KavitaImage` logical keys, and `PageSource` abstraction.
- **Verify**: `./gradlew :core:model:test`

### Track 1B: `:core:preferences`
- Tink-encrypted DataStore (`secure_tokens.pb`, `android-keystore://runereader_datastore_master_key`, `associatedData = "runereader_auth_tokens"`) storing `SecureTokens(accessToken, refreshToken, apiKey)`.
- `PreferencesManager` storing non-sensitive config: `serverUrl`, `username`, `isLocalOnlyMode`, default `ReaderMode`, `FitMode`, `DoublePageMode`, `coverOffsetEnabled`, `volumeKeysEnabled`, `readerBackground` (`PureBlack` vs `DarkBg`), `prefetchScope`, `prefetchWifiOnly`, `prefetchCacheLimitMb`.
- JWT claim parser utility (`exp`, `iat`, 5% preemptive refresh threshold calculation).
- **Verify**: Unit tests for JWT expiration math, 5% threshold, and preference flows (`./gradlew :core:preferences:testDebugUnitTest`).

### Track 1C: `:core:network`
- Ktor `HttpClient` (OkHttp engine + `kotlinx.serialization` JSON + sanitized logging that redacts `Authorization` headers and `apiKey` query params).
- `KavitaAuthPlugin`: attaches `Authorization: Bearer <token>`, performs proactive 5% refresh and reactive `401` refresh with a single-flight `Mutex` against `POST /api/Account/refresh-token`.
- `KavitaRemoteDataSource` & DTOs verified against Kavita's `openapi.json`:
  - Auth: `POST /api/Account/login`, `POST /api/Account/refresh-token`.
  - Libraries & Series: `GET /api/Library/libraries`, `POST /api/Series/all-v2`, `POST /api/Series/on-deck`, `GET /api/Series/volumes`, `GET /api/Series/{seriesId}`, recently updated / want-to-read endpoints.
  - Collections & Reading Lists: `GET /api/Collection`, `GET /api/Collection/all-series`, `POST /api/ReadingList/lists`, `GET /api/ReadingList/items`.
  - Reader & Progress: `GET /api/Reader/chapter-info?includeDimensions=true`, `GET /api/Reader/image`, `GET /api/Reader/thumbnail`, `GET /api/Reader/next-chapter`, `GET /api/Reader/prev-chapter`, `GET /api/Reader/get-progress`, `POST /api/Reader/progress`, `POST /api/Reader/mark-read`, `POST /api/Reader/mark-unread`.
- Custom Coil 3 `KavitaImageFetcher` resolving logical `KavitaImage` keys using current `serverUrl` + `SecureTokens` (cache key excludes `apiKey`).
- **Verify**: Ktor `MockEngine` unit tests for login, proactive & concurrent reactive 401 refresh, DTO deserialization, and sanitized logging (`./gradlew :core:network:testDebugUnitTest`).

### Track 1D: `:core:database`
- Room database `RuneReaderDatabase` (`runereader_db`) with entities & DAOs for:
  - `LibraryEntity`, `SeriesEntity` (with Paging 3 `PagingSource`), `VolumeEntity`, `ChapterEntity`
  - `ReadingProgressEntity` (supports both Kavita `chapterId` and `localComicId`, plus `isDirty` sync flag)
  - `OfflinePageCacheEntity` (tracks prefetched vs pinned chapters, byte size, `lastAccessedAt` for LRU eviction, and `isPinned` flag)
  - `LocalComicEntity` (SAF URI, display title, page count, cover cache path, last opened timestamp)
- **Verify**: Robolectric/Room DAO unit tests covering CRUD, dirty progress queries, LRU eviction ordering (verifying pinned entries are never evicted), and user-switch wipe preserving `LocalComicEntity` (`./gradlew :core:database:testDebugUnitTest`).

### Track 1E: `:core:archive`
- `ArchivePageExtractor` interface (extensible for future CBR/CB7/EPUB).
- `CbzArchiveExtractor` using `ZipFile` / `ParcelFileDescriptor` (or temp-streamed SAF file) that:
  - Filters image extensions (`.jpg`, `.jpeg`, `.png`, `.webp`, `.avif`, `.gif`).
  - Ignores `__MACOSX/` and hidden `._*` entries.
  - Sorts entries with **natural alphanumeric comparator** (`page2.jpg` < `page10.jpg`).
  - Provides random-access page byte streams and page dimensions (`BitmapFactory.Options.inJustDecodeBounds`).
- Custom Coil 3 `LocalCbzPageFetcher` decoding pages on-demand.
- **Verify**: JVM unit tests with programmatically generated test `.cbz` archives verifying natural sort, `__MACOSX` filtering, invalid ZIP handling, and page extraction (`./gradlew :core:archive:testDebugUnitTest`).

---

## Phase 2: Domain & Data Layer (Sequential Gate after Phase 1)

### Deliverables
1. **`:domain`** (Pure Kotlin):
   - Repository interfaces: `AuthRepository`, `LibraryRepository`, `ReaderRepository`, `OfflineRepository`, `LocalComicRepository`, `SettingsRepository`.
   - Focused use cases (no single-line boilerplate wrappers unless adding real business rules): host normalization, login with same-user vs different-user cache retention policy, unified chapter page resolution, offline progress sync flush, and double-page spread pairing algorithm (accounting for cover offset + `isWide` splash pages).
2. **`:data`**:
   - Repository implementations wiring `:core:network`, `:core:database`, `:core:preferences`, and `:core:archive`.
   - **Unified Page Resolution**: Resolves every page request in priority order: **Pinned Download → Persistent Prefetch Cache → Live Kavita Stream**.
   - **Two-Tier Offline Prefetch Engine**:
     - Tier 1 (High Priority): Immediate window (`currentPage`, `currentPage + 1..3`).
     - Tier 2 (Low Priority Background): Remaining pages of the active chapter, then next chapter or remaining chapters in the current volume per `PrefetchScope` & Wi-Fi-only settings, storing files in app-private cache and enforcing `prefetchCacheLimitMb` via LRU eviction.
   - **Pinned Offline Download Manager**: Downloads chapters/volumes/series, reuses already-prefetched pages on disk to avoid duplicate transfers, marks entries `isPinned = true`, and supports pause/cancel/delete.
   - **Offline Progress Sync Queue**: Persists progress immediately to Room with `isDirty = true`, debounces live `POST /api/Reader/progress` calls, and flushes all dirty rows on reconnect/app resume.

### Verification Gate
- `./gradlew :domain:test :data:testDebugUnitTest` pass (including tests for double-page pairing, same-user vs different-user login retention, prefetch-to-pinned page reuse, LRU eviction respecting pins, and offline progress queue flush).
- Commit checkpoint: `Implement core, domain, and data layers with offline prefetch and sync`.

---

## Phase 3: Feature Modules (Parallelizable across 5 Workers)

Each feature owns strictly its `:feature:<name>:api` and `:feature:<name>:impl` modules.

### Track 3A: `:feature:login`
- Obsidian-styled login screen with server URL input (auto-normalized), username/password fields, connection/auth error handling, and prominent **"Use Local Only"** skip option.
- Re-authentication modal/flow when refresh token expires while preserving cached/offline access.

### Track 3B: `:feature:home`
- Connected mode: Horizontal carousels for **On Deck (Continue Reading)**, **Recently Updated / Newly Added**, **Want to Read**, and **Reading Lists / Collections** sections.
- Local-Only mode: Recently opened local CBZ comics + subtle banner to connect a Kavita server in Settings.
- Pull-to-refresh + offline indicator banner when disconnected.

### Track 3C: `:feature:library`
- Kavita Library switcher dropdown/chips + dedicated **Local / Downloads** segment.
- Adaptive grid of `2:3` `ComicCard` items (`16.dp` corners, unread count pill / completed `RuneCyan` check, green `OfflinePin` badge, `4.dp` `RuneCyan` progress bar, `RuneCyan → ElectricPurple` gradient fallback art, muted `EPUB`/`PDF` badge for non-v1 formats).
- Search, sort, and filter bar.
- `SeriesDetailScreen`: Blurred cover backdrop fading into `DarkBg`, elevated `2:3` cover, metadata chips, Continue/Read CTA, Download Volume/Series actions, Volumes/Chapters/Specials tabs, and **two-pane layout** on expanded screens (`>= 840dp`).
- `ItemActionBottomSheet` (`DarkSurface`, `24.dp` top corners, `DarkSurfaceVariant` border) for contextual actions.
- Local CBZ import button using Android SAF (`ACTION_OPEN_DOCUMENT` with `takePersistableUriPermission`).

### Track 3D: `:feature:reader`
- Format dispatcher routing `ARCHIVE`/`IMAGE` to Comic Reader and displaying a clean "Coming Soon" screen for `EPUB`/`PDF`.
- Edge-to-edge pure-black (`#000000`) OLED canvas (configurable to `DarkBg`).
- All 4 reading modes: **LTR Paged**, **RTL Paged**, **Vertical Continuous Scroll (Webtoon)**, and **Double-Page Spread** (Auto on wide screens / Always / Off, cover-page offset toggle, automatic wide-page solo display using `FileDimensionDto.isWide` / local image dimensions).
- **Fit Modes**: Fit Screen, Fit Width, Fit Height.
- **Zoom & Gestures**: Pinch-to-zoom (1x–4x), double-tap zoom centered on tap point, smooth edge handoff to pager when zoomed.
- **Navigation**: Adaptive tap zones (25% / 50% / 25%, inverted in RTL), optional Volume Up/Down page turns, desktop keyboard shortcuts (`Left`/`Right`, `Space`/`PageUp`/`PageDown`, `Home`/`End`, `Escape`).
- **HUD & Scrubber**: Translucent auto-hiding top/bottom bars (`DarkSurface` 88% alpha), page scrubber slider with live page indicator/thumbnail preview, Reader Settings bottom sheet, and inline seamless **Next / Previous Chapter** transition cards.

### Track 3E: `:feature:settings`
- Kavita account/server card (status, sync now, switch/disconnect, or connect server if in Local-Only mode).
- Reader defaults (direction, fit mode, double-page spread policy, cover offset, volume keys, reader background).
- Offline & Storage controls: Prefetch scope (`Active Chapter`, `Next Chapter`, `Current Volume`), Wi-Fi-only toggle, prefetch cache size limit + Clear Cache, and Pinned Downloads storage manager.

### Verification Gate
- Wire all Nav3 routes and Koin modules in `:app`; register `ACTION_VIEW` intent filter for `.cbz` (`application/vnd.comicbook+zip`, `application/x-cbz`) in `AndroidManifest.xml`.
- `./gradlew assembleDebug testDebugUnitTest` passes across all modules.
- Commit checkpoint: `Implement login, home, library, reader, and settings features`.

---

## Phase 4: Integration Verification & Polish (Final Gate)

1. **Live Kavita Server Smoke Verification** (reading `local.properties` at runtime, never committed):
   - Authenticate against `kavita.test.url` using `kavita.test.username` / `kavita.test.password`.
   - Verify library fetch, series listing, cover loading, `GET /api/Reader/chapter-info?includeDimensions=true`, and page streaming for both CBZ and CBR chapters.
   - Verify background chapter/volume prefetch writes to disk, and confirm reopening a prefetched chapter works with network disabled.
   - Verify progress sync (`POST /api/Reader/progress`) and offline dirty-queue flush.
2. **Local CBZ & Local-Only Verification**:
   - Open a local `.cbz` via SAF and via `ACTION_VIEW` intent; verify page sorting, zoom, reading modes, and local progress persistence.
3. **Adaptive Layout & Quality Audit**:
   - Verify Compact (`NavigationBar`) vs Medium/Expanded (`NavigationRail`), two-pane Series Detail, and Double-Page Spread in landscape.
   - Run `./gradlew test lintDebug assembleDebug` — all green, 0 hardcoded UI strings, and `git status` confirms `local.properties` remains untracked.
