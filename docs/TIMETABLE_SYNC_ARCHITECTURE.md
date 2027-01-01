# Timetable Sync Architecture

Reference documentation for **Lectures** timetable ingestion, verification, distribution, source switching, and rollback.

---

## 1. Overview

Timetable updates move from the university portal (`timetable.must.ac.ug`) through an automated GitHub Actions pipeline into a commit-pinned JSON bundle and a lightweight Cloud Firestore trigger document. Installed Android clients observe the trigger for immediate updates, verify the downloaded bundle's SHA-256 digest before parsing, and replace local Room rows inside a single transaction while keeping student notes and alarms intact.

---

## 2. Why the Sync Architecture Changed

Previously, `SyncRepository.startTimetableSync()` attached a live snapshot listener to the full `/timetable` Firestore collection:

- Every fresh install or cleared cache triggered ~1,304 document reads immediately.
- On the Firebase Spark free tier (`mustttdb`), 50,000 reads/day is exhausted at ~38 fresh installs/day.
- Individual document writes during a publish could transiently expose mixed old and new sessions.
- Scheduled CI runs skipped teaching exports by default and had no risk gate or bundle integrity check.

### Current Model: Metadata Trigger + Verified JSON Bundle

| Aspect | Collection Listener (Legacy) | Metadata Trigger + Bundle (`AUTO`) |
|---|---|---|
| Firestore reads per fresh install | ~1,304 reads | 2 reads (`metadata` + `calendar`) |
| Update propagation | Instant | Instant (single-doc listener) |
| App update required | No | No |
| Partial/mixed-state exposure | Possible during multi-doc writes | Prevented (atomic Room transaction) |
| Stale CDN / corrupt download | N/A | Rejected via exact raw-byte `bundle_sha256` |
| Room migration required | N/A | No (`ETagStore` stores fingerprints) |
| User notes and alarms preserved | Yes | Yes (`LectureNote.naturalKey` unchanged) |

---

## 3. Scraper Validation and Risk Classification

Implemented in `tools/sync_must_portal.py` and verified by `tools/tests/test_sync_must_portal.py`.

- **Canonical semantic hash (`content_hash`):** Order-independent SHA-256 (`sha256:<hex>`) computed over sorted timetable entries. Identical scrapes in different row order produce the same hash and exit as no-ops.
- **Bundle integrity hash (`bundle_sha256`):** SHA-256 over the exact UTF-8 bytes written to `timetable_export.json` via `serialize_json_payload()`. Android verifies raw downloaded bytes against `bundle_sha256` before parsing or writing to Room.
- **Release identifier (`release_id`):** `{year}_{semester}_{draftN|final}_{shortHash}` (for example, `2026-2027_semester1_draft2_2000b3e01a`).
- **Placeholder filtering and parse telemetry:** Benign empty markers (`-`, `FREE`, `BREAK`, `LUNCH`, `TBD`, `TBA`, `N/A`, `Vacant`, `No classes`) are ignored. Unparsed meaningful cells (`unparsed_cells` plus up to 10 `unparsed_samples`) and invalid ranges (`end_time <= start_time`) are recorded in the decision report.
- **Monotonic version guards:**
  - Same-term `FINAL → DRAFT` downgrades are blocked.
  - Same-term `Draft N → Draft (N-1)` regressions are blocked.
  - Unnumbered drafts arriving over an active `Draft >= 2` preserve the existing draft number and require review (`YELLOW`).
- **Write deferral on `RED`:** Risk classification executes before asset writes, so `RED` runs do not overwrite local JSON files.
- **Calendar holiday sync and validation:** Missing statutory Uganda public holidays, computed Easter dates, and provisional Eid dates overlapping active semester windows are auto-inserted without overwriting existing entries and routed to `YELLOW` review PRs; `validate_calendar_schema` enforces unique milestone IDs, `teaching_start_date` bounds, valid `category`/`status` values, and `FINAL` exam milestone alignment.

### Risk Tiers (`classify_release_risk`)

| Tier | Criteria | Pipeline Action |
|---|---|---|
| `UNCHANGED` | No semantic calendar or teaching changes | Exit 0 without committing or publishing |
| `GREEN` | Healthy scrape, monotonic version, no cohort additions/removals, `<15%` session churn, zero parse anomalies | Rebuild DB, commit to `main`, verify live bundle SHA-256, publish to Firestore |
| `YELLOW` | Term rollover, unnumbered draft over `Draft >= 2`, added/removed cohort, cohort drop `>20%` (`>=2` sessions), `>=15%` total churn, unparsed cells (`>0` and `<=10%`), invalid time ranges (`>0` and `<=5%`), monitoring cross-check mismatch, exam year mismatch, or outlier date repair | Rebuild DB, update single rolling review PR (`chore/timetable-sync-review`), hold Firestore publish until PR merge |
| `RED` | Calendar schema error, collapsed scrape (`<50%`), empty or duplicate `natural_key`, `FINAL → DRAFT` block, draft regression, unparsed ratio `>10%`, or invalid time-range ratio `>5%` | Block all writes, commits, PRs, and publishes; fail workflow |

