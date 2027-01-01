# Cold-Start Perfetto Profiling & Optimization Log

This document records the commands, tools, raw Perfetto SQL findings, root-cause breakdown, and code changes applied to reduce cold-start time (`TotalTime` / TTID and early post-launch frame jank) for the release APK (`com.lectures.must`).

> Related doc: [`docs/STARTUP_FREEZE_POSTMORTEM.md`](STARTUP_FREEZE_POSTMORTEM.md) covers the earlier post-launch freeze regression and fixes.

---

## 1. Environment & Tools

- **Target app:** `com.lectures.must/com.lectures.MainActivity` (release APK, non-root stock Android device)
- **Measurement tools:**
  - `adb shell am force-stop` / `adb shell am start -W` (cold-start `TotalTime` / `WaitTime`)
  - `record_android_trace --sideload` (Perfetto `tracebox` sideloaded to `/data/local/tmp/tracebox`)
  - `https://ui.perfetto.dev` (timeline viewer + SQL query engine)
  - `adb logcat -d -s StartupTrace` (app-side elapsed-ms milestones)
- **Categories traced:** `sched am wm gfx view binder_driver`
- **Verification tools:** `gradle assembleDebug` and `gradle :app:testDebugUnitTest` (or `./gradlew` in CI where the wrapper is generated)

---

## 2. Capture Commands & Outcomes

### A. Initial `adb shell perfetto` attempts

```bash
adb shell am force-stop com.lectures.must
adb shell perfetto --background -t 10s -b 64mb \
  -a com.lectures.must \
  -o /data/misc/perfetto-traces/cold_start.pftrace \
  sched freq idle am wm gfx view binder_driver dalvik res memory

adb shell am start -W -n com.lectures.must/com.lectures.MainActivity
sleep 10
adb pull /data/misc/perfetto-traces/cold_start.pftrace .
```

| Attempt | LaunchState | `TotalTime` | `WaitTime` | Output File |
| --- | --- | --- | --- | --- |
| Run 1 (with `monkey`) | COLD | *(not printed by `monkey`)* | — | Pulled |
| Run 2 (`am start -W`) | COLD | `622 ms` | `626 ms` | Pulled |
| Run 3 (`-t 8s`, no `-a`) | COLD | `762 ms` | `766 ms` | `0 bytes` (failed to capture) |

### B. Working Capture (`record_android_trace --sideload`)

```bash
adb shell am force-stop com.lectures.must

python3 record_android_trace --sideload -n -t 6s -b 32mb \
  -o cold_start.pftrace \
  sched am wm gfx view binder_driver &

sleep 2
adb shell am start -W -n com.lectures.must/com.lectures.MainActivity
wait
ls -lh cold_start.pftrace
```

- **Result:** `LaunchState: COLD`, **`TotalTime: 678 ms`**, **`WaitTime: 690 ms`**
- **Trace size:** **`5.7M` (`5,939,350 bytes`)**, `FlushAndDisableTracing(1) done, success=1`
- **Expected non-root log errors (harmless for `sched`/`am`/`wm`/`gfx`/`view`/`binder_driver`):**
  - `traced_perf` compiled-out
  - `synthetic:rss_stat_throttled` (`errno: 22`)
  - `/proc/kallsyms` and `/proc/sys/kernel/kptr_restrict` permission denied
  - `vsock://-1:2010` unsupported
  - `ro.boot.hardware.*` unreadable

> **Measurement caveat:** Perfetto tracing adds CPU/buffer overhead, and single runs jitter ±30–100 ms depending on CPU clocks/thermals and background OS work. Always compare the median of 3 runs **without** Perfetto attached when measuring real user launch speed.

---

## 3. Trace Analysis & Perfetto SQL Queries

### A. Unfiltered slice query (mixed OS + app noise)

```sql
SELECT name, ROUND(dur / 1e6, 2) AS dur_ms,
       ROUND((ts - 37849525800000) / 1e6, 2) AS start_rel_ms
FROM slice
WHERE ts BETWEEN 37849778000000 AND 37850563000000
  AND dur > 5000000
  AND name NOT LIKE 'Choreographer%'
ORDER BY dur DESC LIMIT 25;
```

