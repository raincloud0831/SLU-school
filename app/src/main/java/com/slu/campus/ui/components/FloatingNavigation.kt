package com.slu.campus.ui.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

/** Content page recorded below the floating bar so the bar can sample it without sampling itself. */
internal class GlassPage(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

internal val LocalGlassPage = compositionLocalOf<GlassPage?> { null }

@Composable
internal fun rememberGlassPage(enabled: Boolean): GlassPage? {
    val scene = LocalGlassScene.current
    if (!enabled || scene == null || scene.tier == GlassTier.LIGHT || scene.lens == null ||
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    ) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassPage(layer) }
}

internal fun Modifier.recordPage(page: GlassPage?): Modifier {
    if (page == null) return this
    return onGloballyPositioned { page.origin = it.positionInRoot() }.drawWithContent {
        if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            // Both draws reference the same retained RenderNode. A snapshot counter read
            // and incremented here would invalidate its own draw even with no input.
            page.layer.record { this@drawWithContent.drawContent() }
            drawLayer(page.layer)
        } else {
            drawContent()
        }
    }
}
