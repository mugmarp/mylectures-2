# Release, CI, Endpoints & Testing Reference — Lectures

This guide documents build signing, GitHub Actions CI, R8/ProGuard hardening, remote HTTP endpoint schemas, Play Policy / Data Safety compliance, and the automated test & Roborazzi verification suite for **Lectures** (`com.lectures.must`).

---

## 1. Release Configuration & Build Identity

Defined in [`app/build.gradle.kts`](../app/build.gradle.kts):

| Setting | Value |
|---|---|
| `applicationId` | `com.lectures.must` |
| `namespace` | `com.lectures` |
| `versionCode` | `5` |
| `versionName` | `1.0.1` |
| `compileSdk` | `36` (minor API level `1`) |
| `minSdk` / `targetSdk` | `26` / `35` |
| Release R8 / Shrink | `isMinifyEnabled = true`, `isShrinkResources = true`, `isCrunchPngs = false` |
| Release ProGuard File | `app/proguard-rules.pro` |

### Signing Configuration (`signingConfigs.release`)
1. Reads `KEYSTORE_PATH` (default `${rootDir}/my-upload-key.jks` only if `KEYSTORE_PATH` is unset locally), `STORE_PASSWORD`, `KEY_PASSWORD`, and `RELEASE_KEY_ALIAS` (documented in [`signing.properties.example`](../signing.properties.example) and [`.env.example`](../.env.example)).
2. GitHub Actions CI does **not** use any committed keystore file: it decodes `RELEASE_KEYSTORE_BASE64` into `$RUNNER_TEMP/release.keystore` (`chmod 600`), exports `KEYSTORE_PATH`, verifies with `apksigner`, and deletes the temp file in an `if: always()` step.
3. Locally (or on fork PRs without secrets), if no keystore exists at `KEYSTORE_PATH`, `signingConfigs.release` falls back to `${rootDir}/debug.keystore` (`androiddebugkey` / `android`).

---

## 2. GitHub Actions CI/CD (`.github/workflows/android-ci.yml`)

Triggered on pushes to `main` and `test`, pull requests to `main`, and manual `workflow_dispatch`.

### Pipeline Steps
1. **SDK & Gradle Setup**: Sets up Temurin JDK 21, installs `platforms;android-36` / `platforms;android-36.1`, generates Gradle wrapper `9.3.1` (not checked into git), and generates an ephemeral `debug.keystore`.
2. **Secrets Injection**:
   * `GOOGLE_SERVICES_JSON_BASE64` → Base64-decodes into `app/google-services.json` if present (otherwise relies on `missingGoogleServicesStrategy = WARN`).
   * `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, `RELEASE_KEY_ALIAS` → decoded purely from GitHub Secrets into an ephemeral `$RUNNER_TEMP/release.keystore` (`chmod 600`, outside the workspace) and validated against the configured alias. Trusted builds fail loudly if any signing secret is missing; only fork PRs fall back to `debug.keystore`.
3. **Compile, Assemble, Verify & Cleanup**:
   * Runs `assembleDebug` and `assembleRelease` (exporting `KEYSTORE_PATH` only when the temp keystore is present).
   * Extracts SHA-1/SHA-256 via `apksigner` and asserts the release APK certificate matches the expected keystore, then deletes `$RUNNER_TEMP/release.keystore` in an `if: always()` step.
4. **Test & Prepackaged DB Integrity**:
   * Runs `./gradlew testDebugUnitTest` (gating step — no `continue-on-error`).
   * Runs `python3 tools/generate_prepopulated_db.py --schemas app/schemas` and `--check`, surfacing SHA-256 drift warnings if `app/src/main/assets/mustime_prepopulated.db` differs from `app/schemas/com.lectures.core.database.AppDatabase/13.json`.
5. **Uploaded Artifacts**: `lectures-debug-apk`, `lectures-release-apk`, `test-report`, `prepopulated-db`, and `room-schemas`.

### 2B. Scheduled Portal Sync Workflow (`.github/workflows/sync-timetable.yml`)
Runs daily at `04:00 UTC` (and manually via `workflow_dispatch` with optional `dry_run`, `skip_teaching_export`, and `allow_shrink` inputs; `skip_teaching_export` defaults to `false`):
1. Runs `python3 -m unittest discover -s tools/tests -v` to verify scraper safeguards before touching assets.
2. Runs `python3 tools/sync_must_portal.py --assets-dir app/src/main/assets` (stdlib-only Python) to inspect `timetable.must.ac.ug` (`index_end_of_semseter.html`, `index_examination_monitoring_team.html`, and `index_teaching.html`), pin HTTPS redirects to the portal origin, strip HTML comments, ignore `#`/missing links, repair outlier header years safely, cross-check exam bounds, and enforce anti-downgrade (`FINAL` never replaced by `DRAFT`/empty).
3. Classifies risk tier (`GREEN` / `YELLOW` / `RED`), regenerates `app/src/main/assets/mustime_prepopulated.db` when timetable assets change, validates `academic_calendar.json` via `validate_calendar_schema()` plus metadata/export integrity (`natural_key` uniqueness and `total_sessions` match), and routes updates automatically or via PR according to risk tier.

