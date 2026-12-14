package com.avio.player.ui

import com.avio.player.ui.tr
import androidx.compose.ui.composed
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.avio.player.data.AccentSetting
import com.avio.player.data.ThemeSetting

/**
 * Avio Player colour tokens. Light/Dark and accent react to [ThemeSetting]
 * and [AccentSetting] so every screen updates when the user changes them.
 */
object Az {
    private val dark get() = ThemeSetting.isDark
    private fun readableOnDark(color: Color): Color {
        if (!dark) return color
        var c = color
        repeat(8) {
            if (c.luminance() >= 0.32f) return c
            c = androidx.compose.ui.graphics.lerp(c, Color.White, 0.16f)
        }
        return c
    }


    val Bg: Color get() = if (dark) Color(0xFF0F0F11) else Color(0xFFF1F3F6)
    val Surface: Color get() = if (dark) Color(0xFF1C1C1F) else Color(0xFFFFFFFF)
    val Secondary: Color get() = if (dark) Color(0xFF2A2A2E) else Color(0xFFE7EAF0)
    val Text: Color get() = if (dark) Color(0xFFF2F2F5) else Color(0xFF252B35)
    val Muted: Color get() = if (dark) Color(0xFF8E8E95) else Color(0xFF5C6675)

    /** Alias used by older screens for elevated panels. */
    val Elevated: Color get() = Secondary
    val SurfaceSolid: Color get() = Surface
    val ElevatedSolid: Color get() = Secondary
    val Rail: Color get() = if (dark) Color(0xFF151517) else Color(0xFFFFFFFF)

    val Accent: Color get() = AccentSetting.color
    val AccentSoft: Color get() = androidx.compose.ui.graphics.lerp(Accent, if (dark) Color(0xFF8E8E95) else Color(0xFFB0B6BF), 0.35f)
    /**
     * Accent for text on the dark UI: dark accents (olive, burgundy, navy …) are
     * lightened until they read well; the light theme uses the accent as is.
     */
    val AccentText: Color get() = readableOnDark(Accent)
    /** Accent used for highlights, text and progress (legacy name kept): always readable. */
    val Cyan: Color get() = AccentText
    /** Filled primary controls (legacy name kept). */
    val Violet: Color get() = Accent
    val Error = Color(0xFFE53935)
    val Glass: Color get() = if (dark) Color(0x14FFFFFF) else Color(0x14000000)
    val GlassEdge: Color get() = if (dark) Color(0x22FFFFFF) else Color(0x22000000)
    /** Focused element: lighter neutral fill (UHF / tvOS style), no coloured block. */
    val FocusFill: Color get() = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.06f)
    /** Fine rim around the focused element. */
    val FocusEdge: Color get() = if (dark) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.25f)
    val SelectedFill: Color get() = Accent.copy(alpha = if (dark) 0.14f else 0.10f)
    /**
     * Channel tints for the TV guide and channel lists: lively hues, one per channel (by its key),
     * so rows are easy to tell apart.
     */
    private val TINTS = listOf(
        0xFF12807A, 0xFFA3214A, 0xFF6A35C2, 0xFF9A7A0E, 0xFF1E6FD0, 0xFFC0571A, 0xFF1F8F4E, 0xFFA02D8C
    ).map { Color(it) }
    fun channelTint(key: String): Color {
        val c = TINTS[Math.floorMod(key.hashCode(), TINTS.size)]
        return if (dark) c else androidx.compose.ui.graphics.lerp(c, Color.White, 0.55f)
    }
    /** Poster and card shape (older name). */
    val cardShape: Shape get() = RoundedCornerShape(AzRadii.poster)
}

/**
 * Glass in the style of tvOS / UHF: a flat, see-through body, a faint light
 * from the top edge and a hairline rim. No glossy sheen.
 */
fun Modifier.liquidRim(shape: Shape, focused: Boolean = false, tint: Float = 0.08f): Modifier = this
    .background(Color.White.copy(alpha = if (focused) tint + 0.10f else tint), shape)
    .background(
        Brush.verticalGradient(0f to Color.White.copy(alpha = if (focused) 0.10f else 0.05f), 0.35f to Color.Transparent), shape
    )
    .border(if (focused) 1.dp else 0.8.dp, Color.White.copy(alpha = if (focused) 0.30f else 0.10f), shape)