---

## 4. Client Sync Architecture

| Component | Responsibility |
|---|---|
| `core/sync/SyncDataModels.kt` | Defines `TimetableSyncSource` (`AUTO`, `GITHUB_ONLY`, `FIRESTORE_COLLECTION`) and the `RemoteTimetableRelease` envelope carrying `release_id`, `content_hash`, `bundle_sha256`, `bundle_url`, and `previous_release_id`. |
| `features/timetable/data/ETagStore.kt` | Persists `last_synced_release_id`, `last_synced_content_hash`, `last_synced_bundle_sha256`, and `timetable_sync_source` in `SharedPreferences` without Room migrations. |
| `core/sync/TimetableSyncWorker.kt` | Serializes release application via `releaseApplyMutex`, fetches metadata/bundles over HTTPS, enforces `bundle_sha256` verification before Room writes, and guards against same-term `FINAL → DRAFT` downgrades. |
| `core/sync/SyncRepository.kt` | Attaches 2 lightweight document listeners (`/timetable/metadata` and `/timetable/calendar`) by default (`useLegacyCollectionListener = false`) and forwards release triggers through `onRemoteTimetableReleasePulled`. |
| `TimetableApplication.kt` | Routes real-time release triggers to `TimetableSyncWorker.applyRemoteReleaseTrigger` and skips Firestore timetable listeners in `GITHUB_ONLY` mode. |
| `features/settings/SettingsViewModel.kt` | Applies the same release comparison, `bundle_url`, `bundle_sha256`, and source-mode rules during manual refresh. |

### Handling Propagation Races

If a client observes a new `/timetable/metadata` trigger before the matching bundle bytes are reachable:

1. `verifyBundleIntegrity()` compares the SHA-256 digest of the downloaded bytes against `bundle_sha256`.
2. On mismatch, the payload is discarded before touching Room, `last_synced_content_hash` remains unchanged, and no notification is posted.
3. The next sync retry fetches the matching bytes, passes verification, and applies atomically.

---

## 5. Switching Data Sources

`TimetableSyncSource` is persisted in `ETagStore` under `timetable_sync_source` (`mustime_settings`).

### `FIRESTORE_TRIGGER_GITHUB_BUNDLE` (`AUTO`, default)
- Reads `/timetable/metadata` and `/timetable/calendar` from Firestore (2 reads, instant push), falling back to GitHub Raw if Firestore is unreachable.
- Downloads the full timetable via a single HTTPS GET from `metadata.bundle_url` (or `DEFAULT_TIMETABLE_EXPORT_URL`).

### `GITHUB_ONLY` (zero Firestore timetable reads)
- Set `etagStore.setTimetableSyncSource(TimetableSyncSource.GITHUB_ONLY)`.
- `TimetableApplication` skips attaching Firestore `/timetable/*` listeners.
- `TimetableSyncWorker` and manual refresh poll `timetable_metadata.json`, `timetable_export.json`, and `academic_calendar.json` directly from GitHub Raw and verify `bundle_sha256`.
- Trade-off: updates arrive on WorkManager's periodic schedule or manual refresh instead of instant push.

### Redirecting Bundle Hosting via `bundle_url` (no app update)
- Upload the exact `timetable_export.json` bytes to another HTTPS host (for example, Firebase Hosting or Cloudflare R2).
- Publish `bundle_url` alongside `bundle_sha256` in `/timetable/metadata`.
- Installed clients fetch from the new host and verify `bundle_sha256` without requiring an APK release.
- `isAllowedSyncUrl` requires HTTPS in production (`http://localhost` and `http://127.0.0.1` are allowed for unit tests only).

### `FIRESTORE_COLLECTION` (legacy fallback)
- Set `etagStore.setTimetableSyncSource(TimetableSyncSource.FIRESTORE_COLLECTION)` to re-enable the full `/timetable` collection listener and `syncRemoteTimetableEntries()`.
- Trade-off: consumes ~1,304 Firestore reads per fresh install.

---

## 6. Publishing Order, Automation, and Rollback

### Workflows

