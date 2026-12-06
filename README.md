<p align="center">
  <img src="app/src/main/ic_launcher-playstore.png" alt="Rune Reader" width="128" />
</p>

<h1 align="center">Rune Reader</h1>

**Rune Reader** (`dev.vikingsen.runereader`) is a modern Android comic, manga, and graphic novel reader for self-hosted **[Kavita](https://www.kavitareader.com/)** servers and local **CBZ** archives. Built with Kotlin, Jetpack Compose, Material 3 Adaptive, and Clean Architecture.

### 📖 Why "Rune Reader"?
In Old Norse culture, **runes** (*rúnir*) were the carved inscriptions that preserved stories, lore, and knowledge visually—complementing the oral tradition of the skalds.

**Rune Reader** is the sibling app to **[Skald](https://github.com/hansenji/Skald-Android)** (`dev.vikingsen.skald`). While Skald brings narrated stories to your ears from Audiobookshelf, Rune Reader brings illustrated stories—comics, manga, and graphic novels—to your screen from Kavita and local CBZ files (continuing the `dev.vikingsen` tradition).

---

## 📱 Features & Highlights

### Kavita Integration & Local Reading
- **Full Kavita Browsing**: Browse libraries, series, volumes, chapters, specials, On Deck (Continue Reading), Recently Updated, Want to Read, Collections, and Reading Lists with search, filtering, and sorting.
- **Two-Way Progress Sync**: Reading progress and read/unread statuses sync automatically with Kavita, with an offline Room queue that flushes dirty updates upon reconnection.
- **Host Agility & Secure Auth**: Supports custom domains, local IPs, ports, and reverse proxies with automatic host normalization and Tink-encrypted token storage.
- **Local-Only Mode & Local CBZ**: Open standalone `.cbz` files via Android's Storage Access Framework (SAF) or `ACTION_VIEW` intents—either alongside Kavita or completely offline without logging in.
- **CBR Support**: CBR (including RAR5) comics hosted on Kavita stream and download transparently via server-side extraction.

### Comic Reader
- **Four Reading Modes**:
  - **Left-to-Right (LTR)** paged reading (Western comics)
  - **Right-to-Left (RTL)** paged reading (Manga)
  - **Vertical Continuous Scroll** (Webtoons)
  - **Double-Page Spreads** for wide screens with cover-offset toggle and automatic wide-page detection
- **Smart Reading Direction**: Automatically detects reading direction from comic, manga, and Kavita metadata, with global defaults and per-series overrides.
- **Seamless Chapter Transitions**: Automatically advances to the next or previous chapter without interstitial cards.
- **Zoom, Fit & Comfort**: Fit Screen, Fit Width, and Fit Height modes; smooth pinch-to-zoom and double-tap zoom; configurable screen-timeout presets.
- **Flexible Controls**: Customizable tap zones, optional volume-key page turning, and desktop/Chromebook keyboard shortcuts (`Left`/`Right`, `Space`, `PageUp`/`PageDown`, `Home`/`End`, `Escape`).

### Streaming, Prefetching & Offline Downloads
- **Instant Streaming + Smart Prefetch**: Streams pages on-demand while prefetching upcoming pages and chapters into a bounded LRU disk cache.
- **Pinned Offline Downloads**: Download individual chapters, volumes, or entire series as local chapter CBZ archives for permanent offline reading.
- **Automatic Source Resolution**: Seamlessly resolves pages in priority order: *Pinned Download → Persistent Prefetch Cache → Live Kavita Stream*.

### Responsive Multi-Device Layouts
Uses Material 3 `NavigationSuiteScaffold` to adapt automatically across form factors, with full-screen immersive edge-to-edge reading:
- **Phone:** Responsive touch layout, portrait-optimized single-page reading, and bottom `NavigationBar`.
- **Tablet & Foldable:** Leading `NavigationRail`, multi-column cover grids, expanded detail views, and automatic or toggleable double-page spreads.
- **Desktop (Chromebooks & Large Windows):** Resizable windows, keyboard navigation (`Left`/`Right`, `Space`, `PageUp`/`PageDown`, `Home`/`End`, `Escape`), and mouse scroll/wheel support.

---

## 🛠️ Architecture & Tech Stack

Rune Reader follows **Clean Architecture** principles with a strict separation of concerns, organized into a decoupled **Multi-Module Gradle Architecture** with an `:api` / `:impl` feature split for AndroidX Navigation 3:

```mermaid
graph TD
    App[":app (Navigation 3, App Shell, Theme, Koin DI)"] --> FeatureLogin[":feature:login (Server Connection, Auth, Local-Only)"]
    App --> FeatureHome[":feature:home (On Deck, Recent, Lists, Collections)"]
    App --> FeatureLibrary[":feature:library (Libraries, Series, Search, Local/Downloads)"]
    App --> FeatureReader[":feature:reader (Comic Reader, Zoom, Spreads)"]
    App --> FeatureSettings[":feature:settings (Account, Reader Defaults, Cache)"]

    FeatureLogin --> FeatureLoginAPI[":feature:login:api"]
    FeatureHome --> FeatureHomeAPI[":feature:home:api"]
    FeatureLibrary --> FeatureLibraryAPI[":feature:library:api"]
    FeatureReader --> FeatureReaderAPI[":feature:reader:api"]
    FeatureSettings --> FeatureSettingsAPI[":feature:settings:api"]

    FeatureLogin --> Domain[":domain (Pure Kotlin Use Cases & Repository Interfaces)"]
    FeatureHome --> Domain
    FeatureLibrary --> Domain
    FeatureReader --> Domain
    FeatureSettings --> Domain

    Domain --> CoreModel[":core:model (Shared Domain Models)"]

    App --> Data[":data (Repositories, Sync, Downloads, Prefetch)"]
    Data --> Domain
    Data --> CoreDatabase[":core:database (Room Cache)"]
    Data --> CoreNetwork[":core:network (Ktor Kavita Client)"]
    Data --> CorePreferences[":core:preferences (DataStore & Tink Auth)"]
    Data --> CoreArchive[":core:archive (CBZ Reader & Page Extractor)"]
```

### Module Breakdown

| Module | Responsibility |
| :--- | :--- |
| `:app` | Application entry point, `MainActivity`, Navigation 3 host, theme, and Koin DI wiring |
| `:feature:login:{api,impl}` | Kavita server connection, host normalization, login flow, and Local-Only entry |
| `:feature:home:{api,impl}` | On Deck, Recently Updated, Want to Read, Reading Lists, and Collections |
| `:feature:library:{api,impl}` | Library switcher, series grid, search/filter/sort, Series Detail, and Local/Downloads |
| `:feature:reader:{api,impl}` | Format-dispatching reader host and full comic reader |
| `:feature:settings:{api,impl}` | Account/server management, reader defaults, downloads, and cache controls |
| `:domain` | Pure-Kotlin use cases and repository interfaces |
| `:data` | Repository implementations, sync engine, download manager, and prefetching |
| `:core:model` | Shared pure-Kotlin domain models |
| `:core:network` | Ktor HTTP client, auth/refresh handling, and Kavita DTOs |
| `:core:database` | Room database (`runereader_db`) for cached metadata, progress, and downloads |
| `:core:preferences` | DataStore settings and Tink-encrypted credential storage |
| `:core:archive` | Local CBZ archive reader and natural-sort page extraction |

### Tech Stack Details

- **Language & Build**: Kotlin, Gradle (with configuration cache & parallel sync), JDK 21
- **Android SDK**: `minSdk = 26`, `compileSdk = 37`, `targetSdk = 37`
- **UI**: Jetpack Compose, Material 3, Material 3 Adaptive (`NavigationSuiteScaffold`), AndroidX Navigation 3
- **Dependency Injection**: Koin (Koin Compiler Plugin DSL)
- **Networking & Serialization**: Ktor Client (OkHttp engine), `kotlinx.serialization`
- **Persistence & Background Work**: Room, Paging 3, DataStore + Tink encryption, WorkManager
- **Image Loading & I/O**: Coil 3 (`coil-compose`, `coil-network-ktor3`), Okio
- **Testing**: JUnit 4, MockK, Robolectric, Compose UI Test, Ktor Mock, Coroutines Test, Kover

---

## 🚀 Getting Started

### Prerequisites
- **JDK 21**
- **Android Studio** (or Android SDK command-line tools) with **Android SDK 37** installed (`minSdk = 26`, `compileSdk = 37`, `targetSdk = 37`)

### Configuration
1. Clone the repository:
   ```bash
   git clone https://github.com/hansenji/RuneReader-Android.git
   cd RuneReader-Android
   ```
2. Copy `local.properties.example` to `local.properties` and configure your Android SDK path (and optional Kavita test server credentials for local integration/smoke tests):
   ```bash
   cp local.properties.example local.properties
   ```
   ```properties
   sdk.dir=/path/to/Android/Sdk

   # Optional: Kavita server credentials for local integration/smoke testing
   # kavita.test.url=http://your-kavita-server
   # kavita.test.username=your-username
   # kavita.test.password=your-password
   ```

### Build & Test
```bash
# Build debug APK
./gradlew :app:assembleDebug

# Run unit tests across all modules
./gradlew testDebugUnitTest

# Install debug build on a connected device or emulator
./gradlew :app:installDebug
```

---

## 📖 Specifications Reference

Detailed design and engineering specs live in [`specs/`](specs/):

- [Project Specification](specs/project_spec.md) — Scope, architecture, navigation, and format extensibility
- [Design Specification](specs/design_spec.md) — Visual identity, color palette, typography, and adaptive layouts
- [Authentication Specification](specs/auth_spec.md) — Kavita JWT/refresh/API key lifecycle and Local-Only mode
- [Reader Specification](specs/reader_spec.md) — Reading modes, gestures, prefetching, downloads, and progress sync
- [Implementation Plan](specs/implementation_plan.md) — Phased implementation roadmap
- [Future Roadmap](specs/roadmap.md) — Post-v1 hardening, multi-format, KMP, and reader evolution tracks
