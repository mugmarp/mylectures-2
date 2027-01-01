package com.lectures

import android.app.UiModeManager
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.lifecycle.lifecycleScope
import com.lectures.core.notification.NotificationHelper
import com.lectures.ui.AppTheme
import com.lectures.ui.LocalAppTheme
import com.lectures.ui.MainScaffold
import com.lectures.ui.ThemeMode
import com.lectures.ui.TimetableNotificationDeepLink
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingUpdateInfo by androidx.compose.runtime.mutableStateOf<com.lectures.core.update.AppUpdateInfo?>(null)

    // Notification taps emit (navTab, taskId) pairs that MainScaffold consumes.
    // replay = 1 ensures cold-start intent events are retained until MainScaffold subscribes.
    private val notificationIntentFlow = MutableSharedFlow<Pair<Int, Long?>>(
        replay = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    private val timetableDeepLinkFlow = MutableSharedFlow<TimetableNotificationDeepLink>(
        replay = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )

    companion object {
        private const val STATE_UPDATE_VERSION_CODE = "state_update_version_code"
        private const val STATE_UPDATE_VERSION_NAME = "state_update_version_name"
        private const val STATE_UPDATE_RELEASE_NOTES = "state_update_release_notes"
        private const val STATE_UPDATE_DOWNLOAD_URL = "state_update_download_url"
        private const val STATE_UPDATE_FILE_SIZE = "state_update_file_size"
        private const val STATE_UPDATE_SHA256 = "state_update_sha256"
        private const val STATE_UPDATE_IS_MANDATORY = "state_update_is_mandatory"
        private const val STATE_UPDATE_PUBLISHED_AT = "state_update_published_at"
        private const val STATE_UPDATE_HAS_EXPLICIT_CODE = "state_update_has_explicit_code"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val startupEtagStore = (application as? TimetableApplication)?.etagStore
        val startupSavedMode = runCatching {
            ThemeMode.valueOf((startupEtagStore?.getThemeMode() ?: "LIGHT").uppercase(java.util.Locale.ROOT))
        }.getOrDefault(ThemeMode.LIGHT)
        val systemNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        var initialAppliedNightMode: Int? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val savedMode = startupSavedMode
            val etagStore = startupEtagStore
            val targetNightMode = when (savedMode) {
                ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            }
            initialAppliedNightMode = targetNightMode
            // Guard against stale Auto Backup values or OS-reset per-app night mode:
            // re-register whenever the active configuration disagrees with the saved theme.
            val nightMismatch = (targetNightMode == UiModeManager.MODE_NIGHT_NO && systemNight) ||
                (targetNightMode == UiModeManager.MODE_NIGHT_YES && !systemNight)
            if (nightMismatch || etagStore == null || etagStore.getLastAppliedNightMode() != targetNightMode) {
                runCatching {
                    getSystemService(UiModeManager::class.java)?.setApplicationNightMode(targetNightMode)
                    etagStore?.setLastAppliedNightMode(targetNightMode)
                }
            }
        }
        val splashScreen = installSplashScreen()
        splashScreen.setOnExitAnimationListener { splashScreenView ->
            val prefersReducedMotion = runCatching {
                android.provider.Settings.Global.getFloat(
                    contentResolver,
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) == 0f
            }.getOrDefault(false)
            if (prefersReducedMotion) {
                runCatching { splashScreenView.remove() }
                Log.d("StartupTrace", "splash removed (reduced motion)")
                return@setOnExitAnimationListener
            }
            val removed = java.util.concurrent.atomic.AtomicBoolean(false)
            lateinit var fallbackRemove: Runnable
            val removeSplashOnce = {
                if (removed.compareAndSet(false, true)) {
                    splashScreenView.view.removeCallbacks(fallbackRemove)
                    runCatching { splashScreenView.remove() }
                    Log.d("StartupTrace", "splash removed")
                }
            }
            fallbackRemove = Runnable { removeSplashOnce() }
            // Safety fallback guarantees the overlay cannot remain stuck intercepting touches
            // if the exit animation is canceled or dropped during a startup pause/config change.
            splashScreenView.view.postDelayed(fallbackRemove, 180L)
            val iconView = splashScreenView.iconView
            splashScreenView.view.animate()
                .alpha(0f)
                .setDuration(80L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .setListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) = removeSplashOnce()
                    override fun onAnimationCancel(animation: android.animation.Animator) = removeSplashOnce()
                })
                .start()
            iconView?.animate()
                ?.scaleX(1.04f)
                ?.scaleY(1.04f)
                ?.alpha(0f)
                ?.setDuration(70L)
                ?.start()
        }
        Log.d("StartupTrace", "MainActivity.onCreate start")
        super.onCreate(savedInstanceState)
        val initialWindowDark = when (startupSavedMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemNight
        }
        window.setBackgroundDrawable(
            ColorDrawable(if (initialWindowDark) 0xFF101216.toInt() else 0xFFF8FAFC.toInt())
        )
        enableEdgeToEdge(
            statusBarStyle = if (initialWindowDark) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            },
            navigationBarStyle = if (initialWindowDark) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            }
        )

        if (savedInstanceState == null) {
            // Process notification intent extras on cold start only (never replay across rotation).
            handleNotificationIntent(intent)
        } else {
            val savedVersionCode = savedInstanceState.getInt(STATE_UPDATE_VERSION_CODE, 0)
            val savedUrl = savedInstanceState.getString(STATE_UPDATE_DOWNLOAD_URL, "")
            if (savedVersionCode > 0 && savedUrl.isNotBlank()) {
                pendingUpdateInfo = com.lectures.core.update.AppUpdateInfo(
                    versionCode = savedVersionCode,
                    versionName = savedInstanceState.getString(STATE_UPDATE_VERSION_NAME, ""),
                    releaseNotes = savedInstanceState.getString(STATE_UPDATE_RELEASE_NOTES, ""),
                    downloadUrl = savedUrl,
                    fileSizeBytes = savedInstanceState.getLong(STATE_UPDATE_FILE_SIZE, 0L),
                    sha256 = savedInstanceState.getString(STATE_UPDATE_SHA256),
                    isMandatory = savedInstanceState.getBoolean(STATE_UPDATE_IS_MANDATORY, false),
                    publishedAt = savedInstanceState.getString(STATE_UPDATE_PUBLISHED_AT),
                    hasExplicitVersionCode = savedInstanceState.getBoolean(STATE_UPDATE_HAS_EXPLICIT_CODE, true)
                )
            }
        }

        setContent {
            val app = application as? TimetableApplication
            val repo = app?.repository
            val initialThemeModeStr = startupSavedMode.name
            val initialAccentIndex = remember { repo?.etagStore?.getThemeAccent() ?: 0 }
            val themeModeStr by (repo?.themeModePref ?: flowOf(initialThemeModeStr)).collectAsStateWithLifecycle(initialValue = initialThemeModeStr)
            val accentIndex by (repo?.themeAccentPref ?: flowOf(initialAccentIndex)).collectAsStateWithLifecycle(initialValue = initialAccentIndex)

            val themeMode = remember(themeModeStr) {
                try {
                    ThemeMode.valueOf(themeModeStr.uppercase(java.util.Locale.ROOT))
                } catch (e: Exception) {
                    ThemeMode.LIGHT
                }
            }

            AppTheme(
                themeMode = themeMode,
                accentIndex = accentIndex
            ) {
                val isDarkEffective = LocalAppTheme.current.isDark
                val lastAppliedMode = remember { androidx.compose.runtime.mutableStateOf(initialAppliedNightMode) }
                LaunchedEffect(themeMode) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val targetNightMode = when (themeMode) {
                            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                        }
                        if (lastAppliedMode.value != targetNightMode) {
                            val uiModeManager = getSystemService(UiModeManager::class.java)
                            runCatching {
                                uiModeManager?.setApplicationNightMode(targetNightMode)
                                app?.etagStore?.setLastAppliedNightMode(targetNightMode)
                                lastAppliedMode.value = targetNightMode
                            }
                        }
                    }
                }
                val lastAppliedWindowDark = remember { androidx.compose.runtime.mutableStateOf(initialWindowDark) }
                DisposableEffect(isDarkEffective) {
                    if (lastAppliedWindowDark.value != isDarkEffective) {
                        window.setBackgroundDrawable(
                            ColorDrawable(
                                if (isDarkEffective) 0xFF101216.toInt() else 0xFFF8FAFC.toInt()
                            )
                        )
                        enableEdgeToEdge(
                            statusBarStyle = if (isDarkEffective) {
                                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                            } else {
                                SystemBarStyle.light(
                                    android.graphics.Color.TRANSPARENT,
                                    android.graphics.Color.TRANSPARENT
                                )
                            },
                            navigationBarStyle = if (isDarkEffective) {
                                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                            } else {
                                SystemBarStyle.light(
                                    android.graphics.Color.TRANSPARENT,
                                    android.graphics.Color.TRANSPARENT
                                )
                            }
                        )
                        lastAppliedWindowDark.value = isDarkEffective
                    }
                    onDispose {}
                }

                MainScaffold(
                    initialTab = 0,
                    notificationIntentFlow = notificationIntentFlow,
                    timetableDeepLinkFlow = timetableDeepLinkFlow
                )

                pendingUpdateInfo?.let { updateInfo ->
                    com.lectures.core.update.AppUpdateDialog(
                        updateInfo = updateInfo,
                        onDismiss = {
                            pendingUpdateInfo = null
                        }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingUpdateInfo?.let { info ->
            outState.putInt(STATE_UPDATE_VERSION_CODE, info.versionCode)
            outState.putString(STATE_UPDATE_VERSION_NAME, info.versionName)
            outState.putString(STATE_UPDATE_RELEASE_NOTES, info.releaseNotes)
            outState.putString(STATE_UPDATE_DOWNLOAD_URL, info.downloadUrl)
            outState.putLong(STATE_UPDATE_FILE_SIZE, info.fileSizeBytes)
            outState.putString(STATE_UPDATE_SHA256, info.sha256)
            outState.putBoolean(STATE_UPDATE_IS_MANDATORY, info.isMandatory)
            outState.putString(STATE_UPDATE_PUBLISHED_AT, info.publishedAt)
            outState.putBoolean(STATE_UPDATE_HAS_EXPLICIT_CODE, info.hasExplicitVersionCode)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra("EXTRA_SHOW_UPDATE_DIALOG", false)) {
            val versionCode = intent.getIntExtra("EXTRA_UPDATE_VERSION_CODE", 0)
            val versionName = intent.getStringExtra("EXTRA_UPDATE_VERSION_NAME") ?: ""
            val releaseNotes = intent.getStringExtra("EXTRA_UPDATE_RELEASE_NOTES") ?: ""
            val downloadUrl = intent.getStringExtra("EXTRA_UPDATE_DOWNLOAD_URL") ?: ""
            val fileSizeBytes = intent.getLongExtra("EXTRA_UPDATE_FILE_SIZE", 0L)
            val sha256 = intent.getStringExtra("EXTRA_UPDATE_SHA256")
            val isMandatory = intent.getBooleanExtra("EXTRA_UPDATE_IS_MANDATORY", false)
            val hasExplicitVersionCode = intent.getBooleanExtra("EXTRA_UPDATE_HAS_EXPLICIT_CODE", true)

            if (versionCode > 0 && downloadUrl.isNotBlank()) {
                val isNewer = com.lectures.core.update.InAppUpdateManager.isNewerRelease(
                    remoteVersionName = versionName,
                    remoteVersionCode = versionCode,
                    localVersionName = BuildConfig.VERSION_NAME,
                    localVersionCode = BuildConfig.VERSION_CODE,
                    remoteHasExplicitVersionCode = hasExplicitVersionCode
                )
                if (isNewer) {
                    pendingUpdateInfo = com.lectures.core.update.AppUpdateInfo(
                        versionCode = versionCode,
                        versionName = versionName,
                        releaseNotes = releaseNotes,
                        downloadUrl = downloadUrl,
                        fileSizeBytes = fileSizeBytes,
                        sha256 = sha256,
                        isMandatory = isMandatory,
                        hasExplicitVersionCode = hasExplicitVersionCode
                    )
                }
            }
        }

        val navTab = intent.getIntExtra(NotificationHelper.EXTRA_NAV_TAB, -1)
        val taskId = intent.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L).takeIf { it != -1L }
        val dayOfWeek = intent.getStringExtra(NotificationHelper.EXTRA_DAY_OF_WEEK)?.takeIf { it.isNotBlank() }
        val lectureKey = intent.getStringExtra(NotificationHelper.EXTRA_LECTURE_KEY)?.takeIf { it.isNotBlank() }
        val customEventId = intent.getLongExtra(NotificationHelper.EXTRA_CUSTOM_EVENT_ID, -1L).takeIf { it > 0L }
        if (navTab != -1) {
            notificationIntentFlow.tryEmit(navTab to taskId)
            if (navTab == 0 && (dayOfWeek != null || lectureKey != null || customEventId != null)) {
                timetableDeepLinkFlow.tryEmit(
                    TimetableNotificationDeepLink(
                        dayOfWeek = dayOfWeek,
                        lectureKey = lectureKey,
                        customEventId = customEventId
                    )
                )
            }
        }
    }
}
