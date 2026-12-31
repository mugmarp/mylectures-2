package com.lectures

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.database.AppDatabase
import com.lectures.core.util.TimeUtil
import com.lectures.features.calendar.CalendarViewModel
import com.lectures.features.timetable.data.ETagStore
import com.lectures.features.timetable.data.TimetableRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DayNavigationTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: TimetableRepository
    private lateinit var calendarViewModel: CalendarViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext<Context>().applicationContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val etagStore = ETagStore(context)
        repository = TimetableRepository(
            dao = db.timetableDao(),
            eventDao = db.customEventDao(),
            assignmentDao = db.assignmentDao(),
            etagStore = etagStore
        )
        calendarViewModel = CalendarViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        db.close()
    }

    @Test
    fun testTimeUtilDaysListContainsSevenDays() {
        val days = TimeUtil.DAYS
        assertEquals(7, days.size)
        assertEquals("Monday", days[0])
        assertEquals("Sunday", days[6])
    }

    @Test
    fun testCalendarDayNavigationNextAndPrevious() {
        calendarViewModel.selectDay(15)
        assertEquals(15, calendarViewModel.uiState.value.selectedDay)

        calendarViewModel.nextDay()
        assertEquals(16, calendarViewModel.uiState.value.selectedDay)

        calendarViewModel.previousDay()
        assertEquals(15, calendarViewModel.uiState.value.selectedDay)
    }

    @Test
    fun testCalendarMonthBoundaryNavigation() {
        calendarViewModel.selectDay(1)
        calendarViewModel.previousDay()
        // Should navigate to last day of previous month
        assertTrue(calendarViewModel.uiState.value.selectedDay >= 28)

        val daysInCurrent = calendarViewModel.uiState.value.daysInMonth
        calendarViewModel.selectDay(daysInCurrent)
        calendarViewModel.nextDay()
        // Should navigate to day 1 of next month
        assertEquals(1, calendarViewModel.uiState.value.selectedDay)
    }

    @Test
    fun testNavigateToDateCrossMonthAndYear() {
        // Navigate across year and month boundary (e.g. jumping to Semester 2 start date)
        calendarViewModel.navigateToDate(2027, java.util.Calendar.JANUARY, 18)

        val state = calendarViewModel.uiState.value
        assertEquals(2027, state.currentYear)
        assertEquals(java.util.Calendar.JANUARY, state.currentMonth)
        assertEquals(18, state.selectedDay)
        // Per MUST 5/13 memo, Semester 2 begins Saturday Jan 23, 2027 — Jan 18 is still recess
        assertEquals(com.lectures.features.calendar.AcademicPhase.RECESS, state.academicContext.phase)
        assertEquals("Monday", state.selectedDayOfWeek)
        assertTrue(!state.academicContext.isInstructionalDay)
    }

    @Test
    fun testAcademicCalendarEngineMilestoneLookup() {
        val milestones = com.lectures.features.calendar.AcademicCalendarEngine.getMilestonesForAcademicYear()
        assertTrue(milestones.isNotEmpty())

        // Check Mid-Semester Assessment date: Oct 20, 2026
        val midsemContext = com.lectures.features.calendar.AcademicCalendarEngine.getAcademicContextForDate(
            2026, java.util.Calendar.OCTOBER, 20
        )
        assertEquals(com.lectures.features.calendar.AcademicPhase.MID_SEM_TESTS, midsemContext.phase)
        assertNotNull(midsemContext.primaryMilestone)
        assertEquals("sem1_midsem", midsemContext.primaryMilestone?.id)

        // Check Final Exams date (per live index_end_of_semseter.html): Dec 3, 2026
        val examContext = com.lectures.features.calendar.AcademicCalendarEngine.getAcademicContextForDate(
            2026, java.util.Calendar.DECEMBER, 3
        )
        assertEquals(com.lectures.features.calendar.AcademicPhase.EXAMINATIONS, examContext.phase)
        assertTrue(examContext.isLecturesPaused)
        assertEquals("Exams • Sem 1", examContext.shortHeaderLabel)
        assertEquals(9, examContext.countdown?.daysRemaining)

        // Check Dec 20, 2026 (observed bug date): must be Recess with 34 days to Jan 23, 2027
        val dec20Context = com.lectures.features.calendar.AcademicCalendarEngine.getAcademicContextForDate(
            2026, java.util.Calendar.DECEMBER, 20
        )
        assertEquals(com.lectures.features.calendar.AcademicPhase.RECESS, dec20Context.phase)
        assertTrue(!dec20Context.isInstructionalDay)
        assertEquals("Academic Recess", dec20Context.shortHeaderLabel)
        assertEquals(34, dec20Context.countdown?.daysRemaining)

        // Check Semester 2 official opening (per memo MUST 5/13): Saturday Jan 23, 2027
        val sem2OpenContext = com.lectures.features.calendar.AcademicCalendarEngine.getAcademicContextForDate(
            2027, java.util.Calendar.JANUARY, 23
        )
        assertEquals(2, sem2OpenContext.semesterNumber)
        assertEquals(com.lectures.features.calendar.AcademicPhase.ORIENTATION, sem2OpenContext.phase)
        assertTrue(!sem2OpenContext.isInstructionalDay)
        assertEquals(2, sem2OpenContext.countdown?.daysRemaining)

        // Check Semester 2 teaching week alignment (Mon Jan 25 = Week 1, Sat Jan 30 = Week 1, Mon Feb 1 = Week 2)
        val sem2Week1Mon = com.lectures.features.calendar.AcademicCalendarEngine.getAcademicContextForDate(
            2027, java.util.Calendar.JANUARY, 25
        )
        assertEquals(com.lectures.features.calendar.AcademicPhase.TEACHING, sem2Week1Mon.phase)
        assertTrue(sem2Week1Mon.isInstructionalDay)
        assertEquals(1, sem2Week1Mon.weekNumber)
        assertEquals("Week 1 • Sem 2", sem2Week1Mon.shortHeaderLabel)

        val sem2Week1Sat = com.lectures.features.calendar.AcademicCalendarEngine.getAcademicContextForDate(
            2027, java.util.Calendar.JANUARY, 30
        )
        assertEquals(1, sem2Week1Sat.weekNumber)

        val sem2Week2Mon = com.lectures.features.calendar.AcademicCalendarEngine.getAcademicContextForDate(
            2027, java.util.Calendar.FEBRUARY, 1
        )
        assertEquals(2, sem2Week2Mon.weekNumber)
        assertEquals("Week 2 • Sem 2", sem2Week2Mon.shortHeaderLabel)

        // Check Christmas / Recess date: Dec 28, 2026
        val recessContext = com.lectures.features.calendar.AcademicCalendarEngine.getAcademicContextForDate(
            2026, java.util.Calendar.DECEMBER, 28
        )
        assertEquals(com.lectures.features.calendar.AcademicPhase.RECESS, recessContext.phase)
        assertTrue(!recessContext.isInstructionalDay)
    }

    @Test
    fun testAcademicCalendarHolidayAndPreExamCountdownsAndBoundaries() {
        val engine = com.lectures.features.calendar.AcademicCalendarEngine

        // Independence Day (Oct 9, 2026): must clearly state classes resume tomorrow
        val holiday = engine.getAcademicContextForDate(2026, java.util.Calendar.OCTOBER, 9)
        assertEquals(com.lectures.features.calendar.AcademicPhase.RECESS, holiday.phase)
        assertTrue(holiday.isLecturesPaused)
        assertEquals("HOLIDAY BREAK", holiday.countdown?.badge)
        assertEquals("Resumes tomorrow", holiday.countdown?.daysLabel)
        assertEquals("Oct 10, 2026", holiday.countdown?.targetDateLabel)
        assertEquals(1, holiday.countdown?.daysRemaining)

        // Pre-exam countdown (Nov 10 -> Nov 27 = 17 days)
        val preExam = engine.getAcademicContextForDate(2026, java.util.Calendar.NOVEMBER, 10)
        assertEquals(com.lectures.features.calendar.AcademicPhase.TEACHING, preExam.phase)
        assertTrue(preExam.isInstructionalDay)
        assertEquals("EXAMS IN 17D", preExam.countdown?.badge)
        assertEquals(17, preExam.countdown?.daysRemaining)

        // Exam end -> Recess boundary (Dec 12 -> Dec 13)
        val dec12 = engine.getAcademicContextForDate(2026, java.util.Calendar.DECEMBER, 12)
        assertEquals(com.lectures.features.calendar.AcademicPhase.EXAMINATIONS, dec12.phase)
        assertEquals(0, dec12.countdown?.daysRemaining)

        val dec13 = engine.getAcademicContextForDate(2026, java.util.Calendar.DECEMBER, 13)
        assertEquals(com.lectures.features.calendar.AcademicPhase.RECESS, dec13.phase)
        assertEquals(41, dec13.countdown?.daysRemaining)

        // Day before Sem 2 opens (Jan 22)
        val jan22 = engine.getAcademicContextForDate(2027, java.util.Calendar.JANUARY, 22)
        assertEquals(com.lectures.features.calendar.AcademicPhase.RECESS, jan22.phase)
        assertEquals(1, jan22.countdown?.daysRemaining)
    }

    @Test
    fun testAcademicCalendarJsonValidationAndAssetParity() {
        val engine = com.lectures.features.calendar.AcademicCalendarEngine
        engine.resetToDefaultsForTest()

        // Defaults must match academic_calendar.json (updated 2026/2027 public data + Uganda holidays)
        val expectedTs = 1798708800000L
        assertEquals(expectedTs, engine.getActiveConfig().lastUpdated)

        val byId = engine.getMilestonesForAcademicYear().associateBy { it.id }
        assertEquals(com.lectures.features.calendar.MilestoneCategory.HOLIDAY, byId["independence_day"]?.category)
        assertEquals(com.lectures.features.calendar.MilestoneCategory.BREAK, byId["sem1_recess"]?.category)
        assertEquals(false, byId["sem1_recess"]?.isHoliday)
        assertEquals(com.lectures.features.calendar.MilestoneCategory.CEREMONY, byId["sem1_graduation"]?.category)
        assertEquals(com.lectures.features.calendar.MilestoneCategory.DEADLINE, byId["sem1_add_drop"]?.category)
        assertEquals(com.lectures.features.calendar.MilestoneStatus.PROVISIONAL, byId["eid_al_fitr_2027"]?.status)
        assertEquals(true, engine.getAcademicContextForDate(2027, java.util.Calendar.JANUARY, 26).isLecturesPaused)
        assertEquals(true, engine.getAcademicContextForDate(2027, java.util.Calendar.MARCH, 8).isLecturesPaused)
        assertEquals(false, engine.getAcademicContextForDate(2026, java.util.Calendar.AUGUST, 17).isLecturesPaused)
        assertEquals(true, engine.getAcademicContextForDate(2026, java.util.Calendar.OCTOBER, 29).isInstructionalDay)

        // Asset JSON must parse and match default config fields
        val assetJson = context.assets.open(com.lectures.features.calendar.AcademicCalendarEngine.ASSET_FILE_NAME)
            .bufferedReader().use { it.readText() }
        val parsed = engine.parseConfigJson(assetJson)
        assertNotNull(parsed)
        val defaults = engine.getActiveConfig()
        assertEquals(defaults.academicYear, parsed!!.academicYear)
        assertEquals(defaults.memoRef, parsed.memoRef)
        assertEquals(defaults.lastUpdated, parsed.lastUpdated)
        assertEquals(defaults.semesters, parsed.semesters)
        assertEquals(defaults.milestones, parsed.milestones)
        assertEquals(defaults.milestones.map { Triple(it.id, it.startYmd, it.endYmd) },
            parsed.milestones.map { Triple(it.id, it.startYmd, it.endYmd) })
        assertEquals(defaults.milestones.map { Triple(it.id, it.title, it.phase) },
            parsed.milestones.map { Triple(it.id, it.title, it.phase) })

        // Invalid calendar dates and reversed ranges must be rejected
        val invalidDatesJson = """
            {
              "academic_year": "2026/2027",
              "semesters": [
                { "number": 1, "label": "Sem 1", "start_date": "2026-02-31", "end_date": "2026-06-01" },
                { "number": 2, "label": "Sem 2", "start_date": "2026-06-10", "end_date": "2026-06-01" }
              ]
            }
        """.trimIndent()
        assertEquals(null, engine.parseConfigJson(invalidDatesJson))

        // Invalid milestone range and non-existent day (Apr 31) are skipped
        val partialInvalidJson = """
            {
              "academic_year": "2026/2027",
              "semesters": [
                { "number": 1, "label": "Sem 1", "start_date": "2026-08-24", "end_date": "2026-12-12", "exam_start_date": "2026-12-10", "exam_end_date": "2026-12-01" }
              ],
              "milestones": [
                { "id": "bad_apr", "title": "Bad", "start_date": "2026-04-31", "end_date": "2026-04-31", "phase": "RECESS" },
                { "id": "reversed", "title": "Reversed", "start_date": "2026-10-10", "end_date": "2026-10-01", "phase": "RECESS" },
                { "id": "good", "title": "Good", "start_date": "2026-10-09", "end_date": "2026-10-09", "phase": "RECESS", "is_holiday": true }
              ]
            }
        """.trimIndent()
        val parsedPartial = engine.parseConfigJson(partialInvalidJson)
        assertNotNull(parsedPartial)
        assertEquals(null, parsedPartial!!.semesters.single().examStartYmd)
        assertEquals(null, parsedPartial.semesters.single().examEndYmd)
        assertEquals(listOf("good"), parsedPartial.milestones.map { it.id })

        // Malformed JSON must fail closed without altering activeConfig
        assertEquals(false, engine.loadFromJson("{not valid json"))
        assertEquals(expectedTs, engine.getActiveConfig().lastUpdated)
    }
}
