package com.lectures.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * Centralized motion tokens and reduced-motion utilities for Lectures.
 * Keeps springs, fades, and directional slides cohesive across mobile and desktop.
 */
object MotionSpec {
    const val THEME_TRANSITION_MS = 220
    const val STATE_COLOR_MS = 180
    const val HOVER_MS = 120
    const val TAB_FADE_IN_MS = 170
    const val TAB_FADE_OUT_MS = 110
    const val SCREEN_ENTER_MS = 230
    const val SCREEN_EXIT_MS = 150
    const val DIALOG_ENTER_MS = 180
    const val RAIL_WIDTH_MS = 200
    const val CHART_BAR_MS = 520

    fun <T> standardSpring(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

    fun <T> bouncyCheckSpring(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)

    fun <T> stateTween(durationMillis: Int = STATE_COLOR_MS, reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(durationMillis = durationMillis)

    fun fadeTransform(
        enterMs: Int = TAB_FADE_IN_MS,
        exitMs: Int = TAB_FADE_OUT_MS,
        reducedMotion: Boolean = false
    ): ContentTransform {
        if (reducedMotion) {
            return EnterTransition.None togetherWith ExitTransition.None
        }
        return fadeIn(animationSpec = tween(enterMs)) togetherWith fadeOut(animationSpec = tween(exitMs))
    }

    fun directionalSlideTransform(
        forward: Boolean,
        reducedMotion: Boolean = false,
        useFadeOnly: Boolean = false
    ): ContentTransform {
        if (reducedMotion) {
            return EnterTransition.None togetherWith ExitTransition.None
        }
        if (useFadeOnly) {
            return fadeTransform(
                enterMs = TAB_FADE_IN_MS,
                exitMs = TAB_FADE_OUT_MS,
                reducedMotion = reducedMotion
            )
        }
        val dir = if (forward) 1 else -1
        return (slideInHorizontally(animationSpec = standardSpring()) { (dir * it * 0.25f).toInt() } +
            fadeIn(animationSpec = tween(SCREEN_ENTER_MS)))
            .togetherWith(
                slideOutHorizontally(animationSpec = standardSpring()) { (-dir * it * 0.18f).toInt() } +
                    fadeOut(animationSpec = tween(SCREEN_EXIT_MS))
            )
    }

    fun tabSlideTransform(
        forward: Boolean,
        reducedMotion: Boolean = false,
        useFadeOnly: Boolean = false
    ): ContentTransform {
        if (reducedMotion) {
            return EnterTransition.None togetherWith ExitTransition.None
        }
        if (useFadeOnly) {
            return fadeTransform(
                enterMs = TAB_FADE_IN_MS,
                exitMs = TAB_FADE_OUT_MS,
                reducedMotion = false
            )
        }
        val dir = if (forward) 1 else -1
        return (slideInHorizontally(animationSpec = standardSpring()) { (dir * it * 0.14f).toInt() } +
            fadeIn(animationSpec = tween(TAB_FADE_IN_MS)))
            .togetherWith(
                slideOutHorizontally(animationSpec = standardSpring()) { (-dir * it * 0.14f).toInt() } +
                    fadeOut(animationSpec = tween(TAB_FADE_OUT_MS))
            )
    }

    fun bannerEnter(reducedMotion: Boolean = false): EnterTransition =
        if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = tween(TAB_FADE_IN_MS))

    fun bannerExit(reducedMotion: Boolean = false): ExitTransition =
        if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = tween(TAB_FADE_OUT_MS))
}

private fun readPrefersReducedMotion(context: android.content.Context): Boolean {
    return try {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale == 0f
    } catch (_: Exception) {
        false
    }
}

/**
 * CompositionLocal populated once at the theme root so downstream composables read
 * reduced-motion preference with zero Binder IPC and zero ContentObserver registrations.
 */
val LocalPrefersReducedMotion = compositionLocalOf { false }

/**
 * Observes `Settings.Global.ANIMATOR_DURATION_SCALE` once for the entire composition tree.
 * Call only from the app root (`AppTheme`) and provide via [LocalPrefersReducedMotion].
 */
@Composable
internal fun rememberPrefersReducedMotionObserver(): Boolean {
    val context = LocalContext.current
    var prefersReducedMotion by remember(context) {
        mutableStateOf(readPrefersReducedMotion(context))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        prefersReducedMotion = readPrefersReducedMotion(context)
    }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                prefersReducedMotion = readPrefersReducedMotion(context)
            }
        }
        runCatching {
            resolver.registerContentObserver(uri, false, observer)
        }
        onDispose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }

    return prefersReducedMotion
}

/**
 * Returns whether the device has animations disabled via Accessibility / Developer Options
 * (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`) from [LocalPrefersReducedMotion].
 */
@Composable
fun rememberPrefersReducedMotion(): Boolean = LocalPrefersReducedMotion.current

/**
 * Shared scale + alpha entrance modifier for modal dialogs and sheets.
 * Respects reducedMotion while keeping phone and desktop modal entrances consistent.
 */
@Composable
fun rememberDialogEntranceModifier(reducedMotion: Boolean = rememberPrefersReducedMotion()): Modifier {
    var entered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(reducedMotion) { entered = true }
    val dialogScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.95f,
        animationSpec = if (reducedMotion) snap() else MotionSpec.standardSpring(),
        label = "dialog_entrance_scale"
    )
    val dialogAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(MotionSpec.DIALOG_ENTER_MS),
        label = "dialog_entrance_alpha"
    )
    return Modifier.graphicsLayer {
        scaleX = dialogScale
        scaleY = dialogScale
        alpha = dialogAlpha
    }
}
