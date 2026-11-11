package com.azeyn.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

/**
 * AZEYN colours: deep navy surfaces with calm blues.
 * [Cyan] is the soft, washed-out blue used for highlights and progress;
 * [Violet] is the stronger blue used for focus and primary buttons.
 * (Names kept from the first palette so existing screens pick up the change.)
 */
object Az {
    val Bg = Color(0xFF0B1220)
    /** Frosted, see-through card colours over the dynamic background. */
    val Surface = Color(0x8C131C2E)
    val Elevated = Color(0xB32A3A5C)
    /** Opaque variants for menus and dialogs. */
    val SurfaceSolid = Color(0xFF131C2E)
    val ElevatedSolid = Color(0xFF1C2840)
    val Glass = Color(0x24FFFFFF)
    val GlassEdge = Color(0x59FFFFFF)
    val Cyan = Color(0xFF8EAEDC)
    val Violet = Color(0xFF3A63B8)
    val Muted = Color(0xFF9AA6BB)
    val Error = Color(0xFFE5636B)
}

/**
 * A full-width row that can be reached with the remote. It turns violet while
 * focused; [onFocused] fires once each time focus arrives.
 */
@Composable
fun FocusRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onFocused: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> Az.Violet
        selected -> Az.Violet.copy(alpha = 0.25f)
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .onFocusChanged { state ->
                val now = state.isFocused
                if (now && !focused) onFocused?.invoke()
                focused = now
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** Channel logo or cover, cached on disk by the image loader. Shows a TV glyph when missing. */
@Composable
fun NetImage(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    if (url.isNullOrBlank()) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("▣", color = Az.Muted, fontSize = 18.sp) }
    } else {
        AsyncImage(model = url, contentDescription = null, modifier = modifier, contentScale = contentScale)
    }
}

/**
 * Search field for one section. On a TV remote up/down leave the field instead
 * of moving the text cursor; "search" on the keyboard moves down to the results.
 */
@Composable
fun SectionSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.material3.OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, color = Az.Muted, fontSize = 14.sp) },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp),
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            imeAction = androidx.compose.ui.text.input.ImeAction.Search
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
            onSearch = { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }
        ),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Az.Cyan,
            unfocusedBorderColor = Az.Elevated,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedContainerColor = Az.Surface,
            unfocusedContainerColor = Az.Surface,
            cursorColor = Az.Cyan
        ),
        modifier = modifier.fillMaxWidth().tvSearchKeys(focusManager)
    )
}

private fun Modifier.tvSearchKeys(focusManager: androidx.compose.ui.focus.FocusManager): Modifier =
    this.then(Modifier.onPreviewKeyEvent { event ->
        if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            androidx.compose.ui.input.key.Key.DirectionDown ->
                focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
            androidx.compose.ui.input.key.Key.DirectionUp ->
                focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)
            else -> false
        }
    })

/** Lower-case, umlauts spelled out, punctuation removed — for forgiving name search. */
fun searchKey(value: String): String = value.lowercase()
    .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
    .replace(Regex("[^a-z0-9]+"), " ").trim()
