# Rune Reader — Future Evolution Roadmap

This document captures planned post-v1 enhancements and evolutionary tracks for **Rune Reader** (`dev.vikingsen.runereader`).

---

## Track 1: v1.1 Hardening & Release Readiness

- [x] **Background Downloads via WorkManager + Foreground Notification** — Persistent Room-backed queue executed by `PinnedDownloadWorker` (`DATA_SYNC` foreground service) with cancel action, process-death resumption, and proportional CBZ streaming progress.
- [x] **Persisted Per-Series Reader Overrides** — Room-backed `series_reader_override` table (`MIGRATION_2_3`) persisting per-series (Kavita `seriesId`) and per-local-comic (`localComicId`) reading mode, fit mode, cover offset, and double-page settings with precedence over auto-detection/global defaults, logout/delete cleanup, and one-tap Reset in `ReaderSettingsBottomSheet`. (Optional Kavita Reading Profile write-back remains deferred.)
- [x] **Release & Database Migration Safety** — Enabled Room `exportSchema = true` with checked-in `1.json`–`3.json` schema snapshots and automated `1 -> 2 -> 3` / `2 -> 3` migration tests, enabled R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) with verified `app/proguard-rules.pro` rules for `kotlinx.serialization`, Navigation 3 `NavKey`s, Ktor, Koin, and WorkManager, added Auto Backup exclusions (`backup_rules.xml`, `data_extraction_rules.xml`) + Tink keyset corruption/restore recovery, and added `network_security_config.xml` for explicit LAN `http://` servers.
- [x] **Optional Download Preferences** — Dedicated `downloadsWifiOnly` setting (independent from `prefetchWifiOnly`) wired through `WorkManagerPinnedDownloadScheduler` (`NetworkType.UNMETERED` with immediate constraint rescheduling) and Settings UI, plus an optional one-time Android 13+ `POST_NOTIFICATIONS` rationale/permission prompt when starting the first download.

---

## Track 2: v2 Multi-Format Expansion

Domain models (`ContentFormat.EPUB`, `ContentFormat.PDF`, `ReadingProgress.locator`) and the reader format gate are already in place:

- [ ] **PDF Reader** — Support PDF chapters via Kavita (`extractPdf=true`) and/or native local rendering (`PdfRenderer` / AndroidX PDF), reusing the existing comic canvas and fit/zoom controls.
- [ ] **EPUB / Light Novel Reader** — Add a reflowable EPUB reader (e.g., Readium Kotlin Toolkit or Kavita's `/api/Book/*` endpoints) with typography/margin/theme controls, table of contents, and `bookScrollId` progress sync.
- [ ] **Native Local CBR (RAR5) & CB7 Support** — Add additional archive extractors behind `ArchivePageExtractor` in `:core:archive` so local device CBR/CB7 files work offline without Kavita.

---

## Track 3: Kotlin Multiplatform (KMP) Expansion

Building on the Okio migration and platform-decoupling refactor (`7102f82`–`829d1b5`):

- [ ] **Convert Shared Modules to KMP** — Migrate `:core:model`, `:domain`, `:core:archive`, `:core:network`, `:core:preferences`, `:core:database` (Room KMP), and `:data` to Kotlin Multiplatform.
- [ ] **Desktop (JVM / Compose Multiplatform) & iOS Targets** — Share 80%+ of business logic and UI across Android, Desktop, and iOS.

---

## Track 4: Power-User Reader & Ecosystem Polish

- [ ] **Kavita Bookmarks & Page Actions** — Integrate `/api/Reader/bookmark`, `/api/Reader/unbookmark`, and `/api/Reader/all-bookmarks`, plus a Bookmarks gallery and page save/share.
- [ ] **Visual Reading Enhancements** — Automatic margin/whitespace cropping, custom brightness, grayscale/e-ink contrast filters (for Boox / e-ink Android tablets), and customizable tap-zone layouts.
- [ ] **Local Folder Sync & Grouping** — Watch a SAF directory tree instead of importing `.cbz` files individually, group local issues into series using folder structure or `ComicInfo.xml` metadata (`ComicInfoParser`), and support seamless auto-advance across local issues.
- [ ] **Ecosystem & Android Platform Integration** — Multi-server / OPDS support, an "On Deck" Glance home-screen widget, dynamic app shortcuts, and editable Kavita Reading Lists & Collections.
