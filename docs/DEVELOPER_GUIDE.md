# Developer Guide — Lectures

**Application Name**: **Lectures**  
**Author**: **MUGENDAWALA MARK PAUL**  
**GitHub**: [@mugmarp](https://github.com/mugmarp) • **Email**: [markpaulmu@gmail.com](mailto:markpaulmu@gmail.com)

This guide assists software engineers and contributors in setting up, maintaining, and extending **Lectures**.

---

## 1. Environment Setup

### Required Tools
* **JDK**: OpenJDK 17 or Eclipse Adoptium Temurin 21
* **Android SDK**: Compile SDK 36 (minor 1), Target SDK 35, Min SDK 26 (Android 8.0 Oreo)
* **Gradle**: Gradle 9.x using Kotlin DSL (`.gradle.kts`)
* **IDE**: Android Studio Ladybug (2024.2+) or higher with Jetpack Compose support

### Build & Verification Commands
```bash
# Compile Kotlin check
gradle :app:compileDebugKotlin

# Build debug & minified release APKs
gradle assembleDebug
gradle :app:assembleRelease

# Run full unit + Robolectric + Compose UI test suite (auto-uses local robolectric.dependency.dir if present)
gradle :app:testDebugUnitTest

# Record & verify Roborazzi visual snapshots
gradle :app:recordRoborazziDebug
gradle :app:verifyRoborazziDebug

# Verify prepackaged SQLite asset matches Room v12 schema
python3 tools/generate_prepopulated_db.py --schemas app/schemas --check

# Run code style and Android lint checks
gradle check
```
> Use `gradle` directly (not `./gradlew`).

### Firebase, Signing & CI Configuration
* **Firebase (`app/google-services.json`, `firestore.rules`)**: Builds succeed even without `app/google-services.json` (`missingGoogleServicesStrategy = WARN`), though Firestore sync, Google Sign-In, and App Check require a valid project config. Debug builds attach `DebugAppCheckProviderFactory` via reflection; release builds enforce `PlayIntegrityAppCheckProviderFactory`.
* **Local Release Signing**: Copy `signing.properties.example` to understand required variables (`KEYSTORE_PATH`, `RELEASE_KEY_ALIAS`, `STORE_PASSWORD`, `KEY_PASSWORD`). When absent, local builds automatically fall back to `debug.keystore`.
* **GitHub Actions CI Secrets**: Configure `GOOGLE_SERVICES_JSON_BASE64`, `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, and `RELEASE_KEY_ALIAS` in repository secrets so `.github/workflows/android-ci.yml` and `.github/workflows/release.yml` decode the keystore ephemerally into `$RUNNER_TEMP/release.keystore` (no committed `.jks` file).
* **Official Releases (`vX.Y.Z`)**: Bump `versionCode`/`versionName` in `app/build.gradle.kts` and `version.json`, push to `main`, then push a tag like `v1.2.0` (or dispatch `.github/workflows/release.yml`) to publish `lectures-v1.2.0.apk` and its `.sha256` checksum to GitHub Releases.

---

## 2. Adding a New Academic Programme or Timetable Dataset

Timetable schedules are bundled inside the assets folder:
* Primary prepackaged DB: `app/src/main/assets/mustime_prepopulated.db`
* Source JSON & Metadata: `app/src/main/assets/timetable_export.json` and `app/src/main/assets/timetable_metadata.json`

### JSON Structure (`timetable_export.json`):
```json
[
  {
    "natural_key": "BCS II|BCS 2101|Monday|08:00",
    "program_group": "BCS II",
    "day": "Monday",
    "time_slot": "08:00-10:00",
    "start_time": "08:00",
    "end_time": "10:00",
    "course_code": "BCS 2101",
    "course_title": "Data Structures & Algorithms",
    "session_type": "Lecture",
    "lecturer": "Dr. Sarah Namubiru",
    "room": "LT 2",
    "shared_with": ["BSE II"]
  }
]
```

### Steps to Update:
1. Append or edit JSON entries in `timetable_export.json` using the `program_group` string (plus unique `natural_key`).
2. In `app/src/main/java/com/lectures/features/onboarding/FacultyData.kt`, ensure the faculty, programme name, and years are registered in the `FACULTIES` list.
3. Regenerate and validate the bundled Room prepackaged database so fresh installs receive the updated rows immediately:
   ```bash
   python3 tools/generate_prepopulated_db.py --schemas app/schemas
   python3 tools/generate_prepopulated_db.py --schemas app/schemas --check
   ```
4. On first install, Room copies `mustime_prepopulated.db` via `createFromAsset`. `DataLoader.kt` only parses `timetable_export.json` if `entryCount == 0`, and refreshes remote updates via `ETagStore`.

---

## 3. UI Styling, Material 3 Theming & Adaptive Windows

* **Theme & Window Definitions**: `app/src/main/java/com/lectures/ui/Theme.kt` and `Chrome.kt`
* **Theme & Accent Tokens**:
  * Supports **Light**, **Dark**, and **System** modes with 5 accent palettes (`AccentColorNames`: Royal Blue, Emerald, Violet, Amber, Ocean Teal).
  * Always read colors from `MaterialTheme.colorScheme` or `LocalExtendedColors.current` (e.g., `surfaceCard`, `surfaceElevated`, `borderSubtle`, `textPrimary`, `textMuted`, `successBg`, `warningBg`) rather than hardcoding hex colors in Composables.
* **Adaptive Pane-Aware Layouts**:
  * Observe `val windowInfo = rememberLecturesWindow()` (backed by `LocalLecturesWindow` inside `MainScaffold`'s rail/sidebar shell so screens measure true available pane width after the `228dp` sidebar).
  * Gate desktop/tablet split panes on `windowInfo.isDualPane` / `windowInfo.isWideWorkspace` (`>= 960dp`) instead of reading raw `LocalConfiguration.current.screenWidthDp`.
* **Component Touch Targets & Desktop Ergonomics**:
  * All interactive icons, chips, segmented tabs, and buttons must meet `>= 48dp` minimum interactive bounds (`.minimumInteractiveComponentSize()` or `defaultMinSize(minHeight = 48.dp)`) and apply `.desktopHoverable()` / `.desktopHandCursor()` where appropriate.

---

## 4. Performance Guidelines

When developing new features:
1. **Never use `IntrinsicSize.Min` or `IntrinsicSize.Max` inside `LazyColumn` items**:
   * Use `Box` with `Modifier.matchParentSize` for decorative backgrounds and accent bars to preserve single-pass layout rendering.
2. **Avoid Full-Screen Pointer Gesture Interceptors**:
   * Do not place horizontal drag listeners over root containers holding vertical scrollers.
3. **Always supply stable keys to `items` in Lazy lists**:
   * Example: `items(notes, key = { it.naturalKey }) { ... }`
4. **Wrap expensive calculations in `remember`**:
   * Date formatting, filtering, and regex operations should be memoized with their inputs.
