package com.azeyn.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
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
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(
                when {
                    focused -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFF5A86D8), Az.Violet))).glassLight()
                    selected -> Modifier.background(Color.White.copy(alpha = 0.12f)).glassLight()
                    else -> Modifier
                }
            )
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

/**
 * Frosted glass surface: a soft white sheen, a light top edge and a hairline
 * border, as used for panels, cards and the side menu.
 */
fun Modifier.glass(shape: Shape = RoundedCornerShape(18.dp), strong: Boolean = false): Modifier =
    this.clip(shape)
        .background(
            Brush.verticalGradient(
                if (strong) listOf(Color(0x38FFFFFF), Color(0x12FFFFFF))
                else listOf(Color(0x24FFFFFF), Color(0x08FFFFFF))
            )
        )
        .glassLight()

/**
 * 3D look without an outline: light falls in from the top left, the top
 * edge catches a soft sheen and the lower part sinks into a gentle shadow.
 */
fun Modifier.glassLight(): Modifier = this.drawBehind {
    if (size.minDimension <= 0f) return@drawBehind
    drawRect(
        Brush.radialGradient(
            listOf(Color(0x26FFFFFF), Color.Transparent),
            center = androidx.compose.ui.geometry.Offset(size.width * 0.15f, 0f),
            radius = size.maxDimension * 0.9f
        )
    )
    drawRect(Brush.verticalGradient(0f to Color(0x2EFFFFFF), 0.08f to Color.Transparent))
    drawRect(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0x33000000)))
}

/**
 * Moves focus to [requester] on item [index] of a list: scrolls it into view
 * if needed and retries for a few frames until the item is laid out.
 */
suspend fun androidx.compose.foundation.lazy.LazyListState.focusItem(
    index: Int,
    requester: androidx.compose.ui.focus.FocusRequester
) {
    if (index < 0) return
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) runCatching { scrollToItem(index) }
    focusSoon(requester)
}

/** Grid version of [focusItem]. */
suspend fun androidx.compose.foundation.lazy.grid.LazyGridState.focusItem(
    index: Int,
    requester: androidx.compose.ui.focus.FocusRequester
) {
    if (index < 0) return
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) runCatching { scrollToItem(index) }
    focusSoon(requester)
}

suspend fun focusSoon(requester: androidx.compose.ui.focus.FocusRequester) {
    repeat(5) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { requester.requestFocus() }
    }
}

/**
 * Compact choice tile for settings: glass when idle, blue when chosen,
 * white while focused. Several sit side by side in a row.
 */
@Composable
fun ChoiceTile(
    title: String,
    subtitle: String? = null,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    androidx.compose.foundation.layout.Column(
        modifier
            .height(74.dp)
            .then(
                when {
                    focused -> Modifier.clip(shape).background(Color.White)
                    selected -> Modifier.clip(shape)
                        .background(Brush.verticalGradient(listOf(Color(0xFF5A86D8), Az.Violet)))
                        .glassLight()
                    else -> Modifier.glass(shape)
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        val main = if (focused) Color(0xFF0B1220) else Color.White
        Text(
            (if (selected) "✓ " else "") + title, color = main, fontSize = 15.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        subtitle?.let {
            Text(
                it, color = if (focused) Color(0xFF34405A) else Color.White.copy(alpha = 0.7f), fontSize = 11.sp,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

/** Lets the side menu hand focus to the current page (its selected group). */
class ContentEntry {
    var focus: (() -> Unit)? = null
}

val LocalContentEntry = androidx.compose.runtime.staticCompositionLocalOf { ContentEntry() }

/**
 * Down at the end of a list stays there instead of jumping into the side
 * menu (which sits beside the list and would otherwise be picked).
 */
fun Modifier.stopAtBottom(): Modifier = this
    .focusProperties {
        onExit = {
            if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Down) cancelFocusChange()
        }
    }
    .focusGroup()
