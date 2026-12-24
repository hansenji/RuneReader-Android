# Rune Reader — Future Evolution Roadmap

This document captures planned post-v1 enhancements and evolutionary tracks for **Rune Reader** (`dev.vikingsen.runereader`).

---

## Track 1: v1.1 Hardening & Release Readiness

- [x] **Background Downloads via WorkManager + Foreground Notification** — Persistent Room-backed queue executed by `PinnedDownloadWorker` (`DATA_SYNC` foreground service) with cancel action, process-death resumption, and proportional CBZ streaming progress.
- [x] **Persisted Per-Series Reader Overrides** — Room-backed `series_reader_override` table (`MIGRATION_2_3`) persisting per-series (Kavita `seriesId`) and per-local-comic (`localComicId`) reading mode, fit mode, cover offset, and double-page settings with precedence over auto-detection/global defaults, logout/delete cleanup, and one-tap Reset in `ReaderSettingsBottomSheet`. (Optional Kavita Reading Profile write-back remains deferred.)
- [x] **Release & Database Migration Safety** — Enabled Room `exportSchema = true` with checked-in `1.json`–`3.json` schema snapshots and automated `1 -> 2 -> 3` / `2 -> 3` migration tests, enabled R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) with verified `app/proguard-rules.pro` rules for `kotlinx.serialization`, Navigation 3 `NavKey`s, Ktor, Koin, and WorkManager, added Auto Backup exclusions (`backup_rules.xml`, `data_extraction_rules.xml`) + Tink keyset corruption/restore recovery, and added `network_security_config.xml` for explicit LAN `http://` servers.
- [x] **Optional Download Preferences** — Dedicated `downloadsWifiOnly` setting (independent from `prefetchWifiOnly`) wired through `WorkManagerPinnedDownloadScheduler` (`NetworkType.UNMETERED` with immediate constraint rescheduling) and Settings UI, plus an optional one-time Android 13+ `POST_NOTIFICATIONS` rationale/permission prompt when starting the first download.

---

## Track 2: Kotlin Multiplatform (KMP) Expansion

Building on the Okio migration and platform-decoupling refactor (`7102f82`–`829d1b5`):

- [x] **Convert Shared Modules to KMP** — Migrated `:core:model`, `:domain`, `:core:archive`, `:core:network`, `:core:preferences`, `:core:database` (Room KMP + `BundledSQLiteDriver`), and `:data` to Kotlin Multiplatform (`android` + `jvm`), with Tink JVM `0600` keyset token storage, ImageIO bounds decoding, and full Koin/Room/CBZ JVM test coverage.
- [x] **Desktop (JVM / Compose Multiplatform) Target** — Migrated all 10 feature modules (`:feature:*:api`, `:feature:*:impl`) to KMP (`android` + `jvm`) with Compose Multiplatform UI & Resources, extracted the shared adaptive app shell, theme, Navigation 3 host, Koin modules, and Coil 3 `ImageLoader` into `:composeApp`, and added the `:desktopApp` Compose Multiplatform Desktop entrypoint with native AWT CBZ file picker, CLI file-open support, and desktop packaging configuration.

---

## Track 3: v2 Multi-Format Expansion

Domain models (`ContentFormat.EPUB`, `ContentFormat.PDF`, `ReadingProgress.locator`) and the reader format gate are already in place:

- [x] **PDF Reader** — Support PDF chapters via native local rendering (`PdfRenderer` on Android, Apache PDFBox on Desktop JVM) via `PdfPageRenderer` + Coil 3 `PdfPageFetcher`, Kavita `/api/Reader/pdf` streaming/caching/pinned downloads, and local `.pdf` import (SAF, `ACTION_VIEW`, Desktop file picker), reusing the existing comic canvas, spreads, fit/zoom, and progress sync.
- [x] **EPUB / Light Novel Reader** — Added dedicated KMP `:core:epub` module (Ksoup OPF/NAV/NCX/XHTML parser + Okio ZIP resource engine + Coil 3 `EpubResourceFetcher`), native Compose `TextMeasurer` paginator with 1-page / 2-page spreads and Vertical Scroll toggle, typography/margin/theme controls (Light, Sepia, Dark, OLED Black) persisted in `AppPreferences`, hierarchical TOC sheet, illustration tap-to-zoom lightbox, internal links & footnote popups, Kavita `/api/Download/chapter` caching & pinned downloads (with HTTP 403 permission guidance), progress sync (`pageNum` + best-effort Kavita `bookScrollId` XPath), and local `.epub` import (SAF, `ACTION_VIEW`, Desktop file picker & CLI).
  - *Documented future enhancements*: per-EPUB typography/theme/layout overrides in Room, text selection & persistent highlights/notes, in-book full-text search, and `<ruby>` / furigana rendering.

