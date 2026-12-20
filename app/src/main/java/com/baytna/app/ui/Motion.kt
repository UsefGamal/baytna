package com.baytna.app.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Motion helpers. Every animation in the app goes through these, so "Remove animations" in system settings
 * (animator duration scale 0) turns all of them off in one place: the end state shows at once.
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** A bar's fill fraction that grows from zero to [target] with a soft spring the first time it is shown. */
@Composable
fun animatedFraction(target: Float): Float {
    val reduce = rememberReduceMotion()
    val clamped = target.coerceIn(0f, 1f)
    val anim = remember { Animatable(if (reduce) clamped else 0f) }
    LaunchedEffect(clamped, reduce) {
        if (reduce) anim.snapTo(clamped)
        else anim.animateTo(clamped, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow))
    }
    return anim.value
}

/**
 * Shows [text] and rolls it up when [value] rises and down when it falls, so the direction of a change is visible.
 * Nothing moves while amounts are hidden (the mask never changes) or when animations are off.
 */
@Composable
fun RollingText(value: Long, text: String, content: @Composable (String) -> Unit) {
    val reduce = rememberReduceMotion()
    if (reduce || LocalHideAmounts.current) {
        content(text)
        return
    }
    AnimatedContent(
        targetState = value to text,
        transitionSpec = {
            val up = targetState.first >= initialState.first
            val sign = if (up) 1 else -1
            (slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { h -> sign * h } + fadeIn())
                .togetherWith(slideOutVertically(spring(stiffness = Spring.StiffnessMediumLow)) { h -> -sign * h } + fadeOut())
        },
        label = "rolling",
    ) { (_, shown) -> content(shown) }
}

/** One confirm tick for a completed action (save). One haptic per action, never while scrolling. */
@Composable
fun rememberConfirmHaptic(): () -> Unit {
    val haptics = LocalHapticFeedback.current
    return remember(haptics) { { haptics.performHapticFeedback(HapticFeedbackType.Confirm) } }
}

/** Scopes for card-to-page transitions; null outside the NavHost (previews, widgets), where cards stay still. */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Lets the same element on two screens (an account card and its page) morph into each other on navigation. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCard(key: String): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val nav = LocalNavAnimatedScope.current ?: return this
    if (rememberReduceMotion()) return this
    return with(shared) {
        this@sharedCard.sharedBounds(rememberSharedContentState(key), animatedVisibilityScope = nav)
    }
}
