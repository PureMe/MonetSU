/*
 * Copyright 2025 Kyant.
 * From AndroidLiquidGlass 1.0.6, licensed under Apache License 2.0.
 * https://github.com/Kyant0/AndroidLiquidGlass/tree/1.0.6/catalog
 * Adapted package and app integration are part of Super Monet.
 */
package com.monetcarlos.monetsu.manager.glass

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

internal val LiquidBottomTabsHeight = 64.dp

@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    showSelection: Boolean = true,
    content: @Composable RowScope.(selection: () -> Float, reflection: Boolean, lensBlend: () -> Float) -> Unit
) {
    val darkGlass = isSystemInDarkTheme()
    val hdr = LocalGlassHdr.current
    val glassShadow = remember(darkGlass) { regularGlassShadow(darkGlass) }
    val dockSurfaceBackdrop = rememberLayerBackdrop()
    val tabsBackdrop = rememberLayerBackdrop()
    val dockRimBackdrop = rememberLayerBackdrop()
    // Sample the finished dock, its optical rim, and accent artwork separately.
    // The moving lens itself must not be part of the source.
    val refractedTabs = rememberCombinedBackdrop(backdrop, dockSurfaceBackdrop, dockRimBackdrop, tabsBackdrop)

    BoxWithConstraints(
        modifier,
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val dockWidth = constraints.maxWidth.toFloat()
        val tabInset = with(density) { 4.dp.toPx() }
        val tabWidth = (dockWidth - 2f * tabInset) / tabsCount

        var dragging by remember { mutableStateOf(false) }
        var panelDrag by remember { mutableFloatStateOf(0f) }
        val panelOffset by remember(density, dockWidth) {
            derivedStateOf {
                val fraction = (panelDrag / dockWidth.coerceAtLeast(1f)).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        val dampedDragAnimation = remember(animationScope, dockWidth, tabWidth, tabsCount, isLtr, onTabSelected) {
            var dragPosition = selectedTabIndex().toFloat()
            var panelSettle: Job? = null
            fun settlePanel() {
                panelSettle?.cancel()
                panelSettle = animationScope.launch {
                    Animatable(panelDrag).animateTo(0f, spring(.73f, 360f, .25f)) {
                        panelDrag = value
                    }
                }
            }
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..maxOf(1, tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                horizontalDragOnly = true,
                valueAnimationSpec = spring(.82f, 590f, .001f),
                trackFinger = true,
                onDragStarted = {
                    dragging = true
                    panelSettle?.cancel()
                    dragPosition = value
                },
                onDragStopped = {
                    dragging = false
                    val targetIndex = dragPosition.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    onTabSelected(targetIndex)
                    animateToValue(targetIndex.toFloat(), showPress = false)
                    settlePanel()
                },
                onDragCancelled = {
                    dragging = false
                    animateToValue(selectedTabIndex().toFloat(), showPress = false)
                    settlePanel()
                },
                onDrag = { _, dragAmount ->
                    val direction = if (isLtr) 1f else -1f
                    dragPosition = (dragPosition + dragAmount.x / tabWidth.coerceAtLeast(1f) * direction)
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    updateValue(dragPosition)
                    panelDrag = (panelDrag + dragAmount.x).fastCoerceIn(-dockWidth, dockWidth)
                }
            )
        }
        LaunchedEffect(dampedDragAnimation, selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }
                .collectLatest { index ->
                    if (dampedDragAnimation.targetValue != index.toFloat()) {
                        dampedDragAnimation.animateToValue(index.toFloat(), showPress = false)
                    }
                }
        }

        val interactiveHighlight = remember(animationScope, dampedDragAnimation) {
            InteractiveHighlight(
                animationScope = animationScope,
                // A quick tap only moves the selection. Hold and drag can lift the refracting lens.
                pressDelayMillis = 120L,
                position = { size, _ ->
                    Offset(
                        if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset,
                        size.height / 2f
                    )
                }
            )
        }
        fun dockPressProgress() = maxOf(interactiveHighlight.pressProgress, dampedDragAnimation.pressProgress)
        // Build up the lens after its backdrop can draw and crossfade the resting pill beneath it.
        fun lensBlend() = ((dockPressProgress() - .04f) / .48f).coerceIn(0f, 1f)
        val dragGlint = animateFloatAsState(if (dragging) 1f else 0f, spring(1f, 760f), label = "dock drag highlight")

        val readSelectionPosition = remember(dampedDragAnimation) { { dampedDragAnimation.value } }
        val selectionLeft = { width: Float ->
            val fromStart = tabInset + dampedDragAnimation.value * tabWidth
            (if (isLtr) fromStart else dockWidth - fromStart - width) + panelOffset
        }

        val showingLens by remember(interactiveHighlight, dampedDragAnimation) {
            derivedStateOf { dockPressProgress() > .02f }
        }
        val selectionPosition = Modifier
            .padding(horizontal = 4.dp)
            .graphicsLayer {
                val initialLeft = if (isLtr) tabInset else dockWidth - tabInset - size.width
                translationX = selectionLeft(size.width) - initialLeft
            }
            .height(56.dp)
            .fillMaxWidth(1f / tabsCount)
        val scaleSelection: GraphicsLayerScope.() -> Unit = {
            val overhang = 12.dp.toPx()
            val left = selectionLeft(size.width)
            val room = minOf(left + overhang, dockWidth + overhang - left - size.width).coerceAtLeast(0f)
            val maxScale = 1f + 2f * room / size.width.coerceAtLeast(1f)
            val baseScale = lerp(1f, 78f / 56f, dockPressProgress())
            val drag = dampedDragAnimation.pressProgress
            scaleX = (baseScale * lerp(1f, dampedDragAnimation.horizontalStretch(10f), drag)).coerceIn(1f, maxScale)
            scaleY = (baseScale * lerp(1f, dampedDragAnimation.verticalStretch(10f), drag)).coerceIn(1f, 78f / 56f)
        }
        Box(
            if (tabsCount > 1) interactiveHighlight.gestureModifier.then(dampedDragAnimation.modifier) else Modifier,
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .then(if (showingLens && showSelection) Modifier.layerBackdrop(dockSurfaceBackdrop) else Modifier)
                    .graphicsLayer {
                        translationX = panelOffset
                    }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { GlassCapsule },
                        effects = {
                            vibrancy()
                            blur(8f.dp.toPx())
                            regularGlass(darkGlass, dockPressProgress())
                        },
                        layerBlock = {
                            val scale = lerp(1f, 1f + 16f.dp.toPx() / size.width.coerceAtLeast(1f), dockPressProgress())
                            scaleX = scale
                            scaleY = scale
                        },
                        highlight = { regularGlassHighlight },
                        shadow = { glassShadow },
                        onDrawSurface = {
                            if (Build.VERSION.SDK_INT < 33) drawCapsuleSurface(regularGlassFallback(darkGlass))
                        }
                    )
                    .regularGlassRim(darkGlass)
                    .hdrGlassHighlight(hdr)
                    .then(if (darkGlass) interactiveHighlight.modifier else interactiveHighlight.lightModifier)
                    .height(LiquidBottomTabsHeight)
                    .fillMaxWidth()
            )

            // The dock underneath already blurs and refracts the backdrop.
            if (showSelection) {
                Box(Modifier.then(selectionPosition).drawBehind {
                    val strength = 1f - lensBlend()
                    if (strength > 0f) {
                        val tint = if (darkGlass) Color.White else Color.Black
                        val opacity = if (darkGlass || hdr?.canDraw == true) .10f else .074f
                        drawCapsuleSurface(tint.copy(alpha = opacity * strength))
                    }
                })
            }
            Row(
                Modifier.height(LiquidBottomTabsHeight).fillMaxWidth().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                content(readSelectionPosition, false, ::lensBlend)
            }

            if (showingLens && showSelection) {
                // The optical shader samples the unscaled 56dp lens.
                // Map the 64dp dock rim into its source texture as the lens lifts.
                Box(
                    Modifier.alpha(0f)
                        .layerBackdrop(dockRimBackdrop)
                        .graphicsLayer {
                            scaleY = lerp(1f, 54f / 64f, dockPressProgress())
                        }
                        .regularGlassRim(darkGlass)
                        .drawBehind {
                            val edge = androidx.compose.ui.graphics.drawscope.Stroke(width = .65.dp.toPx())
                            val inset = edge.width / 2f
                            drawRoundRect(
                                color = if (darkGlass) Color.White.copy(alpha = .26f)
                                    else Color.Black.copy(alpha = .30f),
                                topLeft = Offset(inset, inset),
                                size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f - inset),
                                style = edge
                            )
                        }
                        .height(LiquidBottomTabsHeight)
                        .fillMaxWidth()
                )
                // Only accent glyphs belong to this layer; an extra opaque dock here
                // would obscure the sampled surface and its gray refracted rim.
                CompositionLocalProvider(LocalLiquidBottomTabScale provides { lerp(1f, 1.2f, dockPressProgress()) }) {
                    Row(
                        Modifier.semantics { hideFromAccessibility() }
                            .alpha(0f)
                            .layerBackdrop(tabsBackdrop)
                            .height(LiquidBottomTabsHeight).fillMaxWidth().padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) { content(readSelectionPosition, true) { 1f } }
                }
                Box(Modifier.then(selectionPosition).graphicsLayer { alpha = lensBlend() }.drawBackdrop(
                    backdrop = refractedTabs,
                    shape = { GlassCapsule },
                    effects = {
                        val progress = dockPressProgress()
                        lens(10.dp.toPx() * progress, 14.dp.toPx() * progress, chromaticAberration = true)
                    },
                    highlight = { regularGlassHighlight },
                    shadow = { Shadow(alpha = dockPressProgress()) },
                    innerShadow = {
                        val progress = dockPressProgress()
                        InnerShadow(radius = 8.dp * progress, alpha = progress)
                    },
                    layerBlock = scaleSelection,
                    onDrawSurface = {
                        drawCapsuleSurface(Color.Black.copy(alpha = .03f * dockPressProgress()))
                    }
                ).regularGlassRim(darkGlass)
                    .hdrGlassHighlight(hdr) { minOf(dampedDragAnimation.pressProgress, dragGlint.value) })
            }
        }
    }
}
