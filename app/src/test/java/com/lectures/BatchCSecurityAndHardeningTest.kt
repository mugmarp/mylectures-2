package com.lectures

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.database.AppDatabase
import com.lectures.core.sync.SyncRepository
import com.lectures.core.update.InAppUpdateManager
import com.lectures.features.timetable.domain.TimetableEntry
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okhttp3.ResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BatchCSecurityAndHardeningTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>().applicationContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun resolveWorkspaceFile(relativePath: String): File {
        return listOf(File(relativePath), File("../$relativePath"))
            .first { it.exists() }
    }

    @Test
    fun firestoreRules_hardensRootUserDocAndBoundsFields() {
        val rules = resolveWorkspaceFile("firestore.rules").readText()
        assertFalse(
            "Root /users/{userId} must not allow unvalidated writes",
            rules.contains("allow read, write: if isOwner(userId);")
        )
        assertTrue(rules.contains("allow create, update: if isOwner(userId) && isValidUserProfile();"))
        assertTrue(rules.contains("function isValidUserProfile()"))
        assertTrue(rules.contains("d.total_launches <= 1000000"))
        assertTrue(rules.contains("d.features_used.size() <= 100"))
        assertTrue(rules.contains("d.submittedAt <= request.time.toMillis() + 86400000"))
        assertTrue(rules.contains("d.class_alarm_lead_minutes <= 1440"))
        assertTrue(rules.contains("d.task_reminder_lead_hours <= 720"))
    }

    @Test
    fun backupRules_excludeFeedbackPrefs() {
        val backupXml = resolveWorkspaceFile("app/src/main/res/xml/backup_rules.xml").readText()
        val extractionXml = resolveWorkspaceFile("app/src/main/res/xml/data_extraction_rules.xml").readText()

        assertTrue(backupXml.contains("""path="mustime_feedback.xml""""))
        val occurrences = Regex("""path="mustime_feedback\.xml"""").findAll(extractionXml).count()
        assertEquals(
            "mustime_feedback.xml must be excluded from both cloud-backup and device-transfer",
            2,
            occurrences
        )
    }

    @Test
    fun versionJson_matchesCurrentBuildAndParsesCleanly() {
        val raw = resolveWorkspaceFile("version.json").readText()
        val info = InAppUpdateManager.parseUpdateJson(raw)
        assertNotNull("version.json should parse into AppUpdateInfo", info)
        assertEquals(BuildConfig.VERSION_NAME, info!!.versionName)
        assertEquals(BuildConfig.VERSION_CODE, info.versionCode)
        assertFalse(
            "Current version.json must not trigger a self-update prompt",
            InAppUpdateManager.isNewerRelease(info.versionName, info.versionCode)
        )
    }

    @Test
    fun updater_blocksHttpsToHttpRedirectDowngrade() {
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .header("Location", "http://insecure.example.com/version.json")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        val result = InAppUpdateManager.executeHttpsGetBounded(
            url = "https://example.com/version.json",
            acceptHeader = "application/json",
            maxBytes = InAppUpdateManager.MAX_UPDATE_JSON_BYTES,
            client = client
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
    }

    @Test
    fun updater_enforcesResponseByteCapAndRedirectLimit() {
        val oversizedUnknownLengthBody = object : ResponseBody() {
            override fun contentType() = "application/json".toMediaType()
            override fun contentLength() = -1L
            override fun source(): BufferedSource {
                val data = "a".repeat(2048).toByteArray()
                return Buffer().write(data)
            }
        }
        val oversizedClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(oversizedUnknownLengthBody)
                    .build()
            })
            .build()

        val capResult = InAppUpdateManager.executeHttpsGetBounded(
            url = "https://example.com/version.json",
            acceptHeader = "application/json",
            maxBytes = 512L,
            client = oversizedClient
        )
        assertTrue(capResult.isFailure)
        assertTrue(capResult.exceptionOrNull() is IOException)

        var hops = 0
        val loopClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(Interceptor { chain ->
                hops++
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .header("Location", "https://example.com/hop-$hops")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        val loopResult = InAppUpdateManager.executeHttpsGetBounded(
            url = "https://example.com/start",
            acceptHeader = "application/json",
            maxBytes = 1024L,
            client = loopClient
        )
        assertTrue(loopResult.isFailure)
        assertTrue(loopResult.exceptionOrNull() is IOException)
    }

    @Test
    fun syncRepository_blocksMassLiveDeletionButAllowsSmallRemovals() = runBlocking {
        val entries = (1..120).map { i ->
            TimetableEntry(
                natural_key = "BCS_I|CSC11$i|Monday|08:00",
                program_group = "BCS I",
                day = "Monday",
                time_slot = "08:00 - 10:00",
                start_time = "08:00",
                end_time = "10:00",
                course_code = "CSC11$i",
                course_title = "Course $i",
                session_type = "Lecture",
                lecturer = null,
                room = "FCI 1"
            )
        }
        db.timetableDao().upsertEntries(entries)
        val syncRepo = SyncRepository(db = db, firestore = null)

        val blocked = syncRepo.applyLiveTimetableChanges(
            toUpsert = emptyList(),
            toRemove = entries.take(90).map { it.naturalKey }
        )
        assertFalse("Mass removal dropping 120 -> 30 must be blocked", blocked)
        assertEquals(120, db.timetableDao().getEntryCount())

        val allowed = syncRepo.applyLiveTimetableChanges(
            toUpsert = emptyList(),
            toRemove = entries.take(2).map { it.naturalKey }
        )
        assertTrue("Small removal dropping 120 -> 118 must be allowed", allowed)
        assertEquals(118, db.timetableDao().getEntryCount())
    }
}
