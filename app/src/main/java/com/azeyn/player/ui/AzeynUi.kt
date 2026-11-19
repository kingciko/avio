package com.azeyn.player.ui

import com.azeyn.player.ui.tr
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
import androidx.compose.ui.graphics.graphicsLayer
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
    /** Design preview: frosted glass everywhere, white instead of an accent colour. */
    val glassDesign: Boolean get() = com.azeyn.player.BuildConfig.DASHBOARD
    /** Black page, anthracite menu, dark grey Material surfaces (glass: see-through white). */
    val Bg = Color(0xFF000000)
    val Surface: Color get() = if (glassDesign) Color.White.copy(alpha = 0.10f) else Color(0xFF16171A)
    val Elevated: Color get() = if (glassDesign) Color.White.copy(alpha = 0.17f) else Color(0xFF24262B)
    val SurfaceSolid: Color get() = if (glassDesign) Color(0xFF1B2026) else Color(0xFF16171A)
    val ElevatedSolid: Color get() = if (glassDesign) Color(0xF2252B32) else Color(0xFF24262B)
    val Rail = Color(0xFF141518)
    /** The accent colour washed out towards grey: for focus and selection, never bright. */
    val AccentSoft: Color get() = if (glassDesign) Color.White
        else androidx.compose.ui.graphics.lerp(com.azeyn.player.data.AccentSetting.color, Color(0xFF8A9099), 0.45f)
    /** Neon accent from the settings, full strength: lines, text highlights, glow. */
    val Cyan: Color get() = if (glassDesign) Color.White else com.azeyn.player.data.AccentSetting.color
    /** Accent for filled areas (focus, chosen tiles): a bit darker so white text stays readable. */
    val Violet: Color get() = if (glassDesign) Color.White.copy(alpha = 0.26f)
        else androidx.compose.ui.graphics.lerp(com.azeyn.player.data.AccentSetting.color, Color.Black, 0.35f)
    val Muted = Color(0xFF9A9FA8)
    val Error = Color(0xFFFF5A5F)
    val Glass = Color(0x14FFFFFF)
    /** Corner radius of fields, buttons and cards: round glass in the glass design. */
    val corner: androidx.compose.ui.unit.Dp get() = if (glassDesign) 14.dp else 4.dp
    /** Poster and card shape: square normally, rounded glass in the glass design. */
    val cardShape: androidx.compose.ui.graphics.Shape
        get() = if (glassDesign) RoundedCornerShape(16.dp) else androidx.compose.ui.graphics.RectangleShape
    val GlassEdge = Color(0x22FFFFFF)
}

/**
 * Liquid glass (glass design): see-through tinted body, a light sheen from the
 * top, a bright rim on the upper-left edge that fades around the shape, and
 * a soft shadow. [liquidRim] is the same without shadow/clip (for layers).
 */
fun Modifier.liquidRim(shape: Shape, focused: Boolean = false, tint: Float = 0.08f): Modifier = this
    .background(Color.White.copy(alpha = if (focused) tint + 0.16f else tint), shape)
    .background(
        androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (focused) 0.26f else 0.16f), 0.45f to Color.Transparent, 1f to Color.White.copy(alpha = 0.06f)
        ), shape
    )
    .border(
        androidx.compose.foundation.BorderStroke(
            if (focused) 1.dp else 0.6.dp,
            androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(
                    // Very fine rim: only a hint of light on the edge.
                    Color.White.copy(alpha = if (focused) 0.60f else 0.30f),
                    Color.White.copy(alpha = 0.04f),
                    Color.White.copy(alpha = if (focused) 0.35f else 0.14f)
                ),
                start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset.Infinite
            )
        ), shape
    )

