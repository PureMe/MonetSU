package com.monetcarlos.monetsu.manager

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object AccentPreference {
    const val KEY = "accent_color_hex"
    private val format = Regex("[0-9a-fA-F]{6}")
    private val preferences by lazy { MonetSUSettings.getPreferences() }
    private var stored by mutableStateOf<String?>(null)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == KEY || key == null) stored = prefs.getString(KEY, null)
    }
    private val initialized by lazy {
        preferences.registerOnSharedPreferenceChangeListener(listener)
        stored = preferences.getString(KEY, null)
    }

    val hex: String?
        get() {
            initialized
            return stored
        }

    val color: Color? get() = hex?.let(::parse)

    fun parse(value: String): Color? =
        value.removePrefix("#").takeIf { it.matches(format) }
            ?.toInt(16)?.let { Color(it or 0xff000000.toInt()) }

    fun set(value: String?) {
        preferences.edit().putString(KEY, value).apply()
    }
}

internal fun readableColor(color: Color, background: Color): Color {
    if (contrast(color, background) >= 4.5f) return color
    val opposite = if (contrast(Color.Black, background) > contrast(Color.White, background)) Color.Black else Color.White
    var low = 0f
    var high = 1f
    repeat(12) {
        val mix = (low + high) / 2
        if (contrast(lerp(color, opposite, mix), background) >= 4.5f) high = mix else low = mix
    }
    return lerp(color, opposite, high)
}

private fun contrast(first: Color, second: Color): Float {
    val a = first.luminance()
    val b = second.luminance()
    return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
}

private val swatches = listOf("#1668CD", "#00845D", "#8752CF", "#B63F70", "#AF521F")

@Composable
internal fun AccentColorOptions(close: () -> Unit) {
    var input by rememberSaveable { mutableStateOf(AccentPreference.hex.orEmpty()) }
    val custom = AccentPreference.parse(input)
    val hint = stringResource(R.string.ms_accent_hex_hint)
    Label(hint, 14, muted())
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (hex in swatches) {
            val swatch = checkNotNull(AccentPreference.parse(hex))
            val selected = custom == swatch
            Box(
                Modifier.size(44.dp).clip(CircleShape).selectable(selected = selected, role = Role.RadioButton) { input = hex }
                    .semantics { contentDescription = hex },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(34.dp).background(swatch, CircleShape)
                        .border(1.dp, ink().copy(alpha = .15f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Glyph("check", readableColor(Color.White, swatch), 17)
                }
            }
        }
    }
    BasicTextField(
        value = input,
        onValueChange = { input = it },
        modifier = Modifier.fillMaxWidth().dialogInputSurface().padding(12.dp)
            .semantics { contentDescription = hint },
        textStyle = TextStyle(color = ink(), fontFamily = FontFamily.Monospace, fontSize = 16.sp),
        cursorBrush = SolidColor(accent()),
        singleLine = true,
        decorationBox = { field ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    if (input.isEmpty()) Label("#1668CD", 16, muted())
                    field()
                }
                Box(Modifier.size(24.dp).background(custom ?: accent(), CircleShape)
                    .border(1.dp, ink().copy(alpha = .15f), CircleShape))
            }
        },
    )
    if (custom != null) {
        Action(stringResource(R.string.ms_accent_apply), Modifier.fillMaxWidth(), primary = true) {
            AccentPreference.set("#" + input.removePrefix("#").uppercase())
            close()
        }
    } else if (input.isNotEmpty()) {
        Label(stringResource(R.string.ms_accent_invalid), 13, muted())
    }
    if (AccentPreference.hex != null) {
        Action(stringResource(R.string.ms_accent_default), Modifier.fillMaxWidth()) {
            AccentPreference.set(null)
            close()
        }
    }
}