- **`.github/workflows/sync-timetable.yml`:** Runs daily at `04:00 UTC` (`07:00 EAT`) and on manual dispatch (`dry_run`, `skip_teaching_export`, `allow_shrink`). Executes unit tests, runs full scraping with `--decision-file`, routes by `risk_tier`, commits `GREEN` updates with `[skip-firestore-publish]`, opens or updates the rolling `chore/timetable-sync-review` PR for `YELLOW`, and fails without writes on `RED`.
- **`.github/workflows/publish-merged-timetable.yml`:** Runs on push to `main` touching timetable or calendar assets (excluding `[skip-firestore-publish]` commits) so merged review PRs publish automatically using the merge commit's SHA.
- **`.github/workflows/rollback-timetable.yml`:** Manual `workflow_dispatch` workflow accepting an optional `release_id` (blank restores `/timetable_releases/previous`) and `dry_run` (defaults to `true`).

Repository prerequisite for `YELLOW` review PRs: enable **Settings → Actions → General → Workflow permissions → Allow GitHub Actions to create and approve pull requests**.

### Strict Publish Order (`tools/publish_firestore_timetable.py`)

1. Validate local `academic_calendar.json`, `timetable_metadata.json`, and `timetable_export.json` (schema, unique `natural_key`, `total_sessions`, raw `bundle_sha256`).
2. Download the commit-pinned `bundle_url` (`https://raw.githubusercontent.com/mugmarp/mylectures-2/<COMMIT_SHA>/app/src/main/assets/timetable_export.json`) and verify its live bytes match `bundle_sha256` before issuing any Firestore write.
3. Write `/timetable/calendar` first when calendar assets changed.
4. Archive the previous `/timetable/metadata` document to `/timetable_releases/previous` and `/timetable_releases/<old_release_id>`, archive the new snapshot under `/timetable_releases/<new_release_id>`, and write `/timetable/metadata` last.

Pinning `bundle_url` to an immutable `<COMMIT_SHA>` prevents branch-cache staleness and ensures prior releases remain downloadable during rollback.

### Rollback Behavior

- `rollback-timetable.yml` verifies the target snapshot's `bundle_url` SHA-256 before restoring `/timetable/metadata`, bumps `last_updated`, and saves the displaced release into `/timetable_releases/previous` so rollbacks are reversible.
- Rolling back between drafts (e.g., `Draft 3 → Draft 2`) or between final releases (`Final v2 → Final v1`) propagates automatically because client sync checks `content_hash` inequality.
- Rolling back a same-term `FINAL → DRAFT` release emits a warning: Android clients retain a same-term `FINAL → DRAFT` downgrade guard and will refuse to replace an already-synced `FINAL` schedule with a `DRAFT` release.

---

## 7. Metadata Contract

Fields published to `/timetable/metadata` and `app/src/main/assets/timetable_metadata.json` by the CI sync workflow *(note: the currently checked-in bundled `timetable_metadata.json` only carries the base fields `version_label`, `status`, `is_final`, `draft_number`, `academic_year`, `semester`, `release_notes`, `source`, `total_sessions`, and `last_updated` until a sync workflow run writes the full envelope below)*:

```json
{
  "schema_version": 1,
  "release_id": "2026-2027_semester1_draft2_2000b3e01a",
  "version_label": "Draft 2",
  "status": "Draft",
  "is_final": false,
  "draft_number": 2,
  "academic_year": "2026/2027",
  "semester": "Semester 1",
  "release_notes": "2026/2027 Semester I Draft 2 Teaching Timetable",
  "source": "MUST Academic Registrar (timetable.must.ac.ug)",
  "total_sessions": 1304,
  "content_hash": "sha256:<canonical-sorted-entries-sha256>",
  "bundle_sha256": "sha256:<raw-timetable_export.json-bytes-sha256>",
  "bundle_url": "https://raw.githubusercontent.com/mugmarp/mylectures-2/<COMMIT_SHA>/app/src/main/assets/timetable_export.json",
  "previous_release_id": null,
  "last_updated": 1798600000000
}
```

`/timetable/calendar` stores `raw_json` (exact JSON string of `academic_calendar.json`), `academic_year`, and `last_updated`.

---

## 8. Secrets and Access Control

- **GitHub Secret:** `FIREBASE_SERVICE_ACCOUNT_BASE64` (base64-encoded service account JSON for Firebase project `mustttdb`, `(default)` Firestore database). Stored in repository Actions secrets and never logged, echoed, or committed.
- **Least privilege:** The publisher requests only the `https://www.googleapis.com/auth/datastore` OAuth scope. Optionally, replace the Firebase Admin SDK key with a dedicated IAM service account holding only `roles/datastore.user`.
- **Firestore rules:** `/timetable/{entryId}` remains public read-only (`allow read: if true; allow write: if false;`). `/timetable_releases/{docId}` is covered by default-deny rules and accessible only to the service account.
