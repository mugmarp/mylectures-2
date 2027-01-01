package com.lectures

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.room.Room
import com.lectures.core.database.AppDatabase
import com.lectures.core.sync.SyncRepository
import com.lectures.features.onboarding.OnboardingDataStore
import com.lectures.features.timetable.data.DataLoader
import com.lectures.features.timetable.data.ETagStore
import com.lectures.features.timetable.data.TimetableRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

class TimetableApplication : Application(), androidx.work.Configuration.Provider {
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.INFO)
            .build()
    companion object {
        private const val TAG = "TimetableApplication"
        internal fun isUnitTestEnvironment(): Boolean =
            System.getProperty("lectures.unitTest") == "true"
    }

    lateinit var database: AppDatabase
    lateinit var etagStore: ETagStore
    lateinit var onboardingDataStore: OnboardingDataStore
    lateinit var repository: TimetableRepository
    lateinit var syncRepository: SyncRepository
    val dataLoader: DataLoader by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DataLoader(this, database)
    }
    val feedbackManager: com.lectures.features.feedback.FeedbackManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        com.lectures.features.feedback.FeedbackManager(this, etagStore)
    }
    val analyticsManager: com.lectures.core.analytics.AnalyticsManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        com.lectures.core.analytics.AnalyticsManager(this)
    }

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isAppInForeground = MutableStateFlow(false)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    private val appStartElapsedMs = SystemClock.elapsedRealtime()

    @Volatile
    private var startedActivitiesCount = 0

    private val firebaseReady = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val firstContentRendered = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val initialDataReady = java.util.concurrent.atomic.AtomicBoolean(false)

    fun notifyFirstContentRendered() {
        firstContentRendered.complete(Unit)
    }

    suspend fun awaitFirebaseReady() {
        firstContentRendered.complete(Unit)
        firebaseReady.await()
    }
    @Volatile
    private var foregroundHousekeepingJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var foregroundSyncJob: kotlinx.coroutines.Job? = null

    override fun onCreate() {
        super.onCreate()

        // Load authoritative academic calendar dates (bundled asset first, then newer cached remote override)
        // on IO thread — DEFAULT_CONFIG already mirrors the bundled asset for instant first-frame rendering.

        database = Room.databaseBuilder(
            this,
            AppDatabase::class.java,
            "mustime_db"
        )
        // First install: copy the prepackaged asset (1304 rows already present)
        // instead of parsing JSON and inserting 1304 rows on the device.
        // Only used when mustime_db does not yet exist; existing installs go
        // through the migrations below as before.
        .createFromAsset(AppDatabase.PREPOPULATED_DB_NAME)
        .addMigrations(
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5,
            AppDatabase.MIGRATION_5_6,
            AppDatabase.MIGRATION_6_7,
            AppDatabase.MIGRATION_7_8,
            AppDatabase.MIGRATION_8_9,
            AppDatabase.MIGRATION_9_10,
            AppDatabase.MIGRATION_10_11,
            AppDatabase.MIGRATION_11_12,
            AppDatabase.MIGRATION_12_13,
            AppDatabase.MIGRATION_13_14
        )
        // Strictly protect all production coursework migrations (v2-v7).
        // Only allow destructive reset for pre-release prototype version 1.
        .fallbackToDestructiveMigrationFrom(true, 1)
        .build()

        etagStore = ETagStore(this)
        onboardingDataStore = OnboardingDataStore(this)

        // Defer FirebaseFirestore.getInstance() until first background sync call
        syncRepository = SyncRepository(database, lazyDefaultFirestore = true)
        repository = TimetableRepository(
            dao = database.timetableDao(),
            eventDao = database.customEventDao(),
            assignmentDao = database.assignmentDao(),
            etagStore = etagStore,
            onboardingDataStore = onboardingDataStore,
            syncRepository = syncRepository,
            folderDao = database.noteFolderDao(),
            attachmentDao = database.noteAttachmentDao()
        )

        if (isUnitTestEnvironment()) {
            firebaseReady.complete(Unit)
        } else {
            // Move all non-frame-critical initialization off the main thread so Activity renders immediately.
            applicationScope.launch {
                // On returning launches, defer asset/prefs/NotificationManager IPC, SQLite seeding checks
                // (DataLoader), and the ~80ms GMS/Play Integrity APK load until after Frames 1-2 render.
                if (etagStore.isOnboardingCompleted()) {
                    kotlinx.coroutines.withTimeoutOrNull(1200L) {
                        firstContentRendered.await()
                    }
                    kotlinx.coroutines.delay(100L)
                }
                com.lectures.features.calendar.AcademicCalendarEngine.loadFromAssets(this@TimetableApplication)
                com.lectures.features.calendar.AcademicCalendarEngine.loadCachedOverride(this@TimetableApplication)
                com.lectures.core.notification.NotificationHelper.createNotificationChannels(this@TimetableApplication)
                ensureInitialDataLoaded()
                Log.d("StartupTrace", "initialDataReady at +${SystemClock.elapsedRealtime() - appStartElapsedMs}ms")

                try {
                    if (com.google.firebase.FirebaseApp.getApps(this@TimetableApplication).isEmpty()) {
                        com.google.firebase.FirebaseApp.initializeApp(this@TimetableApplication)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Firebase initialization skipped or failed", e)
                }

                // Install App Check: Debug provider in debug builds (via reflection so release builds
                // compile cleanly without debug-only artifact on classpath), Play Integrity in release.
                try {
                    val factory = if (BuildConfig.DEBUG) {
                        runCatching {
                            val clazz = Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                            val getInstance = clazz.getMethod("getInstance")
                            getInstance.invoke(null) as com.google.firebase.appcheck.AppCheckProviderFactory
                        }.getOrNull()
                    } else null
                    com.google.firebase.appcheck.FirebaseAppCheck.getInstance()
                        .installAppCheckProviderFactory(
                            factory ?: com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
                        )
                } catch (e: Exception) {
                    Log.w(TAG, "Firebase App Check installation skipped or failed", e)
                } finally {
                    firebaseReady.complete(Unit)
                    Log.d("StartupTrace", "firebaseReady at +${SystemClock.elapsedRealtime() - appStartElapsedMs}ms")
                }

                feedbackManager.warmUpCache()
                analyticsManager.warmUpCache()

                // Defer WorkManager SQLite init outside the early interactive launch window.
                kotlinx.coroutines.delay(4000L)
                schedulePeriodicTimetableSync()
                Log.d("StartupTrace", "workManager scheduled at +${SystemClock.elapsedRealtime() - appStartElapsedMs}ms")
            }
        }

        syncRepository.onRemoteSettingsPulled = {
            if (repository.checkIsOnboardingCompleted()) {
                resyncLocalAlarmsFromSettings(
                    force = true,
                    preserveImminentExisting = true,
                    reason = "remote_settings"
                )
            }
        }

        syncRepository.onUserScheduleDataSynced = {
            if (repository.checkIsOnboardingCompleted()) {
                resyncLocalAlarmsFromSettings(
                    force = true,
                    preserveImminentExisting = true,
                    reason = "remote_user_data"
                )
            }
        }

        syncRepository.onRemoteCalendarPulled = { rawJson ->
            val updated = com.lectures.features.calendar.AcademicCalendarEngine.applyRemoteJsonIfNewer(this, rawJson)
            if (updated && repository.checkIsOnboardingCompleted()) {
                resyncLocalAlarmsFromSettings(
                    force = true,
                    preserveImminentExisting = true,
                    reason = "remote_academic_calendar"
                )
            }
        }

        syncRepository.onRemoteTimetableReleasePulled = { release ->
            com.lectures.core.sync.TimetableSyncWorker.applyRemoteReleaseTrigger(this, release)
        }

        // Bind live Firestore listeners strictly while a UI Activity is in the foreground,
        // waiting for App Check installation and initial UI render before streaming updates.
        applicationScope.launch {
            firebaseReady.await()
            combine(
                isAppInForeground,
                com.lectures.core.auth.AuthRepository.getInstance().currentUser
            ) { inForeground, user ->
                inForeground to user
            }
                .distinctUntilChanged()
                .collect { (inForeground, user) ->
                    foregroundSyncJob?.cancel()
                    if (inForeground) {
                        foregroundSyncJob = applicationScope.launch {
                            if (!isUnitTestEnvironment()) {
                                kotlinx.coroutines.delay(400L)
                            }
                            if (!_isAppInForeground.value) return@launch
                            val syncSource = etagStore.getTimetableSyncSource()
                            val enableTimetableListener =
                                syncSource != com.lectures.core.sync.TimetableSyncSource.GITHUB_ONLY
                            val useLegacyCollection =
                                syncSource == com.lectures.core.sync.TimetableSyncSource.FIRESTORE_COLLECTION
                            Log.d("StartupTrace", "attaching Firestore listeners at +${SystemClock.elapsedRealtime() - appStartElapsedMs}ms (signedIn=${user != null})")
                            if (enableTimetableListener) {
                                syncRepository.startTimetableSync(
                                    scope = applicationScope,
                                    useLegacyCollectionListener = useLegacyCollection
                                )
                            } else {
                                syncRepository.stopTimetableSync()
                            }
                            if (user != null) {
                                syncRepository.startAllSync(
                                    userId = user.uid,
                                    scope = applicationScope,
                                    settingsManager = repository.userSettingsSyncManager,
                                    startTimetableListener = enableTimetableListener,
                                    useLegacyTimetableCollection = useLegacyCollection
                                )
                            } else {
                                syncRepository.stopUserSync()
                            }
                        }
                    } else {
                        syncRepository.stopAllSync()
                    }
                }
        }

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

            override fun onActivityStarted(activity: Activity) {
                val wasBackgrounded = startedActivitiesCount == 0
                startedActivitiesCount++
                if (wasBackgrounded && !_isAppInForeground.value) {
                    _isAppInForeground.value = true
                    onForegroundEntered()
                }
            }

            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}

            override fun onActivityStopped(activity: Activity) {
                startedActivitiesCount = (startedActivitiesCount - 1).coerceAtLeast(0)
                if (startedActivitiesCount == 0 && !activity.isChangingConfigurations) {
                    _isAppInForeground.value = false
                    onForegroundExited()
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private suspend fun ensureInitialDataLoaded() {
        if (initialDataReady.compareAndSet(false, true)) {
            try {
                dataLoader.loadInitialDataIfNeeded()
            } catch (e: Exception) {
                initialDataReady.set(false)
                Log.w(TAG, "Initial data load failed", e)
            }
        }
    }

    private fun onForegroundEntered() {
        foregroundHousekeepingJob?.cancel()
        foregroundHousekeepingJob = applicationScope.launch {
            // Let the initial frame and Room timetable query settle before running housekeeping I/O.
            if (!isUnitTestEnvironment()) {
                kotlinx.coroutines.delay(1500L)
            }
            if (!_isAppInForeground.value) return@launch
            ensureInitialDataLoaded()
            firebaseReady.await()
            Log.d("StartupTrace", "foreground housekeeping start at +${SystemClock.elapsedRealtime() - appStartElapsedMs}ms")
            feedbackManager.flushPendingSubmissions()
            analyticsManager.warmUpCache()
            val prog = etagStore.getSavedProgramme() ?: ""
            analyticsManager.recordAppLaunch(prog, this)
            if (repository.checkIsOnboardingCompleted()) {
                resyncLocalAlarmsFromSettings(
                    force = false,
                    preserveImminentExisting = true,
                    reason = "app_foreground"
                )
            }
            Log.d("StartupTrace", "foreground housekeeping end at +${SystemClock.elapsedRealtime() - appStartElapsedMs}ms")
        }
    }

    private fun onForegroundExited() {
        foregroundHousekeepingJob?.cancel()
        foregroundSyncJob?.cancel()
        syncRepository.stopAllSync()
    }

    suspend fun resyncLocalAlarmsFromSettings(
        force: Boolean = false,
        preserveImminentExisting: Boolean = false,
        reason: String = "app_launch"
    ) {
        com.lectures.core.alarm.AlarmSyncCoordinator.resyncAll(
            context = this,
            repository = repository,
            force = force,
            preserveImminentExisting = preserveImminentExisting,
            reason = reason
        )
    }

    private fun schedulePeriodicTimetableSync() {
        try {
            val constraints = androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .build()

            val syncRequest = androidx.work.PeriodicWorkRequestBuilder<com.lectures.core.sync.TimetableSyncWorker>(
                12, java.util.concurrent.TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .build()

            androidx.work.WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                com.lectures.core.sync.TimetableSyncWorker.WORK_NAME,
                androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                syncRequest
            )
            if (BuildConfig.DEBUG) {
                android.util.Log.d("TimetableApplication", "Periodic timetable sync worker enqueued (12h interval)")
            }
        } catch (e: Exception) {
            android.util.Log.e("TimetableApplication", "Failed to schedule TimetableSyncWorker: ${e.message}")
        }
    }
}