### 2C. Official App Release Workflow (`.github/workflows/release.yml`)
Triggered by pushing a semantic version tag matching `vX.Y.Z` (e.g., `v1.0.0`, `v1.2.9`) or manually via `workflow_dispatch` (with `tag`, optional `draft`, and `prerelease` inputs):
1. Validates the tag matches `^v[0-9]+\.[0-9]+\.[0-9]+$` and matches `versionName` in `app/build.gradle.kts` (and `version.json` for non-draft, non-prerelease builds).
2. Requires `GOOGLE_SERVICES_JSON_BASE64` and all 4 release signing secrets (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, `RELEASE_KEY_ALIAS`) — **never** falls back to a debug key.
3. Runs `testDebugUnitTest`, builds the minified signed release APK, verifies its SHA-1 via `apksigner`, deletes `$RUNNER_TEMP/release.keystore` (`if: always()`), and creates/updates the GitHub Release via `gh release` attaching `lectures-vX.Y.Z.apk` and `lectures-vX.Y.Z.apk.sha256` with auto-generated notes plus a verification table.

To cut a release:
```bash
# 1. Bump versionCode + versionName in app/build.gradle.kts and version.json
# 2. Update CHANGELOG.md, commit, and push to main
# 3. Tag and push:
git tag v1.2.0
git push origin v1.2.0
```

---

## 3. Remote HTTP Endpoints & JSON Contracts

### A. App Release Checker (`InAppUpdateManager.kt`)
* **Primary URL**: `https://raw.githubusercontent.com/mugmarp/mylectures-2/main/version.json`
* **Fallback API / Web URL**: `https://api.github.com/repos/mugmarp/mylectures-2/releases/latest` → `https://github.com/mugmarp/mylectures-2/releases/latest`
* **Transport & Security**: Requires strict HTTPS (`isSecureHttpsUrl`), caches responses in memory for 15 minutes (`CACHE_TTL_MS`), and opens release pages via `Intent.ACTION_VIEW` (no APK downloads).

Supported `version.json` fields (top-level or nested under `"app_update"`):
```json
{
  "versionName": "1.1.2",
  "versionCode": 4,
  "releaseNotes": "Updated Semester 1 schedule adjustments.",
  "downloadUrl": "https://github.com/mugmarp/mylectures-2/releases/latest",
  "sha256": null,
  "fileSizeBytes": 0,
  "force_update": false,
  "published_at": "2026-10-15T12:00:00Z"
}
```
*(Snake-case aliases `latest_version_name`, `latest_version_code`, `release_notes`, `download_url`, `file_size_bytes`, and `isMandatory` are also accepted by `parseUpdateJson`.)*

### B. Timetable Metadata, Schedule & Academic Calendar Endpoints (`TimetableSyncWorker.kt`)
* **Metadata URL (`PREF_REMOTE_METADATA_URL`)**: `https://raw.githubusercontent.com/mugmarp/mylectures-2/main/app/src/main/assets/timetable_metadata.json`
* **Schedule Export URL (`PREF_REMOTE_TIMETABLE_URL` or derived from metadata URL)**: `https://raw.githubusercontent.com/mugmarp/mylectures-2/main/app/src/main/assets/timetable_export.json`
* **Academic Calendar URL (`PREF_REMOTE_CALENDAR_URL` or derived from metadata URL)**: `https://raw.githubusercontent.com/mugmarp/mylectures-2/main/app/src/main/assets/academic_calendar.json`
* **Worker Behavior**: Runs every **12 hours** (`TimetableApplication.schedulePeriodicTimetableSync()`), accepts `https://` URLs (plus `http://127.0.0.1|localhost|::1` for local tests), syncs `academic_calendar.json` independently (with Firestore `/timetable/calendar` fallback and `FINAL` exam downgrade protection), checks Firestore `/timetable/metadata` first in default hybrid mode with GitHub metadata fallback, downloads and SHA-256 verifies the single `timetable_export.json` bundle (legacy `/timetable` collection read is opt-in only), validates downloaded entries before overwriting Room, re-arms alarms, and throttles non-mandatory app update notifications to 36 hours.
* **Repository Note**: The remote defaults read directly from `app/src/main/assets/` and `version.json` on `main`, so updating `timetable_metadata.json`, `timetable_export.json`, `academic_calendar.json`, or `version.json` immediately serves both new APK builds and live HTTP sync. Keep `version.json` aligned with `app/build.gradle.kts` before tagging a `vX.Y.Z` release.

---

## 4. Play Policy, Backup Rules & Data Safety Summary

