package com.lectures

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import com.lectures.core.sync.TimetableSyncWorker
import com.lectures.features.calendar.AcademicCalendarEngine
import com.lectures.features.calendar.ExamScheduleStatus
import com.lectures.features.timetable.domain.TimetableEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3CalendarSyncTest {

    private lateinit var app: TimetableApplication
    private lateinit var shadowAlarmManager: ShadowAlarmManager

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowAlarmManager = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
        AcademicCalendarEngine.clearCachedOverride(app)
        AcademicCalendarEngine.resetToDefaultsForTest()
        app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        shadowAlarmManager.scheduledAlarms.clear()
    }

    @After
    fun tearDown() {
        AcademicCalendarEngine.clearCachedOverride(app)
        AcademicCalendarEngine.resetToDefaultsForTest()
        app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        shadowAlarmManager.scheduledAlarms.clear()
    }

    private fun calendarJson(
        lastUpdated: Long,
        academicYear: String = "2026/2027",
        memoRef: String = "MUST 5/13",
        sem1ExamStatus: String = "FINAL",
        sem1ExamStart: String = "2026-11-27",
        sem1ExamEnd: String = "2026-12-12",
        sem2ExamStatus: String = "NOT_PUBLISHED"
    ): String = """
        {
          "schema_version": 1,
          "academic_year": "$academicYear",
          "memo_ref": "$memoRef",
          "source": "Test Portal",
          "last_updated": $lastUpdated,
          "semesters": [
            {
              "number": 1,
              "label": "Semester 1",
              "start_date": "2026-08-24",
              "teaching_start_date": "2026-08-31",
              "end_date": "2026-12-12",
              "exam_start_date": "$sem1ExamStart",
              "exam_end_date": "$sem1ExamEnd",
              "exam_status": "$sem1ExamStatus",
              "exam_version_label": "Sem 1 Exams"
            },
            {
              "number": 2,
              "label": "Semester 2",
              "start_date": "2027-01-23",
              "teaching_start_date": "2027-01-25",
              "end_date": "2027-05-28",
              "exam_start_date": "2027-05-17",
              "exam_end_date": "2027-05-28",
              "exam_status": "$sem2ExamStatus",
              "exam_version_label": "Sem 2 Exams"
            }
          ],
          "milestones": []
        }
    """.trimIndent()

    @Test
    fun defaultRemoteUrlsPointToAssetsAndDeriveSiblingUrlsCorrectly() {
        assertTrue(TimetableSyncWorker.DEFAULT_METADATA_URL.endsWith("/app/src/main/assets/timetable_metadata.json"))
        assertTrue(TimetableSyncWorker.DEFAULT_TIMETABLE_EXPORT_URL.endsWith("/app/src/main/assets/timetable_export.json"))
        assertTrue(TimetableSyncWorker.DEFAULT_CALENDAR_URL.endsWith("/app/src/main/assets/academic_calendar.json"))

        assertEquals(
            TimetableSyncWorker.DEFAULT_TIMETABLE_EXPORT_URL,
            TimetableSyncWorker.deriveExportUrl(TimetableSyncWorker.DEFAULT_METADATA_URL)
        )
        assertEquals(
            TimetableSyncWorker.DEFAULT_CALENDAR_URL,
            TimetableSyncWorker.deriveCalendarUrl(TimetableSyncWorker.DEFAULT_METADATA_URL)
        )
        assertEquals(
            "http://127.0.0.1:9999/academic_calendar.json",
            TimetableSyncWorker.deriveCalendarUrl("http://127.0.0.1:9999/timetable_metadata.json")
        )
    }

    @Test
    fun applyRemoteJsonValidatesFreshnessAndPreservesFinalExamAcrossRestart() {
        val baseTs = AcademicCalendarEngine.getActiveConfig().lastUpdated
        val initialVersion = AcademicCalendarEngine.configVersion.value

        // Reject malformed, untimestamped, and stale payloads
        assertFalse(AcademicCalendarEngine.applyRemoteJsonIfNewer(app, "{ not valid json"))
        assertFalse(AcademicCalendarEngine.applyRemoteJsonIfNewer(app, calendarJson(lastUpdated = 0L, memoRef = "BAD")))
        assertFalse(AcademicCalendarEngine.applyRemoteJsonIfNewer(app, calendarJson(lastUpdated = baseTs - 1000L, memoRef = "OLD")))
        assertEquals("MUST 5/13", AcademicCalendarEngine.getActiveConfig().memoRef)
        assertEquals(initialVersion, AcademicCalendarEngine.configVersion.value)

        // Newer payload trying to downgrade Sem 1 FINAL exam to DRAFT -> accepted for updates, FINAL preserved!
        val newerTs = baseTs + 86_400_000L
        assertTrue(
            AcademicCalendarEngine.applyRemoteJsonIfNewer(
                app,
                calendarJson(
                    lastUpdated = newerTs,
                    memoRef = "MUST 6/01",
                    sem1ExamStatus = "DRAFT",
                    sem1ExamStart = "2026-12-01",
                    sem1ExamEnd = "2026-12-10",
                    sem2ExamStatus = "DRAFT"
                )
            )
        )
        val sem1 = AcademicCalendarEngine.getActiveConfig().semesters.first { it.number == 1 }
        val sem2 = AcademicCalendarEngine.getActiveConfig().semesters.first { it.number == 2 }
        assertEquals(initialVersion + 1, AcademicCalendarEngine.configVersion.value)
        assertEquals("MUST 6/01", AcademicCalendarEngine.getActiveConfig().memoRef)
        assertEquals(ExamScheduleStatus.FINAL, sem1.examStatus)
        assertEquals(20261127, sem1.examStartYmd)
        assertEquals(ExamScheduleStatus.DRAFT, sem2.examStatus)

        // Simulated cold start: bundled defaults first, then cached override keeps FINAL protection
        AcademicCalendarEngine.resetToDefaultsForTest()
        assertTrue(AcademicCalendarEngine.loadCachedOverride(app))
        val reloadedSem1 = AcademicCalendarEngine.getActiveConfig().semesters.first { it.number == 1 }
        assertEquals("MUST 6/01", AcademicCalendarEngine.getActiveConfig().memoRef)
        assertEquals(ExamScheduleStatus.FINAL, reloadedSem1.examStatus)
        assertEquals(20261127, reloadedSem1.examStartYmd)

        // Newer bundled APK asset must supersede older cached override
        assertTrue(AcademicCalendarEngine.loadFromJson(calendarJson(lastUpdated = newerTs + 10_000L, memoRef = "APK 2")))
        assertFalse(AcademicCalendarEngine.loadCachedOverride(app))
        assertEquals("APK 2", AcademicCalendarEngine.getActiveConfig().memoRef)
    }

    @Test
    fun syncWorkerAppliesRemoteCalendarIndependentlyAndRearmsAlarms() = runBlocking {
        app.etagStore.setOnboardingCompleted(true)
        app.onboardingDataStore.setOnboardingCompleted(true)
        app.etagStore.setNotificationsEnabled(true)
        app.etagStore.setProgrammePref("CVE I")
        app.onboardingDataStore.setProgramme("CVE I")
        app.database.timetableDao().upsertEntries(
            listOf(
                TimetableEntry(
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
            )
        )

        val nowYear = Calendar.getInstance().get(Calendar.YEAR)
        val remoteCalendar = """
            {
              "schema_version": 1,
              "academic_year": "$nowYear/${nowYear + 1}",
              "memo_ref": "MUST SYNC-TEST",
              "source": "Local Mock",
              "last_updated": ${AcademicCalendarEngine.getActiveConfig().lastUpdated + 123_456L},
              "semesters": [
                {
                  "number": 1,
                  "label": "Semester 1",
                  "start_date": "$nowYear-01-01",
                  "teaching_start_date": "$nowYear-01-01",
                  "end_date": "${nowYear + 1}-12-31",
                  "exam_status": "NOT_PUBLISHED"
                }
              ],
              "milestones": []
            }
        """.trimIndent()

        val server = ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val running = AtomicBoolean(true)
        val serverThread = Thread {
            while (running.get()) {
                try {
                    val socket = server.accept()
                    socket.soTimeout = 2000
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val requestLine = reader.readLine() ?: return@use
                        while (reader.readLine().orEmpty().isNotEmpty()) { }
                        val out = s.getOutputStream()
                        if (requestLine.contains("/academic_calendar.json")) {
                            val bytes = remoteCalendar.toByteArray()
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\nContent-Length: ${bytes.size}\r\n\r\n".toByteArray())
                            out.write(bytes)
                        } else {
                            out.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray())
                        }
                        out.flush()
                    }
                } catch (_: Exception) {
                }
            }
        }
        serverThread.start()

        try {
            app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit()
                .putString(TimetableSyncWorker.PREF_REMOTE_METADATA_URL, "http://127.0.0.1:$port/timetable_metadata.json")
                .commit()

            val result = TimetableSyncWorker.performSync(app, checkAppUpdate = false)
            assertEquals(ListenableWorker.Result.success(), result)
            assertEquals("MUST SYNC-TEST", AcademicCalendarEngine.getActiveConfig().memoRef)
            assertTrue(
                "Alarms must re-arm when remote academic calendar updates",
                shadowAlarmManager.scheduledAlarms.isNotEmpty()
            )
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(500)
        }
    }

    private fun withMockCalendarServer(
        responseBody: ByteArray,
        contentType: String = "application/json",
        block: (port: Int) -> Unit
    ) {
        val server = ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val running = AtomicBoolean(true)
        val serverThread = Thread {
            while (running.get()) {
                try {
                    val socket = server.accept()
                    socket.soTimeout = 2000
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val requestLine = reader.readLine() ?: return@use
                        while (reader.readLine().orEmpty().isNotEmpty()) { }
                        val out = s.getOutputStream()
                        if (requestLine.contains("/academic_calendar.json")) {
                            out.write(
                                "HTTP/1.1 200 OK\r\nContent-Type: $contentType\r\nConnection: close\r\nContent-Length: ${responseBody.size}\r\n\r\n"
                                    .toByteArray()
                            )
                            out.write(responseBody)
                        } else {
                            out.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray())
                        }
                        out.flush()
                    }
                } catch (_: Exception) {
                }
            }
        }
        serverThread.start()
        try {
            block(port)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(500)
        }
    }

    @Test
    fun malformedHttp200CalendarReturnsUnavailableAndWorkerRetries() = runBlocking {
        val initialMemo = AcademicCalendarEngine.getActiveConfig().memoRef
        val initialVersion = AcademicCalendarEngine.configVersion.value

        withMockCalendarServer(
            responseBody = "<html><body>Captive Portal Login</body></html>".toByteArray(),
            contentType = "text/html"
        ) { port ->
            app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit()
                .putString(TimetableSyncWorker.PREF_REMOTE_METADATA_URL, "http://127.0.0.1:$port/timetable_metadata.json")
                .commit()

            val calendarResult = runBlocking {
                TimetableSyncWorker.syncAcademicCalendar(app, syncRepository = null)
            }
            assertEquals(TimetableSyncWorker.Companion.CalendarSyncResult.UNAVAILABLE, calendarResult)

            val workerResult = runBlocking {
                TimetableSyncWorker.performSync(app, runAttemptCount = 0, checkAppUpdate = false)
            }
            assertEquals(ListenableWorker.Result.retry(), workerResult)
            assertEquals(initialMemo, AcademicCalendarEngine.getActiveConfig().memoRef)
            assertEquals(initialVersion, AcademicCalendarEngine.configVersion.value)
        }
    }

    @Test
    fun oversizedHttp200CalendarIsRejected() = runBlocking {
        val initialMemo = AcademicCalendarEngine.getActiveConfig().memoRef
        val padding = " ".repeat(600 * 1024)
        val oversizedJson = calendarJson(
            lastUpdated = AcademicCalendarEngine.getActiveConfig().lastUpdated + 10_000L,
            memoRef = "TOO-BIG"
        ) + padding

        withMockCalendarServer(responseBody = oversizedJson.toByteArray()) { port ->
            app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit()
                .putString(TimetableSyncWorker.PREF_REMOTE_METADATA_URL, "http://127.0.0.1:$port/timetable_metadata.json")
                .commit()

            val result = runBlocking {
                TimetableSyncWorker.syncAcademicCalendar(app, syncRepository = null)
            }
            assertEquals(TimetableSyncWorker.Companion.CalendarSyncResult.UNAVAILABLE, result)
            assertEquals(initialMemo, AcademicCalendarEngine.getActiveConfig().memoRef)
        }
    }

    @Test
    fun finalSemesterPreservesDatesWhenRemoteKeepsFinalWithBlankDates() {
        val baseTs = AcademicCalendarEngine.getActiveConfig().lastUpdated
        val newerTs = baseTs + 60_000L
        val remoteWithBlankDates = calendarJson(
            lastUpdated = newerTs,
            memoRef = "MUST BLANK-DATES",
            sem1ExamStatus = "FINAL",
            sem1ExamStart = "",
            sem1ExamEnd = "not-a-date"
        )

        assertTrue(AcademicCalendarEngine.applyRemoteJsonIfNewer(app, remoteWithBlankDates))
        val sem1 = AcademicCalendarEngine.getActiveConfig().semesters.first { it.number == 1 }
        assertEquals("MUST BLANK-DATES", AcademicCalendarEngine.getActiveConfig().memoRef)
        assertEquals(ExamScheduleStatus.FINAL, sem1.examStatus)
        assertEquals(20261127, sem1.examStartYmd)
        assertEquals(20261212, sem1.examEndYmd)

        // Verify protected dates also survive cold start reload from cache
        AcademicCalendarEngine.resetToDefaultsForTest()
        assertTrue(AcademicCalendarEngine.loadCachedOverride(app))
        val reloadedSem1 = AcademicCalendarEngine.getActiveConfig().semesters.first { it.number == 1 }
        assertEquals(ExamScheduleStatus.FINAL, reloadedSem1.examStatus)
        assertEquals(20261127, reloadedSem1.examStartYmd)
        assertEquals(20261212, reloadedSem1.examEndYmd)
    }

    @Test
    fun concurrentApplyRemoteJsonIsMonotonicAndIncrementsConfigVersion() {
        val baseTs = AcademicCalendarEngine.getActiveConfig().lastUpdated
        val startVersion = AcademicCalendarEngine.configVersion.value
        val totalUpdates = 20
        val executor = Executors.newFixedThreadPool(8)
        val latch = CountDownLatch(totalUpdates)
        val acceptedCount = AtomicInteger(0)

        // Submit timestamps in shuffled order concurrently
        val offsets = (1..totalUpdates).toList().reversed()
        offsets.forEach { step ->
            executor.submit {
                try {
                    val payload = calendarJson(
                        lastUpdated = baseTs + step * 1_000L,
                        memoRef = "STEP-$step"
                    )
                    if (AcademicCalendarEngine.applyRemoteJsonIfNewer(app, payload)) {
                        acceptedCount.incrementAndGet()
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(10, TimeUnit.SECONDS))
        executor.shutdown()

        val expectedMaxTs = baseTs + totalUpdates * 1_000L
        assertEquals(expectedMaxTs, AcademicCalendarEngine.getActiveConfig().lastUpdated)
        assertEquals("STEP-$totalUpdates", AcademicCalendarEngine.getActiveConfig().memoRef)
        assertEquals(startVersion + acceptedCount.get(), AcademicCalendarEngine.configVersion.value)
        assertTrue(acceptedCount.get() >= 1)

        // Cached override must also reflect the newest timestamp (no out-of-order SharedPreferences overwrite)
        AcademicCalendarEngine.resetToDefaultsForTest()
        assertTrue(AcademicCalendarEngine.loadCachedOverride(app))
        assertEquals(expectedMaxTs, AcademicCalendarEngine.getActiveConfig().lastUpdated)
        assertEquals("STEP-$totalUpdates", AcademicCalendarEngine.getActiveConfig().memoRef)
    }
}
