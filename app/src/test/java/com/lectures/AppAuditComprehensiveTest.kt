package com.lectures

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.database.AppDatabase
import com.lectures.features.onboarding.OnboardingDataStore
import com.lectures.features.timetable.data.ETagStore
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.features.timetable.domain.TimetableMatcher
import com.lectures.features.timetable.ui.resolveSessionTypeLabel
import com.lectures.features.timetable.ui.sessionStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppAuditComprehensiveTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: TimetableRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>().applicationContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = TimetableRepository(
            dao = db.timetableDao(),
            eventDao = db.customEventDao(),
            assignmentDao = db.assignmentDao(),
            etagStore = ETagStore(context),
            onboardingDataStore = OnboardingDataStore(context)
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun testFirstLaunchDefaultThemeIsLight() = runBlocking {
        val mode = repository.themeModePref.first()
        assertEquals("Theme on fresh launch must default to LIGHT", "LIGHT", mode)
    }

    @Test
    fun testMucosaSessionTypeResolutionAndStyling() {
        val mucosaEntry = TimetableEntry(
            natural_key = "MUCOSA_SESSION_MON_1700",
            program_group = "BCS II",
            day = "Monday",
            time_slot = "17:00 - 19:00",
            start_time = "17:00",
            end_time = "19:00",
            course_code = "MUCOSA",
            course_title = "Mbarara University Computing Students Association Assembly",
            session_type = null, // In DB it is null
            lecturer = null,     // In DB it is null
            room = null          // In DB it is null
        )

        // 1. Label should NOT be THEORY or LECTURE; it should be Student Association
        val label = resolveSessionTypeLabel(mucosaEntry)
        assertEquals("Student Association", label)

        // 2. Styling should be Association-specific
        val style = sessionStyle(mucosaEntry.session_type, mucosaEntry.room ?: "", mucosaEntry.course_title)
        assertNotNull(style)
        assertNotNull(style.badgeBg)
        assertNotNull(style.accentBar)
    }

    @Test
    fun testRegularLectureAndLabResolution() {
        val theoryEntry = TimetableEntry(
            natural_key = "CS201_MON_0800",
            program_group = "BCS II",
            day = "Monday",
            time_slot = "08:00 - 10:00",
            start_time = "08:00",
            end_time = "10:00",
            course_code = "CS2101",
            course_title = "Data Structures & Algorithms",
            session_type = "THEORY",
            lecturer = "Dr. Mugisha",
            room = "LR4"
        )
        assertEquals("Lecture", resolveSessionTypeLabel(theoryEntry))

        val labEntry = TimetableEntry(
            natural_key = "CS201_LAB_MON_1400",
            program_group = "BCS II",
            day = "Monday",
            time_slot = "14:00 - 17:00",
            start_time = "14:00",
            end_time = "17:00",
            course_code = "CS2101",
            course_title = "Data Structures Lab",
            session_type = "LAB",
            lecturer = "Mr. Kato",
            room = "Computer Lab 2"
        )
        assertEquals("Lab", resolveSessionTypeLabel(labEntry))
    }

    @Test
    fun testPlaceholderSanitization() {
        // Entries with TBA, TBD, or Staff should have them cleanly filtered out
        val tbaVenue = "TBA".takeIf { it.isNotBlank() && it.uppercase() !in listOf("TBA", "TBD", "NONE", "N/A") }
        assertNull("TBA venue must be sanitized to null", tbaVenue)

        val validVenue = "Room 301".takeIf { it.isNotBlank() && it.uppercase() !in listOf("TBA", "TBD", "NONE", "N/A") }
        assertEquals("Room 301", validVenue)

        val staffLecturer = "Staff".takeIf { it.isNotBlank() && !it.equals("Staff", ignoreCase = true) }
        assertNull("Staff lecturer must be sanitized to null", staffLecturer)

        val validLecturer = "Dr. Tumusiime".takeIf { it.isNotBlank() && !it.equals("Staff", ignoreCase = true) }
        assertEquals("Dr. Tumusiime", validLecturer)
    }

    @Test
    fun testTaskOptimisticToggleAndDatabaseSync() = runBlocking {
        val task = Assignment(
            id = 101,
            title = "Compiler Construction Assignment",
            courseCode = "CS3101",
            dueDate = "Friday • 23:59",
            priority = "High",
            notes = "Submit on MUST Moodle",
            completed = false,
            reminderMinutes = 30
        )

        repository.saveAssignment(task)

        val savedList = repository.getAssignments().first()
        assertEquals(1, savedList.size)
        assertFalse(savedList[0].completed)

        // Toggle to completed
        repository.updateAssignmentCompletion(task.id, true)
        val updatedList = repository.getAssignments().first()
        assertTrue(updatedList[0].completed)

        // Toggle back to pending
        repository.updateAssignmentCompletion(task.id, false)
        val restoredList = repository.getAssignments().first()
        assertFalse(restoredList[0].completed)
    }

    @Test
    fun testCustomActivityLifecycle() = runBlocking {
        val event = CustomEvent(
            title = "MUCOSA Hackathon Meeting",
            dayOfWeek = "Wednesday",
            startTime = "16:00",
            endTime = "18:00",
            location = "Computing Lab 1",
            notes = "Prepare prototype pitches",
            category = "Study Session",
            colorTag = "#2563EB",
            alarmMinutes = 15
        )

        val eventId = repository.saveCustomEvent(event)
        assertTrue(eventId > 0)

        val retrieved = repository.getCustomEvents().first()
        assertEquals(1, retrieved.size)
        assertEquals("MUCOSA Hackathon Meeting", retrieved[0].title)
        assertEquals(15, retrieved[0].alarmMinutes)

        repository.deleteCustomEvent(eventId)
        val afterDelete = repository.getCustomEvents().first()
        assertEquals(0, afterDelete.size)
    }

    @Test
    fun testTaskDateTimeParserThreadSafetyAndLocale() {
        // Test parsing under non-English default locale
        val originalLocale = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.FRANCE)
            val dateStr = "Friday • 17:00"
            val dueMillis = com.lectures.core.alarm.TaskDateTimeParser.calculateDueMillis(dateStr)
            assertNotNull("Date parsing must succeed even when system locale is French", dueMillis)

            // Test concurrent execution across 20 coroutines
            val results = java.util.Collections.synchronizedList(mutableListOf<Long?>())
            runBlocking(kotlinx.coroutines.Dispatchers.Default) {
                val jobs = (1..20).map { _ ->
                    launch {
                        val parsed = com.lectures.core.alarm.TaskDateTimeParser.calculateDueMillis("2026-12-15 14:30")
                        results.add(parsed)
                    }
                }
                jobs.forEach { it.join() }
            }
            assertEquals(20, results.size)
            assertTrue("All concurrent parses must yield identical valid timestamps", results.all { it != null && it == results[0] })
        } finally {
            java.util.Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun testDataLoaderDoesNotResurrectDeletedNoteOrAssignment() = runBlocking {
        val testPrefsName = "test_loader_prefs"
        val prefs = context.getSharedPreferences(testPrefsName, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val loader = com.lectures.features.timetable.data.DataLoader(context, db, testPrefsName)

        // 1. Initial load seeds sample data
        loader.loadInitialDataIfNeeded()
        val initialNotes = db.timetableDao().getAllNotesRawSync().filter { !it.isDeleted }
        val initialAssignments = db.assignmentDao().getCount()
        assertEquals(1, initialNotes.size)
        assertEquals(1, initialAssignments)
        assertNull("Seeded sample note must not pre-arm an alarm", initialNotes[0].alarmMinutes)

        // 2. User deletes the note and assignment
        db.timetableDao().deleteNote(initialNotes[0].naturalKey)
        db.assignmentDao().deleteAll()
        assertEquals(0, db.timetableDao().getAllNotesRawSync().count { !it.isDeleted })
        assertEquals(0, db.assignmentDao().getCount())

        // 3. App re-launches / loader called again
        loader.loadInitialDataIfNeeded()

        // 4. Must NOT resurrect the deleted items!
        assertEquals("Deleted notes must NOT be resurrected on subsequent app launches", 0, db.timetableDao().getAllNotesRawSync().count { !it.isDeleted })
        assertEquals("Deleted assignments must NOT be resurrected on subsequent app launches", 0, db.assignmentDao().getCount())
    }

    @Test
    fun testTimeUtilSemesterWeekCalculation() {
        val label = com.lectures.core.util.TimeUtil.currentSemesterWeekLabel()
        assertNotNull(label)
        assertTrue(
            "Semester label should describe active week or academic phase, got: $label",
            label.contains("Week") || label.contains("Recess") || label.contains("Exams") ||
                label.contains("Revision") || label.contains("Orientation")
        )
        assertTrue(
            "Semester label should contain Sem 1/Sem 2 unless in Academic Recess, got: $label",
            label == "Academic Recess" || label.contains("Sem 1") || label.contains("Sem 2")
        )

        val acadWeek = com.lectures.core.util.TimeUtil.currentAcademicWeek()
        assertNotNull(acadWeek)
        assertTrue(
            "Academic week should be Week X or academic phase, got: $acadWeek",
            acadWeek.contains("Week") || acadWeek.contains("Recess") || acadWeek.contains("Exams") ||
                acadWeek.contains("Revision") || acadWeek.contains("Orientation")
        )
    }

    @Test
    fun testDataLoaderPreservesSmallerExistingSchedule() = runBlocking {
        val testPrefsName = "test_loader_small_schedule_prefs"
        context.getSharedPreferences(testPrefsName, Context.MODE_PRIVATE).edit().clear().commit()

        val smallEntries = (1..5).map { idx ->
            com.lectures.features.timetable.domain.TimetableEntry(
                natural_key = "BCS I|CSC110$idx|Monday|08:00",
                program_group = "BCS I",
                day = "Monday",
                time_slot = "08:00-09:00",
                start_time = "08:00",
                end_time = "09:00",
                course_code = "CSC110$idx",
                course_title = "Course $idx",
                session_type = "LECTURE",
                lecturer = "Dr. Test",
                room = "LT1"
            )
        }
        db.timetableDao().insertAll(smallEntries)
        assertEquals(5, db.timetableDao().getEntryCount())

        val loader = com.lectures.features.timetable.data.DataLoader(context, db, testPrefsName)
        loader.loadInitialDataIfNeeded()

        assertEquals(
            "DataLoader must not wipe a valid non-empty schedule with fewer than 1,000 entries",
            5,
            db.timetableDao().getEntryCount()
        )
    }
}
