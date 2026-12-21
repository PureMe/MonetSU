package com.monetcarlos.monetsu.manager

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.monetcarlos.monetsu.manager.glass.progressiveEdgeBackdrop

/** Insets are scroll padding, so content continues to draw behind the blurred bars. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScrollViewport(
    dock: (@Composable BoxScope.(Backdrop, Dp) -> Unit)? = null,
    content: @Composable (top: Dp, bottom: Dp) -> Unit,
) {
    val scene = canvasColor()
    val backdrop = rememberLayerBackdrop()
    val safeDrawing = WindowInsets.safeDrawing.union(WindowInsets.systemBarsIgnoringVisibility)
    val top = safeDrawing.asPaddingValues().calculateTopPadding()
    val navigation = WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.mandatorySystemGestures)
        .only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > navigation
    val dockVisible = dock != null && !keyboard
    val bottom = if (keyboard) 0.dp else navigation

    Box(
        Modifier.fillMaxSize().background(scene)
            .windowInsetsPadding(safeDrawing.only(WindowInsetsSides.Horizontal))
            .imePadding()
    ) {
        Box(Modifier.matchParentSize().layerBackdrop(backdrop).background(scene)) {
            content(top, bottom + if (dockVisible) 116.dp else 18.dp)
        }
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top + 18.dp)
                .progressiveEdgeBackdrop(backdrop, scene)
        )
        if (!keyboard) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .height(bottom + if (dockVisible) 94.dp else 12.dp)
                    .progressiveEdgeBackdrop(backdrop, scene, bottom = true)
            )
        }
        if (dockVisible) dock?.invoke(this, backdrop, bottom)
    }
}
