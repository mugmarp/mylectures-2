package com.lectures.features.onboarding

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.onboardingDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mustime_onboarding_preferences"
)

/**
 * DataStore manager for persisting onboarding and first-launch state.
 * Uses AndroidX Jetpack DataStore Preferences to ensure thread-safe,
 * non-blocking persistence across application restarts.
 */
class OnboardingDataStore(
    private val context: Context,
    private val customDataStore: DataStore<Preferences>? = null
) {
    companion object {
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val KEY_PROGRAMME = stringPreferencesKey("must_programme")
        val KEY_NOTES_EXPLORER_MODE = stringPreferencesKey("notes_explorer_mode")
        val KEY_EXPANDED_FOLDER_IDS = stringSetPreferencesKey("notes_expanded_folder_ids")
        val KEY_ACTIVE_FOLDER_FILTER = stringPreferencesKey("notes_active_folder_filter")
        private const val LEGACY_PREFS_NAME = "mustime_settings"
        private const val LEGACY_ONBOARDING_KEY = "onboarding_completed"
        private const val LEGACY_PROGRAMME_KEY = "must_programme"
    }

    private val appContext = context.applicationContext

    private val dataStore: DataStore<Preferences>
        get() = customDataStore ?: appContext.onboardingDataStore

    private val legacyPrefs
        get() = appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Flow emitting the persisted programme from DataStore, if set.
     */
    val programmeFlow: Flow<String?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[KEY_PROGRAMME]?.ifBlank { null }
                ?: legacyPrefs.getString(LEGACY_PROGRAMME_KEY, null)?.ifBlank { null }
        }
        .distinctUntilChanged()

    suspend fun setProgramme(programme: String) {
        dataStore.edit { preferences ->
            preferences[KEY_PROGRAMME] = programme
        }
        legacyPrefs.edit().putString(LEGACY_PROGRAMME_KEY, programme).apply()
    }

    /**
     * Flow emitting true when onboarding has been completed, or false on first launch.
     */
    val isOnboardingCompleted: Flow<Boolean> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[KEY_ONBOARDING_COMPLETED]
                ?: legacyPrefs.getBoolean(LEGACY_ONBOARDING_KEY, false)
        }
        .distinctUntilChanged()

    /**
     * Persist the onboarding completion state into DataStore and mirror to SharedPreferences
     * so synchronous startup checks never drift out of sync.
     */
    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_ONBOARDING_COMPLETED] = completed
        }
        legacyPrefs.edit().putBoolean(LEGACY_ONBOARDING_KEY, completed).apply()
    }

    /**
     * One-shot check of whether onboarding was already completed.
     */
    suspend fun checkIsOnboardingCompleted(): Boolean {
        return try {
            isOnboardingCompleted.first()
        } catch (e: Exception) {
            legacyPrefs.getBoolean(LEGACY_ONBOARDING_KEY, false)
        }
    }

    /**
     * Reset onboarding state back to first launch (useful for settings / testing).
     */
    suspend fun resetOnboarding() {
        setOnboardingCompleted(false)
    }

    /** Local-only explorer mode (`FOLDERS` or `COURSES`) so devices never fight over view mode. */
    val notesExplorerModeFlow: Flow<String> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs -> prefs[KEY_NOTES_EXPLORER_MODE] ?: "FOLDERS" }
        .distinctUntilChanged()

    suspend fun setNotesExplorerMode(mode: String) {
        dataStore.edit { prefs -> prefs[KEY_NOTES_EXPLORER_MODE] = mode }
    }

    /** Local-only set of expanded folder IDs so opening a folder on desktop never alters mobile. */
    val expandedFolderIdsFlow: Flow<Set<String>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs -> prefs[KEY_EXPANDED_FOLDER_IDS] ?: emptySet() }
        .distinctUntilChanged()

    suspend fun setExpandedFolderIds(ids: Set<String>) {
        dataStore.edit { prefs -> prefs[KEY_EXPANDED_FOLDER_IDS] = ids }
    }

    /** Local-only last selected folder filter key (`null` when unset). */
    val activeFolderFilterFlow: Flow<String?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs -> prefs[KEY_ACTIVE_FOLDER_FILTER]?.ifBlank { null } }
        .distinctUntilChanged()

    suspend fun setActiveFolderFilter(filter: String?) {
        dataStore.edit { prefs ->
            if (filter.isNullOrBlank()) {
                prefs.remove(KEY_ACTIVE_FOLDER_FILTER)
            } else {
                prefs[KEY_ACTIVE_FOLDER_FILTER] = filter
            }
        }
    }
}
