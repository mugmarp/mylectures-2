package com.lectures

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.database.AppDatabase
import com.lectures.core.sync.SyncRepository
import com.lectures.core.sync.UserSettingsSyncPayload
import com.lectures.core.update.AppUpdateDialog
import com.lectures.core.update.AppUpdateInfo
import com.lectures.features.calendar.CalendarViewModel
import com.lectures.features.timetable.data.ETagStore
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.features.timetable.ui.TimetableViewModel
import com.lectures.ui.AppTheme
import com.lectures.ui.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4SyncDataLossAndAuthFixesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var etagStore: ETagStore

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        app = ApplicationProvider.getApplicationContext()
        context = app.applicationContext
        context.getSharedPreferences("phase4_sync_fixes_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        etagStore = ETagStore(context, "phase4_sync_fixes_prefs")
    }

    @After
    fun tearDown() {
        File(context.filesDir, "attachments").deleteRecursively()
        Dispatchers.resetMain()
        db.close()
    }

    private fun awaitCondition(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            testDispatcher.scheduler.advanceUntilIdle()
            if (predicate()) return
            Thread.sleep(20)
        }
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun userSettingsPayloadMatchesFirestoreRulesAndClampsOversizedFields() {
        val payload = UserSettingsSyncPayload(
            programme = "B".repeat(200),
            themeMode = "DARK_EXTRA_" + "X".repeat(40),
            themeAccent = 2,
            notificationsEnabled = true,
            classAlarmLeadMinutes = 15,
            taskReminderLeadHours = 4,
            alarmVibration = false,
            dailyDigestEnabled = false,
            academicYear = "2026/2027_" + "Y".repeat(40),
            semester = "Semester_1_" + "Z".repeat(40),
            updatedAt = 123456789L
        )

        val map = payload.toMap()
        assertEquals(128, (map["programme"] as String).length)
        assertEquals(32, (map["theme_mode"] as String).length)
        assertEquals(32, (map["academic_year"] as String).length)
        assertEquals(32, (map["semester"] as String).length)
        assertEquals(false, map["daily_digest_enabled"])

        val rulesFile = listOf(File("firestore.rules"), File("../firestore.rules")).first { it.exists() }
        val rulesText = rulesFile.readText()
        val settingsBlock = rulesText.substringAfter("function isValidSettings()").substringBefore("match /{document=**}")

        map.keys.forEach { key ->
            assertTrue("isValidSettings() missing key '$key'", settingsBlock.contains("'$key'"))
        }
        assertTrue(
            "alarm_sound should remain optional in isValidSettings() for backwards compatibility",
            settingsBlock.contains("!('alarm_sound' in d)")
        )
    }

    @Test
    fun quickEditSaveNoteInTimetableAndCalendarPreservesRichNoteMetadata() = runBlocking {
        val repo = TimetableRepository(
            dao = db.timetableDao(),
            eventDao = db.customEventDao(),
            assignmentDao = db.assignmentDao(),
            etagStore = etagStore,
            currentUserIdProvider = { "userA" }
        )
        val entry = TimetableEntry(
            natural_key = "CSC3101|Artificial Intelligence|Monday|09:00|BCS3",
            program_group = "BCS3",
            day = "Monday",
            time_slot = "09:00-11:00",
            start_time = "09:00",
            end_time = "11:00",
            course_code = "CSC3101",
            course_title = "Artificial Intelligence",
            session_type = "Lecture",
            lecturer = "Dr. Ada",
            room = "LT1"
        )

        repo.saveNote(
            naturalKey = entry.naturalKey,
            content = "Initial lecture notes",
            alarmMinutes = 30,
            title = "Search & Heuristics",
            tag = "Exam Focus",
            attachedClass = "CSC3101: Artificial Intelligence · Monday, 09:00 – 11:00",
            attachmentName = "week1.pdf",
            attachmentPath = "attachments/week1.pdf",
            colourTag = "#2563EB",
            isPinned = true
        )

        val timetableVm = TimetableViewModel(
            repository = repo,
            alarmScheduler = null,
            classAlarmScheduler = null,
            appContext = context
        )
        timetableVm.saveNote(entry, "Updated from Timetable sheet", 15)
        awaitCondition {
            runBlocking { db.timetableDao().getNoteDirect(entry.naturalKey)?.content == "Updated from Timetable sheet" }
        }

        val afterTimetable = db.timetableDao().getNoteDirect(entry.naturalKey)!!
        assertEquals("Updated from Timetable sheet", afterTimetable.content)
        assertEquals(15, afterTimetable.alarmMinutes)
        assertEquals("Search & Heuristics", afterTimetable.title)
        assertEquals("Exam Focus", afterTimetable.tag)
        assertEquals("CSC3101: Artificial Intelligence · Monday, 09:00 – 11:00", afterTimetable.attachedClass)
        assertEquals("week1.pdf", afterTimetable.attachmentName)
        assertEquals("attachments/week1.pdf", afterTimetable.attachmentPath)
        assertEquals("#2563EB", afterTimetable.colourTag)
        assertTrue(afterTimetable.isPinned)

        val calendarVm = CalendarViewModel(
            repository = repo,
            classAlarmScheduler = null,
            taskAlarmScheduler = null
        )
        calendarVm.saveNote(entry, "Updated from Calendar sheet", null)
        awaitCondition {
            runBlocking { db.timetableDao().getNoteDirect(entry.naturalKey)?.content == "Updated from Calendar sheet" }
        }

        val afterCalendar = db.timetableDao().getNoteDirect(entry.naturalKey)!!
        assertEquals("Updated from Calendar sheet", afterCalendar.content)
        assertEquals(null, afterCalendar.alarmMinutes)
        assertEquals("Search & Heuristics", afterCalendar.title)
        assertEquals("Exam Focus", afterCalendar.tag)
        assertEquals("week1.pdf", afterCalendar.attachmentName)
        assertEquals("attachments/week1.pdf", afterCalendar.attachmentPath)
        assertEquals("#2563EB", afterCalendar.colourTag)
        assertTrue(afterCalendar.isPinned)
    }

    @Test
    fun importBackupDataPreservesExistingLocalAttachmentsAndTogglePinAdvancesUpdatedAt() = runBlocking {
        val repo = TimetableRepository(
            dao = db.timetableDao(),
            eventDao = db.customEventDao(),
            assignmentDao = db.assignmentDao(),
            etagStore = etagStore,
            currentUserIdProvider = { "userA" }
        )

        val key = "CSC2104|Networks|Wednesday|14:00"
        repo.saveNote(
            naturalKey = key,
            content = "TCP congestion control",
            title = "Networks Week 4",
            attachmentName = "tcp_diagrams.png",
            attachmentPath = "attachments/999_tcp_diagrams.png",
            isPinned = false
        )
        val initialNote = db.timetableDao().getNoteDirect(key)!!

        // Re-import JSON backup (which strips local file paths to null)
        repo.importBackupData(
            notes = listOf(
                LectureNote(
                    naturalKey = key,
                    title = "Networks Week 4 (Restored)",
                    content = "TCP congestion control + AIMD",
                    updatedAt = initialNote.updatedAt + 100L,
                    attachmentName = null,
                    attachmentPath = null,
                    ownerId = null
                )
            ),
            events = emptyList(),
            assignments = emptyList()
        )

        val afterImport = db.timetableDao().getNoteDirect(key)!!
        assertEquals("TCP congestion control + AIMD", afterImport.content)
        assertEquals("tcp_diagrams.png", afterImport.attachmentName)
        assertEquals("attachments/999_tcp_diagrams.png", afterImport.attachmentPath)
        assertEquals("userA", afterImport.ownerId)

        // Pin toggle must advance updatedAt so Cloud Sync merge won't revert the pin change
        db.timetableDao().upsertNote(afterImport.copy(updatedAt = 1_000L, isPinned = false))
        repo.togglePinNote(key)
        val afterPin = db.timetableDao().getNoteDirect(key)!!
        assertTrue(afterPin.isPinned)
        assertTrue("togglePinNote must advance updatedAt", afterPin.updatedAt > 1_000L)
    }

    @Test
    fun purgeUserDataOnSignOutDeletesOrphanedAttachmentFilesOnly() = runBlocking {
        val attachmentsDir = File(context.filesDir, "attachments").apply { mkdirs() }
        val userAFile = File(attachmentsDir, "userA_only.pdf").apply { writeText("a") }
        val userBFile = File(attachmentsDir, "userB_only.pdf").apply { writeText("b") }
        val sharedFile = File(attachmentsDir, "shared.pdf").apply { writeText("shared") }

        db.timetableDao().upsertNotes(
            listOf(
                LectureNote(
                    naturalKey = "NOTE_A_ONLY",
                    content = "A",
                    updatedAt = 1000L,
                    attachmentName = "userA_only.pdf",
                    attachmentPath = "attachments/userA_only.pdf",
                    ownerId = "userA"
                ),
                LectureNote(
                    naturalKey = "NOTE_A_SHARED",
                    content = "A shared",
                    updatedAt = 1000L,
                    attachmentName = "shared.pdf",
                    attachmentPath = "attachments/shared.pdf",
                    ownerId = "userA"
                ),
                LectureNote(
                    naturalKey = "NOTE_B_ONLY",
                    content = "B",
                    updatedAt = 1000L,
                    attachmentName = "userB_only.pdf",
                    attachmentPath = "attachments/userB_only.pdf",
                    ownerId = "userB"
                ),
                LectureNote(
                    naturalKey = "NOTE_B_SHARED",
                    content = "B shared",
                    updatedAt = 1000L,
                    attachmentName = "shared.pdf",
                    attachmentPath = "attachments/shared.pdf",
                    ownerId = "userB"
                )
            )
        )

        val syncRepo = SyncRepository(db = db, firestore = null)
        syncRepo.purgeUserDataOnSignOut("userA", context)

        assertFalse("Orphaned userA attachment file must be deleted on sign-out", userAFile.exists())
        assertTrue("userB's attachment file must remain untouched", userBFile.exists())
        assertTrue("Shared attachment file still referenced by userB must remain untouched", sharedFile.exists())
        assertTrue(db.timetableDao().getAllNotesRawSyncForUser("userA").none { it.ownerId == "userA" })
        assertNotNull(db.timetableDao().getNoteDirect("NOTE_B_ONLY"))
    }

    @Test
    fun mandatoryUpdateDialogCanBeDismissedViaContinueToOfflineWhenOpenFails() {
        var dismissed = false
        val mandatoryUpdateWithInvalidUrl = AppUpdateInfo(
            versionCode = BuildConfig.VERSION_CODE + 100,
            versionName = "99.0.0",
            releaseNotes = "- Critical offline timetable update",
            downloadUrl = "http://insecure.invalid/release",
            isMandatory = true
        )

        composeRule.setContent {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                AppUpdateDialog(
                    updateInfo = mandatoryUpdateWithInvalidUrl,
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithText("View Update Release").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Continue to Offline Timetable").assertIsDisplayed().performClick()
        assertTrue("Mandatory dialog must invoke onDismiss when user continues offline after open failure", dismissed)
    }
}
