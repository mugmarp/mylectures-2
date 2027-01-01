package com.lectures.core.analytics

import android.content.Context
import android.os.Build
import android.util.Log
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.util.UUID

/**
 * Essential Analytics & Telemetry Manager.
 *
 * Provides privacy-compliant, essential usage telemetry to monitor:
 * 1. Distinct active vs inactive users (via persistent install UUID + last_active heartbeat)
 * 2. Feature utilization ranking (timetable, vacant room finder, tasks, notes, alarms)
 * 3. Programme coverage and device diagnostic compatibility
 *
 * Fully adheres to Google Play Data Safety policies:
 * - Pseudonymous app installation UUID (no names, emails, phone numbers, or note contents)
 * - Transparent disclosure in Terms & Regulations
 */
class AnalyticsManager(private val context: Context) {
    companion object {
        private const val TAG = "AnalyticsManager"
    }

    private val prefs: android.content.SharedPreferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        context.applicationContext.getSharedPreferences("mustime_analytics", Context.MODE_PRIVATE)
    }

    private val KEY_INSTALL_ID = "telemetry_install_id"
    private val KEY_FIRST_LAUNCH = "telemetry_first_launch"
    private val KEY_LAST_ACTIVE = "telemetry_last_active"
    private val KEY_LAUNCH_COUNT = "telemetry_launch_count"
    private val KEY_FEATURE_COUNTS = "telemetry_feature_counts"
    private val KEY_ENROLLED_PROGRAMME = "telemetry_programme"
    private val KEY_TELEMETRY_ENABLED = "telemetry_enabled"

    private val firestore: FirebaseFirestore? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        if (com.lectures.TimetableApplication.isUnitTestEnvironment()) {
            null
        } else {
            try {
                FirebaseFirestore.getInstance()
            } catch (_: Throwable) {
                null
            }
        }
    }

    private val featureLock = Any()
    private val featureCountsCache = mutableMapOf<String, Int>()
    @Volatile
    private var statsLoaded = false

    private val _featureStats = MutableStateFlow<Map<String, Int>>(emptyMap())
    val featureStats: StateFlow<Map<String, Int>> = _featureStats.asStateFlow()

    private val _telemetryEnabled = MutableStateFlow(true)
    val telemetryEnabled: StateFlow<Boolean> = _telemetryEnabled.asStateFlow()

    init {
        if (com.lectures.TimetableApplication.isUnitTestEnvironment()) {
            warmUpCache()
        }
    }

    fun warmUpCache() {
        synchronized(featureLock) {
            if (statsLoaded) return
            val enabled = prefs.getBoolean(KEY_TELEMETRY_ENABLED, true)
            _telemetryEnabled.value = enabled
            if (enabled) {
                ensureInstallId()
                loadFeatureStatsLocked()
            }
            statsLoaded = true
        }
    }

    fun isTelemetryEnabled(): Boolean = prefs.getBoolean(KEY_TELEMETRY_ENABLED, true)

    fun setTelemetryEnabled(enabled: Boolean) {
        synchronized(featureLock) {
            prefs.edit().putBoolean(KEY_TELEMETRY_ENABLED, enabled).apply()
            if (!enabled) {
                featureCountsCache.clear()
                _featureStats.value = emptyMap()
                prefs.edit()
                    .remove(KEY_INSTALL_ID)
                    .remove(KEY_FIRST_LAUNCH)
                    .remove(KEY_LAST_ACTIVE)
                    .remove(KEY_LAUNCH_COUNT)
                    .remove(KEY_FEATURE_COUNTS)
                    .remove(KEY_ENROLLED_PROGRAMME)
                    .apply()
            } else {
                ensureInstallId()
            }
            _telemetryEnabled.value = enabled
        }
    }

    fun getInstallId(): String {
        synchronized(featureLock) {
            if (!isTelemetryEnabled()) {
                return ""
            }
            return ensureInstallId()
        }
    }

    private fun ensureInstallId(): String {
        var id = prefs.getString(KEY_INSTALL_ID, null)
        if (id.isNullOrBlank()) {
            id = "inst_" + UUID.randomUUID().toString().replace("-", "").take(16)
            val now = System.currentTimeMillis()
            prefs.edit()
                .putString(KEY_INSTALL_ID, id)
                .putLong(KEY_FIRST_LAUNCH, now)
                .putLong(KEY_LAST_ACTIVE, now)
                .putInt(KEY_LAUNCH_COUNT, 0)
                .apply()
        }
        return id
    }

    /**
     * Record app launch and dispatch heartbeat telemetry
     */
    fun recordAppLaunch(programme: String, scope: CoroutineScope) {
        if (!isTelemetryEnabled()) return
        val now = System.currentTimeMillis()
        synchronized(featureLock) {
            val count = prefs.getInt(KEY_LAUNCH_COUNT, 0) + 1
            prefs.edit()
                .putLong(KEY_LAST_ACTIVE, now)
                .putInt(KEY_LAUNCH_COUNT, count)
                .putString(KEY_ENROLLED_PROGRAMME, programme)
                .apply()
        }

        trackFeature("app_launch")
        dispatchHeartbeat(programme, scope)
    }

    /**
     * Track user engagement with a specific feature
     */
    fun trackFeature(featureName: String) {
        if (!isTelemetryEnabled()) return
        synchronized(featureLock) {
            try {
                val updated = (featureCountsCache[featureName] ?: 0) + 1
                featureCountsCache[featureName] = updated
                val snapshot = featureCountsCache.toMap()
                _featureStats.value = snapshot

                val json = JSONObject()
                snapshot.forEach { (k, v) -> json.put(k, v) }
                prefs.edit().putString(KEY_FEATURE_COUNTS, json.toString()).apply()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist feature usage stats for '$featureName'", e)
            }
        }
    }

    fun getFeatureCount(featureName: String): Int {
        return _featureStats.value[featureName] ?: 0
    }

    private fun loadFeatureStats() {
        synchronized(featureLock) {
            loadFeatureStatsLocked()
        }
    }

    private fun loadFeatureStatsLocked() {
        try {
            val jsonStr = prefs.getString(KEY_FEATURE_COUNTS, "{}") ?: "{}"
            val json = JSONObject(jsonStr)
            featureCountsCache.clear()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                featureCountsCache[k] = json.getInt(k)
            }
            _featureStats.value = featureCountsCache.toMap()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load persisted feature usage stats", e)
        }
    }

    internal fun isEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT ?: ""
        val model = Build.MODEL ?: ""
        val hardware = Build.HARDWARE ?: ""
        val product = Build.PRODUCT ?: ""
        val manufacturer = Build.MANUFACTURER ?: ""
        val brand = Build.BRAND ?: ""
        val device = Build.DEVICE ?: ""
        return fingerprint.startsWith("generic")
            || model.contains("google_sdk")
            || model.contains("Emulator", ignoreCase = true)
            || model.contains("Android SDK built for x86")
            || manufacturer.contains("Genymotion", ignoreCase = true)
            || hardware.contains("goldfish")
            || hardware.contains("ranchu")
            || hardware.contains("vbox86")
            || product.contains("sdk_gphone")
            || product.contains("emulator", ignoreCase = true)
            || product.contains("simulator", ignoreCase = true)
            || (brand.startsWith("generic") && device.startsWith("generic"))
    }

    /**
     * Dispatches heartbeat and feature stats to cloud Firestore if available.
     * Skips debug builds and emulators so test sessions never inflate active-user counts.
     * Queues locally when offline with zero disruption to the user experience.
     */
    fun dispatchHeartbeat(programme: String, scope: CoroutineScope) {
        if (!isTelemetryEnabled()) return
        if (com.lectures.BuildConfig.DEBUG || isEmulator()) return
        val store = firestore ?: return
        val installId = getInstallId().take(64)
        if (installId.isBlank()) return
        val firstLaunch = prefs.getLong(KEY_FIRST_LAUNCH, System.currentTimeMillis())
        val launchCount = prefs.getInt(KEY_LAUNCH_COUNT, 1).coerceAtLeast(0)
        val features = _featureStats.value

        scope.launch(Dispatchers.IO) {
            if (!isTelemetryEnabled()) return@launch
            try {
                val telemetryDoc = mutableMapOf<String, Any>(
                    "install_id" to installId,
                    "app_version" to com.lectures.BuildConfig.VERSION_NAME.take(32),
                    "enrolled_programme" to programme.ifBlank { "Unselected" }.take(128),
                    "device_model" to "${Build.MANUFACTURER} ${Build.MODEL}".take(128),
                    "android_version" to (Build.VERSION.RELEASE ?: "Unknown").take(32),
                    "sdk_int" to Build.VERSION.SDK_INT.coerceIn(1, 100),
                    "first_launch_timestamp" to firstLaunch,
                    "last_active_at" to FieldValue.serverTimestamp(),
                    "total_launches" to launchCount,
                    "features_used" to features
                )

                store.collection("user_telemetry")
                    .document(installId)
                    .set(telemetryDoc, SetOptions.merge())
                    .await()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // Safely handles offline mode / unprovisioned backend
            }
        }
    }
}
