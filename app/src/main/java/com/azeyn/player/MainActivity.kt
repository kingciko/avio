package com.azeyn.player

import com.azeyn.player.ui.tr
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import com.azeyn.player.ui.glass
import com.azeyn.player.ui.glassLight
import com.azeyn.player.ui.neonFocus
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import com.azeyn.player.playback.MediaPlayback
import com.azeyn.player.playback.PlaybackItem
import com.azeyn.player.data.XtreamMediaType
import com.azeyn.player.data.XtreamPlaybackUrlBuilder
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.FavoritesRepository
import com.azeyn.player.data.FavoriteItem
import com.azeyn.player.data.PlaylistConfig
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.data.M3uDownloadClient
import com.azeyn.player.data.PlaylistEntry
import com.azeyn.player.data.XtreamApi
import com.azeyn.player.data.XtreamStream
import com.azeyn.player.data.EpgDownloadClient
import com.azeyn.player.data.XmlTvGuide
import com.azeyn.player.ui.live.LiveTvScreen
import com.azeyn.player.ui.live.LiveTvState
import com.azeyn.player.ui.vod.VodScreen
import com.azeyn.player.ui.vod.VodState
import com.azeyn.player.data.VodKind
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl

private val Bg: Color get() = com.azeyn.player.ui.Az.Bg
private val SurfaceAz: Color get() = com.azeyn.player.ui.Az.Surface
private val Elevated: Color get() = com.azeyn.player.ui.Az.Elevated
private val Cyan: Color get() = com.azeyn.player.ui.Az.Cyan
private val Violet: Color get() = com.azeyn.player.ui.Az.Violet
private val Muted: Color get() = com.azeyn.player.ui.Az.Muted

