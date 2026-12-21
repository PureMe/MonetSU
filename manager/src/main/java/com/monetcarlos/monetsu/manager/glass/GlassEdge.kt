package com.monetcarlos.monetsu.manager.glass

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule

internal val GlassCapsule = Capsule()

internal fun DrawScope.drawGlassEdge(shape: Shape, strength: Float = 1f) {
    val width = .42.dp.toPx()
    if (strength <= 0f || size.minDimension <= width) return

    val rim = Brush.verticalGradient(
        0f to Color(0x4A101722),
        .54f to Color(0x36101722),
        1f to Color(0x2B101722)
    )
    inset(width / 2f, width / 2f) {
        drawOutline(
            shape.createOutline(size, layoutDirection, this),
            brush = rim,
            alpha = strength,
            style = Stroke(width)
        )
    }

    val shineWidth = .34.dp.toPx()
    val shineInset = width + .12.dp.toPx() + shineWidth / 2f
    if (size.minDimension > shineInset * 2) {
        val shine = Brush.verticalGradient(
            0f to Color.White.copy(alpha = .68f),
            .48f to Color.White.copy(alpha = .18f),
            1f to Color.White.copy(alpha = .52f)
        )
        inset(shineInset, shineInset) {
            drawOutline(
                shape.createOutline(size, layoutDirection, this),
                brush = shine,
                alpha = strength,
                style = Stroke(shineWidth)
            )
        }
    }
}

internal fun DrawScope.drawCapsuleSurface(color: Color, blendMode: BlendMode = BlendMode.SrcOver) {
    drawGlassSurface(GlassCapsule, color, blendMode)
}

internal fun DrawScope.drawGlassSurface(
    shape: Shape,
    color: Color,
    blendMode: BlendMode = BlendMode.SrcOver
) {
    drawOutline(shape.createOutline(size, layoutDirection, this), color, blendMode = blendMode)
}