**Notable non-app / OS findings revealed by the unfiltered query:**
- **`72b0cdf android.intent.action.BOOT_COMPLETED/u0 scheduled` (`331.43 ms` at `t = 256.44 ms`)** — Android was still running post-boot broadcasts during this cold start (added OS CPU contention).
- `animating` / `PerfHint-framerate-d0` / `PerfSession-d0-WindowAnimation` (`423.4 ms` starting at `t = 556.7 ms`) — OS window-open animation after `wmsSync-VRI[MainActivity]#0` completed at `t = 540.4 ms`.
- `animator:iconAppearAmount` / `animator:dot_appear_amount` (`104–121 ms`) — SystemUI/launcher animations.
- `animator` (`292.69 ms` at `t = 955.83 ms`) and `animator:alpha` (`195.35 ms` at `t = 372.42 ms`) — absent from the process-filtered query below, confirming they belonged to SystemUI/WM rather than `com.lectures.must`.

### B. Process-filtered query (`com.lectures.must` only)

```sql
SELECT t.name AS thread, s.name, ROUND(s.dur / 1e6, 2) AS dur_ms,
       ROUND((s.ts - 37849525800000) / 1e6, 2) AS start_rel_ms
FROM slice s
JOIN thread_track tt ON s.track_id = tt.id
JOIN thread t USING (utid)
JOIN process p USING (upid)
WHERE p.name = 'com.lectures.must'
  AND s.ts BETWEEN 37849525800000 AND 37850600000000
  AND s.dur > 5000000
ORDER BY s.dur DESC LIMIT 30;
```

### C. Raw timeline results (`t = 0 ms` at `ActivityThreadMain` = `37849525.80 ms`)

| Phase / Slice | Thread | `start_rel` (ms) | Duration (ms) | Interpretation |
| --- | --- | --- | --- | --- |
| *(Pre-`ActivityThreadMain`)* | OS | — | `~137` | Zygote fork, ART startup, WM launch (`678 - 541`) |
| `ActivityThreadMain` | `m.lectures.must` | `0.00` | `25.87` | Thread/looper setup (`binder transaction`: `16.78 ms` at `8.74 ms`) |
| `bindApplication` | `m.lectures.must` | `26.49` | `115.17` | Framework bind + APK open + app `onCreate()` |
| ↳ `com.lectures.must/base.apk` | `m.lectures.must` | `45.60` | `18.19` | APK/OAT open |
| ↳ `makeApplication` | `m.lectures.must` | `93.91` | `19.49` | `TimetableApplication` init + `onCreate()` |
| `clientTransactionExecuted` | `m.lectures.must` | `155.14` | `96.87` | Activity start + resume |
| ↳ `activityStart` | `m.lectures.must` | `155.19` | `39.09` | Includes `performCreate:com.lectures.MainActivity` (`18.77 ms` at `174.69 ms`) |
| ↳ `earlyPreloadGlContext` | `RenderThread` | `161.88` | `24.20` | Parallel EGL context creation (`18.55 ms`) |
| ↳ `activityResume` | `m.lectures.must` | `199.02` | `52.78` | Framework `setView` / window attach (`MainActivity` has no `onResume()` override) |
| **Frame 1** (`doFrame 8542682`) | `m.lectures.must` | `252.94` | **`288.05`** | **53% of app-side cold start** (`traversal`: `287.79 ms`) |
| ↳ Pre-`measure` gap | `m.lectures.must` | `253.17` | `62.88` | `ViewRootImpl` setup / window relayout |
| ↳ **`measure`** | `m.lectures.must` | `316.05` | **`123.91`** | **#1 single slice** — Compose first composition + measure |
| ↳ `layout` | `m.lectures.must` | `458.82` | `16.42` | Layout pass |
| ↳ `wmsSync-VRI[MainActivity]#0` | `m.lectures.must` | `476.06` | `64.35` | First buffer sync (`draw-VRI` + RenderThread/WM wait) |
| ↳ `draw-VRI[MainActivity]` | `m.lectures.must` | `477.12` | `26.51` | `Record View#draw()` = `25.41 ms` (loading shell/spinner) |
| ↳ `OpsTask::onExecute` | `RenderThread` | `519.53` | `16.97` | GPU flush for Frame 1 |
| **Frame 2** (`doFrame 8542748`) | `m.lectures.must` | `620.60` | **`67.60`** | `animation`: `34.43 ms` + `traversal`: `32.20 ms` |
| **`com.google.android.gms/base.apk`** | **`AsyncTask #1`** | **`645.60`** | **`80.22`** | **Confirmed inside `com.lectures.must`** (Firebase/Play Integrity GMS load) |
| **Frame 3** (`doFrame 8543445`) | `m.lectures.must` | `909.26` | **`127.16`** | `animation`: `46.69 ms` + `traversal`: `80.21 ms` |
| ↳ **`Record View#draw()`** | `m.lectures.must` | `959.80` | **`75.92`** | **3× slower than Frame 1** (`draw-VRI`: `76.68 ms`) |
| **Frame 4** (`doFrame 8543676`) | `m.lectures.must` | `1163.34` | **`46.94`** | `traversal`: `44.36 ms`, `Record View#draw()`: **`43.55 ms`** |

