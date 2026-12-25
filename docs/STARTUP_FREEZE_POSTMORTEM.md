# Post-Launch Freeze Investigation & Postmortem

**Date:** 2026-12-25  
**Scope:** Cold/warm launch responsiveness after Firestore `/timetable` read rules were enabled (`allow read: if true`) and Step 2 launch-speed changes were applied.  
**Status:** Fixes applied and compiled; awaiting on-device confirmation with `StartupTrace` Logcat timings.

---

## 1. Mistakes Made During Previous "Launch Speed" Optimization

1. **Shifted work into the interactive window with blind timers instead of fixing thread ownership.**
   - `TimetableApplication` used `delay(800L)` (Firestore listeners), `delay(1200L)` (feedback flush, analytics launch write, alarm resync), and `delay(2000L)` (WorkManager DB init).
   - That did **not** eliminate main-thread work or redundant disk writes—it merely moved the spike from splash time into the first 0.8–2.5 seconds **after** the UI appeared, making the app look open but feel frozen right when the user tried to tap.
2. **Assumed Firestore `addSnapshotListener` callbacks were harmless because Room writes used `scope.launch(Dispatchers.IO)`.**
   - Missed that calling `.addSnapshotListener { ... }` without an explicit `Executor` runs the entire callback on Android's **Main Thread**.
   - Missed that enabling `allow read: if true` on `/timetable` turned a previously silent permission-denied listener into a full collection delivery (~1,304 documents) on every launch.
3. **Missed cascading Room → Flow main-thread execution.**
   - `SyncRepository.applyLiveTimetableChanges()` unconditionally called `upsertEntries(toUpsert)` even when entries matched what was already stored locally.
   - `TimetableRepository.getLocalSchedule()` lacked `.flowOn(Dispatchers.IO)`, so `TimetableMatcher.entryMatchesGroup()` and `deduplicateEntries()` ran on `Dispatchers.Main.immediate` on every emission.
4. **Did not verify splash overlay removal on animation cancellation.**
   - `MainActivity` relied solely on `ViewPropertyAnimator.withEndAction { splashScreenView.remove() }`, which Android skips if the animation is canceled during a startup pause or configuration change.
5. **Over-relied on static assumptions without adding startup timing instrumentation.**
   - Without `StartupTrace` elapsed-time logs (and with no emulator/ADB in the build environment), there was no concrete Logcat timeline to verify where launch time actually went.

---

## 2. Root Causes Identified & Fixes Applied

| Issue | Location | Fix Applied |
| :--- | :--- | :--- |
| All 7 Firestore `addSnapshotListener` callbacks executed on the Main Thread | `app/src/main/java/com/lectures/core/sync/SyncRepository.kt` | Added a single-threaded, daemon, `NORM_PRIORITY - 1` `snapshotExecutor` (`lectures-firestore-sync`) and passed it to all 7 `addSnapshotListener(snapshotExecutor)` calls (`timetable`, `metadata`, `calendar`, `notes`, `events`, `assignments`, `settings`). |
| Unconditional `upsertEntries()` invalidated Room and re-emitted the timetable Flow every launch | `app/src/main/java/com/lectures/core/sync/SyncRepository.kt` | Diffed incoming entries against existing rows inside the transaction using a single batch `getAllEntriesSync()` lookup; skipped `upsertEntries` when rows are identical, and reused the map for removal existence checks. |
| `TimetableMatcher` filtering and deduplication ran on Main Thread | `app/src/main/java/com/lectures/features/timetable/data/TimetableRepository.kt` | Added `.flowOn(Dispatchers.IO)` to `getLocalSchedule()`. |
| `UniversityDirectory.resolveLevel()` linearly scanned `ALL_ROOMS` and compiled up to 10 uncached `Regex`es per doc | `app/src/main/java/com/lectures/features/rooms/RoomDirectory.kt` | Hoisted all 10 fallback `Regex` instances and added a thread-safe `ConcurrentHashMap<String, Int>` memoization cache (`LEVEL_MISS_SENTINEL = -1` for misses). *(Note: `RoomDirectory.kt` is generated from `rooms_resolved.json`; preserve this cache/regex block on future regeneration.)* |
| Splash overlay could stay stuck if exit animation was canceled | `app/src/main/java/com/lectures/MainActivity.kt` | Replaced `withEndAction` with an idempotent `AtomicBoolean` + `AnimatorListenerAdapter` (`onAnimationEnd` & `onAnimationCancel`) plus a 300ms `postDelayed` fallback runnable (cleaned up on removal). |
| Per-class `SharedPreferences.apply()` full `StringSet` copies during bulk alarm arming | `app/src/main/java/com/lectures/core/alarm/AlarmScheduler.kt` | Added `trackImmediately` parameter and `trackClassKeysBatch()` so `scheduleAllEnrolledClassAlarms()` writes `KEY_ARMED_CLASS_KEYS` with a single `.apply()`. |
| No timing visibility on physical devices | `TimetableApplication.kt`, `MainActivity.kt`, `SyncRepository.kt` | Added lightweight `StartupTrace` `Log.d` entries with elapsed milliseconds and pushed WorkManager DB init to `delay(4000L)`. |

---

## 3. Checked & Ruled Out
- Day-swipe `pointerInput` in `TimetableScreen.kt` (`awaitFirstDown(requireUnconsumed = false)` only consumes after horizontal slop).
- Explicit main-thread blocking (`runBlocking`, `Thread.sleep`, `allowMainThreadQueries` — none found in `app/src/main/java/com/lectures/`).
- Theme transition loop (`AppTheme` initializes settled at `1f`), `ClockPulse` (15s interval), and `uiMode` recreate loop (`configChanges` already includes `uiMode`).
- `AlarmSyncCoordinator.resyncAll()` IPC execution (`TimetableViewModel.kt:148` already runs it inside `withContext(Dispatchers.IO)`).

---

## 4. Known Deferred Item & On-Device Verification
- **Deferred (not changed in this fix):** `TimetableDao.getScheduleCandidates()` still uses leading-wildcard `LIKE '%' || :code || '%'` (defeats index; fine on ~1,304 rows once off the main thread via `.flowOn(Dispatchers.IO)`, only worth refactoring if profiling shows slow SQLite reads).
- **How to verify on device:** Filter Logcat by `StartupTrace` during a cold launch to confirm exact timings for `MainActivity.onCreate`, `splash removed`, `firebaseReady`, `initialDataReady`, `timetable snapshot parsed ... on lectures-firestore-sync`, `timetable diff applied changed=0/...`, `foreground housekeeping`, and `workManager scheduled`.
