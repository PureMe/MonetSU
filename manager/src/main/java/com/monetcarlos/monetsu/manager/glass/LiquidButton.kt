/*
 * Copyright 2025 Kyant.
 * From AndroidLiquidGlass 1.0.6, licensed under Apache License 2.0.
 * https://github.com/Kyant0/AndroidLiquidGlass/tree/1.0.6/catalog
 * Adapted package and app integration are part of Super Monet.
 */
package com.monetcarlos.monetsu.manager.glass

import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.abs
import kotlin.math.tanh

@Composable
internal fun LiquidIconButton(
    backdrop: Backdrop,
    label: String,
    darkGlass: Boolean,
    onClick: () -> Unit,
    hdrIntensity: Float = 1f,
    hdrForeground: Boolean = false,
    icon: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val highlight = remember(scope) { InteractiveHighlight(scope) }
    val glassShadow = remember(darkGlass) { regularGlassShadow(darkGlass) }
    val hdr = Modifier.hdrGlassHighlight(LocalGlassHdr.current, intensity = hdrIntensity, foreground = hdrForeground)
    Box(
        Modifier.size(48.dp)
            .semantics { contentDescription = label }
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .then(highlight.gestureModifier)
            .padding(2.dp)
            .then(if (hdrForeground) hdr else Modifier)
            .regularGlassControl(
                backdrop = backdrop,
                darkGlass = darkGlass,
                shadow = glassShadow,
                pressProgress = { highlight.pressProgress },
                layerBlock = {
                    val lift = highlight.pressProgress * 3.dp.toPx()
                    val drag = highlight.offset
                    val width = size.width.coerceAtLeast(1f)
                    val height = size.height.coerceAtLeast(1f)
                    translationX = lift * tanh(drag.x / width)
                    translationY = lift * tanh(drag.y / height)
                    scaleX = 1f + lift / width
                    scaleY = 1f + lift / height
                }
            )
            .then(if (hdrForeground) Modifier else hdr)
            .then(if (darkGlass) highlight.modifier else highlight.lightModifier),
        contentAlignment = Alignment.Center
    ) { icon() }
}

@Composable
fun LiquidButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    castShadow: Boolean = true,
    contentPadding: Dp = 16.dp,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val animationScope = rememberCoroutineScope()
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val clickProgress by animateFloatAsState(
        if (isInteractive && enabled && pressed) 1f else 0f,
        spring(.88f, if (pressed) 1450f else 460f)
    )

    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(
            animationScope = animationScope
        )
    }
    // Reserve room inside the measured element for a press, including in clipped native containers.
    val pressSpace = if (isInteractive) 2.dp else 0.dp

    Row(
        modifier
            .clickable(
                interactionSource = interactions,
                enabled = enabled,
                indication = if (isInteractive) null else LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .height(48f.dp)
            .padding(pressSpace)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { GlassCapsule },
                effects = {
                    vibrancy()
                    blur(2.dp.toPx())
                    lens(12.dp.toPx(), 24.dp.toPx())
                },
                highlight = null,
                shadow = if (castShadow) ({ Shadow(radius = 12.dp, color = Color(0x15263143)) }) else null,
                layerBlock = if (isInteractive && enabled) {
                    {
                        val progress = maxOf(interactiveHighlight.pressProgress, clickProgress).coerceIn(0f, 1f)
                        val room = pressSpace.toPx()
                        val drift = room * progress * .55f
                        val offset = interactiveHighlight.offset
                        val dx = (.05f * offset.x).coerceIn(-drift, drift)
                        val dy = (.05f * offset.y).coerceIn(-drift, drift)
                        translationX = dx
                        translationY = dy
                        scaleX = 1f + 2f * (room - abs(dx)) * progress / size.width.coerceAtLeast(1f)
                        scaleY = 1f + 2f * (room - abs(dy)) * progress / size.height.coerceAtLeast(1f)
                    }
                } else {
                    null
                },
                onDrawSurface = {
                    if (tint.isSpecified) {
                        drawCapsuleSurface(tint, blendMode = BlendMode.Hue)
                        drawCapsuleSurface(tint.copy(alpha = 0.75f))
                    }
                    if (surfaceColor.isSpecified) {
                        drawCapsuleSurface(surfaceColor)
                    }
                },
                onDrawFront = { drawGlassEdge(GlassCapsule) }
            )
            .then(
                if (isInteractive && enabled) {
                    Modifier
                        .then(interactiveHighlight.modifier)
                        .then(interactiveHighlight.gestureModifier)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8f.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