---

## Track 4: Multi-Server & OPDS Support

- [x] **Multi-Server Profiles & Switching** — Support configuring multiple Kavita server profiles (deduplicated by `(serverUrl, username)`) with quick switching in Library, combined Home feed with optional top-bar server filter, isolated per-server Tink credentials (`SecureTokenStore`) and Ktor token refresh mutexes, Room v5 `serverId`-scoped caches/downloads/progress/overrides (`MIGRATION_4_5`), per-server `offline_pages/<serverId>/<chapterId>` storage with seamless legacy upgrade, and full profile management & server-grouped downloads in Settings.
- [x] **OPDS Catalog Client (OPDS 1.2 / 2.0)** — Added dedicated KMP `:core:opds` parser module (OPDS 1.2 Atom XML via Ksoup, OPDS 2.0 JSON via `kotlinx.serialization`, OpenSearch XML & RFC 6570 search templates, RFC 3986 relative URL resolution, facet/navigation/acquisition classification), Tink-encrypted per-catalog Basic Auth storage (`SecureTokenStore.opdsPasswordsByCatalog`), dedicated Ktor `OpdsRemoteDataSource` with streaming downloads and authenticated Coil 3 `OpdsImageFetcher`/`OpdsImageKeyer`, `OpdsRepository` downloading supported acquisitions (`EPUB`, `CBZ`, `PDF`) into app-managed `local_comics/opds/<catalogId>/` and registering them in the Local Library, OPDS browsing/search/facets/pagination/download UI as a third segment in `LibraryScreen`, and catalog management in `SettingsScreen`.
- [x] **KOSync Progress Sync** — Integrated the KOSync protocol with per-source routing so OPDS books sync back to the server they came from (`OpdsServerType`: `CALIBRE_WEB_AUTOMATED` `/kosync` HTTP Basic Auth, `KAVITA` `/api/koreader/<AuthKey>`, or `GENERIC` fallback) while side-loaded local books use the global KOSync configuration (`KosyncServerType`: `STANDARD`, `CALIBRE_WEB_AUTOMATED`, `KAVITA`). Includes Tink-encrypted credentials, pure-KMP KOReader `partialMD5` and filename MD5 hashing (`KosyncHasher`), Room v6 `local_comics.kosyncHash` + `sourceOpdsCatalogId` (`MIGRATION_5_6` + `6.json` schema snapshot & migration tests), offline dirty-progress queueing/flushing via `ProgressSyncEngine`, OPDS & KOSync setup UIs, and a reader resume prompt when remote progress differs from local position.
- [x] **Unified Source Abstraction** — Added unified `ContentSource`, `ReaderTarget`, `ContinueReadingItem`, and `SourceDownloadItem` models in `:core:model`, `SourceRepository` and `ReaderRepository` target facades in `:domain`, and `OpdsDownloadManager` integrated with `PinnedDownloadManager` / WorkManager so OPDS acquisitions run through the same background download pipeline, foreground notifications, and Wi-Fi constraints as Kavita pinned chapters. Unified Home's top-bar source filter and Continue Reading shelf across Kavita, OPDS, and Local books; unified Library's top-bar source switcher across all sources; and surfaced active OPDS downloads in Library's Local & Downloads view and Settings.

---

## Track 5: Power-User Reader & Ecosystem Polish

