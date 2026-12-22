package com.monetcarlos.monetsu.manager

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.*
import com.monetcarlos.monetsu.manager.glass.*
import kotlin.math.abs

@Composable internal fun ink() = colorResource(R.color.ink)
@Composable internal fun muted() = colorResource(R.color.muted)
@Composable internal fun accent() = colorResource(R.color.link)
@Composable internal fun paper() = colorResource(R.color.surface)
@Composable internal fun canvasColor() = colorResource(R.color.page)
internal val cardShape = RoundedCornerShape(24.dp)

@Composable internal fun Label(value: String, size: Int = 16, color: Color = ink(),
    weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) =
    BasicText(value, modifier, style = TextStyle(color = color, fontSize = size.sp, lineHeight = (size * 1.36f).sp,
        fontWeight = weight), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable internal fun Glyph(name: String, color: Color = ink(), side: Int = 23) {
    val context = LocalContext.current
    val glyph = remember(context,name) { StudioUi.Glyph(context, name, color.toArgb()) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.size(side.dp)) {
        glyph.tint(color.toArgb())
        glyph.drawAt(drawContext.canvas.nativeCanvas, size.width, size.height, rtl)
    }
}

@Composable internal fun Tile(icon: String, color: Color) {
    Box(Modifier.size(36.dp).background(Brush.verticalGradient(listOf(lerp(color, Color.White, .19f),color)),
        RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) { Glyph(icon,Color.White,21) }
}

@Composable internal fun Block(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(cardShape).background(paper()).hdrOptionFill(LocalGlassHdr.current),
        content = content,
    )
}

@Composable internal fun Rule() = Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(.6.dp)
    .background(colorResource(R.color.divider)))

@Composable
internal fun <T> FilterOptions(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val active = option == selected
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (active) accent().copy(alpha = .14f) else paper())
                    .selectable(selected = active, role = Role.RadioButton) { onSelect(option) }
                    .heightIn(min = 48.dp).padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Label(label(option), 14, if (active) accent() else ink())
            }
        }
    }
}

@Composable
internal fun <T> SegmentedOptions(
    options: List<T>,
    selection: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    val segmentShape = RoundedCornerShape(13.dp)
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min)
            .background(paper(), RoundedCornerShape(16.dp))
            .padding(3.dp)
            .selectableGroup()
    ) {
        options.forEach { option ->
            val selected = option == selection
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                    .clip(segmentShape)
                    .background(if (selected) accent().copy(alpha = .13f) else Color.Transparent)
                    .selectable(selected, role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    label(option),
                    style = TextStyle(
                        color = if (selected) accent() else muted(),
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun StatusFilterButton(
    label: String,
    active: Boolean,
    description: String? = null,
    onClick: () -> Unit,
) {
    val color = if (active) accent() else muted()
    Box(
        Modifier.widthIn(max = 160.dp).heightIn(min = 44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.background(if (active) color.copy(alpha = .13f) else paper(), CircleShape)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Label(label, 13, color, FontWeight.Medium, Modifier.weight(1f, fill = false), lines = 2)
            Glyph("chevron_down", color, 14)
        }
    }
}

@Composable
internal fun <T> ChoiceOptions(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        options.forEach { option ->
            val isSelected = option == selected
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Label(label(option), modifier = Modifier.weight(1f))
                if (isSelected) Glyph("check", accent(), 20)
            }
        }
    }
}

@Composable
internal fun Line(
    title: String,
    detail: String = "",
    click: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = click).padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Label(title,17,weight=FontWeight.Medium)
            if (detail.isNotBlank()) Label(detail,13,muted())
        }
        Glyph("chevron",colorResource(R.color.chevron),17)
    }
}

