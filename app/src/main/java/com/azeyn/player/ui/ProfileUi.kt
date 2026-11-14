package com.azeyn.player.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.azeyn.player.data.ParentalControl
import com.azeyn.player.data.PinPrompt
import com.azeyn.player.data.Profile
import com.azeyn.player.data.Profiles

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
            Modifier.border(if (focused) 2.dp else 0.dp, Color.White, CircleShape))
        if (expanded) {
            Spacer(Modifier.width(10.dp))
            Text(Profiles.current.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(460.dp).background(Az.ElevatedSolid, RoundedCornerShape(6.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Wer schaut?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Profiles.items.toList().forEachIndexed { i, profile ->
                FocusRow(
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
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
                    Text(profile.name + if (profile.kids) "  · Kinder" else "", color = Color.White, modifier = Modifier.weight(1f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TvPill("Bearbeiten") { editing = profile }
                }
            }
            if (Profiles.items.size < 6) TvPill("+ Profil hinzufügen") { adding = true }
        }
    }
    if (adding) ProfileEditor(null, onDone = { adding = false })
    editing?.let { p -> ProfileEditor(p, onDone = { editing = null }) }
}

/** Name, colour, kids flag, picture; for an existing profile also delete. */
@Composable
private fun ProfileEditor(profile: Profile?, onDone: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(profile?.name.orEmpty()) }
    var color by remember { mutableStateOf(profile?.color ?: (Profiles.items.size % Profiles.colors.size)) }
    var kids by remember { mutableStateOf(profile?.kids ?: false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val p = profile ?: return@rememberLauncherForActivityResult
        if (uri != null) Profiles.setPicture(context, Profiles.items.firstOrNull { it.id == p.id } ?: p, uri)
    }
    Dialog(onDismissRequest = onDone) {
        Column(
            Modifier.width(460.dp).background(Az.ElevatedSolid, RoundedCornerShape(6.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (profile == null) "Neues Profil" else "Profil bearbeiten", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            TvTextField(name, { name = it }, "Name", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Profiles.colors.forEachIndexed { i, c ->
                    var focused by remember { mutableStateOf(false) }
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                            .border(if (focused || i == color) 3.dp else 0.dp, if (focused) Color.White else Color.Black, CircleShape)
                            .onFocusChanged { focused = it.isFocused }
                            .clickable { color = i }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceTile("Kinderprofil", if (kids) "An – PIN-Schutz" else "Aus", selected = kids) { kids = !kids }
                if (profile != null) ChoiceTile("Foto wählen", "Aus dem Dateimanager") { runCatching { picker.launch(arrayOf("image/*")) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvPill("Speichern", selected = true) {
                    if (profile == null) Profiles.add(name, color, kids)
                    else Profiles.update((Profiles.items.firstOrNull { it.id == profile.id } ?: profile).copy(name = name.trim().ifBlank { profile.name }, color = color, kids = kids))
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