fun Modifier.liquidGlass(shape: Shape, focused: Boolean = false, tint: Float = 0.08f): Modifier = this
    .shadow(if (focused) 18.dp else 8.dp, shape, clip = false,
        ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
    .clip(shape)
    .liquidRim(shape, focused, tint)

/** Black see-through panel over a playing video (channel list, tracks): round glass in the glass design. */
fun Modifier.overlayPanel(alpha: Float = 0.5f): Modifier =
    if (Az.glassDesign) {
        val shape = RoundedCornerShape(26.dp)
        this.padding(8.dp)
            .background(Color(0xFF0E1216).copy(alpha = 0.50f), shape)
            .liquidGlass(shape, tint = 0.06f)
    } else this.background(Color.Black.copy(alpha = alpha))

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
                .clip(RoundedCornerShape(Az.corner))
                .then(if (focused) Modifier.neonFocus(true) else Modifier.background(Az.Surface))
                .onFocusChanged { focused = it.isFocused }
                .clickable { editing = true }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            androidx.compose.material3.Icon(AzIcons.Search, contentDescription = tr("Suchen"), tint = Color.White,
                modifier = Modifier.size(18.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            Text(query.ifBlank { tr("Suchen") }, color = if (query.isBlank()) Az.Muted else Color.White, fontSize = 14.sp, maxLines = 1)
        }
        return
    }
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(editing) { if (editing) runCatching { field.requestFocus() } }
    var hadFocus by remember { mutableStateOf(false) }
    androidx.compose.material3.OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(tr(placeholder), color = Az.Muted, fontSize = 14.sp) },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp),
        shape = RoundedCornerShape(Az.corner),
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
fun Modifier.glass(shape: Shape = RoundedCornerShape(Az.corner), strong: Boolean = false): Modifier =
    if (Az.glassDesign) this.liquidGlass(shape, tint = if (strong) 0.13f else 0.08f)
    else this.clip(shape).background(if (strong) Az.Elevated else Az.Surface)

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
    val shape = RoundedCornerShape(if (Az.glassDesign) Az.corner else 3.dp)
    androidx.compose.foundation.layout.Row(
        modifier
            .then(
                when {
                    focused -> Modifier.neonFocus(true)
                    selected -> Modifier.clip(shape).background(Az.AccentSoft.copy(alpha = 0.14f))
                    else -> Modifier.glass(shape)
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(start = 9.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(
            (if (selected) "✓ " else "") + tr(title), color = Color.White, fontSize = 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        subtitle?.let {
            Text(
                "  " + tr(it), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp,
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
    Box(modifier.width(22.dp).drawBehind { drawStripes(accent, vertical = true) })
}

/**
 * Four hair-thin stripes like the AVIO mark: 1 and 3 glow softly in the
 * accent colour, 2 and 4 are faint silver.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStripes(accent: Color, vertical: Boolean) {
    val gap = 2.5.dp.toPx()
    val center = if (vertical) size.width / 2f else size.height / 2f
    val length = if (vertical) size.height else size.width
    val thin = 1.dp.toPx()
    fun line(pos: Float, color: Color, width: Float) {
        if (vertical) drawLine(color, androidx.compose.ui.geometry.Offset(pos, 0f), androidx.compose.ui.geometry.Offset(pos, length), width)
        else drawLine(color, androidx.compose.ui.geometry.Offset(0f, pos), androidx.compose.ui.geometry.Offset(length, pos), width)
    }
    listOf(-1.5f, -0.5f, 0.5f, 1.5f).forEachIndexed { i, step ->
        val pos = center + step * gap
        if (i % 2 == 0) {
            // Soft glow under the lit stripes.
            line(pos, accent.copy(alpha = 0.12f), 5.dp.toPx())
            line(pos, accent.copy(alpha = 0.95f), thin)
        } else {
            line(pos, Color(0xFFC9CED6).copy(alpha = 0.28f), thin)
        }
    }
}

/** Neon glow behind a poster or card in the accent colour (stronger while focused). */
fun Modifier.neonGlow(shape: Shape, focused: Boolean): Modifier =
    // Glass: a shadow would shine through the see-through card as a grey block; the rim does the job.
    if (Az.glassDesign) this.liquidRim(shape, focused, tint = if (focused) 0.10f else 0.04f)
    else this.shadow(
    // Neutral dark shadow (no coloured glow): a little stronger while focused.
    elevation = if (focused) 18.dp else 6.dp,
    shape = shape,
    ambientColor = Color.Black,
    spotColor = Color.Black
)

/** Horizontal neon tube (e.g. along the top edge of the live info bar). */
@Composable
fun NeonLineHorizontal(modifier: Modifier = Modifier) {
    val accent = Az.Cyan
    Box(modifier.height(18.dp).drawBehind { drawStripes(accent, vertical = false) })
}

/**
 * Focus marker (variant C): a slightly sunken field with a hint of the accent
 * colour and a glowing neon bar on the left; "selected but not focused" is a
 * faint lighter field. Corners are almost square.
 */
fun Modifier.neonFocus(focused: Boolean, selected: Boolean = false): Modifier {
    val shape = RoundedCornerShape(3.dp)
    return when {
        // Variant D1: the field lifts a little, casts a shadow and is softly tinted
        // in the muted (greyed) accent colour.
        // Glass design: the field turns brighter frosted glass with a fine white edge.
        focused && Az.glassDesign -> this.graphicsLayer { scaleX = 1.03f; scaleY = 1.03f }
            .liquidGlass(RoundedCornerShape(Az.corner), focused = true)
        selected && Az.glassDesign -> this.clip(RoundedCornerShape(Az.corner)).liquidRim(RoundedCornerShape(Az.corner), tint = 0.05f)
        focused -> this
            .graphicsLayer { scaleX = 1.03f; scaleY = 1.03f }
            .shadow(10.dp, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(Color(0xFF1C1E22))
            .background(Az.AccentSoft.copy(alpha = 0.28f))
        selected -> this.clip(shape).background(Az.AccentSoft.copy(alpha = 0.14f))
        else -> this
    }
}

/** Poster/card focus: fine frame in the muted accent colour (the card also lifts and casts a shadow). */
fun Modifier.neonFrame(focused: Boolean): Modifier =
    if (!focused) this
    else this.border(2.dp, Az.AccentSoft.copy(alpha = 0.7f), Az.cardShape)
