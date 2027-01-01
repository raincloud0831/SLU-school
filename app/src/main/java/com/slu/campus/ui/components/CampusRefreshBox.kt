package com.slu.campus.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val RefreshDistance = 156.dp

/** Only the distance dragged beyond the top counts. A fling never arms refresh. */
internal class RefreshDrag(private val threshold: Float) {
    var distance = 0f
        private set
    private var triggered = false

    fun drag(delta: Float, busy: Boolean, refresh: () -> Unit): Float {
        val previous = distance
        distance = (distance + delta).coerceAtLeast(0f)
        if (distance >= threshold && !triggered) {
            triggered = true
            if (!busy) refresh()
        }
        return distance - previous
    }

    fun finish() {
        distance = 0f
        triggered = false
    }
}

@Composable
internal fun CampusRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val busy by rememberUpdatedState(isRefreshing)
    val refresh by rememberUpdatedState(onRefresh)
    val density = LocalDensity.current
    val threshold = with(density) { RefreshDistance.toPx() }
    val limit = with(density) { 104.dp.toPx() }
    val target = EdgePhysics.offset(threshold, limit)
    var shift by remember { mutableFloatStateOf(0f) }
    val connection = remember(threshold, scope) {
        object : NestedScrollConnection {
            val pull = RefreshDrag(threshold)
            var returnJob: Job? = null

            private fun move(dy: Float): Offset {
                returnJob?.cancel()
                // Re-grab the moving card where it is, but don't credit a previous
                // gesture's remaining stretch towards a new refresh.
                val stretch = EdgePhysics.pull(shift.coerceAtLeast(0f), limit)
                val consumed = dy.coerceAtLeast(-stretch)
                pull.drag(consumed, busy, refresh)
                shift = EdgePhysics.offset(stretch + consumed, limit)
                return Offset(0f, consumed)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y < 0f && shift > 0f)
                    move(available.y) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y > 0.5f)
                    move(available.y) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                val pulled = shift > 0f
                pull.finish()
                if (!pulled) return Velocity.Zero
                val speed = available.y.coerceAtLeast(0f)
                val impact = EdgePhysics.impact(speed, shift, limit)
                returnJob = scope.launch {
                    animate(shift, 0f, impact, EdgePhysics.returnSpec) { y, _ -> shift = y }
                    shift = 0f
                }
                return Velocity(0f, speed)
            }
        }
    }
    Box(modifier.clipToBounds().nestedScroll(connection)) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationY = if (ValueAnimator.areAnimatorsEnabled()) shift else 0f
        }, content = content)
        RefreshProgress(isRefreshing, { shift / target }, Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun RefreshProgress(busy: Boolean, progress: () -> Float, modifier: Modifier) {
    val visible by remember(progress) { androidx.compose.runtime.derivedStateOf { progress() > 0.18f } }
    // Only draw in the space opened above the list, even when requests outlive
    // the gesture or a background sync marks the screen as busy.
    if (!visible) return
    Surface(
        modifier = modifier.size(36.dp).graphicsLayer {
            val amount = progress().coerceIn(0f, 1.15f)
            translationY = ((amount - 1f) * 42f + 6f).dp.toPx()
            alpha = ((amount - 0.18f) * 2f).coerceIn(0f, 1f)
        },
        shape = CircleShape, shadowElevation = 2.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else CircularProgressIndicator(
                progress = { progress().coerceIn(0f, 1f) }, modifier = Modifier.size(20.dp), strokeWidth = 2.dp,
            )
        }
    }
}