fun Modifier.liquidGlass(shape: Shape, focused: Boolean = false, tint: Float = 0.08f): Modifier = this
    .shadow(if (focused) 18.dp else 10.dp, shape, clip = false,
        ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
    .clip(shape)
    .liquidRim(shape, focused, tint)

/**
 * Frosted panel for dialogs, menus and pop-ups: dark graphite that lets a little
 * of the background through, hairline rim, soft shadow (light theme: milky white).
 */
fun Modifier.frostedGlass(shape: Shape = RoundedCornerShape(AzRadii.dialog)): Modifier {
    val dark = ThemeSetting.isDark
    return this
        .shadow(16.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.45f))
        .clip(shape)
        .background(if (dark) Color(0xFF1E1E22).copy(alpha = 0.86f) else Color.White.copy(alpha = 0.92f), shape)
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.06f else 0.4f), 0.4f to Color.Transparent), shape)
        .border(0.8.dp, if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f), shape)
}

/** Panel over a playing video (channel list, groups): rounded dark glass with a little space to the edge. */
fun Modifier.overlayPanel(): Modifier {
    val shape = RoundedCornerShape(26.dp)
    return this.padding(8.dp)
        .background(Color(0xFF141416).copy(alpha = 0.62f), shape)
        .liquidGlass(shape, tint = 0.05f)
}

/**
 * A full-width row that can be reached with the remote. Clear accent focus
 * ring; [onFocused] fires once each time focus arrives.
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
            .expressiveFocus(focused, selected)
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
fun NetImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    /** Decode target in px; keeps Coil from keeping full-res posters in RAM. */
    decodeWidth: Int? = null,
    decodeHeight: Int? = null
) {
    if (url.isNullOrBlank()) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("▣", color = Az.Muted, fontSize = 18.sp) }
    } else {
        val context = androidx.compose.ui.platform.LocalContext.current
        val model = remember(url, decodeWidth, decodeHeight) {
            val builder = coil3.request.ImageRequest.Builder(context).data(url)
            if (decodeWidth != null && decodeHeight != null) {
                builder.size(decodeWidth, decodeHeight)
            }
            builder.build()
        }
        AsyncImage(model = model, contentDescription = null, modifier = modifier, contentScale = contentScale)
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
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(false) }
    if (tv && !editing) {
        var focused by remember { mutableStateOf(false) }
        androidx.compose.foundation.layout.Row(
            modifier
                .clip(RoundedCornerShape(AzRadii.sm))
                .then(if (focused) Modifier.neonFocus(true) else Modifier.background(Az.Surface, RoundedCornerShape(AzRadii.sm)))
                .onFocusChanged {
                    focused = it.isFocused
                    // Highlight only. The keyboard opens after OK, when editing starts.
                    if (it.isFocused) keyboard?.hide()
                }
                .clickable { editing = true }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            androidx.compose.material3.Icon(AzIcons.Search, contentDescription = tr("Suchen"), tint = Az.Text,
                modifier = Modifier.size(18.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            Text(query.ifBlank { tr("Suchen") }, color = if (query.isBlank()) Az.Muted else Az.Text, fontSize = 14.sp, maxLines = 1)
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
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, color = Az.Text),
        shape = RoundedCornerShape(AzRadii.sm),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            imeAction = androidx.compose.ui.text.input.ImeAction.Search
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
            onSearch = { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }
        ),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Az.Accent,
            unfocusedBorderColor = Az.Secondary,
            focusedTextColor = Az.Text,
            unfocusedTextColor = Az.Text,
            focusedContainerColor = Az.Surface,
            unfocusedContainerColor = Az.Surface,
            cursorColor = Az.Accent
        ),
        modifier = modifier.fillMaxWidth().focusRequester(field)
            .onFocusChanged {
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

/** Surface panel for cards and side panels. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(AzRadii.card), strong: Boolean = false): Modifier =
    if (strong) this.clip(shape).background(Az.Secondary) else frostedGlass(shape)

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
    // One attempt. Repeating requestFocus on a requester that is not in the
    // tree logs "FocusRequester is not initialized" once per call.
    androidx.compose.runtime.withFrameNanos { }
    try {
        requester.requestFocus()
    } catch (_: IllegalStateException) {
        // Not attached to a node yet.
    }
}

/**
 * Compact choice tile for settings: surface when idle, accent when chosen,
 * strong focus ring while focused.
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
    val shape = RoundedCornerShape(AzRadii.chip)
    androidx.compose.foundation.layout.Row(
        modifier
            .then(
                when {
                    focused -> Modifier.neonFocus(true)
                    selected -> Modifier.clip(shape).background(Az.SelectedFill)
                    else -> Modifier.clip(shape).background(Az.Surface)
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(
            (if (selected) "✓ " else "") + tr(title), color = Az.Text, fontSize = 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        subtitle?.let {
            Text(
                "  " + tr(it), color = Az.Muted, fontSize = 11.sp,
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
 * Down at the end of a list stays there instead of jumping into the nav.
 */
fun Modifier.stopAtBottom(): Modifier = this
    .focusProperties {
        onExit = {
            if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Down) cancelFocusChange()
        }
    }
    .focusGroup()

/** Soft elevation behind posters/cards; stronger while focused. */
fun Modifier.neonGlow(shape: Shape, focused: Boolean, light: Boolean = false): Modifier {
    if (light && !focused) return this
    return this.shadow(
        elevation = when {
            light && focused -> 6.dp
            focused -> 12.dp
            else -> 4.dp
        },
        shape = shape,
        ambientColor = Color.Black.copy(alpha = if (light) 0.12f else 0.18f),
        spotColor = Color.Black.copy(alpha = if (light) 0.10f else 0.14f)
    )
}

/**
 * Remote focus marker: clear accent ring + soft fill (not a tiny tint alone).
 * [light] skips scale + heavy shadow (older GPUs stutter on those).
 */
fun Modifier.neonFocus(focused: Boolean, selected: Boolean = false, light: Boolean = false): Modifier {
    val shape = RoundedCornerShape(AzRadii.sm)
    return when {
        focused && light -> this
            .shadow(10.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.45f))
            .clip(shape)
            .background(Az.FocusFill)
            .border(FocusRingWidth, Az.FocusEdge, shape)
        focused -> this
            .graphicsLayer { scaleX = 1.02f; scaleY = 1.02f }
            .shadow(14.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
            .clip(shape)
            .background(Az.FocusFill)
            .border(FocusRingWidth, Az.FocusEdge, shape)
        selected -> this.clip(shape).background(Az.SelectedFill)
        else -> this
    }
}

/** Poster/card focus: accent frame. */
fun Modifier.neonFrame(focused: Boolean, shape: Shape = RoundedCornerShape(AzRadii.poster)): Modifier =
    if (!focused) this
    else this.shadow(16.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.55f), spotColor = Color.Black.copy(alpha = 0.55f))
        .border(1.5.dp, Color.White.copy(alpha = 0.8f), shape)

