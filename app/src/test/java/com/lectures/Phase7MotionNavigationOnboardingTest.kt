package com.lectures

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.util.NotificationPermissionHelper
import com.lectures.features.onboarding.ClassGroupSelectionScreen
import com.lectures.features.onboarding.FACULTIES
import com.lectures.features.onboarding.searchAcademicCatalog
import com.lectures.features.rooms.ui.VacantRoomsScreen
import com.lectures.features.timetable.ui.TimetableScreen
import com.lectures.ui.AppTheme
import com.lectures.ui.MainScaffold
import com.lectures.ui.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase7MotionNavigationOnboardingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: TimetableApplication
    private var previousAnimatorScale: Float = 1.0f

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        previousAnimatorScale = Settings.Global.getFloat(
            app.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f
        )
        Settings.Global.putFloat(
            app.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.getSharedPreferences("mustime_notification_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        runBlocking {
            app.repository.setProgrammePref("BCS I")
            app.repository.setOnboardingCompleted(true)
            app.repository.setNotificationsEnabled(true)
        }
    }

    @After
    fun tearDown() {
        Settings.Global.putFloat(
            app.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            previousAnimatorScale
        )
    }

    private fun configuredCopy(widthDp: Int, heightDp: Int): Configuration {
        return Configuration(app.resources.configuration).apply {
            screenWidthDp = widthDp
            screenHeightDp = heightDp
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun reducedMotion_desktopNavigationAndQuickChangeDialogRenderCleanly() {
        Settings.Global.putFloat(
            app.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(1280, 800)) {
                AppTheme(themeMode = ThemeMode.DARK) {
                    MainScaffold()
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("nav_rail_settings").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("nav_rail_settings").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("settings_category_rail").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("settings_category_rail").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_rail_vacant_rooms").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Vacant Room Finder").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Vacant Room Finder").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun reconfigureLaunchedFromSettings_backRestoresSettingsWithoutResettingToTimetable() {
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(360, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                    MainScaffold()
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("topbar_academic_info_btn").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("topbar_academic_info_btn").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("academic_sheet_settings_btn").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("academic_sheet_vacant_rooms_btn").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("academic_sheet_account_btn").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("academic_sheet_settings_btn").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("settings_academic_profile_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("settings_academic_profile_card").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Choose your faculty").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnUiThread {
            backDispatcher?.onBackPressed()
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("settings_academic_profile_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun notesTabSwitch_autoExitsCleanEditorButPromptsOnlyWhenDirty() {
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(1280, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    MainScaffold()
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("nav_notes").fetchSemanticsNodes().isNotEmpty()
        }

        // Open Notes tab and clean editor
        composeRule.onNodeWithTag("nav_notes").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("add_note_fab").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("add_note_fab").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Enter note title or lecture topic...").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Clean editor exits directly on tab switch without dialog
        composeRule.onNodeWithTag("nav_timetable").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("topbar_academic_info_btn").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("confirm_leave_note_editor_button").fetchSemanticsNodes().size)

        // Re-open Notes, enter text so note is dirty, then verify guard dialog
        composeRule.onNodeWithTag("nav_notes").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("add_note_fab").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("add_note_fab").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Enter note title or lecture topic...").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Enter note title or lecture topic...")
            .performTextInput("Unsaved Graph Theory Draft")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_timetable").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("confirm_leave_note_editor_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Leave Note Editor?").assertIsDisplayed()

        // Staying keeps the dirty note intact (title appears in both breadcrumb and editable field)
        composeRule.onNodeWithTag("stay_in_note_editor_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction() and hasText("Unsaved Graph Theory Draft")).assertIsDisplayed()

        // Confirming discard switches cleanly to Timetable
        composeRule.onNodeWithTag("nav_timetable").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("confirm_leave_note_editor_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("confirm_leave_note_editor_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("topbar_academic_info_btn").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun vacantRoomsBack_closesInspectorBeforeCallingOnBack() {
        var exited = false
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(1280, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                    VacantRoomsScreen(onBack = { exited = true })
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("vacant_room_card").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onAllNodesWithTag("vacant_room_card")[0].performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("room_inspector_close_btn").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnUiThread {
            backDispatcher?.onBackPressed()
        }
        composeRule.waitForIdle()

        assertFalse("First Back press should dismiss room inspector rather than exiting VacantRoomsScreen", exited)
        assertEquals(0, composeRule.onAllNodesWithTag("room_inspector_close_btn").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun onboardingOmniSearch_jumpsDirectlyToGroupAndRequiresContinueTap() {
        runBlocking {
            app.repository.setProgrammePref("")
            app.repository.setOnboardingCompleted(false)
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(360, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    MainScaffold()
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("get_started_button").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("welcome_privacy_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("welcome_restore_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        composeRule.onNodeWithTag("get_started_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("onboarding_search_input").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("onboarding_search_input").performTextInput("BCS II")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("onboarding_search_group_BCS_II").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("onboarding_search_group_BCS_II").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("onboarding_group_BCS_II").fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals(0, composeRule.onAllNodesWithTag("onboarding_schedule_preview").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Continue with BCS II").assertIsDisplayed()
        composeRule.onNodeWithText("Tap again to continue").assertIsDisplayed()

        // Confirm via the explicit bottom Continue button (re-tap timing guard is tested deterministically below)
        composeRule.onNodeWithTag("onboarding_continue_button").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("topbar_academic_info_btn").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("BCS II", app.repository.getSavedProgramme())
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun classGroupSelection_reTapAfterGuardConfirmsOnce() {
        val computingFaculty = FACULTIES.first { f -> f.programmes.any { it.code == "BCS" } }
        val bcsProg = computingFaculty.programmes.first { it.code == "BCS" }
        var confirmCount = 0
        var confirmedGroup: String? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(360, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    ClassGroupSelectionScreen(
                        programme = bcsProg,
                        faculty = computingFaculty,
                        initialSelectedGroup = "BCS I",
                        onConfirm = { group ->
                            confirmCount += 1
                            confirmedGroup = group
                        },
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Select a different cohort first; immediate re-tap within 350ms must NOT confirm
        composeRule.onNodeWithTag("onboarding_group_BCS_II").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_group_BCS_II").performClick()
        composeRule.waitForIdle()
        assertEquals("Immediate re-tap inside 350ms guard must be ignored", 0, confirmCount)

        // After advancing past the 350ms guard, deliberate re-tap confirms exactly once
        ShadowSystemClock.advanceBy(Duration.ofMillis(400))
        composeRule.onNodeWithTag("onboarding_group_BCS_II").performClick()
        composeRule.waitForIdle()
        assertEquals("Deliberate re-tap after 350ms should confirm cohort", 1, confirmCount)
        assertEquals("BCS II", confirmedGroup)

        // Both cohort card and Continue button must be disabled after confirm (single-shot guard)
        composeRule.onNodeWithTag("onboarding_group_BCS_II").assertIsNotEnabled()
        composeRule.onNodeWithTag("onboarding_continue_button").assertIsNotEnabled()
        assertEquals("Single-shot guard must keep confirmCount at 1", 1, confirmCount)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun multiTrackGroupSelection_normalizesTrackLabelsAndCatalogSearchMatchesCleanly() {
        val bsMatches = searchAcademicCatalog("chemistry maths")
        assertTrue("Search catalog should match chemistry maths tracks", bsMatches.isNotEmpty())

        val scienceFaculty = FACULTIES.first { it.id == "science" }
        val bsProg = scienceFaculty.programmes.first { it.code == "BS" }

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(360, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    ClassGroupSelectionScreen(
                        programme = bsProg,
                        faculty = scienceFaculty,
                        onConfirm = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("All Years").assertIsDisplayed()
        composeRule.onNodeWithText("Year I").assertIsDisplayed()
        composeRule.onNodeWithText("BS · Biological (Year I)").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun timetableScreen_showsInContextNotificationPrimerWithoutAutoPrompting() {
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.getSharedPreferences("mustime_notification_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(360, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    TimetableScreen(
                        programme = "BCS I",
                        enrolledProgramme = "BCS I",
                        entries = emptyList(),
                        selectedDay = "Monday",
                        onDaySelected = {}
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("timetable_notification_primer_card").fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(
            "Opening Timetable must NOT auto-mark notification permission as prompted",
            NotificationPermissionHelper.hasPromptedNotificationPermission(app)
        )

        composeRule.onNodeWithTag("timetable_dismiss_notifications_btn").performClick()
        composeRule.waitForIdle()

        assertTrue(
            "Dismissing primer card should persist prompted preference",
            NotificationPermissionHelper.hasPromptedNotificationPermission(app)
        )
        assertEquals(0, composeRule.onAllNodesWithTag("timetable_notification_primer_card").fetchSemanticsNodes().size)
    }
}
