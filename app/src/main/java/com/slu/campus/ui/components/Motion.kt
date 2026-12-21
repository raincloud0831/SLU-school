package com.slu.campus.ui.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Shared motion tokens and transitions for SLU Campus.
 *
 * Every transition uses crisp ease-out timing (150ms-240ms) and is strictly finite
 * (no idle infinite loops), keeping the UI responsive, battery-friendly, and
 * deterministic under Compose UI tests.
 */
object CampusMotion {
    val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    const val QUICK_MS = 160
    const val STANDARD_MS = 220
    const val MEDIUM_MS = 250

    fun detailTransition(forward: Boolean): ContentTransform = if (forward) {
        (slideInHorizontally(tween(STANDARD_MS, easing = EaseOut)) { it / 6 } +
            fadeIn(tween(STANDARD_MS, easing = EaseOut)))
            .togetherWith(
                slideOutHorizontally(tween(STANDARD_MS, easing = EaseOut)) { -it / 14 } +
                    fadeOut(tween(150, easing = EaseOut)),
            )
    } else {
        (slideInHorizontally(tween(STANDARD_MS, easing = EaseOut)) { -it / 12 } +
            fadeIn(tween(STANDARD_MS, easing = EaseOut)))
            .togetherWith(
                slideOutHorizontally(tween(STANDARD_MS, easing = EaseOut)) { it / 6 } +
                    fadeOut(tween(160, easing = EaseOut)),
            )
    }

    fun stateCrossfade(): ContentTransform =
        (fadeIn(tween(STANDARD_MS, easing = EaseOut)) +
            scaleIn(initialScale = 0.98f, animationSpec = tween(STANDARD_MS, easing = EaseOut)))
            .togetherWith(
                fadeOut(tween(140, easing = EaseOut)) +
                    scaleOut(targetScale = 0.99f, animationSpec = tween(140, easing = EaseOut)),
            )

    fun tabSlideTransition(direction: Int): ContentTransform {
        val sign = if (direction >= 0) 1 else -1
        return ContentTransform(
            targetContentEnter = slideInHorizontally(tween(STANDARD_MS, easing = EaseOut)) { sign * (it / 10) } +
                fadeIn(tween(STANDARD_MS, easing = EaseOut)),
            initialContentExit = slideOutHorizontally(tween(180, easing = EaseOut)) { -sign * (it / 12) } +
                fadeOut(tween(150, easing = EaseOut)),
            sizeTransform = SizeTransform(clip = false),
        )
    }

    fun weekSlideTransition(direction: Int): ContentTransform {
        val sign = if (direction >= 0) 1 else -1
        return (slideInHorizontally(tween(STANDARD_MS, easing = EaseOut)) { sign * (it / 5) } +
            fadeIn(tween(STANDARD_MS, easing = EaseOut)))
            .togetherWith(
                slideOutHorizontally(tween(170, easing = EaseOut)) { -sign * (it / 6) } +
                    fadeOut(tween(150, easing = EaseOut)),
            )
    }

    fun expandVertical(): EnterTransition =
        expandVertically(
            animationSpec = tween(STANDARD_MS, easing = EaseOut),
            expandFrom = Alignment.Top,
        ) + fadeIn(tween(STANDARD_MS, easing = EaseOut))

    fun shrinkVertical(): ExitTransition =
        shrinkVertically(
            animationSpec = tween(180, easing = EaseOut),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(tween(140, easing = EaseOut))
}

/** Subtle spring-like press feedback for cards, pills, and action buttons. */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.975f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "pressScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
