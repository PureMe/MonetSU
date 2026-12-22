package com.monetcarlos.monetsu.manager.glass

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Gainmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.Shader
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.MonetSUSettings
import java.util.WeakHashMap
import java.util.function.Consumer
import kotlin.math.ceil

private const val GLASS_HEADROOM = 1.6f
private const val DARK_GLASS_HEADROOM = 1.3f
private const val DARK_GLINT_OPACITY = .68f
internal val LocalGlassHdr = staticCompositionLocalOf<GlassHdr?> { null }

class GlassHdr(private val activity: Activity) {
    private val headroom = mutableStateOf(false)
    private val glassOn = mutableStateOf(false)
    private val darkMode = mutableStateOf(false)
    private val optionOn = mutableStateOf(false)
    private val optionBackgrounds = WeakHashMap<Drawable, Unit>()
    internal val hasHeadroom: Boolean get() = headroom.value
    internal val canDraw: Boolean get() = glassOn.value && hasHeadroom
    internal val canDrawOptions: Boolean get() = optionOn.value && hasHeadroom
    internal val glintOpacity: Float get() = if (darkMode.value) DARK_GLINT_OPACITY else 1f

    internal fun trackOptionBackground(background: Drawable) {
        optionBackgrounds[background] = Unit
    }

    private fun invalidateOptionBackgrounds() {
        optionBackgrounds.keys.forEach { it.invalidateSelf() }
    }

    private fun setHeadroom(available: Boolean) {
        if (headroom.value == available) return
        headroom.value = available
        if (optionOn.value) invalidateOptionBackgrounds()
    }

    private var observedDisplay: Display? = null
    private val listener = Consumer<Display> { display ->
        if (display.displayId == observedDisplay?.displayId) {
            setHeadroom(display.hdrSdrRatio > 1.01f)
        }
    }

    fun supported(): Boolean = Build.VERSION.SDK_INT >= 34 && activity.display?.isHdr == true

    fun applyPreferences() {
        val preferences = MonetSUSettings.getPreferences()
        val glassEnabled = preferences.getBoolean(MonetSUSettings.GLASS_HDR_HIGHLIGHTS, true)
        darkMode.value = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val optionsEnabled = !darkMode.value &&
            preferences.getBoolean(MonetSUSettings.HDR_OPTION_BACKGROUNDS, MonetSUSettings.DEFAULT_HDR_OPTION_BACKGROUNDS)
        glassOn.value = glassEnabled
        if (optionOn.value != optionsEnabled) {
            optionOn.value = optionsEnabled
            invalidateOptionBackgrounds()
        }
        val display = activity.display
        val window = activity.window
        val useHdr = (glassEnabled || optionsEnabled) && supported()
        val wasHdr = window.colorMode == ActivityInfo.COLOR_MODE_HDR
        if (useHdr != wasHdr) {
            window.colorMode = if (useHdr) ActivityInfo.COLOR_MODE_HDR else ActivityInfo.COLOR_MODE_DEFAULT
        }
        if (Build.VERSION.SDK_INT >= 35) {
            val requested = when {
                !useHdr -> 0f
                darkMode.value -> DARK_GLASS_HEADROOM
                else -> GLASS_HEADROOM
            }
            if (window.desiredHdrHeadroom != requested) window.setDesiredHdrHeadroom(requested)
        }
        if (Build.VERSION.SDK_INT >= 34 && useHdr && display != null) {
            if (display.isHdrSdrRatioAvailable) {
                if (observedDisplay?.displayId != display.displayId) {
                    stop()
                    display.registerHdrSdrRatioChangedListener(activity.mainExecutor, listener)
                    observedDisplay = display
                }
                setHeadroom(display.hdrSdrRatio > 1.01f)
            } else {
                stop()
                // Some HDR displays leave the ratio calculation entirely to the compositor.
                setHeadroom(true)
            }
        } else {
            stop()
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= 34) observedDisplay?.unregisterHdrSdrRatioChangedListener(listener)
        observedDisplay = null
        setHeadroom(false)
    }
}

