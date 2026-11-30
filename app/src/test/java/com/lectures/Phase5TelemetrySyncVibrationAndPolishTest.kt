package com.lectures

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.analytics.AnalyticsManager
import com.lectures.core.database.AppDatabase
import com.lectures.core.notification.NotificationHelper
import com.lectures.core.sync.SyncRepository
import com.lectures.core.sync.UserSettingsSyncManager
import com.lectures.core.sync.UserSettingsSyncPayload
import com.lectures.core.util.NotificationPermissionHelper
import com.lectures.features.feedback.AnonymousFeedbackSheet
import com.lectures.features.feedback.FeedbackCategory
import com.lectures.features.feedback.FeedbackManager
import com.lectures.features.settings.DisclaimerDialog
import com.lectures.features.settings.NotificationSettingsView
import com.lectures.features.settings.SettingsUiState
import com.lectures.features.timetable.data.ETagStore
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.ui.AppTheme
import com.lectures.ui.ThemeMode
import com.lectures.ui.contrastOnColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase5TelemetrySyncVibrationAndPolishTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: TimetableApplication
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var etagStore: ETagStore

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app.applicationContext
        context.getSharedPreferences("phase5_audit_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("mustime_analytics", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        etagStore = ETagStore(context, "phase5_audit_prefs")
    }

    @After
    fun tearDown() {
        runBlocking {
            app.etagStore?.setAlarmVibration(true)
        }
        db.close()
    }

    @Test
    fun analyticsOptOutClearsStoredTelemetryAndSuppressesInstallId() {
        val manager = AnalyticsManager(context)
        assertTrue(manager.isTelemetryEnabled())
        val initialId = manager.getInstallId()
        assertTrue(initialId.startsWith("inst_"))

        val prefs = context.getSharedPreferences("mustime_analytics", Context.MODE_PRIVATE)
        assertTrue(prefs.contains("telemetry_install_id"))

        manager.setTelemetryEnabled(false)

        assertFalse(manager.isTelemetryEnabled())
        assertEquals("", manager.getInstallId())
        assertFalse(prefs.contains("telemetry_install_id"))
        assertFalse(prefs.contains("telemetry_first_launch"))
        assertFalse(prefs.contains("telemetry_last_active"))
        assertFalse(prefs.contains("telemetry_launch_count"))
        assertFalse(prefs.contains("telemetry_feature_counts"))
        assertFalse(prefs.contains("telemetry_programme"))

        manager.setTelemetryEnabled(true)
        assertTrue(manager.getInstallId().startsWith("inst_"))
    }

    @Test
    fun feedbackManagerRedactsAppVersionAndDiagnosticsWhenOptedOut() = runBlocking {
        val feedbackManager = FeedbackManager(context, etagStore)
        etagStore.setProgrammePref("BCS II")

        val result = feedbackManager.submitFeedback(
            category = FeedbackCategory.BUG_REPORT,
            message = "Timetable loads reliably offline.",
            includeDiagnostics = false
        )

        assertTrue(result.isSuccess)
        val item = result.getOrThrow()
        assertEquals("Hidden", item.appVersion)
        assertEquals("Hidden", item.androidRelease)
        assertEquals("Hidden", item.deviceModel)
        assertEquals("Omitted", item.enrolledProgramme)
    }

    @Test
    fun anonymousFeedbackSheetRespectsDefaultIncludeDiagnostics() {
        val feedbackManager = FeedbackManager(context, etagStore)
        var defaultEnabled by mutableStateOf(false)

        composeRule.setContent {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                AnonymousFeedbackSheet(
                    feedbackManager = feedbackManager,
                    defaultIncludeDiagnostics = defaultEnabled,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feedback_include_diagnostics_checkbox")
            .performScrollTo()
            .assertIsOff()

        composeRule.runOnUiThread { defaultEnabled = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feedback_include_diagnostics_checkbox")
            .performScrollTo()
            .assertIsOn()
    }

    @Test
    fun syncSettingsSnapshotUpdateAppliesNewerRemoteAndIgnoresStale() = runBlocking {
        val settingsManager = UserSettingsSyncManager(etagStore)
        etagStore.setThemeAccent(1)
        etagStore.setAlarmVibration(true)
        etagStore.setSettingsUpdatedAt(2_000L)

        val syncRepo = SyncRepository(db, firestore = null)
        var pulledCount = 0
        syncRepo.onRemoteSettingsPulled = { pulledCount++ }

        val staleRemote = UserSettingsSyncPayload(
            programme = "BIT I",
            themeMode = "DARK",
            themeAccent = 4,
            notificationsEnabled = false,
            classAlarmLeadMinutes = 15,
            taskReminderLeadHours = 4,
            alarmVibration = false,
            dailyDigestEnabled = false,
            academicYear = "2026/2027",
            semester = "Semester 2",
            updatedAt = 1_000L
        )
        assertFalse(syncRepo.syncSettingsSnapshotUpdate(staleRemote, settingsManager))
        assertEquals(0, pulledCount)
        assertEquals(1, settingsManager.exportCurrentSettings().themeAccent)

        val newerRemote = staleRemote.copy(themeAccent = 3, updatedAt = 5_000L)
        assertTrue(syncRepo.syncSettingsSnapshotUpdate(newerRemote, settingsManager))
        assertEquals(1, pulledCount)

        val updated = settingsManager.exportCurrentSettings()
        assertEquals(3, updated.themeAccent)
        assertFalse(updated.alarmVibration)
        assertFalse(updated.dailyDigestEnabled)
        assertEquals(5_000L, updated.updatedAt)
    }

    @Test
    fun timetableRepositoryAutoPushSkipsGuestAndAttemptsCloudPushWhenSignedIn() = runBlocking {
        val testDispatcher = StandardTestDispatcher()
        val testScope = TestScope(testDispatcher)
        val syncRepo = SyncRepository(db, firestore = null)
        var currentUid: String? = null

        val repo = TimetableRepository(
            dao = db.timetableDao(),
            eventDao = db.customEventDao(),
            assignmentDao = db.assignmentDao(),
            etagStore = etagStore,
            syncRepository = syncRepo,
            currentUserIdProvider = { currentUid },
            settingsAutoPushScope = testScope
        )

        assertNull(repo.pushCurrentSettingsIfSignedIn())

        currentUid = "uid-phase5"
        repo.setThemeAccent(2)
        testScope.testScheduler.advanceUntilIdle()

        val pushResult = repo.pushCurrentSettingsIfSignedIn()
        assertNotNull(pushResult)
        assertTrue(pushResult!!.isFailure)
        assertEquals(2, repo.userSettingsSyncManager.exportCurrentSettings().themeAccent)
    }

    @Test
    fun notificationHelperRoutesToNoVibrateChannelsOnlyWhenVibrationDisabled() = runBlocking {
        val appEtag = app.etagStore ?: etagStore
        appEtag.setAlarmVibration(true)

        assertEquals(
            NotificationHelper.CHANNEL_CLASSES,
            NotificationHelper.resolveAlertChannelId(context, NotificationHelper.CHANNEL_CLASSES)
        )
        assertEquals(
            NotificationHelper.CHANNEL_CLASS_ALARMS,
            NotificationHelper.resolveAlertChannelId(context, NotificationHelper.CHANNEL_CLASS_ALARMS)
        )
        assertEquals(
            NotificationHelper.CHANNEL_ACADEMIC_TASKS,
            NotificationHelper.resolveAlertChannelId(context, NotificationHelper.CHANNEL_ACADEMIC_TASKS)
        )

        appEtag.setAlarmVibration(false)

        val classesNoVib = NotificationHelper.resolveAlertChannelId(context, NotificationHelper.CHANNEL_CLASSES)
        val alarmsNoVib = NotificationHelper.resolveAlertChannelId(context, NotificationHelper.CHANNEL_CLASS_ALARMS)
        val tasksNoVib = NotificationHelper.resolveAlertChannelId(context, NotificationHelper.CHANNEL_ACADEMIC_TASKS)

        assertEquals(NotificationHelper.CHANNEL_CLASSES_NO_VIBRATE, classesNoVib)
        assertEquals(NotificationHelper.CHANNEL_CLASS_ALARMS_NO_VIBRATE, alarmsNoVib)
        assertEquals(NotificationHelper.CHANNEL_ACADEMIC_TASKS_NO_VIBRATE, tasksNoVib)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        listOf(classesNoVib, alarmsNoVib, tasksNoVib).forEach { channelId ->
            val ch = nm.getNotificationChannel(channelId)
            assertNotNull("Expected channel $channelId to be created", ch)
            assertEquals(NotificationManager.IMPORTANCE_HIGH, ch!!.importance)
            assertFalse("Expected vibration disabled on $channelId", ch.shouldVibrate())
        }

        // Verify NotificationPermissionHelper inspects the active resolved channel
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        nm.createNotificationChannel(
            NotificationChannel(alarmsNoVib, "Blocked", NotificationManager.IMPORTANCE_NONE)
        )
        val blocked = NotificationPermissionHelper.getBlockedReminderChannels(context, includeDailyDigest = false)
        assertTrue(blocked.contains(alarmsNoVib))
    }

    @Test
    fun notificationSettingsViewExposesAlertVibrationToggleAlongsideSystemSoundRow() {
        var latestVibration: Boolean? = null

        composeRule.setContent {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                NotificationSettingsView(
                    context = context,
                    uiState = SettingsUiState(
                        notificationsEnabled = true,
                        alarmVibration = false
                    ),
                    isDark = false,
                    areNotificationsAllowed = true,
                    canScheduleExactAlarms = true,
                    blockedChannels = emptyList(),
                    isPermissionBannerDismissed = true,
                    onDismissPermissionBanner = {},
                    onToggleNotifications = {},
                    onSelectClassLeadMinutes = {},
                    onOpenCustomLeadDialog = {},
                    onSelectTaskLeadHours = {},
                    onToggleAlarmVibration = { latestVibration = it },
                    onToggleDailyDigest = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Alert Vibration").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sounds, Vibration & Banners").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_alarm_vibration_switch")
            .performScrollTo()
            .assertIsOff()
            .performClick()

        assertEquals(true, latestVibration)
    }

    @Test
    fun disclaimerDialogAndContrastThresholdReflectPhase5Polish() {
        val boundaryColor = Color(0.48f, 0.48f, 0.48f)
        assertTrue(boundaryColor.luminance() in 0.18f..0.21f)
        assertEquals(Color.White, contrastOnColor(boundaryColor))
        assertEquals(Color.White, contrastOnColor(Color(0xFF0B1120)))
        assertEquals(Color(0xFF0B1120), contrastOnColor(Color(0xFFF8FAFC)))

        composeRule.setContent {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                DisclaimerDialog(onDismiss = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(
            "Timetable data syncs with official timetable releases when online",
            substring = true
        ).performScrollTo().assertIsDisplayed()
    }
}
