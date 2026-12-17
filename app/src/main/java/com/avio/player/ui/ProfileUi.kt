package com.avio.player.ui

import com.avio.player.ui.tr
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.avio.player.data.Onboarding
import com.avio.player.data.ParentalControl
import com.avio.player.data.PinPrompt
import com.avio.player.data.Profile
import com.avio.player.data.Profiles

/** Round profile picture: own photo, else the initial on the profile colour. */
@Composable
fun ProfileAvatar(profile: Profile, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val color = Color(Profiles.colors[profile.color.coerceIn(0, Profiles.colors.size - 1)])
    Box(modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        if (profile.picture != null) {
            coil3.compose.AsyncImage(
                model = java.io.File(profile.picture), contentDescription = profile.name,
                contentScale = ContentScale.Crop, modifier = Modifier.size(size)
            )
        } else if (profile.avatar in Profiles.avatars.indices) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(Profiles.avatars[profile.avatar]), profile.name,
                contentScale = ContentScale.Crop, modifier = Modifier.size(size)
            )
        } else {
            Text(profile.name.take(1).uppercase(), color = Color.Black, fontSize = (size.value * 0.45f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Top of the menu: the active profile; OK opens the profile choice. */
@Composable
fun ProfileButton(expanded: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(RoundedCornerShape(4.dp)).neonFocus(focused)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProfileAvatar(Profiles.current, 40.dp,
            Modifier.border(if (focused) 2.dp else 0.dp, Az.Text, CircleShape))
        if (expanded) {
            Spacer(Modifier.width(10.dp))
            Text(Profiles.current.name, color = Az.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Choose, add, rename and delete profiles. Leaving a kids profile, and
 * changing profiles while one is active, needs the parental PIN.
 */
@Composable
fun ProfileDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Profile?>(null) }
    var adding by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    com.avio.player.ui.AnimatedDialog(onDismissRequest = onDismiss) {

        com.avio.player.ui.DialogBlur()
        Column(
            Modifier.width(460.dp).frostedGlass().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(tr("Wer schaut?"), color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Profiles.items.toList().forEachIndexed { i, profile ->
                // Two separate targets side by side: the profile (OK = switch) and "Bearbeiten"
                // (Right from the profile), so the button can be reached with the remote.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FocusRow(
                        modifier = Modifier.weight(1f).then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                        selected = profile.id == Profiles.current.id,
                        onClick = {
                            val leavingKids = Profiles.current.kids && profile.id != Profiles.current.id
                            PinPrompt.ask(if (leavingKids && ParentalControl.hasPin) "Kinderprofil verlassen" else null) {
                                Profiles.select(profile); onDismiss()
                            }
                        }
                    ) {
                        ProfileAvatar(profile, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(profile.name + if (profile.kids) tr("  · Kinder") else "", color = Az.Text, modifier = Modifier.weight(1f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TvPill("Bearbeiten") { editing = profile }
                }
            }
            if (Profiles.items.size < 6) TvPill("+ Profil hinzufügen") { adding = true }
        }
    }
    if (adding) ProfileEditor(null, onDone = { adding = false })
    editing?.let { p -> ProfileEditor(p, onDone = { editing = null }) }
}

/**
 * First-run: name and avatar for the default profile, then continue to
 * playlist / Xtream setup.
 */
@Composable
fun FirstRunProfileScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val profile = Profiles.current
    var name by remember { mutableStateOf(if (profile.name == "Profil 1") "" else profile.name) }
    var avatar by remember { mutableStateOf(profile.avatar.takeIf { it >= 0 } ?: 0) }
    var kids by remember { mutableStateOf(profile.kids) }
    val firstAvatar = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstAvatar.requestFocus() } }

    Box(Modifier.fillMaxSize().background(Az.Bg), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AvioLogo(size = 36.sp)
            Text(tr("Willkommen"), color = Az.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(tr("Richte zuerst dein Profil ein – danach verbindest du Playlist oder Xtream Codes."), color = Az.Muted, fontSize = 15.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(Profile("preview", name.ifBlank { "?" }, avatar = avatar), 64.dp)
                Spacer(Modifier.width(14.dp))
                TvTextField(name, { name = it }, "Dein Name", Modifier.weight(1f),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
            }
            Text(tr("Profilbild"), color = Az.Muted, fontSize = 12.sp)
            Profiles.avatars.indices.chunked(6).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { i ->
                        var focused by remember { mutableStateOf(false) }
                        val chosen = i == avatar
                        androidx.compose.foundation.Image(
                            androidx.compose.ui.res.painterResource(Profiles.avatars[i]), null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(58.dp).clip(CircleShape)
                                .border(if (focused || chosen) 3.dp else 0.dp, if (focused) Color.White else Az.Cyan, CircleShape)
                                .then(if (i == 0) Modifier.focusRequester(firstAvatar) else Modifier)
                                .onFocusChanged { focused = it.isFocused }
                                .clickable { avatar = i }
                        )
                    }
                }
            }
            ChoiceTile("Kinderprofil", if (kids) "An – PIN-Schutz" else "Aus", selected = kids) { kids = !kids }
            TvPill("Weiter", selected = true) {
                val trimmed = name.trim().ifBlank { "Profil 1" }
                Profiles.update(profile.copy(name = trimmed, kids = kids, avatar = avatar))
                Profiles.select(Profiles.items.first { it.id == profile.id })
                Onboarding.markProfileDone(context)
                onFinished()
            }
        }
    }
}

/** Name, picture (12 ready-made or own photo), kids flag; for an existing profile also delete. */
@Composable
private fun ProfileEditor(profile: Profile?, onDone: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(profile?.name.orEmpty()) }
    var avatar by remember { mutableStateOf(profile?.avatar?.takeIf { it >= 0 } ?: (Profiles.items.size % Profiles.avatars.size)) }
    var ownPhoto by remember { mutableStateOf(profile?.picture) }
    var kids by remember { mutableStateOf(profile?.kids ?: false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val p = profile ?: return@rememberLauncherForActivityResult
        if (uri != null && Profiles.setPicture(context, Profiles.items.firstOrNull { it.id == p.id } ?: p, uri)) {
            ownPhoto = Profiles.items.firstOrNull { it.id == p.id }?.picture
        }
    }
    val firstAvatar = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstAvatar.requestFocus() } }
    com.avio.player.ui.AnimatedDialog(onDismissRequest = onDone) {
        com.avio.player.ui.DialogBlur()
        Column(
            Modifier.width(520.dp).frostedGlass().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (profile == null) tr("Neues Profil") else tr("Profil bearbeiten"), color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Preview of how the profile will look.
                ProfileAvatar(Profile("preview", name.ifBlank { "?" }, picture = ownPhoto, avatar = avatar), 56.dp)
                Spacer(Modifier.width(14.dp))
                TvTextField(name, { name = it }, "Name", Modifier.weight(1f), keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
            }
            Text(tr("Profilbild"), color = Az.Muted, fontSize = 12.sp)
            Profiles.avatars.indices.chunked(6).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { i ->
                        var focused by remember { mutableStateOf(false) }
                        val chosen = ownPhoto == null && i == avatar
                        androidx.compose.foundation.Image(
                            androidx.compose.ui.res.painterResource(Profiles.avatars[i]), null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(58.dp).clip(CircleShape)
                                .border(if (focused || chosen) 3.dp else 0.dp, if (focused) Color.White else Az.Cyan, CircleShape)
                                .then(if (i == 0) Modifier.focusRequester(firstAvatar) else Modifier)
                                .onFocusChanged { focused = it.isFocused }
                                .clickable {
                                    avatar = i
                                    if (ownPhoto != null && profile != null) {
                                        // A ready-made picture replaces the own photo.
                                        Profiles.items.firstOrNull { it.id == profile.id }?.let { p ->
                                            p.picture?.let { java.io.File(it).delete() }
                                            Profiles.update(p.copy(picture = null))
                                        }
                                        ownPhoto = null
                                    }
                                }
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (profile != null) ChoiceTile("Eigenes Foto", "Aus dem Dateimanager", selected = ownPhoto != null) {
                    runCatching { picker.launch(arrayOf("image/*")) }
                }
                ChoiceTile("Kinderprofil", if (kids) "An – PIN-Schutz" else "Aus", selected = kids) { kids = !kids }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvPill("Speichern", selected = true) {
                    if (profile == null) Profiles.add(name, 0, kids, avatar)
                    else Profiles.update(
                        (Profiles.items.firstOrNull { it.id == profile.id } ?: profile)
                            .copy(name = name.trim().ifBlank { profile.name }, kids = kids, avatar = avatar)
                    )
                    onDone()
                }
                if (profile != null && profile.id != Profiles.DEFAULT_ID) {
                    TvPill("Löschen") {
                        PinPrompt.ask(if (ParentalControl.hasPin) "Profil löschen" else null) { Profiles.remove(profile); onDone() }
                    }
                }
                TvPill("Abbrechen") { onDone() }
            }
        }
    }
}