internal fun Modifier.hdrGlassHighlight(
    hdr: GlassHdr?,
    intensity: Float = 1f,
    foreground: Boolean = false,
    dragProgress: (() -> Float)? = null,
): Modifier {
    if (hdr == null || Build.VERSION.SDK_INT < 34) return this
    return drawWithCache {
        if (!hdr.canDraw || size.minDimension <= 3.dp.toPx()) return@drawWithCache onDrawBehind {}
        val glint = glassGlint(dragProgress != null).asImageBitmap()
        onDrawWithContent {
            if (foreground) drawContent()
            val alpha = dragProgress?.invoke()?.coerceIn(0f, 1f) ?: 1f
            if (alpha > 0f) drawImage(glint, alpha = alpha * intensity * hdr.glintOpacity)
            if (!foreground) drawContent()
        }
    }
}

@RequiresApi(34)
private fun CacheDrawScope.glassGlint(refracted: Boolean): Bitmap {
    val bitmap = Bitmap.createBitmap(ceil(size.width).toInt(), ceil(size.height).toInt(), Bitmap.Config.ARGB_8888)
    val inset = if (refracted) 1.35.dp.toPx() else .55.dp.toPx()
    val outline = GlassCapsule.createOutline(Size(size.width - 2 * inset, size.height - 2 * inset), layoutDirection, this)
    val rim = Path().apply { addOutline(outline) }.asAndroidPath().apply { offset(inset, inset) }

    val clear = Color.TRANSPARENT
    val bright = if (refracted) 0xAAFFFFFF.toInt() else 0x91FFFFFF.toInt()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = if (refracted) 1.15.dp.toPx() else .65.dp.toPx()
        shader = if (refracted) {
            LinearGradient(0f, 0f, size.width, 0f,
                intArrayOf(bright, clear, clear, bright), floatArrayOf(0f, .21f, .79f, 1f), Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, 0f, 0f, size.height,
                intArrayOf(bright, clear, clear, bright), floatArrayOf(0f, .26f, .74f, 1f), Shader.TileMode.CLAMP)
        }
    }
    Canvas(bitmap).drawPath(rim, paint)
    bitmap.setGainmap(GlassGlintGainmap.value)
    return bitmap
}

@RequiresApi(34)
private object GlassGlintGainmap {
    val value = sdrGainmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.WHITE)
    }, GLASS_HEADROOM)
}

internal fun Modifier.hdrOptionFill(hdr: GlassHdr?): Modifier = drawWithCache {
    if (Build.VERSION.SDK_INT < 34 || hdr?.canDrawOptions != true) return@drawWithCache onDrawBehind {}
    val bounds = Rect(0, 0, ceil(size.width).toInt(), ceil(size.height).toInt())
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 86 }
    onDrawBehind {
        drawIntoCanvas { canvas ->
            if (canvas.nativeCanvas.isHardwareAccelerated) HdrOptionFill.draw(canvas.nativeCanvas, bounds, paint)
        }
    }
}

@RequiresApi(34)
internal object HdrOptionFill {
    private val fill = Bitmap.createBitmap(1, 64, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.WHITE)
        val gain = Bitmap.createBitmap(1, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) {
            val fraction = y.toFloat() / (height - 1)
            val fade = (1f - fraction / .38f).coerceAtLeast(0f)
            val gray = (50f + 185f * fade * fade).toInt()
            gain.setPixel(0, y, Color.rgb(gray, gray, gray))
        }
        setGainmap(sdrGainmap(gain, 1.20f))
    }

    fun draw(canvas: Canvas, bounds: Rect, paint: Paint) {
        canvas.drawBitmap(fill, null, bounds, paint)
    }
}

@RequiresApi(34)
private fun sdrGainmap(gain: Bitmap, ratio: Float) = Gainmap(gain).apply {
    setRatioMin(1f, 1f, 1f)
    setRatioMax(ratio, ratio, ratio)
    setGamma(1f, 1f, 1f)
    setEpsilonSdr(0f, 0f, 0f)
    setEpsilonHdr(0f, 0f, 0f)
    setMinDisplayRatioForHdrTransition(1f)
    setDisplayRatioForFullHdr(GLASS_HEADROOM)
}