- [x] **Visual Reading Enhancements** — Added automatic margin/whitespace cropping (`MarginCropDetector` + KMP Coil 3 `MarginCropInterceptor` for Android `Bitmap` and Desktop Skia `Bitmap` on Comic/PDF pages), custom reader brightness (`ReaderBrightnessEffect` hardware window brightness on Android + extra-dim / Desktop software dim overlay), grayscale/e-ink high-contrast/invert/sepia color filters (`ReaderColorFilter`) with adjustable contrast (`0.5x`–`2.0x`) across both Comic/PDF and EPUB readers, and customizable tap-zone presets (`TapZoneLayout`: Default, L-Shaped, Right-Handed/Kindle, Edges Only, Disabled + Invert toggle), persisted globally in `AppPreferences` and surfaced in both reader settings sheets and global Settings.
- [ ] **Comic & Manga Pane Zoom** ([#14](https://github.com/hansenji/RuneReader-Android/issues/14)) — Guided reading zoom for CBZ/CBR/PDF comics and manga reusing `ReaderCanvas`'s animated zoom/pan pipeline, with two UX styles and a swappable `PanelDetector` architecture:
  - *Styles*: **Panel-by-Panel Zoom** (Kindle Guided View style: LTR/RTL panel stepping, optional spotlight dimming, splash-page fallback, auto-advance) and **Speech-Bubble Zoom** (Google Play Books Bubble Zoom style: sequential dialogue balloon pop-out).
  - *Progress*: Phase 1 shipped — `:core:panels` `ClassicalPanelDetector` (Option 1) and **Panel-by-Panel Zoom** with spotlight, per-series override (Room v8) and HUD/settings toggles (see `reader_spec.md` §4C). Pending: Phase 2 (Option 2 ML detector + Speech-Bubble Zoom).
  - *Detection Options*: **Option 1 — Pure-Kotlin Classical CV** (fast KMP gutter/XY-cut/contour detection, zero APK bloat, best for standard gridded layouts) vs. **Option 2 — On-Device Lightweight ML** (LiteRT/ONNX model for irregular/borderless panels and speech bubbles) — recommended hybrid rollout shipping CV + Panel Zoom first behind a shared `PanelDetector` interface.
- [x] **Offline Dictionary Support** — Added dedicated KMP `:core:dictionary` StarDict engine (`.ifo`, 32/64-bit `.idx`/`.idx.gz`, `.syn` synonyms, random-access DictZip `.dict.dz` chunk decompression, per-dictionary SQLite `rune_index.db` via `BundledSQLiteDriver`, normalized/diacritic-folded/suffix-fallback word matching, and Ksoup HTML definition formatting), Room v7 `installed_dictionaries` table (`MIGRATION_6_7` + `7.json` schema snapshot & migration test), `DictionaryRepository` with curated `reader-dict.com` downloads and local `.zip` import (Android SAF + Desktop AWT), EPUB long-press inline lookup (`EpubDictionarySheet`) with word highlighting, optional Wiktionary online fallback and Android external dictionary app intent, and Settings dictionary management UI. (*Saved Vocabulary / Vocabulary Builder deferred to a future pass.*)
- [ ] **Local Folder Sync & Grouping** — Watch a SAF directory tree instead of importing `.cbz` files individually, group local issues into series using folder structure or `ComicInfo.xml` metadata (`ComicInfoParser`), and support seamless auto-advance across local issues.
- [ ] **Kavita Bookmarks & Page Actions** — Integrate `/api/Reader/bookmark`, `/api/Reader/unbookmark`, and `/api/Reader/all-bookmarks`, plus a Bookmarks gallery and page save/share.
- [ ] **Native Local CBR (RAR5) & CB7 Support** — Add additional archive extractors behind `ArchivePageExtractor` in `:core:archive` so local device CBR/CB7 files work offline without Kavita.
- [ ] **Ecosystem & Android Platform Integration** — An "On Deck" Glance home-screen widget, dynamic app shortcuts, and editable Kavita Reading Lists & Collections.

---

## Track 6: iOS Expansion

- [ ] **iOS Target (Compose Multiplatform / Kotlin/Native)** — Bring the shared KMP business logic and Compose Multiplatform UI to iOS, including iOS-specific storage, credential storage (Keychain), and file handling.

---

## Track 7: CrossPoint Sync

- [ ] **CrossPoint Sync** — Integrate CrossPoint Sync (`sync.crosspointreader.com` and self-hosted `crosspoint-sync` instances), building on KOSync progress sync with the extended `/api/v1` API for cross-device reading progress, bookmarks, highlights/notes, and reading stats.
