package com.azeyn.player.ui.vod

import com.azeyn.player.ui.flyIn3d
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.CastMember
import com.azeyn.player.data.LibraryTitles
import com.azeyn.player.data.TmdbClient
import com.azeyn.player.data.VodCatalog
import com.azeyn.player.data.VodItem
import com.azeyn.player.data.VodKind
import com.azeyn.player.data.VodMeta
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.NetImage
import com.azeyn.player.ui.neonGlow

/**
 * Below the details: the cast (with photos from TMDB), titles in your
 * library with the chosen actor, and similar titles from the same category.
 */
@Composable
fun DetailExtras(catalog: VodCatalog, item: VodItem, meta: VodMeta?, onOpen: (VodItem) -> Unit) {
    val series = catalog.kind == VodKind.SERIES
    var cast by remember(item.key) { mutableStateOf<List<CastMember>>(emptyList()) }
    var selected by remember(item.key) { mutableStateOf<CastMember?>(null) }
    var withActor by remember(item.key) { mutableStateOf<List<VodItem>>(emptyList()) }
    var similar by remember(item.key) { mutableStateOf<List<VodItem>>(emptyList()) }

    LaunchedEffect(item.key, meta != null) {
        if (meta == null) return@LaunchedEffect
        cast = runCatching { TmdbClient.cast(meta.tmdbId, item.name, meta.year, series) }.getOrDefault(emptyList())
    }
    val actor = selected ?: cast.firstOrNull()
    LaunchedEffect(item.key, actor?.id) {
        val person = actor ?: return@LaunchedEffect
        val titles = runCatching { TmdbClient.actorTitles(person.id) }.getOrNull() ?: return@LaunchedEffect
        val index = runCatching { catalog.titleIndex() }.getOrDefault(emptyMap())
        withActor = (if (series) titles.series else titles.movies)
            .map(LibraryTitles::key).distinct()
            .mapNotNull { index[it] }
            .filter { it.key != item.key }
            .distinctBy { it.key }
            .take(15)
    }
    LaunchedEffect(item.key) {
        similar = runCatching { catalog.items(item.groupId) }.getOrDefault(emptyList())
            .filter { it.key != item.key }
            .sortedByDescending { it.added }
            .take(15)
    }

    Column(Modifier.padding(top = 18.dp)) {
        val fallback = meta?.cast?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        if (cast.isNotEmpty()) {
            Heading("Besetzung")
            LazyRow(
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(cast, key = { it.id }) { member ->
                    CastCard(member, chosen = member.id == actor?.id) { selected = member }
                }
            }
        } else if (fallback.isNotEmpty()) {
            Heading("Besetzung")
            Text(fallback.take(12).joinToString(" · "), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
        }
        if (actor != null && withActor.isNotEmpty()) {
            Heading("Mit ${actor.name} in deiner Mediathek")
            PosterRow(withActor, onOpen)
        }
        if (similar.isNotEmpty()) {
            Heading(if (series) "Ähnliche Serien" else "Ähnliche Filme")
            PosterRow(similar, onOpen)
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
    )
}

@Composable
private fun PosterRow(items: List<VodItem>, onOpen: (VodItem) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(items, key = { _, it -> it.key }) { index, item ->
            Box(Modifier.width(118.dp).flyIn3d(index)) {
                PosterCard(item.name, item.posterUrl, item.rating?.takeIf { it.isNotBlank() && it != "0" }?.let { "★ $it" }) { onOpen(item) }
            }
        }
    }
}

/** Round photo with name and role; choosing it shows that actor's titles. */
@Composable
private fun CastCard(member: CastMember, chosen: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "cast")
    Column(
        Modifier
            .width(96.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(80.dp)
                .neonGlow(CircleShape, focused || chosen)
                .clip(CircleShape)
                .background(Az.Elevated)
                .border(if (focused) 3.dp else if (chosen) 2.dp else 0.dp, if (focused || chosen) Az.Cyan else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (member.photoUrl != null) {
                NetImage(member.photoUrl, Modifier.size(80.dp), contentScale = ContentScale.Crop)
            } else {
                Text(member.name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""),
                    color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(member.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        member.role?.let {
            Text(it, color = Az.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}
