package com.azeyn.player.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FocusRow
import com.azeyn.player.ui.focusSoon
import com.azeyn.player.ui.glass
import com.azeyn.player.ui.liquidRim
import com.azeyn.player.ui.neonFocus
import com.azeyn.player.ui.tr

/*
 * Building blocks of the settings: cards that sit side by side when the
 * screen is wide enough, and fields that open a small pop-up to choose from
 * instead of long rows of buttons.
 */

/**
 * Sub-pages of the settings (glass design): a choice with many options opens
 * as its own page in the content area instead of a pop-up. Back returns to
 * the row that opened it.
 */
internal class SettingsNav {
    class Page(val title: String, val origin: String?, val content: @Composable () -> Unit)
    val stack = androidx.compose.runtime.mutableStateListOf<Page>()
    /** Title of the row to focus again after going back (rows are composed anew). */
    var restore by mutableStateOf<String?>(null)
    fun push(title: String, origin: String?, content: @Composable () -> Unit) { stack.add(Page(title, origin, content)) }
    fun pop() { stack.removeLastOrNull()?.let { restore = it.origin } }
    fun clear() { stack.clear() }
}

internal val LocalSettingsNav = androidx.compose.runtime.staticCompositionLocalOf<SettingsNav?> { null }

/** Ink colour on the white focus pill of the glass design. */
internal val FocusInk = Color(0xFF1B1E24)

/** Places [cards] in as many columns as fit (each at least [minWidth] wide). */
@Composable
internal fun SettingsGrid(minWidth: Dp = 340.dp, cards: List<@Composable () -> Unit>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / minWidth).toInt().coerceIn(1, 3)
        // Fill column by column in reading order: card i goes to column i % columns.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (c in 0 until columns) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    cards.filterIndexed { i, _ -> i % columns == c }.forEach { it() }
                }
            }
        }
    }
}

/** A titled group of settings. */
@Composable
internal fun SettingsCard(title: String, description: String? = null, content: @Composable () -> Unit) {
    if (Az.glassDesign) {
        // Section: small caps heading, then the rows (each row is its own glass field).
        Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(title).uppercase(java.util.Locale.getDefault()), color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, modifier = Modifier.padding(start = 6.dp, top = 6.dp))
            description?.let { Text(tr(it), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp)) }
            content()
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(if (Az.glassDesign) 20.dp else 6.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(tr(title), color = Az.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        description?.let { Text(tr(it), color = Az.Muted, fontSize = 12.sp) }
        content()
    }
}

/**
 * One setting as a field: name on the left, current value on the right and a
 * small arrow. OK/tap runs [onClick] (usually: open the pop-up).
 */
