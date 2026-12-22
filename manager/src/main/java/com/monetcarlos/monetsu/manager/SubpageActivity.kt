package com.monetcarlos.monetsu.manager

import android.animation.ValueAnimator
import android.os.Build
import android.os.Bundle
import android.view.animation.PathInterpolator
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.animation.doOnEnd
import com.kyant.shapes.RoundedRectangle
import com.monetcarlos.monetsu.manager.glass.GlassHdr
import com.monetcarlos.monetsu.manager.glass.LocalGlassHdr
import kotlin.math.roundToInt

private val pageShape = RoundedRectangle(32.dp)

internal class BackMotion(
    animateEntrance: Boolean = false,
    private val onClose: () -> Unit,
) : OnBackPressedCallback(true) {
    var progress by mutableFloatStateOf(0f)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    var entrance by mutableFloatStateOf(if (animateEntrance) 0f else 1f)
        private set
    private var direction = 1f
    private var startProgress = 0f
    private var startOffset = 0f
    private var gestureInProgress = false
    var isClosing = false
        private set
    private var animation: ValueAnimator? = null

    fun enter() {
        if (!gestureInProgress && !isClosing && entrance < 1f) {
            animate(0f, 0f, DIALOG_ENTRANCE_MS, targetEntrance = 1f)
        }
    }

    override fun handleOnBackStarted(backEvent: BackEventCompat) {
        if (isClosing) return
        cancelAnimation()
        gestureInProgress = true
        direction = if (backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
        startProgress = progress
        startOffset = offset
    }

    override fun handleOnBackProgressed(backEvent: BackEventCompat) {
        if (isClosing) return
        val fraction = backEvent.progress.coerceIn(0f, 1f)
        progress = interpolate(startProgress, 1f, fraction)
        offset = interpolate(startOffset, direction, fraction)
    }

    override fun handleOnBackCancelled() {
        gestureInProgress = false
        if (!isClosing) animate(0f, 0f, 200, targetEntrance = 1f)
    }

    override fun handleOnBackPressed() = close(direction)

    fun close(defaultDirection: Float) {
        if (isClosing) return
        isClosing = true
        if (progress == 0f) direction = defaultDirection
        animate(1f, direction, ((1f - progress) * 250).roundToInt().coerceAtLeast(90), complete = onClose)
    }

    fun dispose() {
        remove()
        cancelAnimation()
    }

    private fun cancelAnimation() {
        val running = animation
        animation = null
        running?.cancel()
    }

    private fun animate(
        target: Float,
        targetOffset: Float,
        duration: Int,
        targetEntrance: Float = entrance,
        complete: (() -> Unit)? = null,
    ) {
        cancelAnimation()
        val fromProgress = progress
        val fromOffset = offset
        val fromEntrance = entrance
        val transition = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration.toLong()
            interpolator = PathInterpolator(.4f, 0f, .2f, 1f)
            addUpdateListener {
                val fraction = it.animatedValue as Float
                progress = interpolate(fromProgress, target, fraction)
                offset = interpolate(fromOffset, targetOffset, fraction)
                entrance = interpolate(fromEntrance, targetEntrance, fraction)
            }
            doOnEnd {
                if (animation === it) {
                    animation = null
                    complete?.invoke()
                }
            }
        }
        animation = transition
        transition.start()
    }

    private fun interpolate(from: Float, to: Float, fraction: Float): Float =
        from + (to - from) * fraction
}

abstract class SubpageActivity : LocalizedActivity() {
    private val backMotion by lazy { BackMotion { finish() } }
    private val hdr by lazy { GlassHdr(this) }
    private var animateEntry = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        animateEntry = savedInstanceState == null
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        hdr.applyPreferences()
        onBackPressedDispatcher.addCallback(this, backMotion)
    }

    override fun onResume() {
        super.onResume()
        hdr.applyPreferences()
    }

    override fun onStop() {
        hdr.stop()
        super.onStop()
    }

    protected fun showSubpage(content: @Composable () -> Unit) {
        setContentView(ComposeView(this).apply { setContent {
            val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
            val entry = remember { Animatable(if (animateEntry) 1f else 0f) }
            LaunchedEffect(entry) {
                if (entry.value != 0f) entry.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
            }
            // The preceding activity remains visible while this page slides away.
            Box(Modifier.fillMaxSize().clipToBounds()) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val progress = maxOf(backMotion.progress, entry.value)
                    val offset = entry.value * direction * (1f - backMotion.progress) + backMotion.offset
                    translationX = size.width * offset
                    shape = pageShape
                    clip = progress > 0f
                    shadowElevation = if (progress > 0f) 10.dp.toPx() else 0f
                }.background(canvasColor())) {
                    CompositionLocalProvider(LocalGlassHdr provides hdr, content = content)
                }
            }
        } })
    }

    protected fun returnToParent() {
        val rtl = resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        backMotion.close(if (rtl) -1f else 1f)
    }

    override fun onDestroy() {
        backMotion.dispose()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < 34) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
