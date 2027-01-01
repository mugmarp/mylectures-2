# Database Schema — Lectures

**Application Name**: **Lectures**  
**Author**: **Mark Paul Mugendawala**  
**GitHub**: [@mugmarp](https://github.com/mugmarp) • **Email**: [markpaulmu@gmail.com](mailto:markpaulmu@gmail.com)

This document details the local database architecture implemented using **AndroidX Room** (SQLite) in **Lectures**.

---

## 1. Overview

* **Database Class**: `com.lectures.core.database.AppDatabase`
* **Database File**: `mustime_db` (bootstrapped on first install via `createFromAsset("mustime_prepopulated.db")`)
* **Version**: `13` (`MIGRATION_2_3` through `MIGRATION_12_13`, `exportSchema = true` under `app/schemas/`)
* **Type Converters**: `@TypeConverters(Converters::class)` (JSON serialization for `List<String>` fields)
* **Entities**:
  1. `TimetableEntry` (`timetable`)
  2. `Assignment` (`assignments`)
  3. `CustomEvent` (`custom_events`)
  4. `LectureNote` (`lecture_notes`)
  5. `NoteFolder` (`note_folders`)
  6. `TimetableMetadata` (`timetable_metadata`)

---

## 2. Table Specifications

### A. `timetable` (`TimetableEntry`)
Stores academic lecture sessions, practical labs, and clinical rotations.

**Indices**: `(program_group, start_time)`, `(day, start_time)`, `(course_code)`

| Column | Type | Primary Key | Description |
|---|---|:---:|---|
| `natural_key` | `TEXT` | ✅ | Composite unique key (e.g. `BCS II|BCS2101|Monday|08:00`) |
| `program_group` | `TEXT` | ❌ | Associated academic programme cohort |
| `day` | `TEXT` | ❌ | Day name (`Monday`, `Tuesday`...) |
| `time_slot` | `TEXT` | ❌ | Original time slot string from source data (e.g. `08:00-9:00`) |
| `start_time` | `TEXT` | ❌ | Format `HH:mm` (e.g. `08:00`) |
| `end_time` | `TEXT?` | ❌ | Format `HH:mm` (e.g. `10:00`; nullable, derived from `time_slot` or `start_time + 60m` when null) |
| `course_code` | `TEXT` | ❌ | Course code (e.g. `BCS2101`) |
| `course_title` | `TEXT` | ❌ | Full course title |
| `session_type` | `TEXT?` | ❌ | `Lecture`, `Lab`, `Clinical`, `Practical`, `Association` (nullable) |
| `lecturer` | `TEXT?` | ❌ | Lecturer / Professor name (nullable) |
| `room` | `TEXT?` | ❌ | Classroom / Hall name (e.g. `S211`, `GFL02`; nullable) |
| `shared_with` | `TEXT` | ❌ | JSON-serialized `List<String>` of sharing programme cohorts via `Converters` |
| `floor` | `INTEGER?` | ❌ | Building floor index (0 = Ground, 1 = 1st, 2 = 2nd, 3 = 3rd, 4 = 4th; nullable) |

---

### B. `assignments` (`Assignment`)
Stores student tasks, coursework deadlines, and reminders.

**Indices**: `(completed)`, `(dueDate)`, `(courseCode)`, `(clientUuid)` `UNIQUE`, `(ownerId)`

| Column | Type | Primary Key | Description |
|---|---|:---:|---|
| `id` | `INTEGER` | ✅ (Auto) | Unique local assignment identifier |
| `clientUuid` | `TEXT` | ❌ (Unique) | Stable UUID used for cloud deduplication & sync |
| `title` | `TEXT` | ❌ | Title of task / assignment |
| `courseCode` | `TEXT` | ❌ | Linked course code |
| `dueDate` | `TEXT` | ❌ | Due date string (e.g. `2026-10-14 17:00`) |
| `reminderMinutes` | `INTEGER?` | ❌ | Minutes before deadline for alarm notification (nullable) |
| `priority` | `TEXT` | ❌ | `High`, `Medium`, `Low` (default `Medium`) |
| `notes` | `TEXT` | ❌ | Additional assignment details |
| `completed` | `INTEGER` | ❌ | Boolean flag (0 = false, 1 = true) |
| `updatedAt` | `INTEGER` | ❌ | Unix timestamp in milliseconds |
| `isDeleted` | `INTEGER` | ❌ | Soft-delete tombstone flag for sync (0 = active, 1 = deleted) |
| `ownerId` | `TEXT?` | ❌ | Firebase UID owner or `NULL` in local Guest mode (nullable) |

---

### C. `custom_events` (`CustomEvent`)
Stores personal student activities (e.g. group discussions, gym, library revision).

**Indices**: `(dayOfWeek, startTime)`, `(clientUuid)` `UNIQUE`, `(ownerId)`

| Column | Type | Primary Key | Description |
|---|---|:---:|---|
| `id` | `INTEGER` | ✅ (Auto) | Unique local custom event identifier |
| `clientUuid` | `TEXT` | ❌ (Unique) | Stable UUID used for cloud deduplication & sync |
| `title` | `TEXT` | ❌ | Activity title |
| `dayOfWeek` | `TEXT` | ❌ | Scheduled day of week |
| `startTime` | `TEXT` | ❌ | Format `HH:mm` |
| `endTime` | `TEXT` | ❌ | Format `HH:mm` |
| `location` | `TEXT` | ❌ | Optional venue or library room |
| `notes` | `TEXT` | ❌ | Optional notes |
| `repeatWeekly` | `INTEGER` | ❌ | Weekly recurrence flag (0 = one-off, 1 = weekly) |
| `alarmMinutes` | `INTEGER?` | ❌ | Reminder alert in minutes (nullable) |
| `category` | `TEXT` | ❌ | `Study`, `Lab`, `Sports`, `Club`, `Personal`, `Exam` |
| `colorTag` | `TEXT` | ❌ | Hex accent color (default `#2563EB`) |
| `updatedAt` | `INTEGER` | ❌ | Unix timestamp in milliseconds |
| `isDeleted` | `INTEGER` | ❌ | Soft-delete tombstone flag for sync (0 = active, 1 = deleted) |
| `ownerId` | `TEXT?` | ❌ | Firebase UID owner or `NULL` in local Guest mode (nullable) |

---

### D. `lecture_notes` (`LectureNote`)
Stores rich summaries, linked class notes, attachments, and revision checklists.

**Indices**: `(updatedAt)`, `(isDeleted)`, `(ownerId)`, `(folderId)`

| Column | Type | Primary Key | Description |
|---|---|:---:|---|
| `naturalKey` | `TEXT` | ✅ | Unique key linking to timetable class or standalone UUID |
| `content` | `TEXT` | ❌ | Full Markdown note content |
| `updatedAt` | `INTEGER` | ❌ | Unix timestamp in milliseconds |
| `colourTag` | `TEXT?` | ❌ | Course/note grouping tag (legacy column name; nullable) |
| `alarmMinutes` | `INTEGER?` | ❌ | Pre-class alert minutes (nullable) |
| `title` | `TEXT?` | ❌ | Note title (nullable) |
| `tag` | `TEXT?` | ❌ | Academic tag (e.g. `Lecture`, `Revision`; nullable) |
| `attachedClass` | `TEXT?` | ❌ | Class description string if linked to a session (nullable) |
| `attachmentName` | `TEXT?` | ❌ | Display name of attached file (nullable) |
| `attachmentPath` | `TEXT?` | ❌ | Stable internal path inside `files/attachments/` (nullable) |
| `isPinned` | `INTEGER` | ❌ | Pinned priority flag (0 = false, 1 = true) |
| `isDeleted` | `INTEGER` | ❌ | Soft-delete tombstone flag for sync (0 = active, 1 = deleted) |
| `ownerId` | `TEXT?` | ❌ | Firebase UID owner or `NULL` in local Guest mode (nullable) |
| `folderId` | `TEXT?` | ❌ | Optional parent `note_folders.id` reference (nullable) |

---

### E. `note_folders` (`NoteFolder`)
Stores nested folders used to organize student lecture notes.

**Indices**: `(parentId)`, `(isDeleted)`, `(ownerId)`, `(updatedAt)`

| Column | Type | Primary Key | Description |
|---|---|:---:|---|
| `id` | `TEXT` | ✅ | Unique folder identifier |
| `name` | `TEXT` | ❌ | Display name of the folder |
| `parentId` | `TEXT?` | ❌ | Optional parent folder `id` for nesting (nullable) |
| `colorHex` | `TEXT?` | ❌ | Optional hex accent color (nullable) |
| `sortOrder` | `INTEGER` | ❌ | Manual ordering index (default `0`) |
| `updatedAt` | `INTEGER` | ❌ | Unix timestamp in milliseconds |
| `isDeleted` | `INTEGER` | ❌ | Soft-delete tombstone flag for sync (0 = active, 1 = deleted) |
| `ownerId` | `TEXT?` | ❌ | Firebase UID owner or `NULL` in local Guest mode (nullable) |

---

### F. `timetable_metadata` (`TimetableMetadata`)
Tracks the current timetable release version and sync status.

| Column | Type | Primary Key | Description |
|---|---|:---:|---|
| `id` | `INTEGER` | ✅ | Fixed to `1` (singleton row) |
| `versionLabel` | `TEXT` | ❌ | e.g. `Draft 2`, `Final Timetable` |
| `status` | `TEXT` | ❌ | e.g. `Active Draft`, `Official Final` |
| `isFinal` | `INTEGER` | ❌ | 1 = final release, 0 = draft |
| `draftNumber` | `INTEGER?` | ❌ | `NULL` when final; 1, 2, 3… during drafts |
| `academicYear` | `TEXT` | ❌ | e.g. `2026/2027` |
| `semester` | `TEXT` | ❌ | e.g. `Semester 1` |
| `releaseNotes` | `TEXT?` | ❌ | Optional release notes (nullable) |
| `lastUpdated` | `INTEGER` | ❌ | Unix timestamp in milliseconds |
| `source` | `TEXT` | ❌ | e.g. `MUST Academic Registrar` |
| `totalSessions` | `INTEGER` | ❌ | Total scheduled sessions in this release (default `1304`) |

---

## 3. Un-Prefixed Database Group Mapping

In the raw university export (`timetable_export.json`), several final-year specializations and multi-disciplinary certificates are saved under bare subject titles without programme prefixes or Roman numerals:

| Raw Database `program_group` | Canonical Programme | Track / Specialization | Academic Year |
|---|---|---|:---:|
| `MATHEMATICS` | `BS` | Mathematics | `III` |
| `BIOLOGY` | `BS` | Biological Science | `III` |
| `CHEMISTRY` | `BS` | Chemistry | `III` |
| `PHYSICS` | `BS` | Physics | `III` |
| `ACCOUNTING` | `BBA` | Accounting | `III` |
| `BANKING AND FINANCE` | `BBA` | Banking and Finance | `III` |
| `HUMAN RESOURCE` | `BBA` | Human Resource Management | `III` |
| `MARKETING` | `BBA` | Marketing | `III` |
| `PROCUREMENT` | `BBA` | Procurement & Supply Chain | `III` |
| `SUSTAINABLE RURAL DEVELOPMENT` | `BPCD` | Sustainable Rural Development | `III` |
| `URBAN POLICY` | `BPCD` | Urban Policy | `III` |
| `Biology-Chemistry` | `HEAP` | Biology-Chemistry | `I` |
| `Chemistry- Maths` | `HEAP` | Chemistry-Maths | `I` |
| `Physics-Maths` | `HEAP` | Physics-Maths | `I` |
| `DLT BIOLOGY II` / `DLT-BIOLOGY II` | `DLT` | Biology | `II` |
| `DLT CHEMISTRY II` / `DLT-CHEMISTRY II` | `DLT` | Chemistry | `II` |
| `DLT PHYSICS II` / `DLT-PHYSICS II` | `DLT` | Physics | `II` |

### Specialization SQL Candidate Filtering:
To ensure SQLite fetches candidate rows without losing courses that lack the primary code prefix (e.g. `BS MATHEMATICS III` needing entries with `program_group = 'MATHEMATICS'`), `TimetableDao` executes:

```kotlin
@Query("""
    SELECT * FROM timetable 
    WHERE program_group = :programme 
       OR program_group LIKE '%' || :code || '%' 
       OR shared_with LIKE '%' || :code || '%' 
       OR (:alias IS NOT NULL AND (program_group LIKE '%' || :alias || '%' OR shared_with LIKE '%' || :alias || '%'))
       OR (:specialization IS NOT NULL AND (program_group LIKE '%' || :specialization || '%' OR shared_with LIKE '%' || :specialization || '%'))
    ORDER BY start_time ASC
""")
fun getScheduleCandidates(
    programme: String,
    code: String,
    alias: String?,
    specialization: String? = null
): Flow<List<TimetableEntry>>
```

This guarantees 100% recall from the database, which is subsequently refined by `TimetableMatcher.entryMatchesGroup` and deduplicated in memory.
