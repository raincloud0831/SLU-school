package com.slu.campus.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/** Distances are pixels, velocities are pixels/second. The viewport defines the scale. */
internal object EdgePhysics {
    private const val DRAG = 0.54f
    private const val MAX_SPEED = 19f
    val returnSpec = spring(dampingRatio = 0.75f, stiffness = 315f, visibilityThreshold = 0.45f)

    fun offset(pull: Float, limit: Float): Float =
        pull * DRAG / (1f + abs(pull) * DRAG / limit)

    fun pull(offset: Float, limit: Float): Float =
        offset / (DRAG * (1f - abs(offset) / limit).coerceAtLeast(0.01f))

    fun impact(speed: Float, offset: Float, limit: Float): Float {
        val fraction = if (speed * offset > 0f) (1f - abs(offset) / limit).coerceIn(0f, 1f) else 1f
        val ratio = speed / (MAX_SPEED * limit)
        return speed * fraction * fraction / sqrt(1f + ratio * ratio)
    }
}

internal data class ElasticOverscrollFactory(private val platform: OverscrollFactory) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = ElasticOverscroll(platform)
}

/** A scrollable owns exactly one effect. Let nested parents (including refresh) consume first. */
private class ElasticOverscroll(platform: OverscrollFactory) : OverscrollEffect {
    override val node = EffectNode(platform)

    class EffectNode(private val platform: OverscrollFactory) : DelegatingNode() {
        val vertical = delegate(EdgeNode())
        var horizontal: OverscrollEffect? = null
        fun horizontalEffect(): OverscrollEffect = horizontal ?: platform.createOverscrollEffect().also {
            delegate(it.node)
            horizontal = it
        }
    }
    private val edge get() = node.vertical
    override val isInProgress: Boolean
        get() = edge.active || node.horizontal?.isInProgress == true

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        if (delta.x != 0f && delta.y == 0f || node.horizontal != null) {
            return node.horizontalEffect().applyToScroll(delta, source, performScroll)
        }
        if (source != NestedScrollSource.UserInput || !edge.enabled) return performScroll(delta)
        val released = edge.unwind(delta.y)
        val remaining = delta.copy(y = delta.y - released)
        val consumed = performScroll(remaining)
        val extra = remaining.y - consumed.y
        if (abs(extra) > 0.5f) {
            edge.drag(extra)
            return consumed.copy(y = delta.y)
        }
        return consumed.copy(y = consumed.y + released)
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        if (velocity.x != 0f && velocity.y == 0f || node.horizontal != null) {
            node.horizontalEffect().applyToFling(velocity, performFling)
            return
        }
        // The framework owns decay, nested fling and cancellations. Only take velocity
        // that neither the child nor any parent could use.
        val consumed = performFling(velocity)
        if (edge.isAttached) edge.release(velocity.y - consumed.y)
    }
}

/** Translate this scroll viewport's contents only. Never scale text or move the scaffold. */
private class EdgeNode : Modifier.Node(), DrawModifierNode, PointerInputModifierNode {
    private var limit = 0f
    private var position = 0f
    private var animation: Job? = null
    val active get() = position != 0f || animation?.isActive == true
    val enabled get() = isAttached && limit > 0f && ValueAnimator.areAnimatorsEnabled() &&
        coroutineScope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f

    override fun ContentDrawScope.draw() {
        limit = min(104.dp.toPx(), size.height * 0.18f)
        if (position == 0f) drawContent()
        else translate(top = position) { this@draw.drawContent() }
    }

    private fun moveTo(y: Float) {
        if (y == position) return
        position = y
        if (isAttached) invalidateDraw()
    }

    fun unwind(dy: Float): Float {
        animation?.cancel()
        if (position * dy >= 0f) return 0f
        val pull = EdgePhysics.pull(position, limit)
        val consumed = dy.coerceIn(minOf(-pull, 0f), maxOf(-pull, 0f))
        moveTo(EdgePhysics.offset(pull + consumed, limit))
        return consumed
    }

    fun drag(dy: Float) {
        moveTo(EdgePhysics.offset(EdgePhysics.pull(position, limit) + dy, limit))
    }

    fun release(remaining: Float) {
        animation?.cancel()
        if (!enabled || position == 0f && abs(remaining) < 1f) {
            moveTo(0f)
            return
        }
        val speed = EdgePhysics.impact(remaining, position, limit)
        animation = coroutineScope.launch {
            // Continue from this frame instead of spending the next vsync at rest.
            AnimationState(
                initialValue = position,
                initialVelocity = speed,
                lastFrameTimeNanos = android.view.animation.AnimationUtils.currentAnimationTimeMillis() * 1_000_000L,
            ).animateTo(0f, EdgePhysics.returnSpec, sequentialAnimation = true) { moveTo(value) }
            moveTo(0f)
        }
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (!active) return
        if (pass == PointerEventPass.Initial && pointerEvent.changes.any { it.pressed && !it.previousPressed }) {
            animation?.cancel()
        }
        if (pass == PointerEventPass.Final && pointerEvent.changes.none { it.pressed } &&
            animation?.isActive != true && position != 0f) {
            release(0f)
        }
    }

    override fun onCancelPointerInput() {
        if (isAttached && position != 0f) release(0f)
    }

    override fun onDetach() {
        animation?.cancel()
        animation = null
        position = 0f
        limit = 0f
    }
}