@Composable
internal fun SettingField(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Color.White,
    arrow: String = "▾",
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    if (Az.glassDesign) {
        val shape = RoundedCornerShape(18.dp)
        val scale by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.02f else 1f, label = "row")
        Row(
            modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .then(
                    if (focused) Modifier.shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                        .background(Color.White.copy(alpha = 0.94f), shape)
                    else Modifier.clip(shape).liquidRim(shape, tint = 0.09f)
                )
                .onFocusChanged { focused = it.isFocused }
                .clickable(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(tr(title), color = if (focused) FocusInk else Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
            Text(value, color = if (focused) FocusInk.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.8f), fontSize = 15.sp,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (arrow == "›") Text("  ›", color = if (focused) FocusInk.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.6f), fontSize = 18.sp)
        }
        return
    }
    val shape = RoundedCornerShape(Az.corner)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .then(
                if (focused) Modifier.neonFocus(true)
                // Glass: a faint white field; classic: dark field (alpha relative to the surface colour).
                else if (Az.glassDesign) Modifier.liquidRim(shape, tint = 0.05f)
                else Modifier.background(Az.Surface.copy(alpha = 0.55f), shape)
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(tr(title), color = Az.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
        Text(value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        Text("  $arrow", color = Az.Muted, fontSize = 13.sp)
    }
}

/** A button-like field for actions ("Jetzt prüfen", "Verlauf löschen" …). */
@Composable
internal fun ActionField(title: String, value: String = "", onClick: () -> Unit) =
    SettingField(title, value, arrow = "›", onClick = onClick)

/** One option on a settings sub-page: glass row, white when focused, check mark when chosen. */
@Composable
private fun OptionRow(text: String, hint: String?, chosen: Boolean, modifier: Modifier, leading: (@Composable () -> Unit)?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(
                if (focused) Modifier.shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                    .background(Color.White.copy(alpha = 0.94f), shape)
                else Modifier.clip(shape).liquidRim(shape, tint = if (chosen) 0.16f else 0.09f)
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(text, color = if (focused) FocusInk else Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            hint?.let { Text(tr(it), color = if (focused) FocusInk.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 2) }
        }
        if (chosen) Text("✓", color = if (focused) FocusInk else Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

/** List of options as a settings sub-page; focus starts on the chosen one. */
@Composable
internal fun <T> OptionsPage(
    options: List<T>,
    selected: (T) -> Boolean,
    label: (T) -> String,
    description: String?,
    hint: (T) -> String?,
    leading: (@Composable (T) -> Unit)?,
    onPick: (T) -> Unit
) {
    val first = remember { FocusRequester() }
    val start = options.indexOfFirst(selected).coerceAtLeast(0)
    LaunchedEffect(Unit) { focusSoon(first) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        description?.let { Text(tr(it), color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)) }
        options.forEachIndexed { i, option ->
            val lead: (@Composable () -> Unit)? = if (leading != null) ({ leading(option) }) else null
            OptionRow(label(option), hint(option), selected(option), if (i == start) Modifier.focusRequester(first) else Modifier, lead) { onPick(option) }
        }
    }
}

/** Pop-up list; the chosen entry is marked and gets the focus. */
@Composable
internal fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: (T) -> Boolean,
    label: (T) -> String,
    description: String? = null,
    hint: (T) -> String? = { null },
    leading: (@Composable (T) -> Unit)? = null,
    multi: Boolean = false,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit
) {
    // Glass design: no pop-up, the list opens as a sub-page of the settings.
    val nav = LocalSettingsNav.current
    if (Az.glassDesign && nav != null) {
        LaunchedEffect(Unit) {
            nav.push(title, null) {
                OptionsPage(options, selected, label, description, hint, leading) { o -> onPick(o); if (!multi) nav.pop() }
            }
            onDismiss()
        }
        return
    }
    val first = remember { FocusRequester() }
    val start = options.indexOfFirst(selected).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    LaunchedEffect(Unit) { focusSoon(first) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(440.dp).background(Az.ElevatedSolid, RoundedCornerShape(6.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(tr(title), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            description?.let { Text(tr(it), color = Az.Muted, fontSize = 12.sp) }
            Spacer(Modifier.size(2.dp))
            LazyColumn(Modifier.heightIn(max = 380.dp), state = listState, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(options.size) { i ->
                    val option = options[i]
                    val on = selected(option)
                    FocusRow(
                        onClick = { onPick(option); if (!multi) onDismiss() },
                        selected = on,
                        modifier = if (i == start) Modifier.focusRequester(first) else Modifier
                    ) {
                        if (leading != null) { leading(option); Spacer(Modifier.width(10.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(label(option), color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            hint(option)?.let { Text(tr(it), color = Az.Muted, fontSize = 12.sp, maxLines = 2) }
                        }
                        Text(if (on) "✓" else "", color = Az.Cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (multi) item {
                    FocusRow(onClick = onDismiss) {
                        Text(tr("Fertig"), color = Az.Cyan, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Field + pop-up for one choice out of [options]. */
@Composable
internal fun <T> SelectSetting(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    description: String? = null,
    hint: (T) -> String? = { null },
    leading: (@Composable (T) -> Unit)? = null,
    guard: ((() -> Unit) -> Unit)? = null,
    onSelect: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val shown: (@Composable () -> Unit)? = if (leading != null) ({ leading(selected) }) else null
    val nav = LocalSettingsNav.current
    if (Az.glassDesign && nav != null) {
        val origin = remember { FocusRequester() }
        // Coming back from this row's page: the focus returns here.
        LaunchedEffect(nav.restore) {
            if (nav.restore == title && nav.stack.isEmpty()) { nav.restore = null; focusSoon(origin) }
        }
        // Up to three choices: OK switches to the next one. More: own page, which stays open after choosing.
        val small = options.size <= 3
        SettingField(title, label(selected), modifier = Modifier.focusRequester(origin), leading = shown, arrow = if (small) "" else "›") {
            val action = {
                if (small) {
                    val i = options.indexOf(selected)
                    onSelect(options[(i + 1) % options.size])
                } else nav.push(title, title) {
                    var current by remember { mutableStateOf(selected) }
                    OptionsPage(options, { it == current }, label, description, hint, leading) { current = it; onSelect(it) }
                }
            }
            if (guard != null) guard { action() } else action()
        }
        return
    }
    SettingField(title, label(selected), leading = shown) {
        if (guard != null) guard { open = true } else open = true
    }
    if (open) ChoiceDialog(
        title = title, options = options, selected = { it == selected }, label = label,
        description = description, hint = hint, leading = leading,
        onDismiss = { open = false }, onPick = onSelect
    )
}

/** On/off as a field with a pop-up (An / Aus). */
@Composable
internal fun SwitchSetting(title: String, on: Boolean, description: String? = null, onLabel: String = "An", offLabel: String = "Aus", onChange: (Boolean) -> Unit) =
    SelectSetting(title, listOf(true, false), on, { tr(if (it) onLabel else offLabel) }, description = description, onSelect = onChange)

/** Small colour dot for the accent choice. */
@Composable
internal fun ColorDot(color: Color, size: Dp = 18.dp) {
    Box(Modifier.size(size).background(color, CircleShape).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape))
}
