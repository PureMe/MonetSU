/*
 * Copyright 2025 Kyant.
 * From AndroidLiquidGlass 1.0.6, licensed under Apache License 2.0.
 * https://github.com/Kyant0/AndroidLiquidGlass/tree/1.0.6/catalog
 * Adapted package and app integration are part of Super Monet.
 */
package com.monetcarlos.monetsu.manager.glass

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

private const val EDGE_TRAVEL = .22f

@Composable
fun LiquidToggle(
    selected: () -> Boolean,
    onSelect: (Boolean) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    optimistic: Boolean = true,
) {
    val isLightTheme = !isSystemInDarkTheme()
    val accentColor =
        if (isLightTheme) Color(0xFF34C759)
        else Color(0xFF30D158)
    val trackColor =
        if (isLightTheme) Color(0xFF787878).copy(0.2f)
        else Color(0xFF787880).copy(0.36f)

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { 20f.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (selected()) 1f else 0f) }
    var dragFraction by remember { mutableFloatStateOf(fraction) }
    val dampedDragAnimation = remember(animationScope, dragWidth, isLtr, optimistic) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = fraction,
            valueRange = -EDGE_TRAVEL..(1f + EDGE_TRAVEL),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.5f,
            onDragStarted = {
                didDrag = false
                dragFraction = value.coerceIn(0f, 1f)
            },
            onDragStopped = {
                val target = if (didDrag) dragFraction >= .5f else !selected()
                val visibleSelection = if (optimistic) target else selected()
                fraction = if (visibleSelection) 1f else 0f
                didDrag = false
                onSelect(target)
            },
            onDragCancelled = {
                didDrag = false
                fraction = if (selected()) 1f else 0f
            },
            onDrag = { _, dragAmount ->
                if (!didDrag) {
                    didDrag = dragAmount.x != 0f
                }
                val delta = (if (isLtr) dragAmount.x else -dragAmount.x) / dragWidth
                dragFraction = (dragFraction + delta).coerceIn(-1f, 2f)
                val endpoint = dragFraction.coerceIn(0f, 1f)
                val excess = dragFraction - endpoint
                // Keep the state within the track while allowing the lens to yield at each end.
                fraction = endpoint + EDGE_TRAVEL * excess / (EDGE_TRAVEL + abs(excess))
            }
        )
    }
    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { fraction }
            .collectLatest { fraction ->
                dampedDragAnimation.updateValue(fraction)
            }
    }
    LaunchedEffect(selected) {
        snapshotFlow { selected() }
            .collectLatest { isSelected ->
                val target = if (isSelected) 1f else 0f
                if (target != fraction) {
                    fraction = target
                    dampedDragAnimation.animateToValue(target)
                }
            }
    }

    val trackBackdrop = rememberLayerBackdrop()
    val horizontalScale = { dampedDragAnimation.horizontalScale(50f).coerceAtMost(1.3f) }

    Box(
        modifier.height(44.dp).then(dampedDragAnimation.modifier),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .layerBackdrop(trackBackdrop)
                .drawBehind {
                    val progress = dampedDragAnimation.value.coerceIn(0f, 1f)
                    drawCapsuleSurface(lerp(trackColor, accentColor, progress))
                }
                .size(64f.dp, 28f.dp)
        )

        Box(
            Modifier
                .graphicsLayer {
                    val travel = 2.dp.toPx() + dragWidth * dampedDragAnimation.value
                    translationX = if (isLtr) travel else -travel
                }
                .semantics {
                    role = Role.Switch
                }
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
                        rememberBackdrop(trackBackdrop) { drawBackdrop ->
                            val progress = dampedDragAnimation.pressProgress
                            val scaleX = lerp(2f / 3f, 0.75f, progress)
                            val scaleY = lerp(0f, 0.75f, progress)
                            scale(scaleX, scaleY) {
                                drawBackdrop()
                            }
                        }
                    ),
                    shape = { GlassCapsule },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        blur(8f.dp.toPx() * (1f - progress))
                        lens(
                            5f.dp.toPx() * progress,
                            10f.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Ambient.copy(
                            width = Highlight.Ambient.width / 1.5f,
                            blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                            alpha = progress
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 4f.dp,
                            color = Color.Black.copy(alpha = 0.05f)
                        )
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 4f.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = horizontalScale()
                        scaleY = dampedDragAnimation.verticalScale(50f).coerceAtMost(1.65f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawCapsuleSurface(Color.White.copy(alpha = 1f - progress))
                    },
                    onDrawFront = {
                        drawGlassEdge(GlassCapsule, .5f + .45f * dampedDragAnimation.pressProgress)
                    }
                )
                .size(40f.dp, 24f.dp)
        )
    }
}
