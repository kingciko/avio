package com.azeyn.player.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.azeyn.player.R

/** Primary filled button with accent colour and remote focus ring. */
@Composable
fun AzPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AzRadii.button)
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (enabled) Az.Accent else Az.Secondary)
            .then(if (focused) Modifier.border(FocusRingWidth, Color.White, shape) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(tr(label), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Quiet secondary / outline button. */
@Composable
fun AzSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AzRadii.button)
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(Az.Secondary)
            .then(if (focused) Modifier.border(FocusRingWidth, Az.Accent, shape) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(tr(label), color = Az.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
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
            .neonFocus(focused, selected)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = tr(contentDescription), tint = if (selected) Az.Accent else Az.Text, modifier = Modifier.size(size * 0.45f))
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
            .then(if (focused) Modifier.border(FocusRingWidth, Az.Accent, shape) else Modifier)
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
                    color = Az.Accent,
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
    modifier: Modifier = Modifier
) {
    var rowFocused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .neonFocus(rowFocused, selected)
            .onFocusChanged {
                val now = it.hasFocus
                if (now && !rowFocused) onFocused?.invoke()
                rowFocused = now
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NetImage(logoUrl, Modifier.size(42.dp).clip(RoundedCornerShape(AzRadii.xs)), ContentScale.Fit)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Az.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(nowTitle ?: tr("Keine Programminfo"), color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            progress?.let { p ->
                LinearProgressIndicator(
                    progress = { p.coerceIn(0f, 1f) },
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp),
                    color = Az.Accent,
                    trackColor = Az.Secondary
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        // Touch/OK on star toggles favourite; not a separate D-Pad stop.
        Text(
            if (favorite) "★" else "☆",
            color = if (favorite) Az.Accent else Az.Muted,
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
        Text(label, color = if (selected) Az.Accent else Az.Text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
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
                color = if (focused) Az.Accent else Az.Muted,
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
            .clip(RoundedCornerShape(AzRadii.card))
            .background(Az.Surface)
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
        CircularProgressIndicator(color = Az.Accent)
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
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.avio_icon),
            contentDescription = tr("Avio"),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(if (compact) 28.dp else 34.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        if (!compact) {
            Spacer(Modifier.width(10.dp))
            Text(
                tr("Avio Player"),
                color = Az.Text,
                fontFamily = Manrope,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
        }
    }
}

/** Horizontal top navigation item. */
@Composable
fun AzNavTab(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AzRadii.chip)
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .then(
                when {
                    focused -> Modifier.border(FocusRingWidth, Az.Accent, shape).background(Az.FocusFill)
                    active -> Modifier.background(Az.SelectedFill)
                    else -> Modifier
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            icon,
            contentDescription = tr(label),
            tint = when {
                active || focused -> Az.Accent
                else -> Az.Muted
            },
            modifier = Modifier.size(20.dp)
        )
        Text(
            tr(label),
            color = when {
                active || focused -> Az.Text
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
                            focused -> Modifier.border(FocusRingWidth, Az.Accent, shape).background(Az.FocusFill)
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
            .clip(RoundedCornerShape(AzRadii.dialog))
            .background(Az.Surface)
            .padding(AzSpace.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state == ConnectionUiState.CONNECTING || state == ConnectionUiState.LOADING) {
            CircularProgressIndicator(color = tint)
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
