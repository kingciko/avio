package com.azeyn.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration

private val Bg = Color(0xFF080B14)
private val SurfaceAz = Color(0xFF111827)
private val Elevated = Color(0xFF182238)
private val Cyan = Color(0xFF00D4FF)
private val Violet = Color(0xFF7A00FF)
private val Muted = Color(0xFFAAB4C8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AzeynApp() }
    }
}

@Composable
private fun AzeynApp() {
    var selected by remember { mutableStateOf("Home") }
    var showAdd by remember { mutableStateOf(false) }
    val wide = LocalConfiguration.current.screenWidthDp >= 800
    MaterialTheme(colorScheme = darkColorScheme(background=Bg, surface=SurfaceAz, primary=Violet, secondary=Cyan, onBackground=Color.White, onSurface=Color.White)) {
        Row(Modifier.fillMaxSize().background(Bg)) {
            if (wide) {
                Column(Modifier.width(210.dp).fillMaxHeight().background(SurfaceAz).padding(18.dp)) {
                    Brand()
                    Spacer(Modifier.height(34.dp))
                    listOf("Home","Live TV","EPG","Filme","Serien","Suche","Favoriten","Playlists","Einstellungen").forEach {
                        NavItem(it, selected == it) { selected = it }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!wide) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment=Alignment.CenterVertically) { Brand() }
                }
                if (showAdd) AddPlaylistScreen { showAdd=false }
                else when(selected) {
                    "Home" -> HomeScreen(onOpen={selected=it}, onAdd={showAdd=true})
                    "Playlists" -> AddPlaylistScreen { selected="Home" }
                    else -> PlaceholderScreen(selected)
                }
                if (!wide && !showAdd) {
                    NavigationBar(containerColor=SurfaceAz) {
                        listOf("Home","Live TV","Filme","Serien","Mehr").forEach {
                            NavigationBarItem(selected==it, {selected=it}, icon={Text(when(it){"Home"->"⌂";"Live TV"->"◉";"Filme"->"▣";"Serien"->"▤";else->"⋯"})}, label={Text(it)})
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Brand() {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(Brush.linearGradient(listOf(Cyan,Violet)),RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){Text("▶",color=Color.White)}
        Spacer(Modifier.width(10.dp))
        Column { Text("AZEYN",color=Color.White,fontWeight=FontWeight.ExtraBold,letterSpacing=3.sp); Text("PLAYER",color=Muted,fontSize=9.sp,letterSpacing=2.sp) }
    }
}
@Composable private fun NavItem(label:String,active:Boolean,onClick:()->Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical=4.dp).background(if(active||focused)Elevated else Color.Transparent,RoundedCornerShape(12.dp))
        .border(if(focused)1.dp else 0.dp,if(focused)Cyan else Color.Transparent,RoundedCornerShape(12.dp))
        .onFocusChanged{focused=it.isFocused}.focusable().clickable(onClick=onClick).padding(14.dp)) {
        Text(label,color=if(active||focused)Cyan else Muted,fontWeight=if(active)FontWeight.Bold else FontWeight.Medium)
    }
}
@Composable private fun HomeScreen(onOpen:(String)->Unit,onAdd:()->Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("DEIN ENTERTAINMENT. DEIN PLAYER.",color=Cyan,fontSize=11.sp,letterSpacing=2.sp)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().heightIn(min=210.dp,max=310.dp).background(Brush.linearGradient(listOf(Color(0xFF202A46),Color(0xFF32165D),Color(0xFF071D2A))),RoundedCornerShape(22.dp)).padding(26.dp),contentAlignment=Alignment.CenterStart) {
            Column(Modifier.fillMaxWidth(.75f)) {
                Text("WILLKOMMEN BEI AZEYN",color=Cyan,fontSize=11.sp,letterSpacing=2.sp)
                Text("Alles an einem Ort.",color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold)
                Text("Live TV, Filme und Serien – mit deinen eigenen Playlists.",color=Muted)
                Spacer(Modifier.height(16.dp))
                Button(onClick=onAdd,colors=ButtonDefaults.buttonColors(containerColor=Violet)){Text("Playlist hinzufügen")}
            }
        }
        Spacer(Modifier.height(26.dp))
        Text("ENTDECKEN",color=Muted,fontSize=11.sp,letterSpacing=2.sp)
        Spacer(Modifier.height(12.dp))
        LazyRow(horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            items(listOf("Live TV","Filme","Serien")) { item ->
                Box(Modifier.width(220.dp).height(124.dp).background(SurfaceAz,RoundedCornerShape(18.dp)).border(1.dp,Elevated,RoundedCornerShape(18.dp)).clickable{onOpen(item)}.padding(18.dp),contentAlignment=Alignment.BottomStart) {
                    Column { Text(when(item){"Live TV"->"◉";"Filme"->"▣";else->"▤"},color=Cyan,fontSize=24.sp); Text(item,color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("WEITER ANSEHEN",color=Muted,fontSize=11.sp,letterSpacing=2.sp)
        Text("Dein Wiedergabeverlauf erscheint hier.",color=Muted)
    }
}
@Composable private fun AddPlaylistScreen(onBack:()->Unit) {
    var type by remember{mutableStateOf("Xtream Codes")}
    var name by remember{mutableStateOf("")}; var server by remember{mutableStateOf("")}
    var user by remember{mutableStateOf("")}; var password by remember{mutableStateOf("")}; var m3u by remember{mutableStateOf("")}
    Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("PLAYLIST VERBINDEN",color=Cyan,fontSize=11.sp,letterSpacing=2.sp)
        Text("Deine Inhalte. Deine Wahl.",color=Color.White,fontSize=28.sp,fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Xtream Codes","M3U URL").forEach{Button(onClick={type=it},colors=ButtonDefaults.buttonColors(containerColor=if(type==it)Violet else Elevated)){Text(it)}}
        }
        OutlinedTextField(name,{name=it},label={Text("Playlist-Name (optional)")},modifier=Modifier.fillMaxWidth())
        if(type=="Xtream Codes") {
            OutlinedTextField(server,{server=it},label={Text("Server-URL")},modifier=Modifier.fillMaxWidth())
            OutlinedTextField(user,{user=it},label={Text("Benutzername")},modifier=Modifier.fillMaxWidth())
            OutlinedTextField(password,{password=it},label={Text("Passwort")},modifier=Modifier.fillMaxWidth())
        } else OutlinedTextField(m3u,{m3u=it},label={Text("M3U-Playlist-URL")},modifier=Modifier.fillMaxWidth())
        Text("AZEYN liefert keine Sender oder Streams. Zugangsdaten werden lokal geschützt gespeichert.",color=Muted,fontSize=12.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){OutlinedButton(onClick=onBack){Text("Zurück")};Button(onClick=onBack,colors=ButtonDefaults.buttonColors(containerColor=Violet)){Text("Speichern")}}
    }
}
@Composable private fun PlaceholderScreen(title:String) {
    Box(Modifier.fillMaxSize().padding(24.dp),contentAlignment=Alignment.Center) {
        Column(horizontalAlignment=Alignment.CenterHorizontally){Text(title,color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold);Text("Dieser Bereich wird als nächstes angebunden.",color=Muted)}
    }
}