/**
 * Posters fly in in 3D the first time they appear: turned away, smaller and
 * a little lower, they swing into place one after another ([order] staggers
 * them). Each poster only does this once (also when scrolled out and back).
 *
 * Disabled on Android TV and weak devices — many simultaneous 3D graphicsLayer updates on the
 * first DPAD focus crash RenderThread on typical STB GPUs.
 */
fun Modifier.flyIn3d(order: Int): Modifier = composed {
    val context = LocalContext.current
    if (isTvDevice(context) || DevicePerf.lightEffects(context)) return@composed this
    var done by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val progress = remember { androidx.compose.animation.core.Animatable(if (done) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!done) {
            kotlinx.coroutines.delay((order % 10) * 45L)
            progress.animateTo(1f, androidx.compose.animation.core.tween(560, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            done = true
        }
    }
    this.graphicsLayer {
        val rest = 1f - progress.value
        cameraDistance = 14f * density
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
        rotationY = 70f * rest
        rotationX = -14f * rest
        translationX = 90.dp.toPx() * rest
        translationY = 36.dp.toPx() * rest
        scaleX = 1f - 0.25f * rest
        scaleY = 1f - 0.25f * rest
        alpha = progress.value
    }
}

/**
 * Clearly tappable picker button (phone layouts): small caption, the chosen
 * value in bold and a round accent chevron, on a filled field with an accent rim.
 */
@androidx.compose.runtime.Composable
fun PickerButton(caption: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth()
            .clip(shape)
            .background(if (focused) Az.Accent.copy(alpha = 0.28f) else Az.Accent.copy(alpha = 0.14f), shape)
            .border(1.dp, if (focused) Az.FocusEdge else Az.Accent.copy(alpha = 0.55f), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(caption.uppercase(), color = Az.AccentText, fontSize = 10.sp,
                letterSpacing = 1.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            androidx.compose.material3.Text(value, color = Az.Text, fontSize = 17.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        androidx.compose.foundation.layout.Box(
            Modifier.size(34.dp).background(Az.Accent, androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Text("▾", color = Color.White, fontSize = 18.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        }
    }
}
