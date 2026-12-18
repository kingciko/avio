package com.avio.player.ui

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.R

/** Primary filled button with accent colour and remote focus ring. */
@Composable
fun AzPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    PillButton(label, onClick, modifier, primary = true, enabled = enabled)
}

/** Quiet secondary / outline button. */
@Composable
fun AzSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    PillButton(label, onClick, modifier, primary = false, enabled = enabled)
}

/** Round icon button for fav / play / close. */
@Composable
fun AzIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    size: Dp = 48.dp
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .size(size)
            .expressiveFocus(focused, selected, rest = size / 2, focus = size * 0.3f)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = tr(contentDescription), tint = if (selected) Az.AccentText else Az.Text, modifier = Modifier.size(size * 0.45f))
    }
}

/** Poster tile with focus frame. */
@Composable
fun AzPosterCard(
    title: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    progress: Float? = null,
    width: Dp = 140.dp
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AzRadii.poster)
    Column(
        modifier
            .width(width)
            .neonGlow(shape, focused)
            .clip(shape)
            .then(if (focused) Modifier.border(FocusRingWidth, Az.FocusEdge, shape) else Modifier)
            .posterGlass(shape)
            .background(Az.Surface)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().height(width * 1.45f).background(Az.Secondary)) {
            NetImage(imageUrl, Modifier.matchParentSize(), ContentScale.Crop)
            progress?.takeIf { it > 0f && it < 1f }?.let { p ->
                LinearProgressIndicator(
                    progress = { p },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                    color = Az.AccentText,
                    trackColor = Color.Transparent
                )
            }
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Text(title, color = Az.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, color = Az.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Live channel row: logo, name, now-playing, progress, favourite. */
@Composable
fun AzChannelRow(
    name: String,
    logoUrl: String?,
    nowTitle: String?,
    progress: Float?,
    favorite: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onFocused: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Channel colour behind the logo (as in the TV guide). */
    tint: Color? = null,
    /** Long press (OK held / Menu key): channel options. */
    onLongClick: (() -> Unit)? = null
) {
    var rowFocused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .expressiveFocus(rowFocused, selected)
            .onFocusChanged {
                val now = it.hasFocus
                if (now && !rowFocused) onFocused?.invoke()
                rowFocused = now
            }
            .then(
                if (onLongClick == null) Modifier.clickable(onClick = onClick)
                else Modifier
                    .onPreviewKeyEvent { e ->
                        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.Menu) { onLongClick(); true } else false
                    }
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (tint != null) {
            Box(
                Modifier.width(62.dp).height(44.dp).background(tint, RoundedCornerShape(8.dp)).padding(5.dp),
                contentAlignment = Alignment.Center
            ) { NetImage(logoUrl, Modifier.fillMaxSize(), ContentScale.Fit) }
        } else NetImage(logoUrl, Modifier.size(42.dp).clip(RoundedCornerShape(AzRadii.xs)), ContentScale.Fit)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Az.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(nowTitle ?: tr("Keine Programminfo"), color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            progress?.let { p ->
                LinearProgressIndicator(
                    progress = { p.coerceIn(0f, 1f) },
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp),
                    color = Az.AccentText,
                    trackColor = Az.Secondary
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        // Touch/OK on star toggles favourite; not a separate D-Pad stop.
        Text(
            if (favorite) "★" else "☆",
            color = if (favorite) Az.AccentText else Az.Muted,
            fontSize = 18.sp,
            modifier = Modifier
                .focusable(false)
                .clickable(onClick = onFavorite)
                .padding(8.dp)
        )
    }
}

/** Category / filter chip in a left rail. */
@Composable
fun AzCategoryItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null
) {
    FocusRow(onClick = onClick, selected = selected, modifier = modifier, onFocused = onFocused) {
        Text(label, color = if (selected) Az.AccentText else Az.Text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Section header used across shelves and lists. */
@Composable
fun AzSectionTitle(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(title), color = Az.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            var focused by remember { mutableStateOf(false) }
            Text(
                tr(action),
                color = if (focused) Az.AccentText else Az.Muted,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .neonFocus(focused)
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

/** Info / empty / error card. */
@Composable
fun AzInfoCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier
            .fillMaxWidth()
            .glassSurface(RoundedCornerShape(AzRadii.card), 8.dp)
            .padding(AzSpace.lg),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(tr(title), color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(tr(message), color = Az.Muted, fontSize = 14.sp)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            AzPrimaryButton(actionLabel, onAction)
        }
    }
}

@Composable
fun AzLoader(modifier: Modifier = Modifier, label: String? = null) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ExpressiveLoading(color = Az.Accent)
        label?.let { Text(tr(it), color = Az.Muted, fontSize = 14.sp) }
    }
}

@Composable
fun AzErrorBanner(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AzRadii.sm))
            .background(Az.Error.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(message, color = Az.Error, fontSize = 14.sp, modifier = Modifier.weight(1f))
        onRetry?.let { AzSecondaryButton("Erneut", it) }
    }
}

/** Brand mark used in the top navigation. */
@Composable
fun IptvBrand(modifier: Modifier = Modifier, compact: Boolean = false) {
    // Brand = the RLIM wordmark only (white, transparent), nothing beside it.
    Image(
        painter = painterResource(R.drawable.rlim_logo),
        contentDescription = "rlim",
        contentScale = ContentScale.Fit,
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Az.Text),
        modifier = modifier.height(if (compact) 18.dp else 26.dp)
    )
}

