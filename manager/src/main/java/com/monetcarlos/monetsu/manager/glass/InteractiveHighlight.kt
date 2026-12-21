/*
 * Copyright 2025 Kyant.
 * From AndroidLiquidGlass 1.0.6, licensed under Apache License 2.0.
 * https://github.com/Kyant0/AndroidLiquidGlass/tree/1.0.6/catalog
 * Adapted package and app integration are part of Super Monet.
 */
package com.monetcarlos.monetsu.manager.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.fastCoerceIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class InteractiveHighlight(
    val animationScope: CoroutineScope,
    private val pressDelayMillis: Long = 0L,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset }
) {

    private val pressSpec = spring(0.92f, 1450f, 0.001f)
    private val releaseSpec = spring(0.76f, 460f, 0.001f)
    private val positionAnimationSpec =
        spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation =
        Animatable(0f, 0.001f)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero
    private var pressJob: Job? = null
    private var releaseJob: Job? = null
    val pressProgress: Float get() = pressProgressAnimation.value.coerceIn(0f, 1f)
    val offset: Offset get() = positionAnimation.value - startPosition

    private val shader =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(
                """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}"""
            )
        } else {
            null
        }

    val modifier: Modifier = drawHighlight(light = false)
    val lightModifier: Modifier = drawHighlight(light = true)

    private fun drawHighlight(light: Boolean): Modifier =
        Modifier.drawWithContent {
            val progress = pressProgress
            if (progress > 0f) {
                val outline = GlassCapsule.createOutline(size, layoutDirection, this)
                val blend = if (light) BlendMode.SrcOver else BlendMode.Plus
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
                    drawOutline(
                        outline,
                        Color.White.copy((if (light) .035f else .08f) * progress),
                        blendMode = blend
                    )
                    shader.apply {
                        val position = position(size, positionAnimation.value)
                        setFloatUniform("size", size.width, size.height)
                        setColorUniform("color", Color.White.copy((if (light) .13f else .15f) * progress).toArgb())
                        setFloatUniform("radius", size.minDimension * 1.5f)
                        setFloatUniform(
                            "position",
                            position.x.fastCoerceIn(0f, size.width),
                            position.y.fastCoerceIn(0f, size.height)
                        )
                    }
                    drawOutline(
                        outline,
                        ShaderBrush(shader),
                        blendMode = blend
                    )
                } else {
                    drawOutline(
                        outline,
                        Color.White.copy((if (light) .12f else .25f) * progress),
                        blendMode = blend
                    )
                }
            }

            drawContent()
        }

    val gestureModifier: Modifier =
        Modifier.pointerInput(animationScope) {
            inspectDragGestures(
                onDragStart = { down ->
                    releaseJob?.cancel()
                    startPosition = down.position
                    pressJob?.cancel()
                    pressJob = animationScope.launch {
                        if (pressDelayMillis > 0) delay(pressDelayMillis)
                        launch { pressProgressAnimation.animateTo(1f, pressSpec) }
                        launch { positionAnimation.snapTo(startPosition) }
                    }
                },
                onDragEnd = { release(showTap = true) },
                onDragCancel = { release(showTap = false) }
            ) { change, _ ->
                animationScope.launch { positionAnimation.snapTo(change.position) }
            }
        }

    private fun release(showTap: Boolean) {
        releaseJob?.cancel()
        if (pressDelayMillis > 0) {
            pressJob?.cancel()
            if (pressProgress == 0f) return
        }
        releaseJob = animationScope.launch {
            if (showTap && pressDelayMillis == 0L && pressProgress < .4f) delay(36)
            launch { pressProgressAnimation.animateTo(0f, releaseSpec) }
            launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
        }
    }
}
