# Terms, Regulations & Institutional Disclaimer — Lectures

**Effective Date**: September 30, 2026  
**Application Name**: **Lectures**  
**Author**: **Mark Paul Mugendawala**  
**GitHub**: [@mugmarp](https://github.com/mugmarp)  
**Contact Email**: [markpaulmu@gmail.com](mailto:markpaulmu@gmail.com)

---

## 1. ⚠️ Institutional Non-Affiliation Disclaimer

1.1. **Independent Creation**:  
**Lectures** is an independently conceived, designed, and developed academic companion application created by **Mark Paul Mugendawala** (the "Developer").

1.2. **No Official Affiliation or Endorsement**:  
**Lectures is NOT an official application of, nor is it endorsed by, affiliated with, sponsored by, authorized by, or in any way officially connected to Mbarara University of Science and Technology (MUST) or any other academic university, institution, faculty, department, or administrative entity.**

1.3. **Trademark & Proprietary References**:  
Any reference to "Mbarara University of Science and Technology", "MUST", faculty names, departmental codes, or course titles is used solely for informational, identification, and schedule categorization purposes for students. All trademarks, registered logos, and institutional titles belong to their respective proprietary holders. The use of these names does not imply any sponsorship, endorsement, or partnership by the respective institutions.

1.4. **Informational & Educational Nature**:  
All academic timetable information, course codes, hall venues, and schedules bundled in or rendered by Lectures are provided solely for personal organizational assistance and convenience. Students are strictly advised and required to consult the official university timetable site (timetable.must.ac.ug) and the university's administrative portals for official announcements, room changes, lecture cancellations, and examination timetables.

---

## 2. Regulations & Permitted Use

2.1. **Eligibility & Purpose**:  
Lectures is provided to university students for personal, non-commercial academic schedule tracking, note-taking, and task management.

2.2. **User Conduct**:  
Users agree to use Lectures in compliance with all applicable local, national, and international laws and university regulations. Users agree not to attempt to decompile, reverse-engineer, inject malicious code into, or distribute compromised versions of the software.

---

## 3. Disclaimer of Warranties ("AS IS")

3.1. **No Warranty**:  
To the maximum extent permitted by applicable law, Lectures is provided on an **"AS IS"** and **"AS AVAILABLE"** basis. The Developer (**Mark Paul Mugendawala**) disclaims all warranties of any kind, whether express, statutory, or implied, including but not limited to the implied warranties of merchantability, fitness for a particular purpose, and non-infringement.

3.2. **Schedule & Alarm Reliability**:  
The developer does not guarantee that the application will operate error-free, uninterrupted, or without delays. While every reasonable effort is made to maintain schedule fidelity, the developer assumes no legal liability for:
* Discrepancies between the app's offline timetable and actual university physical lectures.
* Late arrivals or missed lectures, tests, or examinations.
* Device battery optimization settings, OS restrictions, or third-party process killers terminating background alarms scheduled via Android `AlarmManager`.
* Lost notes, data corruption, or hardware failure.

---

## 4. Limitation of Liability

Under no circumstances shall the Developer (**Mark Paul Mugendawala**) be held liable for any direct, indirect, incidental, special, consequential, or punitive damages arising from the use of, or inability to use, this application, even if advised of the possibility of such damages.

---

## 5. Privacy Policy, Essential Telemetry & Data Sovereignty

5.1. **Personal Content Sovereignty & Local Storage**:  
Lectures primarily stores student coursework tasks, lecture notes, custom calendar activities, and alarm preferences directly on the user's Android device using sandboxed AndroidX Room (SQLite) database files. Users retain full ownership and control of their personal coursework data.

5.2. **Essential Service Quality Telemetry & User Opt-Out**:  
To maintain timetable accuracy across academic programmes and monitor device compatibility, Lectures can transmit pseudonymous operational diagnostics when enabled. This telemetry includes:
* A pseudonymous, random installation identifier (UUID) generated at first launch, disconnected from hardware IMEI or device serial numbers;
* Enrolled academic programme code (e.g. `BSE II`, `PHA I`, `BGWH III`) to verify curriculum completeness and detect missing cohort schedules;
* Essential diagnostic metrics (application build version, Android OS version, SDK level, and launch frequency heartbeat);
* Aggregate feature utilization counts (e.g., timetable views, vacant room searches, note creations, task scheduling, and timetable sync checks).

Users can pause diagnostics at any time under **Settings → About, Updates & Legal → Share Anonymous Diagnostics**, which clears local telemetry counters and stops future transmissions.

5.3. **Anonymous Feedback & Privacy Safeguards**:  
* **Anonymous Feedback (`FeedbackManager`)**: Voluntary bug reports and timetable corrections are stored separately in `/feedback/` with a pseudonymous app instance UUID and optional device/programme diagnostics, without attaching a student's name or email. Unsent entries queue locally for retry when offline.
* **Zero PII in Telemetry/Feedback**: Neither diagnostics nor feedback ever collect student registration numbers, phone numbers, precise geolocation, personal note text, or attached media files.
* **No Commercial Data Sharing**: No diagnostics, feedback, or user records are ever monetized, sold, rented, or distributed to third-party advertising networks.

5.4. **Timetable Data & Dynamic Version Synchronization**:  
Academic schedules and venue configurations are bundled with the application and kept up to date via automated or user-initiated version synchronization (reflecting Draft iterations and Final semester publications). Synchronization requests query the configured timetable endpoints / Firestore schedule store to ensure students receive critical venue and lecture time adjustments promptly.

5.5. **Optional Google Sign-In, Cloud Backup & Data Deletion**:  
Students may use the entire app offline in Guest mode with zero account linkage. If a user chooses to sign in with Google via Jetpack Credential Manager, Firebase Authentication links the user's **Google name, email address, and Firebase user ID** solely to back up and synchronize personal lecture notes, coursework tasks, custom events, and app preferences inside owner-scoped Cloud Firestore (`/users/{uid}`). Signing out clears synced personal records from the device and reverts to Guest mode; users may also permanently delete their Cloud Firestore backup (with optional local wipe) directly from **Account & Cloud Sync → Delete Cloud Backup Data**.

---

## 6. Open-Source License & Data Attribution

The source code and documentation for **Lectures** are made available under the **MIT License** (see the repository [`LICENSE`](../LICENSE) file for the full terms).

The MIT License does **not** cover publicly published university timetable, room allocation, or academic calendar datasets (`timetable_export.json`, `academic_calendar.json`, `mustime_prepopulated.db`), which originate from MUST's public portals (`timetable.must.ac.ug`). Third-party libraries, fonts, institutional names, course codes, and trademarks remain the property of their respective owners.

---

## 7. Modifications & Inquiries

The developer reserves the right to modify these Regulations and Terms at any time. Updates will be reflected in application releases and in this repository.

For questions or inquiries regarding these terms, please contact:
* **Developer**: Mark Paul Mugendawala
* **Email**: [markpaulmu@gmail.com](mailto:markpaulmu@gmail.com)
* **GitHub**: [https://github.com/mugmarp](https://github.com/mugmarp)
