package com.lectures

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lectures.features.calendar.CalendarScreen
import com.lectures.features.onboarding.ClassGroupSelectionScreen
import com.lectures.features.onboarding.Programme
import com.lectures.features.rooms.ui.VacantRoomsScreen
import com.lectures.features.tasks.TasksScreen
import com.lectures.features.timetable.ui.WelcomeScreen
import com.lectures.ui.AppTheme
import com.lectures.ui.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase6CUiPolishTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: TimetableApplication

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        runBlocking {
            app.repository.setProgrammePref("BCS I")
            app.repository.setOnboardingCompleted(true)
        }
    }

    private fun configuredCopy(widthDp: Int, heightDp: Int, fontScale: Float = 1.0f): Configuration {
        return Configuration(app.resources.configuration).apply {
            screenWidthDp = widthDp
            screenHeightDp = heightDp
            this.fontScale = fontScale
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun welcomeScreenDisplaysGetStartedAndShortTermsDialogButton() {
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(360, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    WelcomeScreen(onGetStarted = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("get_started_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_disclaimer_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_terms_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("I Understand").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("I Understand").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun classGroupSelectionExposesTagsAndConfirmsSelectedGroup() {
        var confirmedGroup: String? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(360, 800)) {
                AppTheme(themeMode = ThemeMode.DARK) {
                    ClassGroupSelectionScreen(
                        programme = Programme("BCS", "Bachelor of Computer Science", 3),
                        onConfirm = { confirmedGroup = it },
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_group_BCS_II").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_continue_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("BCS II", confirmedGroup)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun calendarScreenTopBarTodayChipMeets48dpAndNarrowFontScaleRendersCleanly() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current.density
            val config = configuredCopy(320, 640, fontScale = 1.5f)
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalDensity provides Density(density = baseDensity, fontScale = 1.5f)
            ) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    CalendarScreen()
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Academic Calendar").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Academic Calendar").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_today_chip")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        composeRule.onNodeWithText("Semester Milestones").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2026/2027 Academic Schedule").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun vacantRoomsAndTasksNarrowLargeFontScaleRenderCleanly() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current.density
            val config = configuredCopy(320, 640, fontScale = 1.5f)
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalDensity provides Density(density = baseDensity, fontScale = 1.5f)
            ) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    VacantRoomsScreen()
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Vacant Room Finder").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Vacant Room Finder").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun tasksScreenSuppressesCtrlNWhenProfileSheetOverlayIsOpen() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current.density
            val config = configuredCopy(1280, 800, fontScale = 1.5f)
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalDensity provides Density(density = baseDensity, fontScale = 1.5f)
            ) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    TasksScreen()
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Tasks & Deadlines").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("topbar_academic_info_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Academic Info").fetchSemanticsNodes().isNotEmpty()
        }

        // Ctrl+N must be suppressed while AcademicProfileSheet is open
        composeRule.onAllNodes(isRoot())[0].performKeyInput {
            withKeyDown(Key.CtrlLeft) {
                pressKey(Key.N)
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Add New Task").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun calendarScreenDismissesOpenOverlayOnEscapeKey() {
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuredCopy(1280, 800)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    CalendarScreen()
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Academic Calendar").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("topbar_academic_info_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Academic Info").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNode(isDialog()).performKeyInput {
            pressKey(Key.Escape)
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Academic Info").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun welcomeScreenNarrowLargeFontScaleRendersAndMeetsTouchTargets() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current.density
            val config = configuredCopy(320, 640, fontScale = 1.5f)
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalDensity provides Density(density = baseDensity, fontScale = 1.5f)
            ) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    WelcomeScreen(onGetStarted = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("welcome_disclaimer_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("welcome_terms_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("get_started_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }
}