### D. Key Conclusions

1. **Main thread was CPU-bound (predominantly green/Running in Perfetto)**, not stalled on disk I/O.
2. **Not bottlenecks (already fast):**
   - `makeApplication` / `TimetableApplication.onCreate()`: `19.49 ms`
   - `com.lectures.must/base.apk` open: `18.19 ms`
   - `performCreate:com.lectures.MainActivity`: `18.77 ms`
   - `activityResume`: `52.78 ms` (framework attach; app has no `onResume()` work)
3. **Real app-side bottlenecks:**
   - **Frame 1 `measure` (`123.91 ms`)**: Compose first composition ran through heavy nested wrappers and **33 eager animation states** (`12` in bottom dock + `21` in `DayCapsuleStrip`).
   - **Frame 3 `Record View#draw()` (`75.92 ms`) & Frame 4 (`43.55 ms`)**: First render of real timetable cards, hero card, and dynamic colored `.shadow(...)` modifiers on an unprofiled (cold JIT) release APK.
   - **GMS APK load (`80.22 ms` on `AsyncTask #1` at `t = 645.60 ms`)**: `FirebaseApp.initializeApp` / `PlayIntegrityAppCheckProviderFactory` ran immediately on `Dispatchers.IO`, colliding with Frames 2–3.
   - **Missing custom Baseline Profile (`baseline-prof.txt`)**: `androidx.profileinstaller:1.4.0` is transitively bundled, but only library profiles exist—app code is not AOT-compiled on sideloaded installs.

---

## 4. Fixes Implemented

| File | Change | Target Slice |
| --- | --- | --- |
| `app/src/main/java/com/lectures/ui/MainScaffold.kt` | Removed 12 eager dock `animate*AsState` allocations and per-tab `graphicsLayer` scale nodes; lowered dock `tonalElevation`/`shadowElevation` from `6/8.dp` to `4.dp`; removed unused `graphicsLayer`, `snap`, `animateFloatAsState`, and `animateColorAsState` imports. *(Nested `AnimatedContent` wrappers remain in place for navigation transitions.)* | Frame 1 `measure` & draw recording |
| `app/src/main/java/com/lectures/features/timetable/ui/TimetableComponents.kt` | Removed 21 eager `animateColorAsState` allocations and active-day colored `.shadow(...)` modifiers in both `DayCapsuleStrip` overloads; removed unused `animateColorAsState`, `shadow`, `MotionSpec`, and `rememberPrefersReducedMotion` imports. | Frame 1 `measure` & Frame 3 `Record View#draw()` |
| `app/src/main/java/com/lectures/features/timetable/ui/TimelineClassCard.kt` | Removed per-card `.shadow(elevation = 2.dp, ...)` (cards already use crisp `1.dp`/`2.dp` borders + elevated surface fill). | Frame 3/4 `Record View#draw()` |
| `app/src/main/java/com/lectures/features/timetable/ui/TimetableLiveHeroCard.kt` | Replaced light-mode tinted `.shadow(elevation = 8.dp, ...)` with a `1.dp` hairline border and moved `.border(...)` **after** `.background(...)` so both light and dark borders actually draw over the gradient. | Frame 3/4 `Record View#draw()` + modifier-order bug fix |
| `app/src/main/java/com/lectures/features/timetable/ui/TimetableHeroCards.kt` | Replaced light-mode tinted `.shadow(elevation = 8.dp, ...)` with a `1.dp` hairline border and moved `.border(...)` **after** `.background(...)` so both light and dark borders actually draw over the gradient. | Frame 3/4 `Record View#draw()` + modifier-order bug fix |
| `app/src/main/java/com/lectures/TimetableApplication.kt` | Kept non-SQLite/non-GMS setup immediate (`AcademicCalendarEngine`, notification channels). On returning onboarded launches, deferred both `ensureInitialDataLoaded()` (including in `onForegroundEntered()`) and `FirebaseApp.initializeApp` + `FirebaseAppCheck` behind `withTimeoutOrNull(1200L) { firstContentRendered.await() }` + `100L` yield. Added `awaitFirebaseReady()` for user-initiated auth. | Cold DB open race + `80.22 ms` GMS `base.apk` collision |
| `app/src/main/java/com/lectures/features/timetable/ui/TimetableRoute.kt` | Wired `ReportDrawnWhen { !uiState.isLoading }` for true TTFD (`Fully drawn`) reporting and waited two `withFrameNanos` frames after `!uiState.isLoading` before calling `app?.notifyFirstContentRendered()`. | Metrics accuracy + post-draw GMS trigger |
| `app/src/main/java/com/lectures/features/account/AccountScreen.kt` | Called `app?.awaitFirebaseReady()` before `authRepo.signInWithGoogle(context)` so an immediate sign-in tap during launch never misses while Firebase is deferred. | Early sign-in safety |
| `app/src/main/java/com/lectures/features/timetable/ui/TimetableViewModel.kt` | Added `primaryScheduleLoaded` gate (with `500 ms` safety timeout) so `loadSchedule` finishes its initial Room query before `getAllNotes`, `getCustomEvents`, and `getAssignments` begin collecting. | Cold DB open contention / Frame 2–3 recomposition |

