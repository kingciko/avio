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
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FocusRow
import com.azeyn.player.ui.focusSoon
import com.azeyn.player.ui.glass
import com.azeyn.player.ui.neonFocus
import com.azeyn.player.ui.tr

/*
 * Building blocks of the settings: cards that sit side by side when the
 * screen is wide enough, and fields that open a small pop-up to choose from
 * instead of long rows of buttons.
 */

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
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(com.azeyn.player.ui.AzRadii.card)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(tr(title), color = Az.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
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
    val shape = RoundedCornerShape(com.azeyn.player.ui.AzRadii.sm)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .then(if (focused) Modifier.neonFocus(true) else Modifier.background(Az.Secondary, shape))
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
    optionFont: ((T) -> FontFamily)? = null,
    multi: Boolean = false,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit
) {
    val first = remember { FocusRequester() }
    val start = options.indexOfFirst(selected).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    LaunchedEffect(Unit) { focusSoon(first) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(440.dp).background(Az.ElevatedSolid, RoundedCornerShape(com.azeyn.player.ui.AzRadii.dialog)).padding(16.dp),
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
                        Text(if (on) "✓" else "", color = Az.Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (multi) item {
                    FocusRow(onClick = onDismiss) {
                        Text(tr("Fertig"), color = Az.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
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