/** Horizontal top navigation item. */
@Composable
fun AzNavTab(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** False: icon only (collapsed side bar). */
    showLabel: Boolean = true,
    /** Side bar: every entry sits on its own faint pill (UHF style). */
    pill: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    // Expressive: the active section is a filled pill; focus makes the shape squarer.
    val shape = RoundedCornerShape(if (pill) 16.dp else 14.dp)
    Row(
        modifier
            .heightIn(min = 46.dp)
            .then(
                when {
                    // Calm grey pill for the open section, the accent only on its icon.
                    // Focused: lighter, a fine rim and a soft shadow, as if it floats.
                    focused -> Modifier
                        .shadow(12.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.45f))
                        .background(Az.Text.copy(alpha = if (active) 0.24f else 0.18f), shape)
                        .border(FocusRingWidth, Az.FocusEdge, shape)
                    active -> Modifier.background(Az.Text.copy(alpha = 0.12f), shape)
                    pill -> Modifier.background(Az.Text.copy(alpha = 0.05f), shape)
                    else -> Modifier
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (showLabel) Arrangement.spacedBy(8.dp) else Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = tr(label),
            tint = when {
                active -> Az.AccentText
                focused -> Az.AccentText
                else -> Az.Muted
            },
            modifier = Modifier.size(if (showLabel) 20.dp else 22.dp)
        )
        if (showLabel) Text(
            tr(label),
            color = when {
                active -> Az.Text
                focused -> Az.Text
                else -> Az.Muted
            },
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            fontSize = 14.sp,
            maxLines = 1
        )
    }
}

@Composable
fun AzTabRow(
    tabs: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tabs.forEach { tab ->
            var focused by remember { mutableStateOf(false) }
            val active = tab == selected
            val shape = RoundedCornerShape(AzRadii.chip)
            Text(
                tr(tab),
                color = if (active || focused) Az.Text else Az.Muted,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(shape)
                    .then(
                        when {
                            focused -> Modifier.border(FocusRingWidth, Az.FocusEdge, shape).background(Az.FocusFill)
                            active -> Modifier.background(Az.SelectedFill)
                            else -> Modifier.background(Az.Secondary.copy(alpha = 0.55f))
                        }
                    )
                    .onFocusChanged { focused = it.isFocused }
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
fun AzStatusChip(label: String, color: Color = Az.Accent, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(tr(label), color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun AzConnectionStatePanel(
    state: ConnectionUiState,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val (title, message, tint) = when (state) {
        ConnectionUiState.CONNECTING -> Triple("Verbinden …", "Verbindung zum Server wird aufgebaut.", Az.Accent)
        ConnectionUiState.LOADING -> Triple("Laden …", "Inhalte werden geladen.", Az.Accent)
        ConnectionUiState.SUCCESS -> Triple("Verbunden", "Die Verbindung ist bereit.", Color(0xFF2E7D32))
        ConnectionUiState.ERROR -> Triple("Verbindung fehlgeschlagen", "Server nicht erreichbar oder Zugangsdaten ungültig.", Az.Error)
        ConnectionUiState.EMPTY -> Triple("Keine Inhalte", "Für diese Quelle wurden keine Sender oder Titel gefunden.", Az.Muted)
    }
    Column(
        modifier
            .widthIn(max = 480.dp)
            .frostedGlass()
            .padding(AzSpace.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state == ConnectionUiState.CONNECTING || state == ConnectionUiState.LOADING) {
            ExpressiveLoading(color = tint)
        } else {
            AzStatusChip(title, tint)
        }
        Text(tr(title), color = Az.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(tr(message), color = Az.Muted, fontSize = 14.sp)
        if ((state == ConnectionUiState.ERROR || state == ConnectionUiState.EMPTY) && onRetry != null) {
            AzPrimaryButton("Erneut versuchen", onRetry)
        }
    }
}

enum class ConnectionUiState { CONNECTING, LOADING, SUCCESS, ERROR, EMPTY }
