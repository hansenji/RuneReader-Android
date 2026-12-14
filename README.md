<p align="center">
  <img src="app/src/main/ic_launcher-playstore.png" alt="Rune Reader" width="128" />
</p>

<h1 align="center">Rune Reader</h1>

**Rune Reader** (`dev.vikingsen.runereader`) is a modern comic, manga, graphic novel, and light novel reader for self-hosted **[Kavita](https://www.kavitareader.com/)** servers, **OPDS** catalogs, and local **CBZ**, **PDF**, and **EPUB** files. It runs on Android and Desktop (Windows, macOS, Linux), built with Kotlin Multiplatform, Compose Multiplatform, Material 3 Adaptive, and Clean Architecture.

### 📖 Why "Rune Reader"?
In Old Norse culture, **runes** (*rúnir*) were the carved inscriptions that preserved stories, lore, and knowledge visually—complementing the oral tradition of the skalds.

**Rune Reader** is the sibling app to **[Skald](https://github.com/hansenji/Skald-Android)** (`dev.vikingsen.skald`). While Skald brings narrated stories to your ears from Audiobookshelf, Rune Reader brings illustrated and written stories—comics, manga, graphic novels, and light novels—to your screen (continuing the `dev.vikingsen` tradition).

---

## 📱 Features & Highlights

### Sources
- **Kavita, Multi-Server**: Browse libraries, series, volumes, chapters, specials, On Deck, Recently Updated, Want to Read, Collections, and Reading Lists with search, filtering, and sorting. Connect multiple Kavita servers or accounts and switch between them, each with isolated credentials, caches, and downloads.
- **OPDS Catalogs**: Browse OPDS 1.2 and 2.0 catalogs (including Calibre-Web-Automated and Kavita's OPDS feeds) with search, facets, pagination, and optional Basic Auth, and download EPUB, CBZ, and PDF books to your Local Library.
- **Local Files & Local-Only Mode**: Open `.cbz`, `.pdf`, and `.epub` files via the file picker or "Open with"—alongside your servers or fully offline without logging in.
- **Unified Home & Library**: One Continue Reading shelf and source switcher across Kavita, OPDS, and local books.
- **CBR Support**: CBR (including RAR5) comics hosted on Kavita stream and download transparently via server-side extraction.

### Comic & PDF Reader
- **Four Reading Modes**: Left-to-Right (Western comics), Right-to-Left (Manga), Vertical Continuous Scroll (Webtoons), and Double-Page Spreads with cover offset and automatic wide-page detection.
- **Smart Reading Direction**: Detects reading direction from Kavita and comic metadata, with global defaults and saved per-series overrides.
- **Seamless Chapter Transitions**: Automatically advances to the next or previous chapter without interstitial cards.
- **Zoom & Fit**: Fit Screen, Fit Width, and Fit Height; smooth pinch-to-zoom and double-tap zoom.
- **Visual Enhancements**: Automatic margin cropping, reader brightness with extra-dim, grayscale / e-ink high-contrast / invert / sepia filters with adjustable contrast.
- **Flexible Controls**: Tap-zone presets (Default, L-Shaped, Kindle, Edges Only, Disabled) with invert, optional volume-key page turning, keyboard shortcuts, and screen-timeout presets.

### EPUB / Light Novel Reader
- Native paginated (1- or 2-page) or vertical-scroll layout with font, size, line height, alignment, and margin controls.
- Light, Sepia, Dark, and OLED Black themes.
- Table of contents, internal links, footnote popups, and tap-to-zoom illustrations.
- **Offline Dictionary**: Long-press any word for StarDict definitions—download curated dictionaries or import your own—with optional Wiktionary fallback.

### Sync, Streaming & Offline
- **Kavita Progress Sync**: Reading progress and read/unread status sync automatically, with an offline queue that flushes on reconnect.
- **KOSync**: Sync OPDS and local books with KOReader-compatible sync servers (KOReader sync server, Calibre-Web-Automated, Kavita), with a resume prompt when another device is ahead.
- **Instant Streaming + Smart Prefetch**: Streams pages on demand while prefetching upcoming pages and chapters into a bounded disk cache.
- **Background Downloads**: Download chapters, volumes, entire series, or OPDS books in the background with progress notifications and an optional Wi-Fi-only setting. *(Background downloads currently run on Android.)*

### Responsive Multi-Device Layouts
Material 3 `NavigationSuiteScaffold` adapts across form factors, with full-screen immersive reading:
- **Phone:** Bottom `NavigationBar` and portrait-optimized single-page reading.
- **Tablet & Foldable:** Leading `NavigationRail`, multi-column cover grids, expanded detail views, and automatic double-page spreads.
- **Desktop & Chromebook:** Resizable windows, keyboard navigation (`Left`/`Right`, `Space`, `PageUp`/`PageDown`, `Home`/`End`, `Escape`), and mouse wheel support.

---

## 🛠️ Architecture & Tech Stack

Rune Reader follows **Clean Architecture** in a **multi-module Kotlin Multiplatform** Gradle build (`android` + `jvm` targets) with an `:api` / `:impl` feature split for Navigation 3:

```mermaid
graph TD
    App[":app (Android entry point)"] --> ComposeApp
    Desktop[":desktopApp (Desktop entry point)"] --> ComposeApp
    ComposeApp[":composeApp (App Shell, Navigation 3, Theme, Koin, Coil)"] --> Features
    ComposeApp --> Data

    subgraph Features["Feature modules (:api / :impl)"]
        FeatureLogin[":feature:login"]
        FeatureHome[":feature:home"]
        FeatureLibrary[":feature:library"]
        FeatureReader[":feature:reader"]
        FeatureSettings[":feature:settings"]
    end

    Features --> Domain[":domain (Use Cases & Repository Interfaces)"]
    Domain --> CoreModel[":core:model"]

    Data[":data (Repositories, Sync, Downloads, Prefetch)"] --> Domain
    Data --> CoreDatabase[":core:database"]
    Data --> CoreNetwork[":core:network"]
    Data --> CorePreferences[":core:preferences"]
    Data --> CoreArchive[":core:archive"]
    Data --> CoreEpub[":core:epub"]
    Data --> CoreOpds[":core:opds"]
    Data --> CoreDictionary[":core:dictionary"]
```

### Module Breakdown

| Module | Responsibility |
| :--- | :--- |
| `:app` | Android application entry point (`MainActivity`), Koin startup, intent handling, manifest, and R8 rules |
| `:desktopApp` | Compose Desktop entry point, CLI file-open, and native packaging (DMG, MSI, DEB) |
| `:composeApp` | Shared adaptive app shell, Navigation 3 host, theme, shared Koin modules, and Coil `ImageLoader` |
| `:feature:login:{api,impl}` | Kavita server connection, host normalization, login flow, and Local-Only entry |
| `:feature:home:{api,impl}` | Continue Reading across sources, Recently Updated, Want to Read, Reading Lists, and Collections |
| `:feature:library:{api,impl}` | Source switcher, series grid, search/filter/sort, Series Detail, OPDS browsing, and Local & Downloads |
| `:feature:reader:{api,impl}` | Format-dispatching reader host, comic/PDF reader, and EPUB reader |
| `:feature:settings:{api,impl}` | Servers, OPDS catalogs, KOSync, reader defaults, downloads, cache, and dictionaries |
| `:domain` | Pure-Kotlin use cases and repository interfaces |
| `:data` | Repository implementations, sync engine, download managers, and prefetching |
| `:core:model` | Shared pure-Kotlin domain models |
| `:core:network` | Ktor clients for Kavita, OPDS, KOSync, and dictionaries; auth/refresh; DTOs; Coil fetchers |
| `:core:database` | Room KMP database (`runereader_db`) for cached metadata, progress, downloads, and dictionaries |
| `:core:preferences` | DataStore settings and Tink-encrypted credential storage |
| `:core:archive` | Local CBZ extraction, natural-sort page ordering, `ComicInfo.xml`, and PDF page rendering |
| `:core:epub` | EPUB OPF / TOC / XHTML parsing and resource loading |
| `:core:opds` | OPDS 1.2 / 2.0 and OpenSearch parsing |
| `:core:dictionary` | StarDict dictionary engine and SQLite word index |

### Tech Stack Details

- **Language & Build**: Kotlin Multiplatform, Gradle (with configuration cache), JDK 21
- **Android SDK**: `minSdk = 26`, `compileSdk = 37.1`, `targetSdk = 37`
- **UI**: Compose Multiplatform, Material 3, Material 3 Adaptive (`NavigationSuiteScaffold`), Navigation 3, Compose Multiplatform Resources
- **Dependency Injection**: Koin (Koin Compiler Plugin DSL)
- **Networking & Serialization**: Ktor Client (OkHttp engine), `kotlinx.serialization`
- **Persistence & Background Work**: Room KMP (`BundledSQLiteDriver`), Paging 3, DataStore + Tink encryption, WorkManager (Android)
- **Documents & Images**: Coil 3, Okio, Ksoup (EPUB/OPDS/HTML parsing), Android `PdfRenderer` / Apache PDFBox (Desktop)
- **Testing**: JUnit 4, `kotlin.test`, MockK, Robolectric, Compose UI Test, Ktor Mock, Coroutines Test, Kover

---

## 🚀 Getting Started

### Prerequisites
- **JDK 21**
- **Android Studio** (or Android SDK command-line tools) with **Android SDK Platform 37.1** installed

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

### Android
```bash
# Build debug APK
./gradlew :app:assembleDebug

# Install debug build on a connected device or emulator
./gradlew :app:installDebug
```

### Desktop
```bash
# Run the desktop app
./gradlew :desktopApp:run

# Run and open a local file directly
./gradlew :desktopApp:run --args="/path/to/book.epub"

# Build a native installer for the current OS (DMG / MSI / DEB)
./gradlew :desktopApp:packageDistributionForCurrentOS
```

### Tests
```bash
# Run all unit tests: KMP modules (Android host + JVM) and :app
./gradlew allTests testDebugUnitTest

# Tests for a single KMP module
./gradlew :data:jvmTest :data:testAndroidHostTest
```

---

## 📖 Specifications Reference

Detailed design and engineering specs live in [`specs/`](specs/):

- [Project Specification](specs/project_spec.md) — Scope, architecture, module map, navigation, and format handling
- [Design Specification](specs/design_spec.md) — Visual identity, color palette, typography, reader themes, and adaptive layouts
- [Authentication Specification](specs/auth_spec.md) — Kavita multi-server auth, OPDS and KOSync credentials, secure storage, and Local-Only mode
- [Reader Specification](specs/reader_spec.md) — Page pipeline, reading modes, EPUB reader, dictionary, downloads, and progress sync
- [Roadmap](specs/roadmap.md) — Completed and planned feature tracks
- [Implementation Plan](specs/implementation_plan.md) — Original v1 build plan (historical)