@Composable internal fun Action(text:String, modifier: Modifier=Modifier, primary:Boolean=false, danger:Boolean=false,
    click:()->Unit) {
    val background = paper()
    val back = rememberCanvasBackdrop { drawRect(background) }
    val tint = when { danger -> Color(0xFFD63C35); primary -> colorResource(R.color.primary_button); else -> colorResource(R.color.soft) }
    LiquidButton(click, back, modifier, surfaceColor=tint, contentPadding=12.dp, castShadow=primary) {
        Label(text,16,if(primary || danger) Color.White else accent(),FontWeight.SemiBold,lines=1)
    }
}

@Composable internal fun Switch(value:Boolean, title:String, toggle:(Boolean)->Unit) {
    val base = paper()
    val back = rememberCanvasBackdrop { drawRect(base) }
    val current = rememberUpdatedState(value)
    val act = rememberUpdatedState(toggle)
    val view = LocalView.current
    val change = remember(view) { { v:Boolean ->
        if (v != current.value) {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            act.value(v)
        }
    } }
    LiquidToggle({ current.value }, change, back, Modifier.semantics {
        contentDescription = title
        role = Role.Switch
        toggleableState = androidx.compose.ui.state.ToggleableState(value)
        onClick { change(!value); true }
    })
}

internal enum class DockTab(val page: Int, val label: Int, val icon: String) {
    HOME(0, R.string.ms_home, "home"),
    APPS(1, R.string.ms_apps, "app_grid"),
    PLUGINS(3, R.string.ms_tools_addons_tab, "plug"),
    TERMINAL(4, R.string.ms_tools_terminal, "code"),
    SETTINGS(2, R.string.ms_settings, "gear"),
}

@Composable internal fun Dock(tab: Int, tabs: List<DockTab>, choose: (Int) -> Unit, back: Backdrop, modifier: Modifier) {
    val selectedTab = rememberUpdatedState(tab)
    val callback = rememberUpdatedState(choose)
    val read = remember(tabs) { { tabs.indexOfFirst { it.page == selectedTab.value }.coerceAtLeast(0) } }
    val write = remember(tabs) { { index: Int -> tabs[index].page.let { if (it != selectedTab.value) callback.value(it) } } }
    val visibleSelection = tabs.any { it.page == tab }
    val normal = ink()
    val blue = if(isSystemInDarkTheme()) Color(0xFF0091FF) else Color(0xFF0088FF)
    LiquidBottomTabs(read, write, back, tabs.size, modifier, showSelection = visibleSelection) { selection, reflection, lensBlend ->
        val blend = rememberUpdatedState(lensBlend)
        tabs.forEachIndexed { i, item ->
            val strength by remember(selection,i) { derivedStateOf {
                (1f - abs(selection() - i).coerceAtMost(1f)) * (1f - blend.value())
            } }
            val color = if (reflection) blue else lerp(normal, blue, if (visibleSelection) strength else 0f)
            LiquidBottomTab({write(i)},Modifier.semantics(mergeDescendants=true) { selected = tab == item.page },!reflection) {
                Glyph(item.icon,color)
                Label(stringResource(item.label),11,color,FontWeight.Medium,lines=1)
            }
        }
    }
}

@Composable
internal fun PageBackButton(back: () -> Unit) {
    PageHeaderIconButton(stringResource(R.string.ms_back), "back", back)
}

@Composable
internal fun RefreshIconButton(onClick: () -> Unit) {
    PageHeaderIconButton(stringResource(R.string.ms_refresh), "refresh", onClick)
}

@Composable
private fun PageHeaderIconButton(label: String, icon: String, onClick: () -> Unit) {
    val surface = canvasColor()
    val backdrop = rememberCanvasBackdrop { drawRect(surface) }
    LiquidIconButton(backdrop, label, isSystemInDarkTheme(), onClick) {
        Glyph(icon)
    }
}

@Composable
internal fun Page(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ScrollViewport { top, bottom ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 18.dp, top = top + 18.dp, end = 18.dp, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PageBackButton(back)
            Label(title, 32, weight = FontWeight.Bold)
            content()
        }
    }
}
