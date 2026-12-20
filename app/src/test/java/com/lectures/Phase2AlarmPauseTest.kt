package com.lectures

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.alarm.AlarmScheduler
import com.lectures.core.alarm.AlarmSyncCoordinator
import com.lectures.core.alarm.ClassAlarmReceiver
import com.lectures.core.alarm.DailyReminderReceiver
import com.lectures.core.notification.NotificationHelper
import com.lectures.features.calendar.AcademicCalendarEngine
import com.lectures.features.calendar.AcademicPhase
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.TimetableEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowNotificationManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2AlarmPauseTest {

    private lateinit var app: TimetableApplication
    private lateinit var alarmManager: AlarmManager
    private lateinit var shadowAlarmManager: ShadowAlarmManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var shadowNotificationManager: ShadowNotificationManager

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowAlarmManager = shadowOf(alarmManager)
        notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowNotificationManager = shadowOf(notificationManager)
        AcademicCalendarEngine.resetToDefaultsForTest()
        runBlocking {
            app.etagStore.setNotificationsEnabled(true)
            app.etagStore.setDailyDigestEnabled(true)
        }
        shadowAlarmManager.scheduledAlarms.clear()
        notificationManager.cancelAll()
    }

    @After
    fun tearDown() {
        AcademicCalendarEngine.resetToDefaultsForTest()
        shadowAlarmManager.scheduledAlarms.clear()
        notificationManager.cancelAll()
    }

    private fun calAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun waitUntil(timeoutMs: Long = 2_000L, stepMs: Long = 25L, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(stepMs)
        }
        return condition()
    }

    private fun loadPausedWindowAroundToday(): AcademicPhase {
        val now = Calendar.getInstance()
        val year = now.get(Calendar.YEAR)
        val pausedJson = """
            {
              "academic_year": "$year/${year + 1}",
              "semesters": [
                {
                  "number": 1,
                  "label": "Semester 1",
                  "start_date": "${year - 1}-08-24",
                  "teaching_start_date": "${year - 1}-08-31",
                  "end_date": "${year - 1}-12-12"
                },
                {
                  "number": 2,
                  "label": "Semester 2",
                  "start_date": "${year + 1}-01-23",
                  "teaching_start_date": "${year + 1}-01-25",
                  "end_date": "${year + 1}-05-28"
                }
              ],
              "milestones": [
                {
                  "id": "forced_recess",
                  "title": "Test Semester Break",
                  "start_date": "$year-01-01",
                  "end_date": "$year-12-31",
                  "phase": "RECESS",
                  "is_holiday": true
                }
              ]
            }
        """.trimIndent()
        assertTrue(AcademicCalendarEngine.loadFromJson(pausedJson))
        return AcademicPhase.RECESS
    }

    @Test
    fun nextInstructionalTriggerSkipsRecessExamsHolidaysAndHandlesMidnightCrossing() {
        // 1. Recess (Dec 20, 2026) -> Monday 08:00 lecture (-15m) jumps to Mon Jan 25, 2027 07:45
        val dec20 = calAt(2026, Calendar.DECEMBER, 20, 12, 0)
        val afterBreak = AlarmScheduler.calculateNextInstructionalTriggerMillis(
            targetDow = Calendar.MONDAY,
            hour = 8,
            minute = 0,
            minutesBefore = 15,
            nowMillis = dec20
        )
        assertNotNull(afterBreak)
        assertEquals(calAt(2027, Calendar.JANUARY, 25, 7, 45), afterBreak)

        // 2. Exams (Dec 3, 2026) -> Friday 09:00 lecture (-15m) skips exams & break -> Fri Jan 29, 2027 08:45
        val dec3 = calAt(2026, Calendar.DECEMBER, 3, 7, 0)
        val afterExams = AlarmScheduler.calculateNextInstructionalTriggerMillis(
            targetDow = Calendar.FRIDAY,
            hour = 9,
            minute = 0,
            minutesBefore = 15,
            nowMillis = dec3
        )
        assertEquals(calAt(2027, Calendar.JANUARY, 29, 8, 45), afterExams)

        // 3. Public holiday (Oct 9, 2026 Independence Day) -> Friday 08:00 lecture skips to Fri Oct 16, 2026
        val oct8 = calAt(2026, Calendar.OCTOBER, 8, 12, 0)
        val afterHoliday = AlarmScheduler.calculateNextInstructionalTriggerMillis(
            targetDow = Calendar.FRIDAY,
            hour = 8,
            minute = 0,
            minutesBefore = 15,
            nowMillis = oct8
        )
        assertEquals(calAt(2026, Calendar.OCTOBER, 16, 7, 45), afterHoliday)

        // 4. Midnight-crossing lead: Mon 00:15 - 30m = Sun Jan 24 23:45 (class is Mon Jan 25 = Week 1!)
        val sunJan24Noon = calAt(2027, Calendar.JANUARY, 24, 12, 0)
        val midnightCrossing = AlarmScheduler.calculateNextInstructionalTriggerMillis(
            targetDow = Calendar.MONDAY,
            hour = 0,
            minute = 15,
            minutesBefore = 30,
            nowMillis = sunJan24Noon
        )
        assertEquals(calAt(2027, Calendar.JANUARY, 24, 23, 45), midnightCrossing)
        assertFalse(
            "Lead trigger on Sun Jan 24 23:45 belongs to Mon Jan 25 class and must NOT be paused",
            ClassAlarmReceiver.isClassOccurrencePaused(
                minutesBefore = 30,
                nowMillis = midnightCrossing!!,
                expectedDayOfWeek = "Monday"
            )
        )

        // 5. After final known semester (May 28, 2027) -> returns null so phantom alarms cancel
        val june1 = calAt(2027, Calendar.JUNE, 1, 9, 0)
        assertNull(
            AlarmScheduler.calculateNextInstructionalTriggerMillis(
                targetDow = Calendar.MONDAY,
                hour = 8,
                minute = 0,
                minutesBefore = 15,
                nowMillis = june1
            )
        )
    }

    @Test
    fun nextInstructionalYmdAndPhasePhrasesAndHolidayPriorityAreCorrect() {
        assertEquals(20261008, AcademicCalendarEngine.nextInstructionalYmd(20261008))
        assertEquals(20261010, AcademicCalendarEngine.nextInstructionalYmd(20261009))
        assertEquals(20270125, AcademicCalendarEngine.nextInstructionalYmd(20261213))
        assertEquals(20270125, AcademicCalendarEngine.nextInstructionalYmd(20270122))
        assertNull(AcademicCalendarEngine.nextInstructionalYmd(20270529))

        assertEquals("during the break", AcademicPhase.RECESS.pausePhrase)
        assertEquals("after the break", AcademicPhase.RECESS.resumePhrase)
        assertFalse(AcademicPhase.RECESS.resumePhrase.contains("on break", ignoreCase = true))

        // Overlapping holiday placed AFTER teaching milestone must still pause lectures
        val overlapJson = """
            {
              "academic_year": "2026/2027",
              "semesters": [
                {
                  "number": 1,
                  "label": "Semester 1",
                  "start_date": "2026-08-24",
                  "teaching_start_date": "2026-08-31",
                  "end_date": "2026-12-12"
                }
              ],
              "milestones": [
                {
                  "id": "teaching_span",
                  "title": "Teaching Span",
                  "start_date": "2026-08-31",
                  "end_date": "2026-11-26",
                  "phase": "TEACHING"
                },
                {
                  "id": "late_holiday",
                  "title": "Surprise Public Holiday",
                  "start_date": "2026-10-15",
                  "end_date": "2026-10-15",
                  "phase": "RECESS",
                  "is_holiday": true
                }
              ]
            }
        """.trimIndent()
        assertTrue(AcademicCalendarEngine.loadFromJson(overlapJson))
        val holidayCtx = AcademicCalendarEngine.getAcademicContextForDate(2026, Calendar.OCTOBER, 15)
        assertFalse("Overlapping holiday must pause lectures regardless of JSON order", holidayCtx.isInstructionalDay)
        assertEquals(AcademicPhase.RECESS, holidayCtx.phase)
    }

    @Test
    fun exhaustedCalendarCancelsAndUntracksClassAlarmAndKeepsNoteScheduleDetectable() {
        val now = Calendar.getInstance()
        val pastYear = now.get(Calendar.YEAR) - 1
        val exhaustedJson = """
            {
              "academic_year": "${pastYear - 1}/$pastYear",
              "semesters": [
                {
                  "number": 1,
                  "label": "Past Semester",
                  "start_date": "$pastYear-01-01",
                  "teaching_start_date": "$pastYear-01-05",
                  "end_date": "$pastYear-05-01"
                }
              ],
              "milestones": []
            }
        """.trimIndent()
        assertTrue(AcademicCalendarEngine.loadFromJson(exhaustedJson))

        val scheduler = AlarmScheduler(app)
        val entry = TimetableEntry(
            natural_key = "CVE I|CVE1104|Monday|08:00|LT1",
            program_group = "CVE I",
            day = "Monday",
            time_slot = "08:00 - 10:00",
            start_time = "08:00",
            end_time = "10:00",
            course_code = "CVE1104",
            course_title = "Civil Engineering Drawing",
            session_type = "Lecture",
            lecturer = "Dr. J",
            room = "LT1"
        )
        assertFalse(
            "Exhausted calendar must return false instead of arming a phantom alarm",
            scheduler.scheduleClassAlarm(entry, minutesBefore = 15, isAlarm = true)
        )
        assertFalse(
            "Exhausted alarm key must not remain tracked",
            scheduler.getTrackedClassKeys().contains(entry.naturalKey)
        )

        val linkedNote = LectureNote(
            naturalKey = "note_1",
            content = "Review drawings",
            updatedAt = System.currentTimeMillis(),
            title = "Drawing Notes",
            attachedClass = "CVE1104: Drawing · Monday, 08:00 – 10:00",
            alarmMinutes = 15
        )
        val unlinkedNote = LectureNote(
            naturalKey = "note_2",
            content = "General thoughts",
            updatedAt = System.currentTimeMillis(),
            title = "General Note",
            attachedClass = null,
            alarmMinutes = 15
        )
        assertTrue(scheduler.hasSchedulableSchedule(linkedNote))
        assertFalse(scheduler.hasSchedulableSchedule(unlinkedNote))
    }

    @Test
    fun lateNightDeliveryPastMidnightChecksIntendedTeachingDay() {
        // Thu Oct 8, 2026 is TEACHING; Fri Oct 9, 2026 is Independence Day (holiday / paused).
        // Simulate a Thursday 23:45 class alarm delayed past midnight to Friday 00:05.
        val fri0005 = calAt(2026, Calendar.OCTOBER, 9, 0, 5)
        assertFalse(
            "Late-delivered Thursday lecture alarm must check Thursday (instructional), not Friday holiday",
            ClassAlarmReceiver.isClassOccurrencePaused(
                minutesBefore = 15,
                nowMillis = fri0005,
                expectedDayOfWeek = "Thursday"
            )
        )
        assertTrue(
            "An actual Friday holiday lecture alarm must remain paused",
            ClassAlarmReceiver.isClassOccurrencePaused(
                minutesBefore = 15,
                nowMillis = fri0005,
                expectedDayOfWeek = "Friday"
            )
        )
    }

    @Test
    fun emptyPausedDigestUsesPausedPhaseCopy() {
        assertTrue(
            NotificationHelper.showDailyDigestNotification(
                context = app,
                dayOfWeek = "Sunday",
                classes = emptyList(),
                customEvents = emptyList(),
                dueTodayTasks = emptyList(),
                pausedPhase = AcademicPhase.RECESS
            )
        )
        val notif = shadowNotificationManager.allNotifications.single()
        val text = notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertTrue("Expected paused wording, got: $text", text.contains("paused"))
        assertFalse(text.contains("No lectures scheduled for today"))
    }

    @Test
    fun classAlarmReceiverSuppressesRecurringLectureDuringPauseButAllowsTestAndCustomEvents() = runBlocking {
        val pausedPhase = loadPausedWindowAroundToday()
        val todayName = SimpleDateFormat("EEEE", Locale.US).format(Date())
        app.etagStore.setProgrammePref("CVE I")
        app.database.timetableDao().upsertEntries(
            listOf(
                TimetableEntry(
                    natural_key = "CVE I|CVE1104|$todayName|10:00|LT1",
                    program_group = "CVE I",
                    day = todayName,
                    time_slot = "10:00 - 12:00",
                    start_time = "10:00",
                    end_time = "12:00",
                    course_code = "CVE1104",
                    course_title = "Civil Engineering Drawing",
                    session_type = "Lecture",
                    lecturer = "Dr. J",
                    room = "LT1"
                )
            )
        )

        // Real recurring lecture alarm during break -> suppressed!
        ClassAlarmReceiver().onReceive(
            app,
            Intent(app, ClassAlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_TRIGGER_CLASS_ALARM
                putExtra("NATURAL_KEY", "CVE I|CVE1104|$todayName|10:00|LT1")
                putExtra("DAY_OF_WEEK", todayName)
                putExtra("COURSE_CODE", "CVE1104")
                putExtra("COURSE_TITLE", "Civil Engineering Drawing")
                putExtra("ROOM", "LT1")
                putExtra("START_TIME", "10:00")
                putExtra("MINUTES_BEFORE", 15)
                putExtra("IS_RECURRING", true)
                putExtra("IS_TEST", false)
            }
        )
        // Give async receiver a brief window to finish and verify no notification appears
        Thread.sleep(250)
        assertTrue(
            "Recurring lecture alert must be suppressed during $pausedPhase",
            shadowNotificationManager.allNotifications.isEmpty()
        )

        // Custom event (personal activity) during break -> STILL fires!
        val eventId = app.database.customEventDao().upsert(
            CustomEvent(
                title = "Break Study Session",
                category = "Study",
                dayOfWeek = todayName,
                startTime = "14:00",
                endTime = "16:00",
                location = "Library",
                alarmMinutes = 15,
                repeatWeekly = true
            )
        )
        ClassAlarmReceiver().onReceive(
            app,
            Intent(app, ClassAlarmReceiver::class.java).apply {
                action = AlarmScheduler.ACTION_TRIGGER_CUSTOM_EVENT_ALARM
                putExtra("NATURAL_KEY", "custom_event_$eventId")
                putExtra("CUSTOM_EVENT_ID", eventId)
                putExtra("IS_CUSTOM_EVENT", true)
                putExtra("MINUTES_BEFORE", 15)
            }
        )
        assertTrue(
            "Custom activity alarm must still fire during break",
            waitUntil { shadowNotificationManager.allNotifications.size == 1 }
        )

        // AlarmSyncCoordinator must report paused status accurately
        val summary = AlarmSyncCoordinator.resyncAll(app, app.repository, force = true, reason = "phase2_test")
        assertTrue(summary.classesPaused)
        assertEquals(pausedPhase, summary.academicPhase)
    }

    @Test
    fun dailyDigestSilencesEmptyPausedDayAndShowsOnlyTasksActivitiesWhenDue() = runBlocking {
        val pausedPhase = loadPausedWindowAroundToday()
        val todayName = SimpleDateFormat("EEEE", Locale.US).format(Date())
        app.etagStore.setProgrammePref("CVE I")
        app.database.timetableDao().upsertEntries(
            listOf(
                TimetableEntry(
                    natural_key = "CVE I|CVE1104|$todayName|09:00|LT1",
                    program_group = "CVE I",
                    day = todayName,
                    time_slot = "09:00 - 11:00",
                    start_time = "09:00",
                    end_time = "11:00",
                    course_code = "CVE1104",
                    course_title = "Civil Engineering Drawing",
                    session_type = "Lecture",
                    lecturer = "Dr. J",
                    room = "LT1"
                )
            )
        )
        app.database.customEventDao().deleteAll()
        app.database.assignmentDao().deleteAll()

        // 1. Real digest on paused day with NO activities/tasks -> silent heartbeat
        DailyReminderReceiver().onReceive(
            app,
            Intent(app, DailyReminderReceiver::class.java).apply {
                action = DailyReminderReceiver.ACTION_TRIGGER_DAILY_DIGEST
                putExtra("IS_TEST", false)
            }
        )
        assertTrue(
            "Tomorrow's digest heartbeat must stay scheduled so alarms auto-resume",
            waitUntil {
                shadowAlarmManager.scheduledAlarms.any {
                    val intent = shadowOf(it.operation).savedIntent
                    intent.action == DailyReminderReceiver.ACTION_TRIGGER_DAILY_DIGEST
                }
            }
        )
        assertTrue(
            "Empty paused-day digest must stay silent",
            shadowNotificationManager.allNotifications.isEmpty()
        )

        // 2. Add a due-today task -> digest posts ONLY the task with paused phase title and NO CVE1104 lecture
        app.database.assignmentDao().upsert(
            Assignment(
                id = 555L,
                title = "Holiday Reading Notes",
                courseCode = "CVE1104",
                dueDate = "Today • 17:00",
                priority = "Medium",
                completed = false
            )
        )
        notificationManager.cancelAll()
        DailyReminderReceiver().onReceive(
            app,
            Intent(app, DailyReminderReceiver::class.java).apply {
                action = DailyReminderReceiver.ACTION_TRIGGER_DAILY_DIGEST
                putExtra("IS_TEST", false)
            }
        )
        assertTrue(
            "Paused digest with due task must post a notification",
            waitUntil { shadowNotificationManager.allNotifications.size == 1 }
        )
        val notif = shadowNotificationManager.allNotifications.single()
        val title = notif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = notif.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertTrue("Title should indicate paused phase, got: $title", title.contains(pausedPhase.badgeLabel))
        assertTrue("Body should include due-today task", body.contains("Holiday Reading Notes"))
        assertFalse("Body must not list teaching lecture times", body.contains("Civil Engineering Drawing"))
        assertFalse("Body must not show Lectures & Labs section", body.contains("Lectures & Labs:"))
    }
}
