package com.monetcarlos.monetsu.manager

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

internal const val DIALOG_ENTRANCE_MS = 230

internal fun GraphicsLayerScope.applyDialogEntrance(visibility: Float) {
    // Keep the actual animated compositing layer rounded, not just its child
    // background. This mask also applies during alpha/scale and predictive back.
    shape = dialogShape
    clip = true
    val remaining = 1f - visibility
    translationY = 12.dp.toPx() * remaining
    scaleX = 1f - .05f * remaining
    scaleY = scaleX
    alpha = visibility
}

@Composable
internal fun rememberDialogEntrance(): State<Float> {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(entrance) {
        entrance.animateTo(1f, tween(DIALOG_ENTRANCE_MS, easing = FastOutSlowInEasing))
    }
    return entrance.asState()
}

internal fun Modifier.dialogEntrance(entrance: State<Float>): Modifier = graphicsLayer {
    applyDialogEntrance(entrance.value)
}
