package com.lectures

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import com.lectures.core.sync.RemoteTimetableRelease
import com.lectures.core.sync.TimetableSyncSource
import com.lectures.core.sync.TimetableSyncWorker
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2BundleSyncTest {

    private lateinit var app: TimetableApplication
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancelAll()
        app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        app.etagStore.setTimetableSyncSource(TimetableSyncSource.FIRESTORE_TRIGGER_GITHUB_BUNDLE)
        app.etagStore.setLastSyncedRelease(null, null, null)
    }

    @After
    fun tearDown() {
        notificationManager.cancelAll()
        app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        app.etagStore.setTimetableSyncSource(TimetableSyncSource.FIRESTORE_TRIGGER_GITHUB_BUNDLE)
        app.etagStore.setLastSyncedRelease(null, null, null)
    }

    @Test
    fun syncSourceAndReleaseEnvelopeParseCorrectly() {
        assertEquals(
            TimetableSyncSource.FIRESTORE_TRIGGER_GITHUB_BUNDLE,
            TimetableSyncSource.fromPrefValue(null)
        )
        assertEquals(
            TimetableSyncSource.FIRESTORE_TRIGGER_GITHUB_BUNDLE,
            TimetableSyncSource.fromPrefValue("unknown")
        )
        assertEquals(
            TimetableSyncSource.GITHUB_ONLY,
            TimetableSyncSource.fromPrefValue("github_only")
        )
        assertEquals(
            TimetableSyncSource.FIRESTORE_COLLECTION,
            TimetableSyncSource.fromPrefValue("FIRESTORE_COLLECTION")
        )

        val release = TimetableSyncWorker.parseReleaseJson(
            """
            {
              "schema_version": 1,
              "release_id": "2026-2027_semester1_draft2_abcdef1234",
              "version_label": "Draft 2",
              "status": "Draft",
              "is_final": false,
              "draft_number": 2,
              "academic_year": "2026/2027",
              "semester": "Semester 1",
              "total_sessions": 1304,
              "content_hash": "sha256:1111",
              "bundle_sha256": "sha256:2222",
              "bundle_url": "https://cdn.example.com/timetable_export.json",
              "previous_release_id": "2026-2027_semester1_draft1_9999999999",
              "last_updated": 1798600000000
            }
            """.trimIndent()
        )
        assertNotNull(release)
        assertEquals("2026-2027_semester1_draft2_abcdef1234", release!!.releaseId)
        assertEquals("sha256:1111", release.contentHash)
        assertEquals("sha256:2222", release.bundleSha256)
        assertEquals("https://cdn.example.com/timetable_export.json", release.bundleUrl)
        assertEquals("2026-2027_semester1_draft1_9999999999", release.previousReleaseId)
        assertEquals(2, release.metadata.draftNumber)
        assertFalse(release.metadata.isFinal)
    }

    @Test
    fun verifyBundleIntegrityValidatesExactSha256AndAllowsLegacyNull() {
        val bytes = """[{"natural_key":"k1"}]""".toByteArray(Charsets.UTF_8)
        val expected = TimetableSyncWorker.sha256Hex(bytes)

        assertTrue(TimetableSyncWorker.verifyBundleIntegrity(bytes, expected))
        assertTrue(TimetableSyncWorker.verifyBundleIntegrity(bytes, expected.uppercase()))
        assertTrue(TimetableSyncWorker.verifyBundleIntegrity(bytes, expected.removePrefix("sha256:")))
        assertTrue(TimetableSyncWorker.verifyBundleIntegrity(bytes, null))
        assertTrue(TimetableSyncWorker.verifyBundleIntegrity(bytes, "   "))

        val tampered = """[{"natural_key":"k2"}]""".toByteArray(Charsets.UTF_8)
        assertFalse(TimetableSyncWorker.verifyBundleIntegrity(tampered, expected))
    }

    @Test
    fun isNewerReleaseUsesContentHashAndBlocksSameTermFinalDowngrade() {
        val draft1 = TimetableVersionResolver.resolve(
            rawVersion = "Draft 1",
            isExplicitFinal = false,
            academicYear = "2026/2027",
            semester = "Semester 1",
            totalEntries = 100,
            lastUpdatedMillis = 1000L
        )
        val sameHashRelease = RemoteTimetableRelease(
            metadata = draft1.copy(lastUpdated = 9999L),
            contentHash = "sha256:aaaa"
        )
        assertFalse(
            "Matching content_hash must skip download even with newer timestamp",
            TimetableSyncWorker.isNewerRelease(draft1, "sha256:aaaa", sameHashRelease)
        )

        val hotfixRelease = RemoteTimetableRelease(
            metadata = draft1,
            contentHash = "sha256:bbbb"
        )
        assertTrue(
            "Different content_hash on same label must trigger update",
            TimetableSyncWorker.isNewerRelease(draft1, "sha256:aaaa", hotfixRelease)
        )

        val finalSem1 = draft1.copy(
            versionLabel = "Final Timetable",
            status = "Official Final",
            isFinal = true,
            draftNumber = null
        )
        val downgradeRelease = RemoteTimetableRelease(
            metadata = draft1.copy(versionLabel = "Draft 3", draftNumber = 3),
            contentHash = "sha256:cccc"
        )
        assertFalse(
            "Same-term DRAFT must never overwrite FINAL release even when hash differs",
            TimetableSyncWorker.isNewerRelease(finalSem1, "sha256:aaaa", downgradeRelease)
        )

        val nextTermDraft = RemoteTimetableRelease(
            metadata = draft1.copy(semester = "Semester 2", versionLabel = "Draft 1", draftNumber = 1),
            contentHash = "sha256:dddd"
        )
        assertTrue(
            "New term DRAFT must be allowed after previous term FINAL",
            TimetableSyncWorker.isNewerRelease(finalSem1, "sha256:aaaa", nextTermDraft)
        )
    }

    @Test
    fun performSyncGithubOnlyVerifiesBundleHashAndPersistsReleaseFingerprint() = runBlocking {
        app.database.timetableDao().deleteAllEntries()
        app.database.timetableDao().insertAll(
            listOf(
                TimetableEntry(
                    natural_key = "BCS I|OLD101|Monday|08:00",
                    program_group = "BCS I",
                    day = "Monday",
                    time_slot = "08:00-10:00",
                    start_time = "08:00",
                    end_time = "10:00",
                    course_code = "OLD101",
                    course_title = "Old Course",
                    session_type = "THEORY",
                    lecturer = null,
                    room = "LT1"
                )
            )
        )
        app.database.timetableDao().upsertTimetableMetadata(
            TimetableVersionResolver.resolve(
                rawVersion = "Draft 1",
                isExplicitFinal = false,
                academicYear = "2026/2027",
                semester = "Semester 1",
                totalEntries = 1,
                lastUpdatedMillis = 1000L
            )
        )
        app.etagStore.setTimetableSyncSource(TimetableSyncSource.GITHUB_ONLY)
        app.etagStore.setLastSyncedRelease("old_rel", "sha256:oldhash", null)

        val validBundleBytes = """
            [
              {
                "natural_key": "BCS I|NEW202|Tuesday|10:00",
                "program_group": "BCS I",
                "day": "Tuesday",
                "time_slot": "10:00-12:00",
                "start_time": "10:00",
                "end_time": "12:00",
                "course_code": "NEW202",
                "course_title": "Distributed Systems",
                "session_type": "THEORY",
                "lecturer": "Dr. Kato",
                "room": "PLT",
                "shared_with": []
              }
            ]
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val validSha = TimetableSyncWorker.sha256Hex(validBundleBytes)
        val corruptedBytes = String(validBundleBytes, Charsets.UTF_8)
            .replace("PLT", "BAD")
            .toByteArray(Charsets.UTF_8)

        val serveCorrupted = AtomicBoolean(true)
        var serverPort = 0

        withMockServer(handler = { req ->
            when {
                req.contains("/timetable_metadata.json") -> {
                    val metaJson = """
                        {
                          "schema_version": 1,
                          "release_id": "2026-2027_semester1_draft2_newhash",
                          "version_label": "Draft 2",
                          "status": "Draft",
                          "is_final": false,
                          "draft_number": 2,
                          "academic_year": "2026/2027",
                          "semester": "Semester 1",
                          "total_sessions": 1,
                          "content_hash": "sha256:newhash",
                          "bundle_sha256": "$validSha",
                          "bundle_url": "http://127.0.0.1:$serverPort/custom_bundle.json",
                          "last_updated": 1798700000000
                        }
                    """.trimIndent().toByteArray(Charsets.UTF_8)
                    200 to metaJson
                }
                req.contains("/custom_bundle.json") -> {
                    200 to (if (serveCorrupted.get()) corruptedBytes else validBundleBytes)
                }
                else -> 404 to ByteArray(0)
            }
        }) { port ->
            serverPort = port
            app.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE).edit()
                .putString(TimetableSyncWorker.PREF_REMOTE_METADATA_URL, "http://127.0.0.1:$port/timetable_metadata.json")
                .commit()

            // 1. Corrupted/stale bundle fails SHA-256 -> Room & fingerprint remain untouched
            val badResult = TimetableSyncWorker.performSync(app, checkAppUpdate = false)
            assertEquals(ListenableWorker.Result.success(), badResult)
            assertEquals("OLD101", app.database.timetableDao().getAllEntriesSync().single().courseCode)
            assertEquals("sha256:oldhash", app.etagStore.getLastSyncedContentHash())
            assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())

            // 2. Valid bundle passes SHA-256 -> applies via override bundle_url, stores fingerprint
            serveCorrupted.set(false)
            val goodResult = TimetableSyncWorker.performSync(app, checkAppUpdate = false)
            assertEquals(ListenableWorker.Result.success(), goodResult)
            assertEquals("NEW202", app.database.timetableDao().getAllEntriesSync().single().courseCode)
            assertEquals("2026-2027_semester1_draft2_newhash", app.etagStore.getLastSyncedReleaseId())
            assertEquals("sha256:newhash", app.etagStore.getLastSyncedContentHash())
            assertEquals(validSha, app.etagStore.getLastSyncedBundleSha256())
            assertEquals(1, shadowOf(notificationManager).allNotifications.size)

            // 3. Re-running with matching content_hash is a clean no-op
            notificationManager.cancelAll()
            val noopResult = TimetableSyncWorker.performSync(app, checkAppUpdate = false)
            assertEquals(ListenableWorker.Result.success(), noopResult)
            assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
        }
    }

    @Test
    fun etagStorePersistsAndClearsSyncSourceAndReleaseFingerprint() {
        app.etagStore.setTimetableSyncSource(TimetableSyncSource.GITHUB_ONLY)
        assertEquals(TimetableSyncSource.GITHUB_ONLY, app.etagStore.getTimetableSyncSource())

        app.etagStore.setLastSyncedRelease("rel-1", "sha256:c1", "sha256:b1")
        assertEquals("rel-1", app.etagStore.getLastSyncedReleaseId())
        assertEquals("sha256:c1", app.etagStore.getLastSyncedContentHash())
        assertEquals("sha256:b1", app.etagStore.getLastSyncedBundleSha256())

        app.etagStore.setLastSyncedRelease(null, null, null)
        assertNull(app.etagStore.getLastSyncedReleaseId())
        assertNull(app.etagStore.getLastSyncedContentHash())
        assertNull(app.etagStore.getLastSyncedBundleSha256())
    }

    private suspend fun withMockServer(
        handler: (String) -> Pair<Int, ByteArray>,
        block: suspend (Int) -> Unit
    ) {
        val server = ServerSocket(0)
        val port = server.localPort
        val running = AtomicBoolean(true)
        val thread = Thread {
            while (running.get()) {
                try {
                    server.accept().use { socket ->
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        val requestLine = reader.readLine() ?: ""
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                        }
                        val (code, body) = handler(requestLine)
                        val out = socket.getOutputStream()
                        val statusText = if (code == 200) "OK" else "Not Found"
                        out.write(
                            ("HTTP/1.1 $code $statusText\r\n" +
                                "Content-Type: application/json\r\n" +
                                "Connection: close\r\n" +
                                "Content-Length: ${body.size}\r\n\r\n").toByteArray()
                        )
                        out.write(body)
                        out.flush()
                    }
                } catch (_: Exception) {
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        try {
            block(port)
        } finally {
            running.set(false)
            runCatching { server.close() }
            thread.join(500)
        }
    }
}
