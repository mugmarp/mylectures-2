# User Guide — Lectures

**Application Name**: **Lectures**  
**Author**: **Mark Paul Mugendawala**  
**GitHub**: [@mugmarp](https://github.com/mugmarp) • **Email**: [markpaulmu@gmail.com](mailto:markpaulmu@gmail.com)

Welcome to **Lectures**! This user manual walks you through all the academic features on your Android device.

---

> ### ⚠️ Notice of Non-Affiliation
> Lectures is an independently developed academic student companion created by Mark Paul Mugendawala. **Lectures is NOT an official app of, nor is it endorsed by, affiliated with, or sponsored by Mbarara University of Science and Technology (MUST).** Always check official university sources — [timetable.must.ac.ug](https://timetable.must.ac.ug) and the [student portal](https://systems.must.ac.ug) — for schedule announcements, test dates, and room changes.

---

## 1. Getting Started: Setting Up Your Academic Programme

When you first launch Lectures, you will be prompted to select your academic profile:
1. Select your **Faculty** (e.g. *Computing & Informatics*, *Science*, *Medicine*).
2. Choose your **Degree or Diploma Programme** (e.g. *BSc Education (BSc.Ed)*, *BSc Computer Science*, *Higher Education Access Cert.*).
3. Choose your **Academic Class Group**:
   * For standard degrees: pick your year (`I`, `II`, `III`...).
   * For degrees with specialized tracks (such as `BS`, `HEAP`, `DLT`, `BBA`, or `BPCD`):
     * Select your **Year of Study**.
     * Select your **Subject Track / Specialization** (e.g. *Biological*, *Chemistry - Maths*, *Physical*, *Banking & Finance*, *Rural Development*).
4. Tap **Continue to Timetable**. The app immediately loads your full university schedule offline.

> **Tip**: You can switch or preview any programme anytime by tapping the **Academic Info** menu button in the top right corner of Timetable, Calendar, Notes, or Tasks, or reconfigure via **Settings → Overview & Profile**.

---

## 2. Navigating the Timetable & Reading Lecture Cards

* **Happening Now Hero**: Look at the top card on the Timetable screen. If you have an active class, it turns into a live tracker displaying a pulsating `LIVE NOW` badge, elapsed minutes, and a visual progress bar.
* **Switching Days**: Tap any day capsule (`Mon`, `Tue`, `Wed`, `Thu`, `Fri`, `Sat`, `Sun`) to view that day's schedule. Today's date is always highlighted.
* **Reading Lecture Cards**:
  * **Unshared Lectures**: Subtitles display only the course unit code (e.g. `BIO1101`), keeping your view clean and clutter-free.
  * **Shared Lectures**: Subtitles display the course code followed by the other sharing classes (e.g. `DVS2105 · BCS II`).
  * **Association Events**: Events such as `MUCOSA` display without irrelevant class groups.
* **Setting Alarms**: Tap the **Bell** icon on any class card to set a reminder (10m, 15m, or 30m before class). Your phone will notify you with the course title and room number even if the app is closed.
* **Adding Personal Activities or Quick Tasks**: Tap the **Add Activity** button at the bottom right (or **Add Activity or Task** / `Ctrl+N` on desktop) to open the **Quick Add Entry** sheet. Switch between **User Activity** (Timetable Block) and **Academic Task** (Deadline & Alarm), set your category, day, start/end times, and reminder alert, then tap **Add Activity** (or **Add Task**).

---

## 3. Preview Mode: Viewing Other Class Schedules Safely

Need to check when a friend has a lecture or verify a room without disrupting your own alarms? Use **Preview Mode**:
1. Tap the **Academic Info** menu button in the top bar.
2. Tap **Change Programme / Class Group**.
3. Choose the faculty, programme, year, and track you want to inspect.
4. Tap the outlined **Preview <Class>** button (e.g. `Preview BCS II`).
5. A persistent amber banner will confirm you are in preview mode:
   * **Banner**: `Previewing BCS II`
   * **Subtitle**: `Viewing temporarily. Your alarms remain set for <Your Enrolled Programme>.`
6. When done, tap **Exit Preview** on the banner to immediately return to your official schedule.

---

## 4. Writing & Structuring Notes with Obsidian Markdown

Lectures includes a Markdown editor with live syntax highlighting and real-time preview:

1. **Focused Write, Preview & Desktop Split Modes**:
   * On phones, switch between **Write** and **Preview**. On wide tablets and desktops, use **Split** for side-by-side live editing and rendered Markdown preview, alongside a docked Inspector sidebar.
2. **Live Preview Highlighting**:
   * Type Markdown directly into the editor — syntax elements like `# Headers`, `**bold**`, `*italic*`, `~~strike~~`, and `` `code` `` are highlighted in real-time as you write.
3. **Obsidian Callouts & Admonitions**:
   * Add callout alert boxes by typing `> [!NOTE]`, `> [!TIP]`, `> [!IMPORTANT]`, `> [!WARNING]`, or `> [!DANGER]`.
   * Follow with your text on lines starting with `> `.
4. **Markdown Tables**:
   * Write clean tables using standard Markdown pipes:
     ```markdown
     | Course | Room | Day |
     |:-------|:----:|----:|
     | BCS2101| LT 2 | Mon |
     ```
   * Tables format automatically into horizontally scrollable cards with distinct headers.
5. **Math Formulas**:
   * Write inline math with single dollar signs: `$f(x) = \sin(x)$`.
   * Write centered block equations with double dollar signs: `$$E = mc^2$$`.
6. **Text Highlights, WikiLinks & Backlinks**:
   * Highlight key definitions with `==important term==`.
   * Type `[[` to open live autocomplete suggestions for existing notes. Linked notes also show incoming **Backlinks** in the Outline & Links view.
7. **Smart List Auto-Continuation, Find & Shortcuts**:
   * Start a checklist `- [ ] `, bullet `- `, or number `1. ` — pressing **Enter** automatically continues your list on the next line. Press Enter again on an empty line to cleanly clear it.
   * Use **Find in note** (menu on mobile, search icon or `Ctrl+F` on desktop) to step through matches.
   * On keyboards, press `Ctrl+B` (bold), `Ctrl+I` (italic), `Ctrl+K` (insert `[[ ]]` WikiLink), `Ctrl+F` (find in note), `Ctrl+S` (save), `Ctrl+/` (toggle Markdown Guide), and `Esc` (close drawer/back).
8. **Academic Templates & Formatting Toolbar**:
   * Pick structured, emoji-free templates (Cornell Lecture, Lab Log, Assignment Tracker, Exam Revision Sheet, or Quick Scratchpad) from the editor menu or desktop inspector.
   * Open **Syntax Guide** anytime for a quick Markdown reference.
9. **Details, Inline Photos, Attachments & Export**:
   * On mobile, tap the compact metadata pill above the canvas to open **Note Details** (Course, Folder, Category, Attach Class, Pre-Class Alert, Attachments, and Backlinks).
   * Tap the **Outline & Links** icon to jump straight to any heading, wiki-link, or backlink.
   * Attaching a whiteboard photo inserts an inline Markdown image that renders right inside **Preview**.
   * Use the editor menu (`⋮`) to **Share Markdown** (`.md`) or **Export PDF**.

---

## 5. Using the Academic Calendar & Milestones Timeline

1. Tap the **Calendar** tab in the bottom floating dock.
2. **Switching Modes**:
   * **Month Planner**: View the monthly matrix with distinct visual cues — soft cell tints for multi-day university periods (recess, exams, teaching), a top-right square corner marker for single-day university events and public holidays, and up to three bottom dots for Classes, Tasks, and Personal activities.
   * **Milestones**: Browse the academic year as a grouped, collapsible vertical timeline with **All Year / Sem 1 / Sem 2** tabs, category filter chips, a **Show past events** toggle (collapsed by default), **Now** / **Next up** highlights, and expandable event details with **Open in Month Planner**.
3. **Interactive Legend & Filters**:
   * Tap any item in the legend strip below the month grid (`Classes`, `Tasks`, `Personal`, `University`) to toggle filtering for that category, or use the filter chips (`All`, `Classes`, `Events`, `Tasks`, `Personal`).
4. **Compact Day Agenda & Quick Details**:
   * Deadlines appear under **Due on `<Month Day>`** with a quick completion toggle.
   * Tap any class, deadline, or university event row to open a lightweight detail dialog (with quick links to **Edit**, **Complete**, or jump to the **Timetable**).
5. **Scheduling Personal Activities**:
   * On mobile, tap the inline `+` button in the selected day card (avoiding overlap with the bottom dock). On wide desktop layouts, use **Schedule Activity** or `Ctrl+N`.
   * Choose your category, start/end times or duration chips (`+1 hr`, `+1.5 hrs`, `+2 hrs`), and save.
6. **Jump to Today**: Tap the **Today** chip in the top bar from any month to return to the current date.

---

## 6. Tracking Tasks, Deadlines & Weekly Progress

1. Tap the **Tasks** tab in the bottom floating dock.
2. **Weekly Progress Dashboard**:
   * View your total task completion percentage.
   * Completed tasks are highlighted in **emerald green**, while pending tasks follow your selected **theme accent color**.
   * Inspect the daily bar chart from Monday to Sunday to balance your academic workload.
3. **Adding an Assignment**:
   * Tap the **Add Task** button (or press `Ctrl+N` on desktop).
   * Select your **Course Unit** directly from the read-only dropdown containing only your enrolled courses.
   * Enter the task title and choose the category (*Assignment*, *Lab Report*, *Project*, *Exam Prep*, *Reading*).
   * Pick a **Priority** (*High*, *Medium*, *Low*) and tap **Due Date & Time** to set the deadline.
   * Pick reminder lead time (e.g. `1h before`, `2h before`, `1d before`) and tap **Schedule & Save** (or **Save & Reschedule** when editing).
4. Tap the checkmark icon to mark any task complete.

---

## 7. Finding Vacant Campus Rooms

1. Tap the **Free Rooms** button in the Timetable top bar.
2. Filter by **Campus** (*Kihumuro* or *Town*) — the app automatically pre-selects your campus based on your degree.
3. Filter by **Building** or set a **Minimum Study Gap** (e.g. at least 30 minutes free).
4. Tap any room to view its complete hourly schedule, floor number, and which classes occupy it throughout the day.

---

## 8. Backing Up Coursework (Cloud Sync & JSON Export)

1. Open **Settings → Data, Sync & Reset** (or tap **Account** in the tablet/desktop sidebar).
2. Tap **Google Account & Cloud Backup → Sign In with Google**:
   * Authenticate via the Android Credential Manager sheet.
   * Your lecture notes, assignments, custom calendar activities, and preferences sync to your private cloud storage.
3. Tap **Sync Now** inside **Account & Cloud Sync** anytime to synchronize across devices, or **Delete Cloud Backup Data** / **Sign Out** to manage cloud storage.
4. Prefer local file backups? Use **Export Data Backup (JSON)** (`lectures_backup_YYYYMMDD.json`) or **Import Data Backup (JSON)** in **Settings → Data, Sync & Reset** via the Android document picker, or use the guarded reset actions for Notes, Tasks, or Custom Activities.

---

## 9. Appearance, Notifications, Feedback & Updates

* **Appearance & Theme**:
  * Open **Settings → Appearance & Theme** (now the single unified place for styling).
  * Choose **Light**, **Dark**, or **System**, pick from 5 accent colors (*Royal Blue*, *Emerald*, *Violet*, *Amber*, *Ocean Teal*), and preview changes live before returning.
* **Reminders & Notification Delivery**:
  * Open **Settings → Notifications & Alarms** to toggle **Class & Task Reminders**, customize pre-lecture and task lead times, toggle the 7:30 AM Morning Schedule Digest, adjust vibration, or open Android notification channel sound settings.
* **Anonymous Feedback**:
  * Open **Settings → About, Updates & Legal → Anonymous Feedback & Bugs** to report timetable/room discrepancies or suggest features anonymously (offline submissions are queued automatically for retry).
* **Privacy & Diagnostics Toggle**:
  * Open **Settings → About, Updates & Legal → Share Anonymous Diagnostics** to enable or pause pseudonymous app diagnostics at any time.
* **Checking for Releases**:
  * Open **Settings → About, Updates & Legal → Lectures App Releases** to check for newer versions. When an update is ready, tap to open the verified HTTPS GitHub Releases page in your browser.
* **Tablet & Desktop Navigation Shortcuts**:
  * On tablets and Chromebooks, use the leading navigation rail or collapsible sidebar, or press `Ctrl+1`–`Ctrl+4` (Timetable, Calendar, Notes, Tasks), `Ctrl+5` (Vacant Rooms), `Ctrl+6` (Account), `Ctrl+,` (Settings), `Ctrl+N` (quick add on Timetable/Calendar/Tasks), and `Ctrl+F` (search on Tasks).
