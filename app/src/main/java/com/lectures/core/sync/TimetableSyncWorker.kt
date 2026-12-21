package com.lectures.core.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lectures.TimetableApplication
import com.lectures.core.database.AppDatabase
import com.lectures.core.notification.NotificationHelper
import com.lectures.features.timetable.domain.TimetableMetadata
import com.lectures.features.timetable.domain.TimetableVersionResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager worker that periodically polls remote timetable metadata,
 * detects published updates or revisions, updates local Room cache,
 * and posts a system notification to inform students.
 */
class TimetableSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = performSync(applicationContext, runAttemptCount)

    companion object {
        const val TAG = "TimetableSyncWorker"
        const val WORK_NAME = "PeriodicTimetableSyncWork"
        const val PREF_REMOTE_METADATA_URL = "remote_timetable_metadata_url"
        const val PREF_REMOTE_TIMETABLE_URL = "remote_timetable_export_url"
        const val PREF_REMOTE_CALENDAR_URL = "remote_academic_calendar_url"
        const val DEFAULT_METADATA_URL = "https://raw.githubusercontent.com/mugmarp/mylectures-2/main/app/src/main/assets/timetable_metadata.json"
        const val DEFAULT_TIMETABLE_EXPORT_URL = "https://raw.githubusercontent.com/mugmarp/mylectures-2/main/app/src/main/assets/timetable_export.json"
        const val DEFAULT_CALENDAR_URL = "https://raw.githubusercontent.com/mugmarp/mylectures-2/main/app/src/main/assets/academic_calendar.json"

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }

        internal suspend fun performSync(
            appContext: Context,
            runAttemptCount: Int = 0,
            checkAppUpdate: Boolean = true
        ): Result = withContext(Dispatchers.IO) {
            val app = appContext.applicationContext as? TimetableApplication
            val db: AppDatabase? = app?.database
            if (db == null) {
                Log.w(TAG, "Application or AppDatabase not initialized; retrying later")
                return@withContext Result.retry()
            }

            try {
                val localMeta: TimetableMetadata? = db.timetableDao().getTimetableMetadataSync()
                Log.d(TAG, "Current local timetable metadata: ${localMeta?.versionLabel} (updated: ${localMeta?.lastUpdated})")

                // 0. Sync academic calendar independently (HTTP asset first, then Firestore /timetable/calendar)
                val calendarSyncResult = syncAcademicCalendar(appContext, app.syncRepository)
                val calendarUpdated = calendarSyncResult == CalendarSyncResult.UPDATED
                val calendarReachable = calendarSyncResult != CalendarSyncResult.UNAVAILABLE
                var didForceResync = false

                // 1. Try remote HTTP metadata check first, then fallback to Firestore metadata
                var remoteMeta: TimetableMetadata? = fetchFromHttp(appContext)
                val fromHttp = remoteMeta != null
                if (remoteMeta == null) {
                    remoteMeta = app.syncRepository.fetchRemoteTimetableMetadata()
                }

                if (remoteMeta != null) {
                    // 2. Compare semantic release attributes rather than synthetic System.currentTimeMillis()
                    val isNewer = isNewerVersion(localMeta, remoteMeta)

                    if (isNewer) {
                        Log.i(TAG, "New timetable version detected! Local: '${localMeta?.versionLabel}', Remote: '${remoteMeta.versionLabel}'")

                        // 3. Download and atomically apply actual timetable entries BEFORE claiming schedules updated
                        var syncedCount = 0
                        if (fromHttp) {
                            syncedCount = syncEntriesFromHttp(appContext, app.dataLoader, db)
                        }
                        if (syncedCount == 0) {
                            syncedCount = app.syncRepository.syncRemoteTimetableEntries()
                        }

                        if (syncedCount > 0) {
                            val resolvedTotalSessions = if (remoteMeta.totalSessions > 0) {
                                remoteMeta.totalSessions
                            } else {
                                syncedCount
                            }
                            val syncedMeta = remoteMeta.copy(
                                lastUpdated = if (remoteMeta.lastUpdated > 0L) remoteMeta.lastUpdated else System.currentTimeMillis(),
                                totalSessions = resolvedTotalSessions
                            )
                            db.timetableDao().upsertTimetableMetadata(syncedMeta)
                            app.etagStore.setTimetableVersion(syncedMeta.versionLabel, syncedMeta.status)

                            val nowStr = java.text.SimpleDateFormat("h:mm a, MMM d", java.util.Locale.getDefault())
                                .format(java.util.Date())
                            app.etagStore.setLastSyncTime("Synced at $nowStr")

                            // Re-arm enrolled class alarms and daily digest for updated schedule
                            com.lectures.core.alarm.AlarmSyncCoordinator.resyncAll(
                                context = appContext,
                                repository = app.repository,
                                force = true,
                                preserveImminentExisting = true,
                                reason = "timetable_sync_worker"
                            )
                            didForceResync = true

                            if (app.etagStore.isNotificationsEnabled()) {
                                NotificationHelper.showTimetableUpdatedNotification(
                                    context = appContext,
                                    versionLabel = syncedMeta.versionLabel,
                                    releaseNotes = syncedMeta.releaseNotes
                                )
                            }
                        } else {
                            Log.w(
                                TAG,
                                "Remote version '${remoteMeta.versionLabel}' detected, but timetable entries could not be fetched yet; skipping false update notification."
                            )
                        }
                    } else {
                        Log.d(TAG, "Timetable is up to date (${localMeta?.versionLabel})")
                        if (app.repository.checkIsOnboardingCompleted()) {
                            com.lectures.core.alarm.AlarmSyncCoordinator.resyncAll(
                                context = appContext,
                                repository = app.repository,
                                force = calendarUpdated,
                                preserveImminentExisting = true,
                                reason = if (calendarUpdated) "academic_calendar_synced" else "periodic_worker_heal"
                            )
                            if (calendarUpdated) didForceResync = true
                        }
                    }
                } else {
                    Log.d(TAG, "No remote timetable metadata could be fetched at this time; running local alarm heal")
                    if (app.repository.checkIsOnboardingCompleted()) {
                        com.lectures.core.alarm.AlarmSyncCoordinator.resyncAll(
                            context = appContext,
                            repository = app.repository,
                            force = calendarUpdated,
                            preserveImminentExisting = true,
                            reason = if (calendarUpdated) "academic_calendar_synced" else "periodic_worker_offline_heal"
                        )
                        if (calendarUpdated) didForceResync = true
                    }
                }

                // If entries synced AND calendar updated before we ran the forced resync, didForceResync is already true
                if (calendarUpdated && !didForceResync && app.repository.checkIsOnboardingCompleted()) {
                    com.lectures.core.alarm.AlarmSyncCoordinator.resyncAll(
                        context = appContext,
                        repository = app.repository,
                        force = true,
                        preserveImminentExisting = true,
                        reason = "academic_calendar_synced"
                    )
                }

                // 4. Also check for new App Releases (browser release page check)
                if (checkAppUpdate) {
                    try {
                        val updateResult = com.lectures.core.update.InAppUpdateManager.checkForUpdate(appContext)
                        updateResult.getOrNull()?.let { updateInfo ->
                            val updatePrefs = appContext.getSharedPreferences("app_update_prefs", Context.MODE_PRIVATE)
                            val lastNotifiedCode = updatePrefs.getInt("last_notified_version_code", -1)
                            val lastNotifiedTime = updatePrefs.getLong("last_notified_timestamp", 0L)
                            val now = System.currentTimeMillis()
                            val throttleWindowMs = 36 * 60 * 60 * 1000L // 36 hours throttle window

                            val shouldNotify = app.etagStore.isNotificationsEnabled() && (
                                updateInfo.isMandatory ||
                                updateInfo.versionCode > lastNotifiedCode ||
                                (now - lastNotifiedTime > throttleWindowMs)
                            )

                            if (shouldNotify) {
                                NotificationHelper.showAppUpdateNotification(appContext, updateInfo)
                                updatePrefs.edit()
                                    .putInt("last_notified_version_code", updateInfo.versionCode)
                                    .putLong("last_notified_timestamp", now)
                                    .apply()
                                Log.i(TAG, "Posted app update notification for v${updateInfo.versionName} (code=${updateInfo.versionCode})")
                            } else {
                                Log.d(TAG, "Suppressed app update notification for v${updateInfo.versionName}")
                            }
                        }
                    } catch (e: Exception) {
                        Log.d(TAG, "Periodic app update check skipped: ${e.message}")
                    }
                }

                if (remoteMeta == null && !calendarReachable) {
                    if (runAttemptCount < 2) Result.retry() else Result.failure()
                } else {
                    Result.success()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "Error executing TimetableSyncWorker: ${e.message}", e)
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            }
        }

        private const val MAX_METADATA_BYTES = 64L * 1024L // 64 KB
        private const val MAX_TIMETABLE_EXPORT_BYTES = 5L * 1024L * 1024L // 5 MB

        internal fun isValidEntryCountForReplacement(existingCount: Int, incomingCount: Int): Boolean {
            if (incomingCount <= 0) return false
            return if (existingCount >= 100) {
                incomingCount >= maxOf(100, existingCount / 2)
            } else {
                true
            }
        }

        internal fun fetchFromHttp(appContext: Context): TimetableMetadata? {
            val prefs = appContext.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE)
            val url = prefs.getString(PREF_REMOTE_METADATA_URL, DEFAULT_METADATA_URL)
                ?.takeIf { isAllowedSyncUrl(it) }
                ?: return null

            return try {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", "Lectures-Android-SyncWorker")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.d(TAG, "Remote HTTP check returned code ${response.code}")
                        return null
                    }
                    val body = response.body ?: return null
                    if (body.contentLength() > MAX_METADATA_BYTES) {
                        Log.w(TAG, "Rejected oversized timetable metadata response (${body.contentLength()} bytes)")
                        return null
                    }
                    val source = body.source()
                    if (source.request(MAX_METADATA_BYTES + 1L)) {
                        Log.w(TAG, "Rejected oversized timetable metadata stream (exceeded $MAX_METADATA_BYTES bytes)")
                        return null
                    }
                    val bodyString = source.readUtf8()
                    parseMetadataJson(bodyString)
                }
            } catch (e: Exception) {
                Log.d(TAG, "fetchFromHttp skipped or network unavailable: ${e.message}")
                null
            }
        }

        internal suspend fun syncEntriesFromHttp(
            appContext: Context,
            dataLoader: com.lectures.features.timetable.data.DataLoader,
            db: AppDatabase
        ): Int {
            val prefs = appContext.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE)
            val metadataUrl = prefs.getString(PREF_REMOTE_METADATA_URL, DEFAULT_METADATA_URL) ?: DEFAULT_METADATA_URL
            val exportUrl = prefs.getString(PREF_REMOTE_TIMETABLE_URL, null)
                ?.takeIf { it.isNotBlank() }
                ?: deriveExportUrl(metadataUrl)
            if (!isAllowedSyncUrl(exportUrl)) {
                return 0
            }

            return try {
                val request = Request.Builder()
                    .url(exportUrl)
                    .header("Accept", "application/json")
                    .header("User-Agent", "Lectures-Android-SyncWorker")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.d(TAG, "Remote timetable entries fetch returned code ${response.code}")
                        return 0
                    }
                    val body = response.body ?: return 0
                    if (body.contentLength() > MAX_TIMETABLE_EXPORT_BYTES) {
                        Log.w(TAG, "Rejected oversized timetable export response (${body.contentLength()} bytes)")
                        return 0
                    }
                    val source = body.source()
                    if (source.request(MAX_TIMETABLE_EXPORT_BYTES + 1L)) {
                        Log.w(TAG, "Rejected oversized timetable export stream (exceeded $MAX_TIMETABLE_EXPORT_BYTES bytes)")
                        return 0
                    }
                    val payloadBytes = source.readByteArray()
                    val entries = dataLoader.parseEntriesFromStream(java.io.ByteArrayInputStream(payloadBytes))
                    val existingCount = db.timetableDao().getEntryCount()
                    if (isValidEntryCountForReplacement(existingCount, entries.size)) {
                        dataLoader.replaceTimetableEntries(entries)
                    } else {
                        Log.w(
                            TAG,
                            "Rejected suspicious timetable export count (${entries.size} vs existing $existingCount); keeping cached entries."
                        )
                        0
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "syncEntriesFromHttp failed: ${e.message}")
                0
            }
        }

        internal enum class CalendarSyncResult {
            UNAVAILABLE,
            UP_TO_DATE,
            UPDATED
        }

        private const val MAX_CALENDAR_BYTES = 512L * 1024L // 512 KB

        internal suspend fun syncAcademicCalendar(
            appContext: Context,
            syncRepository: SyncRepository?
        ): CalendarSyncResult {
            val httpJson = fetchCalendarFromHttp(appContext)
            val validHttpJson = httpJson?.takeIf { isValidCalendarJson(it) }
            val validJson = validHttpJson ?: syncRepository?.fetchRemoteAcademicCalendarJson()
                ?.takeIf { isValidCalendarJson(it) }
            if (validJson.isNullOrBlank()) {
                return CalendarSyncResult.UNAVAILABLE
            }
            val updated = com.lectures.features.calendar.AcademicCalendarEngine.applyRemoteJsonIfNewer(appContext, validJson)
            return if (updated) CalendarSyncResult.UPDATED else CalendarSyncResult.UP_TO_DATE
        }

        private fun isValidCalendarJson(json: String): Boolean = runCatching {
            com.lectures.features.calendar.AcademicCalendarEngine.parseConfigJson(json) != null
        }.getOrDefault(false)

        private fun fetchCalendarFromHttp(appContext: Context): String? {
            val prefs = appContext.getSharedPreferences("mustime_sync_prefs", Context.MODE_PRIVATE)
            val metadataUrl = prefs.getString(PREF_REMOTE_METADATA_URL, DEFAULT_METADATA_URL) ?: DEFAULT_METADATA_URL
            val calendarUrl = prefs.getString(PREF_REMOTE_CALENDAR_URL, null)
                ?.takeIf { it.isNotBlank() }
                ?: deriveCalendarUrl(metadataUrl)
            if (!isAllowedSyncUrl(calendarUrl)) {
                return null
            }

            return try {
                val request = Request.Builder()
                    .url(calendarUrl)
                    .header("Accept", "application/json")
                    .header("User-Agent", "Lectures-Android-SyncWorker")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.d(TAG, "Remote academic calendar fetch returned code ${response.code}")
                        return null
                    }
                    val body = response.body ?: return null
                    if (body.contentLength() > MAX_CALENDAR_BYTES) {
                        Log.w(TAG, "Rejected oversized academic calendar response (${body.contentLength()} bytes)")
                        return null
                    }
                    val source = body.source()
                    if (source.request(MAX_CALENDAR_BYTES + 1L)) {
                        Log.w(TAG, "Rejected oversized academic calendar stream (exceeded $MAX_CALENDAR_BYTES bytes)")
                        return null
                    }
                    source.readUtf8().takeIf { it.isNotBlank() }
                }
            } catch (e: Exception) {
                Log.d(TAG, "fetchCalendarFromHttp skipped or network unavailable: ${e.message}")
                null
            }
        }

        internal fun deriveExportUrl(metadataUrl: String): String {
            return if (metadataUrl.endsWith("timetable_metadata.json")) {
                metadataUrl.removeSuffix("timetable_metadata.json") + "timetable_export.json"
            } else {
                DEFAULT_TIMETABLE_EXPORT_URL
            }
        }

        internal fun deriveCalendarUrl(metadataUrl: String): String {
            return if (metadataUrl.endsWith("timetable_metadata.json")) {
                metadataUrl.removeSuffix("timetable_metadata.json") + "academic_calendar.json"
            } else {
                DEFAULT_CALENDAR_URL
            }
        }

        internal fun parseMetadataJson(bodyString: String): TimetableMetadata? {
            return try {
                val obj = JSONObject(bodyString)
                val rawVersion = obj.optString("version_label", obj.optString("version", "Final Timetable"))
                val isExplicitFinal = if (obj.has("is_final")) obj.optBoolean("is_final") else null
                val acadYear = obj.optString("academic_year", com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_ACADEMIC_YEAR)
                val semester = obj.optString("semester", com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_SEMESTER)
                val releaseNotes = if (obj.has("release_notes") && !obj.isNull("release_notes")) {
                    obj.optString("release_notes").ifBlank { null }
                } else null
                val totalSessions = obj.optInt("total_sessions", TimetableMetadata.DEFAULT_TOTAL_SESSIONS)
                val serverTimestamp = when {
                    obj.has("last_updated") -> obj.optLong("last_updated", 0L)
                    obj.has("updated_at") -> obj.optLong("updated_at", 0L)
                    else -> 0L
                }

                val explicitDraftNumber = if (obj.has("draft_number") && !obj.isNull("draft_number")) {
                    obj.optInt("draft_number").takeIf { it > 0 }
                } else null

                val resolved = TimetableVersionResolver.resolve(
                    rawVersion = rawVersion,
                    isExplicitFinal = isExplicitFinal,
                    academicYear = acadYear,
                    semester = semester,
                    releaseNotes = releaseNotes,
                    totalEntries = totalSessions,
                    lastUpdatedMillis = serverTimestamp
                )
                if (!resolved.isFinal && explicitDraftNumber != null) {
                    resolved.copy(draftNumber = explicitDraftNumber)
                } else {
                    resolved
                }
            } catch (_: Exception) {
                null
            }
        }

        internal fun isNewerVersion(local: TimetableMetadata?, remote: TimetableMetadata): Boolean {
            if (local == null) return true
            if (remote.versionLabel != local.versionLabel) return true
            if (remote.draftNumber != null && local.draftNumber != null && remote.draftNumber > local.draftNumber) return true
            if (remote.isFinal && !local.isFinal) return true
            if (remote.academicYear != local.academicYear || remote.semester != local.semester) return true
            if (remote.totalSessions > 0 && remote.totalSessions != local.totalSessions) return true
            if (!remote.releaseNotes.isNullOrBlank() && remote.releaseNotes != local.releaseNotes) return true
            // Only compare timestamps when remote carries an explicit server-side timestamp (> 0)
            if (remote.lastUpdated > 0L && remote.lastUpdated > local.lastUpdated) return true
            return false
        }

        internal fun isAllowedSyncUrl(rawUrl: String?): Boolean {
            if (com.lectures.core.update.InAppUpdateManager.isSecureHttpsUrl(rawUrl)) return true
            val trimmed = rawUrl?.trim().orEmpty()
            if (trimmed.isEmpty()) return false
            return try {
                val uri = android.net.Uri.parse(trimmed)
                uri.scheme.equals("http", ignoreCase = true) &&
                    uri.host?.lowercase(java.util.Locale.ROOT) in setOf("127.0.0.1", "localhost", "::1")
            } catch (_: Exception) {
                false
            }
        }
    }
}
