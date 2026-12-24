package com.monetcarlos.monetsu.manager

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.monetcarlos.monetsu.manager.glass.GlassCapsule
import com.monetcarlos.monetsu.manager.glass.LocalGlassHdr
import com.monetcarlos.monetsu.manager.glass.hdrGlassHighlight
import com.monetcarlos.monetsu.manager.glass.regularGlassControl
import com.monetcarlos.monetsu.manager.glass.regularGlassShadow

/** The tools search style from Super Monet, shared across the app lists. */
@Composable
internal fun AppSearchField(
    query: String,
    @StringRes placeholder: Int = R.string.ms_search_apps,
    onQueryChange: (String) -> Unit,
) {
    val page = canvasColor()
    val backdrop = rememberCanvasBackdrop { drawRect(page) }
    val dark = isSystemInDarkTheme()
    val shadow = remember(dark) { regularGlassShadow(dark) }
    val keyboard = LocalSoftwareKeyboardController.current
    val clearLabel = stringResource(R.string.ms_clear_search)
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(
        if (pressed) 1f else 0f, spring(.82f, 460f), label = "Search glass press",
    )

    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = TextStyle(color = ink(), fontSize = 15.sp),
        cursorBrush = SolidColor(accent()),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        decorationBox = { input ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        pressed = true
                        try {
                            waitForUpOrCancellation(pass = PointerEventPass.Initial)
                        } finally {
                            pressed = false
                        }
                    }
                },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier.matchParentSize().padding(2.dp)
                        .regularGlassControl(backdrop, dark, shadow, pressProgress = { press })
                        .hdrGlassHighlight(LocalGlassHdr.current, intensity = .8f)
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(42.dp, 44.dp), contentAlignment = Alignment.Center) {
                        Glyph("search", muted())
                    }
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Label(stringResource(placeholder), 15, muted(), lines = 1)
                        input()
                    }
                    if (query.isEmpty()) {
                        Spacer(Modifier.size(42.dp, 44.dp))
                    } else {
                        Box(
                            Modifier.size(42.dp, 44.dp).clip(GlassCapsule)
                                .clickable(role = Role.Button) { onQueryChange("") }
                                .semantics { contentDescription = clearLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Glyph("close", muted())
                        }
                    }
                }
            }
        },
    )
}
