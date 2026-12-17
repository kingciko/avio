package com.avio.player.ui.settings

import com.avio.player.ui.glassOutline
import com.avio.player.ui.frostedGlass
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import com.avio.player.ui.focusSoon
import com.avio.player.ui.glass
import com.avio.player.ui.neonFocus
import com.avio.player.ui.tr

/*
 * Building blocks of the settings: cards that sit side by side when the
 * screen is wide enough, and fields that open a small pop-up to choose from
 * instead of long rows of buttons.
 */

/**
 * Sub-pages of the settings: a choice with many options opens as its own page
 * in the content area instead of a pop-up. Back returns to the row that opened it.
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

/** Places [cards] in as many columns as fit (each at least [minWidth] wide). */
@Composable
internal fun SettingsGrid(@Suppress("UNUSED_PARAMETER") minWidth: Dp = 340.dp, cards: List<@Composable () -> Unit>) {
    // One card under the other, each over the full width: compact and easy to walk with up/down.
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.forEach { it() }
    }
}

/** A titled group of settings. */
@Composable
internal fun SettingsCard(title: String, description: String? = null, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(com.avio.player.ui.AzRadii.card)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(tr(title), color = Az.AccentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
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
    valueColor: Color = Az.Text,
    valueFont: FontFamily? = null,
    arrow: String = "▾",
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(com.avio.player.ui.AzRadii.sm)
    // Coming back from this row's sub-page, or the screen was rebuilt after a change
    // (text size, colour): the focus returns to this row, retried until it is laid out.
    val nav = LocalSettingsNav.current
    val origin = remember { FocusRequester() }
    if (nav != null) LaunchedEffect(nav.restore) {
        if (nav.restore == title && nav.stack.isEmpty()) {
            // Clear the mark only at the end: clearing it first restarts this effect
            // (its key changes) and cancels the retries before the row got the focus.
            repeat(30) {
                androidx.compose.runtime.withFrameNanos { }
                if (!focused) runCatching { origin.requestFocus() }
            }
            if (nav.restore == title) nav.restore = null
        }
    }
    Row(
        modifier
            .focusRequester(origin)
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .then(if (focused) Modifier.neonFocus(true) else Modifier.glassOutline(shape))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(tr(title), color = Az.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
        Text(value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = valueFont,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("  $arrow", color = Az.Muted, fontSize = 13.sp)
    }
}

/** A button-like field for actions ("Jetzt prüfen", "Verlauf löschen" …). */
@Composable
internal fun ActionField(title: String, value: String = "", onClick: () -> Unit) =
    SettingField(title, value, arrow = "›", onClick = onClick)

/** One option on a settings sub-page: check mark when chosen. */
@Composable
private fun OptionRow(text: String, hint: String?, chosen: Boolean, modifier: Modifier, leading: (@Composable () -> Unit)?, font: FontFamily? = null, onClick: () -> Unit) {
    // Each option with a fine contour; the inside stays the panel's glass.
    FocusRow(onClick = onClick, selected = chosen, modifier = modifier.heightIn(min = 48.dp)
        .glassOutline(RoundedCornerShape(16.dp))) {
        if (leading != null) { leading(); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f)) {
            Text(text, color = Az.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontFamily = font, fontWeight = if (font != null) FontWeight.Medium else FontWeight.Normal)
            hint?.let { Text(tr(it), color = Az.Muted, fontSize = 12.sp, maxLines = 2) }
        }
        Text(if (chosen) "✓" else "", color = Az.AccentText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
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
    optionFont: ((T) -> FontFamily)? = null,
    onPick: (T) -> Unit
) {
    val first = remember { FocusRequester() }
    val start = options.indexOfFirst(selected).coerceAtLeast(0)
    LaunchedEffect(Unit) { focusSoon(first) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        description?.let { Text(tr(it), color = Az.Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp)) }
        options.forEachIndexed { i, option ->
            val lead: (@Composable () -> Unit)? = if (leading != null) ({ leading(option) }) else null
            OptionRow(label(option), hint(option), selected(option), if (i == start) Modifier.focusRequester(first) else Modifier, lead, optionFont?.invoke(option)) { onPick(option) }
        }
    }
}

/** Pop-up list; the chosen entry is marked and gets the focus. Inside the settings: a sub-page instead. */
@Composable
internal fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: (T) -> Boolean,
    label: (T) -> String,
    description: String? = null,
    hint: (T) -> String? = { null },
    leading: (@Composable (T) -> Unit)? = null,
    optionFont: ((T) -> FontFamily)? = null,
    multi: Boolean = false,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit
) {
    val nav = LocalSettingsNav.current
    if (nav != null) {
        LaunchedEffect(Unit) {
            nav.push(title, title) {
                // Single choice: the page stays open and marks the new entry; Back returns to the row.
                var picked by remember { mutableStateOf<List<T>>(emptyList()) }
                val isSelected: (T) -> Boolean = if (multi || picked.isEmpty()) selected else ({ it == picked.first() })
                OptionsPage(options, isSelected, label, description, hint, leading, optionFont) { o -> onPick(o); if (!multi) picked = listOf(o) }
            }
            onDismiss()
        }
        return
    }
    val first = remember { FocusRequester() }
    val start = options.indexOfFirst(selected).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    LaunchedEffect(Unit) { focusSoon(first) }
    com.avio.player.ui.AnimatedDialog(onDismissRequest = onDismiss) {
        com.avio.player.ui.DialogBlur()
        Column(
            Modifier.width(440.dp).frostedGlass().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(tr(title), color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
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
                            Text(label(option), color = Az.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                fontFamily = optionFont?.invoke(option),
                                fontWeight = if (optionFont != null) FontWeight.Medium else FontWeight.Normal)
                            hint(option)?.let { Text(tr(it), color = Az.Muted, fontSize = 12.sp, maxLines = 2) }
                        }
                        Text(if (on) "✓" else "", color = Az.AccentText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (multi) item {
                    FocusRow(onClick = onDismiss) {
                        Text(tr("Fertig"), color = Az.AccentText, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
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
    valueFont: FontFamily? = null,
    optionFont: ((T) -> FontFamily)? = null,
    guard: ((() -> Unit) -> Unit)? = null,
    onSelect: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val shown: (@Composable () -> Unit)? = if (leading != null) ({ leading(selected) }) else null
    val nav = LocalSettingsNav.current
    if (nav != null) {
        // Up to three choices: OK switches to the next one. More: own page, which stays open after choosing.
        val small = options.size <= 3
        SettingField(title, label(selected),
            leading = shown, valueFont = valueFont, arrow = if (small) "" else "›") {
            val action = {
                if (small) {
                    val i = options.indexOf(selected)
                    onSelect(options[(i + 1) % options.size])
                    // A change can rebuild the screen (e.g. text size): keep the focus on this row.
                    nav.restore = title
                } else nav.push(title, title) {
                    var current by remember { mutableStateOf(selected) }
                    OptionsPage(options, { it == current }, label, description, hint, leading, optionFont) { current = it; onSelect(it) }
                }
            }
            if (guard != null) guard { action() } else action()
        }
        return
    }
    SettingField(title, label(selected), leading = shown, valueFont = valueFont) {
        if (guard != null) guard { open = true } else open = true
    }
    if (open) ChoiceDialog(
        title = title, options = options, selected = { it == selected }, label = label,
        description = description, hint = hint, leading = leading, optionFont = optionFont,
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
    Box(Modifier.size(size).background(color, CircleShape).border(1.dp, Az.Text.copy(alpha = 0.35f), CircleShape))
}
