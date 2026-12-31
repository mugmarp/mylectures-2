# Academic Calendar, Examination Awareness & CI/CD Automation Plan

**Application:** Lectures (`com.lectures.must`)  
**Reference Memo:** MUST Academic Registrar Memo, Ref `MUST 5/13` (dated 11 December 2026)  
**Verified Portal Snapshot:** 20 December 2026 (`https://timetable.must.ac.ug`)

---

## 1. Problem Statement (Observed Defect on Sunday, Dec 20, 2026)

On **Sunday, December 20, 2026** (8 days after Semester I officially ended on **Saturday, December 12, 2026**), the app displayed:
- Top bar: `Week 17 • Sem 1`
- Hero card: `NEXT UP / Tomorrow at 1... / CVE1104 • Lecture / Civil Engineering Drawing`
- Academic Info sheet: `CVE I 2026/2027`, badge `Active`, `Semester 1 • Week 17`, `Final Timetable • Official Release`

### Verified Root Causes
1. **Two conflicting hardcoded clocks (`TimeUtil.kt` vs `AcademicCalendarEngine.kt`):**
   - `TimetableScreen.kt`, `AcademicProfileSheet.kt`, `AdaptiveNavigationShell.kt`, and `TimetableComponents.kt` called `TimeUtil` directly instead of `AcademicCalendarEngine`.
   - `TimeUtil.kt` hardcoded Aug 24 as Semester I start and returned `"Week $weekNum • Sem 1"` for weeks 1–17, returning `"Academic Recess"` only in June, July, and Aug 1–23.
   - `AcademicCalendarEngine.kt` had guessed dates that did not match MUST's actual calendar or memo `MUST 5/13`:
     - Guessed exams: Dec 14–23, 2026 (actual live exam timetable: **Nov 27 – Dec 12, 2026**).
     - Guessed recess: Dec 24, 2026 – Jan 17, 2027 (memo `MUST 5/13`: **Dec 13, 2026 – Jan 22, 2027**).
     - Guessed Sem II start: Jan 18, 2027 (memo `MUST 5/13`: **Saturday, Jan 23, 2027**).
2. **Only `CalendarScreen` checked `isInstructionalDay`:**
   - `TimetableScreen.kt`, `TimetableSessionMapper.findActualNextUp()`, `AcademicProfileSheet.kt`, `TimetableDesktopWorkspace.kt`, and `VacantRoomsScreen.kt` never checked the active academic phase.
3. **Recurring alarms and daily digests never paused:**
   - `AlarmSyncCoordinator`, `AlarmScheduler`, `ClassAlarmReceiver`, and `DailyReminderReceiver` kept firing and re-arming weekly lectures (`+7 days`) through exams and semester breaks.
4. **Remote HTTP timetable sync URLs returned 404:**
   - `TimetableSyncWorker.kt` polled `https://raw.githubusercontent.com/mugmarp/mylectures-2/main/timetable_metadata.json` and `timetable_export.json`, whereas the actual files live under `app/src/main/assets/`.

---

## 2. Official Dates & Live Portal Findings (Verified Dec 20, 2026)

### A. Official Registrar Memo (`MUST 5/13`, 11 December 2026)
- **End of First Semester (2026/2027):** Saturday, **12 December 2026**
- **Beginning of Next Semester (Semester II, 2026/2027):** Saturday, **23 January 2027**

