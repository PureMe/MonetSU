package com.monetcarlos.monetsu.manager

import android.graphics.drawable.GradientDrawable
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.RoundedRectangle
import com.monetcarlos.monetsu.manager.glass.LocalGlassHdr
import com.monetcarlos.monetsu.manager.glass.hdrOptionFill
import java.util.function.Consumer

internal const val DIALOG_DIM = .32f
internal val LocalDialogContent = staticCompositionLocalOf { false }
private val dialogRadius = 28.dp
private val dialogShape = RoundedRectangle(dialogRadius)

@Composable
internal fun Modifier.dialogGlass(backdrop: Backdrop? = null, windowBlur: Boolean = false): Modifier {
    val dark = isSystemInDarkTheme()
    val tint = paper().copy(alpha = if (dark) .79f else .67f)
    val side = Color.White.copy(alpha = if (dark) .08f else .06f)
    val rim = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) .52f else .96f),
        .18f to side,
        .82f to side,
        1f to Color.White.copy(alpha = if (dark) .45f else .86f),
    )
    val surface = if (backdrop != null) {
        drawBackdrop(
            backdrop = backdrop,
            shape = { dialogShape },
            effects = {
                vibrancy()
                blur(26.dp.toPx())
            },
            highlight = { null },
            shadow = { Shadow(radius = 20.dp, offset = DpOffset(0.dp, 10.dp),
                color = Color.Black.copy(alpha = if (dark) .42f else .24f)) },
            onDrawSurface = { drawRect(tint) },
        )
    } else {
        clip(dialogShape).background(if (windowBlur) tint else paper())
    }
    return surface.border(1.dp, rim, dialogShape)
}

/** Native Dialogs keep their own window, focus handling and dismissal behavior. */
@Composable
internal fun GlassDialogPanel(
    modifier: Modifier = Modifier,
    dialogWindow: Window? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val view = LocalView.current
    val window = dialogWindow ?: (view.parent as? DialogWindowProvider)?.window
    val density = LocalDensity.current
    var blurEnabled by remember(window) { mutableStateOf(false) }
    DisposableEffect(window, density) {
        val manager = view.context.getSystemService(WindowManager::class.java)
        val original = window?.decorView?.background
        val originalDim = window?.attributes?.dimAmount
        val hadDim = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0
        val listener = Consumer<Boolean> { enabled -> blurEnabled = enabled }
        if (window != null && manager != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(DIALOG_DIM)
            window.setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = with(density) { dialogRadius.toPx() }
                setColor(android.graphics.Color.TRANSPARENT)
            })
            window.setBackgroundBlurRadius(with(density) { 26.dp.roundToPx() })
            blurEnabled = manager.isCrossWindowBlurEnabled
            manager.addCrossWindowBlurEnabledListener(listener)
        }
        onDispose {
            if (window != null && manager != null) {
                manager.removeCrossWindowBlurEnabledListener(listener)
                window.setBackgroundBlurRadius(0)
                window.setBackgroundDrawable(original)
                originalDim?.let(window::setDimAmount)
                if (!hadDim) window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            }
        }
    }
    CompositionLocalProvider(LocalDialogContent provides true) {
        Column(modifier.fillMaxWidth().dialogGlass(windowBlur = blurEnabled).hdrOptionFill(LocalGlassHdr.current),
            content = content)
    }
}
