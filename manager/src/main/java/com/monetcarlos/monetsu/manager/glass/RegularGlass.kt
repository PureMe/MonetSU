package com.monetcarlos.monetsu.manager.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader.TileMode
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.graphics.createBitmap
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.RuntimeShaderCache
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.ceil

internal fun Modifier.regularGlassControl(
    backdrop: Backdrop,
    darkGlass: Boolean,
    shadow: Shadow,
    pressProgress: () -> Float,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null
): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { GlassCapsule },
    effects = {
        vibrancy()
        blur(2.dp.toPx())
        regularGlass(darkGlass, pressProgress())
    },
    highlight = { regularGlassHighlight },
    shadow = { shadow },
    layerBlock = layerBlock,
    onDrawSurface = { if (Build.VERSION.SDK_INT < 33) drawRect(regularGlassFallback(darkGlass)) }
).regularGlassRim(darkGlass)

// Kesu's regular glass finish, used here for the header buttons and bottom bar.
// Adapted from Kesu's GlassLens, PlaybackGlass and GlassEdge for that finish alone.
// https://gitee.com/xavi0/kesu-source/tree/main/app/src/main/java/com/xavier/kesu/glass
internal fun BackdropEffectScope.regularGlass(darkGlass: Boolean, press: Float) {
    if (Build.VERSION.SDK_INT < 33) return
    val diameter = size.minDimension
    if (diameter <= 0f) return

    val height = diameter * .18f
    padding = (padding - height).coerceAtLeast(0f)
    val lens = obtainRuntimeShader("RegularGlassCapsuleLens", CapsuleLens).apply {
        setFloatUniform("halfSize", size.width * .5f, size.height * .5f)
        setFloatUniform("inset", padding)
        setFloatUniform("height", height)
        setFloatUniform("amount", diameter * lerp(.26f, .39f, press))
        setFloatUniform("dispersion", .20f)
        setFloatUniform("maxShift", 2.5.dp.toPx())
    }
    val lensEffect = RenderEffect.createRuntimeShaderEffect(lens, "content")
    renderEffect = renderEffect?.let { RenderEffect.createChainEffect(lensEffect, it) } ?: lensEffect
    regularGlassMaterial(darkGlass)
}

internal fun BackdropEffectScope.regularGlassMaterial(darkGlass: Boolean) {
    if (Build.VERSION.SDK_INT < 33) return
    val material = obtainRuntimeShader("RegularGlassMaterial", GlassMaterial).apply {
        setFloatUniform("lightTheme", if (darkGlass) 0f else 1f)
        setFloatUniform("fillStrength", .40f / .55f)
        setFloatUniform("yBounds", padding, padding + size.height.coerceAtLeast(1f))
    }
    val materialEffect = RenderEffect.createRuntimeShaderEffect(material, "content")
    renderEffect = renderEffect?.let { RenderEffect.createChainEffect(materialEffect, it) } ?: materialEffect
}

private val directionalLight = HighlightStyle.Default(
    color = Color.White.copy(alpha = .25f),
    angle = 90f,
    falloff = 3.5f
)
private val reflectionWidth = 1.5.dp

private object RegularGlassReflection : HighlightStyle by directionalLight {
    private data class EdgeKey(
        val shape: Shape, val width: Int, val height: Int, val depthPx: Int, val direction: LayoutDirection
    )

    private val contours = LruCache<EdgeKey, BitmapShader>(8)

    private fun DrawScope.edgeDepth(key: EdgeKey): BitmapShader {
        contours.get(key)?.let { return it }
        val outline = key.shape.createOutline(size, key.direction, this)
        val path = Path().apply { addOutline(outline) }.asAndroidPath()
        val bitmap = createBitmap(key.width, key.height, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            blendMode = android.graphics.BlendMode.PLUS
        }
        for (pixel in 0 until key.depthPx) {
            paint.strokeWidth = 2f * pixel + 1f
            paint.alpha = (pixel + 1) * 255 / key.depthPx - pixel * 255 / key.depthPx
            canvas.drawPath(path, paint)
        }
        return BitmapShader(bitmap, TileMode.CLAMP, TileMode.CLAMP).also { contours.put(key, it) }
    }

    override fun DrawScope.createShader(shape: Shape, runtimeShaderCache: RuntimeShaderCache): Shader? {
        if (Build.VERSION.SDK_INT < 33 || size.minDimension < 1f) return null
        val light = with(directionalLight) { createShader(shape, runtimeShaderCache) } ?: return null
        val depthPx = ceil(reflectionWidth.toPx()).toInt()
        val edge = edgeDepth(EdgeKey(shape, size.width.toInt(), size.height.toInt(), depthPx, layoutDirection))
        return runtimeShaderCache.obtainRuntimeShader("RegularGlassReflection", ReflectionMask).apply {
            setInputShader("light", light)
            setInputShader("edge", edge)
            setFloatUniform("depthDp", depthPx / density)
        }
    }
}

internal val regularGlassHighlight: Highlight? = if (Build.VERSION.SDK_INT >= 33) {
    Highlight(width = reflectionWidth, blurRadius = 0.dp, style = RegularGlassReflection)
} else null

internal fun regularGlassShadow(darkGlass: Boolean) = Shadow(
    radius = 15.dp,
    offset = DpOffset(0.dp, 8.dp),
    color = Color.Black.copy(alpha = if (darkGlass) .04f else .02f)
)

internal fun regularGlassFallback(darkGlass: Boolean): Color =
    if (darkGlass) Color(0xFF202020).copy(alpha = .72f) else Color(0xFFF2F2F2).copy(alpha = .40f)