### Permissions & Component Hardening (`AndroidManifest.xml`)
* **Declared Permissions**: `INTERNET`, `ACCESS_NETWORK_STATE`, `SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `VIBRATE`.
* **Excluded Permissions**: No `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_*`, or `REQUEST_INSTALL_PACKAGES`. Document picking uses `ActivityResultContracts.OpenDocument` and copies files into `files/attachments/`, served via a non-exported `FileProvider` (`${applicationId}.fileprovider`).
* **Exported Components**: Only `MainActivity` (launcher) and `BootReceiver` (boot/time/package/exact-alarm broadcasts) are `exported="true"`; alarm/notification receivers and `FileProvider` are `exported="false"`.

### Android Auto Backup & Device Transfer (`backup_rules.xml`, `data_extraction_rules.xml`)
Excludes SQLite write-ahead journals (`mustime_db-wal`, `mustime_db-shm`, `mustime_db-journal`), WorkManager internals (`androidx.work.workdb*`), sync/notification watermarks, analytics preferences (`mustime_analytics.xml`), in-app notifications, update prefs, and armed alarm state (`mustime_armed_alarms.xml`) from both cloud backups and device transfers.

### Play Console Data Safety Reference
| Data Category | Collected / Stored | Purpose | Optional / Controls |
|---|---|---|---|
| **Google Name, Email, Firebase UID** | Only when signed in (`AuthRepository`, `/users/{uid}`) | Multi-device cloud backup & sync | Optional (Guest mode requires no account); removable via Sign Out or **Delete Cloud Backup Data** |
| **Notes, Assignments, Custom Events, Preferences** | Local Room DB + optional `/users/{uid}/...` | Academic schedule organization & backup | Stays device-only unless signed in; JSON export/import & cloud deletion supported |
| **Diagnostics (`/user_telemetry/{installId}`)** | Random `install_id`, programme, device model, Android OS/SDK, feature counters | Stability & usage diagnostics | Opt-out via **Settings → About, Updates & Legal → Share Anonymous Diagnostics** |
| **Anonymous Feedback (`/feedback/{feedbackId}`)** | Separate anonymous `instanceId`, category, message (`<= 4000` chars), programme, device/OS metadata | Bug & timetable correction reports | User-initiated only; zero PII collected |

---

## 5. Automated Testing & Visual Regression Matrix

The test source set under `app/src/test/java/com/lectures/` comprises **44 Kotlin test files (`340` `@Test` cases)** plus **6 Roborazzi visual snapshot tests** under `app/src/test/screenshots/`.

### Verification Commands
```bash
# Run all 44 Robolectric, Room, security, UI & policy suites
gradle :app:testDebugUnitTest

# Verify Roborazzi screenshots against committed PNGs (or update with recordRoborazziDebug)
gradle :app:verifyRoborazziDebug
gradle :app:recordRoborazziDebug

# Verify bundled SQLite asset against Room v13 schema JSON
python3 tools/generate_prepopulated_db.py --schemas app/schemas --check

# Build minified release APK and verify ProGuard/R8 shrinking
gradle :app:assembleRelease
```
*(In environments where `/home/appuser/.m2/.../16-robolectric-13921718-i7` exists, `app/build.gradle.kts` automatically injects `robolectric.dependency.dir` for offline execution.)*

### Test Coverage by Layer
| Area | Test Suites |
|---|---|
| **Security, Sync & Reset** | `Phase1SecurityAndSyncAuditTest`, `Phase2CloudResetAndBackupTest`, `Phase2PerformanceAndSyncTest`, `Phase4SyncDataLossAndAuthFixesTest`, `SyncConflictResolverTest` |
| **Database & Persistence** | `DatabaseMigrationTest`, `Phase2PersistenceAndMigrationTest`, `OnboardingDataStoreTest`, `AttachmentStoreTest`, `SettingsAndErrorHandlingTest` |
| **Alarms, Notifications & Locale** | `AlarmAndNotificationTest`, `ClassAlarmAndNotificationTriggerTest`, `NotificationPermissionPersistenceTest`, `Phase3AlarmAndNotificationTest`, `Phase3PolishAndLocaleTest`, `DayNavigationTest` |
| **Timetable, Rooms, Tasks & Updater** | `TimetableMatcherTest`, `TimetableFilteringAndConflictTest`, `TimetableQuickAddTest`, `TimetableVersionResolverTest`, `FloorIndicatorResolutionTest`, `ProgrammeLocationDefaultsTest`, `TaskDashboardMetricsTest`, `Phase4DomainAndUpdaterTest`, `AppAuditComprehensiveTest` |
| **UI, Adaptive Layouts & Roborazzi** | `DesktopAdaptiveLayoutTest`, `MainScaffoldSettingsNavigationTest`, `NotesAndSettingsFixesTest`, `Phase3SettingsAndNavigationPolishTest`, `Phase5UiAndAdaptiveTabletTest`, `Phase5TelemetrySyncVibrationAndPolishTest`, `Phase6CUiPolishTest`, `SettingsReorganizationAndAdaptiveTest`, `ThemeAndDarkModeTest`, `RoborazziVisualSnapshotTest` |
| **Release Hardening & Play Policy** | `Phase6BuildHardeningAndPlayPolicyTest` |
