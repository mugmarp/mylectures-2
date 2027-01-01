# Lectures — App Screenshots

All screens from the current release, grouped by feature area (previous screenshots are preserved in [`screenshots/legacy/`](screenshots/legacy/)).

## Onboarding

| | |
|---|---|
| [![Welcome](screenshots/Lectures_welcome_screen.png)](screenshots/Lectures_welcome_screen.png) | [![Faculty selection](screenshots/choose_facult_screen.png)](screenshots/choose_facult_screen.png) |
| *Welcome screen — app identity, feature overview, Google backup restore, and legal links.* | *Faculty selection — step 1 of 3: search bar and six faculties with programme counts.* |
| [![Programme selection](screenshots/select_program_busines_and_management_science.png)](screenshots/select_program_busines_and_management_science.png) | [![Class group selection](screenshots/BS-ECO-CLASS-GROUP.png)](screenshots/BS-ECO-CLASS-GROUP.png) |
| *Programme selection — step 2: degree programmes within the selected faculty.* | *Class group selection — step 3: year group with live timetable entry counts.* |

## Timetable & Profile

| | |
|---|---|
| [![Timetable](screenshots/BSE_II_timetable%20screen.png)](screenshots/BSE_II_timetable%20screen.png) | [![Timetable recess](screenshots/timetable_recess_screen.png)](screenshots/timetable_recess_screen.png) |
| *Timetable (teaching week) — card-based daily view with a "Next Up" tracker, lecture reminders, and quick note shortcut.* | *Timetable (academic recess) — Semester 2 countdown banner, reference timetable, and quick jump to Academic Calendar.* |
| [![Academic Info](screenshots/academi_profile_sheet.png)](screenshots/academi_profile_sheet.png) | |
| *Academic Info — enrolled programme (BSE II 2026/2027), Kihumuro campus, Semester 1 Week 12, and timetable release status.* | |

## Productivity & Calendar

| | |
|---|---|
| [![Tasks](screenshots/tasks_screen.png)](screenshots/tasks_screen.png) | [![Academic Notes](screenshots/notes_list_screen.png)](screenshots/notes_list_screen.png) |
| *Tasks & deadlines — week progress dashboard, Mon–Sun daily breakdown, search, and priority filters.* | *Academic Notes — search, Note Folders, pinned/course filters, and course-linked study notes.* |
| [![Note editor](screenshots/take_note_screen.png)](screenshots/take_note_screen.png) | [![Academic Calendar](screenshots/academic_calendar_phone.png)](screenshots/academic_calendar_phone.png) |
| *Lecture notes — Markdown editor (mobile `Write`/`Preview`; desktop `Split`/`Write`/`Preview` + docked Inspector) with highlight/callout/table tools, course linking, templates, pre-class reminders, and attachments.* | *Academic Calendar — Month Planner / Milestones toggle, recess shading, today highlight, legend dots, and day agenda.* |

## Vacant Room Finder

| | |
|---|---|
| [![Vacant rooms — Kihumuro FCI](screenshots/room_finder_at_kihumuro.png)](screenshots/room_finder_at_kihumuro.png) | [![Vacant rooms — Kihumuro preview](screenshots/room_finder_kihumuro_schedule_preview.png)](screenshots/room_finder_kihumuro_schedule_preview.png) |
| *Vacant Room Finder — Kihumuro campus, FCI Building selector with 14 rooms and live availability.* | *Vacant Room Finder — Kihumuro campus, FCI Building time-slot preview (Wednesday 10:30) showing free-until windows and occupied classes.* |
| [![Vacant rooms — Town](screenshots/vacant_room_finder_on_town_campus.png)](screenshots/vacant_room_finder_on_town_campus.png) | |
| *Vacant Room Finder — Town campus, Science Block (SCI) time-slot check (Tuesday 10:37) with free & occupied rooms.* | |

## Tablet & Desktop Dual-Pane Views

| | |
|---|---|
| [![Academic Calendar tablet](screenshots/academic_calendar_tablet.png)](screenshots/academic_calendar_tablet.png) | [![Settings tablet](screenshots/settings_tablet.png)](screenshots/settings_tablet.png) |
| *Academic Calendar — tablet dual-pane workspace with NavigationRail, Month Planner, day agenda, and quick schedule FAB.* | *Settings — tablet dual-pane hub with Overview & Profile, Notifications & Alarms, Appearance & Theme, and Data & Cloud Backup.* |

## Adaptive & Desktop Snapshots (Roborazzi)

Automated visual regression baselines in [`app/src/test/screenshots/`](../app/src/test/screenshots/) (`RoborazziVisualSnapshotTest`) cover multi-form-factor views including Settings (`Phone`, `Tablet Dark`, `Desktop Dark 1.5× fontScale`), Welcome (`Phone`), and the Desktop `Split` Note Editor (the 3-pane desktop `VacantRoomsScreen` and `Notes` workspace are candidates for fresh captures once post-fix builds run):

| | |
|---|---|
| [![Welcome phone snapshot](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotPhoneLightWelcome.png)](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotPhoneLightWelcome.png) | [![Settings phone snapshot](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotPhoneLightSettings.png)](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotPhoneLightSettings.png) |
| *Welcome (`360dp`, Light)* | *Settings (`360dp`, Light)* |
| [![Settings tablet snapshot](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotTabletDarkSettings.png)](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotTabletDarkSettings.png) | [![Settings desktop 1.5x font scale](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotDesktopDarkLargeFontScaleSettings.png)](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotDesktopDarkLargeFontScaleSettings.png) |
| *Settings (`674dp`, Dark)* | *Settings (`1280dp`, Dark, `fontScale = 1.5f`)* |
| [![Desktop split note editor](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotDesktopLightNoteEditorSplit.png)](../app/src/test/screenshots/com.lectures.RoborazziVisualSnapshotTest.snapshotDesktopLightNoteEditorSplit.png) | |
| *NoteEditorScreen Desktop Split Workspace (`1280dp`, Light)* | |