class MainActivity : ComponentActivity() {
    /**
     * Home while a player is open: phones continue in a small picture-in-picture
     * window; on TVs the app goes to the background and playback stops.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (android.os.Build.VERSION.SDK_INT >= 26 &&
            com.azeyn.player.playback.PlaybackLifecycle.playerActive &&
            !com.azeyn.player.ui.isTvDevice(this) &&
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            runCatching {
                enterPictureInPictureMode(
                    android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()
                )
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.azeyn.player.playback.PlaybackLifecycle.inPip = isInPictureInPictureMode
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.azeyn.player.data.AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Design preview on phones: upright as well; TVs and the normal app stay in landscape.
        requestedOrientation = if (BuildConfig.DASHBOARD && !com.azeyn.player.ui.isTvDevice(this))
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        )
        com.azeyn.player.data.UiSizeSetting.load(this)
        com.azeyn.player.data.AccentSetting.load(this)
        com.azeyn.player.ui.BackgroundVideoSetting.load(this)
        com.azeyn.player.data.MediaServers.load(this)
        com.azeyn.player.data.Profiles.load(this)
        com.azeyn.player.data.ContentFilter.load(this)
        com.azeyn.player.data.ParentalControl.load(this)
        com.azeyn.player.data.Reminders.load(this)
        com.azeyn.player.data.Downloads.load(this)
        com.azeyn.player.ui.ScreenFit.load(this)
        com.azeyn.player.ui.ImageSetup.install(applicationContext)
        com.azeyn.player.data.AppLog.init(applicationContext)
        com.azeyn.player.data.AppLog.i("App", "Start · Version " + com.azeyn.player.BuildConfig.VERSION_NAME)
        com.azeyn.player.data.AvioCloud.init(this)
        com.azeyn.player.data.License.load(this)
        setContent {
            // Intro once per app start (not again after rotation), if enabled.
            var showIntro by androidx.compose.runtime.saveable.rememberSaveable {
                mutableStateOf(com.azeyn.player.data.CatalogSettings.introEnabled(this))
            }
            // Text, tiles and spacing follow the size chosen in the settings.
            val base = androidx.compose.ui.platform.LocalDensity.current
            val factor = com.azeyn.player.data.UiSizeSetting.current.factor
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(base.density * factor, base.fontScale)
            ) {
                // Licence: check at start and twice a day while the app runs.
                LaunchedEffect(Unit) {
                    while (true) {
                        com.azeyn.player.data.License.check(this@MainActivity)
                        kotlinx.coroutines.delay(com.azeyn.player.data.License.CHECK_INTERVAL_MS)
                    }
                }
                // Playlists / media servers sent from the customer portal: at start and every 3 minutes.
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(5_000)
                    while (true) {
                        com.azeyn.player.data.PortalInbox.sync(this@MainActivity)
                        // During the trial a purchase in the portal should show up quickly.
                        if (com.azeyn.player.data.License.enabled &&
                            com.azeyn.player.data.License.state != com.azeyn.player.data.License.State.ACTIVE
                        ) com.azeyn.player.data.License.check(this@MainActivity)
                        kotlinx.coroutines.delay(3 * 60_000L)
                    }
                }
                Box(Modifier.fillMaxSize().background(Color(0xFF101826))) {
                    when {
                        showIntro -> com.azeyn.player.ui.IntroScreen(onFinished = { showIntro = false })
                        com.azeyn.player.data.License.locked -> com.azeyn.player.ui.LicenseLock(onExit = { finish() })
                        else -> {
                            AzeynApp()
                            com.azeyn.player.ui.LicenseMessageBanner(Modifier.align(Alignment.TopCenter))
                            com.azeyn.player.ui.PortalImportBanner(Modifier.align(Alignment.TopCenter))
                        }
                    }
                }
            }
        }
        // Lists load while the intro plays.
        val app = applicationContext
        com.azeyn.player.data.Catalogs.scope.launch {
            runCatching { PlaylistRepository(app).all().firstOrNull() }.getOrNull()?.let {
                com.azeyn.player.data.Catalogs.preload(app, it)
            }
        }
    }
}

@Composable
private fun AzeynApp() {
    var selected by remember { mutableStateOf("Home") }
    var showAdd by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<PlaylistConfig?>(null) }
    var refreshPlaylists by remember { mutableIntStateOf(0) }
    // New playlist from the customer portal: reload lists.
    LaunchedEffect(com.azeyn.player.data.PortalInbox.version) {
        if (com.azeyn.player.data.PortalInbox.version > 0) refreshPlaylists++
    }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var moreExpanded by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    // A screen that takes over the whole display (the players); null = normal app frame.
    var fullscreen by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val liveState = remember { LiveTvState() }
    val movieState = remember { VodState() }
    // Jellyfin: chosen library and the browsing state of each library.
    val serverViews = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val serverStates = remember { HashMap<String, VodState>() }
    val seriesState = remember { VodState() }
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val repository = remember(context) { PlaylistRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val wide = LocalConfiguration.current.screenWidthDp >= 800

    // Back: from a sub page to Home, on Home ask before leaving the app.
    // Back walks out step by step: sub pages first (they handle Back
    // themselves), then into the side menu, and from the menu it asks
    // whether to close the app.
    var railFocused by remember { mutableStateOf(false) }
    // The menu shows only icons and folds out with names while it has focus.
    val railOpen = railFocused
    var showProfiles by remember { mutableStateOf(false) }
    // Jellyfin appears as its own entry once it is connected in the settings.
    val sections = MainSections + com.azeyn.player.data.MediaServerType.entries
        .filter { com.azeyn.player.data.MediaServers.configs.containsKey(it) }.map { it.label } +
        // Downloads appear in the menu once something was downloaded.
        (if (com.azeyn.player.data.Downloads.items.isNotEmpty()) listOf("Downloads") else emptyList())
    val navFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val backToMenu = remember { booleanArrayOf(false) }
    val wideScreen = LocalConfiguration.current.screenWidthDp >= 800
    androidx.activity.compose.BackHandler(enabled = fullscreen == null) {
        when {
            showAdd -> { showAdd = false; editingPlaylist = null }
            // Design preview: every page returns to the dashboard.
            com.azeyn.player.BuildConfig.DASHBOARD && selected != "Home" -> selected = "Home"
            com.azeyn.player.BuildConfig.DASHBOARD -> confirmExit = true
            selected == "Playlists" -> selected = "Einstellungen"
            wideScreen && !railFocused -> {
                // Back may leave the page for the menu (otherwise only Left may).
                backToMenu[0] = true
                runCatching { navFocus.requestFocus() }
                backToMenu[0] = false
            }
            !wideScreen && selected != "Home" -> selected = "Home"
            else -> confirmExit = true
        }
    }
    // In-app update: look for a newer version shortly after start.
    var updateInfo by remember { mutableStateOf<com.azeyn.player.data.UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        if (com.azeyn.player.data.UpdateChecker.autoCheck(context)) {
            kotlinx.coroutines.delay(2500)
            updateInfo = com.azeyn.player.data.UpdateChecker.check(context)
        }
    }
    updateInfo?.let { info ->
        if (fullscreen == null) com.azeyn.player.ui.UpdateDialog(info, onDismiss = { updateInfo = null })
    }
    // The live preview keeps playing while the full-screen player is open and
    // stops only when Live TV is left.
    LaunchedEffect(selected, fullscreen == null) {
        if (selected != "Live TV" && fullscreen == null) liveState.release()
    }
    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            kotlinx.coroutines.delay(3500)
            statusMessage = null
        }
    }

    // Load Live TV, movies and series in the background right after start.
    LaunchedEffect(refreshPlaylists) {
        runCatching { repository.all().firstOrNull() }.getOrNull()?.let {
            com.azeyn.player.data.Catalogs.preload(context, it)
        }
    }

    val backdrop = remember { com.azeyn.player.ui.BackdropState() }
    val homeState = remember(refreshPlaylists) { com.azeyn.player.ui.home.HomeState() }
    val contentEntry = remember { com.azeyn.player.ui.ContentEntry() }

    // Design preview: players always in landscape, the rest may turn upright on phones.
    val portraitAllowed = remember { com.azeyn.player.BuildConfig.DASHBOARD && !com.azeyn.player.ui.isTvDevice(context) }
    LaunchedEffect(fullscreen != null) {
        if (portraitAllowed) activity?.requestedOrientation =
            if (fullscreen != null) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
    }
    val typography = remember {
        if (com.azeyn.player.BuildConfig.DASHBOARD) com.azeyn.player.ui.interTypography() else androidx.compose.material3.Typography()
    }
    MaterialTheme(colorScheme = darkColorScheme(background=Bg, surface=com.azeyn.player.ui.Az.SurfaceSolid, primary=Violet, secondary=Cyan, onBackground=Color.White, onSurface=Color.White), typography = typography) {
        // Sleep timer: when it runs out, playback stops and the player closes.
        LaunchedEffect(Unit) {
            while (true) {
                kotlinx.coroutines.delay(10_000)
                if (com.azeyn.player.playback.SleepTimer.expired()) {
                    com.azeyn.player.playback.SleepTimer.clear()
                    // Stop playback and close AVIO completely, so the receiver's own
                    // energy saving (and HDMI-CEC) can put box and TV into standby.
                    fullscreen = null
                    com.azeyn.player.data.AppLog.i("SleepTimer", "Abgelaufen – AVIO wird geschlossen")
                    android.widget.Toast.makeText(context, tr("Schlaf-Timer: AVIO wird beendet"), android.widget.Toast.LENGTH_LONG).show()
                    kotlinx.coroutines.delay(1500)
                    activity?.finishAndRemoveTask()
                }
            }
        }
        // EPG reminders: shortly before the programme starts, offer to switch.
        var dueReminder by remember { mutableStateOf<com.azeyn.player.data.Reminder?>(null) }
        LaunchedEffect(Unit) {
            while (true) {
                if (dueReminder == null) com.azeyn.player.data.Reminders.takeDue()?.let { dueReminder = it }
                kotlinx.coroutines.delay(20_000)
            }
        }
        dueReminder?.let { reminder ->
            AlertDialog(
                onDismissRequest = { dueReminder = null },
                containerColor = com.azeyn.player.ui.Az.ElevatedSolid,
                title = { Text(tr("Gleich beginnt"), color = Color.White) },
                text = {
                    Text(
                        reminder.title + "\n" + reminder.channelName + " · " +
                            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(reminder.startMs)),
                        color = Muted
                    )
                },
                confirmButton = {
                    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    Button(onClick = {
                        dueReminder = null
                        scope.launch {
                            val playlist = repository.all().firstOrNull { it.id == reminder.playlistId } ?: return@launch
                            val catalog = com.azeyn.player.data.Catalogs.live(context, playlist)
                            val all = runCatching { catalog.channels(null) }.getOrDefault(emptyList())
                            val channel = all.firstOrNull { it.key == reminder.channelKey } ?: return@launch
                            val groups = runCatching { catalog.groups() }.getOrDefault(emptyList())
                            val list = runCatching { catalog.channels(channel.groupId) }.getOrDefault(emptyList()).ifEmpty { listOf(channel) }
                            com.azeyn.player.data.PinPrompt.ask(
                                com.azeyn.player.data.ParentalControl.channelReason(playlist.id, channel.groupId)
                            ) {
                                fullscreen = {
                                    com.azeyn.player.ui.live.LivePlayerScreen(
                                        catalog = catalog,
                                        groups = groups,
                                        initialChannels = list,
                                        initialIndex = list.indexOfFirst { it.key == channel.key }.coerceAtLeast(0),
                                        initialGroupId = channel.groupId,
                                        onClose = { fullscreen = null }
                                    )
                                }
                            }
                        }
                    }, modifier = Modifier.focusRequester(focus),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text(tr("Umschalten")) }
                },
                dismissButton = { TextButton(onClick = { dueReminder = null }) { Text(tr("Später"), color = Muted) } }
            )
        }
        if (confirmExit) {
            AlertDialog(
                onDismissRequest = { confirmExit = false },
                containerColor = com.azeyn.player.ui.Az.ElevatedSolid,
                title = { Text(tr("App beenden?"), color = Color.White) },
                text = { Text(tr("Möchtest du AVIO wirklich verlassen?"), color = Muted) },
                confirmButton = {
                    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    Button(onClick = { confirmExit = false }, modifier = Modifier.focusRequester(focus),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text(tr("Abbrechen")) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmExit = false; activity?.finish() }) { Text(tr("Beenden"), color = Muted) }
                }
            )
        }
        if (showProfiles) com.azeyn.player.ui.ProfileDialog(onDismiss = { showProfiles = false })
        // Parental PIN question (shown above everything, also over players).
        com.azeyn.player.ui.PinPromptHost()
        val fullscreenContent = fullscreen
        if (fullscreenContent != null) {
            Box(Modifier.fillMaxSize().background(Color.Black)) { fullscreenContent() }
        } else
        androidx.compose.runtime.CompositionLocalProvider(com.azeyn.player.ui.LocalContentEntry provides contentEntry) {
        // Margin against overscan (Settings → Darstellung → Bildrand).
        BoxWithConstraints(Modifier.fillMaxSize().background(com.azeyn.player.ui.Az.Bg).padding(com.azeyn.player.ui.ScreenFit.insets())) {
        val screenW = maxWidth
        val screenH = maxHeight
        Box(Modifier.fillMaxSize().background(com.azeyn.player.ui.Az.Bg)) {
            // Animated wave loop behind the pages (paused while a channel plays in the preview).
            val wallpaper = com.azeyn.player.ui.BackgroundVideoSetting.image
            if (com.azeyn.player.BuildConfig.DASHBOARD) {
                // Glass design: the dashboard picture, strongly blurred, behind every page.
                com.azeyn.player.ui.home.GlassBackdrop.picture?.let { picture ->
                    coil3.compose.AsyncImage(
                        model = picture, contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(48.dp)
                    )
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (android.os.Build.VERSION.SDK_INT >= 31) 0.42f else 0.62f)))
            } else if (wallpaper != null) {
                // Own wallpaper, slightly darkened so text stays readable.
                coil3.compose.AsyncImage(
                    model = java.io.File(wallpaper), contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            } else if (com.azeyn.player.ui.BackgroundVideoSetting.enabled && liveState.player == null) {
                com.azeyn.player.ui.BackgroundVideo(Modifier.fillMaxSize())
            }
            if (wide && !com.azeyn.player.BuildConfig.DASHBOARD) {
                val railShape = androidx.compose.ui.graphics.RectangleShape
                // Open: only as wide as the longest name needs (never wider than RAIL_OPEN).
                val density = androidx.compose.ui.platform.LocalDensity.current
                var railWidth by remember { mutableStateOf(RAIL_ICONS) }
                Box(
                    // Anthracite menu panel.
                    Modifier.zIndex(1f)
                        .then(
                            if (railOpen) Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max).widthIn(min = RAIL_ICONS, max = RAIL_OPEN)
                            else Modifier.width(RAIL_ICONS)
                        )
                        .fillMaxHeight()
                        .onSizeChanged { railWidth = with(density) { it.width.toDp() } }
                        // Dark panel with a soft shadow towards the page, no coloured line.
                        .shadow(if (railOpen) 18.dp else 10.dp, railShape, clip = false,
                            ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(railShape)
                        .background(com.azeyn.player.ui.Az.Rail)
                        .onFocusChanged { railFocused = it.hasFocus }
                ) {
                Column(
                    Modifier.fillMaxHeight()
                        .padding(horizontal = 10.dp, vertical = 18.dp)
                        // Nothing lies left of the menu: keep focus here instead of losing it off-screen.
                        .onPreviewKeyEvent { event ->
                            if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                androidx.compose.ui.input.key.Key.DirectionLeft -> true
                                // Right: into the page at its remembered group, not the item beside the menu.
                                androidx.compose.ui.input.key.Key.DirectionRight ->
                                    contentEntry.focus?.let { it(); true } ?: false
                                else -> false
                            }
                        }
                ) {
                    // Top: AVIO; the sections sit in the middle; profile and Settings at the bottom.
                    Brand(compact = !railOpen)
                    Spacer(Modifier.weight(1f))
                    sections.forEach {
                        NavItem(navIcon(it), it, selected == it && !showAdd, railOpen,
                            if (selected == it) Modifier.focusRequester(navFocus) else Modifier
                        ) { selected = it; showAdd = false; statusMessage = null }
                    }
                    Spacer(Modifier.weight(1f))
                    com.azeyn.player.ui.ProfileButton(expanded = railOpen) { showProfiles = true }
                    Spacer(Modifier.height(4.dp))
                    NavItem(com.azeyn.player.ui.AzIcons.Settings, "Settings", (selected == "Einstellungen" || selected == "Playlists") && !showAdd, railOpen,
                        if (selected == "Einstellungen" || selected == "Playlists") Modifier.focusRequester(navFocus) else Modifier
                    ) {
                        selected = "Einstellungen"; showAdd = false; statusMessage = null
                    }
                }
                }
            }
            Column(
                // The folded-out menu lies over the page, so the page does not jump.
                Modifier.fillMaxSize().padding(start = if (wide && !com.azeyn.player.BuildConfig.DASHBOARD) RAIL_ICONS + 8.dp else 0.dp)
                    // Leaving the page towards the menu only works with Left (or Back).
                    .focusProperties {
                        onExit = {
                            if (!com.azeyn.player.BuildConfig.DASHBOARD &&
                                requestedFocusDirection != androidx.compose.ui.focus.FocusDirection.Left && !backToMenu[0]) cancelFocusChange()
                        }
                    }
                    .focusGroup()
            ) {
                if (!wide && !com.azeyn.player.BuildConfig.DASHBOARD) Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment=Alignment.CenterVertically) {
                    com.azeyn.player.ui.ProfileButton(expanded = false) { showProfiles = true }
                    Spacer(Modifier.width(12.dp))
                    Brand()
                }
                // Live TV, movies, series and Jellyfin sit on a grey layer (70 % see-through)
                // over the animated background so text stays easy to read.
                Box(
                    Modifier.weight(1f).fillMaxWidth().then(
                        if ((selected in listOf("Live TV", "Filme", "Serien") || com.azeyn.player.data.MediaServerType.ofLabel(selected) != null) && !showAdd)
                            Modifier.background(Color(0xFF2A2C30).copy(alpha = 0.30f))
                        else Modifier
                    )
                ) {
                when {
                    showAdd -> AddPlaylistScreen(
                        initial = editingPlaylist,
                        onBack = { showAdd = false; editingPlaylist = null },
                        onSave = { config ->
                            scope.launch {
                                runCatching { repository.save(config) }
                                    .onFailure { com.azeyn.player.data.AppLog.e("Playlist", "Speichern fehlgeschlagen", it) }
                                    .onSuccess {
                                        com.azeyn.player.data.AppLog.i("Playlist", "Gespeichert: Typ ${config.kind}")
                                        refreshPlaylists++
                                        statusMessage = tr("Playlist wurde lokal gespeichert.")
                                        showAdd = false
                                        editingPlaylist = null
                                        selected = "Home"
                                    }
                                    .onFailure { statusMessage = it.message ?: tr("Playlist konnte nicht gespeichert werden.") }
                            }
                        }
                    )
                    com.azeyn.player.BuildConfig.DASHBOARD && selected == "Home" -> key(refreshPlaylists, com.azeyn.player.data.ContentFilter.version, com.azeyn.player.data.Profiles.current.id) {
                        com.azeyn.player.ui.home.DashboardScreen(
                            repository = repository,
                            state = homeState,
                            extraSections = sections.filter { it !in MainSections },
                            onOpen = { target -> selected = target; showAdd = false; statusMessage = null },
                            onOpenMovie = { movieState.detail = it; selected = "Filme" },
                            onOpenSeries = { seriesState.detail = it; selected = "Serien" },
                            onAddPlaylist = { editingPlaylist = null; showAdd = true },
                            openFullscreen = { fullscreen = it }
                        )
                    }
                    selected == "Sport" -> com.azeyn.player.ui.home.SportsPage(
                        repository = repository, state = homeState,
                        onBack = { selected = "Home" }, openFullscreen = { fullscreen = it }
                    )
                    selected == "Home" -> key(refreshPlaylists, com.azeyn.player.data.ContentFilter.version, com.azeyn.player.data.Profiles.current.id) {
                        com.azeyn.player.ui.home.HomeScreen(
                            repository = repository,
                            onAddPlaylist = { editingPlaylist = null; showAdd = true },
                            onOpenMovie = { movieState.detail = it; selected = "Filme" },
                            onOpenSeries = { seriesState.detail = it; selected = "Serien" },
                            onShowAllMovies = { movieState.groupId = null; movieState.detail = null; selected = "Filme" },
                            onShowAllSeries = { seriesState.groupId = null; seriesState.detail = null; selected = "Serien" },
                            onOpenSettings = { selected = "Einstellungen" },
                            openFullscreen = { fullscreen = it },
                            state = homeState
                        )
                    }
                    selected == "Favoriten" -> FavoritesScreen(repository = FavoritesRepository(context.applicationContext))
                    selected == "Verlauf" -> PlaybackHistoryScreen()
                    selected == "Einstellungen" -> com.azeyn.player.ui.settings.AppSettingsScreen(
                        onDataRefreshed = { refreshPlaylists++ },
                        onAddPlaylist = { editingPlaylist = null; showAdd = true },
                        onEditPlaylist = { item -> editingPlaylist = item; showAdd = true },
                        onDeletePlaylist = { id ->
                            scope.launch {
                                runCatching { repository.remove(id) }
                                    .onSuccess { refreshPlaylists++; statusMessage = tr("Playlist gelöscht.") }
                                    .onFailure { statusMessage = it.message ?: tr("Löschen fehlgeschlagen.") }
                            }
                        },
                        playlistsVersion = refreshPlaylists,
                        onBackdropChanged = { backdrop.reload(context) }
                    )
                    selected == "EPG" -> EpgScreen(repository)
                    selected == "Playlists" -> PlaylistListScreen(
                        repository = repository,
                        refreshKey = refreshPlaylists,
                        onAdd = { editingPlaylist = null; showAdd = true },
                        onEdit = { item -> editingPlaylist = item; showAdd = true },
                        onDelete = { id ->
                            scope.launch {
                                runCatching { repository.remove(id) }
                                    .onSuccess { refreshPlaylists++; statusMessage = tr("Playlist gelöscht.") }
                                    .onFailure { statusMessage = it.message ?: tr("Löschen fehlgeschlagen.") }
                            }
                        }
                    )
                    selected == "Suche" -> com.azeyn.player.ui.search.SearchScreen(
                        repository = repository,
                        onOpenMovie = { movieState.detail = it; selected = "Filme" },
                        onOpenSeries = { seriesState.detail = it; selected = "Serien" },
                        openFullscreen = { fullscreen = it }
                    )
                    selected == "Downloads" -> com.azeyn.player.ui.DownloadsScreen { fullscreen = it }
                    selected == "Live TV" -> key(refreshPlaylists, com.azeyn.player.data.ContentFilter.version, com.azeyn.player.data.Profiles.current.id) { LiveTvScreen(repository, liveState) { fullscreen = it } }
                    selected == "Filme" -> key(refreshPlaylists, com.azeyn.player.data.ContentFilter.version, com.azeyn.player.data.Profiles.current.id) { VodScreen(repository, VodKind.MOVIES, movieState) { fullscreen = it } }
                    selected == "Serien" -> key(refreshPlaylists, com.azeyn.player.data.ContentFilter.version, com.azeyn.player.data.Profiles.current.id) { VodScreen(repository, VodKind.SERIES, seriesState) { fullscreen = it } }
                    com.azeyn.player.data.MediaServerType.ofLabel(selected) != null -> {
                        val type = com.azeyn.player.data.MediaServerType.ofLabel(selected)!!
                        com.azeyn.player.data.MediaServers.config(type)?.let { server ->
                            key(type) {
                                MediaServerScreen(repository, type, server, serverViews[type.id], { serverViews[type.id] = it }, serverStates) { fullscreen = it }
                            }
                        }
                    }
                    else -> PlaceholderScreen(selected)
                }
                }
                statusMessage?.let { Text(it, color=Cyan, modifier=Modifier.padding(horizontal=20.dp, vertical=8.dp)) }
                if (!wide && !showAdd) {
                    NavigationBar(containerColor=SurfaceAz) {
                        (sections + "Einstellungen").forEach { item ->
                            NavigationBarItem(selected==item, { selected = item }, icon={
                                androidx.compose.material3.Icon(
                                    if (item == "Einstellungen") com.azeyn.player.ui.AzIcons.Settings else navIcon(item),
                                    contentDescription = if (item == "Einstellungen") tr("Einstellungen") else tr(item)
                                )
                            }, alwaysShowLabel = false)
                        }
                    }
                }
            }
        }
        }
        }
    }
}

private val MainSections = listOf("Home", "Live TV", "Filme", "Serien")
private val RAIL_OPEN = 170.dp
private val RAIL_ICONS = 68.dp

@Composable private fun Brand(compact: Boolean = false) {
    Row(Modifier.padding(start = 2.dp).height(44.dp), verticalAlignment=Alignment.CenterVertically) {
        if (compact) com.azeyn.player.ui.AvioSymbol(size = 40.dp)
        else com.azeyn.player.ui.AvioLogo(size = 22.sp)
    }
}

private fun navIcon(section: String) = when (section) {
    "Live TV" -> com.azeyn.player.ui.AzIcons.LiveTv
    "Filme" -> com.azeyn.player.ui.AzIcons.Movie
    "Serien" -> com.azeyn.player.ui.AzIcons.Series
    "Jellyfin", "Emby", "Plex" -> com.azeyn.player.ui.AzIcons.Playlist
    "Downloads" -> com.azeyn.player.ui.AzIcons.Download
    else -> com.azeyn.player.ui.AzIcons.Home
}
@Composable private fun NavItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label:String, active:Boolean, expanded: Boolean, modifier: Modifier = Modifier, onClick:()->Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Row(modifier.fillMaxWidth().padding(vertical=3.dp).height(46.dp)
        .clip(shape)
        .neonFocus(focused, active)
        .onFocusChanged{focused=it.isFocused}
        .clickable(onClick=onClick)
        .padding(horizontal=13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(icon, contentDescription = label,
            tint = if (focused || active) Color.White else Color.White.copy(alpha = 0.65f),
            modifier = Modifier.size(22.dp))
        if (expanded) {
            Spacer(Modifier.width(14.dp))
            Text(tr(label), color = if (focused || active) Color.White else Color(0xCCDDE6F5),
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        }
    }
}
@Composable private fun AddPlaylistScreen(initial: PlaylistConfig? = null, onBack:()->Unit,onSave:(PlaylistConfig)->Unit) {
    var type by remember(initial?.id){mutableStateOf(when (initial?.kind) { "M3U" -> "M3U URL"; "JELLYFIN" -> "Jellyfin"; else -> "Xtream Codes" })}
    var name by remember(initial?.id){mutableStateOf(initial?.name.orEmpty())}; var server by remember(initial?.id){mutableStateOf(initial?.endpoint.orEmpty())}
    var user by remember(initial?.id){mutableStateOf(initial?.username.orEmpty())}; var password by remember(initial?.id){mutableStateOf(initial?.secret.orEmpty())}; var m3u by remember(initial?.id){mutableStateOf(initial?.endpoint.orEmpty())}; var epgUrl by remember(initial?.id){mutableStateOf(initial?.epgUrl.orEmpty())}
    var error by remember{mutableStateOf<String?>(null)}
    var showPassword by remember(initial?.id){mutableStateOf(false)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 820.dp)
        .glass(RoundedCornerShape(4.dp)).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(if(initial==null) tr("PLAYLIST VERBINDEN") else tr("PLAYLIST BEARBEITEN"),color=Cyan,fontSize=11.sp,letterSpacing=2.sp)
        Text(if(initial==null) tr("Deine Inhalte. Deine Wahl.") else tr("Quelle aktualisieren"),color=Color.White,fontSize=28.sp,fontWeight=FontWeight.Bold)
        var phoneOpen by remember { mutableStateOf(false) }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            listOf("Xtream Codes","M3U URL").forEach { option ->
                com.azeyn.player.ui.TvPill(option, selected = type == option) { type = option; error = null }
            }
            Spacer(Modifier.width(12.dp))
            com.azeyn.player.ui.TvPill("📱 Per Handy eingeben") { phoneOpen = true }
        }
        if (phoneOpen) {
            com.azeyn.player.ui.PhoneSetupPanel(
                onReceived = { data ->
                    type = data.type
                    if (data.name.isNotBlank()) name = data.name
                    if (data.type == "M3U URL") m3u = data.m3u else {
                        server = data.server; user = data.username; password = data.password
                    }
                    if (data.epg.isNotBlank()) epgUrl = data.epg
                    error = null
                    phoneOpen = false
                },
                onDismiss = { phoneOpen = false }
            )
        }
        // Focus starts in the form, not in the side menu.
        val firstField = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { com.azeyn.player.ui.focusSoon(firstField) }
        com.azeyn.player.ui.TvTextField(name, { name = it }, "Playlist-Name (optional)", Modifier.focusRequester(firstField),
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
        if(type!="M3U URL") {
            com.azeyn.player.ui.TvTextField(server, { server = it },
                if (type == "Jellyfin") "Jellyfin-Server (z. B. http://192.168.1.10:8096)" else "Server-URL (http://…)")
            com.azeyn.player.ui.TvTextField(user, { user = it }, "Benutzername", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.azeyn.player.ui.TvTextField(password, { password = it }, "Passwort", Modifier.weight(1f), password = !showPassword,
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
                Spacer(Modifier.width(10.dp))
                com.azeyn.player.ui.TvPill(if (showPassword) "Verbergen" else "Anzeigen") { showPassword = !showPassword }
            }
        } else com.azeyn.player.ui.TvTextField(m3u, { m3u = it }, "M3U-Playlist-URL")
        if (type != "Jellyfin") com.azeyn.player.ui.TvTextField(epgUrl, { epgUrl = it }, "EPG-URL (optional, XMLTV)")
        Text(tr("AVIO liefert keine Sender oder Streams. Zugangsdaten und EPG-Adresse werden lokal geschützt gespeichert."),color=Muted,fontSize=12.sp)
        error?.let { Text(it,color=Color(0xFFFF7777)) }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            com.azeyn.player.ui.TvPill("Zurück", onClick = onBack)
            com.azeyn.player.ui.TvPill("Speichern", selected = true, onClick = {
                val endpoint=if(type!="M3U URL") server.trim().trimEnd('/') else m3u.trim()
                when {
                    endpoint.isBlank() -> error=tr("Bitte eine Server- oder M3U-URL eingeben.")
                    !endpoint.startsWith("https://",true) && !endpoint.startsWith("http://",true) -> error=tr("Die URL muss mit http:// oder https:// beginnen.")
                    type=="Xtream Codes" && (user.isBlank() || password.isBlank()) -> error=tr("Benutzername und Passwort fehlen.")
                    type=="Jellyfin" && user.isBlank() -> error=tr("Jellyfin-Benutzername fehlt.")
                    type=="Jellyfin" -> {
                        error=null
                        onSave(PlaylistConfig(
                            id = initial?.id.orEmpty(),
                            name = name.ifBlank { "Jellyfin" },
                            kind = "JELLYFIN",
                            endpoint = endpoint,
                            username = user.trim(),
                            secret = password
                        ))
                    }
                    else -> {
                        error=null
                        val m3uAsXtream = if (type == "M3U URL") {
                            runCatching {
                                val parsed = endpoint.toHttpUrl()
                                val path = parsed.encodedPathSegments
                                val urlUser = parsed.queryParameter("username")
                                val urlPassword = parsed.queryParameter("password")
                                if (path.lastOrNull()?.equals("get.php", ignoreCase = true) == true &&
                                    !urlUser.isNullOrBlank() && !urlPassword.isNullOrBlank()
                                ) {
                                    val basePath = path.dropLast(1).joinToString("/", prefix = "/").let {
                                        if (it == "/") "/" else it.trimEnd('/')
                                    }
                                    Triple(
                                        parsed.newBuilder().encodedPath(basePath).query(null).fragment(null).build().toString().trimEnd('/'),
                                        urlUser,
                                        urlPassword
                                    )
                                } else null
                            }.getOrNull()
                        } else null
                        val useXtream = type == "Xtream Codes" || m3uAsXtream != null
                        onSave(PlaylistConfig(
                            id = initial?.id.orEmpty(),
                            name = name.ifBlank { if (useXtream) "Xtream Playlist" else "M3U Playlist" },
                            kind = if (useXtream) "XTREAM" else "M3U",
                            endpoint = m3uAsXtream?.first ?: endpoint,
                            username = if (m3uAsXtream != null) m3uAsXtream.second else user.takeIf { type == "Xtream Codes" },
                            secret = if (m3uAsXtream != null) m3uAsXtream.third else password.takeIf { type == "Xtream Codes" },
                            epgUrl = epgUrl.trim().takeIf { it.isNotBlank() }
                        ))
                    }
                }
            })
        }
    }
}
@Composable private fun PlaylistListScreen(repository:PlaylistRepository,refreshKey:Int,onAdd:()->Unit,onEdit:(PlaylistConfig)->Unit,onDelete:(String)->Unit) {
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refreshKey) {
        runCatching { repository.all() }.onSuccess { playlists=it;error=null }.onFailure { error=it.message ?: tr("Playlists konnten nicht geladen werden.") }
    }
    Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Text(tr("DEINE QUELLEN"),color=Cyan,fontSize=11.sp,letterSpacing=2.sp)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
            Text(tr("Playlists"),color=Color.White,fontSize=28.sp,fontWeight=FontWeight.Bold)
            Button(onClick=onAdd,colors=ButtonDefaults.buttonColors(containerColor=Violet)){Text(tr("Hinzufügen"))}
        }
        error?.let { Text(it,color=Color(0xFFFF7777)) }
        if(playlists.isEmpty()) Text(tr("Noch keine Playlists gespeichert."),color=Muted)
        LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            items(playlists,key={it.id}) { item ->
                var focused by remember { mutableStateOf(false) }; Row(Modifier.fillMaxWidth().background(if(focused)Elevated else SurfaceAz,RoundedCornerShape(4.dp)).border(if(focused)2.dp else 1.dp,if(focused)Cyan else Elevated,RoundedCornerShape(4.dp)).onFocusChanged{focused=it.isFocused}.focusable().padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name,color=Color.White,fontWeight=FontWeight.Bold)
                        Text(when(item.kind){"XTREAM"->tr("Xtream Codes");"JELLYFIN"->tr("Jellyfin");else->tr("M3U-URL")},color=Muted,fontSize=12.sp)
                    }
                    TextButton(onClick={onEdit(item)}) { Text(tr("Bearbeiten"),color=Cyan) }
                    TextButton(onClick={onDelete(item.id)}) { Text(tr("Löschen"),color=Color(0xFFFF8585)) }
                }
            }
        }
    }
}

@Composable private fun SourceContentScreen(section: String, repository: PlaylistRepository) {
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var selectedId by remember(section) { mutableStateOf<String?>(null) }
    var m3uEntries by remember(section) { mutableStateOf<List<PlaylistEntry>>(emptyList()) }
    var xtreamEntries by remember(section) { mutableStateOf<List<XtreamStream>>(emptyList()) }
    var loading by remember(section) { mutableStateOf(false) }
    var loaded by remember(section) { mutableStateOf(false) }
    var error by remember(section) { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<PlaybackItem?>(null) }
    var selectedSeries by remember { mutableStateOf<XtreamStream?>(null) }
    var seasons by remember { mutableStateOf<List<com.azeyn.player.data.XtreamSeason>>(emptyList()) }
    var seriesLoading by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf<List<com.azeyn.player.data.XtreamCategory>>(emptyList()) }
    var categoryId by remember { mutableStateOf<String?>(null) }
    var lastLoadedAt by remember { mutableStateOf<Long?>(null) }
    val context = LocalContext.current
    val mediaPlayback = remember(context) { MediaPlayback(context.applicationContext) }
    DisposableEffect(mediaPlayback) { onDispose { mediaPlayback.release() } }
    val scope = rememberCoroutineScope()
    val chosen = playlists.firstOrNull { it.id == selectedId }
    val downloader = remember { M3uDownloadClient() }
    val xtream = remember { XtreamApi() }
    val favoritesRepository = remember(context) { FavoritesRepository(context.applicationContext) }
    val contentCache = remember(context) { com.azeyn.player.data.ContentCacheRepository(context.applicationContext) }
    var favoriteKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(selectedId) {
        runCatching { favoritesRepository.all().map { it.key }.toSet() }
            .onSuccess { favoriteKeys = it }
            .onFailure { error = it.message ?: tr("Favoriten konnten nicht geladen werden.") }
    }
    fun toggleFavorite(item: FavoriteItem) {
        scope.launch {
            val favorite = item.key !in favoriteKeys
            runCatching { favoritesRepository.setFavorite(item, favorite) }
                .onSuccess { favoriteKeys = if (favorite) favoriteKeys + item.key else favoriteKeys - item.key }
                .onFailure { error = it.message ?: tr("Favorit konnte nicht gespeichert werden.") }
        }
    }

    LaunchedEffect(section) {
        runCatching { repository.all() }
            .onSuccess { playlists = it; selectedId = it.firstOrNull()?.id }
            .onFailure { error = it.message ?: tr("Playlists konnten nicht geladen werden.") }
    }

    fun load(forceRefresh: Boolean = false) {
        val source = chosen ?: return
        scope.launch {
            loading = true
            error = null
            try {
                val cached = contentCache.load(source.id, section, if (section == "Live TV" && source.kind == "XTREAM") categoryId else null)
                if (cached != null) {
                    if (source.kind == "M3U") m3uEntries = cached.second.map { PlaylistEntry(it.title, it.url, it.logoUrl, it.group, it.tvgId) }
                    else xtreamEntries = cached.second.map { XtreamStream(it.streamId, it.title, it.logoUrl, it.categoryId, it.streamType, it.extension, it.epgChannelId) }
                    loaded = true
                    lastLoadedAt = cached.first
                }
                if (source.kind == "XTREAM" && section == "Live TV") {
                    val cachedGroups = contentCache.load(source.id, "Live TV-groups", null)
                    if (cachedGroups != null) categories = cachedGroups.second.mapNotNull { item ->
                        item.categoryId?.let { com.azeyn.player.data.XtreamCategory(it, item.title) }
                    }
                }
                if (cached != null && !forceRefresh) {
                    loading = false
                    return@launch
                }
            } catch (_: Exception) { }
            try {
                if (source.kind == "M3U") {
                    m3uEntries = downloader.download(source.endpoint)
                    contentCache.save(source.id, section, null, m3uEntries.map { com.azeyn.player.data.CachedContent(it.title, it.streamUrl, it.logoUrl, it.group, it.tvgId) })
                } else {
                    if (section == "Live TV") {
                        categories = xtream.liveCategories(source)
                        contentCache.save(source.id, "Live TV-groups", null, categories.map { com.azeyn.player.data.CachedContent(it.name, "", null, null, null, categoryId = it.id) })
                        xtreamEntries = xtream.liveStreams(source, categoryId)
                    } else {
                        categories = emptyList()
                        xtreamEntries = when (section) {
                            "Filme" -> xtream.vodStreams(source)
                            else -> xtream.series(source)
                        }
                    }
                    contentCache.save(source.id, section, if (section == "Live TV") categoryId else null, xtreamEntries.map {
                        com.azeyn.player.data.CachedContent(it.name, "", it.streamIcon, null, null, it.id, it.categoryId, it.streamType, it.containerExtension, it.epgChannelId)
                    })
                }
                loaded = true
                lastLoadedAt = System.currentTimeMillis()
            } catch (exception: Exception) {
                error = when {
                    exception.message?.contains("401") == true || exception.message?.contains("403") == true -> tr("Zugriff verweigert. Bitte Benutzername, Passwort oder Playlist-Berechtigung prüfen.")
                    exception.message?.contains("timeout", true) == true -> tr("Zeitüberschreitung. Bitte Internetverbindung prüfen und erneut aktualisieren.")
                    else -> exception.message ?: tr("Inhalte konnten nicht geladen werden. Bitte Verbindung und Playlist prüfen.")
                }
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(selectedId, section) {
        if (selectedId != null) load(false)
    }

    if (playing != null) {
        PlaybackScreen(item = playing!!, playback = mediaPlayback, onBack = { playing = null })
        return
    }
    if (selectedSeries != null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { selectedSeries = null; seasons = emptyList() }) { Text(tr("Zurück")) }
                Spacer(Modifier.width(12.dp))
                Text(selectedSeries!!.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            if (seriesLoading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Cyan)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(seasons, key = { it.seasonNumber }) { season ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(season.name, color = Cyan, fontWeight = FontWeight.Bold)
                        season.episodes.forEach { episode ->
                            val episodeUrl = runCatching { XtreamPlaybackUrlBuilder.build(chosen!!, XtreamMediaType.SERIES_EPISODE, episode.id, episode.containerExtension) }.getOrNull()
                            val episodeKey = chosen?.let { FavoritesRepository.key(it.id, "episode:" + episode.id) }
                            Row(Modifier.fillMaxWidth().background(SurfaceAz, RoundedCornerShape(4.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(episode.episodeNumber?.let { "E$it · " }.orEmpty() + episode.title, color = Color.White, modifier = Modifier.weight(1f).clickable {
                                    episodeUrl?.let { playing = PlaybackItem(episode.title, it, season.name, playlistId = chosen?.id) }
                                }.focusable())
                                if (episodeUrl != null && episodeKey != null && chosen != null) {
                                    TextButton(onClick = { toggleFavorite(FavoriteItem(episodeKey, chosen.id, episode.title, season.name, episodeUrl)) }) {
                                        Text(if (episodeKey in favoriteKeys) "★" else "☆", color = Cyan)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (seasons.isEmpty() && !seriesLoading) Text(tr("Keine Episodeninformationen gefunden."), color = Muted)
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (playlists.isEmpty()) {
            Text(tr("Füge zuerst unter Playlists eine Quelle hinzu."), color = Muted)
        } else {
            if (playlists.size > 1) {
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(chosen?.name ?: tr("Quelle auswählen"))
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        playlists.forEach { source ->
                            DropdownMenuItem(text = { Text(source.name) }, onClick = {
                                selectedId = source.id
                                expanded = false
                                loaded = false
                                error = null
                            })
                        }
                    }
                }
            }
            if (section == "Live TV" && categories.isNotEmpty() && chosen?.kind == "XTREAM") {
                var categoryExpanded by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { categoryExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(categories.firstOrNull { it.id == categoryId }?.name ?: tr("Alle Sender"))
                    }
                    DropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                        DropdownMenuItem(text = { Text(tr("Alle Sender")) }, onClick = {
                            categoryId = null
                            categoryExpanded = false
                            load()
                        })
                        categories.forEach { category ->
                            DropdownMenuItem(text = { Text(category.name) }, onClick = {
                                categoryId = category.id
                                categoryExpanded = false
                                scope.launch {
                                    loading = true
                                    error = null
                                    runCatching { xtream.liveStreams(chosen, category.id) }
                                        .onSuccess { xtreamEntries = it; loaded = true }
                                        .onFailure { error = it.message ?: tr("Sender konnten nicht geladen werden.") }
                                    loading = false
                                }
                            })
                        }
                    }
                }
            }
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Cyan)
                Text(tr("Verbinde mit deiner Playlist …"), color = Muted)
            }
            error?.let { Text(it, color = Color(0xFFFF8585)) }
            if (loaded) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (chosen?.kind == "M3U") {
                        items(m3uEntries) { entry ->
                            Row(Modifier.fillMaxWidth().background(SurfaceAz, RoundedCornerShape(4.dp)).clickable { playing = PlaybackItem(entry.title, entry.streamUrl, entry.group, playlistId = chosen?.id) }.focusable().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text(entry.group ?: section, color = Muted, fontSize = 12.sp)
                                }
                                val favoriteKey = FavoritesRepository.key(chosen!!.id, entry.tvgId?.takeIf { it.isNotBlank() } ?: entry.streamUrl)
                                TextButton(onClick = { toggleFavorite(FavoriteItem(favoriteKey, chosen.id, entry.title, entry.group, entry.streamUrl)) }) {
                                    Text(if (favoriteKey in favoriteKeys) "★" else "☆", color = Cyan)
                                }
                                Text("M3U", color = Cyan, fontSize = 11.sp)
                            }
                        }
                    } else {
                        items(xtreamEntries, key = { it.id.toString() }) { entry ->
                            Row(Modifier.fillMaxWidth().background(SurfaceAz, RoundedCornerShape(4.dp)).clickable {
                                if (section == "Serien") {
                                    selectedSeries = entry
                                    seriesLoading = true
                                    scope.launch {
                                        runCatching { xtream.seriesDetails(chosen!!, entry.id) }
                                            .onSuccess { seasons = it }
                                            .onFailure { error = it.message ?: tr("Seriendetails konnten nicht geladen werden."); selectedSeries = null }
                                        seriesLoading = false
                                    }
                                } else {
                                    val mediaType = if (section == "Live TV") XtreamMediaType.LIVE else XtreamMediaType.MOVIE
                                    runCatching { XtreamPlaybackUrlBuilder.build(chosen!!, mediaType, entry.id, entry.containerExtension) }
                                        .onSuccess { playing = PlaybackItem(entry.name, it, section, playlistId = chosen?.id) }
                                        .onFailure { error = it.message ?: tr("Stream-URL konnte nicht erstellt werden.") }
                                }
                            }.focusable().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text(entry.categoryId?.let { "Kategorie $it" } ?: section, color = Muted, fontSize = 12.sp)
                                }
                                if (section != "Serien") {
                                    val mediaType = if (section == "Live TV") XtreamMediaType.LIVE else XtreamMediaType.MOVIE
                                    val streamUrl = runCatching { XtreamPlaybackUrlBuilder.build(chosen!!, mediaType, entry.id, entry.containerExtension) }.getOrNull()
                                    if (streamUrl != null) {
                                        val favoriteKey = FavoritesRepository.key(chosen!!.id, entry.id.toString())
                                        TextButton(onClick = { toggleFavorite(FavoriteItem(favoriteKey, chosen.id, entry.name, section, streamUrl)) }) {
                                            Text(if (favoriteKey in favoriteKeys) "★" else "☆", color = Cyan)
                                        }
                                    }
                                }
                                Text(entry.streamType ?: tr("STREAM"), color = Cyan, fontSize = 11.sp)
                            }
                        }
                    }
                }
            } else if (!loading && error == null) {
                Text(tr("Wähle eine Quelle und lade die Inhalte."), color = Muted)
            }
        }
    }
}


@Composable private fun PlaybackScreen(item: PlaybackItem, playback: MediaPlayback, onBack: () -> Unit) {
    val context = LocalContext.current
    val history = remember(context) { com.azeyn.player.data.PlaybackHistoryRepository(context.applicationContext) }
    val cache = remember(context) { com.azeyn.player.data.ContentCacheRepository(context.applicationContext) }
    val playbackScope = rememberCoroutineScope()
    LaunchedEffect(item.url) {
        playback.play(item)
        runCatching { history.record(item) }
        while (true) {
            kotlinx.coroutines.delay(5000)
            val position = playback.player.currentPosition
            if (playback.player.playbackState == androidx.media3.common.Player.STATE_ENDED) runCatching { history.clearProgress(item.url) }
            else if (position > 0L) runCatching { history.updateProgress(item.url, position) }
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { playbackScope.launch { runCatching { history.updateProgress(item.url, playback.player.currentPosition) }; onBack() } }) { Text(tr("Zurück")) }
            Spacer(Modifier.width(14.dp))
            Column { Text(item.title, color = Color.White, fontWeight = FontWeight.Bold); item.subtitle?.let { Text(it, color = Muted, fontSize = 12.sp) } }
        }
        if (playback.isBuffering) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) { CircularProgressIndicator(modifier=Modifier.size(18.dp),color=Cyan,strokeWidth=2.dp); Text(tr("Stream wird geladen …"),color=Muted,fontSize=13.sp) }
        AndroidView(modifier = Modifier.fillMaxWidth().weight(1f).focusable().onFocusChanged { state -> if (state.isFocused) { playback.player.playWhenReady = playback.player.playWhenReady } }, factory = { ctx -> PlayerView(ctx).apply { player = playback.player; useController = true; controllerAutoShow = true; controllerShowTimeoutMs = 5000; setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING); keepScreenOn = true; isFocusable = true; isFocusableInTouchMode = true } }, update = { view -> view.player = playback.player; if (view.isFocused) view.showController() })
        playback.errorMessage?.let { message ->
            Column(Modifier.fillMaxWidth().background(SurfaceAz, RoundedCornerShape(4.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, color = Color(0xFFFF8585))
                Button(onClick = { playback.retry(item) }, colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text(tr("Erneut versuchen")) }
            }
        }
    }
}

@Composable
private fun FavoritesScreen(repository: FavoritesRepository) {
    var playing by remember { mutableStateOf<PlaybackItem?>(null) }
    val context = LocalContext.current
    val playback = remember(context) { MediaPlayback(context.applicationContext) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    var favorites by remember { mutableStateOf<List<FavoriteItem>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        runCatching { repository.all() }
            .onSuccess { favorites = it; loadError = null }
            .onFailure { loadError = it.message ?: "Favoriten konnten nicht geladen werden." }
    }
    if (playing != null) {
        PlaybackScreen(item = playing!!, playback = playback, onBack = { playing = null })
        return
    }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("DEINE MERKLISTE"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
        Text(tr("Favoriten"), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        loadError?.let { Text(it, color = Color(0xFFFF8585)) }
        if (favorites.isEmpty() && loadError == null) Text(tr("Noch keine Favoriten gespeichert."), color = Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(favorites, key = { it.key }) { item ->
                Row(Modifier.fillMaxWidth().background(SurfaceAz, RoundedCornerShape(4.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { playing = PlaybackItem(item.title, item.streamUrl, item.subtitle, playlistId = item.playlistId) }.focusable()) {
                        Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(item.subtitle ?: tr("Gespeicherter Stream"), color = Muted, fontSize = 12.sp)
                    }
                    TextButton(onClick = { playing = PlaybackItem(item.title, item.streamUrl, item.subtitle, playlistId = item.playlistId) }) { Text(tr("Abspielen"), color = Cyan) }
                    TextButton(onClick = { scope.launch { repository.setFavorite(item, false); favorites = repository.all() } }) { Text(tr("Entfernen"), color = Color(0xFFFF8585)) }
                }
            }
        }
    }
}

@Composable
private fun EpgScreen(repository: PlaylistRepository) {
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var guide by remember { mutableStateOf<XmlTvGuide?>(null) }
    var m3uEntries by remember { mutableStateOf<List<PlaylistEntry>>(emptyList()) }
    var xtreamEntries by remember { mutableStateOf<List<XtreamStream>>(emptyList()) }
    var dayOffset by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val epgClient = remember { EpgDownloadClient() }
    val m3uClient = remember { M3uDownloadClient() }
    val xtream = remember { XtreamApi() }
    val chosen = playlists.firstOrNull { it.id == selectedId }
    LaunchedEffect(Unit) { runCatching { repository.all() }.onSuccess { playlists = it; selectedId = it.firstOrNull()?.id } }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("AVIO GUIDE"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
        Text(tr("Programmübersicht"), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        if (playlists.isEmpty()) Text(tr("Bitte zuerst eine Playlist hinzufügen."), color = Muted) else {
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().focusable()) { Text(chosen?.name ?: tr("Quelle wählen")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    playlists.forEach { item -> DropdownMenuItem(text = { Text(item.name) }, onClick = { selectedId = item.id; guide = null; m3uEntries = emptyList(); xtreamEntries = emptyList(); dayOffset = 0; error = null; menu = false }) }
                }
            }
            Button(enabled = chosen?.epgUrl != null && !loading, onClick = {
                val source = chosen ?: return@Button
                scope.launch {
                    loading = true; error = null; guide = null
                    try {
                        guide = epgClient.download(source.epgUrl!!)
                        if (source.kind == "M3U") m3uEntries = m3uClient.download(source.endpoint)
                        else xtreamEntries = xtream.liveStreams(source)
                    } catch (e: Exception) { error = e.message ?: tr("EPG konnte nicht geladen werden.") }
                    finally { loading = false }
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text(if (loading) tr("Lädt …") else tr("EPG laden")) }
            if (chosen?.epgUrl == null) Text(tr("Für diese Playlist ist keine XMLTV-EPG-Adresse hinterlegt."), color = Muted)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Cyan)
            error?.let { Text(it, color = Color(0xFFFF8585)) }
            val calendar = java.util.Calendar.getInstance().apply {
                add(java.util.Calendar.DAY_OF_YEAR, dayOffset)
                set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            }
            val start = calendar.timeInMillis
            val finish = start + 86400000L
            val now = System.currentTimeMillis()
            val programmes = guide?.programmes.orEmpty().filter { it.startTime.time < finish && it.endTime.time > start }.sortedBy { it.startTime }
            val names = guide?.channels.orEmpty().associate { it.id to it.name }
            if (guide != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { dayOffset = (dayOffset - 1).coerceAtLeast(0) }, enabled = dayOffset > 0) { Text("‹") }
                    Text(if (dayOffset == 0) tr("Heute") else if (dayOffset == 1) tr("Morgen") else java.text.SimpleDateFormat("EEE, dd.MM.", java.util.Locale.getDefault()).format(calendar.time), color = Color.White)
                    OutlinedButton(onClick = { dayOffset = (dayOffset + 1).coerceAtMost(6) }) { Text("›") }
                }
                Text("${programmes.size} Sendungen · XMLTV", color = Muted, fontSize = 12.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(programmes) { programme ->
                        val m3u = m3uEntries.firstOrNull { it.tvgId == programme.channelId }
                        val xt = xtreamEntries.firstOrNull { it.epgChannelId == programme.channelId }
                        val isNow = programme.startTime.time <= now && programme.endTime.time > now
                        var focused by remember { mutableStateOf(false) }; Column(Modifier.fillMaxWidth().background(if(focused)Elevated else SurfaceAz, RoundedCornerShape(4.dp)).border(if(focused)2.dp else 1.dp,if(focused)Cyan else Elevated,RoundedCornerShape(4.dp)).onFocusChanged{focused=it.isFocused}.focusable().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(m3u?.title ?: xt?.name ?: names[programme.channelId] ?: programme.channelId, color = Cyan, fontWeight = FontWeight.Bold)
                            Text(programme.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                            val timeFormat = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                            Text(timeFormat.format(programme.startTime) + " – " + timeFormat.format(programme.endTime) + if (isNow) tr(" · JETZT") else "", color = if (isNow) Cyan else Muted, fontSize = 12.sp)
                            programme.description?.let { Text(it, color = Muted, fontSize = 12.sp, maxLines = 3) }
                        }
                    }
                }
                if (programmes.isEmpty()) Text(tr("Für diesen Tag sind keine Sendungen vorhanden."), color = Muted)
            }
        }
    }
}
private data class SearchResult(val item: PlaybackItem, val playlist: PlaylistConfig? = null, val seriesId: Long? = null)

@Composable
private fun SearchScreen(repository: PlaylistRepository) {
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf<PlaybackItem?>(null) }
    var selectedSeries by remember { mutableStateOf<SearchResult?>(null) }
    var seasons by remember { mutableStateOf<List<com.azeyn.player.data.XtreamSeason>>(emptyList()) }
    var seriesLoading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val playback = remember(context) { MediaPlayback(context.applicationContext) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    val scope = rememberCoroutineScope(); val m3u = remember { M3uDownloadClient() }; val xtream = remember { XtreamApi() }
    LaunchedEffect(Unit) { runCatching { repository.all() }.onSuccess { playlists = it }.onFailure { error = it.message ?: tr("Playlists konnten nicht geladen werden.") } }
    val filtered = results.filter { it.item.title.contains(query.trim(), ignoreCase = true) || it.item.subtitle.orEmpty().contains(query.trim(), ignoreCase = true) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("SUCHEN"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
        Text(tr("Inhalte finden"), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().focusable(), singleLine = true, label = { Text(tr("Sender, Film oder Serie suchen")) })
        Button(enabled = !loading && playlists.isNotEmpty(), onClick = { scope.launch {
            loading = true; loaded = false; error = null; results = emptyList(); val found = mutableListOf<SearchResult>(); val failures = mutableListOf<String>()
            playlists.forEach { source ->
                try {
                    if (source.kind == "M3U") m3u.download(source.endpoint).forEach { found += SearchResult(PlaybackItem(it.title, it.streamUrl, it.group ?: "Live TV", playlistId = source.id), source) }
                    else {
                        xtream.liveStreams(source).forEach { found += SearchResult(PlaybackItem(it.name, XtreamPlaybackUrlBuilder.build(source, XtreamMediaType.LIVE, it.id), "Live TV", playlistId = source.id), source) }
                        xtream.vodStreams(source).forEach { found += SearchResult(PlaybackItem(it.name, XtreamPlaybackUrlBuilder.build(source, XtreamMediaType.MOVIE, it.id, it.containerExtension), "Film", playlistId = source.id), source) }
                        xtream.series(source).forEach { found += SearchResult(PlaybackItem(it.name, "", "Serie", playlistId = source.id), source, it.id) }
                    }
                } catch (e: Exception) { failures += source.name + ": " + (e.message ?: "Laden fehlgeschlagen") }
            }
            results = found.distinctBy { it.item.title + "|" + it.item.url + "|" + it.seriesId }
            if (failures.isNotEmpty()) error = failures.joinToString("\n")
            loaded = true; loading = false
        } }, colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text(if (loading) tr("Kataloge werden geladen …") else tr("Alle Playlists durchsuchen")) }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Cyan)
        error?.let { Text(it, color = Color(0xFFFF8585), fontSize = 12.sp) }
        if (loaded) Text("${filtered.size} Treffer", color = Muted, fontSize = 12.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) { items(filtered) { result ->
            var focused by remember { mutableStateOf(false) }; Row(Modifier.fillMaxWidth().background(if(focused)Elevated else SurfaceAz, RoundedCornerShape(4.dp)).border(if(focused)2.dp else 1.dp,if(focused)Cyan else Elevated,RoundedCornerShape(4.dp)).onFocusChanged{focused=it.isFocused}.clickable(enabled = result.item.url.isNotBlank() || result.seriesId != null) {
                if (result.seriesId != null) {
                    selectedSeries = result; seasons = emptyList(); seriesLoading = true
                    scope.launch { runCatching { xtream.seriesDetails(result.playlist!!, result.seriesId) }.onSuccess { seasons = it }.onFailure { error = it.message ?: tr("Seriendetails konnten nicht geladen werden.") }; seriesLoading = false }
                } else playing = result.item
            }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(result.item.title, color = Color.White, fontWeight = FontWeight.SemiBold); Text(result.item.subtitle.orEmpty(), color = Muted, fontSize = 12.sp) }
                Text(if (result.seriesId == null) tr("Abspielen") else tr("Staffeln"), color = Cyan)
            }
        } }
        selectedSeries?.let { series ->
            TextButton(onClick = { selectedSeries = null; seasons = emptyList() }) { Text(tr("‹ Zurück zur Suche")) }
            Text(series.item.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (seriesLoading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Cyan)
            seasons.forEach { season ->
                Text(season.name, color = Cyan, fontWeight = FontWeight.Bold)
                season.episodes.forEach { episode ->
                    val url = runCatching { XtreamPlaybackUrlBuilder.build(series.playlist!!, XtreamMediaType.SERIES_EPISODE, episode.id, episode.containerExtension) }.getOrNull()
                    TextButton(enabled = url != null, onClick = { url?.let { playing = PlaybackItem(episode.title, it, season.name, playlistId = series.playlist?.id) } }) { Text(episode.episodeNumber?.let { "E$it · " }.orEmpty() + episode.title) }
                }
            }
        }
    }
    playing?.let { PlaybackScreen(item = it, playback = playback, onBack = { playing = null }) }
}
@Composable
private fun PlaybackHistoryScreen() {
    val context = LocalContext.current
    val repository = remember(context) { com.azeyn.player.data.PlaybackHistoryRepository(context.applicationContext) }
    val playback = remember(context) { MediaPlayback(context.applicationContext) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    var entries by remember { mutableStateOf<List<com.azeyn.player.data.PlaybackHistoryItem>>(emptyList()) }
    var playing by remember { mutableStateOf<PlaybackItem?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun refresh() {
        runCatching { repository.all() }
            .onSuccess { entries = it; loadError = null }
            .onFailure { loadError = it.message ?: "Wiedergabeverlauf konnte nicht geladen werden." }
    }
    LaunchedEffect(Unit) { refresh() }
    if (playing != null) { PlaybackScreen(item = playing!!, playback = playback, onBack = { playing = null }); return }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column { Text(tr("DEINE AKTIVITÄTEN"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp); Text(tr("Wiedergabeverlauf"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
            TextButton(onClick = { scope.launch { repository.clear(); refresh() } }, enabled = entries.isNotEmpty()) { Text(tr("Leeren"), color = Color(0xFFFF8585)) }
        }
        loadError?.let { Text(it, color = Color(0xFFFF8585)) }
        if (entries.isEmpty() && loadError == null) Text(tr("Hier erscheinen deine zuletzt gestarteten Streams."), color = Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) { items(entries) { entry ->
            Row(Modifier.fillMaxWidth().background(SurfaceAz, RoundedCornerShape(4.dp)).clickable { playing = PlaybackItem(entry.title, entry.url, entry.subtitle, entry.positionMs, entry.playlistId) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(entry.title, color = Color.White, fontWeight = FontWeight.SemiBold); Text(if (entry.positionMs > 0L) tr("Fortsetzen · ") + (entry.positionMs / 60000L) + tr(" Min. gesehen") else entry.subtitle ?: tr("Zuletzt gestartet"), color = Muted, fontSize = 12.sp) }
                Text(tr("Abspielen"), color = Cyan)
            }
        } }
    }
}
@Composable private fun SettingsScreen() {
    val context = LocalContext.current
    val history = remember(context) { com.azeyn.player.data.PlaybackHistoryRepository(context.applicationContext) }
    val cache = remember(context) { com.azeyn.player.data.ContentCacheRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var dataError by remember { mutableStateOf<String?>(null) }
    var historyCount by remember { mutableIntStateOf(0) }
    var cacheCount by remember { mutableIntStateOf(0) }
    var cacheBytes by remember { mutableStateOf(0L) }
    var version by remember { mutableStateOf("Unbekannt") }
    LaunchedEffect(Unit) {
        runCatching { history.all().size }
            .onSuccess { historyCount = it }
            .onFailure { dataError = it.message ?: "Verschlüsselte Verlaufsdaten konnten nicht gelesen werden." }
        runCatching { cache.stats() }
            .onSuccess { cacheCount = it.first; cacheBytes = it.second }
            .onFailure { dataError = it.message ?: "Verschlüsselte Cache-Daten konnten nicht gelesen werden." }
        version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Unbekannt" }.getOrDefault("Unbekannt")
    }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Text(tr("EINSTELLUNGEN"),color=Cyan,fontSize=12.sp,letterSpacing=2.sp)
        Text(tr("App-Informationen"),color=Color.White,fontSize=22.sp,fontWeight=FontWeight.Bold)
        Column(Modifier.fillMaxWidth().background(SurfaceAz,RoundedCornerShape(4.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(tr("AVIO"),color=Color.White,fontWeight=FontWeight.SemiBold);Text("v$version",color=Muted)}
            Text(tr("Android TV · Google TV · Android"),color=Muted,fontSize=13.sp)
            Text(tr("Inhalte und Playlists werden vom Nutzer bereitgestellt."),color=Muted,fontSize=13.sp)
        }
        dataError?.let { Text(it, color = Color(0xFFFF8585)) }
        Text(tr("DATENVERWALTUNG"),color=Muted,fontSize=11.sp,letterSpacing=2.sp)
        Column(Modifier.fillMaxWidth().background(SurfaceAz,RoundedCornerShape(4.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(tr("Wiedergabeverlauf"),color=Color.White,fontWeight=FontWeight.SemiBold)
            Text("$historyCount gespeicherte Einträge. Wiedergabeadressen werden lokal verschlüsselt gespeichert.",color=Muted,fontSize=13.sp)
            Button(onClick={scope.launch { runCatching { history.clear(); historyCount=0; message=tr("Wiedergabeverlauf gelöscht.") }.onFailure { message=it.message ?: tr("Löschen fehlgeschlagen.") } }},enabled=historyCount>0,colors=ButtonDefaults.buttonColors(containerColor=Violet)){Text(tr("Verlauf löschen"))}
        }
        Column(Modifier.fillMaxWidth().background(SurfaceAz,RoundedCornerShape(4.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(tr("Inhaltscache"),color=Color.White,fontWeight=FontWeight.SemiBold)
            Text("$cacheCount gespeicherte Kataloge · ca. ${cacheBytes / 1024L} KB",color=Muted,fontSize=13.sp)
            Text(tr("Der Cache beschleunigt den Einstieg. Nach 24 Stunden werden alte Kataloge automatisch entfernt. Beim Aktualisieren werden die Inhalte erneut vom Playlist-Anbieter geladen."),color=Muted,fontSize=12.sp)
            Button(onClick={scope.launch { runCatching { cache.clearAll(); cacheCount=0; cacheBytes=0L; message=tr("Inhaltscache gelöscht.") }.onFailure { message=it.message ?: tr("Cache konnte nicht gelöscht werden.") } }},enabled=cacheCount>0,colors=ButtonDefaults.buttonColors(containerColor=Violet)){Text(tr("Inhaltscache löschen"))}
        }
        Text(tr("DATENSCHUTZ"),color=Muted,fontSize=11.sp,letterSpacing=2.sp)
        Text(tr("AVIO stellt keine TV-Sender, Filme oder Serien bereit. Verbindungsdaten deiner eigenen Playlists werden lokal auf diesem Gerät gespeichert."),color=Muted,fontSize=13.sp)
        message?.let { Text(it,color=Cyan) }
    }
}
@Composable private fun PlaceholderScreen(title:String) {
    Box(Modifier.fillMaxSize().padding(24.dp),contentAlignment=Alignment.Center) {
        Column(horizontalAlignment=Alignment.CenterHorizontally){Text(tr(title),color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold);Text(tr("Dieser Bereich wird als nächstes angebunden."),color=Muted)}
    }
}

/**
 * A media server (Jellyfin, Emby or Plex) in its own menu entry: the server's
 * libraries as tabs, each shown like the movie/series pages.
 */
@Composable
private fun MediaServerScreen(
    repository: PlaylistRepository,
    type: com.azeyn.player.data.MediaServerType,
    server: PlaylistConfig,
    viewId: String?,
    onView: (String) -> Unit,
    states: HashMap<String, VodState>,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    // Keyed on the server, not its address: Plex may switch to another address on its own.
    var attempt by remember { mutableStateOf(0) }
    var views by remember(server.id, server.username, attempt) { mutableStateOf<List<Triple<String, String, String>>?>(null) }
    var error by remember(server.id, server.username, attempt) { mutableStateOf<String?>(null) }
    LaunchedEffect(server.id, server.username, attempt) {
        runCatching {
            if (type == com.azeyn.player.data.MediaServerType.PLEX)
                com.azeyn.player.data.PlexClient(server, com.azeyn.player.data.MediaServers.plexClientId(context)).views()
            else com.azeyn.player.data.JellyfinClient(server).views()
        }
            .onSuccess { views = it }
            .onFailure {
                com.azeyn.player.data.AppLog.e(type.label, "Bibliotheken nicht lesbar", it)
                error = it.message ?: "${type.label} ist nicht erreichbar."
            }
    }
    val list = views
    when {
        error != null -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(error!!, color = com.azeyn.player.ui.Az.Error, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                com.azeyn.player.ui.TvPill("Erneut versuchen", selected = true) { attempt++ }
            }
        }
        list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Cyan) }
        list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(tr("Auf dem Server gibt es keine Film- oder Serienbibliothek."), color = Muted)
        }
        else -> {
            val current = list.firstOrNull { it.first == viewId } ?: list.first()
            Column(Modifier.fillMaxSize()) {
                LazyRow(
                    contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list.size) { i ->
                        val view = list[i]
                        com.azeyn.player.ui.TvPill(view.second, selected = view.first == current.first) { onView(view.first) }
                    }
                }
                Box(Modifier.weight(1f)) {
                    key(current.first) {
                        val kind = if (current.third == "tvshows") VodKind.SERIES else VodKind.MOVIES
                        val state = states.getOrPut(type.id + "/" + current.first) { VodState() }
                        VodScreen(
                            repository, kind, state,
                            fixedSource = server.copy(id = type.id + "/" + current.first),
                            openFullscreen = openFullscreen
                        )
                    }
                }
            }
        }
    }
}
