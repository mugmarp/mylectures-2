package com.lectures

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import com.lectures.core.sync.TimetableSyncWorker
import com.lectures.features.timetable.data.DataLoader
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.features.timetable.domain.TimetableVersionResolver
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
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BatchASyncHardeningTest {

    private lateinit var app: TimetableApplication

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private inline fun withMockServer(
        noinline handler: (requestLine: String) -> Pair<Int, ByteArray>,
        block: (port: Int) -> Unit
    ) {
        val server = ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val running = AtomicBoolean(true)
        val thread = Thread {
            while (running.get()) {
                try {
                    val socket = server.accept()
                    socket.soTimeout = 2000
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val requestLine = reader.readLine() ?: return@use
                        while (reader.readLine().orEmpty().isNotEmpty()) { }
                        val (code, body) = handler(requestLine)
                        val reason = if (code == 200) "OK" else "Not Found"
                        val out = s.getOutputStream()
                        out.write(
                            "HTTP/1.1 $code $reason\r\nContent-Type: application/json\r\nConnection: close\r\nContent-Length: ${body.size}\r\n\r\n"
                                .toByteArray()
                        )
                        out.write(body)
                        out.flush()
                    }
                } catch (_: Exception) {
                }
            }
        }
        thread.start()
        try {
            block(port)
        } finally {
            running.set(false)
            runCatching { server.close() }
            thread.join(500)
        }
    }

    private fun sampleEntry(idx: Int, coursePrefix: String = "BCS"): TimetableEntry = TimetableEntry(
        natural_key = "$coursePrefix|$idx|Monday|08:00|LT1",
        program_group = "$coursePrefix I",
        day = "Monday",
        time_slot = "08:00-10:00",
        start_time = "08:00",
        end_time = "10:00",
        course_code = "$coursePrefix${1100 + idx}",
        course_title = "Course $idx",
        session_type = "Lecture",
        lecturer = "Dr. Test",
        room = "LT1"
    )

    private fun entriesJson(count: Int, coursePrefix: String = "NEW"): String = buildString {
        append('[')
        for (i in 0 until count) {
            if (i > 0) append(',')
            append(
                """{"natural_key":"$coursePrefix|$i|Monday|08:00|LT1","program_group":"$coursePrefix I","day":"Monday","time_slot":"08:00-10:00","start_time":"08:00","end_time":"10:00","course_code":"$coursePrefix${1100 + i}","course_title":"Course $i","session_type":"Lecture","lecturer":"Dr. Test","room":"LT1","shared_with":[]}"""
            )
        }
        append(']')
    }

    @Test
    fun isValidEntryCountForReplacement_guardsAgainstEmptyAndCollapsedExports() {
        assertFalse(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 0, incomingCount = 0))
        assertFalse(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 1304, incomingCount = 0))
        assertFalse(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 1304, incomingCount = -5))

        // Small synthetic fixtures (< 100 existing rows) remain allowed
        assertTrue(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 0, incomingCount = 1))
        assertTrue(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 1, incomingCount = 1))
        assertTrue(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 99, incomingCount = 1))

        // Boundary at 100 existing rows
        assertFalse(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 100, incomingCount = 99))
        assertTrue(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 100, incomingCount = 100))

        // Production-sized dataset (1304 rows): requires >= max(100, 1304 / 2 = 652)
        assertFalse(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 1304, incomingCount = 100))
        assertFalse(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 1304, incomingCount = 651))
        assertTrue(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 1304, incomingCount = 652))
        assertTrue(TimetableSyncWorker.isValidEntryCountForReplacement(existingCount = 1304, incomingCount = 1304))
    }

    @Test
    fun fetchFromHttp_rejectsOversizedMetadataAndPreservesTimestampWhenValid() {
        val validTimestamp = 1760000000000L
        val validMeta = """
            {
              "version_label": "Draft 2 Timetable",
              "is_final": false,
              "academic_year": "2026/2027",
              "semester": "Semester 1",
              "total_sessions": 1304,
              "last_updated": $validTimestamp
            }
        """.trimIndent()
        val oversizedMeta = validMeta + " ".repeat(70 * 1024)

        var serveOversized = true
        withMockServer(handler = { req ->
            if (req.contains("/timetable_metadata.json")) {
                200 to (if (serveOversized) oversizedMeta else validMeta).toByteArray()
            } else {
                404 to ByteArray(0)
            }
        }) { port ->
            app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit()
                .putString(TimetableSyncWorker.PREF_REMOTE_METADATA_URL, "http://127.0.0.1:$port/timetable_metadata.json")
                .commit()

            assertNull(TimetableSyncWorker.fetchFromHttp(app))

            serveOversized = false
            val parsed = TimetableSyncWorker.fetchFromHttp(app)
            assertNotNull(parsed)
            assertEquals(validTimestamp, parsed!!.lastUpdated)
            assertEquals("Draft 2 Timetable", parsed.versionLabel)
        }
    }

    @Test
    fun syncEntriesFromHttp_rejectsCollapsedAndOversizedExportsKeepingExistingRows() = runBlocking {
        val existingEntries = (0 until 120).map { sampleEntry(it, coursePrefix = "OLD") }
        app.database.timetableDao().deleteAllEntries()
        app.database.timetableDao().insertAll(existingEntries)

        val collapsedJson = entriesJson(count = 20, coursePrefix = "BAD").toByteArray()
        val oversizedJson = ByteArray((5 * 1024 * 1024) + 1024) { ' '.code.toByte() }
        var serveOversized = false

        withMockServer(handler = { req ->
            if (req.contains("/timetable_export.json")) {
                200 to (if (serveOversized) oversizedJson else collapsedJson)
            } else {
                404 to ByteArray(0)
            }
        }) { port ->
            app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit()
                .putString(TimetableSyncWorker.PREF_REMOTE_METADATA_URL, "http://127.0.0.1:$port/timetable_metadata.json")
                .commit()

            val collapsedCount = TimetableSyncWorker.syncEntriesFromHttp(app, app.dataLoader, app.database)
            assertEquals(0, collapsedCount)
            assertEquals(120, app.database.timetableDao().getEntryCount())

            serveOversized = true
            val oversizedCount = TimetableSyncWorker.syncEntriesFromHttp(app, app.dataLoader, app.database)
            assertEquals(0, oversizedCount)
            assertEquals(120, app.database.timetableDao().getEntryCount())
        }
    }

    @Test
    fun dataLoader_loadMetadataFromAssets_preservesAssetLastUpdated() {
        val meta = DataLoader(app, app.database).loadMetadataFromAssets()
        assertNotNull(meta)
        assertEquals(1728518400000L, meta!!.lastUpdated)
    }

    @Test
    fun performSync_preservesRemoteLastUpdatedTimestamp() = runBlocking {
        app.database.timetableDao().deleteAllEntries()
        app.database.timetableDao().upsertTimetableMetadata(
            TimetableVersionResolver.resolve(
                rawVersion = "Draft 1 Timetable",
                isExplicitFinal = false,
                academicYear = "2026/2027",
                semester = "Semester 1",
                totalEntries = 10,
                lastUpdatedMillis = 1700000000000L
            )
        )
        val remoteTimestamp = 1765000000000L
        val remoteMeta = """
            {
              "version_label": "Draft 2 Timetable",
              "is_final": false,
              "academic_year": "2026/2027",
              "semester": "Semester 1",
              "total_sessions": 2,
              "last_updated": $remoteTimestamp
            }
        """.trimIndent().toByteArray()
        val remoteEntries = entriesJson(count = 2, coursePrefix = "SYNC").toByteArray()

        withMockServer(handler = { req ->
            when {
                req.contains("/timetable_metadata.json") -> 200 to remoteMeta
                req.contains("/timetable_export.json") -> 200 to remoteEntries
                else -> 404 to ByteArray(0)
            }
        }) { port ->
            app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit()
                .putString(TimetableSyncWorker.PREF_REMOTE_METADATA_URL, "http://127.0.0.1:$port/timetable_metadata.json")
                .commit()

            val result = TimetableSyncWorker.performSync(app, checkAppUpdate = false)
            assertEquals(ListenableWorker.Result.success(), result)

            val savedMeta = app.database.timetableDao().getTimetableMetadataSync()
            assertNotNull(savedMeta)
            assertEquals(remoteTimestamp, savedMeta!!.lastUpdated)
            assertEquals(2, app.database.timetableDao().getEntryCount())
        }
    }

    @Test
    fun parseMetadataJson_forwardsExplicitDraftNumberOnlyWhenNonFinal() {
        val nonFinal = TimetableSyncWorker.parseMetadataJson(
            """
            {
              "version_label": "Pre-release Schedule",
              "is_final": false,
              "draft_number": 3,
              "academic_year": "2026/2027",
              "semester": "Semester 2",
              "total_sessions": 1200,
              "last_updated": 1765000000000
            }
            """.trimIndent()
        )
        assertNotNull(nonFinal)
        assertFalse(nonFinal!!.isFinal)
        assertEquals(3, nonFinal.draftNumber)

        val finalMeta = TimetableSyncWorker.parseMetadataJson(
            """
            {
              "version_label": "Final Timetable",
              "is_final": true,
              "draft_number": 3,
              "academic_year": "2026/2027",
              "semester": "Semester 1",
              "total_sessions": 1304,
              "last_updated": 1765000000000
            }
            """.trimIndent()
        )
        assertNotNull(finalMeta)
        assertTrue(finalMeta!!.isFinal)
        assertNull(finalMeta.draftNumber)
    }
}