*(Note: `StartupTrace` `Log.d` logs were intentionally left active until the follow-up device trace is recorded.)*

---

## 5. Verification Performed

- **Build check:** Debug/release Gradle compilation — **passed**.
- **Unit / Robolectric tests:**
  ```bash
  gradle :app:testDebugUnitTest \
    --tests "com.lectures.Phase4SyncDataLossAndAuthFixesTest" \
    --tests "com.lectures.OnboardingDataStoreTest" \
    --tests "com.lectures.BatchCSecurityAndHardeningTest"
  ```
  Result: **`BUILD SUCCESSFUL`**.
- **Pending device verification:** Actual millisecond impact on `measure`, `Record View#draw()`, `com.google.android.gms/base.apk`, and CPU core placement (`0–5` vs `6–7`) requires a fresh release APK trace on device.

---

## 6. Next-Step Re-test Protocol

1. Rebuild and install the updated release APK, then **wait until the phone finishes `BOOT_COMPLETED`**.
2. Record **clean baseline timings** without Perfetto attached (run 3 times, take the median):
   ```bash
   adb shell am force-stop com.lectures.must
   adb shell am start -W -n com.lectures.must/com.lectures.MainActivity
   ```
3. Check app-side milestones and Android `Fully drawn` timing:
   ```bash
   adb logcat -d -s StartupTrace ActivityTaskManager:I
   ```
4. Re-capture Perfetto with `record_android_trace --sideload` and run the process-filtered query above plus these two scheduling queries (update the `ts` window to your new trace's `ActivityThreadMain` timestamp):
   ```sql
   -- Main thread state (Running vs Sleep vs IO wait)
   SELECT ts.state, ROUND(SUM(ts.dur) / 1e6, 2) AS total_ms
   FROM thread_state ts
   JOIN thread t USING (utid)
   JOIN process p USING (upid)
   WHERE p.name = 'com.lectures.must' AND t.is_main_thread = 1
     AND ts.ts BETWEEN <START_NS> AND <END_NS>
   GROUP BY ts.state ORDER BY total_ms DESC;

   -- CPU core placement (little vs big cores)
   SELECT s.cpu, ROUND(SUM(s.dur) / 1e6, 2) AS running_ms
   FROM sched s
   JOIN thread t USING (utid)
   JOIN process p USING (upid)
   WHERE p.name = 'com.lectures.must' AND t.is_main_thread = 1
     AND s.ts BETWEEN <START_NS> AND <END_NS>
   GROUP BY s.cpu ORDER BY s.cpu;
   ```
5. **Biggest remaining unapplied win:** Generate a custom app **`baseline-prof.txt`** via a Macrobenchmark / Baseline Profile Generator run on a physical device or emulator.
6. Once profiling is finalized, gate or strip `StartupTrace` `Log.d` calls behind `BuildConfig.DEBUG`.
