# Changelog — Lectures

All notable documented milestones and releases for **Lectures** (`com.lectures.must`) are summarized below based on the current codebase (`versionCode = 3`, `versionName = "1.1.1"`, Room schema `v12`).

---

## [Unreleased]

### Academic Calendar & Timetable Sync
- Switched timetable distribution to the metadata trigger + SHA-256 verified JSON bundle pattern (`docs/TIMETABLE_SYNC_ARCHITECTURE.md`), reducing fresh-install Firestore reads from ~1,304 to 2 while keeping instant updates and adding `GITHUB_ONLY` and rollback support.
- Automated Uganda statutory/Easter/provisional Eid holiday syncing and stricter calendar schema validation in `tools/sync_must_portal.py` (routed to review PRs on change).
- Redesigned the Academic Calendar month grid with period background tints, single-day university event corner markers, max 3 bottom dots, a tappable mobile/desktop legend, an `Events` filter, compact Calendar-native agenda rows with quick detail dialogs, date-accurate deadline headers (`Due on <Month Day>`), an inline mobile `+` action replacing the overlapping FAB, and a grouped, collapsible Milestones timeline.

### Notes Redesign & Study Tools
- Streamlined note cards to a three-row hierarchy and removed emojis from all five academic note templates.
- Upgraded the mobile editor to a full-bleed writing canvas with a compact metadata pill opening `NoteDetailsBottomSheet` and a dedicated `NoteOutlineAndLinksSheet`; made desktop outline headings clickable.
- Added `[[` wiki-link autocomplete, incoming backlinks, in-note Find (`Ctrl+F`), undoable inline whiteboard image insertion rendered via `MarkdownBlock.Image`, and Markdown/PDF sharing via `FileProvider`.

---

## [1.1.1] — Current Release (`versionCode = 3`, Room DB `v12`)

### Cloud Sync, Accounts & Backups
- Added optional Google Sign-In via Jetpack **Credential Manager** (`AuthRepository`) without unprovisioned anonymous authentication.
- Upgraded Room `AppDatabase` (`MIGRATION_10_11`, `MIGRATION_11_12`) with `clientUuid` deduplication, `isDeleted` soft-delete tombstones, and multi-tenant `ownerId` scoping across notes, custom events, and assignments.
- Added bidirectional Firestore sync (`SyncRepository`) for `/users/{uid}/notes|events|assignments|settings`, guest-to-account promotion on sign-in, 30-day tombstone pruning across all three user DAOs when pushes succeed, full cloud account deletion, and local user data purge on sign-out (`purgeUserDataOnSignOut`).
- Preserved conflicting offline note edits inline using `--- [Offline Draft from This Device] ---` and `--- [Conflicting Revision from Remote Device] ---` dividers (`SyncConflictResolver`).
- Added offline JSON backup export and schema-validated JSON backup import (`SettingsBackupExporter` / `SettingsViewModel`) with `10 MB` file cap and automatic alarm/cloud resync.

### Privacy, Telemetry & Play Policy Hardening
- Replaced in-app APK downloading and `PackageInstaller` flows with a Play-compliant HTTPS release checker (`InAppUpdateManager`, `Intent.ACTION_VIEW`) using `version.json` + GitHub Releases API fallback, 15-minute response caching, and 36-hour worker notification throttling.
- Removed `REQUEST_INSTALL_PACKAGES` and broad storage permissions; copied user-picked attachments into private `files/attachments/` storage via `AttachmentStore` with canonical CWE-22 path traversal protection and orphan cleanup.
- Added the `Share Anonymous Diagnostics` opt-out toggle in **Settings → About, Updates & Legal**, separated anonymous feedback queuing (`FeedbackManager`), and configured Firebase App Check (debug reflection provider + Play Integrity release provider).
- Added backup/extraction exclusions (`backup_rules.xml`, `data_extraction_rules.xml`), R8/ProGuard keep rules (`app/proguard-rules.pro`), hardened CI release signing from GitHub Secrets into `$RUNNER_TEMP/release.keystore` (`.github/workflows/android-ci.yml`), and automated semantic-version GitHub Releases (`.github/workflows/release.yml`).

### Adaptive Workspaces, Notes & Curriculum
- Extended `Chrome.kt` and `AdaptiveNavigationShell.kt` across phone floating pill dock (`< 600dp`), `80dp` `NavigationRail` (`600–1199dp`), and collapsible `228dp` `ExpandedSidebar` (`>= 1200dp`) with global shortcuts (`Ctrl+1..6`, `Ctrl+,`, `Ctrl+N`, `Ctrl+F`, `←`/`→`, `Esc`) and desktop hover ergonomics (`DesktopErgonomics.kt`).
- Added desktop multi-pane layouts across **Timetable**, **Calendar**, **Notes** (master-detail preview + 3-mode `Split`/`Write`/`Preview` editor + docked Inspector + `Ctrl+B/I/K/S`, `Ctrl+/`, `Esc`), **Tasks** (supporting analytics pane + `High`/`Medium`/`Low` priorities), **Settings** rail, and the 3-pane **Vacant Room Finder** (`93` rooms across `7` buildings and `2` campuses).
- Aligned bundled MUST schedules (`1,304` sessions) in `mustime_prepopulated.db` / `timetable_export.json` via `tools/generate_prepopulated_db.py`, specialization matching (`TimetableMatcher`), `TimetableSyncWorker` (12-hour cadence), and `TaskDateTimeParser` thread-safe locale parsing.
- Expanded automated verification to **41 test suites (`310` `@Test` cases)** and **6 Roborazzi multi-form-factor visual snapshots**.

---

## Historical Database & Audit Foundations (Room `v2`–`v11`)
- **`v2`–`v3` (`MIGRATION_2_3`)**: Rebuilt `lecture_notes` keyed by `naturalKey` and added lookup indices on assignments, custom events, and timetable entries.
- **`v3`–`v4` (`MIGRATION_3_4`)**: Standardized snake_case `timetable` columns (`natural_key`, `program_group`, `shared_with`, etc.) matching scraped schedule exports.
- **`v4`–`v6` (`MIGRATION_4_5`, `MIGRATION_5_6`)**: Added `category` and `colorTag` to `custom_events`, and `title`, `tag`, `attachedClass`, `attachmentName`, and `isPinned` to `lecture_notes`.
- **`v6`–`v9` (`MIGRATION_6_7`–`MIGRATION_8_9`)**: Added room `floor` index resolution and `timetable_metadata` tracking draft/final release badges and session totals.
- **`v9`–`v10` (`MIGRATION_9_10`)**: Added `attachmentPath` to `lecture_notes` for persistent internal `files/attachments/` references.
