package com.monetcarlos.monetsu.manager

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline as AndroidOutline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.monetcarlos.monetsu.manager.glass.GlassHdr
import com.monetcarlos.monetsu.manager.glass.HdrOptionFill

private fun smoothPath(width: Float, height: Float, shape: RoundedRectangle): Path {
    return when (val outline = shape.createOutline(
        Size(width, height), LayoutDirection.Ltr, Density(1f)
    )) {
        is Outline.Generic -> Path(outline.path.asAndroidPath())
        is Outline.Rounded -> with(outline.roundRect) {
            Path().apply {
                addRoundRect(left, top, right, bottom, topLeftCornerRadius.x, topLeftCornerRadius.y, Path.Direction.CW)
            }
        }
        is Outline.Rectangle -> with(outline.rect) {
            Path().apply { addRect(left, top, right, bottom, Path.Direction.CW) }
        }
    }
}

internal object SmoothCorners {
    @JvmStatic
    fun path(left: Float, top: Float, right: Float, bottom: Float, radius: Float): Path =
        smoothPath(right - left, bottom - top, RoundedRectangle(radius.dp)).apply { offset(left, top) }

    @JvmStatic
    fun draw(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, radius: Float, paint: Paint) {
        canvas.drawPath(path(left, top, right, bottom, radius), paint)
    }
}
