package com.lectures.features.timetable.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class ETagStore(context: Context, prefsName: String = "mustime_settings") {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private val PROGRAMME_KEY = "must_programme"
    private val THEME_DARK_KEY = "theme_dark"
    private val THEME_ACCENT_KEY = "theme_accent"
    private val THEME_MODE_KEY = "theme_mode"
    private val NOTIFICATIONS_ENABLED_KEY = "notifications_enabled"
    private val LAST_SYNC_KEY = "last_sync_time"
    private val ONBOARDING_COMPLETED_KEY = "onboarding_completed"
    private val ACADEMIC_YEAR_KEY = "academic_year"
    private val SEMESTER_KEY = "academic_semester"
    private val TIMETABLE_VERSION_KEY = "timetable_version_label"
    private val TIMETABLE_VERSION_STATUS_KEY = "timetable_version_status"

    private val initialMode = prefs.getString(THEME_MODE_KEY, "LIGHT") ?: "LIGHT"

    fun getThemeMode(): String = prefs.getString(THEME_MODE_KEY, "LIGHT") ?: "LIGHT"

    private val LAST_APPLIED_NIGHT_MODE_KEY = "last_applied_night_mode"
    fun getLastAppliedNightMode(): Int = prefs.getInt(LAST_APPLIED_NIGHT_MODE_KEY, Int.MIN_VALUE)
    fun setLastAppliedNightMode(mode: Int) {
        prefs.edit().putInt(LAST_APPLIED_NIGHT_MODE_KEY, mode).apply()
    }

    private val CLASS_ALARM_LEAD_KEY = "class_alarm_lead_minutes"
    private val TASK_REMINDER_LEAD_KEY = "task_reminder_lead_hours"
    private val ALARM_VIBRATION_KEY = "alarm_vibration"
    private val DAILY_DIGEST_ENABLED_KEY = "daily_digest_enabled"
    private val SETTINGS_UPDATED_AT_KEY = "settings_updated_at"
    private val LAST_CLOUD_SYNC_LABEL_KEY = "last_cloud_sync_label"

    fun getSettingsUpdatedAt(): Long = prefs.getLong(SETTINGS_UPDATED_AT_KEY, 0L)

    fun setSettingsUpdatedAt(timestamp: Long) {
        prefs.edit().putLong(SETTINGS_UPDATED_AT_KEY, timestamp).apply()
    }

    private val _lastCloudSyncLabelPref = MutableStateFlow(
        prefs.getString(LAST_CLOUD_SYNC_LABEL_KEY, null)?.ifBlank { null }
    )
    val lastCloudSyncLabelPref: kotlinx.coroutines.flow.StateFlow<String?> = _lastCloudSyncLabelPref.asStateFlow()

    fun getLastCloudSyncLabel(): String? = _lastCloudSyncLabelPref.value

    fun setLastCloudSyncLabel(label: String?) {
        val normalized = label?.ifBlank { null }
        prefs.edit().apply {
            if (normalized == null) remove(LAST_CLOUD_SYNC_LABEL_KEY)
            else putString(LAST_CLOUD_SYNC_LABEL_KEY, normalized)
        }.apply()
        _lastCloudSyncLabelPref.value = normalized
    }

    private val _timetableVersionPref = MutableStateFlow(prefs.getString(TIMETABLE_VERSION_KEY, "Final Timetable") ?: "Final Timetable")
    val timetableVersionPref: Flow<String> = _timetableVersionPref.asStateFlow()

    private val _timetableStatusPref = MutableStateFlow(prefs.getString(TIMETABLE_VERSION_STATUS_KEY, "Official Final") ?: "Official Final")
    val timetableStatusPref: Flow<String> = _timetableStatusPref.asStateFlow()

    fun getTimetableVersion(): String = prefs.getString(TIMETABLE_VERSION_KEY, "Final Timetable") ?: "Final Timetable"
    fun getTimetableStatus(): String = prefs.getString(TIMETABLE_VERSION_STATUS_KEY, "Official Final") ?: "Official Final"

    suspend fun setTimetableVersion(version: String, status: String = "Active Draft") {
        prefs.edit()
            .putString(TIMETABLE_VERSION_KEY, version)
            .putString(TIMETABLE_VERSION_STATUS_KEY, status)
            .apply()
        _timetableVersionPref.value = version
        _timetableStatusPref.value = status
    }

    private val _academicYearPref = MutableStateFlow(
        prefs.getString(ACADEMIC_YEAR_KEY, com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_ACADEMIC_YEAR)
            ?: com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_ACADEMIC_YEAR
    )
    val academicYearPref: Flow<String> = _academicYearPref.asStateFlow()

    private val _semesterPref = MutableStateFlow(
        prefs.getString(SEMESTER_KEY, com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_SEMESTER)
            ?: com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_SEMESTER
    )
    val semesterPref: Flow<String> = _semesterPref.asStateFlow()

    private val _classAlarmLeadPref = MutableStateFlow(prefs.getInt(CLASS_ALARM_LEAD_KEY, 30))
    val classAlarmLeadPref: Flow<Int> = _classAlarmLeadPref.asStateFlow()

    fun getClassAlarmLeadMinutes(): Int = prefs.getInt(CLASS_ALARM_LEAD_KEY, 30)

    private val _taskReminderLeadPref = MutableStateFlow(prefs.getInt(TASK_REMINDER_LEAD_KEY, 2))
    val taskReminderLeadPref: Flow<Int> = _taskReminderLeadPref.asStateFlow()

    fun getTaskReminderLeadHours(): Int = prefs.getInt(TASK_REMINDER_LEAD_KEY, 2)

    private val _alarmVibrationPref = MutableStateFlow(prefs.getBoolean(ALARM_VIBRATION_KEY, true))
    val alarmVibrationPref: Flow<Boolean> = _alarmVibrationPref.asStateFlow()

    fun isAlarmVibrationEnabled(): Boolean = prefs.getBoolean(ALARM_VIBRATION_KEY, true)

    private val _dailyDigestEnabledPref = MutableStateFlow(prefs.getBoolean(DAILY_DIGEST_ENABLED_KEY, true))
    val dailyDigestEnabledPref: Flow<Boolean> = _dailyDigestEnabledPref.asStateFlow()

    fun isDailyDigestEnabled(): Boolean = prefs.getBoolean(DAILY_DIGEST_ENABLED_KEY, true)

    fun getAcademicYear(): String =
        prefs.getString(ACADEMIC_YEAR_KEY, com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_ACADEMIC_YEAR)
            ?: com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_ACADEMIC_YEAR
    fun getSemester(): String =
        prefs.getString(SEMESTER_KEY, com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_SEMESTER)
            ?: com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_SEMESTER

    suspend fun setAcademicSession(academicYear: String, semester: String) {
        prefs.edit()
            .putString(ACADEMIC_YEAR_KEY, academicYear)
            .putString(SEMESTER_KEY, semester)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _academicYearPref.value = academicYear
        _semesterPref.value = semester
    }

    private val _programmePref = MutableStateFlow<String?>(
        prefs.getString(PROGRAMME_KEY, null)?.ifBlank { null }
    )
    val programmePref: Flow<String?> = _programmePref.asStateFlow()

    fun getSavedProgramme(): String? {
        return prefs.getString(PROGRAMME_KEY, null)?.ifBlank { null }
    }

    fun isOnboardingCompleted(): Boolean {
        return prefs.getBoolean(ONBOARDING_COMPLETED_KEY, false)
    }

    private val _onboardingCompletedPref = MutableStateFlow(prefs.getBoolean(ONBOARDING_COMPLETED_KEY, false))
    val onboardingCompletedPref: Flow<Boolean> = _onboardingCompletedPref.asStateFlow()

    private val _themeModePref = MutableStateFlow(initialMode)
    val themeModePref: Flow<String> = _themeModePref.asStateFlow()

    private val _themeDarkPref = MutableStateFlow(
        when (initialMode) {
            "DARK" -> true
            "LIGHT" -> false
            else -> prefs.getBoolean(THEME_DARK_KEY, false)
        }
    )
    val themeDarkPref: Flow<Boolean> = _themeDarkPref.asStateFlow()

    private val _themeAccentPref = MutableStateFlow(prefs.getInt(THEME_ACCENT_KEY, 0))
    val themeAccentPref: Flow<Int> = _themeAccentPref.asStateFlow()
    fun getThemeAccent(): Int = prefs.getInt(THEME_ACCENT_KEY, 0)

    private val _notificationsEnabledPref = MutableStateFlow(prefs.getBoolean(NOTIFICATIONS_ENABLED_KEY, true))
    val notificationsEnabledPref: Flow<Boolean> = _notificationsEnabledPref.asStateFlow()
    fun isNotificationsEnabled(): Boolean = prefs.getBoolean(NOTIFICATIONS_ENABLED_KEY, true)

    private val _lastSyncPref = MutableStateFlow<String?>(prefs.getString(LAST_SYNC_KEY, "Up to date"))
    val lastSyncPref: Flow<String?> = _lastSyncPref.asStateFlow()

    suspend fun setProgrammePref(programme: String) {
        prefs.edit()
            .putString(PROGRAMME_KEY, programme)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .commit()
        _programmePref.value = programme
    }

    suspend fun setThemeMode(mode: String) {
        val isDark = mode == "DARK"
        prefs.edit()
            .putString(THEME_MODE_KEY, mode)
            .putBoolean(THEME_DARK_KEY, isDark)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _themeModePref.value = mode
        _themeDarkPref.value = isDark
    }

    suspend fun setThemeDark(dark: Boolean) {
        val mode = if (dark) "DARK" else "LIGHT"
        prefs.edit()
            .putString(THEME_MODE_KEY, mode)
            .putBoolean(THEME_DARK_KEY, dark)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _themeDarkPref.value = dark
        _themeModePref.value = mode
    }

    suspend fun setThemeAccent(accent: Int) {
        prefs.edit()
            .putInt(THEME_ACCENT_KEY, accent)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _themeAccentPref.value = accent
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean(NOTIFICATIONS_ENABLED_KEY, enabled)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _notificationsEnabledPref.value = enabled
    }

    suspend fun setClassAlarmLeadMinutes(minutes: Int) {
        prefs.edit()
            .putInt(CLASS_ALARM_LEAD_KEY, minutes)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _classAlarmLeadPref.value = minutes
    }

    suspend fun setTaskReminderLeadHours(hours: Int) {
        prefs.edit()
            .putInt(TASK_REMINDER_LEAD_KEY, hours)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _taskReminderLeadPref.value = hours
    }

    suspend fun setAlarmVibration(vibrate: Boolean) {
        prefs.edit()
            .putBoolean(ALARM_VIBRATION_KEY, vibrate)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _alarmVibrationPref.value = vibrate
    }

    suspend fun setDailyDigestEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean(DAILY_DIGEST_ENABLED_KEY, enabled)
            .putLong(SETTINGS_UPDATED_AT_KEY, System.currentTimeMillis())
            .apply()
        _dailyDigestEnabledPref.value = enabled
    }

    suspend fun setLastSyncTime(timeStr: String) {
        prefs.edit().putString(LAST_SYNC_KEY, timeStr).apply()
        _lastSyncPref.value = timeStr
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(ONBOARDING_COMPLETED_KEY, completed).apply()
        _onboardingCompletedPref.value = completed
    }

    fun hasSeededSampleData(): Boolean {
        return prefs.getBoolean("has_seeded_sample_data", false)
    }

    fun setHasSeededSampleData(seeded: Boolean) {
        prefs.edit().putBoolean("has_seeded_sample_data", seeded).apply()
    }

    private val EXPLICIT_CLASS_ALARM_KEYS = "explicit_class_alarm_keys"

    fun getExplicitClassAlarmKeys(): Set<String> {
        return prefs.getStringSet(EXPLICIT_CLASS_ALARM_KEYS, emptySet())
            ?.toSet()
            ?: emptySet()
    }

    fun isExplicitClassAlarm(naturalKey: String): Boolean {
        if (naturalKey.isBlank()) return false
        return naturalKey in getExplicitClassAlarmKeys()
    }

    fun setExplicitClassAlarm(naturalKey: String, enabled: Boolean) {
        if (naturalKey.isBlank()) return
        val current = HashSet(prefs.getStringSet(EXPLICIT_CLASS_ALARM_KEYS, emptySet()) ?: emptySet())
        val changed = if (enabled) current.add(naturalKey) else current.remove(naturalKey)
        if (changed) {
            prefs.edit().putStringSet(EXPLICIT_CLASS_ALARM_KEYS, current).apply()
        }
    }

    fun pruneExplicitClassAlarmKeys(validKeys: Set<String>) {
        val current = HashSet(prefs.getStringSet(EXPLICIT_CLASS_ALARM_KEYS, emptySet()) ?: emptySet())
        if (current.retainAll(validKeys)) {
            prefs.edit().putStringSet(EXPLICIT_CLASS_ALARM_KEYS, current).apply()
        }
    }

    private val LAST_SYNCED_RELEASE_ID_KEY = "last_synced_release_id"
    private val LAST_SYNCED_CONTENT_HASH_KEY = "last_synced_content_hash"
    private val LAST_SYNCED_BUNDLE_SHA256_KEY = "last_synced_bundle_sha256"
    private val TIMETABLE_SYNC_SOURCE_KEY = "timetable_sync_source"

    fun getLastSyncedReleaseId(): String? =
        prefs.getString(LAST_SYNCED_RELEASE_ID_KEY, null)?.ifBlank { null }

    fun getLastSyncedContentHash(): String? =
        prefs.getString(LAST_SYNCED_CONTENT_HASH_KEY, null)?.ifBlank { null }

    fun getLastSyncedBundleSha256(): String? =
        prefs.getString(LAST_SYNCED_BUNDLE_SHA256_KEY, null)?.ifBlank { null }

    fun setLastSyncedRelease(
        releaseId: String?,
        contentHash: String?,
        bundleSha256: String?
    ) {
        prefs.edit().apply {
            if (releaseId.isNullOrBlank()) remove(LAST_SYNCED_RELEASE_ID_KEY)
            else putString(LAST_SYNCED_RELEASE_ID_KEY, releaseId)
            if (contentHash.isNullOrBlank()) remove(LAST_SYNCED_CONTENT_HASH_KEY)
            else putString(LAST_SYNCED_CONTENT_HASH_KEY, contentHash)
            if (bundleSha256.isNullOrBlank()) remove(LAST_SYNCED_BUNDLE_SHA256_KEY)
            else putString(LAST_SYNCED_BUNDLE_SHA256_KEY, bundleSha256)
        }.apply()
    }

    fun getTimetableSyncSource(): com.lectures.core.sync.TimetableSyncSource =
        com.lectures.core.sync.TimetableSyncSource.fromPrefValue(
            prefs.getString(TIMETABLE_SYNC_SOURCE_KEY, null)
        )

    fun setTimetableSyncSource(source: com.lectures.core.sync.TimetableSyncSource) {
        prefs.edit().putString(TIMETABLE_SYNC_SOURCE_KEY, source.prefValue).apply()
    }
}
