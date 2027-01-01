# Changelog — Lectures

All notable documented milestones and releases for **Lectures** (`com.lectures.must`) are summarized below based on the current codebase (`versionCode = 5`, `versionName = "1.0.1"`, Room schema `v13`).

---

## [Unreleased]

### Notes Redesign & Study Tools
- Streamlined note cards to a three-row hierarchy and removed emojis from all five academic note templates.
- Upgraded the mobile editor to a full-bleed writing canvas with a compact metadata pill opening `NoteDetailsBottomSheet` and a dedicated `NoteOutlineAndLinksSheet`; made desktop outline headings clickable.
- Added `[[` wiki-link autocomplete, incoming backlinks, in-note Find (`Ctrl+F`), undoable inline whiteboard image insertion rendered via `MarkdownBlock.Image`, and Markdown/PDF sharing via `FileProvider` (with `PdfDocument` `finally` cleanup and 24-hour export cache pruning).

### Fixes & Audit Follow-ups
- Unified campus lookup in `AcademicProfileSheet` via `campusForProgramme()` so `BS`, `DLT`, `BBA`, `BSAF`, `ECO`, `BPSM`, and `BSAL` match `RoomDirectory` (**Town Campus**).
- Changed the update row subtitle in **Settings → About, Updates & Legal** from `"Tap to install"` to `"Tap to view release"` and replaced hard 90-character slicing in `AppUpdateDialog` with word-boundary truncation.
- Aligned project documentation with Room `v13`, Firestore `folders` rules, and the **44 test suites (`340` `@Test` cases)**.
- Fixed false `Update` prompts for the currently installed SemVer when falling back to GitHub Releases API by tracking `hasExplicitVersionCode` in `AppUpdateInfo` / `InAppUpdateManager` (with matching guards in Settings, `AppUpdateDialog`, `NotificationHelper`, and `MainActivity`).
- Fixed the desktop/tablet Vacant Room Finder filter sidebar header spacing, `Live Now` chip wrapping, day/time button overflow, multi-column card row heights, and status-dot alignment on wrapped availability text.
- Guarded `MainActivity` night-mode registration against stale Auto Backup values or OS-reset overrides by checking `resources.configuration.uiMode` against the saved `ThemeMode` before skipping `setApplicationNightMode()`.
- Refreshed `docs/screenshots/` and `docs/SCREENSHOTS.md` to 16 live captures (updated Welcome, Faculty selection, and Tasks; added Timetable recess, Notes list, Academic Calendar phone & tablet, and Settings tablet).

---

## [1.0.1] — 2026-12-31 (`versionCode = 5`, Room DB `v13`)

### Notes & Folders
- Added first-class **Note Folders** with Room schema migration `MIGRATION_12_13` (`note_folders` table and `lecture_notes.folderId`), folder sync handling, conflict resolution, sync stats, draft folder overrides, and backup folder validation.
- Added Obsidian-style task checkbox toggling and refined keyboard focus handling in the note editor.
- Improved note editor layouts, initial course selection, render timing, desktop adaptive defaults, Material icons, and UI overlays.

### Timetable Sync & Academic Calendar
- Switched to optimized **bundle-based timetable sync** (`docs/TIMETABLE_SYNC_ARCHITECTURE.md`), cutting fresh-install Firestore reads from ~1,304 to 2 (`metadata` + `calendar`) with SHA-256 bundle verification, hash generation, benign placeholder detection, and improved PR routing workflows.
- Enhanced the **Academic Calendar and Milestones** UI with period background tints, single-day university event corner markers, a tappable legend, an `Events` filter, compact agenda rows with detail dialogs, date-accurate deadline headers, an inline mobile `+` action, and a grouped, collapsible Milestones timeline.
- Properly propagated `CancellationException` in `TimetableSyncWorker`.

### Alarms, Accessibility & Performance
- Differentiated between standard **notifications** and **alarms**, and refined alarm resolution logic.
- Improved accessibility and updated tests for Calendar and note editor components.
- Optimized app startup, motion performance, and active item count queries; migrated Compose state collection to `collectAsStateWithLifecycle`.
- Prevented duplicate clicks on onboarding, synced `version.json` and `app/build.gradle.kts` to `1.0.1` (`versionCode = 5`), and tightened core alarm, sync, auth, and storage handling.

---

## [1.0.0] — 2026-12-26 (`versionCode = 4`, Room DB `v12`)

### Initial Official Release
- **Offline Timetable & Vacant Room Finder**: Bundled Semester 1 schedule (`1,304` sessions) with live session tracking, curriculum track matching (`BS`, `DLT`, `HEAP`, `BBA`, `BPCD`), Preview Mode, and **93 rooms across 7 buildings and 2 campuses**.
- **Productivity & Alarms**: Markdown lecture notes with attachments (`AttachmentStore`), Tasks & deadlines with priorities and progress dashboard, Academic Calendar, exact Doze-resilient alarms with boot re-arming, and daily morning schedule digest.
- **Cloud Backup, Accounts & Privacy**: Optional Google Sign-In via Jetpack **Credential Manager** (`AuthRepository`) without anonymous auth; bidirectional Firestore sync (`/users/{uid}`) with `clientUuid` deduplication, `isDeleted` tombstones, `ownerId` tenant isolation, inline note conflict preservation (`SyncConflictResolver`), and JSON export/import backups (`SettingsBackupExporter`).
- **Play Policy & Release Hardening**: HTTPS release checker (`InAppUpdateManager`, `Intent.ACTION_VIEW`), no ads or third-party analytics SDKs, opt-out diagnostics, Firebase App Check, backup/extraction exclusions, R8 shrinking, hardened CI signing (`.github/workflows/android-ci.yml`), and automated GitHub Releases (`.github/workflows/release.yml`).
- **Adaptive Workspaces & Startup**: Phone dock, tablet rail, and desktop multi-pane sidebar with keyboard shortcuts, `Light`/`Dark`/`System` modes, 5 accent palettes, improved onboarding/settings layout, cold-start/Firebase initialization optimizations, and 6 Roborazzi multi-form-factor visual snapshots.

---

## Historical Database & Audit Foundations (Room `v2`–`v12`)
- **`v2`–`v3` (`MIGRATION_2_3`)**: Rebuilt `lecture_notes` keyed by `naturalKey` and added lookup indices on assignments, custom events, and timetable entries.
- **`v3`–`v4` (`MIGRATION_3_4`)**: Standardized snake_case `timetable` columns (`natural_key`, `program_group`, `shared_with`, etc.) matching scraped schedule exports.
- **`v4`–`v6` (`MIGRATION_4_5`, `MIGRATION_5_6`)**: Added `category` and `colorTag` to `custom_events`, and `title`, `tag`, `attachedClass`, `attachmentName`, and `isPinned` to `lecture_notes`.
- **`v6`–`v9` (`MIGRATION_6_7`–`MIGRATION_8_9`)**: Added room `floor` index resolution and `timetable_metadata` tracking draft/final release badges and session totals.
- **`v9`–`v10` (`MIGRATION_9_10`)**: Added `attachmentPath` to `lecture_notes` for persistent internal `files/attachments/` references.
- **`v10`–`v11` (`MIGRATION_10_11`)**: Added `clientUuid`, `updatedAt`, and `isDeleted` (with unique `clientUuid` indices) to `custom_events` and `assignments`, plus `isDeleted` and its index to `lecture_notes`.
- **`v11`–`v12` (`MIGRATION_11_12`)**: Added nullable `ownerId` columns and indices to `custom_events`, `assignments`, and `lecture_notes` for multi-tenant user isolation.