### B. Live MUST Timetable Portal Pages
| URL | HTTP / Last-Modified | Structure | Role |
|---|---|---|---|
| `https://timetable.must.ac.ug/` | 200 (`09 Nov 2026`) | Root index containing HTML comments (`<!-- ... -->`) disabling old links, duplicate `<body>`, unclosed `<a>`/`<strong>` tags | Portal link discovery (strip comments before parsing; use a tolerant HTML parser) |
| `https://timetable.must.ac.ug/index_teaching.html` | 200 (`21 Oct 2026`), 536 KB | 107 cohort-keyed tables. Heading: `2026/2027 SEMESTER I FINAL TEACHING TIMETABLE` | Teaching lectures source |
| `https://timetable.must.ac.ug/index_end_of_semseter.html` | 200 (`16 Nov 2026`), 785 KB | 104 cohort-keyed tables (includes `CVE I`). Heading: `2026/2027 END OF SEMESTER I FINAL EXAMINATIONS TIMETABLE`. Columns: `Friday,27 November 2026` → `Saturday,12th December 2026 (Closing of SemesterI)` | **Primary exam source & exam date bounds** (note: `semseter` spelling is MUST's real URL) |
| `https://timetable.must.ac.ug/index_examination_monitoring_team.html` | 200 (`16 Nov 2026`), 294 KB | 38 invigilator-keyed tables (e.g. `*****ADONES RUKUNDO*****`), identical exam date headers | Secondary cross-check for exam date bounds & invigilators |
| `https://timetable.must.ac.ug/index_rooms_end_of_semseter.html` | 200 (`16 Nov 2026`), 664 KB | Exam room allocations | Optional future source for exam-period Vacant Rooms |

### C. Scraper Safety & Edge-Case Rules
1. **Strip HTML comments first:** Inactive links are commented out in `index` (e.g., old `index_mba_teaching_timetable.html`).
2. **Guard against missing / `#` / broken links:** Treat missing `<a>`, `href=""`, `href="#"`, `javascript:...`, HTTP 4xx/5xx, empty bodies, or 0 tables as `"NOT_PUBLISHED"` and **never overwrite** valid existing JSON/data.
3. **Final draft selection for exams:** Parse `<h1>`/`<h2>`/`<title>` to distinguish `FINAL` vs `DRAFT N`. Only promote exam timetable data when `FINAL` is detected; never downgrade a `FINAL` schedule back to a draft or empty file.
4. **Outlier year repair (live bug observed!):** Column 14 of *both* `index_end_of_semseter.html` and `index_examination_monitoring_team.html` literally says `Thursday ,10th December 2023` between `9th December 2026` and `11th December 2026`. Date extraction must normalize outlier years to the dominant year across the header row and cross-check against the academic year heading.
5. **Tolerant table dimensions:** Header rows can have 16 `<th>` columns while body rows contain 17 cells (time slot + 16 days); parsers must respect `colspan`/`rowspan` instead of assuming equal row lengths.

---

## 3. Target Architecture: Single Academic Calendar Source of Truth

All calendar/phase decisions flow from **`app/src/main/assets/academic_calendar.json`** (with matching built-in defaults inside `AcademicCalendarEngine` for instant startup and pure-JVM unit tests).

### Key Fields
- `academic_year`, `semester`, `semester_number`
- `semester_start`, `semester_end` (`2026-12-12`), `next_semester_start` (`2027-01-23`), `next_semester_label` (`Semester 2`)
- `exam_start` (`2026-11-27`), `exam_end` (`2026-12-12`), `exam_status` (`FINAL` | `DRAFT` | `NOT_PUBLISHED`), `exam_version_label`
- `memo_ref` (`MUST 5/13`), `last_updated`
- `milestones[]` (id, title, description, date_display, start_date, end_date, phase, is_holiday)

### Phase Behavior Matrix
| Phase | Top Bar & Sidebar | Hero Card (`TimetableScreen`) | `AcademicProfileSheet` Badge | Teaching Lecture Cards | Recurring Lecture Alarms | Tasks / Custom Events / Personal Notes |
|---|---|---|---|---|---|---|
| `TEACHING` / `MID_SEM_TESTS` | `Week X • Sem N` | Live / `NEXT UP` lecture | `Active` | Shown normally | Active | Active |
| `REVISION` | `Revision • Sem N` | Countdown to exams | `Revision` | Paused (banner shown) | Paused | Active |
| `EXAMINATIONS` | `Exams • Sem N` | Exam Period countdown to end of semester | `Exams` | Paused (banner shown) | Paused | Active |
| `RECESS` | `Academic Recess` | Semester Break + countdown to next semester start | `On Break` | Paused (banner shown) | Paused | Active |
| `ORIENTATION` | `Orientation • Sem N` | Countdown to lectures commencing | `Orientation` | Paused until teaching starts | Paused | Active |

*(User-authored notes, assignments, and custom activities are **never** deleted during phase transitions or semester rollover.)*

---

## 4. GitHub Actions CI/CD Alignment & Path Exclusions

### A. Secret Mapping Fixes (`.github/workflows/android-ci.yml` + `app/build.gradle.kts`)
The repository has 5 GitHub Actions secrets configured:
- `GOOGLE_SERVICES_JSON_BASE64` → Base64-decoded into `app/google-services.json` (previously YAML read plain-text `secrets.GOOGLE_SERVICES_JSON`, causing it to be skipped).
- `RELEASE_KEYSTORE_BASE64` → Base64-decoded into `$RUNNER_TEMP/release.keystore` (`chmod 600`, cleaned up via `if: always()`; previously `KEYSTORE_BASE64` / `$GITHUB_WORKSPACE/my-upload-key.jks`).
- `RELEASE_KEYSTORE_PASSWORD` → Passed to Gradle as `STORE_PASSWORD` (and exported as `RELEASE_KEYSTORE_PASSWORD`).
- `RELEASE_KEY_PASSWORD` → Passed to Gradle as `KEY_PASSWORD` (and exported as `RELEASE_KEY_PASSWORD`).
- `RELEASE_KEY_ALIAS` → Passed dynamically to both `android-ci.yml` (`keytool` validation & `apksigner` verification) and `app/build.gradle.kts` (`System.getenv("RELEASE_KEY_ALIAS")`, replacing hardcoded `"upload"`).

### B. `paths-ignore` Rules Added to `.github/workflows/android-ci.yml`
Both `on.push` and `on.pull_request` exclude non-code files so CI minutes are not wasted:
- `docs/**`, `**/*.md`, `CHANGELOG.md`, `LICENSE`
- `.vscode/**`, `.idea/**`, `*.iml`
- `.gitignore`, `.env.example`, `signing.properties.example`, `metadata.json`
- `public/**`, `**/*.png` *(wait — note app drawable PNGs are under `app/src/main/res/**`, so only root/docs images like `public/**` and `docs/**` are excluded, keeping `app/src/**` always tested!)*

---

## 5. Implementation Status

All four parts of this plan are implemented and covered by unit tests:

- **Calendar & UI awareness:** `app/src/main/assets/academic_calendar.json` is the single source of truth for `AcademicCalendarEngine` and `TimeUtil`. `TimetableScreen`, `TimetableDesktopWorkspace`, `AcademicProfileSheet`, and `VacantRoomsScreen` reflect non-instructional phases cleanly without hiding student tasks or personal events.
- **Alarm & digest pausing:** `AlarmSyncCoordinator`, `ClassAlarmReceiver`, and `DailyReminderReceiver` pause recurring lecture alerts during `ORIENTATION`, `REVISION`, `EXAMINATIONS`, and `RECESS`, while keeping assignment, custom event, and personal note reminders active.
- **Remote sync:** `TimetableSyncWorker` and `SyncRepository` use the metadata trigger + verified JSON bundle pattern documented in [TIMETABLE_SYNC_ARCHITECTURE.md](TIMETABLE_SYNC_ARCHITECTURE.md) and sync `academic_calendar.json` independently from `app/src/main/assets/`.
- **Portal automation & CI:** `.github/workflows/sync-timetable.yml`, `.github/workflows/publish-merged-timetable.yml`, `.github/workflows/rollback-timetable.yml`, and `tools/sync_must_portal.py` cover teaching/exam scraping, outlier year repair, Uganda public holiday sync, schema validation, and risk-gated publishing.
- **CI secret alignment:** `.github/workflows/android-ci.yml` and `app/build.gradle.kts` read the configured GitHub Secrets and skip docs/images via `paths-ignore`.
