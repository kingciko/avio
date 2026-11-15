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
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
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
 * AVIO colours: deep navy surfaces with calm blues.
 * [Cyan] is the soft, washed-out blue used for highlights and progress;
 * [Violet] is the stronger blue used for focus and primary buttons.
 * (Names kept from the first palette so existing screens pick up the change.)
 */
object Az {
    /** Black page, anthracite menu, dark grey Material surfaces. */
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF16171A)
    val Elevated = Color(0xFF24262B)
    val SurfaceSolid = Color(0xFF16171A)
    val ElevatedSolid = Color(0xFF24262B)
    val Rail = Color(0xFF1F2124)
    /** Neon accent from the settings, full strength: lines, text highlights, glow. */
    val Cyan: Color get() = com.azeyn.player.data.AccentSetting.color
    /** Accent for filled areas (focus, chosen tiles): a bit darker so white text stays readable. */
    val Violet: Color get() = androidx.compose.ui.graphics.lerp(com.azeyn.player.data.AccentSetting.color, Color.Black, 0.35f)
    val Muted = Color(0xFF9A9FA8)
    val Error = Color(0xFFFF5A5F)
    val Glass = Color(0x14FFFFFF)
    val GlassEdge = Color(0x22FFFFFF)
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .neonFocus(focused, selected)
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
    val context = androidx.compose.ui.platform.LocalContext.current
    val tv = remember { isTvDevice(context) }
    var editing by remember { mutableStateOf(false) }
    if (tv && !editing) {
        // TV: only a small magnifier button; passing it never opens the keyboard,
        // OK switches to typing.
        var focused by remember { mutableStateOf(false) }
        androidx.compose.foundation.layout.Row(
            modifier
                .clip(RoundedCornerShape(4.dp))
                .then(if (focused) Modifier.neonFocus(true) else Modifier.background(Az.Surface))
                .onFocusChanged { focused = it.isFocused }
                .clickable { editing = true }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            androidx.compose.material3.Icon(AzIcons.Search, contentDescription = "Suchen", tint = Color.White,
                modifier = Modifier.size(18.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            Text(query.ifBlank { "Suchen" }, color = if (query.isBlank()) Az.Muted else Color.White, fontSize = 14.sp, maxLines = 1)
        }
        return
    }
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(editing) { if (editing) runCatching { field.requestFocus() } }
    var hadFocus by remember { mutableStateOf(false) }
    androidx.compose.material3.OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, color = Az.Muted, fontSize = 14.sp) },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp),
        shape = RoundedCornerShape(4.dp),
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
        modifier = modifier.fillMaxWidth().focusRequester(field)
            .onFocusChanged {
                // TV: leaving the field turns it back into the magnifier button.
                if (it.isFocused) hadFocus = true else if (hadFocus && tv) { hadFocus = false; editing = false }
            }
            .tvSearchKeys(focusManager)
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
fun Modifier.glass(shape: Shape = RoundedCornerShape(4.dp), strong: Boolean = false): Modifier =
    this.clip(shape).background(if (strong) Az.Elevated else Az.Surface)

/** Kept for callers; the Material look has no extra lighting. */
fun Modifier.glassLight(): Modifier = this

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
    // Slim: the marked area sits just a few pixels around the text.
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(3.dp)
    androidx.compose.foundation.layout.Row(
        modifier
            .then(
                when {
                    focused -> Modifier.neonFocus(true)
                    selected -> Modifier.clip(shape).background(Az.Cyan.copy(alpha = 0.16f))
                    else -> Modifier.glass(shape)
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(start = 9.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(
            (if (selected) "✓ " else "") + title, color = Color.White, fontSize = 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        subtitle?.let {
            Text(
                "  $it", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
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

/**
 * Glowing neon tube from top to bottom (used between menu and page): a bright
 * core in the accent colour with a soft halo around it.
 */
@Composable
fun NeonLine(modifier: Modifier = Modifier) {
    val accent = Az.Cyan
    Box(
        modifier.width(22.dp).drawBehind {
            val x = size.width / 2f
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Transparent, 0.3f to accent.copy(alpha = 0.10f), 0.45f to accent.copy(alpha = 0.35f),
                    0.5f to accent.copy(alpha = 0.55f), 0.55f to accent.copy(alpha = 0.35f), 0.7f to accent.copy(alpha = 0.10f),
                    1f to Color.Transparent
                )
            )
            drawLine(accent, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 3.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(x, 0f),
                androidx.compose.ui.geometry.Offset(x, size.height), 1.dp.toPx())
        }
    )
}

/** Neon glow behind a poster or card in the accent colour (stronger while focused). */
fun Modifier.neonGlow(shape: Shape, focused: Boolean): Modifier = this.shadow(
    elevation = if (focused) 26.dp else 12.dp,
    shape = shape,
    ambientColor = com.azeyn.player.data.AccentSetting.color,
    spotColor = com.azeyn.player.data.AccentSetting.color
)

/** Horizontal neon tube (e.g. along the top edge of the live info bar). */
@Composable
fun NeonLineHorizontal(modifier: Modifier = Modifier) {
    val accent = Az.Cyan
    Box(
        modifier.height(18.dp).drawBehind {
            val y = size.height / 2f
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Transparent, 0.35f to accent.copy(alpha = 0.18f), 0.5f to accent.copy(alpha = 0.5f),
                    0.65f to accent.copy(alpha = 0.18f), 1f to Color.Transparent
                )
            )
            drawLine(accent, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 3.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(0f, y),
                androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx())
        }
    )
}

/**
 * Focus marker (variant C): a slightly sunken field with a hint of the accent
 * colour and a glowing neon bar on the left; "selected but not focused" is a
 * faint lighter field. Corners are almost square.
 */
fun Modifier.neonFocus(focused: Boolean, selected: Boolean = false): Modifier {
    val shape = RoundedCornerShape(3.dp)
    return when {
        focused -> this.clip(shape)
            .drawBehind {
                val accent = com.azeyn.player.data.AccentSetting.color
                drawRect(Brush.horizontalGradient(
                    0f to accent.copy(alpha = 0.18f), 0.7f to Color.Black.copy(alpha = 0.35f), 1f to Color.Black.copy(alpha = 0.35f)
                ))
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.22f to Color.Transparent))
                drawRect(Color.White.copy(alpha = 0.08f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            .drawWithContent {
                drawContent()
                val accent = com.azeyn.player.data.AccentSetting.color
                val glow = 16.dp.toPx()
                drawRect(
                    Brush.horizontalGradient(listOf(accent.copy(alpha = 0.45f), Color.Transparent), startX = 0f, endX = glow),
                    size = androidx.compose.ui.geometry.Size(glow, size.height)
                )
                drawRect(accent, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height))
            }
        selected -> this.clip(shape).background(Color.White.copy(alpha = 0.07f))
        else -> this
    }
}

/** Poster/card focus: thin neon frame with glow, almost square corners. */
fun Modifier.neonFrame(focused: Boolean): Modifier =
    if (!focused) this
    else this.border(1.5.dp, com.azeyn.player.data.AccentSetting.color, androidx.compose.ui.graphics.RectangleShape)