internal fun Modifier.regularGlassRim(darkGlass: Boolean) = drawWithCache {
    val rim = .5.dp.toPx()
    if (size.minDimension <= 2.5.dp.toPx()) return@drawWithCache onDrawBehind {}

    fun capsule(inset: Float, dx: Float = 0f): Path {
        val bounds = Rect(Offset.Zero, size).deflate(inset).translate(Offset(dx, 0f))
        val outline = GlassCapsule.createOutline(bounds.size, layoutDirection, this)
        return Path().apply {
            addOutline(outline)
            translate(bounds.topLeft)
        }
    }

    val inside = capsule(rim)
    val outline = Path.combine(PathOperation.Difference, capsule(0f), inside)
    val shift = 1.25.dp.toPx()
    val shrink = rim + .75.dp.toPx()
    val sides = Path().apply {
        addPath(Path.combine(PathOperation.Difference, capsule(shrink, -shift), inside))
        addPath(Path.combine(PathOperation.Difference, capsule(shrink, shift), inside))
    }
    val outlineAlpha = if (darkGlass) 89f / 255f else .10f
    val sidesAlpha = if (darkGlass) 89f / 255f else 47f / (255f * (1f - outlineAlpha))
    val shade = if (darkGlass) Brush.verticalGradient(
        0f to Color.Black.copy(alpha = .04f), .5f to Color.Black.copy(alpha = .04f * .32f),
        1f to Color.Transparent, startY = rim, endY = rim + 30.dp.toPx()
    ) else null
    val band = (6.dp.toPx() / size.height).coerceAtMost(.5f)
    val glow = Color.White.copy(alpha = 13f / 255f)
    val innerHighlights = if (darkGlass) Brush.verticalGradient(
        0f to glow, band * .5f to glow.copy(alpha = glow.alpha * .32f), band to Color.Transparent,
        1f - band to Color.Transparent, 1f - band * .5f to glow.copy(alpha = glow.alpha * .32f), 1f to glow
    ) else null
    val fallbackHighlight = if (Build.VERSION.SDK_INT < 33) {
        val bright = directionalLight.color
        Brush.verticalGradient(
            0f to bright, .15f to bright.copy(alpha = .07f), .32f to Color.Transparent,
            .68f to Color.Transparent, .85f to bright.copy(alpha = .07f), 1f to bright
        )
    } else null
    val fallbackRim = fallbackHighlight?.let { Path.combine(PathOperation.Difference, inside, capsule(shrink)) }

    onDrawBehind {
        drawPath(outline, Color.Black, alpha = outlineAlpha)
        drawPath(sides, Color.Black, alpha = sidesAlpha)
        if (shade != null && innerHighlights != null) {
            drawPath(inside, shade)
            drawPath(inside, innerHighlights, blendMode = BlendMode.Plus)
        }
        if (fallbackRim != null) {
            drawPath(fallbackRim, fallbackHighlight, blendMode = BlendMode.Plus)
        }
    }
}

private const val ReflectionMask = """
    uniform shader light;
    uniform shader edge;
    uniform float depthDp;
    half4 main(float2 coord) {
        float depth = (1.0 - edge.eval(coord).a) * depthDp;
        float mask = smoothstep(0.45, 0.72, depth) * (1.0 - smoothstep(0.80, 1.48, depth));
        return light.eval(coord) * mask;
    }
"""

private const val CapsuleLens = """
    uniform shader content;
    uniform float2 halfSize;
    uniform float inset;
    uniform float height;
    uniform float amount;
    uniform float dispersion;
    uniform float maxShift;
    half4 main(float2 coord) {
        float2 p = coord - inset - halfSize;
        float radius = min(halfSize.x, halfSize.y);
        float2 line = halfSize - radius;
        float2 delta = p - clamp(p, -line, line);
        float len = length(delta);
        float inside = radius - len;
        if (inside >= height || len < 0.001) return content.eval(coord);
        float t = clamp(1.0 - inside / height, 0.0, 1.0);
        float d = amount * (1.0 - sqrt(1.0 - t * t));
        float2 normal = delta / len;
        float2 uv = coord - d * normal;
        float diagonal = (p.x * p.y) / max(1.0, halfSize.x * halfSize.y);
        float2 split = normal * clamp(d * diagonal * dispersion, -maxShift, maxShift);
        half4 center = content.eval(uv);
        half4 red = content.eval(uv - split);
        half4 blue = content.eval(uv + split);
        half alpha = max(center.a, max(red.a, blue.a));
        return half4(mix(center.rgb, half3(red.r, center.g, blue.b), 0.72), alpha);
    }
"""

private const val GlassMaterial = """
    uniform shader content;
    uniform float lightTheme;
    uniform float fillStrength;
    uniform float2 yBounds;
    half4 main(float2 coord) {
        half4 color = content.eval(coord);
        if (lightTheme > 0.5) {
            half3 fill = color.rgb * (0.75 * 0.75) + (0.25 + 0.60 * 68.0 / 255.0);
            float lum = dot(fill, half3(0.30, 0.59, 0.11));
            half3 tinted = fill + 0.20 * (248.0 / 255.0 - lum);
            float slope = smoothstep(yBounds.x, yBounds.y, coord.y) - 0.5;
            color.rgb = mix(color.rgb, tinted, fillStrength) + slope * (6.0 / 255.0);
        } else {
            float luma = dot(color.rgb, half3(0.2126, 0.7152, 0.0722));
            float chroma = max(max(color.r, color.g), color.b) - min(min(color.r, color.g), color.b);
            float photo = smoothstep(0.08, 0.30, max(luma, chroma));
            float transmission = 0.83 - 0.54 * smoothstep(0.04, 0.80, luma);
            color.rgb = mix(half3(32.0 / 255.0), color.rgb * transmission + half3(0.102), photo);
        }
        return color;
    }
"""
